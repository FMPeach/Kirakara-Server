package org.kirakara.server.submission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import org.kirakara.server.auth.AuthenticatedUser;
import org.kirakara.server.common.api.PageResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.http.HttpStatus;

@Validated
@RestController
@RequestMapping("/api/manage/submissions")
@SecurityRequirement(name = "managementSession")
public class SubmissionController {

    private final SubmissionService service;

    public SubmissionController(SubmissionService service) {
        this.service = service;
    }

    @Operation(operationId = "listMySubmissions", summary = "分页读取当前用户的投稿")
    @GetMapping
    public PageResponse<SubmissionSummary> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) SubmissionType type,
            @RequestParam(required = false) SubmissionStatus status,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return service.findPage(q, type, status, page, pageSize, actor);
    }

    @Operation(operationId = "createSubmission", summary = "创建投稿草稿")
    @PostMapping
    public SubmissionDetail create(
            @Valid @RequestBody SubmissionCreateRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return service.create(request, actor);
    }

    @Operation(operationId = "beginSongEdit", summary = "打开或创建当前用户对歌曲的统一编辑工单")
    @PostMapping("/song/{songId}/edit")
    public SubmissionDetail beginSongEdit(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String songId,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return service.beginSongEdit(songId, actor);
    }

    @Operation(operationId = "getSubmission", summary = "读取投稿草稿或已提交内容")
    @GetMapping("/{id}")
    public SubmissionDetail get(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return service.require(id, actor);
    }

    @Operation(operationId = "updateSubmission", summary = "保存投稿草稿")
    @PatchMapping("/{id}")
    public SubmissionDetail update(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @Valid @RequestBody SubmissionDraftRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return service.update(id, request, actor);
    }

    @Operation(
            operationId = "matchSubmissionArtists",
            summary = "根据已保存的 artistLine 重新生成自动歌手匹配")
    @PostMapping("/{id}/match-artists")
    public ArtistMatchResult matchArtists(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return service.matchArtists(id, actor);
    }

    @Operation(operationId = "submitSubmission", summary = "完成服务端校验并提交审核")
    @PostMapping("/{id}/submit")
    public SubmissionDetail submit(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return service.submit(id, actor);
    }

    @Operation(operationId = "deleteSubmission", summary = "投稿者撤掉尚未通过的投稿")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        service.delete(id, actor);
    }

    @Operation(operationId = "reopenSubmission", summary = "按审核反馈重新编辑已驳回投稿")
    @PostMapping("/{id}/reopen")
    public SubmissionDetail reopen(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return service.reopen(id, actor);
    }
}
