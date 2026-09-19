package org.kirakara.server.common.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

@Schema(description = "统一的管理 API 错误响应")
public record ApiErrorResponse(
        @Schema(example = "2026-09-18T08:00:00Z") Instant timestamp,
        @Schema(example = "400") int status,
        @Schema(example = "validation_failed") String code,
        @Schema(example = "请求参数校验失败") String message,
        @Schema(example = "/api/manage/example") String path,
        List<FieldViolation> violations) {

    public ApiErrorResponse {
        violations = violations == null ? List.of() : List.copyOf(violations);
    }
}

