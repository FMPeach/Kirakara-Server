package org.kirakara.server.common.text;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SearchNormalizerTest {

    @Test
    void normalizesUnicodeWidthWhitespaceAndCase() {
        assertThat(SearchNormalizer.normalize("  Ｆｕｔｕｒｅ\u3000  ＢＡＳＳ  "))
                .isEqualTo("future bass");
    }

    @Test
    void escapesSqlLikeMetacharactersForLiteralSearch() {
        assertThat(SearchNormalizer.containsPattern("50%_off\\now"))
                .isEqualTo("%50\\%\\_off\\\\now%");
        assertThat(SearchNormalizer.prefixPattern("50%"))
                .isEqualTo("50\\%%");
    }
}
