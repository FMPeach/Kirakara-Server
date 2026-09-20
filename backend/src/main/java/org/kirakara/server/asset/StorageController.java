package org.kirakara.server.asset;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.kirakara.server.auth.AuthenticatedUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/manage/storage")
@SecurityRequirement(name = "managementSession")
public class StorageController {

    private final StorageSettingsService service;

    public StorageController(StorageSettingsService service) {
        this.service = service;
    }

    @Operation(operationId = "getStorageStatus", summary = "读取当前投稿存储状态")
    @GetMapping("/status")
    public StorageStatusView status() {
        return service.getStatus();
    }

    @Operation(operationId = "getStorageSettings", summary = "读取存储设置")
    @GetMapping("/settings")
    public StorageSettingsView settings() {
        return service.getSettings();
    }

    @Operation(operationId = "updateStorageSettings", summary = "更新非敏感存储设置")
    @PutMapping("/settings")
    public StorageSettingsView update(
            @Valid @RequestBody StorageSettingsUpdateRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return service.update(request, actor);
    }
}
