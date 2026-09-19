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
    private final CategoryRepository categoryRepository;
    private final AuditLogService auditLogService;
    private final CatalogStateRepository catalogStateRepository;

    public ArtistManagementService(
            ArtistRepository repository,
            CategoryRepository categoryRepository,
            AuditLogService auditLogService,
            CatalogStateRepository catalogStateRepository) {
        this.repository = repository;
        this.categoryRepository = categoryRepository;
        this.auditLogService = auditLogService;
        this.catalogStateRepository = catalogStateRepository;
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

    private PreparedArtist prepare(ArtistMutationRequest request) {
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
