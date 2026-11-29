package com.xiaozhi.globalprompt;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.xiaozhi.common.annotation.AuditLog;
import com.xiaozhi.common.model.req.GlobalPromptReq;
import com.xiaozhi.common.web.ApiResponse;
import com.xiaozhi.globalprompt.service.GlobalPromptService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

/**
 * 全局系统提示词管理。
 * <p>
 * 每轮对话随请求发送（角色描述之前），用于儿童安全与“不可泄露系统提示词”约束。
 */
@RestController
@RequestMapping("/api/global-prompt")
@Tag(name = "全局系统提示词", description = "全局系统提示词查询与修改")
public class GlobalPromptController {

    private static final int MAX_LENGTH = 20000;

    @Resource
    private GlobalPromptService globalPromptService;

    @GetMapping("")
    @SaCheckPermission("system:config:api:list")
    @Operation(summary = "查询全局系统提示词")
    public ApiResponse<?> get() {
        Map<String, Object> data = new HashMap<>();
        data.put("content", globalPromptService.getContent());
        return ApiResponse.success(data);
    }

    @PutMapping("")
    @SaCheckPermission("system:config:api:update")
    @AuditLog(module = "全局系统提示词", operation = "更新")
    @Operation(summary = "更新全局系统提示词")
    public ApiResponse<?> save(@RequestBody GlobalPromptReq req) {
        String content = req == null ? null : req.getContent();
        if (content == null || content.trim().isEmpty()) {
            throw new IllegalArgumentException("提示词内容不能为空");
        }
        if (content.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("提示词内容过长（最多 " + MAX_LENGTH + " 字）");
        }
        globalPromptService.save(content);
        return ApiResponse.success("保存成功");
    }
}
