package org.kirakara.server.asset;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.stereotype.Component;

@Component
class LocalStorageAdapter {

    private static final int BUFFER_SIZE = 128 * 1024;

    private final Path root;

    LocalStorageAdapter(StorageProperties properties) {
        this.root = properties.getLocalRoot().toAbsolutePath().normalize();
    }

    StoredObjectMetadata write(
            String objectKey,
            String mimeType,
            long expectedSize,
            InputStream inputStream) throws IOException {
        Path target = resolve(objectKey);
        Path temporaryDirectory = root.resolve(".upload-tmp");
        Files.createDirectories(target.getParent());
        Files.createDirectories(temporaryDirectory);
        Path temporary = Files.createTempFile(temporaryDirectory, "upload-", ".part");
        try {
            MessageDigest digest = sha256();
            long copied = 0;
            byte[] buffer = new byte[BUFFER_SIZE];
            try (DigestInputStream digestInput = new DigestInputStream(inputStream, digest);
                    var output = Files.newOutputStream(temporary)) {
                int read;
                while ((read = digestInput.read(buffer)) >= 0) {
                    if (read == 0) {
                        continue;
                    }
                    copied += read;
                    if (copied > expectedSize) {
                        throw new IOException("上传内容超过声明大小");
                    }
                    output.write(buffer, 0, read);
                }
            }
            if (copied != expectedSize) {
                throw new IOException("上传内容大小与声明不一致");
            }
            moveAtomically(temporary, target);
            return new StoredObjectMetadata(
                    copied, mimeType, HexFormat.of().formatHex(digest.digest()));
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    StoredObjectMetadata head(UploadSession session) throws IOException {
        Path target = resolve(session.objectKey());
        if (!Files.isRegularFile(target)) {
            throw new IOException("本机资源文件不存在");
        }
        return new StoredObjectMetadata(
                Files.size(target), session.mimeType(), session.sha256());
    }

    void delete(String objectKey) throws IOException {
        Files.deleteIfExists(resolve(objectKey));
    }

    private Path resolve(String objectKey) throws IOException {
        Path target = root.resolve(objectKey).normalize();
        if (!target.startsWith(root)) {
            throw new IOException("资源路径超出本机存储目录");
        }
        return target;
    }

    private MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Java runtime does not provide SHA-256", exception);
        }
    }

    private void moveAtomically(Path source, Path target) throws IOException {
        try {
            Files.move(
                    source,
                    target,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
