package org.kirakara.server.artist;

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
@RequestMapping("/api/manage/artists")
@SecurityRequirement(name = "managementSession")
public class ArtistController {

    private final ArtistQueryService service;

    public ArtistController(ArtistQueryService service) {
        this.service = service;
    }

    @Operation(operationId = "listArtists", summary = "分页读取歌手")
    @GetMapping
    public PageResponse<ArtistSummary> list(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        return service.findPage(q, page, pageSize);
    }

    @Operation(operationId = "getArtist", summary = "读取歌手详情")
    @GetMapping("/{id}")
    public ArtistDetail get(@PathVariable @Pattern(regexp = "[1-9][0-9]*") String id) {
        return service.require(id);
    }
}
