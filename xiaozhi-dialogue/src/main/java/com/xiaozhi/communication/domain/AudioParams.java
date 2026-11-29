package com.xiaozhi.communication.domain;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.xiaozhi.utils.AudioUtils;

import lombok.Data;
import lombok.experimental.Accessors;

@Data
@Accessors(chain = true)
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public class AudioParams {
    private int channels;
    private String format;
    private int sampleRate;
    private int frameDuration;

    public static final AudioParams Opus = new AudioParams()
            .setChannels(1)
            .setFormat("opus")
            // 与设备固件一致：24kHz 下行，设备端原生解码/输出，不重采样
            .setSampleRate(AudioUtils.DOWNLINK_SAMPLE_RATE)
            .setFrameDuration(60);
}
