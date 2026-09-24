package org.kirakara.server.artist;

import java.util.Locale;
import org.kirakara.server.audit.AuditLogService;
import org.kirakara.server.auth.AuthenticatedUser;
import org.kirakara.server.common.api.ApiException;
import org.kirakara.server.common.api.PageResponse;
import org.kirakara.server.common.api.PublicId;
import org.kirakara.server.common.text.SearchNormalizer;
import org.kirakara.server.publication.CatalogStateRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ArtistReviewService {

    private final ArtistReviewRepository reviewRepository;
    private final ArtistRepository artistRepository;
    private final CatalogStateRepository catalogStateRepository;
    private final AuditLogService auditLogService;

    public ArtistReviewService(
            ArtistReviewRepository reviewRepository,
            ArtistRepository artistRepository,
            CatalogStateRepository catalogStateRepository,
            AuditLogService auditLogService) {
        this.reviewRepository = reviewRepository;
        this.artistRepository = artistRepository;
        this.catalogStateRepository = catalogStateRepository;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public PageResponse<ArtistReviewSummary> findPage(
            String query, ArtistReviewStatus status, int page, int pageSize) {
        return reviewRepository.findPage(
                query,
                status == null ? ArtistReviewStatus.PENDING : status,
                page,
                pageSize);
    }

    @Transactional
    public ArtistReviewSummary approve(
            String publicId,
            ArtistReviewDecisionRequest request,
            AuthenticatedUser actor) {
        long id = PublicId.parse(publicId);
        ArtistReviewSummary review = requirePending(id);
        long artistId = PublicId.parse(review.artistId());
        ArtistDetail detail = artistRepository.findById(artistId).orElseThrow();
        String name = request.name().strip();
        String normalizedName = SearchNormalizer.normalize(name);
        artistRepository.lockNormalizedName(normalizedName);
        if (artistRepository.hasActiveNormalizedNameExcept(normalizedName, artistId)) {
            throw conflict(
                    "artist_review_duplicate",
                    "已有同名正式歌手，请在歌曲投稿中改为关联现有歌手");
        }
        artistRepository.update(
                artistId,
                name,
                normalizedName,
                request.type().strip().toLowerCase(Locale.ROOT),
                cleanNullable(request.note()),
                detail.artist().avatarUri(),
                ArtistStatus.ACTIVE);
        reviewRepository.decide(
                id,
                ArtistReviewStatus.APPROVED,
                actor.id(),
                cleanNullable(request.message()));
        catalogStateRepository.markDirty();
        auditLogService.record(
                actor,
                "ARTIST_REVIEW_APPROVED",
                "artist",
                artistId,
                "批准待审核歌手“" + name + "”");
        return reviewRepository.findById(id).orElseThrow();
    }

    @Transactional
    public ArtistReviewSummary reject(
            String publicId, RejectArtistRequest request, AuthenticatedUser actor) {
        long id = PublicId.parse(publicId);
        ArtistReviewSummary review = requirePending(id);
        long artistId = PublicId.parse(review.artistId());
        ArtistDetail detail = artistRepository.findById(artistId).orElseThrow();
        ArtistSummary artist = detail.artist();
        artistRepository.update(
                artistId,
                artist.name(),
                SearchNormalizer.normalize(artist.name()),
                artist.type(),
                artist.note(),
                artist.avatarUri(),
                ArtistStatus.DISABLED);
        String message = request.message().strip();
        reviewRepository.decide(id, ArtistReviewStatus.REJECTED, actor.id(), message);
        auditLogService.record(
                actor,
                "ARTIST_REVIEW_REJECTED",
                "artist",
                artistId,
                "驳回待审核歌手“" + artist.name() + "”：" + message);
        return reviewRepository.findById(id).orElseThrow();
    }

    private ArtistReviewSummary requirePending(long id) {
        ArtistReviewSummary review = reviewRepository.lockById(id)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "artist_review_not_found",
                        "歌手审核记录不存在"));
        if (!review.status().equals(ArtistReviewStatus.PENDING.name())) {
            throw conflict("artist_review_decided", "该歌手已经完成审核");
        }
        if (!review.artistStatus().equals(ArtistStatus.PENDING.name())) {
            throw conflict("artist_review_state_invalid", "歌手状态与审核记录不一致");
        }
        return review;
    }

    private static String cleanNullable(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }
}
