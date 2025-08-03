package io.felixtech.gelfconsole;

import org.json.JSONObject;

import javax.swing.*;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

public final class Main {
    public static void main(String[] args) {
        try (DatagramSocket socket = new DatagramSocket(122)) {
            System.out.println("Listening on UDP port " + 122 + "...");
            byte[] buffer = new byte[200];

            while (true) {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                socket.receive(packet);
                byte[] data = new byte[packet.getLength()];
                System.arraycopy(packet.getData(), 0, data, 0, packet.getLength());

                String jsonStr = decompress(data);
                if (jsonStr == null) {
                    System.out.println("Failed to decompress or parse message.");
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
            }
        } catch (IOException ex) {
            System.err.println("IOException: " + ex.getMessage());
            JOptionPane.showMessageDialog(null, ex.getMessage(), "GELF Console", JOptionPane.ERROR_MESSAGE);
        }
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
}
