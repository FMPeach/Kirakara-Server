package org.kirakara.server;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.kirakara.server.artist.ArtistRepository;
import org.kirakara.server.category.CategoryRepository;
import org.kirakara.server.common.catalogimport.CatalogFixtureImportService;
import org.kirakara.server.song.SongDetail;
import org.kirakara.server.song.SongRepository;
import org.kirakara.server.tag.TagRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "kirakara.catalog-import.enabled=false")
@Transactional
class CatalogFixtureImportIT {

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> requiredProperty("test.database.url"));
        registry.add("spring.datasource.username", () -> requiredProperty("test.database.username"));
        registry.add("spring.datasource.password", () ->
                System.getProperty("test.database.password", ""));
    }

    @Autowired
    private CatalogFixtureImportService importService;

    @Autowired
    private ArtistRepository artistRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private TagRepository tagRepository;

    @Autowired
    private SongRepository songRepository;

    @Autowired
    private JdbcClient jdbcClient;

    @BeforeEach
    void clearCatalog() {
        jdbcClient.sql("""
                TRUNCATE TABLE songs, artists, categories, tags
                RESTART IDENTITY CASCADE
                """).update();
    }

    @Test
    void importsAllFixturesIdempotentlyAndKeepsArtistLineIndependent() {
        Path fixtureDirectory = Path.of("src/test/resources/fixtures/catalog");

        CatalogFixtureImportService.ImportResult first =
                importService.importDirectory(fixtureDirectory);
        CatalogFixtureImportService.ImportResult second =
                importService.importDirectory(fixtureDirectory);

        assertThat(first.artists()).isEqualTo(9);
        assertThat(first.categories()).isEqualTo(6);
        assertThat(first.songs()).isEqualTo(5);
        assertThat(first.assets()).isEqualTo(25);
        assertThat(first.newlyCreatedTags()).isPositive();
        assertThat(second.newlyCreatedTags()).isZero();
        assertThat(second.totalTags()).isEqualTo(first.totalTags());

        assertThat(artistRepository.findPage(null, 1, 20).total()).isEqualTo(9);
        assertThat(categoryRepository.findPage(null, null, 1, 20).total()).isEqualTo(6);
        assertThat(tagRepository.findPage(null, null, 1, 100).total())
                .isEqualTo(first.totalTags());
        assertThat(songRepository.findPage(null, null, null, 1, 20).total()).isEqualTo(5);
        assertThat(artistRepository.findPage("Aiobahn", 1, 20).total()).isEqualTo(1);

        SongDetail internetAngel = songRepository.findById(20004).orElseThrow();
        assertThat(internetAngel.artistLine())
                .isEqualTo("Aiobahn +81; 超てんちゃん (CV: 天城サリー)");
        assertThat(internetAngel.artistRefs())
                .extracting(SongDetail.ArtistRef::id)
                .containsExactly("6", "7", "8");

        SongDetail vocaloidSong = songRepository.findById(20002).orElseThrow();
        assertThat(vocaloidSong.credits())
                .extracting(SongDetail.Credit::name)
                .containsExactly("Noz.");
        assertThat(songRepository.findById(20003).orElseThrow().workIds())
                .containsExactly("knm");
        assertThat(songRepository.findById(20001).orElseThrow().playCount()).isEqualTo(42);
        assertThat(songRepository.findById(20001).orElseThrow().assets())
                .filteredOn(asset -> asset.type().equals("cover"))
                .singleElement()
                .extracting(SongDetail.Asset::hash)
                .isNull();

        jdbcClient.sql("UPDATE artists SET name = 'renamed' WHERE id = 6").update();
        jdbcClient.sql("DELETE FROM song_artists WHERE song_id = 20004").update();

        SongDetail afterRelationshipChange = songRepository.findById(20004).orElseThrow();
        assertThat(afterRelationshipChange.artistRefs()).isEmpty();
        assertThat(afterRelationshipChange.artistLine())
                .isEqualTo("Aiobahn +81; 超てんちゃん (CV: 天城サリー)");
    }

    private static String requiredProperty(String name) {
        String value = System.getProperty(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " is required by the migration-test profile");
        }
        return value;
    }
}
