package org.kirakara.server.artist;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.kirakara.server.auth.AuthenticatedUser;
import org.kirakara.server.common.api.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/manage/artists")
@SecurityRequirement(name = "managementSession")
public class ArtistController {

    private final ArtistQueryService service;
    private final ArtistManagementService managementService;

    public ArtistController(
            ArtistQueryService service,
            ArtistManagementService managementService) {
        this.service = service;
        this.managementService = managementService;
    }

    @Operation(operationId = "listArtists", summary = "分页读取歌手")
    @GetMapping
    public PageResponse<ArtistSummary> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) ArtistStatus status,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        return service.findPage(q, status, page, pageSize);
    }

    @Operation(operationId = "suggestArtists", summary = "按标准名和别名建议歌手")
    @GetMapping("/suggest")
    public List<ArtistSuggestion> suggest(
            @RequestParam @NotBlank @Size(max = 200) String q,
            @RequestParam(defaultValue = "10") @Min(1) @Max(20) int limit) {
        return service.suggest(q, limit);
    }

    @Operation(operationId = "getArtist", summary = "读取歌手详情")
    @GetMapping("/{id}")
    public ArtistDetail get(@PathVariable @Pattern(regexp = "[1-9][0-9]*") String id) {
        return service.require(id);
    }

    @Operation(operationId = "getArtistDeletePreview", summary = "预检歌手删除及歌曲引用数")
    @GetMapping("/{id}/delete-preview")
    public ArtistDeletePreview deletePreview(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id) {
        return managementService.deletePreview(id);
    }

    @Operation(operationId = "listArtistSongReferences", summary = "分页读取歌手绑定的歌曲")
    @GetMapping("/{id}/song-references")
    public PageResponse<ArtistSongReference> songReferences(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        return managementService.songReferences(id, page, pageSize);
    }

    @Operation(operationId = "createArtist", summary = "创建歌手及其别名")
    @PostMapping
    public ArtistDetail create(
            @Valid @RequestBody ArtistMutationRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return managementService.create(request, actor);
    }

    @Operation(operationId = "createPendingArtist", summary = "创建或复用待审核歌手")
    @PostMapping("/pending")
    public ArtistDetail createPending(
            @Valid @RequestBody PendingArtistRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return managementService.createPending(request, actor);
    }

    @Operation(operationId = "updateArtist", summary = "更新歌手及其别名")
    @PatchMapping("/{id}")
    public ArtistDetail update(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @Valid @RequestBody ArtistMutationRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return managementService.update(id, request, actor);
    }

    @Operation(operationId = "deleteArtist", summary = "删除没有歌曲引用的歌手")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        managementService.delete(id, actor);
    }
}
