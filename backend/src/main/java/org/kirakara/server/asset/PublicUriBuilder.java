package org.kirakara.server.asset;

import java.net.URI;
import java.net.URISyntaxException;
import org.kirakara.server.common.api.ApiException;
import org.springframework.http.HttpStatus;

final class PublicUriBuilder {

    private PublicUriBuilder() {
    }

    static String normalizeBase(String value, String fieldLabel) {
        if (value == null || value.isBlank()) {
            throw invalid(fieldLabel + "不能为空");
        }
        String normalized = value.strip();
        if (normalized.contains("\\") || normalized.contains("..")) {
            throw invalid(fieldLabel + "不能包含反斜杠或上级目录");
        }
        try {
            URI uri = new URI(normalized);
            if (uri.getQuery() != null || uri.getFragment() != null || uri.getUserInfo() != null) {
                throw invalid(fieldLabel + "不能包含查询参数、片段或用户信息");
            }
            if (uri.isAbsolute()) {
                if (!("http".equalsIgnoreCase(uri.getScheme())
                        || "https".equalsIgnoreCase(uri.getScheme()))) {
                    throw invalid(fieldLabel + "只支持 HTTP 或 HTTPS");
                }
                if (uri.getHost() == null) {
                    throw invalid(fieldLabel + "缺少有效主机名");
                }
            } else if (!normalized.startsWith("/")) {
                throw invalid(fieldLabel + "必须是 HTTP(S) 地址或以 / 开头的同源路径");
            }
        } catch (URISyntaxException exception) {
            throw invalid(fieldLabel + "格式无效");
        }
        return normalized.endsWith("/") ? normalized : normalized + "/";
    }

    static String normalizeAbsoluteBase(String value, String fieldLabel) {
        String normalized = normalizeBase(value, fieldLabel);
        try {
            if (!new URI(normalized).isAbsolute()) {
                throw invalid(fieldLabel + "必须是完整的 HTTP(S) 地址");
            }
        } catch (URISyntaxException exception) {
            throw invalid(fieldLabel + "格式无效");
        }
        return normalized;
    }

    static String join(String base, String objectKey) {
        return normalizeBase(base, "公开访问前缀") + objectKey;
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "invalid_storage_settings", message);
    }
}
