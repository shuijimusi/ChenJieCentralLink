/**
 * 连接器自定义代码的「前端本地执行沙箱」（Web Worker）。
 *
 * 目的：配置页不用每次发「测试请求」就能预览代码处理结果，改一行代码即刷新。
 *
 * 与后端 ZR.ServiceCore/Connect/BridgeScriptEngine.cs 保持同一套契约，避免预览与线上结果不一致：
 *   - 用户代码是「函数体」，需自行 return（未 return 视作 null）；
 *   - 注入变量：request / params / globals / data / raw / status / responseHeaders；
 *   - 内置函数：md5 / sha1 / sha256 / hmacSha256 / base64Encode / base64Decode /
 *              urlEncode / urlDecode / timestamp / timestampMs / now / utcNow / uuid / log。
 *
 * 与后端的差异（仅预览，不影响线上执行）：
 *   - 后端用 Jint 引擎并限制语句数(20万)/内存(128MB)/递归(64层)，这里靠主线程超时 terminate 兜底；
 *   - 预览用的 raw 是配置页里格式化后的响应文本，后端用的是上游原始响应文本。
 */

import CryptoJS from 'crypto-js'

// 注入给脚本的上下文变量名（与后端 BuildWrappedScript 完全一致）
const CONTEXT_KEYS = ['request', 'params', 'globals', 'data', 'raw', 'status', 'responseHeaders']

/** 任意值 → 字符串（对齐后端 Func<string,string> 的入参语义） */
const text = (v) => (v === null || v === undefined ? '' : String(v))

const pad2 = (n) => String(n).padStart(2, '0')

/** 本地时间 yyyy-MM-dd HH:mm:ss（对齐后端 now()） */
const nowText = (d) =>
  `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())} ${pad2(d.getHours())}:${pad2(d.getMinutes())}:${pad2(d.getSeconds())}`

/** UTC 时间 yyyy-MM-dd HH:mm:ss（对齐后端 utcNow()） */
const utcNowText = (d) =>
  `${d.getUTCFullYear()}-${pad2(d.getUTCMonth() + 1)}-${pad2(d.getUTCDate())} ${pad2(d.getUTCHours())}:${pad2(d.getUTCMinutes())}:${pad2(d.getUTCSeconds())}`

/** 32 位无连字符 UUID（对齐后端 uuid()）；crypto.randomUUID 需安全上下文，故带降级实现 */
function uuidText() {
  const c = self.crypto
  if (c && typeof c.randomUUID === 'function') {
    return c.randomUUID().replace(/-/g, '')
  }
  const hex = () => Math.floor((1 + Math.random()) * 0x10000).toString(16).slice(1)
  return (hex() + hex() + hex() + hex() + hex() + hex() + hex() + hex()).slice(0, 32)
}

/** 内置函数：与后端 RegisterHelpers 一一对应，logs 收集 log() 输出 */
function buildHelpers(logs) {
  return {
    md5: (v) => CryptoJS.MD5(text(v)).toString(),
    sha1: (v) => CryptoJS.SHA1(text(v)).toString(),
    sha256: (v) => CryptoJS.SHA256(text(v)).toString(),
    hmacSha256: (v, key) => CryptoJS.HmacSHA256(text(v), text(key)).toString(),

    base64Encode: (v) => CryptoJS.enc.Base64.stringify(CryptoJS.enc.Utf8.parse(text(v))),
    base64Decode: (v) => {
      try {
        return CryptoJS.enc.Utf8.stringify(CryptoJS.enc.Base64.parse(text(v)))
      } catch {
        return ''
      }
    },
    urlEncode: (v) => encodeURIComponent(text(v)),
    urlDecode: (v) => {
      try {
        return decodeURIComponent(text(v))
      } catch {
        return text(v)
      }
    },

    timestamp: () => Math.floor(Date.now() / 1000),
    timestampMs: () => Date.now(),
    now: () => nowText(new Date()),
    utcNow: () => utcNowText(new Date()),
    uuid: () => uuidText(),

    log: (msg) => {
      logs.push(text(msg))
    }
  }
}

/** 异常 → 用户能看懂的中文提示（与后端 DescribeException 口径一致） */
function describeError(err) {
  if (!err) return '代码执行失败'
  if (err instanceof SyntaxError) return '代码存在语法错误：' + err.message
  if (err instanceof ReferenceError) return '代码运行出错：' + err.message
  if (err instanceof RangeError) return '代码执行超出范围（可能递归过深或数值越界）：' + err.message
  return '代码运行出错：' + (err.message || String(err))
}

/** 返回值转成可结构化克隆的纯数据（对齐后端「返回值 → JSON」的口径） */
function toTransferable(value) {
  if (value === undefined) return null
  try {
    JSON.stringify(value)
    return value
  } catch {
    // 含循环引用等无法 JSON 化的内容
    try {
      return JSON.parse(JSON.stringify(value))
    } catch {
      return String(value)
    }
  }
}

/** 发送结果：返回值里若含函数/Symbol 等不可克隆内容，退回 JSON 通道 */
function post(id, payload, logs) {
  try {
    self.postMessage({ id, ...payload, logs })
  } catch {
    self.postMessage({ id, ...payload, value: toTransferable(payload.value), logs })
  }
}

self.onmessage = (event) => {
  const { id, code, context } = event.data || {}
  const logs = []
  try {
    const helpers = buildHelpers(logs)
    const helperNames = Object.keys(helpers)

    // 函数体语义：用户代码里的 return 即为返回值（与后端 IIFE 包装等价）
    // eslint-disable-next-line no-new-func
    const fn = new Function(...CONTEXT_KEYS, ...helperNames, code)
    const contextArgs = CONTEXT_KEYS.map((k) => (context && k in context ? context[k] : null))
    const value = fn(...contextArgs, ...helperNames.map((n) => helpers[n]))

    post(id, { ok: true, value: value === undefined ? null : value }, logs)
  } catch (err) {
    post(id, { ok: false, error: describeError(err) }, logs)
  }
}
