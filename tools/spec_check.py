#!/usr/bin/env python3
"""规格-测试追踪校验。

做三件事（缺一不可）：
1. 从 specs/*.md 的表格里抽出所有 SPEC-xxx-nn 定义；
2. 从 *Test.kt 里抽出 `// Spec: SPEC-xxx-nn` 引用；
3. 双向比对：引用了但没定义 → 直接失败；定义了但没有测试 → 默认告警，--strict 下失败。

用法：
    python3 tools/spec_check.py            # 校验，有未定义引用则退出码 1
    python3 tools/spec_check.py --strict   # 未覆盖也视为失败（CI 收紧时用）
    python3 tools/spec_check.py --write    # 额外生成 specs/traceability.md
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SPEC_DIR = ROOT / "specs"
TRACEABILITY = SPEC_DIR / "traceability.md"

SPEC_ID = re.compile(r"\bSPEC-[A-Z]+-\d{2}\b")
TEST_REF = re.compile(r"//\s*Spec:\s*(SPEC-[A-Z]+-\d{2})")
SKIP_SPEC_FILES = {"tasks.md", "traceability.md"}


def defined_requirements() -> dict[str, tuple[str, int, str]]:
    """返回 {需求ID: (规格文件, 行号, 需求描述)}。"""
    found: dict[str, tuple[str, int, str]] = {}
    for path in sorted(SPEC_DIR.glob("*.md")):
        if path.name in SKIP_SPEC_FILES:
            continue
        for lineno, line in enumerate(path.read_text(encoding="utf-8").splitlines(), start=1):
            stripped = line.strip()
            # 只认「第一列就是需求 ID」的表格行；否则正文里「见 SPEC-XXX」这类交叉引用
            # 会被误判成需求定义（第一版脚本就踩过这个坑）。
            if not stripped.startswith("| SPEC-"):
                continue
            match = SPEC_ID.match(stripped[1:].strip())
            if not match:
                continue
            spec_id = match.group(0)
            if spec_id in found:
                continue
            cells = [cell.strip() for cell in line.strip().strip("|").split("|")]
            description = cells[1] if len(cells) > 1 else ""
            found[spec_id] = (path.name, lineno, description)
    return found


def test_references() -> dict[str, list[str]]:
    """返回 {需求ID: [引用它的测试文件]}。"""
    refs: dict[str, list[str]] = {}
    for path in sorted(ROOT.rglob("*Test.kt")):
        relative = path.as_posix()
        if "/build/" in relative:
            continue
        text = path.read_text(encoding="utf-8")
        for match in TEST_REF.finditer(text):
            spec_id = match.group(1)
            files = refs.setdefault(spec_id, [])
            rel = path.relative_to(ROOT).as_posix()
            if rel not in files:
                files.append(rel)
    return refs


def write_traceability(
    defined: dict[str, tuple[str, int, str]],
    refs: dict[str, list[str]],
) -> None:
    lines = [
        "# 规格追踪矩阵（自动生成）",
        "",
        "> 由 `python3 tools/spec_check.py --write` 生成，请勿手工编辑。",
        "",
        "| 需求 ID | 规格文件 | 需求 | 覆盖测试 |",
        "| --- | --- | --- | --- |",
    ]
    for spec_id in sorted(defined):
        file_name, _, description = defined[spec_id]
        tests = "<br>".join(f"`{t}`" for t in refs.get(spec_id, [])) or "—"
        lines.append(f"| {spec_id} | `{file_name}` | {description} | {tests} |")
    lines.append("")
    TRACEABILITY.write_text("\n".join(lines), encoding="utf-8")


def main() -> int:
    parser = argparse.ArgumentParser(description="规格↔测试追踪校验")
    parser.add_argument("--strict", action="store_true", help="未覆盖的需求也视为失败")
    parser.add_argument("--write", action="store_true", help="生成 specs/traceability.md")
    args = parser.parse_args()

    defined = defined_requirements()
    refs = test_references()

    undefined = sorted(set(refs) - set(defined))
    uncovered = sorted(set(defined) - set(refs))

    print(f"规格定义：{len(defined)} 条")
    print(f"被测试引用：{len(refs)} 条")
    print(f"覆盖：{len(defined) - len(uncovered)}/{len(defined)}")

    if undefined:
        print("\n[FAIL] 测试引用了未定义的需求：")
        for spec_id in undefined:
            print(f"  - {spec_id} ← {', '.join(refs[spec_id])}")

    if uncovered:
        print("\n[WARN] 已定义但尚无对应测试：")
        for spec_id in uncovered:
            file_name, lineno, description = defined[spec_id]
            print(f"  - {spec_id} ({file_name}:{lineno}) {description}")

    if args.write:
        write_traceability(defined, refs)
        print(f"\n已写入 {TRACEABILITY.relative_to(ROOT)}")

    if undefined:
        return 1
    if args.strict and uncovered:
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
