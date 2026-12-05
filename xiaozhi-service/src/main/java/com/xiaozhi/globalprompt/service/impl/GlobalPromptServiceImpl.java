package com.xiaozhi.globalprompt.service.impl;

import com.xiaozhi.globalprompt.dal.mysql.dataobject.GlobalPromptDO;
import com.xiaozhi.globalprompt.dal.mysql.mapper.GlobalPromptMapper;
import com.xiaozhi.globalprompt.service.GlobalPromptService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 全局系统提示词服务实现，带进程内缓存。
 */
@Service
public class GlobalPromptServiceImpl implements GlobalPromptService {

    private static final int PROMPT_ID = 1;

    @Resource
    private GlobalPromptMapper globalPromptMapper;

    private volatile String cache;

    @Override
    public String getContent() {
        String value = cache;
        if (value != null) {
            return value;
        }
        synchronized (this) {
            if (cache != null) {
                return cache;
            }
            GlobalPromptDO row = globalPromptMapper.selectById(PROMPT_ID);
            cache = row == null || row.getContent() == null ? "" : row.getContent();
            return cache;
        }
    }

    @Override
    @Transactional
    public void save(String content) {
        GlobalPromptDO row = new GlobalPromptDO();
        row.setPromptId(PROMPT_ID);
        row.setContent(content);
        if (globalPromptMapper.selectById(PROMPT_ID) == null) {
            globalPromptMapper.insert(row);
        } else {
            globalPromptMapper.updateById(row);
        }
        cache = content;
    }
}
