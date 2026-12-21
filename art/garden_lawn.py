#!/usr/bin/env python3
"""
《植灵庭院 · 奇植合演》半像素手绘粗粝草地场景生成器 (640x360 -> 1280x720)
核心美学：
- "带了一点像素，但是又没那么像素"：以 640x360 Hi-Bit 复古手绘位图密度绘制，
  融入方向性粗笔触、微颗粒 Bayer 抖动色阶凝练与锐利 2x 像素感放大，
  彻底告别扁平矢量光面，呈现近似 PvZ 1 时期粗粝、温暖、别具一格的手作前院风味。
- 精确对齐 1280x720 世界坐标：
  5x9 草坪格 (x0=218, y0=150, cellW=100, cellH=106 -> 640x360 下 x0=109, y0=75, cw=50, ch=53)
  左门廊与割草机石板坪 (mowerX=168 / 84)，右路牙人行道与柏油路边 (spawnX=1236 / 618)。
"""

import math
import os
import shutil
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
WEB_OUT = os.path.join(ROOT, "web", "assets", "garden", "garden_lawn.png")
AND_OUT = os.path.join(ROOT, "android", "app", "src", "main", "assets", "garden", "garden_lawn.png")
PREVIEW_OUT = os.path.join(ROOT, "art", "garden_lawn_preview.png")

# Base semi-pixel canvas (exact 1/2 of 1280x720 -> crisp 2x2 painterly texels)
W, H = 640, 360
X0, Y0 = 109, 75
CW, CH = 50, 53
ROWS, COLS = 5, 9
LAWN_X1 = X0 + COLS * CW  # 559
LAWN_Y1 = Y0 + ROWS * CH  # 340


# =============================================================================
# 1. Fast Deterministic Multi-Octave Value Noise & Domain-Warped Brush Fields
# =============================================================================

def _hash2(ix, iy, seed):
    n = (ix * 374761393 + iy * 668265263 + seed * 1442695041) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0


def value_noise(w, h, scale_x, scale_y=None, seed=1):
    if scale_y is None:
        scale_y = scale_x
    xs = np.arange(w, dtype=np.float32) / float(scale_x)
    ys = np.arange(h, dtype=np.float32) / float(scale_y)
    xx, yy = np.meshgrid(xs, ys)
    ix = np.floor(xx).astype(np.int64)
    iy = np.floor(yy).astype(np.int64)
    fx = xx - ix
    fy = yy - iy
    # Smoothstep
    ux = fx * fx * (3.0 - 2.0 * fx)
    uy = fy * fy * (3.0 - 2.0 * fy)

    v00 = _hash2(ix, iy, seed)
    v10 = _hash2(ix + 1, iy, seed)
    v01 = _hash2(ix, iy + 1, seed)
    v11 = _hash2(ix + 1, iy + 1, seed)
    vx0 = v00 * (1.0 - ux) + v10 * ux
    vx1 = v01 * (1.0 - ux) + v11 * ux
    return (vx0 * (1.0 - uy) + vx1 * uy).astype(np.float32)


def fbm(w, h, scales, weights, seed=1):
    out = np.zeros((h, w), dtype=np.float32)
    tw = 0.0
    for idx, (sc, wt) in enumerate(zip(scales, weights)):
        sx, sy = sc if isinstance(sc, tuple) else (sc, sc)
        out += value_noise(w, h, sx, sy, seed + idx * 97) * wt
        tw += wt
    return out / max(tw, 1e-6)


def mix_rgb(a, b, t):
    t = np.clip(t, 0.0, 1.0)[..., None]
    return a * (1.0 - t) + b * t


def put_px(buf, x, y, col, alpha=1.0):
    if 0 <= x < W and 0 <= y < H:
        if alpha >= 0.999:
            buf[y, x] = col
        else:
            buf[y, x] = buf[y, x] * (1.0 - alpha) + col * alpha


def draw_blade(buf, x, y, dx, dy, base_col, tip_col, alpha=0.92):
    """Draw a tiny crisp 1-texel jagged grass blade from (x, y) toward (x+dx, y+dy)."""
    steps = max(abs(dx), abs(dy), 1)
    for s in range(steps + 1):
        t = s / float(steps)
        px = int(round(x + dx * t))
        py = int(round(y + dy * t))
        col = base_col * (1.0 - t) + tip_col * t
        put_px(buf, px, py, col, alpha)


def draw_rough_tuft(buf, cx, cy, rng, dark_c, mid_c, hi_c, scale=1.0, shadow=True):
    """Stamp an organic multi-blade coarse grass tuft with root shadow."""
    if shadow:
        for sx in range(-2, 3):
            a = 0.32 if abs(sx) <= 1 else 0.16
            put_px(buf, cx + sx, cy + 1, np.array([26, 38, 14], dtype=np.float32), a)
    n_blades = rng.integers(3, 6)
    for i in range(n_blades):
        bx = cx + int(rng.integers(-2, 3))
        by = cy + int(rng.integers(-1, 1))
        h = int(round(rng.integers(3, 7) * scale))
        lean = int(round(rng.choice([-2, -1, -1, 0, 1, 1, 2]) * max(0.8, scale)))
        bcol = dark_c if i == 0 else mid_c
        tcol = hi_c if (i % 2 == 1) else mid_c * 1.12
        draw_blade(buf, bx, by, lean, -h, bcol, np.clip(tcol, 0, 255), alpha=0.92)


def draw_tiny_flower(buf, cx, cy, petal_c, center_c, leaf_c):
    """Tiny imperfect 3x3 painterly wildflower (never sterile circle)."""
    put_px(buf, cx, cy + 2, leaf_c, 0.9)
    put_px(buf, cx - 1, cy + 2, leaf_c * 0.8, 0.85)
    put_px(buf, cx + 1, cy + 1, leaf_c * 0.85, 0.85)
    for ox, oy in ((-1, 0), (1, 0), (0, -1), (0, 1)):
        put_px(buf, cx + ox, cy + oy, petal_c, 0.95)
    put_px(buf, cx, cy, center_c, 1.0)


# =============================================================================
# 2. Layer Builders
# =============================================================================

def paint_sky_and_distant_yard(buf):
    """y = 0..44: Warm sunlit vintage neighborhood treetops & sky backdrop."""
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    sky_t = np.clip(yy / 42.0, 0.0, 1.0)
    sky_top = np.array([154, 186, 152], dtype=np.float32)
    sky_bot = np.array([204, 214, 168], dtype=np.float32)
    sky = sky_top[None, None, :] * (1.0 - sky_t[..., None]) + sky_bot[None, None, :] * sky_t[..., None]

    # Soft painterly warm clouds / morning sky variation
    haze = fbm(W, H, [(52, 22), (20, 11), (8, 6)], [0.55, 0.30, 0.15], seed=11)
    sky += (haze[..., None] - 0.5) * np.array([22, 18, 12], dtype=np.float32)
    buf[:48, :, :] = np.clip(sky[:48, :, :], 0, 255)

    # Distant pale misty treeline behind main canopy (depth layer 1)
    far_line = 16.0 + np.sin(np.arange(W) * 0.024 + 0.7) * 4.0 + np.sin(np.arange(W) * 0.061) * 2.5
    far_n = fbm(W, 48, [(18, 14), (7, 7)], [0.65, 0.35], seed=19)
    for y in range(44):
        for x in range(W):
            edge = far_line[x] - (far_n[y, x] - 0.5) * 10.0
            if y > edge:
                t = far_n[y, x]
                c = np.array([124, 152, 102] if t > 0.52 else [104, 134, 88], dtype=np.float32)
                buf[y, x] = c

    # Distant neighbor wooden gable roof & chimney peeking behind fence on right-back
    roof_pts = [(486, 24), (534, 6), (584, 24), (584, 36), (486, 36)]
    mask_im = Image.new("L", (W, 46), 0)
    ImageDraw.Draw(mask_im).polygon(roof_pts, fill=255)
    # Little brick chimney
    ImageDraw.Draw(mask_im).rectangle([552, 6, 562, 20], fill=200)
    rm = np.asarray(mask_im)
    for y in range(44):
        for x in range(484, 586):
            if rm[y, x] == 200:
                buf[y, x] = np.array([126, 86, 68] if (y % 3 != 0) else [92, 62, 50], dtype=np.float32)
            elif rm[y, x] == 255:
                stripe = ((y + (x // 5)) % 3 == 0)
                buf[y, x] = np.array([118, 86, 64] if stripe else [98, 70, 52], dtype=np.float32)

    # Mid-distant orchard canopy silhouette & dappled leaves (depth layer 2)
    tree_line = 25.0 + np.sin(np.arange(W) * 0.036) * 5.0 + np.sin(np.arange(W) * 0.092 + 1.4) * 3.5
    tree_n = fbm(W, 50, [(12, 12), (5, 5), (2.5, 2.5)], [0.48, 0.34, 0.18], seed=23)
    for y in range(46):
        for x in range(W):
            edge = tree_line[x] - (tree_n[y, x] - 0.5) * 14.0
            if y > edge:
                depth = np.clip((y - edge) / 18.0, 0.0, 1.0)
                t = tree_n[y, x]
                if t > 0.62:
                    c = np.array([104, 136, 68], dtype=np.float32)
                elif t > 0.42:
                    c = np.array([76, 108, 52], dtype=np.float32)
                else:
                    c = np.array([48, 74, 38], dtype=np.float32)
                c = c * (1.0 - depth * 0.24)
                buf[y, x] = c


def paint_crooked_fence(buf):
    """y = 14..58: Weathered hand-sawn rustic timber fence with crooked planks & wood grain."""
    rng = np.random.default_rng(202)
    grain = fbm(W, 64, [(3, 22), (2, 8)], [0.65, 0.35], seed=41)
    weather = fbm(W, 64, [(18, 12), (7, 7)], [0.6, 0.4], seed=47)

    # Back horizontal rails (dark recessed timber behind pickets)
    for ry0, ry1 in ((28, 34), (47, 53)):
        for y in range(ry0, ry1):
            for x in range(52, W):
                shade = 1.08 if y == ry0 else (0.72 if y == ry1 - 1 else 0.92)
                c = np.array([104, 72, 46], dtype=np.float32) * shade * (0.88 + 0.24 * grain[y, x])
                buf[y, x] = np.clip(c, 0, 255)

    # Individual uneven wooden pickets from x = 54 to W
    x = 54
    picket_idx = 0
    while x < W:
        pw = int(rng.integers(9, 13))
        gap = int(rng.integers(1, 3))
        top_y = int(16 + rng.integers(-2, 4))
        tilt = float(rng.uniform(-0.045, 0.045))
        tone = float(rng.uniform(0.86, 1.13))
        is_post = (picket_idx % 9 == 0)
        if is_post:
            pw = 13
            top_y = 13

        base_wood = np.array([144, 100, 62], dtype=np.float32) * tone
        if is_post:
            base_wood = np.array([124, 84, 52], dtype=np.float32) * tone

        for y in range(top_y, 60):
            shift = int(round((y - top_y) * tilt))
            x_start = x + shift
            # Pointed / notched picket top
            inset = 0
            if not is_post and y < top_y + 3:
                inset = (top_y + 3 - y)
            for px in range(x_start + inset, min(W, x_start + pw - inset)):
                if px < 52:
                    continue
                rel = (px - x_start) / float(max(pw - 1, 1))
                g = grain[y, px]
                wval = weather[y, px]
                col = base_wood * (0.82 + 0.34 * g)
                # Weathering moss/age near bottom & sun bleaching near top
                if y < top_y + 4:
                    col = col * 1.15 + np.array([14, 10, 4], dtype=np.float32)
                if y > 46:
                    col = col * 0.78 + np.array([-4, 6, -4], dtype=np.float32) * wval
                # Left sunlit bevel, right dark ink seam
                if px == x_start + inset:
                    col = col * 1.14
                elif px == x_start + pw - inset - 1:
                    col = np.array([46, 30, 18], dtype=np.float32)
                if y == top_y:
                    col = np.array([58, 38, 22], dtype=np.float32)
                # Knot hole occasionally
                if (not is_post) and (picket_idx % 5 == 2) and abs(px - (x_start + pw // 2)) <= 1 and abs(y - 38) <= 2:
                    col *= 0.52
                buf[y, px] = np.clip(col, 0, 255)

        # Rusty nails along rails
        for ny in (31, 50):
            nx = min(W - 2, x + pw // 2)
            put_px(buf, nx, ny, np.array([44, 30, 24], dtype=np.float32), 0.95)
            put_px(buf, nx, ny - 1, np.array([168, 128, 86], dtype=np.float32), 0.55)

        x += pw + gap
        picket_idx += 1

    # Front rail shadow + creeping ivy vines draped casually over random fence pickets
    for ry in (30, 49):
        for x in range(54, W):
            put_px(buf, x, ry + 2, np.array([38, 24, 14], dtype=np.float32), 0.28)
    for vx0 in (118, 232, 368, 498):
        vx, vy = vx0, 44
        for step in range(26):
            vy -= 1 if step % 2 == 0 else 0
            vx += int(rng.choice([-1, 0, 1, 1]))
            put_px(buf, vx, vy, np.array([46, 84, 30], dtype=np.float32), 0.92)
            put_px(buf, vx + 1, vy, np.array([86, 128, 44], dtype=np.float32), 0.85)
            if step % 3 == 0:
                put_px(buf, vx - 1, vy + 1, np.array([62, 102, 36], dtype=np.float32), 0.88)
                put_px(buf, vx + 1, vy - 1, np.array([116, 152, 54], dtype=np.float32), 0.80)


def paint_gnarled_hedge_and_mulch(buf):
    """y = 38..80: Shaggy, multi-layered hand-painted hedge + dark garden soil mulch border."""
    rng = np.random.default_rng(303)
    # Irregular mulch & soil pockets peeking under hedge (NO rigid straight brown bar!)
    soil_n = fbm(W, H, [(10, 8), (4, 4), (2, 2)], [0.45, 0.35, 0.20], seed=55)
    for x in range(106, 563):
        # Wavy, organic edge where mulch transitions into rough lawn around y = 71..77
        mulch_bot = 73.0 + math.sin(x * 0.045) * 2.2 + (soil_n[73, x] - 0.5) * 6.0
        for y in range(62, int(mulch_bot) + 3):
            s = soil_n[y, x]
            col = np.array([72, 50, 32], dtype=np.float32) * (0.70 + 0.55 * s)
            if y > mulch_bot - 1.5:
                a = max(0.0, 1.0 - (y - (mulch_bot - 1.5)) / 3.5)
                put_px(buf, x, y, col, a)
            else:
                buf[y, x] = np.clip(col, 0, 255)
            if s > 0.78 and rng.random() < 0.08:
                put_px(buf, x, y, np.array([124, 106, 82], dtype=np.float32), 0.78)

    # Half-buried mossy border stones & shaggy grass tufts breaking up the top lawn rim
    for stx in (148, 224, 316, 404, 488, 542):
        sy = int(73 + rng.integers(-1, 3))
        srx, sry = int(rng.integers(5, 8)), int(rng.integers(3, 5))
        for dy in range(-sry, sry + 1):
            for dx in range(-srx, srx + 1):
                d = (dx / float(srx)) ** 2 + (dy / float(sry)) ** 2
                if d <= 1.0:
                    scol = np.array([128, 124, 110], dtype=np.float32)
                    if dy < 0:
                        scol *= 1.12
                    elif dy > 0:
                        scol *= 0.74
                    if d > 0.72:
                        scol = np.array([50, 44, 36], dtype=np.float32)
                    put_px(buf, stx + dx, sy + dy, np.clip(scol, 0, 255), 0.94)
        # Moss dab on top of stone
        put_px(buf, stx - 1, sy - 1, np.array([74, 114, 38], dtype=np.float32), 0.85)
        put_px(buf, stx, sy - 2, np.array([106, 144, 48], dtype=np.float32), 0.82)

    for tx in range(114, 556, 9):
        if rng.random() < 0.72:
            draw_rough_tuft(buf, tx + int(rng.integers(-2, 3)), int(76 + rng.integers(-1, 3)), rng,
                            np.array([38, 60, 20], dtype=np.float32),
                            np.array([72, 108, 34], dtype=np.float32),
                            np.array([126, 158, 50], dtype=np.float32),
                            scale=float(rng.uniform(0.75, 1.15)), shadow=False)

    # Shaggy gnarled hedge bushes (irregular clumpy foliage blobs, NOT identical ovals!)
    # Palette from deep shadowed pine to warm sunlit chartreuse tips
    c_deep = np.array([26, 48, 22], dtype=np.float32)
    c_shad = np.array([42, 74, 30], dtype=np.float32)
    c_mid  = np.array([66, 106, 38], dtype=np.float32)
    c_lit  = np.array([106, 144, 50], dtype=np.float32)
    c_hi   = np.array([144, 174, 68], dtype=np.float32)
    c_ink  = np.array([30, 44, 22], dtype=np.float32)

    # Build a bumpy silhouette mask & depth-layered leaf dab map
    centers = []
    cx = 46
    while cx < W + 12:
        rx = int(rng.integers(18, 29))
        ry = int(rng.integers(14, 21))
        cy = int(53 + rng.integers(-5, 5))
        centers.append((cx, cy, rx, ry))
        cx += int(rng.integers(24, 34))

    leaf_n = fbm(W, 92, [(8, 8), (3.5, 3.5), (1.8, 1.8)], [0.45, 0.35, 0.20], seed=61)

    # First pass: dark shadowed under-hedge & cast shadow onto lawn/stone
    for (cx, cy, rx, ry) in centers:
        for y in range(max(0, cy - ry - 4), min(88, cy + ry + 10)):
            for x in range(max(0, cx - rx - 4), min(W, cx + rx + 4)):
                dx = (x - cx) / float(rx)
                dy = (y - (cy + 5)) / float(ry * 0.92)
                d = math.sqrt(dx * dx + dy * dy) + (leaf_n[y, x] - 0.5) * 0.35
                if d < 1.06:
                    put_px(buf, x, y, np.array([22, 32, 16], dtype=np.float32), 0.38 * (1.0 - max(0.0, d - 0.7) / 0.36))

    # Second pass: layered ragged foliage clusters (back-to-front)
    for (cx, cy, rx, ry) in centers:
        # Sub-lobes per bush so every bush has unique crooked character
        lobes = [
            (cx - rx * 0.45, cy + 3, rx * 0.65, ry * 0.72),
            (cx + rx * 0.42, cy + 2, rx * 0.68, ry * 0.74),
            (cx + rng.uniform(-4, 4), cy - 3, rx * 0.78, ry * 0.82),
        ]
        for lx, ly, lrx, lry in lobes:
            y_min, y_max = max(0, int(ly - lry - 5)), min(86, int(ly + lry + 5))
            x_min, x_max = max(0, int(lx - lrx - 5)), min(W, int(lx + lrx + 5))
            for y in range(y_min, y_max):
                for x in range(x_min, x_max):
                    dx = (x - lx) / max(lrx, 1.0)
                    dy = (y - ly) / max(lry, 1.0)
                    # Jagged leaf edge modulation
                    edge_jit = (leaf_n[y, x] - 0.5) * 0.48
                    d = math.sqrt(dx * dx + dy * dy) + edge_jit
                    if d < 1.0:
                        if d > 0.90:
                            buf[y, x] = c_ink
                        else:
                            # Directional top-left sunlit shading + clumpy leaf texture
                            lit = (-dx * 0.32 - dy * 0.62) + (leaf_n[y, x] - 0.5) * 0.85
                            if lit > 0.46:
                                col = c_hi
                            elif lit > 0.16:
                                col = c_lit
                            elif lit > -0.16:
                                col = c_mid
                            elif lit > -0.45:
                                col = c_shad
                            else:
                                col = c_deep
                            buf[y, x] = col

        # Hand-stamped shaggy leaf-tip flecks & occasional berry/flower buds
        for _ in range(28):
            ang = rng.uniform(0, math.tau)
            rad = rng.uniform(0.25, 0.92)
            fx = int(round(cx + math.cos(ang) * rx * rad))
            fy = int(round(cy + math.sin(ang) * ry * rad))
            is_top = (fy < cy - 1)
            col = c_hi if (is_top and rng.random() < 0.55) else (c_lit if is_top else c_deep)
            put_px(buf, fx, fy, col, 0.92)
            put_px(buf, fx + 1, fy, col * 0.92, 0.85)
            put_px(buf, fx, fy + 1, col * 0.82, 0.8)

        if rng.random() < 0.65:
            bx = int(cx + rng.integers(-rx // 2, rx // 2))
            by = int(cy + rng.integers(-ry // 3, ry // 2))
            petal = rng.choice([
                np.array([238, 224, 152], dtype=np.float32),
                np.array([228, 148, 126], dtype=np.float32),
                np.array([242, 238, 212], dtype=np.float32),
            ])
            draw_tiny_flower(buf, bx, by, petal, np.array([186, 118, 36], dtype=np.float32), c_shad)


def paint_rough_lawn(buf):
    """
    CORE FEATURE: x = 109..559, y = 75..340 (9x5 grid, each cell 50x53 texels).
    Rough, painterly, coarse, tactile PvZ-inspired yard turf with:
    - Warm olive-meadow vs deep mossy-emerald checkerboard
    - Horizontal coarse mower streaks + organic fBM dry/wet mottling + subtle soil peek-through
    - Frayed organic grass-blade borders between cells (not sterile straight CAD lines!)
    - Hundreds of hand-staggered spiky grass tufts, clover clumps, soil flecks & worn paths
    """
    rng = np.random.default_rng(404)

    # Multi-scale organic noise fields across full canvas
    # 1) Coarse mower drag streaks (stretched horizontally!)
    streak = fbm(W, H, [(28, 3.2), (12, 1.8)], [0.65, 0.35], seed=71)
    # 2) Broad organic yard patches (sun-dried straw vs lush damp moss)
    macro_patch = fbm(W, H, [(58, 44), (24, 20)], [0.65, 0.35], seed=79)
    # 3) Fine coarse grit / soil texture + high-frequency fibrous grass weave
    grit = fbm(W, H, [(5.0, 5.0), (2.1, 2.1)], [0.50, 0.50], seed=83)
    fiber = fbm(W, H, [(1.6, 5.2), (3.4, 1.6)], [0.58, 0.42], seed=86)
    # 4) Edge-warp field for ragged organic cell seams
    warp_x = (fbm(W, H, [(10, 6), (4, 3)], [0.6, 0.4], seed=89) - 0.5) * 4.2
    warp_y = (fbm(W, H, [(6, 10), (3, 4)], [0.6, 0.4], seed=97) - 0.5) * 4.0

    # Distinct, rich, earthy PvZ-like grass palette (NO neon plastic green!)
    # Light tile colors: sunlit olive-chartreuse -> mid meadow -> dark mossy crevice
    light_base = np.array([134, 166, 56], dtype=np.float32)
    light_dry  = np.array([154, 164, 68], dtype=np.float32)  # sun-baked warm straw-olive
    light_moss = np.array([98, 134, 42], dtype=np.float32)

    # Dark tile colors: lush deep sage-emerald -> rich forest turf -> cool damp moss
    dark_base  = np.array([98, 134, 44], dtype=np.float32)
    dark_dry   = np.array([118, 138, 52], dtype=np.float32)
    dark_moss  = np.array([68, 102, 34], dtype=np.float32)

    soil_col   = np.array([96, 70, 42], dtype=np.float32)

    # Per-cell handmade variation table (so no two tiles feel copy-pasted)
    cell_var = rng.uniform(-0.06, 0.06, size=(ROWS, COLS))
    cell_warm = rng.uniform(-0.05, 0.06, size=(ROWS, COLS))

    # Paint rough base turf with organically ragged cell edges & subtle perimeter bleed
    for y in range(Y0 - 2, LAWN_Y1 + 3):
        for x in range(X0 - 3, LAWN_X1 + 3):
            # Ragged outer boundary
            lx_eff = x + warp_x[y, x] * 0.72
            ly_eff = y + warp_y[y, x] * 0.65
            if lx_eff < X0 - 1.2 or lx_eff >= LAWN_X1 + 1.2 or ly_eff < Y0 - 1.0 or ly_eff >= LAWN_Y1 + 1.5:
                continue

            # Determine tile using gently frayed inner boundary (spiky grass interleaving)
            cx_f = (x + warp_x[y, x] * 0.55 - X0) / float(CW)
            cy_f = (y + warp_y[y, x] * 0.45 - Y0) / float(CH)
            col_i = int(np.clip(math.floor(cx_f), 0, COLS - 1))
            row_i = int(np.clip(math.floor(cy_f), 0, ROWS - 1))
            is_light = ((row_i + col_i) % 2 == 0)

            mp = macro_patch[y, x]
            st = streak[y, x]
            gr = grit[y, x]

            if is_light:
                c = light_base.copy()
                if mp > 0.55:
                    c = c * (1.0 - (mp - 0.55) * 1.4) + light_dry * ((mp - 0.55) * 1.4)
                elif mp < 0.44:
                    c = c * (1.0 - (0.44 - mp) * 1.5) + light_moss * ((0.44 - mp) * 1.5)
            else:
                c = dark_base.copy()
                if mp > 0.56:
                    c = c * (1.0 - (mp - 0.56) * 1.3) + dark_dry * ((mp - 0.56) * 1.3)
                elif mp < 0.45:
                    c = c * (1.0 - (0.45 - mp) * 1.5) + dark_moss * ((0.45 - mp) * 1.5)

            # Coarse mower streaks, fibrous grass weave & gritty tactile surface breakup
            fb = fiber[y, x]
            c *= (0.86 + 0.27 * st)
            c *= (0.87 + 0.26 * gr)
            c *= (0.88 + 0.24 * fb)
            # Subtle depth gradient: top rows sunlit-warm, bottom rows richer & slightly deeper
            row_depth = (y - Y0) / float(max(LAWN_Y1 - Y0, 1))
            c *= (1.03 - row_depth * 0.07)

            # Subtle per-tile handmade tonal shift
            c *= (1.0 + cell_var[row_i, col_i])
            c[0] += cell_warm[row_i, col_i] * 38.0
            c[1] += cell_warm[row_i, col_i] * 14.0

            # Subtle worn dirt peek-through in patchy low spots & along row-2 porch foot-trail
            worn_trail = 0.0
            if row_i == 2 and x < X0 + 95:
                dist_mid = abs(y - (Y0 + 2 * CH + CH * 0.55)) / 24.0
                if dist_mid < 1.0:
                    worn_trail = (1.0 - dist_mid) * (1.0 - (x - X0) / 95.0) * 0.36
            soil_peek = max(0.0, (0.29 - gr) * 2.1) * (0.45 + 0.55 * (1.0 - mp)) + worn_trail
            if soil_peek > 0.04:
                t_soil = min(0.58, soil_peek)
                c = c * (1.0 - t_soil) + soil_col * t_soil

            # Subtle organic dark shadow near top hedge & soft depth gradient toward bottom
            if y < Y0 + 14:
                top_ao = (1.0 - (y - Y0) / 14.0) * 0.28
                c *= (1.0 - max(0.0, top_ao))
            if y > LAWN_Y1 - 9:
                bot_ao = (y - (LAWN_Y1 - 9)) / 10.0 * 0.22
                c *= (1.0 - max(0.0, bot_ao))

            # Slight warm sunlit dappled canopy glow across the center-left yard
            dapple = math.sin(x * 0.022 + y * 0.015) * math.cos(x * 0.014 - y * 0.026)
            if dapple > 0.25:
                c += np.array([10, 9, 2], dtype=np.float32) * (dapple - 0.25)

            buf[y, x] = np.clip(c, 0, 255)

    # Second pass: coarse tactile grass-blade stipple & mini-tufts inside every tile!
    for r in range(ROWS):
        for c_idx in range(COLS):
            tx0 = X0 + c_idx * CW
            ty0 = Y0 + r * CH
            is_light = ((r + c_idx) % 2 == 0)

            if is_light:
                dk = np.array([62, 88, 26], dtype=np.float32)
                md = np.array([108, 142, 44], dtype=np.float32)
                hi = np.array([172, 198, 78], dtype=np.float32)
            else:
                dk = np.array([44, 68, 20], dtype=np.float32)
                md = np.array([80, 114, 34], dtype=np.float32)
                hi = np.array([138, 168, 60], dtype=np.float32)

            # 1) Dense coarse dry-brush grass fiber strokes across the whole tile!
            # Gives unmistakable rough, tactile hand-painted turf texture (never smooth!)
            for _ in range(115):
                px = int(rng.integers(tx0 + 1, tx0 + CW - 1))
                py = int(rng.integers(ty0 + 2, ty0 + CH - 1))
                r_pick = rng.random()
                if r_pick < 0.36:
                    scol = hi
                    al = 0.50
                elif r_pick < 0.72:
                    scol = dk
                    al = 0.54
                else:
                    scol = md * 0.90
                    al = 0.48
                # Short choppy 2-3px angled grass-fiber dab
                lean = int(rng.choice([-1, 0, 1]))
                put_px(buf, px, py, scol, al)
                put_px(buf, px + lean, py - 1, scol * 1.07, al * 0.85)
                if r_pick < 0.22:
                    put_px(buf, px + lean, py - 2, hi, al * 0.65)

            # 2) 10 to 15 rugged multi-blade grass tufts per tile (varied sizes & clusters!)
            n_tufts = int(rng.integers(10, 16))
            for _ in range(n_tufts):
                px = int(rng.integers(tx0 + 3, tx0 + CW - 3))
                py = int(rng.integers(ty0 + 5, ty0 + CH - 3))
                sc = float(rng.uniform(0.68, 1.24))
                draw_rough_tuft(buf, px, py, rng, dk, md, hi, scale=sc, shadow=(sc > 0.88))

            # 3) Occasional tiny worn soil patches, pebbles, dry straw & clover clusters
            for _ in range(int(rng.integers(3, 7))):
                px = int(rng.integers(tx0 + 4, tx0 + CW - 4))
                py = int(rng.integers(ty0 + 4, ty0 + CH - 4))
                kind = rng.random()
                if kind < 0.38:
                    # Tiny soil fleck / pebble cluster
                    put_px(buf, px, py, np.array([76, 54, 32], dtype=np.float32), 0.78)
                    put_px(buf, px + 1, py, np.array([124, 98, 66], dtype=np.float32), 0.58)
                    put_px(buf, px, py + 1, np.array([62, 44, 26], dtype=np.float32), 0.55)
                elif kind < 0.74:
                    # Tiny dark clover cluster
                    cc = np.array([50, 88, 28], dtype=np.float32)
                    put_px(buf, px, py, cc, 0.85)
                    put_px(buf, px + 1, py + 1, cc * 1.18, 0.78)
                    put_px(buf, px - 1, py + 1, cc * 0.90, 0.78)
                else:
                    # Dry yellowish grass stalk
                    draw_blade(buf, px, py, int(rng.choice([-2, 2])), -int(rng.integers(3, 5)),
                               np.array([126, 108, 48], dtype=np.float32),
                               np.array([190, 172, 86], dtype=np.float32), alpha=0.84)

            # 4) Very sparse tiny wildflowers (keeps playfield clean & charming)
            if rng.random() < 0.24:
                fx = int(rng.integers(tx0 + 6, tx0 + CW - 6))
                fy = int(rng.integers(ty0 + 8, ty0 + CH - 8))
                petal = np.array([246, 240, 210], dtype=np.float32) if rng.random() < 0.65 else np.array([246, 208, 76], dtype=np.float32)
                draw_tiny_flower(buf, fx, fy, petal, np.array([196, 134, 34], dtype=np.float32), dk)

    # Third pass: subtle frayed horizontal & vertical blade stitching along tile boundaries
    for r in range(1, ROWS):
        by = Y0 + r * CH
        for x in range(X0 + 2, LAWN_X1 - 2, 4):
            if rng.random() < 0.62:
                col_i = (x - X0) // CW
                is_light = ((r + col_i) % 2 == 0)
                c_tip = np.array([148, 178, 66] if is_light else [110, 142, 46], dtype=np.float32)
                c_base = np.array([62, 88, 28], dtype=np.float32)
                draw_blade(buf, x + int(rng.integers(-1, 2)), by + 1, int(rng.choice([-1, 0, 1])), -int(rng.integers(2, 5)), c_base, c_tip, 0.75)

    for c_idx in range(1, COLS):
        bx = X0 + c_idx * CW
        for y in range(Y0 + 3, LAWN_Y1 - 2, 5):
            if rng.random() < 0.55:
                row_i = (y - Y0) // CH
                is_light = ((row_i + c_idx) % 2 == 0)
                c_tip = np.array([144, 174, 62] if is_light else [104, 136, 44], dtype=np.float32)
                put_px(buf, bx - 1, y, c_tip, 0.68)
                put_px(buf, bx, y - 1, c_tip * 0.88, 0.62)


def paint_flagstone_apron(buf):
    """
    x = 58..110, y = 72..344: Hand-chiseled irregular weathered flagstones & cobblestone apron
    (where lawnmowers rest at x = 84) with dark earthy crevices & creeping moss!
    """
    rng = np.random.default_rng(505)
    stone_n = fbm(W, H, [(12, 12), (4.5, 4.5), (2, 2)], [0.45, 0.35, 0.20], seed=121)
    moss_n = fbm(W, H, [(14, 14), (5, 5)], [0.6, 0.4], seed=131)

    # Dark earthy mortar bed underneath
    for y in range(72, 346):
        for x in range(56, 111):
            m = moss_n[y, x]
            bed = np.array([58, 46, 36], dtype=np.float32) * (0.78 + 0.42 * stone_n[y, x])
            if m > 0.58:
                t = (m - 0.58) * 1.9
                bed = bed * (1.0 - min(0.75, t)) + np.array([62, 92, 36], dtype=np.float32) * min(0.75, t)
            buf[y, x] = np.clip(bed, 0, 255)

    # Build tightly interlocking irregular flagstones across x = 59..109 (real paved garden walkway!)
    y_cursor = 73
    row_k = 0
    stones = []
    while y_cursor < 342:
        sh = int(rng.integers(18, 25))
        if y_cursor + sh > 343:
            sh = 343 - y_cursor
        if row_k % 3 == 0:
            # Wide + narrow interlocking pair
            split = int(89 + rng.integers(-4, 5))
            stones.append((60, y_cursor, split - 1, y_cursor + sh - 1))
            stones.append((split + 1, y_cursor, 108, y_cursor + sh - 1))
        elif row_k % 3 == 1:
            # Narrow + wide interlocking pair
            split = int(78 + rng.integers(-4, 5))
            stones.append((60, y_cursor, split - 1, y_cursor + sh - 1))
            stones.append((split + 1, y_cursor, 108, y_cursor + sh - 1))
        else:
            # Three smaller cobblestones row for organic handmade rhythm!
            s1 = int(76 + rng.integers(-3, 3))
            s2 = int(93 + rng.integers(-3, 3))
            stones.append((60, y_cursor, s1 - 1, y_cursor + sh - 1))
            stones.append((s1 + 1, y_cursor, s2 - 1, y_cursor + sh - 1))
            stones.append((s2 + 1, y_cursor, 108, y_cursor + sh - 1))
        y_cursor += sh + 1
        row_k += 1

    for (sx0, sy0, sx1, sy1) in stones:
        if sy1 - sy0 < 7 or sx1 - sx0 < 7:
            continue
        # Varied warm sandstone / cool slate stone tints
        tint_pick = rng.random()
        if tint_pick < 0.42:
            base = np.array([156, 150, 136], dtype=np.float32)  # warm weathered limestone
        elif tint_pick < 0.78:
            base = np.array([142, 140, 130], dtype=np.float32)  # cool slate grey
        else:
            base = np.array([164, 146, 124], dtype=np.float32)  # warm sandstone
        base *= float(rng.uniform(0.89, 1.09))

        cx = (sx0 + sx1) * 0.5
        cy = (sy0 + sy1) * 0.5
        hw = max((sx1 - sx0) * 0.5, 2.0)
        hh = max((sy1 - sy0) * 0.5, 2.0)

        for y in range(max(72, sy0), min(345, sy1 + 1)):
            for x in range(max(59, sx0), min(109, sx1 + 1)):
                nx = abs(x - cx) / hw
                ny = abs(y - cy) / hh
                # Tighter squircle so stones interlock cleanly with narrow earthy mossy seams!
                dist = (nx ** 5.0 + ny ** 5.0) ** (1.0 / 5.0) + (stone_n[y, x] - 0.5) * 0.09
                if dist > 1.02:
                    continue
                if dist > 0.91:
                    col = np.array([60, 54, 46], dtype=np.float32)
                else:
                    gr = stone_n[y, x]
                    col = base * (0.85 + 0.28 * gr)
                    if y <= sy0 + 2 or x <= sx0 + 2:
                        col = col * 1.13 + np.array([9, 8, 5], dtype=np.float32)
                    elif y >= sy1 - 2 or x >= sx1 - 2:
                        col = col * 0.80
                    if gr > 0.76:
                        col += np.array([13, 12, 10], dtype=np.float32)
                    elif gr < 0.24:
                        col -= np.array([16, 15, 13], dtype=np.float32)
                buf[y, x] = np.clip(col, 0, 255)

        # Occasional hairline crack across stone
        if rng.random() < 0.45:
            kx = int(rng.integers(sx0 + 3, max(sx0 + 4, sx1 - 3)))
            ky = int(rng.integers(sy0 + 2, max(sy0 + 3, sy1 - 2)))
            for _ in range(int(rng.integers(4, 10))):
                put_px(buf, kx, ky, np.array([56, 48, 40], dtype=np.float32), 0.78)
                kx += int(rng.choice([-1, 0, 1]))
                ky += int(rng.choice([0, 1]))

    # Subtle mower-wheel smudge paths & creeping moss tufts in cracks
    for r in range(ROWS):
        my = int(Y0 + r * CH + CH * 0.80)
        for wy in (my - 7, my + 2):
            for x in range(74, 109):
                put_px(buf, x, wy, np.array([52, 46, 36], dtype=np.float32), 0.18)

    for _ in range(28):
        mx = int(rng.integers(60, 108))
        my = int(rng.integers(76, 338))
        if moss_n[my, mx] > 0.52:
            draw_rough_tuft(buf, mx, my, rng,
                            np.array([42, 68, 22], dtype=np.float32),
                            np.array([76, 112, 34], dtype=np.float32),
                            np.array([124, 158, 52], dtype=np.float32),
                            scale=0.65, shadow=False)


def paint_house_porch(buf):
    """
    x = 0..60: Rustic weathered wooden house porch, rough plank deck, worn welcome mat,
    shingled eaves at top-left, warm glowing porch lantern, and cozy potted plant at bottom-left.
    """
    rng = np.random.default_rng(606)
    wood_n = fbm(W, H, [(24, 3.0), (9, 1.8)], [0.65, 0.35], seed=151)
    wear_n = fbm(W, H, [(18, 18), (6, 6)], [0.6, 0.4], seed=157)

    # 1) Horizontal weathered porch deck planks (x = 0..57, y = 66..356)
    y = 66
    p_idx = 0
    while y < 358:
        ph = int(rng.integers(12, 16))
        tone = float(rng.uniform(0.86, 1.12))
        base = np.array([126, 86, 54], dtype=np.float32) * tone
        for py in range(y, min(H, y + ph)):
            for x in range(0, 56):
                g = wood_n[py, x]
                wval = wear_n[py, x]
                col = base * (0.80 + 0.36 * g)
                # Darker under house eaves at far left (x = 0..16)
                if x < 18:
                    col *= (0.66 + 0.34 * (x / 18.0))
                # Worn brighter deck near doorway center
                if 165 < py < 250 and x > 18:
                    col *= (1.0 + 0.10 * wval)
                # Plank seam & sunlit top bevel
                if py == y:
                    col = np.array([46, 30, 18], dtype=np.float32)
                elif py == y + 1:
                    col = col * 1.14
                elif py == y + ph - 1:
                    col = col * 0.78
                buf[py, x] = np.clip(col, 0, 255)
        # Rusty nail pairs along deck trim
        for nx in (18, 51):
            put_px(buf, nx, y + 3, np.array([42, 28, 18], dtype=np.float32), 0.92)
            put_px(buf, nx, min(H - 1, y + ph - 3), np.array([42, 28, 18], dtype=np.float32), 0.92)
        y += ph
        p_idx += 1

    # 2) Vertical timber porch edge beam (x = 55..60, y = 64..352) + drop shadow onto flagstones
    for py in range(64, 354):
        for x in range(55, 60):
            g = wood_n[py, x]
            col = np.array([154, 112, 70], dtype=np.float32) * (0.86 + 0.26 * g)
            if x == 55:
                col = np.array([54, 36, 22], dtype=np.float32)
            elif x == 56:
                col *= 1.16
            elif x == 59:
                col = np.array([44, 28, 16], dtype=np.float32)
            buf[py, x] = np.clip(col, 0, 255)
        # Drop shadow onto flagstones
        for sx in range(60, 65):
            put_px(buf, sx, py, np.array([28, 22, 16], dtype=np.float32), 0.42 * (1.0 - (sx - 60) / 5.0))

    # 3) Woven coir welcome mat at doorway center (row 2: y = 182..238, x = 10..44) with rustic woven motif
    mx0, my0, mx1, my1 = 10, 182, 44, 238
    for py in range(my0 - 1, my1 + 3):
        for x in range(mx0 - 1, mx1 + 3):
            if x >= mx1 or py >= my1:
                put_px(buf, x, py, np.array([32, 20, 12], dtype=np.float32), 0.48)
    for py in range(my0, my1):
        for x in range(mx0, mx1):
            border = (x <= mx0 + 2 or x >= mx1 - 3 or py <= my0 + 2 or py >= my1 - 3)
            inner_frame = (x in (mx0 + 5, mx1 - 6) and my0 + 5 <= py <= my1 - 6) or (py in (my0 + 5, my1 - 6) and mx0 + 5 <= x <= mx1 - 6)
            # Small central woven botanical diamond emblem
            mdist = abs(x - 27) + abs(py - 210)
            emblem = (mdist in (7, 8)) or (mdist <= 2)
            weave = ((x + py) % 2 == 0)
            if border:
                col = np.array([96, 62, 34] if weave else [82, 52, 28], dtype=np.float32)
            elif inner_frame or emblem:
                col = np.array([112, 74, 42] if weave else [98, 64, 34], dtype=np.float32)
            else:
                col = np.array([164, 122, 72] if weave else [146, 106, 60], dtype=np.float32)
                d = math.hypot((x - 27) / 14.0, (py - 210) / 22.0)
                if d < 0.85:
                    col = col * 0.88 + np.array([10, 8, 4], dtype=np.float32)
            buf[py, x] = np.clip(col, 0, 255)

    # 4) Top-left rustic pitched shingled roof overhang & timber eave shadow (x = 0..64, y = 0..70)
    for py in range(0, 68):
        # Pitched overhang narrowing smoothly from top-left to front eave edge
        roof_right = int(64 - max(0, py - 34) * 0.24)
        for x in range(0, roof_right):
            # Angled wooden shake shingles with rich terracotta-slate warmth
            shingle_row = (py + x // 12) // 7
            shingle_col = (x + (shingle_row % 2) * 5) // 9
            rel_y = (py + x // 12) % 7
            is_vseam = ((x + (shingle_row % 2) * 5) % 9 == 0)
            sh_tone = 0.84 + 0.28 * _hash2(shingle_col, shingle_row, 777)
            # Subtle mossy weathering on a few shingles
            is_mossy = (_hash2(shingle_col, shingle_row, 811) > 0.84)
            col = np.array([112, 72, 54], dtype=np.float32) * sh_tone
            if is_mossy:
                col = col * 0.78 + np.array([56, 88, 36], dtype=np.float32) * 0.22
            if rel_y == 0:
                col *= 0.48  # deep overlapping shingle shadow
            elif rel_y == 1:
                col *= 1.16  # sunlit upper shingle bevel
            if is_vseam:
                col *= 0.68
            # Slope shading darker toward bottom eave
            col *= (1.06 - (py / 68.0) * 0.20)
            if x >= roof_right - 4:
                col = np.array([154, 112, 68], dtype=np.float32) if x in (roof_right - 3, roof_right - 2) else np.array([44, 28, 16], dtype=np.float32)
            if py >= 63:
                col = np.array([42, 26, 16], dtype=np.float32) if py == 67 else np.array([134, 94, 56], dtype=np.float32)
            buf[py, x] = np.clip(col, 0, 255)
    # Deep eave overhang shadow cast onto upper porch planks
    for py in range(68, 76):
        a = 0.46 * (1.0 - (py - 68) / 8.0)
        for x in range(0, 56):
            put_px(buf, x, py, np.array([26, 18, 12], dtype=np.float32), a)

    # 5) Warm hanging brass porch lantern (near x = 44, y = 78) + cozy amber glow spill!
    lx, ly = 44, 78
    # Glow aura on planks & stones
    for py in range(ly - 26, ly + 36):
        for x in range(max(0, lx - 32), min(W, lx + 42)):
            dist = math.hypot((x - lx) * 0.9, (py - ly) * 0.85)
            if dist < 34:
                glow = ((1.0 - dist / 34.0) ** 1.9) * 0.34
                buf[py, x] = np.clip(buf[py, x] + np.array([255, 206, 98]) * glow, 0, 255)
    # Lantern body
    for py in range(ly - 6, ly + 7):
        for x in range(lx - 4, lx + 5):
            if py in (ly - 6, ly + 6):
                put_px(buf, x, py, np.array([58, 42, 24], dtype=np.float32))
            elif abs(x - lx) == 4:
                put_px(buf, x, py, np.array([72, 52, 28], dtype=np.float32))
            else:
                put_px(buf, x, py, np.array([255, 232, 140], dtype=np.float32))
    put_px(buf, lx, ly - 7, np.array([62, 44, 24], dtype=np.float32))
    put_px(buf, lx, ly - 8, np.array([62, 44, 24], dtype=np.float32))

    # 6) Weathered clay pot with small leafy fern tucked at bottom-left porch (x = 24, y = 326)
    px0, py0 = 26, 326
    for dy in range(-4, 14):
        w_pot = 9 - max(0, dy - 1) // 4
        if dy < 1:
            w_pot = 10
        for dx in range(-w_pot, w_pot + 1):
            col = np.array([174, 92, 54], dtype=np.float32) * (0.78 + 0.32 * (1.0 - (dx + w_pot) / float(2 * w_pot + 1)))
            if abs(dx) == w_pot or dy in (-4, 13):
                col = np.array([68, 34, 20], dtype=np.float32)
            elif dy == 0:
                col *= 0.72
            put_px(buf, px0 + dx, py0 + dy, np.clip(col, 0, 255))
    for _ in range(5):
        draw_rough_tuft(buf, px0 + int(rng.integers(-6, 7)), py0 - 4, rng,
                        np.array([34, 66, 26], dtype=np.float32),
                        np.array([66, 114, 40], dtype=np.float32),
                        np.array([124, 168, 62], dtype=np.float32),
                        scale=1.15, shadow=False)


def paint_right_curb_sidewalk_street(buf):
    """
    x = 559..640, y = 66..356:
    - Raised weathered concrete curb (x = 559..568)
    - Cracked concrete sidewalk slabs with weeds & pebbles (x = 568..608)
    - Gritty dark charcoal asphalt road edge (x = 608..640) where zombies emerge!
    """
    rng = np.random.default_rng(707)
    grit = fbm(W, H, [(10, 10), (4, 4), (1.8, 1.8)], [0.40, 0.35, 0.25], seed=181)
    stain = fbm(W, H, [(24, 28), (10, 12)], [0.6, 0.4], seed=191)

    for y in range(64, H):
        # 1) Concrete curb (x = 559..568)
        for x in range(559, 569):
            g = grit[y, x]
            col = np.array([162, 156, 142], dtype=np.float32) * (0.86 + 0.26 * g)
            if x == 559:
                col = np.array([68, 62, 50], dtype=np.float32)
            elif x in (560, 561):
                col *= 1.12  # sunlit curb top edge
            elif x == 567:
                col *= 0.74  # curb drop face
            elif x == 568:
                col = np.array([58, 54, 46], dtype=np.float32)
            # Curb expansion joints every ~42 texels
            if (y - 68) % 42 in (0, 1):
                col *= 0.62
            buf[y, x] = np.clip(col, 0, 255)

        # 2) Cracked sidewalk slabs (x = 569..608)
        for x in range(569, 608):
            g = grit[y, x]
            st = stain[y, x]
            slab_idx = (y - 64) // 46
            slab_tone = 0.94 + 0.12 * _hash2(slab_idx, 3, 709)
            col = np.array([154, 149, 138], dtype=np.float32) * slab_tone * (0.88 + 0.22 * g)
            # Subtle weathered rainwater grime
            if st < 0.42:
                col *= (0.86 + 0.32 * (st / 0.42))
            # Horizontal slab seam
            sy_rel = (y - 64) % 46
            if sy_rel == 0:
                col = np.array([66, 62, 54], dtype=np.float32)
            elif sy_rel == 1:
                col *= 1.10
            # Right curb edge before road
            if x == 606:
                col *= 0.78
            elif x == 607:
                col = np.array([50, 48, 44], dtype=np.float32)
            buf[y, x] = np.clip(col, 0, 255)

        # 3) Gritty dark charcoal asphalt road (x = 608..640)
        for x in range(608, W):
            g = grit[y, x]
            st = stain[y, x]
            col = np.array([76, 78, 82], dtype=np.float32) * (0.82 + 0.34 * g)
            # Subtle aggregate tarmac salt-and-pepper flecks
            if g > 0.72:
                col += np.array([16, 15, 14], dtype=np.float32)
            elif g < 0.28:
                col -= np.array([14, 14, 14], dtype=np.float32)
            # Gutter shadow & worn ochre paint near curb
            if x < 613:
                col *= (0.72 + 0.28 * ((x - 608) / 5.0))
            if 613 <= x <= 616 and (st > 0.36):
                # Faded chipped yellow-ochre curb line
                fade = min(0.62, (st - 0.36) * 1.4)
                col = col * (1.0 - fade) + np.array([164, 134, 62], dtype=np.float32) * fade
            buf[y, x] = np.clip(col, 0, 255)

    # Jagged sidewalk cracks + weeds/dandelions poking through seams!
    for slab_y in range(64 + 46, 350, 46):
        # Crack branching off seam
        if rng.random() < 0.78:
            kx = int(rng.integers(574, 600))
            ky = slab_y
            dy_dir = int(rng.choice([-1, 1]))
            for _ in range(int(rng.integers(9, 18))):
                put_px(buf, kx, ky, np.array([58, 54, 46], dtype=np.float32), 0.85)
                kx += int(rng.choice([-1, 0, 1]))
                ky += dy_dir if rng.random() < 0.7 else 0
        # Weed tufts sprouting right out of sidewalk seams!
        for _ in range(int(rng.integers(2, 5))):
            wx = int(rng.integers(568, 604))
            draw_rough_tuft(buf, wx, slab_y, rng,
                            np.array([44, 70, 24], dtype=np.float32),
                            np.array([82, 118, 36], dtype=np.float32),
                            np.array([132, 166, 56], dtype=np.float32),
                            scale=0.82, shadow=False)

    # Weathered mossy wooden corner garden post at top-right curb junction (x = 559..568, y = 55..75)
    for py in range(55, 76):
        for x in range(559, 568):
            col = np.array([132, 92, 56], dtype=np.float32)
            if py < 58:
                col = np.array([158, 118, 74], dtype=np.float32)  # sunlit wooden cap
            elif x == 559 or x == 567 or py == 55:
                col = np.array([46, 30, 18], dtype=np.float32)
            elif x == 560:
                col *= 1.12
            elif x >= 565:
                col *= 0.78
            if py > 69 and (x + py) % 3 == 0:
                col = col * 0.65 + np.array([62, 98, 34], dtype=np.float32) * 0.35  # mossy post base
            put_px(buf, x, py, np.clip(col, 0, 255))

    # Scattered tiny warm fallen leaves near hedge base & stone apron edge
    for _ in range(24):
        lx = int(rng.integers(64, 564))
        ly = int(rng.integers(73, 86)) if rng.random() < 0.65 else int(rng.integers(80, 336))
        if ly > 86:
            lx = int(rng.integers(62, 114))  # near porch stones
        lcol = np.array([166, 104, 44], dtype=np.float32) if rng.random() < 0.6 else np.array([186, 144, 56], dtype=np.float32)
        put_px(buf, lx, ly, lcol, 0.88)
        put_px(buf, lx + 1, ly + int(rng.choice([-1, 0, 1])), lcol * 0.82, 0.76)

    # Scattered dry leaves & pebbles on sidewalk/gutter
    for _ in range(26):
        px = int(rng.integers(566, 622))
        py = int(rng.integers(74, 344))
        c = np.array([146, 102, 52], dtype=np.float32) if rng.random() < 0.5 else np.array([112, 108, 98], dtype=np.float32)
        put_px(buf, px, py, c, 0.82)
        put_px(buf, px + 1, py, c * 0.82, 0.65)


def paint_ragged_lawn_borders_and_foreground(buf):
    """
    1) Overhanging shaggy grass fringes where lawn meets stone apron (left) & curb (right)
    2) Tactile foreground dark dirt bank, mossy stones, tall grass tufts & rustic wildflowers (y = 340..360)
    """
    rng = np.random.default_rng(808)
    dk = np.array([38, 60, 20], dtype=np.float32)
    md = np.array([76, 112, 34], dtype=np.float32)
    hi = np.array([138, 170, 56], dtype=np.float32)

    # Left shaggy grass edge overhanging flagstone apron (x ≈ 109)
    for y in range(Y0 + 1, LAWN_Y1 + 1):
        # Dark recessed soil lip & cast shadow on stones
        for sx in range(106, 110):
            put_px(buf, sx, y, np.array([42, 30, 18], dtype=np.float32), 0.45 * (1.0 - (109 - sx) / 4.0))
        if y % 3 == 0:
            lean = -int(rng.integers(2, 5))
            draw_blade(buf, 110, y, lean, -int(rng.integers(1, 3)), dk, hi if rng.random() < 0.4 else md, 0.92)
        if y % 11 == 0:
            draw_rough_tuft(buf, 109, y, rng, dk, md, hi, scale=0.88, shadow=False)

    # Right shaggy grass edge overhanging concrete curb (x ≈ 559)
    for y in range(Y0 + 1, LAWN_Y1 + 1):
        for sx in range(559, 563):
            put_px(buf, sx, y, np.array([40, 30, 18], dtype=np.float32), 0.42 * (1.0 - (sx - 559) / 4.0))
        if y % 3 == 0:
            lean = int(rng.integers(2, 5))
            draw_blade(buf, 558, y, lean, -int(rng.integers(1, 3)), dk, hi if rng.random() < 0.4 else md, 0.92)
        if y % 11 == 0:
            draw_rough_tuft(buf, 559, y, rng, dk, md, hi, scale=0.88, shadow=False)

    # Foreground bottom border (y = 338..360): dark soil bank + shaggy overhanging grass + rustic wildflowers!
    fg_n = fbm(W, 28, [(16, 8), (5, 4), (2, 2)], [0.45, 0.35, 0.20], seed=211)
    for y in range(339, H):
        for x in range(0, W):
            n = fg_n[y - 332, x]
            # Uneven upper edge of foreground bank
            rim_y = 342.0 + (n - 0.5) * 6.0
            if y < rim_y:
                continue
            if y < rim_y + 2.0:
                buf[y, x] = np.array([28, 40, 18], dtype=np.float32)
            else:
                depth = (y - rim_y) / 18.0
                # Blend dark rich shrub/grass foliage & dark earth
                if n > 0.56:
                    c = np.array([62, 94, 34], dtype=np.float32)
                elif n > 0.38:
                    c = np.array([44, 70, 26], dtype=np.float32)
                else:
                    c = np.array([56, 42, 28], dtype=np.float32)
                c *= (1.0 - depth * 0.28)
                buf[y, x] = np.clip(c, 0, 255)

    # Dense uneven foreground wild grass tufts & leaf clusters along bottom frame
    for x in range(6, W - 4, 8):
        by = int(345 + rng.integers(-2, 7))
        draw_rough_tuft(buf, x + int(rng.integers(-2, 3)), by, rng,
                        np.array([26, 44, 16], dtype=np.float32),
                        np.array([58, 92, 30], dtype=np.float32),
                        np.array([116, 150, 48], dtype=np.float32),
                        scale=float(rng.uniform(0.95, 1.55)), shadow=False)

    # Irregular rustic wildflowers along the bottom bank (clusters, not evenly spaced!)
    flower_palettes = [
        (np.array([248, 240, 210], dtype=np.float32), np.array([208, 146, 36], dtype=np.float32)),  # daisy
        (np.array([246, 198, 62], dtype=np.float32),  np.array([168, 92, 24], dtype=np.float32)),   # marigold
        (np.array([154, 198, 232], dtype=np.float32), np.array([236, 214, 108], dtype=np.float32)), # forget-me-not
        (np.array([236, 134, 108], dtype=np.float32), np.array([242, 212, 96], dtype=np.float32)),  # poppy
    ]
    for _ in range(28):
        fx = int(rng.integers(14, W - 14))
        fy = int(rng.integers(346, 356))
        pet, ctr = flower_palettes[int(rng.integers(0, len(flower_palettes)))]
        draw_tiny_flower(buf, fx, fy, pet, ctr, dk)


def apply_semi_pixel_painterly_finish(buf):
    """
    Signature "带了一点像素，但又没那么像素" finish:
    - Subtle Bayer 4x4 ordered dither + gentle color-step crystallization blended at ~34%,
      turning overly smooth shading into crisp, chunky, nostalgic PC-era painterly texels
      without collapsing colors into harsh 8-bit bands!
    - Warm sunlight atmospheric grade + gentle edge vignette.
    """
    # 1) Warm sunlit atmospheric grade & gentle framing vignette
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    nx = (xx / float(W) - 0.46) * 2.0
    ny = (yy / float(H) - 0.52) * 2.0
    vig = np.clip(1.0 - (nx * nx * 0.14 + ny * ny * 0.16), 0.78, 1.04)
    buf = buf * vig[..., None]

    # Subtle warm top-left sunlight lift
    sun_bias = np.clip(1.0 - (xx / W * 0.55 + yy / H * 0.45), 0.0, 1.0)
    buf[..., 0] += sun_bias * 7.5
    buf[..., 1] += sun_bias * 5.0
    buf[..., 2] -= sun_bias * 3.0
    buf = np.clip(buf, 0.0, 255.0)

    # 2) Subtle Bayer 4x4 ordered dithering + 22-level painterly tone crystallization (blended 38%)
    bayer4 = np.array([
        [0,  8,  2, 10],
        [12, 4, 14,  6],
        [3, 11,  1,  9],
        [15, 7, 13,  5],
    ], dtype=np.float32) / 16.0 - 0.5
    b_tile = np.tile(bayer4, (H // 4 + 1, W // 4 + 1))[:H, :W]

    step = 13.0  # ~20 levels per channel -> crisp painterly clusters, never flat banding
    dithered = np.round((buf + b_tile[..., None] * step * 0.92) / step) * step
    dithered = np.clip(dithered, 0.0, 255.0)

    # Blend 42% crisp dithered + 58% rich painterly base
    out = buf * 0.58 + dithered * 0.42

    # Tiny micro-contrast crispness on 640x360 texels
    img_lo = Image.fromarray(np.clip(out, 0, 255).astype(np.uint8))
    img_lo = img_lo.filter(ImageFilter.UnsharpMask(radius=1.0, percent=45, threshold=3))

    # Upscale 2x to 1280x720: 88% NEAREST + 12% BILINEAR keeps unmistakable semi-pixel crispness!
    up_near = np.asarray(img_lo.resize((W * 2, H * 2), Image.Resampling.NEAREST), dtype=np.float32)
    up_lin  = np.asarray(img_lo.resize((W * 2, H * 2), Image.Resampling.BILINEAR), dtype=np.float32)
    final_arr = np.clip(up_near * 0.88 + up_lin * 0.12, 0, 255).astype(np.uint8)
    return Image.fromarray(final_arr)


def main():
    print("Generating semi-pixel painterly rough lawn scene (640x360 -> 1280x720)...")
    buf = np.zeros((H, W, 3), dtype=np.float32)

    paint_sky_and_distant_yard(buf)
    paint_crooked_fence(buf)
    paint_flagstone_apron(buf)
    paint_right_curb_sidewalk_street(buf)
    paint_rough_lawn(buf)
    paint_gnarled_hedge_and_mulch(buf)
    paint_house_porch(buf)
    paint_ragged_lawn_borders_and_foreground(buf)

    img = apply_semi_pixel_painterly_finish(buf)

    os.makedirs(os.path.dirname(WEB_OUT), exist_ok=True)
    img.save(WEB_OUT, optimize=True)
    if os.path.isdir(os.path.dirname(AND_OUT)):
        shutil.copy2(WEB_OUT, AND_OUT)
    img.save(PREVIEW_OUT, optimize=True)
    print(f"Saved: {WEB_OUT} ({img.size[0]}x{img.size[1]})")
    print(f"Synced: {AND_OUT}")


if __name__ == "__main__":
    main()
