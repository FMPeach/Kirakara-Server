package org.kirakara.server.song;

import java.util.List;
import org.kirakara.server.audit.AuditLogService;
import org.kirakara.server.auth.AuthenticatedUser;
import org.kirakara.server.common.api.ApiException;
import org.kirakara.server.common.api.PublicId;
import org.kirakara.server.publication.CatalogStateRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SongManagementService {

    private final SongManagementRepository repository;
    private final SongRepository songRepository;
    private final CatalogStateRepository catalogStateRepository;
    private final AuditLogService auditLogService;

    public SongManagementService(
            SongManagementRepository repository,
            SongRepository songRepository,
            CatalogStateRepository catalogStateRepository,
            AuditLogService auditLogService) {
        this.repository = repository;
        this.songRepository = songRepository;
        this.catalogStateRepository = catalogStateRepository;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public List<SongRevisionView> revisions(String publicId) {
        long songId = PublicId.parse(publicId);
        if (songRepository.findById(songId).isEmpty()) {
            throw notFound();
        }
        return repository.findRevisions(songId);
    }

    @Transactional
    public SongDetail hide(String publicId, AuthenticatedUser actor) {
        long songId = PublicId.parse(publicId);
        SongManagementRepository.SongState song = lockSong(songId);
        if (song.status().equals("HIDDEN")) {
            return requireSong(songId);
        }
        if (!song.status().equals("PUBLISHED")) {
            throw conflict("song_not_hideable", "只有已发布歌曲可以隐藏");
        }
        repository.setSongStatus(songId, "HIDDEN");
        changed(actor, songId, "SONG_HIDDEN", "隐藏歌曲");
        return requireSong(songId);
    }

    @Transactional
    public SongDetail restore(String publicId, AuthenticatedUser actor) {
        long songId = PublicId.parse(publicId);
        SongManagementRepository.SongState song = lockSong(songId);
        if (song.status().equals("PUBLISHED")) {
            return requireSong(songId);
        }
        if (!song.status().equals("HIDDEN")) {
            throw conflict("song_not_restorable", "只有隐藏歌曲可以恢复");
        }
        if (song.currentRevisionId() == null) {
            throw conflict("song_revision_missing", "歌曲没有可发布的当前媒体 revision");
        }
        if (!repository.revisionHasPublishableAssets(song.currentRevisionId())) {
            throw conflict(
                    "song_revision_incomplete",
                    "当前 revision 缺少 video、vocal、inst、krl 或可用位置");
        }
        repository.setSongStatus(songId, "PUBLISHED");
        changed(actor, songId, "SONG_RESTORED", "恢复歌曲发布状态");
        return requireSong(songId);
    }

    @Transactional
    public SongDetail activateRevision(
            String songPublicId,
            String revisionPublicId,
            AuthenticatedUser actor) {
        long songId = PublicId.parse(songPublicId);
        long revisionId = PublicId.parse(revisionPublicId);
        SongManagementRepository.SongState song = lockSong(songId);
        SongManagementRepository.RevisionState revision =
                repository.lockRevision(songId, revisionId);
        if (revision == null) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND,
                    "song_revision_not_found",
                    "媒体 revision 不存在或不属于该歌曲");
        }
        if (!repository.revisionHasPublishableAssets(revisionId)) {
            throw conflict(
                    "song_revision_incomplete",
                    "目标 revision 缺少 video、vocal、inst、krl 或可用位置");
        }
        if (song.currentRevisionId() != null && song.currentRevisionId() == revisionId) {
            return requireSong(songId);
        }
        repository.activateRevision(songId, revisionId);
        changed(
                actor,
                songId,
                "SONG_REVISION_ACTIVATED",
                "切换当前媒体 revision 为 #" + revisionId);
        return requireSong(songId);
    }

    private SongManagementRepository.SongState lockSong(long songId) {
        SongManagementRepository.SongState song = repository.lockSong(songId);
        if (song == null || song.status().equals("DELETED")) {
            throw notFound();
        }
        return song;
    }

    private SongDetail requireSong(long songId) {
        return songRepository.findById(songId).orElseThrow(SongManagementService::notFound);
    }

    private void changed(
            AuthenticatedUser actor,
            long songId,
            String action,
            String summary) {
        catalogStateRepository.markDirty();
        auditLogService.record(actor, action, "song", songId, summary);
    }

    private static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "song_not_found", "歌曲不存在");
    }
}
