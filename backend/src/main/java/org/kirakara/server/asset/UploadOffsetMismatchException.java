package org.kirakara.server.asset;

import java.io.IOException;

class UploadOffsetMismatchException extends IOException {

    private final long expectedOffset;

    UploadOffsetMismatchException(long expectedOffset) {
        super("上传分片位置不连续，应从字节 " + expectedOffset + " 继续");
        this.expectedOffset = expectedOffset;
    }

    long expectedOffset() {
        return expectedOffset;
    }
}
