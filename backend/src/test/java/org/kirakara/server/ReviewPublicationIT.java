package org.kirakara.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.kirakara.server.asset.AssetType;
import org.kirakara.server.asset.PrepareUploadRequest;
import org.kirakara.server.auth.AuthenticatedUser;
import org.kirakara.server.auth.LoginRequest;
import org.kirakara.server.auth.Role;
import org.kirakara.server.auth.UserAdminService;
import org.kirakara.server.common.api.ApiException;
import org.kirakara.server.common.text.SearchNormalizer;
import org.kirakara.server.song.SongManagementService;
import org.kirakara.server.song.SongRevisionView;
import org.kirakara.server.submission.ApproveSubmissionRequest;
import org.kirakara.server.submission.RejectSubmissionRequest;
import org.kirakara.server.submission.SubmissionArtistInput;
import org.kirakara.server.submission.SubmissionMatchSource;
import org.kirakara.server.submission.SubmissionReviewService;
import org.kirakara.server.submission.SubmissionReviewUpdateRequest;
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
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
    "kirakara.catalog-import.enabled=false",
    "kirakara.security.bootstrap-admin.enabled=false",
    "kirakara.security.cookie-secure=false"
})
class ReviewPublicationIT {

    private static final String PASSWORD = "phase6-test-password";
    private static final List<String> REQUIRED_MEDIA = List.of("video", "vocal", "inst", "krl");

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
    private SubmissionReviewService reviewService;

    @Autowired
    private SongManagementService songManagementService;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private ObjectMapper objectMapper;

    private MockMvc mockMvc;
    private long submitterId;
    private long reviewerId;
    private long adminId;
    private long artistId;
    private long categoryId;
    private long activeTagId;

    @BeforeEach
    void resetDatabase() {
        mockMvc = MockMvcBuilders.webAppContextSetup(applicationContext)
                .apply(springSecurity())
                .build();
        jdbcClient.sql("""
                TRUNCATE TABLE audit_logs, upload_sessions, submissions,
                               app_users, songs, artists, categories, tags
                RESTART IDENTITY CASCADE
                """).update();
        jdbcClient.sql("""
                UPDATE catalog_state
                SET dirty_at = NULL, last_published_at = NULL, last_error = NULL
                WHERE id = 1
                """).update();
        jdbcClient.sql("""
                UPDATE storage_settings
                SET active_mode = 'LOCAL',
                    public_base_uri = 'http://localhost:7392/',
                    local_public_base_uri = '/media/',
                    s3_endpoint = NULL, s3_region = NULL, s3_bucket = NULL,
                    s3_key_prefix = '', s3_public_base_uri = NULL,
                    s3_path_style = TRUE, updated_by = NULL,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = 1
                """).update();

        submitterId = userAdminService.createAccount(
                "submitter", "投稿者", PASSWORD, Set.of(Role.SUBMITTER));
        reviewerId = userAdminService.createAccount(
                "reviewer", "审核者", PASSWORD, Set.of(Role.REVIEWER));
        userAdminService.createAccount(
                "reviewer2", "其他审核者", PASSWORD, Set.of(Role.REVIEWER));
        adminId = userAdminService.createAccount(
                "admin", "管理员", PASSWORD, Set.of(Role.ADMIN));
        artistId = insertArtist("Phase 6 Artist");
        categoryId = insertCategory("Phase 6 Category");
        activeTagId = insertTag("Published Tag", "ACTIVE");
    }

    @Test
    void listsSongReviewsFromNewestToOldestWithinEachStatus() throws Exception {
        long olderSubmissionId = insertSubmitted(
                SubmissionType.NEW_SONG,
                null,
                "Older review queue song",
                "Phase 6 Artist",
                List.of(),
                List.of());
        long newerSubmissionId = insertSubmitted(
                SubmissionType.NEW_SONG,
                null,
                "Newer review queue song",
                "Phase 6 Artist",
                List.of(),
                List.of());
        jdbcClient.sql("""
                UPDATE submissions
                SET submitted_at = CASE id
                    WHEN :olderId THEN CURRENT_TIMESTAMP - INTERVAL '2 hours'
                    WHEN :newerId THEN CURRENT_TIMESTAMP - INTERVAL '1 hour'
                END
                WHERE id IN (:olderId, :newerId)
                """)
                .param("olderId", olderSubmissionId)
                .param("newerId", newerSubmissionId)
                .update();

        LoginSession reviewer = login("reviewer");
        mockMvc.perform(get("/api/manage/reviews")
                        .cookie(reviewer.sessionCookie())
                        .param("status", "SUBMITTED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id")
                        .value(Long.toString(newerSubmissionId)))
                .andExpect(jsonPath("$.items[1].id")
                        .value(Long.toString(olderSubmissionId)));
    }

    @Test
    void securesQueueClaimsExclusivelyLetsReviewerCorrectResourcesAndReject() throws Exception {
        long submissionId = insertSubmitted(
                SubmissionType.NEW_SONG,
                null,
                "Review queue song",
                "Raw Artist Line",
                List.of(new TestTag(activeTagId, "Published Tag", "MATCHED")),
                REQUIRED_MEDIA);

        LoginSession submitter = login("submitter");
        mockMvc.perform(get("/api/manage/reviews").cookie(submitter.sessionCookie()))
                .andExpect(status().isForbidden());

        LoginSession reviewer = login("reviewer");
        mockMvc.perform(get("/api/manage/reviews")
                        .cookie(reviewer.sessionCookie())
                        .param("q", "queue"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(Long.toString(submissionId)));

        Cookie reviewerCsrf = csrf(reviewer.sessionCookie());
        mockMvc.perform(post("/api/manage/reviews/{id}/start", submissionId)
                        .cookie(reviewer.sessionCookie(), reviewerCsrf)
                        .header("X-XSRF-TOKEN", reviewerCsrf.getValue()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submission.submission.status").value("REVIEWING"))
                .andExpect(jsonPath("$.submission.submission.reviewerName").value("审核者"));

        LoginSession otherReviewer = login("reviewer2");
        Cookie otherCsrf = csrf(otherReviewer.sessionCookie());
        mockMvc.perform(post("/api/manage/reviews/{id}/start", submissionId)
                        .cookie(otherReviewer.sessionCookie(), otherCsrf)
                        .header("X-XSRF-TOKEN", otherCsrf.getValue()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("review_already_claimed"));

        PrepareUploadRequest correction = new PrepareUploadRequest(
                Long.toString(submissionId), AssetType.cover, "cover.png", "image/png", 10L);
        mockMvc.perform(post("/api/manage/uploads/prepare")
                        .cookie(reviewer.sessionCookie(), reviewerCsrf)
                        .header("X-XSRF-TOKEN", reviewerCsrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(correction)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provider").value("local"));

        Cookie submitterCsrf = csrf(submitter.sessionCookie());
        mockMvc.perform(post("/api/manage/uploads/prepare")
                        .cookie(submitter.sessionCookie(), submitterCsrf)
                        .header("X-XSRF-TOKEN", submitterCsrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(correction)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("submission_not_editable"));

        mockMvc.perform(post("/api/manage/reviews/{id}/reject", submissionId)
                        .cookie(reviewer.sessionCookie(), reviewerCsrf)
                        .header("X-XSRF-TOKEN", reviewerCsrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RejectSubmissionRequest("资源仍需修正"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submission.submission.status").value("REJECTED"))
                .andExpect(jsonPath("$.actions[1].action").value("REJECT"));
    }

    @Test
    void publishesAtomicallyCreatesImmutableMediaRevisionsAndRollsBackToOldRevision() {
        long pendingTagId = insertTag("New Review Tag", "PENDING");
        long submissionId = insertSubmitted(
                SubmissionType.NEW_SONG,
                null,
                "First published song",
                "Raw text stays independent",
                List.of(
                        new TestTag(activeTagId, "Published Tag", "MATCHED"),
                        new TestTag(pendingTagId, "New Review Tag", "NEW_PENDING")),
                REQUIRED_MEDIA);
        AuthenticatedUser reviewer = reviewerActor();

        reviewService.start(Long.toString(submissionId), reviewer);
        reviewService.update(
                Long.toString(submissionId),
                reviewUpdate(
                        "Reviewer corrected title",
                        "Raw text stays independent",
                        List.of(
                                new SubmissionTagInput(
                                        Long.toString(activeTagId),
                                        "Published Tag",
                                        SubmissionTagResolution.MATCHED),
                                new SubmissionTagInput(
                                        Long.toString(pendingTagId),
                                        "Approved Review Tag",
                                        SubmissionTagResolution.NEW_PENDING))),
                reviewer);
        var published = reviewService.approve(
                Long.toString(submissionId),
                new ApproveSubmissionRequest("审核通过"),
                reviewer);

        long songId = Long.parseLong(published.submission().submission().resultSongId());
        long firstRevisionId = Long.parseLong(
                published.submission().submission().publishedRevisionId());
        assertThat(published.submission().submission().status()).isEqualTo("PUBLISHED");
        assertThat(published.publishedSong().artistLine())
                .isEqualTo("Raw text stays independent");
        assertThat(published.publishedSong().title()).isEqualTo("Reviewer corrected title");
        assertThat(count("song_artists", "song_id", songId)).isEqualTo(1);
        assertThat(count("song_categories", "song_id", songId)).isEqualTo(1);
        assertThat(count("song_tags", "song_id", songId)).isEqualTo(2);
        assertThat(count("assets", "song_revision_id", firstRevisionId)).isEqualTo(4);
        assertThat(countLocations(firstRevisionId)).isEqualTo(4);
        assertThat(singleString(
                        "SELECT status FROM tags WHERE id = :id", "id", pendingTagId))
                .isEqualTo("ACTIVE");
        assertThat(singleString(
                        "SELECT name FROM tags WHERE id = :id", "id", pendingTagId))
                .isEqualTo("Approved Review Tag");
        assertThat(singleString(
                        "SELECT match_source FROM submission_artists WHERE submission_id = :id",
                        "id",
                        submissionId))
                .isEqualTo("REVIEWER");
        assertThat(jdbcClient.sql("SELECT dirty_at IS NOT NULL FROM catalog_state WHERE id = 1")
                        .query(Boolean.class)
                        .single())
                .isTrue();

        long replacementId = insertSubmitted(
                SubmissionType.REPLACE_MEDIA,
                songId,
                "Reviewer corrected title",
                "Raw text stays independent",
                List.of(
                        new TestTag(activeTagId, "Published Tag", "MATCHED"),
                        new TestTag(pendingTagId, "Approved Review Tag", "MATCHED")),
                List.of("video"));
        reviewService.start(Long.toString(replacementId), reviewer);
        var replaced = reviewService.approve(
                Long.toString(replacementId),
                new ApproveSubmissionRequest("替换背景视频"),
                reviewer);
        long secondRevisionId = Long.parseLong(
                replaced.submission().submission().publishedRevisionId());

        List<SongRevisionView> revisions = songManagementService.revisions(Long.toString(songId));
        assertThat(revisions).hasSize(2);
        assertThat(revisions.getFirst().id()).isEqualTo(Long.toString(secondRevisionId));
        assertThat(revisions.getFirst().current()).isTrue();
        assertThat(revisions.getFirst().assets()).hasSize(4);
        assertThat(asset(revisions.getFirst(), "video").version()).isEqualTo(2);
        assertThat(asset(revisions.getFirst(), "video").locations().getFirst().uri())
                .contains("/replacement/");
        assertThat(asset(revisions.getFirst(), "vocal").version()).isEqualTo(1);
        assertThat(asset(revisions.getFirst(), "vocal").locations().getFirst().uri())
                .contains("/original/");
        assertThat(revisions.get(1).status()).isEqualTo("RETIRED");

        AuthenticatedUser admin = adminActor();
        songManagementService.activateRevision(
                Long.toString(songId), Long.toString(firstRevisionId), admin);
        List<SongRevisionView> rolledBack =
                songManagementService.revisions(Long.toString(songId));
        assertThat(rolledBack.stream()
                        .filter(SongRevisionView::current)
                        .map(SongRevisionView::id)
                        .toList())
                .containsExactly(Long.toString(firstRevisionId));
        assertThat(count("song_revisions", "song_id", songId)).isEqualTo(2);

        assertThat(songManagementService.hide(Long.toString(songId), admin).status())
                .isEqualTo("HIDDEN");
        assertThat(songManagementService.restore(Long.toString(songId), admin).status())
                .isEqualTo("PUBLISHED");
        assertThat(auditCount("SUBMISSION_APPROVED_PUBLISHED")).isEqualTo(2);
        assertThat(auditCount("SONG_REVISION_ACTIVATED")).isEqualTo(1);
        assertThat(auditCount("SONG_HIDDEN")).isEqualTo(1);
        assertThat(auditCount("SONG_RESTORED")).isEqualTo(1);
    }

    @Test
    void unifiedSongUpdateCanChangeMetadataAloneOrMetadataAndMediaTogether() {
        AuthenticatedUser reviewer = reviewerActor();
        long initialId = insertSubmitted(
                SubmissionType.NEW_SONG, null, "Original title", "Original artist line",
                List.of(new TestTag(activeTagId, "Published Tag", "MATCHED")),
                REQUIRED_MEDIA);
        reviewService.start(Long.toString(initialId), reviewer);
        var initial = reviewService.approve(
                Long.toString(initialId), new ApproveSubmissionRequest("首版发布"), reviewer);
        long songId = Long.parseLong(initial.submission().submission().resultSongId());
        String initialRevision = initial.submission().submission().publishedRevisionId();

        long metadataId = insertSubmitted(
                SubmissionType.UPDATE_SONG, songId, "Updated metadata", "Original artist line",
                List.of(new TestTag(activeTagId, "Published Tag", "MATCHED")),
                List.of());
        reviewService.start(Long.toString(metadataId), reviewer);
        var metadataOnly = reviewService.approve(
                Long.toString(metadataId), new ApproveSubmissionRequest("仅修改资料"), reviewer);
        assertThat(metadataOnly.publishedSong().title()).isEqualTo("Updated metadata");
        assertThat(metadataOnly.submission().submission().publishedRevisionId())
                .isEqualTo(initialRevision);
        assertThat(count("song_revisions", "song_id", songId)).isEqualTo(1);

        long combinedId = insertSubmitted(
                SubmissionType.UPDATE_SONG, songId, "Updated title and video",
                "Original artist line",
                List.of(new TestTag(activeTagId, "Published Tag", "MATCHED")),
                List.of("video"));
        reviewService.start(Long.toString(combinedId), reviewer);
        var combined = reviewService.approve(
                Long.toString(combinedId), new ApproveSubmissionRequest("资料与画面更新"), reviewer);
        assertThat(combined.publishedSong().title()).isEqualTo("Updated title and video");
        assertThat(combined.submission().submission().publishedRevisionId())
                .isNotEqualTo(initialRevision);
        assertThat(count("song_revisions", "song_id", songId)).isEqualTo(2);
        assertThat(songManagementService.revisions(Long.toString(songId)).getFirst().assets())
                .hasSize(4);
    }

    @Test
    void rollsBackEveryPublicationWriteWhenTagResolutionFails() {
        long pendingTagId = insertTag("Candidate tag", "PENDING");
        long submissionId = insertSubmitted(
                SubmissionType.NEW_SONG,
                null,
                "Must roll back",
                "Raw rollback artist",
                List.of(new TestTag(pendingTagId, "Candidate tag", "NEW_PENDING")),
                REQUIRED_MEDIA);
        AuthenticatedUser reviewer = reviewerActor();

        reviewService.start(Long.toString(submissionId), reviewer);
        reviewService.update(
                Long.toString(submissionId),
                reviewUpdate(
                        "Must roll back",
                        "Raw rollback artist",
                        List.of(new SubmissionTagInput(
                                Long.toString(pendingTagId),
                                "Published Tag",
                                SubmissionTagResolution.NEW_PENDING))),
                reviewer);

        assertThatThrownBy(() -> reviewService.approve(
                        Long.toString(submissionId),
                        new ApproveSubmissionRequest("不应成功"),
                        reviewer))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("review_tag_duplicate"));

        assertThat(jdbcClient.sql("SELECT count(*) FROM songs")
                        .query(Long.class)
                        .single())
                .isZero();
        assertThat(jdbcClient.sql("SELECT count(*) FROM song_stats")
                        .query(Long.class)
                        .single())
                .isZero();
        assertThat(singleString(
                        "SELECT status FROM submissions WHERE id = :id", "id", submissionId))
                .isEqualTo("REVIEWING");
        assertThat(jdbcClient.sql("""
                        SELECT result_song_id IS NULL AND published_revision_id IS NULL
                        FROM submissions WHERE id = :id
                        """)
                        .param("id", submissionId)
                        .query(Boolean.class)
                        .single())
                .isTrue();
        assertThat(singleString(
                        "SELECT status FROM tags WHERE id = :id", "id", pendingTagId))
                .isEqualTo("PENDING");
        assertThat(singleString(
                        "SELECT name FROM tags WHERE id = :id", "id", pendingTagId))
                .isEqualTo("Candidate tag");
        assertThat(count("review_actions", "submission_id", submissionId)).isEqualTo(2);
        assertThat(auditCount("SUBMISSION_APPROVED_PUBLISHED")).isZero();
    }

    @Test
    void blocksSongPublicationUntilEveryAssociatedArtistIsApproved() {
        long submissionId = insertSubmitted(
                SubmissionType.NEW_SONG,
                null,
                "Pending artist song",
                "Phase 6 Artist",
                List.of(new TestTag(activeTagId, "Published Tag", "MATCHED")),
                REQUIRED_MEDIA);
        jdbcClient.sql("UPDATE artists SET status = 'PENDING' WHERE id = :id")
                .param("id", artistId)
                .update();
        AuthenticatedUser reviewer = reviewerActor();

        reviewService.start(Long.toString(submissionId), reviewer);

        assertThatThrownBy(() -> reviewService.approve(
                        Long.toString(submissionId),
                        new ApproveSubmissionRequest("歌手尚未通过"),
                        reviewer))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("review_pending_artist"));

        assertThat(jdbcClient.sql("SELECT count(*) FROM songs")
                        .query(Long.class)
                        .single())
                .isZero();
        assertThat(singleString(
                        "SELECT status FROM submissions WHERE id = :id", "id", submissionId))
                .isEqualTo("REVIEWING");
    }

    private SubmissionReviewUpdateRequest reviewUpdate(
            String title,
            String artistLine,
            List<SubmissionTagInput> tags) {
        return new SubmissionReviewUpdateRequest(
                title,
                artistLine,
                Long.toString(artistId),
                "12ABEF",
                "审核员已核对",
                List.of(new SubmissionArtistInput(
                        Long.toString(artistId),
                        "creator",
                        true,
                        SubmissionMatchSource.REVIEWER,
                        null)),
                List.of(Long.toString(categoryId)),
                tags,
                List.of("phase six"));
    }

    private long insertSubmitted(
            SubmissionType type,
            Long targetSongId,
            String title,
            String artistLine,
            List<TestTag> tags,
            List<String> mediaTypes) {
        long submissionId = jdbcClient.sql("""
                INSERT INTO submissions (
                    submitter_id, target_song_id, type, title, artist_line,
                    primary_artist_id, cover_color, status, submitter_message,
                    submitted_at
                ) VALUES (
                    :submitterId, :targetSongId, :type, :title, :artistLine,
                    :artistId, '12ABEF', 'SUBMITTED', '请审核', CURRENT_TIMESTAMP
                )
                RETURNING id
                """)
                .param("submitterId", submitterId)
                .param("targetSongId", targetSongId)
                .param("type", type.name())
                .param("title", title)
                .param("artistLine", artistLine)
                .param("artistId", artistId)
                .query(Long.class)
                .single();
        jdbcClient.sql("""
                INSERT INTO submission_artists (
                    submission_id, artist_id, role, display, sort_order,
                    match_source, match_score
                ) VALUES (:submissionId, :artistId, 'creator', TRUE, 0, 'USER', NULL)
                """)
                .param("submissionId", submissionId)
                .param("artistId", artistId)
                .update();
        jdbcClient.sql("""
                INSERT INTO submission_categories (submission_id, category_id)
                VALUES (:submissionId, :categoryId)
                """)
                .param("submissionId", submissionId)
                .param("categoryId", categoryId)
                .update();
        for (int order = 0; order < tags.size(); order++) {
            TestTag tag = tags.get(order);
            jdbcClient.sql("""
                    INSERT INTO submission_tags (
                        submission_id, tag_id, submitted_text, resolution, sort_order
                    ) VALUES (
                        :submissionId, :tagId, :submittedText, :resolution, :sortOrder
                    )
                    """)
                    .param("submissionId", submissionId)
                    .param("tagId", tag.id())
                    .param("submittedText", tag.submittedText())
                    .param("resolution", tag.resolution())
                    .param("sortOrder", order)
                    .update();
        }
        jdbcClient.sql("""
                INSERT INTO submission_search_hints (submission_id, value, sort_order)
                VALUES (:submissionId, 'phase six', 0)
                """)
                .param("submissionId", submissionId)
                .update();
        for (int order = 0; order < mediaTypes.size(); order++) {
            String mediaType = mediaTypes.get(order);
            String group = type == SubmissionType.REPLACE_MEDIA ? "replacement" : "original";
            jdbcClient.sql("""
                    INSERT INTO submission_files (
                        submission_id, type, provider, uri, original_filename,
                        mime_type, size, sha256, state
                    ) VALUES (
                        :submissionId, :type, 'local', :uri, :filename,
                        :mimeType, 100, :sha256, 'READY'
                    )
                    """)
                    .param("submissionId", submissionId)
                    .param("type", mediaType)
                    .param("uri", "/media/" + group + "/" + submissionId + "/" + mediaType)
                    .param("filename", mediaType + extension(mediaType))
                    .param("mimeType", mimeType(mediaType))
                    .param("sha256", String.format("%064x", order + 1))
                    .update();
        }
        return submissionId;
    }

    private long insertArtist(String name) {
        return jdbcClient.sql("""
                INSERT INTO artists (name, normalized_name, type)
                VALUES (:name, :normalizedName, 'creator')
                RETURNING id
                """)
                .param("name", name)
                .param("normalizedName", SearchNormalizer.normalize(name))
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

    private long insertTag(String name, String status) {
        return jdbcClient.sql("""
                INSERT INTO tags (name, normalized_name, status)
                VALUES (:name, :normalizedName, :status)
                RETURNING id
                """)
                .param("name", name)
                .param("normalizedName", SearchNormalizer.normalize(name))
                .param("status", status)
                .query(Long.class)
                .single();
    }

    private long count(String table, String column, long id) {
        return jdbcClient.sql("SELECT count(*) FROM " + table + " WHERE " + column + " = :id")
                .param("id", id)
                .query(Long.class)
                .single();
    }

    private long countLocations(long revisionId) {
        return jdbcClient.sql("""
                SELECT count(*)
                FROM asset_locations location
                JOIN assets asset ON asset.id = location.asset_id
                WHERE asset.song_revision_id = :revisionId
                """)
                .param("revisionId", revisionId)
                .query(Long.class)
                .single();
    }

    private long auditCount(String action) {
        return jdbcClient.sql("SELECT count(*) FROM audit_logs WHERE action = :action")
                .param("action", action)
                .query(Long.class)
                .single();
    }

    private String singleString(String sql, String parameter, long value) {
        return jdbcClient.sql(sql)
                .param(parameter, value)
                .query(String.class)
                .single();
    }

    private SongRevisionView.AssetView asset(SongRevisionView revision, String type) {
        return revision.assets().stream()
                .filter(candidate -> candidate.type().equals(type))
                .findFirst()
                .orElseThrow();
    }

    private AuthenticatedUser reviewerActor() {
        return AuthenticatedUser.of(
                reviewerId, "reviewer", "审核者", Set.of(Role.REVIEWER));
    }

    private AuthenticatedUser adminActor() {
        return AuthenticatedUser.of(adminId, "admin", "管理员", Set.of(Role.ADMIN));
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

    private static String extension(String type) {
        return switch (type) {
            case "video" -> ".mp4";
            case "vocal", "inst" -> ".m4a";
            case "cover" -> ".png";
            case "krl" -> ".krl";
            default -> throw new IllegalArgumentException(type);
        };
    }

    private static String mimeType(String type) {
        return switch (type) {
            case "video" -> "video/mp4";
            case "vocal", "inst" -> "audio/mp4";
            case "cover" -> "image/png";
            case "krl" -> "application/json";
            default -> throw new IllegalArgumentException(type);
        };
    }

    private static String requiredProperty(String name) {
        String value = System.getProperty(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " is required by the migration-test profile");
        }
        return value;
    }

    private record TestTag(long id, String submittedText, String resolution) {}

    private record LoginSession(Cookie sessionCookie) {}
}
