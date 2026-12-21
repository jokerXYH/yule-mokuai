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
 * 宣纸星图手作风格大厅：1 张横屏卡牌主推大卡 + 2 张竖版精品卡。
 * 配以三枚专属复古徽章、实时呼吸浮尘、按压回弹物理、版本更新红点与设置弹层。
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
    private final Bitmap emblemCard;
    private final Bitmap emblemBakery;
    private final Bitmap emblemGems;
    private final Bitmap emblemColor, emblemRing, emblemGate;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint paperPaint = new Paint();

    private final RectF runnerRect = new RectF(), ringRect = new RectF();
    private final RectF bakeryRect = new RectF();
    private final RectF cardRect = new RectF();
    private final RectF gemsRect = new RectF();
    private final RectF colorRect = new RectF();
    private final RectF btnSound = new RectF();
    private final RectF btnHaptic = new RectF();
    private final RectF btnUpdate = new RectF();
    private final RectF btnAbout = new RectF();
    private final RectF modalRect = new RectF();
    private final RectF modalCheck = new RectF();
    private final RectF modalClose = new RectF();

    private final float[] dustX = new float[20];
    private final float[] dustY = new float[20];
    private final float[] dustS = new float[20];
    private final float[] dustV = new float[20];

    private int pressedId = -1; // 0=card,1=gems,2=color,3=sound,4=haptic,5=update,6=about,7=runner,8=ring,9=bakery
    private final float[] pressAnim = new float[10];
    private boolean showAbout = false;
    private boolean updateAvailable = false;
    private String latestVersion = "";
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
        emblemCard = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.emblem_card);
        emblemBakery = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.emblem_bakery);
        emblemRing = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.emblem_ring);
        emblemGate = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.emblem_gate);
        emblemGems = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.emblem_gems);
        emblemColor = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.emblem_color);
        Random rng = new Random(19);
        for (int i = 0; i < dustX.length; i++) {
            dustX[i] = rng.nextFloat();
            dustY[i] = rng.nextFloat();
            dustS[i] = 1.6f + rng.nextFloat() * 3.0f;
            dustV[i] = 0.008f + rng.nextFloat() * 0.015f;
        }
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    public void setUpdateBadge(boolean available, String latestVer) {
        this.updateAvailable = available;
        this.latestVersion = latestVer != null ? latestVer : "";
        invalidate();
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
        float dp = Math.min(getResources().getDisplayMetrics().density, w / 330f);
        float pad = 16f * dp;
        float headerTop = Math.max(topInset + 12f * dp, 24f * dp);
        float iconSz = 36f * dp;
        float gap = 7f * dp;

        btnAbout.set(w - pad - iconSz, headerTop, w - pad, headerTop + iconSz);
        btnUpdate.set(btnAbout.left - gap - iconSz, headerTop, btnAbout.left - gap, headerTop + iconSz);
        btnHaptic.set(btnUpdate.left - gap - iconSz, headerTop, btnUpdate.left - gap, headerTop + iconSz);
        btnSound.set(btnHaptic.left - gap - iconSz, headerTop, btnHaptic.left - gap, headerTop + iconSz);

        float contentTop = headerTop + iconSz + 16f * dp;
        float availH = h - contentTop - Math.max(bottomInset, 14f * dp) - 134f * dp;
        float bakeryH = Math.min(availH * 0.25f, Math.max(106f * dp, w * 0.30f));
        bakeryRect.set(pad, contentTop, w - pad, contentTop + bakeryH);

        float cardTop = bakeryRect.bottom + 12f * dp;
        float heroH = Math.min((availH - bakeryH - 12f * dp) * 0.48f, Math.max(154f * dp, w * 0.45f));
        cardRect.set(pad, cardTop, w - pad, cardTop + heroH);

        float rowTop = cardRect.bottom + 12f * dp;
        float subH = Math.min(availH - bakeryH - heroH - 24f * dp, Math.max(166f * dp, w * 0.46f));
        float halfW = (w - pad * 2f - 14f * dp) / 2f;
        gemsRect.set(pad, rowTop, pad + halfW, rowTop + subH);
        colorRect.set(gemsRect.right + 14f * dp, rowTop, w - pad, rowTop + subH);

        float smallTop = gemsRect.bottom + 14f * dp;
        float smallH = Math.min(88f * dp, Math.max(70f * dp, h - Math.max(bottomInset, 14f * dp) - 44f * dp - smallTop));
        runnerRect.set(pad, smallTop, gemsRect.right, smallTop + smallH);
        ringRect.set(colorRect.left, smallTop, w - pad, smallTop + smallH);
        float mw = Math.min(w - 36f * dp, 344f * dp);
        float mh = 302f * dp;
        modalRect.set((w - mw) / 2f, (h - mh) / 2f, (w + mw) / 2f, (h + mh) / 2f);
        float btnW = (mw - 42f * dp) / 2f;
        modalCheck.set(modalRect.left + 16f * dp, modalRect.bottom - 58f * dp, modalRect.left + 16f * dp + btnW, modalRect.bottom - 18f * dp);
        modalClose.set(modalCheck.right + 10f * dp, modalRect.bottom - 58f * dp, modalRect.right - 16f * dp, modalRect.bottom - 18f * dp);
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
        for (int i = 0; i < pressAnim.length; i++) {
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
        float dp = Math.min(getResources().getDisplayMetrics().density, w / 330f);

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

        // 顶部品牌徽章与标题
        float headerMid = btnSound.centerY();
        float logoSz = 38f * dp;
        float logoCx = 16f * dp + logoSz / 2f;
        if (emblemCard != null) {
            drawBitmapCentered(c, emblemCard, logoCx, headerMid, logoSz);
        } else {
            UiUtil.drawSeal(c, logoCx, headerMid, logoSz, "弈", UiUtil.CINNABAR, true, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(UiUtil.INK);
        p.setTypeface(UiUtil.serifBold());
        p.setTextAlign(Paint.Align.LEFT);
        p.setTextSize(21f * dp);
        c.drawText("星图游廊", 60f * dp, headerMid + 2f * dp, p);
        p.setTypeface(UiUtil.sansBold());
        p.setColor(UiUtil.INK_MUTED);
        p.setTextSize(10.5f * dp);
        String subVer = updateAvailable && !latestVersion.isEmpty()
            ? "v" + BuildConfig.VERSION_NAME + " · 有新版 v" + latestVersion
            : "星图六艺 · v" + BuildConfig.VERSION_NAME;
        c.drawText(subVer, 61f * dp, headerMid + 16f * dp, p);

        drawIconBtn(c, btnSound, prefs.isSoundOn() ? "音" : "静", prefs.isSoundOn() ? UiUtil.PAPER_CARD : UiUtil.PAPER_WARM, pressAnim[3], dp, false);
        drawIconBtn(c, btnHaptic, prefs.isHapticOn() ? "震" : "平", prefs.isHapticOn() ? UiUtil.PAPER_CARD : UiUtil.PAPER_WARM, pressAnim[4], dp, false);
        drawIconBtn(c, btnUpdate, "更", updateAvailable ? UiUtil.OCHRE_LIGHT : UiUtil.PAPER_CARD, pressAnim[5], dp, updateAvailable);
        drawIconBtn(c, btnAbout, "记", UiUtil.PAPER_CARD, pressAnim[6], dp, false);

        // 竖屏单手旗舰：梦想甜品屋（2.5D 治愈经营 × 备料合成）
        drawSmallGame(c, bakeryRect, emblemBakery, "梦想甜品屋", "单手竖屏 · 实景经营 × 合成",
            "竖屏 · 展开巡店 & 开罗相性",
            0xFFF7E5CE, 0xFFEBD0B0, 0xFF7C431C, pressAnim[9], dp, 1.4f);
        // 双横屏旗舰二：横屏四人策略卡牌
        drawHeroCard(c, cardRect, pressAnim[0], Math.min(dp, cardRect.height()/210f));
        // 副卡左：双模式琉璃消消
        drawGemsCard(c, gemsRect, pressAnim[1], Math.min(dp, gemsRect.height()/208f));
        // 副卡右：窑彩辨色
        drawColorCard(c, colorRect, pressAnim[2], Math.min(dp, colorRect.height()/208f));

        int gateMaxSquad = prefs.getBest("gate_max_squad");
        drawSmallGame(c, runnerRect, emblemGate, "跃门突击", "兵团倍增 · 射门",
            gateMaxSquad > 1 ? "峰值 ×" + gateMaxSquad : "第 " + prefs.getGateStage() + " 关",
            0xFFE5ECF2, 0xFFD2DFE8, UiUtil.INDIGO, pressAnim[7], dp, 0.6f);
        int ringBest = prefs.getBest("ring");
        drawSmallGame(c, ringRect, emblemRing, "星环棋", "复制 · 跳跃",
            ringBest > 0 ? "最高占子 " + ringBest : "双难度对弈",
            0xFFF1E7D2, 0xFFE5D6B7, UiUtil.CINNABAR_DARK, pressAnim[8], dp, 2.2f);

        // 底部战绩条
        float footY = h - Math.max(bottomInset, 14f * dp) - 18f * dp;
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(UiUtil.sansBold());
        p.setColor(UiUtil.INK_MUTED);
        p.setTextSize(11.5f * dp);
        int dailyBest = prefs.getAnyDailyBestToday();
        String foot = dailyBest > 0
            ? "卡牌 " + prefs.getCardGames() + " 局 · 消消第 " + prefs.getGemStage() + " 关 · 今日1分 " + dailyBest
            : "卡牌 " + prefs.getCardGames() + " 局 · 消消第 " + prefs.getGemStage() + " 关 · 窑彩最高 " + prefs.getBest("color_timed");
        c.drawText(foot, w / 2f, footY, p);

        if (showAbout) {
            c.drawColor(0x66201B18);
            UiUtil.drawPaperCard(c, modalRect, 18f * dp, UiUtil.PAPER_CARD, UiUtil.INK, 2.5f * dp, 6f * dp, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(UiUtil.INK);
            p.setTypeface(UiUtil.serifBold());
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(19.5f * dp);
            c.drawText("星图游廊 · v" + BuildConfig.VERSION_NAME, modalRect.centerX(), modalRect.top + 40f * dp, p);
            p.setTypeface(UiUtil.sansBold());
            p.setColor(UiUtil.INK_SOFT);
            p.setTextSize(12.5f * dp);
            String[] lines = {
                "• 梦想甜品屋：2.5D 微缩甜品屋竖屏经营 × 7×7 备料合成",
                "• 星海四舰：横屏四人身份战舰卡牌，万局平衡调优",
                "• 琉璃消消：闯关 / 真·无尽 / 1分钟竞速与每日挑战榜",
                "• 窑彩辨色：釉面瓷砖质感，科学色差与复盘标尺",
                "• 星环棋：双难度对弈　·　跃门突击：兵团射门爽游",
                "• 自动更新：进入游戏自动检测推荐，覆盖保留战绩"
            };
            float ly = modalRect.top + 78f * dp;
            for (String ln : lines) {
                c.drawText(ln, modalRect.centerX(), ly, p);
                ly += 25f * dp;
            }
            UiUtil.drawButton(c, modalCheck, updateAvailable ? "立即更新" : "检查更新", UiUtil.INDIGO, UiUtil.PAPER_CARD, 2f * dp, 3f * dp, 0f, p, 13.5f * dp);
            UiUtil.drawButton(c, modalClose, "知道了", UiUtil.CINNABAR, UiUtil.PAPER_CARD, 2f * dp, 3f * dp, 0f, p, 13.5f * dp);
        }
    }

    private void drawSmallGame(Canvas c, RectF r, Bitmap icon, String title, String sub, String tag,
                               int bg, int pillBg, int pillFg, float press, float dp, float phase) {
        float off = 4.5f * dp;
        float dy = press * off * 0.7f;
        RectF sr = new RectF(r.left, r.top + dy, r.right, r.bottom + dy);
        UiUtil.drawPaperCard(c, sr, 17f * dp, bg, UiUtil.INK, 2.2f * dp, Math.max(0f, off - dy), p);

        float size = Math.min(sr.width() * 0.30f, Math.min(54f * dp, sr.height() * 0.70f));
        float bob = (float) Math.sin(time * 2.3f + phase) * 2f * dp;
        float iconCx = sr.left + 12f * dp + size / 2f;
        float iconCy = sr.centerY();
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x1C201B18);
        c.drawCircle(iconCx, iconCy + bob + 3f * dp, size * 0.46f, p);
        drawBitmapCentered(c, icon, iconCx, iconCy + bob, size);

        float x = iconCx + size / 2f + 10f * dp;
        float maxW = Math.max(40f * dp, sr.right - x - 10f * dp);
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.LEFT);
        p.setColor(UiUtil.INK);
        p.setTypeface(UiUtil.serifBold());
        p.setTextSize(Math.min(17.5f * dp, maxW / 4.0f));
        c.drawText(title, x, sr.top + sr.height() * 0.37f, p);

        p.setTypeface(UiUtil.sansBold());
        p.setColor(UiUtil.INK_MUTED);
        p.setTextSize(10.8f * dp);
        c.drawText(sub, x, sr.top + sr.height() * 0.59f, p);

        RectF pill = new RectF(x, sr.bottom - 24f * dp, sr.right - 10f * dp, sr.bottom - 8f * dp);
        p.setColor(pillBg);
        c.drawRoundRect(pill, 6f * dp, 6f * dp, p);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(pillFg);
        p.setTextSize(9.8f * dp);
        c.drawText(tag, pill.centerX(), pill.centerY() + 3.4f * dp, p);
    }

    private void drawIconBtn(Canvas c, RectF r, String ch, int bg, float press, float dp, boolean badge) {
        float off = 2.5f * dp;
        float dy = press * off;
        RectF s = new RectF(r.left, r.top + dy, r.right, r.bottom + dy);
        if (off - dy > 0.4f) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(UiUtil.INK);
            c.drawRoundRect(r.left, r.top + off, r.right, r.bottom + off, 11f * dp, 11f * dp, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(bg);
        c.drawRoundRect(s, 11f * dp, 11f * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2f * dp);
        p.setColor(UiUtil.INK);
        c.drawRoundRect(s, 11f * dp, 11f * dp, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(UiUtil.INK);
        p.setTypeface(UiUtil.serifBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(15f * dp);
        Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText(ch, s.centerX(), s.centerY() - (fm.ascent + fm.descent) / 2f, p);

        if (badge) {
            float pulse = 1f + 0.14f * (float) Math.sin(time * 5.2f);
            float bx = s.right - 3f * dp;
            float by = s.top + 3f * dp;
            p.setStyle(Paint.Style.FILL);
            p.setColor(UiUtil.PAPER_CARD);
            c.drawCircle(bx, by, 5.8f * dp * pulse, p);
            p.setColor(UiUtil.CINNABAR);
            c.drawCircle(bx, by, 4.2f * dp * pulse, p);
        }
    }

    private void drawHeroCard(Canvas c, RectF r, float press, float dp) {
        float off = 6f * dp;
        float dy = press * off * 0.7f;
        RectF sr = new RectF(r.left, r.top + dy, r.right, r.bottom + dy);
        float rad = 20f * dp;

        UiUtil.drawPaperCard(c, sr, rad, 0xFF142034, UiUtil.INK, 2.8f * dp, Math.max(0f, off - dy), p);
        c.save();
        Path clip = new Path();
        clip.addRoundRect(sr, rad, rad, Path.Direction.CW);
        c.clipPath(clip);

        // 深空星云晕与蚀刻轨迹环
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF1E324D);
        c.drawCircle(sr.right - 26f * dp, sr.top + 38f * dp, sr.height() * 0.85f, p);
        p.setColor(0x28D18F2A);
        c.drawCircle(sr.right - 74f * dp, sr.centerY(), sr.height() * 0.45f, p);

        // 右侧装饰：高清复古星盘战舰主徽章 + 两张轻巧错落指令牌
        float bob = (float) Math.sin(time * 2.1f) * 3.5f * dp;
        float baseCx = sr.right - 82f * dp, baseCy = sr.centerY() + 2f * dp;
        float cw = 54f * dp, ch = 78f * dp;
        drawMiniDeckCard(c, baseCx - 38f * dp, baseCy + 20f * dp + bob * 0.5f, cw, ch, -18f, "盾", "挡", 0xFF367696, dp);
        drawMiniDeckCard(c, baseCx + 38f * dp, baseCy + 22f * dp - bob * 0.6f, cw, ch, 17f, "炮", "击", 0xFFC24436, dp);
        if (emblemCard != null) {
            float embSz = Math.min(112f * dp, sr.height() * 0.54f);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x44060D1A);
            c.drawCircle(baseCx, baseCy - 4f * dp + bob + 5f * dp, embSz * 0.49f, p);
            drawBitmapCentered(c, emblemCard, baseCx, baseCy - 6f * dp + bob, embSz);
        }

        // 左侧标题文案
        float tx = sr.left + 22f * dp;
        RectF badge = new RectF(tx, sr.top + 22f * dp, tx + 98f * dp, sr.top + 48f * dp);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFC74636);
        c.drawRoundRect(badge, 7f * dp, 7f * dp, p);
        p.setColor(UiUtil.PAPER_CARD);
        p.setTypeface(UiUtil.sansBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(12f * dp);
        Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText("横屏 · 四舰局", badge.centerX(), badge.centerY() - (fm.ascent + fm.descent) / 2f, p);

        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(UiUtil.serifBold());
        p.setColor(0xFFFAF3E6);
        p.setTextSize(32f * dp);
        c.drawText("星海四舰", tx, sr.top + 96f * dp, p);

        p.setTypeface(UiUtil.sansBold());
        p.setColor(0xFFD2DCE8);
        p.setTextSize(13f * dp);
        c.drawText("旗舰·叛军·独行客 十艘特性战舰", tx, sr.top + 122f * dp, p);
        c.drawText("万局平衡调优 · 硬件加色辉光特效", tx, sr.top + 142f * dp, p);

        RectF play = new RectF(tx, sr.bottom - 58f * dp, tx + 116f * dp, sr.bottom - 20f * dp);
        UiUtil.drawButton(c, play, "启航对弈 ▸", UiUtil.OCHRE_LIGHT, UiUtil.INK, 2f * dp, 3f * dp, press * 0.4f, p, 14f * dp);
        c.restore();
    }

    private void drawMiniDeckCard(Canvas c, float cx, float cy, float w, float h, float deg, String title, String seal, int col, float dp) {
        c.save();
        c.translate(cx, cy);
        c.rotate(deg);
        RectF r = new RectF(-w / 2f, -h / 2f, w / 2f, h / 2f);
        UiUtil.drawPaperCard(c, r, 8f * dp, UiUtil.PAPER_CARD, UiUtil.INK, 1.8f * dp, 3.5f * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.1f * dp);
        p.setColor(UiUtil.withAlpha(col, 130));
        c.drawRoundRect(r.left + 4f * dp, r.top + 4f * dp, r.right - 4f * dp, r.bottom - 4f * dp, 5f * dp, 5f * dp, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(col);
        p.setTypeface(UiUtil.serifBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(21f * dp);
        c.drawText(title, 0, 3f * dp, p);
        UiUtil.drawSeal(c, 0, h * 0.27f, 15f * dp, seal, col, true, p);
        c.restore();
    }

    private void drawGemsCard(Canvas c, RectF r, float press, float dp) {
        float off = 5f * dp;
        float dy = press * off * 0.7f;
        RectF sr = new RectF(r.left, r.top + dy, r.right, r.bottom + dy);
        UiUtil.drawPaperCard(c, sr, 18f * dp, 0xFFF7EBD8, UiUtil.INK, 2.4f * dp, Math.max(0f, off - dy), p);

        // 高清复古三宝琉璃徽章
        float cx = sr.centerX(), cy = sr.top + 64f * dp;
        float bob = (float) Math.sin(time * 2.4f) * 3f * dp;
        float embSz = Math.min(88f * dp, sr.height() * 0.42f);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x22201B18);
        c.drawCircle(cx, cy + bob + 4f * dp, embSz * 0.47f, p);
        drawBitmapCentered(c, emblemGems, cx, cy + bob, embSz);

        p.setStyle(Paint.Style.FILL);
        p.setColor(UiUtil.INK);
        p.setTypeface(UiUtil.serifBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(20f * dp);
        c.drawText("琉璃消消", cx, sr.bottom - 76f * dp, p);
        p.setTypeface(UiUtil.sansBold());
        p.setColor(UiUtil.INK_MUTED);
        p.setTextSize(11.2f * dp);
        c.drawText("无尽 · 1分钟榜 · 闯关", cx, sr.bottom - 55f * dp, p);

        RectF pill = new RectF(sr.left + 16f * dp, sr.bottom - 40f * dp, sr.right - 16f * dp, sr.bottom - 14f * dp);
        p.setColor(0xFFEEE0C7);
        c.drawRoundRect(pill, 8f * dp, 8f * dp, p);
        p.setColor(UiUtil.CINNABAR_DARK);
        p.setTextSize(11.2f * dp);
        int todayBest = prefs.getAnyDailyBestToday();
        String gemTag = todayBest > 0
            ? "今日1分 " + todayBest
            : "最高 " + Math.max(prefs.getBest("gems_tap"), prefs.getBest("gems_swap"));
        c.drawText(gemTag, pill.centerX(), pill.centerY() + 4f * dp, p);
    }

    private void drawColorCard(Canvas c, RectF r, float press, float dp) {
        float off = 5f * dp;
        float dy = press * off * 0.7f;
        RectF sr = new RectF(r.left, r.top + dy, r.right, r.bottom + dy);
        UiUtil.drawPaperCard(c, sr, 18f * dp, 0xFFE5EFEA, UiUtil.INK, 2.4f * dp, Math.max(0f, off - dy), p);

        // 高清宋代青瓷开片徽章
        float cx = sr.centerX(), cy = sr.top + 64f * dp;
        float bob = (float) Math.sin(time * 2.4f + 1.4f) * 3f * dp;
        float embSz = Math.min(88f * dp, sr.height() * 0.42f);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x2018332B);
        c.drawCircle(cx, cy + bob + 4f * dp, embSz * 0.47f, p);
        drawBitmapCentered(c, emblemColor, cx, cy + bob, embSz);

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

    private void drawBitmapCentered(Canvas c, Bitmap b, float cx, float cy, float size) {
        if (b == null) return;
        c.drawBitmap(b, null, new RectF(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f), bmpPaint);
    }

    private int hitTest(float x, float y) {
        if (bakeryRect.contains(x, y)) return 9;
        if (ringRect.contains(x, y)) return 8;
        if (runnerRect.contains(x, y)) return 7;
        if (cardRect.contains(x, y)) return 0;
        if (gemsRect.contains(x, y)) return 1;
        if (colorRect.contains(x, y)) return 2;
        if (btnSound.contains(x, y)) return 3;
        if (btnHaptic.contains(x, y)) return 4;
        if (btnUpdate.contains(x, y)) return 5;
        if (btnAbout.contains(x, y)) return 6;
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        if (showAbout) {
            if (e.getAction() == MotionEvent.ACTION_UP) {
                if (modalCheck.contains(x, y)) {
                    audio.select();
                    haptics.tap();
                    showAbout = false;
                    onLaunch.open("update");
                } else if (modalClose.contains(x, y) || !modalRect.contains(x, y)) {
                    audio.select();
                    haptics.tap();
                    showAbout = false;
                }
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
        if (id == 9) {
            audio.stamp();
            haptics.heavy();
            onLaunch.open("bakery");
        } else if (id == 0) {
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
        } else if (id == 8) {
            audio.select();
            haptics.pop();
            onLaunch.open("ring");
        } else if (id == 7) {
            onLaunch.open("runner");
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
            onLaunch.open("update");
        } else if (id == 6) {
            audio.select();
            haptics.tap();
            showAbout = true;
        }
    }
}
