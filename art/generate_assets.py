"""生成娱乐模块 2.0 所需的原创手作质感美术贴图与低延迟 WAV 音效。

运行方式（在仓库根目录）：
    python art/generate_assets.py

输出目录：
    web/assets/                    (网页版预览直接使用)
    android/app/src/main/res/drawable-nodpi/  (原生安卓贴图)
    android/app/src/main/res/raw/             (原生安卓 SoundPool 音效)
    android/app/src/main/res/mipmap-xxxhdpi/  (安卓应用图标)
"""

from __future__ import annotations

import math
import os
import random
import struct
import wave
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
WEB_ASSETS = ROOT / "web" / "assets"
WEB_AUDIO = ROOT / "web" / "audio"
AND_DRAW = ROOT / "android" / "app" / "src" / "main" / "res" / "drawable-nodpi"
AND_RAW = ROOT / "android" / "app" / "src" / "main" / "res" / "raw"
AND_MIP = ROOT / "android" / "app" / "src" / "main" / "res" / "mipmap-xxxhdpi"

for d in (WEB_ASSETS, WEB_AUDIO, AND_DRAW, AND_RAW, AND_MIP):
    d.mkdir(parents=True, exist_ok=True)


def save_img(img: Image.Image, name: str) -> None:
    img.save(WEB_ASSETS / f"{name}.png", optimize=True)
    img.save(AND_DRAW / f"{name}.png", optimize=True)


def hex_rgba(h: str, a: int = 255) -> tuple[int, int, int, int]:
    h = h.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


# -------------------- 1. 宣纸与木案纹理 --------------------
def make_xuan_paper() -> None:
    rng = random.Random(2026)
    size = 512
    base = Image.new("RGBA", (size, size), (242, 236, 224, 255))
    px = base.load()
    # 柔和棉纸云斑（极克制、干净耐看）
    for y in range(size):
        for x in range(size):
            n = rng.randint(-3, 3)
            warm = int(3 * math.sin(x * 0.018) * math.cos(y * 0.016))
            r = max(0, min(255, 243 + n + warm))
            g = max(0, min(255, 237 + n + warm))
            b = max(0, min(255, 225 + n))
            px[x, y] = (r, g, b, 255)
    # 极淡棉麻丝（在独立透明层绘制再 alpha_composite，避免在底图打透孔露出深色木桌！）
    overlay = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(overlay)
    for _ in range(220):
        x0 = rng.randrange(size)
        y0 = rng.randrange(size)
        ang = rng.random() * math.tau
        length = rng.uniform(8, 22)
        x1 = x0 + math.cos(ang) * length
        y1 = y0 + math.sin(ang) * length
        col = rng.choice([(198, 184, 162, 30), (255, 252, 245, 42)])
        draw.line((x0, y0, x1, y1), fill=col, width=1)
    base = Image.alpha_composite(base, overlay).filter(ImageFilter.GaussianBlur(0.6)).convert("RGBA")
    save_img(base, "tex_xuan_paper")


def make_desk_wood() -> None:
    rng = random.Random(2027)
    w, h = 1280, 720
    img = Image.new("RGBA", (w, h), (11, 18, 31, 255))
    px = img.load()
    for y in range(h):
        yf = y / h
        vy = (yf - 0.46) * 1.45
        for x in range(w):
            xf = x / w
            vx = (xf - 0.50) * 1.35
            # 复古星图航海台：沉静深靛底色 + 对角斜向淡星河带 + 极克制暖金中心罗盘柔光 + 边缘暗角
            vig = math.exp(-(vx * vx + vy * vy) * 0.62)
            band_d = (xf * 0.68 + yf * 0.72) - 0.68
            band = math.exp(-(band_d * band_d) * 16.0) * (0.55 + 0.45 * math.sin(xf * 9.5 - yf * 6.0))
            dx1, dy1 = xf - 0.20, yf - 0.26
            dx2, dy2 = xf - 0.80, yf - 0.74
            neb1 = math.exp(-(dx1 * dx1 * 6.5 + dy1 * dy1 * 8.5))
            neb2 = math.exp(-(dx2 * dx2 * 7.0 + dy2 * dy2 * 8.0))
            # 极轻微铜版纸颗粒纹理，去塑料渐变感
            grain = rng.randint(-3, 3)
            r = max(7, min(58, int((8 + vig * 10 + band * 12 + neb1 * 7 + neb2 * 18) + grain)))
            g = max(11, min(68, int((13 + vig * 16 + band * 19 + neb1 * 21 + neb2 * 14) + grain)))
            b = max(19, min(92, int((22 + vig * 28 + band * 26 + neb1 * 32 + neb2 * 12) + grain)))
            px[x, y] = (r, g, b, 255)
    ov = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(ov, "RGBA")
    # 极淡古天文图经纬大弧线（蚀刻黄铜质感，低透明不喧宾夺主）
    cx, cy = w * 0.50, h * 0.43
    for rad in (260, 390, 540):
        d.ellipse((cx - rad, cy - rad, cx + rad, cy + rad), outline=(209, 165, 92, 16), width=1)
    for deg in range(0, 360, 30):
        a = math.radians(deg)
        d.line((cx + math.cos(a) * 170, cy + math.sin(a) * 170,
                cx + math.cos(a) * 620, cy + math.sin(a) * 620),
               fill=(185, 160, 118, 12), width=1)
    # 细碎星尘群与少量十字星芒
    for _ in range(260):
        x, y = rng.randrange(w), rng.randrange(h)
        al = rng.randint(36, 150)
        col = rng.choice([(244, 237, 218, al), (192, 219, 240, al), (240, 206, 146, al)])
        p = rng.random()
        if p < 0.78:
            d.point((x, y), fill=col)
        elif p < 0.96:
            d.ellipse((x, y, x + 2, y + 2), fill=col)
        else:
            d.line((x - 4, y, x + 4, y), fill=(248, 232, 194, min(200, al + 35)), width=1)
            d.line((x, y - 4, x, y + 4), fill=(248, 232, 194, min(200, al + 35)), width=1)
            d.ellipse((x - 1, y - 1, x + 1, y + 1), fill=(255, 250, 236, 220))
    # 极克制星座连线（左侧与右下）
    constellations = [
        [(130, 140), (196, 112), (262, 152), (310, 118)],
        [(980, 480), (1048, 444), (1120, 476), (1168, 424)],
    ]
    for pts in constellations:
        for i in range(len(pts) - 1):
            d.line((pts[i][0], pts[i][1], pts[i + 1][0], pts[i + 1][1]), fill=(209, 173, 108, 28), width=1)
        for px0, py0 in pts:
            d.ellipse((px0 - 2, py0 - 2, px0 + 2, py0 + 2), fill=(248, 234, 202, 165))
    img = Image.alpha_composite(img, ov)
    save_img(img, "tex_desk_wood")
    save_img(img, "tex_deep_space")


# -------------------- 2. 琉璃玉石棋子（超采样 4x 抗锯齿） --------------------
def draw_faceted_gem(kind: int, size: int = 160) -> Image.Image:
    ss = 4
    S = size * ss
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img, "RGBA")
    cx, cy = S / 2, S / 2
    pad = S * 0.10
    ink = (42, 30, 26, 235)
    lw = max(4, int(S * 0.032))

    # 底部柔和接触影
    d.ellipse((S * 0.16, S * 0.78, S * 0.84, S * 0.94), fill=(32, 22, 18, 62))

    if kind == 0:  # 朱砂棱玉（红·菱形切割）
        outer = [(cx, pad + S * 0.02), (S - pad, cy - S * 0.02), (cx, S - pad - S * 0.02), (pad, cy - S * 0.02)]
        inner = [(cx, S * 0.25), (S * 0.72, cy - S * 0.02), (cx, S * 0.71), (S * 0.28, cy - S * 0.02)]
        shadow = [(p[0], p[1] + S * 0.05) for p in outer]
        d.polygon(shadow, fill=hex_rgba("#7A1D18"))
        d.polygon(outer, fill=hex_rgba("#C8372D"), outline=ink)
        # 四个侧面明暗分面
        d.polygon([outer[0], outer[1], inner[1], inner[0]], fill=hex_rgba("#E05A47"))
        d.polygon([outer[0], inner[0], inner[3], outer[3]], fill=hex_rgba("#EB7661"))
        d.polygon([outer[1], outer[2], inner[2], inner[1]], fill=hex_rgba("#9E251F"))
        d.polygon([outer[3], inner[3], inner[2], outer[2]], fill=hex_rgba("#B52E26"))
        d.polygon(inner, fill=hex_rgba("#D84638"), outline=hex_rgba("#F5A695", 130))
        # 中心刻纹菱印与左上高光
        d.polygon([(cx, S * 0.34), (S * 0.59, cy - S * 0.02), (cx, S * 0.62), (S * 0.41, cy - S * 0.02)],
                  fill=hex_rgba("#F38976", 120))
        d.polygon([(cx - S * 0.14, S * 0.24), (cx - S * 0.02, S * 0.20), (cx - S * 0.07, S * 0.33), (cx - S * 0.22, S * 0.36)],
                  fill=(255, 245, 238, 195))
        d.line(outer + [outer[0]], fill=ink, width=lw, joint="curve")

    elif kind == 1:  # 藤黄圆珀（黄·六边形琥珀）
        def hex_pts(rad: float, dy: float = 0.0):
            return [
                (cx + math.cos(math.radians(60 * i - 30)) * rad,
                 cy + dy + math.sin(math.radians(60 * i - 30)) * rad)
                for i in range(6)
            ]
        outer = hex_pts(S * 0.39, -S * 0.02)
        inner = hex_pts(S * 0.24, -S * 0.02)
        d.polygon(hex_pts(S * 0.39, S * 0.045), fill=hex_rgba("#8A5610"))
        d.polygon(outer, fill=hex_rgba("#DDA02E"))
        facet_cols = ["#F2C453", "#E8AE36", "#C47D19", "#A86612", "#D39020", "#F7D36E"]
        for i in range(6):
            j = (i + 1) % 6
            d.polygon([outer[i], outer[j], inner[j], inner[i]], fill=hex_rgba(facet_cols[i]))
        d.polygon(inner, fill=hex_rgba("#F2C24E"), outline=hex_rgba("#FFF2BE", 145))
        # 内嵌蜜光纹与气泡
        d.ellipse((S * 0.37, S * 0.36, S * 0.56, S * 0.55), fill=hex_rgba("#FFEA9B", 120))
        d.ellipse((S * 0.31, S * 0.22, S * 0.45, S * 0.32), fill=(255, 252, 236, 210))
        d.ellipse((S * 0.57, S * 0.56, S * 0.63, S * 0.62), fill=(255, 246, 210, 175))
        d.line(outer + [outer[0]], fill=ink, width=lw, joint="curve")

    elif kind == 2:  # 竹青方翠（绿·倒角翡翠）
        r_out = S * 0.14
        box = (S * 0.14, S * 0.12, S * 0.86, S * 0.82)
        box_sh = (S * 0.14, S * 0.18, S * 0.86, S * 0.88)
        d.rounded_rectangle(box_sh, radius=r_out, fill=hex_rgba("#1E4736"))
        d.rounded_rectangle(box, radius=r_out, fill=hex_rgba("#3D8A68"))
        # 顶面切光
        d.rounded_rectangle((S * 0.19, S * 0.16, S * 0.81, S * 0.69), radius=S * 0.10, fill=hex_rgba("#52AA82"))
        d.rounded_rectangle((S * 0.25, S * 0.22, S * 0.75, S * 0.66), radius=S * 0.08,
                            fill=hex_rgba("#67BC93"), outline=hex_rgba("#D6F5E3", 125), width=max(2, lw // 2))
        # 中央玉雕竹叶纹
        d.polygon([(cx, S * 0.31), (cx + S * 0.11, S * 0.44), (cx, S * 0.57), (cx - S * 0.11, S * 0.44)],
                  fill=hex_rgba("#2D6B4F", 110))
        d.line((cx, S * 0.33, cx, S * 0.55), fill=hex_rgba("#E4FBF0", 160), width=max(2, lw // 2))
        d.rounded_rectangle((S * 0.24, S * 0.20, S * 0.48, S * 0.29), radius=S * 0.04, fill=(244, 255, 248, 195))
        d.rounded_rectangle(box, radius=r_out, outline=ink, width=lw)

    elif kind == 3:  # 靛蓝水滴（蓝·水滴晶）
        pts = []
        for i in range(48):
            t = i / 48 * math.tau
            x = math.sin(t) * S * 0.34
            y = -math.cos(t) * S * 0.38
            if math.cos(t) > 0:
                x *= (1.0 - 0.55 * (math.cos(t) ** 1.15))
                y -= 0.05 * S * (math.cos(t) ** 2)
            pts.append((cx + x, cy + y - S * 0.01))
        pts_sh = [(p[0], p[1] + S * 0.05) for p in pts]
        d.polygon(pts_sh, fill=hex_rgba("#183344"))
        d.polygon(pts, fill=hex_rgba("#2C6485"))
        inner_pts = [((p[0] - cx) * 0.68 + cx, (p[1] - cy) * 0.68 + cy + S * 0.02) for p in pts]
        d.polygon(inner_pts, fill=hex_rgba("#468EB5"))
        d.ellipse((S * 0.30, S * 0.39, S * 0.70, S * 0.74), fill=hex_rgba("#64B2D8", 120))
        # 中心水纹圆点
        d.ellipse((S * 0.41, S * 0.49, S * 0.59, S * 0.67), outline=hex_rgba("#E0F5FF", 150), width=max(2, lw // 2))
        d.polygon([(S * 0.36, S * 0.34), (S * 0.46, S * 0.24), (S * 0.43, S * 0.44), (S * 0.31, S * 0.47)],
                  fill=(240, 251, 255, 200))
        d.line(pts + [pts[0]], fill=ink, width=lw, joint="curve")

    else:  # 藕紫梅晶（紫·五角星徽）
        def star_pts(r_out: float, r_in: float, dy: float = 0.0):
            res = []
            for i in range(10):
                ang = math.radians(i * 36 - 90)
                rad = r_out if i % 2 == 0 else r_in
                res.append((cx + math.cos(ang) * rad, cy + dy + math.sin(ang) * rad))
            return res
        outer = star_pts(S * 0.40, S * 0.26, -S * 0.01)
        d.polygon(star_pts(S * 0.40, S * 0.26, S * 0.045), fill=hex_rgba("#422548"))
        d.polygon(outer, fill=hex_rgba("#7B4B85"))
        for i in range(10):
            j = (i + 1) % 10
            shade = "#A572AF" if i in (0, 1, 8, 9) else ("#6A3B74" if i in (4, 5, 6) else "#8B5895")
            d.polygon([(cx, cy - S * 0.01), outer[i], outer[j]], fill=hex_rgba(shade))
        d.ellipse((S * 0.36, S * 0.36, S * 0.64, S * 0.64),
                  fill=hex_rgba("#B685BF"), outline=hex_rgba("#F4E3F8", 130), width=max(2, lw // 2))
        d.ellipse((S * 0.44, S * 0.44, S * 0.56, S * 0.56), fill=hex_rgba("#F2E4F5", 130))
        d.ellipse((S * 0.36, S * 0.26, S * 0.49, S * 0.34), fill=(255, 248, 255, 200))
        d.line(outer + [outer[0]], fill=ink, width=lw, joint="curve")

    return img.resize((size, size), Image.Resampling.LANCZOS)


def draw_booster_overlays(size: int = 160) -> None:
    ss = 4
    S = size * ss
    cx, cy = S / 2, S / 2
    ink = (42, 30, 26, 240)
    lw = max(4, int(S * 0.028))

    # 横向朱翎箭
    for horiz in (True, False):
        img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
        d = ImageDraw.Draw(img, "RGBA")
        # 双向箭矢金带
        d.rounded_rectangle((S * 0.14, cy - S * 0.09, S * 0.86, cy + S * 0.09),
                            radius=S * 0.05, fill=hex_rgba("#F4DFAA", 230), outline=ink, width=lw)
        d.polygon([(S * 0.05, cy), (S * 0.25, cy - S * 0.18), (S * 0.25, cy + S * 0.18)],
                  fill=hex_rgba("#C8372D"), outline=ink, width=lw)
        d.polygon([(S * 0.95, cy), (S * 0.75, cy - S * 0.18), (S * 0.75, cy + S * 0.18)],
                  fill=hex_rgba("#C8372D"), outline=ink, width=lw)
        d.rounded_rectangle((cx - S * 0.08, cy - S * 0.12, cx + S * 0.08, cy + S * 0.12),
                            radius=S * 0.03, fill=hex_rgba("#D18F2A"), outline=ink, width=lw)
        if not horiz:
            img = img.rotate(90)
        save_img(img.resize((size, size), Image.Resampling.LANCZOS),
                 "booster_row" if horiz else "booster_col")

    # 八卦铜雷（炸弹）
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img, "RGBA")
    d.ellipse((S * 0.15, S * 0.24, S * 0.85, S * 0.92), fill=hex_rgba("#1E1A18"))
    d.ellipse((S * 0.15, S * 0.20, S * 0.85, S * 0.88), fill=hex_rgba("#3B342E"), outline=ink, width=lw)
    # 铜环
    d.ellipse((S * 0.25, S * 0.30, S * 0.75, S * 0.78), outline=hex_rgba("#D49B3E"), width=max(5, int(S * 0.035)))
    d.ellipse((S * 0.36, S * 0.41, S * 0.64, S * 0.67), fill=hex_rgba("#C8372D"), outline=hex_rgba("#F5D793"), width=max(3, lw))
    # 顶部引信与火花
    d.line([(cx, S * 0.22), (cx + S * 0.06, S * 0.11), (cx + S * 0.15, S * 0.10)], fill=hex_rgba("#B89158"), width=max(6, int(S * 0.04)))
    d.ellipse((cx + S * 0.10, S * 0.04, cx + S * 0.23, S * 0.17), fill=hex_rgba("#F59E0B"))
    d.ellipse((cx + S * 0.13, S * 0.07, cx + S * 0.20, S * 0.14), fill=hex_rgba("#FFF6D1"))
    d.ellipse((S * 0.25, S * 0.31, S * 0.42, S * 0.42), fill=(255, 245, 224, 155))
    save_img(img.resize((size, size), Image.Resampling.LANCZOS), "booster_bomb")

    # 琉璃万象珠（彩球）
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img, "RGBA")
    d.ellipse((S * 0.12, S * 0.17, S * 0.88, S * 0.93), fill=hex_rgba("#2B1F1B", 110))
    d.ellipse((S * 0.12, S * 0.11, S * 0.88, S * 0.87), fill=hex_rgba("#2B2623"), outline=hex_rgba("#E6C068"), width=max(6, int(S * 0.04)))
    petal_cols = ["#C8372D", "#DDA02E", "#3D8A68", "#2C6485", "#7B4B85"]
    for i, c in enumerate(petal_cols):
        ang = math.radians(i * 72 - 90)
        px = cx + math.cos(ang) * S * 0.19
        py = cy - S * 0.01 + math.sin(ang) * S * 0.19
        d.ellipse((px - S * 0.11, py - S * 0.11, px + S * 0.11, py + S * 0.11),
                  fill=hex_rgba(c), outline=hex_rgba("#FFF7E4", 200), width=max(3, lw // 2))
    d.ellipse((cx - S * 0.10, cy - S * 0.11, cx + S * 0.10, cy + S * 0.09),
              fill=hex_rgba("#FFF4D4"), outline=hex_rgba("#C89B3C"), width=max(4, lw))
    save_img(img.resize((size, size), Image.Resampling.LANCZOS), "booster_orb")

    # 冰霜封层
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img, "RGBA")
    d.rounded_rectangle((S * 0.05, S * 0.05, S * 0.95, S * 0.95), radius=S * 0.14,
                        fill=(206, 236, 248, 128), outline=(245, 252, 255, 220), width=max(6, int(S * 0.04)))
    d.line([(S * 0.15, S * 0.30), (S * 0.42, S * 0.12)], fill=(255, 255, 255, 200), width=max(5, int(S * 0.03)))
    d.line([(S * 0.62, S * 0.88), (S * 0.88, S * 0.58)], fill=(255, 255, 255, 170), width=max(4, int(S * 0.025)))
    d.line([(S * 0.18, S * 0.68), (S * 0.44, S * 0.52), (S * 0.56, S * 0.72)], fill=(116, 174, 204, 165), width=max(3, lw // 2))
    save_img(img.resize((size, size), Image.Resampling.LANCZOS), "overlay_ice")


def make_app_icon() -> None:
    S = 512
    img = Image.new("RGBA", (S, S), hex_rgba("#F2ECE0"))
    d = ImageDraw.Draw(img, "RGBA")
    # 朱砂印底外框
    d.rounded_rectangle((28, 28, S - 28, S - 28), radius=96, fill=hex_rgba("#274C5E"), outline=hex_rgba("#201B18"), width=18)
    d.rounded_rectangle((62, 62, S - 62, S - 62), radius=72, fill=hex_rgba("#F2ECE0"), outline=hex_rgba("#C1352B"), width=14)
    # 中心三枚叠层手作徽记：左青玉砖、右琥珀、中朱砂印章
    g0 = draw_faceted_gem(0, 210)
    g1 = draw_faceted_gem(1, 180)
    g2 = draw_faceted_gem(2, 180)
    img.alpha_composite(g2, (74, 206))
    img.alpha_composite(g1, (258, 206))
    img.alpha_composite(g0, (151, 98))
    # 底部朱印“弈”意象条
    d.rounded_rectangle((176, 368, 336, 422), radius=16, fill=hex_rgba("#C1352B"), outline=hex_rgba("#201B18"), width=8)
    d.rounded_rectangle((196, 386, 316, 404), radius=6, fill=hex_rgba("#F7EBD5"))
    img.save(AND_MIP / "ic_launcher.png", optimize=True)
    img.resize((192, 192), Image.Resampling.LANCZOS).save(WEB_ASSETS / "icon_192.png", optimize=True)


# -------------------- 3. 合成低延迟 WAV 音效（五声音阶 + 物理拟声） --------------------
SR = 22050


def save_wav(name: str, samples: list[float]) -> None:
    peak = max((abs(s) for s in samples), default=1.0)
    scale = 0.86 / max(peak, 1e-4)
    pcm = bytearray()
    for s in samples:
        v = max(-32767, min(32767, int(s * scale * 32767)))
        pcm += struct.pack("<h", v)
    for folder in (WEB_AUDIO, AND_RAW):
        path = folder / f"{name}.wav"
        with wave.open(str(path), "wb") as wf:
            wf.setnchannels(1)
            wf.setsampwidth(2)
            wf.setframerate(SR)
            wf.writeframes(pcm)


def env_ad(t: float, a: float, d: float) -> float:
    if t < a:
        return t / max(a, 1e-5)
    return math.exp(-(t - a) / max(d, 1e-5))


def gen_sounds() -> None:
    rng = random.Random(99)

    # 1. 轻点/选玉（清脆木玉碰击）
    n = int(SR * 0.09)
    save_wav("sfx_select", [
        (math.sin(math.tau * (780 - 240 * (i / n)) * (i / SR)) * 0.7
         + math.sin(math.tau * 1560 * (i / SR)) * 0.25)
        * env_ad(i / SR, 0.002, 0.025)
        for i in range(n)
    ])

    # 2. 无效操作（低闷木笃）
    n = int(SR * 0.14)
    save_wav("sfx_invalid", [
        (math.sin(math.tau * (185 - 75 * (i / n)) * (i / SR)) * 0.8
         + rng.uniform(-1, 1) * 0.12 * math.exp(-(i / SR) / 0.015))
        * env_ad(i / SR, 0.003, 0.045)
        for i in range(n)
    ])

    # 3. 消除脆响（基音 C5，配合播放端 setRate/playbackRate 实现五声音阶连击升调！）
    n = int(SR * 0.22)
    save_wav("sfx_pop", [
        (math.sin(math.tau * 523.25 * (i / SR)) * 0.55
         + math.sin(math.tau * 1046.5 * (i / SR)) * 0.28
         + math.sin(math.tau * 1568 * (i / SR)) * 0.14
         + rng.uniform(-1, 1) * 0.22 * math.exp(-(i / SR) / 0.018))
        * env_ad(i / SR, 0.002, 0.068)
        for i in range(n)
    ])

    # 4. 火箭呼啸（带通扫频 + 纸风声）
    n = int(SR * 0.32)
    buf = []
    lp = 0.0
    for i in range(n):
        t = i / SR
        p = i / n
        white = rng.uniform(-1, 1)
        alpha = 0.08 + 0.38 * math.sin(p * math.pi)
        lp += alpha * (white - lp)
        tone = math.sin(math.tau * (320 + 680 * p) * t) * 0.28
        buf.append((lp * 0.72 + tone) * math.sin(p * math.pi))
    save_wav("sfx_rocket", buf)

    # 5. 炸弹/铜雷爆裂（低频鼓震 + 碎石噪声）
    n = int(SR * 0.42)
    buf = []
    for i in range(n):
        t = i / SR
        f = 138 * math.exp(-t * 6.5) + 38
        sub = math.sin(math.tau * f * t) * env_ad(t, 0.003, 0.14)
        noise = rng.uniform(-1, 1) * env_ad(t, 0.004, 0.09) * 0.65
        buf.append(sub * 0.9 + noise)
    save_wav("sfx_bomb", buf)

    # 6. 彩球和弦（古筝泛音扫弦）
    n = int(SR * 0.55)
    notes = [523.25, 587.33, 659.25, 783.99, 880.0, 1046.5]
    buf = [0.0] * n
    for k, freq in enumerate(notes):
        st = int(k * 0.042 * SR)
        for i in range(st, n):
            t = (i - st) / SR
            buf[i] += (math.sin(math.tau * freq * t) + 0.3 * math.sin(math.tau * freq * 2 * t)) * env_ad(t, 0.004, 0.19) * 0.28
    save_wav("sfx_orb", buf)

    # 7. 宝石落地轻碰
    n = int(SR * 0.065)
    save_wav("sfx_land", [
        math.sin(math.tau * (240 - 110 * (i / n)) * (i / SR)) * env_ad(i / SR, 0.001, 0.018)
        for i in range(n)
    ])

    # 8. 窑砖答对（温润磬音）
    n = int(SR * 0.28)
    save_wav("sfx_tile_ok", [
        (math.sin(math.tau * 659.25 * (i / SR)) * 0.62
         + math.sin(math.tau * 1318.5 * (i / SR)) * 0.22
         + math.sin(math.tau * 987.77 * (i / SR)) * 0.14)
        * env_ad(i / SR, 0.003, 0.095)
        for i in range(n)
    ])

    # 9. 甩牌/摸牌（纸张摩擦脆响）
    n = int(SR * 0.11)
    buf = []
    hp = 0.0
    prev = 0.0
    for i in range(n):
        t = i / SR
        w = rng.uniform(-1, 1)
        hp = 0.85 * (hp + w - prev)
        prev = w
        buf.append(hp * env_ad(t, 0.008, 0.028) * math.sin((i / n) * math.pi))
    save_wav("sfx_card", buf)

    # 10. 出【杀】刀锋破空 + 顿击
    n = int(SR * 0.26)
    buf = []
    lp = 0.0
    for i in range(n):
        t = i / SR
        p = i / n
        w = rng.uniform(-1, 1)
        lp += (0.35 * (1 - p) + 0.06) * (w - lp)
        hit = math.sin(math.tau * (220 * math.exp(-t * 14) + 52) * t) * env_ad(t, 0.002, 0.07)
        swish = lp * env_ad(t, 0.015, 0.05) * 0.85
        buf.append(hit * 0.72 + swish)
    save_wav("sfx_slash", buf)

    # 11. 出【闪】轻风掠影
    n = int(SR * 0.20)
    buf = []
    lp = 0.0
    for i in range(n):
        t = i / SR
        p = i / n
        w = rng.uniform(-1, 1)
        lp += (0.15 + 0.3 * p) * (w - lp)
        tone = math.sin(math.tau * (620 + 480 * p) * t) * 0.22 * math.sin(p * math.pi)
        buf.append(lp * math.sin(p * math.pi) * 0.65 + tone)
    save_wav("sfx_dodge", buf)

    # 12. 朱文印章重砸（无懈/阵亡/技能发动）
    n = int(SR * 0.28)
    buf = []
    for i in range(n):
        t = i / SR
        thud = math.sin(math.tau * (145 * math.exp(-t * 11) + 46) * t) * env_ad(t, 0.001, 0.085)
        wood = rng.uniform(-1, 1) * env_ad(t, 0.001, 0.016) * 0.52
        buf.append(thud * 0.92 + wood)
    save_wav("sfx_stamp", buf)

    # 13. 桃/回血温润玉钟
    n = int(SR * 0.45)
    buf = []
    for i in range(n):
        t = i / SR
        s1 = math.sin(math.tau * 523.25 * t) * env_ad(t, 0.006, 0.19)
        s2 = math.sin(math.tau * 783.99 * max(0.0, t - 0.08)) * (env_ad(t - 0.08, 0.006, 0.22) if t >= 0.08 else 0.0)
        buf.append(s1 * 0.5 + s2 * 0.55)
    save_wav("sfx_heal", buf)

    # 14. 扣血/受击沉鼓
    n = int(SR * 0.22)
    save_wav("sfx_hurt", [
        (math.sin(math.tau * (115 * math.exp(-(i / SR) * 9) + 36) * (i / SR)) * 0.9
         + rng.uniform(-1, 1) * 0.35 * env_ad(i / SR, 0.001, 0.032))
        * env_ad(i / SR, 0.002, 0.075)
        for i in range(n)
    ])

    # 15. 胜利锣磬（宫商角徵羽上行）
    n = int(SR * 0.95)
    buf = [0.0] * n
    seq = [(0.00, 392.00), (0.11, 440.00), (0.22, 523.25), (0.34, 659.25), (0.48, 783.99)]
    for st_s, f in seq:
        st = int(st_s * SR)
        for i in range(st, n):
            t = (i - st) / SR
            buf[i] += (math.sin(math.tau * f * t) + 0.25 * math.sin(math.tau * f * 2 * t)) * env_ad(t, 0.005, 0.28) * 0.35
    save_wav("sfx_win", buf)

    # 16. 主炮光束（厚重瞬态聚能 + 低频炮尾）
    n = int(SR * 0.26)
    save_wav("sfx_laser", [
        (math.sin(math.tau * (960 * math.exp(-((i / SR) * 11.5)) + 118) * (i / SR)) * 0.68
         + math.sin(math.tau * (185 * math.exp(-((i / SR) * 6.5)) + 58) * (i / SR)) * 0.36
         + rng.uniform(-1, 1) * 0.28 * env_ad(i / SR, 0.001, 0.022))
        * env_ad(i / SR, 0.002, 0.075)
        for i in range(n)
    ])

    # 17. 护盾晶格共振（双频泛音偏转）
    n = int(SR * 0.28)
    save_wav("sfx_shield", [
        (math.sin(math.tau * (392 + 240 * (i / n)) * (i / SR)) * 0.50
         + math.sin(math.tau * (784 + 180 * (i / n)) * (i / SR)) * 0.28
         + math.sin(math.tau * 1176 * (i / SR)) * 0.14 * env_ad(i / SR, 0.01, 0.08))
        * math.sin((i / n) * math.pi)
        for i in range(n)
    ])


def main() -> None:
    make_xuan_paper()
    make_desk_wood()
    for i in range(5):
        save_img(draw_faceted_gem(i, 160), f"gem_{i}")
    draw_booster_overlays(160)
    make_app_icon()
    gen_sounds()
    print("资源生成完成：")
    print("  贴图 ->", WEB_ASSETS, "及", AND_DRAW)
    print("  音效 ->", WEB_AUDIO, "及", AND_RAW)


if __name__ == "__main__":
    main()
