-- 配置管理 → 角色设备行为（唤醒词 / 空闲提示与休眠）
INSERT IGNORE INTO sys_permission (parentId, name, permissionKey, permissionType, path, component, icon, sort, visible, status)
VALUES (7, '角色设备行为', 'system:config:role-behavior', 'menu',
        '/config/role-behavior', 'page/config/RoleBehavior', 'idcard', 6, '1', '1');

INSERT IGNORE INTO sys_auth_role_permission (authRoleId, permissionId)
SELECT 1, permissionId FROM sys_permission WHERE permissionKey = 'system:config:role-behavior';

INSERT IGNORE INTO sys_auth_role_permission (authRoleId, permissionId)
SELECT arp.authRoleId, p.permissionId
FROM sys_auth_role_permission arp
JOIN sys_permission base ON base.permissionId = arp.permissionId
    AND base.permissionKey = 'system:config:global-prompt'
JOIN sys_permission p ON p.permissionKey = 'system:config:role-behavior';
