package org.kirakara.server.common.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class PublicIdTest {

    @Test
    void parsesPositiveBigintStrings() {
        assertThat(PublicId.parse("9223372036854775807")).isEqualTo(Long.MAX_VALUE);
    }

    @Test
    void rejectsNonPositiveMalformedAndOutOfRangeValues() {
        for (String value : new String[] {"0", "-1", "1.0", "abc", "9223372036854775808"}) {
            assertThatThrownBy(() -> PublicId.parse(value))
                    .isInstanceOf(ApiException.class)
                    .extracting(exception -> ((ApiException) exception).code())
                    .isEqualTo("invalid_id");
        }
    }
}
