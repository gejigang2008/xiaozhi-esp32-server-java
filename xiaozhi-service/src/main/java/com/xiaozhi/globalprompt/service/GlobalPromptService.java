package com.xiaozhi.globalprompt.service;

/**
 * 全局系统提示词服务。
 * <p>
 * 该提示词在每轮对话中随请求发送（位于角色描述之前），用于儿童安全与不可泄露约束；
 * 后台可编辑，修改后下次请求即生效。
 */
public interface GlobalPromptService {

    /** 获取当前全局提示词（可能为空串） */
    String getContent();

    /** 保存全局提示词 */
    void save(String content);
}
