-- 记录功能：对话记录表补充 LLM 请求/用量/金额字段（幂等）

SET @s := (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE sys_message ADD COLUMN modelName VARCHAR(64) NULL COMMENT ''模型名称''',
  'DO 0')
 FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_message' AND COLUMN_NAME = 'modelName');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s := (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE sys_message ADD COLUMN promptTokens INT NULL COMMENT ''输入token''',
  'DO 0')
 FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_message' AND COLUMN_NAME = 'promptTokens');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s := (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE sys_message ADD COLUMN completionTokens INT NULL COMMENT ''输出token''',
  'DO 0')
 FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_message' AND COLUMN_NAME = 'completionTokens');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s := (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE sys_message ADD COLUMN cost DECIMAL(10,6) NULL COMMENT ''金额（按配置单价计算）''',
  'DO 0')
 FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_message' AND COLUMN_NAME = 'cost');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s := (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE sys_message ADD COLUMN latencyMs INT NULL COMMENT ''首字耗时（毫秒）''',
  'DO 0')
 FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_message' AND COLUMN_NAME = 'latencyMs');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s := (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE sys_message ADD COLUMN requestJson MEDIUMTEXT NULL COMMENT ''本轮请求快照（JSON）''',
  'DO 0')
 FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_message' AND COLUMN_NAME = 'requestJson');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

