package org.kirakara.server.publication;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.kirakara.server.audit.AuditLogService;
import org.kirakara.server.auth.AuthenticatedUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/manage/publication")
@SecurityRequirement(name = "managementSession")
public class CatalogPublicationController {

    private final PublicationStatusService statusService;
    private final CatalogPublicationCoordinator coordinator;
    private final AuditLogService auditLogService;

    public CatalogPublicationController(
            PublicationStatusService statusService,
            CatalogPublicationCoordinator coordinator,
            AuditLogService auditLogService) {
        this.statusService = statusService;
        this.coordinator = coordinator;
        this.auditLogService = auditLogService;
    }

    @Operation(operationId = "getPublicationStatus", summary = "读取静态曲库发布状态")
    @GetMapping("/status")
    public PublicationStatusView status() {
        return statusService.get();
    }

    @Operation(operationId = "rebuildCatalog", summary = "异步重新生成固定静态曲库")
    @PostMapping("/rebuild")
    public PublicationStatusView rebuild(
            @AuthenticationPrincipal AuthenticatedUser actor) {
        auditLogService.record(
                actor,
                "CATALOG_REBUILD_REQUESTED",
                "catalog_state",
                1,
                "请求重新生成固定静态曲库 JSON");
        coordinator.requestRebuild();
        return statusService.get();
    }
}
