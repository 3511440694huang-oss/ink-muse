#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""墨语（ink-muse）待办小组件预览图栅格化。

用法（Debian 运行时，Pillow 11.1.0；不依赖 gradle / aapt2）：
    python3 tools/render_widget_preview.py

产出：
    app/src/main/res/drawable-nodpi/widget_todo_preview.png   440×440（220dp @2x）

为什么要这张图：
    Android 12+ 的组件选择器读 appwidget-provider 的 android:previewImage（API 31 起）；
    宿主同时支持 previewLayout 时后者优先（AOSP attrs.xml：previewLayout
    「will take precedence over the previewImage on supported widget hosts」），
    两者都留：能渲染实时布局的宿主用 XML（中文本地化、跟主题），其余宿主用本图兜底。
    见 res/xml/widget_todo_info.xml。

口径（对齐 res/drawable/widget_bg_light.xml + res/layout/widget_todo.xml 的浅色真机形态）：
    卡片  #FFFFFF 白底、20dp 圆角（220dp 卡片上约 40px）、1dp 描边 #0F000000（≈ rgba(0,0,0,0.06)）
    标题  「Today 2/4」#1F1F1F（widget_text_primary），26px ≈ 13sp@2x
    ＋    #0B57D0（widget_accent）
    待办  #444746（widget_text_secondary）；勾选圈 = 空心描边圆 #0B57D0、2px
    行高  64px（32dp@2x）、左内边距 32px、圈直径 40px、标题/待办字号 26px / 24px
内容（2×2 形态，跟真实组件一致）：标题「Today 2/4」+ 右上「＋」+ 4 行（勾选圈 + 待办文字）。
    不画 due 槽：WidgetRender 对宽度 < 200dp 的 2×2 会隐藏 due（narrow），预览图照这条真实行为，
    不凭空画一个真机上看不到的字段。

**为什么全是英文，没有中文**：
    PIL 只能用系统装的字体。DejaVu 系（fc-list 里唯一成体系的 sans）没有 CJK 字形，
    画「今天 2/4」「买牛奶」会全变成 .notdef 方框（豆腐块）；Painting Noto CJK 在本机没装，
    仓库也不引第三方字体（零依赖红线）。所以预览图文案一律英文/数字，脚本会断言全 ASCII，
    防止以后有人加中文再踩一次方框。真实组件的中文由 Android 系统字体（Noto Sans CJK）渲染，不受影响。
"""
import os
import subprocess
import sys

from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_DIR = os.path.join(ROOT, "app", "src", "main", "res", "drawable-nodpi")
OUT = os.path.join(OUT_DIR, "widget_todo_preview.png")

# ---------------------------------------------------------------------------
# 几何（单位：最终像素 = dp × 2；来源见文件头的口径表）
# ---------------------------------------------------------------------------
W = H = 440          # 220dp @2x（2×2）
SCALE = 2            # dp → px
SS = 4               # 超采样倍数（PIL 的圆/斜线不抗锯齿，4x 画完再 LANCZOS 缩回）
RADIUS = 20 * SCALE  # 20dp 圆角（widget_bg_light.xml 的 corners）
BORDER = 1           # 1dp 描边（widget_bg_light.xml 的 stroke width）
PAD_X = 32           # 左右内边距 32px（16dp）
PAD_TOP = 32         # 顶部内边距 32px（与左右同一条栅格）
HEADER_H = 64        # header 32dp @2x
ROW_H = 64           # 行高 32dp @2x
RING_D = 40          # 勾选圈直径 40px（20dp）
RING_W = 2           # 空心圈描边 2px
TEXT_GAP = 12        # 圈 → 文字间距
TITLE_PX = 26        # 13sp @2x
ROW_PX = 24          # 12sp @2x
ADD_PX = 44          # 22sp @2x

CARD = (255, 255, 255)         # widget_bg_light #FFFFFF
BORDER_INK = (0, 0, 0, 15)     # #0F000000 ≈ rgba(0,0,0,0.06)
TEXT_PRIMARY = (31, 31, 31)    # widget_text_primary #1F1F1F
TEXT_SECONDARY = (68, 71, 70)  # widget_text_secondary #444746
ACCENT = (11, 87, 208)         # widget_accent #0B57D0

TITLE = "Today 2/4"
ROWS = ("Buy milk", "Call mom", "Read ch.3", "Ship report")


def find_font(bold=False):
    """按 fc-list / fc-match 找 DejaVuSans（契约指定的字体），找不到再退常用路径。"""
    want = "DejaVuSans-Bold.ttf" if bold else "DejaVuSans.ttf"
    candidates = []
    for arg in (["fc-match", "-f", "%{file}", "DejaVu Sans:bold" if bold else "DejaVu Sans"],
                ["fc-list", "DejaVu Sans"]):
        try:
            out = subprocess.run(arg, capture_output=True, text=True, timeout=20).stdout
        except (OSError, subprocess.SubprocessError):
            out = ""
        for line in out.splitlines():
            path = line.split(":")[0].strip()
            if path.endswith(want):
                candidates.append(path)
    candidates.append("/usr/share/fonts/truetype/dejavu/" + want)
    for path in candidates:
        if path and os.path.isfile(path):
            return path
    sys.exit("找不到 %s：先 apt-get install -y fonts-dejavu-core，或用 fc-list 确认字体路径" % want)


def main():
    font_path = find_font()
    title_font = ImageFont.truetype(font_path, TITLE_PX * SS)
    row_font = ImageFont.truetype(font_path, ROW_PX * SS)
    add_font = ImageFont.truetype(font_path, ADD_PX * SS)

    for text in (TITLE,) + ROWS:
        if not text.isascii():
            sys.exit("预览图里不能出现非 ASCII（%r）：DejaVu 没有中文字形，会画成方框" % text)

    img = Image.new("RGBA", (W * SS, H * SS), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    def s(v):
        return int(round(v * SS))

    # 卡片：先铺一整块 1px 描边色，再把内缩 1px 的白底盖上去 → 圆角处自然留下 1px 边
    d.rounded_rectangle([0, 0, W * SS - 1, H * SS - 1], radius=s(RADIUS), fill=BORDER_INK)
    d.rounded_rectangle(
        [s(BORDER), s(BORDER), W * SS - 1 - s(BORDER), H * SS - 1 - s(BORDER)],
        radius=s(RADIUS - BORDER),
        fill=CARD,
    )

    # header：标题 + 右上 ＋（header 行 64px，控件垂直居中）
    header_cy = PAD_TOP + HEADER_H / 2
    d.text((s(PAD_X), s(header_cy)), TITLE, font=title_font, fill=TEXT_PRIMARY, anchor="lm")
    add_cx = W - PAD_X - HEADER_H / 2  # 32dp 的 ＋ 槽位右对齐到内边距
    d.text((s(add_cx), s(header_cy)), "+", font=add_font, fill=ACCENT, anchor="mm")

    # 4 行待办：空心描边圈 + 文字
    text_x = PAD_X + RING_D + TEXT_GAP
    text_right = W - PAD_X
    for i, text in enumerate(ROWS):
        top = PAD_TOP + HEADER_H + i * ROW_H
        cy = top + ROW_H / 2
        cx = PAD_X + RING_D / 2
        r = RING_D / 2
        d.ellipse(
            [s(cx - r), s(cy - r), s(cx + r), s(cy + r)],
            outline=ACCENT,
            width=RING_W * SS,
        )
        d.text((s(text_x), s(cy)), text, font=row_font, fill=TEXT_SECONDARY, anchor="lm")
        used = row_font.getlength(text) / SS
        room = text_right - text_x
        if used > room:
            sys.exit("第 %d 行文字 %.1fpx 超出可用宽度 %.1fpx：%r" % (i, used, room, text))

    # 缩小回 440×440（LANCZOS = 圆/斜线/文字边缘的抗锯齿来源）
    out = img.resize((W, H), Image.LANCZOS)

    # 自检：尺寸、四角透明、卡片中心是白底、内容没有越出卡片
    assert out.size == (W, H), out.size
    assert out.getpixel((0, 0))[3] == 0, "圆角外的像素必须透明"
    assert out.getpixel((W - 1, 0))[3] == 0, "圆角外的像素必须透明"
    body = out.getpixel((W // 2, H // 2))
    assert body[:3] == CARD, "卡片底色必须是 #FFFFFF，实际 %s" % (body,)
    content_bottom = PAD_TOP + HEADER_H + len(ROWS) * ROW_H
    assert content_bottom <= H, "内容高度 %d 越出卡片" % content_bottom

    os.makedirs(OUT_DIR, exist_ok=True)
    out.save(OUT, "PNG", optimize=True)
    size = os.path.getsize(OUT)
    print("font : %s" % font_path)
    print("rows : %s" % ", ".join(ROWS))
    print("title: %s" % TITLE)
    print("out  : %s" % OUT)
    print("size : %dx%d, %d bytes (%.1f KB)" % (out.size[0], out.size[1], size, size / 1024))


if __name__ == "__main__":
    main()
