package com.xiaozhi.ai.mcp.server;

import java.util.List;
import java.util.Map;

/**
 * 内置全局工具目录（兜底）。
 * <p>
 * 真正的 {@link com.xiaozhi.ai.tool.ToolsGlobalRegistry.GlobalFunction} 实现位于
 * {@code xiaozhi-dialogue} 模块，而管理接口运行在 {@code xiaozhi-server} 进程，
 * 按架构约定 server 不编译依赖 dialogue，因此 server 侧注册表为空。
 * <p>
 * 这里提供一份静态目录，供管理台下拉展示：
 * <ul>
 *   <li>{@code name}：底层工具名（对话时按此过滤）</li>
 *   <li>{@code label}：面向用户的中文能力名</li>
 *   <li>{@code description}：能力说明</li>
 * </ul>
 * 新增全局工具时需同步维护本目录。
 */
public final class BuiltinGlobalToolCatalog {

    private BuiltinGlobalToolCatalog() {
    }

    private static final List<Map<String, String>> TOOLS = List.of(
            tool("play_music", "本地音乐播放", "播放本地音乐/儿歌，参数为歌曲名"),
            tool("get_playlist", "获取歌单", "获取当前可播放的歌曲列表"),
            tool("change_role", "切换角色", "切换到指定角色，参数为角色名"),
            tool("new_chat", "开启新对话", "开启一个新的对话"),
            tool("exit_session", "退出会话", "退出当前语音会话"),
            tool("end_conversation", "结束对话/待机/关机", "按孩子意图结束对话回待机，或关机深睡"),
            tool("play_huiben", "播放绘本", "播放绘本，参数为绘本编号"),
            tool("update_eink", "更新墨水屏", "更新墨水屏显示内容")
    );

    public static List<Map<String, String>> summaries() {
        return TOOLS;
    }

    private static Map<String, String> tool(String name, String label, String description) {
        return Map.of("name", name, "label", label, "description", description);
    }
}
