import request from '@csharp/utils/request'
import { getToken } from '@csharp/utils/auth'
import { getApiKey } from '@csharp/utils/apiKey'
import useUserStore from '@csharp/store/modules/user'
import useAppStore from '@csharp/store/modules/app'
import { delEmptyQueryNodes } from '@csharp/utils/ruoyi'
// 可用模型列表（下拉选择用）
export function listAiModels() {
  return request({
    url: '/ai/models',
    method: 'post'
  })
}

// 首页 AI 对话附件：上传到独立目录 ai-attachments（不进入知识库），返回 { path, name, size }
export function uploadAiAttachment(formData) {
  return request({
    url: '/ai/attachment/upload',
    method: 'post',
    headers: { 'Content-Type': 'multipart/form-data' },
    data: formData,
    timeout: 300000
  })
}

// 钉钉机器人指令（平台首页直发）：走连接流通用触发端点，按名称执行连接流（与"群里 @机器人"同一套画布编排）。
// 前端只发指令文本 content；后端注入 senderNick/msgId，画布用 {{消息.content}} 取指令、{{消息.senderNick}} 取操作人。
// 目标连接流在 URL 里按名称指定（当前=请假检查）；换指令流改这里的名称即可，零后端改动。
export function sendBotCommand(data) {
  return request({
    url: '/connect/stream/trigger/byName/请假检查',
    method: 'post',
    timeout: 600000,
    data: data
  })
}

// AI 对话（conversationId 可选：不传则后端生成 UUID 新建对话并落库，多轮历史由后端读取）
// ⚠️ 单独放宽超时：后端是「自动多轮工具调用」，而「生成 SQL 并落成 连接器+技能」这类任务
// 需要 8~15 次串行工具调用（找数据源 → 探表 → 试跑 SQL → 建连接器 → 写 SQL 配置 → 建技能 → 上线），
// 实测耗时是分钟级：全局默认 30s 必被掐断，原先的 120s 也不够，表现为「调用失败：系统接口请求超时」。
// 这里放宽到 10 分钟。注：Kestrel 的 KeepAliveTimeout(默认 130s) 只作用于「空闲连接」，
// 不会中断正在处理中的长请求，故不受该值限制；真正要留意的是反向代理的 read timeout。
export function chatAi(data) {
  return request({
    url: '/ai/chat',
    method: 'post',
    timeout: 600000,
    data: data
  })
}

/**
 * AI 对话（SSE 流式）。后端逐块下发 `data: {"type":"...", ...}\n\n`：
 *   reasoning → content 思考增量 / answer → content 正文增量
 *   tool      → content 一行工具执行进度（如「🔧 调用 create_skill（…）」）
 *   done      → conversationId + 完整 answer + reasoningContent
 *   error     → message
 *
 * 返回 { promise, abort }（调用方按此契约解构，勿改）：
 *   - abort()：中断本次请求，供「停止生成」按钮使用（后端会落库已生成部分）
 *   - promise：resolve 落库数据 { conversationId, answer, reasoningContent }；
 *              收到 error 事件 / HTTP 失败时 reject；被中断时 reject AbortError
 *
 * 为什么用 fetch 而不是 EventSource：EventSource 只支持 GET 且无法自定义请求头，
 * 而本接口是 POST + Bearer 鉴权。
 * 为什么不用 axios：浏览器端 XHR 拿不到流式响应体（不支持增量读取），必须用
 * fetch + ReadableStream 才能边收边渲染。
 *
 * @param {object} data 请求体（conversationId / modelName / message / systemPrompt / scope / skillIds）
 * @param {{onReasoning?:Function,onAnswer?:Function,onTool?:Function,onDone?:Function}} handlers
 * @param {AbortSignal} [signal] 可选的外部取消信号（与返回的 abort() 等效）
 * @returns {{promise: Promise<{conversationId:string,answer:string,reasoningContent:string}>, abort: Function}}
 */
export function chatAiStream(data, handlers = {}, signal) {
  const base = import.meta.env.VITE_APP_BASE_API || ''
  const userStore = useUserStore()
  const appStore = useAppStore()
  const lang = appStore.lang || 'zh-cn'
  const acceptLanguage = lang.toLowerCase().replace(/^([a-z]+)-([a-z]+)$/, (_, language, region) => `${language}-${region.toUpperCase()}`)

  const controller = new AbortController()

  // 兼容外部传入的取消信号：外部中断时同步中断本次请求
  if (signal) {
    if (signal.aborted) controller.abort()
    else signal.addEventListener('abort', () => controller.abort(), { once: true })
  }

  // 与 axios 拦截器保持一致：先丢掉 null / undefined（delEmptyQueryNodes），
  // 再额外丢掉空字符串 —— 空串会让后端误以为「显式指定了空 systemPrompt」。
  const body = delEmptyQueryNodes(data || {})
  for (const k of Object.keys(body)) {
    if (body[k] === '') delete body[k]
  }

  const promise = (async () => {
    // 鉴权头与 axios 拦截器同一套约定：登录 token 优先；无 token 的 API Key 免登录模式发 X-Api-Key
    // （此前固定发 'Bearer null'，免登录页面发起 AI 对话必 401）
    const headers = {
      'Content-Type': 'application/json;charset=utf-8',
      Accept: 'text/event-stream',
      'Accept-Language': acceptLanguage
    }
    if (getToken()) {
      headers.Authorization = 'Bearer ' + getToken()
    } else if (getApiKey()) {
      headers['X-Api-Key'] = getApiKey()
    }
    if (userStore.userId != null) headers.userid = String(userStore.userId)
    if (userStore.userName) headers.userName = encodeURIComponent(userStore.userName)
    if (userStore.tenantId != null && userStore.tenantId !== '') headers.tenantId = String(userStore.tenantId)

    const resp = await fetch(`${base}/ai/chat/stream`, {
      method: 'POST',
      headers,
      body: JSON.stringify(body),
      signal: controller.signal
    })

    if (!resp.ok) {
      // 优先取后端错误体里的 msg，比裸 HTTP 状态码有信息量
      let msg = `请求失败（HTTP ${resp.status}）`
      try {
        const obj = JSON.parse(await resp.text())
        if (obj && obj.msg) msg = obj.msg
      } catch (e) {
        /* 非 JSON 错误体，忽略 */
      }
      throw new Error(msg)
    }
    if (!resp.body) throw new Error('当前浏览器不支持流式响应')

    const reader = resp.body.getReader()
    const decoder = new TextDecoder('utf-8')
    let buffer = ''
    // 累积完整答案：done 事件若没带回 answer（如上游异常），用它兜底
    let answer = ''
    let reasoningContent = ''
    let finalEvent = null
    let errorMessage = ''

    // 解析单个 SSE 帧（一帧 = 两个换行之间的所有行）
    function handleFrame(frame) {
      const line = frame.split('\n').find((l) => l.startsWith('data:'))
      if (!line) return
      const payload = line.slice(5).trim()
      if (!payload || payload === '[DONE]') return

      let ev
      try {
        ev = JSON.parse(payload)
      } catch (e) {
        return // 忽略解析不了的片段，不打断整条流
      }

      if (ev.type === 'reasoning') {
        reasoningContent += ev.content || ''
        handlers.onReasoning && handlers.onReasoning(ev.content || '')
      } else if (ev.type === 'answer') {
        answer += ev.content || ''
        handlers.onAnswer && handlers.onAnswer(ev.content || '')
      } else if (ev.type === 'tool') {
        // 工具执行进度：一行一条，仅用于过程展示，不计入正文
        handlers.onTool && handlers.onTool(ev.content || ev.message || '')
      } else if (ev.type === 'done') {
        finalEvent = ev
        if (ev.answer) answer = ev.answer
        if (ev.reasoningContent) reasoningContent = ev.reasoningContent
        handlers.onDone && handlers.onDone(ev)
      } else if (ev.type === 'error') {
        errorMessage = ev.message || 'AI 调用失败'
      }
    }

    while (true) {
      const { done, value } = await reader.read()
      if (done) break
      buffer += decoder.decode(value, { stream: true })

      // 容错：SSE 规范允许用 CRLF 分帧，反代 / 网关也可能改写换行。
      // 必须对**整个 buffer** 归一化 —— 只处理本次 decode 片段的话，被切在两个 chunk
      // 之间的 `\r` 会漏掉，`\r\n\r\n` 里就没有连续的 `\n\n`，分隔符永远匹配不上，
      // 整条流会一直堆在 buffer 里、直到结束才一次性渲染（表现就是「完全没有流式效果」）。
      // 若 CRLF 正好被切在两个 chunk 之间，末尾会留一个孤立 \r，留到下一轮再归一化。
      if (buffer.indexOf('\r') >= 0) buffer = buffer.replace(/\r\n/g, '\n')

      // SSE 以空行分隔事件；最后一段不完整，留在 buffer 里等下一块
      let idx
      while ((idx = buffer.indexOf('\n\n')) >= 0) {
        const frame = buffer.slice(0, idx)
        buffer = buffer.slice(idx + 2)
        handleFrame(frame)
      }
    }

    // 收尾：个别实现最后一帧不带结尾空行，补处理一次（done 事件不能丢，否则会话 id 会丢）
    if (buffer.trim()) handleFrame(buffer)

    if (errorMessage) throw new Error(errorMessage)
    // 流正常结束：conversationId 来自 done 事件；answer / reasoningContent 用累积值兜底
    // （done 事件本身不带 answer 时，累积值就是完整正文）
    // 注意：这里必须显式返回对象，不能返回 undefined —— 调用方会解构
    // { conversationId }，undefined 会直接抛 TypeError。
    return {
      conversationId: (finalEvent && finalEvent.conversationId) || '',
      answer,
      reasoningContent
    }
  })()

  return { promise, abort: () => controller.abort() }
}

// 当前用户的历史对话列表
export function listAiConversations() {
  return request({
    url: '/ai/conversation/list',
    method: 'post'
  })
}

// 指定对话的消息列表
export function getAiConversationMessages(conversationId) {
  return request({
    url: '/ai/conversation/messages',
    method: 'post',
    data: { conversationId }
  })
}

// 删除对话（逻辑删除）
export function deleteAiConversation(conversationId) {
  return request({
    url: '/ai/conversation/delete',
    method: 'post',
    data: { conversationId }
  })
}
