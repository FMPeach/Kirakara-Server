package org.kirakara.server.asset;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.kirakara.server.audit.AuditLogService;
import org.kirakara.server.auth.AuthenticatedUser;
import org.kirakara.server.auth.Role;
import org.kirakara.server.common.api.ApiException;
import org.kirakara.server.common.api.PublicId;
import org.kirakara.server.submission.SubmissionDetail;
import org.kirakara.server.submission.SubmissionType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.core.exception.SdkException;

@Service
public class UploadService {

    private static final Duration MAX_PRESIGN_DURATION = Duration.ofDays(7);
    private static final long MIB = 1024L * 1024L;
    private static final long MIN_LOCAL_CHUNK_SIZE = MIB;
    private static final long MAX_LOCAL_CHUNK_SIZE = 90L * MIB;
    private static final Pattern CONTENT_RANGE = Pattern.compile(
            "^bytes ([0-9]+)-([0-9]+)/([0-9]+)$");
    private static final Set<String> RESUMABLE_UPLOAD_STATES = Set.of(
            "PREPARED", "UPLOADING", "UPLOADED", "CONFIRMED");

    private final UploadRepository repository;
    private final StorageSettingsService storageSettingsService;
    private final StorageProperties properties;
    private final AssetUploadPolicy uploadPolicy;
    private final UploadObjectKeyFactory objectKeyFactory;
    private final LocalStorageAdapter localStorage;
    private final S3CompatibleStorageAdapter s3Storage;
    private final ExternalHttpResourceInspector externalInspector;
    private final AuditLogService auditLogService;

    public UploadService(
            UploadRepository repository,
            StorageSettingsService storageSettingsService,
            StorageProperties properties,
            AssetUploadPolicy uploadPolicy,
            UploadObjectKeyFactory objectKeyFactory,
            LocalStorageAdapter localStorage,
            S3CompatibleStorageAdapter s3Storage,
            ExternalHttpResourceInspector externalInspector,
            AuditLogService auditLogService) {
        this.repository = repository;
        this.storageSettingsService = storageSettingsService;
        this.properties = properties;
        this.uploadPolicy = uploadPolicy;
        this.objectKeyFactory = objectKeyFactory;
        this.localStorage = localStorage;
        this.s3Storage = s3Storage;
        this.externalInspector = externalInspector;
        this.auditLogService = auditLogService;
    }

    @Transactional
    public PreparedUploadResponse prepare(
            PrepareUploadRequest request, AuthenticatedUser actor) {
        long submissionId = PublicId.parse(request.submissionId());
        UploadSubmissionAccess access = requireEditableSubmission(submissionId, actor);
        String mimeType = uploadPolicy.normalizeMimeType(request.mimeType());
        String uploadFilename = request.uploadFilename() == null
                ? request.originalFilename()
                : request.uploadFilename();
        uploadPolicy.validateFilename(request.originalFilename());
        uploadPolicy.validate(
                request.assetType(), uploadFilename, mimeType, request.size());
        StorageSettings settings = storageSettingsService.requireActiveReady();
        Duration ttl = validatedTtl();
        Instant expiresAt = Instant.now().plus(ttl);
        UUID uploadId = UUID.randomUUID();
        String prefix = settings.activeMode() == StorageMode.S3
                ? settings.s3KeyPrefix()
                : "";
        String objectKey = objectKeyFactory.create(
                prefix, submissionId, request.assetType(), uploadFilename);

        String provider;
        String publicUri;
        String uploadUrl;
        UploadTransferMode transferMode;
        Long chunkSize;
        Map<String, String> headers;
        if (settings.activeMode() == StorageMode.LOCAL) {
            provider = "local";
            publicUri = PublicUriBuilder.join(settings.localPublicBaseUri(), objectKey);
            uploadUrl = "/api/manage/uploads/local/" + uploadId;
            transferMode = UploadTransferMode.CHUNKED;
            chunkSize = localChunkSize();
            headers = Map.of("Content-Type", mimeType);
        } else {
            provider = "s3";
            publicUri = PublicUriBuilder.join(settings.s3PublicBaseUri(), objectKey);
            PresignedUploadTarget target = s3Storage.prepare(settings, objectKey, mimeType, ttl);
            uploadUrl = target.url();
            transferMode = UploadTransferMode.SINGLE;
            chunkSize = null;
            headers = target.headers();
        }

        UploadSession session = new UploadSession(
                uploadId,
                submissionId,
                actor.id(),
                request.assetType(),
                settings.activeMode(),
                provider,
                settings.activeMode() == StorageMode.S3 ? settings.s3Endpoint() : null,
                settings.activeMode() == StorageMode.S3 ? settings.s3Region() : null,
                settings.activeMode() == StorageMode.S3 ? settings.s3Bucket() : null,
                settings.activeMode() == StorageMode.S3 ? settings.s3PathStyle() : null,
                objectKey,
                publicUri,
                request.originalFilename().strip(),
                mimeType,
                request.size(),
                null,
                null,
                "PREPARED",
                access.status(),
                expiresAt);
        repository.createSession(session);
        auditLogService.record(
                actor,
                "SUBMISSION_UPLOAD_PREPARED",
                "submission",
                submissionId,
                "准备上传 " + request.assetType().name() + " 到 " + provider);
        return new PreparedUploadResponse(
                uploadId.toString(),
                request.assetType(),
                provider,
                "PUT",
                uploadUrl,
                transferMode,
                chunkSize,
                headers,
                expiresAt);
    }

    public LocalUploadStatus uploadLocal(
            UUID uploadId,
            long contentLength,
            String contentType,
            String contentRange,
            InputStream inputStream,
            AuthenticatedUser actor) {
        UploadSession session = requireSession(uploadId, actor.id());
        ensureEditableAndUnexpired(session, actor);
        requireLocalSession(session);
        String actualMime = uploadPolicy.normalizeMimeType(contentType);
        if (!actualMime.equals(session.mimeType())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "upload_mime_mismatch",
                    "请求 Content-Type 与准备上传时声明的类型不一致");
        }
        if (session.state().equals("UPLOADED") || session.state().equals("CONFIRMED")) {
            return completedLocalStatus(session);
        }
        if (!session.state().equals("PREPARED") && !session.state().equals("UPLOADING")) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "upload_not_writable",
                    "上传会话已使用、过期或状态无效");
        }

        UploadChunkRange range = parseContentRange(
                contentRange, contentLength, session.expectedSize());
        if (!repository.markUploading(uploadId, Instant.now().plus(validatedTtl()))) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "upload_not_writable",
                    "上传会话已使用、过期或状态无效");
        }
        try {
            LocalUploadWriteResult result = localStorage.writeChunk(
                    uploadId,
                    session.objectKey(),
                    session.mimeType(),
                    session.expectedSize(),
                    range.start(),
                    range.length(),
                    inputStream);
            if (result.complete()) {
                repository.markUploaded(uploadId, result.metadata());
            }
            return new LocalUploadStatus(
                    result.uploadedBytes(),
                    session.expectedSize(),
                    result.complete(),
                    localChunkSize());
        } catch (UploadOffsetMismatchException exception) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "upload_offset_mismatch",
                    "上传分片位置不连续，请从字节 " + exception.expectedOffset() + " 继续");
        } catch (IOException exception) {
            if (!range.chunked()) {
                repository.markFailed(uploadId);
                try {
                    localStorage.delete(uploadId, session.objectKey());
                } catch (IOException ignored) {
                    // The primary failure is returned; missing partial data is harmless.
                }
            }
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "local_upload_failed",
                    "本机上传分片写入失败或内容不匹配");
        }
    }

    public LocalUploadStatus localUploadStatus(
            UUID uploadId, AuthenticatedUser actor) {
        UploadSession session = requireSession(uploadId, actor.id());
        ensureEditableAndUnexpired(session, actor);
        requireLocalSession(session);
        if (!RESUMABLE_UPLOAD_STATES.contains(session.state())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "upload_not_resumable",
                    "上传会话当前不可继续");
        }
        try {
            long uploadedBytes = localStorage.uploadedBytes(
                    session.id(), session.objectKey(), session.expectedSize());
            boolean complete = uploadedBytes == session.expectedSize();
            if (complete && session.state().equals("UPLOADING")) {
                repository.markUploaded(uploadId, localStorage.recoverCompleted(
                        session.id(),
                        session.objectKey(),
                        session.mimeType(),
                        session.expectedSize()));
            }
            if ((session.state().equals("UPLOADED") || session.state().equals("CONFIRMED"))
                    && !complete) {
                throw new IOException("数据库记录为已上传，但本机资源并不完整");
            }
            return new LocalUploadStatus(
                    uploadedBytes, session.expectedSize(), complete, localChunkSize());
        } catch (IOException exception) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "local_upload_unavailable",
                    "无法读取本机上传进度");
        }
    }

    private LocalUploadStatus completedLocalStatus(UploadSession session) {
        try {
            long uploadedBytes = localStorage.uploadedBytes(
                    session.id(), session.objectKey(), session.expectedSize());
            if (uploadedBytes != session.expectedSize()) {
                throw new IOException("已上传资源不完整");
            }
            return new LocalUploadStatus(
                    uploadedBytes, session.expectedSize(), true, localChunkSize());
        } catch (IOException exception) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "local_upload_unavailable",
                    "无法读取已上传的本机资源");
        }
    }

    private void requireLocalSession(UploadSession session) {
        if (session.storageMode() != StorageMode.LOCAL) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "wrong_upload_target",
                    "该上传会话不使用本机存储");
        }
    }

    private UploadChunkRange parseContentRange(
            String contentRange, long contentLength, long expectedSize) {
        if (contentRange == null || contentRange.isBlank()) {
            if (contentLength != expectedSize) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "upload_size_mismatch",
                        "请求体大小与准备上传时声明的大小不一致");
            }
            return new UploadChunkRange(0, contentLength, false);
        }

        Matcher matcher = CONTENT_RANGE.matcher(contentRange.strip());
        if (!matcher.matches()) {
            throw invalidContentRange("Content-Range 必须使用 bytes start-end/total 格式");
        }
        try {
            long start = Long.parseLong(matcher.group(1));
            long end = Long.parseLong(matcher.group(2));
            long total = Long.parseLong(matcher.group(3));
            long length = Math.addExact(Math.subtractExact(end, start), 1);
            if (start < 0 || end < start || end >= total || total != expectedSize) {
                throw invalidContentRange("上传分片范围与准备上传时声明的大小不一致");
            }
            if (contentLength != length) {
                throw invalidContentRange("Content-Length 与 Content-Range 不一致");
            }
            if (length > localChunkSize()) {
                throw invalidContentRange("上传分片超过服务器允许的分片大小");
            }
            return new UploadChunkRange(start, length, true);
        } catch (NumberFormatException | ArithmeticException exception) {
            throw invalidContentRange("Content-Range 数值无效");
        }
    }

    private ApiException invalidContentRange(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "invalid_content_range", message);
    }

    private long localChunkSize() {
        if (properties.getLocalUploadChunkSize() == null) {
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "invalid_storage_configuration",
                    "本机上传分片大小未配置");
        }
        long bytes = properties.getLocalUploadChunkSize().toBytes();
        if (bytes < MIN_LOCAL_CHUNK_SIZE || bytes > MAX_LOCAL_CHUNK_SIZE) {
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "invalid_storage_configuration",
                    "本机上传分片大小必须在 1 MiB 到 90 MiB 之间");
        }
        return bytes;
    }

    private record UploadChunkRange(long start, long length, boolean chunked) {
    }

    @Transactional
    public SubmissionDetail.FileRef confirm(
            ConfirmUploadRequest request, AuthenticatedUser actor) {
        UploadSession session = requireSession(request.uploadId(), actor.id());
        ensureEditableAndUnexpired(session, actor);
        if (session.state().equals("CONFIRMED")) {
            return requireFile(session.submissionId(), session.assetType());
        }

        StoredObjectMetadata metadata;
        try {
            if (session.storageMode() == StorageMode.LOCAL) {
                if (!session.state().equals("UPLOADED")) {
                    throw new ApiException(
                            HttpStatus.CONFLICT,
                            "upload_not_complete",
                            "本机文件尚未上传完成");
                }
                metadata = localStorage.head(session);
            } else {
                if (!session.state().equals("PREPARED")) {
                    throw new ApiException(
                            HttpStatus.CONFLICT,
                            "upload_not_confirmable",
                            "对象存储上传会话状态无效");
                }
                metadata = s3Storage.head(session);
            }
        } catch (IOException | SdkException exception) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "uploaded_object_unavailable",
                    "无法确认已上传资源，请检查上传是否完成");
        }

        String mimeType = uploadPolicy.normalizeMimeType(metadata.mimeType());
        uploadPolicy.validate(
                session.assetType(), session.originalFilename(), mimeType, metadata.size());
        if (metadata.size() != session.expectedSize()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "uploaded_object_size_mismatch",
                    "已上传资源大小与准备上传时声明的大小不一致");
        }
        StoredObjectMetadata trusted = new StoredObjectMetadata(
                metadata.size(),
                mimeType,
                session.storageMode() == StorageMode.LOCAL ? metadata.sha256() : null);
        repository.upsertSubmissionFile(session, trusted);
        repository.markConfirmed(session.id());
        auditLogService.record(
                actor,
                "SUBMISSION_RESOURCE_CONFIRMED",
                "submission",
                session.submissionId(),
                "确认 " + session.assetType().name() + " 资源（" + session.provider() + "）");
        return requireFile(session.submissionId(), session.assetType());
    }

    @Transactional
    public SubmissionDetail.FileRef registerExternal(
            RegisterExternalResourceRequest request, AuthenticatedUser actor) {
        long submissionId = PublicId.parse(request.submissionId());
        requireEditableSubmission(submissionId, actor);
        String normalizedUri = externalInspector.validatePublicUri(request.uri()).toASCIIString();
        StoredObjectMetadata inspected = externalInspector.inspect(normalizedUri);
        String mimeType = uploadPolicy.normalizeMimeType(inspected.mimeType());
        uploadPolicy.validate(
                request.assetType(), request.originalFilename(), mimeType, inspected.size());
        repository.upsertExternalFile(
                submissionId,
                request.assetType(),
                normalizedUri,
                request.originalFilename().strip(),
                new StoredObjectMetadata(inspected.size(), mimeType, null));
        auditLogService.record(
                actor,
                "SUBMISSION_EXTERNAL_RESOURCE_REGISTERED",
                "submission",
                submissionId,
                "登记外部 HTTP " + request.assetType().name() + " 资源");
        return requireFile(submissionId, request.assetType());
    }

    private UploadSubmissionAccess requireEditableSubmission(
            long submissionId, AuthenticatedUser actor) {
        UploadSubmissionAccess access = repository.findSubmissionAccess(submissionId, actor.id())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "submission_not_found", "投稿不存在"));
        if (access.type() == SubmissionType.EDIT_METADATA) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "submission_has_no_resources",
                    "纯元数据修改投稿不能登记资源");
        }
        boolean submitterCanEdit = access.ownedBySubmitter() && access.status().equals("DRAFT");
        boolean reviewerCanEdit = access.assignedToReviewer()
                && access.status().equals("REVIEWING")
                && actor.effectiveRoles().contains(Role.REVIEWER);
        if (!submitterCanEdit && !reviewerCanEdit) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "submission_not_editable",
                    "只有草稿投稿的投稿者或审核中的负责人可以修改资源");
        }
        return access;
    }

    private UploadSession requireSession(UUID uploadId, long actorId) {
        return repository.findOwnedSession(uploadId, actorId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "upload_not_found", "上传会话不存在"));
    }

    private void ensureEditableAndUnexpired(
            UploadSession session, AuthenticatedUser actor) {
        requireEditableSubmission(session.submissionId(), actor);
        if (session.expired(Instant.now())) {
            repository.markExpired(session.id());
            throw new ApiException(
                    HttpStatus.GONE, "upload_expired", "上传会话已过期，请重新准备上传");
        }
    }

    private SubmissionDetail.FileRef requireFile(long submissionId, AssetType type) {
        return repository.findSubmissionFile(submissionId, type)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "resource_registration_failed",
                        "资源登记失败"));
    }

    private Duration validatedTtl() {
        Duration ttl = properties.getUploadSessionTtl();
        if (ttl == null || ttl.isZero() || ttl.isNegative() || ttl.compareTo(MAX_PRESIGN_DURATION) > 0) {
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "invalid_storage_configuration",
                    "上传会话有效期配置无效");
        }
        return ttl;
    }
}
