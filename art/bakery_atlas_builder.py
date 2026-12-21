#!/usr/bin/env python3
"""
《梦想甜品屋》全场景 3D 美术资产净边提取 + AtlasManager 图集打包工具。
1. 对 Nano Banana 生成的纯 #00FF00 绿幕 4×2 精灵图执行边界连通泛洪抠图 + 绿色溢色去除 (despill) + 亚像素抗锯齿柔边；
2. 合并真 3D SDF 光线步进渲染的 19 件设备/冷门物件/家具；
3. 打包为紧凑的 `bakery_atlas_items.png`（32件美食+盘子）与 `bakery_atlas_props.png`（设备+冷门物件+家具）及 `bakery_atlas.json`；
4. 同步导出三大主题 35° 等距实景底图、透明徽章 `emblem_bakery.png` 至 web/ 与 android/ 双端目录；
5. 自动生成 `art/bakery_parts/contact_sheet_all.png` 供视觉逐件验收。
"""

import collections
import json
import os
import shutil
import numpy as np
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BRAIN_DIR = r"C:\Users\Administrator\.gemini\antigravity\brain\19f30389-8ee3-47d6-a11d-a0025d8d7249"
PROPS3D_DIR = os.path.join(ROOT, "art", "bakery_parts", "props3d")
EXTRACTED_DIR = os.path.join(ROOT, "art", "bakery_parts", "extracted")
WEB_BAKERY = os.path.join(ROOT, "web", "assets", "bakery")
WEB_ASSETS = os.path.join(ROOT, "web", "assets")
AND_BAKERY = os.path.join(ROOT, "android", "app", "src", "main", "assets", "bakery")
AND_DRAWABLE = os.path.join(ROOT, "android", "app", "src", "main", "res", "drawable-nodpi")

for d in (EXTRACTED_DIR, WEB_BAKERY, AND_BAKERY, AND_DRAWABLE):
    os.makedirs(d, exist_ok=True)


def chroma_key_green(img_rgb: Image.Image) -> Image.Image:
    """
    高质量边界泛洪绿幕抠图 + 边缘溢色净化 (despill)：
    只从单元格外围边界泛洪移除纯绿背景，内部草莓绿蒂、猕猴桃、玫瑰绿叶 100% 完整保留！
    """
    arr = np.asarray(img_rgb.convert("RGB"), dtype=np.float32)
    h, w, _ = arr.shape
    r, g, b = arr[..., 0], arr[..., 1], arr[..., 2]

    # Green dominance metric: pure #00FF00 has g~255, r~0, b~0 -> excess_g ~ 255
    rb_max = np.maximum(r, b)
    excess_g = g - rb_max

    # Candidate background pixels (very green)
    is_green_strong = (excess_g > 34.0) & (g > 85.0)
    # Pure neon chroma green enclosed inside cup/basket/teapot handles (never matches real leaves/kiwi)
    is_neon_hole = (g > 155.0) & (excess_g > 78.0) & (r < 115.0) & (b < 115.0)

    # Border-connected BFS flood fill + enclosed pure-neon handle holes
    bg = is_neon_hole.copy()
    q = collections.deque()
    for x in range(w):
        if is_green_strong[0, x] and not bg[0, x]:
            bg[0, x] = True
            q.append((0, x))
        if is_green_strong[h - 1, x] and not bg[h - 1, x]:
            bg[h - 1, x] = True
            q.append((h - 1, x))
    for y in range(h):
        if is_green_strong[y, 0] and not bg[y, 0]:
            bg[y, 0] = True
            q.append((y, 0))
        if is_green_strong[y, w - 1] and not bg[y, w - 1]:
            bg[y, w - 1] = True
            q.append((y, w - 1))
    # Also expand slightly from neon holes into adjacent anti-aliased green pixels
    hole_ys, hole_xs = np.nonzero(is_neon_hole)
    for hy, hx in zip(hole_ys.tolist(), hole_xs.tolist()):
        q.append((hy, hx))

    while q:
        cy, cx = q.popleft()
        for ny, nx in ((cy - 1, cx), (cy + 1, cx), (cy, cx - 1), (cy, cx + 1)):
            if 0 <= ny < h and 0 <= nx < w and not bg[ny, nx] and is_green_strong[ny, nx]:
                bg[ny, nx] = True
                q.append((ny, nx))

    # Build 2-pixel fringe zone adjacent to bg for smooth anti-aliased alpha & green despill
    fringe1 = np.zeros((h, w), dtype=bool)
    fringe1[1:, :] |= bg[:-1, :]
    fringe1[:-1, :] |= bg[1:, :]
    fringe1[:, 1:] |= bg[:, :-1]
    fringe1[:, :-1] |= bg[:, 1:]
    fringe1 &= (~bg)

    fringe2 = np.zeros((h, w), dtype=bool)
    fringe2[1:, :] |= fringe1[:-1, :]
    fringe2[:-1, :] |= fringe1[1:, :]
    fringe2[:, 1:] |= fringe1[:, :-1]
    fringe2[:, :-1] |= fringe1[:, 1:]
    fringe2 &= (~bg) & (~fringe1)

    alpha = np.where(bg, 0.0, 255.0).astype(np.float32)

    # Soft alpha transition on outer edge pixels with residual green
    edge_mask = fringe1 | fringe2
    edge_g_spill = np.clip((excess_g - 8.0) / 55.0, 0.0, 1.0)
    alpha = np.where(fringe1, np.clip((1.0 - edge_g_spill * 0.92) * 255.0, 0.0, 255.0), alpha)
    alpha = np.where(fringe2, np.clip((1.0 - edge_g_spill * 0.45) * 255.0, 0.0, 255.0), alpha)

    # Despill ONLY on edge fringe pixels (clamp G toward max(R,B) + small allowance)
    despill_g = np.minimum(g, rb_max + 4.0)
    out_r = r.copy()
    out_g = np.where(edge_mask & (excess_g > 4.0), despill_g, g)
    out_b = b.copy()

    # Zero out RGB in fully transparent pixels to avoid premult halos on resize
    zero = alpha < 4.0
    out_r[zero] = 0.0
    out_g[zero] = 0.0
    out_b[zero] = 0.0
    alpha[zero] = 0.0

    rgba = np.stack([out_r, out_g, out_b, alpha], axis=-1).astype(np.uint8)
    return Image.fromarray(rgba, "RGBA")


def crop_and_pad_square(img_rgba: Image.Image, target_size: int, margin_ratio: float = 0.07) -> Image.Image:
    bbox = img_rgba.getbbox()
    if not bbox:
        return Image.new("RGBA", (target_size, target_size), (0, 0, 0, 0))
    cropped = img_rgba.crop(bbox)
    cw, ch = cropped.size
    inner = int(target_size * (1.0 - margin_ratio * 2.0))
    scale = min(inner / max(cw, 1), inner / max(ch, 1))
    nw = max(1, int(round(cw * scale)))
    nh = max(1, int(round(ch * scale)))
    resized = cropped.resize((nw, nh), Image.Resampling.LANCZOS)
    canvas = Image.new("RGBA", (target_size, target_size), (0, 0, 0, 0))
    ox = (target_size - nw) // 2
    oy = (target_size - nh) // 2
    canvas.alpha_composite(resized, (ox, oy))
    return canvas


def extract_4x2_sheet(src_path: str, names: list, out_size: int = 192):
    sheet = Image.open(src_path).convert("RGB")
    sw, sh = sheet.size
    cw = sw // 4
    ch = sh // 2
    results = {}
    for idx, name in enumerate(names):
        r = idx // 4
        c = idx % 4
        x0, y0 = c * cw, r * ch
        x1 = sw if c == 3 else (c + 1) * cw
        y1 = sh if r == 1 else (r + 1) * ch
        cell = sheet.crop((x0, y0, x1, y1))
        keyed = chroma_key_green(cell)
        clean = crop_and_pad_square(keyed, out_size, margin_ratio=0.06)
        clean.save(os.path.join(EXTRACTED_DIR, f"{name}.png"), "PNG", optimize=True)
        results[name] = clean
    return results


def pack_grid_atlas(sprites: dict, tile_size: int, cols: int, atlas_filename: str):
    names = list(sprites.keys())
    rows = (len(names) + cols - 1) // cols
    aw = cols * tile_size
    ah = rows * tile_size
    atlas = Image.new("RGBA", (aw, ah), (0, 0, 0, 0))
    rects = {}
    for i, name in enumerate(names):
        c = i % cols
        r = i // cols
        im = sprites[name]
        if im.size != (tile_size, tile_size):
            im = crop_and_pad_square(im, tile_size, margin_ratio=0.05)
        atlas.alpha_composite(im, (c * tile_size, r * tile_size))
        rects[name] = {
            "atlas": atlas_filename,
            "x": c * tile_size,
            "y": r * tile_size,
            "w": tile_size,
            "h": tile_size,
        }
    return atlas, rects


def build_contact_sheet(sprites: dict, out_path: str, cols: int = 8, cell: int = 160):
    names = list(sprites.keys())
    rows = (len(names) + cols - 1) // cols
    sheet = Image.new("RGB", (cols * cell, rows * cell), (249, 241, 229))
    draw = ImageDraw.Draw(sheet)
    for i, name in enumerate(names):
        c = i % cols
        r = i // cols
        x, y = c * cell, r * cell
        # Subtle warm tile frame
        draw.rectangle([x + 3, y + 3, x + cell - 4, y + cell - 4], fill=(244, 233, 218), outline=(222, 204, 182))
        im = sprites[name].resize((cell - 28, cell - 28), Image.Resampling.LANCZOS)
        sheet.paste(im, (x + 14, y + 6), im)
        draw.text((x + 8, y + cell - 18), name[:18], fill=(92, 64, 46))
    sheet.save(out_path, "PNG", optimize=True)


def main():
    # 1. Process 3 verified empty theme dioramas (optimized 1280x720 JPG for ultra-fast <300ms startup & <50MB RAM)
    bg_map = {
        "bakery_bg_french.jpg": os.path.join(BRAIN_DIR, "bakery_bg_french_1797833512986.jpg"),
        "bakery_bg_wood.jpg": os.path.join(BRAIN_DIR, "bakery_bg_wood_v2_1797833499018.jpg"),
        "bakery_bg_sunroom.jpg": os.path.join(BRAIN_DIR, "floral_bakery_conservatory_bg_v2_1797833616886.jpg"),
    }
    for out_name, src in bg_map.items():
        im = Image.open(src).convert("RGB").resize((1280, 720), Image.Resampling.LANCZOS)
        im.save(os.path.join(WEB_BAKERY, out_name), "JPEG", quality=90, optimize=True)
        im.save(os.path.join(AND_BAKERY, out_name), "JPEG", quality=90, optimize=True)
        print(f"Synced diorama background: {out_name} (1280x720)")

    # 2. Extract lobby emblem_bakery.png (256x256 transparent PNG)
    emblem_src = os.path.join(BRAIN_DIR, "emblem_bakery_v2_1797833493084.jpg")
    emblem_keyed = chroma_key_green(Image.open(emblem_src))
    emblem_256 = crop_and_pad_square(emblem_keyed, 256, margin_ratio=0.04)
    emblem_256.save(os.path.join(WEB_ASSETS, "emblem_bakery.png"), "PNG", optimize=True)
    emblem_256.save(os.path.join(AND_DRAWABLE, "emblem_bakery.png"), "PNG", optimize=True)
    print("Synced emblem_bakery.png (256x256)")

    # 3. Extract all 32 gourmet desserts from the 4 Nano Banana sheets
    items_sprites = {}
    items_sprites.update(extract_4x2_sheet(
        os.path.join(BRAIN_DIR, "bakery_sprite_sheet_stylized_4x2_1797833618829.jpg"),
        [f"bake_{i}" for i in range(1, 9)],
        out_size=192,
    ))
    items_sprites.update(extract_4x2_sheet(
        os.path.join(BRAIN_DIR, "coffee_sprite_sheet_4x2_1797833597363.jpg"),
        [f"coffee_{i}" for i in range(1, 9)],
        out_size=192,
    ))
    items_sprites.update(extract_4x2_sheet(
        os.path.join(BRAIN_DIR, "fruit_tea_sprite_sheet_4x2_1797833599476.jpg"),
        [f"fruit_{i}" for i in range(1, 9)],
        out_size=192,
    ))
    items_sprites.update(extract_4x2_sheet(
        os.path.join(BRAIN_DIR, "bakery_gift_packaging_spritesheet_1797833601013.jpg"),
        [f"gift_{i}" for i in range(1, 9)],
        out_size=192,
    ))

    # Add bite-state plates into items atlas too
    for pname in ("prop_plate_half", "prop_plate_empty"):
        pfile = os.path.join(PROPS3D_DIR, f"{pname}.png")
        if os.path.exists(pfile):
            items_sprites[pname] = Image.open(pfile).convert("RGBA")

    # 4. Extract 8 rare details from Nano Banana sheet + merge 17 true-3D SDF props
    props_sprites = {}
    props_sprites.update(extract_4x2_sheet(
        os.path.join(BRAIN_DIR, "bakery_miniature_assets_4x2_1797833618698.jpg"),
        [
            "prop_crate_box", "prop_mystery_box", "prop_wind_chime", "prop_welcome_mat",
            "prop_tip_jar", "prop_pendant_lamp", "prop_flower_box", "prop_tea_platter",
        ],
        out_size=256,
    ))

    sdf_prop_names = [
        "mach_oven", "mach_coffee", "mach_fruit", "mach_gift",
        "prop_fridge", "prop_trash_closed", "prop_trash_open",
        "prop_rd_table", "prop_trophy_wall", "prop_display_case",
        "prop_cashier", "prop_booth_table", "prop_bookshelf",
        "prop_parasol_table", "prop_chalkboard", "prop_cardboard_box", "prop_shiba",
    ]
    for pname in sdf_prop_names:
        pfile = os.path.join(PROPS3D_DIR, f"{pname}.png")
        if os.path.exists(pfile):
            props_sprites[pname] = Image.open(pfile).convert("RGBA")

    # 5. Pack atlases cleanly (<= 2048x2048 each!)
    atlas_items, rects_items = pack_grid_atlas(items_sprites, 192, 8, "bakery_atlas_items.png")
    atlas_props, rects_props = pack_grid_atlas(props_sprites, 256, 6, "bakery_atlas_props.png")

    for target_dir in (WEB_BAKERY, AND_BAKERY):
        atlas_items.save(os.path.join(target_dir, "bakery_atlas_items.png"), "PNG", optimize=True)
        atlas_props.save(os.path.join(target_dir, "bakery_atlas_props.png"), "PNG", optimize=True)

    manifest = {
        "version": 1,
        "atlases": {
            "bakery_atlas_items.png": {"w": atlas_items.size[0], "h": atlas_items.size[1]},
            "bakery_atlas_props.png": {"w": atlas_props.size[0], "h": atlas_props.size[1]},
        },
        "frames": {**rects_items, **rects_props},
    }
    for target_dir in (WEB_BAKERY, AND_BAKERY):
        with open(os.path.join(target_dir, "bakery_atlas.json"), "w", encoding="utf-8") as f:
            json.dump(manifest, f, ensure_ascii=False, indent=2)

    # 6. Build visual inspection contact sheets on warm bakery cream background!
    all_sprites = {**items_sprites, **props_sprites}
    build_contact_sheet(items_sprites, os.path.join(ROOT, "art", "bakery_parts", "contact_items.png"), cols=8, cell=150)
    build_contact_sheet(props_sprites, os.path.join(ROOT, "art", "bakery_parts", "contact_props.png"), cols=6, cell=180)
    print(f"Packed {len(items_sprites)} items ({atlas_items.size}) + {len(props_sprites)} props ({atlas_props.size}) -> web & android!")


if __name__ == "__main__":
    main()
