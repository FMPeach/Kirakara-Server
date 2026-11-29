package org.kirakara.server.submission;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ArtistLineKeywordExtractorTest {

    private final ArtistLineKeywordExtractor extractor = new ArtistLineKeywordExtractor();

    @Test
    void extractsVisibleNamesWithoutTreatingRoleMarkersAsArtists() {
        assertThat(extractor.extract("Aiobahn +81; 超てんちゃん (CV: 天城サリー)"))
                .containsExactly("Aiobahn +81", "超てんちゃん", "天城サリー");
    }

    @Test
    void normalizesDuplicatesAndSupportsCommonSeparators() {
        assertThat(extractor.extract("初音ミク feat. 重音テト／ＭＩＫＵ；miku"))
                .containsExactly("初音ミク", "重音テト", "ＭＩＫＵ");
    }

    @Test
    void keepsAmpersandsInsideArtistNames() {
        assertThat(extractor.extract("MYTH & ROID"))
                .containsExactly("MYTH & ROID");
        assertThat(extractor.extract("A＆B"))
                .containsExactly("A＆B");
    }

    @Test
    void keepsSquareBracketsInsideStyledArtistNames() {
        assertThat(extractor.extract("SawanoHiroyuki[nZk]"))
                .containsExactly("SawanoHiroyuki[nZk]");
        assertThat(extractor.extract("［Alexandros］"))
                .containsExactly("［Alexandros］");
    }

    @Test
    void returnsNoKeywordsForBlankInput() {
        assertThat(extractor.extract("  ")).isEmpty();
    }
}
