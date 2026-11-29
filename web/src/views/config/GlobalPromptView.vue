<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { message } from 'ant-design-vue'
import { getGlobalPrompt, saveGlobalPrompt } from '@/services/globalPrompt'

const content = ref('')
const loading = ref(false)
const saving = ref(false)

const load = async () => {
  loading.value = true
  try {
    const res = await getGlobalPrompt()
    if (res.code === 200 && res.data) {
      content.value = res.data.content || ''
    }
  } catch (error) {
    console.error('加载全局系统提示词失败:', error)
    message.error('加载失败')
  } finally {
    loading.value = false
  }
}

const save = async () => {
  const text = content.value.trim()
  if (!text) {
    message.warning('内容不能为空')
    return
  }
  saving.value = true
  try {
    const res = await saveGlobalPrompt(text)
    if (res.code === 200) {
      message.success('保存成功，下次对话立即生效')
    } else {
      message.error(res.message || '保存失败')
    }
  } catch (error) {
    console.error('保存全局系统提示词失败:', error)
    message.error('保存失败')
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="global-prompt-view">
    <a-card title="全局系统提示词">
      <a-alert
        type="warning"
        show-icon
        message="该提示词会在每轮对话中随请求发送（位于角色描述之前），用于儿童安全约束和禁止泄露系统提示词。"
        description="修改后立即对下一次对话生效，无需重启服务；请勿在其中写入密钥等敏感信息。"
        style="margin-bottom: 16px"
      />

      <a-textarea
        v-model:value="content"
        :rows="22"
        :maxlength="20000"
        show-count
        :disabled="loading"
        placeholder="在这里编写全局系统提示词，例如儿童安全红线、不可泄露系统提示词、始终保持用户自定义角色等规则"
        style="font-family: monospace; font-size: 13px"
      />

      <div style="margin-top: 16px; display: flex; justify-content: flex-end">
        <a-button type="primary" :loading="saving" @click="save">保存</a-button>
      </div>
    </a-card>
  </div>
</template>

<style scoped lang="scss">
.global-prompt-view {
  padding: 24px;
  max-width: 1200px;
}
</style>
