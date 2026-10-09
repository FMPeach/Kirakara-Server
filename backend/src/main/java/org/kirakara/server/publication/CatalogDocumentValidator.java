package org.kirakara.server.publication;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
class CatalogDocumentValidator {

    private static final Pattern PUBLIC_ID = Pattern.compile("^[0-9]+$");
    private static final Pattern COVER_COLOR = Pattern.compile("^[0-9a-fA-F]{6}$");
    private static final Pattern HASH = Pattern.compile("^sha256:(?!0{64}$)[0-9a-f]{64}$");
    private static final Set<String> ASSET_TYPES = Set.of(
            "video", "vocal", "inst", "cover", "krl");
    private static final Set<String> REQUIRED_ASSET_TYPES = Set.of(
            "video", "vocal", "inst", "krl");

    void validate(CatalogDocuments documents) {
        require(documents != null, "Catalog documents are missing");
        Map<String, PublicCategory> categories = uniqueById(
                documents.categories().items(), PublicCategory::id, "category");
        Map<String, PublicArtist> artists = uniqueById(
                documents.artists(), PublicArtist::id, "artist");
        Map<String, PublicSong> songs = uniqueById(
                documents.songs(), PublicSong::id, "song");

        validateCategories(categories.values());
        validateArtists(artists.values(), categories);
        validateSongs(songs.values(), artists, categories);
        validateRankings(documents.rankings(), songs, categories);
    }

    private void validateCategories(Iterable<PublicCategory> categories) {
        for (PublicCategory category : categories) {
            require(Set.of("song", "artist").contains(category.type()),
                    "Category " + category.id() + " has invalid type");
            require(notBlank(category.name()),
                    "Category " + category.id() + " has a blank name");
            require(category.order() >= 0,
                    "Category " + category.id() + " has a negative order");
        }
    }

    private void validateArtists(
            Iterable<PublicArtist> artists,
            Map<String, PublicCategory> categories) {
        for (PublicArtist artist : artists) {
            require(notBlank(artist.name()), "Artist " + artist.id() + " has a blank name");
            require(notBlank(artist.type()), "Artist " + artist.id() + " has a blank type");
            requireUnique(artist.categoryIds(), "artist " + artist.id() + " category");
            for (String categoryId : artist.categoryIds()) {
                PublicCategory category = categories.get(categoryId);
                require(category != null && category.type().equals("artist"),
                        "Artist " + artist.id() + " references unavailable artist category "
                                + categoryId);
            }
        }
    }

    private void validateSongs(
            Iterable<PublicSong> songs,
            Map<String, PublicArtist> artists,
            Map<String, PublicCategory> categories) {
        for (PublicSong song : songs) {
            require(notBlank(song.title()), "Song " + song.id() + " has a blank title");
            require(song.artistLine() != null,
                    "Song " + song.id() + " has no artistLine");
            require(song.coverColor() != null && COVER_COLOR.matcher(song.coverColor()).matches(),
                    "Song " + song.id() + " has an invalid coverColor");
            if (song.primaryArtistId() != null) {
                require(artists.containsKey(song.primaryArtistId()),
                        "Song " + song.id() + " references unavailable primary artist "
                                + song.primaryArtistId());
            }

            Set<String> artistRefKeys = new HashSet<>();
            for (PublicArtistRef artistRef : song.artistRefs()) {
                require(artists.containsKey(artistRef.id()),
                        "Song " + song.id() + " references unavailable artist " + artistRef.id());
                require(notBlank(artistRef.role()),
                        "Song " + song.id() + " has an artist with a blank role");
                require(artistRefKeys.add(artistRef.id() + "\u0000" + artistRef.role()),
                        "Song " + song.id() + " has a duplicate artist role");
            }
            for (PublicCredit credit : song.credits()) {
                require(notBlank(credit.name()) && notBlank(credit.role()),
                        "Song " + song.id() + " has an invalid credit");
                require(credit.entityId() == null || artists.containsKey(credit.entityId()),
                        "Song " + song.id() + " credit references unavailable artist "
                                + credit.entityId());
            }

            requireUnique(song.categoryIds(), "song " + song.id() + " category");
            for (String categoryId : song.categoryIds()) {
                PublicCategory category = categories.get(categoryId);
                require(category != null && category.type().equals("song"),
                        "Song " + song.id() + " references unavailable song category "
                                + categoryId);
            }
            requireUnique(song.workIds(), "song " + song.id() + " work ID");
            requireUnique(song.tags(), "song " + song.id() + " tag");
            require(song.tags().stream().allMatch(CatalogDocumentValidator::notBlank),
                    "Song " + song.id() + " has a blank tag");

            Set<String> assetTypes = new HashSet<>();
            for (PublicAsset asset : song.assets()) {
                require(ASSET_TYPES.contains(asset.type()),
                        "Song " + song.id() + " has an invalid asset type " + asset.type());
                require(assetTypes.add(asset.type()),
                        "Song " + song.id() + " has duplicate asset type " + asset.type());
                require(notBlank(asset.uri()),
                        "Song " + song.id() + " asset " + asset.type() + " has no URI");
                require(isAbsoluteHttpUri(asset.uri()),
                        "Song " + song.id() + " asset " + asset.type()
                                + " does not have an absolute HTTP(S) URI");
                require(asset.version() >= 1 && asset.size() >= 0,
                        "Song " + song.id() + " asset " + asset.type()
                                + " has invalid metadata");
                require(asset.hash() == null || HASH.matcher(asset.hash()).matches(),
                        "Song " + song.id() + " asset " + asset.type()
                                + " has an invalid hash");
            }
            require(assetTypes.containsAll(REQUIRED_ASSET_TYPES),
                    "Song " + song.id() + " lacks a publishable video, vocal, inst or krl");
        }
    }

    private void validateRankings(
            List<PublicRanking> rankings,
            Map<String, PublicSong> songs,
            Map<String, PublicCategory> categories) {
        require(!rankings.isEmpty() && rankings.getFirst().categoryId() == null,
                "Rankings must start with the overall list");
        Set<String> categoryIds = new HashSet<>();
        for (PublicRanking ranking : rankings) {
            String categoryKey = ranking.categoryId() == null ? "<overall>" : ranking.categoryId();
            require(categoryIds.add(categoryKey), "Duplicate ranking list " + categoryKey);
            require(notBlank(ranking.name()), "Ranking " + categoryKey + " has a blank name");
            if (ranking.categoryId() != null) {
                PublicCategory category = categories.get(ranking.categoryId());
                require(category != null && category.type().equals("song"),
                        "Ranking references unavailable song category " + ranking.categoryId());
            }
            Set<String> rankedSongs = new HashSet<>();
            for (int index = 0; index < ranking.entries().size(); index++) {
                PublicRankingEntry entry = ranking.entries().get(index);
                require(entry.rank() == index + 1,
                        "Ranking " + categoryKey + " has a non-sequential rank");
                PublicSong song = songs.get(entry.songId());
                require(song != null,
                        "Ranking " + categoryKey + " references unavailable song "
                                + entry.songId());
                require(rankedSongs.add(entry.songId()),
                        "Ranking " + categoryKey + " repeats song " + entry.songId());
                require(entry.playCount() >= 0,
                        "Ranking " + categoryKey + " has a negative fixed count");
                require(ranking.categoryId() == null
                                || song.categoryIds().contains(ranking.categoryId()),
                        "Ranking " + categoryKey + " contains a song outside the category");
            }
        }
    }

    private static <T> Map<String, T> uniqueById(
            List<T> values,
            Function<T, String> idFunction,
            String label) {
        Map<String, T> result = new HashMap<>();
        for (T value : values) {
            String id = idFunction.apply(value);
            require(id != null && PUBLIC_ID.matcher(id).matches(),
                    "Invalid " + label + " ID: " + id);
            require(result.putIfAbsent(id, value) == null,
                    "Duplicate " + label + " ID: " + id);
        }
        return result;
    }

    private static void requireUnique(List<String> values, String label) {
        require(new HashSet<>(values).size() == values.size(), "Duplicate " + label);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static boolean isAbsoluteHttpUri(String value) {
        try {
            URI uri = new URI(value);
            return uri.isAbsolute()
                    && uri.getHost() != null
                    && uri.getUserInfo() == null
                    && ("http".equalsIgnoreCase(uri.getScheme())
                            || "https".equalsIgnoreCase(uri.getScheme()));
        } catch (URISyntaxException exception) {
            return false;
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new CatalogPublicationException(message);
        }
    }
}
