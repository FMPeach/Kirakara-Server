package org.kirakara.server.auth;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import org.kirakara.server.common.api.PageResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/manage/users")
@SecurityRequirement(name = "managementSession")
public class UserAdminController {

    private final UserAdminService service;

    public UserAdminController(UserAdminService service) {
        this.service = service;
    }

    @Operation(operationId = "listUsers", summary = "分页读取用户")
    @GetMapping
    public PageResponse<UserSummary> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        return service.findPage(q, status, page, pageSize);
    }

    @Operation(operationId = "createUser", summary = "创建用户并授予角色")
    @PostMapping
    public UserSummary create(@Valid @RequestBody CreateUserRequest request) {
        return service.create(request);
    }

    @Operation(operationId = "updateUser", summary = "修改用户状态与角色")
    @PatchMapping("/{id}")
    public UserSummary update(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @Valid @RequestBody UpdateUserRequest request) {
        return service.update(id, request);
    }

    @Operation(operationId = "resetUserPassword", summary = "重置用户密码并撤销其会话")
    @PostMapping("/{id}/reset-password")
    public ResponseEntity<Void> resetPassword(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @Valid @RequestBody ResetPasswordRequest request) {
        service.resetPassword(id, request);
        return ResponseEntity.noContent().build();
    }
}
