package com.yulemokuai.game;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;

/**
 * 手作水墨视觉工具与物理缓动函数集合。
 */
public final class UiUtil {
    public static final int PAPER = 0xFFF2ECE0;
    public static final int PAPER_CARD = 0xFFFAF5EB;
    public static final int PAPER_WARM = 0xFFEDE3CE;
    public static final int INK = 0xFF201B18;
    public static final int INK_SOFT = 0xFF4A4038;
    public static final int INK_MUTED = 0xFF70655B;
    public static final int CINNABAR = 0xFFC1352B;
    public static final int CINNABAR_DARK = 0xFF8C2119;
    public static final int INDIGO = 0xFF274C5E;
    public static final int BAMBOO = 0xFF3E7057;
    public static final int OCHRE = 0xFFD18F2A;
    public static final int OCHRE_LIGHT = 0xFFF3C86A;
    public static final int PLUM = 0xFF7B4B85;
    public static final int WOOD_DARK = 0xFF3B2B20;
    public static final int WOOD_MID = 0xFF523C2C;

    private UiUtil() {}

    public static void enableImmersive(Activity act, boolean fullscreen) {
        if (act == null || act.getWindow() == null) return;
        View decor = act.getWindow().getDecorView();
        if (decor == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            act.getWindow().setDecorFitsSystemWindows(false);
            Runnable apply = () -> {
                if (act.isFinishing() || act.isDestroyed()) return;
                WindowInsetsController ctrl = decor.getWindowInsetsController();
                if (ctrl == null) {
                    try {
                        ctrl = act.getWindow().getInsetsController();
                    } catch (Throwable ignored) {
                        ctrl = null;
                    }
                }
                if (ctrl == null) return;
                if (fullscreen) {
                    ctrl.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                    ctrl.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                } else {
                    ctrl.setSystemBarsAppearance(
                        WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                        WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                    );
                }
            };
            if (decor.isAttachedToWindow()) {
                apply.run();
            } else {
                decor.post(apply);
            }
        } else {
            @SuppressWarnings("deprecation")
            int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
            if (fullscreen) {
                flags |= View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            } else {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            }
            decor.setSystemUiVisibility(flags);
        }
    }

    public static BitmapShader loadPattern(Context ctx, int resId) {
        Bitmap bmp = BitmapFactory.decodeResource(ctx.getResources(), resId);
        return new BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
    }

    public static Typeface serifBold() {
        return Typeface.create(Typeface.SERIF, Typeface.BOLD);
    }

    public static Typeface sansBold() {
        return Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
    }

    /** 绘制带实体硬影与细墨线的手作纸卡 */
    public static void drawPaperCard(
        Canvas c, RectF r, float radius, int fill, int border, float stroke, float shadowOff, Paint p
    ) {
        if (shadowOff > 0f) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x38201B18);
            c.drawRoundRect(r.left + shadowOff * 0.4f, r.top + shadowOff, r.right + shadowOff * 0.4f, r.bottom + shadowOff, radius, radius, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(fill);
        c.drawRoundRect(r, radius, radius, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(stroke);
        p.setColor(border);
        c.drawRoundRect(r, radius, radius, p);
    }

    /** 绘制朱文/白文方形小印章 */
    public static void drawSeal(
        Canvas c, float cx, float cy, float size, String text, int color, boolean filled, Paint p
    ) {
        RectF r = new RectF(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f);
        float rad = size * 0.16f;
        if (filled) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(color);
            c.drawRoundRect(r, rad, rad, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.5f, size * 0.055f));
            p.setColor(0x88FAF5EB);
            float ins = size * 0.11f;
            c.drawRoundRect(r.left + ins, r.top + ins, r.right - ins, r.bottom - ins, rad * 0.6f, rad * 0.6f, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(PAPER_CARD);
        } else {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xE6FAF5EB);
            c.drawRoundRect(r, rad, rad, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(2f, size * 0.075f));
            p.setColor(color);
            c.drawRoundRect(r, rad, rad, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(color);
        }
        p.setTypeface(serifBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(text.length() == 1 ? size * 0.56f : size * 0.36f);
        Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText(text, cx, cy - (fm.ascent + fm.descent) / 2f, p);
    }

    /** 绘制实体按压按钮 */
    public static void drawButton(
        Canvas c, RectF r, String label, int bg, int fg, float stroke, float shadowOff, float press, Paint p, float textSize
    ) {
        float dy = press * shadowOff;
        float rad = Math.min(r.height() * 0.32f, stroke * 6.5f);
        RectF shifted = new RectF(r.left, r.top + dy, r.right, r.bottom + dy);
        if (shadowOff - dy > 0.5f) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(INK);
            c.drawRoundRect(r.left, r.top + shadowOff, r.right, r.bottom + shadowOff, rad, rad, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(bg);
        c.drawRoundRect(shifted, rad, rad, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(stroke);
        p.setColor(INK);
        c.drawRoundRect(shifted, rad, rad, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(fg);
        p.setTypeface(sansBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(textSize);
        Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText(label, shifted.centerX(), shifted.centerY() - (fm.ascent + fm.descent) / 2f, p);
    }

    public static float easeOutCubic(float t) {
        float u = 1f - clamp01(t);
        return 1f - u * u * u;
    }

    public static float easeOutBack(float t) {
        t = clamp01(t);
        float c1 = 1.70158f;
        float c3 = c1 + 1f;
        return 1f + c3 * (float) Math.pow(t - 1f, 3) + c1 * (float) Math.pow(t - 1f, 2);
    }

    public static float easeInCubic(float t) {
        t = clamp01(t);
        return t * t * t;
    }

    public static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    public static int mixColor(int a, int b, float t) {
        t = clamp01(t);
        int al = (int) (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t);
        int r = (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t);
        int g = (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t);
        int bl = (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t);
        return Color.argb(al, r, g, bl);
    }

    public static int withAlpha(int col, int alpha) {
        return Color.argb(Math.max(0, Math.min(255, alpha)), Color.red(col), Color.green(col), Color.blue(col));
    }

    /** 感知均匀 OKLCH 转 sRGB（用于窑彩辨色科学色差） */
    public static int oklchToColor(double L, double C, double hueDeg) {
        double hRad = Math.toRadians(hueDeg);
        double a = C * Math.cos(hRad);
        double b = C * Math.sin(hRad);

        double l_ = L + 0.3963377774 * a + 0.2158037573 * b;
        double m_ = L - 0.1055613458 * a - 0.0638541728 * b;
        double s_ = L - 0.0894841775 * a - 1.2914855480 * b;

        double l = l_ * l_ * l_;
        double m = m_ * m_ * m_;
        double s = s_ * s_ * s_;

        double rl = +4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s;
        double gl = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s;
        double bl = -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s;

        return Color.rgb(linearToSrgb(rl), linearToSrgb(gl), linearToSrgb(bl));
    }

    private static int linearToSrgb(double x) {
        double clamped = Math.max(0.0, Math.min(1.0, x));
        double v = clamped <= 0.0031308
            ? 12.92 * clamped
            : 1.055 * Math.pow(clamped, 1.0 / 2.4) - 0.055;
        return (int) Math.round(Math.max(0.0, Math.min(255.0, v * 255.0)));
    }
}
