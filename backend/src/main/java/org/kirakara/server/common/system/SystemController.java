package org.kirakara.server.common.system;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import java.time.Clock;
import java.time.Instant;
import org.kirakara.server.common.api.ApiErrorResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/manage/system")
public class SystemController {

    private final Clock clock;

    public SystemController() {
        this(Clock.systemUTC());
    }

    SystemController(Clock clock) {
        this.clock = clock;
    }

    @Operation(operationId = "getSystemStatus", summary = "读取管理服务基础状态")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "服务正常"),
        @ApiResponse(
                responseCode = "500",
                description = "服务器内部错误",
                content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    @GetMapping(value = "/status", produces = MediaType.APPLICATION_JSON_VALUE)
    public SystemStatusResponse status() {
        return new SystemStatusResponse("kirakara-server", "ok", Instant.now(clock));
    }
}
