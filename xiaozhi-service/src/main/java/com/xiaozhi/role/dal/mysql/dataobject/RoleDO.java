package com.xiaozhi.role.dal.mysql.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.xiaozhi.common.model.dataobject.BaseDO;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_role")
public class RoleDO extends BaseDO {

    @TableId(value = "roleId", type = IdType.AUTO)
    private Integer roleId;

    private Integer userId;
    private String avatar;
    private String roleName;
    private String roleDesc;
    private String voiceName;
    private Double ttsPitch;
    private Double ttsSpeed;
    private String state;
    private Integer ttsId;
    private Integer modelId;
    private Integer sttId;
    private Double temperature;
    private Double topP;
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
