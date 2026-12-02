/** 应用管理页面私有常量：新建应用时的默认 HTML 模板（与 React 版一致）。 */
export const DEFAULT_HTML = `<!doctype html>
<html lang="zh-CN">
<head>
  <meta charset="utf-8" />
  <title>数据应用</title>
  <style>
    body { font-family: system-ui, -apple-system, 'Segoe UI', sans-serif; margin: 0; padding: 24px; background: #f7f8fa; }
    h1 { font-size: 18px; margin: 0 0 16px; }
    .card { background: #fff; border-radius: 8px; padding: 20px; box-shadow: 0 1px 2px rgba(0,0,0,.06); }
    table { width: 100%; border-collapse: collapse; font-size: 13px; }
    th, td { padding: 8px 10px; border-bottom: 1px solid #f0f0f0; text-align: left; }
    th { background: #fafafa; color: rgba(0,0,0,.65); font-weight: 500; }
  </style>
</head>
<body>
  <div class="card">
    <h1>数据应用示例</h1>
    <p style="color:rgba(0,0,0,.55);font-size:13px">
      当前数据库：<b>{database}</b>。页面通过 <code>window.__ANYVCENTRALLINK_APP__.dataApi</code> 拉取数据，
      未授权的字段不会出现在返回结果中。
    </p>
    <table>
      <thead><tr><th>字段</th><th>说明</th></tr></thead>
      <tbody>
        <tr><td>表名.字段名</td><td>使用 {database} 占位当前数据库，运行时自动替换</td></tr>
      </tbody>
    </table>
  </div>
  <script>
    const ctx = window.__ANYVCENTRALLINK_APP__ || {};
    async function load() {
      const res = await fetch(ctx.dataApi + '&table=your_table&fields=col1,col2');
      if (!res.ok) return;
      const data = await res.json();
      console.log('运行数据', data);
    }
    load();
  </script>
</body>
</html>`;
