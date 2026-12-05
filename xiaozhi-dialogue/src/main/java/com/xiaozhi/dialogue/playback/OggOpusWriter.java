package com.xiaozhi.dialogue.playback;

import java.io.Closeable;
import java.io.IOException;
import java.io.OutputStream;

/**
 * 最小 Ogg/Opus 封装器。
 * <p>
 * gagravarr 的 OpusFile 写出的页面 granule position 恒为 0，浏览器/波形组件无法计算时长，
 * 导致助手音频无法播放。这里自己写 Ogg 页，按 60ms/帧累加 granule（48kHz 下 2880 采样/帧），
 * 并正确写入 BOS/EOS 与 CRC。
 * <p>
 * 约定：每个 Opus 包对应一页，帧长固定 60ms（与设备下行一致）。
 */
public class OggOpusWriter implements Closeable {

    private static final long SAMPLES_PER_PACKET = 2880L; // 60ms @ 48kHz（Opus granule 固定 48k）

    private static final int[] CRC_TABLE = new int[256];

    static {
        for (int i = 0; i < 256; i++) {
            int r = i << 24;
            for (int j = 0; j < 8; j++) {
                r = ((r & 0x80000000) != 0) ? (r << 1) ^ 0x04c11db7 : (r << 1);
            }
            CRC_TABLE[i] = r;
        }
    }

    private final OutputStream out;
    private final int serial;
    private int sequence;
    private long granule;

    private byte[] pendingPacket;
    private boolean hasPending;

    public OggOpusWriter(OutputStream out, int inputSampleRate, int channels) throws IOException {
        this.out = out;
        this.serial = (int) (System.nanoTime() & 0x7fffffff);
        writeHeaders(inputSampleRate, channels);
    }

    public synchronized void writePacket(byte[] packet) throws IOException {
        if (packet == null || packet.length == 0) {
            return;
        }
        if (!hasPending) {
            pendingPacket = packet;
            hasPending = true;
            return;
        }
        granule += SAMPLES_PER_PACKET;
        writePage(pendingPacket, granule, false);
        pendingPacket = packet;
    }

    @Override
    public synchronized void close() throws IOException {
        try {
            if (hasPending) {
                granule += SAMPLES_PER_PACKET;
                writePage(pendingPacket, granule, true);
                hasPending = false;
            } else {
                writePage(new byte[0], granule, true);
            }
            out.flush();
        } finally {
            out.close();
        }
    }

    private void writeHeaders(int inputSampleRate, int channels) throws IOException {
        // OpusHead
        byte[] head = new byte[19];
        byte[] magic = "OpusHead".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        System.arraycopy(magic, 0, head, 0, 8);
        head[8] = 1;                       // version
        head[9] = (byte) channels;         // channels
        // pre-skip = 0 (10-11)
        int rate = inputSampleRate > 0 ? inputSampleRate : 48000;
        head[12] = (byte) (rate & 0xff);
        head[13] = (byte) ((rate >> 8) & 0xff);
        head[14] = (byte) ((rate >> 16) & 0xff);
        head[15] = (byte) ((rate >> 24) & 0xff);
        // output gain = 0 (16-17), mapping family = 0 (18)
        writePage(head, 0, false, true);

        // OpusTags: "OpusTags" + vendorLen + vendor + commentCount(0)
        byte[] vendor = "xiaozhi".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] tags = new byte[8 + 4 + vendor.length + 4];
        System.arraycopy("OpusTags".getBytes(java.nio.charset.StandardCharsets.US_ASCII), 0, tags, 0, 8);
        tags[8] = (byte) (vendor.length & 0xff);
        tags[9] = (byte) ((vendor.length >> 8) & 0xff);
        tags[10] = (byte) ((vendor.length >> 16) & 0xff);
        tags[11] = (byte) ((vendor.length >> 24) & 0xff);
        System.arraycopy(vendor, 0, tags, 12, vendor.length);
        // comment count = 0（12+vendor.length 起 4 字节默认 0）
        writePage(tags, 0, false, false);
    }

    private void writePage(byte[] payload, long granulePos, boolean eos) throws IOException {
        writePage(payload, granulePos, eos, false);
    }

    private void writePage(byte[] payload, long granulePos, boolean eos, boolean bos) throws IOException {
        int segments = payload.length / 255 + 1;
        int headerSize = 27 + segments;
        int total = headerSize + payload.length;
        byte[] page = new byte[total];

        page[0] = 'O';
        page[1] = 'g';
        page[2] = 'g';
        page[3] = 'S';
        page[4] = 0; // version
        page[5] = (byte) ((bos ? 0x02 : 0) | (eos ? 0x04 : 0));

        for (int i = 0; i < 8; i++) {
            page[6 + i] = (byte) ((granulePos >> (8 * i)) & 0xff);
        }
        for (int i = 0; i < 4; i++) {
            page[14 + i] = (byte) ((serial >> (8 * i)) & 0xff);
        }
        for (int i = 0; i < 4; i++) {
            page[18 + i] = (byte) ((sequence >> (8 * i)) & 0xff);
        }
        // CRC 先置 0
        page[22] = page[23] = page[24] = page[25] = 0;
        page[26] = (byte) segments;

        int remaining = payload.length;
        for (int i = 0; i < segments; i++) {
            if (remaining >= 255) {
                page[27 + i] = (byte) 255;
                remaining -= 255;
            } else {
                page[27 + i] = (byte) remaining;
                remaining = 0;
            }
        }
        System.arraycopy(payload, 0, page, headerSize, payload.length);

        int crc = 0;
        for (byte b : page) {
            crc = (crc << 8) ^ CRC_TABLE[((crc >>> 24) & 0xff) ^ (b & 0xff)];
        }
        page[22] = (byte) (crc & 0xff);
        page[23] = (byte) ((crc >> 8) & 0xff);
        page[24] = (byte) ((crc >> 16) & 0xff);
        page[25] = (byte) ((crc >> 24) & 0xff);

        out.write(page);
        sequence++;
    }
}
