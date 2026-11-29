package com.xiaozhi.communication.server.websocket;

import com.xiaozhi.communication.common.ChatSession;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.TextMessage;

import java.io.IOException;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public class WebSocketSession extends ChatSession {
    /**
     * 当前会话的链接 session
     */
    protected org.springframework.web.socket.WebSocketSession session;

    public WebSocketSession(String sessionId) {
        super(sessionId);
    }

    public WebSocketSession(org.springframework.web.socket.WebSocketSession session) {
        super(session.getId());
        this.session = session;
    }

    @Override
    public String getSessionId() {
        return session.getId();
    }

    public org.springframework.web.socket.WebSocketSession getSession() {
        return this.session;
    }

    @Override
    public void close() {
        if(session != null){
            try {
                session.close();
            } catch (IOException e) {
                log.error("关闭WebSocket会话时发生错误 - SessionId: {}", getSessionId(), e);
            }
        }
    }

    @Override
    public boolean isOpen() {
        return session.isOpen();
    }

    @Override
    public boolean isAudioChannelOpen() {
        return session.isOpen();
    }

    @Override
    public void sendTextMessage(String message) {
        log.info("发送文本消息给设备 - SessionId: {}, DeviceId: {}, Message: {}",
                getSessionId(), getDevice() != null ? getDevice().getDeviceId() : null, message);
        try {
            session.sendMessage(new TextMessage(message));
        } catch (IOException e) {
            log.error("发送Text消息失败, message: {}", message, e);
        }
    }

    @Override
    public void sendBinaryMessage(byte[] message) {
        log.debug("发送音频帧给设备 - SessionId: {}, DeviceId: {}, FrameBytes: {}",
                getSessionId(), getDevice() != null ? getDevice().getDeviceId() : null,
                message != null ? message.length : 0);
        try {
            session.sendMessage(new BinaryMessage(message));
        } catch (IOException e) {
            log.error("发送Binary消息失败", e);
        }
    }
}
