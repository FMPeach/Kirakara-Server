package org.kirakara.server.asset;

import java.util.Map;

record PresignedUploadTarget(String url, Map<String, String> headers) {

    PresignedUploadTarget {
        headers = Map.copyOf(headers);
    }
}
