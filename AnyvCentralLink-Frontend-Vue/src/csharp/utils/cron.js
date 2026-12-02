// Quartz Cron表达式（秒 分 时 日 月 星期）与"执行频率"的互转工具
// 前后端约定：后端存储/传输 Cron 字符串（如 "0 0/5 * * * ?"），前端界面用五种模式选择：
//   1. 按分钟执行（interval）：每隔 N 分钟执行一次
//        N <= 59 → "0 0/N * * * ?"（分字段步进）
//        N >= 60 且为 60 的整数倍 → "0 0 0/(N/60) * * ?"（时字段步进，等价每 N 分钟）
//        其余（60~1439 之间非 60 的整数倍）→ Quartz cron 无法表达，返回 null
//   2. 每小时执行（hourly）：  每小时第 M 分执行          → "0 M * * * ?"
//   3. 按天执行（daily）：     每天 H 点 M 分执行         → "0 M H * * ?"
//   4. 按周执行（weekly）：    每周 W 的 H 点 M 分执行    → "0 M H ? * W"（W 为 Quartz 星期：1=周日 … 7=周六）
//   5. 按月执行（monthly）：   每月 D 号 H 点 M 分执行    → "0 M H D * ?"（D 为 1~31）
//        注意 D=29/30/31 时，没有该日期的月份（如 2 月 30 号）会被 Quartz 直接跳过，
//        即"每月 31 号"实际只在 31 天的月份触发，需要"每月最后一天"请改用连接流里的日期函数判断。
//
// ⚠️ 为什么 N >= 60 不能用 "0 0/N * * * ?"：
//    Quartz 的秒/分字段范围是 0~59，字段步进值超过 59 会直接抛
//    FormatException("Increment > 59 : N")，于是 CronExpression.IsValidExpression 返回 false。
//    后端 TaskSchedulerServer 见 cron 非法就退到 CreateSimpleTrigger，而连接任务的
//    IntervalSecond 恒为 0 → 抛 "Repeat Interval cannot be zero" → 任务注册失败。
//    更坑的是这个失败在 JobController 里被静默吞掉，界面上仍然显示"已上线"。
//    即 "0 0/120 * * * ?" 这种写法 = 任务看起来配好了，实际永远不会按 120 分钟触发。
//
// 兼容旧版"带符号数字"格式：正数=每隔N分钟（interval），负数=每小时第N分（hourly）

const clamp = (n, min, max) => Math.min(max, Math.max(min, Math.floor(Number(n) || 0)))

// 按分钟模式的上下限（1440 分钟 = 24 小时）
export const INTERVAL_MIN = 1
export const INTERVAL_MAX = 1440

/**
 * 「每隔 N 分钟」→ Quartz Cron；无法用 Cron 表达时返回 null。
 * N <= 59        → 分字段步进 "0 0/N * * * ?"
 * N % 60 === 0   → 时字段步进 "0 0 0/(N/60) * * ?"，N=1440 退化为每天 0 点
 * 其余            → null（Quartz cron 表达不了"每 90 分钟"这种间隔）
 */
function intervalToCron(n) {
  if (n <= 59) return `0 0/${n} * * * ?`
  if (n % 60 !== 0) return null
  const h = n / 60
  // 24 小时 = 每天 0 点，用 daily 表达（时字段步进上限是 23）
  if (h >= 24) return '0 0 0 * * ?'
  return `0 0 0/${h} * * ?`
}

/**
 * 校验「每隔 N 分钟」能否用 Quartz Cron 表达。
 * 可以表达返回 null；不可以则返回一句给用户看的说明（用于表单红字提示 + 保存前拦截）。
 *
 * 兼容旧版"带符号数字"约定：负数表示「每小时第 |N| 分」（导入/导出仍在使用），
 * 这种形式由 "0 M * * * ?" 表达，永远合法，只需校验 M 落在 0~59。
 */
export function validateInterval(n) {
  const raw = Number(n)
  if (!Number.isFinite(raw)) return `请填写 ${INTERVAL_MIN}~${INTERVAL_MAX} 之间的整数分钟数`
  const v = Math.floor(raw)
  if (v < 0) {
    // 负数 = 每小时第 |v| 分（旧版约定）
    return -v > 59 ? '「每小时第 N 分」的 N 只能在 0~59 之间' : null
  }
  if (v < INTERVAL_MIN) return `执行间隔至少为 ${INTERVAL_MIN} 分钟`
  if (v > INTERVAL_MAX) return `执行间隔最多为 ${INTERVAL_MAX} 分钟（24 小时），更长请改用「按天执行」`
  if (v > 59 && v % 60 !== 0) {
    return '60~1439 分钟之间只支持 60 的整数倍（如 120、180）；其他间隔请改用「按天执行」'
  }
  return null
}

// Quartz 星期值 → 中文名（1=周日 … 7=周六）
export const WEEK_DAY_NAMES = { 1: '日', 2: '一', 3: '二', 4: '三', 5: '四', 6: '五', 7: '六' }

// 按周模式下拉选项（周一→周日，value 为 Quartz 星期值）
export const WEEK_DAY_OPTIONS = [
  { value: 2, label: '周一' },
  { value: 3, label: '周二' },
  { value: 4, label: '周三' },
  { value: 5, label: '周四' },
  { value: 6, label: '周五' },
  { value: 7, label: '周六' },
  { value: 1, label: '周日' }
]

// 按月模式下拉选项（1~31 号）
export const MONTH_DAY_OPTIONS = Array.from({ length: 31 }, (_, i) => ({
  value: i + 1,
  label: `${i + 1} 号`
}))

// 按月模式的「会跳过」提醒：29/30/31 号在没有该日期的月份不会触发
export const MONTH_DAY_SKIP_HINT = '29/30/31 号在没有该日期的月份（如 2 月）会被自动跳过'

// 调度对象 → Cron表达式；参数无法用 Cron 表达时返回 null（目前只有 interval 模式会）
// s: { mode: 'interval'|'hourly'|'daily'|'weekly'|'monthly', interval?, hour?, minute?, week?, day? }
export function scheduleToCron(s) {
  const mode = (s && s.mode) || 'interval'
  if (mode === 'hourly') {
    return `0 ${clamp(s.minute, 0, 59)} * * * ?`
  }
  if (mode === 'daily') {
    return `0 ${clamp(s.minute, 0, 59)} ${clamp(s.hour, 0, 23)} * * ?`
  }
  if (mode === 'weekly') {
    // Quartz 要求星期字段生效时"日"字段必须为 ?
    return `0 ${clamp(s.minute, 0, 59)} ${clamp(s.hour, 0, 23)} ? * ${clamp(s.week, 1, 7)}`
  }
  if (mode === 'monthly') {
    // Quartz 要求"日"字段生效时"星期"字段必须为 ?；月字段保持 * 表示每月
    return `0 ${clamp(s.minute, 0, 59)} ${clamp(s.hour, 0, 23)} ${clamp(s.day, 1, 31)} * ?`
  }
  // interval：每隔 N 分钟，N 限定 1~1440，非法兜底 60。
  // ⚠️ 不可用 "0 0/N * * * ?" 表达 N >= 60（Quartz 分字段步进上限 59，会抛异常），
  //    详见文件头注释；表达不了时返回 null，由调用方拦截并提示用户。
  let n = Math.floor(Number(s.interval))
  if (!Number.isFinite(n) || n < INTERVAL_MIN) n = 60
  n = Math.min(INTERVAL_MAX, n)
  return intervalToCron(n)
}

// Cron字符串 → 调度对象；无法识别返回 null
export function cronToSchedule(cron) {
  if (!cron) return null
  const parts = String(cron).trim().split(/\s+/)
  if (parts.length !== 6) return null
  const [sec, min, hour, day, month, week] = parts
  if (sec !== '0') return null
  if (month !== '*') return null

  // 形式四：每周 W 的 H 点 M 分，day='?'，week 为 1~7 数字（Quartz：1=周日 … 7=周六）
  if (day === '?' && /^[1-7]$/.test(week)) {
    if (/^\d+$/.test(hour) && /^\d+$/.test(min)) {
      return { mode: 'weekly', week: parseInt(week, 10), hour: parseInt(hour, 10), minute: parseInt(min, 10) }
    }
    return null
  }

  // 形式六：每月 D 号 H 点 M 分，day 为 1~31 纯数字，week 必须为 '?'（按月模式的存储形式）
  // 必须先于下面的 day === '*' 判断，否则 day 为数字时会被直接判成 null 而丢失回显。
  if (/^\d+$/.test(day)) {
    const d = parseInt(day, 10)
    if (d >= 1 && d <= 31 && week === '?' && /^\d+$/.test(hour) && /^\d+$/.test(min)) {
      return { mode: 'monthly', day: d, hour: parseInt(hour, 10), minute: parseInt(min, 10) }
    }
    return null
  }

  if (day !== '*') return null
  if (week !== '?' && week !== '*') return null

  // 形式一：每隔 N 分钟，hour='*'，min 如 "0/5" / "*/5"
  if (hour === '*') {
    const m = /^(0|\*)\/(\d+)$/.exec(min)
    if (m) {
      const n = parseInt(m[2], 10)
      // n > 59 属历史脏数据："0 0/120 * * * ?" 在 Quartz 里非法（分字段步进上限 59），
      // 任务实际不会按该频率触发。这里仍解析出 interval，好让配置页能回显该值并提示重新保存。
      if (n >= 1) return { mode: 'interval', interval: n, legacyInvalid: n > 59 }
    }
    // 形式二：每小时第 M 分，min 纯数字
    if (/^\d+$/.test(min)) {
      return { mode: 'hourly', minute: parseInt(min, 10) }
    }
    return null
  }

  // 形式五：每隔 N 小时（等价每隔 60N 分钟），min='0'，hour 形如 "0/2"。
  // 这是「按分钟执行」在 N >= 60 且为 60 整数倍时的存储形式（见文件头注释）。
  const hm = /^(0|\*)\/(\d+)$/.exec(hour)
  if (hm && min === '0') {
    const h = parseInt(hm[2], 10)
    if (h >= 1 && h <= 23) return { mode: 'interval', interval: h * 60 }
  }

  // 形式三：每天 H 点 M 分，hour/min 均为纯数字
  if (/^\d+$/.test(hour) && /^\d+$/.test(min)) {
    return { mode: 'daily', hour: parseInt(hour, 10), minute: parseInt(min, 10) }
  }
  return null
}

// ===== 旧版"带符号数字"互转（导入/导出仍在使用） =====
// Cron → 数字：interval 返回正数 N，hourly 返回负数 -M；
// daily / weekly / monthly 这类"固定时刻"的 cron 无法用分钟数表达，一律返回 null，
// 调用方必须保留原始 cron（见 jobs/index.vue 的 _cronRaw），不能拿 null 兜底成 60 分钟。
export function cronToMinutes(cron) {
  const s = cronToSchedule(cron)
  if (!s) return null
  if (s.mode === 'interval') return s.interval
  if (s.mode === 'hourly') return -(s.minute || 0)
  return null
}

// 数字 → Cron：正数=每隔N分钟，负数=每小时第N分；0/非法兜底为每隔60分钟
export function minutesToCron(minutes) {
  let m = Math.floor(Number(minutes))
  if (!Number.isFinite(m) || m === 0) m = 60
  if (m > 0) {
    // 60~1439 之间非 60 整数倍的间隔 Quartz cron 表达不了（见文件头注释），
    // 这里退回 60 分钟，避免把 null / 非法表达式写进库；调用方应先用 validateInterval 拦截。
    return intervalToCron(Math.min(INTERVAL_MAX, m)) || intervalToCron(60)
  }
  return scheduleToCron({ mode: 'hourly', minute: Math.min(59, -m) })
}

// 列表/详情展示：Cron字符串 → 用户可读文本
export function formatCron(cron) {
  const s = cronToSchedule(cron)
  if (!s) return cron || '-'
  if (s.mode === 'interval') {
    // legacyInvalid：库里存着 "0 0/N * * * ?"（N > 59）这种 Quartz 非法表达式，
    // 任务不会按该频率触发，必须进配置页重新保存一次才会被改写成合法形式。
    return s.legacyInvalid
      ? `每隔 ${s.interval} 分钟执行一次（⚠ Cron 非法，请进配置页重新保存）`
      : `每隔 ${s.interval} 分钟执行一次`
  }
  if (s.mode === 'hourly') return `每小时第 ${s.minute} 分执行`
  if (s.mode === 'weekly') return `每周${WEEK_DAY_NAMES[s.week] || s.week} ${s.hour} 点 ${s.minute} 分执行`
  if (s.mode === 'monthly') {
    const skip = s.day > 28 ? '（无该日期的月份自动跳过）' : ''
    return `每月 ${s.day} 号 ${s.hour} 点 ${s.minute} 分执行${skip}`
  }
  return `每天 ${s.hour} 点 ${s.minute} 分执行`
}
