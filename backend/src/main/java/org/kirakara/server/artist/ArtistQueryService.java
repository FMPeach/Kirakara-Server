package org.kirakara.server.artist;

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
public class ArtistQueryService {

    private final ArtistRepository repository;

    public ArtistQueryService(ArtistRepository repository) {
        this.repository = repository;
    }

    public PageResponse<ArtistSummary> findPage(
            String query, ArtistStatus status, int page, int pageSize) {
        return repository.findPage(query, status, page, pageSize);
    }

    public ArtistDetail require(String publicId) {
        long id = PublicId.parse(publicId);
        return repository.findById(id).orElseThrow(() -> new ApiException(
                HttpStatus.NOT_FOUND, "artist_not_found", "歌手不存在"));
    }

    public List<ArtistSuggestion> suggest(String query, int limit) {
        if (query == null || SearchNormalizer.normalize(query).isBlank()) {
            return List.of();
        }
        return repository.findSuggestions(query, limit);
    }
}
