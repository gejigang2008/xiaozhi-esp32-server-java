-- 角色级设备行为配置：唤醒词 + 空闲提示/休眠
-- 默认保持现有行为：WakeNet「你好小智」；只有 wake_word_type='custom' 时才走 MultiNet 自定义词
ALTER TABLE sys_role
    ADD COLUMN wake_word VARCHAR(64) NULL DEFAULT '你好小智' COMMENT '唤醒词；preset 时是 WakeNet 预置词名，custom 时是 MultiNet 命令词',
    ADD COLUMN wake_word_type VARCHAR(16) NOT NULL DEFAULT 'preset' COMMENT 'preset=WakeNet 预置词（默认）/ custom=MultiNet 自定义词',
    ADD COLUMN wake_word_version INT NOT NULL DEFAULT 1 COMMENT '唤醒配置版本，设备据此判断是否需要更新 NVS',
    ADD COLUMN idle_hint_enabled TINYINT(1) NOT NULL DEFAULT 1 COMMENT '空闲提示音开关',
    ADD COLUMN idle_hint_seconds INT NOT NULL DEFAULT 180 COMMENT '空闲多少秒后播提示音',
    ADD COLUMN idle_hint_text VARCHAR(100) NULL DEFAULT '主人你先忙，我休息一下' COMMENT '空闲提示文案（角色音色合成）',
    ADD COLUMN idle_sleep_enabled TINYINT(1) NOT NULL DEFAULT 1 COMMENT '空闲自动休眠开关',
    ADD COLUMN idle_sleep_seconds INT NOT NULL DEFAULT 600 COMMENT '空闲多少秒后告别并 deep sleep',
    ADD COLUMN sleep_goodbye_text VARCHAR(100) NULL DEFAULT '主人再见哟' COMMENT '休眠前告别文案（角色音色合成）';
