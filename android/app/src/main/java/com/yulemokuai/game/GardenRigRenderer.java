package com.yulemokuai.game;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * 《植灵庭院 · 奇植合演》原生安卓 60FPS 多关节骨骼与经典萌眼渲染器（1:1 复刻 Web v3.1）：
 * - PvZ 2/3 经典纯黑大高光萌眼 & 暖米黄半垂大小丧尸眼
 * - 四大流派 12 种迥异剪影骨骼动画
 * - 真·非线性慢节拍丧尸蹒跚拖步（垮步前扑 -> 重踩顿足 -> 僵腿拖地 -> 弓背歪头垂臂）
 * - 精确悬浮在帽子/防具正上方的可选血条
 */
public final class GardenRigRenderer {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF ovalTmp = new RectF();
    private final Path pathTmp = new Path();

    // Runtime entity records shared with GardenView
    public static final class Plant {
        public String type;
        public int row, col;
        public float x, y, hp, maxHp, phase, spawnScale = 0.2f;
        public float hitTimer, fireCd, fireCharge, fireKick;
        public float sunCd, sunGlow, sunPop, auraCd, fuseTimer, fuseProgress;
        public boolean exploded, alertTarget;
        public float lookX = 0.4f, lookY = 0f;
    }

    public static final class Zombie {
        public int uid;
        public String type;
        public int row;
        public float x, y, hp, maxHp, armorHp, maxArmorHp;
        public float walkPhase, clockAngle, steamCd = 0.3f;
        public float eatPhase, eatSfxCd, slowTimer;
        public float hitFlashBody, hitFlashArmor, hitPitch, hitPitchVel;
        public boolean eating, armLost, headLost, enraged, dying;
        public float surpriseTimer, fallProgress, fadeAlpha = 1f;
    }

    public static final class Debris {
        public String sprite;
        public float x, y, groundY, scale, vx, vy, rot, vrot, life, alpha = 1f;
        public int bounces;
    }

    public static float shambleCycle(float wp) {
        float u = (float) ((wp / (Math.PI * 2.0)) % 1.0);
        return u < 0f ? u + 1f : u;
    }

    public static float gaitVelocityFactor(Zombie z) {
        GardenData.ZombieDef def = GardenData.ZOMBIES.get(z.type);
        if (def == null) return 1f;
        GardenData.GaitDef g = (z.enraged && def.enragedGait != null) ? def.enragedGait : def.gait;
        float u = shambleCycle(z.walkPhase);
        if ("sprint".equals(g.mode)) {
            return 0.85f + 0.45f * Math.abs((float) Math.sin(u * Math.PI * 2.0));
        }
        if ("march".equals(g.mode)) {
            float s = (float) Math.pow(Math.abs(Math.sin(u * Math.PI * 2.0)), 1.5);
            return 0.35f + 1.15f * s;
        }
        if (u < 0.42f) {
            float t = u / 0.42f;
            return 0.45f + (float) Math.sin(t * Math.PI) * 1.65f;
        }
        if (u < 0.62f) return 0.18f;
        float t = (u - 0.62f) / 0.38f;
        return 0.14f + (float) Math.sin(t * Math.PI) * 0.42f;
    }

    private static float getBlink(float time, float phase) {
        float period = 3.5f + (phase % 1.6f);
        float cyc = (time + phase * 1.9f) % period;
        if (cyc < 0f) cyc += period;
        return cyc < 0.14f ? (float) Math.sin((cyc / 0.14f) * Math.PI) : 0f;
    }

    /** 经典 PvZ 2/3 纯黑大高光萌眼（支持自然眨眼、月牙笑眼与情绪眉） */
    public void drawCuteBeanEye(Canvas c, float x, float y, float rx, float ry,
                                float blink, float lookX, float lookY, String mood,
                                int color, int glowRim, int bottomTint, int browDir) {
        c.save();
        c.translate(x + lookX * 1.4f, y + lookY * 1.0f);

        if ("happy".equals(mood)) {
            p.setStyle(Paint.Style.STROKE);
            p.setColor(color);
            p.setStrokeWidth(Math.max(2.0f, rx * 0.42f));
            p.setStrokeCap(Paint.Cap.ROUND);
            ovalTmp.set(-rx * 1.05f, ry * 0.22f - rx * 1.05f, rx * 1.05f, ry * 0.22f + rx * 1.05f);
            c.drawArc(ovalTmp, 202f, 136f, false, p);
            c.restore();
            return;
        }
        if (blink > 0.80f) {
            p.setStyle(Paint.Style.STROKE);
            p.setColor(color);
            p.setStrokeWidth(Math.max(1.8f, rx * 0.36f));
            p.setStrokeCap(Paint.Cap.ROUND);
            pathTmp.reset();
            pathTmp.moveTo(-rx * 1.05f, 0.5f);
            pathTmp.quadTo(0f, ry * 0.38f, rx * 1.05f, 0.5f);
            c.drawPath(pathTmp, p);
            c.restore();
            return;
        }

        float openY = Math.max(0.22f, 1f - blink * 0.86f);
        c.save();
        c.scale(1f, openY);
        p.setStyle(Paint.Style.FILL);
        if (glowRim != 0) {
            p.setColor(glowRim);
            ovalTmp.set(-(rx + 1.3f), -(ry + 1.3f), rx + 1.3f, ry + 1.3f);
            c.drawOval(ovalTmp, p);
        }
        p.setColor(color);
        ovalTmp.set(-rx, -ry, rx, ry);
        c.drawOval(ovalTmp, p);

        if (bottomTint != 0) {
            p.setColor(bottomTint);
            ovalTmp.set(-rx * 0.58f, ry * 0.22f, rx * 0.58f, ry * 0.74f);
            c.drawOval(ovalTmp, p);
        }

        // Big crisp upper-left highlight + tiny lower-right sparkle
        p.setColor(Color.WHITE);
        float hx = -rx * 0.24f + lookX * 0.28f;
        float hy = -ry * 0.30f + lookY * 0.15f;
        ovalTmp.set(hx - rx * 0.38f, hy - ry * 0.34f, hx + rx * 0.38f, hy + ry * 0.34f);
        c.drawOval(ovalTmp, p);
        p.setColor(0xC8FFFFFF);
        c.drawCircle(rx * 0.30f, ry * 0.26f, Math.max(0.85f, rx * 0.18f), p);
        c.restore();

        if ("fierce".equals(mood)) {
            p.setStyle(Paint.Style.STROKE);
            p.setColor(color);
            p.setStrokeWidth(2.4f);
            p.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(-rx * 1.2f, -ry * (browDir > 0 ? 1.05f : 0.58f),
                rx * 1.2f, -ry * (browDir > 0 ? 0.58f : 1.05f), p);
        } else if ("worried".equals(mood)) {
            p.setStyle(Paint.Style.STROKE);
            p.setColor(color);
            p.setStrokeWidth(2.0f);
            p.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(-rx * 1.1f, -ry * (browDir > 0 ? 0.72f : 1.22f),
                rx * 1.1f, -ry * (browDir > 0 ? 1.22f : 0.72f), p);
        }
        c.restore();
    }

    /** 憨厚石灵/龙首专用大瞳仁眼（瞳仁占 74% 绝不露惊悚大眼白） */
    private void drawBigPupilEye(Canvas c, float x, float y, float rx, float ry,
                                 float blink, float lookX, float lookY, String mood,
                                 int iris, int browCol, int browDir) {
        c.save();
        c.translate(x, y);
        if (blink > 0.80f) {
            p.setStyle(Paint.Style.STROKE);
            p.setColor(0xFF201A16);
            p.setStrokeWidth(2.2f);
            p.setStrokeCap(Paint.Cap.ROUND);
            pathTmp.reset();
            pathTmp.moveTo(-rx, 1f);
            pathTmp.quadTo(0f, ry * 0.4f, rx, 1f);
            c.drawPath(pathTmp, p);
            c.restore();
            return;
        }
        c.scale(1f, Math.max(0.2f, 1f - blink * 0.85f));
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFBF6EA);
        ovalTmp.set(-rx, -ry, rx, ry);
        c.drawOval(ovalTmp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(0xA62A221C);
        p.setStrokeWidth(1.2f);
        c.drawOval(ovalTmp, p);

        c.save();
        pathTmp.reset();
        pathTmp.addOval(ovalTmp, Path.Direction.CW);
        c.clipPath(pathTmp);
        float px = lookX * rx * 0.26f;
        float py = lookY * ry * 0.22f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(iris);
        ovalTmp.set(px - rx * 0.72f, py - ry * 0.76f, px + rx * 0.72f, py + ry * 0.76f);
        c.drawOval(ovalTmp, p);
        p.setColor(Color.WHITE);
        c.drawCircle(px - rx * 0.24f, py - ry * 0.28f, rx * 0.28f, p);
        p.setColor(0xB8FFFFFF);
        c.drawCircle(px + rx * 0.24f, py + ry * 0.24f, rx * 0.14f, p);
        c.restore();

        if ("fierce".equals(mood)) {
            p.setStyle(Paint.Style.STROKE);
            p.setColor(browCol);
            p.setStrokeWidth(2.6f);
            p.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(-rx * 1.15f, -ry * (browDir > 0 ? 1.15f : 0.55f),
                rx * 1.15f, -ry * (browDir > 0 ? 0.55f : 1.15f), p);
        } else if ("worried".equals(mood)) {
            p.setStyle(Paint.Style.STROKE);
            p.setColor(0xFF281E18);
            p.setStrokeWidth(2.1f);
            p.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(-rx, -ry * (browDir > 0 ? 0.72f : 1.25f),
                rx, -ry * (browDir > 0 ? 1.25f : 0.72f), p);
        }
        c.restore();
    }

    /** 丧尸暖米黄大小反差眼 + 绿皮半耷拉倦怠上眼皮 */
    private void drawZombieEye(Canvas c, float x, float y, float r, String mood,
                               int lidCol, float lookX, float lookY, int browDir) {
        c.save();
        c.translate(x, y);
        p.setStyle(Paint.Style.FILL);
        p.setColor("enraged".equals(mood) ? 0xFFFFD6CC : 0xFFF4ECC8);
        c.drawCircle(0f, 0f, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(0xBF2C3224);
        p.setStrokeWidth(1.1f);
        c.drawCircle(0f, 0f, r, p);

        c.save();
        pathTmp.reset();
        pathTmp.addCircle(0f, 0f, r - 0.4f, Path.Direction.CW);
        c.clipPath(pathTmp);

        if ("enraged".equals(mood)) {
            p.setStyle(Paint.Style.STROKE);
            p.setColor(0xBFCC221C);
            p.setStrokeWidth(1.0f);
            c.drawLine(-r, -r * 0.2f, -r * 0.35f, 0f, p);
            c.drawLine(r, r * 0.1f, r * 0.35f, -r * 0.15f, p);
        }

        float pr = r * ("enraged".equals(mood) ? 0.28f : 0.34f);
        float px = lookX * (r - pr) * 0.55f;
        float py = lookY * (r - pr) * 0.55f;
        p.setStyle(Paint.Style.FILL);
        p.setColor("enraged".equals(mood) ? 0xFF8C100E : 0xFF181814);
        c.drawCircle(px, py, pr, p);
        p.setColor(0xD8FFFFFF);
        c.drawCircle(px - pr * 0.3f, py - pr * 0.35f, Math.max(0.7f, pr * 0.32f), p);

        if ("shamble".equals(mood)) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(lidCol);
            pathTmp.reset();
            pathTmp.moveTo(-r - 2f, -r - 2f);
            pathTmp.lineTo(r + 2f, -r - 2f);
            pathTmp.lineTo(r + 2f, -r * 0.08f);
            pathTmp.quadTo(0f, -r * 0.25f, -r - 2f, -r * 0.28f);
            pathTmp.close();
            c.drawPath(pathTmp, p);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(0xCC262E20);
            p.setStrokeWidth(1.2f);
            c.drawLine(-r, -r * 0.25f, r, -r * 0.08f, p);
        } else if ("enraged".equals(mood)) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(lidCol);
            pathTmp.reset();
            pathTmp.moveTo(-r - 2f, -r - 2f);
            pathTmp.lineTo(r + 2f, -r - 2f);
            pathTmp.lineTo(r + 2f, browDir > 0 ? -r * 0.05f : -r * 0.55f);
            pathTmp.lineTo(-r - 2f, browDir > 0 ? -r * 0.55f : -r * 0.05f);
            pathTmp.close();
            c.drawPath(pathTmp, p);
        }
        c.restore();
        c.restore();
    }

    public void drawPlant(Canvas c, GardenAtlas atlas, Plant pl, float time) {
        GardenData.PlantDef def = GardenData.PLANTS.get(pl.type);
        if (def == null) return;
        float t = time + pl.phase;
        float hitWobble = pl.hitTimer > 0f ? (float) Math.sin(pl.hitTimer * 52f) * pl.hitTimer * 0.45f : 0f;
        float flash = Math.min(1f, pl.hitTimer * 5.2f);
        float popS = pl.spawnScale;
        float blink = getBlink(time, pl.phase);

        // Ground shadow
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x4D16280E);
        ovalTmp.set(pl.x - 28f * popS, pl.y + 3f - 10f * popS, pl.x + 28f * popS, pl.y + 3f + 10f * popS);
        c.drawOval(ovalTmp, p);

        c.save();
        c.translate(pl.x, pl.y);
        c.scale(popS, popS);

        if (def.hybrid) {
            float pulse = 0.55f + 0.45f * (float) Math.sin(t * 3.6f);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(UiUtil.withAlpha(def.badgeColor, (int) ((0.45f + pulse * 0.30f) * 255f)));
            p.setStrokeWidth(2.6f);
            ovalTmp.set(-(33f + pulse * 3f), 2f - (12f + pulse * 1.4f), 33f + pulse * 3f, 2f + (12f + pulse * 1.4f));
            c.drawOval(ovalTmp, p);
        }

        // A. 古风灯笼莲 / 月华甘露莲
        if ("sunflower".equals(pl.type) || "hybrid_icesun".equals(pl.type)) {
            boolean isIce = "hybrid_icesun".equals(pl.type);
            float branchSway = (float) Math.sin(t * def.swayFreq) * 0.08f + hitWobble * 0.3f;
            float podSwing = (float) Math.sin(t * def.swayFreq - 0.85f) * 0.16f;
            float charge = pl.sunGlow, pop = pl.sunPop;

            atlas.drawPart(c, isIce ? "p_icelot_branch" : "p_lantern_branch", 0f, 4f, 0.78f, 0.78f, branchSway, 1f, 0f, flash);
            float hookX = 11f + (float) Math.sin(branchSway) * 52f;
            float hookY = -56f - pop * 4f;
            if (charge > 0.05f) {
                float gr = 42f + charge * 18f;
                int gcol = isIce ? Color.argb((int) (charge * 175), 148, 236, 255) : Color.argb((int) (charge * 195), 255, 226, 98);
                p.setStyle(Paint.Style.FILL);
                p.setShader(new RadialGradient(hookX, hookY + 22f, gr, gcol, 0x00FFE262, Shader.TileMode.CLAMP));
                c.drawCircle(hookX, hookY + 22f, gr, p);
                p.setShader(null);
            }
            c.save();
            c.translate(hookX, hookY);
            c.rotate((float) Math.toDegrees(podSwing));
            String pKey = isIce ? (charge > 0.45f ? "p_icelot_pod_glow" : "p_icelot_pod")
                : (charge > 0.45f ? "p_lantern_pod_glow" : "p_lantern_pod");
            float ps = 0.76f * (1f + charge * 0.08f + pop * 0.14f);
            atlas.drawPart(c, pKey, 0f, 0f, ps, ps * (1f + pop * 0.08f), 0f, 1f, 0f, Math.max(flash, charge * 0.2f));
            boolean happy = charge > 0.45f || pop > 0.15f;
            String mood = happy ? "happy" : (pl.hitTimer > 0.04f ? "worried" : "normal");
            int ec = isIce ? 0xFF12344E : 0xFF24140A;
            int bt = isIce ? 0x73B4F0FF : 0x66FFD278;
            drawCuteBeanEye(c, -6.2f, 22f, 3.6f, 4.6f, blink, pl.lookX, pl.lookY, mood, ec, 0, bt, 1);
            drawCuteBeanEye(c, 6.2f, 22f, 3.6f, 4.6f, blink, pl.lookX, pl.lookY, mood, ec, 0, bt, -1);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(isIce ? 0xFF12344E : 0xFF3A1E0C);
            p.setStrokeWidth(1.9f);
            p.setStrokeCap(Paint.Cap.ROUND);
            float mr = happy ? 4.8f : 4.0f;
            ovalTmp.set(-mr, 27f - mr, mr, 27f + mr);
            c.drawArc(ovalTmp, 18f, 144f, false, p);
            c.restore();
            c.restore();
            return;
        }

        // B. 魔法·霜铃水母兰
        if ("snowpea".equals(pl.type)) {
            float charge = pl.fireCharge, kick = pl.fireKick;
            float stemSway = (float) Math.sin(t * def.swayFreq) * 0.08f - charge * 0.12f + kick * 0.16f + hitWobble * 0.3f;
            float bellSwing = (float) Math.sin(t * def.swayFreq - 0.7f) * 0.14f - charge * 0.25f + kick * 0.45f;
            atlas.drawPart(c, "p_frostbell_stem", 0f, 4f, 0.78f, 0.78f, stemSway, 1f, 0f, flash);
            float hx = 10f + (float) Math.sin(stemSway) * 52f;
            c.save();
            c.translate(hx, -58f);
            c.rotate((float) Math.toDegrees(bellSwing));
            atlas.drawPart(c, "p_frostbell_crown", 0f, 0f,
                0.78f * (1f + charge * 0.12f + kick * 0.14f), 0.78f * (1f - charge * 0.10f + kick * 0.12f),
                0f, 1f, 0f, flash);
            String m = (pl.alertTarget && charge > 0.2f) ? "fierce" : "normal";
            drawCuteBeanEye(c, -3f, 21f, 3.6f, 4.8f, blink, pl.lookX, pl.lookY, m, 0xFF0E2B48, 0x80B4F2FF, 0x7A96EAFF, 1);
            drawCuteBeanEye(c, 8.5f, 21f, 3.8f, 5.0f, blink, pl.lookX, pl.lookY, m, 0xFF0E2B48, 0x80B4F2FF, 0x7A96EAFF, -1);
            c.restore();
            c.restore();
            return;
        }

        // C. 科技·青铜电弧苇 & 极光雷霜塔
        if ("repeater".equals(pl.type) || "hybrid_frostrep".equals(pl.type)) {
            boolean isAurora = "hybrid_frostrep".equals(pl.type);
            float charge = pl.fireCharge, kick = pl.fireKick;
            float sway = (float) Math.sin(t * def.swayFreq) * 0.06f + hitWobble * 0.35f;
            atlas.drawPart(c, isAurora ? "p_aurora_spire" : "p_tesla_reed", 0f, 5f,
                0.80f * (1f + charge * 0.10f - kick * 0.08f), 0.80f * (1f - charge * 0.08f + kick * 0.12f),
                sway, 1f, 0f, Math.max(flash, kick * 0.35f));

            if (charge > 0.15f || kick > 0.1f) {
                c.save();
                c.rotate((float) Math.toDegrees(sway));
                p.setStyle(Paint.Style.STROKE);
                p.setColor(isAurora ? 0xFFB4F4FF : 0xFF7CF6FF);
                p.setStrokeWidth(2.0f + charge * 2.0f + kick * 2.2f);
                if (isAurora) {
                    float r = 14f + charge * 6f;
                    ovalTmp.set(-r, -60f - r, r, -60f + r);
                    c.drawArc(ovalTmp, (time * 420f) % 360f, 140f, false, p);
                } else {
                    pathTmp.reset();
                    pathTmp.moveTo(-16f, -61f);
                    pathTmp.lineTo(-4f, -65f + (float) Math.sin(time * 40f) * 4f);
                    pathTmp.lineTo(6f, -57f + (float) Math.cos(time * 44f) * 4f);
                    pathTmp.lineTo(16f, -61f);
                    c.drawPath(pathTmp, p);
                }
                c.restore();
            }

            c.save();
            c.rotate((float) Math.toDegrees(sway));
            float ey = isAurora ? -35f : -30f;
            String m = (charge > 0.25f || kick > 0.15f) ? "fierce" : "normal";
            drawCuteBeanEye(c, -5.5f, ey, 3.6f, 4.8f, blink, pl.lookX, pl.lookY, m, 0xFF0C222A, 0x8C80F2FF, 0x736EECFF, 1);
            drawCuteBeanEye(c, 6.5f, ey, 3.8f, 5.0f, blink, pl.lookX, pl.lookY, m, 0xFF0C222A, 0x8C80F2FF, 0x736EECFF, -1);
            c.restore();
            c.restore();
            return;
        }

        // D. 星轨电磁弩
        if ("hybrid_magpulse".equals(pl.type)) {
            float charge = pl.fireCharge, kick = pl.fireKick;
            float stemSway = (float) Math.sin(t * def.swayFreq) * 0.07f - charge * 0.10f - kick * 0.22f + hitWobble * 0.3f;
            atlas.drawPart(c, "p_base_mag", 0f, 2f, 0.74f, 0.74f, 0f, 1f, 0f, flash);
            atlas.drawPart(c, "p_stem_green", 0f, -2f, 0.74f, 0.74f, stemSway, 1f, 0f, flash);
            float hx = (float) Math.sin(stemSway) * 32f - kick * 10f;
            float hy = -42f + (float) Math.sin(t * def.swayFreq * 2f) * 1.8f;
            c.save();
            c.translate(hx, hy);
            c.rotate((float) Math.toDegrees(-kick * 0.16f));
            atlas.drawPart(c, "p_railgun_head", 0f, 0f, 0.76f * (1f - kick * 0.10f), 0.76f * (1f + kick * 0.12f), 0f, 1f, 0f, flash);
            if (charge > 0.1f || kick > 0.1f) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(Color.argb((int) ((0.4f + charge * 0.5f) * 255f), 176, 134, 255));
                c.drawCircle(28f, -11f, 5f + charge * 6f, p);
            }
            drawCuteBeanEye(c, 2f, -16f, 4.4f, 5.6f, blink, pl.lookX, pl.lookY, pl.alertTarget ? "fierce" : "normal",
                0xFF1C0E32, 0x8CD2AAFF, 0x80B48CFF, 1);
            c.restore();
            c.restore();
            return;
        }

        // E. 镇岳石 / 赤炎龙首壁 / 重甲棘刺堡
        if ("wallnut".equals(pl.type) || "hybrid_lavawall".equals(pl.type) || "hybrid_thornwall".equals(pl.type)) {
            float ratio = pl.hp / Math.max(1f, pl.maxHp);
            int stage = ratio > 0.66f ? 0 : (ratio > 0.33f ? 1 : 2);
            float breath = (float) Math.sin(t * def.swayFreq);
            float wobble = pl.hitTimer > 0f ? (float) Math.sin(pl.hitTimer * 44f) * pl.hitTimer * 0.36f : 0f;
            float sx = (1f - breath * 0.024f + wobble + pl.fireKick * 0.10f - pl.fireCharge * 0.08f) * 0.86f;
            float sy = (1f + breath * 0.028f - wobble - pl.fireKick * 0.06f + pl.fireCharge * 0.08f) * 0.86f;
            float tilt = (float) Math.sin(t * def.swayFreq * 0.7f) * 0.03f + hitWobble * 0.4f - pl.fireCharge * 0.12f + pl.fireKick * 0.10f;
            String mode = "hybrid_lavawall".equals(pl.type) ? "dragon" : ("hybrid_thornwall".equals(pl.type) ? "thorn" : "moss");
            atlas.drawPart(c, "p_" + mode + "_" + stage, 0f, 4f, sx, sy, tilt, 1f, 0f, flash);

            c.save();
            c.rotate((float) Math.toDegrees(tilt));
            c.scale(sx / 0.86f, sy / 0.86f);
            float jitter = pl.hitTimer > 0.04f ? (float) Math.sin(time * 70f) * 1.4f : 0f;
            if ("dragon".equals(mode)) {
                drawBigPupilEye(c, 5f + jitter, -44f, 6.2f, 6.6f, blink, Math.max(0.3f, pl.lookX), pl.lookY, "fierce", 0xFF320A06, 0xFFFFE070, 1);
            } else {
                String mood = (pl.hitTimer > 0.04f || stage == 2) ? "worried" : "normal";
                drawBigPupilEye(c, -9f + jitter, -36f, 5.6f, 6.4f, blink, pl.lookX, pl.lookY, mood, 0xFF1A241E, 0xFF281E18, 1);
                drawBigPupilEye(c, 9f + jitter, -36f, 5.6f, 6.4f, blink, pl.lookX, pl.lookY, mood, 0xFF1A241E, 0xFF281E18, -1);
                p.setStyle(Paint.Style.STROKE);
                p.setColor(0xFF241C16);
                p.setStrokeWidth(2.1f);
                p.setStrokeCap(Paint.Cap.ROUND);
                if (stage == 2 || pl.hitTimer > 0.05f) {
                    ovalTmp.set(-5.8f, -18f - 5.8f, 5.8f, -18f + 5.8f);
                    c.drawArc(ovalTmp, 205f, 130f, false, p);
                } else if (stage == 1) {
                    c.drawLine(-5f, -22f, 5f, -23f, p);
                } else {
                    ovalTmp.set(-5.5f, -24f - 5.5f, 5.5f, -24f + 5.5f);
                    c.drawArc(ovalTmp, 25f, 130f, false, p);
                }
            }
            c.restore();
            c.restore();
            return;
        }

        // F. 星爆红莲炮
        if ("cherry".equals(pl.type)) {
            float prog = Math.min(1f, pl.fuseProgress);
            float swell = 1f + prog * prog * 0.56f;
            float shX = (float) Math.sin(time * 75f) * prog * 4.5f;
            float shY = (float) Math.cos(time * 68f) * prog * 3.0f;
            float rot = (float) Math.sin(time * 55f) * 0.14f * prog;
            atlas.drawPart(c, "p_lotus_bomb", shX, 4f + shY, swell * 0.88f, swell * 0.88f, rot, 1f, 0f, prog > 0.72f ? (prog - 0.72f) * 3.2f : 0f);
            c.save();
            c.translate(shX, -28f + shY);
            c.rotate((float) Math.toDegrees(rot));
            c.scale(swell, swell);
            float bl = prog > 0.65f ? 0.9f : 0f;
            drawCuteBeanEye(c, -8f, -2f, 4.0f, 5.0f, bl, 0.3f, 0f, "fierce", 0xFF28080C, 0, 0, 1);
            drawCuteBeanEye(c, 8f, -2f, 4.0f, 5.0f, bl, -0.3f, 0f, "fierce", 0xFF28080C, 0, 0, -1);
            c.restore();
            c.restore();
            return;
        }

        // G. 翡翠弹丸芽 & 曜阳浮灯炮
        boolean isGold = "hybrid_sunpea".equals(pl.type);
        String v = isGold ? "sunpea" : "jade";
        float charge = pl.fireCharge, kick = pl.fireKick;
        float stemSway = (float) Math.sin(t * def.swayFreq) * 0.085f - charge * 0.14f - kick * 0.17f + hitWobble * 0.3f;
        float headBob = (float) Math.sin(t * def.swayFreq * 2f) * 2.0f;

        atlas.drawPart(c, isGold ? "p_base_gold" : "p_base_green", 0f, 2f, 0.74f, 0.74f, 0f, 1f, 0f, flash);
        atlas.drawPart(c, "p_stem_green", 0f, -2f, 0.76f + charge * 0.06f, 0.76f - charge * 0.06f + kick * 0.05f, stemSway, 1f, 0f, flash);

        float hx = (float) Math.sin(stemSway) * 34f - charge * 4.5f - kick * 7.5f;
        float hy = -42f + headBob + charge * 2.5f;
        float headRot = (float) Math.sin(t * def.swayFreq - 0.35f) * 0.07f - charge * 0.14f - kick * 0.15f;
        float headSX = 0.76f * (1f + charge * 0.15f - kick * 0.10f);
        float headSY = 0.76f * (1f - charge * 0.10f + kick * 0.12f);

        if (isGold && pl.sunGlow > 0.05f) {
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(hx, hy, 48f, Color.argb((int) (pl.sunGlow * 165), 255, 224, 92), 0x00FFE05C, Shader.TileMode.CLAMP));
            c.drawCircle(hx, hy, 48f, p);
            p.setShader(null);
        }

        c.save();
        c.translate(hx, hy);
        c.rotate((float) Math.toDegrees(headRot));
        atlas.drawPart(c, "p_head_" + v, 0f, 0f, headSX, headSY, 0f, 1f, 0f, flash);
        atlas.drawPart(c, "p_mouth_" + v, 14f - charge * 3.2f + kick * 5.2f, -12f,
            0.72f * (1f - charge * 0.14f + kick * 0.24f), 0.72f * (1f + charge * 0.14f + kick * 0.28f), 0f, 1f, 0f, flash);
        drawCuteBeanEye(c, 6.5f * (headSX / 0.76f), -19f * (headSY / 0.76f), 4.6f, 6.2f,
            charge > 0.55f ? 0f : blink, pl.alertTarget ? Math.max(0.35f, pl.lookX) : pl.lookX, pl.lookY,
            pl.hitTimer > 0.05f ? "worried" : (charge > 0.35f ? "fierce" : "normal"),
            0xFF141D12, 0, isGold ? 0x6BFFE06C : 0x6182E882, 1);
        c.restore();
        c.restore();
    }

    public void drawZombie(Canvas c, GardenAtlas atlas, Zombie z, float time, boolean showHpBar) {
        GardenData.ZombieDef def = GardenData.ZOMBIES.get(z.type);
        if (def == null) return;
        GardenData.GaitDef g = (z.enraged && def.enragedGait != null) ? def.enragedGait : def.gait;
        float s = def.scale * 0.61f;
        String varLimb = "clockwork".equals(def.rigVariant) ? "clockwork" : "suit";
        float frost = z.slowTimer > 0f ? Math.min(1f, 0.55f + Math.min(z.slowTimer, 1f) * 0.45f) : 0f;
        float flashBody = Math.min(1f, z.hitFlashBody * 7.5f);
        float flashArmor = Math.min(1f, z.hitFlashArmor * 7.5f);

        float wp = z.walkPhase;
        float u = shambleCycle(wp);
        boolean eating = z.eating && !z.dying;
        boolean surprised = z.surpriseTimer > 0f;
        boolean dying = z.dying;

        // Ground shadow
        float fallT = dying ? Math.min(1f, z.fallProgress) : 0f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.argb((int) (76f * z.fadeAlpha), 24, 34, 16));
        float shRx = (26f + fallT * 24f) * s;
        float shCx = z.x + fallT * -26f * s;
        ovalTmp.set(shCx - shRx, z.y + 3f - 9.5f * s, shCx + shRx, z.y + 3f + 9.5f * s);
        c.drawOval(ovalTmp, p);

        c.save();
        c.translate(z.x, z.y);
        if (dying) {
            float easeFall = fallT < 0.35f ? 0f : (float) Math.pow((fallT - 0.35f) / 0.65f, 2.1);
            c.rotate((float) Math.toDegrees(-easeFall * 1.48f));
        }

        float hipY = -58f * s;
        float backThighA = 0.08f, backKneeA = 0.14f;
        float frontThighA = -0.10f, frontKneeA = 0.10f;
        float torsoLean = g.hunch;
        float headNod = g.headTilt;
        float backArmA = -0.05f, frontArmA = 0.12f, jawOpen = 0.06f;

        if (surprised) {
            float shiver = (float) Math.sin(time * 58f) * 0.09f;
            hipY = -62f * s; torsoLean = 0.24f + shiver; headNod = -0.26f + shiver;
            backArmA = 0.95f + shiver; frontArmA = 1.15f - shiver; jawOpen = 0.62f;
        } else if (eating) {
            float chompPos = Math.max(0f, (float) Math.sin(z.eatPhase * 11.0f));
            hipY = (-55f + chompPos * 2.8f) * s;
            backThighA = 0.24f; backKneeA = 0.28f; frontThighA = -0.28f; frontKneeA = 0.36f;
            torsoLean = g.hunch - 0.20f - chompPos * 0.14f;
            headNod = -0.08f - chompPos * 0.22f;
            backArmA = 0.08f + (float) Math.sin(z.eatPhase * 7.5f) * 0.22f;
            frontArmA = -0.16f - (float) Math.sin(z.eatPhase * 7.5f) * 0.24f;
            jawOpen = 0.12f + chompPos * 0.58f;
        } else if ("sprint".equals(g.mode)) {
            float sF = (float) Math.sin(wp), cF = (float) Math.cos(wp);
            hipY = (-60f - Math.abs(sF) * 7.5f) * s;
            frontThighA = sF * 0.68f - 0.08f; frontKneeA = Math.max(0.08f, (-cF * 0.5f + 0.5f) * 0.85f);
            backThighA = -sF * 0.68f + 0.04f; backKneeA = Math.max(0.08f, (cF * 0.5f + 0.5f) * 0.85f);
            torsoLean = g.hunch + (float) Math.sin(wp * 2f) * 0.06f;
            headNod = g.headTilt + (float) Math.sin(wp * 2f - 0.8f) * 0.10f;
            backArmA = -0.22f + sF * 0.65f; frontArmA = 0.10f - sF * 0.65f;
            jawOpen = 0.32f + Math.abs(sF) * 0.18f;
        } else if ("march".equals(g.mode)) {
            float sF = (float) Math.sin(wp), cF = (float) Math.cos(wp);
            float stomp = (float) Math.pow(Math.abs(sF), 0.7);
            hipY = (-59f - stomp * 5.2f) * s;
            frontThighA = sF * 0.54f - 0.08f; frontKneeA = Math.max(0.08f, (-cF * 0.5f + 0.5f) * 0.70f);
            backThighA = -sF * 0.54f + 0.04f; backKneeA = Math.max(0.08f, (cF * 0.5f + 0.5f) * 0.70f);
            torsoLean = g.hunch - stomp * 0.06f;
            headNod = g.headTilt + (float) Math.sin(wp * 2f - 0.6f) * 0.08f;
            backArmA = -0.18f + sF * 0.44f; frontArmA = 0.14f - sF * 0.44f;
            jawOpen = 0.10f;
        } else {
            // Authentic non-linear Zombie Shamble & Drag!
            float dip;
            if (u < 0.42f) {
                float t = u / 0.42f;
                float ease = 0.5f - 0.5f * (float) Math.cos(t * Math.PI);
                frontThighA = 0.22f - ease * (0.22f + g.strideAmp);
                frontKneeA = 0.16f + (float) Math.sin(t * Math.PI) * 0.64f;
                backThighA = -0.10f + ease * 0.44f;
                backKneeA = 0.12f + ease * 0.14f;
                dip = -(float) Math.sin(t * Math.PI) * 2.5f + ease * 5.0f;
                torsoLean = g.hunch - ease * 0.16f;
                headNod = g.headTilt + (float) Math.sin(t * Math.PI) * 0.14f;
            } else if (u < 0.62f) {
                float t = (u - 0.42f) / 0.20f;
                frontThighA = -g.strideAmp + t * 0.10f;
                frontKneeA = 0.24f + (float) Math.sin(t * Math.PI) * 0.12f;
                backThighA = 0.34f; backKneeA = 0.26f;
                dip = 5.0f + (float) Math.sin(t * Math.PI) * 3.0f;
                torsoLean = g.hunch - 0.16f - (float) Math.sin(t * Math.PI) * 0.08f;
                headNod = g.headTilt + 0.12f + (float) Math.sin(t * Math.PI) * 0.12f;
            } else {
                float t = (u - 0.62f) / 0.38f;
                float ease = 0.5f - 0.5f * (float) Math.cos(t * Math.PI);
                frontThighA = (-g.strideAmp + 0.10f) * (1f - ease) + 0.22f * ease;
                frontKneeA = 0.22f - ease * 0.06f;
                backThighA = 0.34f * (1f - ease) - 0.10f * ease;
                backKneeA = 0.14f;
                dip = 5.0f * (1f - ease);
                torsoLean = g.hunch - 0.16f * (1f - ease) + (float) Math.sin(t * Math.PI) * 0.07f;
                headNod = g.headTilt + 0.12f * (1f - ease) - (float) Math.sin(t * Math.PI) * 0.10f;
            }
            hipY = (-58f + dip) * s;
            if (("newspaper".equals(z.type) && z.armorHp > 0f) || ("screendoor".equals(z.type) && z.armorHp > 0f)) {
                float st = (float) Math.sin(wp) * 0.04f;
                backArmA = -0.06f + st; frontArmA = 0.04f - st;
            } else {
                backArmA = -0.22f + (float) Math.sin(wp - 0.9f) * 0.12f;
                frontArmA = 0.16f + (float) Math.sin(wp - 1.4f) * 0.14f;
            }
            jawOpen = 0.10f + Math.max(0f, (float) Math.sin(wp - 0.5f)) * 0.18f;
        }

        float hitPitch = z.hitPitch;
        float hitSquash = Math.min(0.14f, Math.abs(hitPitch) * 0.25f);
        float thighLen = 30f * s, hipX = 4f * s;

        // 1) Back leg
        drawLeg(c, atlas, true, varLimb, hipX, hipY, thighLen, s, backThighA, backKneeA, z.fadeAlpha, frost, flashBody * 0.7f);

        // 2) Hunched Upper Body
        c.save();
        c.translate(hipX, hipY);
        c.rotate((float) Math.toDegrees(torsoLean + hitPitch * 0.72f));
        c.scale(1f - hitSquash * 0.4f, 1f + hitSquash * 0.45f);

        if (def.clockwork && !dying) {
            float ks = (float) Math.cos(z.clockAngle);
            atlas.drawPart(c, "z_clock_key", 24f * s, -34f * s,
                s * 1.15f, s * 1.15f * (0.28f + 0.72f * Math.abs(ks)), 0.08f, z.fadeAlpha, frost * 0.5f, flashArmor * 0.5f);
        }

        float shX = -4f * s, shY = -39f * s;
        atlas.drawPart(c, "z_arm_back_" + varLimb, shX - 5f * s, shY, s, s, backArmA, z.fadeAlpha, frost, flashBody * 0.85f);

        String torsoKey = "clockwork".equals(def.rigVariant) ? "z_torso_clockwork"
            : ("paper".equals(def.rigVariant) ? "z_torso_paper" : "z_torso_suit");
        atlas.drawPart(c, torsoKey, 0f, 2f * s, s, s, 0f, z.fadeAlpha, frost, flashBody);

        // 5) Head + Jaw + Droopy Eyes + Armor
        if (!z.headLost) {
            c.save();
            c.translate(-9f * s, -50f * s);
            c.rotate((float) Math.toDegrees(headNod + hitPitch * 0.95f));
            atlas.drawPart(c, "z_jaw", -2f * s, 2f * s, s, s, -jawOpen, z.fadeAlpha, frost, flashBody);

            String headKey = "newspaper".equals(z.type) ? ((z.enraged || surprised) ? "z_head_angry" : "z_head_paper")
                : (def.clockwork ? "z_head_clockwork" : "z_head_normal");
            atlas.drawPart(c, headKey, 0f, 0f, s, s, 0f, z.fadeAlpha, frost, flashBody);

            String zMood = (z.enraged || surprised) ? "enraged" : (eating ? "eat" : "shamble");
            int zLid = frost > 0.3f ? 0xFF62A6C4 : 0xFF788D68;
            float gx = eating ? -0.65f : (-0.30f + (float) Math.sin(time * 1.1f + z.y) * 0.25f);
            float gy = eating ? 0.35f : 0.22f;
            drawZombieEye(c, -16f * s, -21f * s, 5.8f * s, zMood, zLid, gx, gy, -1);
            drawZombieEye(c, -1f * s, -21f * s, 8.2f * s, zMood, zLid, gx + 0.12f, gy - 0.12f, 1);

            if ("newspaper".equals(z.type) && !z.enraged && !surprised) {
                p.setStyle(Paint.Style.STROKE);
                p.setColor(0xFF32261E);
                p.setStrokeWidth(1.6f);
                ovalTmp.set(-23.2f * s, -27.2f * s, -8.8f * s, -14.8f * s); c.drawOval(ovalTmp, p);
                ovalTmp.set(-9.8f * s, -28.2f * s, 7.8f * s, -13.8f * s); c.drawOval(ovalTmp, p);
                c.drawLine(7.5f * s, -22f * s, 17f * s, -20f * s, p);
            }
            if ("gardener".equals(def.hat)) {
                atlas.drawPart(c, "z_hat_gardener", -2f * s, -34f * s, s * 1.05f, s * 1.05f,
                    -0.14f + (float) Math.sin(wp - 1.0f) * 0.07f, z.fadeAlpha, frost * 0.5f, flashBody * 0.6f);
            }
            if (z.armorHp > 0f && ("pot".equals(def.armorType) || "kettle".equals(def.armorType) || "helm".equals(def.armorType))) {
                int di = z.armorHp < z.maxArmorHp * 0.5f ? 1 : 0;
                float wob = (float) Math.sin(wp - 1.2f) * 0.08f + hitPitch * 0.65f;
                if ("pot".equals(def.armorType)) {
                    atlas.drawPart(c, "z_pot_" + di, -2f * s, -28f * s, s * 1.06f, s * 1.06f, wob - 0.06f, z.fadeAlpha, frost * 0.4f, flashArmor);
                } else if ("kettle".equals(def.armorType)) {
                    atlas.drawPart(c, "z_kettle_" + di, -4f * s, -24f * s, s * 1.08f, s * 1.08f, wob - 0.10f, z.fadeAlpha, frost * 0.45f, flashArmor);
                } else {
                    atlas.drawPart(c, "z_helm_" + di, -3f * s, -18f * s, s * 1.12f, s * 1.12f, wob * 0.45f, z.fadeAlpha, frost * 0.4f, flashArmor);
                }
            }
            c.restore();
        }

        // 6) Front drooping arm
        if (!z.armLost) {
            atlas.drawPart(c, "z_arm_front_" + varLimb, shX + 6f * s, shY + 2f * s, s, s, frontArmA, z.fadeAlpha, frost, flashBody);
        }
        // 7) Handheld Shield
        if (z.armorHp > 0f && ("paper".equals(def.armorType) || "umbrella".equals(def.armorType))) {
            int di = z.armorHp < z.maxArmorHp * 0.5f ? 1 : 0;
            float shShake = flashArmor * (float) Math.sin(time * 90f) * 4.5f;
            if ("paper".equals(def.armorType)) {
                atlas.drawPart(c, "z_paper_" + di, -44f * s + shShake, -40f * s, s * 1.08f, s * 1.08f,
                    -0.06f + (float) Math.sin(wp) * 0.05f + hitPitch * 0.5f, z.fadeAlpha, 0f, flashArmor);
            } else {
                atlas.drawPart(c, "z_umbrella_" + di, -36f * s + shShake, -34f * s, s * 1.14f, s * 1.14f,
                    -0.06f + (float) Math.sin(wp) * 0.04f + hitPitch * 0.35f, z.fadeAlpha, frost * 0.3f, flashArmor);
            }
        }
        c.restore(); // end upper body

        // 8) Front leg
        drawLeg(c, atlas, false, varLimb, hipX, hipY, thighLen, s, frontThighA, frontKneeA, z.fadeAlpha, frost, flashBody * 0.7f);

        if (surprised) {
            float pop = 1f + (float) Math.sin(time * 32f) * 0.12f;
            c.save();
            c.translate(-8f * s, -132f * s);
            c.scale(pop, pop);
            p.setStyle(Paint.Style.FILL); p.setColor(0xFFD92B24); c.drawCircle(0f, 0f, 16f, p);
            p.setStyle(Paint.Style.STROKE); p.setColor(0xFF241612); p.setStrokeWidth(3f); c.drawCircle(0f, 0f, 16f, p);
            p.setStyle(Paint.Style.FILL); p.setColor(0xFFFFF9E8); p.setTextSize(20f); p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(UiUtil.sansBold());
            c.drawText("?!", 0f, 7f, p);
            c.restore();
        }

        // Optional clean HP & Armor bar positioned cleanly ABOVE head/hat/pot/kettle (never over face!)
        if (showHpBar && !dying && (z.hp < z.maxHp || (z.maxArmorHp > 0f && z.armorHp < z.maxArmorHp))) {
            boolean hasTopGear = z.armorHp > 0f && ("pot".equals(def.armorType) || "kettle".equals(def.armorType) || "helm".equals(def.armorType));
            float topH = (hasTopGear || def.hat != null) ? def.topOffset : def.topOffsetBare;
            float bw = 42f, bx = -bw * 0.5f - 4f * s, by = -topH * s;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xB816120E);
            ovalTmp.set(bx - 1.5f, by - 1.5f, bx + bw + 1.5f, by + 6f);
            c.drawRoundRect(ovalTmp, 3f, 3f, p);
            float hpPct = Math.max(0f, z.hp / Math.max(1f, z.maxHp));
            p.setColor(hpPct > 0.45f ? 0xFF72D648 : (hpPct > 0.22f ? 0xFFF2B830 : 0xFFE5483A));
            c.drawRect(bx, by, bx + bw * hpPct, by + 4.5f, p);
            if (z.maxArmorHp > 0f && z.armorHp > 0f) {
                float arPct = Math.max(0f, z.armorHp / z.maxArmorHp);
                p.setColor(0xAD16120E);
                c.drawRect(bx - 1f, by - 5.5f, bx + bw + 1f, by - 1f, p);
                p.setColor("metal".equals(def.armorMat) ? 0xFFDCEAF6 : 0xFFF5A623);
                c.drawRect(bx, by - 4.5f, bx + bw * arPct, by - 1.7f, p);
            }
        }

        c.restore();
    }

    private void drawLeg(Canvas c, GardenAtlas atlas, boolean isBack, String varLimb,
                         float hipX, float hipY, float thighLen, float s,
                         float thighAng, float kneeAng, float alpha, float frost, float flash) {
        float hx = hipX + (isBack ? -6f : 6f) * s;
        float kx = hx - (float) Math.sin(thighAng) * thighLen;
        float ky = hipY + (float) Math.cos(thighAng) * thighLen;
        String side = isBack ? "back_" : "front_";
        atlas.drawPart(c, "z_thigh_" + side + varLimb, hx, hipY, s, s, thighAng, alpha, frost, flash);
        atlas.drawPart(c, "z_shin_" + side + varLimb, kx, ky, s, s, thighAng + kneeAng, alpha, frost, flash);
    }

    public void drawDebris(Canvas c, GardenAtlas atlas, Debris d) {
        float heightAbove = Math.max(0f, d.groundY - d.y);
        float shScale = Math.max(0.35f, 1f - heightAbove / 180f);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.argb((int) (60f * shScale * d.alpha), 24, 34, 16));
        ovalTmp.set(d.x - 16f * shScale, d.groundY + 2f - 5.5f * shScale, d.x + 16f * shScale, d.groundY + 2f + 5.5f * shScale);
        c.drawOval(ovalTmp, p);
        atlas.drawPart(c, d.sprite, d.x, d.y, d.scale, d.scale, d.rot, d.alpha, 0f, 0f);
    }
}
