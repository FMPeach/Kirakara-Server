package org.kirakara.server.asset;

import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties(prefix = "kirakara.storage")
public class StorageProperties {

    private Path localRoot = Path.of("var", "media");
    private DataSize localUploadChunkSize = DataSize.ofMegabytes(64);
    private Duration uploadSessionTtl = Duration.ofMinutes(30);
    private final S3Credentials s3 = new S3Credentials();

    public Path getLocalRoot() {
        return localRoot;
    }

    public void setLocalRoot(Path localRoot) {
        this.localRoot = localRoot;
    }

    public DataSize getLocalUploadChunkSize() {
        return localUploadChunkSize;
    }

    public void setLocalUploadChunkSize(DataSize localUploadChunkSize) {
        this.localUploadChunkSize = localUploadChunkSize;
    }

    public Duration getUploadSessionTtl() {
        return uploadSessionTtl;
    }

    public void setUploadSessionTtl(Duration uploadSessionTtl) {
        this.uploadSessionTtl = uploadSessionTtl;
    }

    public S3Credentials getS3() {
        return s3;
    }

    public static class S3Credentials {

        private String accessKey = "";
        private String secretKey = "";

        public String getAccessKey() {
            return accessKey;
        }

        public void setAccessKey(String accessKey) {
            this.accessKey = accessKey;
        }

        public String getSecretKey() {
            return secretKey;
        }

        public void setSecretKey(String secretKey) {
            this.secretKey = secretKey;
        }

        public boolean isConfigured() {
            return accessKey != null
                    && !accessKey.isBlank()
                    && secretKey != null
                    && !secretKey.isBlank();
        }
    }
}
