package com.xiaozhi.role;

import com.xiaozhi.common.model.bo.RoleBO;
import com.xiaozhi.common.model.req.RoleCreateReq;
import com.xiaozhi.common.model.req.RoleDeviceBehaviorReq;
import com.xiaozhi.common.model.req.RolePageReq;
import com.xiaozhi.common.model.req.RoleUpdateReq;
import com.xiaozhi.common.model.PageResult;
import com.xiaozhi.common.model.resp.RoleResp;
import com.xiaozhi.common.exception.ResourceNotFoundException;
import com.xiaozhi.device.service.DeviceService;
import com.xiaozhi.message.service.ConversationService;
import com.xiaozhi.role.convert.RoleConvert;
import com.xiaozhi.role.dal.mysql.dataobject.RoleDO;
import com.xiaozhi.role.dal.mysql.mapper.RoleMapper;
import com.xiaozhi.role.domain.Role;
import com.xiaozhi.role.domain.repository.RoleRepository;
import com.xiaozhi.role.domain.vo.AudioConfig;
import com.xiaozhi.role.domain.vo.LlmConfig;
import com.xiaozhi.role.domain.vo.VoiceConfig;
import com.xiaozhi.role.service.RoleService;
import com.xiaozhi.summary.service.SummaryService;
import jakarta.annotation.Resource;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * 角色领域应用服务。
 * <p>
 * 职责：编排 Controller → Domain Service 之间的流程，包括：
 * <ul>
 *   <li>Req/Resp ↔ BO 转换</li>
 *   <li>Req/Resp 转换与业务编排</li>
 * </ul>
 */
@Service
public class RoleAppService {

    @Resource
    private RoleService roleService;

    @Resource
    private RoleRepository roleRepository;

    @Resource
    private RoleConvert roleConvert;

    @Resource
    private RoleMapper roleMapper;

    @Resource
    private org.springframework.cache.CacheManager cacheManager;

    @Resource
    private DeviceService deviceService;

    @Resource
    private SummaryService summaryService;

    @Resource
    private ConversationService conversationService;

    public PageResult<RoleResp> page(RolePageReq req, Integer userId) {
        RolePageReq r = req == null ? new RolePageReq() : req;
        return roleService.page(r.getPageNo(), r.getPageSize(),
                r.getRoleId(), r.getRoleName(), r.getIsDefault(), r.getState(), userId)
            .map(roleConvert::toResp);
    }

    @Transactional
    public RoleResp create(RoleCreateReq req, Integer userId) {
        Role role = Role.newRole(userId, req.getRoleName(), req.getRoleDesc(), req.getAvatar(),
                new LlmConfig(req.getModelId(), req.getTemperature(), req.getTopP()),
                new VoiceConfig(req.getTtsId(), req.getSttId(), req.getVoiceName(), req.getTtsPitch(), req.getTtsSpeed(), req.getSttHotwords()),
                new AudioConfig(req.getVadEnergyTh(), req.getVadSpeechTh(), req.getVadSilenceTh(), req.getVadSilenceMs()),
                "1".equals(req.getIsDefault()),
                req.getInactiveTimeoutSeconds());
        roleRepository.save(role);

        return roleConvert.toResp(role);
    }

    @Transactional
    public RoleResp update(Integer roleId, RoleUpdateReq req) {
        Role role = roleRepository.findById(roleId)
                .orElseThrow(() -> new ResourceNotFoundException("角色不存在或无权访问"));

        role.update(req.getRoleName(), req.getRoleDesc(), req.getAvatar(),
                new LlmConfig(req.getModelId(), req.getTemperature(), req.getTopP()),
                new VoiceConfig(req.getTtsId(), req.getSttId(), req.getVoiceName(), req.getTtsPitch(), req.getTtsSpeed(), req.getSttHotwords()),
                new AudioConfig(req.getVadEnergyTh(), req.getVadSpeechTh(), req.getVadSilenceTh(), req.getVadSilenceMs()),
                req.getIsDefault() == null ? null : "1".equals(req.getIsDefault()),
                req.getInactiveTimeoutSeconds());
        
        if (RoleBO.STATE_ENABLED.equals(req.getState())) {
            role.enable();
        } else if (RoleBO.STATE_DISABLED.equals(req.getState())) {
            role.disable();
        }
        roleRepository.save(role);

        return roleConvert.toResp(role);
    }


    /**
     * 删除角色。sys_device.roleId 上没有外键，硬删会留下悬空引用，绑定该角色的设备之后每次接入都会失败，
     * 因此仍有设备绑定时拒绝删除。
     * <p>
     * 改绑到别的角色的设备在这个角色下还留着对话摘要，换回来时接着用；角色删了就再也换不回来，一并删掉。
     * 网页聊天会话没有角色就续不上，连同会话消息一并删；设备消息是设备的历史，保留。
     */
    @Transactional
    public void delete(Integer roleId) {
        long boundDevices = countBoundDevices(roleId);
        if (boundDevices > 0) {
            throw new IllegalStateException("该角色仍绑定 " + boundDevices + " 台设备，请先将设备改绑到其他角色");
        }
        roleRepository.delete(roleId);
        summaryService.deleteByRoleId(roleId);
        conversationService.deleteByRole(roleId);
    }

    private long countBoundDevices(Integer roleId) {
        Long total = deviceService.page(1, 1, null, null, null, null, roleId, null).getTotal();
        return total == null ? 0 : total;
    }

    /**
     * 更新角色级设备行为配置（唤醒词 / 空闲提示与休眠）。
     * <p>
     * 独立于角色主表单，避免改动 Role 聚合根；保存后自增 wakeWordVersion 并失效角色缓存，
     * 设备下次 OTA 轮询或重启时据此判断是否需要更新本地 NVS。
     */
    /**
     * 读取角色级设备行为配置（唤醒词 / 空闲提示与休眠）。
     */
    public RoleResp getDeviceBehavior(Integer roleId) {
        RoleDO roleDO = roleMapper.selectById(roleId);
        if (roleDO == null) {
            throw new com.xiaozhi.common.exception.ResourceNotFoundException("角色不存在");
        }
        return roleConvert.toResp(roleDO);
    }

    @Transactional
    public RoleResp updateDeviceBehavior(Integer roleId, RoleDeviceBehaviorReq req) {
        if (req == null) {
            throw new IllegalArgumentException("设备行为配置不能为空");
        }
        RoleDO current = roleMapper.selectById(roleId);
        if (current == null) {
            throw new com.xiaozhi.common.exception.ResourceNotFoundException("角色不存在");
        }

        Integer hint = req.getIdleHintSeconds() != null ? req.getIdleHintSeconds() : current.getIdleHintSeconds();
        Integer sleep = req.getIdleSleepSeconds() != null ? req.getIdleSleepSeconds() : current.getIdleSleepSeconds();
        if (hint != null && hint < 60) {
            throw new IllegalArgumentException("空闲提示时间不能小于 1 分钟");
        }
        if (sleep != null && sleep < 300) {
            throw new IllegalArgumentException("自动休眠时间不能小于 5 分钟");
        }
        if (hint != null && sleep != null && hint >= sleep) {
            throw new IllegalArgumentException("空闲提示时间必须小于休眠时间");
        }

        RoleDO patch = new RoleDO();
        patch.setRoleId(roleId);
        String type = req.getWakeWordType() == null ? null : req.getWakeWordType().trim().toLowerCase();
        if (type != null && !"preset".equals(type) && !"custom".equals(type)) {
            throw new IllegalArgumentException("唤醒词类型只能是 preset 或 custom");
        }
        if ("preset".equals(type)) {
            // 预置词模式下保留已保存的自定义唤醒词，便于切回 custom 时恢复；
            // 仅在原本为空时填默认值。
            String existing = current.getWakeWord();
            patch.setWakeWord(StringUtils.hasText(existing) ? existing : "你好小智");
        } else if ("custom".equals(type)) {
            String wakeWord = req.getWakeWord() == null ? "" : req.getWakeWord().trim();
            if (wakeWord.length() != 4) {
                throw new IllegalArgumentException("自定义唤醒词必须为 4 个汉字");
            }
            patch.setWakeWord(wakeWord);
        } else if (req.getWakeWord() != null) {
            String wakeWord = req.getWakeWord().trim();
            if (wakeWord.length() != 4) {
                throw new IllegalArgumentException("自定义唤醒词必须为 4 个汉字");
            }
            patch.setWakeWord(wakeWord);
        }
        if (type != null) {
            patch.setWakeWordType(type);
        }
        patch.setIdleHintEnabled(req.getIdleHintEnabled());
        patch.setIdleHintSeconds(req.getIdleHintSeconds());
        if (req.getIdleHintText() != null) {
            patch.setIdleHintText(req.getIdleHintText().trim());
        }
        patch.setIdleSleepEnabled(req.getIdleSleepEnabled());
        patch.setIdleSleepSeconds(req.getIdleSleepSeconds());
        if (req.getSleepGoodbyeText() != null) {
            patch.setSleepGoodbyeText(req.getSleepGoodbyeText().trim());
        }
        // 每次修改版本自增，设备据此判断是否需要刷新 NVS
        patch.setWakeWordVersion((current.getWakeWordVersion() == null ? 1 : current.getWakeWordVersion()) + 1);

        roleMapper.updateById(patch);

        var cache = cacheManager.getCache(com.xiaozhi.common.config.CacheNames.ROLE);
        if (cache != null) {
            cache.evict(com.xiaozhi.role.support.RoleCacheKeys.of(roleId));
        }
        RoleDO updated = roleMapper.selectById(roleId);
        return updated == null ? null : roleConvert.toResp(updated);
    }
}
