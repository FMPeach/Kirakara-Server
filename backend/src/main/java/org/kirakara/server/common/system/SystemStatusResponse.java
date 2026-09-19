package org.kirakara.server.common.system;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(description = "管理服务基础状态")
public record SystemStatusResponse(
        @Schema(example = "kirakara-server") String service,
        @Schema(example = "ok") String status,
        Instant time) {
}

