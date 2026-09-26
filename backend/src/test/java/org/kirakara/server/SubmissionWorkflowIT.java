package org.kirakara.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.kirakara.server.auth.LoginRequest;
import org.kirakara.server.auth.Role;
import org.kirakara.server.auth.UserAdminService;
import org.kirakara.server.common.text.SearchNormalizer;
import org.kirakara.server.submission.SubmissionArtistInput;
import org.kirakara.server.submission.SubmissionCreateRequest;
import org.kirakara.server.submission.SubmissionDraftRequest;
import org.kirakara.server.submission.SubmissionMatchSource;
import org.kirakara.server.submission.SubmissionTagInput;
import org.kirakara.server.submission.SubmissionTagResolution;
import org.kirakara.server.submission.SubmissionType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
    "kirakara.catalog-import.enabled=false",
    "kirakara.security.bootstrap-admin.enabled=false",
    "kirakara.security.cookie-secure=false"
})
class SubmissionWorkflowIT {

    private static final String PASSWORD = "phase4-test-password";
    private static final String ARTIST_LINE =
            "Aiobahn +81; 超てんちゃん (CV: 天城サリー)";

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> requiredProperty("test.database.url"));
        registry.add("spring.datasource.username", () ->
                requiredProperty("test.database.username"));
        registry.add("spring.datasource.password", () ->
                System.getProperty("test.database.password", ""));
    }

    @Autowired
    private WebApplicationContext applicationContext;

    @Autowired
    private UserAdminService userAdminService;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private ObjectMapper objectMapper;

    private MockMvc mockMvc;
    private String aiobahnId;
    private String angelId;
    private String sallyId;
    private String manualArtistId;
    private String categoryId;
    private String activeTagId;
    private String pendingTagId;

    @BeforeEach
    void resetDatabase() {
        mockMvc = MockMvcBuilders.webAppContextSetup(applicationContext)
                .apply(springSecurity())
                .build();
        jdbcClient.sql("""
                TRUNCATE TABLE audit_logs, submissions, app_users, songs,
                               artists, categories, tags
                RESTART IDENTITY CASCADE
                """).update();
        userAdminService.createAccount("submitter", "投稿者", PASSWORD, Set.of(Role.SUBMITTER));
        userAdminService.createAccount("other", "其他投稿者", PASSWORD, Set.of(Role.SUBMITTER));

        aiobahnId = insertArtist("Aiobahn +81", "creator");
        angelId = insertArtist("超てんちゃん", "character");
        sallyId = insertArtist("天城サリー", "voice_actor");
        manualArtistId = insertArtist("手动修正歌手", "creator");
        categoryId = insertCategory("原创曲");
        activeTagId = insertTag("Future Bass", "ACTIVE");
        pendingTagId = insertTag("网络电波", "PENDING");
    }

    @Test
    void matchesArtistLineButKeepsEveryRelationManuallyCorrectable() throws Exception {
        LoginSession submitter = login("submitter");
        Cookie csrf = csrf(submitter.sessionCookie());
        String created = postJson(
                "/api/manage/submissions",
                new SubmissionCreateRequest(SubmissionType.NEW_SONG, null),
                submitter.sessionCookie(),
                csrf);
        String submissionId = objectMapper.readTree(created)
                .get("submission").get("id").asString();

        SubmissionDraftRequest initial = draft(
                List.of(),
                null,
                List.of(
                        new SubmissionTagInput(
                                activeTagId, "Future Bass", SubmissionTagResolution.MATCHED),
                        new SubmissionTagInput(
                                pendingTagId, "网络电波", SubmissionTagResolution.NEW_PENDING)));
        patchJson(
                "/api/manage/submissions/{id}",
                submissionId,
                initial,
                submitter.sessionCookie(),
                csrf)
                .andExpect(jsonPath("$.submission.artistLine").value(ARTIST_LINE));

        String matched = postJson(
                "/api/manage/submissions/" + submissionId + "/match-artists",
                null,
                submitter.sessionCookie(),
                csrf);
        JsonNode matchJson = objectMapper.readTree(matched);
        assertThat(matchJson.get("keywordMatches").size()).isEqualTo(3);
        assertThat(matchJson.get("submission").get("artists").size()).isEqualTo(3);
        assertThat(matchJson.get("submission").get("submission")
                        .get("artistLine").asString())
                .isEqualTo(ARTIST_LINE);
        for (JsonNode artist : matchJson.get("submission").get("artists")) {
            assertThat(artist.get("matchSource").asString()).isEqualTo("AUTO");
        }

        SubmissionDraftRequest corrected = draft(
                List.of(
                        new SubmissionArtistInput(
                                aiobahnId,
                                "creator",
                                true,
                                SubmissionMatchSource.AUTO,
                                BigDecimal.ONE),
                        new SubmissionArtistInput(
                                angelId,
                                "lead_vocal",
                                true,
                                SubmissionMatchSource.AUTO,
                                new BigDecimal("0.95")),
                        new SubmissionArtistInput(
                                manualArtistId,
                                "arranger",
                                false,
                                SubmissionMatchSource.USER,
                                null)),
                manualArtistId,
                initial.tags());
        patchJson(
                "/api/manage/submissions/{id}",
                submissionId,
                corrected,
                submitter.sessionCookie(),
                csrf)
                .andExpect(jsonPath("$.submission.artistLine").value(ARTIST_LINE))
                .andExpect(jsonPath("$.submission.primaryArtistId").value(manualArtistId))
                .andExpect(jsonPath("$.artists[0].matchSource").value("AUTO"))
                .andExpect(jsonPath("$.artists[1].matchSource").value("USER"))
                .andExpect(jsonPath("$.artists[2].matchSource").value("USER"))
                .andExpect(jsonPath("$.validation.validForSubmit").value(false))
                .andExpect(jsonPath("$.validation.unmatchedArtistKeywords[0]")
                        .value("天城サリー"))
                .andExpect(jsonPath("$.validation.pendingTagNames[0]").value("网络电波"))
                .andExpect(jsonPath("$.validation.missingResourceTypes[0]").value("inst"))
                .andExpect(jsonPath("$.validation.missingResourceTypes[1]").value("krl"))
                .andExpect(jsonPath("$.validation.missingResourceTypes[2]").value("video"))
                .andExpect(jsonPath("$.validation.missingResourceTypes[3]").value("vocal"));

        mockMvc.perform(post("/api/manage/submissions/{id}/submit", submissionId)
                        .cookie(submitter.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("submission_not_ready"));

        List<SubmissionTagInput> tooManyTags = new ArrayList<>();
        for (int index = 0; index < 11; index++) {
            tooManyTags.add(new SubmissionTagInput(
                    activeTagId, "Future Bass", SubmissionTagResolution.MATCHED));
        }
        SubmissionDraftRequest overLimit = draft(List.of(), null, tooManyTags);
        patchJson(
                "/api/manage/submissions/{id}",
                submissionId,
                overLimit,
                submitter.sessionCookie(),
                csrf)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"));

        LoginSession other = login("other");
        mockMvc.perform(get("/api/manage/submissions/{id}", submissionId)
                        .cookie(other.sessionCookie()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("submission_not_found"));

        assertThat(auditActionCount("SUBMISSION_CREATED")).isEqualTo(1);
        assertThat(auditActionCount("SUBMISSION_ARTISTS_MATCHED")).isEqualTo(1);
    }

    @Test
    void restoresExistingSongMetadataAndSubmitsEditWithoutMediaUpload() throws Exception {
        long songId = insertSong();
        linkSongArtist(songId, aiobahnId);
        linkSongCategory(songId, categoryId);
        linkSongTag(songId, activeTagId);
        linkSongSearchHint(songId, "aiobahn");

        LoginSession submitter = login("submitter");
        Cookie csrf = csrf(submitter.sessionCookie());
        String created = postJson(
                "/api/manage/submissions",
                new SubmissionCreateRequest(
                        SubmissionType.EDIT_METADATA, Long.toString(songId)),
                submitter.sessionCookie(),
                csrf);
        String submissionId = objectMapper.readTree(created)
                .get("submission").get("id").asString();

        JsonNode draft = objectMapper.readTree(created);
        assertThat(draft.get("submission").get("title").asString()).isEqualTo("Existing song");
        assertThat(draft.get("submission").get("artistLine").asString())
                .isEqualTo("Aiobahn +81");
        assertThat(draft.get("artists").size()).isEqualTo(1);
        assertThat(draft.get("categories").size()).isEqualTo(1);
        assertThat(draft.get("tags").size()).isEqualTo(1);
        assertThat(draft.get("searchHints").size()).isEqualTo(1);
        assertThat(draft.get("validation").get("validForSubmit").asBoolean()).isTrue();

        mockMvc.perform(post("/api/manage/submissions/{id}/submit", submissionId)
                        .cookie(submitter.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submission.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.submission.submittedAt").isNotEmpty());

        patchJson(
                "/api/manage/submissions/{id}",
                submissionId,
                draft(List.of(), null, List.of()),
                submitter.sessionCookie(),
                csrf)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("submission_not_draft"));

        mockMvc.perform(get("/api/manage/submissions")
                        .cookie(submitter.sessionCookie())
                        .param("status", "SUBMITTED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(submissionId));

        mockMvc.perform(get("/api/manage/submissions")
                        .cookie(submitter.sessionCookie())
                        .param("q", "Existing"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1));

        String replacement = postJson(
                "/api/manage/submissions",
                new SubmissionCreateRequest(
                        SubmissionType.REPLACE_MEDIA, Long.toString(songId)),
                submitter.sessionCookie(),
                csrf);
        mockMvc.perform(get("/api/manage/submissions/{id}",
                            objectMapper.readTree(replacement)
                                    .get("submission").get("id").asString())
                        .cookie(submitter.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submission.type").value("REPLACE_MEDIA"))
                .andExpect(jsonPath("$.validation.validForSubmit").value(false))
                .andExpect(jsonPath("$.validation.missingResourceTypes[0]")
                        .value("replacement"));
        assertThat(auditActionCount("SUBMISSION_SUBMITTED")).isEqualTo(1);
    }

    @Test
    void ownerCanWithdrawAnyUnapprovedSubmissionButNotApprovedOnes() throws Exception {
        userAdminService.createAccount("reviewer", "审核员", PASSWORD, Set.of(Role.REVIEWER));
        LoginSession owner = login("submitter");
        LoginSession other = login("other");
        LoginSession reviewer = login("reviewer");
        Cookie ownerCsrf = csrf(owner.sessionCookie());
        Cookie otherCsrf = csrf(other.sessionCookie());
        for (String currentStatus : List.of("DRAFT", "SUBMITTED", "REVIEWING", "REJECTED")) {
            String created = postJson(
                    "/api/manage/submissions",
                    new SubmissionCreateRequest(SubmissionType.NEW_SONG, null),
                    owner.sessionCookie(),
                    ownerCsrf);
            String id = objectMapper.readTree(created).get("submission").get("id").asString();
            jdbcClient.sql("UPDATE submissions SET status = :status WHERE id = :id")
                    .param("status", currentStatus)
                    .param("id", Long.parseLong(id))
                    .update();

            mockMvc.perform(delete("/api/manage/submissions/{id}", id)
                            .cookie(other.sessionCookie(), otherCsrf)
                            .header("X-XSRF-TOKEN", otherCsrf.getValue()))
                    .andExpect(status().isNotFound());
            mockMvc.perform(delete("/api/manage/submissions/{id}", id)
                            .cookie(owner.sessionCookie()))
                    .andExpect(status().isForbidden());
            mockMvc.perform(delete("/api/manage/submissions/{id}", id)
                            .cookie(owner.sessionCookie(), ownerCsrf)
                            .header("X-XSRF-TOKEN", ownerCsrf.getValue()))
                    .andExpect(status().isNoContent());
            mockMvc.perform(get("/api/manage/submissions/{id}", id)
                            .cookie(owner.sessionCookie()))
                    .andExpect(status().isNotFound());
            mockMvc.perform(delete("/api/manage/submissions/{id}", id)
                            .cookie(owner.sessionCookie(), ownerCsrf)
                            .header("X-XSRF-TOKEN", ownerCsrf.getValue()))
                    .andExpect(status().isNotFound());
            assertThat(jdbcClient.sql("SELECT deleted_at IS NOT NULL FROM submissions WHERE id = :id")
                    .param("id", Long.parseLong(id))
                    .query(Boolean.class)
                    .single()).isTrue();
        }
        mockMvc.perform(get("/api/manage/submissions").cookie(owner.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(get("/api/manage/reviews")
                        .cookie(reviewer.sessionCookie())
                        .param("status", "REVIEWING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
        assertThat(auditActionCount("SUBMISSION_DELETED")).isEqualTo(4);

        for (String currentStatus : List.of("APPROVED", "PUBLISHED")) {
            String created = postJson(
                    "/api/manage/submissions",
                    new SubmissionCreateRequest(SubmissionType.NEW_SONG, null),
                    owner.sessionCookie(),
                    ownerCsrf);
            String id = objectMapper.readTree(created).get("submission").get("id").asString();
            long songId = insertSong();
            jdbcClient.sql("""
                    UPDATE submissions
                    SET status = :status, result_song_id = :songId
                    WHERE id = :id
                    """)
                    .param("status", currentStatus)
                    .param("songId", songId)
                    .param("id", Long.parseLong(id))
                    .update();
            mockMvc.perform(delete("/api/manage/submissions/{id}", id)
                            .cookie(owner.sessionCookie(), ownerCsrf)
                            .header("X-XSRF-TOKEN", ownerCsrf.getValue()))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("submission_already_approved"));
        }
    }

    @Test
    void songEditReusesOneOpenPrefilledWorkOrderAndRejectedOneCanBeReopened()
            throws Exception {
        long songId = insertSong();
        linkSongArtist(songId, aiobahnId);
        linkSongCategory(songId, categoryId);
        linkSongTag(songId, activeTagId);
        LoginSession owner = login("submitter");
        Cookie csrf = csrf(owner.sessionCookie());

        String first = postJson(
                "/api/manage/submissions/song/" + songId + "/edit",
                null,
                owner.sessionCookie(),
                csrf);
        String id = objectMapper.readTree(first).get("submission").get("id").asString();
        assertThat(objectMapper.readTree(first).get("submission").get("type").asString())
                .isEqualTo("UPDATE_SONG");
        assertThat(objectMapper.readTree(first).get("submission").get("title").asString())
                .isEqualTo("Existing song");
        assertThat(objectMapper.readTree(first).get("artists").size()).isEqualTo(1);
        assertThat(objectMapper.readTree(first).get("tags").size()).isEqualTo(1);
        assertThat(objectMapper.readTree(first).get("validation")
                .get("validForSubmit").asBoolean()).isTrue();

        String repeated = postJson(
                "/api/manage/submissions/song/" + songId + "/edit",
                null,
                owner.sessionCookie(),
                csrf);
        assertThat(objectMapper.readTree(repeated).get("submission").get("id").asString())
                .isEqualTo(id);
        jdbcClient.sql("UPDATE submissions SET status = 'REJECTED' WHERE id = :id")
                .param("id", Long.parseLong(id))
                .update();
        jdbcClient.sql("""
                UPDATE submission_artists
                SET match_source = 'REVIEWER'
                WHERE submission_id = :id
                """)
                .param("id", Long.parseLong(id))
                .update();
        jdbcClient.sql("""
                UPDATE submission_tags
                SET resolution = 'REJECTED'
                WHERE submission_id = :id
                """)
                .param("id", Long.parseLong(id))
                .update();
        mockMvc.perform(post("/api/manage/submissions/{id}/reopen", id)
                        .cookie(owner.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submission.status").value("DRAFT"))
                .andExpect(jsonPath("$.artists[0].matchSource").value("USER"))
                .andExpect(jsonPath("$.tags").isEmpty());
        patchJson(
                "/api/manage/submissions/{id}", id,
                draft(List.of(new SubmissionArtistInput(
                        aiobahnId, "creator", true, SubmissionMatchSource.USER, null)),
                        aiobahnId, List.of()),
                owner.sessionCookie(), csrf)
                .andExpect(status().isOk());
        assertThat(jdbcClient.sql("SELECT count(*) FROM submissions WHERE target_song_id = :songId")
                .param("songId", songId)
                .query(Long.class)
                .single()).isEqualTo(1);
        mockMvc.perform(post("/api/manage/submissions/{id}/reopen", id)
                        .cookie(owner.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("submission_not_reopenable"));
        jdbcClient.sql("""
                UPDATE submissions
                SET status = 'PUBLISHED', result_song_id = :songId
                WHERE id = :id
                """)
                .param("songId", songId)
                .param("id", Long.parseLong(id))
                .update();
        String next = postJson(
                "/api/manage/submissions/song/" + songId + "/edit",
                null,
                owner.sessionCookie(),
                csrf);
        assertThat(objectMapper.readTree(next).get("submission").get("id").asString())
                .isNotEqualTo(id);
    }

    @Test
    void songEditCanRoundTripSearchHintsThatOnlyDifferByCase() throws Exception {
        long songId = insertSong();
        linkSongArtist(songId, aiobahnId);
        linkSongCategory(songId, categoryId);
        linkSongTag(songId, activeTagId);
        jdbcClient.sql("""
                INSERT INTO song_search_hints (song_id, value, sort_order)
                VALUES (:songId, 'Nanatsukaze', 0), (:songId, 'nanatsukaze', 1)
                """)
                .param("songId", songId)
                .update();
        LoginSession owner = login("submitter");
        Cookie csrf = csrf(owner.sessionCookie());
        String opened = postJson(
                "/api/manage/submissions/song/" + songId + "/edit",
                null,
                owner.sessionCookie(),
                csrf);
        String id = objectMapper.readTree(opened).get("submission").get("id").asString();
        assertThat(objectMapper.readTree(opened).get("searchHints").size()).isEqualTo(2);

        patchJson(
                "/api/manage/submissions/{id}",
                id,
                draft(
                        List.of(new SubmissionArtistInput(
                                aiobahnId,
                                "creator",
                                true,
                                SubmissionMatchSource.USER,
                                null)),
                        aiobahnId,
                        List.of(new SubmissionTagInput(
                                activeTagId,
                                "Future Bass",
                                SubmissionTagResolution.MATCHED)),
                        List.of("Nanatsukaze", "nanatsukaze")),
                owner.sessionCookie(),
                csrf)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.searchHints.length()").value(1))
                .andExpect(jsonPath("$.searchHints[0]").value("Nanatsukaze"));
        mockMvc.perform(post("/api/manage/submissions/{id}/submit", id)
                        .cookie(owner.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submission.status").value("SUBMITTED"));
    }

    private SubmissionDraftRequest draft(
            List<SubmissionArtistInput> artists,
            String primaryArtistId,
            List<SubmissionTagInput> tags) {
        return draft(
                artists,
                primaryArtistId,
                tags,
                List.of("Kira Kira", "电波"));
    }

    private SubmissionDraftRequest draft(
            List<SubmissionArtistInput> artists,
            String primaryArtistId,
            List<SubmissionTagInput> tags,
            List<String> searchHints) {
        return new SubmissionDraftRequest(
                "Phase 4 song",
                ARTIST_LINE,
                primaryArtistId,
                "12abEF",
                "请检查自动匹配",
                artists,
                List.of(categoryId),
                tags,
                searchHints);
    }

    private org.springframework.test.web.servlet.ResultActions patchJson(
            String path,
            String id,
            Object body,
            Cookie session,
            Cookie csrf) throws Exception {
        return mockMvc.perform(patch(path, id)
                        .cookie(session, csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private String postJson(
            String path,
            Object body,
            Cookie session,
            Cookie csrf) throws Exception {
        var request = post(path)
                .cookie(session, csrf)
                .header("X-XSRF-TOKEN", csrf.getValue());
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(body));
        }
        return mockMvc.perform(request)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private String insertArtist(String name, String type) {
        return Long.toString(jdbcClient.sql("""
                INSERT INTO artists (name, normalized_name, type)
                VALUES (:name, :normalizedName, :type)
                RETURNING id
                """)
                .param("name", name)
                .param("normalizedName", SearchNormalizer.normalize(name))
                .param("type", type)
                .query(Long.class)
                .single());
    }

    private String insertCategory(String name) {
        return Long.toString(jdbcClient.sql("""
                INSERT INTO categories (type, name, sort_order)
                VALUES ('song', :name, 0)
                RETURNING id
                """)
                .param("name", name)
                .query(Long.class)
                .single());
    }

    private String insertTag(String name, String status) {
        return Long.toString(jdbcClient.sql("""
                INSERT INTO tags (name, normalized_name, status)
                VALUES (:name, :normalizedName, :status)
                RETURNING id
                """)
                .param("name", name)
                .param("normalizedName", SearchNormalizer.normalize(name))
                .param("status", status)
                .query(Long.class)
                .single());
    }

    private long insertSong() {
        return jdbcClient.sql("""
                INSERT INTO songs (
                    title, artist_line, primary_artist_id, cover_color, status
                )
                VALUES ('Existing song', 'Aiobahn +81', :artistId, 'ABCDEF', 'PUBLISHED')
                RETURNING id
                """)
                .param("artistId", Long.parseLong(aiobahnId))
                .query(Long.class)
                .single();
    }

    private void linkSongArtist(long songId, String artistId) {
        jdbcClient.sql("""
                INSERT INTO song_artists (song_id, artist_id, role, display, sort_order)
                VALUES (:songId, :artistId, 'creator', TRUE, 0)
                """)
                .param("songId", songId)
                .param("artistId", Long.parseLong(artistId))
                .update();
    }

    private void linkSongCategory(long songId, String id) {
        jdbcClient.sql("""
                INSERT INTO song_categories (song_id, category_id)
                VALUES (:songId, :categoryId)
                """)
                .param("songId", songId)
                .param("categoryId", Long.parseLong(id))
                .update();
    }

    private void linkSongTag(long songId, String id) {
        jdbcClient.sql("""
                INSERT INTO song_tags (song_id, tag_id, sort_order)
                VALUES (:songId, :tagId, 0)
                """)
                .param("songId", songId)
                .param("tagId", Long.parseLong(id))
                .update();
    }

    private void linkSongSearchHint(long songId, String value) {
        jdbcClient.sql("""
                INSERT INTO song_search_hints (song_id, value, sort_order)
                VALUES (:songId, :value, 0)
                """)
                .param("songId", songId)
                .param("value", value)
                .update();
    }

    private long auditActionCount(String action) {
        return jdbcClient.sql("SELECT count(*) FROM audit_logs WHERE action = :action")
                .param("action", action)
                .query(Long.class)
                .single();
    }

    private LoginSession login(String username) throws Exception {
        Cookie csrf = csrf(null);
        var response = mockMvc.perform(post("/api/manage/auth/login")
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new LoginRequest(username, PASSWORD))))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse();
        Cookie sessionCookie = response.getCookie("KIRAKARA_SESSION");
        assertThat(sessionCookie).isNotNull();
        return new LoginSession(sessionCookie);
    }

    private Cookie csrf(Cookie sessionCookie) throws Exception {
        var request = get("/api/manage/auth/csrf");
        if (sessionCookie != null) {
            request.cookie(sessionCookie);
        }
        var response = mockMvc.perform(request)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse();
        Cookie csrf = response.getCookie("XSRF-TOKEN");
        assertThat(csrf).isNotNull();
        return csrf;
    }

    private record LoginSession(Cookie sessionCookie) {
    }

    private static String requiredProperty(String name) {
        String value = System.getProperty(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " is required by the migration-test profile");
        }
        return value;
    }
}
