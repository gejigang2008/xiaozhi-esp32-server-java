package com.xiaozhi.ai.stt.providers;

import com.xiaozhi.ai.stt.SttResult;
import com.xiaozhi.ai.stt.SttService;
import com.xiaozhi.ai.utils.HttpUtil;
import com.xiaozhi.common.model.bo.ConfigBO;
import com.xiaozhi.utils.AudioUtils;
import com.xiaozhi.utils.JsonUtil;

import lombok.extern.slf4j.Slf4j;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import reactor.core.publisher.Flux;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * DeepSeek 在线语音识别（官方工具 API）。
 * <p>
 * 接口：POST {baseUrl}/v1/tools/asr（multipart/form-data，字段名 file）
 * 支持：16bit PCM WAV 或 Ogg Opus，单声道；≤8MiB、≤120 秒；非流式，一次返回完整文本。
 * 响应：{"request_id": "...", "text": "...", "duration_ms": 2280}
 * <p>
 * 与项目的流式接口适配方式：先把整段语音缓冲下来（VAD 判定一句话结束后 Flux 完成），
 * 再一次性上传识别。因此识别结果在“说完一句话”之后才返回，符合当前对话时序。
 */
@Slf4j
public class DeepSeekSttService implements SttService {

    private static final com.fasterxml.jackson.databind.ObjectMapper OBJECT_MAPPER = new com.fasterxml.jackson.databind.ObjectMapper();

    private static final String PROVIDER_NAME = "deepseek";
    private static final String DEFAULT_BASE_URL = "https://api.deepseek.com";
    private static final MediaType WAV_MEDIA_TYPE = MediaType.parse("audio/wav");

    /** 官方限制：单次 8MiB */
    private static final int MAX_WAV_BYTES = 8 * 1024 * 1024;
    /** 官方限制：单次最长 120 秒 */
    private static final int MAX_AUDIO_SECONDS = 120;

    private final String apiKey;
    private final String endpoint;
    private final OkHttpClient client = HttpUtil.client;

    public DeepSeekSttService(ConfigBO config) {
        this.apiKey = config.getApiKey();
        this.endpoint = buildEndpoint(config.getApiUrl());
    }

    private static String buildEndpoint(String apiUrl) {
        String base = (apiUrl == null || apiUrl.isBlank()) ? DEFAULT_BASE_URL : apiUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base.endsWith("/v1") ? base + "/tools/asr" : base + "/v1/tools/asr";
    }

    @Override
    public String getProviderName() {
        return PROVIDER_NAME;
    }

    @Override
    public SttResult stream(Flux<byte[]> audioSink) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        CountDownLatch finished = new CountDownLatch(1);
        AtomicReference<Throwable> errorRef = new AtomicReference<>();

        audioSink.subscribe(
                chunk -> {
                    if (chunk == null || chunk.length == 0) {
                        return;
                    }
                    synchronized (buffer) {
                        int remain = MAX_WAV_BYTES - buffer.size();
                        if (remain > 0) {
                            buffer.write(chunk, 0, Math.min(chunk.length, remain));
                        }
                    }
                },
                error -> {
                    errorRef.set(error);
                    finished.countDown();
                },
                finished::countDown);

        try {
            if (!finished.await(MAX_AUDIO_SECONDS + 30L, TimeUnit.SECONDS)) {
                log.warn("DeepSeek ASR 等待音频流结束超时，按已收到的音频识别");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return SttResult.textOnly("");
        }

        if (errorRef.get() != null) {
            log.warn("DeepSeek ASR 音频流异常: {}", errorRef.get().getMessage());
        }

        byte[] pcm;
        synchronized (buffer) {
            pcm = buffer.toByteArray();
        }
        if (pcm.length == 0) {
            return SttResult.textOnly("");
        }

        // 限制在 120 秒以内（16kHz / 16bit / 单声道）
        int maxPcmBytes = MAX_AUDIO_SECONDS * AudioUtils.SAMPLE_RATE * 2;
        if (pcm.length > maxPcmBytes) {
            pcm = Arrays.copyOf(pcm, maxPcmBytes);
        }

        try {
            String text = transcribe(toWav(pcm));
            return SttResult.textOnly(text);
        } catch (Exception e) {
            log.error("DeepSeek ASR 识别失败: {}", e.getMessage(), e);
            return SttResult.textOnly("");
        }
    }

    private String transcribe(byte[] wav) throws Exception {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("DeepSeek ASR 缺少 apiKey 配置");
        }

        MultipartBody body = new MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", "speech.wav", RequestBody.create(wav, WAV_MEDIA_TYPE))
                .build();

        Request request = new Request.Builder()
                .url(endpoint)
                .header("Authorization", "Bearer " + apiKey)
                .post(body)
                .build();

        long start = System.currentTimeMillis();
        try (Response response = client.newCall(request).execute()) {
            String json = response.body() != null ? response.body().string() : "";
            if (!response.isSuccessful()) {
                throw new Exception("DeepSeek ASR 请求失败: HTTP " + response.code() + " " + json);
            }
            String text = OBJECT_MAPPER.readTree(json).path("text").asText("");
            log.info("DeepSeek ASR 识别完成 - 耗时: {}ms, 文本: {}",
                    System.currentTimeMillis() - start, text);
            return text.trim();
        }
    }

    /**
     * 给 16kHz/16bit/单声道 PCM 套一个标准 WAV 头（44 字节）。
     */
    private static byte[] toWav(byte[] pcm) {
        int sampleRate = AudioUtils.SAMPLE_RATE;
        int channels = 1;
        int bitsPerSample = 16;
        int dataLen = pcm.length;

        ByteBuffer buf = ByteBuffer.allocate(44 + dataLen).order(ByteOrder.LITTLE_ENDIAN);
        buf.put("RIFF".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(36 + dataLen);
        buf.put("WAVE".getBytes(StandardCharsets.US_ASCII));
        buf.put("fmt ".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(16);
        buf.putShort((short) 1);
        buf.putShort((short) channels);
        buf.putInt(sampleRate);
        buf.putInt(sampleRate * channels * bitsPerSample / 8);
        buf.putShort((short) (channels * bitsPerSample / 8));
        buf.putShort((short) bitsPerSample);
        buf.put("data".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(dataLen);
        buf.put(pcm);
        return buf.array();
    }
}
