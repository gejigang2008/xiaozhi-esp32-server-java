package com.xiaozhi.communication.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 设备空闲事件（设备 → 服务端）。
 * <p>
 * action = hint：待机提示音；action = sleep：休眠前告别语。
 * 服务端只做角色音色的 TTS 合成与播放，不进入对话、不写记忆。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public final class IdleMessage extends Message {

    public IdleMessage() {
        super("idle");
    }

    /** hint / sleep */
    private String action;
}
