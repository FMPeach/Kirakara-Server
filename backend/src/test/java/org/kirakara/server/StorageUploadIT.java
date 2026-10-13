package org.kirakara.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.kirakara.server.asset.AssetType;
import org.kirakara.server.asset.ConfirmUploadRequest;
import org.kirakara.server.asset.DraftUploadCleanupWorker;
import org.kirakara.server.asset.PrepareUploadRequest;
import org.kirakara.server.asset.RegisterExternalResourceRequest;
import org.kirakara.server.asset.StorageMode;
import org.kirakara.server.asset.StorageSettingsUpdateRequest;
import org.kirakara.server.auth.LoginRequest;
import org.kirakara.server.auth.Role;
import org.kirakara.server.auth.UserAdminService;
import org.kirakara.server.submission.SubmissionCreateRequest;
import org.kirakara.server.submission.SubmissionDraftRequest;
import org.kirakara.server.submission.SubmissionType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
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
    "kirakara.security.cookie-secure=false",
    "kirakara.storage.s3.access-key=phase5-test-key",
    "kirakara.storage.s3.secret-key=phase5-test-secret"
})
class StorageUploadIT {

    private static final String PASSWORD = "phase5-test-password";
    private static final Path LOCAL_ROOT = Path.of(
            "target", "phase5-media-" + UUID.randomUUID()).toAbsolutePath();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> requiredProperty("test.database.url"));
        registry.add("spring.datasource.username", () ->
                requiredProperty("test.database.username"));
        registry.add("spring.datasource.password", () ->
                System.getProperty("test.database.password", ""));
        registry.add("kirakara.storage.local-root", LOCAL_ROOT::toString);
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
    private DraftUploadCleanupWorker draftUploadCleanupWorker;

    private MockMvc mockMvc;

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
                UPDATE storage_settings
                SET active_mode = 'LOCAL',
                    public_base_uri = 'http://localhost:7392/',
                    local_public_base_uri = '/media/',
                    s3_endpoint = NULL,
                    s3_region = NULL,
                    s3_bucket = NULL,
                    s3_key_prefix = '',
                    s3_public_base_uri = NULL,
                    s3_path_style = TRUE,
                    updated_by = NULL,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = 1
                """).update();
        jdbcClient.sql("""
                UPDATE catalog_state
                SET dirty_at = NULL,
                    last_published_at = NULL,
                    last_error = NULL
                WHERE id = 1
                """).update();
        userAdminService.createAccount("submitter", "投稿者", PASSWORD, Set.of(Role.SUBMITTER));
        userAdminService.createAccount("other", "其他投稿者", PASSWORD, Set.of(Role.SUBMITTER));
        userAdminService.createAccount("admin", "管理员", PASSWORD, Set.of(Role.ADMIN));
    }

    @Test
    void streamsLocalUploadsComputesHashesAndCompletesSubmissionResources() throws Exception {
        LoginSession submitter = login("submitter");
        Cookie csrf = csrf(submitter.sessionCookie());
        String submissionId = createDraft(submitter.sessionCookie(), csrf);
        saveMetadata(submissionId, submitter.sessionCookie(), csrf);

        uploadLocal(submissionId, AssetType.video, "background.mp4", "video/mp4",
                "fake-video".getBytes(StandardCharsets.UTF_8), submitter, csrf);
        uploadLocal(submissionId, AssetType.vocal, "vocal.m4a", "audio/mp4",
                "fake-vocal".getBytes(StandardCharsets.UTF_8), submitter, csrf);
        uploadLocal(submissionId, AssetType.inst, "inst.m4a", "audio/mp4",
                "fake-inst".getBytes(StandardCharsets.UTF_8), submitter, csrf);
        JsonNode krl = uploadLocal(
                submissionId,
                AssetType.krl,
                "lyrics.krl",
                "application/json",
                "{\"version\":1}".getBytes(StandardCharsets.UTF_8),
                submitter,
                csrf);

        assertThat(krl.get("provider").asString()).isEqualTo("local");
        assertThat(krl.get("uri").asString())
                .startsWith("/media/submissions/" + submissionId + "/krl/");
        assertThat(krl.get("sha256").asString())
                .matches("[0-9a-f]{64}")
                .isNotEqualTo("0".repeat(64));
        assertThat(krl.get("mimeType").asString()).isEqualTo("application/json");

        String objectKey = krl.get("uri").asString().substring("/media/".length());
        assertThat(Files.readAllBytes(LOCAL_ROOT.resolve(objectKey)))
                .isEqualTo("{\"version\":1}".getBytes(StandardCharsets.UTF_8));

        String reviewMediaUri = krl.get("uri").asString()
                .replaceFirst("^/media/", "/api/manage/media/");
        mockMvc.perform(get(reviewMediaUri))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get(reviewMediaUri)
                        .cookie(submitter.sessionCookie()))
                .andExpect(status().isForbidden());

        LoginSession reviewer = login("admin");
        mockMvc.perform(get(reviewMediaUri)
                        .cookie(reviewer.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(content().bytes("{\"version\":1}".getBytes(StandardCharsets.UTF_8)));
        mockMvc.perform(get(reviewMediaUri)
                        .cookie(reviewer.sessionCookie())
                        .header(HttpHeaders.RANGE, "bytes=0-6"))
                .andExpect(status().isPartialContent())
                .andExpect(content().bytes("{\"versi".getBytes(StandardCharsets.UTF_8)));

        mockMvc.perform(get("/api/manage/submissions/{id}", submissionId)
                        .cookie(submitter.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.files.length()").value(4))
                .andExpect(jsonPath("$.validation.missingResourceTypes.length()").value(0))
                .andExpect(jsonPath("$.validation.validForSubmit").value(true));

        mockMvc.perform(post("/api/manage/submissions/{id}/submit", submissionId)
                        .cookie(submitter.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submission.status").value("SUBMITTED"));

        assertThat(jdbcClient.sql("""
                        SELECT count(*) FROM submission_files
                        WHERE submission_id = :submissionId
                          AND state = 'READY'
                          AND sha256 IS NOT NULL
                          AND sha256 <> repeat('0', 64)
                        """)
                .param("submissionId", Long.parseLong(submissionId))
                .query(Long.class)
                .single()).isEqualTo(4);
    }

    @Test
    void keepsTheSelectedSourceFilenameWhileUsingThePreparedContainerExtension() throws Exception {
        LoginSession submitter = login("submitter");
        Cookie csrf = csrf(submitter.sessionCookie());
        String submissionId = createDraft(submitter.sessionCookie(), csrf);
        JsonNode uploaded = uploadLocal(
                submissionId,
                AssetType.vocal,
                "original-vocal.aac",
                "prepared-vocal.m4a",
                "audio/mp4",
                "remuxed-audio".getBytes(StandardCharsets.UTF_8),
                submitter,
                csrf);

        assertThat(uploaded.get("originalFilename").asString())
                .isEqualTo("original-vocal.aac");
        assertThat(uploaded.get("uri").asString()).endsWith(".m4a");
    }

    @Test
    void resumesLocalUploadChunksAndReportsAuthoritativeOffset() throws Exception {
        LoginSession submitter = login("submitter");
        Cookie csrf = csrf(submitter.sessionCookie());
        String submissionId = createDraft(submitter.sessionCookie(), csrf);
        byte[] body = "resumable-video-content".getBytes(StandardCharsets.UTF_8);
        JsonNode prepared = objectMapper.readTree(postJson(
                "/api/manage/uploads/prepare",
                new PrepareUploadRequest(
                        submissionId,
                        AssetType.video,
                        "resumable.mp4",
                        "video/mp4",
                        (long) body.length),
                submitter.sessionCookie(),
                csrf));
        String uploadUrl = prepared.get("uploadUrl").asString();
        UUID uploadId = UUID.fromString(prepared.get("uploadId").asString());
        assertThat(prepared.get("transferMode").asString()).isEqualTo("CHUNKED");
        assertThat(prepared.get("chunkSize").asLong()).isEqualTo(64L * 1024 * 1024);
        jdbcClient.sql("""
                        UPDATE upload_sessions
                        SET expires_at = CURRENT_TIMESTAMP + INTERVAL '1 minute'
                        WHERE id = :uploadId
                        """)
                .param("uploadId", uploadId)
                .update();

        byte[] first = Arrays.copyOfRange(body, 0, 8);
        mockMvc.perform(put(uploadUrl)
                        .cookie(submitter.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .header(HttpHeaders.CONTENT_RANGE, "bytes 0-7/" + body.length)
                        .contentType("video/mp4")
                        .content(first))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Upload-Offset", "8"))
                .andExpect(header().string("Upload-Complete", "false"));
        assertThat(jdbcClient.sql("""
                        SELECT expires_at > CURRENT_TIMESTAMP + INTERVAL '20 minutes'
                        FROM upload_sessions
                        WHERE id = :uploadId
                        """)
                .param("uploadId", uploadId)
                .query(Boolean.class)
                .single()).isTrue();

        mockMvc.perform(head(uploadUrl).cookie(submitter.sessionCookie()))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Upload-Offset", "8"))
                .andExpect(header().string("Upload-Length", String.valueOf(body.length)));

        mockMvc.perform(put(uploadUrl)
                        .cookie(submitter.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .header(HttpHeaders.CONTENT_RANGE, "bytes 0-7/" + body.length)
                        .contentType("video/mp4")
                        .content(first))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Upload-Offset", "8"));

        mockMvc.perform(put(uploadUrl)
                        .cookie(submitter.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .header(HttpHeaders.CONTENT_RANGE, "bytes 9-9/" + body.length)
                        .contentType("video/mp4")
                        .content(new byte[] {body[9]}))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("upload_offset_mismatch"));

        byte[] remainder = Arrays.copyOfRange(body, 8, body.length);
        mockMvc.perform(put(uploadUrl)
                        .cookie(submitter.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .header(HttpHeaders.CONTENT_RANGE,
                                "bytes 8-" + (body.length - 1) + "/" + body.length)
                        .contentType("video/mp4")
                        .content(remainder))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Upload-Offset", String.valueOf(body.length)))
                .andExpect(header().string("Upload-Complete", "true"));

        JsonNode confirmed = objectMapper.readTree(postJson(
                "/api/manage/uploads/confirm",
                new ConfirmUploadRequest(uploadId),
                submitter.sessionCookie(),
                csrf));
        assertThat(Files.readAllBytes(localPath(confirmed))).isEqualTo(body);
        assertThat(uploadState(uploadId)).isEqualTo("CONFIRMED");
    }

    @Test
    void deletedDraftCleanupRemovesIncompleteLocalChunks() throws Exception {
        LoginSession submitter = login("submitter");
        Cookie csrf = csrf(submitter.sessionCookie());
        String submissionId = createDraft(submitter.sessionCookie(), csrf);
        byte[] body = "unfinished-upload".getBytes(StandardCharsets.UTF_8);
        JsonNode prepared = objectMapper.readTree(postJson(
                "/api/manage/uploads/prepare",
                new PrepareUploadRequest(
                        submissionId,
                        AssetType.video,
                        "unfinished.mp4",
                        "video/mp4",
                        (long) body.length),
                submitter.sessionCookie(),
                csrf));
        UUID uploadId = UUID.fromString(prepared.get("uploadId").asString());
        byte[] first = Arrays.copyOfRange(body, 0, 5);
        mockMvc.perform(put(prepared.get("uploadUrl").asString())
                        .cookie(submitter.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .header(HttpHeaders.CONTENT_RANGE, "bytes 0-4/" + body.length)
                        .contentType("video/mp4")
                        .content(first))
                .andExpect(status().isNoContent());
        Path partial = LOCAL_ROOT.resolve(".upload-tmp").resolve(uploadId + ".part");
        assertThat(partial).exists();

        mockMvc.perform(delete("/api/manage/submissions/{id}", submissionId)
                        .cookie(submitter.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isNoContent());
        makeCleanupDue(submissionId);

        assertThat(draftUploadCleanupWorker.purgeDueUploads()).isEqualTo(1);
        assertThat(partial).doesNotExist();
        assertThat(uploadState(uploadId)).isEqualTo("DELETED");
        assertThat(cleanupState(uploadId)).isEqualTo("PURGED");
    }

    @Test
    void letsSubmitterPrepareAReplacementForTheirOwnSongEditWorkOrder() throws Exception {
        long songId = jdbcClient.sql("""
                INSERT INTO songs (title, artist_line, cover_color, status)
                VALUES ('Existing song', 'Existing artist', '78909C', 'PUBLISHED')
                RETURNING id
                """)
                .query(Long.class)
                .single();
        LoginSession submitter = login("submitter");
        Cookie csrf = csrf(submitter.sessionCookie());
        String opened = postJson(
                "/api/manage/submissions/song/" + songId + "/edit",
                null,
                submitter.sessionCookie(),
                csrf);
        JsonNode openedJson = objectMapper.readTree(opened);
        String submissionId = openedJson.get("submission").get("id").asString();
        assertThat(openedJson.get("submission").get("type").asString())
                .isEqualTo("UPDATE_SONG");

        PrepareUploadRequest replacement = new PrepareUploadRequest(
                submissionId,
                AssetType.video,
                "replacement.mp4",
                "video/mp4",
                1234L);
        mockMvc.perform(post("/api/manage/uploads/prepare")
                        .cookie(submitter.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(replacement)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assetType").value("video"))
                .andExpect(jsonPath("$.provider").value("local"));
    }

    @Test
    void purgesDeletedDraftUploadsWithoutTouchingPublishedSongMedia() throws Exception {
        LoginSession submitter = login("submitter");
        Cookie csrf = csrf(submitter.sessionCookie());

        long songId = insertSong("Published song");
        String sourceSubmissionId = createDraft(submitter.sessionCookie(), csrf);
        JsonNode sourceFile = uploadLocal(
                sourceSubmissionId,
                AssetType.vocal,
                "published-vocal.m4a",
                "audio/mp4",
                "published-vocal".getBytes(StandardCharsets.UTF_8),
                submitter,
                csrf);
        UUID sourceUploadId = uploadId(sourceSubmissionId, AssetType.vocal);
        long revisionId = publishAsset(
                songId, Long.parseLong(sourceSubmissionId), sourceFile, sourceUploadId);

        String opened = postJson(
                "/api/manage/submissions/song/" + songId + "/edit",
                null,
                submitter.sessionCookie(),
                csrf);
        String editSubmissionId = objectMapper.readTree(opened)
                .get("submission").get("id").asString();
        JsonNode replacementFile = uploadLocal(
                editSubmissionId,
                AssetType.video,
                "replacement.mp4",
                "video/mp4",
                "draft-replacement".getBytes(StandardCharsets.UTF_8),
                submitter,
                csrf);
        UUID replacementUploadId = uploadId(editSubmissionId, AssetType.video);
        Path sourcePath = localPath(sourceFile);
        Path replacementPath = localPath(replacementFile);

        mockMvc.perform(delete("/api/manage/submissions/{id}", editSubmissionId)
                        .cookie(submitter.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isNoContent());
        makeCleanupDue(editSubmissionId);

        assertThat(draftUploadCleanupWorker.purgeDueUploads()).isEqualTo(1);
        assertThat(Files.exists(replacementPath)).isFalse();
        assertThat(uploadState(replacementUploadId)).isEqualTo("DELETED");
        assertThat(cleanupState(replacementUploadId)).isEqualTo("PURGED");

        assertThat(Files.exists(sourcePath)).isTrue();
        assertThat(uploadState(sourceUploadId)).isEqualTo("CONFIRMED");
        assertThat(jdbcClient.sql("SELECT status FROM songs WHERE id = :songId")
                .param("songId", songId)
                .query(String.class)
                .single()).isEqualTo("PUBLISHED");
        assertThat(jdbcClient.sql("""
                        SELECT count(*)
                        FROM asset_locations location
                        JOIN assets asset ON asset.id = location.asset_id
                        WHERE asset.song_revision_id = :revisionId
                          AND location.enabled
                        """)
                .param("revisionId", revisionId)
                .query(Long.class)
                .single()).isEqualTo(1);
    }

    @Test
    void protectsDeletedDraftUploadWhenCatalogStillReferencesItsUri() throws Exception {
        LoginSession submitter = login("submitter");
        Cookie csrf = csrf(submitter.sessionCookie());
        String submissionId = createDraft(submitter.sessionCookie(), csrf);
        JsonNode uploadedFile = uploadLocal(
                submissionId,
                AssetType.video,
                "catalog-video.mp4",
                "video/mp4",
                "catalog-video".getBytes(StandardCharsets.UTF_8),
                submitter,
                csrf);
        UUID uploadId = uploadId(submissionId, AssetType.video);
        Path uploadedPath = localPath(uploadedFile);

        long songId = insertSong("Protected song");
        publishAsset(songId, null, uploadedFile, null);
        mockMvc.perform(delete("/api/manage/submissions/{id}", submissionId)
                        .cookie(submitter.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isNoContent());
        makeCleanupDue(submissionId);

        assertThat(draftUploadCleanupWorker.purgeDueUploads()).isZero();
        assertThat(Files.exists(uploadedPath)).isTrue();
        assertThat(uploadState(uploadId)).isEqualTo("CONFIRMED");
        assertThat(cleanupState(uploadId)).isEqualTo("PROTECTED");
        assertThat(jdbcClient.sql("""
                        SELECT last_error
                        FROM draft_upload_cleanup_requests
                        WHERE upload_session_id = :uploadId
                        """)
                .param("uploadId", uploadId)
                .query(String.class)
                .single()).contains("曲库");
    }

    @Test
    void letsOnlyAdministratorsConfigureS3AndProducesDirectPresignedPut() throws Exception {
        LoginSession submitter = login("submitter");
        Cookie submitterCsrf = csrf(submitter.sessionCookie());
        String submissionId = createDraft(submitter.sessionCookie(), submitterCsrf);

        mockMvc.perform(get("/api/manage/storage/status")
                        .cookie(submitter.sessionCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeMode").value("LOCAL"))
                .andExpect(jsonPath("$.ready").value(true));
        mockMvc.perform(get("/api/manage/storage/settings")
                        .cookie(submitter.sessionCookie()))
                .andExpect(status().isForbidden());

        LoginSession admin = login("admin");
        Cookie adminCsrf = csrf(admin.sessionCookie());
        StorageSettingsUpdateRequest incomplete = new StorageSettingsUpdateRequest(
                StorageMode.S3,
                "https://song.example.test/",
                "/media/",
                "https://s3.us-east-005.backblazeb2.com",
                "us-east-005",
                null,
                "incoming",
                null,
                true);
        mockMvc.perform(put("/api/manage/storage/settings")
                        .cookie(admin.sessionCookie(), adminCsrf)
                        .header("X-XSRF-TOKEN", adminCsrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(incomplete)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("storage_not_ready"));
        assertThat(catalogIsDirty()).isFalse();

        StorageSettingsUpdateRequest configured = new StorageSettingsUpdateRequest(
                StorageMode.S3,
                "https://song.example.test/",
                "/media/",
                "https://s3.us-east-005.backblazeb2.com",
                "us-east-005",
                "kirakara-test",
                "incoming",
                "https://media.example.test/",
                true);
        mockMvc.perform(put("/api/manage/storage/settings")
                        .cookie(admin.sessionCookie(), adminCsrf)
                        .header("X-XSRF-TOKEN", adminCsrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(configured)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeMode").value("S3"))
                .andExpect(jsonPath("$.publicBaseUri")
                        .value("https://song.example.test/"))
                .andExpect(jsonPath("$.s3CredentialsConfigured").value(true))
                .andExpect(jsonPath("$.activeReady").value(true))
                .andExpect(jsonPath("$.secretKey").doesNotExist())
                .andExpect(jsonPath("$.accessKey").doesNotExist());
        assertThat(catalogIsDirty()).isTrue();

        PrepareUploadRequest request = new PrepareUploadRequest(
                submissionId,
                AssetType.video,
                "background.mp4",
                "video/mp4",
                1234L);
        mockMvc.perform(post("/api/manage/uploads/prepare")
                        .cookie(submitter.sessionCookie(), submitterCsrf)
                        .header("X-XSRF-TOKEN", submitterCsrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provider").value("s3"))
                .andExpect(jsonPath("$.method").value("PUT"))
                .andExpect(jsonPath("$.uploadUrl")
                        .value(org.hamcrest.Matchers.containsString(
                                "s3.us-east-005.backblazeb2.com/kirakara-test/incoming/")))
                .andExpect(jsonPath("$.uploadUrl")
                        .value(org.hamcrest.Matchers.containsString("X-Amz-Signature")));
    }

    @Test
    void isolatesUploadSessionsAndRejectsUnsafeOrMismatchedResources() throws Exception {
        LoginSession submitter = login("submitter");
        Cookie submitterCsrf = csrf(submitter.sessionCookie());
        String submissionId = createDraft(submitter.sessionCookie(), submitterCsrf);
        byte[] body = "cover".getBytes(StandardCharsets.UTF_8);
        PrepareUploadRequest prepare = new PrepareUploadRequest(
                submissionId,
                AssetType.cover,
                "cover.jpg",
                "image/jpeg",
                (long) body.length);
        String prepared = postJson(
                "/api/manage/uploads/prepare",
                prepare,
                submitter.sessionCookie(),
                submitterCsrf);
        JsonNode preparedJson = objectMapper.readTree(prepared);

        LoginSession other = login("other");
        Cookie otherCsrf = csrf(other.sessionCookie());
        mockMvc.perform(put(preparedJson.get("uploadUrl").asString())
                        .cookie(other.sessionCookie(), otherCsrf)
                        .header("X-XSRF-TOKEN", otherCsrf.getValue())
                        .contentType("image/jpeg")
                        .content(body))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("upload_not_found"));

        PrepareUploadRequest wrongMime = new PrepareUploadRequest(
                submissionId,
                AssetType.cover,
                "cover.jpg",
                "audio/mpeg",
                (long) body.length);
        mockMvc.perform(post("/api/manage/uploads/prepare")
                        .cookie(submitter.sessionCookie(), submitterCsrf)
                        .header("X-XSRF-TOKEN", submitterCsrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wrongMime)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_asset"));

        RegisterExternalResourceRequest unsafe = new RegisterExternalResourceRequest(
                submissionId,
                AssetType.video,
                "http://127.0.0.1/private.mp4",
                "private.mp4");
        mockMvc.perform(post("/api/manage/assets/register-external")
                        .cookie(submitter.sessionCookie(), submitterCsrf)
                        .header("X-XSRF-TOKEN", submitterCsrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(unsafe)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_external_resource"));
    }

    private JsonNode uploadLocal(
            String submissionId,
            AssetType type,
            String filename,
            String mimeType,
            byte[] body,
            LoginSession login,
            Cookie csrf) throws Exception {
        return uploadLocal(
                submissionId,
                type,
                filename,
                filename,
                mimeType,
                body,
                login,
                csrf);
    }

    private JsonNode uploadLocal(
            String submissionId,
            AssetType type,
            String originalFilename,
            String uploadFilename,
            String mimeType,
            byte[] body,
            LoginSession login,
            Cookie csrf) throws Exception {
        PrepareUploadRequest prepare = new PrepareUploadRequest(
                submissionId,
                type,
                originalFilename,
                uploadFilename,
                mimeType,
                (long) body.length);
        JsonNode prepared = objectMapper.readTree(postJson(
                "/api/manage/uploads/prepare",
                prepare,
                login.sessionCookie(),
                csrf));
        assertThat(prepared.get("provider").asString()).isEqualTo("local");
        assertThat(prepared.get("transferMode").asString()).isEqualTo("CHUNKED");
        mockMvc.perform(put(prepared.get("uploadUrl").asString())
                        .cookie(login.sessionCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .header(HttpHeaders.CONTENT_RANGE,
                                "bytes 0-" + (body.length - 1) + "/" + body.length)
                        .contentType(mimeType)
                        .content(body))
                .andExpect(status().isNoContent());

        ConfirmUploadRequest confirm = new ConfirmUploadRequest(
                UUID.fromString(prepared.get("uploadId").asString()));
        String confirmed = postJson(
                "/api/manage/uploads/confirm",
                confirm,
                login.sessionCookie(),
                csrf);
        return objectMapper.readTree(confirmed);
    }

    private long insertSong(String title) {
        return jdbcClient.sql("""
                INSERT INTO songs (title, artist_line, cover_color, status)
                VALUES (:title, 'Test Artist', '78909C', 'PUBLISHED')
                RETURNING id
                """)
                .param("title", title)
                .query(Long.class)
                .single();
    }

    private long publishAsset(
            long songId,
            Long sourceSubmissionId,
            JsonNode file,
            UUID uploadSessionId) {
        long revisionId = jdbcClient.sql("""
                INSERT INTO song_revisions (
                    song_id, revision_number, status, source_submission_id, published_at
                ) VALUES (
                    :songId, 1, 'PUBLISHED', :sourceSubmissionId, CURRENT_TIMESTAMP
                )
                RETURNING id
                """)
                .param("songId", songId)
                .param("sourceSubmissionId", sourceSubmissionId)
                .query(Long.class)
                .single();
        long assetId = jdbcClient.sql("""
                INSERT INTO assets (
                    song_revision_id, type, version, mime_type, size, sha256, state
                ) VALUES (
                    :revisionId, :type, 1, :mimeType, :size, :sha256, 'READY'
                )
                RETURNING id
                """)
                .param("revisionId", revisionId)
                .param("type", file.get("type").asString())
                .param("mimeType", file.get("mimeType").asString())
                .param("size", file.get("size").asLong())
                .param("sha256", file.get("sha256").asString())
                .query(Long.class)
                .single();
        jdbcClient.sql("""
                INSERT INTO asset_locations (
                    asset_id, provider, uri, priority, enabled, upload_session_id
                ) VALUES (
                    :assetId, :provider, :uri, 0, TRUE, :uploadSessionId
                )
                """)
                .param("assetId", assetId)
                .param("provider", file.get("provider").asString())
                .param("uri", file.get("uri").asString())
                .param("uploadSessionId", uploadSessionId)
                .update();
        jdbcClient.sql("""
                UPDATE songs
                SET current_revision_id = :revisionId
                WHERE id = :songId
                """)
                .param("revisionId", revisionId)
                .param("songId", songId)
                .update();
        if (sourceSubmissionId != null) {
            jdbcClient.sql("""
                    UPDATE submissions
                    SET status = 'PUBLISHED', result_song_id = :songId,
                        published_revision_id = :revisionId
                    WHERE id = :submissionId
                    """)
                    .param("songId", songId)
                    .param("revisionId", revisionId)
                    .param("submissionId", sourceSubmissionId)
                    .update();
        }
        return revisionId;
    }

    private UUID uploadId(String submissionId, AssetType type) {
        return jdbcClient.sql("""
                SELECT id
                FROM upload_sessions
                WHERE submission_id = :submissionId AND asset_type = :assetType
                ORDER BY created_at DESC
                LIMIT 1
                """)
                .param("submissionId", Long.parseLong(submissionId))
                .param("assetType", type.name())
                .query(UUID.class)
                .single();
    }

    private Path localPath(JsonNode file) {
        String uri = file.get("uri").asString();
        return LOCAL_ROOT.resolve(uri.substring("/media/".length()));
    }

    private void makeCleanupDue(String submissionId) {
        jdbcClient.sql("""
                UPDATE submissions
                SET deleted_at = CURRENT_TIMESTAMP - INTERVAL '4 days'
                WHERE id = :submissionId
                """)
                .param("submissionId", Long.parseLong(submissionId))
                .update();
        jdbcClient.sql("""
                UPDATE upload_sessions
                SET expires_at = CURRENT_TIMESTAMP - INTERVAL '4 days'
                WHERE submission_id = :submissionId
                """)
                .param("submissionId", Long.parseLong(submissionId))
                .update();
    }

    private String uploadState(UUID uploadId) {
        return jdbcClient.sql("SELECT state FROM upload_sessions WHERE id = :uploadId")
                .param("uploadId", uploadId)
                .query(String.class)
                .single();
    }

    private String cleanupState(UUID uploadId) {
        return jdbcClient.sql("""
                SELECT state
                FROM draft_upload_cleanup_requests
                WHERE upload_session_id = :uploadId
                """)
                .param("uploadId", uploadId)
                .query(String.class)
                .single();
    }

    private boolean catalogIsDirty() {
        return jdbcClient.sql("SELECT dirty_at IS NOT NULL FROM catalog_state WHERE id = 1")
                .query(Boolean.class)
                .single();
    }

    private String createDraft(Cookie session, Cookie csrf) throws Exception {
        String created = postJson(
                "/api/manage/submissions",
                new SubmissionCreateRequest(SubmissionType.NEW_SONG, null),
                session,
                csrf);
        return objectMapper.readTree(created).get("submission").get("id").asString();
    }

    private void saveMetadata(String submissionId, Cookie session, Cookie csrf) throws Exception {
        SubmissionDraftRequest draft = new SubmissionDraftRequest(
                "Phase 5 upload test",
                "Test Artist",
                null,
                "123ABC",
                null,
                List.of(),
                List.of(),
                List.of(),
                List.of());
        mockMvc.perform(patch("/api/manage/submissions/{id}", submissionId)
                        .cookie(session, csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(draft)))
                .andExpect(status().isOk());
    }

    private String postJson(String path, Object body, Cookie session, Cookie csrf)
            throws Exception {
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
