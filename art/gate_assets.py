#!/usr/bin/env python3
"""
星图游廊 · 兵团跃门（跃门突击）高精 4x 超采样立体贴图生成器。
同步输出至 web/assets/ 与 android/app/src/main/res/drawable-nodpi/：
  - gate_trooper.png     (256x256) 蓝甲星兵（2.5D 背俯视角：肩甲、星图头盔、能量背包、脉冲步枪）
  - gate_enemy_grunt.png (256x256) 红甲冲锋兵（正面 2.5D：尖刺肩甲、角盔、猩红护目镜、重火器）
  - gate_enemy_brute.png (256x256) 铁盾重装兵（宽体装甲 + 铆钉黄铜纹塔盾 + 熔炉胸核）
  - gate_boss.png        (512x512) 巨型星甲领主 Boss（多炮台、双肩导弹舱、重炮管、多环反应堆核心）
  - gate_barrel.png      (256x256) 武装补给桶（立体阴影木钢桶 + 铆钉黄铜箍 + 发光能量窗）
  - gate_saw.png         (256x256) 工业星锯陷阱（12 齿弯刃拉丝钢锯片 + 黄铜齿轮轴心）
  - gate_drone.png       (256x256) 星环护卫无人机（蚀刻黄铜陀螺环 + 双翼 + 青蓝光核）
"""

import math
import os
from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
WEB_OUT = os.path.join(ROOT, "web", "assets")
RES_OUT = os.path.join(ROOT, "android", "app", "src", "main", "res", "drawable-nodpi")
os.makedirs(WEB_OUT, exist_ok=True)
os.makedirs(RES_OUT, exist_ok=True)

INK = (16, 22, 34, 255)
BRASS_LIGHT = (246, 214, 134, 255)
BRASS_MID = (209, 152, 58, 255)
BRASS_DARK = (128, 86, 28, 255)


def new_canvas(out_size, ss=4):
    s = out_size * ss
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    return img, ImageDraw.Draw(img), s


def save_dual(img, name, out_size):
    final = img.resize((out_size, out_size), Image.Resampling.LANCZOS)
    p1 = os.path.join(WEB_OUT, name)
    p2 = os.path.join(RES_OUT, name)
    final.save(p1, "PNG", optimize=True)
    final.save(p2, "PNG", optimize=True)
    print(f"Generated {name} ({out_size}x{out_size})")


def add_glow(base, draw_fn, blur_r):
    layer = Image.new("RGBA", base.size, (0, 0, 0, 0))
    ld = ImageDraw.Draw(layer)
    draw_fn(ld)
    layer = layer.filter(ImageFilter.GaussianBlur(blur_r))
    base.alpha_composite(layer)


def rr(d, box, rad, fill=None, outline=None, width=1):
    d.rounded_rectangle(box, radius=rad, fill=fill, outline=outline, width=width)


def make_trooper():
    """蓝甲星兵（2.5D 略俯背视角，持枪冲锋）"""
    img, d, s = new_canvas(256, 4)
    cx = s * 0.50

    # 脚底地面投影
    d.ellipse([s * 0.24, s * 0.80, s * 0.76, s * 0.94], fill=(8, 14, 24, 115))

    # 双腿（左前右后奔跑姿态 + 金属护膝）
    rr(d, [s * 0.32, s * 0.62, s * 0.47, s * 0.86], 24, fill=(24, 58, 92, 255), outline=INK, width=10)
    rr(d, [s * 0.53, s * 0.65, s * 0.68, s * 0.89], 24, fill=(30, 72, 112, 255), outline=INK, width=10)
    # 战靴黄铜护踝
    rr(d, [s * 0.32, s * 0.77, s * 0.47, s * 0.87], 16, fill=BRASS_DARK, outline=INK, width=8)
    rr(d, [s * 0.53, s * 0.80, s * 0.68, s * 0.90], 16, fill=BRASS_MID, outline=INK, width=8)

    # 右侧前伸脉冲步枪（金属枪身 + 发光青蓝导轨）
    rr(d, [s * 0.67, s * 0.16, s * 0.79, s * 0.60], 16, fill=(44, 58, 76, 255), outline=INK, width=10)
    rr(d, [s * 0.70, s * 0.12, s * 0.76, s * 0.24], 10, fill=BRASS_MID, outline=INK, width=7)
    rr(d, [s * 0.71, s * 0.26, s * 0.75, s * 0.50], 8, fill=(116, 236, 255, 255))

    # 躯干蓝钢胸背甲（分层立体阴影 + 高光）
    rr(d, [s * 0.27, s * 0.36, s * 0.73, s * 0.72], 46, fill=(28, 108, 174, 255), outline=INK, width=12)
    rr(d, [s * 0.32, s * 0.39, s * 0.68, s * 0.58], 30, fill=(58, 152, 222, 255))
    # 黄铜腰带与搭扣
    rr(d, [s * 0.28, s * 0.62, s * 0.72, s * 0.69], 12, fill=BRASS_DARK, outline=INK, width=8)
    rr(d, [s * 0.44, s * 0.61, s * 0.56, s * 0.70], 10, fill=BRASS_LIGHT, outline=INK, width=7)

    # 左右厚重弧形肩甲（蓝钢 + 黄铜镶边）
    rr(d, [s * 0.16, s * 0.36, s * 0.36, s * 0.58], 42, fill=(38, 130, 202, 255), outline=INK, width=11)
    rr(d, [s * 0.19, s * 0.39, s * 0.33, s * 0.48], 24, fill=(104, 196, 248, 255))
    rr(d, [s * 0.17, s * 0.51, s * 0.35, s * 0.57], 12, fill=BRASS_MID, outline=INK, width=6)

    rr(d, [s * 0.64, s * 0.36, s * 0.84, s * 0.58], 42, fill=(38, 130, 202, 255), outline=INK, width=11)
    rr(d, [s * 0.67, s * 0.39, s * 0.81, s * 0.48], 24, fill=(104, 196, 248, 255))
    rr(d, [s * 0.65, s * 0.51, s * 0.83, s * 0.57], 12, fill=BRASS_MID, outline=INK, width=6)

    # 能量推进背包（中间发光青核）
    rr(d, [s * 0.36, s * 0.42, s * 0.64, s * 0.63], 24, fill=(34, 52, 74, 255), outline=INK, width=10)
    add_glow(img, lambda gd: gd.ellipse([s * 0.42, s * 0.46, s * 0.58, s * 0.59], fill=(96, 234, 255, 220)), 18)
    d = ImageDraw.Draw(img)
    d.ellipse([s * 0.43, s * 0.47, s * 0.57, s * 0.58], fill=(120, 240, 255, 255), outline=BRASS_LIGHT, width=7)
    d.ellipse([s * 0.47, s * 0.50, s * 0.53, s * 0.55], fill=(240, 254, 255, 255))

    # 战术星图头盔（顶部黄铜脊 + 金属高光 + 侧耳护罩）
    d.ellipse([s * 0.28, s * 0.13, s * 0.72, s * 0.47], fill=(214, 162, 68, 255), outline=INK, width=12)
    # 头盔顶高光与钢蓝涂装冠
    d.pieslice([s * 0.31, s * 0.15, s * 0.69, s * 0.44], 200, 340, fill=BRASS_LIGHT)
    rr(d, [s * 0.45, s * 0.12, s * 0.55, s * 0.40], 14, fill=(46, 134, 204, 255), outline=INK, width=8)
    # 护目镜侧光带
    rr(d, [s * 0.34, s * 0.26, s * 0.66, s * 0.33], 12, fill=(108, 238, 255, 255), outline=INK, width=7)
    d.line([s * 0.39, s * 0.28, s * 0.58, s * 0.28], fill=(242, 254, 255, 255), width=7)

    save_dual(img, "gate_trooper.png", 256)


def make_enemy_grunt():
    """红甲冲锋兵（正面朝向玩家，凶悍角盔 + 猩红护目镜）"""
    img, d, s = new_canvas(256, 4)
    d.ellipse([s * 0.22, s * 0.80, s * 0.78, s * 0.94], fill=(12, 8, 14, 125))

    # 双腿
    rr(d, [s * 0.31, s * 0.64, s * 0.46, s * 0.88], 22, fill=(68, 24, 30, 255), outline=INK, width=10)
    rr(d, [s * 0.54, s * 0.64, s * 0.69, s * 0.88], 22, fill=(84, 28, 36, 255), outline=INK, width=10)

    # 躯干暗红重甲
    rr(d, [s * 0.26, s * 0.37, s * 0.74, s * 0.73], 42, fill=(192, 42, 48, 255), outline=INK, width=12)
    rr(d, [s * 0.32, s * 0.40, s * 0.68, s * 0.58], 26, fill=(230, 74, 68, 255))
    # 胸口暗铁护心镜与发光能量槽
    rr(d, [s * 0.38, s * 0.46, s * 0.62, s * 0.62], 18, fill=(48, 22, 28, 255), outline=BRASS_MID, width=8)
    d.ellipse([s * 0.45, s * 0.50, s * 0.55, s * 0.58], fill=(255, 194, 72, 255))

    # 尖刺双肩甲
    d.polygon([(s * 0.10, s * 0.34), (s * 0.32, s * 0.37), (s * 0.34, s * 0.58), (s * 0.16, s * 0.54)],
              fill=(152, 28, 36, 255), outline=INK)
    d.line([(s * 0.10, s * 0.34), (s * 0.32, s * 0.37), (s * 0.34, s * 0.58), (s * 0.16, s * 0.54), (s * 0.10, s * 0.34)],
           fill=INK, width=11)
    d.polygon([(s * 0.90, s * 0.34), (s * 0.68, s * 0.37), (s * 0.66, s * 0.58), (s * 0.84, s * 0.54)],
              fill=(152, 28, 36, 255), outline=INK)
    d.line([(s * 0.90, s * 0.34), (s * 0.68, s * 0.37), (s * 0.66, s * 0.58), (s * 0.84, s * 0.54), (s * 0.90, s * 0.34)],
           fill=INK, width=11)

    # 头盔双角
    d.polygon([(s * 0.25, s * 0.12), (s * 0.37, s * 0.20), (s * 0.31, s * 0.29)], fill=BRASS_MID)
    d.line([(s * 0.25, s * 0.12), (s * 0.37, s * 0.20), (s * 0.31, s * 0.29), (s * 0.25, s * 0.12)], fill=INK, width=9)
    d.polygon([(s * 0.75, s * 0.12), (s * 0.63, s * 0.20), (s * 0.69, s * 0.29)], fill=BRASS_MID)
    d.line([(s * 0.75, s * 0.12), (s * 0.63, s * 0.20), (s * 0.69, s * 0.29), (s * 0.75, s * 0.12)], fill=INK, width=9)

    # 铁红头盔主体 + 燃烧护目镜
    d.ellipse([s * 0.28, s * 0.15, s * 0.72, s * 0.49], fill=(94, 24, 32, 255), outline=INK, width=12)
    d.pieslice([s * 0.32, s * 0.18, s * 0.68, s * 0.44], 200, 340, fill=(154, 42, 50, 255))
    rr(d, [s * 0.33, s * 0.28, s * 0.67, s * 0.39], 14, fill=(32, 12, 16, 255), outline=INK, width=8)
    add_glow(img, lambda gd: rr(gd, [s * 0.36, s * 0.31, s * 0.64, s * 0.37], 10, fill=(255, 186, 56, 230)), 14)
    d = ImageDraw.Draw(img)
    rr(d, [s * 0.37, s * 0.31, s * 0.63, s * 0.36], 8, fill=(255, 212, 92, 255))
    d.line([s * 0.48, s * 0.30, s * 0.52, s * 0.38], fill=(32, 12, 16, 255), width=8)

    save_dual(img, "gate_enemy_grunt.png", 256)


def make_enemy_brute():
    """铁盾重装兵（超大身形 + 铆钉塔盾）"""
    img, d, s = new_canvas(256, 4)
    d.ellipse([s * 0.14, s * 0.80, s * 0.86, s * 0.96], fill=(12, 8, 14, 145))

    # 重型双肩与宽体装甲
    rr(d, [s * 0.14, s * 0.26, s * 0.86, s * 0.82], 64, fill=(124, 26, 36, 255), outline=INK, width=14)
    rr(d, [s * 0.18, s * 0.28, s * 0.40, s * 0.54], 38, fill=(166, 38, 48, 255), outline=INK, width=10)
    rr(d, [s * 0.60, s * 0.28, s * 0.82, s * 0.54], 38, fill=(166, 38, 48, 255), outline=INK, width=10)

    # 重甲头盔
    d.ellipse([s * 0.32, s * 0.11, s * 0.68, s * 0.42], fill=(64, 22, 28, 255), outline=INK, width=12)
    rr(d, [s * 0.37, s * 0.24, s * 0.63, s * 0.33], 10, fill=(255, 114, 64, 255), outline=INK, width=7)

    # 前方巨型防暴塔盾（暗钢 + 黄铜厚框 + 铆钉 + 炽热核心）
    rr(d, [s * 0.20, s * 0.38, s * 0.80, s * 0.90], 34, fill=(56, 36, 42, 255), outline=INK, width=14)
    rr(d, [s * 0.24, s * 0.42, s * 0.76, s * 0.86], 24, fill=(78, 44, 52, 255), outline=BRASS_MID, width=12)
    # 盾牌高光斜切与十字加强筋
    d.line([s * 0.50, s * 0.44, s * 0.50, s * 0.84], fill=BRASS_DARK, width=14)
    d.line([s * 0.26, s * 0.64, s * 0.74, s * 0.64], fill=BRASS_DARK, width=14)
    # 盾牌四角铆钉
    for rx in (0.30, 0.70):
        for ry in (0.48, 0.80):
            d.ellipse([s * rx - 14, s * ry - 14, s * rx + 14, s * ry + 14], fill=BRASS_LIGHT, outline=INK, width=6)
    # 中央警示红晶
    add_glow(img, lambda gd: gd.ellipse([s * 0.41, s * 0.55, s * 0.59, s * 0.73], fill=(255, 72, 62, 220)), 18)
    d = ImageDraw.Draw(img)
    d.polygon([(s * 0.50, s * 0.54), (s * 0.59, s * 0.64), (s * 0.50, s * 0.74), (s * 0.41, s * 0.64)],
              fill=(255, 92, 74, 255), outline=BRASS_LIGHT)

    save_dual(img, "gate_enemy_brute.png", 256)


def make_boss():
    """512x512 巨型星甲领主 Boss（多炮台、装甲板、发光反应堆与机械足）"""
    img, d, s = new_canvas(512, 2)  # 1024x1024 精绘缩至 512x512

    # 巨型阴影
    d.ellipse([s * 0.10, s * 0.81, s * 0.90, s * 0.96], fill=(6, 10, 18, 155))

    # 重型机械双足
    rr(d, [s * 0.22, s * 0.70, s * 0.40, s * 0.90], 24, fill=(44, 26, 34, 255), outline=INK, width=12)
    rr(d, [s * 0.60, s * 0.70, s * 0.78, s * 0.90], 24, fill=(44, 26, 34, 255), outline=INK, width=12)
    rr(d, [s * 0.20, s * 0.82, s * 0.42, s * 0.91], 14, fill=BRASS_DARK, outline=INK, width=10)
    rr(d, [s * 0.58, s * 0.82, s * 0.80, s * 0.91], 14, fill=BRASS_DARK, outline=INK, width=10)

    # 左右巨型肩部导弹舱 & 旋转加特林炮管
    for side in (-1, 1):
        px = s * 0.5 + side * s * 0.35
        rr(d, [px - s * 0.12, s * 0.22, px + s * 0.12, s * 0.62], 28, fill=(58, 24, 34, 255), outline=INK, width=12)
        rr(d, [px - s * 0.10, s * 0.25, px + s * 0.10, s * 0.42], 18, fill=(108, 30, 42, 255), outline=BRASS_MID, width=8)
        # 导弹发射孔（3x2）
        for r in range(2):
            for col in (-1, 0, 1):
                mx = px + col * s * 0.055
                my = s * 0.30 + r * s * 0.065
                d.ellipse([mx - 14, my - 14, mx + 14, my + 14], fill=(24, 12, 16, 255), outline=BRASS_DARK, width=5)
                d.ellipse([mx - 7, my - 7, mx + 7, my + 7], fill=(255, 98, 68, 255))
        # 下挂双联重型炮管
        for off in (-s * 0.042, s * 0.042):
            rr(d, [px + off - 15, s * 0.56, px + off + 15, s * 0.80], 10, fill=(76, 86, 102, 255), outline=INK, width=8)
            rr(d, [px + off - 17, s * 0.74, px + off + 17, s * 0.81], 8, fill=BRASS_MID, outline=INK, width=7)

    # 主机甲厚重八角胸甲
    hull = [
        (s * 0.26, s * 0.20), (s * 0.74, s * 0.20),
        (s * 0.82, s * 0.34), (s * 0.78, s * 0.74),
        (s * 0.66, s * 0.82), (s * 0.34, s * 0.82),
        (s * 0.22, s * 0.74), (s * 0.18, s * 0.34),
    ]
    d.polygon(hull, fill=(96, 24, 36, 255))
    d.line(hull + [hull[0]], fill=INK, width=16, joint="curve")
    # 内层暗金装甲框与分段板纹
    rr(d, [s * 0.24, s * 0.25, s * 0.76, s * 0.76], 34, fill=(134, 34, 46, 255), outline=BRASS_MID, width=12)
    rr(d, [s * 0.28, s * 0.28, s * 0.72, s * 0.44], 22, fill=(168, 48, 56, 255))
    # 装甲铆钉
    for rx in (0.28, 0.72):
        for ry in (0.30, 0.52, 0.72):
            d.ellipse([s * rx - 11, s * ry - 11, s * rx + 11, s * ry + 11], fill=BRASS_LIGHT, outline=INK, width=5)

    # 领主冠冕指挥头颅 + 凶悍猩红护目带
    rr(d, [s * 0.34, s * 0.11, s * 0.66, s * 0.34], 26, fill=(56, 20, 28, 255), outline=INK, width=12)
    d.polygon([(s * 0.42, s * 0.12), (s * 0.50, s * 0.04), (s * 0.58, s * 0.12)], fill=BRASS_LIGHT, outline=INK)
    d.line([(s * 0.42, s * 0.12), (s * 0.50, s * 0.04), (s * 0.58, s * 0.12), (s * 0.42, s * 0.12)], fill=INK, width=9)
    rr(d, [s * 0.37, s * 0.21, s * 0.63, s * 0.29], 10, fill=(22, 8, 12, 255), outline=BRASS_MID, width=6)
    add_glow(img, lambda gd: rr(gd, [s * 0.39, s * 0.22, s * 0.61, s * 0.28], 8, fill=(255, 64, 78, 240)), 14)
    d = ImageDraw.Draw(img)
    rr(d, [s * 0.40, s * 0.23, s * 0.60, s * 0.27], 6, fill=(255, 224, 150, 255))

    # 胸口巨型星盘反应堆核心（多层光环）
    cx, cy = s * 0.50, s * 0.55
    add_glow(img, lambda gd: gd.ellipse([cx - 135, cy - 135, cx + 135, cy + 135], fill=(255, 62, 74, 210)), 26)
    d = ImageDraw.Draw(img)
    d.ellipse([cx - 115, cy - 115, cx + 115, cy + 115], fill=(38, 16, 22, 255), outline=BRASS_LIGHT, width=14)
    d.ellipse([cx - 86, cy - 86, cx + 86, cy + 86], fill=(235, 54, 68, 255), outline=INK, width=8)
    d.ellipse([cx - 52, cy - 52, cx + 52, cy + 52], fill=(255, 174, 72, 255))
    d.ellipse([cx - 26, cy - 26, cx + 26, cy + 26], fill=(255, 250, 224, 255))
    # 核心十字锁扣
    for ang in (0, 90, 180, 270):
        rad = math.radians(ang)
        x1, y1 = cx + math.cos(rad) * 78, cy + math.sin(rad) * 78
        x2, y2 = cx + math.cos(rad) * 114, cy + math.sin(rad) * 114
        d.line([x1, y1, x2, y2], fill=BRASS_LIGHT, width=16)

    save_dual(img, "gate_boss.png", 512)


def make_barrel():
    """立体黄铜箍武装补给桶"""
    img, d, s = new_canvas(256, 4)
    d.ellipse([s * 0.16, s * 0.80, s * 0.84, s * 0.95], fill=(8, 14, 24, 130))

    # 桶身（胡桃木+暗钢立体渐变感）
    rr(d, [s * 0.18, s * 0.16, s * 0.82, s * 0.86], 68, fill=(104, 58, 32, 255), outline=INK, width=14)
    # 左侧高光弧 & 右侧暗部立体体积
    rr(d, [s * 0.22, s * 0.20, s * 0.44, s * 0.82], 36, fill=(146, 86, 46, 255))
    rr(d, [s * 0.62, s * 0.20, s * 0.78, s * 0.82], 32, fill=(72, 38, 20, 255))
    # 顶部桶盖椭圆
    d.ellipse([s * 0.22, s * 0.12, s * 0.78, s * 0.30], fill=(138, 82, 44, 255), outline=INK, width=12)
    d.ellipse([s * 0.29, s * 0.15, s * 0.71, s * 0.26], fill=(92, 52, 28, 255), outline=BRASS_MID, width=8)

    # 上下两道铆钉黄铜加固箍
    for y0 in (0.31, 0.66):
        rr(d, [s * 0.16, s * y0, s * 0.84, s * (y0 + 0.10)], 16, fill=BRASS_MID, outline=INK, width=10)
        rr(d, [s * 0.20, s * (y0 + 0.015), s * 0.50, s * (y0 + 0.045)], 8, fill=BRASS_LIGHT)
        for rx in (0.25, 0.50, 0.75):
            d.ellipse([s * rx - 12, s * (y0 + 0.05) - 12, s * rx + 12, s * (y0 + 0.05) + 12], fill=BRASS_LIGHT, outline=INK, width=6)

    # 中央玻璃能量核心窗（运行时按武器色叠加，这里画通透亮金蓝核心）
    add_glow(img, lambda gd: gd.ellipse([s * 0.36, s * 0.40, s * 0.64, s * 0.66], fill=(255, 224, 118, 220)), 18)
    d = ImageDraw.Draw(img)
    d.ellipse([s * 0.37, s * 0.41, s * 0.63, s * 0.65], fill=(32, 54, 72, 255), outline=BRASS_LIGHT, width=11)
    d.ellipse([s * 0.41, s * 0.45, s * 0.59, s * 0.61], fill=(120, 240, 255, 255))
    d.ellipse([s * 0.44, s * 0.47, s * 0.52, s * 0.54], fill=(250, 255, 255, 255))

    save_dual(img, "gate_barrel.png", 256)


def make_saw():
    """12 齿工业星锯陷阱（弯刃拉丝钢 + 猩红锯齿尖 + 黄铜轴心）"""
    img, d, s = new_canvas(256, 4)
    cx = cy = s * 0.50
    teeth = 12
    pts = []
    for i in range(teeth):
        a0 = i * (2 * math.pi / teeth)
        a1 = a0 + (2 * math.pi / teeth) * 0.32
        a2 = a0 + (2 * math.pi / teeth) * 0.72
        # 前倾弯锯齿
        pts.append((cx + math.cos(a0) * s * 0.33, cy + math.sin(a0) * s * 0.33))
        pts.append((cx + math.cos(a1) * s * 0.47, cy + math.sin(a1) * s * 0.47))
        pts.append((cx + math.cos(a2) * s * 0.36, cy + math.sin(a2) * s * 0.36))

    d.polygon(pts, fill=(214, 52, 56, 255))
    d.line(pts + [pts[0]], fill=INK, width=12, joint="curve")

    # 拉丝金属内盘
    d.ellipse([s * 0.16, s * 0.16, s * 0.84, s * 0.84], fill=(196, 208, 222, 255), outline=INK, width=12)
    d.ellipse([s * 0.21, s * 0.21, s * 0.79, s * 0.79], fill=(154, 168, 184, 255))
    # 金属反光扇面
    d.pieslice([s * 0.21, s * 0.21, s * 0.79, s * 0.79], 210, 290, fill=(236, 244, 252, 255))
    d.pieslice([s * 0.21, s * 0.21, s * 0.79, s * 0.79], 30, 110, fill=(220, 230, 240, 255))

    # 散热孔 + 警示红环 + 黄铜轴心
    for i in range(6):
        ang = i * math.pi / 3
        hx = cx + math.cos(ang) * s * 0.22
        hy = cy + math.sin(ang) * s * 0.22
        d.ellipse([hx - 24, hy - 24, hx + 24, hy + 24], fill=(38, 46, 58, 255), outline=INK, width=7)

    d.ellipse([s * 0.35, s * 0.35, s * 0.65, s * 0.65], fill=BRASS_MID, outline=INK, width=11)
    d.ellipse([s * 0.41, s * 0.41, s * 0.59, s * 0.59], fill=(224, 56, 56, 255), outline=BRASS_LIGHT, width=8)
    d.ellipse([s * 0.46, s * 0.46, s * 0.54, s * 0.54], fill=(34, 24, 26, 255))

    save_dual(img, "gate_saw.png", 256)


def make_drone():
    """星环护卫无人机（蚀刻黄铜外环 + 侧翼 + 发光青蓝光核）"""
    img, d, s = new_canvas(256, 4)
    cx = cy = s * 0.50

    # 发光尾晕
    add_glow(img, lambda gd: gd.ellipse([s * 0.24, s * 0.24, s * 0.76, s * 0.76], fill=(92, 232, 255, 200)), 24)
    d = ImageDraw.Draw(img)

    # 双侧翼与微炮管
    d.polygon([(s * 0.06, s * 0.48), (s * 0.28, s * 0.30), (s * 0.28, s * 0.70)], fill=(44, 126, 188, 255), outline=INK)
    d.line([(s * 0.06, s * 0.48), (s * 0.28, s * 0.30), (s * 0.28, s * 0.70), (s * 0.06, s * 0.48)], fill=INK, width=10)
    d.polygon([(s * 0.94, s * 0.48), (s * 0.72, s * 0.30), (s * 0.72, s * 0.70)], fill=(44, 126, 188, 255), outline=INK)
    d.line([(s * 0.94, s * 0.48), (s * 0.72, s * 0.30), (s * 0.72, s * 0.70), (s * 0.94, s * 0.48)], fill=INK, width=10)
    rr(d, [s * 0.24, s * 0.14, s * 0.33, s * 0.36], 10, fill=BRASS_LIGHT, outline=INK, width=8)
    rr(d, [s * 0.67, s * 0.14, s * 0.76, s * 0.36], 10, fill=BRASS_LIGHT, outline=INK, width=8)

    # 蚀刻黄铜星盘环
    d.ellipse([s * 0.20, s * 0.20, s * 0.80, s * 0.80], fill=BRASS_MID, outline=INK, width=12)
    d.ellipse([s * 0.27, s * 0.27, s * 0.73, s * 0.73], fill=(24, 44, 68, 255), outline=BRASS_LIGHT, width=9)
    # 发光青蓝光核
    d.ellipse([s * 0.34, s * 0.34, s * 0.66, s * 0.66], fill=(102, 236, 255, 255), outline=INK, width=8)
    d.ellipse([s * 0.40, s * 0.39, s * 0.54, s * 0.52], fill=(245, 255, 255, 255))

    save_dual(img, "gate_drone.png", 256)


if __name__ == "__main__":
    make_trooper()
    make_enemy_grunt()
    make_enemy_brute()
    make_boss()
    make_barrel()
    make_saw()
    make_drone()
    print("All 7 Gate assets generated successfully.")
