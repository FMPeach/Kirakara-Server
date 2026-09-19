package org.kirakara.server.submission;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.kirakara.server.artist.ArtistSuggestion;

public record ArtistMatchResult(
        SubmissionDetail submission,
        List<KeywordMatch> keywordMatches) {

    public ArtistMatchResult {
        keywordMatches = List.copyOf(keywordMatches);
    }

    @Schema(name = "ArtistKeywordMatch")
    public record KeywordMatch(
            String keyword,
            String recommendedArtistId,
            List<ArtistSuggestion> suggestions) {

        public KeywordMatch {
            suggestions = List.copyOf(suggestions);
        }
    }
}
