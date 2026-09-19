package org.kirakara.server.common.system;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class SystemControllerTest {

    @Test
    void reportsStableServiceIdentity() {
        Instant now = Instant.parse("2026-09-18T08:00:00Z");
        SystemController controller = new SystemController(Clock.fixed(now, ZoneOffset.UTC));

        SystemStatusResponse response = controller.status();

        assertThat(response.service()).isEqualTo("kirakara-server");
        assertThat(response.status()).isEqualTo("ok");
        assertThat(response.time()).isEqualTo(now);
    }
}

