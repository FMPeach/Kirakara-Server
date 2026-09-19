package org.kirakara.server.tag;

import java.util.List;
import org.kirakara.server.common.api.ApiException;
import org.kirakara.server.common.api.PageResponse;
import org.kirakara.server.common.api.PublicId;
import org.kirakara.server.common.text.SearchNormalizer;
import org.springframework.http.HttpStatus;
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
            String query, TagStatus status, int page, int pageSize) {
        return repository.findPage(query, status == null ? null : status.name(), page, pageSize);
    }

    public TagDetail require(String publicId) {
        long id = PublicId.parse(publicId);
        return repository.findDetailById(id).orElseThrow(() -> new ApiException(
                HttpStatus.NOT_FOUND, "tag_not_found", "标签不存在"));
    }

    public List<TagSuggestion> suggest(String query, int limit) {
        if (query == null || SearchNormalizer.normalize(query).isBlank()) {
            return List.of();
        }
        return repository.findSuggestions(query, limit);
    }
}
