package org.kirakara.server.submission;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.kirakara.server.artist.ArtistQueryService;
import org.kirakara.server.artist.ArtistRepository;
import org.kirakara.server.artist.ArtistSuggestion;
import org.kirakara.server.asset.DraftUploadCleanupService;
import org.kirakara.server.audit.AuditLogService;
import org.kirakara.server.auth.AuthenticatedUser;
import org.kirakara.server.category.CategoryRepository;
import org.kirakara.server.common.api.ApiException;
import org.kirakara.server.common.api.PageResponse;
import org.kirakara.server.common.api.PublicId;
import org.kirakara.server.common.text.SearchNormalizer;
import org.kirakara.server.song.SongDetail;
import org.kirakara.server.song.SongRepository;
import org.kirakara.server.tag.TagRepository;
import org.kirakara.server.tag.TagStatus;
import org.kirakara.server.tag.TagView;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SubmissionService {

    private static final Set<String> REQUIRED_NEW_SONG_RESOURCES =
            Set.of("video", "vocal", "inst", "krl");

    private final SubmissionRepository repository;
    private final ArtistRepository artistRepository;
    private final ArtistQueryService artistQueryService;
    private final CategoryRepository categoryRepository;
    private final TagRepository tagRepository;
    private final SongRepository songRepository;
    private final ArtistLineKeywordExtractor keywordExtractor;
    private final AuditLogService auditLogService;
    private final DraftUploadCleanupService draftUploadCleanupService;

    public SubmissionService(
            SubmissionRepository repository,
            ArtistRepository artistRepository,
            ArtistQueryService artistQueryService,
            CategoryRepository categoryRepository,
            TagRepository tagRepository,
            SongRepository songRepository,
            ArtistLineKeywordExtractor keywordExtractor,
            AuditLogService auditLogService,
            DraftUploadCleanupService draftUploadCleanupService) {
        this.repository = repository;
        this.artistRepository = artistRepository;
        this.artistQueryService = artistQueryService;
        this.categoryRepository = categoryRepository;
        this.tagRepository = tagRepository;
        this.songRepository = songRepository;
        this.keywordExtractor = keywordExtractor;
        this.auditLogService = auditLogService;
        this.draftUploadCleanupService = draftUploadCleanupService;
    }

    @Transactional
    public SubmissionDetail create(
            SubmissionCreateRequest request, AuthenticatedUser actor) {
        if (request.type() == SubmissionType.UPDATE_SONG) {
            return beginSongEdit(request.targetSongId(), actor);
        }
        return createNew(request, actor);
    }

    private SubmissionDetail createNew(
            SubmissionCreateRequest request, AuthenticatedUser actor) {
        Long targetSongId = validateTarget(request.type(), request.targetSongId());
        long id = repository.createDraft(actor.id(), request.type(), targetSongId);
        if (targetSongId != null) {
            repository.seedFromSong(id, targetSongId);
        }
        auditLogService.record(
                actor,
                "SUBMISSION_CREATED",
                "submission",
                id,
                "创建" + typeLabel(request.type()) + "草稿");
        return requireDetail(id, actor);
    }

    @Transactional
    public SubmissionDetail beginSongEdit(String targetSongPublicId, AuthenticatedUser actor) {
        long targetSongId = validateTarget(SubmissionType.UPDATE_SONG, targetSongPublicId);
        if (!repository.lockTargetSong(targetSongId)) {
            throw badRequest("submission_target_invalid", "目标歌曲不存在或已删除");
        }
        return repository.findOpenSongUpdate(actor.id(), targetSongId)
                .map(summary -> requireDetail(PublicId.parse(summary.id()), actor))
                .orElseGet(() -> createNew(
                        new SubmissionCreateRequest(
                                SubmissionType.UPDATE_SONG, targetSongPublicId),
                        actor));
    }

    @Transactional(readOnly = true)
    public PageResponse<SubmissionSummary> findPage(
            String query,
            SubmissionType type,
            SubmissionStatus status,
            int page,
            int pageSize,
            AuthenticatedUser actor) {
        return repository.findPage(actor.id(), query, type, status, page, pageSize);
    }

    @Transactional(readOnly = true)
    public SubmissionDetail require(String publicId, AuthenticatedUser actor) {
        return requireDetail(PublicId.parse(publicId), actor);
    }

    @Transactional(readOnly = true)
    public SubmissionDetail requireForReview(long id) {
        SubmissionSummary summary = repository.findSummary(id)
                .orElseThrow(SubmissionService::notFound);
        return assembleDetail(summary);
    }

    @Transactional
    public SubmissionDetail update(
            String publicId,
            SubmissionDraftRequest request,
            AuthenticatedUser actor) {
        long id = PublicId.parse(publicId);
        SubmissionSummary existing = requireOwnedDraft(id, actor);
        PreparedDraft prepared = prepareDraft(id, request);
        repository.updateCore(
                id,
                request.title().strip(),
                request.artistLine(),
                prepared.primaryArtistId(),
                normalizeCoverColor(request.coverColor()),
                cleanNullable(request.submitterMessage()));
        repository.replaceArtists(id, prepared.artists());
        repository.replaceCategories(id, prepared.categoryIds());
        repository.replaceTags(id, prepared.tags());
        repository.replaceSearchHints(id, prepared.searchHints());
        auditLogService.record(
                actor,
                "SUBMISSION_UPDATED",
                "submission",
                id,
                "保存" + typeLabel(SubmissionType.valueOf(existing.type())) + "草稿");
        return requireDetail(id, actor);
    }

    @Transactional
    public ArtistMatchResult matchArtists(String publicId, AuthenticatedUser actor) {
        long id = PublicId.parse(publicId);
        SubmissionSummary summary = requireOwnedDraft(id, actor);
        List<ArtistMatchResult.KeywordMatch> matches = keywordMatches(summary.artistLine());
        List<SubmissionDetail.ArtistRef> existing = repository.findArtists(id);
        List<SubmissionRepository.ArtistRow> combined = new ArrayList<>();
        Set<Long> occupiedArtistIds = new HashSet<>();
        for (SubmissionDetail.ArtistRef artist : existing) {
            if (!artist.matchSource().equals(SubmissionMatchSource.AUTO.name())) {
                long artistId = PublicId.parse(artist.id());
                combined.add(new SubmissionRepository.ArtistRow(
                        artistId,
                        artist.role(),
                        artist.display(),
                        SubmissionMatchSource.valueOf(artist.matchSource()),
                        null));
                occupiedArtistIds.add(artistId);
            }
        }

        for (ArtistMatchResult.KeywordMatch match : matches) {
            if (match.recommendedArtistId() == null) {
                continue;
            }
            ArtistSuggestion suggestion = match.suggestions().stream()
                    .filter(candidate -> candidate.id().equals(match.recommendedArtistId()))
                    .findFirst()
                    .orElseThrow();
            long artistId = PublicId.parse(suggestion.id());
            if (!occupiedArtistIds.add(artistId)) {
                continue;
            }
            BigDecimal score = suggestion.matchType().equals("NAME_EXACT")
                    ? new BigDecimal("1.0000")
                    : new BigDecimal("0.9500");
            combined.add(new SubmissionRepository.ArtistRow(
                    artistId,
                    suggestedRole(suggestion.type()),
                    true,
                    SubmissionMatchSource.AUTO,
                    score));
        }
        repository.replaceArtists(id, combined);
        if (summary.primaryArtistId() != null
                && combined.stream().noneMatch(row ->
                        Long.toString(row.artistId()).equals(summary.primaryArtistId()))) {
            repository.updatePrimaryArtist(id, null);
        }
        auditLogService.record(
                actor,
                "SUBMISSION_ARTISTS_MATCHED",
                "submission",
                id,
                "根据外显歌手字段重新生成自动匹配建议");
        return new ArtistMatchResult(requireDetail(id, actor), matches);
    }

    @Transactional
    public SubmissionDetail submit(String publicId, AuthenticatedUser actor) {
        long id = PublicId.parse(publicId);
        requireOwnedDraft(id, actor);
        SubmissionDetail detail = requireDetail(id, actor);
        if (!detail.validation().validForSubmit()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "submission_not_ready",
                    "投稿仍有必须解决的校验问题");
        }
        repository.markSubmitted(id);
        auditLogService.record(
                actor,
                "SUBMISSION_SUBMITTED",
                "submission",
                id,
                "提交投稿并等待审核");
        return requireDetail(id, actor);
    }

    @Transactional
    public void delete(String publicId, AuthenticatedUser actor) {
        long id = PublicId.parse(publicId);
        SubmissionSummary summary = repository.lockSummary(id)
                .filter(value -> value.submitterId().equals(Long.toString(actor.id())))
                .orElseThrow(SubmissionService::notFound);
        if (summary.status().equals(SubmissionStatus.APPROVED.name())
                || summary.status().equals(SubmissionStatus.PUBLISHED.name())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "submission_already_approved",
                    "已通过或已发布的投稿不能删除");
        }
        repository.markDeleted(id);
        draftUploadCleanupService.scheduleForDeletedSubmission(id);
        auditLogService.record(
                actor,
                "SUBMISSION_DELETED",
                "submission",
                id,
                "投稿者撤掉未通过投稿");
    }

    @Transactional
    public SubmissionDetail reopen(String publicId, AuthenticatedUser actor) {
        long id = PublicId.parse(publicId);
        SubmissionSummary summary = repository.lockSummary(id)
                .filter(value -> value.submitterId().equals(Long.toString(actor.id())))
                .orElseThrow(SubmissionService::notFound);
        if (!summary.status().equals(SubmissionStatus.REJECTED.name())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "submission_not_reopenable",
                    "只有已驳回的投稿可以重新编辑");
        }
        repository.markDraft(id);
        auditLogService.record(
                actor,
                "SUBMISSION_REOPENED",
                "submission",
                id,
                "投稿者按审核反馈重新编辑");
        return requireDetail(id, actor);
    }

    private PreparedDraft prepareDraft(long submissionId, SubmissionDraftRequest request) {
        List<SubmissionDetail.ArtistRef> existingArtists = repository.findArtists(submissionId);
        Map<String, SubmissionDetail.ArtistRef> existingAuto = new HashMap<>();
        for (SubmissionDetail.ArtistRef existing : existingArtists) {
            if (existing.matchSource().equals(SubmissionMatchSource.AUTO.name())) {
                existingAuto.put(artistKey(PublicId.parse(existing.id()), existing.role()), existing);
            }
        }

        List<SubmissionRepository.ArtistRow> artists = new ArrayList<>();
        Set<String> artistKeys = new HashSet<>();
        Set<Long> artistIds = new LinkedHashSet<>();
        for (int index = 0; index < request.artists().size(); index++) {
            SubmissionArtistInput input = request.artists().get(index);
            long artistId = PublicId.parse(input.artistId());
            String role = input.role().strip().toLowerCase(Locale.ROOT);
            String key = artistKey(artistId, role);
            if (!artistKeys.add(key)) {
                throw badRequest("submission_artist_duplicate", "同一歌手角色不能重复");
            }
            artistIds.add(artistId);
            SubmissionDetail.ArtistRef auto = existingAuto.get(key);
            boolean unchangedAuto = input.matchSource() == SubmissionMatchSource.AUTO
                    && auto != null
                    && auto.order() == index
                    && auto.display() == input.display();
            if (input.matchSource() == SubmissionMatchSource.REVIEWER) {
                throw badRequest(
                        "submission_match_source_forbidden",
                        "投稿者不能写入 REVIEWER 匹配来源");
            }
            artists.add(new SubmissionRepository.ArtistRow(
                    artistId,
                    role,
                    input.display(),
                    unchangedAuto ? SubmissionMatchSource.AUTO : SubmissionMatchSource.USER,
                    unchangedAuto ? auto.matchScore() : null));
        }
        if (artistRepository.countAvailableForSubmissionByIds(artistIds) != artistIds.size()) {
            throw badRequest(
                    "submission_artist_invalid", "关联歌手不存在、已停用或已被驳回");
        }

        Long primaryArtistId = request.primaryArtistId() == null
                ? null
                : PublicId.parse(request.primaryArtistId());
        if (primaryArtistId != null && !artistIds.contains(primaryArtistId)) {
            throw badRequest(
                    "submission_primary_artist_invalid", "主歌手必须存在于关联歌手中");
        }

        List<Long> categoryIds = uniqueIds(
                request.categoryIds(), "submission_category_duplicate", "歌曲分类不能重复");
        if (categoryRepository.countActiveByIdsAndType(
                        new LinkedHashSet<>(categoryIds), "song")
                != categoryIds.size()) {
            throw badRequest(
                    "submission_category_invalid", "歌曲分类不存在、已停用或类型不正确");
        }

        List<SubmissionRepository.TagRow> tags = prepareTags(request.tags());
        List<String> searchHints = uniqueSearchHints(request.searchHints());
        return new PreparedDraft(artists, categoryIds, tags, searchHints, primaryArtistId);
    }

    private List<SubmissionRepository.TagRow> prepareTags(List<SubmissionTagInput> inputs) {
        if (inputs.size() > SubmissionLimits.MAX_TAGS) {
            throw badRequest(
                    "submission_tag_limit",
                    "每首投稿最多绑定 " + SubmissionLimits.MAX_TAGS + " 个标签");
        }
        Set<Long> ids = new LinkedHashSet<>();
        for (SubmissionTagInput input : inputs) {
            if (!ids.add(PublicId.parse(input.tagId()))) {
                throw badRequest("submission_tag_duplicate", "同一标签不能重复绑定");
            }
        }
        Map<Long, TagView> tagsById = new HashMap<>();
        for (TagView tag : tagRepository.findByIds(ids)) {
            tagsById.put(PublicId.parse(tag.id()), tag);
        }
        if (tagsById.size() != ids.size()) {
            throw badRequest("submission_tag_invalid", "标签不存在");
        }

        List<SubmissionRepository.TagRow> result = new ArrayList<>();
        for (SubmissionTagInput input : inputs) {
            long id = PublicId.parse(input.tagId());
            TagView tag = tagsById.get(id);
            TagStatus status = TagStatus.valueOf(tag.status());
            if (status != TagStatus.ACTIVE && status != TagStatus.PENDING) {
                throw badRequest(
                        "submission_tag_invalid", "已停用或已合并标签不能绑定到投稿");
            }
            if (input.resolution() == SubmissionTagResolution.NEW_PENDING
                    && status != TagStatus.PENDING) {
                throw badRequest(
                        "submission_tag_resolution_invalid",
                        "NEW_PENDING 必须指向待审核标签");
            }
            if (input.resolution() != SubmissionTagResolution.MATCHED
                    && input.resolution() != SubmissionTagResolution.NEW_PENDING) {
                throw badRequest(
                        "submission_tag_resolution_forbidden",
                        "投稿者只能保存 MATCHED 或 NEW_PENDING 标签");
            }
            result.add(new SubmissionRepository.TagRow(
                    id, input.submittedText().strip(), input.resolution()));
        }
        return result;
    }

    private List<String> uniqueSearchHints(List<String> inputs) {
        Map<String, String> unique = new LinkedHashMap<>();
        for (String input : inputs) {
            String value = input.strip();
            String normalized = SearchNormalizer.normalize(value);
            if (normalized.isBlank()) {
                throw badRequest(
                        "submission_search_hint_blank", "搜索提示不能为空");
            }
            unique.putIfAbsent(normalized, value);
        }
        return new ArrayList<>(unique.values());
    }

    private SubmissionDetail requireDetail(long id, AuthenticatedUser actor) {
        SubmissionSummary summary = repository.findSummary(id)
                .filter(value -> value.submitterId().equals(Long.toString(actor.id())))
                .orElseThrow(SubmissionService::notFound);
        return assembleDetail(summary);
    }

    private SubmissionDetail assembleDetail(SubmissionSummary summary) {
        long id = PublicId.parse(summary.id());
        List<SubmissionDetail.ArtistRef> artists = repository.findArtists(id);
        List<SubmissionDetail.CategoryRef> categories = repository.findCategories(id);
        List<SubmissionDetail.TagRef> tags = repository.findTags(id);
        List<String> hints = repository.findSearchHints(id);
        List<SubmissionDetail.FileRef> files = repository.findFiles(id);
        SubmissionValidation validation = validate(summary, artists, tags, files);
        return new SubmissionDetail(
                summary, artists, categories, tags, hints, files, validation);
    }

    private SubmissionValidation validate(
            SubmissionSummary summary,
            List<SubmissionDetail.ArtistRef> artists,
            List<SubmissionDetail.TagRef> tags,
            List<SubmissionDetail.FileRef> files) {
        List<SubmissionValidation.Issue> issues = new ArrayList<>();
        if (summary.title().isBlank()) {
            issues.add(error("title_required", "title", "提交前必须填写歌曲标题"));
        }
        if (summary.artistLine().isBlank()) {
            issues.add(error(
                    "artist_line_required", "artistLine", "提交前必须填写外显歌手文本"));
        }

        Set<String> associatedArtistIds = new HashSet<>();
        artists.forEach(artist -> associatedArtistIds.add(artist.id()));
        Set<String> associatedArtistNames = new HashSet<>();
        artists.forEach(artist ->
                associatedArtistNames.add(SearchNormalizer.normalize(artist.name())));
        List<String> unmatchedKeywords = new ArrayList<>();
        for (ArtistMatchResult.KeywordMatch match : keywordMatches(summary.artistLine())) {
            boolean matchedById = match.recommendedArtistId() != null
                    && associatedArtistIds.contains(match.recommendedArtistId());
            boolean matchedByName = associatedArtistNames.contains(
                    SearchNormalizer.normalize(match.keyword()));
            if (!matchedById && !matchedByName) {
                unmatchedKeywords.add(match.keyword());
            }
        }
        if (!unmatchedKeywords.isEmpty()) {
            issues.add(warning(
                    "artist_keywords_unmatched",
                    "artists",
                    "仍有未关联或无可靠匹配的歌手关键词，可手动修正或保留为空"));
        }

        List<String> pendingArtistNames = artists.stream()
                .filter(artist -> artist.status().equals("PENDING"))
                .map(SubmissionDetail.ArtistRef::name)
                .toList();
        if (!pendingArtistNames.isEmpty()) {
            issues.add(warning(
                    "pending_artists_present",
                    "artists",
                    "投稿包含待审核歌手；歌手通过后才能批准歌曲"));
        }

        List<String> pendingTagNames = tags.stream()
                .filter(tag -> tag.status().equals(TagStatus.PENDING.name()))
                .map(SubmissionDetail.TagRef::name)
                .toList();
        if (!pendingTagNames.isEmpty()) {
            issues.add(warning(
                    "pending_tags_present", "tags", "投稿包含待审核标签"));
        }

        Set<String> readyTypes = new HashSet<>();
        files.stream()
                .filter(file -> file.state().equals("READY"))
                .forEach(file -> readyTypes.add(file.type()));
        List<String> missingResources = new ArrayList<>();
        SubmissionType type = SubmissionType.valueOf(summary.type());
        if (type == SubmissionType.NEW_SONG) {
            REQUIRED_NEW_SONG_RESOURCES.stream()
                    .filter(required -> !readyTypes.contains(required))
                    .sorted()
                    .forEach(missingResources::add);
            if (!missingResources.isEmpty()) {
                issues.add(error(
                        "required_resources_missing",
                        "files",
                        "新歌缺少发布所需资源，请上传或登记资源"));
            }
        } else if (type == SubmissionType.REPLACE_MEDIA && readyTypes.isEmpty()) {
            missingResources.add("replacement");
            issues.add(error(
                    "replacement_resource_missing",
                    "files",
                    "资源替换投稿至少需要一个就绪资源"));
        }

        boolean valid = issues.stream().noneMatch(issue -> issue.level().equals("ERROR"));
        return new SubmissionValidation(
                valid,
                issues,
                unmatchedKeywords,
                pendingArtistNames,
                pendingTagNames,
                missingResources);
    }

    private List<ArtistMatchResult.KeywordMatch> keywordMatches(String artistLine) {
        List<ArtistMatchResult.KeywordMatch> result = new ArrayList<>();
        for (String keyword : keywordExtractor.extract(artistLine)) {
            List<ArtistSuggestion> suggestions = artistQueryService.suggest(keyword, 5);
            String recommendedId = suggestions.stream()
                    .filter(candidate -> candidate.matchType().equals("NAME_EXACT")
                            || candidate.matchType().equals("ALIAS_EXACT"))
                    .map(ArtistSuggestion::id)
                    .findFirst()
                    .orElse(null);
            result.add(new ArtistMatchResult.KeywordMatch(
                    keyword, recommendedId, suggestions));
        }
        return result;
    }

    private SubmissionSummary requireOwnedDraft(long id, AuthenticatedUser actor) {
        SubmissionSummary summary = repository.lockSummary(id)
                .filter(value -> value.submitterId().equals(Long.toString(actor.id())))
                .orElseThrow(SubmissionService::notFound);
        if (!summary.status().equals(SubmissionStatus.DRAFT.name())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "submission_not_draft",
                    "只有草稿状态的投稿可以修改");
        }
        return summary;
    }

    private Long validateTarget(SubmissionType type, String targetSongPublicId) {
        if (type == SubmissionType.NEW_SONG) {
            if (targetSongPublicId != null) {
                throw badRequest(
                        "submission_target_forbidden", "新歌投稿不能指定现有歌曲");
            }
            return null;
        }
        if (targetSongPublicId == null) {
            throw badRequest(
                    "submission_target_required", "歌曲更新投稿必须指定目标歌曲");
        }
        long targetId = PublicId.parse(targetSongPublicId);
        SongDetail song = songRepository.findById(targetId)
                .filter(value -> !value.status().equals("DELETED"))
                .orElseThrow(() -> badRequest(
                        "submission_target_invalid", "目标歌曲不存在或已删除"));
        return PublicId.parse(song.id());
    }

    private static List<Long> uniqueIds(
            List<String> publicIds, String code, String message) {
        Set<Long> unique = new LinkedHashSet<>();
        for (String publicId : publicIds) {
            if (!unique.add(PublicId.parse(publicId))) {
                throw badRequest(code, message);
            }
        }
        return List.copyOf(unique);
    }

    private static String normalizeCoverColor(String value) {
        return value == null || value.isBlank()
                ? null
                : value.toUpperCase(Locale.ROOT);
    }

    private static String cleanNullable(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static String artistKey(long artistId, String role) {
        return artistId + ":" + role;
    }

    private static String suggestedRole(String artistType) {
        return switch (artistType) {
            case "character" -> "character_vocal";
            case "voice_actor" -> "voice_actor";
            case "vocal_synth" -> "vocal_synth";
            case "creator" -> "creator";
            case "circle" -> "circle";
            default -> "vocal";
        };
    }

    private static String typeLabel(SubmissionType type) {
        return switch (type) {
            case NEW_SONG -> "新歌";
            case EDIT_METADATA -> "元数据修改";
            case REPLACE_MEDIA -> "资源替换";
            case UPDATE_SONG -> "歌曲更新";
        };
    }

    private static SubmissionValidation.Issue error(
            String code, String field, String message) {
        return new SubmissionValidation.Issue("ERROR", code, field, message);
    }

    private static SubmissionValidation.Issue warning(
            String code, String field, String message) {
        return new SubmissionValidation.Issue("WARNING", code, field, message);
    }

    private static ApiException badRequest(String code, String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, code, message);
    }

    private static ApiException notFound() {
        return new ApiException(
                HttpStatus.NOT_FOUND, "submission_not_found", "投稿不存在");
    }

    private record PreparedDraft(
            List<SubmissionRepository.ArtistRow> artists,
            List<Long> categoryIds,
            List<SubmissionRepository.TagRow> tags,
            List<String> searchHints,
            Long primaryArtistId) {
    }
}
