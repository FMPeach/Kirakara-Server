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
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/manage/reviews")
@SecurityRequirement(name = "managementSession")
public class SubmissionReviewController {

    private final SubmissionReviewService service;

    public SubmissionReviewController(SubmissionReviewService service) {
        this.service = service;
    }

    @Operation(operationId = "listReviewQueue", summary = "分页读取审核队列")
    @GetMapping
    public PageResponse<SubmissionSummary> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) SubmissionType type,
            @RequestParam(required = false) SubmissionStatus status,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        return service.findPage(q, type, status, page, pageSize);
    }

    @Operation(operationId = "getSubmissionReview", summary = "读取投稿审核详情和操作历史")
    @GetMapping("/{id}")
    public SubmissionReviewDetail get(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id) {
        return service.require(id);
    }

    @Operation(operationId = "startSubmissionReview", summary = "领取投稿并开始审核")
    @PostMapping("/{id}/start")
    public SubmissionReviewDetail start(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return service.start(id, actor);
    }

    @Operation(operationId = "updateSubmissionReview", summary = "保存审核员对投稿的修正")
    @PatchMapping("/{id}")
    public SubmissionReviewDetail update(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @Valid @RequestBody SubmissionReviewUpdateRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return service.update(id, request, actor);
    }

    @Operation(operationId = "approveSubmission", summary = "原子批准并发布投稿")
    @PostMapping("/{id}/approve")
    public SubmissionReviewDetail approve(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @Valid @RequestBody ApproveSubmissionRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return service.approve(id, request, actor);
    }

    @Operation(operationId = "rejectSubmission", summary = "驳回投稿")
    @PostMapping("/{id}/reject")
    public SubmissionReviewDetail reject(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @Valid @RequestBody RejectSubmissionRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return service.reject(id, request, actor);
    }
}
