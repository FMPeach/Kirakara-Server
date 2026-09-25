package org.kirakara.server.artist;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.kirakara.server.audit.AuditLogService;
import org.kirakara.server.auth.AuthenticatedUser;
import org.kirakara.server.category.CategoryRepository;
import org.kirakara.server.common.api.ApiException;
import org.kirakara.server.common.api.PageResponse;
import org.kirakara.server.common.api.PublicId;
import org.kirakara.server.common.text.SearchNormalizer;
import org.kirakara.server.publication.CatalogStateRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ArtistManagementService {

    private final ArtistRepository repository;
    private final ArtistReviewRepository reviewRepository;
    private final CategoryRepository categoryRepository;
    private final AuditLogService auditLogService;
    private final CatalogStateRepository catalogStateRepository;

    public ArtistManagementService(
            ArtistRepository repository,
            ArtistReviewRepository reviewRepository,
            CategoryRepository categoryRepository,
            AuditLogService auditLogService,
            CatalogStateRepository catalogStateRepository) {
        this.repository = repository;
        this.reviewRepository = reviewRepository;
        this.categoryRepository = categoryRepository;
        this.auditLogService = auditLogService;
        this.catalogStateRepository = catalogStateRepository;
    }

    @Transactional
    public ArtistDetail createPending(
            PendingArtistRequest request, AuthenticatedUser actor) {
        String name = request.name().strip();
        String normalizedName = SearchNormalizer.normalize(name);
        repository.lockNormalizedName(normalizedName);
        ArtistSummary existing = repository.findByNormalizedName(normalizedName).orElse(null);
        if (existing != null) {
            if (existing.status().equals(ArtistStatus.ACTIVE.name())) {
                return repository.findById(PublicId.parse(existing.id())).orElseThrow();
            }
            if (existing.status().equals(ArtistStatus.PENDING.name())
                    && reviewRepository.existsByArtistId(PublicId.parse(existing.id()))) {
                return repository.findById(PublicId.parse(existing.id())).orElseThrow();
            }
            throw conflict("artist_pending_conflict", "同名歌手当前不可用于投稿");
        }
        long id = repository.create(
                name,
                normalizedName,
                "other",
                null,
                null,
                ArtistStatus.PENDING);
        reviewRepository.create(id, actor.id());
        auditLogService.record(
                actor,
                "ARTIST_PENDING_CREATED",
                "artist",
                id,
                "创建待审核歌手“" + name + "”");
        return repository.findById(id).orElseThrow();
    }

    @Transactional
    public ArtistDetail create(ArtistMutationRequest request, AuthenticatedUser actor) {
        PreparedArtist prepared = prepare(request);
        try {
            long id = repository.create(
                    prepared.name(),
                    SearchNormalizer.normalize(prepared.name()),
                    prepared.type(),
                    prepared.note(),
                    prepared.avatarUri(),
                    prepared.status());
            repository.replaceAliases(id, prepared.aliases());
            repository.replaceCategories(id, prepared.categoryIds());
            catalogStateRepository.markDirty();
            auditLogService.record(
                    actor, "ARTIST_CREATED", "artist", id, "创建歌手“" + prepared.name() + "”");
            return repository.findById(id).orElseThrow();
        } catch (DataIntegrityViolationException exception) {
            throw conflict("artist_conflict", "歌手数据与现有记录冲突");
        }
    }

    @Transactional
    public ArtistDetail update(
            String publicId,
            ArtistMutationRequest request,
            AuthenticatedUser actor) {
        long id = PublicId.parse(publicId);
        ArtistSummary existing = repository.lockSummary(id).orElseThrow(() -> new ApiException(
                HttpStatus.NOT_FOUND, "artist_not_found", "歌手不存在"));
        if (existing.status().equals(ArtistStatus.PENDING.name())) {
            throw conflict(
                    "artist_pending_review_required",
                    "待审核歌手必须在歌手审核中处理");
        }
        PreparedArtist prepared = prepare(request);
        try {
            repository.update(
                    id,
                    prepared.name(),
                    SearchNormalizer.normalize(prepared.name()),
                    prepared.type(),
                    prepared.note(),
                    prepared.avatarUri(),
                    prepared.status());
            repository.replaceAliases(id, prepared.aliases());
            repository.replaceCategories(id, prepared.categoryIds());
            catalogStateRepository.markDirty();
            auditLogService.record(
                    actor,
                    "ARTIST_UPDATED",
                    "artist",
                    id,
                    "更新歌手“" + existing.name() + "”为“" + prepared.name() + "”");
            return repository.findById(id).orElseThrow();
        } catch (DataIntegrityViolationException exception) {
            throw conflict("artist_conflict", "歌手数据与现有记录冲突");
        }
    }

    @Transactional(readOnly = true)
    public ArtistDeletePreview deletePreview(String publicId) {
        long id = PublicId.parse(publicId);
        ArtistSummary artist = repository.findById(id)
                .map(ArtistDetail::artist)
                .orElseThrow(ArtistManagementService::notFound);
        long songCount = repository.countSongReferences(id);
        return new ArtistDeletePreview(artist.id(), artist.name(), songCount, songCount == 0);
    }

    @Transactional(readOnly = true)
    public PageResponse<ArtistSongReference> songReferences(
            String publicId, int page, int pageSize) {
        long id = PublicId.parse(publicId);
        if (repository.findById(id).isEmpty()) {
            throw notFound();
        }
        return repository.findSongReferences(id, page, pageSize);
    }

    @Transactional
    public void delete(String publicId, AuthenticatedUser actor) {
        long id = PublicId.parse(publicId);
        ArtistSummary artist = repository.lockSummary(id)
                .orElseThrow(ArtistManagementService::notFound);
        long songCount = repository.countSongReferences(id);
        if (songCount > 0) {
            throw conflict(
                    "artist_in_use",
                    "还有 " + songCount + " 首歌曲绑定了这个歌手，请先解除关联");
        }
        try {
            repository.deleteAndDetachHistory(id);
        } catch (DataIntegrityViolationException exception) {
            throw conflict("artist_in_use", "歌手仍被其他数据引用，请刷新后重试");
        }
        catalogStateRepository.markDirty();
        auditLogService.record(
                actor,
                "ARTIST_DELETED",
                "artist",
                id,
                "删除零歌曲引用歌手“" + artist.name() + "”");
    }

    private PreparedArtist prepare(ArtistMutationRequest request) {
        if (request.status() == ArtistStatus.PENDING) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "artist_pending_status_forbidden",
                    "待审核歌手只能由投稿流程创建");
        }
        String name = request.name().strip();
        String normalizedName = SearchNormalizer.normalize(name);
        Map<String, ArtistAliasInput> aliases = new LinkedHashMap<>();
        for (ArtistAliasInput input : request.aliases()) {
            String alias = input.alias().strip();
            String normalized = SearchNormalizer.normalize(alias);
            if (normalized.equals(normalizedName)) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "artist_alias_matches_name",
                        "歌手别名不能与标准名重复");
            }
            if (aliases.putIfAbsent(
                            normalized,
                            new ArtistAliasInput(alias, cleanNullable(input.language())))
                    != null) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST, "artist_alias_duplicate", "歌手别名重复");
            }
        }

        Set<Long> categoryIds = new LinkedHashSet<>();
        for (String categoryId : request.categoryIds()) {
            if (!categoryIds.add(PublicId.parse(categoryId))) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "artist_category_duplicate",
                        "歌手分组不能重复");
            }
        }
        if (categoryRepository.countActiveByIdsAndType(categoryIds, "artist")
                != categoryIds.size()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "artist_category_invalid",
                    "歌手分组不存在、已停用或类型不正确");
        }

        return new PreparedArtist(
                name,
                request.type().strip().toLowerCase(Locale.ROOT),
                cleanNullable(request.note()),
                cleanNullable(request.avatarUri()),
                request.status(),
                new ArrayList<>(aliases.values()),
                List.copyOf(categoryIds));
    }

    private static String cleanNullable(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }

    private static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "artist_not_found", "歌手不存在");
    }

    private record PreparedArtist(
            String name,
            String type,
            String note,
            String avatarUri,
            ArtistStatus status,
            List<ArtistAliasInput> aliases,
            List<Long> categoryIds) {
    }
}
