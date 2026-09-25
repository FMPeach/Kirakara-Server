package org.kirakara.server.song;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import org.kirakara.server.auth.AuthenticatedUser;
import org.kirakara.server.common.api.PageResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/manage/songs")
@SecurityRequirement(name = "managementSession")
public class SongController {

    private final SongQueryService service;
    private final SongManagementService managementService;
    private final SongDeletionService deletionService;

    public SongController(
            SongQueryService service,
            SongManagementService managementService,
            SongDeletionService deletionService) {
        this.service = service;
        this.managementService = managementService;
        this.deletionService = deletionService;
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

    @Operation(operationId = "listSongRevisions", summary = "读取歌曲媒体 revision 和全部位置")
    @GetMapping("/{id}/revisions")
    public List<SongRevisionView> revisions(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id) {
        return managementService.revisions(id);
    }

    @Operation(operationId = "hideSong", summary = "隐藏已发布歌曲")
    @PostMapping("/{id}/hide")
    public SongDetail hide(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return managementService.hide(id, actor);
    }

    @Operation(operationId = "restoreSong", summary = "恢复隐藏歌曲")
    @PostMapping("/{id}/restore")
    public SongDetail restore(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return managementService.restore(id, actor);
    }

    @Operation(operationId = "requestSongDeletion", summary = "让歌曲进入三天删除冷静期")
    @PostMapping("/{id}/deletion")
    public SongDetail requestDeletion(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return deletionService.requestDeletion(id, actor);
    }

    @Operation(operationId = "cancelSongDeletion", summary = "在冷静期内撤销歌曲删除")
    @DeleteMapping("/{id}/deletion")
    public SongDetail cancelDeletion(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return deletionService.cancelDeletion(id, actor);
    }

    @Operation(operationId = "activateSongRevision", summary = "切换当前媒体 revision")
    @PostMapping("/{id}/revisions/{revisionId}/activate")
    public SongDetail activateRevision(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String revisionId,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return managementService.activateRevision(id, revisionId, actor);
    }
}
