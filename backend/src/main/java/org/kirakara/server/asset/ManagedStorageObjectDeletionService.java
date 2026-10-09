package org.kirakara.server.asset;

import java.io.IOException;
import java.util.List;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.exception.SdkException;

@Service
public class ManagedStorageObjectDeletionService {

    private final ManagedStorageObjectRepository repository;
    private final LocalStorageAdapter localStorage;
    private final S3CompatibleStorageAdapter s3Storage;

    public ManagedStorageObjectDeletionService(
            ManagedStorageObjectRepository repository,
            LocalStorageAdapter localStorage,
            S3CompatibleStorageAdapter s3Storage) {
        this.repository = repository;
        this.localStorage = localStorage;
        this.s3Storage = s3Storage;
    }

    public int deleteSongObjects(long songId) {
        List<ManagedStorageObject> objects = repository.findDeletableForSong(songId);
        for (ManagedStorageObject object : objects) {
            deleteObject(object);
        }
        repository.markDeleted(objects.stream()
                .map(ManagedStorageObject::uploadSessionId)
                .toList());
        return objects.size();
    }

    void deleteObject(ManagedStorageObject object) {
        try {
            if (object.storageMode() == StorageMode.LOCAL) {
                localStorage.delete(object.uploadSessionId(), object.objectKey());
            } else {
                s3Storage.delete(object);
            }
        } catch (IOException | SdkException exception) {
            throw new IllegalStateException("媒体对象删除失败", exception);
        }
    }
}
