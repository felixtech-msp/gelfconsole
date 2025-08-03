package io.felixtech.gelfconsole;

import org.json.JSONObject;

import javax.swing.*;
import java.io.*;
import java.math.BigDecimal;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

public final class Main {
    private static final Map<UUID, GELFChunkBuffer> chunkBuffers = new ConcurrentHashMap<>();

    public static void main(String[] args) {
        startChunkCleaner();
        try (DatagramSocket socket = new DatagramSocket(122)) {
            System.out.println("Listening on UDP port 122...");
            byte[] buffer = new byte[8192];

            while (true) {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                socket.receive(packet);
                byte[] data = Arrays.copyOf(packet.getData(), packet.getLength());

                String jsonStr = handleIncomingData(data);
                if (jsonStr == null) {
                    System.out.println("!! Failed to decompress or parse message.");
                    continue;
                }

                JSONObject jsonObject = new JSONObject(jsonStr);

                BigDecimal timestamp = jsonObject.getBigDecimal("timestamp");
                ZonedDateTime dateTime = Instant.ofEpochSecond(timestamp.longValue()).atZone(ZoneId.systemDefault());
                String time = dateTime.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z"));

                String level = LogLevel.values()[jsonObject.getInt("level")].name();
                System.out.println("--------------------------------------------------");
                System.out.println("Timestamp: " + time);
                System.out.println("Level: " + level);
                System.out.println("Message: " + jsonObject.getString("short_message"));
                System.out.println("Class Name: " + jsonObject.getString("_ClassName"));
                System.out.println("Method Name: " + jsonObject.getString("_MethodName"));
                if (jsonObject.has("full_message")) {
                    System.out.println("Full Message: \r\n" + jsonObject.getString("full_message"));
                }
            }
        } catch (IOException ex) {
            System.err.println("IOException: " + ex.getMessage());
            JOptionPane.showMessageDialog(null, ex.getMessage(), "GELF Console", JOptionPane.ERROR_MESSAGE);
        }
    }

    private static String handleIncomingData(byte[] data) {
        if (data.length >= 2 && data[0] == (byte) 0x1e && data[1] == (byte) 0x0f) {
            // Chunked GELF message
            UUID messageId = getMessageId(data);
            int seqNum = Byte.toUnsignedInt(data[10]);
            int totalChunks = Byte.toUnsignedInt(data[11]);
            byte[] chunkData = Arrays.copyOfRange(data, 12, data.length);

            GELFChunkBuffer buffer = chunkBuffers.computeIfAbsent(messageId, id -> new GELFChunkBuffer(totalChunks));
            buffer.addChunk(seqNum, chunkData);

            if (buffer.isComplete()) {
                chunkBuffers.remove(messageId);
                byte[] fullMessage = buffer.assemble();
                return decompress(fullMessage);
            } else {
                return null;
            }
        } else {
            // Single-packet GELF message
            return decompress(data);
        }
    }

    private static UUID getMessageId(byte[] data) {
        byte[] idBytes = Arrays.copyOfRange(data, 2, 10);
        // Pad to 16 bytes to create a UUID
        byte[] uuidBytes = new byte[16];
        System.arraycopy(idBytes, 0, uuidBytes, 0, idBytes.length);
        return UUID.nameUUIDFromBytes(uuidBytes);
    }

    private static String decompress(byte[] data) {
        try {
            // Try GZIP
            return new String(decompressStream(new GZIPInputStream(new ByteArrayInputStream(data))));
        } catch (IOException gzipEx) {
            try {
                // Try ZLIB
                return new String(decompressStream(new InflaterInputStream(new ByteArrayInputStream(data))));
            } catch (IOException zlibEx) {
                return null;
            }
        }
    }

    private static byte[] decompressStream(InputStream is) throws IOException {
        byte[] buffer = new byte[1024];
        ByteArrayOutputStream baos = new ByteArrayOutputStream();

        int len;
        while ((len = is.read(buffer)) != -1) {
            baos.write(buffer, 0, len);
        }

        return baos.toByteArray();
    }

    private static void startChunkCleaner() {
        ScheduledExecutorService cleaner = Executors.newSingleThreadScheduledExecutor();
        cleaner.scheduleAtFixedRate(() -> {
            long now = System.currentTimeMillis();
            chunkBuffers.entrySet().removeIf(entry -> now - entry.getValue().getLastUpdated() > 10000);
        }, 10, 10, TimeUnit.SECONDS);
    }
}
