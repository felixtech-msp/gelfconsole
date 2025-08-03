package io.felixtech.gelfconsole;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicLong;

class GELFChunkBuffer {
    private final byte[][] chunks;
    private final AtomicLong lastUpdated = new AtomicLong(System.currentTimeMillis());

    GELFChunkBuffer(int totalChunks) {
        this.chunks = new byte[totalChunks][];
    }

    void addChunk(int index, byte[] data) {
        if (index >= 0 && index < chunks.length) {
            chunks[index] = data;
            lastUpdated.set(System.currentTimeMillis());
        }
    }

    boolean isComplete() {
        for (byte[] chunk : chunks) {
            if (chunk == null)
                return false;
        }
        return true;
    }

    byte[] assemble() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            for (byte[] chunk : chunks) {
                out.write(chunk);
            }
        } catch (IOException e) {
            return null;
        }
        return out.toByteArray();
    }

    long getLastUpdated() {
        return lastUpdated.get();
    }
}
