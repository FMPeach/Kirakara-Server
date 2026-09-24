package org.kirakara.server.category;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import org.kirakara.server.auth.AuthenticatedUser;
import org.kirakara.server.common.api.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/manage/categories")
@SecurityRequirement(name = "managementSession")
public class CategoryController {

    private final CategoryQueryService service;
    private final CategoryManagementService managementService;

    public CategoryController(
            CategoryQueryService service,
            CategoryManagementService managementService) {
        this.service = service;
        this.managementService = managementService;
    }

    @Operation(operationId = "listCategories", summary = "分页读取分类")
    @GetMapping
    public PageResponse<CategoryView> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String type,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        return service.findPage(q, type, page, pageSize);
    }

    @Operation(operationId = "createCategory", summary = "创建歌曲分类或歌手分组")
    @PostMapping
    public CategoryView create(
            @Valid @RequestBody CategoryMutationRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return managementService.create(request, actor);
    }

    @Operation(operationId = "updateCategory", summary = "更新歌曲分类或歌手分组")
    @PatchMapping("/{id}")
    public CategoryView update(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @Valid @RequestBody CategoryMutationRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return managementService.update(id, request, actor);
    }

    @Operation(operationId = "previewCategoryMerge", summary = "预览分类合并影响")
    @GetMapping("/{id}/merge-preview")
    public CategoryMergePreview previewMerge(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @RequestParam @Pattern(regexp = "[1-9][0-9]*") String targetId) {
        return managementService.previewMerge(id, targetId);
    }

    @Operation(operationId = "mergeCategory", summary = "迁移关联并合并同用途分类")
    @PostMapping("/{id}/merge")
    public CategoryView merge(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @Valid @RequestBody CategoryMergeRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return managementService.merge(id, request, actor);
    }

    @Operation(operationId = "previewCategoryDelete", summary = "预览删除分类时解除的关联")
    @GetMapping("/{id}/delete-preview")
    public CategoryDeletePreview previewDelete(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id) {
        return managementService.previewDelete(id);
    }

    @Operation(operationId = "deleteCategory", summary = "解绑曲库和投稿后删除分类")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        managementService.delete(id, actor);
    }
}
