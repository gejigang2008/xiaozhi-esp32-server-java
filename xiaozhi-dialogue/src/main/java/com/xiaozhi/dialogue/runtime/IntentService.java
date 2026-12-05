package com.xiaozhi.dialogue.runtime;

import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Arrays;
import java.util.List;

import lombok.extern.slf4j.Slf4j;

/**
 * 意图检测器 —— 在调用 LLM 之前，用关键词快路径识别确定的结束对话意图（<1ms）。
 * <p>
 * 只处理明确表达的意图；模糊表达仍交给 LLM + end_conversation 工具判断。
 * <ul>
 *   <li>STANDBY：休息/待机/离开/再见/拜拜/bye bye → 播提示语后回待机；</li>
 *   <li>SHUTDOWN_EXPLICIT：关机/关掉 → 任何时间立即关机；</li>
 *   <li>SHUTDOWN_SLEEP：晚安/goodnight/睡觉 → 夜间关机，白天降级为待机。</li>
 * </ul>
 */
@Slf4j
@Service
public class IntentService {

    private final ExitKeywordDetector exitKeywordDetector = new ExitKeywordDetector();
    private final BackchannelDetector backchannelDetector = new BackchannelDetector();

    /** 待机（结束对话）关键词 */
    private static final List<String> STANDBY_KEYWORDS = Arrays.asList(
            "休息", "歇会", "歇一歇", "待机", "先这样", "不聊了", "不说了", "下次再聊", "先不聊"
    );

    /** 明确关机关键词 */
    private static final List<String> SHUTDOWN_EXPLICIT_KEYWORDS = Arrays.asList(
            "关机", "关掉", "关闭设备"
    );

    /** 睡觉/晚安类关键词（夜间才关机） */
    private static final List<String> SLEEP_KEYWORDS = Arrays.asList(
            "晚安", "睡觉", "我睡了", "该睡了", "睡觉了", "goodnight", "good night"
    );

    /** 这些词出现时，“关掉”不是关机（如关掉音乐/关灯） */
    private static final List<String> SHUTDOWN_EXCLUDE = Arrays.asList(
            "音乐", "歌", "声音", "音量", "灯", "屏幕", "空调", "电视"
    );

    public enum Intent {
        /** 结束对话回待机 */
        STANDBY,
        /** 明确关机（任何时间） */
        SHUTDOWN_EXPLICIT,
        /** 睡觉/晚安（夜间关机，白天降级待机） */
        SHUTDOWN_SLEEP,
        /** 无特殊意图，继续正常流程 */
        NONE
    }

    private static boolean containsAny(String text, List<String> keywords) {
        for (String keyword : keywords) {
            if (text.contains(keyword.toLowerCase())) {
                return true;
            }
        }
        return false;
    }

    public Intent detect(String userText) {
        if (!StringUtils.hasText(userText)) {
            return Intent.NONE;
        }
        String text = userText.trim().toLowerCase();

        // 明确关机；但“关掉音乐/关灯”这类不算
        if (containsAny(text, SHUTDOWN_EXPLICIT_KEYWORDS) && !containsAny(text, SHUTDOWN_EXCLUDE)) {
            log.info("检测到关机意图: \"{}\"", userText);
            return Intent.SHUTDOWN_EXPLICIT;
        }

        if (containsAny(text, SLEEP_KEYWORDS)) {
            log.info("检测到睡觉/晚安意图: \"{}\"", userText);
            return Intent.SHUTDOWN_SLEEP;
        }

        if (containsAny(text, STANDBY_KEYWORDS) || exitKeywordDetector.detectExitIntent(userText)) {
            log.info("检测到结束对话意图: \"{}\"", userText);
            return Intent.STANDBY;
        }

        return Intent.NONE;
    }

    /**
     * 设备说话时插进来的这句是不是附和（嗯、对的、好的、哈哈……），是则不算打断
     */
    public boolean isBackchannel(String userText) {
        return backchannelDetector.isBackchannel(userText);
    }
}
