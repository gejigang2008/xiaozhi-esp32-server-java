package com.xiaozhi.message;

import com.xiaozhi.message.service.MessageService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 对话记录保留策略：默认保留 180 天，每天凌晨清理一次。
 */
@Slf4j
@Component
public class MessageRetentionTask {

    @Resource
    private MessageService messageService;

    @Value("${message.retention.days:180}")
    private int retentionDays;

    @Scheduled(cron = "0 30 3 * * ?")
    public void cleanup() {
        try {
            int rows = messageService.deleteOlderThan(retentionDays);
            log.info("对话记录保留策略：清理 {} 条超过 {} 天的记录", rows, retentionDays);
        } catch (Exception e) {
            log.error("对话记录清理失败", e);
        }
    }
}
