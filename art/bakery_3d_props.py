#!/usr/bin/env python3
"""
《梦想甜品屋》真 3D 等距 SDF 光线步进 PBR 微缩模型渲染器。
严格统一 35.264° 等距视角 + 左上 45° 暖白主光 + 右下柔紫环境补光 + 真实 3D 软阴影与环境光遮蔽 (AO)，
用于精建 4 台母体设备、保鲜冷柜、脚踏回收桶（闭盖/开盖）、研发台、奖杯墙、展示柜、收银台、卡座、书架、
露天遮阳座、黑板立牌、快递箱、小柴犬等全部冷门与核心实景家具。
"""

import math
import os
import time
import numpy as np
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_DIR = os.path.join(ROOT, "art", "bakery_parts", "props3d")
os.makedirs(OUT_DIR, exist_ok=True)


# ---------- Vectorized 3D SDF Primitives ----------

def length3(x, y, z):
    return np.sqrt(x * x + y * y + z * z + 1e-12)


def sd_sphere(px, py, pz, cx, cy, cz, r):
    return length3(px - cx, py - cy, pz - cz) - r


def sd_ellipsoid(px, py, pz, cx, cy, cz, rx, ry, rz):
    qx = (px - cx) / rx
    qy = (py - cy) / ry
    qz = (pz - cz) / rz
    k0 = length3(qx, qy, qz)
    k1 = length3(qx / rx, qy / ry, qz / rz)
    return k0 * (k0 - 1.0) / np.maximum(k1, 1e-6)


def sd_round_box(px, py, pz, cx, cy, cz, bx, by, bz, r=0.03):
    qx = np.abs(px - cx) - (bx - r)
    qy = np.abs(py - cy) - (by - r)
    qz = np.abs(pz - cz) - (bz - r)
    outside = length3(np.maximum(qx, 0.0), np.maximum(qy, 0.0), np.maximum(qz, 0.0))
    inside = np.minimum(np.maximum(qx, np.maximum(qy, qz)), 0.0)
    return outside + inside - r


def sd_cylinder_y(px, py, pz, cx, cy, cz, radius, half_h, r=0.015):
    dx = np.sqrt((px - cx) ** 2 + (pz - cz) ** 2 + 1e-12) - (radius - r)
    dy = np.abs(py - cy) - (half_h - r)
    outside = np.sqrt(np.maximum(dx, 0.0) ** 2 + np.maximum(dy, 0.0) ** 2 + 1e-12)
    inside = np.minimum(np.maximum(dx, dy), 0.0)
    return outside + inside - r


def sd_cylinder_x(px, py, pz, cx, cy, cz, radius, half_len, r=0.015):
    return sd_cylinder_y(py, px, pz, cy, cx, cz, radius, half_len, r)


def sd_cylinder_z(px, py, pz, cx, cy, cz, radius, half_len, r=0.015):
    return sd_cylinder_y(px, pz, py, cx, cz, cy, radius, half_len, r)


def sd_cone_y(px, py, pz, cx, cy_base, cz, r_bot, r_top, height):
    """Capped vertical frustum/cone with base at cy_base and top at cy_base + height."""
    y = py - cy_base
    t = np.clip(y / max(height, 1e-5), 0.0, 1.0)
    rad = r_bot * (1.0 - t) + r_top * t
    rho = np.sqrt((px - cx) ** 2 + (pz - cz) ** 2 + 1e-12)
    d_side = (rho - rad) * 0.85
    d_cap = np.maximum(-y, y - height)
    outside = np.sqrt(np.maximum(d_side, 0.0) ** 2 + np.maximum(d_cap, 0.0) ** 2 + 1e-12)
    inside = np.minimum(np.maximum(d_side, d_cap), 0.0)
    return outside + inside - 0.012


def sd_capsule(px, py, pz, ax, ay, az, bx, by, bz, r):
    pax, pay, paz = px - ax, py - ay, pz - az
    bax, bay, baz = bx - ax, by - ay, bz - az
    denom = bax * bax + bay * bay + baz * baz + 1e-12
    h = np.clip((pax * bax + pay * bay + paz * baz) / denom, 0.0, 1.0)
    return length3(pax - bax * h, pay - bay * h, paz - baz * h) - r


def op_smooth_union(d1, d2, k=0.05):
    h = np.clip(0.5 + 0.5 * (d2 - d1) / k, 0.0, 1.0)
    return d2 * (1.0 - h) + d1 * h - k * h * (1.0 - h)


class SceneBuilder:
    """Collects SDF primitives with material tags (color, spec, rough, emit, glass_alpha)."""
    def __init__(self):
        self.ops = []

    def add(self, fn, color, spec=0.25, shininess=28.0, emit=(0.0, 0.0, 0.0), glass=0.0, smooth=0.0):
        self.ops.append(("add", fn, color, spec, shininess, emit, glass, smooth))

    def sub(self, fn):
        self.ops.append(("sub", fn, None, 0.0, 1.0, (0.0, 0.0, 0.0), 0.0, 0.0))

    def eval_dist(self, px, py, pz):
        d = np.full_like(px, 1e5, dtype=np.float32)
        for kind, fn, *_rest in self.ops:
            di = fn(px, py, pz)
            if kind == "add":
                sm = _rest[5]
                if sm > 0.0:
                    d = op_smooth_union(d, di, sm)
                else:
                    d = np.minimum(d, di)
            else:
                d = np.maximum(d, -di)
        return d

    def eval_mat(self, px, py, pz):
        best_d = np.full_like(px, 1e5, dtype=np.float32)
        col = np.zeros(px.shape + (3,), dtype=np.float32)
        spec = np.zeros_like(px, dtype=np.float32)
        shin = np.full_like(px, 24.0, dtype=np.float32)
        emit = np.zeros(px.shape + (3,), dtype=np.float32)
        glass = np.zeros_like(px, dtype=np.float32)

        for kind, fn, c, sp, sh, em, gl, sm in self.ops:
            if kind != "add":
                continue
            di = fn(px, py, pz)
            mask = di < best_d
            best_d = np.where(mask, di, best_d)
            for ch in range(3):
                col[..., ch] = np.where(mask, c[ch], col[..., ch])
                emit[..., ch] = np.where(mask, em[ch], emit[..., ch])
            spec = np.where(mask, sp, spec)
            shin = np.where(mask, sh, shin)
            glass = np.where(mask, gl, glass)
        return col, spec, shin, emit, glass


# ---------- Palette matching our Nano Banana 3D Bakery Dioramas ----------
CREAM       = (0.98, 0.94, 0.87)
CREAM_WARM  = (0.95, 0.88, 0.78)
OAK_LIGHT   = (0.82, 0.63, 0.43)
OAK_MID     = (0.71, 0.50, 0.31)
OAK_DARK    = (0.50, 0.34, 0.21)
BRICK       = (0.78, 0.44, 0.33)
BRICK_DARK  = (0.58, 0.30, 0.22)
BRASS       = (0.87, 0.69, 0.33)
GOLD_BRIGHT = (0.98, 0.82, 0.35)
CHROME      = (0.84, 0.88, 0.92)
DARK_IRON   = (0.28, 0.27, 0.30)
GLASS_COOL  = (0.78, 0.92, 0.98)
GLASS_WARM  = (0.94, 0.96, 0.95)
MINT        = (0.62, 0.82, 0.74)
PASTEL_BLUE = (0.68, 0.84, 0.90)
BLUSH       = (0.95, 0.68, 0.72)
BERRY       = (0.86, 0.26, 0.33)
CARDBOARD   = (0.76, 0.59, 0.41)
TAPE_CREAM  = (0.94, 0.88, 0.74)
SLATE_BOARD = (0.20, 0.26, 0.25)
MARBLE      = (0.97, 0.96, 0.94)
SHIBA_TAN   = (0.88, 0.62, 0.34)
SHIBA_CREAM = (0.98, 0.94, 0.86)
MATCHA      = (0.46, 0.64, 0.38)
LAVENDER    = (0.76, 0.68, 0.88)
PEACH       = (0.96, 0.76, 0.62)


def render_sdf(scene: SceneBuilder, size=256, ortho_scale=1.18, cam_y_offset=0.38, yaw_deg=45.0, pitch_deg=32.0):
    """Render true 35° isometric 3D diorama sprite with warm key light, AO, soft shadows & transparent RGBA."""
    # Supersample 2x for crisp anti-aliased edges
    ss = 2
    res = size * ss
    u = np.linspace(-1.0, 1.0, res, dtype=np.float32) * ortho_scale
    v = np.linspace(1.0, -1.0, res, dtype=np.float32) * ortho_scale
    uu, vv = np.meshgrid(u, v)

    yaw = math.radians(yaw_deg)
    pitch = math.radians(pitch_deg)
    # Camera looks from (+x, +y, +z) toward origin
    fwd = np.array([-math.cos(pitch) * math.sin(yaw), -math.sin(pitch), -math.cos(pitch) * math.cos(yaw)], dtype=np.float32)
    world_up = np.array([0.0, 1.0, 0.0], dtype=np.float32)
    right = np.cross(fwd, world_up)
    right /= np.linalg.norm(right)
    up = np.cross(right, fwd)
    up /= np.linalg.norm(up)

    cam_dist = 4.2
    ro_x = -fwd[0] * cam_dist + right[0] * uu + up[0] * vv
    ro_y = -fwd[1] * cam_dist + right[1] * uu + up[1] * vv + cam_y_offset
    ro_z = -fwd[2] * cam_dist + right[2] * uu + up[2] * vv

    rd_x, rd_y, rd_z = float(fwd[0]), float(fwd[1]), float(fwd[2])

    # Sphere tracing
    t = np.zeros_like(uu, dtype=np.float32)
    hit = np.zeros(uu.shape, dtype=bool)
    active = np.ones(uu.shape, dtype=bool)

    for _ in range(52):
        if not np.any(active):
            break
        px = ro_x[active] + rd_x * t[active]
        py = ro_y[active] + rd_y * t[active]
        pz = ro_z[active] + rd_z * t[active]
        d = scene.eval_dist(px, py, pz)
        t_act = t[active] + d * 0.92
        is_hit = d < 0.0022
        is_far = t_act > 8.5

        idx = np.flatnonzero(active)
        t.flat[idx] = t_act
        hit.flat[idx[is_hit]] = True
        active.flat[idx[is_hit | is_far]] = False

    rgba = np.zeros((res, res, 4), dtype=np.float32)

    # Soft ground contact shadow under object (y = 0 plane)
    t_floor = (0.0 - ro_y) / (rd_y - 1e-8)
    valid_floor = (~hit) & (t_floor > 0.0) & (t_floor < 8.5)
    if np.any(valid_floor):
        fx = ro_x[valid_floor] + rd_x * t_floor[valid_floor]
        fz = ro_z[valid_floor] + rd_z * t_floor[valid_floor]
        fy = np.full_like(fx, 0.02)
        # Approximate shadow softness via SDF distance slightly above floor in sun direction
        l_dir = np.array([-0.52, 0.74, 0.42], dtype=np.float32)
        l_dir /= np.linalg.norm(l_dir)
        d1 = scene.eval_dist(fx + l_dir[0] * 0.14, fy + l_dir[1] * 0.14, fz + l_dir[2] * 0.14)
        d2 = scene.eval_dist(fx + l_dir[0] * 0.34, fy + l_dir[1] * 0.34, fz + l_dir[2] * 0.34)
        d0 = scene.eval_dist(fx, fy, fz)
        sh = np.clip(1.0 - np.minimum(d0, np.minimum(d1 * 1.15, d2 * 1.35)) * 3.8, 0.0, 1.0)
        sh = sh * sh * 0.26
        # Keep warm lavender-brown contact shadow
        rgba[valid_floor, 0] = 0.26
        rgba[valid_floor, 1] = 0.20
        rgba[valid_floor, 2] = 0.24
        rgba[valid_floor, 3] = sh

    if np.any(hit):
        hx = ro_x[hit] + rd_x * t[hit]
        hy = ro_y[hit] + rd_y * t[hit]
        hz = ro_z[hit] + rd_z * t[hit]

        # Normal via central differences
        eps = 0.0035
        nx = scene.eval_dist(hx + eps, hy, hz) - scene.eval_dist(hx - eps, hy, hz)
        ny = scene.eval_dist(hx, hy + eps, hz) - scene.eval_dist(hx, hy - eps, hz)
        nz = scene.eval_dist(hx, hy, hz + eps) - scene.eval_dist(hx, hy, hz - eps)
        nlen = length3(nx, ny, nz)
        nx, ny, nz = nx / nlen, ny / nlen, nz / nlen

        col, spec_k, shin, emit, glass = scene.eval_mat(hx, hy, hz)

        # Warm upper-left 45° key light matching our 3 diorama backgrounds
        key = np.array([-0.48, 0.76, 0.44], dtype=np.float32)
        key /= np.linalg.norm(key)
        fill = np.array([0.55, 0.30, -0.78], dtype=np.float32)
        fill /= np.linalg.norm(fill)
        rim = np.array([0.45, 0.50, 0.74], dtype=np.float32)
        rim /= np.linalg.norm(rim)

        # Soft 3D self-shadow (4 steps toward key light)
        shadow = np.ones_like(hx, dtype=np.float32)
        for st in (0.06, 0.14, 0.25, 0.40):
            ds = scene.eval_dist(hx + key[0] * st, hy + key[1] * st, hz + key[2] * st)
            shadow = np.minimum(shadow, np.clip(ds / (st * 0.45) + 0.18, 0.28, 1.0))

        # 3-sample 3D Ambient Occlusion
        ao = np.ones_like(hx, dtype=np.float32)
        for i, dist_ao in enumerate((0.04, 0.10, 0.20)):
            da = scene.eval_dist(hx + nx * dist_ao, hy + ny * dist_ao, hz + nz * dist_ao)
            ao -= (0.42 / (i + 1)) * np.clip((dist_ao - da) / dist_ao, 0.0, 1.0)
        ao = np.clip(ao, 0.45, 1.0)

        ndotl = np.clip(nx * key[0] + ny * key[1] + nz * key[2], 0.0, 1.0)
        # Wrapped warm diffuse for creamy clay look
        wrap = np.clip((nx * key[0] + ny * key[1] + nz * key[2] + 0.35) / 1.35, 0.0, 1.0)
        ndotfill = np.clip(nx * fill[0] + ny * fill[1] + nz * fill[2], 0.0, 1.0)
        sky_hemi = np.clip(ny * 0.5 + 0.5, 0.0, 1.0)

        # View vector
        vx, vy, vz = -rd_x, -rd_y, -rd_z
        hx_v, hy_v, hz_v = key[0] + vx, key[1] + vy, key[2] + vz
        hlen = math.sqrt(hx_v * hx_v + hy_v * hy_v + hz_v * hz_v)
        hx_v, hy_v, hz_v = hx_v / hlen, hy_v / hlen, hz_v / hlen
        ndoth = np.clip(nx * hx_v + ny * hy_v + nz * hz_v, 0.0, 1.0)
        spec_term = (ndoth ** shin) * spec_k * shadow

        # Fresnel rim glow (makes ceramic, clay, glass pop gently against wood/cream floors)
        ndotv = np.clip(nx * vx + ny * vy + nz * vz, 0.0, 1.0)
        fresnel = ((1.0 - ndotv) ** 2.6) * (0.20 + glass * 0.55)

        # Light colors: warm sunlit cream key + rich tactile contrast matching Nano Banana dioramas
        key_c = np.array([1.12, 1.01, 0.88], dtype=np.float32)
        amb_sky = np.array([0.36, 0.33, 0.38], dtype=np.float32)
        amb_gnd = np.array([0.28, 0.20, 0.17], dtype=np.float32)
        fill_c = np.array([0.24, 0.20, 0.30], dtype=np.float32)

        lit = np.zeros((hx.shape[0], 3), dtype=np.float32)
        for ch in range(3):
            amb = (amb_sky[ch] * sky_hemi + amb_gnd[ch] * (1.0 - sky_hemi)) * ao
            diff = wrap * key_c[ch] * (0.34 + 0.66 * shadow) + ndotfill * fill_c[ch] * ao
            lit[:, ch] = col[:, ch] * (amb + diff * 0.90) + spec_term * key_c[ch] * 1.1 + fresnel * (0.62 if ch < 2 else 0.72) + emit[:, ch]

        # Rich warm filmic contrast curve + subtle saturation lift to match diorama wood & ceramic
        lit = np.clip(lit, 0.0, 2.5)
        lit = (lit / (lit + 0.62)) * 1.48
        lit = np.clip(lit, 0.0, 1.0)
        luma = 0.299 * lit[:, 0] + 0.587 * lit[:, 1] + 0.114 * lit[:, 2]
        for ch in range(3):
            lit[:, ch] = np.clip(luma + (lit[:, ch] - luma) * 1.24, 0.0, 1.0)
        lit = lit ** (1.0 / 1.92)

        alpha_hit = np.where(glass > 0.0, np.clip(0.56 + fresnel * 0.75 + spec_term * 0.6, 0.52, 0.96), 1.0)
        rgba[hit, 0:3] = lit
        rgba[hit, 3] = alpha_hit

    img = Image.fromarray((np.clip(rgba, 0.0, 1.0) * 255).astype(np.uint8), "RGBA")
    img = img.resize((size, size), Image.Resampling.LANCZOS)
    return img


# ---------- 18 Bespoke 3D Isometric Bakery Models ----------

def build_mach_oven():
    """石窑烘焙烤箱：奶油灰泥底座 + 红砖圆拱烤炉 + 温暖炉火 + 烟囱 + 小木烤铲"""
    s = SceneBuilder()
    # Base plinth
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.24, 0, 0.56, 0.24, 0.50, 0.04), CREAM, spec=0.18)
    # Wood storage recess underneath
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.14, 0.45, 0.32, 0.11, 0.08, 0.02), OAK_DARK, spec=0.1)
    for lx in (-0.18, -0.06, 0.06, 0.18):
        s.add(lambda x, y, z, lx=lx: sd_cylinder_z(x, y, z, lx, 0.11, 0.46, 0.045, 0.09), OAK_MID, spec=0.12)
    # Honey wood countertop rim
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.50, 0, 0.60, 0.045, 0.54, 0.025), OAK_LIGHT, spec=0.25)
    # Stone brick dome
    s.add(lambda x, y, z: sd_ellipsoid(x, y, z, 0, 0.62, -0.04, 0.49, 0.44, 0.46), CREAM_WARM, spec=0.16, smooth=0.04)
    # Brick front arch collar
    s.add(lambda x, y, z: sd_ellipsoid(x, y, z, 0, 0.68, 0.32, 0.30, 0.26, 0.13), BRICK, spec=0.20)
    # Glowing fire cavity
    s.add(lambda x, y, z: sd_ellipsoid(x, y, z, 0, 0.66, 0.39, 0.20, 0.16, 0.08), (1.0, 0.52, 0.15), spec=0.1, emit=(0.85, 0.38, 0.06))
    s.add(lambda x, y, z: sd_ellipsoid(x, y, z, 0, 0.64, 0.43, 0.11, 0.09, 0.05), (1.0, 0.85, 0.35), spec=0.1, emit=(1.1, 0.72, 0.18))
    # Brass chimney with cap
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, -0.18, 1.05, -0.16, 0.09, 0.22), BRICK_DARK, spec=0.22)
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, -0.18, 1.25, -0.16, 0.12, 0.03), BRASS, spec=0.55, shininess=48)
    # Leaning wooden bread peel on right side
    s.add(lambda x, y, z: sd_capsule(x, y, z, 0.54, 0.08, 0.26, 0.60, 0.92, 0.12, 0.022), OAK_MID, spec=0.2)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0.61, 0.98, 0.10, 0.08, 0.10, 0.02, 0.015), OAK_LIGHT, spec=0.22)
    return render_sdf(s, ortho_scale=1.12, cam_y_offset=0.54)


def build_mach_coffee():
    """意式咖啡机：奶油烤漆机身 + 古铜面板 + 压力表 + 双冲煮头 + 顶置陶瓷杯"""
    s = SceneBuilder()
    # Counter stand
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.22, 0, 0.56, 0.22, 0.46, 0.04), OAK_MID, spec=0.20)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.46, 0, 0.60, 0.04, 0.50, 0.025), CREAM, spec=0.28)
    # Espresso machine body
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.76, -0.06, 0.42, 0.28, 0.30, 0.05), CREAM_WARM, spec=0.35, shininess=40)
    # Side walnut panels
    s.add(lambda x, y, z: sd_round_box(x, y, z, -0.42, 0.76, -0.06, 0.04, 0.25, 0.27, 0.02), OAK_DARK, spec=0.25)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0.42, 0.76, -0.06, 0.04, 0.25, 0.27, 0.02), OAK_DARK, spec=0.25)
    # Brass front fascia & drip tray
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.88, 0.23, 0.36, 0.12, 0.04, 0.02), BRASS, spec=0.65, shininess=56)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.53, 0.22, 0.38, 0.045, 0.16, 0.02), CHROME, spec=0.70, shininess=64)
    # Dual group heads + portafilter handles
    for gx in (-0.16, 0.16):
        s.add(lambda x, y, z, gx=gx: sd_cylinder_y(x, y, z, gx, 0.76, 0.25, 0.065, 0.05), CHROME, spec=0.7, shininess=64)
        s.add(lambda x, y, z, gx=gx: sd_capsule(x, y, z, gx, 0.71, 0.28, gx, 0.68, 0.44, 0.022), OAK_DARK, spec=0.25)
        # Espresso cup on drip tray
        s.add(lambda x, y, z, gx=gx: sd_cylinder_y(x, y, z, gx, 0.61, 0.25, 0.05, 0.045), MARBLE, spec=0.45, shininess=48)
    # Pressure gauge
    s.add(lambda x, y, z: sd_cylinder_z(x, y, z, 0, 0.90, 0.27, 0.055, 0.015), MARBLE, spec=0.5)
    # Stacked warm porcelain cups on top rail
    for cx in (-0.20, 0.0, 0.20):
        s.add(lambda x, y, z, cx=cx: sd_cylinder_y(x, y, z, cx, 1.09, -0.06, 0.06, 0.055), CREAM, spec=0.45, shininess=48)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 1.06, 0.18, 0.38, 0.015, 0.015, 0.008), BRASS, spec=0.65, shininess=56)
    return render_sdf(s, ortho_scale=1.10, cam_y_offset=0.52)


def build_mach_fruit():
    """鲜果饮品台：原木薄荷吧台 + 透明果汁搅拌机 + 彩果罐"""
    s = SceneBuilder()
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.24, 0, 0.56, 0.24, 0.44, 0.04), MINT, spec=0.25)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.50, 0, 0.60, 0.045, 0.48, 0.025), OAK_LIGHT, spec=0.28)
    # Blender base + glass pitcher filled with peach-berry smoothie
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, -0.20, 0.62, 0.02, 0.12, 0.09), CREAM, spec=0.4)
    s.add(lambda x, y, z: sd_cone_y(x, y, z, -0.20, 0.70, 0.02, 0.09, 0.13, 0.28), PEACH, spec=0.55, shininess=56, glass=0.45)
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, -0.20, 1.00, 0.02, 0.12, 0.03), BLUSH, spec=0.35)
    # Glass fruit dispenser jar on right
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, 0.20, 0.76, -0.02, 0.15, 0.20), (0.98, 0.78, 0.28), spec=0.6, shininess=64, glass=0.42)
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, 0.20, 0.98, -0.02, 0.12, 0.03), BRASS, spec=0.65, shininess=56)
    s.add(lambda x, y, z: sd_capsule(x, y, z, 0.20, 0.64, 0.14, 0.20, 0.64, 0.24, 0.022), BRASS, spec=0.65)
    # Fresh berries/citrus bowl front
    s.add(lambda x, y, z: sd_ellipsoid(x, y, z, 0.02, 0.57, 0.24, 0.14, 0.06, 0.11), CREAM_WARM, spec=0.3)
    for bx, bc in ((-0.04, BERRY), (0.04, (0.98, 0.66, 0.22)), (0.0, LAVENDER)):
        s.add(lambda x, y, z, bx=bx: sd_sphere(x, y, z, bx, 0.62, 0.24, 0.05), bc, spec=0.45)
    return render_sdf(s, ortho_scale=1.08, cam_y_offset=0.50)


def build_mach_gift():
    """丝带礼盒工作台：蜂蜜橡木台 + 三色丝带卷轴架 + 包装礼盒"""
    s = SceneBuilder()
    # Desk legs + tabletop
    for lx in (-0.48, 0.48):
        for lz in (-0.34, 0.34):
            s.add(lambda x, y, z, lx=lx, lz=lz: sd_round_box(x, y, z, lx, 0.24, lz, 0.045, 0.24, 0.045, 0.015), OAK_DARK, spec=0.2)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.49, 0, 0.58, 0.045, 0.44, 0.025), OAK_LIGHT, spec=0.28)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.18, 0, 0.50, 0.025, 0.36, 0.015), OAK_MID, spec=0.2)
    # Back ribbon spool rack
    for lx in (-0.42, 0.42):
        s.add(lambda x, y, z, lx=lx: sd_cylinder_y(x, y, z, lx, 0.72, -0.26, 0.028, 0.22), OAK_DARK, spec=0.25)
    s.add(lambda x, y, z: sd_cylinder_x(x, y, z, 0, 0.86, -0.26, 0.02, 0.44), BRASS, spec=0.65, shininess=56)
    for rx, rc in ((-0.24, BLUSH), (0.0, GOLD_BRIGHT), (0.24, PASTEL_BLUE)):
        s.add(lambda x, y, z, rx=rx: sd_cylinder_x(x, y, z, rx, 0.86, -0.26, 0.085, 0.075), rc, spec=0.38, shininess=40)
    # Gift boxes on desk
    s.add(lambda x, y, z: sd_round_box(x, y, z, -0.18, 0.64, 0.08, 0.15, 0.11, 0.14, 0.02), BLUSH, spec=0.30)
    s.add(lambda x, y, z: sd_round_box(x, y, z, -0.18, 0.65, 0.08, 0.16, 0.115, 0.03, 0.01), GOLD_BRIGHT, spec=0.55)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0.22, 0.61, 0.12, 0.13, 0.08, 0.12, 0.02), LAVENDER, spec=0.30)
    s.add(lambda x, y, z: sd_sphere(x, y, z, 0.22, 0.71, 0.12, 0.045), BLUSH, spec=0.40)
    return render_sdf(s, ortho_scale=1.10, cam_y_offset=0.48)


def build_prop_fridge():
    """保鲜冷柜：奶油白复古圆角双层玻璃门冰箱 + 镀铬拉手 + 三层内架 + 冷蓝 LED 顶灯 + 散热百叶"""
    s = SceneBuilder()
    # Main rounded cream fridge body
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.60, -0.02, 0.46, 0.58, 0.38, 0.07), CREAM, spec=0.40, shininess=48)
    # Bottom vent louver strip
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.10, 0.34, 0.36, 0.055, 0.04, 0.015), (0.76, 0.76, 0.78), spec=0.35)
    # Cool blue interior cavity behind double glass doors
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.67, 0.26, 0.37, 0.41, 0.12, 0.03), (0.76, 0.90, 0.98), spec=0.4, emit=(0.12, 0.24, 0.38))
    # Top cool-blue LED strip
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 1.04, 0.28, 0.34, 0.022, 0.06, 0.01), (0.85, 0.97, 1.0), emit=(0.55, 0.85, 1.0))
    # 3 interior wire shelves
    for sy in (0.44, 0.65, 0.86):
        s.add(lambda x, y, z, sy=sy: sd_round_box(x, y, z, 0, sy, 0.29, 0.35, 0.012, 0.09, 0.005), CHROME, spec=0.7)
    # Double glass door frames (center mullion + chrome handles)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.67, 0.37, 0.022, 0.42, 0.025, 0.008), CREAM_WARM, spec=0.45)
    s.add(lambda x, y, z: sd_round_box(x, y, z, -0.19, 0.67, 0.36, 0.16, 0.39, 0.018, 0.015), GLASS_COOL, spec=0.85, shininess=96, glass=0.68)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0.19, 0.67, 0.36, 0.16, 0.39, 0.018, 0.015), GLASS_COOL, spec=0.85, shininess=96, glass=0.68)
    # Chrome handles
    s.add(lambda x, y, z: sd_capsule(x, y, z, -0.055, 0.58, 0.41, -0.055, 0.78, 0.41, 0.016), CHROME, spec=0.85, shininess=80)
    s.add(lambda x, y, z: sd_capsule(x, y, z, 0.055, 0.58, 0.41, 0.055, 0.78, 0.41, 0.016), CHROME, spec=0.85, shininess=80)
    # Retro cream chrome feet
    for fx in (-0.34, 0.34):
        for fz in (-0.24, 0.24):
            s.add(lambda x, y, z, fx=fx, fz=fz: sd_cylinder_y(x, y, z, fx, 0.03, fz, 0.045, 0.03), CHROME, spec=0.7)
    return render_sdf(s, ortho_scale=1.18, cam_y_offset=0.58)


def build_prop_trash(open_lid=False):
    """脚踏回收桶：圆润马卡龙薄荷绿烤漆桶身 + 金属脚踏板 + 缓冲翻盖（闭盖/开盖双态）"""
    s = SceneBuilder()
    # Cylindrical enamel body
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, 0, 0.36, 0, 0.30, 0.34, 0.04), MINT, spec=0.45, shininess=52)
    # Bottom chrome rim + foot pedal
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, 0, 0.05, 0, 0.315, 0.035), CHROME, spec=0.75, shininess=72)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.06, 0.34, 0.10, 0.025, 0.08, 0.01), DARK_IRON, spec=0.55)
    # Lid
    if not open_lid:
        s.add(lambda x, y, z: sd_ellipsoid(x, y, z, 0, 0.70, 0, 0.31, 0.11, 0.31), CREAM, spec=0.45, shininess=56)
        s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.80, 0, 0.09, 0.022, 0.025, 0.01), CHROME, spec=0.8)
    else:
        # Dark hollow opening + tilted open lid
        s.add(lambda x, y, z: sd_cylinder_y(x, y, z, 0, 0.69, 0, 0.25, 0.03), DARK_IRON, spec=0.1)
        s.add(lambda x, y, z: sd_ellipsoid(x, y, z, 0, 0.90, -0.26, 0.29, 0.22, 0.10), CREAM, spec=0.45, shininess=56)
    return render_sdf(s, ortho_scale=0.98, cam_y_offset=0.44)


def build_prop_rd_table():
    """创意研发台与 6 种独立辅料容器：大理石台面 + 抹茶罐/裱花袋/果酱瓶/焦糖壶/薄荷盆栽/金箔瓶"""
    s = SceneBuilder()
    # Cream wood cabinet + marble counter
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.24, 0, 0.58, 0.24, 0.42, 0.04), CREAM_WARM, spec=0.22)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.50, 0, 0.62, 0.045, 0.46, 0.025), MARBLE, spec=0.45, shininess=56)
    # 6 miniature topping vessels along back shelf & counter
    # 1. Matcha tin
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, -0.40, 0.64, -0.18, 0.075, 0.10), MATCHA, spec=0.35)
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, -0.40, 0.75, -0.18, 0.078, 0.02), BRASS, spec=0.65)
    # 2. Strawberry jam jar
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, -0.20, 0.63, -0.18, 0.07, 0.09), BERRY, spec=0.6, glass=0.35)
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, -0.20, 0.73, -0.18, 0.072, 0.022), BLUSH, spec=0.3)
    # 3. Cream piping bag
    s.add(lambda x, y, z: sd_cone_y(x, y, z, 0.0, 0.54, -0.18, 0.02, 0.09, 0.26), CREAM, spec=0.35)
    # 4. Caramel pitcher
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, 0.20, 0.65, -0.18, 0.075, 0.11), OAK_MID, spec=0.55)
    # 5. Mint herb pot
    s.add(lambda x, y, z: sd_cone_y(x, y, z, 0.40, 0.54, -0.18, 0.055, 0.075, 0.11), BRICK, spec=0.2)
    s.add(lambda x, y, z: sd_sphere(x, y, z, 0.40, 0.71, -0.18, 0.08), MATCHA, spec=0.25)
    # 6. Edible gold leaf vial front-right + cake test stand center
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, 0.34, 0.60, 0.18, 0.045, 0.065), GOLD_BRIGHT, spec=0.8, emit=(0.18, 0.12, 0.02))
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, -0.04, 0.57, 0.15, 0.16, 0.03), MARBLE, spec=0.5)
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, -0.04, 0.66, 0.15, 0.12, 0.07), BLUSH, spec=0.35)
    s.add(lambda x, y, z: sd_sphere(x, y, z, -0.04, 0.75, 0.15, 0.04), BERRY, spec=0.5)
    return render_sdf(s, ortho_scale=1.10, cam_y_offset=0.44)


def build_prop_trophy_wall():
    """冠军奖杯荣誉墙：原木壁挂陈列架 + 射灯 + 迷你金杯"""
    s = SceneBuilder()
    # Wall oak backing & shelves
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.52, -0.06, 0.60, 0.42, 0.04, 0.02), OAK_MID, spec=0.22)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.24, 0.08, 0.58, 0.03, 0.14, 0.015), OAK_LIGHT, spec=0.28)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.56, 0.08, 0.58, 0.03, 0.14, 0.015), OAK_LIGHT, spec=0.28)
    # Top warm spotlights
    for lx in (-0.36, 0.0, 0.36):
        s.add(lambda x, y, z, lx=lx: sd_cone_y(x, y, z, lx, 0.88, 0.08, 0.06, 0.025, 0.08), BRASS, spec=0.7)
        s.add(lambda x, y, z, lx=lx: sd_sphere(x, y, z, lx, 0.87, 0.08, 0.035), (1.0, 0.94, 0.72), emit=(0.8, 0.65, 0.25))
    # 3 golden trophies on upper shelf + 2 on lower shelf
    for tx, ty in ((-0.34, 0.66), (0.0, 0.68), (0.34, 0.66), (-0.22, 0.34), (0.22, 0.34)):
        s.add(lambda x, y, z, tx=tx, ty=ty: sd_cylinder_y(x, y, z, tx, ty - 0.05, 0.09, 0.055, 0.02), OAK_DARK, spec=0.3)
        s.add(lambda x, y, z, tx=tx, ty=ty: sd_cone_y(x, y, z, tx, ty - 0.03, 0.09, 0.03, 0.075, 0.14), GOLD_BRIGHT, spec=0.85, shininess=80)
        s.add(lambda x, y, z, tx=tx, ty=ty: sd_sphere(x, y, z, tx, ty + 0.12, 0.09, 0.04), GOLD_BRIGHT, spec=0.85, shininess=80)
    return render_sdf(s, ortho_scale=1.10, cam_y_offset=0.52)


def build_prop_display_case():
    """曲面玻璃甜品展示柜：蜂蜜原木柜底 + 黄铜框曲面玻璃罩 + 两层精致小甜品"""
    s = SceneBuilder()
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.22, 0, 0.64, 0.22, 0.38, 0.04), OAK_MID, spec=0.22)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.22, 0.37, 0.56, 0.16, 0.02, 0.015), CREAM_WARM, spec=0.25)
    # Interior marble floor & brass mid shelf
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.45, 0, 0.62, 0.025, 0.36, 0.015), MARBLE, spec=0.45)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.65, -0.02, 0.56, 0.015, 0.26, 0.008), GLASS_WARM, spec=0.65)
    # Mini desserts inside
    for dx, dc in ((-0.36, BLUSH), (-0.12, CREAM), (0.12, PEACH), (0.36, BERRY)):
        s.add(lambda x, y, z, dx=dx: sd_cylinder_y(x, y, z, dx, 0.52, 0.06, 0.075, 0.05), dc, spec=0.4)
        s.add(lambda x, y, z, dx=dx: sd_ellipsoid(x, y, z, dx, 0.71, -0.04, 0.07, 0.045, 0.06), (0.86, 0.58, 0.26), spec=0.35)
    # Brass corner pillars + translucent glass dome hood
    for lx in (-0.60, 0.60):
        s.add(lambda x, y, z, lx=lx: sd_round_box(x, y, z, lx, 0.66, 0, 0.025, 0.22, 0.34, 0.01), BRASS, spec=0.7)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.67, 0, 0.59, 0.21, 0.34, 0.07), GLASS_COOL, spec=0.88, shininess=96, glass=0.72)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.89, -0.02, 0.62, 0.02, 0.32, 0.01), BRASS, spec=0.7)
    return render_sdf(s, ortho_scale=1.16, cam_y_offset=0.46)


def build_prop_cashier():
    """实木收银台：奶油橡木柜台 + 复古黄铜收银机 + 呼叫小铜铃"""
    s = SceneBuilder()
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.25, 0, 0.56, 0.25, 0.38, 0.04), CREAM_WARM, spec=0.22)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.52, 0, 0.60, 0.04, 0.42, 0.025), OAK_LIGHT, spec=0.28)
    # Vintage brass cash register
    s.add(lambda x, y, z: sd_round_box(x, y, z, -0.10, 0.65, -0.02, 0.20, 0.10, 0.17, 0.03), BRASS, spec=0.72, shininess=64)
    s.add(lambda x, y, z: sd_round_box(x, y, z, -0.10, 0.80, -0.08, 0.16, 0.09, 0.09, 0.025), GOLD_BRIGHT, spec=0.75, shininess=72)
    s.add(lambda x, y, z: sd_round_box(x, y, z, -0.10, 0.82, 0.01, 0.11, 0.045, 0.015, 0.008), CREAM, spec=0.3)
    # Counter bell on right
    s.add(lambda x, y, z: sd_ellipsoid(x, y, z, 0.28, 0.59, 0.10, 0.075, 0.055, 0.075), GOLD_BRIGHT, spec=0.85, shininess=84)
    return render_sdf(s, ortho_scale=1.08, cam_y_offset=0.46)


def build_prop_booth_table():
    """奶油法式双人卡座：大理石圆桌 + 两把粉红软垫原木椅 + 小花瓶"""
    s = SceneBuilder()
    # Center round bistro table
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, 0, 0.04, 0, 0.18, 0.03), DARK_IRON, spec=0.5)
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, 0, 0.26, 0, 0.04, 0.22), DARK_IRON, spec=0.5)
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, 0, 0.48, 0, 0.34, 0.032), MARBLE, spec=0.50, shininess=56)
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, 0, 0.47, 0, 0.355, 0.015), BRASS, spec=0.70)
    # Tiny bud vase & rose on center of table
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, 0, 0.57, 0, 0.035, 0.06), CREAM, spec=0.45)
    s.add(lambda x, y, z: sd_sphere(x, y, z, 0, 0.65, 0, 0.045), BLUSH, spec=0.35)
    # Two chairs left & right
    for side in (-1.0, 1.0):
        cx = side * 0.52
        for lx in (-0.11, 0.11):
            for lz in (-0.11, 0.11):
                s.add(lambda x, y, z, cx=cx, lx=lx, lz=lz: sd_cylinder_y(x, y, z, cx + lx, 0.15, lz, 0.022, 0.15), OAK_DARK, spec=0.2)
        s.add(lambda x, y, z, cx=cx: sd_round_box(x, y, z, cx, 0.31, 0, 0.16, 0.035, 0.16, 0.02), BLUSH, spec=0.25)
        s.add(lambda x, y, z, cx=cx, side=side: sd_round_box(x, y, z, cx + side * 0.14, 0.50, 0, 0.03, 0.19, 0.15, 0.02), OAK_MID, spec=0.25)
    return render_sdf(s, ortho_scale=1.18, cam_y_offset=0.34)


def build_prop_bookshelf():
    """慢享原木书架：三层蜂蜜原木书柜 + 彩色精装书 + 小盆栽"""
    s = SceneBuilder()
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.55, -0.14, 0.48, 0.54, 0.04, 0.02), OAK_DARK, spec=0.2)
    for lx in (-0.46, 0.46):
        s.add(lambda x, y, z, lx=lx: sd_round_box(x, y, z, lx, 0.55, 0, 0.04, 0.54, 0.18, 0.02), OAK_MID, spec=0.24)
    for sy in (0.08, 0.40, 0.72, 1.05):
        s.add(lambda x, y, z, sy=sy: sd_round_box(x, y, z, 0, sy, 0, 0.48, 0.03, 0.18, 0.015), OAK_LIGHT, spec=0.28)
    # Row of colorful books on shelf 1 & 2
    book_cols = [BLUSH, PASTEL_BLUE, CREAM, BERRY, MATCHA, LAVENDER, PEACH]
    for i, bc in enumerate(book_cols):
        bx = -0.34 + i * 0.11
        s.add(lambda x, y, z, bx=bx: sd_round_box(x, y, z, bx, 0.23, 0.02, 0.042, 0.12, 0.11, 0.01), bc, spec=0.25)
    for i, bc in enumerate(book_cols[:5]):
        bx = -0.32 + i * 0.115
        s.add(lambda x, y, z, bx=bx: sd_round_box(x, y, z, bx, 0.55, 0.02, 0.044, 0.11, 0.11, 0.01), bc, spec=0.25)
    # Potted plant on top-right
    s.add(lambda x, y, z: sd_cone_y(x, y, z, 0.24, 0.75, 0.02, 0.06, 0.08, 0.11), BRICK, spec=0.22)
    s.add(lambda x, y, z: sd_sphere(x, y, z, 0.24, 0.92, 0.02, 0.095), MATCHA, spec=0.25)
    return render_sdf(s, ortho_scale=1.18, cam_y_offset=0.55)


def build_prop_parasol_table():
    """露天条纹遮阳座：奶油蜜桃阳伞 + 法式小圆桌"""
    s = SceneBuilder()
    # Table base & top
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, 0, 0.04, 0, 0.20, 0.03), DARK_IRON, spec=0.5)
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, 0, 0.44, 0, 0.34, 0.03), CREAM, spec=0.45)
    # Parasol pole
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, 0, 0.62, 0, 0.032, 0.58), OAK_LIGHT, spec=0.28)
    # Striped sun umbrella canopy (alternating cream & peach cones)
    s.add(lambda x, y, z: sd_cone_y(x, y, z, 0, 0.96, 0, 0.62, 0.06, 0.26), PEACH, spec=0.25)
    s.add(lambda x, y, z: sd_cone_y(x, y, z, 0, 1.02, 0, 0.44, 0.05, 0.20), CREAM, spec=0.25)
    s.add(lambda x, y, z: sd_sphere(x, y, z, 0, 1.24, 0, 0.045), BRASS, spec=0.75)
    return render_sdf(s, ortho_scale=1.22, cam_y_offset=0.60)


def build_prop_chalkboard():
    """门外黑板立牌：折叠原木三角画架 + 磨砂黑板 + 彩色小蛋糕图案"""
    s = SceneBuilder()
    # Wooden A-frame front board
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.46, 0.06, 0.34, 0.40, 0.035, 0.02), OAK_MID, spec=0.24)
    # Back support leg
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.42, -0.18, 0.28, 0.36, 0.03, 0.02), OAK_DARK, spec=0.2)
    # Dark slate chalkboard panel
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.48, 0.085, 0.28, 0.33, 0.02, 0.01), SLATE_BOARD, spec=0.14)
    # Cute chalk pastel cupcake relief doodle on board (zero text!)
    s.add(lambda x, y, z: sd_cone_y(x, y, z, 0, 0.36, 0.11, 0.07, 0.10, 0.12), PEACH, spec=0.2)
    s.add(lambda x, y, z: sd_ellipsoid(x, y, z, 0, 0.51, 0.11, 0.11, 0.075, 0.03), CREAM, spec=0.25)
    s.add(lambda x, y, z: sd_sphere(x, y, z, 0, 0.60, 0.11, 0.04), BERRY, spec=0.4)
    return render_sdf(s, ortho_scale=1.02, cam_y_offset=0.45)


def build_prop_cardboard_box():
    """盘面 1 级障碍物：牛皮纸封胶快递箱"""
    s = SceneBuilder()
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.34, 0, 0.40, 0.33, 0.40, 0.035), CARDBOARD, spec=0.14)
    # Packing tape strips crossing top & down sides
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.675, 0, 0.41, 0.015, 0.08, 0.008), TAPE_CREAM, spec=0.35)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0, 0.56, 0.405, 0.08, 0.11, 0.012, 0.006), TAPE_CREAM, spec=0.35)
    # Cute pink heart fragile sticker
    s.add(lambda x, y, z: sd_sphere(x, y, z, 0.18, 0.32, 0.405, 0.055), BLUSH, spec=0.30)
    return render_sdf(s, ortho_scale=0.98, cam_y_offset=0.36)


def build_prop_shiba():
    """独立精建小柴犬与圆垫：乖巧趴在奶油圆垫上的赤柴犬"""
    s = SceneBuilder()
    # Soft round woven cushion
    s.add(lambda x, y, z: sd_ellipsoid(x, y, z, 0, 0.09, 0, 0.48, 0.10, 0.46), BLUSH, spec=0.18)
    s.add(lambda x, y, z: sd_ellipsoid(x, y, z, 0, 0.12, 0, 0.39, 0.08, 0.37), CREAM, spec=0.18)
    # Chubby Shiba Inu body curled on cushion
    s.add(lambda x, y, z: sd_ellipsoid(x, y, z, -0.04, 0.27, -0.02, 0.25, 0.16, 0.20), SHIBA_TAN, spec=0.22, smooth=0.04)
    # Cream chest & paws tucked in front
    s.add(lambda x, y, z: sd_ellipsoid(x, y, z, 0.16, 0.22, 0.12, 0.12, 0.08, 0.10), SHIBA_CREAM, spec=0.22, smooth=0.03)
    s.add(lambda x, y, z: sd_ellipsoid(x, y, z, 0.25, 0.17, 0.18, 0.075, 0.045, 0.055), SHIBA_CREAM, spec=0.2)
    s.add(lambda x, y, z: sd_ellipsoid(x, y, z, 0.10, 0.17, 0.24, 0.075, 0.045, 0.055), SHIBA_CREAM, spec=0.2)
    # Round head + cream cheeks + dark cute nose & eyes
    s.add(lambda x, y, z: sd_ellipsoid(x, y, z, 0.16, 0.42, 0.12, 0.17, 0.15, 0.16), SHIBA_TAN, spec=0.24, smooth=0.04)
    s.add(lambda x, y, z: sd_ellipsoid(x, y, z, 0.22, 0.38, 0.20, 0.12, 0.085, 0.10), SHIBA_CREAM, spec=0.22, smooth=0.03)
    s.add(lambda x, y, z: sd_sphere(x, y, z, 0.30, 0.40, 0.26, 0.032), DARK_IRON, spec=0.8, shininess=80)
    # Two shiny eyes
    s.add(lambda x, y, z: sd_sphere(x, y, z, 0.27, 0.46, 0.18, 0.024), DARK_IRON, spec=0.9, shininess=96)
    s.add(lambda x, y, z: sd_sphere(x, y, z, 0.19, 0.46, 0.26, 0.024), DARK_IRON, spec=0.9, shininess=96)
    # Pointy Shiba ears
    s.add(lambda x, y, z: sd_cone_y(x, y, z, 0.06, 0.51, 0.04, 0.06, 0.015, 0.13), SHIBA_TAN, spec=0.2)
    s.add(lambda x, y, z: sd_cone_y(x, y, z, 0.20, 0.51, -0.02, 0.06, 0.015, 0.13), SHIBA_TAN, spec=0.2)
    # Cute curled fluffy tail
    s.add(lambda x, y, z: sd_ellipsoid(x, y, z, -0.28, 0.36, -0.10, 0.10, 0.11, 0.08), SHIBA_TAN, spec=0.22, smooth=0.03)
    s.add(lambda x, y, z: sd_sphere(x, y, z, -0.26, 0.42, -0.06, 0.06), SHIBA_CREAM, spec=0.2)
    # Red collar
    s.add(lambda x, y, z: sd_ellipsoid(x, y, z, 0.13, 0.31, 0.08, 0.14, 0.035, 0.13), BERRY, spec=0.4)
    return render_sdf(s, ortho_scale=0.95, cam_y_offset=0.28)


def build_prop_plate_states():
    """盘子进食阶段贴图：吃掉一半 + 空盘配餐巾，用于活人顾客真实分口进食视觉递减"""
    # Half-eaten dessert on porcelain plate
    s_half = SceneBuilder()
    s_half.add(lambda x, y, z: sd_cylinder_y(x, y, z, 0, 0.05, 0, 0.42, 0.035), MARBLE, spec=0.55, shininess=64)
    s_half.add(lambda x, y, z: sd_cylinder_y(x, y, z, -0.08, 0.14, -0.04, 0.16, 0.08), BLUSH, spec=0.35)
    s_half.add(lambda x, y, z: sd_sphere(x, y, z, 0.10, 0.10, 0.10, 0.045), CREAM, spec=0.3)
    s_half.add(lambda x, y, z: sd_capsule(x, y, z, 0.12, 0.09, 0.18, 0.34, 0.11, 0.28, 0.022), CHROME, spec=0.8)
    img_half = render_sdf(s_half, size=192, ortho_scale=0.85, cam_y_offset=0.14)

    # Empty clean plate with folded blush napkin & spoon
    s_empty = SceneBuilder()
    s_empty.add(lambda x, y, z: sd_cylinder_y(x, y, z, 0, 0.05, 0, 0.42, 0.035), MARBLE, spec=0.55, shininess=64)
    s_empty.add(lambda x, y, z: sd_round_box(x, y, z, -0.10, 0.09, 0.02, 0.16, 0.025, 0.14, 0.015), BLUSH, spec=0.2)
    s_empty.add(lambda x, y, z: sd_capsule(x, y, z, 0.08, 0.09, -0.14, 0.26, 0.10, 0.18, 0.022), BRASS, spec=0.8)
    img_empty = render_sdf(s_empty, size=192, ortho_scale=0.85, cam_y_offset=0.14)
    return img_half, img_empty


def main():
    t0 = time.time()
    jobs = [
        ("mach_oven", build_mach_oven),
        ("mach_coffee", build_mach_coffee),
        ("mach_fruit", build_mach_fruit),
        ("mach_gift", build_mach_gift),
        ("prop_fridge", build_prop_fridge),
        ("prop_trash_closed", lambda: build_prop_trash(False)),
        ("prop_trash_open", lambda: build_prop_trash(True)),
        ("prop_rd_table", build_prop_rd_table),
        ("prop_trophy_wall", build_prop_trophy_wall),
        ("prop_display_case", build_prop_display_case),
        ("prop_cashier", build_prop_cashier),
        ("prop_booth_table", build_prop_booth_table),
        ("prop_bookshelf", build_prop_bookshelf),
        ("prop_parasol_table", build_prop_parasol_table),
        ("prop_chalkboard", build_prop_chalkboard),
        ("prop_cardboard_box", build_prop_cardboard_box),
        ("prop_shiba", build_prop_shiba),
    ]
    for name, fn in jobs:
        ts = time.time()
        img = fn()
        out_path = os.path.join(OUT_DIR, f"{name}.png")
        img.save(out_path, "PNG", optimize=True)
        print(f"Rendered 3D {name}.png ({img.size[0]}x{img.size[1]}) in {time.time() - ts:.2f}s")

    half, empty = build_prop_plate_states()
    half.save(os.path.join(OUT_DIR, "prop_plate_half.png"), "PNG", optimize=True)
    empty.save(os.path.join(OUT_DIR, "prop_plate_empty.png"), "PNG", optimize=True)
    print(f"All 19 true-3D isometric props finished in {time.time() - t0:.2f}s!")


if __name__ == "__main__":
    main()
