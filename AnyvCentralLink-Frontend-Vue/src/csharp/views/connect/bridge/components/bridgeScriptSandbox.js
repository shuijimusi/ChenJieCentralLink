/**
 * 连接器自定义代码「前端本地执行」入口（供配置页预渲染用）。
 *
 * 为什么要放 Worker 里跑：
 *  1. 用户脚本里写个 while(true) 只会卡住 Worker，主线程超时后直接 terminate，配置页不会假死；
 *  2. 与页面作用域隔离，脚本访问不到页面变量/DOM（后端同样是不允许访问 CLR 的纯 JS 沙箱）。
 *
 * 用法：
 *   const { ok, value, error, logs } = await runBridgeScriptLocally({ code, context, timeoutMs })
 *   - code：用户编写的函数体（需自行 return），与后端 BridgeScriptEngine 一致；
 *   - context：{ request, params, globals, data, raw, status, responseHeaders }；
 *   - ok=true 时 value 为脚本 return 值，ok=false 时 error 为失败原因。
 */
let worker = null
let seq = 0
// id → resolve 回调
const pending = new Map()

function terminateWorker(reason) {
  if (worker) {
    try {
      worker.terminate()
    } catch {
      // 忽略：terminate 失败不影响后续重建
    }
    worker = null
  }
  if (reason) {
    for (const [, resolve] of pending) {
      resolve({ ok: false, error: reason, logs: [] })
    }
    pending.clear()
  }
}

function ensureWorker() {
  if (worker) return worker

  worker = new Worker(new URL('./bridgeScriptSandbox.worker.js', import.meta.url), { type: 'module' })

  worker.onmessage = (event) => {
    const data = event.data || {}
    const resolve = pending.get(data.id)
    if (!resolve) return
    pending.delete(data.id)
    resolve({
      ok: !!data.ok,
      value: data.value,
      error: data.error || '',
      logs: Array.isArray(data.logs) ? data.logs : []
    })
  }

  worker.onerror = (event) => {
    terminateWorker('本地脚本执行器异常：' + (event?.message || '未知错误'))
  }

  return worker
}

/**
 * 在本地沙箱里执行脚本。
 * @returns {Promise<{ok: boolean, value?: any, error?: string, logs: string[]}>}
 */
export function runBridgeScriptLocally({ code, context = {}, timeoutMs = 3000 } = {}) {
  return new Promise((resolve) => {
    if (!code || !String(code).trim()) {
      resolve({ ok: false, error: '代码为空', logs: [] })
      return
    }
    if (typeof Worker === 'undefined') {
      resolve({
        ok: false,
        error: '当前浏览器环境不支持本地脚本预览（Worker 不可用），请改用步骤2的「发送测试请求」由后端执行',
        logs: []
      })
      return
    }

    let w
    try {
      w = ensureWorker()
    } catch (e) {
      resolve({ ok: false, error: '本地脚本预览初始化失败：' + (e?.message || e), logs: [] })
      return
    }

    const ms = Number(timeoutMs) > 0 ? Number(timeoutMs) : 3000
    const id = ++seq

    // Worker 启动本身也有开销，超时判定上留一点余量，避免刚启动就被判超时
    const timer = setTimeout(() => {
      pending.delete(id)
      terminateWorker()
      resolve({
        ok: false,
        error: `代码执行超时（超过 ${ms} 毫秒），请检查是否存在死循环`,
        logs: []
      })
    }, ms + 500)

    pending.set(id, (result) => {
      clearTimeout(timer)
      resolve(result)
    })

    try {
      w.postMessage({ id, code: String(code), context, timeoutMs: ms })
    } catch (e) {
      clearTimeout(timer)
      pending.delete(id)
      resolve({ ok: false, error: '本地脚本预览失败：' + (e?.message || e), logs: [] })
    }
  })
}

/** 页面卸载时销毁 Worker（由调用方在 onBeforeUnmount 里调用） */
export function disposeBridgeScriptSandbox() {
  terminateWorker()
  seq = 0
}
