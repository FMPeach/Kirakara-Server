package org.kirakara.server.song;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import org.kirakara.server.common.api.PageResponse;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/manage/songs")
@SecurityRequirement(name = "managementSession")
public class SongController {

    private final SongQueryService service;

    public SongController(SongQueryService service) {
        this.service = service;
    }

    @Operation(operationId = "listSongs", summary = "分页读取歌曲")
    @GetMapping
    public PageResponse<SongSummary> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(required = false)
                    @Pattern(regexp = "[1-9][0-9]*") String categoryId,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        return service.findPage(q, status, categoryId, page, pageSize);
    }

    @Operation(operationId = "getSong", summary = "读取歌曲详情")
    @GetMapping("/{id}")
    public SongDetail get(@PathVariable @Pattern(regexp = "[1-9][0-9]*") String id) {
        return service.require(id);
    }
}
