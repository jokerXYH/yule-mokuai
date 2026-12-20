package com.yulemokuai.game;

import android.content.Context;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 窑彩辨色 —— 釉面瓷砖质感 + OKLCH 感知均匀色差引擎。
 * 特性：限时冲关/禅意双模式、偏浅/偏暗/偏暖/偏冷轮换、失败对比标尺、段位印章、色弱辅助纹理。
 */
public class ColorBlocksView extends View implements Choreographer.FrameCallback {
    private static final String[] Q_LABELS = {"偏浅", "偏暗", "偏暖", "偏冷"};

    private static final class Ripple {
        float x, y, r, maxR, life, maxLife;
        int col;
        Ripple(float x, float y, float maxR, float maxLife, int col) {
            this.x = x; this.y = y; this.maxR = maxR; this.life = maxLife; this.maxLife = maxLife; this.col = col;
        }
    }

    private final GamePrefs prefs;
    private final GameAudio audio;
    private final GameHaptics haptics;
    private final Runnable onBack;
    private final Random rng = new Random();

    private final BitmapShader paperShader;
    private final Paint paperPaint = new Paint();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF btnBack = new RectF();
    private final RectF btnReset = new RectF();
    private final RectF btnTimed = new RectF();
    private final RectF btnZen = new RectF();
    private final RectF btnAssist = new RectF();
    private final RectF modalRect = new RectF();
    private final RectF modalRetry = new RectF();
    private final RectF modalHome = new RectF();

    private boolean timedMode = true;
    private int score = 0;
    private int level = 1;
    private int streak = 0;
    private int lives = 3;
    private float timeLeft = 45f;
    private float maxTime = 45f;

    private int gridN = 3;
    private int targetIdx = 0;
    private int baseColor = 0, targetColor = 0, baseEdge = 0, targetEdge = 0;
    private int qType = 0;
    private double deltaVal = 0.0;
    private float boardPop = 0f;
    private float shakeT = 0f;
    private int wrongIdx = -1;
    private float wrongShake = 0f;
    private boolean gameOver = false;
    private float animTime = 0f;
    private final List<Ripple> ripples = new ArrayList<>();

    private float boardLeft, boardTop, boardSize;
    private float topInset = 0f, bottomInset = 0f;
    private long lastNs = 0L;
    private boolean running = false;

    public ColorBlocksView(Context ctx, GamePrefs prefs, GameAudio audio, GameHaptics haptics, Runnable onBack) {
        super(ctx);
        this.prefs = prefs;
        this.audio = audio;
        this.haptics = haptics;
        this.onBack = onBack;
        paperShader = UiUtil.loadPattern(ctx, R.drawable.tex_xuan_paper);
        paperPaint.setShader(paperShader);
        setLayerType(LAYER_TYPE_HARDWARE, null);
        restart(true);
    }

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            topInset = sys.top;
            bottomInset = sys.bottom;
        } else {
            topInset = insets.getSystemWindowInsetTop();
            bottomInset = insets.getSystemWindowInsetBottom();
        }
        layoutRegions(getWidth(), getHeight());
        return super.onApplyWindowInsets(insets);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        layoutRegions(w, h);
    }

    private void layoutRegions(int w, int h) {
        if (w <= 0 || h <= 0) return;
        float dp = dp();
        float pad = 16f * dp;
        float topY = Math.max(topInset + 10f * dp, 20f * dp);
        btnBack.set(pad, topY, pad + 68f * dp, topY + 36f * dp);
        btnReset.set(w - pad - 68f * dp, topY, w - pad, topY + 36f * dp);

        float tabY = topY + 48f * dp;
        btnTimed.set(pad, tabY, pad + 82f * dp, tabY + 34f * dp);
        btnZen.set(btnTimed.right + 6f * dp, tabY, btnTimed.right + 88f * dp, tabY + 34f * dp);
        btnAssist.set(w - pad - 88f * dp, tabY, w - pad, tabY + 34f * dp);

        float hudBottom = tabY + 34f * dp + 86f * dp;
        float availH = h - hudBottom - Math.max(bottomInset, 14f * dp) - 70f * dp;
        boardSize = Math.min(w - pad * 2f - 6f * dp, availH);
        boardLeft = (w - boardSize) / 2f;
        boardTop = hudBottom + Math.max(0f, (availH - boardSize) * 0.35f);

        float mw = Math.min(w - 40f * dp, 336f * dp);
        float mh = 296f * dp;
        modalRect.set((w - mw) / 2f, (h - mh) / 2f, (w + mw) / 2f, (h + mh) / 2f);
        modalRetry.set(modalRect.left + 22f * dp, modalRect.bottom - 58f * dp, modalRect.centerX() - 6f * dp, modalRect.bottom - 18f * dp);
        modalHome.set(modalRect.centerX() + 6f * dp, modalRect.bottom - 58f * dp, modalRect.right - 22f * dp, modalRect.bottom - 18f * dp);
    }

    private float dp() { return getResources().getDisplayMetrics().density; }

    private void restart(boolean isTimed) {
        timedMode = isTimed;
        score = 0;
        level = 1;
        streak = 0;
        lives = 3;
        timeLeft = 45f;
        maxTime = 45f;
        wrongIdx = -1;
        gameOver = false;
        ripples.clear();
        nextRound();
    }

    private void nextRound() {
        gridN = Math.min(7, 3 + (level - 1) / 4);
        targetIdx = rng.nextInt(gridN * gridN);
        wrongIdx = -1;

        double baseHue = rng.nextDouble() * 360.0;
        double baseL = 0.56 + rng.nextDouble() * 0.14;
        double baseC = 0.11 + rng.nextDouble() * 0.06;

        // 难度随关卡平滑收窄
        qType = level <= 4 ? 0 : (level <= 8 ? rng.nextInt(2) : rng.nextInt(4));
        if (qType == 0 || qType == 1) {
            double dL = Math.max(0.026, 0.145 - (level - 1) * 0.0085);
            deltaVal = dL;
            double tL = qType == 0 ? Math.min(0.88, baseL + dL) : Math.max(0.28, baseL - dL);
            baseColor = UiUtil.oklchToColor(baseL, baseC, baseHue);
            targetColor = UiUtil.oklchToColor(tL, baseC, baseHue);
            baseEdge = UiUtil.oklchToColor(baseL - 0.14, baseC, baseHue);
            targetEdge = UiUtil.oklchToColor(tL - 0.14, baseC, baseHue);
        } else {
            double dH = Math.max(6.0, 26.0 - (level - 6) * 1.4);
            deltaVal = dH;
            double tH = qType == 2 ? (baseHue - dH + 360.0) % 360.0 : (baseHue + dH) % 360.0;
            baseColor = UiUtil.oklchToColor(baseL, baseC, baseHue);
            targetColor = UiUtil.oklchToColor(baseL, baseC, tH);
            baseEdge = UiUtil.oklchToColor(baseL - 0.14, baseC, baseHue);
            targetEdge = UiUtil.oklchToColor(baseL - 0.14, baseC, tH);
        }
        boardPop = 1f;
    }

    private String rankStamp() {
        if (score >= 420) return "宗师眸光";
        if (score >= 240) return "秋毫明察";
        if (score >= 120) return "匠心识色";
        return "初窥窑门";
    }

    public void resume() {
        if (!running) {
            running = true;
            lastNs = System.nanoTime();
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    public void pause() {
        running = false;
        Choreographer.getInstance().removeFrameCallback(this);
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (!running) return;
        float dt = Math.min(0.05f, Math.max(0.001f, (frameTimeNanos - lastNs) / 1e9f));
        lastNs = frameTimeNanos;
        animTime += dt;
        boardPop = Math.max(0f, boardPop - dt * 4.5f);
        shakeT = Math.max(0f, shakeT - dt * 4f);
        wrongShake = Math.max(0f, wrongShake - dt * 3.8f);

        for (int i = ripples.size() - 1; i >= 0; i--) {
            Ripple rp = ripples.get(i);
            rp.life -= dt;
            if (rp.life <= 0f) ripples.remove(i);
            else rp.r = rp.maxR * UiUtil.easeOutCubic(1f - rp.life / rp.maxLife);
        }

        if (timedMode && !gameOver) {
            timeLeft -= dt;
            if (timeLeft <= 0f) {
                timeLeft = 0f;
                finishGame();
            }
        }
        invalidate();
        Choreographer.getInstance().postFrameCallback(this);
    }

    private void finishGame() {
        gameOver = true;
        prefs.updateBest(timedMode ? "color_timed" : "color_zen", score);
        audio.invalid();
        haptics.stamp();
    }

    @Override
    protected void onDraw(Canvas c) {
        float dp = dp();
        int w = getWidth(), h = getHeight();
        c.drawRect(0, 0, w, h, paperPaint);

        UiUtil.drawButton(c, btnBack, "‹ 大厅", UiUtil.PAPER_CARD, UiUtil.INK, 2f * dp, 2.5f * dp, 0f, p, 13f * dp);
        UiUtil.drawButton(c, btnReset, "重开", UiUtil.PAPER_CARD, UiUtil.INK, 2f * dp, 2.5f * dp, 0f, p, 13f * dp);
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(UiUtil.serifBold());
        p.setColor(UiUtil.INK);
        p.setTextSize(21f * dp);
        c.drawText("窑彩辨色", w / 2f, btnBack.centerY() + 7f * dp, p);

        UiUtil.drawButton(c, btnTimed, "限时冲关", timedMode ? UiUtil.BAMBOO : UiUtil.PAPER_WARM, timedMode ? UiUtil.PAPER_CARD : UiUtil.INK_SOFT, 1.8f * dp, 2f * dp, timedMode ? 0.3f : 0f, p, 12.5f * dp);
        UiUtil.drawButton(c, btnZen, "禅意练习", !timedMode ? UiUtil.INDIGO : UiUtil.PAPER_WARM, !timedMode ? UiUtil.PAPER_CARD : UiUtil.INK_SOFT, 1.8f * dp, 2f * dp, !timedMode ? 0.3f : 0f, p, 12.5f * dp);
        boolean assist = prefs.isColorAssist();
        UiUtil.drawButton(c, btnAssist, assist ? "辅助纹·开" : "辅助纹·关", assist ? UiUtil.OCHRE_LIGHT : UiUtil.PAPER_CARD, UiUtil.INK, 1.6f * dp, 1.8f * dp, 0f, p, 11.5f * dp);

        // 顶部状态栏
        RectF hud = new RectF(16f * dp, btnTimed.bottom + 12f * dp, w - 16f * dp, btnTimed.bottom + 72f * dp);
        UiUtil.drawPaperCard(c, hud, 14f * dp, UiUtil.PAPER_CARD, streak >= 5 ? UiUtil.OCHRE : UiUtil.INK, (streak >= 5 ? 3f : 2.2f) * dp, 3.5f * dp, p);

        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(UiUtil.sansBold());
        p.setColor(UiUtil.INK_MUTED);
        p.setTextSize(11f * dp);
        c.drawText("第 " + level + " 题 · 找" + Q_LABELS[qType], hud.left + 16f * dp, hud.top + 22f * dp, p);
        p.setColor(UiUtil.INK);
        p.setTypeface(UiUtil.serifBold());
        p.setTextSize(22f * dp);
        c.drawText(score + " 分", hud.left + 16f * dp, hud.bottom - 13f * dp, p);

        // 连对角标
        if (streak >= 2) {
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(UiUtil.serifBold());
            p.setColor(UiUtil.CINNABAR);
            p.setTextSize(15f * dp);
            c.drawText("连对 " + streak, hud.centerX(), hud.centerY() + 6f * dp, p);
        }

        // 时间或生命
        p.setTextAlign(Paint.Align.RIGHT);
        if (timedMode) {
            boolean urgent = timeLeft <= 8f;
            p.setTypeface(UiUtil.sansBold());
            p.setColor(urgent ? UiUtil.CINNABAR : UiUtil.INK_MUTED);
            p.setTextSize(11f * dp);
            c.drawText("剩余时间", hud.right - 16f * dp, hud.top + 22f * dp, p);
            p.setTypeface(UiUtil.serifBold());
            p.setTextSize(22f * dp);
            c.drawText(String.format("%.1fs", timeLeft), hud.right - 16f * dp, hud.bottom - 13f * dp, p);
            // 细进度条
            float barW = hud.width() - 32f * dp;
            float frac = UiUtil.clamp01(timeLeft / maxTime);
            p.setColor(0x22201B18);
            c.drawRoundRect(hud.left + 16f * dp, hud.bottom - 5f * dp, hud.right - 16f * dp, hud.bottom - 2f * dp, 2f * dp, 2f * dp, p);
            p.setColor(urgent ? UiUtil.CINNABAR : UiUtil.BAMBOO);
            c.drawRoundRect(hud.left + 16f * dp, hud.bottom - 5f * dp, hud.left + 16f * dp + barW * frac, hud.bottom - 2f * dp, 2f * dp, 2f * dp, p);
        } else {
            p.setTypeface(UiUtil.sansBold());
            p.setColor(UiUtil.INK_MUTED);
            p.setTextSize(11f * dp);
            c.drawText("剩余机会", hud.right - 16f * dp, hud.top + 22f * dp, p);
            p.setColor(UiUtil.CINNABAR);
            p.setTextSize(20f * dp);
            String hearts = "";
            for (int i = 0; i < 3; i++) hearts += (i < lives ? "● " : "○ ");
            c.drawText(hearts.trim(), hud.right - 16f * dp, hud.bottom - 14f * dp, p);
        }

        // 木托盘
        float shx = shakeT > 0f ? (float) Math.sin(shakeT * 38f) * 6f * dp * shakeT : 0f;
        c.save();
        c.translate(shx, 0f);
        RectF tray = new RectF(boardLeft - 10f * dp, boardTop - 10f * dp, boardLeft + boardSize + 10f * dp, boardTop + boardSize + 10f * dp);
        UiUtil.drawPaperCard(c, tray, 20f * dp, UiUtil.WOOD_DARK, UiUtil.INK, 2.6f * dp, 6f * dp, p);

        // 釉面瓷砖
        float gap = Math.max(4f * dp, 11f * dp - gridN * 0.9f * dp);
        float ts = (boardSize - gap * (gridN - 1)) / gridN;
        float popScale = 1f - 0.10f * boardPop;
        for (int i = 0; i < gridN * gridN; i++) {
            int gx = i % gridN, gy = i / gridN;
            boolean isTgt = (i == targetIdx);
            float cx = boardLeft + gx * (ts + gap) + ts / 2f;
            float cy = boardTop + gy * (ts + gap) + ts / 2f;
            float wx = (i == wrongIdx) ? (float) Math.sin(wrongShake * 32f) * 5f * dp : 0f;

            c.save();
            c.translate(cx + wx, cy);
            float sc = popScale;
            if (gameOver && isTgt) sc *= 1.07f + 0.05f * (float) Math.sin(animTime * 6f);
            c.scale(sc, sc);
            float half = ts / 2f;
            RectF tr = new RectF(-half, -half - 1.5f * dp, half, half - 1.5f * dp);
            float rad = Math.min(14f * dp, ts * 0.22f);

            // 瓷砖底部厚度
            p.setStyle(Paint.Style.FILL);
            p.setColor(isTgt ? targetEdge : baseEdge);
            c.drawRoundRect(-half, -half + 2.8f * dp, half, half + 2.8f * dp, rad, rad, p);

            // 釉面主体
            p.setColor(isTgt ? targetColor : baseColor);
            c.drawRoundRect(tr, rad, rad, p);

            // 柔和顶光与瓷釉高光条
            p.setColor(0x46FFFFFF);
            c.drawRoundRect(tr.left + ts * 0.10f, tr.top + ts * 0.08f, tr.right - ts * 0.34f, tr.top + ts * 0.20f, rad * 0.45f, rad * 0.45f, p);
            p.setColor(0x28FFFFFF);
            c.drawCircle(tr.right - ts * 0.20f, tr.top + ts * 0.16f, ts * 0.045f, p);

            // 色弱辅助极细斜纹
            if (assist && isTgt) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.5f * dp);
                p.setColor(0x55FFFFFF);
                for (float d = -ts * 0.5f; d <= ts * 0.5f; d += ts * 0.28f) {
                    c.drawLine(d - ts * 0.14f, -ts * 0.14f, d + ts * 0.14f, ts * 0.14f, p);
                }
            }

            // 描边
            p.setStyle(Paint.Style.STROKE);
            if (gameOver && isTgt) {
                p.setStrokeWidth(3.4f * dp);
                p.setColor(UiUtil.OCHRE_LIGHT);
            } else if (i == wrongIdx) {
                p.setStrokeWidth(2.8f * dp);
                p.setColor(UiUtil.CINNABAR);
            } else {
                p.setStrokeWidth(1.5f * dp);
                p.setColor(0x55201B18);
            }
            c.drawRoundRect(tr, rad, rad, p);
            c.restore();
        }

        // 波纹
        for (Ripple rp : ripples) {
            float a = UiUtil.clamp01(rp.life / rp.maxLife);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(4f * dp * a);
            p.setColor(UiUtil.withAlpha(rp.col, (int) (220 * a)));
            c.drawCircle(rp.x, rp.y, rp.r, p);
        }
        c.restore();

        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(UiUtil.sansBold());
        p.setColor(UiUtil.INK_MUTED);
        p.setTextSize(12.5f * dp);
        c.drawText("当前考题：找出唯一「" + Q_LABELS[qType] + "」的釉砖", w / 2f, boardTop + boardSize + 34f * dp, p);

        if (gameOver) {
            c.drawColor(0x66201B18);
            UiUtil.drawPaperCard(c, modalRect, 20f * dp, UiUtil.PAPER_CARD, UiUtil.INK, 2.8f * dp, 6f * dp, p);
            UiUtil.drawSeal(c, modalRect.centerX(), modalRect.top + 48f * dp, 52f * dp, "鉴", UiUtil.CINNABAR, true, p);
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(UiUtil.serifBold());
            p.setColor(UiUtil.INK);
            p.setTextSize(22f * dp);
            c.drawText(rankStamp() + " · " + score + " 分", modalRect.centerX(), modalRect.top + 106f * dp, p);

            p.setTypeface(UiUtil.sansBold());
            p.setColor(UiUtil.INK_MUTED);
            p.setTextSize(12.5f * dp);
            String bestTip = "第 " + level + " 题止步 · 最高 " + prefs.getBest(timedMode ? "color_timed" : "color_zen") + " 分";
            c.drawText(bestTip, modalRect.centerX(), modalRect.top + 130f * dp, p);

            // 色差复盘对比标尺
            float sw = (modalRect.width() - 56f * dp) / 2f;
            RectF lSw = new RectF(modalRect.left + 22f * dp, modalRect.top + 148f * dp, modalRect.left + 22f * dp + sw, modalRect.top + 194f * dp);
            RectF rSw = new RectF(lSw.right + 12f * dp, lSw.top, lSw.right + 12f * dp + sw, lSw.bottom);
            p.setColor(baseColor);
            c.drawRoundRect(lSw, 10f * dp, 10f * dp, p);
            p.setColor(targetColor);
            c.drawRoundRect(rSw, 10f * dp, 10f * dp, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2f * dp);
            p.setColor(UiUtil.INK);
            c.drawRoundRect(lSw, 10f * dp, 10f * dp, p);
            c.drawRoundRect(rSw, 10f * dp, 10f * dp, p);

            p.setStyle(Paint.Style.FILL);
            p.setColor(UiUtil.INK_SOFT);
            p.setTextSize(11.5f * dp);
            c.drawText("底色", lSw.centerX(), lSw.bottom + 17f * dp, p);
            String diffTxt = (qType <= 1) ? String.format("异色 (ΔL %.3f)", deltaVal) : String.format("异色 (ΔH %.1f°)", deltaVal);
            c.drawText(diffTxt, rSw.centerX(), rSw.bottom + 17f * dp, p);

            UiUtil.drawButton(c, modalRetry, "再来一局", UiUtil.BAMBOO, UiUtil.PAPER_CARD, 2f * dp, 3f * dp, 0f, p, 14f * dp);
            UiUtil.drawButton(c, modalHome, "返回大厅", UiUtil.PAPER_WARM, UiUtil.INK, 2f * dp, 3f * dp, 0f, p, 14f * dp);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_UP) return true;
        float x = e.getX(), y = e.getY();
        if (gameOver) {
            if (modalRetry.contains(x, y)) { audio.select(); haptics.tap(); restart(timedMode); }
            else if (modalHome.contains(x, y)) { audio.select(); haptics.tap(); onBack.run(); }
            return true;
        }
        if (btnBack.contains(x, y)) { audio.select(); haptics.tap(); onBack.run(); return true; }
        if (btnReset.contains(x, y)) { audio.select(); haptics.tap(); restart(timedMode); return true; }
        if (btnTimed.contains(x, y) && !timedMode) { audio.select(); haptics.tap(); restart(true); return true; }
        if (btnZen.contains(x, y) && timedMode) { audio.select(); haptics.tap(); restart(false); return true; }
        if (btnAssist.contains(x, y)) {
            prefs.setColorAssist(!prefs.isColorAssist());
            audio.select(); haptics.tap();
            return true;
        }
        if (x < boardLeft || x > boardLeft + boardSize || y < boardTop || y > boardTop + boardSize) return true;
        float gap = Math.max(4f * dp(), 11f * dp() - gridN * 0.9f * dp());
        float ts = (boardSize - gap * (gridN - 1)) / gridN;
        int gx = (int) Math.floor((x - boardLeft) / (ts + gap));
        int gy = (int) Math.floor((y - boardTop) / (ts + gap));
        if (gx < 0 || gx >= gridN || gy < 0 || gy >= gridN) return true;
        int idx = gy * gridN + gx;
        float cx = boardLeft + gx * (ts + gap) + ts / 2f;
        float cy = boardTop + gy * (ts + gap) + ts / 2f;

        if (idx == targetIdx) {
            streak++;
            int add = 10 + Math.min(20, streak * 2);
            score += add;
            prefs.updateBest(timedMode ? "color_timed" : "color_zen", score);
            if (timedMode) timeLeft = Math.min(maxTime, timeLeft + 1.8f);
            level++;
            ripples.add(new Ripple(cx, cy, ts * 1.4f, 0.36f, UiUtil.OCHRE_LIGHT));
            audio.tileOk(streak);
            haptics.pop();
            nextRound();
        } else {
            streak = 0;
            wrongIdx = idx;
            wrongShake = 1f;
            shakeT = 1f;
            audio.invalid();
            haptics.invalid();
            if (timedMode) {
                timeLeft = Math.max(0f, timeLeft - 3.5f);
                if (timeLeft <= 0f) finishGame();
            } else {
                lives--;
                if (lives <= 0) finishGame();
            }
        }
        return true;
    }
}
