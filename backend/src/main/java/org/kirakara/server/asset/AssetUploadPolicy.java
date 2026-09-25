package org.kirakara.server.asset;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.kirakara.server.common.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class AssetUploadPolicy {

    private static final long MIB = 1024L * 1024L;
    private static final long GIB = 1024L * MIB;
    private static final Map<AssetType, Long> MAX_SIZE = Map.of(
            AssetType.video, 5L * GIB,
            AssetType.vocal, GIB,
            AssetType.inst, GIB,
            AssetType.cover, 50L * MIB,
            AssetType.krl, 50L * MIB);
    private static final Set<String> GENERIC_MIME_TYPES = Set.of(
            "application/octet-stream", "binary/octet-stream");
    private static final Set<String> KRL_MIME_TYPES = Set.of(
            "application/json",
            "application/x-kirakara-krl",
            "text/plain",
            "application/octet-stream",
            "binary/octet-stream");

    public void validate(
            AssetType type, String originalFilename, String mimeType, long size) {
        validateFilename(originalFilename);
        if (size <= 0) {
            throw invalid("资源文件不能为空");
        }
        if (size > maxSize(type)) {
            throw invalid("资源文件超过 " + type + " 的大小上限");
        }
        String normalizedMime = normalizeMimeType(mimeType);
        boolean accepted = switch (type) {
            case video -> normalizedMime.startsWith("video/")
                    || GENERIC_MIME_TYPES.contains(normalizedMime);
            case vocal, inst -> normalizedMime.startsWith("audio/")
                    || GENERIC_MIME_TYPES.contains(normalizedMime);
            case cover -> normalizedMime.startsWith("image/")
                    || GENERIC_MIME_TYPES.contains(normalizedMime);
            case krl -> KRL_MIME_TYPES.contains(normalizedMime);
        };
        if (!accepted) {
            throw invalid(type + " 资源不接受 MIME 类型 “" + normalizedMime + "”");
        }
    }

    public long maxSize(AssetType type) {
        return MAX_SIZE.get(type);
    }

    public String normalizeMimeType(String mimeType) {
        if (mimeType == null || mimeType.isBlank()) {
            return "application/octet-stream";
        }
        String base = mimeType.split(";", 2)[0].strip().toLowerCase(Locale.ROOT);
        if (base.isBlank() || !base.matches("[a-z0-9!#$&^_.+-]+/[a-z0-9!#$&^_.+-]+")) {
            throw invalid("资源 MIME 类型无效");
        }
        return base;
    }

    private void validateFilename(String filename) {
        if (filename == null || filename.isBlank() || filename.length() > 255) {
            throw invalid("原始文件名长度必须在 1 到 255 个字符之间");
        }
        if (filename.indexOf('/') >= 0
                || filename.indexOf('\\') >= 0
                || filename.chars().anyMatch(Character::isISOControl)) {
            throw invalid("原始文件名不能包含路径或控制字符");
        }
    }

    private ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "invalid_asset", message);
    }
}
