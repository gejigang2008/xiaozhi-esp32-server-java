-- 会话空闲自动结束秒数（0 表示关闭）；幂等

SET @s := (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE sys_role ADD COLUMN inactiveTimeoutSeconds INT NOT NULL DEFAULT 60 COMMENT ''会话空闲自动结束秒数，0 表示关闭'' AFTER vadSilenceMs',
  'DO 0')
 FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_role' AND COLUMN_NAME = 'inactiveTimeoutSeconds');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;
