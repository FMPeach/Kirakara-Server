package org.kirakara.server.song;

import org.kirakara.server.common.api.ApiException;
import org.kirakara.server.common.api.PageResponse;
import org.kirakara.server.common.api.PublicId;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class SongQueryService {

    private final SongRepository repository;

    public SongQueryService(SongRepository repository) {
        this.repository = repository;
    }

    public PageResponse<SongSummary> findPage(
            String query,
            String status,
            String categoryId,
            int page,
            int pageSize) {
        Long internalCategoryId = categoryId == null ? null : PublicId.parse(categoryId);
        return repository.findPage(query, status, internalCategoryId, page, pageSize);
    }

    public SongDetail require(String publicId) {
        long id = PublicId.parse(publicId);
        return repository.findById(id).orElseThrow(() -> new ApiException(
                HttpStatus.NOT_FOUND, "song_not_found", "歌曲不存在"));
    }
}
