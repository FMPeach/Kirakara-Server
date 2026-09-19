package org.kirakara.server.artist;

import org.kirakara.server.common.api.ApiException;
import org.kirakara.server.common.api.PageResponse;
import org.kirakara.server.common.api.PublicId;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ArtistQueryService {

    private final ArtistRepository repository;

    public ArtistQueryService(ArtistRepository repository) {
        this.repository = repository;
    }

    public PageResponse<ArtistSummary> findPage(String query, int page, int pageSize) {
        return repository.findPage(query, page, pageSize);
    }

    public ArtistDetail require(String publicId) {
        long id = PublicId.parse(publicId);
        return repository.findById(id).orElseThrow(() -> new ApiException(
                HttpStatus.NOT_FOUND, "artist_not_found", "歌手不存在"));
    }
}
