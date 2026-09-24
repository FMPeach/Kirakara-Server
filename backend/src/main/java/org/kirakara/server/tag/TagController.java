package org.kirakara.server.tag;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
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
@RequestMapping("/api/manage/tags")
@SecurityRequirement(name = "managementSession")
public class TagController {

    private final TagQueryService service;
    private final TagManagementService managementService;

    public TagController(
            TagQueryService service,
            TagManagementService managementService) {
        this.service = service;
        this.managementService = managementService;
    }

    @Operation(operationId = "listTags", summary = "分页读取标签")
    @GetMapping
    public PageResponse<TagView> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) TagStatus status,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        return service.findPage(q, status, page, pageSize);
    }

    @Operation(operationId = "suggestTags", summary = "按标准名和别名建议标签")
    @GetMapping("/suggest")
    public List<TagSuggestion> suggest(
            @RequestParam @NotBlank @Size(max = 100) String q,
            @RequestParam(defaultValue = "10") @Min(1) @Max(20) int limit) {
        return service.suggest(q, limit);
    }

    @Operation(operationId = "getTag", summary = "读取标签及其别名")
    @GetMapping("/{id}")
    public TagDetail get(@PathVariable @Pattern(regexp = "[1-9][0-9]*") String id) {
        return service.require(id);
    }

    @Operation(operationId = "createTag", summary = "创建标签；非管理员只能创建待审核标签")
    @PostMapping
    public TagDetail create(
            @Valid @RequestBody TagMutationRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return managementService.create(request, actor);
    }

    @Operation(operationId = "updateTag", summary = "更新、批准或停用标签")
    @PatchMapping("/{id}")
    public TagDetail update(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @Valid @RequestBody TagMutationRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return managementService.update(id, request, actor);
    }

    @Operation(operationId = "previewTagMerge", summary = "预览标签合并影响范围")
    @GetMapping("/{id}/merge-preview")
    public TagMergePreview previewMerge(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @RequestParam @Pattern(regexp = "[1-9][0-9]*") String targetId) {
        return managementService.preview(id, targetId);
    }

    @Operation(operationId = "mergeTag", summary = "将标签及歌曲关联合并到启用标签")
    @PostMapping("/{id}/merge")
    public TagDetail merge(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @Valid @RequestBody TagMergeRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return managementService.merge(id, request, actor);
    }

    @Operation(operationId = "previewTagDelete", summary = "预览删除标签时解除的关联")
    @GetMapping("/{id}/delete-preview")
    public TagDeletePreview previewDelete(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id) {
        return managementService.deletePreview(id);
    }

    @Operation(operationId = "deleteTag", summary = "解绑歌曲和投稿后删除标签")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable @Pattern(regexp = "[1-9][0-9]*") String id,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        managementService.delete(id, actor);
    }
}
