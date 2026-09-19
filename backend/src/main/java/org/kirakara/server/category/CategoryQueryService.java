package org.kirakara.server.category;

import org.kirakara.server.common.api.PageResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CategoryQueryService {

    private final CategoryRepository repository;

    public CategoryQueryService(CategoryRepository repository) {
        this.repository = repository;
    }

    public PageResponse<CategoryView> findPage(
            String query, String type, int page, int pageSize) {
        return repository.findPage(query, type, page, pageSize);
    }
}
