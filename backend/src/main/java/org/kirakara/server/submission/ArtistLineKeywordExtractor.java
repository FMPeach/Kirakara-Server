package org.kirakara.server.submission;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.kirakara.server.common.text.SearchNormalizer;
import org.springframework.stereotype.Component;

@Component
public class ArtistLineKeywordExtractor {

    private static final Pattern PRIMARY_SEPARATORS =
            Pattern.compile("[;；,，、/／&＆|｜\\r\\n]+|\\s+[x×]\\s+", Pattern.CASE_INSENSITIVE);
    private static final Pattern NESTED_SEPARATORS =
            Pattern.compile("[()（）\\[\\]［］:：]+|(?i:\\b(?:feat|ft)\\.?\\s*)");
    private static final Set<String> ROLE_MARKERS = Set.of(
            "cv", "vocal", "vocals", "歌", "歌手", "演唱", "声优", "聲優");

    public List<String> extract(String artistLine) {
        if (artistLine == null || artistLine.isBlank()) {
            return List.of();
        }
        Map<String, String> unique = new LinkedHashMap<>();
        for (String primary : PRIMARY_SEPARATORS.split(artistLine)) {
            List<String> nested = nonBlankParts(NESTED_SEPARATORS.split(primary));
            if (nested.isEmpty()) {
                add(unique, primary);
            } else {
                nested.forEach(part -> add(unique, part));
            }
        }
        return unique.values().stream().limit(20).toList();
    }

    private static List<String> nonBlankParts(String[] parts) {
        List<String> result = new ArrayList<>();
        for (String part : parts) {
            if (!part.isBlank()) {
                result.add(part);
            }
        }
        return result;
    }

    private static void add(Map<String, String> unique, String raw) {
        String display = raw.strip();
        String normalized = SearchNormalizer.normalize(display);
        if (normalized.isBlank() || ROLE_MARKERS.contains(normalized)) {
            return;
        }
        unique.putIfAbsent(normalized, display);
    }
}
