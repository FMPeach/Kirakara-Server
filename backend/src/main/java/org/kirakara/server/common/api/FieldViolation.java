package org.kirakara.server.common.api;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "单个字段的校验错误")
public record FieldViolation(
        @Schema(example = "title") String field,
        @Schema(example = "不能为空") String message) {
}

