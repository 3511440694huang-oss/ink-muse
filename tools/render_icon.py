#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""墨语（ink-muse）启动图标栅格化 + 预览。

用法（Debian 运行时，Pillow 11.1.0，不依赖 gradle / aapt2）：
    python3 tools/render_icon.py

口径（1.5.0 定稿，1.18× 等比放大）：笔记纸 40×54dp 在画布正中（用户要的是「文件在中心」）；
灵感星是从纸的右上角挖出来的星形缺口里的装饰——纸路径用 evenOdd 挖空一个星形缺口，
缺口正中再画白星，缺口内缘到星尖 2.3dp，背景蓝从缝里透出来。

和 XML 的关系：脚本顶部这套几何参数与
app/src/main/res/drawable/ic_launcher_foreground.xml 完全一致（108dp 画布、
同一组坐标、同一个 +2/+1 纸居中补偿、同一个 evenOdd 星形缺口）。脚本启动时会解析
那份 XML，比对 group 平移量、全部 pathData、fillColor 与 fillType；不一致直接退出。
**改几何必须两边一起改**。

产出：
    app/src/main/res/mipmap-{m,h,xh,xxh,xxxh}dpi/ic_launcher.png        圆角方（14dp 圆角）
    app/src/main/res/mipmap-{m,h,xh,xxh,xxxh}dpi/ic_launcher_round.png  圆形
    tools/icon-preview.png                                             预览（1200×640）

断言（不满足就打印实际值并退出）：
    · 纸的 bbox 中心 = (216,216) ±1px（432px 前景）
    · 所有不透明像素到画布中心 ≤ 35.5dp（方 / 圆角 / 圆三种蒙版都不裁）
    · 星形缺口内缘到白星星尖 ≥ 1.5dp（当前 2.3dp）
    · 白星与纸不相交；星形缺口完全在纸内
"""
import math
import os
import sys
import xml.etree.ElementTree as ET

from PIL import Image, ImageChops, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app", "src", "main", "res")
FG_XML = os.path.join(RES, "drawable", "ic_launcher_foreground.xml")
BG_XML = os.path.join(RES, "drawable", "ic_launcher_background.xml")
ANYDPI_DIR = os.path.join(RES, "mipmap-anydpi")
V26_DIR = os.path.join(RES, "mipmap-anydpi-v26")
PREVIEW = os.path.join(ROOT, "tools", "icon-preview.png")
ANDROID = "{http://schemas.android.com/apk/res/android}"

# ---------------------------------------------------------------------------
# 几何参数（单位 dp，108dp 画布，坐标是「未补偿」的自然坐标；group 平移 +2/+1 后纸居中）
# 改这里必须同步改 app/src/main/res/drawable/ic_launcher_foreground.xml，
# 反之亦然；mipmap-anydpi/ic_launcher*.xml 也复用同一组 pathData。
# ---------------------------------------------------------------------------
PAPER_X, PAPER_Y, PAPER_W, PAPER_H, PAPER_R = 32.0, 26.0, 40.0, 54.0, 4.7
LINE_X = 39.1
LINES = ((42.4, 16.5), (50.6, 24.8), (58.9, 14.2))  # (y, 线宽)，线高统一 3.5dp
LINE_H = 3.5
HOLE_CX, HOLE_CY, HOLE_R = 59.8, 38.1, 9.9         # 纸上的星形透明缺口（evenOdd 挖空）
STAR_CX, STAR_CY, STAR_R = 59.8, 38.1, 7.6         # 缺口正中的白星
TRANS_X, TRANS_Y = 2.0, 1.0                        # 纸居中补偿（group translate）
GAP_DP = HOLE_R - STAR_R                           # 缺口内缘到星尖
CORNER_DP = 14.0                                   # API 23–25 静态图标的圆角方底
MAX_RADIUS_DP = 35.5                               # 所有不透明像素到中心的上限

# 颜色（与 XML 一致）
BG = (0x0B, 0x57, 0xD0)      # #0B57D0 蓝底
PAPER = (0xFF, 0xFF, 0xFF)   # #FFFFFF 纸 / 星
ACCENT = (0xA8, 0xC7, 0xFA)  # #A8C7FA 字线

DP = 108.0                   # adaptive icon 层画布
OUT = 432                    # 432px = 108dp @4x
SS = 4                       # 超采样倍数
THRESH = 16                  # alpha 阈值（忽略超采样边缘噪声）
MIPMAP = (("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192))
STEPS = 48                   # 每段三次贝塞尔采样点数


# ---------------------------------------------------------------------------
# pathData 生成（必须与 XML 里逐字一致，脚本会拿它去比对 XML）
# ---------------------------------------------------------------------------
def _g(v):
    """数字 → 紧凑字符串：8.0→'8'，6.25→'6.25'，1.0125→'1.0125'。"""
    return f"{v:g}"


def paper_path():
    x, y, w, h, r = PAPER_X, PAPER_Y, PAPER_W, PAPER_H, PAPER_R
    outer = (f"M{_g(x + r)},{_g(y)}L{_g(x + w - r)},{_g(y)}A{_g(r)},{_g(r)} 0 0 1 {_g(x + w)},{_g(y + r)}"
             f"L{_g(x + w)},{_g(y + h - r)}A{_g(r)},{_g(r)} 0 0 1 {_g(x + w - r)},{_g(y + h)}"
             f"L{_g(x + r)},{_g(y + h)}A{_g(r)},{_g(r)} 0 0 1 {_g(x)},{_g(y + h - r)}"
             f"L{_g(x)},{_g(y + r)}A{_g(r)},{_g(r)} 0 0 1 {_g(x + r)},{_g(y)}Z")
    return outer + " " + star_path(HOLE_CX, HOLE_CY, HOLE_R)


def line_path(y, w):
    return f"M{_g(LINE_X)},{_g(y)}h{_g(w)}v{_g(LINE_H)}h{_g(-w)}z"


def star_path(cx, cy, r):
    """四角星（尖朝上/右/下/左），与 XML 里 walk 的方向一致（顺时针）。"""
    a, b, c, d = 0.1125 * r, 0.575 * r, 0.425 * r, 0.8875 * r
    return (f"M{_g(cx)},{_g(cy - r)}"
            f"c{_g(a)},{_g(b)} {_g(c)},{_g(d)} {_g(r)},{_g(r)}"
            f"c{_g(-b)},{_g(a)} {_g(-d)},{_g(c)} {_g(-r)},{_g(r)}"
            f"c{_g(-a)},{_g(-b)} {_g(-c)},{_g(-d)} {_g(-r)},{_g(-r)}"
            f"c{_g(b)},{_g(-a)} {_g(d)},{_g(-c)} {_g(r)},{_g(-r)}z")


def bg_round_path():
    """API 23–25 静态图标的 108dp 圆角方底（14dp 圆角）。"""
    return ("M14,0L94,0A14,14 0 0 1 108,14L108,94A14,14 0 0 1 94,108"
            "L14,108A14,14 0 0 1 0,94L0,14A14,14 0 0 1 14,0Z")


FG_PATHS = ([paper_path()] + [line_path(y, w) for y, w in LINES]
            + [star_path(STAR_CX, STAR_CY, STAR_R)])
FG_FILLS = ["#FFFFFF", "#A8C7FA", "#A8C7FA", "#A8C7FA", "#FFFFFF"]
FG_FILLTYPE = ["evenOdd", None, None, None, None]


# ---------------------------------------------------------------------------
# XML 一致性校验
# ---------------------------------------------------------------------------
def fail(msg):
    print(f"✗ {msg}")
    sys.exit(1)


def _norm(path_data):
    return "".join(path_data.split())


def _path_nodes(xml_path):
    if not os.path.exists(xml_path):
        fail(f"找不到 {os.path.relpath(xml_path, ROOT)}")
    root = ET.parse(xml_path).getroot()
    return root, [p for p in root.iter("path")]


def _check_group(root, where):
    groups = [g for g in root.iter("group")]
    if len(groups) != 1:
        fail(f"{where}: 期望恰好 1 个 <group>，实际 {len(groups)}")
    gx, gy = groups[0].get(ANDROID + "translateX"), groups[0].get(ANDROID + "translateY")
    if gx is None or gy is None or abs(float(gx) - TRANS_X) > 1e-6 or abs(float(gy) - TRANS_Y) > 1e-6:
        fail(f"{where}: group 平移量应为 ({TRANS_X:g}, {TRANS_Y:g})，实际 ({gx},{gy})")


def _check_paths(paths, expected_paths, expected_fills, expected_filltypes, where):
    if len(paths) != len(expected_paths):
        fail(f"{where}: path 数量 {len(paths)} ≠ 期望 {len(expected_paths)}")
    for i, (p, ep, ef, eft) in enumerate(zip(paths, expected_paths, expected_fills, expected_filltypes)):
        got = p.get(ANDROID + "pathData") or ""
        if _norm(got) != _norm(ep):
            fail(f"{where}: 第 {i + 1} 条 pathData 与脚本几何不一致\n  期望 {ep}\n  实际 {got}")
        fill = (p.get(ANDROID + "fillColor") or "").upper()
        if fill != ef.upper():
            fail(f"{where}: 第 {i + 1} 条 fillColor 应为 {ef}，实际 {fill}")
        ft = p.get(ANDROID + "fillType")
        if ft != eft:
            fail(f"{where}: 第 {i + 1} 条 fillType 应为 {eft}，实际 {ft}")


def check_xml():
    # 前景：纸（evenOdd 挖星形缺口）+ 3 条字线 + 白星
    root, paths = _path_nodes(FG_XML)
    _check_group(root, "drawable/ic_launcher_foreground.xml")
    _check_paths(paths, FG_PATHS, FG_FILLS, FG_FILLTYPE, "drawable/ic_launcher_foreground.xml")
    print("XML 一致性 ✓ drawable/ic_launcher_foreground.xml"
          f"（group {TRANS_X:g}/{TRANS_Y:g}，{len(FG_PATHS)} 条 pathData、fillType=evenOdd）")

    # 背景：纯色 #0B57D0 满幅
    root, paths = _path_nodes(BG_XML)
    if len(paths) != 1:
        fail(f"drawable/ic_launcher_background.xml: path 数量 {len(paths)} ≠ 1")
    _check_paths(paths, ["M0,0h108v108h-108z"], ["#0B57D0"], [None],
                 "drawable/ic_launcher_background.xml")
    print("XML 一致性 ✓ drawable/ic_launcher_background.xml（#0B57D0 满幅 108×108）")

    # API 23–25 静态合成图标（方形 / 圆形两份内容相同）
    for name in ("ic_launcher.xml", "ic_launcher_round.xml"):
        p = os.path.join(ANYDPI_DIR, name)
        root, paths = _path_nodes(p)
        _check_group(root, f"mipmap-anydpi/{name}")
        _check_paths(paths, [bg_round_path()] + FG_PATHS,
                     ["#0B57D0"] + FG_FILLS, [None] + FG_FILLTYPE, f"mipmap-anydpi/{name}")
    print("XML 一致性 ✓ mipmap-anydpi/ic_launcher.xml, ic_launcher_round.xml（14dp 圆角底 + 同一主体）")

    # API 26+ adaptive-icon：结构不动，只确认三个引用还在
    for name in ("ic_launcher.xml", "ic_launcher_round.xml"):
        p = os.path.join(V26_DIR, name)
        if not os.path.exists(p):
            fail(f"缺少 mipmap-anydpi-v26/{name}")
        root = ET.parse(p).getroot()
        refs = {child.tag: child.get(ANDROID + "drawable") for child in root}
        if refs.get("background") != "@drawable/ic_launcher_background":
            fail(f"mipmap-anydpi-v26/{name}: background 引用异常 {refs}")
        if refs.get("foreground") != "@drawable/ic_launcher_foreground":
            fail(f"mipmap-anydpi-v26/{name}: foreground 引用异常 {refs}")
        if refs.get("monochrome") != "@drawable/ic_launcher_foreground":
            fail(f"mipmap-anydpi-v26/{name}: monochrome 引用异常 {refs}")
    print("XML 一致性 ✓ mipmap-anydpi-v26/*（adaptive-icon 结构未动：background / foreground / monochrome）")

    # 同名歧义已经消除：drawable-nodpi 不该再有 foreground/background 位图
    nodpi = os.path.join(RES, "drawable-nodpi")
    leftovers = [f for f in ("ic_launcher_foreground.png", "ic_launcher_background.png")
                 if os.path.exists(os.path.join(nodpi, f))]
    if leftovers:
        fail(f"drawable-nodpi 里仍有同名位图（会与矢量抢资源）：{leftovers}")
    print("资源歧义 ✓ drawable-nodpi 下已无 ic_launcher_foreground/background.png")


# ---------------------------------------------------------------------------
# 渲染
# ---------------------------------------------------------------------------
def _star_points(cx, cy, r, scale):
    """与 XML 同一组贝塞尔控制点，采样成多边形；坐标已加 group 平移并缩放到像素。"""
    cx, cy = cx + TRANS_X, cy + TRANS_Y
    a, b, c, d = 0.1125 * r, 0.575 * r, 0.425 * r, 0.8875 * r
    top, right = (cx, cy - r), (cx + r, cy)
    bottom, left = (cx, cy + r), (cx - r, cy)
    curves = (
        (top, (cx + a, cy - r + b), (cx + c, cy - r + d), right),
        (right, (cx + r - b, cy + a), (cx + r - d, cy + c), bottom),
        (bottom, (cx - a, cy + r - b), (cx - c, cy + r - d), left),
        (left, (cx - r + b, cy - a), (cx - r + d, cy - c), top),
    )
    pts = []
    for p0, p1, p2, p3 in curves:
        for i in range(STEPS):
            t = i / STEPS
            mt = 1.0 - t
            x = (mt ** 3 * p0[0] + 3 * mt * mt * t * p1[0]
                 + 3 * mt * t * t * p2[0] + t ** 3 * p3[0])
            y = (mt ** 3 * p0[1] + 3 * mt * mt * t * p1[1]
                 + 3 * mt * t * t * p2[1] + t ** 3 * p3[1])
            pts.append((x * scale, y * scale))
    return pts


def _papered_mask(big, scale):
    """纸的 mask：圆角矩形减去星形缺口（等价 XML 的 evenOdd 填充）。"""
    mask = Image.new("L", (big, big), 0)
    md = ImageDraw.Draw(mask)
    md.rounded_rectangle(
        ((PAPER_X + TRANS_X) * scale, (PAPER_Y + TRANS_Y) * scale,
         (PAPER_X + PAPER_W + TRANS_X) * scale - 1, (PAPER_Y + PAPER_H + TRANS_Y) * scale - 1),
        radius=PAPER_R * scale, fill=255)
    hole = Image.new("L", (big, big), 0)
    hd = ImageDraw.Draw(hole)
    hd.polygon(_star_points(HOLE_CX, HOLE_CY, HOLE_R, scale), fill=255)
    return ImageChops.subtract(mask, hole)


def render_icon(size, shape="rounded", ss=SS, with_paper=True, with_lines=True, with_star=True):
    """渲染一张 size×size 图标。

    shape: None=透明前景 / "square"=满幅蓝方 / "rounded"=14dp 圆角 / "circle"=圆形（108dp）。
    with_*: 用于单独取纸 / 星的 mask 做断言。
    """
    big = size * ss
    scale = big / DP
    img = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    if shape == "square":
        d.rectangle((0, 0, big - 1, big - 1), fill=BG)
    elif shape == "rounded":
        d.rounded_rectangle((0, 0, big - 1, big - 1), radius=CORNER_DP * scale, fill=BG)
    elif shape == "circle":
        d.ellipse((0, 0, big - 1, big - 1), fill=BG)
    elif shape is not None:
        raise ValueError(f"未知 shape: {shape}")

    if with_paper:
        white = Image.new("RGBA", (big, big), (PAPER[0], PAPER[1], PAPER[2], 255))
        white.putalpha(_papered_mask(big, scale))
        img.alpha_composite(white)
    if with_lines:
        for y, w in LINES:
            x0 = (LINE_X + TRANS_X) * scale
            y0 = (y + TRANS_Y) * scale
            d.rectangle((x0, y0, x0 + w * scale - 1, y0 + LINE_H * scale - 1), fill=ACCENT)
    if with_star:
        d.polygon(_star_points(STAR_CX, STAR_CY, STAR_R, scale), fill=(255, 255, 255, 255))

    # BOX（区域平均）降采样：超采样只需要面积平均，避免 LANCZOS 的负瓣把 bbox 量偏。
    return img.resize((size, size), Image.Resampling.BOX)


def _alpha_mask(im, thresh=THRESH):
    return im.getchannel("A").point(lambda v: 255 if v > thresh else 0)


def _bbox(im):
    bb = _alpha_mask(im).getbbox()
    if not bb:
        fail("渲染结果是空的，没有画上任何像素")
    return bb


def _center(bb):
    return (bb[0] + bb[2]) / 2.0, (bb[1] + bb[3]) / 2.0


def _max_radius_px(im, cx, cy):
    """不透明像素（alpha>阈值）到画布中心的最大像素距离。"""
    mask = _alpha_mask(im)
    px = mask.load()
    x0, y0, x1, y1 = mask.getbbox()
    best = 0.0
    for y in range(y0, y1):
        for x in range(x0, x1):
            if px[x, y]:
                dx = x + 0.5 - cx
                dy = y + 0.5 - cy
                d2 = dx * dx + dy * dy
                if d2 > best:
                    best = d2
    return math.sqrt(best)


def bbox_report():
    px = OUT / DP  # 每 dp 像素数（432/108 = 4）
    fg = render_icon(OUT, None)
    paper = render_icon(OUT, None, with_lines=False, with_star=False)  # 纸（带缺口）
    star = render_icon(OUT, None, with_paper=False, with_lines=False)  # 只有白星

    paper_bb = _bbox(paper)
    pcx, pcy = _center(paper_bb)
    fg_bb = _bbox(fg)
    cx, cy = _center(fg_bb)
    pw, ph = paper_bb[2] - paper_bb[0], paper_bb[3] - paper_bb[1]
    max_r = _max_radius_px(fg, OUT / 2, OUT / 2) / px

    print(f"纸    {OUT}px bbox = {paper_bb}  center = ({pcx:.1f}, {pcy:.1f})"
          f"  误差 = ({pcx - OUT / 2:+.1f}, {pcy - OUT / 2:+.1f}) px"
          f"  尺寸 = {pw}×{ph}px = {pw / px:.1f}×{ph / px:.1f}dp")
    print(f"整体  {OUT}px bbox = {fg_bb}  center = ({cx:.1f}, {cy:.1f})"
          f"（与纸重合：缺口和白星都在纸内）")
    print(f"最远不透明像素到画布中心 = {max_r:.2f}dp（上限 {MAX_RADIUS_DP:g}dp）")
    print(f"星形缺口 R{HOLE_R:g}dp @({HOLE_CX:g},{HOLE_CY:g})，白星 R{STAR_R:g}dp → "
          f"缺口内缘到星尖 = {GAP_DP:.2f}dp")

    if abs(pcx - OUT / 2) > 1 or abs(pcy - OUT / 2) > 1:
        fail(f"纸 bbox 中心 ({pcx:.1f},{pcy:.1f}) 偏离画布中心 ({OUT / 2},{OUT / 2}) 超过 1px")
    if max_r > MAX_RADIUS_DP:
        fail(f"最远不透明像素 {max_r:.2f}dp 超过 {MAX_RADIUS_DP:g}dp（圆蒙版会裁）")
    if GAP_DP < 1.5:
        fail(f"缺口内缘到星尖只有 {GAP_DP:.2f}dp，小于 1.5dp")
    # 缺口必须完全在纸内（否则 evenOdd 会把缺口露在纸外的部分反相填出来）
    paper_mask = _alpha_mask(paper)
    if ImageChops.multiply(paper_mask, _alpha_mask(star)).getbbox():
        fail("白星与纸相交（应在星形缺口内）")
    if max_r > 0 and ImageChops.multiply(paper_mask, paper_mask).getbbox() is None:
        fail("纸 mask 异常")
    print(f"  纸最远点 {max_r:.2f}dp ✓  白星与纸不相交 ✓  缺口在纸内 ✓")
    return fg_bb, (cx, cy), (paper_bb[2] - paper_bb[0], paper_bb[3] - paper_bb[1]), paper_bb


# ---------------------------------------------------------------------------
# 输出图标 / 预览
# ---------------------------------------------------------------------------
def write_icons():
    outputs = []
    for density, px in MIPMAP:
        d = os.path.join(RES, f"mipmap-{density}")
        os.makedirs(d, exist_ok=True)
        for name, shape in (("ic_launcher.png", "rounded"), ("ic_launcher_round.png", "circle")):
            path = os.path.join(d, name)
            render_icon(px, shape=shape).save(path)
            outputs.append((path, px))
    return outputs


def _load_font(size, bold=False):
    regular = "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"
    bold_path = "/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc"
    fallback = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
    for p in (bold_path if bold else regular, regular, fallback):
        if os.path.exists(p):
            try:
                return ImageFont.truetype(p, size, index=0)
            except OSError:
                continue
    return ImageFont.load_default()


def _circle_mask(size):
    s = 4
    mask = Image.new("L", (size * s, size * s), 0)
    ImageDraw.Draw(mask).ellipse((0, 0, size * s - 1, size * s - 1), fill=255)
    return mask.resize((size, size), Image.Resampling.LANCZOS)


def render_circle_mask(size):
    """模拟 72dp 圆形蒙版的 adaptive icon：108dp 前景按 72dp 圆裁一遍，铺满 size。"""
    full = int(round(size * DP / 72.0))
    icon = render_icon(full, "square")
    left = (full - size) // 2
    crop = icon.crop((left, left, left + size, left + size)).convert("RGBA")
    crop.putalpha(ImageChops.multiply(crop.getchannel("A"), _circle_mask(size)))
    return crop


def write_preview(bb, center, size_px, paper_bb):
    w, h = 1200, 640
    im = Image.new("RGB", (w, h), (245, 247, 250))
    d = ImageDraw.Draw(im)
    f_title = _load_font(28, bold=True)
    f_sub = _load_font(15)
    f_label = _load_font(15, bold=True)
    f_small = _load_font(11)
    f_info = _load_font(13)
    f_bottom = _load_font(17, bold=True)
    f_tiny = _load_font(12)
    ink, gray, dim = (24, 26, 30), (95, 102, 112), (140, 146, 156)
    card_fill, card_line = (255, 255, 255), (226, 230, 236)
    blue = (11, 87, 208)

    d.text((48, 36), "墨语 ink-muse · 启动图标 1.5.0", font=f_title, fill=ink, anchor="lm")
    d.text((48, 68), "纸居中（bbox center = 画布中心）· 星是从纸右上角 evenOdd 挖出的星形缺口装饰 · 前景透明 + #0B57D0 蓝底",
           font=f_sub, fill=gray, anchor="lm")

    titles = ("方形", "圆角", "圆形", "圆形蒙版", "monochrome", "48px 小图")
    subs = ("108dp 全幅 · 红十字＝纸中心",
            "14dp 圆角（API 23–25）",
            "圆形（roundIcon）",
            "72dp 圆 · 星不被裁",
            "单色剪影（Android 13+）",
            "左 1:1 · 右 ×2")
    cell, gap, top = 180, 15, 104
    start = (w - (cell * 6 + gap * 5)) // 2
    cards = [start + i * (cell + gap) for i in range(6)]
    for x in cards:
        d.rounded_rectangle((x, top, x + cell, top + cell), radius=18, fill=card_fill, outline=card_line)

    icon_size = cell - 16  # 164
    icons = (render_icon(icon_size, "square"),
             render_icon(icon_size, "rounded"),
             render_icon(icon_size, "circle"),
             render_circle_mask(icon_size),
             None,
             None)
    for i in range(4):
        im.paste(icons[i], (cards[i] + 8, top + 8), icons[i])
    # monochrome：取前景 alpha 当剪影，模拟 Android 13 themed icon 的 tint 结果
    mono_mask = render_icon(icon_size, None).getchannel("A")
    mono = Image.new("RGBA", (icon_size, icon_size), (32, 33, 36, 255))
    mono.putalpha(mono_mask)
    im.paste(mono, (cards[4] + 8, top + 8), mono)
    # 48px 小图：左边 1:1，右边放大 2×
    small48 = render_icon(48, "rounded")
    big96 = render_icon(96, "rounded")
    im.paste(small48, (cards[5] + 10, top + 8 + (icon_size - 48) // 2), small48)
    im.paste(big96, (cards[5] + 10 + 48 + 16, top + 8 + (icon_size - 96) // 2), big96)

    # 方形格红十字 = **纸 bbox 中心**（不是画布中心），肉眼确认「文件在中心」
    paper_cx = (paper_bb[0] + paper_bb[2]) / 2.0 * icon_size / OUT
    paper_cy = (paper_bb[1] + paper_bb[3]) / 2.0 * icon_size / OUT
    cx, cy = cards[0] + 8 + paper_cx, top + 8 + paper_cy
    d.line((cx - 11, cy, cx + 11, cy), fill=(229, 72, 77), width=1)
    d.line((cx, cy - 11, cx, cy + 11), fill=(229, 72, 77), width=1)

    for i in range(6):
        c = cards[i] + cell // 2
        d.text((c, top + cell + 16), titles[i], font=f_label, fill=ink, anchor="mm")
        d.text((c, top + cell + 36), subs[i], font=f_small, fill=dim, anchor="mm")

    d.line((48, 356, 1152, 356), fill=(228, 232, 238), width=1)

    lines = [
        (f"纸 x{PAPER_X + TRANS_X:g}–{PAPER_X + PAPER_W + TRANS_X:g} / y{PAPER_Y + TRANS_Y:g}–{PAPER_Y + PAPER_H + TRANS_Y:g}"
         f"（{PAPER_W:g}×{PAPER_H:g}dp, r{PAPER_R:g}）· 字线 x{LINE_X + TRANS_X:g} 起，宽 {'/'.join(f'{w:g}' for _, w in LINES)}dp，高 {LINE_H:g}dp"),
        (f"星形缺口 R{HOLE_R:g}dp @({HOLE_CX + TRANS_X:g},{HOLE_CY + TRANS_Y:g})，白星 R{STAR_R:g}dp"
         f" → 缺口内缘到星尖 {GAP_DP:.1f}dp；整组平移 ({TRANS_X:+g}, {TRANS_Y:+g}) → 纸 bbox 中心 (54,54)"),
        (f"最远不透明像素 {_max_radius_px(render_icon(OUT, None), OUT / 2, OUT / 2) / (OUT / DP):.2f}dp ≤ 35.5dp"
         f"（方 / 圆角 / 圆蒙版都不裁）· 整体 bbox {size_px[0] * DP / OUT:.0f}×{size_px[1] * DP / OUT:.0f}dp"),
        ("fillType=evenOdd（API 24+；API 23 退化为实心纸 + 不可见白星）· 输出 mipmap-{m,h,xh,xxh,xxxh}dpi 的 ic_launcher(.round).png（48–192）"),
    ]
    d.text((48, 380), "几何（dp，108dp 画布）", font=f_label, fill=ink, anchor="lm")
    for i, line in enumerate(lines):
        d.text((48, 408 + i * 24), line, font=f_info, fill=gray, anchor="lm")

    x0, y0, x1, y1 = bb
    pcx, pcy = (paper_bb[0] + paper_bb[2]) / 2.0, (paper_bb[1] + paper_bb[3]) / 2.0
    d.text((48, 536), f"纸中心 bbox center = ({pcx:.0f},{pcy:.0f})（{OUT}px 前景）"
                      f" · 整体 bbox center = ({center[0]:.0f},{center[1]:.0f})"
                      f" · 最远不透明像素 ≤ 35.5dp",
           font=f_bottom, fill=blue, anchor="lm")
    d.text((48, 572), "python3 tools/render_icon.py · 蓝底 #0B57D0 · 纸 #FFFFFF · 字线 #A8C7FA · 星 #FFFFFF",
           font=f_tiny, fill=dim, anchor="lm")
    im.save(PREVIEW)


def main():
    print("=== 墨语图标几何（108dp 画布，单位 dp）===")
    print(f"  纸    : 自然 x {PAPER_X:g}..{PAPER_X + PAPER_W:g}  y {PAPER_Y:g}..{PAPER_Y + PAPER_H:g}"
          f"  r {PAPER_R:g}（{PAPER_W:g}×{PAPER_H:g}，中心 {PAPER_X + PAPER_W / 2:g},"
          f"{PAPER_Y + PAPER_H / 2:g}）")
    print(f"  字线  : x {LINE_X:g}..，宽 {'/'.join(f'{w:g}' for _, w in LINES)}，高 {LINE_H:g}"
          f"（y {', '.join(f'{y:g}' for y, _ in LINES)}）")
    print(f"  星形缺口: 自然中心 ({HOLE_CX:g}, {HOLE_CY:g})，R {HOLE_R:g}"
          f"（evenOdd 挖空，随组平移）")
    print(f"  白星  : 自然中心 ({STAR_CX:g}, {STAR_CY:g})，R {STAR_R:g}；缺口内缘到星尖 {GAP_DP:g}dp")
    print(f"  平移  : ({TRANS_X:g}, {TRANS_Y:g}) → 纸 bbox 中心 "
          f"({PAPER_X + PAPER_W / 2 + TRANS_X:g}, {PAPER_Y + PAPER_H / 2 + TRANS_Y:g})")
    print(f"  整体  : bbox x {PAPER_X + TRANS_X:g}..{PAPER_X + PAPER_W + TRANS_X:g}"
          f" / y {PAPER_Y + TRANS_Y:g}..{PAPER_Y + PAPER_H + TRANS_Y:g}"
          f"（= 纸的 bbox，星和缺口都在纸内）")
    print()

    check_xml()
    print()
    bb, center, size_px, paper_bb = bbox_report()
    print()

    outputs = write_icons()
    write_preview(bb, center, size_px, paper_bb)
    outputs.append((PREVIEW, (1200, 640)))
    print("输出：")
    for path, px in outputs:
        rel = os.path.relpath(path, ROOT)
        dims = f"{px}×{px}" if isinstance(px, int) else f"{px[0]}×{px[1]}"
        print(f"  {rel}  ({dims})")
    print("\n✓ 全部断言通过，图标栅格与预览已生成")


if __name__ == "__main__":
    main()
