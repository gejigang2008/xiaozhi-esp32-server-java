package com.xiaozhi.dialogue.llm.tool.function;

import com.xiaozhi.common.config.RuntimePathConfig;
import com.xiaozhi.communication.common.ChatSession;
import com.xiaozhi.communication.common.SessionManager;
import com.xiaozhi.ai.tool.ToolsGlobalRegistry;
import com.xiaozhi.ai.tool.session.ToolSession;
import com.xiaozhi.dialogue.runtime.Persona;
import jakarta.annotation.Resource;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
public class LocalMusicPlayer implements ToolsGlobalRegistry.GlobalFunction {
    public static final String TOOL_NAME = "play_music";

    // 使用虚拟线程执行器处理定时任务
    private static final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(
            Runtime.getRuntime().availableProcessors(),
            Thread.ofVirtual().name("music-scheduler-", 0).factory());

    @Resource
    private SessionManager sessionManager;

    @Resource
    private RuntimePathConfig runtimePathConfig;

    @Tool(name = TOOL_NAME,
            description = "播放音乐。用户想听某首歌时必须直接调用本工具并传入歌名，允许与清单不完全一致（会自动模糊匹配）；"
                    + "不要只报歌名、不要反问用户听哪首。只有用户完全没提歌名（如“随便放首歌”）时，才先调用 get_playlist。",
            returnDirect = true)
    public String playMusic(@ToolParam(description = "要播放的歌曲名称，尽量与播放清单中的名字一致") String songName,
                            ToolContext toolContext) {
        String sessionId = (String) toolContext.getContext().get(Persona.TOOL_CONTEXT_SESSION_ID_KEY);
        ChatSession chatSession = sessionManager.getSession(sessionId);

        try {
            if (songName == null || songName.isBlank()) {
                return "你没有告诉我具体的歌曲名称，我播放不了！";
            }
            String requested = normalizeSongName(songName);
            Path file = resolveSongFile(requested);
            if (file == null) {
                return "没有找到《" + requested + "》这首歌，我暂时放不了。";
            }
            String realName = file.getFileName().toString().replaceAll("(?i)\\.mp3$", "");
            scheduler.schedule(() -> {
                // 必须异步处理，也就是先返回一个回应用户的字符串，再开始播放。
                // 音乐走 24kHz/96kbps/MUSIC 编码，设备原生 24k 输出
                chatSession.getPlayer().playMusic(realName, file);
            }, 60, TimeUnit.MILLISECONDS);
            return "好的，马上播放《" + realName + "》";
        } catch (Exception e) {
            log.error("device 音乐播放异常，song name: {}", songName, e);
            return "音乐播放失败";
        }
    }

    /**
     * 清洗模型给出的歌名：去掉书名号/引号/空白和 .mp3 后缀。
     */
    private static String normalizeSongName(String name) {
        String s = name.trim();
        s = s.replaceAll("[《》\"'“”‘’\\s]", "");
        s = s.replaceAll("(?i)\\.mp3$", "");
        return s;
    }

    /**
     * 解析歌曲文件：先精确匹配，再模糊匹配（文件名含请求词，或请求词含文件名）。
     * 语音识别/模型给出的歌名往往与文件名有出入（如“小星星” vs “小星星英文”），模糊匹配可以兜住。
     */
    private Path resolveSongFile(String requested) {
        Path dir = Path.of(runtimePathConfig.getMusicDir());
        if (!Files.isDirectory(dir)) {
            return null;
        }
        Path exact = dir.resolve(requested + ".mp3");
        if (Files.isRegularFile(exact)) {
            return exact;
        }
        try (Stream<Path> stream = Files.list(dir)) {
            List<Path> candidates = stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase().endsWith(".mp3"))
                    .filter(p -> {
                        String base = p.getFileName().toString();
                        base = base.substring(0, base.length() - 4);
                        return base.contains(requested) || requested.contains(base);
                    })
                    .sorted(Comparator.comparingInt(p -> p.getFileName().toString().length()))
                    .toList();
            if (!candidates.isEmpty()) {
                Path best = candidates.get(0);
                log.info("歌曲名模糊匹配: 请求={} -> 命中={}", requested, best.getFileName());
                return best;
            }
        } catch (Exception e) {
            log.warn("扫描歌曲目录失败: {}", dir, e);
        }
        return null;
    }

    @Override
    public ToolCallback getFunctionCallTool(ToolSession toolSession) {
        ToolCallback[] tools = ToolCallbacks.from(this);
        return tools[0];
    }

    @Override
    public String getToolName() {
        return TOOL_NAME;
    }

    @Override
    public String getToolDescription() {
        return "播放音乐";
    }
}
