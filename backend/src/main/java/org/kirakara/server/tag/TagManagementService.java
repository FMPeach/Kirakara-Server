package org.kirakara.server.tag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.kirakara.server.audit.AuditLogService;
import org.kirakara.server.auth.AuthenticatedUser;
import org.kirakara.server.auth.Role;
import org.kirakara.server.common.api.ApiException;
import org.kirakara.server.common.api.PublicId;
import org.kirakara.server.common.text.SearchNormalizer;
import org.kirakara.server.publication.CatalogStateRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TagManagementService {

    private final TagRepository repository;
    private final AuditLogService auditLogService;
    private final CatalogStateRepository catalogStateRepository;

    public TagManagementService(
            TagRepository repository,
            AuditLogService auditLogService,
            CatalogStateRepository catalogStateRepository) {
        this.repository = repository;
        this.auditLogService = auditLogService;
        this.catalogStateRepository = catalogStateRepository;
    }

    @Transactional
    public TagDetail create(TagMutationRequest request, AuthenticatedUser actor) {
        boolean admin = actor.effectiveRoles().contains(Role.ADMIN);
        if (!admin && (request.status() != TagStatus.PENDING || !request.aliases().isEmpty())) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "tag_status_forbidden",
                    "非管理员只能创建不含别名的待审核标签");
        }
        PreparedTag prepared = prepare(request, null);
        try {
            long id = repository.create(
                    prepared.name(),
                    prepared.normalizedName(),
                    prepared.status(),
                    actor.id());
            repository.replaceAliases(id, prepared.aliases());
            catalogStateRepository.markDirty();
            auditLogService.record(
                    actor,
                    "TAG_CREATED",
                    "tag",
                    id,
                    "创建" + (prepared.status() == TagStatus.PENDING ? "待审核" : "")
                            + "标签“" + prepared.name() + "”");
            return repository.findDetailById(id).orElseThrow();
        } catch (DataIntegrityViolationException exception) {
            throw duplicate();
        }
    }

    @Transactional
    public TagDetail update(
            String publicId,
            TagMutationRequest request,
            AuthenticatedUser actor) {
        long id = PublicId.parse(publicId);
        TagView existing = repository.lockById(id).orElseThrow(() -> notFound("标签不存在"));
        if (TagStatus.valueOf(existing.status()) == TagStatus.MERGED) {
            throw new ApiException(
                    HttpStatus.CONFLICT, "tag_already_merged", "已合并标签不能直接编辑");
        }
        PreparedTag prepared = prepare(request, id);
        try {
            repository.update(
                    id,
                    prepared.name(),
                    prepared.normalizedName(),
                    prepared.status());
            repository.replaceAliases(id, prepared.aliases());
            catalogStateRepository.markDirty();
            auditLogService.record(
                    actor,
                    "TAG_UPDATED",
                    "tag",
                    id,
                    "更新标签“" + existing.name() + "”为“" + prepared.name() + "”");
            return repository.findDetailById(id).orElseThrow();
        } catch (DataIntegrityViolationException exception) {
            throw duplicate();
        }
    }

    @Transactional(readOnly = true)
    public TagMergePreview preview(String sourcePublicId, String targetPublicId) {
        long sourceId = PublicId.parse(sourcePublicId);
        long targetId = PublicId.parse(targetPublicId);
        return validatePreview(repository.mergePreview(sourceId, targetId), sourceId, targetId);
    }

    @Transactional
    public TagDetail merge(
            String sourcePublicId,
            TagMergeRequest request,
            AuthenticatedUser actor) {
        long sourceId = PublicId.parse(sourcePublicId);
        long targetId = PublicId.parse(request.targetId());
        if (sourceId == targetId) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "tag_merge_same", "标签不能合并到自身");
        }
        repository.lockIds(Set.of(sourceId, targetId));
        TagMergePreview preview = validatePreview(
                repository.mergePreview(sourceId, targetId), sourceId, targetId);
        repository.mergeSongLinks(sourceId, targetId);
        repository.markMerged(sourceId, targetId);
        catalogStateRepository.markDirty();
        auditLogService.record(
                actor,
                "TAG_MERGED",
                "tag",
                sourceId,
                "将标签“" + preview.source().name() + "”合并到“"
                        + preview.target().name() + "”，影响 "
                        + preview.sourceSongCount() + " 首歌曲");
        return repository.findDetailById(targetId).orElseThrow();
    }

    @Transactional(readOnly = true)
    public TagDeletePreview deletePreview(String publicId) {
        long id = PublicId.parse(publicId);
        TagDeletePreview preview = repository.deletePreview(id);
        if (preview == null) {
            throw notFound("标签不存在");
        }
        return preview;
    }

    @Transactional
    public void delete(String publicId, AuthenticatedUser actor) {
        long id = PublicId.parse(publicId);
        repository.lockIds(Set.of(id));
        TagDeletePreview preview = repository.deletePreview(id);
        if (preview == null) {
            throw notFound("标签不存在");
        }
        if (preview.mergedSourceCount() > 0) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "tag_delete_merge_target",
                    "仍有已合并标签指向该标签，不能删除");
        }
        repository.deleteLinksAndTag(id);
        catalogStateRepository.markDirty();
        auditLogService.record(
                actor,
                "TAG_DELETED",
                "tag",
                id,
                "删除标签“" + preview.tag().name() + "”，解绑 "
                        + preview.songCount() + " 首歌曲和 "
                        + preview.submissionCount() + " 份投稿");
    }

    private PreparedTag prepare(TagMutationRequest request, Long excludedId) {
        if (request.status() == TagStatus.MERGED) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "tag_status_invalid",
                    "MERGED 状态只能通过合并操作产生");
        }
        String name = request.name().strip();
        String normalizedName = SearchNormalizer.normalize(name);
        Map<String, TagAliasInput> aliases = new LinkedHashMap<>();
        for (TagAliasInput input : request.aliases()) {
            String alias = input.alias().strip();
            String normalized = SearchNormalizer.normalize(alias);
            if (normalized.equals(normalizedName)) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "tag_alias_matches_name",
                        "标签别名不能与标准名重复");
            }
            if (aliases.putIfAbsent(normalized, new TagAliasInput(alias)) != null) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST, "tag_alias_duplicate", "标签别名重复");
            }
        }

        List<String> normalizedTerms = new ArrayList<>();
        normalizedTerms.add(normalizedName);
        normalizedTerms.addAll(aliases.keySet());
        normalizedTerms.sort(Comparator.naturalOrder());
        repository.lockNormalizedTerms(normalizedTerms);
        if (repository.hasDuplicateTerm(normalizedTerms, excludedId)) {
            throw duplicate();
        }
        return new PreparedTag(
                name,
                normalizedName,
                request.status(),
                new ArrayList<>(aliases.values()));
    }

    private static TagMergePreview validatePreview(
            TagMergePreview preview, long sourceId, long targetId) {
        if (sourceId == targetId) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "tag_merge_same", "标签不能合并到自身");
        }
        if (preview == null) {
            throw notFound("源标签或目标标签不存在");
        }
        if (TagStatus.valueOf(preview.source().status()) == TagStatus.MERGED) {
            throw new ApiException(
                    HttpStatus.CONFLICT, "tag_already_merged", "源标签已经合并");
        }
        if (TagStatus.valueOf(preview.target().status()) != TagStatus.ACTIVE) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "tag_merge_target_inactive",
                    "目标标签必须是启用状态");
        }
        return preview;
    }

    private static ApiException duplicate() {
        return new ApiException(
                HttpStatus.CONFLICT,
                "tag_duplicate",
                "标签名称或别名已被现有标签使用");
    }

    private static ApiException notFound(String message) {
        return new ApiException(HttpStatus.NOT_FOUND, "tag_not_found", message);
    }

    private record PreparedTag(
            String name,
            String normalizedName,
            TagStatus status,
            List<TagAliasInput> aliases) {
    }
}
