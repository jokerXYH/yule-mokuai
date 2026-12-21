#!/usr/bin/env python3
"""
《梦想甜品屋》20 位独立角色 3D 软陶手办分段骨骼贴图生成器。
绝不复用换皮！每位角色拥有独立体型、穿搭、发型/帽饰、背饰与手持道具，
采用统一左上 45° 暖光 + 右下柔紫环境光 + 细腻高光的 3D 球面/胶囊法线光照渲染，
并拆分为 body（躯干服饰）、head（头部发型帽饰）、prop（手持/背饰）以及 5 套表情层
（normal / blink / happy / starry / yawn），供双端 RigRenderer 60 FPS 零 GC 驱动。
"""

import json
import math
import os
import numpy as np
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CHAR_OUT = os.path.join(ROOT, "art", "bakery_parts", "chars")
WEB_BAKERY = os.path.join(ROOT, "web", "assets", "bakery")
AND_BAKERY = os.path.join(ROOT, "android", "app", "src", "main", "assets", "bakery")
os.makedirs(CHAR_OUT, exist_ok=True)


# ---------- 3D Soft-Clay Shaded Drawing Primitives (NumPy) ----------

def make_layer(size=160):
    return np.zeros((size, size, 4), dtype=np.float32)


def alpha_over(dst, src):
    sa = src[..., 3:4]
    da = dst[..., 3:4]
    out_a = sa + da * (1.0 - sa)
    safe_a = np.maximum(out_a, 1e-6)
    out_rgb = (src[..., :3] * sa + dst[..., :3] * da * (1.0 - sa)) / safe_a
    dst[..., :3] = out_rgb
    dst[..., 3:4] = out_a
    return dst


def shade_ellipsoid(canvas, cx, cy, rx, ry, color_rgb, spec=0.28, rim=0.16, outline=(0.30, 0.20, 0.16)):
    """Draw a true 3D spherical-normal shaded soft-clay ellipsoid with warm key light + soft cocoa rim."""
    h, w, _ = canvas.shape
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    nx = (xx - cx) / max(rx, 1.0)
    ny = (yy - cy) / max(ry, 1.0)
    r2 = nx * nx + ny * ny

    # Smooth anti-aliased silhouette + soft cocoa miniature outline
    edge_px = 1.6 / max(min(rx, ry), 1.0)
    mask = np.clip((1.0 - np.sqrt(np.maximum(r2, 0.0))) / max(edge_px, 0.015), 0.0, 1.0)
    if not np.any(mask > 0.01):
        return canvas

    nz = np.sqrt(np.maximum(1.0 - np.minimum(r2, 0.999), 0.0))
    # Upper-left 45° warm key light matching our 3D dioramas
    lx, ly, lz = -0.48, -0.58, 0.66
    ndotl = np.clip(nx * lx + ny * ly + nz * lz, 0.0, 1.0)
    wrap = np.clip((nx * lx + ny * ly + nz * lz + 0.36) / 1.36, 0.0, 1.0)
    # Halfway specular
    hx, hy, hz = lx, ly, lz + 1.0
    hl = math.sqrt(hx * hx + hy * hy + hz * hz)
    ndoth = np.clip((nx * hx + ny * hy + nz * hz) / hl, 0.0, 1.0)
    sp = (ndoth ** 26.0) * spec

    # Subtle bottom-right lavender bounce
    bounce = np.clip((nx * 0.55 + ny * 0.65 + nz * 0.35), 0.0, 1.0) * 0.14
    fres = ((1.0 - nz) ** 2.4) * rim

    src = np.zeros_like(canvas)
    c = np.array(color_rgb, dtype=np.float32)
    out_c = np.array(outline, dtype=np.float32)

    # Soft outline blend near silhouette edge
    rim_edge = np.clip((np.sqrt(r2) - 0.87) / 0.13, 0.0, 1.0) * 0.52

    for ch, kc, bc in ((0, 1.04, 0.90), (1, 0.98, 0.86), (2, 0.88, 1.02)):
        lit = c[ch] * (0.42 + 0.66 * wrap * kc + bounce * bc) + sp * kc + fres * 0.55
        lit = lit * (1.0 - rim_edge) + out_c[ch] * rim_edge
        src[..., ch] = np.clip(lit, 0.0, 1.0)
    src[..., 3] = mask
    return alpha_over(canvas, src)


def shade_rrect(canvas, cx, cy, hw, hh, rad, color_rgb, spec=0.22, outline=(0.30, 0.20, 0.16)):
    """3D pillow-shaded rounded capsule/box for aprons, coats, bags, hats."""
    h, w, _ = canvas.shape
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    qx = np.abs(xx - cx) - max(hw - rad, 1.0)
    qy = np.abs(yy - cy) - max(hh - rad, 1.0)
    dist = np.sqrt(np.maximum(qx, 0.0) ** 2 + np.maximum(qy, 0.0) ** 2) + np.minimum(np.maximum(qx, qy), 0.0) - rad
    mask = np.clip(-dist / 1.5, 0.0, 1.0)
    if not np.any(mask > 0.01):
        return canvas

    nx = np.clip((xx - cx) / max(hw, 1.0), -1.0, 1.0) * 0.78
    ny = np.clip((yy - cy) / max(hh, 1.0), -1.0, 1.0) * 0.68
    nz = np.sqrt(np.maximum(1.0 - nx * nx - ny * ny, 0.08))
    wrap = np.clip((nx * -0.48 + ny * -0.55 + nz * 0.68 + 0.36) / 1.36, 0.0, 1.0)
    sp = (np.clip(nx * -0.32 + ny * -0.36 + nz * 0.87, 0.0, 1.0) ** 20.0) * spec

    rim_edge = np.clip((dist + 2.2) / 2.2, 0.0, 1.0) * 0.48
    c = np.array(color_rgb, dtype=np.float32)
    oc = np.array(outline, dtype=np.float32)
    src = np.zeros_like(canvas)
    for ch, kc in ((0, 1.04), (1, 0.98), (2, 0.89)):
        lit = c[ch] * (0.44 + 0.64 * wrap * kc) + sp * kc
        lit = lit * (1.0 - rim_edge) + oc[ch] * rim_edge
        src[..., ch] = np.clip(lit, 0.0, 1.0)
    src[..., 3] = mask
    return alpha_over(canvas, src)


def to_pil(arr):
    return Image.fromarray((np.clip(arr, 0.0, 1.0) * 255).astype(np.uint8), "RGBA")


# ---------- Complete Roster of 20 Distinct Characters (Plan Section 3.2) ----------

SKIN_LIGHT = (0.99, 0.87, 0.78)
SKIN_WARM  = (0.96, 0.81, 0.69)
SKIN_ROSY  = (0.99, 0.84, 0.77)

CHARACTERS = [
    # 5 Staff
    dict(id="mgr", name="店长", role="staff", skin=SKIN_ROSY,
         hair=(0.45, 0.28, 0.19), hair_style="bun",
         shirt=(0.98, 0.94, 0.86), apron=(0.76, 0.66, 0.54), accent=(0.88, 0.50, 0.52),
         hat=None, glasses=False, back=None, prop="notepad"),
    dict(id="baker", name="阿朗", role="staff", skin=SKIN_WARM,
         hair=(0.30, 0.21, 0.16), hair_style="short",
         shirt=(0.98, 0.97, 0.95), apron=(0.93, 0.91, 0.87), accent=(0.86, 0.28, 0.28),
         hat="chef", glasses=False, back=None, prop="rolling_pin"),
    dict(id="barista", name="柚子", role="staff", skin=SKIN_LIGHT,
         hair=(0.24, 0.18, 0.16), hair_style="bob",
         shirt=(0.92, 0.86, 0.76), apron=(0.42, 0.28, 0.20), accent=(0.84, 0.62, 0.34),
         hat="beret_caramel", glasses=True, back=None, prop="milk_pitcher"),
    dict(id="waiter", name="桃桃", role="staff", skin=SKIN_ROSY,
         hair=(0.60, 0.36, 0.24), hair_style="ponytail",
         shirt=(0.99, 0.88, 0.90), apron=(0.99, 0.97, 0.94), accent=(0.94, 0.52, 0.64),
         hat="ribbon_pink", glasses=False, back=None, prop="wood_tray"),
    dict(id="advisor", name="沈老师", role="staff", skin=SKIN_LIGHT,
         hair=(0.44, 0.42, 0.44), hair_style="neat",
         shirt=(0.76, 0.64, 0.54), apron=(0.92, 0.88, 0.82), accent=(0.54, 0.66, 0.58),
         hat=None, glasses=True, back=None, prop="recipe_book"),

    # 12 Neighborhood Regulars
    dict(id="painter", name="林小画", role="regular", skin=SKIN_ROSY,
         hair=(0.28, 0.22, 0.20), hair_style="long",
         shirt=(0.97, 0.90, 0.62), apron=(0.68, 0.76, 0.60), accent=(0.56, 0.72, 0.50),
         hat="beret_matcha", glasses=False, back="art_tube", prop="brush"),
    dict(id="coder", name="陈默", role="regular", skin=SKIN_LIGHT,
         hair=(0.18, 0.19, 0.23), hair_style="short",
         shirt=(0.54, 0.66, 0.78), apron=None, accent=(0.35, 0.42, 0.52),
         hat=None, glasses=True, back="laptop_bag", prop="phone"),
    dict(id="grandpa", name="周大爷", role="regular", skin=SKIN_WARM,
         hair=(0.86, 0.86, 0.88), hair_style="elder",
         shirt=(0.84, 0.78, 0.64), apron=None, accent=(0.62, 0.50, 0.38),
         hat="straw_hat", glasses=False, back=None, prop="cane", beard=True),
    dict(id="student", name="苏糖", role="regular", skin=SKIN_ROSY,
         hair=(0.24, 0.18, 0.22), hair_style="twintails",
         shirt=(0.97, 0.97, 0.99), apron=(0.30, 0.42, 0.66), accent=(0.88, 0.34, 0.42),
         hat="hairclips", glasses=False, back="tote_bag", prop="phone"),
    dict(id="florist", name="花店顾姐", role="regular", skin=SKIN_ROSY,
         hair=(0.48, 0.30, 0.22), hair_style="wave",
         shirt=(0.96, 0.82, 0.84), apron=(0.88, 0.82, 0.72), accent=(0.94, 0.60, 0.68),
         hat="flower_clip", glasses=False, back=None, prop="flower_basket"),
    dict(id="kid", name="乐乐", role="regular", skin=SKIN_WARM,
         hair=(0.24, 0.18, 0.15), hair_style="short",
         shirt=(0.98, 0.82, 0.38), apron=(0.38, 0.56, 0.78), accent=(0.96, 0.52, 0.24),
         hat="cap_orange", glasses=False, back="schoolbag", prop="lollipop", small=True),
    dict(id="photo", name="陆远", role="regular", skin=SKIN_WARM,
         hair=(0.28, 0.22, 0.18), hair_style="short",
         shirt=(0.76, 0.56, 0.38), apron=None, accent=(0.32, 0.34, 0.38),
         hat="newsboy", glasses=False, back=None, prop="camera"),
    dict(id="dancer", name="白阿姨", role="regular", skin=SKIN_LIGHT,
         hair=(0.32, 0.24, 0.22), hair_style="bun",
         shirt=(0.96, 0.93, 0.88), apron=None, accent=(0.74, 0.24, 0.32),
         hat="pearl_pin", glasses=False, back=None, prop="silk_scarf"),
    dict(id="courier", name="阿飞", role="regular", skin=SKIN_WARM,
         hair=(0.20, 0.18, 0.18), hair_style="short",
         shirt=(0.96, 0.54, 0.20), apron=None, accent=(0.98, 0.88, 0.36),
         hat="helmet_orange", glasses=False, back="delivery_box", prop="parcel"),
    dict(id="bookman", name="老秦", role="regular", skin=SKIN_WARM,
         hair=(0.36, 0.28, 0.24), hair_style="neat",
         shirt=(0.58, 0.44, 0.34), apron=None, accent=(0.84, 0.72, 0.52),
         hat=None, glasses=True, back=None, prop="hardcover_book", beard=True),
    dict(id="twins", name="小满与小圆", role="regular", skin=SKIN_ROSY,
         hair=(0.36, 0.24, 0.18), hair_style="twintails",
         shirt=(0.94, 0.48, 0.52), apron=(0.48, 0.68, 0.88), accent=(0.98, 0.86, 0.42),
         hat="twin_bows", glasses=False, back=None, prop="twin_doll", small=True),
    dict(id="nurse", name="小敏", role="regular", skin=SKIN_LIGHT,
         hair=(0.26, 0.20, 0.18), hair_style="ponytail",
         shirt=(0.70, 0.86, 0.96), apron=(0.97, 0.98, 0.99), accent=(0.92, 0.48, 0.56),
         hat="nurse_cap", glasses=False, back=None, prop="cup"),

    # 3 Special VIPs
    dict(id="critic", name="莫先生", role="vip", skin=SKIN_LIGHT,
         hair=(0.24, 0.24, 0.28), hair_style="neat",
         shirt=(0.22, 0.26, 0.38), apron=None, accent=(0.92, 0.74, 0.32),
         hat="top_hat", glasses="monocle", back=None, prop="star_book", beard=True),
    dict(id="blogger", name="橘子酱", role="vip", skin=SKIN_ROSY,
         hair=(0.86, 0.46, 0.26), hair_style="wave",
         shirt=(0.99, 0.88, 0.78), apron=(0.96, 0.68, 0.76), accent=(0.98, 0.82, 0.44),
         hat="cream_bow", glasses=False, back=None, prop="selfie_ring"),
    dict(id="granny", name="糖果奶奶", role="vip", skin=SKIN_ROSY,
         hair=(0.92, 0.92, 0.95), hair_style="bun",
         shirt=(0.76, 0.66, 0.84), apron=(0.98, 0.95, 0.92), accent=(0.92, 0.74, 0.42),
         hat="lace_shawl", glasses=True, back=None, prop="candy_tin"),
]


def render_body(ch):
    c = make_layer(144)
    sc = 0.88 if ch.get("small") else 1.0
    cx = 72.0

    # Back accessories behind torso
    bk = ch.get("back")
    if bk == "art_tube":
        shade_rrect(c, cx + 24, 68, 10, 34, 7, (0.58, 0.38, 0.22), spec=0.25)
    elif bk == "laptop_bag":
        shade_rrect(c, cx - 22, 74, 15, 22, 6, (0.30, 0.34, 0.40), spec=0.20)
    elif bk == "tote_bag":
        shade_rrect(c, cx + 22, 82, 13, 17, 5, (0.94, 0.90, 0.80), spec=0.18)
    elif bk == "schoolbag":
        shade_rrect(c, cx - 20, 74, 14, 18, 6, (0.96, 0.80, 0.28), spec=0.25)
    elif bk == "delivery_box":
        shade_rrect(c, cx - 24, 66, 18, 22, 6, (0.96, 0.48, 0.16), spec=0.32)

    # Legs / shoes (subtle stubby diorama boots, RigRenderer also animates stepping bounce)
    shoe_col = (0.38, 0.26, 0.20)
    shade_ellipsoid(c, cx - 13 * sc, 118, 10 * sc, 8 * sc, shoe_col, spec=0.25)
    shade_ellipsoid(c, cx + 13 * sc, 118, 10 * sc, 8 * sc, shoe_col, spec=0.25)

    # Torso / dress / jacket
    shade_rrect(c, cx, 78, 27 * sc, 33 * sc, 16 * sc, ch["shirt"], spec=0.20)

    # Apron or overalls
    if ch.get("apron"):
        shade_rrect(c, cx, 85, 20 * sc, 25 * sc, 10 * sc, ch["apron"], spec=0.18)
        # Pocket detail
        shade_rrect(c, cx, 93, 11 * sc, 7 * sc, 4, ch["shirt"], spec=0.12)

    # Collar / scarf / bow accent
    shade_ellipsoid(c, cx, 50, 14 * sc, 7 * sc, ch["accent"], spec=0.28)

    # Rounded stubby left & right arms
    shade_ellipsoid(c, cx - 29 * sc, 75, 9 * sc, 14 * sc, ch["shirt"], spec=0.20)
    shade_ellipsoid(c, cx + 29 * sc, 75, 9 * sc, 14 * sc, ch["shirt"], spec=0.20)
    shade_ellipsoid(c, cx - 30 * sc, 88, 7 * sc, 7 * sc, ch["skin"], spec=0.22)
    shade_ellipsoid(c, cx + 30 * sc, 88, 7 * sc, 7 * sc, ch["skin"], spec=0.22)
    return to_pil(c)


def render_head(ch):
    c = make_layer(144)
    cx, cy = 72.0, 82.0
    hr = 34.0 if not ch.get("small") else 31.0
    hair = ch["hair"]
    hs = ch["hair_style"]

    # Back hair silhouette behind head
    if hs == "long":
        shade_rrect(c, cx, cy + 16, hr * 1.08, 28, 16, hair, spec=0.26)
    elif hs == "wave":
        shade_ellipsoid(c, cx - 24, cy + 16, 17, 24, hair, spec=0.28)
        shade_ellipsoid(c, cx + 24, cy + 16, 17, 24, hair, spec=0.28)
    elif hs == "twintails":
        shade_ellipsoid(c, cx - 34, cy + 10, 13, 22, hair, spec=0.30)
        shade_ellipsoid(c, cx + 34, cy + 10, 13, 22, hair, spec=0.30)
    elif hs == "ponytail":
        shade_ellipsoid(c, cx + 30, cy + 8, 13, 22, hair, spec=0.30)
    elif hs == "bun":
        shade_ellipsoid(c, cx, cy - hr - 8, 17, 15, hair, spec=0.32)

    # Cute side ears
    shade_ellipsoid(c, cx - hr + 2, cy + 4, 8, 9, ch["skin"], spec=0.20)
    shade_ellipsoid(c, cx + hr - 2, cy + 4, 8, 9, ch["skin"], spec=0.20)

    # Plump 3D clay head sphere
    shade_ellipsoid(c, cx, cy, hr, hr * 0.94, ch["skin"], spec=0.26, rim=0.14)

    # Rosy warm cheeks
    shade_ellipsoid(c, cx - hr * 0.54, cy + 10, 7.5, 4.5, (0.98, 0.62, 0.64), spec=0.05, rim=0.0, outline=(0.98, 0.62, 0.64))
    shade_ellipsoid(c, cx + hr * 0.54, cy + 10, 7.5, 4.5, (0.98, 0.62, 0.64), spec=0.05, rim=0.0, outline=(0.98, 0.62, 0.64))

    # Front sculpted bangs / top hair cap (clean high forehead framing, never blocking eyes/glasses!)
    shade_ellipsoid(c, cx, cy - hr * 0.66, hr * 0.98, hr * 0.46, hair, spec=0.28)
    shade_ellipsoid(c, cx - hr * 0.78, cy - hr * 0.12, hr * 0.24, hr * 0.46, hair, spec=0.24)
    shade_ellipsoid(c, cx + hr * 0.78, cy - hr * 0.12, hr * 0.24, hr * 0.46, hair, spec=0.24)
    shade_ellipsoid(c, cx - hr * 0.22, cy - hr * 0.50, hr * 0.44, hr * 0.22, hair, spec=0.26)
    shade_ellipsoid(c, cx + hr * 0.26, cy - hr * 0.52, hr * 0.36, hr * 0.20, hair, spec=0.26)

    # Beard / mustache for Grandpa / Bookman / Michelin Critic
    if ch.get("beard"):
        bcol = (0.92, 0.92, 0.94) if ch["id"] == "grandpa" else hair
        shade_ellipsoid(c, cx - 7, cy + 18, 9, 4.5, bcol, spec=0.2)
        shade_ellipsoid(c, cx + 7, cy + 18, 9, 4.5, bcol, spec=0.2)

    # Hats / headwear (all sculpted 3D clay!)
    hat = ch.get("hat")
    if hat == "chef":
        shade_rrect(c, cx, cy - hr - 2, 24, 10, 5, (0.98, 0.97, 0.95), spec=0.25)
        shade_ellipsoid(c, cx, cy - hr - 20, 28, 17, (0.99, 0.98, 0.96), spec=0.30)
        shade_ellipsoid(c, cx - 14, cy - hr - 18, 14, 13, (0.99, 0.98, 0.96), spec=0.28)
        shade_ellipsoid(c, cx + 14, cy - hr - 18, 14, 13, (0.99, 0.98, 0.96), spec=0.28)
    elif hat == "beret_caramel":
        shade_ellipsoid(c, cx - 4, cy - hr - 5, 32, 14, (0.72, 0.46, 0.26), spec=0.28)
        shade_ellipsoid(c, cx - 4, cy - hr - 18, 5, 5, (0.50, 0.30, 0.16), spec=0.3)
    elif hat == "beret_matcha":
        shade_ellipsoid(c, cx + 4, cy - hr - 5, 32, 14, (0.52, 0.70, 0.46), spec=0.28)
        shade_ellipsoid(c, cx + 4, cy - hr - 18, 5, 5, (0.36, 0.50, 0.32), spec=0.3)
    elif hat == "ribbon_pink":
        shade_ellipsoid(c, cx - 14, cy - hr - 4, 13, 9, (0.96, 0.56, 0.68), spec=0.34)
        shade_ellipsoid(c, cx + 14, cy - hr - 4, 13, 9, (0.96, 0.56, 0.68), spec=0.34)
        shade_ellipsoid(c, cx, cy - hr - 4, 7, 7, (0.98, 0.72, 0.78), spec=0.36)
    elif hat == "straw_hat":
        shade_ellipsoid(c, cx, cy - hr + 2, 44, 11, (0.92, 0.80, 0.52), spec=0.22)
        shade_ellipsoid(c, cx, cy - hr - 8, 26, 14, (0.90, 0.76, 0.48), spec=0.24)
        shade_rrect(c, cx, cy - hr - 1, 26, 4, 2, (0.64, 0.38, 0.26), spec=0.2)
    elif hat == "cap_orange":
        shade_ellipsoid(c, cx, cy - hr - 3, 30, 15, (0.96, 0.52, 0.20), spec=0.32)
        shade_ellipsoid(c, cx + 14, cy - hr + 6, 22, 7, (0.88, 0.42, 0.14), spec=0.26)
    elif hat == "helmet_orange":
        shade_ellipsoid(c, cx, cy - hr * 0.45, hr * 1.12, hr * 0.74, (0.98, 0.54, 0.16), spec=0.55)
        shade_rrect(c, cx, cy - hr * 0.30, 12, 10, 4, (0.98, 0.92, 0.42), spec=0.4)
    elif hat == "newsboy":
        shade_ellipsoid(c, cx, cy - hr - 4, 32, 13, (0.56, 0.42, 0.30), spec=0.26)
        shade_ellipsoid(c, cx + 10, cy - hr + 6, 20, 6, (0.42, 0.30, 0.20), spec=0.24)
    elif hat == "top_hat":
        shade_ellipsoid(c, cx, cy - hr + 1, 38, 9, (0.20, 0.24, 0.34), spec=0.36)
        shade_rrect(c, cx, cy - hr - 16, 22, 17, 5, (0.22, 0.26, 0.38), spec=0.36)
        shade_rrect(c, cx, cy - hr - 4, 23, 4, 2, (0.92, 0.74, 0.32), spec=0.6)
    elif hat == "cream_bow":
        shade_ellipsoid(c, cx - 15, cy - hr - 4, 14, 10, (0.98, 0.90, 0.78), spec=0.34)
        shade_ellipsoid(c, cx + 15, cy - hr - 4, 14, 10, (0.98, 0.90, 0.78), spec=0.34)
        shade_ellipsoid(c, cx, cy - hr - 4, 7, 7, (0.94, 0.62, 0.68), spec=0.36)
    elif hat == "nurse_cap":
        shade_rrect(c, cx, cy - hr - 8, 19, 10, 5, (0.99, 0.99, 1.0), spec=0.3)
        shade_rrect(c, cx, cy - hr - 8, 6, 2.5, 1, (0.92, 0.40, 0.48), spec=0.2)
        shade_rrect(c, cx, cy - hr - 8, 2.5, 6, 1, (0.92, 0.40, 0.48), spec=0.2)
    elif hat == "twin_bows":
        shade_ellipsoid(c, cx - 28, cy - 16, 9, 7, (0.94, 0.40, 0.48), spec=0.35)
        shade_ellipsoid(c, cx + 28, cy - 16, 9, 7, (0.42, 0.66, 0.90), spec=0.35)
    elif hat == "lace_shawl":
        shade_ellipsoid(c, cx, cy - hr - 6, 22, 10, (0.98, 0.95, 0.92), spec=0.32)
    elif hat in ("flower_clip", "pearl_pin", "hairclips"):
        shade_ellipsoid(c, cx + 20, cy - 18, 9, 9, ch["accent"], spec=0.45)

    img = to_pil(c)
    # Glasses / golden monocle drawn crisp on top
    if ch.get("glasses") is True:
        d = ImageDraw.Draw(img)
        gc = (74, 54, 44, 240)
        d.ellipse([cx - 21, cy - 4, cx - 5, cy + 12], outline=gc, width=3)
        d.ellipse([cx + 5, cy - 4, cx + 21, cy + 12], outline=gc, width=3)
        d.line([cx - 5, cy + 4, cx + 5, cy + 4], fill=gc, width=3)
    elif ch.get("glasses") == "monocle":
        d = ImageDraw.Draw(img)
        gold = (224, 176, 68, 255)
        d.ellipse([cx + 4, cy - 5, cx + 22, cy + 13], outline=gold, width=4)
        d.line([cx + 22, cy + 8, cx + 25, cy + 28], fill=gold, width=2)
    return img


def render_prop(prop_id):
    c = make_layer(96)
    cx, cy = 48.0, 48.0
    if prop_id == "wood_tray":
        shade_ellipsoid(c, cx, cy + 6, 30, 12, (0.76, 0.56, 0.36), spec=0.28)
        shade_ellipsoid(c, cx, cy + 4, 24, 8, (0.86, 0.68, 0.46), spec=0.24)
    elif prop_id == "rolling_pin":
        shade_rrect(c, cx, cy, 28, 7, 5, (0.84, 0.65, 0.44), spec=0.30)
        shade_rrect(c, cx - 34, cy, 8, 4, 3, (0.64, 0.44, 0.28), spec=0.25)
        shade_rrect(c, cx + 34, cy, 8, 4, 3, (0.64, 0.44, 0.28), spec=0.25)
    elif prop_id == "milk_pitcher":
        shade_rrect(c, cx, cy + 4, 16, 18, 7, (0.84, 0.88, 0.92), spec=0.70)
        shade_ellipsoid(c, cx + 18, cy + 4, 7, 11, (0.78, 0.82, 0.86), spec=0.65)
    elif prop_id in ("recipe_book", "hardcover_book", "star_book", "notepad"):
        col = {"recipe_book": (0.64, 0.38, 0.28), "hardcover_book": (0.34, 0.52, 0.44),
               "star_book": (0.24, 0.28, 0.44), "notepad": (0.94, 0.86, 0.68)}[prop_id]
        shade_rrect(c, cx, cy, 18, 22, 4, col, spec=0.28)
        shade_rrect(c, cx + 2, cy, 13, 17, 3, (0.98, 0.95, 0.88), spec=0.18)
        if prop_id == "star_book":
            shade_ellipsoid(c, cx + 2, cy, 7, 7, (0.96, 0.80, 0.32), spec=0.70)
    elif prop_id == "phone":
        shade_rrect(c, cx, cy, 11, 18, 4, (0.26, 0.30, 0.38), spec=0.55)
        shade_rrect(c, cx, cy, 8, 13, 2, (0.74, 0.90, 0.98), spec=0.45)
    elif prop_id == "camera":
        shade_rrect(c, cx, cy + 2, 22, 15, 5, (0.26, 0.26, 0.30), spec=0.45)
        shade_rrect(c, cx, cy - 10, 20, 5, 2, (0.84, 0.86, 0.88), spec=0.65)
        shade_ellipsoid(c, cx, cy + 4, 10, 10, (0.42, 0.46, 0.52), spec=0.75)
        shade_ellipsoid(c, cx, cy + 4, 5, 5, (0.16, 0.20, 0.28), spec=0.90)
    elif prop_id == "flower_basket":
        shade_rrect(c, cx, cy + 12, 22, 14, 8, (0.78, 0.58, 0.36), spec=0.22)
        for fx, fy, fc in ((cx - 10, cy - 2, (0.96, 0.58, 0.68)), (cx + 8, cy - 4, (0.98, 0.86, 0.46)), (cx, cy - 8, (0.96, 0.96, 0.98))):
            shade_ellipsoid(c, fx, fy, 9, 9, fc, spec=0.35)
    elif prop_id == "selfie_ring":
        shade_rrect(c, cx, cy + 18, 4, 22, 2, (0.82, 0.84, 0.88), spec=0.6)
        shade_ellipsoid(c, cx, cy - 10, 18, 18, (0.99, 0.96, 0.88), spec=0.8)
        shade_ellipsoid(c, cx, cy - 10, 10, 10, (0.94, 0.72, 0.76), spec=0.3)
    elif prop_id == "candy_tin":
        shade_ellipsoid(c, cx, cy + 4, 22, 15, (0.84, 0.72, 0.90), spec=0.55)
        shade_ellipsoid(c, cx, cy - 2, 14, 7, (0.94, 0.80, 0.42), spec=0.65)
    elif prop_id == "lollipop":
        shade_rrect(c, cx, cy + 16, 3, 18, 1, (0.96, 0.94, 0.92), spec=0.3)
        shade_ellipsoid(c, cx, cy - 8, 15, 15, (0.96, 0.46, 0.58), spec=0.6)
        shade_ellipsoid(c, cx, cy - 8, 8, 8, (0.98, 0.92, 0.84), spec=0.5)
    elif prop_id == "brush":
        shade_rrect(c, cx, cy + 8, 4, 24, 2, (0.64, 0.42, 0.26), spec=0.25)
        shade_rrect(c, cx, cy - 12, 5, 5, 2, (0.84, 0.86, 0.90), spec=0.6)
        shade_ellipsoid(c, cx, cy - 22, 8, 10, (0.94, 0.46, 0.58), spec=0.35)
    elif prop_id == "cane":
        shade_rrect(c, cx, cy + 8, 4, 26, 2, (0.52, 0.34, 0.20), spec=0.25)
        shade_ellipsoid(c, cx + 6, cy - 18, 11, 6, (0.64, 0.44, 0.26), spec=0.30)
    elif prop_id == "silk_scarf":
        shade_ellipsoid(c, cx, cy - 4, 20, 11, (0.78, 0.26, 0.36), spec=0.35)
        shade_rrect(c, cx + 10, cy + 12, 7, 16, 4, (0.84, 0.34, 0.44), spec=0.35)
    elif prop_id == "parcel":
        shade_rrect(c, cx, cy + 4, 20, 16, 4, (0.78, 0.60, 0.42), spec=0.22)
        shade_rrect(c, cx, cy + 4, 21, 4, 2, (0.94, 0.88, 0.72), spec=0.30)
    elif prop_id == "cup":
        shade_rrect(c, cx, cy + 4, 14, 15, 5, (0.98, 0.96, 0.92), spec=0.45)
        shade_rrect(c, cx, cy - 10, 16, 4, 2, (0.70, 0.86, 0.96), spec=0.40)
    elif prop_id == "twin_doll":
        shade_ellipsoid(c, cx, cy + 8, 13, 14, (0.94, 0.54, 0.60), spec=0.28)
        shade_ellipsoid(c, cx, cy - 8, 11, 11, (0.99, 0.86, 0.78), spec=0.28)
        shade_ellipsoid(c, cx - 10, cy - 14, 5, 5, (0.48, 0.68, 0.90), spec=0.35)
        shade_ellipsoid(c, cx + 10, cy - 14, 5, 5, (0.96, 0.50, 0.58), spec=0.35)
    else:
        shade_ellipsoid(c, cx, cy, 15, 15, (0.92, 0.72, 0.52), spec=0.35)
    return to_pil(c)


def render_faces():
    """Render 5 crisp animated facial expression overlays (144x144 centered at head face center 72,86)."""
    faces = {}
    cx, cy = 72, 86
    ink = (64, 42, 34, 255)
    white = (255, 255, 255, 255)
    gold = (250, 200, 62, 255)
    pink = (232, 108, 124, 255)

    # 1. normal
    im = Image.new("RGBA", (144, 144), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    for ex in (cx - 13, cx + 13):
        d.ellipse([ex - 5, cy - 6, ex + 5, cy + 5], fill=ink)
        d.ellipse([ex - 3, cy - 4, ex, cy - 1], fill=white)
    d.arc([cx - 7, cy + 6, cx + 7, cy + 16], 15, 165, fill=ink, width=3)
    faces["face_normal"] = im

    # 2. blink
    im = Image.new("RGBA", (144, 144), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.arc([cx - 19, cy - 3, cx - 7, cy + 5], 15, 165, fill=ink, width=3)
    d.arc([cx + 7, cy - 3, cx + 19, cy + 5], 15, 165, fill=ink, width=3)
    d.arc([cx - 7, cy + 6, cx + 7, cy + 16], 15, 165, fill=ink, width=3)
    faces["face_blink"] = im

    # 3. happy (eating / delighted crescent eyes)
    im = Image.new("RGBA", (144, 144), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.arc([cx - 19, cy - 5, cx - 7, cy + 6], 195, 345, fill=ink, width=4)
    d.arc([cx + 7, cy - 5, cx + 19, cy + 6], 195, 345, fill=ink, width=4)
    d.chord([cx - 8, cy + 6, cx + 8, cy + 19], 0, 180, fill=pink, outline=ink, width=2)
    faces["face_happy"] = im

    # 4. starry (tasting signature dessert!)
    im = Image.new("RGBA", (144, 144), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    for ex in (cx - 13, cx + 13):
        pts = []
        for k in range(8):
            ang = k * math.pi / 4.0
            rr = 7.5 if k % 2 == 0 else 3.2
            pts.append((ex + math.cos(ang) * rr, cy + math.sin(ang) * rr))
        d.polygon(pts, fill=gold, outline=ink)
    d.chord([cx - 8, cy + 7, cx + 8, cy + 20], 0, 180, fill=pink, outline=ink, width=2)
    faces["face_starry"] = im

    # 5. yawn (cute gentle waiting yawn - zero anger!)
    im = Image.new("RGBA", (144, 144), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.line([cx - 18, cy, cx - 8, cy], fill=ink, width=3)
    d.line([cx + 8, cy, cx + 18, cy], fill=ink, width=3)
    d.ellipse([cx - 5, cy + 8, cx + 5, cy + 19], fill=pink, outline=ink, width=2)
    faces["face_yawn"] = im
    return faces


def main():
    sprites = {}
    assembled_previews = {}

    faces = render_faces()
    sprites.update(faces)

    prop_cache = {}
    for ch in CHARACTERS:
        cid = ch["id"]
        body = render_body(ch)
        head = render_head(ch)
        sprites[f"char_{cid}_body"] = body
        sprites[f"char_{cid}_head"] = head

        pid = ch["prop"]
        if pid not in prop_cache:
            prop_cache[pid] = render_prop(pid)
            sprites[f"char_prop_{pid}"] = prop_cache[pid]

        # Build assembled figurine preview for visual inspection
        prev = Image.new("RGBA", (160, 190), (0, 0, 0, 0))
        prev.alpha_composite(body, (8, 56))
        prev.alpha_composite(head, (8, 6))
        prev.alpha_composite(faces["face_normal"], (8, 6))
        prev.alpha_composite(prop_cache[pid].resize((56, 56), Image.Resampling.LANCZOS), (94, 96))
        assembled_previews[f"{cid}({ch['name']})"] = prev

    # Pack all character rig parts into bakery_atlas_chars.png (tile 144x144, 8 cols)
    names = list(sprites.keys())
    tile = 144
    cols = 8
    rows = (len(names) + cols - 1) // cols
    atlas = Image.new("RGBA", (cols * tile, rows * tile), (0, 0, 0, 0))
    char_rects = {}
    for i, name in enumerate(names):
        c = i % cols
        r = i // cols
        im = sprites[name]
        if im.size != (tile, tile):
            # Center smaller prop into 144x144 tile
            tmp = Image.new("RGBA", (tile, tile), (0, 0, 0, 0))
            tmp.alpha_composite(im, ((tile - im.size[0]) // 2, (tile - im.size[1]) // 2))
            im = tmp
        atlas.alpha_composite(im, (c * tile, r * tile))
        char_rects[name] = {
            "atlas": "bakery_atlas_chars.png",
            "x": c * tile,
            "y": r * tile,
            "w": tile,
            "h": tile,
        }

    # Save atlas & merge into bakery_atlas.json for BOTH web & android
    for target_dir in (WEB_BAKERY, AND_BAKERY):
        os.makedirs(target_dir, exist_ok=True)
        atlas.save(os.path.join(target_dir, "bakery_atlas_chars.png"), "PNG", optimize=True)
        manifest_path = os.path.join(target_dir, "bakery_atlas.json")
        if os.path.exists(manifest_path):
            with open(manifest_path, "r", encoding="utf-8") as f:
                manifest = json.load(f)
        else:
            manifest = {"version": 1, "atlases": {}, "frames": {}}
        manifest["atlases"]["bakery_atlas_chars.png"] = {"w": atlas.size[0], "h": atlas.size[1]}
        manifest["frames"].update(char_rects)
        manifest["characters"] = [
            {"id": ch["id"], "name": ch["name"], "role": ch["role"], "prop": ch["prop"], "small": bool(ch.get("small"))}
            for ch in CHARACTERS
        ]
        with open(manifest_path, "w", encoding="utf-8") as f:
            json.dump(manifest, f, ensure_ascii=False, indent=2)

    # Generate contact sheet of all 20 assembled characters on warm cream bakery backdrop
    cols_p = 5
    rows_p = 4
    cw, ch_px = 170, 210
    sheet = Image.new("RGB", (cols_p * cw, rows_p * ch_px), (249, 241, 229))
    draw = ImageDraw.Draw(sheet)
    for i, (label, pim) in enumerate(assembled_previews.items()):
        c = i % cols_p
        r = i // cols_p
        x, y = c * cw, r * ch_px
        draw.rectangle([x + 4, y + 4, x + cw - 5, y + ch_px - 5], fill=(244, 234, 218), outline=(220, 202, 180))
        draw.ellipse([x + 38, y + 162, x + 132, y + 184], fill=(214, 198, 182))
        sheet.paste(pim, (x + 5, y + 2), pim)
        draw.text((x + 12, y + ch_px - 22), label.split("(")[0], fill=(82, 54, 38))
    preview_path = os.path.join(ROOT, "art", "bakery_parts", "contact_chars.png")
    sheet.save(preview_path, "PNG", optimize=True)
    print(f"Generated 20 unique 3D clay characters ({len(names)} rig sprites, atlas {atlas.size}) -> web & android!")


if __name__ == "__main__":
    main()
