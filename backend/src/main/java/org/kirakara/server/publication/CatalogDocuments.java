package org.kirakara.server.publication;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.List;
import java.util.Map;

record CatalogDocuments(
        List<PublicArtist> artists,
        PublicCategories categories,
        List<PublicSong> songs,
        List<PublicRanking> rankings) {
}

record PublicArtist(
        String id,
        String name,
        String type,
        List<String> categoryIds,
        String note,
        String avatarUri) {
}

record PublicCategories(
        List<PublicCategory> items,
        PublicLabelMaps labelMaps) {
}

record PublicCategory(
        String id,
        String type,
        String name,
        String note,
        int order) {
}

record PublicLabelMaps(
        Map<String, String> categoryTypes,
        Map<String, String> artistTypes,
        Map<String, String> roles,
        Map<String, String> assetTypes) {
}

record PublicSong(
        String id,
        String title,
        String artistLine,
        @JsonInclude(JsonInclude.Include.NON_NULL) String primaryArtistId,
        List<PublicArtistRef> artistRefs,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<PublicCredit> credits,
        List<String> categoryIds,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<String> workIds,
        List<String> tags,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<String> searchHints,
        String coverColor,
        List<PublicAsset> assets,
        @JsonIgnore long fixedPlayCount) {

    PublicSong withAssets(List<PublicAsset> replacementAssets) {
        return new PublicSong(
                id,
                title,
                artistLine,
                primaryArtistId,
                artistRefs,
                credits,
                categoryIds,
                workIds,
                tags,
                searchHints,
                coverColor,
                replacementAssets,
                fixedPlayCount);
    }
}

record PublicArtistRef(
        String id,
        String role,
        boolean display) {
}

record PublicCredit(
        String name,
        String role,
        String entityId,
        boolean display) {
}

record PublicAsset(
        String type,
        String uri,
        int version,
        @JsonInclude(JsonInclude.Include.NON_NULL) String hash,
        long size) {

    PublicAsset withUri(String replacementUri) {
        return new PublicAsset(type, replacementUri, version, hash, size);
    }
}

record PublicRanking(
        String categoryId,
        String name,
        List<PublicRankingEntry> entries) {
}

record PublicRankingEntry(
        int rank,
        String songId,
        long playCount) {
}
