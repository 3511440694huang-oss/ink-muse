#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""墨语 1.7.0 静态审计：Android Chrome 移动分支契约的可机器检查项。

用法：python3 tools/audit_ui_170.py
退出码 0 = 通过，1 = 有 P0。
"""
import os
import re
import sys
from collections import Counter, defaultdict

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
UI = os.path.join(ROOT, "app/src/main/java/com/inkspire/muse/ui")

ALLOWED_FS = {22, 16, 14, 12}
SKIP_DIRS = {"theme"}  # 主题层自己定义字阶

fs_re = re.compile(r"fontSize\s*=\s*(\d+)\.sp")
lh_re = re.compile(r"lineHeight\s*=\s*(\d+)\.sp")
small_radius = re.compile(r"RoundedCornerShape\(\s*8\.dp\s*\)")
shadow_re = re.compile(r"\.shadow\(\s*(\d+)\.dp")
border_re = re.compile(r"\.border\(\s*1\.dp")


def kt_files():
    for base, dirs, files in os.walk(UI):
        rel = os.path.relpath(base, UI)
        if rel.split(os.sep)[0] in SKIP_DIRS:
            continue
        for f in files:
            if f.endswith(".kt"):
                yield os.path.join(base, f)


def main():
    p0 = []          # 必须修
    p1 = []          # 建议修
    hist = Counter()
    lh_hist = Counter()
    per_file_bad = defaultdict(list)

    for path in kt_files():
        rel = os.path.relpath(path, ROOT)
        src = open(path, encoding="utf-8").read()
        for m in fs_re.finditer(src):
            n = int(m.group(1))
            hist[n] += 1
            if n not in ALLOWED_FS:
                line = src[: m.start()].count("\n") + 1
                per_file_bad[rel].append((line, "fontSize=%d" % n))
                p0.append("%s:%d fontSize=%dsp（只允许 22/16/14/12）" % (rel, line, n))
        for m in lh_re.finditer(src):
            lh_hist[int(m.group(1))] += 1
        for m in small_radius.finditer(src):
            line = src[: m.start()].count("\n") + 1
            p1.append("%s:%d RoundedCornerShape(8.dp)（列表卡应 16/4，容器 24）" % (rel, line))
        for m in shadow_re.finditer(src):
            if int(m.group(1)) >= 4:
                continue  # 导航/浮层的 6-8dp 阴影允许
            line = src[: m.start()].count("\n") + 1
            p1.append("%s:%d shadow(%s.dp)（行卡不许投影）" % (rel, line, m.group(1)))
        for m in border_re.finditer(src):
            line = src[: m.start()].count("\n") + 1
            p1.append("%s:%d border(1.dp)（行卡不许描边）" % (rel, line))

    print("== 字号直方图 ==")
    for n, c in sorted(hist.items()):
        mark = "" if n in ALLOWED_FS else "  <-- 不在 22/16/14/12 内"
        print("  %2dsp x %-3d%s" % (n, c, mark))
    print("== 行高直方图 ==")
    for n, c in sorted(lh_hist.items()):
        print("  %2d x %-3d%s" % (n, c, "" if n in {28, 24, 20, 16} else "  <-- 不在 28/24/20/16 内"))

    print("\n== P0（%d）==" % len(p0))
    for line in p0:
        print("  " + line)
    print("\n== P1（%d）==" % len(p1))
    for line in p1:
        print("  " + line)
    print("\n结论：%s" % ("PASS" if not p0 else "FAIL"))
    return 0 if not p0 else 1


if __name__ == "__main__":
    sys.exit(main())
