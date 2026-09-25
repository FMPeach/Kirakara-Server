package org.kirakara.server.song;

import java.time.Duration;
import java.time.Instant;
import org.kirakara.server.audit.AuditLogService;
import org.kirakara.server.auth.AuthenticatedUser;
import org.kirakara.server.common.api.ApiException;
import org.kirakara.server.common.api.PublicId;
import org.kirakara.server.publication.CatalogStateRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SongDeletionService {

    private final SongManagementRepository managementRepository;
    private final SongDeletionRepository deletionRepository;
    private final SongRepository songRepository;
    private final SongDeletionProperties properties;
    private final CatalogStateRepository catalogStateRepository;
    private final AuditLogService auditLogService;

    public SongDeletionService(
            SongManagementRepository managementRepository,
            SongDeletionRepository deletionRepository,
            SongRepository songRepository,
            SongDeletionProperties properties,
            CatalogStateRepository catalogStateRepository,
            AuditLogService auditLogService) {
        this.managementRepository = managementRepository;
        this.deletionRepository = deletionRepository;
        this.songRepository = songRepository;
        this.properties = properties;
        this.catalogStateRepository = catalogStateRepository;
        this.auditLogService = auditLogService;
    }

    @Transactional
    public SongDetail requestDeletion(String publicId, AuthenticatedUser actor) {
        long songId = PublicId.parse(publicId);
        SongManagementRepository.SongState song = managementRepository.lockSong(songId);
        if (song == null) {
            throw notFound();
        }
        if (song.status().equals("DELETED")) {
            SongDeletionRepository.SongDeletionState existing = deletionRepository.find(songId)
                    .orElseThrow(SongDeletionService::notFound);
            if (existing.state().equals("PENDING")) {
                return requireSong(songId);
            }
            throw conflict("song_deletion_not_repeatable", "歌曲已进入清理流程或已经清理完成");
        }

        Duration gracePeriod = properties.getGracePeriod();
        if (gracePeriod == null || gracePeriod.isZero() || gracePeriod.isNegative()) {
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "song_deletion_configuration_invalid",
                    "歌曲删除冷静期配置无效");
        }
        Instant requestedAt = Instant.now();
        deletionRepository.schedule(
                songId,
                actor.id(),
                song.status(),
                requestedAt,
                requestedAt.plus(gracePeriod));
        managementRepository.setSongStatus(songId, "DELETED");
        catalogStateRepository.markDirty();
        auditLogService.record(
                actor,
                "SONG_DELETION_REQUESTED",
                "song",
                songId,
                "歌曲进入 3 天删除冷静期");
        return requireSong(songId);
    }

    @Transactional
    public SongDetail cancelDeletion(String publicId, AuthenticatedUser actor) {
        long songId = PublicId.parse(publicId);
        SongManagementRepository.SongState song = managementRepository.lockSong(songId);
        if (song == null) {
            throw notFound();
        }
        SongDeletionRepository.SongDeletionState deletion = deletionRepository.find(songId)
                .orElseThrow(() -> conflict(
                        "song_deletion_not_pending", "歌曲没有可撤销的删除请求"));
        if (!song.status().equals("DELETED")
                || !deletion.state().equals("PENDING")
                || !deletionRepository.cancel(songId, Instant.now())) {
            throw conflict(
                    "song_deletion_not_cancellable",
                    "删除冷静期已结束或媒体清理已经开始");
        }
        managementRepository.setSongStatus(songId, deletion.previousStatus());
        catalogStateRepository.markDirty();
        auditLogService.record(
                actor,
                "SONG_DELETION_CANCELLED",
                "song",
                songId,
                "撤销歌曲删除并恢复为 " + deletion.previousStatus());
        return requireSong(songId);
    }

    private SongDetail requireSong(long songId) {
        return songRepository.findById(songId).orElseThrow(SongDeletionService::notFound);
    }

    private static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "song_not_found", "歌曲不存在");
    }
}
