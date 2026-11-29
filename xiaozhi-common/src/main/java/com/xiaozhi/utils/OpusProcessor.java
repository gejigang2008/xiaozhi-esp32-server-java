package com.xiaozhi.utils;

import io.github.jaredmdobson.concentus.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import lombok.extern.slf4j.Slf4j;
/**
 * Opus音频处理器
 * 编码、解码，通常是两个过程，只是可能会共享基本设置，例如采样率，频道数，帧大小。
 * 后续如果需要优化，可以考虑拆分成三个工具类。
 * 没必要放在Spring Context管理，没有必要作为 @Component 。作为一个过程工具，用完即扔。
 * 一般工具类（或工具类实例对象），没有必要作为长生命周期的对象。
 * <p>
 * 支持多套编码参数：语音默认 16kHz/48kbps/VOICE（与设备上行一致）；
 * 音乐可用 24kHz/96kbps/MUSIC（设备输出本身就是 24kHz，可原生解码，不经过重采样）。
 */
@Slf4j
public class OpusProcessor {
    private static final int CHANNELS = AudioUtils.CHANNELS;
    public static final int OPUS_FRAME_DURATION_MS = AudioUtils.OPUS_FRAME_DURATION_MS;
    private static final int MAX_SIZE = 1275;

    /** 编码器参数（可按实例定制） */
    private final int encSampleRate;
    private final int encFrameSize;
    private final int encBitrate;
    private final OpusSignal encSignal;

    // 解码器固定按 16kHz（设备上行语音），与编码参数解耦
    private final int decSampleRate = AudioUtils.SAMPLE_RATE;

    private OpusDecoder decoders;
    private final OpusEncoder encoders;

    // 残留数据状态缓存
    private final LeftoverState leftoverStates;

    /**
     * 默认：语音编码参数（16kHz / 48kbps / VOICE），与设备上行语音一致。
     */
    public OpusProcessor() {
        this(AudioUtils.SAMPLE_RATE, AudioUtils.BITRATE, OpusSignal.OPUS_SIGNAL_VOICE);
    }

    /**
     * 自定义编码参数。
     *
     * @param encSampleRate 编码采样率，需与送入的 PCM 一致（16000/24000/48000）
     * @param encBitrate    目标码率
     * @param encSignal     Opus 编码信号类型（语音用 VOICE，音乐用 MUSIC）
     */
    public OpusProcessor(int encSampleRate, int encBitrate, OpusSignal encSignal) {
        this.encSampleRate = encSampleRate;
        this.encBitrate = encBitrate;
        this.encSignal = encSignal;
        this.encFrameSize = Math.max(1, encSampleRate * OPUS_FRAME_DURATION_MS / 1000);
        this.leftoverStates = new LeftoverState(encFrameSize);
        this.encoders = initEncoder();
        this.decoders = initDecoder();
    }

    /**
     * 音乐编码器：24kHz / 96kbps / MUSIC，供儿歌等音乐播放使用。
     */
    public static OpusProcessor forMusic(int sampleRate, int bitrate) {
        return new OpusProcessor(sampleRate, bitrate, OpusSignal.OPUS_SIGNAL_MUSIC);
    }

    /**
     * 残留数据状态类
     */
    public static class LeftoverState {
        public short[] leftoverBuffer;
        public int leftoverCount;
        public boolean isFirst = true;

        public LeftoverState(int frameSize) {
            leftoverBuffer = new short[frameSize]; // 预分配一个帧大小的缓冲区
            leftoverCount = 0;
        }

        public void clear() {
            leftoverCount = 0;
            Arrays.fill(leftoverBuffer, (short) 0);
        }
    }

    /**
     * 刷新残留数据，生成最后一帧
     */
    public List<byte[]> flushLeftover() {
        LeftoverState state = leftoverStates;
        List<byte[]> frames = new ArrayList<>();

        if (state.leftoverCount <= 0) {
            return frames;
        }

        OpusEncoder encoder = encoders;
        short[] shortBuf = new short[encFrameSize];
        byte[] opusBuf = new byte[MAX_SIZE];

        System.arraycopy(state.leftoverBuffer, 0, shortBuf, 0, state.leftoverCount);
        Arrays.fill(shortBuf, state.leftoverCount, encFrameSize, (short) 0);

        try {
            int opusLen = encoder.encode(shortBuf, 0, encFrameSize, opusBuf, 0, opusBuf.length);
            if (opusLen > 0) {
                frames.add(Arrays.copyOf(opusBuf, opusLen));
            }
        } catch (OpusException e) {
            log.warn("残留数据编码失败: {}", e.getMessage());
        }

        state.clear();
        return frames;
    }

    /**
     * Opus转PCM字节数组
     */
    public byte[] opusToPcm(byte[] data) throws OpusException {
        if (data == null || data.length == 0) {
            return new byte[0];
        }

        try {
            OpusDecoder decoder = decoders;
            short[] buf = new short[decFrameSizeForBuffer()];
            int samples = decoder.decode(data, 0, data.length, buf, 0, buf.length, false);

            byte[] pcm = new byte[samples * 2];
            for (int i = 0; i < samples; i++) {
                pcm[i * 2] = (byte) (buf[i] & 0xFF);
                pcm[i * 2 + 1] = (byte) ((buf[i] >> 8) & 0xFF);
            }

            return pcm;
        } catch (OpusException e) {
            log.warn("解码失败: {}", e.getMessage());
            decoders = initDecoder();
            throw e;
        }
    }

    private int decFrameSizeForBuffer() {
        return Math.max(decSampleRate * OPUS_FRAME_DURATION_MS / 1000, AudioUtils.FRAME_SIZE) * 12;
    }

    /**
     * PCM转Opus
     */
    public List<byte[]> pcmToOpus(byte[] pcm, boolean isStream) {
        if (pcm == null || pcm.length == 0) {
            return new ArrayList<>();
        }

        int pcmLen = pcm.length;
        if (pcmLen % 2 != 0) {
            pcmLen--;
        }

        int frameSize = encFrameSize;
        OpusEncoder encoder = encoders;
        List<byte[]> frames = new ArrayList<>();
        LeftoverState state = leftoverStates;

        ByteBuffer pcmBuf = ByteBuffer.wrap(pcm, 0, pcmLen).order(ByteOrder.LITTLE_ENDIAN);
        ShortBuffer inputShorts = pcmBuf.asShortBuffer();
        int totalInputSamples = inputShorts.remaining();

        short[] combined;
        short[] shortBuf = new short[frameSize];
        byte[] opusBuf = new byte[MAX_SIZE];

        if (isStream) {
            if (state.leftoverCount > 0 || !state.isFirst) {
                combined = new short[state.leftoverCount + totalInputSamples];
                System.arraycopy(state.leftoverBuffer, 0, combined, 0, state.leftoverCount);
                inputShorts.get(combined, state.leftoverCount, totalInputSamples);
            } else {
                combined = new short[totalInputSamples];
                inputShorts.get(combined);
                state.isFirst = false;
            }
        } else {
            combined = new short[totalInputSamples];
            inputShorts.get(combined);
        }

        int availableSamples = combined.length;
        int frameCount = availableSamples / frameSize;
        int remainingSamples = availableSamples % frameSize;

        if (frameCount > 0 && state.isFirst) {
            System.arraycopy(combined, 0, shortBuf, 0, frameSize);

            // 淡入，避免起始爆音：前 20ms
            int fadeInSamples = Math.min(encSampleRate * 20 / 1000, frameSize);
            for (int i = 0; i < fadeInSamples; i++) {
                float gain = (float) i / fadeInSamples;
                shortBuf[i] = (short) (shortBuf[i] * gain);
            }

            try {
                int opusLen = encoder.encode(shortBuf, 0, frameSize, opusBuf, 0, opusBuf.length);
                if (opusLen > 0) {
                    frames.add(Arrays.copyOf(opusBuf, opusLen));
                }
            } catch (Exception | AssertionError e) {
                log.warn("淡入帧编码失败: {}", e.getMessage());
            }

            for (int i = 1; i < frameCount; i++) {
                int start = i * frameSize;
                System.arraycopy(combined, start, shortBuf, 0, frameSize);
                try {
                    int opusLen = encoder.encode(shortBuf, 0, frameSize, opusBuf, 0, opusBuf.length);
                    if (opusLen > 0) {
                        frames.add(Arrays.copyOf(opusBuf, opusLen));
                    }
                } catch (Exception | AssertionError e) {
                    log.warn("帧 #{} 编码失败: {}", i, e.getMessage());
                }
            }
        } else {
            for (int i = 0; i < frameCount; i++) {
                int start = i * frameSize;
                System.arraycopy(combined, start, shortBuf, 0, frameSize);
                try {
                    int opusLen = encoder.encode(shortBuf, 0, frameSize, opusBuf, 0, opusBuf.length);
                    if (opusLen > 0) {
                        frames.add(Arrays.copyOf(opusBuf, opusLen));
                    }
                } catch (Exception | AssertionError e) {
                    log.warn("帧 #{} 编码失败: {}", i, e.getMessage());
                }
            }
        }

        if (isStream) {
            state.leftoverCount = remainingSamples;
            if (remainingSamples > 0) {
                if (state.leftoverBuffer.length < remainingSamples) {
                    state.leftoverBuffer = new short[frameSize];
                }
                System.arraycopy(combined, frameCount * frameSize, state.leftoverBuffer, 0, remainingSamples);
            } else {
                Arrays.fill(state.leftoverBuffer, (short) 0);
            }
        }
        return frames;
    }

    /**
     * 获取解码器（16kHz，设备上行语音）
     */
    public OpusDecoder initDecoder() {
        try {
            OpusDecoder decoder = new OpusDecoder(decSampleRate, CHANNELS);
            decoder.setGain(0);
            return decoder;
        } catch (OpusException e) {
            log.error("创建解码器失败", e);
            throw new RuntimeException("创建解码器失败", e);
        }
    }

    /**
     * 获取编码器（采样率/码率/信号类型可按实例配置）
     */
    private OpusEncoder initEncoder() {
        try {
            OpusEncoder encoder = new OpusEncoder(encSampleRate, CHANNELS, OpusApplication.OPUS_APPLICATION_AUDIO);
            encoder.setBitrate(encBitrate);
            encoder.setSignalType(encSignal);
            encoder.setComplexity(10);
            encoder.setUseVBR(true);
            encoder.setPacketLossPercent(0);
            encoder.setForceChannels(CHANNELS);
            encoder.setUseDTX(false);
            return encoder;
        } catch (OpusException e) {
            log.error("创建编码器失败: 采样率={}, 码率={}, 通道={}", encSampleRate, encBitrate, CHANNELS, e);
            throw new RuntimeException("创建编码器失败", e);
        }
    }

}
