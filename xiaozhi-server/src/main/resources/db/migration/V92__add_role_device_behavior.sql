-- 角色级设备行为配置：唤醒词 + 空闲提示/休眠（幂等：列已存在则跳过）

SET @s := (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE sys_role ADD COLUMN wakeWord VARCHAR(64) NULL DEFAULT ''你好小智'' COMMENT ''唤醒词；preset 时是 WakeNet 预置词，custom 时是 MultiNet 命令词''',
  'DO 0')
 FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_role' AND COLUMN_NAME = 'wakeWord');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s := (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE sys_role ADD COLUMN wakeWordType VARCHAR(16) NOT NULL DEFAULT ''preset'' COMMENT ''preset=WakeNet 预置词；custom=MultiNet 自定义词''',
  'DO 0')
 FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_role' AND COLUMN_NAME = 'wakeWordType');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s := (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE sys_role ADD COLUMN wakeWordVersion INT NOT NULL DEFAULT 1 COMMENT ''唤醒配置版本，设备据此判断是否需要刷新 NVS''',
  'DO 0')
 FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_role' AND COLUMN_NAME = 'wakeWordVersion');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s := (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE sys_role ADD COLUMN idleHintEnabled TINYINT(1) NOT NULL DEFAULT 1 COMMENT ''空闲提示音开关''',
  'DO 0')
 FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_role' AND COLUMN_NAME = 'idleHintEnabled');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s := (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE sys_role ADD COLUMN idleHintSeconds INT NOT NULL DEFAULT 180 COMMENT ''空闲多少秒后播提示音''',
  'DO 0')
 FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_role' AND COLUMN_NAME = 'idleHintSeconds');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s := (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE sys_role ADD COLUMN idleHintText VARCHAR(100) NULL DEFAULT ''主人你先忙，我休息一下'' COMMENT ''空闲提示文案（角色音色合成）''',
  'DO 0')
 FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_role' AND COLUMN_NAME = 'idleHintText');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s := (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE sys_role ADD COLUMN idleSleepEnabled TINYINT(1) NOT NULL DEFAULT 1 COMMENT ''空闲自动休眠开关''',
  'DO 0')
 FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_role' AND COLUMN_NAME = 'idleSleepEnabled');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s := (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE sys_role ADD COLUMN idleSleepSeconds INT NOT NULL DEFAULT 600 COMMENT ''空闲多少秒后告别并 deep sleep''',
  'DO 0')
 FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_role' AND COLUMN_NAME = 'idleSleepSeconds');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s := (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE sys_role ADD COLUMN sleepGoodbyeText VARCHAR(100) NULL DEFAULT ''主人再见哟'' COMMENT ''休眠前告别文案（角色音色合成）''',
  'DO 0')
 FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_role' AND COLUMN_NAME = 'sleepGoodbyeText');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

