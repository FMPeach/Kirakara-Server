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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.kirakara.server.artist.ArtistAliasInput;
import org.kirakara.server.artist.ArtistMutationRequest;
import org.kirakara.server.artist.ArtistReviewDecisionRequest;
import org.kirakara.server.artist.ArtistStatus;
import org.kirakara.server.artist.PendingArtistRequest;
import org.kirakara.server.artist.RejectArtistRequest;
import org.kirakara.server.auth.LoginRequest;
import org.kirakara.server.auth.Role;
import org.kirakara.server.auth.UserAdminService;
import org.kirakara.server.category.CategoryMergeRequest;
import org.kirakara.server.category.CategoryMutationRequest;
import org.kirakara.server.category.CategoryStatus;
import org.kirakara.server.song.SongDeletionWorker;
import org.kirakara.server.tag.TagAliasInput;
import org.kirakara.server.tag.TagMergeRequest;
import org.kirakara.server.tag.TagMutationRequest;
import org.kirakara.server.tag.TagStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
    "kirakara.catalog-import.enabled=false",
    "kirakara.security.bootstrap-admin.enabled=false",
    "kirakara.security.cookie-secure=false"
})
class CatalogManagementIT {

    private static final String PASSWORD = "phase3-test-password";
    private static final Path MEDIA_ROOT = Path.of("target", "test-media").toAbsolutePath();

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> requiredProperty("test.database.url"));
        registry.add("spring.datasource.username", () -> requiredProperty("test.database.username"));
        registry.add("spring.datasource.password", () ->
                System.getProperty("test.database.password", ""));
        registry.add("kirakara.storage.local-root", () -> MEDIA_ROOT.toString());
    }

    @Autowired
    private WebApplicationContext applicationContext;

    @Autowired
    private UserAdminService userAdminService;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SongDeletionWorker songDeletionWorker;

    private MockMvc mockMvc;

    @BeforeEach
    void resetDatabase() {
        mockMvc = MockMvcBuilders.webAppContextSetup(applicationContext)
                .apply(springSecurity())
                .build();
        jdbcClient.sql("""
                TRUNCATE TABLE audit_logs, app_users, songs, artists, categories, tags
                RESTART IDENTITY CASCADE
                """).update();
        jdbcClient.sql("""
                UPDATE catalog_state
                SET dirty_at = NULL, last_published_at = NULL, last_error = NULL
                WHERE id = 1
                """).update();
        userAdminService.createAccount("submitter", "投稿者", PASSWORD, Set.of(Role.SUBMITTER));
        userAdminService.createAccount("admin", "管理员", PASSWORD, Set.of(Role.ADMIN));
    }

    @Test
    void listsArtistReviewsFromNewestToOldest() throws Exception {
        LoginSession submitter = login("submitter");
        Cookie submitterCsrf = csrf(submitter.sessionCookie());
        String older = postJson(
                "/api/manage/artists/pending",
                new PendingArtistRequest("较早待审核歌手"),
                submitter.sessionCookie(),
                submitterCsrf);
        String newer = postJson(
                "/api/manage/artists/pending",
                new PendingArtistRequest("较新待审核歌手"),
                submitter.sessionCookie(),
                submitterCsrf);
        long olderArtistId = Long.parseLong(
                objectMapper.readTree(older).get("artist").get("id").asString());
        long newerArtistId = Long.parseLong(
                objectMapper.readTree(newer).get("artist").get("id").asString());
        jdbcClient.sql("""
                UPDATE artist_review_requests
                SET created_at = CASE artist_id
                    WHEN :olderArtistId THEN CURRENT_TIMESTAMP - INTERVAL '2 hours'
                    WHEN :newerArtistId THEN CURRENT_TIMESTAMP - INTERVAL '1 hour'
                END
                WHERE artist_id IN (:olderArtistId, :newerArtistId)
                """)
                .param("olderArtistId", olderArtistId)
                .param("newerArtistId", newerArtistId)
                .update();

        LoginSession admin = login("admin");
        mockMvc.perform(get("/api/manage/artist-reviews").cookie(admin.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].name").value("较新待审核歌手"))
                .andExpect(jsonPath("$.items[1].name").value("较早待审核歌手"));
    }

    @Test
    void listsCatalogEntitiesFromNewestToOldest() throws Exception {
        LoginSession admin = login("admin");

        long olderArtistId = insertArtist("较早歌手");
        long newerArtistId = insertArtist("较新歌手");
        long olderSongId = insertSong("较早歌曲");
        long newerSongId = insertSong("较新歌曲");
        long olderCategoryId = insertCategory("较早分类");
        long newerCategoryId = insertCategory("较新分类");

        mockMvc.perform(get("/api/manage/artists").cookie(admin.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(Long.toString(newerArtistId)))
                .andExpect(jsonPath("$.items[1].id").value(Long.toString(olderArtistId)));
        mockMvc.perform(get("/api/manage/songs").cookie(admin.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(Long.toString(newerSongId)))
                .andExpect(jsonPath("$.items[1].id").value(Long.toString(olderSongId)));
        mockMvc.perform(get("/api/manage/categories").cookie(admin.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(Long.toString(newerCategoryId)))
                .andExpect(jsonPath("$.items[1].id").value(Long.toString(olderCategoryId)));
    }

    @Test
    void managesCategoriesAndArtistsAndSuggestsAliasesAfterUnicodeNormalization()
            throws Exception {
        LoginSession admin = login("admin");
        Cookie csrf = csrf(admin.sessionCookie());

        CategoryMutationRequest group = new CategoryMutationRequest(
                "artist", "虚拟歌手", "用于歌手归类", 10, CategoryStatus.ACTIVE);
        String categoryId = idFrom(postJson(
                "/api/manage/categories", group, admin.sessionCookie(), csrf));

        ArtistMutationRequest artist = new ArtistMutationRequest(
                "初音未来",
                "virtual_singer",
                "标准名与别名独立维护",
                null,
                ArtistStatus.ACTIVE,
                List.of(new ArtistAliasInput("Hatsune Miku", "en")),
                List.of(categoryId));
        String artistBody = postJson(
                "/api/manage/artists", artist, admin.sessionCookie(), csrf);
        String artistId = objectMapper.readTree(artistBody).get("artist").get("id").asString();

        mockMvc.perform(get("/api/manage/artists/suggest")
                        .cookie(admin.sessionCookie())
                        .param("q", "Ｈａｔｓｕｎｅ　Ｍｉｋｕ"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(artistId))
                .andExpect(jsonPath("$[0].name").value("初音未来"))
                .andExpect(jsonPath("$[0].matchType").value("ALIAS_EXACT"))
                .andExpect(jsonPath("$[0].matchedText").value("Hatsune Miku"));

        mockMvc.perform(get("/api/manage/artists")
                        .cookie(admin.sessionCookie())
                        .param("status", "ACTIVE")
                        .param("q", "miku"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].categoryIds[0]").value(categoryId));

        ArtistMutationRequest updatedArtist = new ArtistMutationRequest(
                "初音未来",
                "vocal_synth",
                "已通过管理端更新",
                null,
                ArtistStatus.ACTIVE,
                List.of(new ArtistAliasInput("Hatsune Miku", "en")),
                List.of(categoryId));
        mockMvc.perform(patch("/api/manage/artists/{id}", artistId)
                        .cookie(admin.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updatedArtist)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.artist.note").value("已通过管理端更新"));

        CategoryMutationRequest updatedGroup = new CategoryMutationRequest(
                "artist", "虚拟歌手", "已更新", 11, CategoryStatus.ACTIVE);
        mockMvc.perform(patch("/api/manage/categories/{id}", categoryId)
                        .cookie(admin.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updatedGroup)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.order").value(11));

        CategoryMutationRequest duplicate = new CategoryMutationRequest(
                "artist", "  虚拟歌手  ", null, 20, CategoryStatus.ACTIVE);
        mockMvc.perform(post("/api/manage/categories")
                        .cookie(admin.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(duplicate)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("category_duplicate"));

        LoginSession submitter = login("submitter");
        Cookie submitterCsrf = csrf(submitter.sessionCookie());
        mockMvc.perform(patch("/api/manage/artists/{id}", artistId)
                        .cookie(submitter.sessionCookie(), submitterCsrf)
                        .header("X-XSRF-TOKEN", submitterCsrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(artist)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("access_denied"));

        assertThat(auditActionCount("ARTIST_CREATED")).isEqualTo(1);
        assertThat(auditActionCount("ARTIST_UPDATED")).isEqualTo(1);
        assertThat(auditActionCount("CATEGORY_CREATED")).isEqualTo(1);
        assertThat(auditActionCount("CATEGORY_UPDATED")).isEqualTo(1);
        assertThat(catalogDirtyAt()).isNotNull();
    }

    @Test
    void mergesCategoriesOfTheSameTypeAndDeduplicatesAllLinks() throws Exception {
        LoginSession admin = login("admin");
        Cookie adminCsrf = csrf(admin.sessionCookie());
        String sourceId = idFrom(postJson(
                "/api/manage/categories",
                new CategoryMutationRequest(
                        "song", "旧歌曲分类", null, 10, CategoryStatus.ACTIVE),
                admin.sessionCookie(),
                adminCsrf));
        String targetId = idFrom(postJson(
                "/api/manage/categories",
                new CategoryMutationRequest(
                        "song", "标准歌曲分类", null, 20, CategoryStatus.ACTIVE),
                admin.sessionCookie(),
                adminCsrf));
        String artistCategoryId = idFrom(postJson(
                "/api/manage/categories",
                new CategoryMutationRequest(
                        "artist", "歌手分组", null, 30, CategoryStatus.ACTIVE),
                admin.sessionCookie(),
                adminCsrf));

        mockMvc.perform(get("/api/manage/categories")
                        .cookie(admin.sessionCookie())
                        .param("type", "song"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2));
        mockMvc.perform(get("/api/manage/categories/{id}/merge-preview", sourceId)
                        .cookie(admin.sessionCookie())
                        .param("targetId", artistCategoryId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("category_merge_type_mismatch"));

        LoginSession submitter = login("submitter");
        mockMvc.perform(get("/api/manage/categories/{id}/merge-preview", sourceId)
                        .cookie(submitter.sessionCookie())
                        .param("targetId", targetId))
                .andExpect(status().isForbidden());

        long songOne = insertSong("仅旧分类");
        long songTwo = insertSong("新旧分类重叠");
        linkSongCategory(songOne, sourceId);
        linkSongCategory(songTwo, sourceId);
        linkSongCategory(songTwo, targetId);

        long adminId = jdbcClient.sql(
                        "SELECT id FROM app_users WHERE username = 'admin'")
                .query(Long.class)
                .single();
        long submissionOne = insertSubmission(adminId, "仅旧分类投稿");
        long submissionTwo = insertSubmission(adminId, "新旧分类重叠投稿");
        linkSubmissionCategory(submissionOne, sourceId);
        linkSubmissionCategory(submissionTwo, sourceId);
        linkSubmissionCategory(submissionTwo, targetId);

        mockMvc.perform(get("/api/manage/categories/{id}/merge-preview", sourceId)
                        .cookie(admin.sessionCookie())
                        .param("targetId", targetId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sourceUsageCount").value(2))
                .andExpect(jsonPath("$.targetUsageCount").value(1))
                .andExpect(jsonPath("$.overlappingUsageCount").value(1))
                .andExpect(jsonPath("$.movedUsageCount").value(1))
                .andExpect(jsonPath("$.sourceSubmissionCount").value(2))
                .andExpect(jsonPath("$.targetSubmissionCount").value(1))
                .andExpect(jsonPath("$.overlappingSubmissionCount").value(1))
                .andExpect(jsonPath("$.movedSubmissionCount").value(1));

        mockMvc.perform(post("/api/manage/categories/{id}/merge", sourceId)
                        .cookie(admin.sessionCookie(), adminCsrf)
                        .header("X-XSRF-TOKEN", adminCsrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CategoryMergeRequest(targetId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(targetId));

        assertThat(jdbcClient.sql("SELECT count(*) FROM categories WHERE id = :id")
                        .param("id", Long.parseLong(sourceId))
                        .query(Long.class)
                        .single())
                .isZero();
        assertThat(jdbcClient.sql(
                        "SELECT count(*) FROM song_categories WHERE category_id = :id")
                        .param("id", Long.parseLong(targetId))
                        .query(Long.class)
                        .single())
                .isEqualTo(2);
        assertThat(jdbcClient.sql(
                        "SELECT count(*) FROM submission_categories WHERE category_id = :id")
                        .param("id", Long.parseLong(targetId))
                        .query(Long.class)
                        .single())
                .isEqualTo(2);
        assertThat(auditActionCount("CATEGORY_CREATED")).isEqualTo(3);
        assertThat(auditActionCount("CATEGORY_MERGED")).isEqualTo(1);
        assertThat(catalogDirtyAt()).isNotNull();
    }

    @Test
    void deletesCategoriesAfterUnlinkingCatalogAndSubmissions() throws Exception {
        LoginSession admin = login("admin");
        Cookie adminCsrf = csrf(admin.sessionCookie());
        String artistCategoryId = idFrom(postJson(
                "/api/manage/categories",
                new CategoryMutationRequest(
                        "artist", "临时歌手分组", null, 10, CategoryStatus.ACTIVE),
                admin.sessionCookie(),
                adminCsrf));
        String songCategoryId = idFrom(postJson(
                "/api/manage/categories",
                new CategoryMutationRequest(
                        "song", "临时歌曲分类", null, 20, CategoryStatus.ACTIVE),
                admin.sessionCookie(),
                adminCsrf));

        long artistId = insertArtist("待解绑歌手");
        linkArtistCategory(artistId, artistCategoryId);
        long songId = insertSong("待解绑歌曲");
        linkSongCategory(songId, songCategoryId);
        long adminId = jdbcClient.sql(
                        "SELECT id FROM app_users WHERE username = 'admin'")
                .query(Long.class)
                .single();
        long submissionId = insertSubmission(adminId, "待解绑投稿");
        linkSubmissionCategory(submissionId, songCategoryId);

        mockMvc.perform(get("/api/manage/categories/{id}/delete-preview", artistCategoryId)
                        .cookie(admin.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usageCount").value(1))
                .andExpect(jsonPath("$.submissionCount").value(0));

        LoginSession submitter = login("submitter");
        mockMvc.perform(get("/api/manage/categories/{id}/delete-preview", songCategoryId)
                        .cookie(submitter.sessionCookie()))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/manage/categories/{id}", artistCategoryId)
                        .cookie(admin.sessionCookie(), adminCsrf)
                        .header("X-XSRF-TOKEN", adminCsrf.getValue()))
                .andExpect(status().isNoContent());
        assertThat(jdbcClient.sql(
                        "SELECT count(*) FROM artist_categories WHERE artist_id = :artistId")
                        .param("artistId", artistId)
                        .query(Long.class)
                        .single())
                .isZero();

        mockMvc.perform(get("/api/manage/categories/{id}/delete-preview", songCategoryId)
                        .cookie(admin.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usageCount").value(1))
                .andExpect(jsonPath("$.submissionCount").value(1));
        mockMvc.perform(delete("/api/manage/categories/{id}", songCategoryId)
                        .cookie(admin.sessionCookie(), adminCsrf)
                        .header("X-XSRF-TOKEN", adminCsrf.getValue()))
                .andExpect(status().isNoContent());
        assertThat(jdbcClient.sql("SELECT count(*) FROM categories")
                        .query(Long.class)
                        .single())
                .isZero();
        assertThat(jdbcClient.sql(
                        "SELECT count(*) FROM song_categories WHERE song_id = :songId")
                        .param("songId", songId)
                        .query(Long.class)
                        .single())
                .isZero();
        assertThat(jdbcClient.sql("""
                        SELECT count(*)
                        FROM submission_categories
                        WHERE submission_id = :submissionId
                        """)
                        .param("submissionId", submissionId)
                        .query(Long.class)
                        .single())
                .isZero();
        assertThat(auditActionCount("CATEGORY_CREATED")).isEqualTo(2);
        assertThat(auditActionCount("CATEGORY_DELETED")).isEqualTo(2);
        assertThat(catalogDirtyAt()).isNotNull();
    }

    @Test
    void createsPendingArtistsIdempotentlyAndReviewsThemSeparately() throws Exception {
        LoginSession submitter = login("submitter");
        Cookie submitterCsrf = csrf(submitter.sessionCookie());
        String first = postJson(
                "/api/manage/artists/pending",
                new PendingArtistRequest("MYTH & ROID"),
                submitter.sessionCookie(),
                submitterCsrf);
        String repeated = postJson(
                "/api/manage/artists/pending",
                new PendingArtistRequest("  MYTH & ROID  "),
                submitter.sessionCookie(),
                submitterCsrf);
        String artistId = objectMapper.readTree(first).get("artist").get("id").asString();
        assertThat(objectMapper.readTree(repeated).get("artist").get("id").asString())
                .isEqualTo(artistId);
        assertThat(objectMapper.readTree(first).get("artist").get("status").asString())
                .isEqualTo("PENDING");

        mockMvc.perform(get("/api/manage/artist-reviews")
                        .cookie(submitter.sessionCookie()))
                .andExpect(status().isForbidden());

        LoginSession admin = login("admin");
        Cookie adminCsrf = csrf(admin.sessionCookie());
        ArtistMutationRequest bypassReview = new ArtistMutationRequest(
                "MYTH & ROID", "other", null, null, ArtistStatus.ACTIVE, List.of(), List.of());
        mockMvc.perform(patch("/api/manage/artists/{id}", artistId)
                        .cookie(admin.sessionCookie(), adminCsrf)
                        .header("X-XSRF-TOKEN", adminCsrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(bypassReview)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("artist_pending_review_required"));
        ArtistMutationRequest orphanPending = new ArtistMutationRequest(
                "无工单歌手", "other", null, null, ArtistStatus.PENDING, List.of(), List.of());
        mockMvc.perform(post("/api/manage/artists")
                        .cookie(admin.sessionCookie(), adminCsrf)
                        .header("X-XSRF-TOKEN", adminCsrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(orphanPending)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("artist_pending_status_forbidden"));

        String queue = mockMvc.perform(get("/api/manage/artist-reviews")
                        .cookie(admin.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("MYTH & ROID"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String reviewId = objectMapper.readTree(queue).get("items").get(0).get("id").asString();
        postJson(
                "/api/manage/artist-reviews/" + reviewId + "/approve",
                new ArtistReviewDecisionRequest(
                        "正式歌手", "solo", "审核时修正资料", "确认收录"),
                admin.sessionCookie(),
                adminCsrf);

        mockMvc.perform(get("/api/manage/artists/suggest")
                        .cookie(submitter.sessionCookie())
                        .param("q", "正式歌手"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(artistId));

        String rejected = postJson(
                "/api/manage/artists/pending",
                new PendingArtistRequest("拒绝歌手"),
                submitter.sessionCookie(),
                submitterCsrf);
        String rejectedArtistId = objectMapper.readTree(rejected)
                .get("artist").get("id").asString();
        String pendingQueue = mockMvc.perform(get("/api/manage/artist-reviews")
                        .cookie(admin.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String rejectedReviewId = objectMapper.readTree(pendingQueue)
                .get("items").get(0).get("id").asString();
        postJson(
                "/api/manage/artist-reviews/" + rejectedReviewId + "/reject",
                new RejectArtistRequest("名称无法确认"),
                admin.sessionCookie(),
                adminCsrf);
        assertThat(jdbcClient.sql("SELECT status FROM artists WHERE id = :id")
                .param("id", Long.parseLong(rejectedArtistId))
                .query(String.class)
                .single()).isEqualTo("DISABLED");
        assertThat(auditActionCount("ARTIST_PENDING_CREATED")).isEqualTo(2);
        assertThat(auditActionCount("ARTIST_REVIEW_APPROVED")).isEqualTo(1);
        assertThat(auditActionCount("ARTIST_REVIEW_REJECTED")).isEqualTo(1);
    }

    @Test
    void schedulesAndCancelsSongDeletionDuringCoolingPeriod() throws Exception {
        LoginSession admin = login("admin");
        Cookie adminCsrf = csrf(admin.sessionCookie());
        long songId = insertSong("可撤销删除歌曲");
        jdbcClient.sql("UPDATE songs SET status = 'PUBLISHED' WHERE id = :songId")
                .param("songId", songId)
                .update();

        mockMvc.perform(post("/api/manage/songs/{id}/deletion", songId)
                        .cookie(admin.sessionCookie(), adminCsrf)
                        .header("X-XSRF-TOKEN", adminCsrf.getValue()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELETED"))
                .andExpect(jsonPath("$.deletion.state").value("PENDING"))
                .andExpect(jsonPath("$.deletion.purgeAfter").exists());

        LoginSession submitter = login("submitter");
        Cookie submitterCsrf = csrf(submitter.sessionCookie());
        mockMvc.perform(delete("/api/manage/songs/{id}/deletion", songId)
                        .cookie(submitter.sessionCookie(), submitterCsrf)
                        .header("X-XSRF-TOKEN", submitterCsrf.getValue()))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/manage/songs/{id}/deletion", songId)
                        .cookie(admin.sessionCookie(), adminCsrf)
                        .header("X-XSRF-TOKEN", adminCsrf.getValue()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.deletion").doesNotExist());

        assertThat(auditActionCount("SONG_DELETION_REQUESTED")).isEqualTo(1);
        assertThat(auditActionCount("SONG_DELETION_CANCELLED")).isEqualTo(1);
    }

    @Test
    void purgesOwnedLocalMediaAfterCoolingPeriod() throws Exception {
        LoginSession admin = login("admin");
        Cookie adminCsrf = csrf(admin.sessionCookie());
        long adminId = jdbcClient.sql(
                        "SELECT id FROM app_users WHERE username = 'admin'")
                .query(Long.class)
                .single();
        long artistId = insertArtist("待解绑歌手");
        long songId = insertSong("等待媒体清理的歌曲");
        long submissionId = insertSubmission(adminId, "媒体来源投稿");
        long revisionId = jdbcClient.sql("""
                INSERT INTO song_revisions (
                    song_id, revision_number, status, source_submission_id, published_at
                ) VALUES (:songId, 1, 'PUBLISHED', :submissionId, CURRENT_TIMESTAMP)
                RETURNING id
                """)
                .param("songId", songId)
                .param("submissionId", submissionId)
                .query(Long.class)
                .single();
        jdbcClient.sql("""
                UPDATE songs
                SET status = 'PUBLISHED', current_revision_id = :revisionId,
                    primary_artist_id = :artistId
                WHERE id = :songId
                """)
                .param("revisionId", revisionId)
                .param("artistId", artistId)
                .param("songId", songId)
                .update();
        jdbcClient.sql("""
                INSERT INTO song_artists (song_id, artist_id, role, display, sort_order)
                VALUES (:songId, :artistId, 'vocal', TRUE, 0)
                """)
                .param("songId", songId)
                .param("artistId", artistId)
                .update();

        UUID uploadId = UUID.randomUUID();
        String objectKey = "song-deletion/" + uploadId + "/vocal.bin";
        Path mediaFile = MEDIA_ROOT.resolve(objectKey);
        Files.createDirectories(mediaFile.getParent());
        Files.writeString(mediaFile, "owned-media");
        jdbcClient.sql("""
                INSERT INTO upload_sessions (
                    id, submission_id, submitter_id, asset_type,
                    storage_mode, provider, object_key, public_uri,
                    original_filename, mime_type, expected_size,
                    actual_size, state, expires_at, confirmed_at
                ) VALUES (
                    :id, :submissionId, :submitterId, 'vocal',
                    'LOCAL', 'local', :objectKey, :publicUri,
                    'vocal.bin', 'application/octet-stream', 11,
                    11, 'CONFIRMED', CURRENT_TIMESTAMP + INTERVAL '1 hour', CURRENT_TIMESTAMP
                )
                """)
                .param("id", uploadId)
                .param("submissionId", submissionId)
                .param("submitterId", adminId)
                .param("objectKey", objectKey)
                .param("publicUri", "/media/" + objectKey)
                .update();
        long managedAssetId = insertAsset(revisionId, "vocal");
        jdbcClient.sql("""
                INSERT INTO asset_locations (
                    asset_id, provider, uri, priority, enabled, upload_session_id
                ) VALUES (:assetId, 'local', :uri, 0, TRUE, :uploadId)
                """)
                .param("assetId", managedAssetId)
                .param("uri", "/media/" + objectKey)
                .param("uploadId", uploadId)
                .update();
        long externalAssetId = insertAsset(revisionId, "cover");
        jdbcClient.sql("""
                INSERT INTO asset_locations (asset_id, provider, uri, priority, enabled)
                VALUES (:assetId, 'http', 'https://media.example.test/cover.jpg', 0, TRUE)
                """)
                .param("assetId", externalAssetId)
                .update();

        mockMvc.perform(post("/api/manage/songs/{id}/deletion", songId)
                        .cookie(admin.sessionCookie(), adminCsrf)
                        .header("X-XSRF-TOKEN", adminCsrf.getValue()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deletion.state").value("PENDING"));
        assertThat(Files.exists(mediaFile)).isTrue();

        jdbcClient.sql("""
                UPDATE song_deletion_requests
                SET requested_at = CURRENT_TIMESTAMP - INTERVAL '2 seconds',
                    purge_after = CURRENT_TIMESTAMP - INTERVAL '1 second'
                WHERE song_id = :songId
                """)
                .param("songId", songId)
                .update();
        assertThat(songDeletionWorker.purgeDueSongs()).isEqualTo(1);

        assertThat(Files.exists(mediaFile)).isFalse();
        assertThat(jdbcClient.sql("SELECT state FROM upload_sessions WHERE id = :id")
                        .param("id", uploadId)
                        .query(String.class)
                        .single())
                .isEqualTo("DELETED");
        assertThat(jdbcClient.sql("""
                        SELECT count(*) FROM asset_locations location
                        JOIN assets asset ON asset.id = location.asset_id
                        WHERE asset.song_revision_id = :revisionId AND location.enabled
                        """)
                        .param("revisionId", revisionId)
                        .query(Long.class)
                        .single())
                .isZero();
        assertThat(jdbcClient.sql("""
                        SELECT count(*) FROM song_artists WHERE song_id = :songId
                        """)
                        .param("songId", songId)
                        .query(Long.class)
                        .single())
                .isZero();
        mockMvc.perform(get("/api/manage/songs/{id}", songId)
                        .cookie(admin.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELETED"))
                .andExpect(jsonPath("$.deletion.state").value("PURGED"))
                .andExpect(jsonPath("$.deletion.purgedAt").exists());
    }

    @Test
    void deletesOnlyArtistsWithoutRestorableSongReferences() throws Exception {
        LoginSession admin = login("admin");
        Cookie adminCsrf = csrf(admin.sessionCookie());
        long referencedArtistId = insertArtist("仍被歌曲引用");
        long songId = insertSong("多种歌手关联只算一首");
        jdbcClient.sql("""
                UPDATE songs
                SET status = 'PUBLISHED', primary_artist_id = :artistId
                WHERE id = :songId
                """)
                .param("artistId", referencedArtistId)
                .param("songId", songId)
                .update();
        jdbcClient.sql("""
                INSERT INTO song_artists (song_id, artist_id, role, display, sort_order)
                VALUES (:songId, :artistId, 'vocal', TRUE, 0)
                """)
                .param("songId", songId)
                .param("artistId", referencedArtistId)
                .update();
        jdbcClient.sql("""
                INSERT INTO song_credits (song_id, sort_order, name, role, entity_id, display)
                VALUES (:songId, 0, '仍被歌曲引用', 'composer', :artistId, TRUE)
                """)
                .param("songId", songId)
                .param("artistId", referencedArtistId)
                .update();

        mockMvc.perform(get("/api/manage/artists/{id}/delete-preview", referencedArtistId)
                        .cookie(admin.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.songCount").value(1))
                .andExpect(jsonPath("$.deletable").value(false));
        LoginSession submitter = login("submitter");
        mockMvc.perform(get("/api/manage/artists/{id}/delete-preview", referencedArtistId)
                        .cookie(submitter.sessionCookie()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/manage/artists/{id}/song-references", referencedArtistId)
                        .cookie(admin.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(Long.toString(songId)))
                .andExpect(jsonPath("$.items[0].primaryArtist").value(true))
                .andExpect(jsonPath("$.items[0].relatedArtist").value(true))
                .andExpect(jsonPath("$.items[0].credited").value(true));
        mockMvc.perform(delete("/api/manage/artists/{id}", referencedArtistId)
                        .cookie(admin.sessionCookie(), adminCsrf)
                        .header("X-XSRF-TOKEN", adminCsrf.getValue()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("artist_in_use"))
                .andExpect(jsonPath("$.message").value("还有 1 首歌曲绑定了这个歌手，请先解除关联"));

        long pendingDeletionArtistId = insertArtist("冷静期仍算引用");
        long pendingDeletionSongId = insertSong("等待撤销的歌曲");
        jdbcClient.sql("""
                UPDATE songs
                SET status = 'DELETED', primary_artist_id = :artistId
                WHERE id = :songId
                """)
                .param("artistId", pendingDeletionArtistId)
                .param("songId", pendingDeletionSongId)
                .update();
        long adminId = jdbcClient.sql(
                        "SELECT id FROM app_users WHERE username = 'admin'")
                .query(Long.class)
                .single();
        jdbcClient.sql("""
                INSERT INTO song_deletion_requests (
                    song_id, requested_by, previous_status, state, purge_after
                ) VALUES (
                    :songId, :adminId, 'PUBLISHED', 'PENDING',
                    CURRENT_TIMESTAMP + INTERVAL '3 days'
                )
                """)
                .param("songId", pendingDeletionSongId)
                .param("adminId", adminId)
                .update();
        mockMvc.perform(get("/api/manage/artists/{id}/delete-preview", pendingDeletionArtistId)
                        .cookie(admin.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.songCount").value(1))
                .andExpect(jsonPath("$.deletable").value(false));

        long removableArtistId = insertArtist("仅投稿历史引用");
        long submissionId = insertSubmission(adminId, "历史投稿保留外显文本");
        jdbcClient.sql("""
                UPDATE submissions SET primary_artist_id = :artistId WHERE id = :submissionId
                """)
                .param("artistId", removableArtistId)
                .param("submissionId", submissionId)
                .update();
        jdbcClient.sql("""
                INSERT INTO submission_artists (
                    submission_id, artist_id, role, display,
                    sort_order, match_source, match_score
                ) VALUES (
                    :submissionId, :artistId, 'vocal', TRUE,
                    0, 'USER', NULL
                )
                """)
                .param("submissionId", submissionId)
                .param("artistId", removableArtistId)
                .update();

        mockMvc.perform(get("/api/manage/artists/{id}/delete-preview", removableArtistId)
                        .cookie(admin.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.songCount").value(0))
                .andExpect(jsonPath("$.deletable").value(true));
        mockMvc.perform(delete("/api/manage/artists/{id}", removableArtistId)
                        .cookie(admin.sessionCookie(), adminCsrf)
                        .header("X-XSRF-TOKEN", adminCsrf.getValue()))
                .andExpect(status().isNoContent());
        assertThat(jdbcClient.sql("SELECT count(*) FROM artists WHERE id = :artistId")
                        .param("artistId", removableArtistId)
                        .query(Long.class)
                        .single())
                .isZero();
        assertThat(jdbcClient.sql("""
                        SELECT primary_artist_id FROM submissions WHERE id = :submissionId
                        """)
                        .param("submissionId", submissionId)
                        .query(Long.class)
                        .optional())
                .isEmpty();
        assertThat(jdbcClient.sql("""
                        SELECT count(*) FROM submission_artists WHERE artist_id = :artistId
                        """)
                        .param("artistId", removableArtistId)
                        .query(Long.class)
                        .single())
                .isZero();
        assertThat(auditActionCount("ARTIST_DELETED")).isEqualTo(1);
    }

    @Test
    void createsPendingTagForSubmitterRejectsDuplicatesAndMergesAtomically()
            throws Exception {
        LoginSession admin = login("admin");
        Cookie adminCsrf = csrf(admin.sessionCookie());
        String targetId = tagId(
                new TagMutationRequest(
                        "Vocaloid",
                        TagStatus.ACTIVE,
                        List.of(new TagAliasInput("歌声合成"))),
                admin,
                adminCsrf);
        String sourceId = tagId(
                new TagMutationRequest(
                        "ボーカロイド",
                        TagStatus.ACTIVE,
                        List.of(new TagAliasInput("VOCAL SYNTH"))),
                admin,
                adminCsrf);

        mockMvc.perform(get("/api/manage/tags")
                        .cookie(admin.sessionCookie())
                        .param("status", "ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2));

        LoginSession submitter = login("submitter");
        Cookie submitterCsrf = csrf(submitter.sessionCookie());
        TagMutationRequest pending = new TagMutationRequest(
                "Future Bass", TagStatus.PENDING, List.of());
        String pendingId = tagId(pending, submitter, submitterCsrf);
        mockMvc.perform(get("/api/manage/tags/{id}", pendingId)
                        .cookie(submitter.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tag.status").value("PENDING"));

        TagMutationRequest disabledPending = new TagMutationRequest(
                "Future Bass", TagStatus.DISABLED, List.of());
        mockMvc.perform(patch("/api/manage/tags/{id}", pendingId)
                        .cookie(admin.sessionCookie(), adminCsrf)
                        .header("X-XSRF-TOKEN", adminCsrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(disabledPending)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tag.status").value("DISABLED"));

        TagMutationRequest forbidden = new TagMutationRequest(
                "管理员标签", TagStatus.ACTIVE, List.of());
        mockMvc.perform(post("/api/manage/tags")
                        .cookie(submitter.sessionCookie(), submitterCsrf)
                        .header("X-XSRF-TOKEN", submitterCsrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(forbidden)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("tag_status_forbidden"));

        TagMutationRequest normalizedDuplicate = new TagMutationRequest(
                "  Ｆｕｔｕｒｅ　ＢＡＳＳ ", TagStatus.ACTIVE, List.of());
        mockMvc.perform(post("/api/manage/tags")
                        .cookie(admin.sessionCookie(), adminCsrf)
                        .header("X-XSRF-TOKEN", adminCsrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(normalizedDuplicate)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("tag_duplicate"));

        long songOne = insertSong("仅源标签");
        long songTwo = insertSong("源和目标标签");
        linkTag(songOne, sourceId, 0);
        linkTag(songTwo, sourceId, 0);
        linkTag(songTwo, targetId, 1);

        mockMvc.perform(get("/api/manage/tags/{id}/merge-preview", sourceId)
                        .cookie(admin.sessionCookie())
                        .param("targetId", targetId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sourceSongCount").value(2))
                .andExpect(jsonPath("$.targetSongCount").value(1))
                .andExpect(jsonPath("$.overlappingSongCount").value(1))
                .andExpect(jsonPath("$.movedSongCount").value(1));

        mockMvc.perform(post("/api/manage/tags/{id}/merge", sourceId)
                        .cookie(admin.sessionCookie(), adminCsrf)
                        .header("X-XSRF-TOKEN", adminCsrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TagMergeRequest(targetId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tag.id").value(targetId));

        assertThat(jdbcClient.sql("SELECT count(*) FROM song_tags WHERE tag_id = :id")
                        .param("id", Long.parseLong(sourceId))
                        .query(Long.class)
                        .single())
                .isZero();
        assertThat(jdbcClient.sql("SELECT count(*) FROM song_tags WHERE tag_id = :id")
                        .param("id", Long.parseLong(targetId))
                        .query(Long.class)
                        .single())
                .isEqualTo(2);

        mockMvc.perform(get("/api/manage/tags/suggest")
                        .cookie(submitter.sessionCookie())
                        .param("q", "vocal synth"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(targetId))
                .andExpect(jsonPath("$[0].name").value("Vocaloid"))
                .andExpect(jsonPath("$[0].matchType").value("ALIAS_EXACT"));

        mockMvc.perform(get("/api/manage/tags/{id}/delete-preview", targetId)
                        .cookie(admin.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mergedSourceCount").value(1));
        mockMvc.perform(delete("/api/manage/tags/{id}", targetId)
                        .cookie(admin.sessionCookie(), adminCsrf)
                        .header("X-XSRF-TOKEN", adminCsrf.getValue()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("tag_delete_merge_target"));

        String deletedId = tagId(
                new TagMutationRequest("临时标签", TagStatus.ACTIVE, List.of()),
                admin,
                adminCsrf);
        linkTag(songOne, deletedId, 1);
        long adminId = jdbcClient.sql(
                        "SELECT id FROM app_users WHERE username = 'admin'")
                .query(Long.class)
                .single();
        long submissionId = jdbcClient.sql("""
                INSERT INTO submissions (submitter_id, type, title, artist_line)
                VALUES (:submitterId, 'NEW_SONG', '临时投稿', '')
                RETURNING id
                """)
                .param("submitterId", adminId)
                .query(Long.class)
                .single();
        jdbcClient.sql("""
                INSERT INTO submission_tags (
                    submission_id, tag_id, submitted_text, resolution, sort_order
                ) VALUES (:submissionId, :tagId, '临时标签', 'MATCHED', 0)
                """)
                .param("submissionId", submissionId)
                .param("tagId", Long.parseLong(deletedId))
                .update();

        mockMvc.perform(get("/api/manage/tags/{id}/delete-preview", deletedId)
                        .cookie(admin.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.songCount").value(1))
                .andExpect(jsonPath("$.submissionCount").value(1))
                .andExpect(jsonPath("$.mergedSourceCount").value(0));
        mockMvc.perform(delete("/api/manage/tags/{id}", deletedId)
                        .cookie(admin.sessionCookie(), adminCsrf)
                        .header("X-XSRF-TOKEN", adminCsrf.getValue()))
                .andExpect(status().isNoContent());
        assertThat(jdbcClient.sql("SELECT count(*) FROM tags WHERE id = :id")
                        .param("id", Long.parseLong(deletedId))
                        .query(Long.class)
                        .single())
                .isZero();
        assertThat(jdbcClient.sql(
                        "SELECT count(*) FROM submission_tags WHERE tag_id = :id")
                        .param("id", Long.parseLong(deletedId))
                        .query(Long.class)
                        .single())
                .isZero();

        mockMvc.perform(get("/api/manage/audit-logs")
                        .cookie(submitter.sessionCookie()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/manage/audit-logs")
                        .cookie(admin.sessionCookie())
                        .param("action", "TAG_MERGED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].entityId").value(sourceId));
        assertThat(auditActionCount("TAG_CREATED")).isEqualTo(4);
        assertThat(auditActionCount("TAG_UPDATED")).isEqualTo(1);
        assertThat(auditActionCount("TAG_MERGED")).isEqualTo(1);
        assertThat(auditActionCount("TAG_DELETED")).isEqualTo(1);
        assertThat(catalogDirtyAt()).isNotNull();
    }

    private String postJson(
            String path, Object body, Cookie session, Cookie csrf) throws Exception {
        return mockMvc.perform(post(path)
                        .cookie(session, csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private String tagId(
            TagMutationRequest request, LoginSession session, Cookie csrf) throws Exception {
        String body = postJson(
                "/api/manage/tags", request, session.sessionCookie(), csrf);
        return objectMapper.readTree(body).get("tag").get("id").asString();
    }

    private String idFrom(String body) throws Exception {
        return objectMapper.readTree(body).get("id").asString();
    }

    private long insertSong(String title) {
        return jdbcClient.sql("""
                INSERT INTO songs (title, artist_line)
                VALUES (:title, '')
                RETURNING id
                """)
                .param("title", title)
                .query(Long.class)
                .single();
    }

    private long insertAsset(long revisionId, String type) {
        return jdbcClient.sql("""
                INSERT INTO assets (
                    song_revision_id, type, version, mime_type, size, state
                ) VALUES (
                    :revisionId, :type, 1, 'application/octet-stream', 11, 'READY'
                )
                RETURNING id
                """)
                .param("revisionId", revisionId)
                .param("type", type)
                .query(Long.class)
                .single();
    }

    private long insertArtist(String name) {
        return jdbcClient.sql("""
                INSERT INTO artists (name, normalized_name, type)
                VALUES (:name, :normalizedName, 'other')
                RETURNING id
                """)
                .param("name", name)
                .param("normalizedName", name)
                .query(Long.class)
                .single();
    }

    private long insertCategory(String name) {
        return jdbcClient.sql("""
                INSERT INTO categories (type, name, sort_order)
                VALUES ('song', :name, 0)
                RETURNING id
                """)
                .param("name", name)
                .query(Long.class)
                .single();
    }

    private void linkTag(long songId, String tagId, int order) {
        jdbcClient.sql("""
                INSERT INTO song_tags (song_id, tag_id, sort_order)
                VALUES (:songId, :tagId, :sortOrder)
                """)
                .param("songId", songId)
                .param("tagId", Long.parseLong(tagId))
                .param("sortOrder", order)
                .update();
    }

    private void linkSongCategory(long songId, String categoryId) {
        jdbcClient.sql("""
                INSERT INTO song_categories (song_id, category_id)
                VALUES (:songId, :categoryId)
                """)
                .param("songId", songId)
                .param("categoryId", Long.parseLong(categoryId))
                .update();
    }

    private void linkArtistCategory(long artistId, String categoryId) {
        jdbcClient.sql("""
                INSERT INTO artist_categories (artist_id, category_id)
                VALUES (:artistId, :categoryId)
                """)
                .param("artistId", artistId)
                .param("categoryId", Long.parseLong(categoryId))
                .update();
    }

    private long insertSubmission(long submitterId, String title) {
        return jdbcClient.sql("""
                INSERT INTO submissions (submitter_id, type, title, artist_line)
                VALUES (:submitterId, 'NEW_SONG', :title, '')
                RETURNING id
                """)
                .param("submitterId", submitterId)
                .param("title", title)
                .query(Long.class)
                .single();
    }

    private void linkSubmissionCategory(long submissionId, String categoryId) {
        jdbcClient.sql("""
                INSERT INTO submission_categories (submission_id, category_id)
                VALUES (:submissionId, :categoryId)
                """)
                .param("submissionId", submissionId)
                .param("categoryId", Long.parseLong(categoryId))
                .update();
    }

    private long auditActionCount(String action) {
        return jdbcClient.sql("SELECT count(*) FROM audit_logs WHERE action = :action")
                .param("action", action)
                .query(Long.class)
                .single();
    }

    private java.time.Instant catalogDirtyAt() {
        return jdbcClient.sql("SELECT dirty_at FROM catalog_state WHERE id = 1")
                .query(java.time.Instant.class)
                .optional()
                .orElse(null);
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
