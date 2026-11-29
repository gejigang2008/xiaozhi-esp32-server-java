package com.xiaozhi.common.model.bo;

import lombok.Data;

@Data
public class RoleBO {

    private Integer roleId;
    private Integer userId;
    private String avatar;
    private String roleName;
    private String roleDesc;
    private String voiceName;
    private Double ttsPitch = 1.0;
    private Double ttsSpeed = 1.0;
    private String state;
    private Integer ttsId;
    private Integer modelId;
    private Integer sttId;
    private Double temperature = 0.7d;
    private Double topP = 0.9d;
    private Float vadEnergyTh;
    private Float vadSpeechTh;
    private Float vadSilenceTh;
    private Integer vadSilenceMs;
    private String isDefault;
    private String memoryType;

    // --- 设备行为：唤醒词 / 空闲提示与休眠 ---
    private String wakeWord;
    private String wakeWordType;
    private Integer wakeWordVersion;
    private Boolean idleHintEnabled;
    private Integer idleHintSeconds;
    private String idleHintText;
    private Boolean idleSleepEnabled;
    private Integer idleSleepSeconds;
    private String sleepGoodbyeText;
}
