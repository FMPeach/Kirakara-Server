package org.kirakara.server.publication;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.kirakara.server.common.catalogimport.CatalogFixtureImportService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "kirakara.catalog-import.enabled=false")
class CatalogPublicationIT {

    @TempDir
    static Path temporaryDirectory;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> requiredProperty("test.database.url"));
        registry.add("spring.datasource.username", () ->
                requiredProperty("test.database.username"));
        registry.add("spring.datasource.password", () ->
                System.getProperty("test.database.password", ""));
        registry.add("kirakara.publication.output-directory", () ->
                temporaryDirectory.resolve("catalog").toString());
        registry.add("kirakara.publication.auto-publish", () -> "false");
        registry.add("kirakara.publication.retry-on-startup", () -> "false");
    }

    @Autowired
    private CatalogFixtureImportService importService;

    @Autowired
    private CatalogPublicationService publicationService;

    @Autowired
    private CatalogStateRepository stateRepository;

    @Autowired
    private CatalogFilePublisher filePublisher;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private ObjectMapper objectMapper;

    private Path outputDirectory;

    @BeforeEach
    void reset() throws IOException {
        outputDirectory = temporaryDirectory.resolve("catalog");
        deleteGeneratedFiles();
        jdbcClient.sql("""
                TRUNCATE TABLE audit_logs, upload_sessions, submissions,
                               app_users, songs, artists, categories, tags
                RESTART IDENTITY CASCADE
                """).update();
        jdbcClient.sql("""
                UPDATE catalog_state
                SET dirty_at = NULL, last_published_at = NULL, last_error = NULL
                WHERE id = 1
                """).update();
        jdbcClient.sql("""
                UPDATE storage_settings
                SET public_base_uri = 'https://catalog.example.test/'
                WHERE id = 1
                """).update();
        importService.importDirectory(Path.of("src/test/resources/fixtures/catalog"));
    }

    @Test
    void publishesFourCompatibleFixedFilesFromPostgresqlSnapshot() throws IOException {
        assertThat(publicationService.publish()).isTrue();
        assertThat(filePublisher.hasCompleteCatalog()).isTrue();

        try (var paths = Files.list(outputDirectory)) {
            assertThat(paths.map(path -> path.getFileName().toString()).sorted())
                    .containsExactly(
                            "artists.json",
                            "categories.json",
                            "rankings.json",
                            "songs.json");
        }

        JsonNode artists = read("artists.json");
        JsonNode categories = read("categories.json");
        JsonNode songs = read("songs.json");
        JsonNode rankings = read("rankings.json");
        assertThat(artists.size()).isEqualTo(9);
        assertThat(categories.get("items").size()).isEqualTo(6);
        assertThat(ids(artists))
                .containsExactly("9", "8", "7", "6", "5", "4", "3", "2", "1");
        assertThat(ids(categories.get("items")))
                .containsExactly("202", "201", "199", "103", "102", "101");
        assertThat(categories.get("labelMaps").get("assetTypes").get("krl").asText())
                .isEqualTo("KRL");
        assertThat(songs.size()).isEqualTo(5);
        assertThat(ids(songs))
                .containsExactly("20005", "20004", "20003", "20002", "20001");
        assertThat(rankings.get(0).get("categoryId").isNull()).isTrue();
        assertThat(rankings.get(0).get("entries").get(0).get("songId").asText())
                .isEqualTo("20001");
        assertThat(rankings.get(0).get("entries").get(0).get("playCount").asLong())
                .isEqualTo(42);

        JsonNode firstSong = song(songs, "20001");
        assertThat(firstSong.get("artistLine").asText()).isEqualTo("ナナツカゼ");
        assertThat(firstSong.get("coverColor").asText()).isEqualTo("14bfd0");
        assertThat(firstSong.has("fixedPlayCount")).isFalse();
        JsonNode cover = asset(firstSong, "cover");
        assertThat(cover.has("hash")).isFalse();
        assertThat(asset(firstSong, "video").get("uri").asText())
                .isEqualTo("https://catalog.example.test/media/songs/20001/background.mp4");
        for (JsonNode song : songs) {
            for (JsonNode asset : song.get("assets")) {
                assertThat(asset.get("uri").asText()).startsWith("http");
            }
        }

        CatalogState state = stateRepository.get();
        assertThat(state.dirtyAt()).isNotNull();
        assertThat(state.lastPublishedAt()).isNotNull();
        assertThat(state.needsPublication()).isFalse();
        assertThat(state.lastError()).isNull();
    }

    @Test
    void hidesSongsAndProjectsTheActiveRevisionAndPreferredLocation() throws IOException {
        long revisionId = jdbcClient.sql("""
                INSERT INTO song_revisions (
                    song_id, revision_number, status, note, published_at
                ) VALUES (
                    20001, 2, 'PUBLISHED', 'Phase 7 projection test', CURRENT_TIMESTAMP
                )
                RETURNING id
                """).query(Long.class).single();
        for (String type : List.of("video", "vocal", "inst", "krl")) {
            long assetId = jdbcClient.sql("""
                    INSERT INTO assets (
                        song_revision_id, type, version, mime_type, size, state
                    ) VALUES (
                        :revisionId, :type, 3, 'application/octet-stream', 123, 'READY'
                    )
                    RETURNING id
                    """)
                    .param("revisionId", revisionId)
                    .param("type", type)
                    .query(Long.class)
                    .single();
            jdbcClient.sql("""
                    INSERT INTO asset_locations (asset_id, provider, uri, priority, enabled)
                    VALUES (:assetId, 'http', :uri, 20, TRUE)
                    """)
                    .param("assetId", assetId)
                    .param("uri", "https://fallback.invalid/20001/" + type)
                    .update();
            if (type.equals("video")) {
                jdbcClient.sql("""
                        INSERT INTO asset_locations (asset_id, provider, uri, priority, enabled)
                        VALUES (:assetId, 'http', :uri, -5, TRUE)
                        """)
                        .param("assetId", assetId)
                        .param("uri", "https://preferred.invalid/20001/video")
                        .update();
            }
        }
        jdbcClient.sql("""
                UPDATE songs
                SET current_revision_id = :revisionId
                WHERE id = 20001
                """)
                .param("revisionId", revisionId)
                .update();
        jdbcClient.sql("UPDATE songs SET status = 'HIDDEN' WHERE id = 20005").update();
        stateRepository.markDirty();

        assertThat(publicationService.publish()).isTrue();

        JsonNode songs = read("songs.json");
        assertThat(songs.size()).isEqualTo(4);
        assertThat(findSong(songs, "20005")).isNull();
        JsonNode published = song(songs, "20001");
        assertThat(asset(published, "video").get("uri").asText())
                .isEqualTo("https://preferred.invalid/20001/video");
        assertThat(asset(published, "video").get("version").asInt()).isEqualTo(3);
    }

    @Test
    void missingCoverColorUsesThePublicationFallback() throws IOException {
        jdbcClient.sql("UPDATE songs SET cover_color = NULL WHERE id = 20001").update();
        stateRepository.markDirty();

        assertThat(publicationService.publish()).isTrue();
        JsonNode songs = read("songs.json");
        assertThat(song(songs, "20001").get("coverColor").asText())
                .isEqualTo(CatalogProjectionRepository.DEFAULT_COVER_COLOR);
        CatalogState state = stateRepository.get();
        assertThat(state.needsPublication()).isFalse();
        assertThat(state.lastError()).isNull();
    }

    @Test
    void failedValidationKeepsPreviousFilesAndRecordsRetryableError() throws IOException {
        assertThat(publicationService.publish()).isTrue();
        Map<String, byte[]> before = fileBytes();

        jdbcClient.sql("UPDATE categories SET status = 'DISABLED' WHERE id = 101").update();
        stateRepository.markDirty();

        assertThat(publicationService.publish()).isFalse();
        assertThat(fileBytes()).containsExactlyEntriesOf(before);
        CatalogState state = stateRepository.get();
        assertThat(state.needsPublication()).isTrue();
        assertThat(state.lastError()).contains("unavailable song category 101");
        assertThat(filePublisher.hasCompleteCatalog()).isTrue();

        jdbcClient.sql("UPDATE categories SET status = 'ACTIVE' WHERE id = 101").update();
        stateRepository.markDirty();
        assertThat(publicationService.publish()).isTrue();
        CatalogState retried = stateRepository.get();
        assertThat(retried.needsPublication()).isFalse();
        assertThat(retried.lastError()).isNull();
    }

    private JsonNode read(String fileName) throws IOException {
        return objectMapper.readTree(Files.readAllBytes(outputDirectory.resolve(fileName)));
    }

    private Map<String, byte[]> fileBytes() throws IOException {
        Map<String, byte[]> result = new LinkedHashMap<>();
        for (String fileName : CatalogFilePublisher.FILE_NAMES) {
            result.put(fileName, Files.readAllBytes(outputDirectory.resolve(fileName)));
        }
        return result;
    }

    private void deleteGeneratedFiles() throws IOException {
        if (!Files.isDirectory(outputDirectory)) {
            return;
        }
        try (var paths = Files.list(outputDirectory)) {
            for (Path path : paths.toList()) {
                Files.deleteIfExists(path);
            }
        }
        Files.deleteIfExists(outputDirectory);
    }

    private static JsonNode song(JsonNode songs, String id) {
        JsonNode found = findSong(songs, id);
        if (found == null) {
            throw new AssertionError("Missing song " + id);
        }
        return found;
    }

    private static JsonNode findSong(JsonNode songs, String id) {
        for (JsonNode song : songs) {
            if (song.get("id").asText().equals(id)) {
                return song;
            }
        }
        return null;
    }

    private static JsonNode asset(JsonNode song, String type) {
        for (JsonNode asset : song.get("assets")) {
            if (asset.get("type").asText().equals(type)) {
                return asset;
            }
        }
        throw new AssertionError("Missing asset " + type);
    }

    private static List<String> ids(JsonNode items) {
        List<String> ids = new ArrayList<>();
        for (JsonNode item : items) {
            ids.add(item.get("id").asText());
        }
        return List.copyOf(ids);
    }

    private static String requiredProperty(String name) {
        String value = System.getProperty(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " is required by the migration-test profile");
        }
        return value;
    }
}
