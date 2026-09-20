package org.kirakara.server.asset;

import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class UploadObjectKeyFactory {

    String create(String prefix, long submissionId, AssetType type, String originalFilename) {
        String normalizedPrefix = normalizePrefix(prefix);
        String extension = safeExtension(originalFilename);
        return normalizedPrefix
                + "submissions/"
                + submissionId
                + "/"
                + type.name()
                + "/"
                + UUID.randomUUID()
                + extension;
    }

    static String normalizePrefix(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String prefix = value.strip().replace('\\', '/');
        while (prefix.startsWith("/")) {
            prefix = prefix.substring(1);
        }
        if (prefix.contains("..") || prefix.contains("//")) {
            throw new IllegalArgumentException("对象 key 前缀不能包含上级目录或空路径段");
        }
        return prefix.endsWith("/") ? prefix : prefix + "/";
    }

    private String safeExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        String extension = filename.substring(dot + 1);
        if (!extension.matches("[A-Za-z0-9]{1,10}")) {
            return "";
        }
        return "." + extension.toLowerCase(Locale.ROOT);
    }
}
