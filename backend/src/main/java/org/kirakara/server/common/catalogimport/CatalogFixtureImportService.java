package org.kirakara.server.common.catalogimport;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.kirakara.server.common.text.SearchNormalizer;
import org.kirakara.server.publication.CatalogStateRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Service
public class CatalogFixtureImportService {

    private static final Pattern SHA256 = Pattern.compile("^[0-9a-f]{64}$");
    private static final String ZERO_SHA256 = "0".repeat(64);

    private final JdbcClient jdbcClient;
    private final ObjectMapper objectMapper;
    private final CatalogStateRepository catalogStateRepository;

    public CatalogFixtureImportService(
            JdbcClient jdbcClient,
            ObjectMapper objectMapper,
            CatalogStateRepository catalogStateRepository) {
        this.jdbcClient = jdbcClient;
        this.objectMapper = objectMapper;
        this.catalogStateRepository = catalogStateRepository;
    }

    @Transactional
    public ImportResult importDirectory(Path sourceDirectory) {
        Path source = sourceDirectory.toAbsolutePath().normalize();
        if (!Files.isDirectory(source)) {
            throw new IllegalArgumentException("Catalog fixture directory does not exist: " + source);
        }

        List<ArtistFixture> artists = read(
                source.resolve("artists.json"), new TypeReference<List<ArtistFixture>>() {});
        CategoriesFixture categories = read(
                source.resolve("categories.json"), new TypeReference<CategoriesFixture>() {});
        List<SongFixture> songs = read(
                source.resolve("songs.json"), new TypeReference<List<SongFixture>>() {});
        List<RankingFixture> rankings = read(
                source.resolve("rankings.json"), new TypeReference<List<RankingFixture>>() {});

        requireUniqueIds("artist", artists.stream().map(ArtistFixture::id).toList());
        requireUniqueIds("category", categories.items().stream().map(CategoryFixture::id).toList());
        requireUniqueIds("song", songs.stream().map(SongFixture::id).toList());

        importCategories(categories.items());
        importArtists(artists);

        int tagCount = 0;
        int assetCount = 0;
        for (SongFixture song : songs) {
            ImportSongResult result = importSong(song);
            tagCount += result.newTagCount();
            assetCount += result.assetCount();
        }
        importRankings(songs, rankings);
        synchronizeExplicitIdentity("categories");
        synchronizeExplicitIdentity("artists");
        synchronizeExplicitIdentity("songs");
        catalogStateRepository.markDirty();

        long totalTags = jdbcClient.sql("SELECT count(*) FROM tags")
                .query(Long.class)
                .single();
        return new ImportResult(
                artists.size(),
                categories.items().size(),
                songs.size(),
                Math.toIntExact(totalTags),
                tagCount,
                assetCount);
    }

    private void importCategories(List<CategoryFixture> categories) {
        for (CategoryFixture category : categories) {
            jdbcClient.sql("""
                    INSERT INTO categories (id, type, name, note, sort_order, status)
                    VALUES (:id, :type, :name, :note, :sortOrder, 'ACTIVE')
                    ON CONFLICT (id) DO UPDATE SET
                        type = EXCLUDED.type,
                        name = EXCLUDED.name,
                        note = EXCLUDED.note,
                        sort_order = EXCLUDED.sort_order,
                        status = 'ACTIVE'
                    """)
                    .param("id", id(category.id(), "category"))
                    .param("type", required(category.type(), "category.type"))
                    .param("name", required(category.name(), "category.name"))
                    .param("note", category.note())
                    .param("sortOrder", category.order())
                    .update();
        }
    }

    private void importArtists(List<ArtistFixture> artists) {
        for (ArtistFixture artist : artists) {
            long artistId = id(artist.id(), "artist");
            String name = required(artist.name(), "artist.name");
            jdbcClient.sql("""
                    INSERT INTO artists (
                        id, name, normalized_name, type, note, avatar_uri, status
                    ) VALUES (
                        :id, :name, :normalizedName, :type, :note, :avatarUri, 'ACTIVE'
                    )
                    ON CONFLICT (id) DO UPDATE SET
                        name = EXCLUDED.name,
                        normalized_name = EXCLUDED.normalized_name,
                        type = EXCLUDED.type,
                        note = EXCLUDED.note,
                        avatar_uri = EXCLUDED.avatar_uri,
                        status = 'ACTIVE',
                        updated_at = CURRENT_TIMESTAMP
                    """)
                    .param("id", artistId)
                    .param("name", name)
                    .param("normalizedName", SearchNormalizer.normalize(name))
                    .param("type", required(artist.type(), "artist.type"))
                    .param("note", artist.note())
                    .param("avatarUri", artist.avatarUri())
                    .update();

            jdbcClient.sql("DELETE FROM artist_categories WHERE artist_id = :artistId")
                    .param("artistId", artistId)
                    .update();
            Set<Long> categoryIds = new HashSet<>();
            for (String categoryIdValue : list(artist.categoryIds())) {
                long categoryId = id(categoryIdValue, "artist.categoryId");
                if (categoryIds.add(categoryId)) {
                    jdbcClient.sql("""
                            INSERT INTO artist_categories (artist_id, category_id)
                            VALUES (:artistId, :categoryId)
                            """)
                            .param("artistId", artistId)
                            .param("categoryId", categoryId)
                            .update();
                }
            }
        }
    }

    private ImportSongResult importSong(SongFixture song) {
        long songId = id(song.id(), "song");
        List<ArtistRefFixture> artistRefs = list(song.artistRefs());
        Long primaryArtistId = nullableId(song.primaryArtistId(), "song.primaryArtistId");
        if (primaryArtistId != null && artistRefs.stream()
                .noneMatch(reference -> id(reference.id(), "song.artistRef.id") == primaryArtistId)) {
            throw new IllegalArgumentException(
                    "Song " + song.id() + " primaryArtistId is not present in artistRefs");
        }

        jdbcClient.sql("""
                INSERT INTO songs (
                    id, title, artist_line, primary_artist_id, cover_color, status
                ) VALUES (
                    :id, :title, :artistLine, :primaryArtistId, :coverColor, 'PUBLISHED'
                )
                ON CONFLICT (id) DO UPDATE SET
                    title = EXCLUDED.title,
                    artist_line = EXCLUDED.artist_line,
                    primary_artist_id = EXCLUDED.primary_artist_id,
                    cover_color = EXCLUDED.cover_color,
                    status = 'PUBLISHED',
                    updated_at = CURRENT_TIMESTAMP
                """)
                .param("id", songId)
                .param("title", required(song.title(), "song.title"))
                .param("artistLine", song.artistLine() == null ? "" : song.artistLine())
                .param("primaryArtistId", primaryArtistId)
                .param("coverColor", song.coverColor())
                .update();

        replaceSongRelations(songId, song, artistRefs);
        int newTags = replaceSongTags(songId, list(song.tags()));
        int assets = replaceSongAssets(songId, list(song.assets()));
        return new ImportSongResult(newTags, assets);
    }

    private void replaceSongRelations(
            long songId, SongFixture song, List<ArtistRefFixture> artistRefs) {
        jdbcClient.sql("DELETE FROM song_artists WHERE song_id = :songId")
                .param("songId", songId).update();
        jdbcClient.sql("DELETE FROM song_categories WHERE song_id = :songId")
                .param("songId", songId).update();
        jdbcClient.sql("DELETE FROM song_search_hints WHERE song_id = :songId")
                .param("songId", songId).update();
        jdbcClient.sql("DELETE FROM song_work_ids WHERE song_id = :songId")
                .param("songId", songId).update();
        jdbcClient.sql("DELETE FROM song_credits WHERE song_id = :songId")
                .param("songId", songId).update();

        int order = 0;
        for (ArtistRefFixture reference : artistRefs) {
            jdbcClient.sql("""
                    INSERT INTO song_artists (song_id, artist_id, role, display, sort_order)
                    VALUES (:songId, :artistId, :role, :display, :sortOrder)
                    """)
                    .param("songId", songId)
                    .param("artistId", id(reference.id(), "song.artistRef.id"))
                    .param("role", required(reference.role(), "song.artistRef.role"))
                    .param("display", reference.display())
                    .param("sortOrder", order++)
                    .update();
        }

        Set<Long> categoryIds = new HashSet<>();
        for (String categoryIdValue : list(song.categoryIds())) {
            long categoryId = id(categoryIdValue, "song.categoryId");
            if (categoryIds.add(categoryId)) {
                jdbcClient.sql("""
                        INSERT INTO song_categories (song_id, category_id)
                        VALUES (:songId, :categoryId)
                        """)
                        .param("songId", songId)
                        .param("categoryId", categoryId)
                        .update();
            }
        }

        order = 0;
        for (String hint : list(song.searchHints())) {
            jdbcClient.sql("""
                    INSERT INTO song_search_hints (song_id, value, sort_order)
                    VALUES (:songId, :value, :sortOrder)
                    """)
                    .param("songId", songId)
                    .param("value", required(hint, "song.searchHint"))
                    .param("sortOrder", order++)
                    .update();
        }

        order = 0;
        Set<String> workIds = new HashSet<>();
        for (String workId : list(song.workIds())) {
            String value = required(workId, "song.workId");
            if (workIds.add(value)) {
                jdbcClient.sql("""
                        INSERT INTO song_work_ids (song_id, value, sort_order)
                        VALUES (:songId, :value, :sortOrder)
                        """)
                        .param("songId", songId)
                        .param("value", value)
                        .param("sortOrder", order++)
                        .update();
            }
        }

        order = 0;
        for (CreditFixture credit : list(song.credits())) {
            jdbcClient.sql("""
                    INSERT INTO song_credits (
                        song_id, sort_order, name, role, entity_id, display
                    ) VALUES (
                        :songId, :sortOrder, :name, :role, :entityId, :display
                    )
                    """)
                    .param("songId", songId)
                    .param("sortOrder", order++)
                    .param("name", required(credit.name(), "song.credit.name"))
                    .param("role", required(credit.role(), "song.credit.role"))
                    .param("entityId", nullableId(credit.entityId(), "song.credit.entityId"))
                    .param("display", credit.display())
                    .update();
        }
    }

    private int replaceSongTags(long songId, List<String> tagNames) {
        jdbcClient.sql("DELETE FROM song_tags WHERE song_id = :songId")
                .param("songId", songId).update();

        int created = 0;
        int order = 0;
        Set<String> normalizedTags = new HashSet<>();
        for (String tagNameValue : tagNames) {
            String tagName = required(tagNameValue, "song.tag");
            String normalized = SearchNormalizer.normalize(tagName);
            if (!normalizedTags.add(normalized)) {
                continue;
            }
            boolean existed = jdbcClient.sql(
                            "SELECT EXISTS (SELECT 1 FROM tags WHERE normalized_name = :normalized)")
                    .param("normalized", normalized)
                    .query(Boolean.class)
                    .single();
            long tagId = jdbcClient.sql("""
                    INSERT INTO tags (name, normalized_name, status)
                    VALUES (:name, :normalized, 'ACTIVE')
                    ON CONFLICT (normalized_name) DO UPDATE SET
                        updated_at = CURRENT_TIMESTAMP
                    RETURNING id
                    """)
                    .param("name", tagName)
                    .param("normalized", normalized)
                    .query(Long.class)
                    .single();
            if (!existed) {
                created++;
            }
            jdbcClient.sql("""
                    INSERT INTO song_tags (song_id, tag_id, sort_order)
                    VALUES (:songId, :tagId, :sortOrder)
                    """)
                    .param("songId", songId)
                    .param("tagId", tagId)
                    .param("sortOrder", order++)
                    .update();
        }
        return created;
    }

    private int replaceSongAssets(long songId, List<AssetFixture> assetFixtures) {
        long revisionId = jdbcClient.sql("""
                INSERT INTO song_revisions (
                    song_id, revision_number, status, note, published_at
                ) VALUES (
                    :songId, 1, 'PUBLISHED', 'Imported from catalog fixture', CURRENT_TIMESTAMP
                )
                ON CONFLICT (song_id, revision_number) DO UPDATE SET
                    status = 'PUBLISHED',
                    note = EXCLUDED.note,
                    published_at = COALESCE(song_revisions.published_at, CURRENT_TIMESTAMP)
                RETURNING id
                """)
                .param("songId", songId)
                .query(Long.class)
                .single();
        jdbcClient.sql("DELETE FROM assets WHERE song_revision_id = :revisionId")
                .param("revisionId", revisionId)
                .update();

        Set<String> types = new HashSet<>();
        for (AssetFixture asset : assetFixtures) {
            String type = required(asset.type(), "song.asset.type");
            if (!types.add(type)) {
                throw new IllegalArgumentException(
                        "Song " + songId + " contains duplicate asset type " + type);
            }
            String uri = required(asset.uri(), "song.asset.uri");
            long assetId = jdbcClient.sql("""
                    INSERT INTO assets (
                        song_revision_id, type, version, mime_type, size, sha256, state
                    ) VALUES (
                        :revisionId, :type, :version, :mimeType, :size, :sha256, 'READY'
                    )
                    RETURNING id
                    """)
                    .param("revisionId", revisionId)
                    .param("type", type)
                    .param("version", asset.version())
                    .param("mimeType", mimeType(uri))
                    .param("size", asset.size())
                    .param("sha256", validHashOrNull(asset.hash()))
                    .query(Long.class)
                    .single();
            jdbcClient.sql("""
                    INSERT INTO asset_locations (asset_id, provider, uri, priority, enabled)
                    VALUES (:assetId, :provider, :uri, 0, TRUE)
                    """)
                    .param("assetId", assetId)
                    .param("provider", provider(uri))
                    .param("uri", uri)
                    .update();
        }

        jdbcClient.sql("""
                UPDATE songs
                SET current_revision_id = :revisionId, updated_at = CURRENT_TIMESTAMP
                WHERE id = :songId
                """)
                .param("revisionId", revisionId)
                .param("songId", songId)
                .update();
        return assetFixtures.size();
    }

    private void importRankings(List<SongFixture> songs, List<RankingFixture> rankings) {
        Map<Long, Long> playCounts = new LinkedHashMap<>();
        for (RankingFixture ranking : rankings) {
            for (RankingEntryFixture entry : list(ranking.entries())) {
                long songId = id(entry.songId(), "ranking.songId");
                Long previous = playCounts.putIfAbsent(songId, entry.playCount());
                if (previous != null && previous.longValue() != entry.playCount()) {
                    throw new IllegalArgumentException(
                            "Conflicting playCount values for song " + songId);
                }
            }
        }

        for (SongFixture song : songs) {
            long songId = id(song.id(), "song");
            long playCount = playCounts.getOrDefault(songId, 0L);
            jdbcClient.sql("""
                    INSERT INTO song_stats (song_id, play_count)
                    VALUES (:songId, :playCount)
                    ON CONFLICT (song_id) DO UPDATE SET
                        play_count = EXCLUDED.play_count,
                        updated_at = CURRENT_TIMESTAMP
                    """)
                    .param("songId", songId)
                    .param("playCount", playCount)
                    .update();
        }
    }

    private void synchronizeExplicitIdentity(String table) {
        if (!Set.of("categories", "artists", "songs").contains(table)) {
            throw new IllegalArgumentException("Unsupported identity table: " + table);
        }
        jdbcClient.sql("SELECT setval(pg_get_serial_sequence('" + table + "', 'id'), "
                        + "GREATEST(COALESCE((SELECT max(id) FROM " + table + "), 1), 1), TRUE)")
                .query(Long.class)
                .single();
    }

    private <T> T read(Path path, TypeReference<T> type) {
        if (!Files.isRegularFile(path)) {
            throw new IllegalArgumentException("Required catalog fixture is missing: " + path);
        }
        try {
            return objectMapper.readValue(path, type);
        } catch (JacksonException exception) {
            throw new IllegalArgumentException("Invalid catalog fixture: " + path, exception);
        }
    }

    private static void requireUniqueIds(String label, List<String> ids) {
        Set<Long> seen = new HashSet<>();
        for (String value : ids) {
            long id = id(value, label);
            if (!seen.add(id)) {
                throw new IllegalArgumentException("Duplicate " + label + " id: " + value);
            }
        }
    }

    private static long id(String value, String field) {
        if (value == null || !value.matches("[0-9]+")) {
            throw new IllegalArgumentException(field + " must be a decimal string");
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(field + " is outside BIGINT range", exception);
        }
    }

    private static Long nullableId(String value, String field) {
        return value == null ? null : id(value, field);
    }

    private static String required(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }

    private static String validHashOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.toLowerCase(Locale.ROOT);
        if (normalized.startsWith("sha256:")) {
            normalized = normalized.substring("sha256:".length());
        }
        if (ZERO_SHA256.equals(normalized)) {
            return null;
        }
        if (!SHA256.matcher(normalized).matches()) {
            throw new IllegalArgumentException("Invalid SHA-256 value: " + value);
        }
        return normalized;
    }

    private static String provider(String uri) {
        if (uri.startsWith("s3://")) {
            return "s3";
        }
        if (uri.startsWith("oss://")) {
            return "oss";
        }
        if (uri.startsWith("http://") || uri.startsWith("https://")) {
            return "http";
        }
        return "local";
    }

    private static String mimeType(String uri) {
        String lower = uri.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".mp4")) {
            return "video/mp4";
        }
        if (lower.endsWith(".m4a")) {
            return "audio/mp4";
        }
        if (lower.endsWith(".mp3")) {
            return "audio/mpeg";
        }
        if (lower.endsWith(".aac")) {
            return "audio/aac";
        }
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        if (lower.endsWith(".krl")) {
            return "application/vnd.kirakara.krl";
        }
        return "application/octet-stream";
    }

    private static <T> List<T> list(List<T> values) {
        return values == null ? List.of() : values;
    }

    public record ImportResult(
            int artists,
            int categories,
            int songs,
            int totalTags,
            int newlyCreatedTags,
            int assets) {
    }

    private record ImportSongResult(int newTagCount, int assetCount) {
    }

    private record ArtistFixture(
            String id,
            String name,
            String type,
            List<String> categoryIds,
            String note,
            String avatarUri) {
    }

    private record CategoriesFixture(List<CategoryFixture> items, Map<String, Object> labelMaps) {
        private CategoriesFixture {
            items = items == null ? List.of() : items;
            labelMaps = labelMaps == null ? Map.of() : Map.copyOf(labelMaps);
        }
    }

    private record CategoryFixture(
            String id,
            String type,
            String name,
            String note,
            int order) {
    }

    private record SongFixture(
            String id,
            String title,
            String artistLine,
            String primaryArtistId,
            List<ArtistRefFixture> artistRefs,
            List<CreditFixture> credits,
            List<String> categoryIds,
            List<String> workIds,
            List<String> tags,
            List<String> searchHints,
            String coverColor,
            List<AssetFixture> assets) {
    }

    private record ArtistRefFixture(String id, String role, boolean display) {
    }

    private record CreditFixture(
            String name,
            String role,
            String entityId,
            boolean display) {
    }

    private record AssetFixture(
            String type,
            String uri,
            int version,
            String hash,
            long size) {
    }

    private record RankingFixture(
            String categoryId,
            String name,
            List<RankingEntryFixture> entries) {
    }

    private record RankingEntryFixture(int rank, String songId, long playCount) {
    }
}
