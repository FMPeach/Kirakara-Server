package org.kirakara.server.asset;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.UUID;
import org.kirakara.server.auth.AuthenticatedUser;
import org.kirakara.server.submission.SubmissionDetail;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/manage/uploads")
@SecurityRequirement(name = "managementSession")
public class UploadController {

    private static final String CONTENT_RANGE = "Content-Range";
    private static final String UPLOAD_OFFSET = "Upload-Offset";
    private static final String UPLOAD_LENGTH = "Upload-Length";
    private static final String UPLOAD_COMPLETE = "Upload-Complete";
    private static final String UPLOAD_CHUNK_SIZE = "Upload-Chunk-Size";

    private final UploadService service;

    public UploadController(UploadService service) {
        this.service = service;
    }

    @Operation(operationId = "prepareUpload", summary = "准备本机或 S3 兼容直传")
    @PostMapping("/prepare")
    public PreparedUploadResponse prepare(
            @Valid @RequestBody PrepareUploadRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return service.prepare(request, actor);
    }

    @Operation(operationId = "uploadLocalResource", summary = "向本机存储写入资源分片")
    @ApiResponse(
            responseCode = "204",
            description = "分片已持久化",
            headers = {
                    @Header(name = UPLOAD_OFFSET, schema = @Schema(type = "integer", format = "int64")),
                    @Header(name = UPLOAD_LENGTH, schema = @Schema(type = "integer", format = "int64")),
                    @Header(name = UPLOAD_COMPLETE, schema = @Schema(type = "boolean")),
                    @Header(name = UPLOAD_CHUNK_SIZE, schema = @Schema(type = "integer", format = "int64"))
            })
    @PutMapping("/local/{uploadId}")
    public ResponseEntity<Void> uploadLocal(
            @PathVariable UUID uploadId,
            @RequestHeader(HttpHeaders.CONTENT_LENGTH) long contentLength,
            @RequestHeader(HttpHeaders.CONTENT_TYPE) String contentType,
            @RequestHeader(value = CONTENT_RANGE, required = false) String contentRange,
            HttpServletRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) throws IOException {
        LocalUploadStatus status = service.uploadLocal(
                uploadId,
                contentLength,
                contentType,
                contentRange,
                request.getInputStream(),
                actor);
        return statusResponse(status);
    }

    @Operation(operationId = "getLocalUploadStatus", summary = "读取本机分片上传进度")
    @ApiResponse(
            responseCode = "204",
            description = "已返回服务端持久化进度",
            headers = {
                    @Header(name = UPLOAD_OFFSET, schema = @Schema(type = "integer", format = "int64")),
                    @Header(name = UPLOAD_LENGTH, schema = @Schema(type = "integer", format = "int64")),
                    @Header(name = UPLOAD_COMPLETE, schema = @Schema(type = "boolean")),
                    @Header(name = UPLOAD_CHUNK_SIZE, schema = @Schema(type = "integer", format = "int64"))
            })
    @RequestMapping(value = "/local/{uploadId}", method = RequestMethod.HEAD)
    public ResponseEntity<Void> localUploadStatus(
            @PathVariable UUID uploadId,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return statusResponse(service.localUploadStatus(uploadId, actor));
    }

    @Operation(operationId = "confirmUpload", summary = "检查上传结果并登记投稿资源")
    @PostMapping("/confirm")
    public SubmissionDetail.FileRef confirm(
            @Valid @RequestBody ConfirmUploadRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return service.confirm(request, actor);
    }

    private ResponseEntity<Void> statusResponse(LocalUploadStatus status) {
        return ResponseEntity.noContent()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(UPLOAD_OFFSET, Long.toString(status.uploadedBytes()))
                .header(UPLOAD_LENGTH, Long.toString(status.totalBytes()))
                .header(UPLOAD_COMPLETE, Boolean.toString(status.complete()))
                .header(UPLOAD_CHUNK_SIZE, Long.toString(status.chunkSize()))
                .build();
    }
}
