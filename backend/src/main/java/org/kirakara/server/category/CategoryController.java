package org.kirakara.server.category;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.kirakara.server.common.api.PageResponse;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/manage/categories")
@SecurityRequirement(name = "managementSession")
public class CategoryController {

    private final CategoryQueryService service;

    public CategoryController(CategoryQueryService service) {
        this.service = service;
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
}
