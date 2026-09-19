package org.kirakara.server.common.text;

import java.text.Normalizer;
import java.util.Locale;

public final class SearchNormalizer {

    private SearchNormalizer() {
    }

    public static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return Normalizer.normalize(value, Normalizer.Form.NFKC)
                .strip()
                .replaceAll("\\s+", " ")
                .toLowerCase(Locale.ROOT);
    }

    public static String containsPattern(String value) {
        return "%" + escapePattern(value) + "%";
    }

    public static String prefixPattern(String value) {
        return escapePattern(value) + "%";
    }

    private static String escapePattern(String value) {
        return normalize(value)
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
