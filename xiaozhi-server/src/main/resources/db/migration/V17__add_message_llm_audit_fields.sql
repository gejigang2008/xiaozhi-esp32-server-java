-- 记录功能：在现有对话记录表上补充 LLM 请求/用量/金额字段（不新建表）
ALTER TABLE sys_message
    ADD COLUMN modelName VARCHAR(64) NULL COMMENT '模型名称',
    ADD COLUMN promptTokens INT NULL COMMENT '输入token',
    ADD COLUMN completionTokens INT NULL COMMENT '输出token',
    ADD COLUMN cost DECIMAL(10,6) NULL COMMENT '金额（按配置单价计算）',
    ADD COLUMN latencyMs INT NULL COMMENT '首字耗时(ms)',
    ADD COLUMN requestJson LONGTEXT NULL COMMENT '完整请求messages(JSON)';
