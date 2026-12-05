<template>
  <a-card :bordered="false" title="角色设备行为">
    <a-form layout="vertical" style="max-width: 720px">
      <a-form-item label="角色">
        <a-select
          v-model:value="roleId"
          placeholder="选择要配置的角色"
          :options="roleOptions"
          style="width: 100%"
          @change="loadConfig"
        />
      </a-form-item>

      <a-form-item label="唤醒方式">
        <a-radio-group v-model:value="wakeWordType">
          <a-radio value="preset">预置词（WakeNet，识别更稳）</a-radio>
          <a-radio value="custom">自定义词（MultiNet，可改词）</a-radio>
        </a-radio-group>
        <div style="color: #999; font-size: 12px; margin-top: 4px">
          预置词固定为「你好小智」；自定义词必须 4 个汉字（建议叠词，如「小达小达」）
        </div>
      </a-form-item>

      <a-form-item label="唤醒词">
        <a-input
          v-model:value="wakeWord"
          :disabled="wakeWordType === 'preset'"
          :maxlength="4"
          placeholder="4 个汉字"
          style="width: 240px"
        />
      </a-form-item>

      <a-divider orientation="left">空闲提示（对话中离开 → 提示后回待机）</a-divider>

      <a-form-item label="启用空闲提示">
        <a-switch v-model:checked="idleHintEnabled" />
      </a-form-item>
      <a-form-item label="提示时间（分钟）">
        <a-input-number v-model:value="idleHintMinutes" :min="1" :max="60" :step="1" :disabled="!idleHintEnabled" addon-after="分钟" />
      </a-form-item>
      <a-form-item label="提示文案">
        <a-input v-model:value="idleHintText" :disabled="!idleHintEnabled" :maxlength="100" />
      </a-form-item>

      <a-divider orientation="left">自动休眠（待机离开 → 告别后关机）</a-divider>

      <a-form-item label="启用自动休眠">
        <a-switch v-model:checked="idleSleepEnabled" />
      </a-form-item>
      <a-form-item label="休眠时间（分钟）">
        <a-input-number v-model:value="idleSleepMinutes" :min="5" :max="180" :step="1" :disabled="!idleSleepEnabled" addon-after="分钟" />
      </a-form-item>
      <a-form-item label="告别文案">
        <a-input v-model:value="sleepGoodbyeText" :disabled="!idleSleepEnabled" :maxlength="100" />
      </a-form-item>

      <a-form-item>
        <a-space>
          <a-button type="primary" :loading="saving" @click="save">保存</a-button>
          <a-button :disabled="!roleId" @click="loadConfig">重新读取</a-button>
        </a-space>
        <span style="margin-left: 12px; color: #999; font-size: 12px">
          保存后设备下次开机（OTA）生效
        </span>
      </a-form-item>
    </a-form>
  </a-card>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { message } from 'ant-design-vue'
import { queryRoles, getRoleDeviceBehavior, updateRoleDeviceBehavior } from '@/services/role'
import type { Role } from '@/types/role'

const roleId = ref<number>()
const roleOptions = ref<Array<{ label: string; value: number }>>([])

const wakeWordType = ref<'preset' | 'custom'>('preset')
const wakeWord = ref('你好小智')
const idleHintEnabled = ref(true)
const idleHintMinutes = ref(3)
const idleHintText = ref('主人你先忙，我休息一下')
const idleSleepEnabled = ref(true)
const idleSleepMinutes = ref(10)
const sleepGoodbyeText = ref('主人再见哟')
const saving = ref(false)

async function loadRoles() {
  try {
    const res = await queryRoles({ pageNo: 1, pageSize: 100 })
    const list: Role[] = (res as any)?.data?.list ?? []
    roleOptions.value = list.map((r) => ({ label: r.roleName as string, value: r.roleId as number }))
    const first = roleOptions.value[0]
    if (!roleId.value && first) {
      roleId.value = first.value
      await loadConfig()
    }
  } catch (e) {
    console.error('加载角色列表失败', e)
  }
}

async function loadConfig() {
  if (!roleId.value) return
  try {
    const res = await getRoleDeviceBehavior(roleId.value)
    const d: any = (res as any)?.data ?? {}
    wakeWordType.value = (d.wakeWordType === 'custom' ? 'custom' : 'preset')
    wakeWord.value = d.wakeWord || '你好小智'
    idleHintEnabled.value = d.idleHintEnabled !== false
    idleHintMinutes.value = Math.max(1, Math.round((d.idleHintSeconds || 180) / 60))
    idleHintText.value = d.idleHintText || '主人你先忙，我休息一下'
    idleSleepEnabled.value = d.idleSleepEnabled !== false
    idleSleepMinutes.value = Math.max(5, Math.round((d.idleSleepSeconds || 600) / 60))
    sleepGoodbyeText.value = d.sleepGoodbyeText || '主人再见哟'
  } catch (e) {
    console.error('读取设备行为失败', e)
    message.error('读取失败')
  }
}

async function save() {
  if (!roleId.value) {
    message.warning('请先选择角色')
    return
  }
  if (wakeWordType.value === 'custom') {
    const w = (wakeWord.value || '').trim()
    if (w.length !== 4) {
      message.error('自定义唤醒词必须为 4 个汉字')
      return
    }
    wakeWord.value = w
  } else {
    wakeWord.value = '你好小智'
  }
  if (idleHintEnabled.value && idleSleepEnabled.value && idleSleepMinutes.value <= idleHintMinutes.value) {
    message.error('自动休眠时间必须大于空闲提示时间')
    return
  }
  saving.value = true
  try {
    await updateRoleDeviceBehavior(roleId.value, {
      wakeWord: wakeWord.value,
      wakeWordType: wakeWordType.value,
      idleHintEnabled: idleHintEnabled.value,
      idleHintSeconds: idleHintMinutes.value * 60,
      idleHintText: idleHintText.value,
      idleSleepEnabled: idleSleepEnabled.value,
      idleSleepSeconds: idleSleepMinutes.value * 60,
      sleepGoodbyeText: sleepGoodbyeText.value
    } as any)
    message.success('已保存，设备下次开机生效')
  } catch (e) {
    console.error('保存设备行为失败', e)
    message.error('保存失败')
  } finally {
    saving.value = false
  }
}

onMounted(loadRoles)
</script>
