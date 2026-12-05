package com.xiaozhi.common.model.req;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(description = "全局系统提示词")
public class GlobalPromptReq {

    @Schema(description = "提示词内容")
    private String content;
}
