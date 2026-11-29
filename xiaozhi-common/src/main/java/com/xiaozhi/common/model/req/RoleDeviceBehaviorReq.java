package com.xiaozhi.common.model.req;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 角色级设备行为配置（唤醒词 + 空闲提示/休眠）。
 * <p>
 * 独立于角色主表单，避免改动角色聚合根；保存时会自增 wake_word_version，
 * 设备下次 OTA 轮询/重启时据此判断是否更新本地 NVS。
 */
@Data
@Schema(description = "角色设备行为配置")
public class RoleDeviceBehaviorReq {

    @Schema(description = "唤醒词；wakeWordType=preset 时填预置词名，custom 时填自定义词")
    private String wakeWord;

    @Schema(description = "唤醒词类型：preset=WakeNet 预置词（默认）/ custom=MultiNet 自定义词")
    private String wakeWordType;

    @Schema(description = "空闲提示音开关")
    private Boolean idleHintEnabled;

    @Schema(description = "空闲多少秒后播提示音")
    private Integer idleHintSeconds;

    @Schema(description = "空闲提示文案")
    private String idleHintText;

    @Schema(description = "空闲自动休眠开关")
    private Boolean idleSleepEnabled;

    @Schema(description = "空闲多少秒后告别并休眠")
    private Integer idleSleepSeconds;

    @Schema(description = "休眠前告别文案")
    private String sleepGoodbyeText;
}
