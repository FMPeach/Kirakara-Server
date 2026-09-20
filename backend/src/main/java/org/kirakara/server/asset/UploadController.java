package org.kirakara.server.asset;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.UUID;
import org.kirakara.server.auth.AuthenticatedUser;
import org.kirakara.server.submission.SubmissionDetail;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/manage/uploads")
@SecurityRequirement(name = "managementSession")
public class UploadController {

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

    @Operation(operationId = "uploadLocalResource", summary = "向本机开发存储写入资源")
    @PutMapping("/local/{uploadId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void uploadLocal(
            @PathVariable UUID uploadId,
            @RequestHeader(HttpHeaders.CONTENT_LENGTH) long contentLength,
            @RequestHeader(HttpHeaders.CONTENT_TYPE) String contentType,
            HttpServletRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) throws IOException {
        service.uploadLocal(
                uploadId, contentLength, contentType, request.getInputStream(), actor);
    }

    @Operation(operationId = "confirmUpload", summary = "检查上传结果并登记投稿资源")
    @PostMapping("/confirm")
    public SubmissionDetail.FileRef confirm(
            @Valid @RequestBody ConfirmUploadRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return service.confirm(request, actor);
    }
}
