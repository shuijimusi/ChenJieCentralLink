import { ref } from 'vue'
import {
  listAiWorkspace,
  putAiWorkspace,
  removeAiWorkspace,
  connectorDraftKey,
  connectorTestResultKey
} from '@csharp/api/ai/workspace'

/**
 * 连接器配置页的「AI 边聊边填」闭环（四个配置页共用）。
 *
 * 背景：AI 在对话里通过工具把配置写进**后端会话工作区**（内存），
 * 前端在每一轮对话结束后（AiChatFloat 的 turn-done 事件）来这里拉一次草稿，
 * 发现版本变大就应用到表单、并自动跳到对应步骤 —— 用户看到的就是「我说一句，页面就填一段」。
 *
 * 草稿约定（见后端 AiWorkspaceRegistry，槽位 connector:{bridgeId}:draft）：
 *   顶层键 = stepN（N 为配置页第几步）。每个 stepN 的内容 = **该步骤对应的保存接口结构子集**，
 *   所以应用时可以直接复用各页面已有的「按步骤回填」函数，不需要再写字段映射。
 *     · API 页   step1=入站接口  step2=出站请求   step3=响应映射
 *     · SQL 页   step1=数据源    step2=入参       step3=SQL编写  step4=出参
 *     · 金蝶页   step1=入站接口  step2=金蝶SDK请求 step3=响应映射
 *     · MCP 页   无分步表单，step1=端点与鉴权 / step2=工具与超时
 *
 * @param {object}   options
 * @param {Function} options.getBridgeId  取当前连接器ID（返回数字或字符串）
 * @param {Function} options.onStep       (stepIndex, payload, stepKey) => void；stepIndex 从 0 开始
 * @param {Function} [options.onError]    (message) => void，默认只打 console
 * @returns {{ conversationId, setConversation, reset, sync, uploadTestResult, clearDraft }}
 */
export function useAiConnectorDraft({ getBridgeId, onStep, onError } = {}) {
  /** 当前会话ID（首轮对话结束后由 turn-done 事件带回来） */
  const conversationId = ref('')

  /** 已应用的版本：key → version。只应用"版本变大"的草稿，天然幂等，不会反复覆盖用户手改 */
  const appliedVersions = Object.create(null)

  let syncing = false

  function fail(msg) {
    if (onError) onError(msg)
    else console.warn('[AI草稿]', msg)
  }

  /** 会话切换（打开历史会话 / 新建对话）时重新绑定 */
  function setConversation(id) {
    conversationId.value = id || ''
  }

  /** 重置：换连接器或点「新对话」时调用，避免把上一个会话的版本号串过来 */
  function reset() {
    conversationId.value = ''
    for (const k in appliedVersions) delete appliedVersions[k]
  }

  /**
   * 每轮对话结束后调用：拉一次草稿，把版本变大的 stepN 应用下去。
   * 没有草稿 / 版本没变 → 什么都不做（AI 只是回答了个问题，页面不该被动过）。
   */
  async function sync() {
    const bridgeId = getBridgeId && getBridgeId()
    if (!conversationId.value || !bridgeId || syncing) return

    const draftKey = connectorDraftKey(bridgeId)
    syncing = true
    try {
      const res = await listAiWorkspace({ conversationId: conversationId.value, prefix: draftKey })
      const items = (res && res.data) || []
      const draft = items.find((it) => it && it.key === draftKey)
      if (!draft) return

      const version = Number(draft.version) || 0
      if ((appliedVersions[draftKey] || 0) >= version) return
      appliedVersions[draftKey] = version

      const payload = draft.data || {}
      Object.keys(payload).forEach((topKey) => {
        const m = /^step(\d+)$/.exec(topKey)
        if (!m) return // 只认 stepN；inbound/outbound 这类旧写法不自动应用
        if (typeof onStep === 'function') onStep(Number(m[1]) - 1, payload[topKey] || {}, topKey)
      })
    } catch (e) {
      fail('读取 AI 配置草稿失败：' + (e && e.message ? e.message : e))
    } finally {
      syncing = false
    }
  }

  /**
   * 把「只有页面才知道」的数据交给 AI（当前用于步骤2的测试响应）。
   * 写失败不阻断主流程 —— 用户点测试本身是成功的。
   */
  async function uploadTestResult(payload) {
    const bridgeId = getBridgeId && getBridgeId()
    if (!conversationId.value || !bridgeId) return false

    try {
      await putAiWorkspace({
        conversationId: conversationId.value,
        key: connectorTestResultKey(bridgeId),
        json: JSON.stringify(payload == null ? {} : payload),
        mode: 'replace'
      })
      return true
    } catch (e) {
      // 刻意不弹提示：用户点测试本身是成功的，工作区上传失败（如响应超过槽位上限）不该打扰他
      console.warn('[AI草稿] 上传测试结果失败：', e)
      return false
    }
  }

  /** 用户保存成功后调用：草稿使命完成，清掉槽位（失败忽略） */
  async function clearDraft() {
    const bridgeId = getBridgeId && getBridgeId()
    if (!conversationId.value || !bridgeId) return

    try {
      await removeAiWorkspace({ conversationId: conversationId.value, key: connectorDraftKey(bridgeId) })
      delete appliedVersions[connectorDraftKey(bridgeId)]
    } catch (e) {
      /* 清理失败无副作用，草稿会按 TTL 自然过期 */
    }
  }

  return { conversationId, setConversation, reset, sync, uploadTestResult, clearDraft }
}
