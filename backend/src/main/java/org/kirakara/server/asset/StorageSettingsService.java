package org.kirakara.server.asset;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.kirakara.server.audit.AuditLogService;
import org.kirakara.server.auth.AuthenticatedUser;
import org.kirakara.server.common.api.ApiException;
import org.kirakara.server.publication.CatalogStateRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StorageSettingsService {

    private final StorageSettingsRepository repository;
    private final StorageProperties properties;
    private final AuditLogService auditLogService;
    private final CatalogStateRepository catalogStateRepository;

    public StorageSettingsService(
            StorageSettingsRepository repository,
            StorageProperties properties,
            AuditLogService auditLogService,
            CatalogStateRepository catalogStateRepository) {
        this.repository = repository;
        this.properties = properties;
        this.auditLogService = auditLogService;
        this.catalogStateRepository = catalogStateRepository;
    }

    @Transactional(readOnly = true)
    public StorageSettingsView getSettings() {
        return toView(repository.get());
    }

    @Transactional(readOnly = true)
    public StorageStatusView getStatus() {
        StorageSettings settings = repository.get();
        List<String> issues = issues(settings);
        return new StorageStatusView(
                settings.activeMode(),
                settings.activeMode() == StorageMode.LOCAL ? "local" : "s3",
                issues.isEmpty(),
                issues);
    }

    @Transactional
    public StorageSettingsView update(
            StorageSettingsUpdateRequest request, AuthenticatedUser actor) {
        StorageSettings current = repository.get();
        String catalogBase = PublicUriBuilder.normalizeAbsoluteBase(
                request.publicBaseUri(),
                "公开 Base URL");
        String localBase = PublicUriBuilder.normalizeBase(
                defaultIfBlank(request.localPublicBaseUri(), "/media/"),
                "本机公开访问前缀");
        String endpoint = cleanNullable(request.s3Endpoint());
        String region = cleanNullable(request.s3Region());
        String bucket = cleanNullable(request.s3Bucket());
        String s3PublicBase = cleanNullable(request.s3PublicBaseUri());
        String keyPrefix;
        try {
            keyPrefix = UploadObjectKeyFactory.normalizePrefix(request.s3KeyPrefix());
        } catch (IllegalArgumentException exception) {
            throw invalid(exception.getMessage());
        }
        if (endpoint != null) {
            endpoint = validateEndpoint(endpoint);
        }
        if (region != null && !region.matches("[A-Za-z0-9-]{1,64}")) {
            throw invalid("S3 region 格式无效");
        }
        if (bucket != null && !bucket.matches("[A-Za-z0-9._-]{3,255}")) {
            throw invalid("S3 bucket 名称格式无效");
        }
        if (s3PublicBase != null) {
            s3PublicBase = PublicUriBuilder.normalizeBase(
                    s3PublicBase,
                    "S3 公开访问前缀");
        }

        StorageSettings settings = new StorageSettings(
                request.activeMode(),
                catalogBase,
                localBase,
                endpoint,
                region,
                bucket,
                keyPrefix,
                s3PublicBase,
                request.s3PathStyle(),
                Instant.now());
        List<String> issues = issues(settings);
        if (request.activeMode() == StorageMode.S3 && !issues.isEmpty()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "storage_not_ready",
                    "S3 存储尚不能启用：" + String.join("；", issues));
        }
        repository.update(settings, actor.id());
        if (!current.publicBaseUri().equals(settings.publicBaseUri())) {
            catalogStateRepository.markDirty();
        }
        auditLogService.record(
                actor,
                "STORAGE_SETTINGS_UPDATED",
                "storage_settings",
                1,
                "切换投稿存储为 " + request.activeMode().name());
        return toView(repository.get());
    }

    @Transactional(readOnly = true)
    StorageSettings requireActiveReady() {
        StorageSettings settings = repository.get();
        List<String> issues = issues(settings);
        if (!issues.isEmpty()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "storage_not_ready",
                    "当前存储尚未配置完成：" + String.join("；", issues));
        }
        return settings;
    }

    private StorageSettingsView toView(StorageSettings settings) {
        List<String> issues = issues(settings);
        Path localRoot = properties.getLocalRoot().toAbsolutePath().normalize();
        return new StorageSettingsView(
                settings.activeMode(),
                localRoot.toString(),
                settings.publicBaseUri(),
                settings.localPublicBaseUri(),
                settings.s3Endpoint(),
                settings.s3Region(),
                settings.s3Bucket(),
                settings.s3KeyPrefix(),
                settings.s3PublicBaseUri(),
                settings.s3PathStyle(),
                properties.getS3().isConfigured(),
                issues.isEmpty(),
                issues,
                settings.updatedAt());
    }

    private List<String> issues(StorageSettings settings) {
        List<String> issues = new ArrayList<>();
        if (settings.activeMode() == StorageMode.LOCAL) {
            if (properties.getLocalRoot() == null) {
                issues.add("未配置本机存储目录");
            }
            return issues;
        }
        if (settings.s3Endpoint() == null) {
            issues.add("未配置 endpoint");
        }
        if (settings.s3Region() == null) {
            issues.add("未配置 region");
        }
        if (settings.s3Bucket() == null) {
            issues.add("未配置 bucket");
        }
        if (settings.s3PublicBaseUri() == null) {
            issues.add("未配置公开访问前缀");
        }
        if (!properties.getS3().isConfigured()) {
            issues.add("服务器环境变量中没有 S3 凭据");
        }
        return issues;
    }

    private String validateEndpoint(String value) {
        try {
            URI endpoint = new URI(value);
            if (!endpoint.isAbsolute()
                    || endpoint.getHost() == null
                    || endpoint.getQuery() != null
                    || endpoint.getFragment() != null
                    || endpoint.getUserInfo() != null
                    || !("https".equalsIgnoreCase(endpoint.getScheme())
                            || ("http".equalsIgnoreCase(endpoint.getScheme())
                                    && isLoopbackHost(endpoint.getHost())))) {
                throw invalid("S3 endpoint 必须是 HTTPS 地址；本机开发可使用 HTTP loopback 地址");
            }
            String normalized = endpoint.toString();
            while (normalized.endsWith("/")) {
                normalized = normalized.substring(0, normalized.length() - 1);
            }
            return normalized;
        } catch (URISyntaxException exception) {
            throw invalid("S3 endpoint 格式无效");
        }
    }

    private boolean isLoopbackHost(String host) {
        return host.equalsIgnoreCase("localhost")
                || host.equals("127.0.0.1")
                || host.equals("::1")
                || host.equals("[::1]");
    }

    private String cleanNullable(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private String defaultIfBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "invalid_storage_settings", message);
    }
}
