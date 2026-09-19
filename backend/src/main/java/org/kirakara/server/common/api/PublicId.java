package org.kirakara.server.common.api;

import org.springframework.http.HttpStatus;

public final class PublicId {

    private PublicId() {
    }

    public static long parse(String value) {
        try {
            long parsed = Long.parseLong(value);
            if (parsed <= 0) {
                throw invalid();
            }
            return parsed;
        } catch (NumberFormatException exception) {
            throw invalid();
        }
    }

    private static ApiException invalid() {
        return new ApiException(HttpStatus.BAD_REQUEST, "invalid_id", "ID 必须是有效的十进制字符串");
    }
}
