-- 补 MCP 工具相关权限：后端接口已使用这些 key，但初始权限数据缺失，
-- 导致角色编辑页加载 MCP 工具列表时 403（前端提示「MCP加载失败」）。
INSERT IGNORE INTO sys_permission (parentId, name, permissionKey, permissionType, sort, visible, status)
VALUES
    (5, 'MCP工具列表接口', 'system:role:mcp-tools:api:list', 'api', 70, '0', '1'),
    (5, '系统全局工具接口', 'system:role:mcp-tools:api:system-global', 'api', 71, '0', '1'),
    (5, 'MCP工具更新接口', 'system:role:mcp-tools:api:update', 'api', 72, '0', '1'),
    (7, 'MCP服务更新接口', 'system:config:mcpServer:api:update', 'api', 73, '0', '1');

-- 授权给已拥有「角色列表」权限的角色（管理员等）
INSERT IGNORE INTO sys_auth_role_permission (authRoleId, permissionId)
SELECT arp.authRoleId, p.permissionId
FROM sys_auth_role_permission arp
JOIN sys_permission base ON base.permissionId = arp.permissionId
    AND base.permissionKey = 'system:role:api:list'
JOIN sys_permission p ON p.permissionKey IN (
    'system:role:mcp-tools:api:list',
    'system:role:mcp-tools:api:system-global',
    'system:role:mcp-tools:api:update'
);

-- 授权给已拥有「配置列表」权限的角色
INSERT IGNORE INTO sys_auth_role_permission (authRoleId, permissionId)
SELECT arp.authRoleId, p.permissionId
FROM sys_auth_role_permission arp
JOIN sys_permission base ON base.permissionId = arp.permissionId
    AND base.permissionKey = 'system:config:api:list'
JOIN sys_permission p ON p.permissionKey = 'system:config:mcpServer:api:update';

-- 管理员角色兜底授权
INSERT IGNORE INTO sys_auth_role_permission (authRoleId, permissionId)
SELECT 1, permissionId FROM sys_permission
WHERE permissionKey IN (
    'system:role:mcp-tools:api:list',
    'system:role:mcp-tools:api:system-global',
    'system:role:mcp-tools:api:update',
    'system:config:mcpServer:api:update'
);
