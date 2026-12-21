package com.yulemokuai.game;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * 《梦想甜品屋》统一 1.6dp 单色手作线框矢量图标（与网页端内联 SVG 1:1 对应，彻底告别系统 Emoji）。
 */
public final class BakeryIcons {
    public static final int BACK = 0;
    public static final int COIN = 1;
    public static final int STAR = 2;
    public static final int BOLT = 3;
    public static final int SEARCH = 4;
    public static final int TEA = 5;
    public static final int MOON = 6;
    public static final int HOUSE = 7;
    public static final int FLASK = 8;
    public static final int TROPHY = 9;
    public static final int BOOK = 10;

    private static final Path PATH = new Path();
    private static final RectF RF = new RectF();

    private BakeryIcons() {}

    public static void draw(Canvas c, int id, float cx, float cy, float size, int color, Paint p) {
        float s = size * 0.5f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(Math.max(1.5f, size * 0.105f));
        p.setColor(color);
        PATH.reset();

        switch (id) {
            case BACK:
                PATH.moveTo(cx + s * 0.28f, cy - s * 0.62f);
                PATH.lineTo(cx - s * 0.34f, cy);
                PATH.lineTo(cx + s * 0.28f, cy + s * 0.62f);
                c.drawPath(PATH, p);
                break;

            case COIN:
                c.drawCircle(cx, cy, s * 0.78f, p);
                c.drawLine(cx, cy - s * 0.42f, cx, cy + s * 0.42f, p);
                c.drawLine(cx - s * 0.28f, cy - s * 0.14f, cx + s * 0.28f, cy - s * 0.14f, p);
                c.drawLine(cx - s * 0.28f, cy + s * 0.16f, cx + s * 0.28f, cy + s * 0.16f, p);
                break;

            case STAR:
                for (int i = 0; i < 10; i++) {
                    double ang = Math.toRadians(-90 + i * 36);
                    float r = (i % 2 == 0) ? s * 0.85f : s * 0.38f;
                    float x = cx + (float) Math.cos(ang) * r;
                    float y = cy + (float) Math.sin(ang) * r;
                    if (i == 0) PATH.moveTo(x, y); else PATH.lineTo(x, y);
                }
                PATH.close();
                c.drawPath(PATH, p);
                break;

            case BOLT:
                PATH.moveTo(cx + s * 0.10f, cy - s * 0.84f);
                PATH.lineTo(cx - s * 0.56f, cy + s * 0.08f);
                PATH.lineTo(cx + s * 0.02f, cy + s * 0.08f);
                PATH.lineTo(cx - s * 0.12f, cy + s * 0.84f);
                PATH.lineTo(cx + s * 0.56f, cy - s * 0.08f);
                PATH.lineTo(cx - s * 0.02f, cy - s * 0.08f);
                PATH.close();
                c.drawPath(PATH, p);
                break;

            case SEARCH:
                c.drawCircle(cx - s * 0.14f, cy - s * 0.14f, s * 0.56f, p);
                c.drawLine(cx + s * 0.28f, cy + s * 0.28f, cx + s * 0.78f, cy + s * 0.78f, p);
                break;

            case TEA:
                RF.set(cx - s * 0.65f, cy - s * 0.15f, cx + s * 0.35f, cy + s * 0.78f);
                c.drawRoundRect(RF, s * 0.32f, s * 0.32f, p);
                RF.set(cx + s * 0.28f, cy - s * 0.02f, cx + s * 0.76f, cy + s * 0.44f);
                c.drawArc(RF, -90, 180, false, p);
                c.drawLine(cx - s * 0.32f, cy - s * 0.40f, cx - s * 0.24f, cy - s * 0.72f, p);
                c.drawLine(cx + s * 0.05f, cy - s * 0.40f, cx + s * 0.13f, cy - s * 0.72f, p);
                break;

            case MOON:
                RF.set(cx - s * 0.72f, cy - s * 0.72f, cx + s * 0.72f, cy + s * 0.72f);
                c.drawArc(RF, 40, 235, false, p);
                RF.set(cx - s * 0.20f, cy - s * 0.84f, cx + s * 0.92f, cy + s * 0.34f);
                c.drawArc(RF, 118, 128, false, p);
                break;

            case HOUSE:
                PATH.moveTo(cx - s * 0.82f, cy - s * 0.08f);
                PATH.lineTo(cx, cy - s * 0.78f);
                PATH.lineTo(cx + s * 0.82f, cy - s * 0.08f);
                c.drawPath(PATH, p);
                c.drawRect(cx - s * 0.58f, cy - s * 0.08f, cx + s * 0.58f, cy + s * 0.78f, p);
                c.drawRect(cx - s * 0.20f, cy + s * 0.24f, cx + s * 0.20f, cy + s * 0.78f, p);
                break;

            case FLASK:
                c.drawLine(cx - s * 0.30f, cy - s * 0.78f, cx + s * 0.30f, cy - s * 0.78f, p);
                PATH.moveTo(cx - s * 0.18f, cy - s * 0.78f);
                PATH.lineTo(cx - s * 0.18f, cy - s * 0.22f);
                PATH.lineTo(cx - s * 0.68f, cy + s * 0.66f);
                PATH.lineTo(cx + s * 0.68f, cy + s * 0.66f);
                PATH.lineTo(cx + s * 0.18f, cy - s * 0.22f);
                PATH.lineTo(cx + s * 0.18f, cy - s * 0.78f);
                c.drawPath(PATH, p);
                c.drawLine(cx - s * 0.38f, cy + s * 0.26f, cx + s * 0.38f, cy + s * 0.26f, p);
                break;

            case TROPHY:
                RF.set(cx - s * 0.44f, cy - s * 0.76f, cx + s * 0.44f, cy + s * 0.12f);
                c.drawRoundRect(RF, s * 0.22f, s * 0.28f, p);
                c.drawLine(cx, cy + s * 0.12f, cx, cy + s * 0.66f, p);
                c.drawLine(cx - s * 0.42f, cy + s * 0.66f, cx + s * 0.42f, cy + s * 0.66f, p);
                RF.set(cx - s * 0.80f, cy - s * 0.58f, cx - s * 0.44f, cy - s * 0.12f);
                c.drawArc(RF, 90, 180, false, p);
                RF.set(cx + s * 0.44f, cy - s * 0.58f, cx + s * 0.80f, cy - s * 0.12f);
                c.drawArc(RF, -90, 180, false, p);
                break;

            case BOOK:
                RF.set(cx - s * 0.64f, cy - s * 0.76f, cx + s * 0.66f, cy + s * 0.74f);
                c.drawRoundRect(RF, s * 0.16f, s * 0.16f, p);
                c.drawLine(cx - s * 0.28f, cy - s * 0.76f, cx - s * 0.28f, cy + s * 0.74f, p);
                c.drawLine(cx - s * 0.04f, cy - s * 0.26f, cx + s * 0.40f, cy - s * 0.26f, p);
                c.drawLine(cx - s * 0.04f, cy + s * 0.10f, cx + s * 0.34f, cy + s * 0.10f, p);
                break;
        }
        p.setStyle(Paint.Style.FILL);
    }
}
