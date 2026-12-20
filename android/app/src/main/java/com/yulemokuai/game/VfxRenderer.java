package com.yulemokuai.game;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LightingColorFilter;
import android.graphics.Paint;
import android.graphics.PointF;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;

import com.yulemokuai.game.CardTypes.FxEvent;
import com.yulemokuai.game.CardTypes.PlayerState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 原生 Android GPU 硬件加速加色辉光（Additive Blend）特效渲染管线。
 * 与网页端 PixiJS v8 引擎共用同一套 24 张 Kenney Particle Pack (CC0 1.0) 精选贴图，
 * 采用「暗烟衬底 + 加色火光 + 复古星图矿物色板」分层合成。
 */
public final class VfxRenderer {

    public interface CoordProvider {
        PointF shipCenter(int seat);
        float shipAngle(int seat);
        float shipSize(int seat);
    }

    // 复古星图矿物颜料色板（与网页端 1:1 一致）
    private static final int COL_IVORY      = 0x00F5EFE2;
    private static final int COL_BRASS      = 0x00D49A38;
    private static final int COL_GOLD       = 0x00E7C67D;
    private static final int COL_CYAN       = 0x0056B0CC;
    private static final int COL_CRIMSON    = 0x00CF4E3D;
    private static final int COL_VERMILION  = 0x00C24436;
    private static final int COL_JADE       = 0x004AAD82;
    private static final int COL_DEEP_JADE  = 0x003A8A68;
    private static final int COL_AMBER      = 0x00E0873B;
    private static final int COL_SLATE      = 0x0048596E;
    private static final int COL_SMOKE_DARK = 0x00263140;
    private static final int COL_SMOKE_WARM = 0x006E6258;

    private static final float PI = (float) Math.PI;
    private static final float TAU = (float) (Math.PI * 2.0);
    private static final int MAX_SPRITES = 240;

    private static final class SpriteFx {
        Bitmap bmp;
        boolean additive;
        float x, y, vx, vy, ax, ay, drag;
        float sx0, sx1, sy0, sy1;
        float rot, vrot;
        float anchorX, anchorY;
        int rgb;
        float alpha, fadeIn, fadeOut;
        float delay, t, life, rate;
    }

    private static final class CurveEmitter {
        boolean isMissile;
        float x, y, u, v, ang, dx, dy, dist, side;
        float t, dur, rate, acc;
    }

    private final Map<String, Bitmap> textures = new HashMap<>();
    private final List<SpriteFx> sprites = new ArrayList<>(128);
    private final List<CurveEmitter> emitters = new ArrayList<>(8);
    private final Map<Integer, PointF> incoming = new HashMap<>();
    private final float[] dmgSmokeTimers = new float[]{0.12f, 0.24f, 0.18f, 0.31f};
    private final Random rng = new Random();

    private final Paint normalPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint addPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF dstRect = new RectF();
    private final Map<Integer, LightingColorFilter> filterCache = new HashMap<>();

    private float stageW = 1280f;
    private float stageH = 720f;
    private float unit = 1f;

    public VfxRenderer(Context ctx) {
        addPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
        loadTextures(ctx);
    }

    private void loadTextures(Context ctx) {
        String[] keys = {
            "circle_ring", "circle_halo", "glow",
            "fire_a", "fire_b", "flame_wisp", "flame_jet",
            "flare", "light_ring", "magic_orb", "magic_lock",
            "muzzle_a", "muzzle_b", "scorch",
            "slash_arc", "slash_crescent",
            "smoke_a", "smoke_ring",
            "spark_arc", "spark_bolt",
            "star", "trace", "twirl", "debris"
        };
        int[] ids = {
            R.drawable.vfx_circle_ring, R.drawable.vfx_circle_halo, R.drawable.vfx_glow,
            R.drawable.vfx_fire_a, R.drawable.vfx_fire_b, R.drawable.vfx_flame_wisp, R.drawable.vfx_flame_jet,
            R.drawable.vfx_flare, R.drawable.vfx_light_ring, R.drawable.vfx_magic_orb, R.drawable.vfx_magic_lock,
            R.drawable.vfx_muzzle_a, R.drawable.vfx_muzzle_b, R.drawable.vfx_scorch,
            R.drawable.vfx_slash_arc, R.drawable.vfx_slash_crescent,
            R.drawable.vfx_smoke_a, R.drawable.vfx_smoke_ring,
            R.drawable.vfx_spark_arc, R.drawable.vfx_spark_bolt,
            R.drawable.vfx_star, R.drawable.vfx_trace, R.drawable.vfx_twirl, R.drawable.vfx_debris
        };
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inScaled = false;
        for (int i = 0; i < keys.length; i++) {
            Bitmap b = BitmapFactory.decodeResource(ctx.getResources(), ids[i], opts);
            if (b != null) textures.put(keys[i], b);
        }
    }

    public void setViewport(float w, float h) {
        if (w > 1f && h > 1f) {
            this.stageW = w;
            this.stageH = h;
            this.unit = Math.min(w / 1280f, h / 720f);
        }
    }

    public void clear() {
        sprites.clear();
        emitters.clear();
        incoming.clear();
    }

    private LightingColorFilter colorFilter(int rgb) {
        int key = rgb & 0x00FFFFFF;
        LightingColorFilter f = filterCache.get(key);
        if (f == null) {
            f = new LightingColorFilter(key, 0);
            filterCache.put(key, f);
        }
        return f;
    }

    private float rand(float a, float b) {
        return a + rng.nextFloat() * (b - a);
    }

    private static float clamp01(float x) {
        return x < 0f ? 0f : (x > 1f ? 1f : x);
    }

    private static float easeOut3(float x) {
        float inv = 1f - x;
        return 1f - inv * inv * inv;
    }

    private void spawn(String texKey, boolean additive,
                       float x, float y, float vx, float vy, float ay, float drag,
                       float sx0, float sx1, float sy0, float sy1,
                       float rotRad, float vrotRad,
                       int rgb, float alpha, float fadeIn, float fadeOut,
                       float delay, float life, float rate,
                       float anchorX, float anchorY) {
        if (sprites.size() >= MAX_SPRITES) return;
        Bitmap bmp = textures.get(texKey);
        if (bmp == null) return;
        SpriteFx s = new SpriteFx();
        s.bmp = bmp;
        s.additive = additive;
        s.x = x; s.y = y;
        s.vx = vx * unit; s.vy = vy * unit;
        s.ax = 0f; s.ay = ay * unit;
        s.drag = drag;
        s.sx0 = sx0 * unit; s.sx1 = sx1 * unit;
        s.sy0 = sy0 * unit; s.sy1 = sy1 * unit;
        s.rot = rotRad; s.vrot = vrotRad;
        s.anchorX = anchorX; s.anchorY = anchorY;
        s.rgb = rgb & 0x00FFFFFF;
        s.alpha = alpha; s.fadeIn = fadeIn; s.fadeOut = fadeOut;
        s.delay = delay; s.t = 0f;
        s.life = Math.max(0.06f, life);
        s.rate = rate;
        sprites.add(s);
    }

    private void spawnSimple(String texKey, boolean additive, float x, float y,
                             float s0, float s1, float rotRad, float vrotRad,
                             int rgb, float alpha, float delay, float life, float rate) {
        spawn(texKey, additive, x, y, 0f, 0f, 0f, 1f,
            s0, s1, s0, s1, rotRad, vrotRad, rgb, alpha, 0.12f, 0.48f, delay, life, rate, 0.5f, 0.5f);
    }

    private void spawnBeam(float x1, float y1, float x2, float y2,
                           String texKey, float thick, int rgb, float alpha,
                           float delay, float life, float rate) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float dist = (float) Math.hypot(dx, dy);
        if (dist < 4f) return;
        float ang = (float) Math.atan2(dy, dx);
        float mx = (x1 + x2) * 0.5f;
        float my = (y1 + y2) * 0.5f;
        if ("spark_bolt".equals(texKey)) {
            float sx = (dist / (168f * unit));
            float sy = thick / 68f;
            spawn(texKey, true, mx, my, 0f, 0f, 0f, 1f,
                sx, sx * 1.04f, sy * 1.15f, sy * 0.35f,
                ang, 0f, rgb, alpha, 0.08f, 0.35f, delay, life, rate, 0.5f, 0.5f);
        } else {
            float sy = (dist / (154f * unit)) * 1.08f;
            float sx = thick / 42f;
            spawn(texKey, true, mx, my, 0f, 0f, 0f, 1f,
                sx * 1.15f, sx * 0.16f, sy, sy * 1.03f,
                ang + PI * 0.5f, 0f, rgb, alpha, 0.07f, 0.4f, delay, life, rate, 0.5f, 0.5f);
        }
    }

    private void spawnMuzzle(float x, float y, float ang, int rgb, float scale, float delay, float rate, boolean heavy) {
        float off = (heavy ? 24f : 18f) * unit;
        float ox = x + (float) Math.cos(ang) * off;
        float oy = y + (float) Math.sin(ang) * off;
        spawn(heavy ? "muzzle_b" : "muzzle_a", true, ox, oy, 0f, 0f, 0f, 1f,
            scale * 0.55f, scale * 1.15f, scale * 0.45f, scale * 1.35f,
            ang + PI * 0.5f, 0f, rgb, 0.92f, 0.08f, 0.35f, delay, heavy ? 0.24f : 0.18f, rate, 0.5f, 0.82f);
        spawnSimple("glow", true, ox, oy, scale * 0.35f, scale * 0.95f, 0f, 0f, COL_IVORY, 0.72f, delay, 0.16f, rate);
        spawn("flare", true, ox, oy, 0f, 0f, 0f, 1f,
            scale * 0.5f, scale * 1.25f, scale * 0.25f, scale * 0.45f,
            ang, 0f, COL_GOLD, 0.78f, 0.08f, 0.35f, delay, 0.18f, rate, 0.5f, 0.5f);
    }

    private void spawnExplosion(float x, float y, float power, float delay, float rate,
                                int mainCol, int subCol, int ringCol, int smokeCnt, int fireCnt, Float dirAng) {
        int sN = Math.max(1, Math.round(smokeCnt * power));
        int fN = Math.max(1, Math.round(fireCnt * power));

        // 1) 暗烟体积衬底
        for (int i = 0; i < sN; i++) {
            float a = rand(0f, TAU);
            float sp = rand(18f, 86f) * power;
            spawn("smoke_a", false,
                x + rand(-14f, 14f) * power * unit, y + rand(-14f, 14f) * power * unit,
                (float) Math.cos(a) * sp, (float) Math.sin(a) * sp - 14f, 0f, 0.92f,
                rand(0.28f, 0.48f) * power, rand(0.75f, 1.28f) * power,
                rand(0.28f, 0.48f) * power, rand(0.75f, 1.28f) * power,
                rand(0f, TAU), rand(-1.3f, 1.3f),
                (i & 1) == 1 ? COL_SMOKE_DARK : COL_SMOKE_WARM, 0.50f, 0.12f, 0.48f,
                delay + rand(0f, 0.06f), rand(0.52f, 0.88f), rate, 0.5f, 0.5f);
        }

        // 2) 冲击烟圈
        if (power >= 0.9f) {
            spawnSimple("smoke_ring", false, x, y, 0.25f * power, 1.48f * power,
                rand(0f, TAU), rand(-0.6f, 0.6f), COL_SMOKE_WARM, 0.42f, delay + 0.02f, 0.54f, rate);
        }

        // 3) 翻滚加色湍流火团
        for (int i = 0; i < fN; i++) {
            float a = rand(0f, TAU);
            float sp = rand(24f, 128f) * power;
            int col = (i % 3 == 0) ? COL_GOLD : ((i & 1) == 1 ? mainCol : subCol);
            spawn((i & 1) == 1 ? "fire_a" : "fire_b", true,
                x + rand(-12f, 12f) * power * unit, y + rand(-12f, 12f) * power * unit,
                (float) Math.cos(a) * sp, (float) Math.sin(a) * sp, 0f, 0.90f,
                rand(0.24f, 0.42f) * power, rand(0.68f, 1.18f) * power,
                rand(0.24f, 0.42f) * power, rand(0.68f, 1.18f) * power,
                rand(0f, TAU), rand(-2.2f, 2.2f),
                col, 0.85f, 0.08f, 0.36f,
                delay + rand(0f, 0.05f), rand(0.32f, 0.56f), rate, 0.5f, 0.5f);
        }

        // 4) 爆炸放射焦痕
        spawnSimple("scorch", true, x, y, 0.25f * power, 1.15f * power,
            rand(0f, TAU), rand(-0.5f, 0.5f), mainCol, 0.90f, delay, 0.36f, rate);

        // 5) 暖白闪核与镜头炫光
        spawnSimple("glow", true, x, y, 0.32f * power, 0.95f * power, 0f, 0f, COL_IVORY, 0.86f, delay, 0.24f, rate);
        spawn("flare", true, x, y, 0f, 0f, 0f, 1f,
            0.45f * power, 1.75f * power, 0.25f * power, 0.55f * power,
            rand(-0.22f, 0.22f), 0f, COL_IVORY, 0.84f, 0.05f, 0.30f, delay, 0.28f, rate, 0.5f, 0.5f);

        // 6) 冲击波环
        spawnSimple("circle_ring", true, x, y, 0.16f * power, 1.42f * power, 0f, 0f, ringCol, 0.88f, delay, 0.38f, rate);
        if (power >= 1.15f) {
            spawnSimple("circle_halo", true, x, y, 0.20f * power, 1.85f * power, 0f, 0f, mainCol, 0.65f, delay + 0.05f, 0.48f, rate);
        }

        // 7) 飞溅装甲碎屑
        int debN = power >= 1.15f ? 3 : 2;
        for (int i = 0; i < debN; i++) {
            float a = dirAng != null ? dirAng + rand(-0.95f, 0.95f) : rand(0f, TAU);
            float sp = rand(75f, 190f) * power;
            spawn("debris", i != 0, x, y,
                (float) Math.cos(a) * sp, (float) Math.sin(a) * sp, 220f, 0.94f,
                0.32f * power, 0.72f * power, 0.32f * power, 0.72f * power,
                rand(0f, TAU), rand(-3.5f, 3.5f),
                i == 0 ? COL_SLATE : COL_GOLD, i == 0 ? 0.68f : 0.82f, 0.06f, 0.45f,
                delay, rand(0.45f, 0.72f), rate, 0.5f, 0.5f);
        }
    }

    public void trigger(FxEvent ev, CoordProvider coords, PlayerState[] players, boolean fast) {
        if (ev == null || coords == null) return;
        float rate = fast ? 1.55f : 1f;
        float midX = stageW * 0.5f;
        float midY = stageH * 0.43f;

        PointF a = ev.fromSeat >= 0 ? coords.shipCenter(ev.fromSeat) : new PointF(midX, midY);
        PointF b;
        if (ev.toSeat >= 0) {
            b = coords.shipCenter(ev.toSeat);
        } else if (ev.type == FxEvent.Type.TETHER_PULL || ev.type == FxEvent.Type.FLY_CARD) {
            b = new PointF(midX, midY);
        } else {
            b = new PointF(a.x, a.y);
        }

        if (ev.type == FxEvent.Type.DODGE_WARP || ev.type == FxEvent.Type.SHIELD_HEX) {
            if (ev.fromSeat == ev.toSeat) {
                PointF prev = incoming.get(ev.toSeat);
                if (prev != null) a = new PointF(prev.x, prev.y);
                else a = new PointF(midX, midY);
            }
        }

        float x = a.x, y = a.y, u = b.x, v = b.y;
        float ang = (float) Math.atan2(v - y, u - x);
        float dx = (float) Math.cos(ang);
        float dy = (float) Math.sin(ang);
        float dist = (float) Math.hypot(u - x, v - y);
        int evRgb = (ev.color & 0x00FFFFFF) != 0 ? (ev.color & 0x00FFFFFF) : COL_GOLD;
        String label = ev.label != null ? ev.label : "";

        if (ev.type == FxEvent.Type.LASER_BEAM || ev.type == FxEvent.Type.HEAVY_BEAM
                || ev.type == FxEvent.Type.OVERLOAD_BEAM || ev.type == FxEvent.Type.MISSILE_ARC
                || ev.type == FxEvent.Type.FIRE_CORONA) {
            if (ev.toSeat >= 0) incoming.put(ev.toSeat, new PointF(x, y));
        }

        switch (ev.type) {
            case FLY_CARD:
                spawn("star", true, x, y, (u - x) * 2.0f / unit, (v - y) * 2.0f / unit - 60f, 0f, 1f,
                    0.22f, 0.42f, 0.22f, 0.42f, 0f, 4f, COL_GOLD, 0.65f, 0.1f, 0.5f, 0f, 0.28f, rate, 0.5f, 0.5f);
                break;

            case LASER_BEAM: {
                spawnSimple("magic_lock", true, x, y, 0.58f, 0.20f, ang, 4.5f, COL_CYAN, 0.72f, 0f, 0.18f, rate);
                spawnMuzzle(x, y, ang, COL_CYAN, 0.55f, 0.12f, rate, false);
                spawnBeam(x + dx * 22f * unit, y + dy * 22f * unit, u, v, "trace", 34f, COL_CYAN, 0.85f, 0.13f, 0.22f, rate);
                spawnBeam(x + dx * 22f * unit, y + dy * 22f * unit, u, v, "trace", 13f, COL_IVORY, 0.95f, 0.13f, 0.18f, rate);
                spawnExplosion(u, v, 0.78f, 0.19f, rate, COL_CYAN, COL_AMBER, COL_CYAN, 3, 3, ang);
                break;
            }

            case HEAVY_BEAM: {
                float px = -dy * 12f * unit;
                float py = dx * 12f * unit;
                spawnSimple("magic_lock", true, x, y, 0.72f, 0.26f, 0f, -4f, COL_GOLD, 0.78f, 0f, 0.26f, rate);
                for (int s : new int[]{-1, 1}) {
                    spawnMuzzle(x + px * s, y + py * s, ang, COL_AMBER, 0.68f, 0.20f, rate, true);
                    spawnBeam(x + px * s + dx * 24f * unit, y + py * s + dy * 24f * unit,
                        u + px * s * 0.4f, v + py * s * 0.4f, "trace", 32f, COL_AMBER, 0.88f, 0.22f, 0.28f, rate);
                    spawnBeam(x + px * s + dx * 24f * unit, y + py * s + dy * 24f * unit,
                        u + px * s * 0.4f, v + py * s * 0.4f, "trace", 12f, COL_IVORY, 0.94f, 0.22f, 0.22f, rate);
                }
                spawnBeam(x + dx * 20f * unit, y + dy * 20f * unit, u, v, "spark_bolt", 46f, COL_GOLD, 0.85f, 0.23f, 0.24f, rate);
                spawnExplosion(u, v, 1.18f, 0.29f, rate, COL_AMBER, COL_CRIMSON, COL_GOLD, 5, 6, ang);
                break;
            }

            case OVERLOAD_BEAM: {
                spawnSimple("twirl", true, x, y, 0.88f, 0.22f, 0f, 7.5f, COL_GOLD, 0.85f, 0f, 0.34f, rate);
                spawnSimple("spark_arc", true, x, y, 0.45f, 0.78f, rand(0f, TAU), 3f, COL_AMBER, 0.78f, 0.10f, 0.26f, rate);
                spawnMuzzle(x, y, ang, COL_AMBER, 0.95f, 0.32f, rate, true);
                spawnBeam(x + dx * 24f * unit, y + dy * 24f * unit, u, v, "trace", 72f, COL_VERMILION, 0.75f, 0.34f, 0.36f, rate);
                spawnBeam(x + dx * 24f * unit, y + dy * 24f * unit, u, v, "trace", 40f, COL_GOLD, 0.92f, 0.34f, 0.32f, rate);
                spawnBeam(x + dx * 24f * unit, y + dy * 24f * unit, u, v, "trace", 16f, COL_IVORY, 0.98f, 0.34f, 0.26f, rate);
                spawnBeam(x + dx * 20f * unit, y + dy * 20f * unit, u, v, "spark_bolt", 64f, COL_GOLD, 0.92f, 0.35f, 0.26f, rate);
                spawnBeam(x + dx * 20f * unit, y + dy * 20f * unit, u, v, "spark_bolt", 52f, COL_IVORY, 0.85f, 0.41f, 0.22f, rate);
                spawnExplosion(u, v, 1.48f, 0.42f, rate, COL_AMBER, COL_CRIMSON, COL_GOLD, 6, 8, ang);
                break;
            }

            case MISSILE_ARC: {
                float side = (dy * (x - midX) - dx * (y - midY)) >= 0f ? 1f : -1f;
                float dur = 1.05f;
                float sx0 = x - dy * 42f * side * unit;
                float sy0 = y + dx * 42f * side * unit;
                spawnSimple("smoke_a", false, sx0, sy0, 0.22f, 0.65f, rand(0f, TAU), 1f, COL_IVORY, 0.45f, 0.16f, 0.45f, rate);
                spawnMuzzle(sx0, sy0, ang, COL_AMBER, 0.48f, 0.16f, rate, false);

                CurveEmitter em = new CurveEmitter();
                em.isMissile = true;
                em.x = x; em.y = y; em.u = u; em.v = v;
                em.ang = ang; em.dx = dx; em.dy = dy; em.dist = dist; em.side = side;
                em.dur = dur; em.rate = rate;
                emitters.add(em);

                spawnExplosion(u, v, 1.28f, 0.64f * dur, rate, COL_AMBER, COL_CRIMSON, COL_CRIMSON, 5, 7, ang);
                break;
            }

            case FIRE_CORONA: {
                float dur = 0.95f;
                spawnSimple("twirl", true, x, y, 0.28f, 0.78f, 0f, 6f, COL_AMBER, 0.82f, 0f, 0.44f, rate);
                spawnSimple("fire_a", true, x, y, 0.26f, 0.68f, 0f, 2.5f, COL_CRIMSON, 0.82f, 0f, 0.40f, rate);

                CurveEmitter em = new CurveEmitter();
                em.isMissile = false;
                em.x = x; em.y = y; em.u = u; em.v = v;
                em.ang = ang; em.dx = dx; em.dy = dy; em.dist = dist;
                em.dur = dur; em.rate = rate;
                emitters.add(em);

                spawnExplosion(u, v, 1.15f, 0.54f * dur, rate, COL_AMBER, COL_CRIMSON, COL_AMBER, 4, 7, ang);
                for (int i = 0; i < 4; i++) {
                    spawn("flame_wisp", true,
                        u + rand(-34f, 34f) * unit, v + rand(-18f, 26f) * unit,
                        0f, rand(-62f, -32f), 0f, 1f,
                        0.26f, 0.68f, 0.26f, 0.68f, rand(-0.4f, 0.4f), rand(-1.2f, 1.2f),
                        (i & 1) == 1 ? COL_AMBER : COL_CRIMSON, 0.72f, 0.12f, 0.45f,
                        0.56f * dur + i * 0.06f, 0.48f, rate, 0.5f, 0.5f);
                }
                break;
            }

            case DODGE_WARP: {
                float fx = u - dx * 38f * unit;
                float fy = v - dy * 38f * unit;
                spawnSimple("circle_halo", true, u, v, 0.35f, 0.96f, 0f, 0f, COL_CYAN, 0.85f, 0f, 0.44f, rate);
                spawn("slash_arc", true, fx, fy, 0f, 0f, 0f, 1f,
                    0.45f, 0.88f, 0.42f, 0.78f, ang + PI * 0.5f, 0f,
                    COL_CYAN, 0.95f, 0.08f, 0.40f, 0.06f, 0.32f, rate, 0.5f, 0.5f);
                spawn("flare", true, fx, fy, 0f, 0f, 0f, 1f,
                    0.30f, 0.95f, 0.20f, 0.35f, ang + PI * 0.4f, 0f,
                    COL_IVORY, 0.85f, 0.06f, 0.35f, 0.12f, 0.24f, rate, 0.5f, 0.5f);
                break;
            }

            case SHIELD_HEX: {
                boolean iron = (ev.card != null && "renwang".equals(ev.card.def.id)) || label.contains("玄钢");
                int cMain = iron ? COL_GOLD : COL_CYAN;
                spawnSimple("magic_orb", true, u, v, 0.45f, 1.05f, 0f, 2.2f, cMain, 0.82f, 0f, 0.62f, rate);
                spawnSimple("light_ring", true, u, v, 0.32f, 1.15f, 0f, -1.8f, cMain, 0.62f, 0f, 0.56f, rate);
                spawnSimple("slash_arc", true, u - dx * 42f * unit, v - dy * 42f * unit, 0.50f, 0.98f,
                    ang + PI * 0.5f, 0f, COL_IVORY, 0.90f, 0.18f, 0.32f, rate);
                if (!iron) {
                    spawnSimple("spark_arc", true, u, v, 0.52f, 0.95f, rand(0f, TAU), 2.5f, COL_CYAN, 0.78f, 0.16f, 0.34f, rate);
                } else {
                    spawnSimple("circle_ring", true, u, v, 0.35f, 1.12f, 0f, 0f, COL_BRASS, 0.88f, 0.18f, 0.36f, rate);
                }
                break;
            }

            case NULLIFY_BREAK: {
                spawnSimple("magic_orb", true, x, y, 0.35f, 0.85f, 0f, 3.5f, COL_CYAN, 0.82f, 0f, 0.52f, rate);
                spawnBeam(x, y, midX, midY - 78f * unit, "trace", 20f, COL_CYAN, 0.78f, 0.14f, 0.28f, rate);
                spawn("slash_crescent", true, midX, midY, 0f, 0f, 0f, 1f,
                    0.65f, 1.15f, 0.45f, 1.65f, -0.18f, 0f, COL_CYAN, 0.95f, 0.08f, 0.40f, 0.22f, 0.32f, rate, 0.5f, 0.5f);
                spawn("slash_crescent", true, midX, midY, 0f, 0f, 0f, 1f,
                    0.32f, 0.60f, 0.45f, 1.55f, -0.18f, 0f, COL_IVORY, 0.95f, 0.08f, 0.35f, 0.23f, 0.24f, rate, 0.5f, 0.5f);
                spawn("flare", true, midX, midY, 0f, 0f, 0f, 1f,
                    0.40f, 1.65f, 0.22f, 0.45f, PI * 0.5f, 0f, COL_IVORY, 0.92f, 0.06f, 0.35f, 0.28f, 0.28f, rate, 0.5f, 0.5f);
                spawnSimple("spark_arc", true, midX, midY, 0.40f, 1.08f, rand(0f, TAU), 0f, COL_CYAN, 0.82f, 0.28f, 0.36f, rate);
                for (int i = 0; i < 6; i++) {
                    float a2 = rand(0f, TAU);
                    float sp = rand(80f, 210f);
                    spawn("star", true, midX, midY, (float) Math.cos(a2) * sp, (float) Math.sin(a2) * sp, 0f, 0.92f,
                        0.24f, 0.06f, 0.24f, 0.06f, 0f, rand(-5f, 5f),
                        (i & 1) == 1 ? COL_CYAN : COL_GOLD, 0.90f, 0.08f, 0.45f, 0.29f, 0.42f, rate, 0.5f, 0.5f);
                }
                break;
            }

            case METEOR_RAIN: {
                for (int i = 0; i < 10; i++) {
                    float dly = 0.18f + i * 0.095f;
                    float tx = stageW * (0.10f + 0.80f * (((i * 23 + 7) % 13) / 13f));
                    float ty = stageH * (0.28f + 0.52f * (((i * 11 + 3) % 11) / 11f));
                    float sx = tx + 240f * unit;
                    float sy = ty - 300f * unit;
                    float mang = (float) Math.atan2(ty - sy, tx - sx);
                    spawn("trace", true, sx, sy, (tx - sx) / (0.28f * unit), (ty - sy) / (0.28f * unit), 0f, 1f,
                        0.35f, 0.14f, 1.05f, 1.35f, mang + PI * 0.5f, 0f, COL_AMBER, 0.82f, 0.08f, 0.30f, dly, 0.28f, rate, 0.5f, 0.5f);
                    spawn("fire_a", true, sx, sy, (tx - sx) / (0.28f * unit), (ty - sy) / (0.28f * unit), 0f, 1f,
                        0.22f, 0.38f, 0.22f, 0.38f, 0f, 4f, COL_GOLD, 0.88f, 0.08f, 0.40f, dly, 0.28f, rate, 0.5f, 0.5f);
                    if ((i & 1) == 0) {
                        spawnExplosion(tx, ty, 0.78f, dly + 0.27f, rate, COL_AMBER, COL_CRIMSON, COL_GOLD, 3, 4, null);
                    } else {
                        spawnSimple("scorch", true, tx, ty, 0.20f, 0.72f, rand(0f, TAU), 0f, COL_AMBER, 0.82f, dly + 0.27f, 0.30f, rate);
                    }
                }
                break;
            }

            case GRAVITY_WAVE: {
                spawn("light_ring", true, midX, midY, 0f, 0f, 0f, 1f,
                    0.40f, 3.10f, 0.28f, 2.00f, 0f, 1.8f, COL_CRIMSON, 0.62f, 0.12f, 0.50f, 0f, 0.95f, rate, 0.5f, 0.5f);
                spawn("circle_ring", true, midX, midY, 0f, 0f, 0f, 1f,
                    0.30f, 3.40f, 0.20f, 2.20f, 0f, 0f, COL_VERMILION, 0.72f, 0.10f, 0.45f, 0.14f, 0.75f, rate, 0.5f, 0.5f);
                for (int d : new int[]{-1, 0, 1}) {
                    float sy = midY + (d * 94f - 55f) * unit;
                    float dly = 0.28f + Math.abs(d) * 0.08f;
                    spawn("trace", true, -80f * unit, sy, 1950f, 165f, 0f, 1f,
                        0.55f, 0.25f, 1.80f, 2.10f, 0.08f + PI * 0.5f, 0f,
                        COL_CRIMSON, 0.78f, 0.08f, 0.40f, dly, 0.68f, rate, 0.5f, 0.5f);
                    spawn("flare", true, stageW * 0.5f, midY + d * 80f * unit, 0f, 0f, 0f, 1f,
                        0.30f, 2.20f, 0.18f, 0.38f, 0f, 0f, COL_AMBER, 0.68f, 0.08f, 0.40f, dly + 0.26f, 0.30f, rate, 0.5f, 0.5f);
                }
                break;
            }

            case DUEL_CLASH: {
                float mx = (x + u) * 0.5f;
                float my = (y + v) * 0.5f;
                spawnMuzzle(x, y, ang, COL_CRIMSON, 0.70f, 0.12f, rate, true);
                spawnMuzzle(u, v, ang + PI, COL_CYAN, 0.70f, 0.12f, rate, true);
                spawnBeam(x + dx * 20f * unit, y + dy * 20f * unit, mx, my, "trace", 34f, COL_CRIMSON, 0.90f, 0.14f, 0.52f, rate);
                spawnBeam(u - dx * 20f * unit, v - dy * 20f * unit, mx, my, "trace", 34f, COL_CYAN, 0.90f, 0.14f, 0.52f, rate);
                for (int i = 0; i < 4; i++) {
                    float dly = 0.20f + i * 0.11f;
                    spawnSimple("spark_arc", true, mx + rand(-14f, 14f) * unit, my + rand(-14f, 14f) * unit,
                        0.42f, 0.95f, rand(0f, TAU), rand(-4f, 4f), (i & 1) == 1 ? COL_CYAN : COL_CRIMSON, 0.85f, dly, 0.18f, rate);
                    spawn("flare", true, mx, my, 0f, 0f, 0f, 1f,
                        0.50f, 1.45f, 0.25f, 0.45f, rand(-0.5f, 0.5f), 0f, COL_GOLD, 0.88f, 0.06f, 0.35f, dly, 0.16f, rate, 0.5f, 0.5f);
                }
                spawnExplosion(mx, my, 1.25f, 0.65f, rate, COL_GOLD, COL_AMBER, COL_GOLD, 4, 5, null);
                break;
            }

            case LOCK_RING: {
                spawnSimple("magic_lock", true, u, v, 1.60f, 0.85f, 0f, 2.6f, COL_GOLD, 0.90f, 0f, 0.82f, rate);
                spawnSimple("magic_orb", true, u, v, 1.40f, 0.92f, 0f, -1.8f, COL_BRASS, 0.72f, 0.10f, 0.75f, rate);
                spawnSimple("circle_ring", true, u, v, 0.20f, 1.32f, 0f, 0f, COL_GOLD, 0.90f, 0.34f, 0.42f, rate);
                spawn("flare", true, u, v, 0f, 0f, 0f, 1f,
                    0.30f, 1.30f, 0.20f, 0.42f, 0f, 0f, COL_IVORY, 0.88f, 0.06f, 0.35f, 0.34f, 0.28f, rate, 0.5f, 0.5f);
                break;
            }

            case SWAP_PORTAL: {
                spawnSimple("twirl", true, x, y, 0.32f, 0.92f, 0f, 5.2f, COL_GOLD, 0.84f, 0f, 0.78f, rate);
                spawnSimple("magic_orb", true, x, y, 0.30f, 0.82f, 0f, -2.5f, COL_BRASS, 0.65f, 0f, 0.76f, rate);
                spawnSimple("twirl", true, u, v, 0.32f, 0.92f, 0f, -5.2f, COL_GOLD, 0.84f, 0f, 0.78f, rate);
                spawnSimple("magic_orb", true, u, v, 0.30f, 0.82f, 0f, 2.5f, COL_BRASS, 0.65f, 0f, 0.76f, rate);
                for (int i = 0; i < 6; i++) {
                    float dly = 0.16f + i * 0.06f;
                    boolean rev = (i & 1) == 1;
                    float sx = rev ? u : x;
                    float sy = rev ? v : y;
                    float tx = rev ? x : u;
                    float ty = rev ? y : v;
                    spawn("star", true, sx, sy,
                        (tx - sx) / (0.45f * unit), (ty - sy) / (0.45f * unit) + (rev ? 75f : -75f),
                        rev ? -320f : 320f, 1f,
                        0.28f, 0.10f, 0.28f, 0.10f, 0f, 6f, COL_GOLD, 0.88f, 0.08f, 0.45f, dly, 0.45f, rate, 0.5f, 0.5f);
                }
                break;
            }

            case GARDEN_ARRAY: {
                spawnSimple("magic_orb", true, midX, midY, 0.50f, 2.35f, 0f, 1.1f, COL_JADE, 0.78f, 0f, 1.20f, rate);
                spawnSimple("light_ring", true, midX, midY, 0.40f, 2.60f, 0f, -0.9f, COL_DEEP_JADE, 0.52f, 0f, 1.15f, rate);
                if (players != null) {
                    int idx = 0;
                    for (PlayerState ps : players) {
                        if (ps == null || !ps.alive) continue;
                        PointF sp = coords.shipCenter(ps.seat);
                        float dly = 0.32f + idx * 0.14f;
                        spawnBeam(midX, midY, sp.x, sp.y, "trace", 18f, COL_JADE, 0.72f, dly - 0.14f, 0.30f, rate);
                        spawnSimple("circle_halo", true, sp.x, sp.y, 0.28f, 1.02f, 0f, 0f, COL_JADE, 0.85f, dly, 0.52f, rate);
                        for (int j = 0; j < 3; j++) {
                            spawn("flame_wisp", true, sp.x + rand(-26f, 26f) * unit, sp.y + 18f * unit,
                                0f, rand(-78f, -42f), 0f, 1f, 0.20f, 0.52f, 0.20f, 0.52f, rand(-0.4f, 0.4f), 0f,
                                j == 0 ? COL_GOLD : COL_JADE, 0.70f, 0.12f, 0.48f, dly + j * 0.05f, 0.55f, rate, 0.5f, 0.5f);
                        }
                        idx++;
                    }
                }
                break;
            }

            case SCAN_RING: {
                spawnSimple("light_ring", true, u, v, 0.28f, 1.15f, 0f, 3.4f, COL_CYAN, 0.75f, 0f, 0.58f, rate);
                spawnSimple("magic_lock", true, u, v, 0.95f, 0.38f, 0f, -4.2f, COL_GOLD, 0.85f, 0.12f, 0.44f, rate);
                spawnSimple("star", true, u, v, 0.18f, 0.65f, 0f, 2.5f, COL_IVORY, 0.85f, 0.22f, 0.32f, rate);
                break;
            }

            case TETHER_PULL: {
                boolean elec = label.contains("电磁");
                boolean breaks = elec || ev.toSeat < 0 || label.contains("拆毁");
                int cCol = elec ? COL_CYAN : COL_GOLD;
                spawnBeam(x, y, u, v, "spark_bolt", elec ? 52f : 34f, cCol, 0.88f, 0.14f, 0.45f, rate);
                if (breaks) {
                    float mx = (x + u) * 0.5f;
                    float my = (y + v) * 0.5f;
                    spawnSimple("slash_crescent", true, mx, my, 0.45f, 1.05f, ang + 0.6f, 0f, cCol, 0.92f, 0.46f, 0.28f, rate);
                    spawnSimple("spark_arc", true, mx, my, 0.40f, 1.02f, rand(0f, TAU), 0f, cCol, 0.85f, 0.46f, 0.34f, rate);
                    spawnSimple("debris", true, mx, my, 0.30f, 0.82f, 0f, 3f, COL_GOLD, 0.80f, 0.46f, 0.42f, rate);
                } else {
                    spawnSimple("twirl", true, u, v, 0.25f, 0.72f, 0f, 5f, COL_CYAN, 0.78f, 0.18f, 0.52f, rate);
                }
                break;
            }

            case OVERLOAD_AURA: {
                spawnSimple("twirl", true, u, v, 1.15f, 0.28f, 0f, 7.2f, COL_GOLD, 0.86f, 0f, 0.58f, rate);
                spawnSimple("spark_arc", true, u, v, 0.45f, 0.92f, rand(0f, TAU), 3f, COL_AMBER, 0.82f, 0.14f, 0.45f, rate);
                spawnSimple("circle_ring", true, u, v, 0.20f, 1.15f, 0f, 0f, COL_GOLD, 0.92f, 0.48f, 0.34f, rate);
                spawn("flare", true, u, v, 0f, 0f, 0f, 1f,
                    0.35f, 1.45f, 0.20f, 0.45f, 0f, 0f, COL_IVORY, 0.92f, 0.06f, 0.35f, 0.48f, 0.26f, rate, 0.5f, 0.5f);
                break;
            }

            case HEAL_BLOOM: {
                spawnSimple("magic_orb", true, u, v, 0.35f, 1.05f, 0f, 1.8f, COL_JADE, 0.84f, 0f, 0.78f, rate);
                spawnSimple("circle_halo", true, u, v, 0.22f, 1.12f, 0f, 0f, COL_JADE, 0.78f, 0.08f, 0.62f, rate);
                for (int i = 0; i < 5; i++) {
                    spawn((i & 1) == 1 ? "flame_wisp" : "star", true,
                        u + rand(-34f, 34f) * unit, v + rand(-6f, 28f) * unit,
                        0f, rand(-85f, -45f), 0f, 1f, 0.22f, 0.46f, 0.22f, 0.46f, 0f, rand(-2f, 2f),
                        i == 0 ? COL_GOLD : COL_JADE, 0.82f, 0.12f, 0.48f, i * 0.06f, 0.62f, rate, 0.5f, 0.5f);
                }
                break;
            }

            case HURT_FLASH: {
                spawnExplosion(u, v, 0.72f, 0f, rate, COL_AMBER, COL_CRIMSON, COL_AMBER, 2, 3, ang);
                break;
            }

            case STAMP_SLAM: {
                spawnSimple("magic_orb", true, u, v, 0.42f, 0.92f, 0f, 2.4f, evRgb, 0.76f, 0f, 0.56f, rate);
                spawnSimple("circle_ring", true, u, v, 0.22f, 1.00f, 0f, 0f, evRgb, 0.82f, 0f, 0.42f, rate);
                break;
            }

            case DEATH_STAMP: {
                float[][] pts = {{-42f, -12f, 0.06f}, {35f, 17f, 0.17f}, {-7f, 23f, 0.28f}};
                float dur = 1.65f;
                for (float[] pt : pts) {
                    float px = u + pt[0] * unit;
                    float py = v + pt[1] * unit;
                    spawnExplosion(px, py, 0.72f, pt[2] * dur, rate, COL_AMBER, COL_CRIMSON, COL_GOLD, 3, 4, null);
                    spawnSimple("spark_arc", true, px, py, 0.35f, 0.82f, rand(0f, TAU), 0f, COL_CYAN, 0.75f, pt[2] * dur, 0.26f, rate);
                }
                spawnExplosion(u, v, 1.68f, 0.41f * dur, rate, COL_AMBER, COL_CRIMSON, COL_GOLD, 7, 9, null);
                spawnSimple("smoke_ring", false, u, v, 0.35f, 2.35f, rand(0f, TAU), 0.4f, COL_SMOKE_DARK, 0.48f, 0.44f * dur, 0.88f, rate);
                spawnSimple("circle_ring", true, u, v, 0.25f, 2.45f, 0f, 0f, COL_CRIMSON, 0.82f, 0.45f * dur, 0.62f, rate);
                break;
            }

            default:
                break;
        }
    }

    public void update(float dt, PlayerState[] players, CoordProvider coords) {
        if (dt <= 0f) return;

        // 低血战损间歇体积烟雾与火星
        if (players != null && coords != null) {
            for (int i = 0; i < players.length && i < 4; i++) {
                PlayerState p = players[i];
                if (p == null || !p.alive) continue;
                if (p.hp <= 1 || (p.maxHp >= 4 && p.hp <= 2)) {
                    dmgSmokeTimers[i] -= dt;
                    if (dmgSmokeTimers[i] <= 0f) {
                        dmgSmokeTimers[i] = p.hp <= 1 ? rand(0.20f, 0.36f) : rand(0.48f, 0.82f);
                        PointF sp = coords.shipCenter(i);
                        spawn("smoke_a", false,
                            sp.x + rand(-18f, 18f) * unit, sp.y + rand(-12f, 12f) * unit,
                            rand(-14f, 14f), rand(-34f, -18f), 0f, 0.96f,
                            0.14f, 0.42f, 0.14f, 0.42f, rand(0f, TAU), rand(-1.2f, 1.2f),
                            COL_SMOKE_DARK, 0.36f, 0.15f, 0.50f, 0f, 0.78f, 1f, 0.5f, 0.5f);
                        if (p.hp <= 1 && rng.nextFloat() < 0.55f) {
                            spawn("fire_a", true,
                                sp.x + rand(-16f, 16f) * unit, sp.y + rand(-10f, 10f) * unit,
                                rand(-18f, 18f), rand(-40f, -16f), 0f, 1f,
                                0.12f, 0.24f, 0.12f, 0.24f, rand(0f, TAU), 0f,
                                COL_AMBER, 0.62f, 0.10f, 0.45f, 0f, 0.28f, 1f, 0.5f, 0.5f);
                        }
                    }
                }
            }
        }

        // 推进曲线动态发射器（追踪弹尾焰与烈焰流）
        for (int i = emitters.size() - 1; i >= 0; i--) {
            CurveEmitter em = emitters.get(i);
            em.t += dt * em.rate;
            float nt = em.t / em.dur;
            if (em.isMissile) {
                if (nt >= 0.16f && nt <= 0.64f) {
                    em.acc += dt * em.rate;
                    if (em.acc >= 0.025f) {
                        em.acc = 0f;
                        float q = clamp01((nt - 0.16f) / 0.48f);
                        float lx = em.dist * q * q;
                        float arc = Math.min(156f * unit, em.dist * 0.38f);
                        float ly = em.side * (42f * unit * (1f - q) + arc * (float) Math.sin(PI * q));
                        float wx = em.x + em.dx * lx - em.dy * ly;
                        float wy = em.y + em.dy * lx + em.dx * ly;
                        float tang = em.ang + (float) Math.atan2(
                            em.side * (-42f * unit + arc * PI * (float) Math.cos(PI * q)),
                            Math.max(1f, 2f * em.dist * q));
                        spawn("smoke_a", false, wx, wy,
                            -(float) Math.cos(tang) * 26f + rand(-12f, 12f),
                            -(float) Math.sin(tang) * 26f + rand(-12f, 12f),
                            0f, 0.94f, 0.16f, 0.56f, 0.16f, 0.56f,
                            rand(0f, TAU), rand(-1.5f, 1.5f), COL_SMOKE_WARM, 0.44f, 0.10f, 0.45f,
                            0f, 0.52f, em.rate, 0.5f, 0.5f);
                        spawn("flame_jet", true,
                            wx - (float) Math.cos(tang) * 14f * unit, wy - (float) Math.sin(tang) * 14f * unit,
                            0f, 0f, 0f, 1f, 0.22f, 0.08f, 0.34f, 0.14f,
                            tang - PI * 0.5f, 0f, COL_AMBER, 0.88f, 0.05f, 0.40f,
                            0f, 0.14f, em.rate, 0.5f, 0.5f);
                    }
                }
            } else {
                if (nt >= 0.24f && nt <= 0.58f) {
                    em.acc += dt * em.rate;
                    if (em.acc >= 0.028f) {
                        em.acc = 0f;
                        float q = clamp01((nt - 0.24f) / 0.34f);
                        float px = em.x + (em.u - em.x) * q + rand(-10f, 10f) * unit;
                        float py = em.y + (em.v - em.y) * q + rand(-10f, 10f) * unit;
                        spawn(rng.nextFloat() > 0.4f ? "flame_wisp" : "fire_b", true, px, py,
                            em.dx * 55f, em.dy * 55f - 18f, 0f, 1f,
                            0.26f, 0.64f, 0.26f, 0.64f, rand(0f, TAU), rand(-2f, 2f),
                            rng.nextFloat() > 0.45f ? COL_AMBER : COL_CRIMSON, 0.78f, 0.10f, 0.45f,
                            0f, 0.34f, em.rate, 0.5f, 0.5f);
                    }
                }
            }
            if (nt >= 1f) emitters.remove(i);
        }

        // 推进全部粒子精灵
        for (int i = sprites.size() - 1; i >= 0; i--) {
            SpriteFx s = sprites.get(i);
            float step = dt * s.rate;
            if (s.delay > 0f) {
                s.delay -= step;
                continue;
            }
            s.t += step;
            if (s.t >= s.life) {
                sprites.remove(i);
                continue;
            }
            float damp = s.drag < 1f ? (float) Math.pow(s.drag, step * 60f) : 1f;
            s.vx = (s.vx + s.ax * step) * damp;
            s.vy = (s.vy + s.ay * step) * damp;
            s.x += s.vx * step;
            s.y += s.vy * step;
            s.rot += s.vrot * step;
        }
    }

    /** 绘制战舰常驻微光氛围（行动八星环、蓄能涡流、引擎呼吸光、护甲光晕） */
    public void drawAmbient(Canvas c, PlayerState[] players, int turnSeat, CoordProvider coords, float time) {
        if (players == null || coords == null) return;
        Bitmap orb = textures.get("magic_orb");
        Bitmap twirl = textures.get("twirl");
        Bitmap glow = textures.get("glow");
        Bitmap halo = textures.get("circle_halo");

        for (int i = 0; i < players.length && i < 4; i++) {
            PlayerState p = players[i];
            if (p == null || !p.alive) continue;
            PointF pt = coords.shipCenter(i);
            float sz = coords.shipSize(i);
            float ang = coords.shipAngle(i);
            float sc = sz / 192f;

            if (i == turnSeat && orb != null) {
                float pulse = 1f + (float) Math.sin(time * 3.1f) * 0.04f;
                drawSingle(c, orb, true, pt.x, pt.y, sc * 1.18f * pulse, sc * 1.18f * pulse,
                    time * 0.42f, COL_GOLD, 0.24f + (float) Math.sin(time * 3.1f) * 0.06f, 0.5f, 0.5f);
            }
            if (p.drunk && twirl != null) {
                float pulse = 0.98f + (float) Math.sin(time * 5.2f) * 0.06f;
                drawSingle(c, twirl, true, pt.x, pt.y, sc * pulse, sc * pulse,
                    -time * 2.2f, COL_AMBER, 0.44f + (float) Math.sin(time * 5.2f) * 0.10f, 0.5f, 0.5f);
            }
            if (glow != null) {
                float tx = pt.x - (float) Math.cos(ang) * sz * 0.43f;
                float ty = pt.y - (float) Math.sin(ang) * sz * 0.43f;
                float ep = 0.85f + (float) Math.sin(time * 12f + i * 2.1f) * 0.15f;
                drawSingle(c, glow, true, tx, ty, sc * 0.36f * ep, sc * 0.36f * ep,
                    0f, p.hp <= 1 ? COL_AMBER : COL_CYAN, 0.34f, 0.5f, 0.5f);
            }
            if (p.armor != null && halo != null) {
                drawSingle(c, halo, true, pt.x, pt.y, sc * 1.06f, sc * 1.06f,
                    0f, COL_CYAN, 0.13f + (float) Math.sin(time * 2.5f + i) * 0.04f, 0.5f, 0.5f);
            }
        }
    }

    /** 分层绘制所有活跃贴图特效（先普通暗烟层，再 GPU 加色辉光层） */
    public void drawForeground(Canvas c) {
        if (sprites.isEmpty()) return;
        for (int pass = 0; pass < 2; pass++) {
            boolean wantAdd = (pass == 1);
            for (int i = 0; i < sprites.size(); i++) {
                SpriteFx s = sprites.get(i);
                if (s.delay > 0f || s.additive != wantAdd) continue;
                float q = clamp01(s.t / s.life);
                float eq = easeOut3(q);
                float sx = s.sx0 + (s.sx1 - s.sx0) * eq;
                float sy = s.sy0 + (s.sy1 - s.sy0) * eq;
                float aMul = 1f;
                if (s.fadeIn > 0f && q < s.fadeIn) aMul = q / s.fadeIn;
                else if (q > s.fadeOut) aMul = clamp01((1f - q) / Math.max(0.01f, 1f - s.fadeOut));
                drawSingle(c, s.bmp, s.additive, s.x, s.y, sx, sy, s.rot, s.rgb, s.alpha * aMul, s.anchorX, s.anchorY);
            }
        }
    }

    private void drawSingle(Canvas c, Bitmap bmp, boolean additive,
                            float x, float y, float sx, float sy, float rotRad,
                            int rgb, float alpha, float ax, float ay) {
        int aInt = Math.round(clamp01(alpha) * 255f);
        if (aInt <= 2 || bmp == null) return;
        float w = bmp.getWidth() * sx;
        float h = bmp.getHeight() * sy;
        if (w <= 0.5f || h <= 0.5f) return;

        Paint pt = additive ? addPaint : normalPaint;
        pt.setColorFilter(colorFilter(rgb));
        pt.setAlpha(aInt);

        c.save();
        c.translate(x, y);
        if (rotRad != 0f) c.rotate((float) Math.toDegrees(rotRad));
        dstRect.set(-w * ax, -h * ay, w * (1f - ax), h * (1f - ay));
        c.drawBitmap(bmp, null, dstRect, pt);
        c.restore();
    }
}
