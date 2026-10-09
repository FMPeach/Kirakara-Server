package org.kirakara.server.asset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.kirakara.server.common.api.ApiException;

class AssetStorageUnitTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void enforcesTypeSpecificMimeAndSizeRules() {
        AssetUploadPolicy policy = new AssetUploadPolicy();

        policy.validate(AssetType.video, "background.mp4", "video/mp4", 100);
        policy.validate(AssetType.vocal, "vocal.bin", "application/octet-stream", 100);
        policy.validate(AssetType.krl, "lyrics.krl", "application/json; charset=utf-8", 100);

        assertThatThrownBy(() -> policy.validate(
                        AssetType.cover, "cover.jpg", "audio/mpeg", 100))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("MIME");
        assertThatThrownBy(() -> policy.validate(
                        AssetType.video, "../video.mp4", "video/mp4", 100))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("路径");
        assertThatThrownBy(() -> policy.validate(
                        AssetType.cover,
                        "cover.png",
                        "image/png",
                        policy.maxSize(AssetType.cover) + 1))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("大小上限");
    }

    @Test
    void localAdapterStreamsToGeneratedPathAndComputesTrustedSha256() throws Exception {
        StorageProperties properties = new StorageProperties();
        properties.setLocalRoot(temporaryDirectory);
        LocalStorageAdapter adapter = new LocalStorageAdapter(properties);
        byte[] content = "trusted-local-content".getBytes(StandardCharsets.UTF_8);

        StoredObjectMetadata stored = adapter.write(
                "submissions/7/krl/test.krl",
                "application/json",
                content.length,
                new ByteArrayInputStream(content));

        assertThat(stored.size()).isEqualTo(content.length);
        assertThat(stored.sha256())
                .isEqualTo("19897290b842bdc49d3ae25e55962a2e59dd1692404628cd19367ac8c31b6cf2");
        assertThat(Files.readAllBytes(
                        temporaryDirectory.resolve("submissions/7/krl/test.krl")))
                .isEqualTo(content);
        assertThatThrownBy(() -> adapter.write(
                        "../escape.bin",
                        "application/octet-stream",
                        content.length,
                        new ByteArrayInputStream(content)))
                .isInstanceOf(java.io.IOException.class)
                .hasMessageContaining("超出");
    }

    @Test
    void localAdapterResumesIdempotentChunksAndRemovesPartialData() throws Exception {
        StorageProperties properties = new StorageProperties();
        properties.setLocalRoot(temporaryDirectory);
        LocalStorageAdapter adapter = new LocalStorageAdapter(properties);
        UUID uploadId = UUID.randomUUID();
        String objectKey = "submissions/8/video/chunked.mp4";
        byte[] content = "chunked-upload-content".getBytes(StandardCharsets.UTF_8);
        byte[] firstChunk = Arrays.copyOfRange(content, 0, 8);

        LocalUploadWriteResult first = adapter.writeChunk(
                uploadId,
                objectKey,
                "video/mp4",
                content.length,
                0,
                firstChunk.length,
                new ByteArrayInputStream(firstChunk));
        assertThat(first.uploadedBytes()).isEqualTo(firstChunk.length);
        assertThat(first.complete()).isFalse();

        LocalUploadWriteResult retried = adapter.writeChunk(
                uploadId,
                objectKey,
                "video/mp4",
                content.length,
                0,
                firstChunk.length,
                new ByteArrayInputStream(firstChunk));
        assertThat(retried.uploadedBytes()).isEqualTo(firstChunk.length);
        assertThatThrownBy(() -> adapter.writeChunk(
                        uploadId,
                        objectKey,
                        "video/mp4",
                        content.length,
                        firstChunk.length + 1,
                        1,
                        new ByteArrayInputStream(new byte[] {content[firstChunk.length]})))
                .isInstanceOf(UploadOffsetMismatchException.class)
                .hasMessageContaining(String.valueOf(firstChunk.length));

        byte[] remainder = Arrays.copyOfRange(content, firstChunk.length, content.length);
        LocalUploadWriteResult completed = adapter.writeChunk(
                uploadId,
                objectKey,
                "video/mp4",
                content.length,
                firstChunk.length,
                remainder.length,
                new ByteArrayInputStream(remainder));
        assertThat(completed.complete()).isTrue();
        assertThat(completed.uploadedBytes()).isEqualTo(content.length);
        assertThat(completed.metadata().sha256()).matches("[0-9a-f]{64}");
        assertThat(Files.readAllBytes(temporaryDirectory.resolve(objectKey))).isEqualTo(content);

        UUID abandonedId = UUID.randomUUID();
        adapter.writeChunk(
                abandonedId,
                "submissions/8/video/abandoned.mp4",
                "video/mp4",
                content.length,
                0,
                firstChunk.length,
                new ByteArrayInputStream(firstChunk));
        Path partial = temporaryDirectory.resolve(".upload-tmp").resolve(abandonedId + ".part");
        assertThat(partial).exists();
        adapter.delete(abandonedId, "submissions/8/video/abandoned.mp4");
        assertThat(partial).doesNotExist();
    }

    @Test
    void localAdapterFinalizesACompletePartialFileAfterRestart() throws Exception {
        StorageProperties properties = new StorageProperties();
        properties.setLocalRoot(temporaryDirectory);
        LocalStorageAdapter adapter = new LocalStorageAdapter(properties);
        UUID uploadId = UUID.randomUUID();
        String objectKey = "submissions/9/video/recovered.mp4";
        byte[] content = "complete-before-restart".getBytes(StandardCharsets.UTF_8);
        Path partial = temporaryDirectory.resolve(".upload-tmp").resolve(uploadId + ".part");
        Files.createDirectories(partial.getParent());
        Files.write(partial, content);

        StoredObjectMetadata recovered = adapter.recoverCompleted(
                uploadId, objectKey, "video/mp4", content.length);

        assertThat(recovered.size()).isEqualTo(content.length);
        assertThat(recovered.sha256()).matches("[0-9a-f]{64}");
        assertThat(partial).doesNotExist();
        assertThat(Files.readAllBytes(temporaryDirectory.resolve(objectKey))).isEqualTo(content);
    }

    @Test
    void s3CompatibleAdapterCreatesBackblazeStylePresignedPutWithoutNetworkCall() {
        StorageProperties properties = new StorageProperties();
        properties.getS3().setAccessKey("test-access-key");
        properties.getS3().setSecretKey("test-secret-key");
        S3CompatibleStorageAdapter adapter = new S3CompatibleStorageAdapter(properties);
        StorageSettings settings = new StorageSettings(
                StorageMode.S3,
                "https://song.example.test/",
                "/media/",
                "https://s3.us-east-005.backblazeb2.com",
                "us-east-005",
                "kirakara-test",
                "drafts/",
                "https://media.example.test/",
                true,
                Instant.now());

        PresignedUploadTarget target = adapter.prepare(
                settings,
                "drafts/submissions/1/video/test.mp4",
                "video/mp4",
                Duration.ofMinutes(10));

        assertThat(target.url())
                .startsWith("https://s3.us-east-005.backblazeb2.com/kirakara-test/")
                .contains("X-Amz-Algorithm=AWS4-HMAC-SHA256")
                .contains("X-Amz-Expires=600");
        assertThat(target.headers()).containsEntry("Content-Type", "video/mp4");
    }

    @Test
    void catalogBaseUrlMustBeAbsoluteHttpAndIsNormalized() {
        assertThat(PublicUriBuilder.normalizeAbsoluteBase(
                        "https://song.example.test/catalog",
                        "Base URL"))
                .isEqualTo("https://song.example.test/catalog/");
        assertThatThrownBy(() -> PublicUriBuilder.normalizeAbsoluteBase(
                        "/catalog/",
                        "Base URL"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("完整的 HTTP(S) 地址");
        assertThatThrownBy(() -> PublicUriBuilder.normalizeAbsoluteBase(
                        "ftp://song.example.test/",
                        "Base URL"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("只支持 HTTP 或 HTTPS");
    }

    @Test
    void rejectsExternalUrlsThatCouldReachLocalOrReservedNetworks() {
        ExternalHttpResourceInspector inspector = new ExternalHttpResourceInspector();

        assertThatThrownBy(() -> inspector.validatePublicUri("http://127.0.0.1/file.mp4"))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> inspector.validatePublicUri("https://192.168.1.2/file.mp4"))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> inspector.validatePublicUri("https://203.0.113.1/file.mp4"))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> inspector.validatePublicUri(
                        "https://8.8.8.8/file.mp4?signature=secret"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("查询参数");
        assertThat(inspector.validatePublicUri("https://8.8.8.8/file.mp4").getScheme())
                .isEqualTo("https");
    }

    @Test
    void objectKeysDoNotTrustUserPathsOrExposeOriginalNames() {
        UploadObjectKeyFactory factory = new UploadObjectKeyFactory();
        String key = factory.create("incoming", 42, AssetType.video, "My Song.MP4");

        assertThat(key)
                .startsWith("incoming/submissions/42/video/")
                .endsWith(".mp4")
                .doesNotContain("My Song");
        assertThatThrownBy(() -> UploadObjectKeyFactory.normalizePrefix("../escape"))
                .isInstanceOf(IllegalArgumentException.class);
    }

}
