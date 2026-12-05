-- 修正列名：sys_role 现有列均为驼峰命名（roleId / voiceName / vadSilenceMs ...），
-- V11 误用了下划线命名，这里统一改回驼峰，避免 MyBatis-Plus 拼出 "Unknown column 'wakeWord'"。
ALTER TABLE sys_role
    CHANGE COLUMN wake_word wakeWord VARCHAR(64) NULL DEFAULT '你好小智' COMMENT '唤醒词；preset 时是 WakeNet 预置词名，custom 时是 MultiNet 命令词',
    CHANGE COLUMN wake_word_type wakeWordType VARCHAR(16) NOT NULL DEFAULT 'preset' COMMENT 'preset=WakeNet 预置词（默认）/ custom=MultiNet 自定义词',
    CHANGE COLUMN wake_word_version wakeWordVersion INT NOT NULL DEFAULT 1 COMMENT '唤醒配置版本，设备据此判断是否需要更新 NVS',
    CHANGE COLUMN idle_hint_enabled idleHintEnabled TINYINT(1) NOT NULL DEFAULT 1 COMMENT '空闲提示音开关',
    CHANGE COLUMN idle_hint_seconds idleHintSeconds INT NOT NULL DEFAULT 180 COMMENT '空闲多少秒后播提示音',
    CHANGE COLUMN idle_hint_text idleHintText VARCHAR(100) NULL DEFAULT '主人你先忙，我休息一下' COMMENT '空闲提示文案（角色音色合成）',
    CHANGE COLUMN idle_sleep_enabled idleSleepEnabled TINYINT(1) NOT NULL DEFAULT 1 COMMENT '空闲自动休眠开关',
    CHANGE COLUMN idle_sleep_seconds idleSleepSeconds INT NOT NULL DEFAULT 600 COMMENT '空闲多少秒后告别并 deep sleep',
    CHANGE COLUMN sleep_goodbye_text sleepGoodbyeText VARCHAR(100) NULL DEFAULT '主人再见哟' COMMENT '休眠前告别文案（角色音色合成）';
