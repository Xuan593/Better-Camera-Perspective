#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
gen_past_logs.py —— BCP 往期日志内置展示资源生成器（V1.8.1-Alpha 特别规划 · 方案 3）

母本（保持不变，供外部 Markdown 查看器 / VS Code / Git）：
    BBS扩展交付\\往期日志.md
生成物（打进 mod jar，由 BcpLogView 按块类型渲染）：
    src\\client\\resources\\assets\\better_camera_perspective\\doc\\past_logs.bcplog

格式（V1）：UTF-8 无 BOM、仅 LF、一行一块、块类型与大写字段以单个制表符分隔、
文件内不含空行（段落间距由渲染器负责）；首行为 `META\tsha256=<母本规范化内容 hash>`。
块类型：H1 / H2 / H3 / P / LI（含级别）/ QUOTE / CODE / HR，约定见《V1.8.1 新功能规划.md》5.2。

用法：
    python tools/gen_past_logs.py          # 按默认路径生成
    python tools/gen_past_logs.py --check  # 只校验生成物是否与母本同步（不同步退出码 1）

仅用标准库，离线可运行。
"""

import argparse
import hashlib
import os
import re
import sys

# ---------------- 样式约定（与 BcpLogView 渲染约定一致） ----------------
# 块级前缀与「行内样式结束后恢复」样式码；渲染器负责几何与装饰（色条/底纹/圆点/分隔线）。
BLOCK_STYLES = {
    "H1": ("\u00a7l", "\u00a7l"),
    "H2": ("\u00a76\u00a7l", "\u00a76\u00a7l"),
    "H3": ("\u00a7e\u00a7l", "\u00a7e\u00a7l"),
    "P": ("", "\u00a7r"),
    "LI": ("", "\u00a7r"),
    "QUOTE": ("\u00a77", "\u00a77"),
    "CODE": ("\u00a7b", "\u00a7b"),
}
BOLD = "\u00a7l"
CODE = "\u00a7b"

RE_FENCE = re.compile(r"^\s*```")
RE_HEAD = re.compile(r"^(#{1,6})\s+(.*)$")
RE_QUOTE = re.compile(r"^\s*>\s?(.*)$")
RE_LIST = re.compile(r"^(\s*)(?:[-*+]|\d+[.)])\s+(.*)$")
RE_HR = re.compile(r"^\s*(\*{3,}|-{3,}|_{3,})\s*$")

_warnings = []


def warn(msg):
    _warnings.append(msg)


def read_normalized(path):
    with open(path, "rb") as fh:
        raw = fh.read()
    if raw.startswith(b"\xef\xbb\xbf"):
        raw = raw[3:]
    text = raw.decode("utf-8", errors="replace")
    text = text.replace("\r\n", "\n").replace("\r", "\n")
    if text.endswith("\n"):
        text = text[:-1]
    return text


def sha256_of(text):
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def inline(text, cur):
    """行内 **加粗** / `行内代码` 转 § 格式码；cur 为当前层级样式码（闭合后恢复用）。

    闭合任何行内样式时显式输出 `§r + cur`，不依赖裸 §r（规避非白色基础色下
    §r 重置到默认色而非行色的风险，见规划第七节风险表）。
    """
    out = []
    i, n = 0, len(text)
    while i < n:
        if text[i] == "`":
            j = text.find("`", i + 1)
            if j == -1:
                warn("未闭合的行内代码：%s" % text[i:i + 24])
                out.append("`")
                i += 1
                continue
            out.append(CODE)
            out.append(text[i + 1:j])
            out.append("\u00a7r" + cur)
            i = j + 1
        elif text.startswith("**", i):
            j = text.find("**", i + 2)
            if j == -1:
                warn("未闭合的加粗：%s" % text[i:i + 24])
                out.append(text[i:i + 2])
                i += 2
                continue
            out.append(BOLD)
            out.append(inline(text[i + 2:j], BOLD + cur))
            out.append("\u00a7r" + cur)
            i = j + 2
        else:
            out.append(text[i])
            i += 1
    return "".join(out)


def block_line(btype, text, level=0):
    text = text.replace("\t", "    ")
    if btype == "CODE":
        # 代码块内容为字面量，不做行内转换（保留缩进与原始符号）
        return "CODE\t%s" % (BLOCK_STYLES["CODE"][0] + text)
    body = inline(text, BLOCK_STYLES[btype][1])
    prefix = BLOCK_STYLES[btype][0]
    if prefix and body.strip():
        body = prefix + body
    if btype == "LI":
        return "LI\t%d\t%s" % (level, body)
    return "%s\t%s" % (btype, body)


def parse(text):
    """扫描行块：标题/引用/列表（级别 = 前导空格 ÷ 2 + 1）/围栏代码块/分隔线；
    空行全部吞掉；普通续行合并进前一个 P / LI 块（空格连接）。"""
    blocks = []
    lines = text.split("\n")
    i, n = 0, len(lines)
    in_code = False
    while i < n:
        line = lines[i]
        if RE_FENCE.match(line):
            in_code = not in_code
            i += 1
            continue
        if in_code:
            blocks.append(("CODE", 0, line))
            i += 1
            continue
        if not line.strip():
            i += 1
            continue
        m = RE_HEAD.match(line)
        if m:
            depth = len(m.group(1))
            if depth <= 3:
                blocks.append(("H%d" % depth, 0, m.group(2).strip()))
            else:
                warn("第 %d 行：%d 级标题降级为正文：%s" % (i + 1, depth, line[:40]))
                blocks.append(("P", 0, m.group(2).strip()))
            i += 1
            continue
        if RE_HR.match(line):
            blocks.append(("HR", 0, ""))
            i += 1
            continue
        m = RE_QUOTE.match(line)
        if m:
            blocks.append(("QUOTE", 0, m.group(1)))
            i += 1
            continue
        m = RE_LIST.match(line)
        if m:
            level = min(3, len(m.group(1)) // 2 + 1)
            blocks.append(("LI", level, m.group(2)))
            i += 1
            continue
        # 普通段落 / 续行
        text = line.strip()
        if blocks and blocks[-1][0] in ("P", "LI"):
            prev = blocks[-1]
            blocks[-1] = (prev[0], prev[1], prev[2] + " " + text)
        else:
            blocks.append(("P", 0, text))
        i += 1
    if in_code:
        warn("围栏代码块未闭合，已忽略尾部")
    return blocks


def generate(md_text):
    blocks = parse(md_text)
    out = ["META\tsha256=%s" % sha256_of(md_text)]
    for btype, level, text in blocks:
        if btype == "HR":
            out.append("HR\t")
        else:
            out.append(block_line(btype, text, level))
    return "\n".join(out) + "\n"


def default_paths():
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    md = os.path.join(root, "BBS扩展交付", "往期日志.md")
    out = os.path.join(root, "src", "client", "resources", "assets",
                       "better_camera_perspective", "doc", "past_logs.bcplog")
    return md, out


def main():
    ap = argparse.ArgumentParser(description="生成 BCP 往期日志内置展示资源 past_logs.bcplog")
    ap.add_argument("--md", help="母本 .md 路径（默认 BBS扩展交付\\往期日志.md）")
    ap.add_argument("--out", help="输出 .bcplog 路径（默认 src\\...\\doc\\past_logs.bcplog）")
    ap.add_argument("--check", action="store_true",
                    help="只比对母本 hash 与生成物 META 行，不一致/缺失退出码 1")
    args = ap.parse_args()

    md_path, out_path = default_paths()
    if args.md:
        md_path = args.md
    if args.out:
        out_path = args.out

    md_text = read_normalized(md_path)
    digest = sha256_of(md_text)

    if args.check:
        if not os.path.exists(out_path):
            print("CHECK FAIL: 生成物不存在：%s" % out_path)
            return 1
        with open(out_path, "rb") as fh:
            raw = fh.read()
        first = raw.decode("utf-8", errors="replace").split("\n", 1)[0]
        ok = first == "META\tsha256=%s" % digest
        print(("CHECK OK: %s" if ok else "CHECK FAIL: 母本已更新（或生成物损坏），请重新运行生成器") % out_path)
        return 0 if ok else 1

    content = generate(md_text)
    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    with open(out_path, "w", encoding="utf-8", newline="\n") as fh:
        fh.write(content)

    print("母本: %s（%d 字符）" % (md_path, len(md_text)))
    print("生成: %s（%d 行）" % (out_path, content.count("\n")))
    print("sha256: %s" % digest)
    if _warnings:
        print("警告 %d 条：" % len(_warnings))
        for w in _warnings:
            print("  - %s" % w)
    else:
        print("警告: 无")


if __name__ == "__main__":
    sys.exit(main())
