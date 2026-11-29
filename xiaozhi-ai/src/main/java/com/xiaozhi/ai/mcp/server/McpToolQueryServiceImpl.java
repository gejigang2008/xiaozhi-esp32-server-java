package com.xiaozhi.ai.mcp.server;

import com.xiaozhi.ai.tool.ToolsGlobalRegistry;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

import lombok.extern.slf4j.Slf4j;

/**
 * MCP 工具查询服务实现。
 * <p>
 * 优先取运行时注册表（dialogue 进程），为空时回退到内置目录（server 进程），
 * 保证管理台在 server 进程也能看到可配置的工具列表。
 */
@Slf4j
@Service
public class McpToolQueryServiceImpl implements McpToolQueryService {

    @Resource
    private ToolsGlobalRegistry toolsGlobalRegistry;

    @Override
    public List<Map<String, String>> getSystemGlobalToolSummaries() {
        List<Map<String, String>> registered = toolsGlobalRegistry.getGlobalToolSummaries();
        if (registered != null && !registered.isEmpty()) {
            return registered;
        }
        return BuiltinGlobalToolCatalog.summaries();
    }
}
