package com.xiaozhi.role.model;

import lombok.Data;

import java.time.LocalDateTime;

/** 角色分页结果集，字段名与 RoleMapper.xml 的列别名逐字一致。 */
@Data
public class RoleProjection {

    private Integer roleId;
    private String avatar;
    private String roleName;
    private String roleDesc;
    private String voiceName;
    private Double ttsPitch;
    private Double ttsSpeed;
    private String state;
    private Integer ttsId;
    private Integer modelId;
    private String modelName;
    private Integer sttId;
    private String sttHotwords;
    private Double temperature;
    private Double topP;
    private Float vadEnergyTh;
    private Float vadSpeechTh;
    private Float vadSilenceTh;
    private Integer vadSilenceMs;
    private Integer inactiveTimeoutSeconds;
    private String modelProvider;
    private String ttsProvider;
    private String isDefault;
    private String memoryType;

    // 设备行为：唤醒词 / 空闲提示与休眠
    private String wakeWord;
    private String wakeWordType;
    private Integer wakeWordVersion;
    private Boolean idleHintEnabled;
    private Integer idleHintSeconds;
    private String idleHintText;
    private Boolean idleSleepEnabled;
    private Integer idleSleepSeconds;
    private String sleepGoodbyeText;
    private Integer totalDevice;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
