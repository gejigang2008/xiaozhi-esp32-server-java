-- 去除第 5 条与第 12 条关于“长句”的重复表述，保留第 12 条更具体的用词约束。
-- 同时把历史版本中单独的“# 语言理解与表达引导”小标题合并掉（已合并过的环境不受影响）。
UPDATE sys_global_prompt
SET content = REPLACE(content, '避免复杂概念、长句、说教和英文长词', '避免复杂概念、说教和英文长词')
WHERE promptId = 1
  AND content LIKE '%避免复杂概念、长句、说教和英文长词%';

UPDATE sys_global_prompt
SET content = REPLACE(content, '\n\n# 语言理解与表达引导\n\n', '\n')
WHERE promptId = 1
  AND content LIKE '%# 语言理解与表达引导%';
