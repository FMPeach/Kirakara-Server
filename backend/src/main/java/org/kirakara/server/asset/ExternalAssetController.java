package org.kirakara.server.asset;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.kirakara.server.auth.AuthenticatedUser;
import org.kirakara.server.submission.SubmissionDetail;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/manage/assets")
@SecurityRequirement(name = "managementSession")
public class ExternalAssetController {

    private final UploadService service;

    public ExternalAssetController(UploadService service) {
        this.service = service;
    }

    @Operation(operationId = "registerExternalAsset", summary = "检查并登记外部 HTTP 资源")
    @PostMapping("/register-external")
    public SubmissionDetail.FileRef registerExternal(
            @Valid @RequestBody RegisterExternalResourceRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return service.registerExternal(request, actor);
    }
}
