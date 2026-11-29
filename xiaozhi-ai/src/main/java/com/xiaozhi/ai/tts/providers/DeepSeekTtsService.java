package com.xiaozhi.ai.tts.providers;

import com.xiaozhi.ai.tts.TtsService;
import com.xiaozhi.ai.tts.XiaozhiTtsOptions;
import com.xiaozhi.ai.utils.HttpUtil;
import com.xiaozhi.common.model.bo.ConfigBO;
import com.xiaozhi.utils.AudioUtils;
import com.xiaozhi.utils.JsonUtil;

import lombok.extern.slf4j.Slf4j;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * DeepSeek 在线语音合成（官方工具 API）。
 * <p>
 * 接口：POST {baseUrl}/v1/tools/tts
 * 请求：{"text": "...", "voice_id": "stella", "format": "pcm"}
 * 响应：24kHz / 16bit / 单声道 PCM（Content-Type: audio/pcm; rate=24000）
 * <p>
 * 注意：返回的是 24kHz，而设备链路固定 16kHz，必须重采样后再落盘，
 * 否则会被当成 16kHz 播放（语速变快、音调变高）。
 * <p>
 * 音色：stella（女声，默认）、tide（男声）。语速/音调官方不支持调节。
 */
@Slf4j
public class DeepSeekTtsService implements TtsService {

    private static final String PROVIDER_NAME = "deepseek";
    private static final String DEFAULT_BASE_URL = "https://api.deepseek.com";
    private static final String DEFAULT_VOICE = "stella";
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

    /** DeepSeek TTS 固定输出 24kHz */
    private static final int SOURCE_SAMPLE_RATE = 24000;
    /** 设备链路固定 16kHz */
    private static final int TARGET_SAMPLE_RATE = 16000;

    private final String apiKey;
    private final String endpoint;
    private final String outputPath;
    private final XiaozhiTtsOptions options;
    private final OkHttpClient client = HttpUtil.client;

    public DeepSeekTtsService(ConfigBO config, String voiceName, Double pitch, Double speed, String outputPath) {
        this.apiKey = config.getApiKey();
        this.endpoint = buildEndpoint(config.getApiUrl());
        this.outputPath = outputPath;
        this.options = XiaozhiTtsOptions.builder()
                .voiceName(isBlank(voiceName) ? DEFAULT_VOICE : voiceName.trim())
                .pitch(pitch)
                .speed(speed)
                .build();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static String buildEndpoint(String apiUrl) {
        String base = isBlank(apiUrl) ? DEFAULT_BASE_URL : apiUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base.endsWith("/v1") ? base + "/tools/tts" : base + "/v1/tools/tts";
    }

    @Override
    public String getProviderName() {
        return PROVIDER_NAME;
    }

    @Override
    public XiaozhiTtsOptions getOptions() {
        return options;
    }

    @Override
    public String audioFormat() {
        return "wav";
    }

    @Override
    public Path textToSpeech(String text) throws Exception {
        if (isBlank(text)) {
            throw new Exception("文本内容为空");
        }
        if (isBlank(apiKey)) {
            throw new Exception("DeepSeek TTS 缺少 apiKey 配置");
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("text", text);
        payload.put("voice_id", getVoiceName());
        payload.put("format", "pcm");

        Request request = new Request.Builder()
                .url(endpoint)
                .addHeader("Authorization", "Bearer " + apiKey)
                .post(RequestBody.create(JsonUtil.toJson(payload), JSON))
                .build();

        long start = System.currentTimeMillis();
        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                String err = response.body() != null ? response.body().string() : "";
                throw new Exception("DeepSeek TTS 请求失败: HTTP " + response.code() + " " + err);
            }
            if (response.body() == null) {
                throw new Exception("DeepSeek TTS 返回空响应体");
            }

            byte[] pcm24 = response.body().bytes();
            if (pcm24.length == 0) {
                throw new Exception("DeepSeek TTS 返回空音频");
            }

            byte[] pcm16 = AudioUtils.resamplePcm(pcm24, SOURCE_SAMPLE_RATE, TARGET_SAMPLE_RATE);
            Path outPath = Paths.get(outputPath, getAudioFileName());
            AudioUtils.saveAsWav(outPath, pcm16);

            long elapsed = System.currentTimeMillis() - start;
            float duration = pcm16.length / 2.0f / TARGET_SAMPLE_RATE;
            log.info("DeepSeek TTS 合成完成 - 耗时: {}ms, 音频时长: {}s, voice={}",
                    elapsed, String.format("%.2f", duration), getVoiceName());
            return outPath;
        }
    }
}
