package com.xiaozhi.globalprompt.dal.mysql.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 全局系统提示词（单行）。
 */
@Data
@TableName("sys_global_prompt")
public class GlobalPromptDO {

    @TableId(value = "promptId", type = IdType.INPUT)
    private Integer promptId;

    private String content;

    private LocalDateTime updateTime;
}
