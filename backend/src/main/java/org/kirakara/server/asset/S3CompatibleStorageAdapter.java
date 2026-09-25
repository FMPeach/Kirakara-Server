package org.kirakara.server.asset;

import java.net.URI;
import java.time.Duration;
import java.util.Map;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

@Component
class S3CompatibleStorageAdapter {

    private final StorageProperties properties;

    S3CompatibleStorageAdapter(StorageProperties properties) {
        this.properties = properties;
    }

    PresignedUploadTarget prepare(
            StorageSettings settings,
            String objectKey,
            String mimeType,
            Duration duration) {
        PutObjectRequest put = PutObjectRequest.builder()
                .bucket(settings.s3Bucket())
                .key(objectKey)
                .contentType(mimeType)
                .build();
        PutObjectPresignRequest request = PutObjectPresignRequest.builder()
                .signatureDuration(duration)
                .putObjectRequest(put)
                .build();
        try (S3Presigner presigner = presigner(
                settings.s3Endpoint(),
                settings.s3Region(),
                settings.s3PathStyle())) {
            var signed = presigner.presignPutObject(request);
            return new PresignedUploadTarget(
                    signed.url().toExternalForm(), Map.of("Content-Type", mimeType));
        }
    }

    StoredObjectMetadata head(UploadSession session) {
        try (S3Client client = client(session)) {
            HeadObjectResponse response = client.headObject(HeadObjectRequest.builder()
                    .bucket(session.s3Bucket())
                    .key(session.objectKey())
                    .build());
            String mimeType = response.contentType() == null
                    ? session.mimeType()
                    : response.contentType();
            return new StoredObjectMetadata(response.contentLength(), mimeType, null);
        }
    }

    void delete(ManagedStorageObject object) {
        try (S3Client client = client(object)) {
            client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(object.s3Bucket())
                    .key(object.objectKey())
                    .build());
        }
    }

    private S3Presigner presigner(String endpoint, String region, boolean pathStyle) {
        return S3Presigner.builder()
                .endpointOverride(URI.create(endpoint))
                .region(Region.of(region))
                .credentialsProvider(credentials())
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(pathStyle)
                        .build())
                .build();
    }

    private S3Client client(UploadSession session) {
        return S3Client.builder()
                .endpointOverride(URI.create(session.s3Endpoint()))
                .region(Region.of(session.s3Region()))
                .credentialsProvider(credentials())
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(Boolean.TRUE.equals(session.s3PathStyle()))
                        .build())
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .build();
    }

    private S3Client client(ManagedStorageObject object) {
        return S3Client.builder()
                .endpointOverride(URI.create(object.s3Endpoint()))
                .region(Region.of(object.s3Region()))
                .credentialsProvider(credentials())
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(Boolean.TRUE.equals(object.s3PathStyle()))
                        .build())
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .build();
    }

    private StaticCredentialsProvider credentials() {
        return StaticCredentialsProvider.create(AwsBasicCredentials.create(
                properties.getS3().getAccessKey(), properties.getS3().getSecretKey()));
    }
}
