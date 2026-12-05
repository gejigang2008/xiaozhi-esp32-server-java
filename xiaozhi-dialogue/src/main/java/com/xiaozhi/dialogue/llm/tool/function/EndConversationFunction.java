package com.xiaozhi.dialogue.llm.tool.function;

import com.xiaozhi.ai.llm.tool.ToolCallStringResultConverter;
import com.xiaozhi.ai.tool.ToolsGlobalRegistry;
import com.xiaozhi.ai.tool.session.ToolSession;
import com.xiaozhi.common.model.bo.RoleBO;
import com.xiaozhi.communication.common.ChatSession;
import com.xiaozhi.communication.message.MessageSender;
import com.xiaozhi.dialogue.runtime.Persona;
import com.xiaozhi.role.service.RoleService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.function.FunctionToolCallback;
import org.springframework.ai.tool.metadata.ToolMetadata;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalTime;
import java.util.Map;

/**
 * 结束对话意图工具。
 * <p>
 * 让大模型按语义判断孩子想“结束对话回待机”还是“关机深睡”，避免关键词硬匹配：
 * <ul>
 *   <li>standby：休息/待机/离开/不聊了/再见/拜拜/bye bye → 播提示语后回待机；</li>
 *   <li>shutdown：明确说“关机/关掉”任何时间都关机；说“晚安/goodnight/睡觉/我睡了”
 *       仅夜间（21:00-07:00）关机，其它时间降级为待机。</li>
 * </ul>
 * 工具先给设备下发 {@code {"type":"idle","action":"standby|shutdown"}} 控制消息，
 * 再返回要播放的文本（returnDirect），设备播完 TTS 后完成状态切换。
 */
@Slf4j
@Component
public class EndConversationFunction implements ToolsGlobalRegistry.GlobalFunction {

    private static final String TOOL_NAME = "end_conversation";

    private static final LocalTime NIGHT_START = LocalTime.of(21, 0);
    private static final LocalTime NIGHT_END = LocalTime.of(7, 0);

    @Resource
    private RoleService roleService;

    @Resource
    private MessageSender messageSender;

    @Resource
    private com.xiaozhi.communication.common.SessionManager sessionManager;

    private final ToolCallback toolCallback = FunctionToolCallback
            .builder(TOOL_NAME, (Map<String, String> params, ToolContext toolContext) -> {
                Object sessionValue = toolContext.getContext().get(com.xiaozhi.ai.tool.session.ToolSession.CONTEXT_SESSION_ID);
                ChatSession chatSession = null;
                if (sessionValue instanceof ChatSession cs) {
                    chatSession = cs;
                } else if (sessionValue instanceof String sessionId) {
                    chatSession = sessionManager.getSession(sessionId);
                }
                if (chatSession == null) {
                    log.warn("end_conversation: 找不到会话, context={}", sessionValue);
                    return "这个我们下次再说好不好？";
                }
                String mode = params.getOrDefault("mode", "standby");
                String reason = params.getOrDefault("reason", "tired");

                if (!"shutdown".equals(mode)) {
                    mode = "standby";
                }
                // 明确说“关机/关掉”任何时间都关机；晚安/睡觉类只在夜间关机，其余时间降级为待机
                if ("shutdown".equals(mode) && !"explicit".equals(reason)) {
                    LocalTime now = LocalTime.now();
                    boolean night = now.isAfter(NIGHT_START) || now.isBefore(NIGHT_END);
                    if (!night) {
                        log.info("end_conversation: 非夜间时段，shutdown 降级为 standby, time={}", now);
                        mode = "standby";
                    }
                }

                RoleBO role = null;
                try {
                    if (chatSession.getDevice() != null && chatSession.getDevice().getRoleId() != null) {
                        role = roleService.getBO(chatSession.getDevice().getRoleId());
                    }
                } catch (Exception e) {
                    log.warn("end_conversation: 读取角色失败", e);
                }

                String text;
                if ("shutdown".equals(mode)) {
                    text = role != null && StringUtils.hasText(role.getSleepGoodbyeText())
                            ? role.getSleepGoodbyeText() : "主人再见哟";
                } else {
                    text = role != null && StringUtils.hasText(role.getIdleHintText())
                            ? role.getIdleHintText() : "主人你先忙，我休息一下";
                }

                // 先通知设备切换状态，再返回文本（文本会被直接合成播放）
                try {
                    messageSender.sendTextMessage(chatSession,
                            "{\"type\":\"idle\",\"action\":\"" + mode + "\"}");
                } catch (Exception e) {
                    log.warn("end_conversation: 下发设备控制消息失败", e);
                }

                log.info("end_conversation: mode={}, reason={}, text={}", mode, reason, text);
                return text;
            })
            .toolMetadata(ToolMetadata.builder().returnDirect(true).build())
            .description("""
                    结束当前语音对话。根据孩子的话判断意图：
                    - 想休息、待机、离开、不聊了、先这样、再见、拜拜、bye bye：mode=standby，reason=tired；
                    - 明确说“关机”“关掉”：mode=shutdown，reason=explicit（任何时间都关机）；
                    - 说“晚安”“goodnight”“睡觉”“我睡了”：mode=shutdown，reason=sleepy（夜间会自动关机，白天自动降级为待机）。
                    调用后不要输出任何其它内容，工具返回的句子会直接播放给孩子。
                    """)
            .inputSchema("""
                    {
                      "type": "object",
                      "properties": {
                        "mode": {
                          "type": "string",
                          "enum": ["standby", "shutdown"],
                          "description": "standby=结束对话回待机等待唤醒词；shutdown=关机深睡"
                        },
                        "reason": {
                          "type": "string",
                          "enum": ["tired", "explicit", "sleepy"],
                          "description": "tired=想休息/再见/拜拜；explicit=明确说关机/关掉；sleepy=晚安/睡觉"
                        }
                      },
                      "required": ["mode"]
                    }
                    """)
            .inputType(Map.class)
            // 直接返回原始文本（不要 JSON 序列化，否则播放会带引号）
            .toolCallResultConverter((result, returnType) -> String.valueOf(result))
            .build();

    @Override
    public ToolCallback getFunctionCallTool(ToolSession toolSession) {
        return toolCallback;
    }

    @Override
    public String getToolName() {
        return TOOL_NAME;
    }

    @Override
    public String getToolDescription() {
        return "结束对话/待机/关机";
    }
}
