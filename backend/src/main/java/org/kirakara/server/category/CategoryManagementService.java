package org.kirakara.server.category;

import java.util.Set;
import org.kirakara.server.audit.AuditLogService;
import org.kirakara.server.auth.AuthenticatedUser;
import org.kirakara.server.common.api.ApiException;
import org.kirakara.server.common.api.PublicId;
import org.kirakara.server.publication.CatalogStateRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CategoryManagementService {

    private final CategoryRepository repository;
    private final AuditLogService auditLogService;
    private final CatalogStateRepository catalogStateRepository;

    public CategoryManagementService(
            CategoryRepository repository,
            AuditLogService auditLogService,
            CatalogStateRepository catalogStateRepository) {
        this.repository = repository;
        this.auditLogService = auditLogService;
        this.catalogStateRepository = catalogStateRepository;
    }

    @Transactional
    public CategoryView create(
            CategoryMutationRequest request, AuthenticatedUser actor) {
        try {
            long id = repository.create(
                    request.type(),
                    request.name().strip(),
                    cleanNullable(request.note()),
                    request.order(),
                    request.status());
            catalogStateRepository.markDirty();
            auditLogService.record(
                    actor,
                    "CATEGORY_CREATED",
                    "category",
                    id,
                    "创建分类“" + request.name().strip() + "”");
            return repository.findById(id).orElseThrow();
        } catch (DataIntegrityViolationException exception) {
            throw duplicate();
        }
    }

    @Transactional
    public CategoryView update(
            String publicId,
            CategoryMutationRequest request,
            AuthenticatedUser actor) {
        long id = PublicId.parse(publicId);
        CategoryView existing = repository.lockById(id).orElseThrow(() -> new ApiException(
                HttpStatus.NOT_FOUND, "category_not_found", "分类不存在"));
        if (!existing.type().equals(request.type()) && existing.usageCount() > 0) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "category_type_in_use",
                    "已被使用的分类不能切换类型");
        }
        try {
            repository.update(
                    id,
                    request.type(),
                    request.name().strip(),
                    cleanNullable(request.note()),
                    request.order(),
                    request.status());
            catalogStateRepository.markDirty();
            auditLogService.record(
                    actor,
                    "CATEGORY_UPDATED",
                    "category",
                    id,
                    "更新分类“" + existing.name() + "”为“" + request.name().strip() + "”");
            return repository.findById(id).orElseThrow();
        } catch (DataIntegrityViolationException exception) {
            throw duplicate();
        }
    }

    @Transactional(readOnly = true)
    public CategoryMergePreview previewMerge(String sourcePublicId, String targetPublicId) {
        long sourceId = PublicId.parse(sourcePublicId);
        long targetId = PublicId.parse(targetPublicId);
        return validateMergePreview(
                repository.mergePreview(sourceId, targetId), sourceId, targetId);
    }

    @Transactional
    public CategoryView merge(
            String sourcePublicId,
            CategoryMergeRequest request,
            AuthenticatedUser actor) {
        long sourceId = PublicId.parse(sourcePublicId);
        long targetId = PublicId.parse(request.targetId());
        if (sourceId == targetId) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "category_merge_same",
                    "分类不能合并到自身");
        }
        repository.lockIds(Set.of(sourceId, targetId));
        CategoryMergePreview preview = validateMergePreview(
                repository.mergePreview(sourceId, targetId), sourceId, targetId);
        try {
            repository.mergeCatalogLinks(preview.source().type(), sourceId, targetId);
            repository.mergeSubmissionLinks(sourceId, targetId);
            repository.deleteCategory(sourceId);
        } catch (DataIntegrityViolationException exception) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "category_merge_conflict",
                    "分类关联已发生变化，请刷新后重试");
        }
        catalogStateRepository.markDirty();
        auditLogService.record(
                actor,
                "CATEGORY_MERGED",
                "category",
                sourceId,
                "将分类“" + preview.source().name() + "”合并到“"
                        + preview.target().name() + "”，迁移 "
                        + preview.movedUsageCount() + " 条曲库关联和 "
                        + preview.movedSubmissionCount() + " 条投稿关联");
        return repository.findById(targetId).orElseThrow();
    }

    @Transactional(readOnly = true)
    public CategoryDeletePreview previewDelete(String publicId) {
        long id = PublicId.parse(publicId);
        CategoryDeletePreview preview = repository.deletePreview(id);
        if (preview == null) {
            throw categoryNotFound("分类不存在");
        }
        return preview;
    }

    @Transactional
    public void delete(String publicId, AuthenticatedUser actor) {
        long id = PublicId.parse(publicId);
        repository.lockIds(Set.of(id));
        CategoryDeletePreview preview = repository.deletePreview(id);
        if (preview == null) {
            throw categoryNotFound("分类不存在");
        }
        try {
            repository.deleteLinks(preview.category().type(), id);
            repository.deleteCategory(id);
        } catch (DataIntegrityViolationException exception) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "category_delete_conflict",
                    "分类关联已发生变化，请刷新后重试");
        }
        catalogStateRepository.markDirty();
        auditLogService.record(
                actor,
                "CATEGORY_DELETED",
                "category",
                id,
                "删除分类“" + preview.category().name() + "”，解绑 "
                        + preview.usageCount() + " 条曲库关联和 "
                        + preview.submissionCount() + " 条投稿关联");
    }

    private static String cleanNullable(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static ApiException duplicate() {
        return new ApiException(
                HttpStatus.CONFLICT,
                "category_duplicate",
                "同类型下已存在相同分类名称");
    }

    private static CategoryMergePreview validateMergePreview(
            CategoryMergePreview preview, long sourceId, long targetId) {
        if (sourceId == targetId) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "category_merge_same",
                    "分类不能合并到自身");
        }
        if (preview == null) {
            throw categoryNotFound("源分类或目标分类不存在");
        }
        if (!preview.source().type().equals(preview.target().type())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "category_merge_type_mismatch",
                    "只能合并用途相同的分类");
        }
        if (CategoryStatus.valueOf(preview.target().status()) != CategoryStatus.ACTIVE) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "category_merge_target_inactive",
                    "目标分类必须是启用状态");
        }
        return preview;
    }

    private static ApiException categoryNotFound(String message) {
        return new ApiException(HttpStatus.NOT_FOUND, "category_not_found", message);
    }
}
