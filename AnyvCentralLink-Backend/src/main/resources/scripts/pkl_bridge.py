# -*- coding: utf-8 -*-
"""AnyvCentralLink pkl 桥接脚本。

Java 后端不直接解析 pandas pickle，统一通过本脚本读写：
  python pkl_bridge.py read  <pkl路径> [limit]
  python pkl_bridge.py meta  <pkl路径>
  python pkl_bridge.py write <pkl路径> <json文件路径>
  python pkl_bridge.py append <pkl路径> <json文件路径> <主键字段>
  python pkl_bridge.py remove <pkl路径> <json文件路径> <主键字段>

输出统一为 UTF-8 JSON，读取失败时输出 {"error": "..."} 并以退出码 1 结束。
"""
import json
import os
import sys

try:
    import pandas as pd
except Exception as exc:  # pragma: no cover
    print(json.dumps({"error": "pandas 不可用: %s" % exc}, ensure_ascii=False))
    sys.exit(2)


def _dump(payload):
    sys.stdout.write(json.dumps(payload, ensure_ascii=False, default=str))


def _load_payload(path):
    with open(path, "r", encoding="utf-8") as fp:
        payload = json.load(fp)
    rows = payload.get("rows") or []
    columns = payload.get("columns")
    if not columns:
        keys = []
        for row in rows:
            for key in row.keys():
                if key not in keys:
                    keys.append(key)
        columns = keys
    return pd.DataFrame(rows, columns=columns)


def _read_df(path):
    df = pd.read_pickle(path)
    if isinstance(df, pd.Series):
        df = df.to_frame()
    if not isinstance(df, pd.DataFrame):
        df = pd.DataFrame(df)
    return df


def _key_series(series):
    """主键归一化：pkl 里可能因缺失值把整型主键存成 float（5.0），与写入的 5 不一致，
    统一转成数值字符串再比较，避免同一行被重复追加。"""
    try:
        numeric = pd.to_numeric(series, errors="raise").astype("float64")
        return numeric.map(lambda v: "" if pd.isna(v) else ("%d" % v if float(v).is_integer() else str(v)))
    except Exception:
        return series.astype(str).str.strip()


def main():
    if len(sys.argv) < 3:
        _dump({"error": "参数不足"})
        return 1
    command = sys.argv[1]
    path = sys.argv[2]

    if command == "read":
        limit = int(sys.argv[3]) if len(sys.argv) > 3 else 0
        if not os.path.exists(path):
            _dump({"columns": [], "rows": [], "total": 0, "missing": True})
            return 0
        df = _read_df(path)
        total = int(len(df))
        if limit > 0:
            df = df.head(limit)
        columns = [{"name": str(col), "type": str(df[col].dtype)} for col in df.columns]
        rows = json.loads(df.to_json(orient="records", force_ascii=False, date_format="iso"))
        _dump({"columns": columns, "rows": rows, "total": total, "missing": False})
        return 0

    if command == "meta":
        if not os.path.exists(path):
            _dump({"columns": [], "total": 0, "missing": True})
            return 0
        df = _read_df(path)
        columns = [{"name": str(col), "type": str(df[col].dtype)} for col in df.columns]
        _dump({"columns": columns, "total": int(len(df)), "missing": False})
        return 0

    if command == "write":
        if len(sys.argv) < 4:
            _dump({"error": "缺少 JSON 文件"})
            return 1
        df = _load_payload(sys.argv[3])
        os.makedirs(os.path.dirname(path) or ".", exist_ok=True)
        df.to_pickle(path)
        _dump({"ok": True, "rows": int(len(df))})
        return 0

    if command == "append":
        if len(sys.argv) < 5:
            _dump({"error": "缺少 JSON 文件或主键字段"})
            return 1
        new_df = _load_payload(sys.argv[3])
        key = sys.argv[4]
        if os.path.exists(path):
            old_df = _read_df(path)
            if key and key in old_df.columns and key in new_df.columns:
                old_df = old_df[~_key_series(old_df[key]).isin(set(_key_series(new_df[key])))]
            df = pd.concat([old_df, new_df], ignore_index=True)
        else:
            df = new_df
        os.makedirs(os.path.dirname(path) or ".", exist_ok=True)
        df.to_pickle(path)
        _dump({"ok": True, "rows": int(len(df))})
        return 0

    if command == "remove":
        if len(sys.argv) < 5:
            _dump({"error": "缺少 JSON 文件或主键字段"})
            return 1
        payload = json.load(open(sys.argv[3], "r", encoding="utf-8"))
        keys = [row.get(sys.argv[4]) for row in (payload.get("rows") or [])]
        key = sys.argv[4]
        if not os.path.exists(path):
            _dump({"ok": True, "rows": 0})
            return 0
        df = _read_df(path)
        if key in df.columns:
            target_keys = set(_key_series(pd.Series(keys)))
            df = df[~_key_series(df[key]).isin(target_keys)]
        os.makedirs(os.path.dirname(path) or ".", exist_ok=True)
        df.to_pickle(path)
        _dump({"ok": True, "rows": int(len(df))})
        return 0

    _dump({"error": "未知命令: %s" % command})
    return 1


if __name__ == "__main__":
    sys.exit(main())
