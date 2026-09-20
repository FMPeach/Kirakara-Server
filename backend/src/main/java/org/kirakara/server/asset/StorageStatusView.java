package org.kirakara.server.asset;

import java.util.List;

public record StorageStatusView(
        StorageMode activeMode,
        String provider,
        boolean ready,
        List<String> issues) {

    public StorageStatusView {
        issues = List.copyOf(issues);
    }
}
