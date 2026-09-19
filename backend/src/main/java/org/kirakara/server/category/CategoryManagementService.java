package org.kirakara.server.category;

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

    private static String cleanNullable(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static ApiException duplicate() {
        return new ApiException(
                HttpStatus.CONFLICT,
                "category_duplicate",
                "同类型下已存在相同分类名称");
    }
}
