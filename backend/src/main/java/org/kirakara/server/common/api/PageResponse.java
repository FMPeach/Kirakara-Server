package org.kirakara.server.common.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "通用分页响应；前端组件在适配层转换，不反向约束 Java API")
public record PageResponse<T>(
        List<T> items,
        @Schema(example = "1") int page,
        @Schema(example = "20") int pageSize,
        @Schema(example = "136") long total) {

    public PageResponse {
        items = items == null ? List.of() : List.copyOf(items);
    }
}
