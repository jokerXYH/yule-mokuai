#!/usr/bin/env python3
"""
《跃门突击》真 3D 胶囊火柴人 & 立体道具 SDF 光线步进 PBR 建模器。
采用 NumPy 向量化球体步进 + 2x 超采样抗锯齿 + 工作室主光/轮廓边缘光/3D 环境光遮蔽 (AO)，
塑造经典 3D 粘土/涂装胶囊火柴人质感（圆润胶囊四肢、饱满球头、清晰高光与剪影），
同步输出至 web/assets/ 与 android/app/src/main/res/drawable-nodpi/，并生成预览总览图。
"""

import math
import os
import time
import numpy as np
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
WEB_OUT = os.path.join(ROOT, "web", "assets")
ANDROID_OUT = os.path.join(ROOT, "android", "app", "src", "main", "res", "drawable-nodpi")
SHEET_OUT = os.path.join(ROOT, "art", "gate_contact_sheet.png")
os.makedirs(WEB_OUT, exist_ok=True)
os.makedirs(ANDROID_OUT, exist_ok=True)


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


def sd_capsule(px, py, pz, ax, ay, az, bx, by, bz, r):
    pax, pay, paz = px - ax, py - ay, pz - az
    bax, bay, baz = bx - ax, by - ay, bz - az
    denom = bax * bax + bay * bay + baz * baz + 1e-12
    h = np.clip((pax * bax + pay * bay + paz * baz) / denom, 0.0, 1.0)
    return length3(pax - bax * h, pay - bay * h, paz - baz * h) - r


def sd_tapered_capsule(px, py, pz, ax, ay, az, bx, by, bz, ra, rb):
    pax, pay, paz = px - ax, py - ay, pz - az
    bax, bay, baz = bx - ax, by - ay, bz - az
    denom = bax * bax + bay * bay + baz * baz + 1e-12
    h = np.clip((pax * bax + pay * bay + paz * baz) / denom, 0.0, 1.0)
    r = ra * (1.0 - h) + rb * h
    return length3(pax - bax * h, pay - bay * h, paz - baz * h) - r


def sd_round_box(px, py, pz, cx, cy, cz, bx, by, bz, r=0.025):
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


def sd_cylinder_z(px, py, pz, cx, cy, cz, radius, half_len, r=0.015):
    return sd_cylinder_y(px, pz, py, cx, cz, cy, radius, half_len, r)


def sd_torus_y(px, py, pz, cx, cy, cz, R, r):
    q = np.sqrt((px - cx) ** 2 + (pz - cz) ** 2 + 1e-12) - R
    return np.sqrt(q * q + (py - cy) ** 2 + 1e-12) - r


def op_smooth_union(d1, d2, k=0.045):
    h = np.clip(0.5 + 0.5 * (d2 - d1) / k, 0.0, 1.0)
    return d2 * (1.0 - h) + d1 * h - k * h * (1.0 - h)


class SceneBuilder:
    def __init__(self):
        self.ops = []

    def add(self, fn, color, spec=0.42, shininess=36.0, emit=(0.0, 0.0, 0.0), rim=0.35, smooth=0.0):
        self.ops.append(("add", fn, color, spec, shininess, emit, rim, smooth))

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
        shin = np.full_like(px, 32.0, dtype=np.float32)
        emit = np.zeros(px.shape + (3,), dtype=np.float32)
        rim = np.zeros_like(px, dtype=np.float32)

        for kind, fn, c, sp, sh, em, rm, _sm in self.ops:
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
            rim = np.where(mask, rm, rim)
        return col, spec, shin, emit, rim


# ---------- Palette: Rich Saturated 3D Glossy Vinyl Stickman ----------
BLUE_STICK   = (0.04, 0.34, 0.96)
BLUE_LIGHT   = (0.10, 0.48, 1.00)
BLUE_DARK    = (0.02, 0.15, 0.50)
RED_STICK    = (0.88, 0.06, 0.09)
RED_BRIGHT   = (0.96, 0.11, 0.12)
CRIMSON_DEEP = (0.56, 0.03, 0.10)
PLUM_ARMOR   = (0.16, 0.09, 0.22)
BOSS_BODY    = (0.72, 0.04, 0.08)
BOSS_DARK    = (0.09, 0.09, 0.13)
GOLD_METAL   = (0.94, 0.62, 0.08)
BRASS_DARK   = (0.52, 0.30, 0.05)
STEEL_LIGHT  = (0.54, 0.60, 0.68)
STEEL_MID    = (0.26, 0.31, 0.38)
GUN_METAL    = (0.11, 0.14, 0.19)
CYAN_GLOW    = (0.12, 0.88, 1.00)
AMBER_GLOW   = (1.00, 0.66, 0.08)
CRIMSON_GLOW = (1.00, 0.16, 0.10)
WHITE_ACCENT = (0.86, 0.91, 0.98)


def render_sdf(scene: SceneBuilder, size=256, ortho_scale=1.18, cam_y=0.68,
               yaw_deg=12.0, pitch_deg=18.0, key_vec=(-0.22, 0.82, 0.52),
               rim_tint=(0.75, 0.90, 1.0), ss=2):
    """Vectorized 3D SDF sphere-tracing PBR renderer tailored for crisp glossy 3D stickmen."""
    res = size * ss
    u = np.linspace(-1.0, 1.0, res, dtype=np.float32) * ortho_scale
    v = np.linspace(1.0, -1.0, res, dtype=np.float32) * ortho_scale
    uu, vv = np.meshgrid(u, v)

    yaw = math.radians(yaw_deg)
    pitch = math.radians(pitch_deg)
    fwd = np.array([
        -math.cos(pitch) * math.sin(yaw),
        -math.sin(pitch),
        -math.cos(pitch) * math.cos(yaw)
    ], dtype=np.float32)
    world_up = np.array([0.0, 1.0, 0.0], dtype=np.float32)
    right = np.cross(fwd, world_up)
    if np.linalg.norm(right) < 1e-5:
        right = np.array([1.0, 0.0, 0.0], dtype=np.float32)
    else:
        right /= np.linalg.norm(right)
    up = np.cross(right, fwd)
    up /= np.linalg.norm(up)

    cam_dist = 4.6
    ro_x = -fwd[0] * cam_dist + right[0] * uu + up[0] * vv
    ro_y = -fwd[1] * cam_dist + right[1] * uu + up[1] * vv + cam_y
    ro_z = -fwd[2] * cam_dist + right[2] * uu + up[2] * vv
    rd_x, rd_y, rd_z = float(fwd[0]), float(fwd[1]), float(fwd[2])

    t = np.zeros_like(uu, dtype=np.float32)
    hit = np.zeros(uu.shape, dtype=bool)
    active = np.ones(uu.shape, dtype=bool)

    for _ in range(56):
        if not np.any(active):
            break
        px = ro_x[active] + rd_x * t[active]
        py = ro_y[active] + rd_y * t[active]
        pz = ro_z[active] + rd_z * t[active]
        d = scene.eval_dist(px, py, pz)
        t_act = t[active] + d * 0.90
        is_hit = d < 0.0020
        is_far = t_act > 9.5

        idx = np.flatnonzero(active)
        t.flat[idx] = t_act
        hit.flat[idx[is_hit]] = True
        active.flat[idx[is_hit | is_far]] = False

    rgba = np.zeros((res, res, 4), dtype=np.float32)

    if np.any(hit):
        hx = ro_x[hit] + rd_x * t[hit]
        hy = ro_y[hit] + rd_y * t[hit]
        hz = ro_z[hit] + rd_z * t[hit]

        eps = 0.0032
        nx = scene.eval_dist(hx + eps, hy, hz) - scene.eval_dist(hx - eps, hy, hz)
        ny = scene.eval_dist(hx, hy + eps, hz) - scene.eval_dist(hx, hy - eps, hz)
        nz = scene.eval_dist(hx, hy, hz + eps) - scene.eval_dist(hx, hy, hz - eps)
        nlen = length3(nx, ny, nz)
        nx, ny, nz = nx / nlen, ny / nlen, nz / nlen

        col, spec_k, shin, emit, rim_k = scene.eval_mat(hx, hy, hz)

        # Transform light slightly relative to camera so back-facing trooper is also brightly studio-lit!
        key = np.array(key_vec, dtype=np.float32)
        key /= np.linalg.norm(key)
        fill = np.array([-key[0] * 0.85, 0.35, key[2] * 0.65], dtype=np.float32)
        fill /= np.linalg.norm(fill)

        # Soft 3D self-shadow
        shadow = np.ones_like(hx, dtype=np.float32)
        for st in (0.07, 0.16, 0.30):
            ds = scene.eval_dist(hx + key[0] * st, hy + key[1] * st, hz + key[2] * st)
            shadow = np.minimum(shadow, np.clip(ds / (st * 0.48) + 0.25, 0.36, 1.0))

        # 3D Ambient Occlusion (gives joint crevices clean 3D depth)
        ao = np.ones_like(hx, dtype=np.float32)
        for i, dist_ao in enumerate((0.045, 0.11, 0.22)):
            da = scene.eval_dist(hx + nx * dist_ao, hy + ny * dist_ao, hz + nz * dist_ao)
            ao -= (0.48 / (i + 1)) * np.clip((dist_ao - da) / dist_ao, 0.0, 1.0)
        ao = np.clip(ao, 0.36, 1.0)

        wrap = np.clip((nx * key[0] + ny * key[1] + nz * key[2] + 0.22) / 1.22, 0.0, 1.0)
        ndotfill = np.clip(nx * fill[0] + ny * fill[1] + nz * fill[2], 0.0, 1.0)
        sky_hemi = np.clip(ny * 0.5 + 0.5, 0.0, 1.0)

        # Blinn-Phong crisp glossy toy specular (tight bright catchlight, doesn't wash out albedo)
        vx, vy, vz = -rd_x, -rd_y, -rd_z
        hx_v, hy_v, hz_v = key[0] + vx, key[1] + vy, key[2] + vz
        hlen = math.sqrt(hx_v * hx_v + hy_v * hy_v + hz_v * hz_v)
        hx_v, hy_v, hz_v = hx_v / hlen, hy_v / hlen, hz_v / hlen
        ndoth = np.clip(nx * hx_v + ny * hy_v + nz * hz_v, 0.0, 1.0)
        spec_term = (ndoth ** (shin * 1.45)) * (spec_k * 1.15) * (0.35 + 0.65 * shadow)
        sheen = (ndoth ** 12.0) * (spec_k * 0.14)

        # Subtle crisp Fresnel rim colored by material + rim_tint so silhouettes pop without turning pastel
        ndotv = np.clip(nx * vx + ny * vy + nz * vz, 0.0, 1.0)
        fresnel = ((1.0 - ndotv) ** 3.1) * (rim_k * 0.72)

        key_c = np.array([1.18, 1.14, 1.10], dtype=np.float32)
        amb_sky = np.array([0.22, 0.26, 0.34], dtype=np.float32)
        amb_gnd = np.array([0.09, 0.10, 0.16], dtype=np.float32)
        fill_c = np.array([0.16, 0.20, 0.28], dtype=np.float32)

        lit = np.zeros((hx.shape[0], 3), dtype=np.float32)
        for ch in range(3):
            amb = (amb_sky[ch] * sky_hemi + amb_gnd[ch] * (1.0 - sky_hemi)) * ao
            diff = wrap * key_c[ch] * (0.28 + 0.72 * shadow) + ndotfill * fill_c[ch] * ao
            lit[:, ch] = (
                col[:, ch] * (amb + diff * 1.05)
                + (spec_term + sheen) * key_c[ch]
                + fresnel * (rim_tint[ch] * 0.45 + col[:, ch] * 0.55)
                + emit[:, ch] * 0.85
            )

        # Clean ACES-like filmic tone map preserving deep saturated reds/blues & crisp white highlights
        lit = np.clip(lit, 0.0, 4.0)
        lit = (lit * (2.51 * lit + 0.03)) / (lit * (2.43 * lit + 0.59) + 0.14)
        lit = np.clip(lit, 0.0, 1.0)
        lit = lit ** (1.0 / 2.15)

        rgba[hit, 0:3] = lit
        rgba[hit, 3] = 1.0

    # 2x2 box downsample for silky anti-aliasing
    if ss > 1:
        rgba = rgba.reshape(size, ss, size, ss, 4).mean(axis=(1, 3))
    img = Image.fromarray((np.clip(rgba, 0.0, 1.0) * 255.0).astype(np.uint8))
    return img


# ---------- 1. 守桥蓝火柴人 (3D Cobalt-Blue Capsule Stickman Defender) ----------
def build_trooper():
    s = SceneBuilder()
    sm = 0.055
    # Grounded wide-stance stationary defense legs (facing -Z toward bridge horizon; camera is behind at -Z? Wait: yaw=165 puts camera at -Z looking +Z, so gun points +Z!)
    # Let's define character facing +Z (forward), and place camera at (yaw=166°, pitch=20°) looking from behind-right!
    # Left leg (planted left-back)
    s.add(lambda x, y, z: sd_capsule(x, y, z, -0.14, 0.58, -0.02, -0.22, 0.30, -0.10, 0.088), BLUE_STICK, 0.48, 38, rim=0.45, smooth=sm)
    s.add(lambda x, y, z: sd_capsule(x, y, z, -0.22, 0.30, -0.10, -0.24, 0.08, -0.14, 0.082), BLUE_STICK, 0.48, 38, rim=0.45, smooth=sm)
    s.add(lambda x, y, z: sd_ellipsoid(x, y, z, -0.24, 0.07, -0.08, 0.095, 0.065, 0.13), BLUE_DARK, 0.40, 32, rim=0.35, smooth=0.02)
    # Right leg (planted forward-right for firing brace)
    s.add(lambda x, y, z: sd_capsule(x, y, z, 0.14, 0.58, 0.02, 0.22, 0.31, 0.12, 0.088), BLUE_STICK, 0.48, 38, rim=0.45, smooth=sm)
    s.add(lambda x, y, z: sd_capsule(x, y, z, 0.22, 0.31, 0.12, 0.23, 0.08, 0.16, 0.082), BLUE_STICK, 0.48, 38, rim=0.45, smooth=sm)
    s.add(lambda x, y, z: sd_ellipsoid(x, y, z, 0.23, 0.07, 0.22, 0.095, 0.065, 0.13), BLUE_DARK, 0.40, 32, rim=0.35, smooth=0.02)

    # Torso (clean athletic capsule leaning slightly forward into shot)
    s.add(lambda x, y, z: sd_tapered_capsule(x, y, z, 0.0, 0.56, -0.02, 0.0, 1.06, 0.06, 0.145, 0.175), BLUE_STICK, 0.50, 42, rim=0.48, smooth=sm)
    # Neck + iconic plump 3D spherical stickman head
    s.add(lambda x, y, z: sd_capsule(x, y, z, 0.0, 1.06, 0.06, 0.0, 1.18, 0.08, 0.075), BLUE_STICK, 0.48, 40, rim=0.42, smooth=0.04)
    s.add(lambda x, y, z: sd_sphere(x, y, z, 0.0, 1.38, 0.10, 0.245), BLUE_LIGHT, 0.62, 54, rim=0.58, smooth=0.02)
    # Subtle tactical headband/visor band around head (reads great from behind!)
    s.add(lambda x, y, z: sd_torus_y(x, y, z, 0.0, 1.41, 0.10, 0.232, 0.036), WHITE_ACCENT, 0.55, 48, emit=(0.06, 0.16, 0.22), rim=0.45)

    # Arms cradling rifle toward +Z on viewer's right (-X side when viewed from -Z)
    # Viewer-right arm (-X, trigger hand)
    s.add(lambda x, y, z: sd_capsule(x, y, z, -0.18, 1.00, 0.04, -0.32, 0.87, 0.22, 0.074), BLUE_STICK, 0.48, 38, rim=0.45, smooth=sm)
    s.add(lambda x, y, z: sd_capsule(x, y, z, -0.32, 0.87, 0.22, -0.24, 0.86, 0.44, 0.068), BLUE_STICK, 0.48, 38, rim=0.45, smooth=sm)
    # Viewer-left arm (+X, supporting foregrip)
    s.add(lambda x, y, z: sd_capsule(x, y, z, 0.18, 1.00, 0.04, 0.20, 0.88, 0.30, 0.074), BLUE_STICK, 0.48, 38, rim=0.45, smooth=sm)
    s.add(lambda x, y, z: sd_capsule(x, y, z, 0.20, 0.88, 0.30, -0.14, 0.87, 0.56, 0.068), BLUE_STICK, 0.48, 38, rim=0.45, smooth=sm)

    # Chunky blaster rifle clearly protruding forward-right toward the enemy bridgehead!
    s.add(lambda x, y, z: sd_round_box(x, y, z, -0.25, 0.90, 0.48, 0.072, 0.095, 0.32, 0.024), GUN_METAL, 0.58, 52, rim=0.45)
    s.add(lambda x, y, z: sd_cylinder_z(x, y, z, -0.25, 0.92, 0.82, 0.052, 0.20, 0.014), STEEL_LIGHT, 0.70, 64, rim=0.55)
    # Glowing cyan plasma muzzle & top energy rail
    s.add(lambda x, y, z: sd_cylinder_z(x, y, z, -0.25, 0.92, 1.02, 0.060, 0.055, 0.016), CYAN_GLOW, 0.30, 20, emit=(0.35, 1.00, 1.25), rim=0.65)
    s.add(lambda x, y, z: sd_round_box(x, y, z, -0.25, 0.99, 0.50, 0.036, 0.025, 0.22, 0.01), CYAN_GLOW, 0.30, 20, emit=(0.24, 0.88, 1.15), rim=0.55)
    return s


# ---------- 2. 冲锋红火柴人 (3D Crimson-Red Capsule Stickman Runner) ----------
def build_grunt():
    s = SceneBuilder()
    sm = 0.055
    # Energetic forward-sprinting pose facing +Z (toward camera!)
    # Left leg striding forward toward +Z
    s.add(lambda x, y, z: sd_capsule(x, y, z, -0.11, 0.58, 0.02, -0.16, 0.32, 0.24, 0.082), RED_STICK, 0.52, 42, rim=0.50, smooth=sm)
    s.add(lambda x, y, z: sd_capsule(x, y, z, -0.16, 0.32, 0.24, -0.15, 0.08, 0.14, 0.075), RED_STICK, 0.52, 42, rim=0.50, smooth=sm)
    s.add(lambda x, y, z: sd_sphere(x, y, z, -0.15, 0.08, 0.19, 0.080), CRIMSON_DEEP, 0.42, 32, rim=0.38, smooth=0.02)
    # Right leg kicking back toward -Z
    s.add(lambda x, y, z: sd_capsule(x, y, z, 0.11, 0.58, -0.02, 0.17, 0.33, -0.22, 0.082), RED_STICK, 0.52, 42, rim=0.50, smooth=sm)
    s.add(lambda x, y, z: sd_capsule(x, y, z, 0.17, 0.33, -0.22, 0.18, 0.14, -0.34, 0.075), RED_STICK, 0.52, 42, rim=0.50, smooth=sm)

    # Torso leaning forward aggressively
    s.add(lambda x, y, z: sd_tapered_capsule(x, y, z, 0.0, 0.56, -0.04, 0.0, 1.04, 0.12, 0.135, 0.162), RED_STICK, 0.54, 44, rim=0.52, smooth=sm)
    # Neck + iconic plump glossy 3D stickman head
    s.add(lambda x, y, z: sd_capsule(x, y, z, 0.0, 1.04, 0.12, 0.0, 1.16, 0.16, 0.070), RED_STICK, 0.50, 40, rim=0.45, smooth=0.04)
    s.add(lambda x, y, z: sd_sphere(x, y, z, 0.0, 1.36, 0.20, 0.245), RED_BRIGHT, 0.65, 56, rim=0.60, smooth=0.02)
    # Sharp expressive angry glowing yellow eyes (tiny & stylized, instant personality!)
    s.add(lambda x, y, z: sd_capsule(x, y, z, -0.04, 1.36, 0.42, -0.11, 1.40, 0.40, 0.026), AMBER_GLOW, 0.2, 16, emit=(0.95, 0.78, 0.20), rim=0.2)
    s.add(lambda x, y, z: sd_capsule(x, y, z, 0.04, 1.36, 0.42, 0.11, 1.40, 0.40, 0.026), AMBER_GLOW, 0.2, 16, emit=(0.95, 0.78, 0.20), rim=0.2)

    # Pumping arms (right arm forward reaching, left arm swinging back)
    s.add(lambda x, y, z: sd_capsule(x, y, z, 0.17, 0.98, 0.10, 0.28, 0.86, 0.28, 0.070), RED_STICK, 0.52, 42, rim=0.50, smooth=sm)
    s.add(lambda x, y, z: sd_capsule(x, y, z, 0.28, 0.86, 0.28, 0.24, 0.96, 0.46, 0.068), RED_BRIGHT, 0.52, 42, rim=0.50, smooth=sm)
    s.add(lambda x, y, z: sd_capsule(x, y, z, -0.17, 0.98, 0.08, -0.30, 0.84, -0.12, 0.070), RED_STICK, 0.52, 42, rim=0.50, smooth=sm)
    s.add(lambda x, y, z: sd_capsule(x, y, z, -0.30, 0.84, -0.12, -0.26, 0.72, -0.28, 0.066), RED_STICK, 0.52, 42, rim=0.50, smooth=sm)
    return s


# ---------- 3. 铁盾重装红火柴人 (3D Heavy Shield Stickman Brute) ----------
def build_brute():
    s = SceneBuilder()
    sm = 0.065
    # Heavy broad-stanced legs
    s.add(lambda x, y, z: sd_capsule(x, y, z, -0.18, 0.58, 0.02, -0.24, 0.28, 0.16, 0.115), CRIMSON_DEEP, 0.48, 38, rim=0.45, smooth=sm)
    s.add(lambda x, y, z: sd_capsule(x, y, z, -0.24, 0.28, 0.16, -0.24, 0.08, 0.12, 0.108), CRIMSON_DEEP, 0.48, 38, rim=0.45, smooth=sm)
    s.add(lambda x, y, z: sd_capsule(x, y, z, 0.18, 0.58, -0.02, 0.25, 0.28, -0.12, 0.115), CRIMSON_DEEP, 0.48, 38, rim=0.45, smooth=sm)
    s.add(lambda x, y, z: sd_capsule(x, y, z, 0.25, 0.28, -0.12, 0.26, 0.08, -0.14, 0.108), CRIMSON_DEEP, 0.48, 38, rim=0.45, smooth=sm)

    # Stocky juggernaut torso + shoulder pads
    s.add(lambda x, y, z: sd_tapered_capsule(x, y, z, 0.0, 0.54, 0.0, 0.0, 1.08, 0.06, 0.20, 0.26), CRIMSON_DEEP, 0.50, 40, rim=0.48, smooth=sm)
    s.add(lambda x, y, z: sd_sphere(x, y, z, -0.28, 1.06, 0.04, 0.145), PLUM_ARMOR, 0.55, 48, rim=0.45, smooth=0.03)
    s.add(lambda x, y, z: sd_sphere(x, y, z, 0.28, 1.06, 0.04, 0.145), PLUM_ARMOR, 0.55, 48, rim=0.45, smooth=0.03)

    # Heavy stickman head with iron helmet ridge
    s.add(lambda x, y, z: sd_sphere(x, y, z, 0.0, 1.38, 0.10, 0.24), RED_STICK, 0.58, 48, rim=0.52, smooth=0.03)
    s.add(lambda x, y, z: sd_ellipsoid(x, y, z, 0.0, 1.49, 0.08, 0.255, 0.155, 0.255), PLUM_ARMOR, 0.60, 52, rim=0.48)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0.0, 1.37, 0.31, 0.13, 0.035, 0.04, 0.015), AMBER_GLOW, 0.25, 20, emit=(1.0, 0.65, 0.15), rim=0.3)

    # Right arm raised with heavy war-maul
    s.add(lambda x, y, z: sd_capsule(x, y, z, 0.28, 1.00, 0.06, 0.44, 1.12, 0.16, 0.095), CRIMSON_DEEP, 0.48, 38, rim=0.45, smooth=sm)
    s.add(lambda x, y, z: sd_capsule(x, y, z, 0.44, 1.12, 0.16, 0.46, 1.38, 0.24, 0.088), RED_STICK, 0.48, 38, rim=0.45, smooth=sm)
    s.add(lambda x, y, z: sd_capsule(x, y, z, 0.46, 1.15, 0.24, 0.46, 1.62, 0.28, 0.036), GUN_METAL, 0.60, 52, rim=0.35)
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0.46, 1.64, 0.29, 0.14, 0.10, 0.10, 0.025), STEEL_MID, 0.68, 60, rim=0.50)

    # Left arm holding MASSIVE beveled riot shield in front!
    s.add(lambda x, y, z: sd_capsule(x, y, z, -0.26, 0.96, 0.08, -0.30, 0.84, 0.32, 0.095), CRIMSON_DEEP, 0.48, 38, rim=0.45, smooth=sm)
    # Beveled titanium shield + golden chevron + glowing crimson core
    s.add(lambda x, y, z: sd_round_box(x, y, z, -0.20, 0.78, 0.44, 0.33, 0.46, 0.065, 0.045), GUN_METAL, 0.65, 58, rim=0.55)
    s.add(lambda x, y, z: sd_round_box(x, y, z, -0.20, 0.78, 0.48, 0.26, 0.38, 0.032, 0.028), STEEL_MID, 0.70, 64, rim=0.50)
    s.add(lambda x, y, z: sd_round_box(x, y, z, -0.20, 0.86, 0.51, 0.17, 0.055, 0.022, 0.014), GOLD_METAL, 0.78, 72, rim=0.45)
    s.add(lambda x, y, z: sd_sphere(x, y, z, -0.20, 0.66, 0.50, 0.085), CRIMSON_GLOW, 0.30, 24, emit=(0.95, 0.22, 0.18), rim=0.50)
    return s


# ---------- 4. 巨型火柴人霸主 (3D Colossal Stickman Warlord Boss) ----------
def build_boss():
    s = SceneBuilder()
    sm = 0.075
    # Massive pillar legs
    s.add(lambda x, y, z: sd_capsule(x, y, z, -0.24, 0.68, 0.0, -0.32, 0.34, 0.14, 0.145), BOSS_BODY, 0.52, 42, rim=0.52, smooth=sm)
    s.add(lambda x, y, z: sd_capsule(x, y, z, -0.32, 0.34, 0.14, -0.34, 0.08, 0.10, 0.135), BOSS_DARK, 0.55, 48, rim=0.48, smooth=0.04)
    s.add(lambda x, y, z: sd_capsule(x, y, z, 0.24, 0.68, 0.0, 0.32, 0.34, -0.10, 0.145), BOSS_BODY, 0.52, 42, rim=0.52, smooth=sm)
    s.add(lambda x, y, z: sd_capsule(x, y, z, 0.32, 0.34, -0.10, 0.34, 0.08, -0.12, 0.135), BOSS_DARK, 0.55, 48, rim=0.48, smooth=0.04)

    # Colossal V-tapered stickman torso + glowing furnace core
    s.add(lambda x, y, z: sd_tapered_capsule(x, y, z, 0.0, 0.64, 0.0, 0.0, 1.32, 0.06, 0.24, 0.36), BOSS_BODY, 0.55, 46, rim=0.56, smooth=sm)
    # Dark obsidian chestplate collar + molten gold core
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0.0, 1.12, 0.28, 0.24, 0.20, 0.10, 0.06), BOSS_DARK, 0.62, 58, rim=0.45)
    s.add(lambda x, y, z: sd_torus_y(x, y, z, 0.0, 1.10, 0.34, 0.11, 0.032), GOLD_METAL, 0.80, 75, rim=0.55)
    s.add(lambda x, y, z: sd_sphere(x, y, z, 0.0, 1.10, 0.34, 0.105), AMBER_GLOW, 0.25, 20, emit=(1.2, 0.55, 0.12), rim=0.6)

    # Oversized horned stickman Warlord head
    s.add(lambda x, y, z: sd_sphere(x, y, z, 0.0, 1.66, 0.10, 0.31), BOSS_BODY, 0.65, 58, rim=0.62, smooth=0.03)
    # Twin golden-obsidian curved horns
    s.add(lambda x, y, z: sd_tapered_capsule(x, y, z, -0.22, 1.84, 0.08, -0.44, 2.18, 0.14, 0.095, 0.022), GOLD_METAL, 0.82, 76, rim=0.60, smooth=0.03)
    s.add(lambda x, y, z: sd_tapered_capsule(x, y, z, 0.22, 1.84, 0.08, 0.44, 2.18, 0.14, 0.095, 0.022), GOLD_METAL, 0.82, 76, rim=0.60, smooth=0.03)
    # Menacing glowing molten visor
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0.0, 1.66, 0.38, 0.19, 0.052, 0.045, 0.02), AMBER_GLOW, 0.2, 16, emit=(1.25, 0.80, 0.18), rim=0.4)

    # Twin shoulder-mounted energy cannons
    for side in (-1.0, 1.0):
        s.add(lambda x, y, z, sd=side: sd_sphere(x, y, z, sd * 0.42, 1.32, 0.04, 0.19), BOSS_DARK, 0.62, 54, rim=0.50, smooth=0.03)
        s.add(lambda x, y, z, sd=side: sd_cylinder_z(x, y, z, sd * 0.46, 1.54, 0.18, 0.095, 0.24, 0.02), GUN_METAL, 0.68, 64, rim=0.48)
        s.add(lambda x, y, z, sd=side: sd_cylinder_z(x, y, z, sd * 0.46, 1.54, 0.42, 0.082, 0.04, 0.015), CRIMSON_GLOW, 0.25, 20, emit=(1.15, 0.22, 0.18), rim=0.6)

    # Powerful roaring arms with armored fists
    for side in (-1.0, 1.0):
        s.add(lambda x, y, z, sd=side: sd_capsule(x, y, z, sd * 0.42, 1.24, 0.06, sd * 0.62, 0.98, 0.20, 0.115), BOSS_BODY, 0.52, 42, rim=0.52, smooth=sm)
        s.add(lambda x, y, z, sd=side: sd_capsule(x, y, z, sd * 0.62, 0.98, 0.20, sd * 0.56, 0.78, 0.42, 0.110), BOSS_BODY, 0.52, 42, rim=0.52, smooth=sm)
        s.add(lambda x, y, z, sd=side: sd_sphere(x, y, z, sd * 0.56, 0.76, 0.48, 0.155), GOLD_METAL, 0.78, 72, rim=0.55)
    return s


# ---------- 5. 军火补给桶 (3D Weapon Supply Barrel) ----------
def build_barrel():
    s = SceneBuilder()
    # Main brushed steel cylinder body
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, 0.0, 0.58, 0.0, 0.42, 0.52, 0.04), STEEL_MID, 0.68, 64, rim=0.52)
    # Recessed top lid
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, 0.0, 1.08, 0.0, 0.34, 0.04, 0.015), GUN_METAL, 0.58, 48, rim=0.35)
    # Heavy brass rims (top, mid-upper, mid-lower, bottom)
    for ry in (0.14, 0.40, 0.76, 1.03):
        s.add(lambda x, y, z, cy=ry: sd_torus_y(x, y, z, 0.0, cy, 0.0, 0.425, 0.042), GOLD_METAL, 0.80, 76, rim=0.50)
    # Central glowing energy supply band
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, 0.0, 0.58, 0.0, 0.432, 0.13, 0.02), AMBER_GLOW, 0.30, 24, emit=(0.85, 0.55, 0.10), rim=0.55)
    # Front tactical badge emblem
    s.add(lambda x, y, z: sd_round_box(x, y, z, 0.0, 0.58, 0.41, 0.15, 0.12, 0.045, 0.02), GUN_METAL, 0.62, 52, rim=0.45)
    s.add(lambda x, y, z: sd_sphere(x, y, z, 0.0, 0.58, 0.45, 0.065), CYAN_GLOW, 0.30, 20, emit=(0.25, 0.90, 1.05), rim=0.60)
    return s


# ---------- 6. 旋转钢锯 (3D Industrial Saw Hazard) ----------
def build_saw():
    s = SceneBuilder()
    # Main metallic disc (lying flat in XZ plane, viewed top-down!)
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, 0.0, 0.10, 0.0, 0.72, 0.045, 0.015), STEEL_LIGHT, 0.82, 82, rim=0.55)
    # 10 sculpted swept teeth around rim
    for k in range(10):
        ang = k * (2.0 * math.pi / 10.0)
        ax, az = math.cos(ang) * 0.66, math.sin(ang) * 0.66
        bx, bz = math.cos(ang + 0.24) * 0.94, math.sin(ang + 0.24) * 0.94
        s.add(lambda x, y, z, a0=ax, a1=az, b0=bx, b1=bz: sd_tapered_capsule(x, y, z, a0, 0.10, a1, b0, 0.10, b1, 0.095, 0.028), CRIMSON_GLOW if k % 2 == 0 else STEEL_LIGHT, 0.75, 70, emit=(0.35, 0.06, 0.05) if k % 2 == 0 else (0, 0, 0), rim=0.55)
    # Inner warning ring + heavy brass bolted hub
    s.add(lambda x, y, z: sd_torus_y(x, y, z, 0.0, 0.15, 0.0, 0.46, 0.045), RED_STICK, 0.50, 42, emit=(0.25, 0.04, 0.04), rim=0.45)
    s.add(lambda x, y, z: sd_cylinder_y(x, y, z, 0.0, 0.17, 0.0, 0.26, 0.08, 0.025), GOLD_METAL, 0.84, 80, rim=0.55)
    s.add(lambda x, y, z: sd_sphere(x, y, z, 0.0, 0.24, 0.0, 0.11), GUN_METAL, 0.70, 64, rim=0.45)
    return s


# ---------- 7. 浮空护卫无人机 (3D Escort Stick-Drone) ----------
def build_drone():
    s = SceneBuilder()
    # Glossy cobalt core orb + gold equatorial trim
    s.add(lambda x, y, z: sd_sphere(x, y, z, 0.0, 0.62, 0.0, 0.34), BLUE_LIGHT, 0.65, 58, rim=0.60)
    s.add(lambda x, y, z: sd_torus_y(x, y, z, 0.0, 0.62, 0.0, 0.34, 0.045), GOLD_METAL, 0.82, 76, rim=0.55)
    # Glowing cyan front optical sensor
    s.add(lambda x, y, z: sd_sphere(x, y, z, 0.0, 0.64, 0.31, 0.13), CYAN_GLOW, 0.30, 24, emit=(0.25, 0.92, 1.15), rim=0.65)
    # Twin sleek swept wings + twin mini plasma pods
    for side in (-1.0, 1.0):
        s.add(lambda x, y, z, sd=side: sd_capsule(x, y, z, sd * 0.30, 0.64, 0.0, sd * 0.74, 0.76, -0.06, 0.072), WHITE_ACCENT, 0.60, 52, rim=0.55, smooth=0.03)
        s.add(lambda x, y, z, sd=side: sd_cylinder_z(x, y, z, sd * 0.56, 0.48, 0.12, 0.065, 0.20, 0.02), GUN_METAL, 0.65, 58, rim=0.45)
        s.add(lambda x, y, z, sd=side: sd_sphere(x, y, z, sd * 0.56, 0.48, 0.32, 0.062), CYAN_GLOW, 0.25, 20, emit=(0.22, 0.85, 1.05), rim=0.60)
    return s


def save_dual(img: Image.Image, filename: str):
    p_web = os.path.join(WEB_OUT, filename)
    p_and = os.path.join(ANDROID_OUT, filename)
    img.save(p_web, "PNG", optimize=True)
    img.save(p_and, "PNG", optimize=True)
    print(f"  saved {filename} ({img.size[0]}x{img.size[1]}) -> web & android")


def main():
    t0 = time.time()
    specs = [
        ("gate_trooper.png", build_trooper, 256, 1.08, 0.80, 204.0, 20.0, (0.28, 0.82, -0.50), (0.45, 0.82, 1.0)),
        ("gate_enemy_grunt.png", build_grunt, 256, 0.98, 0.78, 4.0, 18.0, (-0.12, 0.84, 0.53), (1.0, 0.55, 0.45)),
        ("gate_enemy_brute.png", build_brute, 256, 1.08, 0.86, 12.0, 17.0, (-0.28, 0.80, 0.52), (1.0, 0.62, 0.45)),
        ("gate_boss.png", build_boss, 512, 1.32, 1.12, 8.0, 15.0, (-0.24, 0.82, 0.52), (1.0, 0.55, 0.30)),
        ("gate_barrel.png", build_barrel, 256, 0.86, 0.58, 22.0, 24.0, (-0.38, 0.78, 0.50), (0.95, 0.82, 0.55)),
        ("gate_saw.png", build_saw, 256, 1.12, 0.14, 0.0, 88.0, (-0.25, 0.92, 0.28), (1.0, 0.55, 0.45)),
        ("gate_drone.png", build_drone, 256, 0.94, 0.64, 18.0, 18.0, (-0.32, 0.80, 0.50), (0.55, 0.88, 1.0)),
    ]

    rendered = []
    for fname, fn, sz, sc, cy, yaw, pitch, kvec, rtint in specs:
        ts = time.time()
        img = render_sdf(fn(), size=sz, ortho_scale=sc, cam_y=cy, yaw_deg=yaw, pitch_deg=pitch, key_vec=kvec, rim_tint=rtint, ss=2)
        save_dual(img, fname)
        rendered.append((fname, img))
        print(f"    rendered in {time.time() - ts:.2f}s")

    # Build visual inspection contact sheet on dark starlit bridge backdrop
    cw, ch = 260, 290
    cols = 4
    rows = (len(rendered) + cols - 1) // cols
    sheet = Image.new("RGB", (cols * cw + 20, rows * ch + 20), (24, 42, 66))
    draw = ImageDraw.Draw(sheet)
    for idx, (fname, img) in enumerate(rendered):
        r, c = divmod(idx, cols)
        x0, y0 = 10 + c * cw, 10 + r * ch
        draw.rounded_rectangle([x0 + 6, y0 + 6, x0 + cw - 6, y0 + ch - 6], radius=14, fill=(35, 56, 82), outline=(215, 174, 96), width=2)
        thumb = img.resize((220, 220), Image.Resampling.LANCZOS)
        sheet.paste(thumb, (x0 + 20, y0 + 18), thumb)
        draw.text((x0 + 20, y0 + 250), fname, fill=(248, 240, 222))
    sheet.save(SHEET_OUT, "PNG")
    print(f"Done all 7 3D stickman assets in {time.time() - t0:.2f}s. Contact sheet: {SHEET_OUT}")


if __name__ == "__main__":
    main()
