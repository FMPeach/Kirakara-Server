package org.kirakara.server.tag;

import org.kirakara.server.common.api.PageResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class TagQueryService {

    private final TagRepository repository;

    public TagQueryService(TagRepository repository) {
        this.repository = repository;
    }

    public PageResponse<TagView> findPage(
            String query, String status, int page, int pageSize) {
        return repository.findPage(query, status, page, pageSize);
    }
}
