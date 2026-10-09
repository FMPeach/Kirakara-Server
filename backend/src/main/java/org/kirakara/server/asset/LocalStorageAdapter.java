package org.kirakara.server.asset;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class LocalStorageAdapter {

    private static final int BUFFER_SIZE = 128 * 1024;
    private static final int LOCK_STRIPES = 256;

    private final Path root;
    private final Object[] uploadLocks = new Object[LOCK_STRIPES];

    LocalStorageAdapter(StorageProperties properties) {
        this.root = properties.getLocalRoot().toAbsolutePath().normalize();
        for (int index = 0; index < uploadLocks.length; index++) {
            uploadLocks[index] = new Object();
        }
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

    LocalUploadWriteResult writeChunk(
            UUID uploadId,
            String objectKey,
            String mimeType,
            long expectedSize,
            long start,
            long chunkLength,
            InputStream inputStream) throws IOException {
        synchronized (uploadLock(uploadId)) {
            Path target = resolve(objectKey);
            Path partial = partialPath(uploadId);
            Files.createDirectories(target.getParent());
            Files.createDirectories(partial.getParent());

            if (Files.isRegularFile(target)) {
                StoredObjectMetadata metadata = inspectCompleted(target, mimeType, expectedSize);
                return new LocalUploadWriteResult(metadata.size(), metadata);
            }

            long uploadedBytes;
            try (FileChannel channel = FileChannel.open(
                    partial,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.READ,
                    StandardOpenOption.WRITE)) {
                long originalSize = channel.size();
                if (originalSize > expectedSize) {
                    throw new IOException("上传临时文件超过声明大小");
                }
                if (start > originalSize) {
                    throw new UploadOffsetMismatchException(originalSize);
                }

                long endExclusive;
                try {
                    endExclusive = Math.addExact(start, chunkLength);
                } catch (ArithmeticException exception) {
                    throw new IOException("上传分片范围溢出", exception);
                }
                if (start < 0 || chunkLength <= 0 || endExclusive > expectedSize) {
                    throw new IOException("上传分片范围无效");
                }

                try {
                    copyChunk(channel, inputStream, start, chunkLength, originalSize);
                    channel.force(true);
                } catch (IOException | RuntimeException exception) {
                    if (channel.size() > originalSize) {
                        channel.truncate(originalSize);
                        channel.force(true);
                    }
                    throw exception;
                }
                uploadedBytes = channel.size();
            }

            if (uploadedBytes != expectedSize) {
                return new LocalUploadWriteResult(uploadedBytes, null);
            }

            StoredObjectMetadata metadata = inspectCompleted(partial, mimeType, expectedSize);
            moveAtomically(partial, target);
            return new LocalUploadWriteResult(metadata.size(), metadata);
        }
    }

    long uploadedBytes(UUID uploadId, String objectKey, long expectedSize) throws IOException {
        synchronized (uploadLock(uploadId)) {
            Path target = resolve(objectKey);
            if (Files.isRegularFile(target)) {
                long size = Files.size(target);
                if (size != expectedSize) {
                    throw new IOException("已完成资源大小与声明不一致");
                }
                return size;
            }
            Path partial = partialPath(uploadId);
            if (!Files.exists(partial)) {
                return 0;
            }
            long size = Files.size(partial);
            if (size > expectedSize) {
                throw new IOException("上传临时文件超过声明大小");
            }
            return size;
        }
    }

    StoredObjectMetadata recoverCompleted(
            UUID uploadId,
            String objectKey,
            String mimeType,
            long expectedSize) throws IOException {
        synchronized (uploadLock(uploadId)) {
            Path target = resolve(objectKey);
            if (Files.isRegularFile(target)) {
                return inspectCompleted(target, mimeType, expectedSize);
            }

            Path partial = partialPath(uploadId);
            StoredObjectMetadata metadata = inspectCompleted(partial, mimeType, expectedSize);
            Files.createDirectories(target.getParent());
            moveAtomically(partial, target);
            return metadata;
        }
    }

    void delete(UUID uploadId, String objectKey) throws IOException {
        synchronized (uploadLock(uploadId)) {
            Files.deleteIfExists(resolve(objectKey));
            Files.deleteIfExists(partialPath(uploadId));
        }
    }

    private void copyChunk(
            FileChannel channel,
            InputStream inputStream,
            long start,
            long chunkLength,
            long existingSize) throws IOException {
        byte[] incoming = new byte[BUFFER_SIZE];
        byte[] existing = new byte[BUFFER_SIZE];
        long received = 0;
        long position = start;
        int read;
        while ((read = inputStream.read(incoming)) >= 0) {
            if (read == 0) {
                continue;
            }
            received += read;
            if (received > chunkLength) {
                throw new IOException("上传分片超过声明大小");
            }

            int compared = (int) Math.min(read, Math.max(0, existingSize - position));
            if (compared > 0) {
                readFully(channel, existing, compared, position);
                for (int index = 0; index < compared; index++) {
                    if (incoming[index] != existing[index]) {
                        throw new IOException("重试分片与已接收内容不一致");
                    }
                }
                position += compared;
            }

            if (compared < read) {
                ByteBuffer newBytes = ByteBuffer.wrap(incoming, compared, read - compared);
                channel.position(position);
                while (newBytes.hasRemaining()) {
                    channel.write(newBytes);
                }
                position += read - compared;
            }
        }
        if (received != chunkLength) {
            throw new IOException("上传分片大小与声明不一致");
        }
    }

    private void readFully(
            FileChannel channel, byte[] destination, int length, long position) throws IOException {
        ByteBuffer buffer = ByteBuffer.wrap(destination, 0, length);
        long offset = position;
        while (buffer.hasRemaining()) {
            int read = channel.read(buffer, offset);
            if (read < 0) {
                throw new IOException("已接收分片内容不完整");
            }
            offset += read;
        }
    }

    private StoredObjectMetadata inspectCompleted(
            Path path, String mimeType, long expectedSize) throws IOException {
        if (!Files.isRegularFile(path) || Files.size(path) != expectedSize) {
            throw new IOException("已完成资源大小与声明不一致");
        }
        MessageDigest digest = sha256();
        byte[] buffer = new byte[BUFFER_SIZE];
        try (DigestInputStream input = new DigestInputStream(Files.newInputStream(path), digest)) {
            while (input.read(buffer) >= 0) {
                // DigestInputStream updates the digest while the file is drained.
            }
        }
        return new StoredObjectMetadata(
                expectedSize, mimeType, HexFormat.of().formatHex(digest.digest()));
    }

    private Path partialPath(UUID uploadId) {
        return root.resolve(".upload-tmp").resolve(uploadId + ".part");
    }

    private Object uploadLock(UUID uploadId) {
        return uploadLocks[(uploadId.hashCode() & Integer.MAX_VALUE) % uploadLocks.length];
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
