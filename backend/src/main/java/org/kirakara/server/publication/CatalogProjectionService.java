package org.kirakara.server.publication;

import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.kirakara.server.asset.StoragePublicUriService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class CatalogProjectionService {

    private static final PublicLabelMaps LABEL_MAPS = new PublicLabelMaps(
            orderedMap(
                    "song", "歌曲分类",
                    "artist", "歌手分组"),
            orderedMap(
                    "solo", "歌手",
                    "group", "组合",
                    "circle", "社团",
                    "character", "角色",
                    "voice_actor", "声优",
                    "vocal_synth", "声库",
                    "creator", "创作者",
                    "other", "其他"),
            orderedMap(
                    "vocal", "演唱",
                    "character_vocal", "角色演唱",
                    "voice_actor", "声优",
                    "vocal_synth", "声库",
                    "circle", "社团",
                    "creator", "创作者",
                    "featured", "合作",
                    "lyricist", "作词",
                    "composer", "作曲",
                    "arranger", "编曲",
                    "original_composer", "原曲作曲",
                    "original_track", "原曲",
                    "original_work", "原作"),
            orderedMap(
                    "video", "视频",
                    "vocal", "原唱",
                    "inst", "伴奏",
                    "cover", "封面",
                    "krl", "KRL"));

    private final CatalogProjectionRepository repository;
    private final CatalogStateRepository stateRepository;
    private final PublicationProperties properties;
    private final StoragePublicUriService publicUriService;

    CatalogProjectionService(
            CatalogProjectionRepository repository,
            CatalogStateRepository stateRepository,
            PublicationProperties properties,
            StoragePublicUriService publicUriService) {
        this.repository = repository;
        this.stateRepository = stateRepository;
        this.properties = properties;
        this.publicUriService = publicUriService;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    CatalogSnapshot capture() {
        var capturedAt = stateRepository.transactionTimestamp();
        var capturedDirtyAt = stateRepository.get().dirtyAt();
        List<PublicArtist> artists = repository.findArtists();
        List<PublicCategory> categories = repository.findCategories();
        URI publicBaseUri = publicUriService.currentBaseUri();
        List<PublicSong> songs = repository.findSongs().stream()
                .map(song -> song.withAssets(song.assets().stream()
                        .map(asset -> asset.withUri(
                                publicUriService.resolve(publicBaseUri, asset.uri())))
                        .toList()))
                .toList();
        List<PublicRanking> rankings = rankings(categories, songs);
        return new CatalogSnapshot(
                capturedAt,
                capturedDirtyAt,
                new CatalogDocuments(
                        artists,
                        new PublicCategories(categories, LABEL_MAPS),
                        songs,
                        rankings));
    }

    private List<PublicRanking> rankings(
            List<PublicCategory> categories,
            List<PublicSong> songs) {
        List<PublicRanking> result = new ArrayList<>();
        result.add(new PublicRanking(null, "总榜", entries(songs, ignored -> true)));
        for (PublicCategory category : categories) {
            if (!category.type().equals("song")) {
                continue;
            }
            result.add(new PublicRanking(
                    category.id(),
                    category.name(),
                    entries(songs, song -> song.categoryIds().contains(category.id()))));
        }
        return List.copyOf(result);
    }

    private List<PublicRankingEntry> entries(
            List<PublicSong> songs,
            Predicate<PublicSong> filter) {
        List<PublicSong> ranked = songs.stream()
                .filter(filter)
                .filter(song -> song.fixedPlayCount() > 0)
                .sorted(Comparator
                        .comparingLong(PublicSong::fixedPlayCount)
                        .reversed()
                        .thenComparing(song -> Long.parseLong(song.id())))
                .limit(properties.getRankingLimit())
                .toList();
        List<PublicRankingEntry> entries = new ArrayList<>(ranked.size());
        for (int index = 0; index < ranked.size(); index++) {
            PublicSong song = ranked.get(index);
            entries.add(new PublicRankingEntry(
                    index + 1,
                    song.id(),
                    song.fixedPlayCount()));
        }
        return List.copyOf(entries);
    }

    private static Map<String, String> orderedMap(String... values) {
        if (values.length % 2 != 0) {
            throw new IllegalArgumentException("Label map requires key/value pairs");
        }
        Map<String, String> result = new LinkedHashMap<>();
        for (int index = 0; index < values.length; index += 2) {
            result.put(values[index], values[index + 1]);
        }
        return Collections.unmodifiableMap(result);
    }
}
