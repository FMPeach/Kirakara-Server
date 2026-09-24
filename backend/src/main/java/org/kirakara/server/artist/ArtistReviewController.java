package org.kirakara.server.artist;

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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/manage/artist-reviews")
@SecurityRequirement(name = "managementSession")
public class ArtistReviewController {

    private final ArtistReviewService service;

    public ArtistReviewController(ArtistReviewService service) {
        this.service = service;
    }

    @Operation(operationId = "listArtistReviews", summary = "分页读取待审核歌手")
    @GetMapping
    public PageResponse<ArtistReviewSummary> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) ArtistReviewStatus status,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        return service.findPage(q, status, page, pageSize);
    }

    @Operation(operationId = "approveArtistReview", summary = "批准待审核歌手")
    @PostMapping("/{id}/approve")
    public ArtistReviewSummary approve(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @Valid @RequestBody ArtistReviewDecisionRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return service.approve(id, request, actor);
    }

    @Operation(operationId = "rejectArtistReview", summary = "驳回待审核歌手")
    @PostMapping("/{id}/reject")
    public ArtistReviewSummary reject(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @Valid @RequestBody RejectArtistRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return service.reject(id, request, actor);
    }
}
