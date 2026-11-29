#!/usr/bin/env python3
"""Postgres 基线 DDL 的轻量结构自检（不连库、不依赖第三方包）。

检查项：
  1. BEGIN/COMMIT 成对；
  2. 每条语句括号配平、以分号结束；
  3. CREATE TABLE / CREATE INDEX 目标名不重复；
  4. REFERENCES 的目标表在本文件中已定义；
  5. 被索引的列名在目标表中存在（仅检查简单列索引，不解析函数/部分索引）。

用法：python3 tools/check_schema.py [DDL 路径]
退出码：0 通过；1 失败。
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

DEFAULT = Path(__file__).resolve().parents[1] / "server/src/main/resources/db/schema-postgresql.sql"


def statements(sql: str) -> list[str]:
    out: list[str] = []
    buf: list[str] = []
    for line in sql.splitlines():
        stripped = line.strip()
        if not stripped or stripped.startswith("--"):
            continue
        buf.append(stripped)
        if stripped.endswith(";"):
            out.append(" ".join(buf))
            buf = []
    if buf:
        out.append(" ".join(buf))
    return out


def main() -> int:
    path = Path(sys.argv[1]) if len(sys.argv) > 1 else DEFAULT
    sql = path.read_text(encoding="utf-8")
    errors: list[str] = []
    stmts = statements(sql)

    if sql.count("BEGIN;") != 1 or sql.count("COMMIT;") != 1:
        errors.append("BEGIN/COMMIT 未成对")

    tables: dict[str, set[str]] = {}
    indexes: set[str] = set()
    table_order: list[str] = []

    for stmt in stmts:
        if stmt.count("(") != stmt.count(")"):
            errors.append(f"括号不配平: {stmt[:70]}")
        if not stmt.endswith(";"):
            errors.append(f"语句未以分号结束: {stmt[:70]}")
        m = re.match(r"CREATE TABLE IF NOT EXISTS\s+(\w+)\s*\((.*)\)\s*;$", stmt, re.S)
        if m:
            name, body = m.group(1), m.group(2)
            if name in tables:
                errors.append(f"重复建表: {name}")
            cols = set()
            # 顶层逗号切分（本 DDL 无嵌套 CHECK 列表，故按行内列定义逐条匹配即可）
            for line in body.split(","):
                cm = re.match(r"\s*(\w+)\s+(BIGINT|VARCHAR|INTEGER|BOOLEAN|TEXT|JSONB|DATE)", line, re.I)
                if cm:
                    cols.add(cm.group(1))
            tables[name] = cols
            table_order.append(name)
            continue
        mi = re.match(r"CREATE (?:UNIQUE )?INDEX IF NOT EXISTS\s+(\w+)", stmt)
        if mi:
            name = mi.group(1)
            if name in indexes:
                errors.append(f"重复索引名: {name}")
            indexes.add(name)

    for stmt in stmts:
        for target in re.findall(r"REFERENCES\s+(\w+)\s*\(", stmt):
            if target not in tables:
                errors.append(f"外键目标表未定义: {target}")

    # 简单索引列校验：跳过 WHERE / lower() / 多列以外的复杂形式
    for stmt in stmts:
        mi = re.match(r"CREATE (?:UNIQUE )?INDEX IF NOT EXISTS\s+\w+\s+ON\s+(\w+)\s*\(([^)]*)\)", stmt, re.S)
        if not mi:
            continue
        table, cols = mi.group(1), mi.group(2)
        if table not in tables:
            errors.append(f"索引目标表未定义: {table}")
            continue
        for col in cols.split(","):
            col = col.strip()
            if re.fullmatch(r"\w+", col) and col not in tables[table]:
                errors.append(f"索引列不存在: {table}.{col}")

    print(f"DDL: {path}")
    print(f"表 {len(tables)} 张 / 索引 {len(indexes)} 个 / 语句 {len(stmts)} 条")
    if errors:
        for e in errors:
            print("  [FAIL]", e)
        return 1
    print("结构自检通过（未连库；实际执行仍需 Docker/PostgreSQL 环境）")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
