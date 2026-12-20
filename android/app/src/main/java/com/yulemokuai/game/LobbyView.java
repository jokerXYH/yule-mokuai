package com.yulemokuai.game;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;

import java.util.Random;

/**
 * 宣纸水墨手作风格大厅：1 张横屏卡牌主推大卡 + 2 张竖版精品卡。
 * 带实时呼吸浮尘、按压回弹物理、设置弹层。
 */
public class LobbyView extends View implements Choreographer.FrameCallback {
    public interface OnLaunch {
        void open(String target);
    }

    private final GamePrefs prefs;
    private final GameAudio audio;
    private final GameHaptics haptics;
    private final OnLaunch onLaunch;

    private final BitmapShader paperShader;
    private final Bitmap[] gems = new Bitmap[5];
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paperPaint = new Paint();

    private final RectF cardRect = new RectF();
    private final RectF gemsRect = new RectF();
    private final RectF colorRect = new RectF();
    private final RectF btnSound = new RectF();
    private final RectF btnHaptic = new RectF();
    private final RectF btnAbout = new RectF();
    private final RectF modalRect = new RectF();
    private final RectF modalClose = new RectF();

    private final float[] dustX = new float[20];
    private final float[] dustY = new float[20];
    private final float[] dustS = new float[20];
    private final float[] dustV = new float[20];

    private int pressedId = -1; // 0=card,1=gems,2=color,3=sound,4=haptic,5=about
    private final float[] pressAnim = new float[6];
    private boolean showAbout = false;
    private float time = 0f;
    private float topInset = 0f, bottomInset = 0f;
    private long lastNs = 0L;
    private boolean running = false;

    public LobbyView(Context ctx, GamePrefs prefs, GameAudio audio, GameHaptics haptics, OnLaunch onLaunch) {
        super(ctx);
        this.prefs = prefs;
        this.audio = audio;
        this.haptics = haptics;
        this.onLaunch = onLaunch;
        paperShader = UiUtil.loadPattern(ctx, R.drawable.tex_xuan_paper);
        paperPaint.setShader(paperShader);
        int[] ids = {R.drawable.gem_0, R.drawable.gem_1, R.drawable.gem_2, R.drawable.gem_3, R.drawable.gem_4};
        for (int i = 0; i < 5; i++) {
            gems[i] = BitmapFactory.decodeResource(ctx.getResources(), ids[i]);
        }
        Random rng = new Random(19);
        for (int i = 0; i < dustX.length; i++) {
            dustX[i] = rng.nextFloat();
            dustY[i] = rng.nextFloat();
            dustS[i] = 1.6f + rng.nextFloat() * 3.0f;
            dustV[i] = 0.008f + rng.nextFloat() * 0.015f;
        }
        setLayerType(LAYER_TYPE_HARDWARE, null);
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
        float dp = getResources().getDisplayMetrics().density;
        float pad = 18f * dp;
        float headerTop = Math.max(topInset + 12f * dp, 24f * dp);
        float iconSz = 40f * dp;
        float gap = 10f * dp;

        btnAbout.set(w - pad - iconSz, headerTop, w - pad, headerTop + iconSz);
        btnHaptic.set(btnAbout.left - gap - iconSz, headerTop, btnAbout.left - gap, headerTop + iconSz);
        btnSound.set(btnHaptic.left - gap - iconSz, headerTop, btnHaptic.left - gap, headerTop + iconSz);

        float contentTop = headerTop + iconSz + 24f * dp;
        float availH = h - contentTop - Math.max(bottomInset, 16f * dp) - 66f * dp;
        float heroH = Math.min(availH * 0.48f, Math.max(200f * dp, w * 0.62f));
        cardRect.set(pad, contentTop, w - pad, contentTop + heroH);

        float rowTop = cardRect.bottom + 18f * dp;
        float subH = Math.min(availH - heroH - 18f * dp, Math.max(206f * dp, w * 0.59f));
        float halfW = (w - pad * 2f - 14f * dp) / 2f;
        gemsRect.set(pad, rowTop, pad + halfW, rowTop + subH);
        colorRect.set(gemsRect.right + 14f * dp, rowTop, w - pad, rowTop + subH);

        float mw = Math.min(w - 40f * dp, 340f * dp);
        float mh = 250f * dp;
        modalRect.set((w - mw) / 2f, (h - mh) / 2f, (w + mw) / 2f, (h + mh) / 2f);
        modalClose.set(modalRect.centerX() - 72f * dp, modalRect.bottom - 58f * dp, modalRect.centerX() + 72f * dp, modalRect.bottom - 18f * dp);
    }

    public void resume() {
        if (!running) {
            running = true;
            lastNs = System.nanoTime();
            Choreographer.getInstance().postFrameCallback(this);
        }
        invalidate();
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
        time += dt;
        for (int i = 0; i < 6; i++) {
            float target = (pressedId == i) ? 1f : 0f;
            pressAnim[i] += (target - pressAnim[i]) * Math.min(1f, dt * 18f);
        }
        for (int i = 0; i < dustY.length; i++) {
            dustY[i] -= dustV[i] * dt;
            if (dustY[i] < -0.04f) dustY[i] = 1.04f;
        }
        invalidate();
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float dp = getResources().getDisplayMetrics().density;

        // 宣纸底纹
        c.drawRect(0, 0, w, h, paperPaint);
        // 顶部柔和暖晕与左下淡墨山水弧线
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x16C1352B);
        c.drawCircle(w * 0.90f, topInset + 40f * dp, w * 0.44f, p);
        p.setColor(0x10274C5E);
        c.drawCircle(w * 0.08f, h * 0.92f, w * 0.52f, p);

        // 淡淡墨山远影（手工独立游戏氛围）
        Path mtn = new Path();
        mtn.moveTo(0, h);
        mtn.lineTo(0, h * 0.84f);
        mtn.quadTo(w * 0.24f, h * 0.76f, w * 0.50f, h * 0.85f);
        mtn.quadTo(w * 0.78f, h * 0.91f, w, h * 0.80f);
        mtn.lineTo(w, h);
        mtn.close();
        p.setColor(0x0D274C5E);
        c.drawPath(mtn, p);

        // 浮尘微光
        for (int i = 0; i < dustX.length; i++) {
            float dx = (dustX[i] + 0.015f * (float) Math.sin(time * 0.7f + i)) * w;
            float dy = dustY[i] * h;
            p.setColor(i % 3 == 0 ? 0x26C1352B : 0x229C7B48);
            c.drawCircle(dx, dy, dustS[i] * dp * 0.5f, p);
        }

        // 顶部标题与印章
        float headerMid = btnSound.centerY();
        UiUtil.drawSeal(c, 18f * dp + 19f * dp, headerMid, 38f * dp, "弈", UiUtil.CINNABAR, true, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(UiUtil.INK);
        p.setTypeface(UiUtil.serifBold());
        p.setTextAlign(Paint.Align.LEFT);
        p.setTextSize(23f * dp);
        c.drawText("墨弈游廊", 66f * dp, headerMid + 3f * dp, p);
        p.setTypeface(UiUtil.sansBold());
        p.setColor(UiUtil.INK_MUTED);
        p.setTextSize(11f * dp);
        c.drawText("手作三艺 · 原生畅玩", 67f * dp, headerMid + 17f * dp, p);

        drawIconBtn(c, btnSound, prefs.isSoundOn() ? "音" : "静", prefs.isSoundOn() ? UiUtil.PAPER_CARD : UiUtil.PAPER_WARM, pressAnim[3], dp);
        drawIconBtn(c, btnHaptic, prefs.isHapticOn() ? "震" : "平", prefs.isHapticOn() ? UiUtil.PAPER_CARD : UiUtil.PAPER_WARM, pressAnim[4], dp);
        drawIconBtn(c, btnAbout, "记", UiUtil.PAPER_CARD, pressAnim[5], dp);

        // 主推大卡：横屏四人水墨策略卡牌
        drawHeroCard(c, cardRect, pressAnim[0], dp);
        // 副卡左：双模式琉璃消消
        drawGemsCard(c, gemsRect, pressAnim[1], dp);
        // 副卡右：窑彩辨色
        drawColorCard(c, colorRect, pressAnim[2], dp);

        // 底部轻巧版本与总战绩条
        float footY = h - Math.max(bottomInset, 14f * dp) - 20f * dp;
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(UiUtil.sansBold());
        p.setColor(UiUtil.INK_MUTED);
        p.setTextSize(12f * dp);
        String foot = "已战卡牌 " + prefs.getCardGames() + " 局 · 消消闯关 第 " + prefs.getGemStage() + " 关 · 窑彩最高 " + prefs.getBest("color_timed");
        c.drawText(foot, w / 2f, footY, p);

        if (showAbout) {
            c.drawColor(0x66201B18);
            UiUtil.drawPaperCard(c, modalRect, 18f * dp, UiUtil.PAPER_CARD, UiUtil.INK, 2.5f * dp, 6f * dp, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(UiUtil.INK);
            p.setTypeface(UiUtil.serifBold());
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(20f * dp);
            c.drawText("墨弈游廊 · 原生版", modalRect.centerX(), modalRect.top + 42f * dp, p);
            p.setTypeface(UiUtil.sansBold());
            p.setColor(UiUtil.INK_SOFT);
            p.setTextSize(13f * dp);
            String[] lines = {
                "• 烽火四局：横屏四人身份博弈，10 位原创重构武将",
                "• 琉璃消消：点消 + 滑换三消双模式，含道具组合",
                "• 窑彩辨色：釉面瓷砖质感，科学色差与复盘标尺",
                "纯本地运行 · 无广告 · 无账号 · 成绩存于本机"
            };
            float ly = modalRect.top + 84f * dp;
            for (String ln : lines) {
                c.drawText(ln, modalRect.centerX(), ly, p);
                ly += 25f * dp;
            }
            UiUtil.drawButton(c, modalClose, "知道了", UiUtil.CINNABAR, UiUtil.PAPER_CARD, 2f * dp, 3f * dp, 0f, p, 14f * dp);
        }
    }

    private void drawIconBtn(Canvas c, RectF r, String ch, int bg, float press, float dp) {
        float off = 2.5f * dp;
        float dy = press * off;
        RectF s = new RectF(r.left, r.top + dy, r.right, r.bottom + dy);
        if (off - dy > 0.4f) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(UiUtil.INK);
            c.drawRoundRect(r.left, r.top + off, r.right, r.bottom + off, 12f * dp, 12f * dp, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(bg);
        c.drawRoundRect(s, 12f * dp, 12f * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2f * dp);
        p.setColor(UiUtil.INK);
        c.drawRoundRect(s, 12f * dp, 12f * dp, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(UiUtil.INK);
        p.setTypeface(UiUtil.serifBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(16f * dp);
        Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText(ch, s.centerX(), s.centerY() - (fm.ascent + fm.descent) / 2f, p);
    }

    private void drawHeroCard(Canvas c, RectF r, float press, float dp) {
        float off = 6f * dp;
        float dy = press * off * 0.7f;
        RectF sr = new RectF(r.left, r.top + dy, r.right, r.bottom + dy);
        float rad = 20f * dp;

        UiUtil.drawPaperCard(c, sr, rad, UiUtil.WOOD_DARK, UiUtil.INK, 2.8f * dp, Math.max(0f, off - dy), p);
        c.save();
        Path clip = new Path();
        clip.addRoundRect(sr, rad, rad, Path.Direction.CW);
        c.clipPath(clip);

        // 案几底纹与内衬宣纸角标
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF473427);
        c.drawCircle(sr.right - 26f * dp, sr.top + 38f * dp, sr.height() * 0.85f, p);
        p.setColor(0x28D18F2A);
        c.drawCircle(sr.right - 64f * dp, sr.centerY(), sr.height() * 0.42f, p);

        // 右侧装饰：三张错落倾斜的手绘水墨卡牌
        float cw = 68f * dp, ch = 98f * dp;
        float baseCx = sr.right - 88f * dp, baseCy = sr.centerY() + 6f * dp;
        float bob = (float) Math.sin(time * 2.1f) * 3.5f * dp;
        drawMiniDeckCard(c, baseCx - 30f * dp, baseCy + 10f * dp + bob * 0.5f, cw, ch, -16f, "闪", "避", UiUtil.INDIGO, dp);
        drawMiniDeckCard(c, baseCx + 28f * dp, baseCy + 12f * dp - bob * 0.6f, cw, ch, 15f, "桃", "济", UiUtil.BAMBOO, dp);
        drawMiniDeckCard(c, baseCx, baseCy - 4f * dp + bob, cw * 1.08f, ch * 1.08f, -2f, "杀", "伐", UiUtil.CINNABAR, dp);

        // 左侧标题文案
        float tx = sr.left + 22f * dp;
        RectF badge = new RectF(tx, sr.top + 22f * dp, tx + 98f * dp, sr.top + 48f * dp);
        p.setStyle(Paint.Style.FILL);
        p.setColor(UiUtil.CINNABAR);
        c.drawRoundRect(badge, 7f * dp, 7f * dp, p);
        p.setColor(UiUtil.PAPER_CARD);
        p.setTypeface(UiUtil.sansBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(12f * dp);
        Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText("横屏 · 四人局", badge.centerX(), badge.centerY() - (fm.ascent + fm.descent) / 2f, p);

        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(UiUtil.serifBold());
        p.setColor(0xFFFAF3E6);
        p.setTextSize(32f * dp);
        c.drawText("烽火四局", tx, sr.top + 96f * dp, p);

        p.setTypeface(UiUtil.sansBold());
        p.setColor(0xFFD9CBB3);
        p.setTextSize(13f * dp);
        c.drawText("一主双反一内 · 十位武将", tx, sr.top + 122f * dp, p);
        c.drawText("宣纸印章桌游 · 拟人推理对手", tx, sr.top + 142f * dp, p);

        RectF play = new RectF(tx, sr.bottom - 58f * dp, tx + 116f * dp, sr.bottom - 20f * dp);
        UiUtil.drawButton(c, play, "开案对弈 ▸", UiUtil.OCHRE_LIGHT, UiUtil.INK, 2f * dp, 3f * dp, press * 0.4f, p, 14f * dp);
        c.restore();
    }

    private void drawMiniDeckCard(Canvas c, float cx, float cy, float w, float h, float deg, String title, String seal, int col, float dp) {
        c.save();
        c.translate(cx, cy);
        c.rotate(deg);
        RectF r = new RectF(-w / 2f, -h / 2f, w / 2f, h / 2f);
        UiUtil.drawPaperCard(c, r, 9f * dp, UiUtil.PAPER_CARD, UiUtil.INK, 2f * dp, 4f * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * dp);
        p.setColor(UiUtil.withAlpha(col, 130));
        c.drawRoundRect(r.left + 5f * dp, r.top + 5f * dp, r.right - 5f * dp, r.bottom - 5f * dp, 6f * dp, 6f * dp, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(col);
        p.setTypeface(UiUtil.serifBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(26f * dp);
        c.drawText(title, 0, 4f * dp, p);
        UiUtil.drawSeal(c, 0, h * 0.28f, 18f * dp, seal, col, true, p);
        c.restore();
    }

    private void drawGemsCard(Canvas c, RectF r, float press, float dp) {
        float off = 5f * dp;
        float dy = press * off * 0.7f;
        RectF sr = new RectF(r.left, r.top + dy, r.right, r.bottom + dy);
        UiUtil.drawPaperCard(c, sr, 18f * dp, 0xFFF7EBD8, UiUtil.INK, 2.4f * dp, Math.max(0f, off - dy), p);

        // 顶部漂浮三颗切面琉璃
        float gsz = 46f * dp;
        float cx = sr.centerX(), cy = sr.top + 66f * dp;
        float bob = (float) Math.sin(time * 2.5f) * 3f * dp;
        drawGemAt(c, gems[2], cx - 34f * dp, cy + 12f * dp - bob * 0.6f, gsz * 0.85f);
        drawGemAt(c, gems[1], cx + 34f * dp, cy + 12f * dp + bob * 0.5f, gsz * 0.85f);
        drawGemAt(c, gems[0], cx, cy - 8f * dp + bob, gsz);

        p.setStyle(Paint.Style.FILL);
        p.setColor(UiUtil.INK);
        p.setTypeface(UiUtil.serifBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(20f * dp);
        c.drawText("琉璃消消", cx, sr.bottom - 76f * dp, p);
        p.setTypeface(UiUtil.sansBold());
        p.setColor(UiUtil.INK_MUTED);
        p.setTextSize(11.5f * dp);
        c.drawText("点消 + 滑换双模式", cx, sr.bottom - 55f * dp, p);

        RectF pill = new RectF(sr.left + 16f * dp, sr.bottom - 40f * dp, sr.right - 16f * dp, sr.bottom - 14f * dp);
        p.setColor(0xFFEEE0C7);
        c.drawRoundRect(pill, 8f * dp, 8f * dp, p);
        p.setColor(UiUtil.CINNABAR_DARK);
        p.setTextSize(11.5f * dp);
        c.drawText("最高 " + Math.max(prefs.getBest("gems_tap"), prefs.getBest("gems_swap")), pill.centerX(), pill.centerY() + 4f * dp, p);
    }

    private void drawGemAt(Canvas c, Bitmap b, float cx, float cy, float size) {
        c.drawBitmap(b, null, new RectF(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f), p);
    }

    private void drawColorCard(Canvas c, RectF r, float press, float dp) {
        float off = 5f * dp;
        float dy = press * off * 0.7f;
        RectF sr = new RectF(r.left, r.top + dy, r.right, r.bottom + dy);
        UiUtil.drawPaperCard(c, sr, 18f * dp, 0xFFE5EFEA, UiUtil.INK, 2.4f * dp, Math.max(0f, off - dy), p);

        // 2x2 釉面瓷砖预览（其中一块微微跳起）
        float ts = 31f * dp, gap = 6f * dp;
        float startX = sr.centerX() - ts - gap / 2f;
        float startY = sr.top + 32f * dp;
        int[] cols = {0xFF4F8977, 0xFF4F8977, 0xFF4F8977, 0xFF6BA693};
        for (int i = 0; i < 4; i++) {
            int gx = i % 2, gy = i / 2;
            float lift = (i == 3) ? (float) Math.sin(time * 3.0f) * 2.5f * dp : 0f;
            RectF tr = new RectF(startX + gx * (ts + gap), startY + gy * (ts + gap) + lift,
                startX + gx * (ts + gap) + ts, startY + gy * (ts + gap) + ts + lift);
            // 釉面厚度与高光
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF284F43);
            c.drawRoundRect(tr.left, tr.top + 3.5f * dp, tr.right, tr.bottom + 3.5f * dp, 8f * dp, 8f * dp, p);
            p.setColor(cols[i]);
            c.drawRoundRect(tr, 8f * dp, 8f * dp, p);
            p.setColor(0x55FFFFFF);
            c.drawRoundRect(tr.left + 4f * dp, tr.top + 3f * dp, tr.right - 12f * dp, tr.top + 8f * dp, 3f * dp, 3f * dp, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.6f * dp);
            p.setColor(UiUtil.INK);
            c.drawRoundRect(tr, 8f * dp, 8f * dp, p);
        }

        float cx = sr.centerX();
        p.setStyle(Paint.Style.FILL);
        p.setColor(UiUtil.INK);
        p.setTypeface(UiUtil.serifBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(20f * dp);
        c.drawText("窑彩辨色", cx, sr.bottom - 76f * dp, p);
        p.setTypeface(UiUtil.sansBold());
        p.setColor(UiUtil.INK_MUTED);
        p.setTextSize(11.5f * dp);
        c.drawText("釉面瓷砖 · 限时/禅意", cx, sr.bottom - 55f * dp, p);

        RectF pill = new RectF(sr.left + 16f * dp, sr.bottom - 40f * dp, sr.right - 16f * dp, sr.bottom - 14f * dp);
        p.setColor(0xFFD2E2DA);
        c.drawRoundRect(pill, 8f * dp, 8f * dp, p);
        p.setColor(UiUtil.BAMBOO);
        p.setTextSize(11.5f * dp);
        c.drawText("最高 " + prefs.getBest("color_timed"), pill.centerX(), pill.centerY() + 4f * dp, p);
    }

    private int hitTest(float x, float y) {
        if (cardRect.contains(x, y)) return 0;
        if (gemsRect.contains(x, y)) return 1;
        if (colorRect.contains(x, y)) return 2;
        if (btnSound.contains(x, y)) return 3;
        if (btnHaptic.contains(x, y)) return 4;
        if (btnAbout.contains(x, y)) return 5;
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        if (showAbout) {
            if (e.getAction() == MotionEvent.ACTION_UP && (modalClose.contains(x, y) || !modalRect.contains(x, y))) {
                audio.select();
                haptics.tap();
                showAbout = false;
            }
            return true;
        }
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                pressedId = hitTest(x, y);
                if (pressedId >= 0) haptics.tap();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (pressedId >= 0 && hitTest(x, y) != pressedId) pressedId = -1;
                return true;
            case MotionEvent.ACTION_UP:
                int id = hitTest(x, y);
                if (id >= 0 && id == pressedId) {
                    handleClick(id);
                }
                pressedId = -1;
                return true;
            case MotionEvent.ACTION_CANCEL:
                pressedId = -1;
                return true;
        }
        return true;
    }

    private void handleClick(int id) {
        if (id == 0) {
            audio.stamp();
            haptics.heavy();
            onLaunch.open("card");
        } else if (id == 1) {
            audio.select();
            haptics.pop();
            onLaunch.open("gems");
        } else if (id == 2) {
            audio.select();
            haptics.pop();
            onLaunch.open("color");
        } else if (id == 3) {
            prefs.setSoundOn(!prefs.isSoundOn());
            if (prefs.isSoundOn()) audio.select();
            haptics.tap();
        } else if (id == 4) {
            prefs.setHapticOn(!prefs.isHapticOn());
            audio.select();
            haptics.pop();
        } else if (id == 5) {
            audio.select();
            haptics.tap();
            showAbout = true;
        }
    }
}
