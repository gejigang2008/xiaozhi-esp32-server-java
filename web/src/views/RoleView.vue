<script setup lang="ts">
import { ref, reactive, nextTick, computed } from 'vue'
import { message, type FormInstance } from 'ant-design-vue'
import { useI18n } from 'vue-i18n'
import {
  CameraOutlined,
  DeleteOutlined,
  LoadingOutlined,
  PauseCircleOutlined,
  SnippetsOutlined,
  SoundOutlined,
  UserOutlined
} from '@ant-design/icons-vue'
import { useRouter } from 'vue-router'
import { useTable } from '@/composables/useTable'
import { useRoleManager } from '@/composables/useRoleManager'
import { useMemoryView } from '@/composables/useMemoryView'
import { useAudioPlayer } from '@/composables/useAudioPlayer'
import { useMcpToolSelection } from '@/composables/useMcpToolSelection'
import { useRequest } from '@/composables/useRequest'
import { useUserStore } from '@/store/user'
import { ROUTES } from '@/router/routes'
import { queryRoles, addRole, updateRole, deleteRole, testVoice, getSystemGlobalTools, getDisabledTools, updateToolsStatus, updateRoleDeviceBehavior } from '@/services/role'
import { queryTemplates } from '@/services/template'
import { useAvatar } from '@/composables/useAvatar'
import { useAvatarUpload } from '@/composables/useAvatarUpload'
import type { ModelOption, PromptTemplate, Role, RoleDefaults, RoleFormData } from '@/types/role'
import type { TableColumnsType } from 'ant-design-vue'
import TableActionButtons from '@/components/TableActionButtons.vue'
import TableEmptyState from '@/components/TableEmptyState.vue'
import { VOICE_PREVIEW_PERMISSIONS } from '@/constants/api'

const { t } = useI18n()
const { getAvatarUrl } = useAvatar()
const userStore = useUserStore()

const router = useRouter()
const { navigateToMemory } = useMemoryView()

// 表格和分页：分页参数由 useTable 注入，查询条件从 searchForm 现取
const {
  loading,
  data: roleList,
  pagination,
  loadError,
  retryLoad,
  fetchData,
  onTableChange,
  debouncedSearch,
} = useTable<Role>((params) => queryRoles({
  ...params,
  roleName: searchForm.roleName || undefined,
}))


// 角色管理器
const {
  modelLoading,
  voiceLoading,
  sttLoading,
  allModels,
  allVoices,
  sttOptions,
  localSttLabel,
  localSttAvailable,
  loadAllModels,
  loadAllVoices,
  loadSttOptions,
  sttSupportsHotwords,
  getModelInfo,
  formatProviderName,
} = useRoleManager()

// 查询表单
const searchForm = reactive({
  roleName: ''
})

// Tab相关
const activeTabKey = ref('1')

// 表单相关
const formRef = ref<FormInstance>()
const formData = reactive<RoleFormData>({
  roleName: '',
  roleDesc: '',
  avatar: '',
  isDefault: false,
  modelType: 'llm',
  modelId: undefined,
  temperature: undefined,
  topP: undefined,
  sttId: undefined,
  sttHotwords: '',
  vadSpeechTh: undefined,
  vadSilenceTh: undefined,
  vadEnergyTh: undefined,
  vadSilenceMs: undefined,
  inactiveTimeoutSeconds: undefined,
  voiceName: undefined,
  ttsId: undefined,
  gender: '',
  ttsPitch: 1.0,
  ttsSpeed: 1.0,
  memoryType: 'window',
  // 设备行为：唤醒词 / 空闲提示与休眠
  wakeWord: '你好小智',
  wakeWordType: 'preset',
  idleHintEnabled: true,
  idleHintSeconds: 180,
  idleHintText: '主人你先忙，我休息一下',
  idleSleepEnabled: true,
  idleSleepSeconds: 600,
  sleepGoodbyeText: '主人再见哟'
})

/**
 * 采样、VAD、会话、音调语速这几项的默认值由后端给，表单打开时记下基线，
 * 用户没改过的不提交：新建时后端按同一份默认补齐，编辑时保留原值
 */
const TUNED_FIELDS = [
  'temperature', 'topP', 'vadSpeechTh', 'vadSilenceTh', 'vadEnergyTh', 'vadSilenceMs',
  'inactiveTimeoutSeconds', 'ttsPitch', 'ttsSpeed',
] as const satisfies readonly (keyof RoleDefaults & keyof RoleFormData)[]
type TunedField = typeof TUNED_FIELDS[number]
const roleDefaults = ref<RoleDefaults>()
const tunedBaseline = ref<Partial<Record<TunedField, number>>>({})

const snapshotTuned = () => {
  tunedBaseline.value = Object.fromEntries(TUNED_FIELDS.map(field => [field, formData[field]]))
}

/** 新建表单用默认值；默认值还没到时留空，到了再补 */
const applyTunedDefaults = () => {
  for (const field of TUNED_FIELDS) {
    formData[field] = roleDefaults.value?.[field]
  }
  lastInactiveTimeoutSeconds.value = roleDefaults.value?.inactiveTimeoutSeconds ?? 0
  snapshotTuned()
}

// 编辑状态
// 空闲时长以分钟编辑，提交时换算成秒
const idleHintMinutes = computed({
  get: () => Math.max(1, Math.round((formData.idleHintSeconds || 180) / 60)),
  set: (v: number) => { formData.idleHintSeconds = Math.max(1, Math.round(v || 1)) * 60 }
})
const idleSleepMinutes = computed({
  get: () => Math.max(5, Math.round((formData.idleSleepSeconds || 600) / 60)),
  set: (v: number) => { formData.idleSleepSeconds = Math.max(5, Math.round(v || 5)) * 60 }
})

const editingRoleId = ref<number>()
// 暂存自定义唤醒词：切换「预置词/自定义词」时用于恢复，避免丢失
const savedCustomWakeWord = ref('')
const submitLoading = ref(false)
const lastInactiveTimeoutSeconds = ref(0)
const inactiveTimeoutEnabled = computed({
  get: () => (formData.inactiveTimeoutSeconds ?? 0) > 0,
  set: (enabled: boolean) => {
    if (enabled) {
      formData.inactiveTimeoutSeconds = lastInactiveTimeoutSeconds.value || roleDefaults.value?.inactiveTimeoutSeconds
    } else {
      lastInactiveTimeoutSeconds.value = formData.inactiveTimeoutSeconds || roleDefaults.value?.inactiveTimeoutSeconds || 0
      formData.inactiveTimeoutSeconds = 0
    }
  }
})

// 头像上传：校验/上传/loading 收敛进 useAvatarUpload，这里只接收上传结果落到表单字段
const avatarUrl = ref('')
const { avatarAccept, avatarLoading, beforeAvatarUpload } = useAvatarUpload({
  onUploaded: (url) => {
    avatarUrl.value = url
  }
})

// 音色试听：播放/加载态与缓存交给 useAudioPlayer 统一管理，卸载时自动停止并释放
const {
  playingAudioId: playingVoiceId,
  loadingAudioId: loadingVoiceId,
  playAudioFromApi,
  stopAllAudio: stopAllVoicePreview,
} = useAudioPlayer()

// 试听音频缓存 key。语速/语调/指令改了就是另一段音频，必须一起进 key，否则会放出旧参数的录音
const voiceCacheKey = (voiceName: string) =>
  [voiceName, formData.ttsPitch ?? 1.0, formData.ttsSpeed ?? 1.0].join('|')

// 提示词模板
const promptEditorMode = ref<'custom' | 'template'>('custom')
const selectedTemplateId = ref<number>()
const promptTemplates = ref<PromptTemplate[]>([])
const { loading: templatesLoading, execute: executeTemplates } = useRequest()

const selectedProvider = ref<string>('')

// 行内操作与表单提交：每个请求一个实例，失败文案互不干扰
const { executeOk: executeDeleteRole } = useRequest()
const { executeOk: executeSetDefaultRole } = useRequest()
const { executeFull: executeSaveRole } = useRequest()

// 折叠面板展开状态
const modelAdvancedVisible = ref<string[]>([])
const vadAdvancedVisible = ref<string[]>([])
const ttsAdvancedVisible = ref<string[]>([])

// MCP 工具
const {
  allMcpTools,
  availableTools,
  buildExcludeTools,
  filterToolOption,
  formatToolName,
  loadTools,
  mcpToolsLoading,
  selectedToolNames,
} = useMcpToolSelection()

// 表格列定义
const columns = computed<TableColumnsType>(() => [
  {
    title: t('common.avatar'),
    dataIndex: 'avatar',
    width: 80,
    align: 'center'
  },
  {
    title: t('role.roleName'),
    dataIndex: 'roleName',
    width: 120,
    align: 'center'
  },
  {
    title: t('role.roleDesc'),
    dataIndex: 'roleDesc',
    width: 200,
    align: 'center'
  },
  {
    title: t('role.voiceName'),
    dataIndex: 'voiceName',
    width: 200,
    align: 'center'
  },
  {
    title: t('role.modelName'),
    dataIndex: 'modelName',
    width: 200,
    align: 'center'
  },
  {
    title: t('role.sttName'),
    dataIndex: 'sttName',
    width: 150,
    align: 'center'
  },
  {
    title: t('role.totalDevice'),
    dataIndex: 'totalDevice',
    width: 100,
    align: 'center'
  },
  {
    title: t('common.isDefault'),
    dataIndex: 'isDefault',
    width: 100,
    align: 'center'
  },
  {
    title: t('table.action'),
    dataIndex: 'operation',
    width: 250,
    align: 'center',
    fixed: 'right'
  }
])


// 标签页切换
const handleTabChange = (key: string) => {
  activeTabKey.value = key
  if (key === '1') {
    fetchData()
  } else if (key === '2') {
    resetForm()
    // 切换到创建角色时，加载 MCP 工具列表
    loadTools(editingRoleId.value)
  }
}

// 编辑角色
const handleEdit = (record: Role) => {
  editingRoleId.value = record.roleId
  avatarUrl.value = record.avatar || ''
  activeTabKey.value = '2'
  
  // 编辑时默认使用自定义模式
  promptEditorMode.value = 'custom'

  nextTick(() => {
    // 获取语音信息
    const voiceInfo = allVoices.value.find(v => v.value === (record.voiceName || ''))

    // 清空pending值（编辑时不使用pending机制）
    pendingVadValues.value = null
    pendingModelValues.value = null
    pendingTtsValues.value = null

    // 暂存已保存的自定义唤醒词（preset 时库里也可能保留着），供切回 custom 时恢复
    savedCustomWakeWord.value = record.wakeWord && record.wakeWord !== '你好小智' ? record.wakeWord : ''

    // 设置表单所有值（包括高级设置的值）
    Object.assign(formData, {
      roleName: record.roleName,
      roleDesc: record.roleDesc || '',
      avatar: record.avatar || '',
      isDefault: record.isDefault === '1',
      modelType: 'llm',
      modelId: record.modelId,
      temperature: record.temperature ?? roleDefaults.value?.temperature,
      topP: record.topP ?? roleDefaults.value?.topP,
      sttId: record.sttId ?? (localSttAvailable.value ? -1 : undefined),
      sttHotwords: record.sttHotwords || '',
      vadSpeechTh: record.vadSpeechTh ?? roleDefaults.value?.vadSpeechTh,
      vadSilenceTh: record.vadSilenceTh ?? roleDefaults.value?.vadSilenceTh,
      vadEnergyTh: record.vadEnergyTh ?? roleDefaults.value?.vadEnergyTh,
      vadSilenceMs: record.vadSilenceMs ?? roleDefaults.value?.vadSilenceMs,
      inactiveTimeoutSeconds: record.inactiveTimeoutSeconds ?? roleDefaults.value?.inactiveTimeoutSeconds,
      voiceName: record.voiceName || '',
      ttsId: voiceInfo?.ttsId,
      gender: voiceInfo?.gender || '',
      ttsPitch: record.ttsPitch ?? 1.0,
      ttsSpeed: record.ttsSpeed ?? 1.0,
      memoryType: record.memoryType || 'window',
      wakeWord: record.wakeWordType === 'custom' ? (record.wakeWord || '') : '你好小智',
      wakeWordType: record.wakeWordType || 'preset',
      idleHintEnabled: record.idleHintEnabled ?? true,
      idleHintSeconds: record.idleHintSeconds ?? 180,
      idleHintText: record.idleHintText || '主人你先忙，我休息一下',
      idleSleepEnabled: record.idleSleepEnabled ?? true,
      idleSleepSeconds: record.idleSleepSeconds ?? 600,
      sleepGoodbyeText: record.sleepGoodbyeText || '主人再见哟'
    })
    lastInactiveTimeoutSeconds.value = record.inactiveTimeoutSeconds && record.inactiveTimeoutSeconds > 0
      ? record.inactiveTimeoutSeconds
      : roleDefaults.value?.inactiveTimeoutSeconds ?? 0
    snapshotTuned()

    // 加载 MCP 工具列表
    loadTools(editingRoleId.value)
  })
}

// 删除角色。sys_device.roleId 没有外键，后端在仍有设备绑定时拒绝删除，这里先拦一次
const handleDelete = async (record: Role) => {
  const boundDevices = record.totalDevice || 0
  if (boundDevices > 0) {
    message.warning(t('role.deleteRoleHasDevices', { count: boundDevices }))
    return
  }

  const removed = await executeDeleteRole(() => deleteRole(record.roleId), {
    loadingRef: loading,
    showSuccess: true,
    successText: t('role.deleteRoleSuccess'),
    errorText: t('role.deleteRoleFailed'),
  })

  if (removed) {
    await fetchData()
  }
}

// 设为默认角色
const handleSetDefault = async (roleId: number) => {
  const updated = await executeSetDefaultRole(() => updateRole({ roleId, isDefault: '1' }), {
    loadingRef: loading,
    showSuccess: true,
    successText: t('role.setAsDefaultSuccess'),
    errorText: t('role.setAsDefaultFailed'),
  })

  if (updated) {
    await fetchData()
  }
}

// 提交表单
const handleSubmit = async () => {
  try {
    // 唤醒词校验：预置词固定「你好小智」，自定义词必须 4 个汉字
    if (formData.wakeWordType === 'preset') {
      formData.wakeWord = '你好小智'
    } else {
      const wakeWord = (formData.wakeWord || '').trim()
      if (wakeWord.length !== 4) {
        message.error(t('role.wakeWordCustomRule'))
        return
      }
      formData.wakeWord = wakeWord
    }

    // 时长校验（分钟）：提示至少 1 分钟，自动休眠至少 5 分钟且必须大于提示
    const hintMin = Math.max(1, Math.round((formData.idleHintSeconds || 180) / 60))
    const sleepMin = Math.max(5, Math.round((formData.idleSleepSeconds || 600) / 60))
    if (formData.idleHintEnabled && formData.idleSleepEnabled && sleepMin <= hintMin) {
      message.error('自动休眠时间必须大于空闲提示时间')
      return
    }
    formData.idleHintSeconds = hintMin * 60
    formData.idleSleepSeconds = sleepMin * 60

    await formRef.value?.validate()

    // 统一处理：从所有可用音色中查找
    const voiceInfo = allVoices.value.find(v => v.value === formData.voiceName)
    const ttsId = voiceInfo?.ttsId || -1
    
    const submitData: Partial<RoleFormData> & { avatar?: string } = {
      ...formData,
      avatar: avatarUrl.value || '',
      // 将 isDefault 布尔值转换为字符串 '1' 或 '0'
      isDefault: formData.isDefault ? '1' : '0',
      ttsId: ttsId,
      // 识别服务不支持热词时不提交该字段，后端按「本次没改」处理，已配的热词原样保留
      sttHotwords: sttSupportsHotwords(formData.sttId) ? (formData.sttHotwords || '') : undefined,
    }
    for (const field of TUNED_FIELDS) {
      if (formData[field] === tunedBaseline.value[field]) {
        submitData[field] = undefined
      }
    }

    if (editingRoleId.value) {
      submitData.roleId = editingRoleId.value
    }

    // 1. 保存角色信息
    const { ok, data } = await executeSaveRole(
      () => (editingRoleId.value ? updateRole(submitData) : addRole(submitData)),
      { loadingRef: submitLoading },
    )

    if (res.code === 200) {
      const savedRoleId = editingRoleId.value ?? res.data?.roleId

      // 2. 保存工具选择（使用 exclude 方式）
      if (savedRoleId && allMcpTools.value.length > 0) {
        try {
          const excludeTools = allMcpTools.value
            .filter(tool => !selectedToolNames.value.includes(tool.name))
            .map(tool => tool.name)
          
          await updateToolsStatus(savedRoleId, excludeTools)
        } catch (error) {
          console.error('保存工具选择失败:', error)
          message.warning(t('role.mcpSaveFailed'))
        }
      }

      // 3. 保存设备行为配置（唤醒词 / 空闲提示与休眠）
      if (savedRoleId) {
        try {
          await updateRoleDeviceBehavior(savedRoleId, {
            wakeWord: formData.wakeWord,
            wakeWordType: formData.wakeWordType,
            idleHintEnabled: formData.idleHintEnabled,
            idleHintSeconds: formData.idleHintSeconds,
            idleHintText: formData.idleHintText,
            idleSleepEnabled: formData.idleSleepEnabled,
            idleSleepSeconds: formData.idleSleepSeconds,
            sleepGoodbyeText: formData.sleepGoodbyeText
          })
        } catch (error) {
          console.error('保存设备行为配置失败:', error)
          message.warning(t('role.deviceBehaviorSaveFailed'))
        }
      }

      message.success(editingRoleId.value ? t('role.updateRoleSuccess') : t('role.createRoleSuccess'))
      resetForm()
      activeTabKey.value = '1'
      fetchData()
    } else {
      message.error(res.message || t('common.operationFailed'))
    }

    const savedRoleId = editingRoleId.value ?? data?.roleId

    // 2. 保存工具选择（使用 exclude 方式）
    if (savedRoleId && allMcpTools.value.length > 0) {
      try {
        await updateToolsStatus(savedRoleId, buildExcludeTools())
      } catch (error) {
        console.error('保存工具选择失败:', error)
        message.warning(t('role.mcpSaveFailed'))
      }
    }

    message.success(editingRoleId.value ? t('role.updateRoleSuccess') : t('role.createRoleSuccess'))
    resetForm()
    activeTabKey.value = '1'
    fetchData()
  } catch (error: unknown) {
    console.error('提交表单失败:', error)
    if (error && typeof error === 'object' && 'errorFields' in error) {
      message.error(t('role.checkForm'))
    }
  }
}

// 取消编辑
const handleCancel = () => {
  resetForm()
  activeTabKey.value = '1'
}

// 重置表单
const resetForm = () => {
  formRef.value?.resetFields()
  editingRoleId.value = undefined
  savedCustomWakeWord.value = ''
  avatarUrl.value = ''

  // 停止所有音频播放
  stopAllVoicePreview()

  // 新建时使用模板模式并应用默认模板
  promptEditorMode.value = 'template'
  const defaultTemplate = promptTemplates.value.find(t => t.isDefault == 1)
  if (defaultTemplate) {
    selectedTemplateId.value = defaultTemplate.templateId
    formData.roleDesc = defaultTemplate.templateContent
  } else {
    selectedTemplateId.value = undefined
    formData.roleDesc = ''
  }

  // 重置为默认值
  Object.assign(formData, {
    roleName: '',
    avatar: '',
    isDefault: false,
    modelType: 'llm',
    modelId: undefined,
    // 服务端没有本地识别模型时不预选，逼着选一个第三方配置
    sttId: localSttAvailable.value ? -1 : undefined,
    sttHotwords: '',
    voiceName: undefined,
    ttsId: undefined,
    gender: '',
    ttsPitch: 1.0,
    ttsSpeed: 1.0,
    memoryType: 'window',
    wakeWord: '你好小智',
    wakeWordType: 'preset',
    idleHintEnabled: true,
    idleHintSeconds: 180,
    idleHintText: '主人你先忙，我休息一下',
    idleSleepEnabled: true,
    idleSleepSeconds: 600,
    sleepGoodbyeText: '主人再见哟'
  })
  applyTunedDefaults()
}

const { execute: executeRoleDefaults } = useRequest()
const loadRoleDefaults = async () => {
  roleDefaults.value = await executeRoleDefaults(() => getRoleDefaults(), { showError: false })
  // 默认值晚于表单到达：新建状态下补上，编辑状态不动用户正在看的值
  if (!editingRoleId.value) {
    applyTunedDefaults()
  }
}

// 唤醒方式切换：预置词固定「你好小智」，自定义词清空待用户输入
const handleWakeWordTypeChange = (value: 'preset' | 'custom') => {
  if (value === 'preset') {
    // 切到预置词：暂存当前自定义词，输入框显示固定的「你好小智」
    if (formData.wakeWord && formData.wakeWord !== '你好小智') {
      savedCustomWakeWord.value = formData.wakeWord
    }
    formData.wakeWord = '你好小智'
  } else {
    // 切回自定义：恢复之前保存/输入的自定义词
    formData.wakeWord = savedCustomWakeWord.value || ''
  }
}

// 模型类型变化
// 模型选择变化（当前仅支持大模型，无需额外处理）

// 播放音色示例
const handlePlayVoice = async (voiceName?: string) => {
  if (!voiceName) return

  // 统一处理：从所有可用音色中查找
  const voiceInfo = allVoices.value.find(v => v.value === voiceName)
  if (!voiceInfo) {
    message.error(t('role.voiceNotFound'))
    return
  }

  try {
    // 播放态/加载态/缓存都由 useAudioPlayer 处理，同一音色再点一次即停止
    await playAudioFromApi({
      voiceName,
      ttsId: voiceInfo.ttsId || -1,
      provider: voiceInfo.provider,
      audioId: voiceName,
      cacheKey: voiceCacheKey(voiceName),
      ttsPitch: formData.ttsPitch || 1.0,
      ttsSpeed: formData.ttsSpeed || 1.0,
    })
  } catch (error: unknown) {
    console.error('播放音色失败:', error)
    const errorMessage = error instanceof Error ? error.message : t('role.playVoiceFailed')
    message.error(errorMessage)
  }
}

// 提示词模式变化
const handlePromptModeChange = () => {
  if (promptEditorMode.value === 'template') {
    // 切换到模板模式时，如果没有选中模板，则选择默认模板
    if (!selectedTemplateId.value) {
      const defaultTemplate = promptTemplates.value.find(t => t.isDefault == 1)
      if (defaultTemplate) {
        selectedTemplateId.value = defaultTemplate.templateId
        formData.roleDesc = defaultTemplate.templateContent
      }
    } else {
      // 如果已选中模板，应用该模板
      const template = promptTemplates.value.find(t => t.templateId === selectedTemplateId.value)
      if (template) {
        formData.roleDesc = template.templateContent
      }
    }
  }
}

// 模板选择变化
const handleTemplateChange = (templateId: number) => {
  const template = promptTemplates.value.find(t => t.templateId === templateId)
  if (template) {
    formData.roleDesc = template.templateContent
  }
}

// 跳转到模板管理
const goToTemplateManager = () => {
  router.push(ROUTES.TEMPLATE)
}

// 处理VAD折叠面板变化
const handleVadCollapseChange = (activeKeys: string | string[]) => {
  const keys = Array.isArray(activeKeys) ? activeKeys : [activeKeys]
  if (keys.includes('vad') && pendingVadValues.value) {
    nextTick(() => {
      Object.assign(formData, pendingVadValues.value)
      pendingVadValues.value = null
    })
  }
}

// 处理模型折叠面板变化
const handleModelCollapseChange = (activeKeys: string | string[]) => {
  const keys = Array.isArray(activeKeys) ? activeKeys : [activeKeys]
  if (keys.includes('advanced') && pendingModelValues.value) {
    nextTick(() => {
      Object.assign(formData, pendingModelValues.value)
      pendingModelValues.value = null
    })
  }
}

// 处理TTS折叠面板变化
const handleTtsCollapseChange = (activeKeys: string | string[]) => {
  const keys = Array.isArray(activeKeys) ? activeKeys : [activeKeys]
  if (keys.includes('tts') && pendingTtsValues.value) {
    nextTick(() => {
      Object.assign(formData, pendingTtsValues.value)
      pendingTtsValues.value = null
    })
  }
}

// 加载所有 MCP 工具
const loadAllMcpTools = async () => {
  try {
    mcpToolsLoading.value = true
    
    const isEditMode = !!editingRoleId.value
    
    const [systemRes, disabledRes] = await Promise.all([
      getSystemGlobalTools(),
      getDisabledTools(isEditMode ? editingRoleId.value! : 0)
    ])

    const tools: McpToolItem[] = []

    // 处理系统全局工具
    if (systemRes.code === 200 && systemRes.data && Array.isArray(systemRes.data)) {
      systemRes.data.forEach((tool: { name: string; label?: string; description: string }) => {
        tools.push({
          name: tool.name,
          label: tool.label || '',
          description: tool.description || '',
          inputSchema: '',
          inputSchemaData: [],
          enabled: true,
          source: 'system'
        })
      })
    }

    allMcpTools.value = tools

    // 处理禁用状态
    if (disabledRes.code === 200 && disabledRes.data) {
      const data = disabledRes.data as { globalDisabled?: string[]; roleDisabled?: string[] }
      globalDisabledTools.value = data.globalDisabled || []
      const roleDisabled = isEditMode ? (data.roleDisabled || []) : []
      
      selectedToolNames.value = tools
        .filter(tool => !roleDisabled.includes(tool.name) && !globalDisabledTools.value.includes(tool.name))
        .map(tool => tool.name)
    } else {
      selectedToolNames.value = tools.map(tool => tool.name)
    }

  } catch (error) {
    console.error('加载 MCP 工具失败:', error)
    message.error(t('role.mcpLoadToolsFailed'))
  } finally {
    mcpToolsLoading.value = false
  }
}

// 获取所有可用工具
const availableTools = computed(() => {
  return allMcpTools.value.filter(tool => !globalDisabledTools.value.includes(tool.name))
})

// 工具搜索过滤
const filterToolOption = (input: string, option: any) => {
  const keyword = (input || '').toLowerCase()
  const text = [option?.value, option?.label].filter(Boolean).join(' ').toLowerCase()
  return text.includes(keyword)
}

// 格式化工具名称显示（去掉前缀）
// 工具名 → 中文能力名（运行期没有 label 时的兜底）
const TOOL_LABELS: Record<string, string> = {
  play_music: '本地音乐播放',
  get_playlist: '获取歌单',
  change_role: '切换角色',
  new_chat: '开启新对话',
  exit_session: '退出会话',
  play_huiben: '播放绘本',
  update_eink: '更新墨水屏'
}

const formatToolName = (toolName: string): string => {
  const key = toolName
    .replace(/^func_/, '')
    .replace(/^XiaoZhi_MCP_Client_/, '')
  return TOOL_LABELS[key] || key
}

// 头像上传前检查
const beforeAvatarUpload: UploadProps['beforeUpload'] = (file) => {
  const isImage = file.type.startsWith('image/')
  const isLt2M = file.size / 1024 / 1024 < 2

  if (!isImage) {
    message.error(t('common.onlyImageFiles'))
    return false
  }
  if (!isLt2M) {
    message.error(t('common.imageSizeLimit'))
    return false
  }

  avatarLoading.value = true
  uploadAvatarFile(file)
    .then(url => {
      avatarUrl.value = url
      avatarLoading.value = false
    })
    .catch(error => {
      message.error(t('common.avatarUploadFailed') + error)
      avatarLoading.value = false
    })

  return false
}

// 上传头像文件
const uploadAvatarFile = async (file: File): Promise<string> => {
  return await uploadFile(file, 'avatar') as string
}

// 移除头像
const removeAvatar = () => {
  avatarUrl.value = ''
}

// 获取头像URL
const getAvatar = (avatar?: string) => {
  return getAvatarUrl(avatar)
}


// 获取音色显示名称
const getVoiceDisplayName = (record: Role) => {
  if (!record.voiceName) return ''
  return voiceLabelMap.value.get(record.voiceName) || record.voiceName
}

// 列表加载失败提示。业务码失败交回的是响应体，静默保留原列表；只有传输层异常才提示，
// 切页取消的不提示，与 request.ts 拦截器共用 message key，避免同一次失败叠两条
const notifyLoadFailed = (error: unknown, messageKey: string) => {
  if (!(error instanceof Error) || shouldIgnoreRequestError(error)) return
  message.error({ content: t(messageKey), key: 'request-error' })
}

// 加载提示词模板
const loadTemplates = async () => {
  await executeTemplates(() => queryTemplates({ pageNo: 1, pageSize: 1000 }), {
    showError: false,
    // data 为空时保留原列表，不能让 undefined 盖掉
    onSuccess: (data) => {
      promptTemplates.value = data?.list ?? promptTemplates.value
    },
    onError: (error) => notifyLoadFailed(error, 'role.loadTemplateFailed'),
  })
}

// 列表每行都要查音色/模型/识别引擎，先建索引，避免模板里逐行做线性查找
const voiceLabelMap = computed(() => {
  const map = new Map<string, string>()
  allVoices.value.forEach(voice => {
    if (voice.value) map.set(voice.value, voice.label || voice.value)
  })
  return map
})

const modelOptionMap = computed(() => {
  const map = new Map<number, ModelOption>()
  allModels.value.forEach(model => map.set(model.value, model))
  return map
})

const sttLabelMap = computed(() => {
  const map = new Map<number, string>()
  sttOptions.value.forEach(stt => map.set(stt.value, stt.label))
  return map
})

// 列表行用：按 id 取模型信息
const getRowModelInfo = (modelId?: number | null) => {
  return modelId ? modelOptionMap.value.get(modelId) : undefined
}

// 列表行用：按 id 取语音识别名称
const getSttLabel = (sttId?: number | null) => {
  return (sttId == null ? undefined : sttLabelMap.value.get(sttId)) || t('common.unknown')
}

// 提供商选项
const providerOptions = computed(() => {
  const providers = new Set<string>()
  allVoices.value.forEach(v => {
    if (v.provider) providers.add(v.provider)
  })
  const items = Array.from(providers).map(p => ({ label: formatProviderName(p), value: p }))
  // prepend All option (empty value means all)
  return [{ label: t('common.all'), value: '' }, ...items]
})

// 根据提供商过滤音色选项
const filteredVoices = computed(() => {
  const list = allVoices.value
  return selectedProvider.value ? list.filter(v => v.provider === selectedProvider.value) : list
})

// 提供商切换：切换后清空已选音色
const handleProviderChange = () => {
  formData.voiceName = undefined
}

// 初始化：并行加载所有数据（非阻塞式）
Promise.all([
  loadRoleDefaults(),
  loadAllModels(),
  loadAllVoices(),
  loadSttOptions(),
  loadTemplates(),
  fetchData()
])

</script>

<template>
  <div class="role-view">
    <!-- 查询表单 -->
    <a-card :bordered="false" style="margin-bottom: 16px" class="search-card">
      <a-form layout="horizontal" :colon="false">
        <a-row :gutter="16">
          <a-col :xl="8" :lg="12" :xs="24">
            <a-form-item :label="t('role.roleName')">
              <a-input
                v-model:value="searchForm.roleName"
                :placeholder="t('role.enterRoleName')"
                allow-clear
                @input="debouncedSearch"
              />
            </a-form-item>
          </a-col>
        </a-row>
      </a-form>
    </a-card>

    <!-- 主内容 -->
    <a-card :bordered="false" :body-style="{ padding: '0 24px 24px 24px' }">
      <a-tabs
        v-model:active-key="activeTabKey"
        @change="handleTabChange"
      >
        <!-- 角色列表 -->
        <a-tab-pane key="1" :tab="t('role.roleList')">
          <a-table
            class="ellipsis-table"
            row-key="roleId"
            :columns="columns"
            :data-source="roleList"
            :loading="loading"
            :pagination="pagination"
            :scroll="{ x: 1000 }"
            size="middle"
            @change="onTableChange"
          >
            <template #emptyText>
              <TableEmptyState :error="loadError" @retry="retryLoad" />
            </template>

            <!-- 头像 -->
            <template #bodyCell="{ column, record }">
              <template v-if="column.dataIndex === 'avatar'">
                <a-avatar :src="getAvatar(record.avatar)" icon="user" :size="40" />
              </template>

              <!-- 角色名称 -->
              <template v-else-if="column.dataIndex === 'roleName'">
                <a-tooltip :title="record.roleName" placement="top">
                  <span class="ellipsis-text">{{ record.roleName }}</span>
                </a-tooltip>
              </template>

              <!-- 角色描述 -->
              <template v-else-if="column.dataIndex === 'roleDesc'">
                <a-tooltip :title="record.roleDesc" :mouse-enter-delay="0.5" placement="topLeft">
                  <span v-if="record.roleDesc" class="ellipsis-text">{{ record.roleDesc }}</span>
                  <span v-else>-</span>
                </a-tooltip>
              </template>

              <!-- 音色 -->
              <template v-else-if="column.dataIndex === 'voiceName'">
                <a-tooltip 
                  :title="getVoiceDisplayName(record)"
                  placement="top"
                >
                  <span v-if="record.voiceName" class="ellipsis-text">
                    {{ getVoiceDisplayName(record) }}
                  </span>
                  <span v-else>-</span>
                </a-tooltip>
              </template>

              <!-- 模型 -->
              <template v-else-if="column.dataIndex === 'modelName'">
                <a-tooltip 
                  :title="getRowModelInfo(record.modelId)?.desc || (getRowModelInfo(record.modelId)?.label || record.modelName || t('role.unknownModel'))"
                  :mouse-enter-delay="0.5"
                  placement="top"
                >
                  <span v-if="record.modelId" class="ellipsis-text">
                    {{ getRowModelInfo(record.modelId)?.label || record.modelName || t('role.unknownModel') }}
                  </span>
                  <span v-else>-</span>
                </a-tooltip>
              </template>

              <!-- 语音识别 -->
              <template v-else-if="column.dataIndex === 'sttName'">
                <a-tooltip
                  :title="record.sttId === -1 || record.sttId === null ? localSttLabel : getSttLabel(record.sttId)"
                  placement="top"
                >
                  <span v-if="record.sttId === -1 || record.sttId === null" class="ellipsis-text">
                    {{ localSttLabel }}
                  </span>
                  <span v-else class="ellipsis-text">
                    {{ getSttLabel(record.sttId) }}
                  </span>
                </a-tooltip>
              </template>

              <!-- 默认状态 -->
              <template v-else-if="column.dataIndex === 'isDefault'">
                <a-tag v-if="record.isDefault == 1" color="green">{{ t('common.default') }}</a-tag>
                <span v-else>-</span>
              </template>

              <!-- 操作 -->
              <template v-else-if="column.dataIndex === 'operation'">
                <TableActionButtons
                  :record="record"
                  permission-prefix="system:role"
                  show-edit
                  show-set-default
                  show-delete
                  :is-default="record.isDefault == 1"
                  :delete-title="t('role.confirmDeleteRole')"
                  @edit="() => handleEdit(record)"
                  @set-default="() => handleSetDefault(record.roleId)"
                  @delete="() => handleDelete(record)"
                >
                  <template #actions>
                    <a-button
                      v-permission="'system:role:memory'"
                      type="link"
                      size="small"
                      class="table-action-link"
                      @click="() => navigateToMemory({ roleId: record.roleId })"
                    >
                      {{ t('role.memory') }}
                    </a-button>
                  </template>
                </TableActionButtons>
              </template>
            </template>
          </a-table>
        </a-tab-pane>

        <!-- 创建/编辑角色 -->
        <a-tab-pane
          key="2"
          :tab="editingRoleId ? t('role.updateRole') : t('role.createRole')"
          v-if="userStore.hasPermission(editingRoleId ? 'system:role:update' : 'system:role:create')"
        >
          <a-form
            ref="formRef"
            :model="formData"
            layout="horizontal"
            :colon="false"
            @finish="handleSubmit"
            :hideRequiredMark="true"
          >
            <!-- 基本信息 -->
            <a-row :gutter="20">
              <a-col :xl="8" :lg="12" :xs="24">
                <a-form-item :label="t('common.avatar')">
                  <div class="avatar-uploader-wrapper">
                    <a-upload
                      name="file"
                      :show-upload-list="false"
                      :before-upload="beforeAvatarUpload"
                      :accept="avatarAccept"
                      class="avatar-uploader"
                    >
                      <div class="avatar-content">
                        <a-avatar
                          v-if="avatarUrl"
                          :size="128"
                          :src="getAvatar(avatarUrl)"
                          icon="user"
                        />
                        <div v-else class="avatar-placeholder">
                          <UserOutlined />
                          <p>{{ t('common.clickToUpload') }}</p>
                        </div>

                        <div class="avatar-hover-mask">
                          <LoadingOutlined v-if="avatarLoading" />
                          <CameraOutlined v-else />
                          <p>{{ avatarUrl ? t('common.changeAvatar') : t('common.uploadAvatar') }}</p>
                        </div>
                      </div>
                    </a-upload>

                    <a-button
                      v-if="avatarUrl"
                      type="primary"
                      danger
                      size="small"
                      @click.stop="removeAvatar"
                      class="avatar-remove-btn"
                    >
                      <DeleteOutlined /> {{ t('common.removeAvatar') }}
                    </a-button>

                    <div class="avatar-tip">
                      {{ t('common.avatarTip') }}
                    </div>
                  </div>
                </a-form-item>
              </a-col>
              <a-col :span="24"></a-col>

              <a-col :xl="8" :lg="12" :xs="24">
                <a-form-item
                  :label="t('role.roleName')"
                  name="roleName"
                  :rules="[{ required: true, message: t('role.enterRoleName') }]"
                >
                  <a-input
                    v-model:value="formData.roleName"
                    :placeholder="t('role.enterRoleName')"
                  />
                </a-form-item>
              </a-col>

              <a-col :span="24">
                <a-form-item v-permission="'system:role:update'" :label="t('role.setAsDefaultRole')">
                  <a-switch v-model:checked="formData.isDefault" />
                  <span style="margin-left: 8px; color: var(--ant-color-text-tertiary)">
                    {{ t('role.defaultRoleTip') }}
                  </span>
                </a-form-item>
              </a-col>
            </a-row>

            <!-- 会话设置 -->
            <a-divider orientation="left">{{ t('role.sessionSettings') }}</a-divider>

            <a-row :gutter="20">
              <a-col :span="24">
                <a-form-item :label="t('role.inactiveAutoEnd')">
                  <a-switch v-model:checked="inactiveTimeoutEnabled" />
                  <span style="margin-left: 8px; color: var(--ant-color-text-tertiary)">
                    {{ t('role.inactiveAutoEndTip') }}
                  </span>
                </a-form-item>
              </a-col>

              <a-col :xl="8" :lg="12" :xs="24">
                <a-form-item
                  :label="t('role.inactiveDuration')"
                  name="inactiveTimeoutSeconds"
                  :rules="inactiveTimeoutEnabled ? [{ type: 'number', min: 10, max: 3600, message: t('role.inactiveDurationRange') }] : []"
                >
                  <a-input-number
                    v-model:value="formData.inactiveTimeoutSeconds"
                    :disabled="!inactiveTimeoutEnabled"
                    :min="10"
                    :max="3600"
                    :step="10"
                    style="width: 100%"
                  >
                    <template #addonAfter>{{ t('role.seconds') }}</template>
                  </a-input-number>
                </a-form-item>
              </a-col>
            </a-row>

            <!-- 对话模型设置 -->
            <a-divider orientation="left">{{ t('role.conversationModelSettings') }}</a-divider>

            <a-row :gutter="20">
              <a-col :xl="8" :lg="12" :xs="24">
                <a-form-item
                  :label="t('role.model')"
                  name="modelId"
                  :rules="[{ required: true, message: t('role.selectModel') }]"
                >
                  <a-select
                    v-model:value="formData.modelId"
                    :placeholder="t('role.selectModel')"
                    :loading="modelLoading"
                    show-search
                    :filter-option="(input: string, option: { label: string; value: number }) => 
                      option.label.toLowerCase().includes(input.toLowerCase())
                    "
                  >
                    <a-select-option
                      v-for="model in allModels.filter(m => m.type === formData.modelType)"
                      :key="model.value"
                      :value="model.value"
                      :label="model.label"
                    >
                      {{ model.label }}
                    </a-select-option>
                  </a-select>
                </a-form-item>
              </a-col>
            </a-row>

            <!-- 对话模型高级设置 -->
            <a-collapse
              v-model:active-key="modelAdvancedVisible"
              :bordered="false"
              style="background: transparent; margin-bottom: 24px"
            >
              <a-collapse-panel :header="t('role.conversationModelAdvanced')" key="advanced">
                <a-row :gutter="16">
                  <a-col :xl="8" :lg="12" :xs="24">
                    <a-form-item
                      :label="t('role.temperature')"
                      name="temperature"
                      :label-col="{ span: 10 }"
                      :wrapper-col="{ span: 14 }"
                    >
                      <a-tooltip placement="top">
                        <template #title>
                          <div v-html="t('role.temperatureTip').replace(/\n/g, '<br>')"></div>
                        </template>
                        <a-input-number
                          v-model:value="formData.temperature"
                          :min="0"
                          :max="2"
                          :step="0.1"
                          style="width: 100%"
                        />
                      </a-tooltip>
                    </a-form-item>
                  </a-col>

                  <a-col :xl="8" :lg="12" :xs="24">
                    <a-form-item
                      :label="t('role.topP')"
                      name="topP"
                      :label-col="{ span: 10 }"
                      :wrapper-col="{ span: 14 }"
                    >
                      <a-tooltip placement="top">
                        <template #title>
                          <div v-html="t('role.topPTip').replace(/\n/g, '<br>')"></div>
                        </template>
                        <a-input-number
                          v-model:value="formData.topP"
                          :min="0"
                          :max="1"
                          :step="0.05"
                          style="width: 100%"
                        />
                      </a-tooltip>
                    </a-form-item>
                  </a-col>
                </a-row>
              </a-collapse-panel>
            </a-collapse>

            <!-- 语音识别设置 -->
            <a-divider orientation="left">{{ t('role.speechRecognitionSettings') }}</a-divider>

            <a-row :gutter="20">
              <a-col :xl="8" :lg="12" :xs="24">
                <a-form-item
                  :label="t('role.speechRecognition')"
                  name="sttId"
                  :rules="[{ required: true, message: t('role.selectSpeechRecognition') }]"
                >
                  <a-select
                    v-model:value="formData.sttId"
                    :placeholder="t('role.selectSpeechRecognition')"
                    :loading="sttLoading"
                  >
                    <a-select-option
                      v-for="stt in sttOptions"
                      :key="stt.value"
                      :value="stt.value"
                    >
                      {{ stt.label }}
                    </a-select-option>
                  </a-select>
                </a-form-item>
              </a-col>
              <a-col v-if="sttSupportsHotwords(formData.sttId)" :xl="16" :lg="12" :xs="24">
                <a-form-item
                  :label="t('role.sttHotwords')"
                  name="sttHotwords"
                  :extra="t('role.sttHotwordsTip')"
                >
                  <a-textarea
                    v-model:value="formData.sttHotwords"
                    :placeholder="t('role.sttHotwordsPlaceholder')"
                    :auto-size="{ minRows: 3, maxRows: 8 }"
                    :maxlength="4000"
                  />
                </a-form-item>
              </a-col>
            </a-row>

            <!-- VAD高级设置 -->
            <a-collapse
              v-model:active-key="vadAdvancedVisible"
              :bordered="false"
              style="background: transparent; margin-bottom: 24px"
            >
              <a-collapse-panel :header="t('role.speechRecognitionAdvanced')" key="vad">
                <a-row :gutter="16">
                  <a-col :xl="6" :lg="12" :xs="24">
                    <a-form-item
                      :label="t('role.speechThreshold')"
                      name="vadSpeechTh"
                      :label-col="{ span: 10 }"
                      :wrapper-col="{ span: 14 }"
                    >
                      <a-input-number
                        v-model:value="formData.vadSpeechTh"
                        :min="0"
                        :max="1"
                        :step="0.1"
                        style="width: 100%"
                      />
                    </a-form-item>
                  </a-col>

                  <a-col :xl="6" :lg="12" :xs="24">
                    <a-form-item
                      :label="t('role.silenceThreshold')"
                      name="vadSilenceTh"
                      :label-col="{ span: 10 }"
                      :wrapper-col="{ span: 14 }"
                    >
                      <a-input-number
                        v-model:value="formData.vadSilenceTh"
                        :min="0"
                        :max="1"
                        :step="0.1"
                        style="width: 100%"
                      />
                    </a-form-item>
                  </a-col>

                  <a-col :xl="6" :lg="12" :xs="24">
                    <a-form-item
                      :label="t('role.energyThreshold')"
                      name="vadEnergyTh"
                      :label-col="{ span: 10 }"
                      :wrapper-col="{ span: 14 }"
                    >
                      <a-input-number
                        v-model:value="formData.vadEnergyTh"
                        :min="0"
                        :max="1"
                        :step="0.01"
                        style="width: 100%"
                      />
                    </a-form-item>
                  </a-col>

                  <a-col :xl="6" :lg="12" :xs="24">
                    <a-form-item
                      :label="t('role.silenceDuration')"
                      name="vadSilenceMs"
                      :label-col="{ span: 10 }"
                      :wrapper-col="{ span: 14 }"
                    >
                      <a-input-number
                        v-model:value="formData.vadSilenceMs"
                        :min="0"
                        :max="5000"
                        :step="100"
                        style="width: 100%"
                      />
                    </a-form-item>
                  </a-col>
                </a-row>
              </a-collapse-panel>
            </a-collapse>

            <!-- 语音合成设置 -->
            <a-divider orientation="left">{{ t('role.voiceSynthesisSettings') }}</a-divider>

            <!-- 音色选择 -->
            <a-row :gutter="20">
              <a-col :xl="6" :lg="8" :xs="24">
                <a-form-item>
                  <a-select
                    v-model:value="selectedProvider"
                    :placeholder="t('role.selectProvider')"
                    :loading="voiceLoading"
                    @change="handleProviderChange"
                  >
                    <a-select-option
                      v-for="p in providerOptions"
                      :key="p.value"
                      :value="p.value"
                      :label="p.label"
                    >
                      {{ p.label }}
                    </a-select-option>
                  </a-select>
                </a-form-item>
              </a-col>
              <a-col :xl="8" :lg="12" :xs="24">
                <a-form-item
                  :label="t('role.voiceName')"
                  name="voiceName"
                  :rules="[{ required: true, message: t('role.selectVoice') }]"
                >
                  <a-select
                    v-model:value="formData.voiceName"
                    :placeholder="t('role.selectVoice')"
                    :loading="voiceLoading"
                    show-search
                    :filter-option="(input: string, option: { label: string; value: string }) => 
                      option.label.toLowerCase().includes(input.toLowerCase())
                    "
                  >
                    <a-select-option
                      v-for="voice in filteredVoices"
                      :key="voice.value"
                      :value="voice.value"
                      :label="voice.label"
                    >
                      <div style="display: flex; align-items: center; justify-content: space-between;">
                        <a-tag color="blue" v-if="voice.model">{{ voice.model }}</a-tag>
                        <span>{{ voice.label }}</span>
                        <a-button
                          v-permission="VOICE_PREVIEW_PERMISSIONS"
                          type="text"
                          size="small"
                          :loading="loadingVoiceId === voice.value"
                          @click.stop="handlePlayVoice(voice.value)"
                          style="margin-left: 8px; padding: 0 4px;"
                        >
                          <template #icon>
                            <LoadingOutlined v-if="loadingVoiceId === voice.value" />
                            <PauseCircleOutlined v-else-if="playingVoiceId === voice.value" />
                            <SoundOutlined v-else />
                          </template>
                        </a-button>
                      </div>
                    </a-select-option>
                  </a-select>
                </a-form-item>
              </a-col>
            </a-row>

            <!-- 语音合成高级设置 -->
            <a-collapse
              v-model:active-key="ttsAdvancedVisible"
              :bordered="false"
              style="background: transparent; margin-bottom: 24px"
            >
              <a-collapse-panel :header="t('role.voiceSynthesisAdvanced')" key="tts">
                <a-row :gutter="16">
                  <a-col :xl="8" :lg="12" :xs="24">
                    <a-form-item
                      :label="t('role.voiceSpeed')"
                      name="ttsSpeed"
                      :label-col="{ span: 10 }"
                      :wrapper-col="{ span: 14 }"
                    >
                      <a-tooltip placement="top">
                        <template #title>
                          {{ t('role.voiceSpeedTip') }}
                        </template>
                        <a-slider
                          v-model:value="formData.ttsSpeed"
                          :min="0.5"
                          :max="2.0"
                          :step="0.1"
                          :marks="{ 0.5: '0.5', 1.0: '1.0', 2.0: '2.0' }"
                        />
                      </a-tooltip>
                    </a-form-item>
                  </a-col>

                  <a-col :xl="8" :lg="12" :xs="24">
                    <a-form-item
                      :label="t('role.voicePitch')"
                      name="ttsPitch"
                      :label-col="{ span: 10 }"
                      :wrapper-col="{ span: 14 }"
                    >
                      <a-tooltip placement="top">
                        <template #title>
                          {{ t('role.voicePitchTip') }}
                        </template>
                        <a-slider
                          v-model:value="formData.ttsPitch"
                          :min="0.5"
                          :max="2.0"
                          :step="0.1"
                          :marks="{ 0.5: '0.5', 1.0: '1.0', 2.0: '2.0' }"
                        />
                      </a-tooltip>
                    </a-form-item>
                  </a-col>
                </a-row>
              </a-collapse-panel>
            </a-collapse>

            <div v-permission="'system:role:mcp-tools'">
              <!-- MCP 工具设置 -->
              <a-divider orientation="left">{{ t('role.mcpTools') }}</a-divider>
              <a-row :gutter="20">
                <a-col :xl="8" :lg="12" :xs="24">
                  <a-form-item :label="t('role.mcpTools')">
                    <a-select
                      v-model:value="selectedToolNames"
                      mode="multiple"
                      :placeholder="t('role.mcpSelectTools')"
                      :loading="mcpToolsLoading"
                      :max-tag-count="10"
                      :maxTagTextLength="10"
                      show-search
                      :filter-option="filterToolOption"
                      allow-clear
                    >
                      <a-select-option
                        v-for="tool in availableTools"
                        :key="tool.name"
                        :value="tool.name"
                        :label="tool.label || formatToolName(tool.name)"
                      >
                        <a-tooltip :title="tool.description" placement="right">
                          <span>
                            {{ tool.label || formatToolName(tool.name) }}
                            <span style="margin-left: 8px; color: var(--ant-color-text-tertiary); font-size: 12px">
                              {{ tool.name }}
                            </span>
                          </span>
                        </a-tooltip>
                      </a-select-option>
                    </a-select>
                  </a-form-item>
                </a-col>
              </a-row>
            </div>

            <!-- 设备行为：唤醒词 / 空闲提示与自动休眠 -->
            <a-divider orientation="left">{{ t('role.deviceBehavior') }}</a-divider>

            <a-row :gutter="20">
              <a-col :xl="8" :lg="12" :xs="24">
                <a-form-item :label="t('role.wakeWordType')">
                  <a-select v-model:value="formData.wakeWordType" @change="handleWakeWordTypeChange">
                    <a-select-option value="preset">{{ t('role.wakeWordTypePreset') }}</a-select-option>
                    <a-select-option value="custom">{{ t('role.wakeWordTypeCustom') }}</a-select-option>
                  </a-select>
                  <div style="margin-top: 8px; color: var(--ant-color-text-tertiary); font-size: 12px">
                    {{ t('role.wakeWordTypeTip') }}
                  </div>
                </a-form-item>
              </a-col>
              <a-col :xl="8" :lg="12" :xs="24">
                <a-form-item :label="t('role.wakeWord')">
                  <a-input
                    v-model:value="formData.wakeWord"
                    :placeholder="t('role.wakeWordPlaceholder')"
                    :disabled="formData.wakeWordType !== 'custom'"
                    :maxlength="4"
                    allow-clear
                  />
                  <div style="margin-top: 8px; color: var(--ant-color-text-tertiary); font-size: 12px">
                    {{ t('role.wakeWordTip') }}
                  </div>
                </a-form-item>
              </a-col>
            </a-row>

            <a-row :gutter="20">
              <a-col :xl="8" :lg="12" :xs="24">
                <a-form-item :label="t('role.idleHintEnabled')">
                  <a-switch v-model:checked="formData.idleHintEnabled" />
                </a-form-item>
              </a-col>
              <a-col :xl="8" :lg="12" :xs="24">
                <a-form-item :label="t('role.idleHintSeconds')">
                  <a-input-number
                    v-model:value="idleHintMinutes"
                    :min="1"
                    :max="60"
                    :step="1"
                    :disabled="!formData.idleHintEnabled"
                    addon-after="分钟"
                    style="width: 100%"
                  />
                </a-form-item>
              </a-col>
              <a-col :xl="8" :lg="12" :xs="24">
                <a-form-item :label="t('role.idleHintText')">
                  <a-input
                    v-model:value="formData.idleHintText"
                    :disabled="!formData.idleHintEnabled"
                    :maxlength="100"
                  />
                </a-form-item>
              </a-col>
            </a-row>

            <a-row :gutter="20">
              <a-col :xl="8" :lg="12" :xs="24">
                <a-form-item :label="t('role.idleSleepEnabled')">
                  <a-switch v-model:checked="formData.idleSleepEnabled" />
                </a-form-item>
              </a-col>
              <a-col :xl="8" :lg="12" :xs="24">
                <a-form-item :label="t('role.idleSleepSeconds')">
                  <a-input-number
                    v-model:value="idleSleepMinutes"
                    :min="5"
                    :max="180"
                    :step="1"
                    :disabled="!formData.idleSleepEnabled"
                    addon-after="分钟"
                    style="width: 100%"
                  />
                </a-form-item>
              </a-col>
              <a-col :xl="8" :lg="12" :xs="24">
                <a-form-item :label="t('role.sleepGoodbyeText')">
                  <a-input
                    v-model:value="formData.sleepGoodbyeText"
                    :disabled="!formData.idleSleepEnabled"
                    :maxlength="100"
                  />
                </a-form-item>
              </a-col>
            </a-row>

            <div style="margin-bottom: 16px; color: var(--ant-color-text-tertiary); font-size: 12px">
              {{ t('role.deviceBehaviorTip') }}
            </div>

            <!-- 角色提示词 -->
            <a-divider orientation="left">{{ t('role.rolePrompt') }}</a-divider>

            <!-- 提示词编辑 -->
            <div>
              <div style="margin-bottom: 16px; display: flex; justify-content: space-between; align-items: center">
                <a-space>
                  <a-radio-group
                    v-model:value="promptEditorMode"
                    button-style="solid"
                    @change="handlePromptModeChange"
                  >
                    <a-radio-button value="template">{{ t('role.useTemplate') }}</a-radio-button>
                    <a-radio-button value="custom">{{ t('role.custom') }}</a-radio-button>
                  </a-radio-group>

                  <template v-if="promptEditorMode === 'template'">
                    <a-select
                      v-model:value="selectedTemplateId"
                      style="width: 200px"
                      :placeholder="t('role.selectTemplate')"
                      :loading="templatesLoading"
                      @change="handleTemplateChange"
                    >
                      <a-select-option
                        v-for="template in promptTemplates"
                        :key="template.templateId"
                        :value="template.templateId"
                      >
                        {{ template.templateName }}
                        <a-tag v-if="template.isDefault == 1" color="green" size="small">
                          {{ t('common.default') }}
                        </a-tag>
                      </a-select-option>
                    </a-select>
                  </template>
                </a-space>

                <a-button type="primary" @click="goToTemplateManager">
                  <SnippetsOutlined /> {{ t('role.templateManagement') }}
                </a-button>
              </div>
            </div>

            <!-- 提示词输入 -->
            <a-form-item name="roleDesc">
              <a-textarea
                v-model:value="formData.roleDesc"
                :rows="10"
                :placeholder="t('role.enterRolePrompt')"
              />
            </a-form-item>

            <!-- 表单操作按钮 -->
            <a-form-item>
              <a-button
                v-permission="editingRoleId ? 'system:role:update' : 'system:role:create'"
                type="primary"
                html-type="submit"
                :loading="submitLoading"
              >
                {{ editingRoleId ? t('role.updateRole') : t('role.createRole') }}
              </a-button>
              <a-button style="margin-left: 8px" @click="handleCancel">
                {{ t('role.cancel') }}
              </a-button>
            </a-form-item>
          </a-form>
        </a-tab-pane>
      </a-tabs>
    </a-card>

    <!-- 回到顶部 -->
    <a-back-top />
  </div>
</template>

<style scoped lang="scss">
.role-view {
  padding: 24px;
}

// 头像上传样式
.avatar-uploader-wrapper {
  display: flex;
  flex-direction: column;
  align-items: center;
}

.avatar-uploader {
  cursor: pointer;
}

.avatar-content {
  position: relative;
  width: 128px;
  height: 128px;
  border-radius: 64px;
  background-color: var(--ant-color-fill-quaternary);
  border: 1px dashed var(--ant-color-border);
  overflow: hidden;
  transition: all 0.3s;
}

.avatar-content:hover {
  border-color: var(--ant-color-primary);
}

.avatar-placeholder {
  display: flex;
  flex-direction: column;
  justify-content: center;
  align-items: center;
  height: 100%;
  color: var(--ant-color-text-tertiary);

  .anticon {
    font-size: 32px;
    margin-bottom: 8px;
  }

  p {
    margin: 0;
  }
}

.avatar-hover-mask {
  position: absolute;
  top: 0;
  left: 0;
  width: 100%;
  height: 100%;
  background-color: rgba(0, 0, 0, 0.5);
  display: flex;
  flex-direction: column;
  justify-content: center;
  align-items: center;
  color: white;
  opacity: 0;
  transition: opacity 0.3s;

  .anticon {
    font-size: 24px;
    margin-bottom: 8px;
  }

  p {
    margin: 0;
  }
}

.avatar-content:hover .avatar-hover-mask {
  opacity: 1;
}

.avatar-remove-btn {
  margin-top: 8px;
}

.avatar-tip {
  margin-top: 8px;
  color: var(--ant-color-text-tertiary);
  font-size: 12px;
}

// 折叠面板样式
:deep(.ant-collapse) {
  background: transparent;
}

:deep(.ant-collapse-borderless > .ant-collapse-item) {
  border-bottom: 1px dashed var(--ant-color-border);
}

:deep(.ant-collapse-borderless > .ant-collapse-item:last-child) {
  border-bottom: none;
}

// 折叠面板标题颜色（适配深色模式）
:deep(.ant-collapse-header) {
  color: var(--ant-color-text) !important;
}

// 使用 Ant Design 变量，无需特殊处理

// 表格文字省略样式
.ellipsis-text {
  display: inline-block;
  width: 100%;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

// 表格单元格样式
:deep(.ant-table) {
  .ant-table-tbody > tr > td {
    max-width: 0;
  }
}

:deep(.ant-select-selection-item-content) {
  max-width: 100px; // 设置最大宽度
}

</style>
