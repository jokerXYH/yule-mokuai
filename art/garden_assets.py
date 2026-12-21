#!/usr/bin/env python3
"""
《植灵庭院 · 奇植合演》v3.0 多流派差异化 3D 软陶 PBR 部件管线：
- 彻底打破“全员圆球射手”模板！覆盖四大视觉流派、剪影 100% 迥异：
  1) 古风：司晨灯笼莲（弯枝垂挂发光宣纸灯笼+红穗）、青苔镇岳石（石狮耳+青苔星符）、星爆红莲炮（层叠绯红莲苞）
  2) 自然：翡翠弹丸芽（水滴翠首+双叶天线+短圆花苞口）、重甲棘刺堡
  3) 魔法：霜铃水母兰（倒垂发光冰蓝风铃花冠+晶蕊）、赤炎龙首壁（立体龙首花盾，喷吐龙息！）、月华甘露莲
  4) 科技：青铜电弧苇（柔韧芦苇+黄铜双弧磁叉，释放连锁闪电！）、极光雷霜塔（冰晶线圈塔）、星轨电磁弩（藤蔓黄铜磁轨炮！）
- 僵尸彻底重绘为弓背佝偻剪影 + 微曲垂腕抓取丧尸手，告别笔直棍子臂！
"""

import json
import math
import os
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_DIR = os.path.join(ROOT, "web", "assets", "garden")
EMBLEM_PATH = os.path.join(ROOT, "web", "assets", "emblem_garden.png")
SHEET_PATH = os.path.join(ROOT, "art", "garden_contact_sheet.png")
os.makedirs(OUT_DIR, exist_ok=True)


# =============================================================================
# 1. NumPy 向量化 3D 法线光照软陶渲染原语
# =============================================================================

def new_canvas(w, h):
    return np.zeros((h, w, 4), dtype=np.float32)


def alpha_over(dst, src):
    sa = src[..., 3:4]
    da = dst[..., 3:4]
    out_a = sa + da * (1.0 - sa)
    safe_a = np.maximum(out_a, 1e-6)
    dst[..., :3] = (src[..., :3] * sa + dst[..., :3] * da * (1.0 - sa)) / safe_a
    dst[..., 3:4] = out_a
    return dst


def _shade_surface(nx, ny, nz, mask, edge_t, color_rgb, spec=0.28, shininess=26.0,
                   rim=0.18, sss=0.0, metallic=0.0, outline=(0.16, 0.13, 0.11)):
    h, w = mask.shape
    lx, ly, lz = -0.48, -0.56, 0.67
    ndotl = nx * lx + ny * ly + nz * lz
    wrap = np.clip((ndotl + 0.36 + sss * 0.25) / (1.36 + sss * 0.25), 0.0, 1.0)
    hx, hy, hz = lx, ly, lz + 1.0
    hl = math.sqrt(hx * hx + hy * hy + hz * hz)
    ndoth = np.clip((nx * hx + ny * hy + nz * hz) / hl, 0.0, 1.0)
    sp = (ndoth ** shininess) * spec

    bounce = np.clip(nx * 0.55 + ny * 0.62 + nz * 0.35, 0.0, 1.0) * 0.16
    fres = ((1.0 - np.clip(nz, 0.0, 1.0)) ** 2.3) * rim

    c = np.array(color_rgb, dtype=np.float32)
    oc = np.array(outline, dtype=np.float32)
    src = np.zeros((h, w, 4), dtype=np.float32)

    metal_band = 0.0
    if metallic > 0.01:
        metal_band = (np.exp(-((nx + 0.22) ** 2) * 18.0) * 0.44 +
                      np.exp(-((nx - 0.42) ** 2) * 24.0) * 0.24) * metallic

    for ch, kc, bc in ((0, 1.05, 0.86), (1, 0.99, 0.92), (2, 0.88, 1.06)):
        base_diff = c[ch] * (0.38 + 0.68 * wrap * kc + bounce * bc)
        if sss > 0.01:
            base_diff += c[ch] * (1.0 - np.clip(nz, 0.0, 1.0)) * sss * 0.34
        spec_tint = c[ch] * metallic + (1.0 - metallic)
        lit = base_diff + (sp * kc + metal_band) * spec_tint + fres * (0.45 + 0.35 * c[ch])
        lit = lit * (1.0 - edge_t) + oc[ch] * edge_t
        src[..., ch] = np.clip(lit, 0.0, 1.0)
    src[..., 3] = mask
    return src


def draw_ellipsoid(canvas, cx, cy, rx, ry, color, rot=0.0, spec=0.28, shininess=26.0,
                   rim=0.18, sss=0.0, metallic=0.0, outline=(0.16, 0.13, 0.11), outline_w=0.56):
    h, w, _ = canvas.shape
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    dx, dy = xx - cx, yy - cy
    if abs(rot) > 1e-4:
        cr, sr = math.cos(-rot), math.sin(-rot)
        lx, ly = dx * cr - dy * sr, dx * sr + dy * cr
    else:
        lx, ly = dx, dy
    nx, ny = lx / max(rx, 1.0), ly / max(ry, 1.0)
    r2 = nx * nx + ny * ny
    r = np.sqrt(np.maximum(r2, 0.0))
    aa = 1.6 / max(min(rx, ry), 1.0)
    mask = np.clip((1.0 - r) / max(aa, 0.015), 0.0, 1.0)
    if not np.any(mask > 0.01):
        return canvas
    nz = np.sqrt(np.maximum(1.0 - np.minimum(r2, 0.999), 0.0))
    if abs(rot) > 1e-4:
        cr, sr = math.cos(rot), math.sin(rot)
        snx, sny = nx * cr - ny * sr, nx * sr + ny * cr
    else:
        snx, sny = nx, ny
    edge_t = np.clip((r - 0.85) / 0.15, 0.0, 1.0) * outline_w
    src = _shade_surface(snx, sny, nz, mask, edge_t, color, spec, shininess, rim, sss, metallic, outline)
    return alpha_over(canvas, src)


def draw_capsule(canvas, x1, y1, x2, y2, r1, r2, color, spec=0.24, shininess=22.0,
                 rim=0.16, sss=0.0, metallic=0.0, outline=(0.16, 0.13, 0.11), outline_w=0.54):
    h, w, _ = canvas.shape
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    vx, vy = x2 - x1, y2 - y1
    seg_len2 = max(vx * vx + vy * vy, 1e-4)
    t = np.clip(((xx - x1) * vx + (yy - y1) * vy) / seg_len2, 0.0, 1.0)
    px, py = x1 + vx * t, y1 + vy * t
    rad = r1 * (1.0 - t) + r2 * t
    dx, dy = xx - px, yy - py
    dist = np.sqrt(dx * dx + dy * dy + 1e-6)
    mask = np.clip((rad - dist) / 1.5, 0.0, 1.0)
    if not np.any(mask > 0.01):
        return canvas
    rn = np.clip(dist / np.maximum(rad, 1.0), 0.0, 0.999)
    nx = (dx / np.maximum(rad, 1.0)) * 0.92
    ny = (dy / np.maximum(rad, 1.0)) * 0.92
    nz = np.sqrt(np.maximum(1.0 - np.minimum(nx * nx + ny * ny, 0.995), 0.05))
    edge_t = np.clip((rn - 0.80) / 0.20, 0.0, 1.0) * outline_w
    src = _shade_surface(nx, ny, nz, mask, edge_t, color, spec, shininess, rim, sss, metallic, outline)
    return alpha_over(canvas, src)


def draw_rbox(canvas, cx, cy, hw, hh, rad, color, rot=0.0, spec=0.22, shininess=20.0,
              rim=0.15, sss=0.0, metallic=0.0, outline=(0.16, 0.13, 0.11), outline_w=0.54):
    h, w, _ = canvas.shape
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    dx, dy = xx - cx, yy - cy
    if abs(rot) > 1e-4:
        cr, sr = math.cos(-rot), math.sin(-rot)
        lx, ly = dx * cr - dy * sr, dx * sr + dy * cr
    else:
        lx, ly = dx, dy
    qx = np.abs(lx) - max(hw - rad, 1.0)
    qy = np.abs(ly) - max(hh - rad, 1.0)
    dist = np.sqrt(np.maximum(qx, 0.0) ** 2 + np.maximum(qy, 0.0) ** 2) + np.minimum(np.maximum(qx, qy), 0.0) - rad
    mask = np.clip(-dist / 1.5, 0.0, 1.0)
    if not np.any(mask > 0.01):
        return canvas
    nx = np.clip(lx / max(hw, 1.0), -1.0, 1.0) * 0.80
    ny = np.clip(ly / max(hh, 1.0), -1.0, 1.0) * 0.72
    nz = np.sqrt(np.maximum(1.0 - np.minimum(nx * nx + ny * ny, 0.98), 0.08))
    if abs(rot) > 1e-4:
        cr, sr = math.cos(rot), math.sin(rot)
        snx, sny = nx * cr - ny * sr, nx * sr + ny * cr
    else:
        snx, sny = nx, ny
    edge_t = np.clip((dist + 2.6) / 2.6, 0.0, 1.0) * outline_w
    src = _shade_surface(snx, sny, nz, mask, edge_t, color, spec, shininess, rim, sss, metallic, outline)
    return alpha_over(canvas, src)


def draw_poly_shaded(canvas, pts, color, spec=0.22, metallic=0.0, sss=0.0, outline=(0.16, 0.13, 0.11), outline_px=2.2):
    h, w, _ = canvas.shape
    mask_img = Image.new("L", (w, h), 0)
    ImageDraw.Draw(mask_img).polygon([(float(x), float(y)) for x, y in pts], fill=255)
    mask_arr = np.asarray(mask_img, dtype=np.float32) / 255.0
    if not np.any(mask_arr > 0.01):
        return canvas
    blur = np.asarray(mask_img.filter(ImageFilter.GaussianBlur(radius=4.5)), dtype=np.float32) / 255.0
    gy, gx = np.gradient(blur)
    xs, ys = [p[0] for p in pts], [p[1] for p in pts]
    cx, cy = (min(xs) + max(xs)) * 0.5, (min(ys) + max(ys)) * 0.5
    rx, ry = max((max(xs) - min(xs)) * 0.5, 4.0), max((max(ys) - min(ys)) * 0.5, 4.0)
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    nx = np.clip((xx - cx) / rx * 0.65 - gx * 2.2, -0.95, 0.95)
    ny = np.clip((yy - cy) / ry * 0.65 - gy * 2.2, -0.95, 0.95)
    nz = np.sqrt(np.maximum(1.0 - np.minimum(nx * nx + ny * ny, 0.96), 0.10))
    erode = mask_img.filter(ImageFilter.MinFilter(size=int(outline_px * 2) | 1))
    edge_t = np.clip(mask_arr - np.asarray(erode, dtype=np.float32) / 255.0, 0.0, 1.0) * 0.62
    soft_mask = np.asarray(mask_img.filter(ImageFilter.GaussianBlur(radius=0.6)), dtype=np.float32) / 255.0
    src = _shade_surface(nx, ny, nz, soft_mask, edge_t, color, spec=spec, metallic=metallic, sss=sss, outline=outline)
    return alpha_over(canvas, src)


def to_pil(arr_f32):
    return Image.fromarray((np.clip(arr_f32, 0.0, 1.0) * 255.0).astype(np.uint8))


def finalize_sprite(canvas_2x, scale=0.5):
    img = to_pil(canvas_2x)
    if scale != 1.0:
        img = img.resize((max(1, int(round(img.width * scale))), max(1, int(round(img.height * scale)))),
                         Image.Resampling.LANCZOS)
    return img


# =============================================================================
# 2. 四大流派（古风 / 自然 / 魔法 / 科技）剪影 100% 迥异的植灵部件！
# =============================================================================

JADE_LEAF = (0.26, 0.66, 0.34)
JADE_DARK = (0.15, 0.44, 0.24)
JADE_MINT = (0.44, 0.84, 0.48)
FROST_PALE = (0.58, 0.88, 0.98)
FROST_MID = (0.30, 0.66, 0.90)
FROST_DEEP = (0.16, 0.42, 0.72)
AMBER_GOLD = (0.98, 0.76, 0.22)
AMBER_FIRE = (0.94, 0.40, 0.16)
CRIMSON_LOTUS = (0.90, 0.24, 0.30)
LOTUS_PINK = (0.98, 0.56, 0.60)
BRASS = (0.84, 0.66, 0.30)
BRASS_DARK = (0.56, 0.42, 0.18)
TEAL_REED = (0.24, 0.58, 0.54)
SPARK_CYAN = (0.46, 0.92, 1.0)
STONE_MOSS = (0.52, 0.56, 0.54)
MAG_PURPLE = (0.58, 0.38, 0.88)


def make_leaf_base(tint=JADE_LEAF, dark=JADE_DARK):
    c = new_canvas(180, 100)
    draw_ellipsoid(c, 58, 48, 40, 16, dark, rot=-0.26, spec=0.22, sss=0.25)
    draw_ellipsoid(c, 122, 48, 40, 16, dark, rot=0.26, spec=0.22, sss=0.25)
    draw_ellipsoid(c, 64, 58, 44, 18, tint, rot=-0.12, spec=0.30, sss=0.32)
    draw_ellipsoid(c, 116, 58, 44, 18, tint, rot=0.12, spec=0.30, sss=0.32)
    draw_ellipsoid(c, 90, 52, 18, 12, dark, spec=0.18)
    return finalize_sprite(c), (0.5, 0.62)


def make_plant_stem(color=JADE_LEAF, leaf_col=JADE_MINT):
    c = new_canvas(120, 150)
    draw_capsule(c, 60, 134, 55, 84, 11, 9.5, color, spec=0.25, sss=0.25)
    draw_capsule(c, 55, 84, 62, 30, 9.5, 8.5, color, spec=0.28, sss=0.28)
    draw_ellipsoid(c, 36, 92, 20, 9, leaf_col, rot=-0.45, spec=0.28, sss=0.32)
    draw_ellipsoid(c, 82, 72, 19, 8.5, leaf_col, rot=0.40, spec=0.28, sss=0.32)
    return finalize_sprite(c), (0.5, 0.88)


# --- 1) 【古风·司晨灯笼莲】 & 【月华甘露莲】：弯曲莲枝 + 垂挂雕花宣纸小灯笼 + 红穗！ ---
def make_lantern_branch(ice=False):
    """Graceful S-curved lotus lantern branch rising up and curving forward (180×190 -> 90×95)."""
    c = new_canvas(180, 190)
    stem_c = FROST_MID if ice else (0.34, 0.56, 0.30)
    leaf_c = FROST_PALE if ice else JADE_MINT
    # Broad lotus pad at bottom
    draw_ellipsoid(c, 84, 166, 54, 16, (0.20, 0.48, 0.66) if ice else JADE_DARK, spec=0.26, sss=0.25)
    draw_ellipsoid(c, 80, 162, 46, 13, leaf_c, spec=0.30, sss=0.30)
    # Arching branch like a classical garden lantern hook!
    draw_capsule(c, 74, 160, 56, 102, 10, 8, stem_c, spec=0.26)
    draw_capsule(c, 56, 102, 72, 42, 8, 6.5, stem_c, spec=0.26)
    draw_capsule(c, 72, 42, 114, 34, 6.5, 5, stem_c, spec=0.26)
    # Decorative curled leaf on arch
    draw_ellipsoid(c, 42, 88, 22, 10, leaf_c, rot=-0.55, spec=0.30, sss=0.32)
    draw_ellipsoid(c, 92, 26, 16, 7, leaf_c, rot=-0.18, spec=0.30)
    return finalize_sprite(c), (0.46, 0.88)


def make_lantern_pod(ice=False, glow=False):
    """Hanging carved Xuan-paper lotus lantern pod with brass caps & silk tassel (140×170 -> 70×85)."""
    c = new_canvas(140, 170)
    # Silk tassel hanging beneath lantern
    tassel = FROST_PALE if ice else (0.88, 0.24, 0.22)
    draw_capsule(c, 70, 124, 70, 152, 5, 9, tassel, spec=0.22)
    draw_ellipsoid(c, 70, 124, 10, 7, BRASS, spec=0.68, metallic=0.85)
    # Ribbed pumpkin-like classical paper lantern body!
    main_c = (0.76, 0.95, 1.0) if (ice and glow) else (FROST_PALE if ice else ((1.0, 0.92, 0.52) if glow else (0.99, 0.80, 0.34)))
    side_c = (0.48, 0.82, 0.98) if ice else ((0.98, 0.72, 0.24) if glow else (0.94, 0.56, 0.18))
    rim_c = (0.14, 0.34, 0.54) if ice else (0.44, 0.22, 0.08)
    draw_ellipsoid(c, 48, 76, 26, 40, side_c, spec=0.34, sss=0.45, outline=rim_c)
    draw_ellipsoid(c, 92, 76, 26, 40, side_c, spec=0.34, sss=0.45, outline=rim_c)
    draw_ellipsoid(c, 70, 76, 36, 44, main_c, spec=0.42, sss=0.52, outline=rim_c)
    # Brass top & bottom filigree caps + hanging ring
    draw_rbox(c, 70, 32, 24, 7, 4, BRASS, spec=0.72, metallic=0.88, outline=(0.28, 0.18, 0.06))
    draw_rbox(c, 70, 118, 22, 6, 3, BRASS, spec=0.72, metallic=0.88, outline=(0.28, 0.18, 0.06))
    draw_capsule(c, 70, 14, 70, 28, 3.5, 3.5, BRASS, spec=0.65, metallic=0.85)
    return finalize_sprite(c), (0.50, 0.14)


# --- 2) 【自然·翡翠弹丸芽】 & 【曜阳浮灯炮】：水滴翠芽首 + 短圆花苞口 ---
def make_jade_head(hybrid_gold=False):
    c = new_canvas(200, 180)
    body = (0.62, 0.88, 0.34) if hybrid_gold else JADE_MINT
    accent = AMBER_GOLD if hybrid_gold else JADE_LEAF
    rim_c = (0.34, 0.24, 0.08) if hybrid_gold else (0.12, 0.32, 0.16)
    if hybrid_gold:
        # Floating golden brass halo petals behind head!
        for i in range(8):
            a = i * (math.pi * 2 / 8.0)
            draw_ellipsoid(c, 96 + math.cos(a) * 56, 94 + math.sin(a) * 52, 18, 9.5,
                           AMBER_GOLD if i % 2 == 0 else (1.0, 0.90, 0.48), rot=a, spec=0.45, sss=0.35, outline=rim_c)
    # Charming curved twin sprout antenna on top!
    draw_capsule(c, 84, 52, 62, 22, 6, 4.5, accent, spec=0.28, outline=rim_c)
    draw_ellipsoid(c, 46, 26, 22, 11, body, rot=-0.42, spec=0.35, sss=0.35, outline=rim_c)
    draw_ellipsoid(c, 76, 18, 17, 9, JADE_MINT, rot=0.35, spec=0.34, sss=0.35, outline=rim_c)
    draw_ellipsoid(c, 46, 96, 22, 11, accent, rot=-0.22, spec=0.26, outline=rim_c)
    # Plump organic teardrop-round head
    draw_ellipsoid(c, 98, 96, 48, 44, body, spec=0.38, shininess=30, sss=0.36, outline=rim_c)
    draw_ellipsoid(c, 94, 138, 22, 9, accent, spec=0.24, outline=rim_c)
    return finalize_sprite(c), (0.46, 0.72)


def make_short_mouth(color=JADE_MINT, rim=(0.12, 0.32, 0.16), hole=(0.06, 0.20, 0.10)):
    """Short cute blossom lip tightly hugging cheek (80×80 -> 40×40)."""
    c = new_canvas(80, 80)
    draw_ellipsoid(c, 32, 40, 20, 20, color, spec=0.36, sss=0.34, outline=rim)
    draw_ellipsoid(c, 46, 40, 15, 21, color, spec=0.42, sss=0.34, outline=rim)
    draw_ellipsoid(c, 50, 40, 8, 13.5, hole, spec=0.06, outline=rim, outline_w=0.35)
    return finalize_sprite(c), (0.26, 0.50)


# --- 3) 【魔法·霜铃水母兰】：倒垂透明冰蓝水晶风铃花冠！彻底告别圆球射手！ ---
def make_frost_bell_stem():
    """Graceful arching ice-orchid stem suspending the hanging bellflower (180×195 -> 90×98)."""
    c = new_canvas(180, 195)
    draw_ellipsoid(c, 82, 172, 48, 15, FROST_DEEP, spec=0.28, sss=0.25)
    draw_ellipsoid(c, 80, 168, 40, 12, FROST_MID, spec=0.32, sss=0.30)
    draw_capsule(c, 74, 166, 54, 108, 9.5, 7.5, FROST_MID, spec=0.34)
    draw_capsule(c, 54, 108, 66, 44, 7.5, 6, FROST_PALE, spec=0.36)
    draw_capsule(c, 66, 44, 108, 40, 6, 5, FROST_PALE, spec=0.36)
    draw_poly_shaded(c, [(52, 96), (18, 76), (48, 114)], FROST_PALE, spec=0.58)
    return finalize_sprite(c), (0.45, 0.88)


def make_frost_bell_crown():
    """Hanging translucent crystalline bellflower crown facing right-down (160×160 -> 80×80)."""
    c = new_canvas(160, 160)
    rim_c = (0.12, 0.30, 0.52)
    # Glowing crystal clapper stamen peeking from underside of bell
    draw_capsule(c, 78, 86, 86, 132, 6, 5, (0.84, 0.98, 1.0), spec=0.65)
    draw_ellipsoid(c, 88, 136, 13, 13, (0.76, 0.96, 1.0), spec=0.80, sss=0.55, outline=rim_c)
    # Flared scalloped crystalline bell petals (jellyfish-orchid silhouette!)
    pts = [(78, 22), (40, 44), (24, 96), (42, 116), (62, 102), (80, 118), (98, 102), (122, 114), (132, 88), (114, 42)]
    draw_poly_shaded(c, pts, FROST_PALE, spec=0.62, sss=0.45, outline=rim_c)
    # Upper ice dome cap
    draw_ellipsoid(c, 78, 56, 38, 28, (0.46, 0.82, 0.98), spec=0.56, sss=0.45, outline=rim_c)
    # Top frost jewel calyx
    draw_poly_shaded(c, [(64, 30), (78, 12), (92, 30)], FROST_MID, spec=0.68, outline=rim_c)
    return finalize_sprite(c), (0.50, 0.16)


# --- 4) 【科技·青铜电弧苇】 & 【极光雷霜塔】：完全非球体！黄铜双弧磁叉 + 冰晶线圈尖塔！ ---
def make_tesla_reed(frost_hybrid=False):
    """
    原创科技植灵：柔韧水草茎身 + 复古黄铜双弧磁叉 + 悬空蓄电晶球 (170×205 -> 85×102)。
    frost_hybrid=True -> 【极光雷霜塔】：双层冰晶特斯拉线圈塔！
    """
    c = new_canvas(170, 205)
    rim_c = (0.12, 0.24, 0.32)
    # Reedy base leaves
    b1, b2 = (FROST_DEEP, FROST_MID) if frost_hybrid else ((0.16, 0.42, 0.40), TEAL_REED)
    draw_ellipsoid(c, 58, 178, 36, 14, b1, rot=-0.22, spec=0.26)
    draw_ellipsoid(c, 112, 178, 36, 14, b1, rot=0.22, spec=0.26)
    draw_ellipsoid(c, 85, 182, 42, 15, b2, spec=0.30)

    if frost_hybrid:
        # Aurora Frost-Tesla Spire: crystal pylon + dual brass induction rings!
        draw_poly_shaded(c, [(66, 176), (74, 48), (96, 48), (104, 176)], FROST_MID, spec=0.58, sss=0.35, outline=rim_c)
        # Dual tilted brass coil rings
        draw_ellipsoid(c, 85, 118, 42, 12, BRASS, spec=0.75, metallic=0.88, outline=(0.28, 0.18, 0.06))
        draw_ellipsoid(c, 85, 86, 36, 10, BRASS, spec=0.75, metallic=0.88, outline=(0.28, 0.18, 0.06))
        # Floating glowing plasma-frost orb at apex!
        draw_ellipsoid(c, 85, 36, 22, 22, (0.74, 0.96, 1.0), spec=0.82, sss=0.60, outline=(0.14, 0.40, 0.68))
        # Side ice fins
        draw_poly_shaded(c, [(66, 134), (36, 110), (62, 154)], FROST_PALE, spec=0.62)
        draw_poly_shaded(c, [(104, 134), (134, 110), (108, 154)], FROST_PALE, spec=0.62)
        return finalize_sprite(c), (0.50, 0.88)

    # Bronze Arc Reed: slender teal reed body + cute puffed face chest + brass fork horns on top!
    draw_capsule(c, 85, 178, 82, 118, 18, 22, TEAL_REED, spec=0.32, sss=0.25, outline=rim_c)
    draw_ellipsoid(c, 85, 114, 34, 32, (0.34, 0.72, 0.66), spec=0.36, sss=0.32, outline=rim_c)
    # Brass collar & twin curved Tesla prongs arching upward!
    draw_rbox(c, 85, 84, 24, 7, 4, BRASS, spec=0.74, metallic=0.88)
    draw_capsule(c, 72, 82, 46, 38, 8, 6, BRASS, spec=0.74, metallic=0.88)
    draw_capsule(c, 98, 82, 124, 38, 8, 6, BRASS, spec=0.74, metallic=0.88)
    # Glowing cyan spark tips
    draw_ellipsoid(c, 46, 34, 11, 11, SPARK_CYAN, spec=0.80, sss=0.55)
    draw_ellipsoid(c, 124, 34, 11, 11, SPARK_CYAN, spec=0.80, sss=0.55)
    # Side reed blades
    draw_ellipsoid(c, 46, 136, 22, 9, JADE_MINT, rot=-0.52, spec=0.28)
    draw_ellipsoid(c, 124, 136, 22, 9, JADE_MINT, rot=0.52, spec=0.28)
    return finalize_sprite(c), (0.50, 0.88)


# --- 5) 【科技×自然·星轨电磁弩】：植物藤蔓缠绕黄铜双磁轨！完全独立剪影！ ---
def make_railgun_head():
    c = new_canvas(210, 170)
    rim_c = (0.20, 0.12, 0.34)
    # Violet-emerald botanical core
    draw_ellipsoid(c, 78, 92, 44, 40, MAG_PURPLE, spec=0.40, sss=0.35, outline=rim_c)
    # Twin parallel brass magnetic accelerator rails extending forward!
    draw_capsule(c, 96, 68, 172, 68, 9, 7, BRASS, spec=0.78, metallic=0.90, outline=(0.28, 0.18, 0.06))
    draw_capsule(c, 96, 112, 172, 112, 9, 7, BRASS, spec=0.78, metallic=0.90, outline=(0.28, 0.18, 0.06))
    # Glowing plasma core between the rails!
    draw_ellipsoid(c, 124, 90, 22, 14, SPARK_CYAN, spec=0.85, sss=0.65, outline=(0.14, 0.42, 0.68))
    # Back leaf fins stabilizing railgun
    draw_poly_shaded(c, [(46, 76), (14, 46), (48, 96)], JADE_MINT, spec=0.34)
    draw_poly_shaded(c, [(46, 108), (14, 136), (48, 94)], JADE_LEAF, spec=0.34)
    return finalize_sprite(c), (0.38, 0.72)


# --- 6) 【古风·青苔镇岳石】 / 【魔法·赤炎龙首壁（立体龙首花盾！）】 / 【自然·重甲棘刺堡】 ---
def make_shield_spirit(dmg_stage=0, mode="moss"):
    c = new_canvas(204, 210)
    if mode == "dragon":
        # 【魔法·赤炎龙首壁】立体赤红火龙花首轮廓（护盾 + 喷吐龙息！）
        rim_c = (0.30, 0.06, 0.06)
        # Golden-crimson dragon petal mane behind head
        for a, rx, ry in ((-2.4, 28, 14), (-1.8, 30, 14), (-1.1, 26, 13), (2.4, 28, 14), (1.9, 28, 14)):
            px, py = 92 + math.cos(a) * 58, 100 + math.sin(a) * 58
            draw_ellipsoid(c, px, py, rx, ry, AMBER_GOLD if a < 0 else AMBER_FIRE, rot=a, spec=0.36, sss=0.36, outline=rim_c)
        # Sturdy crimson dragon-rock torso + sculpted snout facing right!
        draw_ellipsoid(c, 92, 128, 56, 56, (0.78, 0.20, 0.18), spec=0.30, outline=rim_c)
        draw_ellipsoid(c, 96, 86, 48, 42, (0.86, 0.24, 0.20), spec=0.34, outline=rim_c)
        # Sculpted dragon jaw & horns
        draw_rbox(c, 134, 96, 28, 18, 10, (0.90, 0.30, 0.22), spec=0.34, outline=rim_c)
        draw_poly_shaded(c, [(78, 50), (54, 18), (94, 44)], AMBER_GOLD, spec=0.55, outline=rim_c)
        draw_poly_shaded(c, [(102, 48), (90, 14), (118, 46)], AMBER_GOLD, spec=0.55, outline=rim_c)
        # Belly amber armor plates
        draw_ellipsoid(c, 104, 144, 30, 26, (0.96, 0.72, 0.30), spec=0.28, outline=rim_c)
    else:
        base_col = (0.38, 0.58, 0.46) if mode == "thorn" else STONE_MOSS
        rim_c = (0.14, 0.26, 0.18) if mode == "thorn" else (0.20, 0.24, 0.22)
        draw_ellipsoid(c, 102, 122, 60, 64, base_col, spec=0.22, outline=rim_c)
        draw_ellipsoid(c, 102, 80, 48, 44, base_col, spec=0.24, outline=rim_c)
        if mode == "moss":
            # Cute stone guardian lion-ears + emerald moss cap + sprout!
            draw_ellipsoid(c, 64, 52, 15, 16, base_col, spec=0.22, outline=rim_c)
            draw_ellipsoid(c, 140, 52, 15, 16, base_col, spec=0.22, outline=rim_c)
            draw_ellipsoid(c, 102, 42, 38, 17, JADE_LEAF, spec=0.28, sss=0.28)
            draw_capsule(c, 102, 34, 100, 14, 4.5, 3.5, JADE_LEAF)
            draw_ellipsoid(c, 112, 16, 13, 6.5, JADE_MINT, rot=-0.35, spec=0.32)
        else:
            for sy in (66, 98, 132):
                draw_poly_shaded(c, [(146, sy - 12), (184, sy), (146, sy + 12)], JADE_MINT, spec=0.42, outline=rim_c)
            draw_ellipsoid(c, 98, 42, 36, 16, JADE_MINT, spec=0.30, sss=0.30)

    img = to_pil(c)
    d = ImageDraw.Draw(img, "RGBA")
    if mode != "dragon":
        rune_col = (154, 248, 174, 220) if mode == "thorn" else (142, 228, 198, 205)
        d.polygon([(102, 130), (112, 146), (102, 162), (92, 146)], outline=rune_col, width=4)
        d.line([(80, 146), (124, 146)], fill=rune_col, width=3)

    if dmg_stage >= 1:
        cc = (255, 198, 72, 240) if mode == "dragon" else (44, 46, 44, 230)
        d.line([(126, 54), (116, 76), (130, 92)], fill=cc, width=4)
        d.line([(56, 128), (74, 138), (66, 154)], fill=cc, width=4)
    if dmg_stage >= 2:
        cc = (255, 226, 98, 250) if mode == "dragon" else (32, 34, 32, 245)
        d.line([(72, 52), (84, 74), (68, 90), (80, 106)], fill=cc, width=5)
        if mode != "dragon":
            d.rounded_rectangle([116, 60, 148, 78], radius=6, fill=(242, 218, 180, 245), outline=(92, 62, 36, 220), width=2)
        d.polygon([(152, 82), (145, 98), (159, 98)], fill=(128, 216, 255, 235))
        d.ellipse([145, 92, 159, 106], fill=(128, 216, 255, 235))
    return img.resize((102, 105), Image.Resampling.LANCZOS), (0.50, 0.84)


# --- 7) 【古风·星爆红莲炮】：层叠绯红花瓣爆竹莲苞！ ---
def make_lotus_bomb():
    c = new_canvas(200, 190)
    rim_c = (0.34, 0.06, 0.10)
    # Green lotus pad base
    draw_ellipsoid(c, 100, 162, 58, 16, JADE_DARK, spec=0.22)
    draw_ellipsoid(c, 100, 158, 48, 13, JADE_LEAF, spec=0.28)
    # Layered blooming crimson lotus bomb petals
    for ang, rx, ry, col in (
        (-0.85, 24, 46, CRIMSON_LOTUS), (0.85, 24, 46, CRIMSON_LOTUS),
        (-0.42, 28, 52, LOTUS_PINK), (0.42, 28, 52, LOTUS_PINK),
        (0.0, 34, 56, CRIMSON_LOTUS),
    ):
        px = 100 + math.sin(ang) * 34
        py = 112 + abs(ang) * 10
        draw_ellipsoid(c, px, py, rx, ry, col, rot=ang, spec=0.38, sss=0.40, outline=rim_c)
    # Glowing golden fuse spark at crown!
    draw_capsule(c, 100, 56, 108, 30, 4.5, 3.5, BRASS, spec=0.6)
    draw_ellipsoid(c, 110, 24, 15, 15, (1.0, 0.90, 0.36), spec=0.65, sss=0.65)
    return finalize_sprite(c), (0.50, 0.86)


# =============================================================================
# 3. 僵尸骨骼部件（升级：佝偻弓背剪影 + 经典垂腕弯曲丧尸臂！）
# =============================================================================

Z_SKIN = (0.58, 0.68, 0.52)
Z_SKIN_DARK = (0.44, 0.53, 0.39)
Z_SUIT = (0.37, 0.30, 0.26)
Z_SUIT_BACK = (0.25, 0.20, 0.18)
Z_PANTS = (0.28, 0.35, 0.46)
Z_PANTS_BACK = (0.20, 0.25, 0.34)
Z_SHOE = (0.20, 0.16, 0.14)
CK_PLUM = (0.42, 0.24, 0.46)
CK_PLUM_DARK = (0.28, 0.16, 0.32)


def make_z_head(variant="normal"):
    c = new_canvas(150, 150)
    skin = (0.56, 0.62, 0.48) if variant == "angry" else (
        (0.50, 0.58, 0.54) if variant == "clockwork" else Z_SKIN
    )
    draw_ellipsoid(c, 78, 74, 41, 44, skin, rot=0.10, spec=0.22, outline=(0.18, 0.22, 0.16))
    draw_ellipsoid(c, 48, 76, 17, 15, skin, spec=0.18, outline_w=0.22)
    draw_ellipsoid(c, 115, 80, 10, 14, Z_SKIN_DARK, spec=0.16)
    hair_col = (0.78, 0.78, 0.82) if variant in ("paper", "angry") else (0.18, 0.16, 0.15)
    draw_capsule(c, 84, 30, 96, 16, 4.5, 2.0, hair_col, spec=0.15)
    draw_capsule(c, 98, 34, 114, 24, 4.0, 2.0, hair_col, spec=0.15)
    if variant in ("paper", "angry"):
        draw_ellipsoid(c, 108, 60, 12, 18, hair_col, spec=0.18)
    img = to_pil(c)
    d = ImageDraw.Draw(img, "RGBA")
    # Dark tired under-eye hollows (signature PvZ zombie look!)
    d.ellipse([38, 60, 68, 90], fill=(54, 62, 46, 130))
    d.ellipse([66, 61, 98, 92], fill=(54, 62, 46, 130))
    # Upper jagged teeth
    d.rounded_rectangle([44, 98, 76, 110], radius=3, fill=(238, 232, 198, 255), outline=(42, 36, 26, 240), width=2)
    d.line([(55, 98), (55, 110)], fill=(42, 36, 26, 220), width=2)
    d.line([(66, 98), (66, 110)], fill=(42, 36, 26, 220), width=2)
    return img.resize((75, 75), Image.Resampling.LANCZOS), (0.58, 0.78)


def make_z_jaw():
    c = new_canvas(96, 70)
    draw_ellipsoid(c, 48, 36, 34, 22, Z_SKIN_DARK, rot=-0.06, spec=0.16, outline=(0.18, 0.22, 0.15))
    img = to_pil(c)
    d = ImageDraw.Draw(img, "RGBA")
    d.chord([18, 10, 74, 42], start=0, end=180, fill=(78, 24, 30, 245))
    d.rectangle([28, 16, 40, 27], fill=(236, 228, 192, 255), outline=(42, 36, 26, 240), width=2)
    d.rectangle([46, 18, 58, 28], fill=(236, 228, 192, 255), outline=(42, 36, 26, 240), width=2)
    return img.resize((48, 35), Image.Resampling.LANCZOS), (0.76, 0.34)


def make_z_torso(variant="suit"):
    c = new_canvas(148, 170)
    if variant == "clockwork":
        draw_rbox(c, 74, 94, 44, 54, 16, CK_PLUM, spec=0.35, metallic=0.35, outline=(0.18, 0.08, 0.22))
        draw_ellipsoid(c, 74, 56, 56, 26, BRASS, spec=0.68, metallic=0.86, outline=(0.26, 0.18, 0.06))
        draw_ellipsoid(c, 68, 96, 22, 22, BRASS, spec=0.72, metallic=0.86, outline=(0.28, 0.18, 0.06))
        draw_ellipsoid(c, 68, 96, 10, 10, (0.98, 0.62, 0.22), spec=0.45, sss=0.4)
        return finalize_sprite(c), (0.50, 0.80)

    jacket = (0.46, 0.41, 0.36) if variant == "paper" else Z_SUIT
    # Slightly hunched zombie upper back silhouette!
    draw_ellipsoid(c, 84, 62, 34, 32, jacket, spec=0.16, outline=(0.14, 0.11, 0.09))
    draw_rbox(c, 74, 96, 35, 50, 14, jacket, rot=0.10, spec=0.18, outline=(0.14, 0.11, 0.09))
    draw_poly_shaded(c, [(42, 134), (106, 134), (98, 155), (78, 142), (62, 156), (46, 144)], jacket, spec=0.14)
    draw_poly_shaded(c, [(44, 38), (78, 38), (60, 98)], (0.94, 0.91, 0.84), spec=0.18, outline=(0.24, 0.20, 0.18), outline_px=1.5)
    if variant != "paper":
        draw_poly_shaded(c, [(50, 48), (62, 48), (54, 124), (44, 108)], (0.86, 0.24, 0.20), spec=0.28, outline=(0.28, 0.06, 0.06), outline_px=1.5)
    else:
        draw_capsule(c, 54, 44, 52, 128, 5.5, 5.5, (0.72, 0.24, 0.22), spec=0.20)
        draw_capsule(c, 82, 44, 84, 128, 5.5, 5.5, (0.72, 0.24, 0.22), spec=0.20)
    return finalize_sprite(c), (0.52, 0.82)


def make_z_limb(kind="arm_front", variant="suit"):
    is_ck = variant == "clockwork"
    if kind in ("arm_front", "arm_back"):
        # Authentic bent-elbow drooping-wrist zombie reaching arm! (154×116 -> 77×58)
        c = new_canvas(154, 116)
        is_back = kind == "arm_back"
        sleeve = (CK_PLUM_DARK if is_back else CK_PLUM) if is_ck else (Z_SUIT_BACK if is_back else Z_SUIT)
        skin = BRASS if is_ck else (Z_SKIN_DARK if is_back else Z_SKIN)
        # Upper arm slopes slightly down-left from shoulder (122, 34) to bent elbow (74, 54)
        draw_capsule(c, 122, 34, 74, 54, 16, 13, sleeve, spec=0.22, metallic=0.35 if is_ck else 0.0)
        # Forearm reaches forward-left from elbow (74, 54) to wrist (32, 48)
        draw_capsule(c, 74, 54, 32, 48, 11.5, 9.5, skin, spec=0.26, metallic=0.75 if is_ck else 0.0)
        # Limp drooping zombie hand & curled fingers hanging DOWN from wrist!
        draw_ellipsoid(c, 24, 58, 12, 14, skin, rot=0.28, spec=0.24, metallic=0.75 if is_ck else 0.0)
        draw_capsule(c, 18, 62, 14, 78, 4.2, 3.0, skin, spec=0.20)
        draw_capsule(c, 26, 66, 23, 82, 4.0, 2.8, skin, spec=0.20)
        return finalize_sprite(c), (0.79, 0.30)

    if kind in ("thigh_front", "thigh_back"):
        c = new_canvas(84, 120)
        is_back = kind == "thigh_back"
        col = (CK_PLUM_DARK if is_back else CK_PLUM) if is_ck else (Z_PANTS_BACK if is_back else Z_PANTS)
        draw_capsule(c, 42, 24, 42, 96, 19.5, 15.5, col, spec=0.20, metallic=0.25 if is_ck else 0.0)
        return finalize_sprite(c), (0.50, 0.20)

    c = new_canvas(104, 120)
    is_back = kind == "shin_back"
    col = (BRASS if not is_back else BRASS_DARK) if is_ck else (Z_PANTS_BACK if is_back else Z_PANTS)
    shoe = (0.24, 0.16, 0.24) if is_ck else Z_SHOE
    draw_capsule(c, 60, 22, 58, 86, 14, 11.5, col, spec=0.24, metallic=0.65 if is_ck else 0.0)
    draw_ellipsoid(c, 44, 94, 26, 14, shoe, rot=-0.05, spec=0.32, shininess=24)
    draw_rbox(c, 50, 102, 23, 5, 3, (0.12, 0.10, 0.09), spec=0.14)
    return finalize_sprite(c), (0.58, 0.18)


def make_gardener_hat():
    c = new_canvas(140, 80)
    draw_ellipsoid(c, 70, 52, 60, 16, (0.76, 0.62, 0.34), spec=0.20, outline=(0.32, 0.22, 0.10))
    draw_ellipsoid(c, 70, 36, 36, 22, (0.86, 0.72, 0.42), spec=0.24, outline=(0.32, 0.22, 0.10))
    draw_rbox(c, 70, 44, 34, 5, 3, (0.78, 0.24, 0.20), spec=0.22)
    return finalize_sprite(c), (0.50, 0.74)


def make_armor_pot(damaged=False):
    c = new_canvas(150, 160)
    draw_capsule(c, 75, 44, 82, 18, 4.5, 3.0, JADE_LEAF)
    draw_ellipsoid(c, 94, 18, 15, 7, JADE_MINT, rot=-0.35, spec=0.32)
    draw_ellipsoid(c, 68, 22, 13, 6.5, JADE_MINT, rot=0.45, spec=0.32)
    pts = [(26, 134), (124, 134), (108, 42), (42, 42)] if not damaged else [(26, 134), (124, 134), (114, 78), (94, 62), (82, 42), (42, 42), (34, 92)]
    draw_poly_shaded(c, pts, (0.82, 0.40, 0.24), spec=0.30, outline=(0.30, 0.12, 0.06))
    draw_rbox(c, 75, 130, 52, 12, 6, (0.74, 0.34, 0.18), spec=0.28, outline=(0.28, 0.10, 0.06))
    img = to_pil(c)
    if damaged:
        d = ImageDraw.Draw(img, "RGBA")
        d.line([(62, 54), (78, 84), (58, 114)], fill=(44, 18, 8, 240), width=4)
    return img.resize((75, 80), Image.Resampling.LANCZOS), (0.50, 0.84)


def make_armor_kettle(damaged=False):
    c = new_canvas(170, 150)
    draw_capsule(c, 52, 76, 18, 44, 12, 7, (0.76, 0.48, 0.24), spec=0.72, metallic=0.88, outline=(0.24, 0.14, 0.06))
    draw_ellipsoid(c, 88, 82, 48, 44, (0.84, 0.56, 0.30), spec=0.74, metallic=0.88, outline=(0.24, 0.14, 0.06))
    draw_ellipsoid(c, 88, 36, 14, 9, (0.28, 0.22, 0.18), spec=0.35)
    draw_rbox(c, 88, 122, 44, 9, 5, (0.68, 0.44, 0.22), spec=0.68, metallic=0.85)
    img = to_pil(c)
    d = ImageDraw.Draw(img, "RGBA")
    d.arc([104, 48, 154, 114], start=-75, end=80, fill=(64, 42, 24, 245), width=8)
    if damaged:
        d.line([(64, 62), (96, 86), (76, 108)], fill=(46, 26, 12, 245), width=5)
    return img.resize((85, 75), Image.Resampling.LANCZOS), (0.52, 0.82)


def make_armor_clockwork_helm(damaged=False):
    c = new_canvas(170, 160)
    draw_ellipsoid(c, 88, 82, 52, 50, BRASS, spec=0.74, metallic=0.88, outline=(0.24, 0.16, 0.06))
    draw_ellipsoid(c, 108, 30, 34, 15, (0.84, 0.22, 0.34), rot=-0.22, spec=0.34)
    draw_rbox(c, 52, 86, 24, 16, 6, (0.20, 0.16, 0.22), spec=0.45, metallic=0.6)
    img = to_pil(c)
    d = ImageDraw.Draw(img, "RGBA")
    d.rounded_rectangle([36, 80, 68, 90], radius=4, fill=(255, 192, 54, 245), outline=(42, 24, 14, 240), width=2)
    if damaged:
        d.line([(76, 44), (104, 78), (84, 106)], fill=(48, 28, 12, 245), width=5)
    return img.resize((85, 80), Image.Resampling.LANCZOS), (0.54, 0.68)


def make_clockwork_key():
    c = new_canvas(100, 100)
    draw_capsule(c, 16, 50, 56, 50, 8, 8, BRASS, spec=0.75, metallic=0.90)
    draw_ellipsoid(c, 68, 32, 20, 16, BRASS, spec=0.75, metallic=0.90)
    draw_ellipsoid(c, 68, 68, 20, 16, BRASS, spec=0.75, metallic=0.90)
    arr = np.array(to_pil(c))
    yy, xx = np.mgrid[0:100, 0:100]
    h1 = ((xx - 68) ** 2) / 64.0 + ((yy - 32) ** 2) / 42.0 < 1.0
    h2 = ((xx - 68) ** 2) / 64.0 + ((yy - 68) ** 2) / 42.0 < 1.0
    arr[h1 | h2, 3] = 0
    return Image.fromarray(arr).resize((50, 50), Image.Resampling.LANCZOS), (0.18, 0.50)


def make_shield_paper(damaged=False):
    c = new_canvas(110, 130)
    pts = [(22, 20), (88, 14), (94, 112), (18, 118)] if not damaged else [(22, 24), (62, 16), (56, 48), (88, 36), (92, 112), (48, 94), (18, 114)]
    draw_poly_shaded(c, pts, (0.94, 0.90, 0.81), spec=0.12, outline=(0.30, 0.26, 0.22))
    img = to_pil(c)
    d = ImageDraw.Draw(img, "RGBA")
    d.rectangle([28, 28, 80, 40], fill=(42, 38, 34, 220))
    for y in range(48, 102, 10):
        d.line([(28, y), (52, y)], fill=(86, 80, 72, 180), width=3)
        d.line([(58, y), (82, y)], fill=(86, 80, 72, 180), width=3)
    return img.resize((55, 65), Image.Resampling.LANCZOS), (0.65, 0.52)


def make_shield_umbrella(damaged=False):
    c = new_canvas(130, 190)
    draw_capsule(c, 58, 95, 116, 95, 5.5, 5.5, BRASS, spec=0.68, metallic=0.85)
    draw_capsule(c, 18, 95, 52, 95, 4.5, 6.0, (0.78, 0.82, 0.86), spec=0.72, metallic=0.90)
    pts = [(68, 18), (40, 38), (24, 95), (40, 152), (68, 172), (56, 134), (50, 95), (56, 56)]
    if damaged:
        pts = [(68, 24), (42, 46), (26, 95), (44, 146), (66, 166), (58, 126), (48, 95), (56, 60)]
    draw_poly_shaded(c, pts, (0.20, 0.34, 0.54), spec=0.46, metallic=0.25, outline=(0.10, 0.16, 0.26))
    draw_capsule(c, 26, 95, 62, 46, 3.0, 2.5, BRASS, spec=0.65, metallic=0.85)
    draw_capsule(c, 26, 95, 62, 144, 3.0, 2.5, BRASS, spec=0.65, metallic=0.85)
    img = to_pil(c)
    if damaged:
        d = ImageDraw.Draw(img, "RGBA")
        d.line([(32, 62), (60, 82)], fill=(26, 30, 38, 245), width=4)
    return img.resize((65, 95), Image.Resampling.LANCZOS), (0.72, 0.50)


def make_proj(kind="pea"):
    c = new_canvas(64, 64)
    if kind == "pea":
        draw_ellipsoid(c, 32, 32, 19, 17, JADE_MINT, spec=0.62, shininess=38, sss=0.35, outline=(0.12, 0.34, 0.16))
    elif kind == "ice":
        # 6-point crystalline snow-star projectile!
        for i in range(3):
            draw_ellipsoid(c, 32, 32, 24, 9, FROST_PALE, rot=i * math.pi / 3.0, spec=0.78, sss=0.45, outline=(0.12, 0.34, 0.58))
        draw_ellipsoid(c, 32, 32, 10, 10, (0.90, 0.99, 1.0), spec=0.8, outline_w=0.0)
    elif kind == "mag":
        # Sleek piercing rail-bolt lance!
        draw_poly_shaded(c, [(6, 32), (24, 18), (58, 32), (24, 46)], MAG_PURPLE, spec=0.78, outline=(0.24, 0.10, 0.42))
        draw_ellipsoid(c, 36, 32, 14, 7, SPARK_CYAN, spec=0.80, outline_w=0.0)
    else:  # sun
        draw_ellipsoid(c, 32, 32, 21, 19, AMBER_GOLD, spec=0.70, shininess=36, sss=0.5, outline=(0.54, 0.30, 0.06))
    return finalize_sprite(c), (0.5, 0.5)


def make_sun_token(ice=False):
    c = new_canvas(128, 128)
    for i in range(10):
        ang = i * (math.pi * 2 / 10.0)
        col = (0.58, 0.92, 1.0) if ice else (1.0, 0.80, 0.20)
        draw_ellipsoid(c, 64 + math.cos(ang) * 38, 64 + math.sin(ang) * 38, 16, 10, col, rot=ang, spec=0.42, sss=0.4,
                       outline=(0.56, 0.34, 0.06) if not ice else (0.14, 0.42, 0.64))
    core = (0.86, 0.98, 1.0) if ice else (1.0, 0.95, 0.56)
    draw_ellipsoid(c, 64, 64, 30, 30, core, spec=0.56, sss=0.5, outline=(0.68, 0.44, 0.08) if not ice else (0.18, 0.48, 0.72))
    return finalize_sprite(c), (0.5, 0.5)


def make_mower():
    c = new_canvas(180, 140)
    draw_capsule(c, 48, 86, 18, 24, 6, 5, BRASS, spec=0.68, metallic=0.85)
    draw_capsule(c, 16, 24, 36, 18, 6.5, 6.5, (0.24, 0.18, 0.14), spec=0.25)
    draw_rbox(c, 98, 78, 48, 26, 12, (0.24, 0.54, 0.46), spec=0.56, shininess=34, outline=(0.10, 0.22, 0.18))
    draw_rbox(c, 94, 54, 24, 14, 6, BRASS, spec=0.72, metallic=0.88, outline=(0.30, 0.20, 0.08))
    draw_capsule(c, 122, 54, 144, 42, 6, 5, (0.68, 0.72, 0.76), spec=0.65, metallic=0.85)
    for wx, wy, wr in ((62, 102, 24), (132, 106, 20)):
        draw_ellipsoid(c, wx, wy, wr, wr, (0.20, 0.19, 0.18), spec=0.24)
        draw_ellipsoid(c, wx, wy, wr * 0.48, wr * 0.48, BRASS, spec=0.70, metallic=0.86)
    return finalize_sprite(c), (0.54, 0.80)


def build_emblem(jade_head, jade_mouth, lantern_pod, tesla_reed):
    """Crisp 2× supersampled emblem showcasing our original multi-theme cast with cute glossy eyes!"""
    S = 512
    im = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(im, "RGBA")
    d.ellipse([24, 24, S - 24, S - 24], fill=(32, 74, 48, 255), outline=(32, 27, 24, 255), width=16)
    d.ellipse([48, 48, S - 48, S - 48], fill=(68, 136, 66, 255), outline=(240, 198, 98, 255), width=10)
    glow = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow, "RGBA")
    for r in range(190, 20, -18):
        a = int(20 * (1.0 - r / 200.0))
        gd.ellipse([210 - r, 190 - r, 210 + r, 190 + r], fill=(255, 242, 168, a))
    im.alpha_composite(glow)
    lp = lantern_pod.resize((168, 204), Image.Resampling.LANCZOS)
    tr = tesla_reed.resize((180, 216), Image.Resampling.LANCZOS)
    ph = jade_head.resize((226, 204), Image.Resampling.LANCZOS)
    pm = jade_mouth.resize((92, 92), Image.Resampling.LANCZOS)
    im.alpha_composite(tr, (238, 76))
    im.alpha_composite(lp, (72, 82))
    im.alpha_composite(ph, (132, 208))
    im.alpha_composite(pm, (254, 268))
    # Glossy PvZ-style pure onyx eyes with dual bright highlights!
    ed = ImageDraw.Draw(im, "RGBA")
    def glossy_eye(cx, cy, rx, ry):
        ed.ellipse([cx - rx, cy - ry, cx + rx, cy + ry], fill=(22, 20, 18, 255))
        ed.ellipse([cx - rx * 0.52, cy - ry * 0.56, cx + rx * 0.16, cy - ry * 0.04], fill=(255, 255, 255, 250))
        ed.ellipse([cx + rx * 0.14, cy + ry * 0.18, cx + rx * 0.44, cy + ry * 0.44], fill=(255, 255, 255, 190))
    glossy_eye(136, 174, 10, 13)
    glossy_eye(174, 174, 10, 13)
    ed.arc([142, 188, 170, 204], start=12, end=168, fill=(56, 28, 12, 255), width=5)
    glossy_eye(262, 288, 14, 18)
    im = im.resize((256, 256), Image.Resampling.LANCZOS)
    im.save(EMBLEM_PATH, optimize=True)


def pack_atlas(sprites):
    items = sorted(sprites.items(), key=lambda kv: kv[1][0].height, reverse=True)
    atlas_w = 1024
    x, y, row_h = 4, 4, 0
    placements = {}
    for name, (im, pivot) in items:
        w, h = im.size
        if x + w + 4 > atlas_w:
            x = 4
            y += row_h + 4
            row_h = 0
        placements[name] = (x, y, w, h, pivot)
        x += w + 4
        row_h = max(row_h, h)
    atlas_h = ((y + row_h + 19) // 16) * 16
    atlas = Image.new("RGBA", (atlas_w, atlas_h), (0, 0, 0, 0))
    manifest = {"atlas": "garden_atlas.png", "width": atlas_w, "height": atlas_h, "frames": {}}
    for name, (im, pivot) in sprites.items():
        px, py, w, h, pv = placements[name]
        atlas.paste(im, (px, py))
        manifest["frames"][name] = {"x": px, "y": py, "w": w, "h": h, "px": pv[0], "py": pv[1]}
    atlas.save(os.path.join(OUT_DIR, "garden_atlas.png"), optimize=True)
    with open(os.path.join(OUT_DIR, "garden_atlas.json"), "w", encoding="utf-8") as f:
        json.dump(manifest, f, ensure_ascii=False, indent=2)
    return atlas


def build_contact_sheet(sprites):
    cols = 6
    cell_w, cell_h = 156, 146
    names = list(sprites.keys())
    rows = (len(names) + cols - 1) // cols
    sheet = Image.new("RGBA", (cols * cell_w, rows * cell_h), (242, 236, 224, 255))
    d = ImageDraw.Draw(sheet)
    for idx, name in enumerate(names):
        im, _ = sprites[name]
        r, c = idx // cols, idx % cols
        x0, y0 = c * cell_w, r * cell_h
        d.rectangle([x0 + 3, y0 + 3, x0 + cell_w - 4, y0 + cell_h - 4],
                    fill=(232, 224, 206, 255), outline=(170, 158, 138, 255), width=1)
        ox = x0 + (cell_w - im.width) // 2
        oy = y0 + (cell_h - 24 - im.height) // 2 + 4
        sheet.alpha_composite(im, (ox, oy))
        d.text((x0 + 8, y0 + cell_h - 20), name, fill=(40, 32, 24, 255))
    sheet.save(SHEET_PATH)


def main():
    print("Generating v3.0 Multi-Style Garden Defense PBR sprites...")
    sprites = {}

    # Bases & stems
    sprites["p_base_green"] = make_leaf_base(JADE_LEAF, JADE_DARK)
    sprites["p_base_gold"] = make_leaf_base((0.76, 0.78, 0.24), JADE_LEAF)
    sprites["p_base_mag"] = make_leaf_base((0.46, 0.30, 0.70), (0.26, 0.16, 0.44))
    sprites["p_stem_green"] = make_plant_stem(JADE_LEAF, JADE_MINT)

    # 1) 古风·司晨灯笼莲 & 月华甘露莲
    sprites["p_lantern_branch"] = make_lantern_branch(False)
    sprites["p_lantern_pod"] = make_lantern_pod(False, False)
    sprites["p_lantern_pod_glow"] = make_lantern_pod(False, True)
    sprites["p_icelot_branch"] = make_lantern_branch(True)
    sprites["p_icelot_pod"] = make_lantern_pod(True, False)
    sprites["p_icelot_pod_glow"] = make_lantern_pod(True, True)

    # 2) 自然·翡翠弹丸芽 & 曜阳浮灯炮
    sprites["p_head_jade"] = make_jade_head(False)
    sprites["p_mouth_jade"] = make_short_mouth(JADE_MINT, (0.12, 0.32, 0.16), (0.06, 0.20, 0.10))
    sprites["p_head_sunpea"] = make_jade_head(True)
    sprites["p_mouth_sunpea"] = make_short_mouth(AMBER_GOLD, (0.36, 0.24, 0.08), (0.28, 0.14, 0.04))

    # 3) 魔法·霜铃水母兰（倒垂风铃！）
    sprites["p_frostbell_stem"] = make_frost_bell_stem()
    sprites["p_frostbell_crown"] = make_frost_bell_crown()

    # 4) 科技·青铜电弧苇 & 极光雷霜塔 & 星轨电磁弩
    sprites["p_tesla_reed"] = make_tesla_reed(False)
    sprites["p_aurora_spire"] = make_tesla_reed(True)
    sprites["p_railgun_head"] = make_railgun_head()

    # 5) 护盾与龙息：青苔镇岳石 / 赤炎龙首壁 / 重甲棘刺堡
    for st in (0, 1, 2):
        sprites[f"p_moss_{st}"] = make_shield_spirit(st, "moss")
        sprites[f"p_dragon_{st}"] = make_shield_spirit(st, "dragon")
        sprites[f"p_thorn_{st}"] = make_shield_spirit(st, "thorn")

    # 6) 古风·星爆红莲炮
    sprites["p_lotus_bomb"] = make_lotus_bomb()

    # Zombies (bent drooping-wrist arms + hunched torso!)
    sprites["z_head_normal"] = make_z_head("normal")
    sprites["z_head_paper"] = make_z_head("paper")
    sprites["z_head_angry"] = make_z_head("angry")
    sprites["z_head_clockwork"] = make_z_head("clockwork")
    sprites["z_jaw"] = make_z_jaw()
    sprites["z_torso_suit"] = make_z_torso("suit")
    sprites["z_torso_paper"] = make_z_torso("paper")
    sprites["z_torso_clockwork"] = make_z_torso("clockwork")

    for var in ("suit", "clockwork"):
        for part in ("arm_front", "arm_back", "thigh_front", "thigh_back", "shin_front", "shin_back"):
            sprites[f"z_{part}_{var}"] = make_z_limb(part, var)

    sprites["z_hat_gardener"] = make_gardener_hat()
    sprites["z_pot_0"] = make_armor_pot(False)
    sprites["z_pot_1"] = make_armor_pot(True)
    sprites["z_kettle_0"] = make_armor_kettle(False)
    sprites["z_kettle_1"] = make_armor_kettle(True)
    sprites["z_helm_0"] = make_armor_clockwork_helm(False)
    sprites["z_helm_1"] = make_armor_clockwork_helm(True)
    sprites["z_clock_key"] = make_clockwork_key()
    sprites["z_paper_0"] = make_shield_paper(False)
    sprites["z_paper_1"] = make_shield_paper(True)
    sprites["z_umbrella_0"] = make_shield_umbrella(False)
    sprites["z_umbrella_1"] = make_shield_umbrella(True)

    for pk in ("pea", "ice", "mag", "sun"):
        sprites[f"proj_{pk}"] = make_proj(pk)
    sprites["sun_token"] = make_sun_token(False)
    sprites["sun_ice"] = make_sun_token(True)
    sprites["mower"] = make_mower()

    atlas = pack_atlas(sprites)
    build_contact_sheet(sprites)
    build_emblem(sprites["p_head_jade"][0], sprites["p_mouth_jade"][0],
                 sprites["p_lantern_pod"][0], sprites["p_tesla_reed"][0])
    print(f"Done! Packed {len(sprites)} v3.0 distinct-silhouette sprites into {atlas.size[0]}x{atlas.size[1]} atlas.")


if __name__ == "__main__":
    main()
