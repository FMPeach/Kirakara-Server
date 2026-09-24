package org.kirakara.server.submission;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.kirakara.server.artist.ArtistRepository;
import org.kirakara.server.audit.AuditLogService;
import org.kirakara.server.auth.AuthenticatedUser;
import org.kirakara.server.category.CategoryRepository;
import org.kirakara.server.common.api.ApiException;
import org.kirakara.server.common.api.PageResponse;
import org.kirakara.server.common.api.PublicId;
import org.kirakara.server.common.text.SearchNormalizer;
import org.kirakara.server.publication.CatalogStateRepository;
import org.kirakara.server.song.SongDetail;
import org.kirakara.server.song.SongRepository;
import org.kirakara.server.tag.TagRepository;
import org.kirakara.server.tag.TagStatus;
import org.kirakara.server.tag.TagView;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SubmissionReviewService {

    private final SubmissionRepository submissionRepository;
    private final SubmissionReviewRepository reviewRepository;
    private final SubmissionService submissionService;
    private final ArtistRepository artistRepository;
    private final CategoryRepository categoryRepository;
    private final TagRepository tagRepository;
    private final SongRepository songRepository;
    private final CatalogStateRepository catalogStateRepository;
    private final AuditLogService auditLogService;

    public SubmissionReviewService(
            SubmissionRepository submissionRepository,
            SubmissionReviewRepository reviewRepository,
            SubmissionService submissionService,
            ArtistRepository artistRepository,
            CategoryRepository categoryRepository,
            TagRepository tagRepository,
            SongRepository songRepository,
            CatalogStateRepository catalogStateRepository,
            AuditLogService auditLogService) {
        this.submissionRepository = submissionRepository;
        this.reviewRepository = reviewRepository;
        this.submissionService = submissionService;
        this.artistRepository = artistRepository;
        this.categoryRepository = categoryRepository;
        this.tagRepository = tagRepository;
        this.songRepository = songRepository;
        this.catalogStateRepository = catalogStateRepository;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public PageResponse<SubmissionSummary> findPage(
            String query,
            SubmissionType type,
            SubmissionStatus status,
            int page,
            int pageSize) {
        if (status == SubmissionStatus.DRAFT) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "review_status_invalid",
                    "审核队列不能查询未提交草稿");
        }
        return submissionRepository.findReviewPage(query, type, status, page, pageSize);
    }

    @Transactional(readOnly = true)
    public SubmissionReviewDetail require(String publicId) {
        long id = PublicId.parse(publicId);
        SubmissionSummary summary = requireVisibleSummary(id);
        return detail(summary);
    }

    @Transactional
    public SubmissionReviewDetail start(String publicId, AuthenticatedUser actor) {
        long id = PublicId.parse(publicId);
        SubmissionSummary summary = lock(id);
        if (summary.status().equals(SubmissionStatus.REVIEWING.name())) {
            if (summary.reviewerId() != null
                    && summary.reviewerId().equals(Long.toString(actor.id()))) {
                return detail(summary);
            }
            throw conflict("review_already_claimed", "该投稿已由其他审核员领取");
        }
        if (!summary.status().equals(SubmissionStatus.SUBMITTED.name())) {
            throw conflict("review_not_startable", "只有已提交投稿可以开始审核");
        }
        reviewRepository.assignReviewer(id, actor.id());
        reviewRepository.insertAction(id, actor.id(), "START_REVIEW", null);
        auditLogService.record(
                actor,
                "SUBMISSION_REVIEW_STARTED",
                "submission",
                id,
                "领取投稿并开始审核");
        return detail(requireVisibleSummary(id));
    }

    @Transactional
    public SubmissionReviewDetail update(
            String publicId,
            SubmissionReviewUpdateRequest request,
            AuthenticatedUser actor) {
        long id = PublicId.parse(publicId);
        requireAssignedReview(id, actor);
        PreparedReview prepared = prepare(request);
        reviewRepository.updateReviewCore(
                id,
                request.title().strip(),
                request.artistLine(),
                prepared.primaryArtistId(),
                normalizeCoverColor(request.coverColor()),
                cleanNullable(request.reviewerMessage()));
        submissionRepository.replaceArtists(id, prepared.artists());
        submissionRepository.replaceCategories(id, prepared.categoryIds());
        submissionRepository.replaceTags(id, prepared.tags());
        submissionRepository.replaceSearchHints(id, prepared.searchHints());
        reviewRepository.insertAction(
                id, actor.id(), "UPDATE", cleanNullable(request.reviewerMessage()));
        auditLogService.record(
                actor,
                "SUBMISSION_REVIEW_UPDATED",
                "submission",
                id,
                "审核员修正投稿元数据和关联");
        return detail(requireVisibleSummary(id));
    }

    @Transactional
    public SubmissionReviewDetail reject(
            String publicId,
            RejectSubmissionRequest request,
            AuthenticatedUser actor) {
        long id = PublicId.parse(publicId);
        requireAssignedReview(id, actor);
        String message = request.message().strip();
        reviewRepository.reject(id, actor.id(), message);
        reviewRepository.insertAction(id, actor.id(), "REJECT", message);
        auditLogService.record(
                actor,
                "SUBMISSION_REJECTED",
                "submission",
                id,
                "驳回投稿：" + message);
        return detail(requireVisibleSummary(id));
    }

    @Transactional
    public SubmissionReviewDetail approve(
            String publicId,
            ApproveSubmissionRequest request,
            AuthenticatedUser actor) {
        long id = PublicId.parse(publicId);
        SubmissionSummary summary = requireAssignedReview(id, actor);
        SubmissionDetail submission = submissionService.requireForReview(id);
        if (!submission.validation().validForSubmit()) {
            throw conflict("submission_not_approvable", "投稿仍有必须解决的校验问题");
        }
        Set<Long> publicationArtistIds = new LinkedHashSet<>();
        submission.artists().forEach(artist ->
                publicationArtistIds.add(PublicId.parse(artist.id())));
        if (artistRepository.countActiveByIds(publicationArtistIds)
                != publicationArtistIds.size()) {
            throw conflict(
                    "review_pending_artist",
                    "投稿仍包含待审核或不可用歌手，请先完成歌手审核或修正关联");
        }

        SubmissionType type = SubmissionType.valueOf(summary.type());
        long songId;
        SubmissionReviewRepository.SongState target = null;
        if (type == SubmissionType.NEW_SONG) {
            songId = reviewRepository.createPublishedSong(summary);
        } else {
            songId = PublicId.parse(summary.targetSongId());
            target = reviewRepository.lockSong(songId);
            if (target == null || target.status().equals("DELETED")) {
                throw conflict("review_target_missing", "目标歌曲不存在或已删除");
            }
            reviewRepository.updateSongCore(songId, summary);
        }

        reviewRepository.replaceSongArtists(songId, submission.artists());
        reviewRepository.replaceSongCategories(songId, submission.categories());
        reviewRepository.replaceSongSearchHints(songId, submission.searchHints());
        List<Long> publishedTagIds = resolveTags(submission.tags(), actor);
        reviewRepository.replaceSongTags(songId, publishedTagIds);

        Long revisionId = target == null ? null : target.currentRevisionId();
        boolean updatesMedia = submission.files().stream()
                .anyMatch(file -> file.state().equals("READY"));
        if (type == SubmissionType.NEW_SONG) {
            revisionId = reviewRepository.createMediaRevision(
                    songId,
                    null,
                    id,
                    actor.id(),
                    "新歌投稿 #" + id + " 批准发布");
        } else if (type == SubmissionType.REPLACE_MEDIA
                || (type == SubmissionType.UPDATE_SONG && updatesMedia)) {
            if (target.currentRevisionId() == null) {
                throw conflict("target_revision_missing", "目标歌曲没有可继承的当前媒体 revision");
            }
            revisionId = reviewRepository.createMediaRevision(
                    songId,
                    target.currentRevisionId(),
                    id,
                    actor.id(),
                    "歌曲更新投稿 #" + id + " 批准发布");
        }
        if ((type == SubmissionType.NEW_SONG
                || type == SubmissionType.REPLACE_MEDIA
                || (type == SubmissionType.UPDATE_SONG && updatesMedia))
                && !reviewRepository.revisionHasPublishableAssets(revisionId)) {
            throw conflict(
                    "published_revision_incomplete",
                    "发布 revision 缺少 video、vocal、inst、krl 或可用位置");
        }

        String message = cleanNullable(request.message());
        if (message == null) {
            message = summary.reviewerMessage();
        }
        reviewRepository.publishSubmission(id, actor.id(), message, songId, revisionId);
        reviewRepository.insertAction(id, actor.id(), "APPROVE", message);
        catalogStateRepository.markDirty();
        auditLogService.record(
                actor,
                "SUBMISSION_APPROVED_PUBLISHED",
                "submission",
                id,
                "批准投稿并发布到歌曲 #" + songId
                        + (revisionId == null ? "" : "，媒体 revision #" + revisionId));
        return detail(requireVisibleSummary(id));
    }

    private List<Long> resolveTags(
            List<SubmissionDetail.TagRef> submissionTags, AuthenticatedUser actor) {
        Set<Long> result = new LinkedHashSet<>();
        for (SubmissionDetail.TagRef reference : submissionTags) {
            SubmissionTagResolution resolution =
                    SubmissionTagResolution.valueOf(reference.resolution());
            if (resolution == SubmissionTagResolution.REJECTED) {
                continue;
            }
            long tagId = PublicId.parse(reference.id());
            TagView tag = tagRepository.lockById(tagId)
                    .orElseThrow(() -> conflict("review_tag_missing", "投稿标签不存在"));
            TagStatus status = TagStatus.valueOf(tag.status());
            if (status == TagStatus.MERGED) {
                tagId = PublicId.parse(tag.mergedIntoId());
                TagView target = tagRepository.lockById(tagId)
                        .orElseThrow(() -> conflict(
                                "review_tag_merge_target_missing", "合并后的目标标签不存在"));
                if (TagStatus.valueOf(target.status()) != TagStatus.ACTIVE) {
                    throw conflict(
                            "review_tag_merge_target_inactive", "合并后的目标标签不可用");
                }
            } else if (status == TagStatus.PENDING) {
                String name = reference.submittedText().strip();
                String normalized = SearchNormalizer.normalize(name);
                tagRepository.lockNormalizedTerms(List.of(normalized));
                if (tagRepository.hasDuplicateTerm(List.of(normalized), tagId)) {
                    throw conflict(
                            "review_tag_duplicate",
                            "待审核标签“" + name + "”与现有标签或别名重复，请改为绑定已有标签");
                }
                try {
                    tagRepository.update(tagId, name, normalized, TagStatus.ACTIVE);
                } catch (DataIntegrityViolationException exception) {
                    throw conflict(
                            "review_tag_duplicate",
                            "待审核标签与现有标签重复，请改为绑定已有标签");
                }
                auditLogService.record(
                        actor,
                        "TAG_APPROVED_DURING_REVIEW",
                        "tag",
                        tagId,
                        "审核投稿时批准标签“" + name + "”");
            } else if (status != TagStatus.ACTIVE) {
                throw conflict("review_tag_inactive", "投稿包含已停用标签");
            }
            result.add(tagId);
        }
        return List.copyOf(result);
    }

    private PreparedReview prepare(SubmissionReviewUpdateRequest request) {
        List<SubmissionRepository.ArtistRow> artists = new ArrayList<>();
        Set<String> artistKeys = new HashSet<>();
        Set<Long> artistIds = new LinkedHashSet<>();
        for (SubmissionArtistInput input : request.artists()) {
            long artistId = PublicId.parse(input.artistId());
            String role = input.role().strip().toLowerCase(Locale.ROOT);
            if (!artistKeys.add(artistId + ":" + role)) {
                throw badRequest("review_artist_duplicate", "同一歌手角色不能重复");
            }
            artistIds.add(artistId);
            artists.add(new SubmissionRepository.ArtistRow(
                    artistId, role, input.display(), SubmissionMatchSource.REVIEWER, null));
        }
        if (artistRepository.countAvailableForSubmissionByIds(artistIds)
                != artistIds.size()) {
            throw badRequest("review_artist_invalid", "关联歌手不存在、已停用或已被驳回");
        }
        Long primaryArtistId = request.primaryArtistId() == null
                ? null
                : PublicId.parse(request.primaryArtistId());
        if (primaryArtistId != null && !artistIds.contains(primaryArtistId)) {
            throw badRequest("review_primary_artist_invalid", "主歌手必须存在于关联歌手中");
        }

        List<Long> categoryIds = uniqueIds(request.categoryIds());
        if (categoryRepository.countActiveByIdsAndType(
                        new LinkedHashSet<>(categoryIds), "song")
                != categoryIds.size()) {
            throw badRequest("review_category_invalid", "歌曲分类不存在、已停用或类型不正确");
        }

        List<SubmissionRepository.TagRow> tags = prepareTags(request.tags());
        List<String> hints = uniqueHints(request.searchHints());
        return new PreparedReview(artists, categoryIds, tags, hints, primaryArtistId);
    }

    private List<SubmissionRepository.TagRow> prepareTags(List<SubmissionTagInput> inputs) {
        Set<Long> ids = new LinkedHashSet<>();
        for (SubmissionTagInput input : inputs) {
            if (!ids.add(PublicId.parse(input.tagId()))) {
                throw badRequest("review_tag_duplicate", "同一标签不能重复绑定");
            }
        }
        Map<Long, TagView> byId = new HashMap<>();
        for (TagView tag : tagRepository.findByIds(ids)) {
            byId.put(PublicId.parse(tag.id()), tag);
        }
        if (byId.size() != ids.size()) {
            throw badRequest("review_tag_invalid", "标签不存在");
        }

        List<SubmissionRepository.TagRow> result = new ArrayList<>();
        for (SubmissionTagInput input : inputs) {
            long id = PublicId.parse(input.tagId());
            TagStatus status = TagStatus.valueOf(byId.get(id).status());
            SubmissionTagResolution resolution = input.resolution();
            boolean valid = switch (status) {
                case ACTIVE -> resolution == SubmissionTagResolution.MATCHED
                        || resolution == SubmissionTagResolution.REJECTED;
                case PENDING -> resolution == SubmissionTagResolution.NEW_PENDING
                        || resolution == SubmissionTagResolution.MATCHED
                        || resolution == SubmissionTagResolution.REJECTED;
                case MERGED -> resolution == SubmissionTagResolution.MERGED
                        || resolution == SubmissionTagResolution.REJECTED;
                case DISABLED -> resolution == SubmissionTagResolution.REJECTED;
            };
            if (!valid) {
                throw badRequest("review_tag_resolution_invalid", "标签处理结果与当前状态不匹配");
            }
            result.add(new SubmissionRepository.TagRow(
                    id, input.submittedText().strip(), resolution));
        }
        return result;
    }

    private List<Long> uniqueIds(List<String> values) {
        Set<Long> ids = new LinkedHashSet<>();
        for (String value : values) {
            if (!ids.add(PublicId.parse(value))) {
                throw badRequest("review_category_duplicate", "歌曲分类不能重复");
            }
        }
        return List.copyOf(ids);
    }

    private List<String> uniqueHints(List<String> values) {
        Map<String, String> unique = new LinkedHashMap<>();
        for (String input : values) {
            String value = input.strip();
            String normalized = SearchNormalizer.normalize(value);
            if (normalized.isBlank()) {
                throw badRequest("review_search_hint_blank", "搜索提示不能为空");
            }
            if (unique.putIfAbsent(normalized, value) != null) {
                throw badRequest("review_search_hint_duplicate", "搜索提示不能重复");
            }
        }
        return List.copyOf(unique.values());
    }

    private SubmissionSummary requireAssignedReview(long id, AuthenticatedUser actor) {
        SubmissionSummary summary = lock(id);
        if (!summary.status().equals(SubmissionStatus.REVIEWING.name())) {
            throw conflict("review_not_active", "投稿不处于审核中状态");
        }
        if (!Long.toString(actor.id()).equals(summary.reviewerId())) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "review_not_assigned",
                    "只有领取该投稿的审核员可以修改或决策");
        }
        return summary;
    }

    private SubmissionSummary lock(long id) {
        return submissionRepository.lockSummary(id)
                .orElseThrow(SubmissionReviewService::notFound);
    }

    private SubmissionSummary requireVisibleSummary(long id) {
        SubmissionSummary summary = submissionRepository.findSummary(id)
                .orElseThrow(SubmissionReviewService::notFound);
        if (summary.status().equals(SubmissionStatus.DRAFT.name())) {
            throw notFound();
        }
        return summary;
    }

    private SubmissionReviewDetail detail(SubmissionSummary summary) {
        SubmissionDetail submission = submissionService.requireForReview(
                PublicId.parse(summary.id()));
        SongDetail currentSong = summary.targetSongId() == null
                ? null
                : songRepository.findById(PublicId.parse(summary.targetSongId())).orElse(null);
        SongDetail publishedSong = summary.resultSongId() == null
                ? null
                : songRepository.findById(PublicId.parse(summary.resultSongId())).orElse(null);
        return new SubmissionReviewDetail(
                submission,
                currentSong,
                publishedSong,
                reviewRepository.findActions(PublicId.parse(summary.id())));
    }

    private static String normalizeCoverColor(String value) {
        return value == null || value.isBlank()
                ? null
                : value.toUpperCase(Locale.ROOT);
    }

    private static String cleanNullable(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static ApiException badRequest(String code, String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, code, message);
    }

    private static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "review_not_found", "待审核投稿不存在");
    }

    private record PreparedReview(
            List<SubmissionRepository.ArtistRow> artists,
            List<Long> categoryIds,
            List<SubmissionRepository.TagRow> tags,
            List<String> searchHints,
            Long primaryArtistId) {
    }
}
