package com.yulemokuai.game;

import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import com.yulemokuai.game.CardTypes.CardInst;
import com.yulemokuai.game.CardTypes.CardKind;

/**
 * 星海四舰 —— 23 张卡牌复古铜版蚀刻星图徽纹插画（原生安卓 Canvas 版，与网页端 card_art.js 同步）。
 */
public final class CardArt {
    private static final int BRASS = 0xFFD49A38;
    private static final int INK = 0xFF1F2B3D;

    private CardArt() {}

    /** 为特殊战术牌与装备牌绘制精致边角饰件 */
    public static void drawCardFrameAccent(Canvas c, RectF r, CardInst card, boolean highlight, float dp, Paint p) {
        if (card.def.kind == CardKind.TRICK) {
            float m = 7f * dp;
            float s = 2.6f * dp;
            p.setStyle(Paint.Style.FILL);
            p.setColor(UiUtil.withAlpha(highlight ? BRASS : card.def.color, 175));
            drawTinyDiamond(c, r.left + m, r.bottom - m, s, p);
            drawTinyDiamond(c, r.right - m, r.bottom - m, s, p);
        } else if (card.def.kind == CardKind.EQUIP) {
            float m = 7.5f * dp;
            float rad = 1.6f * dp;
            p.setStyle(Paint.Style.FILL);
            p.setColor(UiUtil.withAlpha(highlight ? BRASS : 0xFF5A697D, 190));
            c.drawCircle(r.left + m, r.bottom - m, rad, p);
            c.drawCircle(r.right - m, r.bottom - m, rad, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.0f * dp);
            p.setColor(UiUtil.withAlpha(card.def.color, 110));
            c.drawLine(r.left + 11f * dp, r.bottom - m, r.centerX() - 12f * dp, r.bottom - m, p);
            c.drawLine(r.centerX() + 12f * dp, r.bottom - m, r.right - 11f * dp, r.bottom - m, p);
        }
    }

    private static void drawTinyDiamond(Canvas c, float x, float y, float s, Paint p) {
        Path d = new Path();
        d.moveTo(x, y - s); d.lineTo(x + s, y); d.lineTo(x, y + s); d.lineTo(x - s, y); d.close();
        c.drawPath(d, p);
    }

    /** 绘制 23 张卡牌各自专属的铜版蚀刻星图徽纹（置于暖象牙卡面背景层，细腻克制不遮挡文字） */
    public static void drawCardEmblem(Canvas c, String id, float cx, float cy, float sz, int col, float dp, Paint p) {
        c.save();
        c.translate(cx, cy);
        float r = sz * 0.48f;
        int softFill = UiUtil.withAlpha(col, 24);
        int lineMain = UiUtil.withAlpha(col, 95);
        int lineFine = UiUtil.withAlpha(INK, 54);
        int brassLine = UiUtil.withAlpha(BRASS, 110);

        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);

        switch (id) {
            case "sha": // 主炮：准星环 + 双轨能量炮口
                p.setStyle(Paint.Style.FILL); p.setColor(softFill); c.drawCircle(0, 0, r * 0.82f, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.3f * dp); p.setColor(lineMain);
                c.drawCircle(0, 0, r * 0.82f, p);
                c.drawCircle(0, 0, r * 0.44f, p);
                c.drawLine(-r, 0, -r * 0.25f, 0, p); c.drawLine(r * 0.25f, 0, r, 0, p);
                c.drawLine(0, -r, 0, -r * 0.25f, p); c.drawLine(0, r * 0.25f, 0, r, p);
                p.setColor(brassLine); p.setStrokeWidth(1.6f * dp);
                c.drawLine(-r * 0.55f, -r * 0.14f, r * 0.55f, -r * 0.14f, p);
                c.drawLine(-r * 0.55f, r * 0.14f, r * 0.55f, r * 0.14f, p);
                break;

            case "dodge": // 护盾：双层六边形晶格壁垒
                drawHex(c, r * 0.90f, 0f, softFill, lineMain, 1.4f * dp, p);
                drawHex(c, r * 0.58f, 30f, 0, brassLine, 1.1f * dp, p);
                break;

            case "peach": // 修复：精密齿轮外环 + 医疗十字
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.2f * dp); p.setColor(lineMain);
                c.drawCircle(0, 0, r * 0.84f, p);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4.0;
                    c.drawLine((float) Math.cos(a) * r * 0.72f, (float) Math.sin(a) * r * 0.72f,
                        (float) Math.cos(a) * r * 0.96f, (float) Math.sin(a) * r * 0.96f, p);
                }
                p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(col, 48));
                c.drawRoundRect(-r * 0.18f, -r * 0.54f, r * 0.18f, r * 0.54f, 2f * dp, 2f * dp, p);
                c.drawRoundRect(-r * 0.54f, -r * 0.18f, r * 0.54f, r * 0.18f, 2f * dp, 2f * dp, p);
                break;

            case "wine": // 蓄能：三环涡轮电容 + 闪电芯
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.2f * dp); p.setColor(lineMain);
                c.drawCircle(0, 0, r * 0.88f, p);
                p.setColor(brassLine); c.drawCircle(0, 0, r * 0.58f, p);
                Path bolt = new Path();
                bolt.moveTo(r * 0.12f, -r * 0.65f); bolt.lineTo(-r * 0.24f, r * 0.04f);
                bolt.lineTo(r * 0.06f, r * 0.04f); bolt.lineTo(-r * 0.14f, r * 0.66f);
                p.setStrokeWidth(2.0f * dp); p.setColor(lineMain); c.drawPath(bolt, p);
                break;

            case "fire": // 追踪弹：弧线制导轨迹 + 巡航导弹
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.2f * dp); p.setColor(brassLine);
                p.setPathEffect(new DashPathEffect(new float[]{3.5f * dp, 3f * dp}, 0));
                Path arc = new Path(); arc.moveTo(-r * 0.9f, r * 0.65f); arc.quadTo(-r * 0.1f, -r * 0.85f, r * 0.72f, -r * 0.25f);
                c.drawPath(arc, p); p.setPathEffect(null);
                c.save(); c.translate(r * 0.32f, -r * 0.15f); c.rotate(-32f);
                p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(col, 62));
                Path ms = new Path();
                ms.moveTo(r * 0.52f, 0); ms.lineTo(r * 0.10f, -r * 0.20f); ms.lineTo(-r * 0.45f, -r * 0.16f);
                ms.lineTo(-r * 0.56f, -r * 0.34f); ms.lineTo(-r * 0.35f, 0); ms.lineTo(-r * 0.56f, r * 0.34f);
                ms.lineTo(-r * 0.45f, r * 0.16f); ms.lineTo(r * 0.10f, r * 0.20f); ms.close();
                c.drawPath(ms, p); p.setStyle(Paint.Style.STROKE); p.setColor(lineMain); c.drawPath(ms, p);
                c.restore();
                break;

            case "arrows": // 流星雨：三道斜掠陨石火尾
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); p.setColor(lineMain);
                float[][] mts = {{-0.55f, 0.25f, 0.20f, -0.50f}, {-0.15f, 0.68f, 0.72f, -0.18f}, {-0.75f, 0.72f, -0.12f, 0.08f}};
                for (float[] m : mts) {
                    c.drawLine(m[0] * r, m[1] * r, m[2] * r, m[3] * r, p);
                    p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(col, 95));
                    c.drawCircle(m[0] * r, m[1] * r, 2.3f * dp, p);
                    p.setStyle(Paint.Style.STROKE); p.setColor(lineMain);
                }
                break;

            case "barbarian": // 敌群突袭：雷达同心环 + 三机楔形编队
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.0f * dp); p.setColor(lineFine);
                c.drawCircle(0, 0, r * 0.90f, p); c.drawCircle(0, 0, r * 0.52f, p);
                p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(col, 68));
                float[][] pts = {{0.35f, 0f}, {-0.28f, -0.40f}, {-0.28f, 0.40f}};
                for (float[] pt : pts) {
                    Path tr = new Path();
                    tr.moveTo((pt[0] + 0.26f) * r, pt[1] * r);
                    tr.lineTo((pt[0] - 0.18f) * r, (pt[1] - 0.16f) * r);
                    tr.lineTo((pt[0] - 0.18f) * r, (pt[1] + 0.16f) * r);
                    tr.close(); c.drawPath(tr, p);
                }
                break;

            case "duel": // 对射：交叉双光束与中央星芒
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.8f * dp); p.setColor(lineMain);
                c.drawLine(-r * 0.84f, -r * 0.64f, r * 0.84f, r * 0.64f, p);
                p.setColor(brassLine);
                c.drawLine(r * 0.84f, -r * 0.64f, -r * 0.84f, r * 0.64f, p);
                p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(col, 72));
                drawTinyDiamond(c, 0, 0, r * 0.34f, p);
                break;

            case "nullify": // 反制：断裂星环 + 截断棱镜刃
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.4f * dp); p.setColor(lineMain);
                c.drawArc(-r * 0.80f, -r * 0.80f, r * 0.80f, r * 0.80f, -65f, 130f, false, p);
                c.drawArc(-r * 0.80f, -r * 0.80f, r * 0.80f, r * 0.80f, 115f, 130f, false, p);
                p.setStrokeWidth(2.0f * dp); p.setColor(brassLine);
                c.drawLine(-r * 0.72f, r * 0.72f, r * 0.72f, -r * 0.72f, p);
                break;

            case "indulge": // 禁航：黄铜星锚 + 外锁环
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.3f * dp); p.setColor(lineMain);
                c.drawCircle(0, 0, r * 0.88f, p);
                c.drawLine(0, -r * 0.56f, 0, r * 0.56f, p);
                c.drawLine(-r * 0.34f, -r * 0.24f, r * 0.34f, -r * 0.24f, p);
                c.drawArc(-r * 0.52f, -r * 0.20f, r * 0.52f, r * 0.62f, 20f, 140f, false, p);
                c.drawCircle(0, -r * 0.62f, r * 0.14f, p);
                break;

            case "snatch": // 掠夺：三爪磁力抓钩 + 波纹
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.4f * dp); p.setColor(lineMain);
                c.drawLine(-r * 0.75f, 0, r * 0.18f, 0, p);
                c.drawArc(0, -r * 0.56f, r * 0.85f, r * 0.56f, 110f, 140f, false, p);
                p.setColor(brassLine); c.drawCircle(r * 0.48f, 0, r * 0.20f, p);
                break;

            case "dismantle": // 拆毁：裂开装甲块 + 爆破裂纹
                p.setStyle(Paint.Style.FILL); p.setColor(softFill);
                c.drawRect(-r * 0.72f, -r * 0.54f, -r * 0.08f, r * 0.54f, p);
                c.drawRect(r * 0.12f, -r * 0.44f, r * 0.74f, r * 0.58f, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.4f * dp); p.setColor(lineMain);
                c.drawRect(-r * 0.72f, -r * 0.54f, -r * 0.08f, r * 0.54f, p);
                c.drawRect(r * 0.12f, -r * 0.44f, r * 0.74f, r * 0.58f, p);
                p.setColor(brassLine); c.drawLine(-r * 0.06f, -r * 0.74f, r * 0.10f, r * 0.74f, p);
                break;

            case "draw2": // 补给：双翼补给箱
                p.setStyle(Paint.Style.FILL); p.setColor(softFill);
                c.drawRoundRect(-r * 0.66f, -r * 0.46f, r * 0.66f, r * 0.46f, 4f * dp, 4f * dp, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.4f * dp); p.setColor(lineMain);
                c.drawRoundRect(-r * 0.66f, -r * 0.46f, r * 0.66f, r * 0.46f, 4f * dp, 4f * dp, p);
                c.drawLine(-r * 0.66f, 0, r * 0.66f, 0, p);
                c.drawLine(0, -r * 0.46f, 0, r * 0.46f, p);
                break;

            case "garden": // 全舰休整：四向生命星阵
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.2f * dp); p.setColor(lineMain);
                c.drawCircle(0, 0, r * 0.82f, p);
                for (int i = 0; i < 4; i++) {
                    double a = i * Math.PI / 2.0;
                    drawTinyDiamond(c, (float) Math.cos(a) * r * 0.76f, (float) Math.sin(a) * r * 0.76f, r * 0.16f, p);
                }
                p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(col, 48));
                drawTinyDiamond(c, 0, 0, r * 0.38f, p);
                break;

            case "swap_hand": // 调换：双星互换弧箭
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); p.setColor(lineMain);
                c.drawArc(-r * 0.78f, -r * 0.78f, r * 0.78f, r * 0.78f, -150f, 125f, false, p);
                p.setColor(brassLine);
                c.drawArc(-r * 0.78f, -r * 0.78f, r * 0.78f, r * 0.78f, 30f, 125f, false, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(-r * 0.44f, 0, r * 0.16f, p); c.drawCircle(r * 0.44f, 0, r * 0.16f, p);
                break;

            case "scan": // 速射令：双连发加速箭
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); p.setColor(lineMain);
                for (int i = -1; i <= 1; i += 2) {
                    float ox = i * r * 0.28f;
                    c.drawLine(ox - r * 0.30f, -r * 0.48f, ox + r * 0.22f, 0, p);
                    c.drawLine(ox - r * 0.30f, r * 0.48f, ox + r * 0.22f, 0, p);
                }
                break;

            case "crossbow": // 连射炮：转轮多管机炮
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.4f * dp); p.setColor(lineMain);
                c.drawCircle(-r * 0.25f, 0, r * 0.42f, p);
                for (float dy : new float[]{-0.26f, 0f, 0.26f}) c.drawLine(-r * 0.20f, dy * r, r * 0.82f, dy * r, p);
                break;

            case "qingfeng": // 穿甲炮：棱刺狙击长炮
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.6f * dp); p.setColor(lineMain);
                c.drawLine(-r * 0.85f, 0, r * 0.88f, 0, p);
                p.setColor(brassLine);
                c.drawLine(-r * 0.55f, -r * 0.22f, r * 0.40f, -r * 0.08f, p);
                c.drawLine(-r * 0.55f, r * 0.22f, r * 0.40f, r * 0.08f, p);
                break;

            case "iceblade": // 电磁炮：双轨线圈导轨
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.4f * dp); p.setColor(lineMain);
                c.drawLine(-r * 0.78f, -r * 0.22f, r * 0.82f, -r * 0.22f, p);
                c.drawLine(-r * 0.78f, r * 0.22f, r * 0.82f, r * 0.22f, p);
                p.setColor(brassLine);
                for (float dx : new float[]{-0.42f, -0.05f, 0.32f}) c.drawLine(dx * r, -r * 0.36f, dx * r, r * 0.36f, p);
                break;

            case "bagua": // 光镜甲：八面棱镜折射阵
                drawHex(c, r * 0.86f, 15f, softFill, lineMain, 1.3f * dp, p);
                p.setStyle(Paint.Style.STROKE); p.setColor(brassLine); p.setStrokeWidth(1.2f * dp);
                c.drawCircle(0, 0, r * 0.36f, p);
                break;

            case "renwang": // 玄钢甲：重铆钉厚盾板
                Path sh = new Path();
                sh.moveTo(0, -r * 0.82f); sh.lineTo(r * 0.68f, -r * 0.44f); sh.lineTo(r * 0.56f, r * 0.34f);
                sh.lineTo(0, r * 0.86f); sh.lineTo(-r * 0.56f, r * 0.34f); sh.lineTo(-r * 0.68f, -r * 0.44f); sh.close();
                p.setStyle(Paint.Style.FILL); p.setColor(softFill); c.drawPath(sh, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); p.setColor(lineMain); c.drawPath(sh, p);
                c.drawLine(0, -r * 0.78f, 0, r * 0.80f, p);
                break;

            case "horse_plus": // 远距翼：折叠隐形推力翼
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.4f * dp); p.setColor(lineMain);
                Path w1 = new Path();
                w1.moveTo(-r * 0.76f, 0); w1.lineTo(r * 0.54f, -r * 0.68f); w1.lineTo(r * 0.24f, 0);
                w1.lineTo(r * 0.54f, r * 0.68f); w1.close();
                p.setStyle(Paint.Style.FILL); p.setColor(softFill); c.drawPath(w1, p);
                p.setStyle(Paint.Style.STROKE); p.setColor(lineMain); c.drawPath(w1, p);
                break;

            case "horse_minus": // 追击翼：后掠矢量加力翼
                Path w2 = new Path();
                w2.moveTo(r * 0.78f, 0); w2.lineTo(-r * 0.54f, -r * 0.68f); w2.lineTo(-r * 0.22f, 0);
                w2.lineTo(-r * 0.54f, r * 0.68f); w2.close();
                p.setStyle(Paint.Style.FILL); p.setColor(softFill); c.drawPath(w2, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.4f * dp); p.setColor(lineMain); c.drawPath(w2, p);
                break;

            default:
                p.setStyle(Paint.Style.STROKE); p.setColor(lineMain); c.drawCircle(0, 0, r * 0.6f, p);
                break;
        }
        c.restore();
    }

    private static void drawHex(Canvas c, float rad, float degOff, int fill, int stroke, float sw, Paint p) {
        Path hp = new Path();
        for (int i = 0; i < 6; i++) {
            double a = Math.toRadians(60 * i + degOff);
            float hx = (float) Math.cos(a) * rad, hy = (float) Math.sin(a) * rad;
            if (i == 0) hp.moveTo(hx, hy); else hp.lineTo(hx, hy);
        }
        hp.close();
        if (fill != 0) { p.setStyle(Paint.Style.FILL); p.setColor(fill); c.drawPath(hp, p); }
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw); p.setColor(stroke); c.drawPath(hp, p);
    }
}
