package com.yulemokuai.game;

import android.content.Context;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.RectF;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;

import com.yulemokuai.game.CardTypes.CardInst;
import com.yulemokuai.game.CardTypes.FxEvent;
import com.yulemokuai.game.CardTypes.PlayerState;
import com.yulemokuai.game.CardTypes.SkillDef;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 烽火四局 —— 原生安卓横屏四人水墨策略卡牌渲染与交互引擎。
 * 视觉：胡桃木案几 + 宣纸桌垫 + 朱文木印，杜绝霓虹廉价感。
 * 特效：飞牌阻尼、干笔刀光、掠影闪避、重印砸桌、顿帧震屏、墨点纸屑、濒死边晕。
 */
public class CardGameView extends View implements Choreographer.FrameCallback {
    private static final class FlyingCard {
        float x0, y0, x1, y1, t, dur, rot0, rot1;
        CardInst card;
        String label;
        int col;
        FlyingCard(float x0, float y0, float x1, float y1, float dur, CardInst card, String label, int col, float rot0) {
            this.x0 = x0; this.y0 = y0; this.x1 = x1; this.y1 = y1; this.dur = dur;
            this.card = card; this.label = label; this.col = col; this.rot0 = rot0; this.rot1 = rot0 * 0.15f;
        }
    }

    private static final class SlashFx {
        float x1, y1, x2, y2, life, maxLife;
        int col;
        SlashFx(float x1, float y1, float x2, float y2, float maxLife, int col) {
            this.x1 = x1; this.y1 = y1; this.x2 = x2; this.y2 = y2;
            this.life = maxLife; this.maxLife = maxLife; this.col = col;
        }
    }

    private static final class StampFx {
        float x, y, life, maxLife, rot;
        String text;
        int col;
        StampFx(float x, float y, String text, int col, float maxLife, float rot) {
            this.x = x; this.y = y; this.text = text; this.col = col;
            this.life = maxLife; this.maxLife = maxLife; this.rot = rot;
        }
    }

    private static final class InkParticle {
        float x, y, vx, vy, sz, life, maxLife, rot, vr;
        int col;
        InkParticle(float x, float y, float vx, float vy, float sz, float maxLife, int col, float vr) {
            this.x = x; this.y = y; this.vx = vx; this.vy = vy; this.sz = sz;
            this.life = maxLife; this.maxLife = maxLife; this.col = col; this.vr = vr;
        }
    }

    private static final class HandSlot {
        CardInst card;
        RectF rect = new RectF();
    }

    private final GamePrefs prefs;
    private final GameAudio audio;
    private final GameHaptics haptics;
    private final Runnable onBack;
    private final Random rng = new Random();

    private final BitmapShader woodShader;
    private final BitmapShader paperShader;
    private final Paint woodPaint = new Paint();
    private final Paint paperPaint = new Paint();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    private CardEngine engine;
    private final RectF[] seatRects = {new RectF(), new RectF(), new RectF(), new RectF()};
    private final List<HandSlot> handSlots = new ArrayList<>();
    private final List<FlyingCard> flying = new ArrayList<>();
    private final List<SlashFx> slashes = new ArrayList<>();
    private final List<StampFx> stamps = new ArrayList<>();
    private final List<InkParticle> particles = new ArrayList<>();
    private final List<CardInst> tableHistory = new ArrayList<>();

    private final RectF btnBack = new RectF();
    private final RectF btnReset = new RectF();
    private final RectF btnSpeed = new RectF();
    private final RectF btnLog = new RectF();
    private final RectF btnSkill = new RectF();
    private final RectF btnPlay = new RectF();
    private final RectF btnEnd = new RectF();
    private final RectF btnPass = new RectF();
    private final RectF modalRect = new RectF();
    private final RectF modalRetry = new RectF();
    private final RectF modalHome = new RectF();

    private CardInst selectedCard = null;
    private boolean skillMode = false;
    private boolean showLog = false;
    private boolean fastSpeed = false;
    private boolean resultRecorded = false;
    private float aiTimer = 0.55f;
    private float hitstop = 0f;
    private float shakePow = 0f;
    private float animTime = 0f;
    private float downY = 0f;
    private float leftInset = 0f, rightInset = 0f, topInset = 0f, bottomInset = 0f;
    private long lastNs = 0L;
    private boolean running = false;

    public CardGameView(Context ctx, GamePrefs prefs, GameAudio audio, GameHaptics haptics, Runnable onBack) {
        super(ctx);
        this.prefs = prefs;
        this.audio = audio;
        this.haptics = haptics;
        this.onBack = onBack;
        woodShader = UiUtil.loadPattern(ctx, R.drawable.tex_desk_wood);
        paperShader = UiUtil.loadPattern(ctx, R.drawable.tex_xuan_paper);
        woodPaint.setShader(woodShader);
        paperPaint.setShader(paperShader);
        setLayerType(LAYER_TYPE_HARDWARE, null);
        startNewMatch();
    }

    private void startNewMatch() {
        engine = new CardEngine(System.nanoTime(), false);
        selectedCard = null;
        skillMode = false;
        resultRecorded = false;
        flying.clear();
        slashes.clear();
        stamps.clear();
        particles.clear();
        tableHistory.clear();
        aiTimer = 0.6f;
        audio.card();
    }

    private float dp() { return getResources().getDisplayMetrics().density; }

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            leftInset = sys.left; rightInset = sys.right; topInset = sys.top; bottomInset = sys.bottom;
        }
        layoutTable(getWidth(), getHeight());
        return super.onApplyWindowInsets(insets);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        layoutTable(w, h);
    }

    private void layoutTable(int w, int h) {
        if (w <= 0 || h <= 0) return;
        float dp = dp();
        float lx = Math.max(leftInset + 10f * dp, 14f * dp);
        float rx = w - Math.max(rightInset + 10f * dp, 14f * dp);
        float ty = Math.max(topInset + 8f * dp, 10f * dp);
        float by = h - Math.max(bottomInset + 8f * dp, 10f * dp);

        // 顶部快捷按钮
        btnBack.set(lx, ty, lx + 64f * dp, ty + 30f * dp);
        btnLog.set(btnBack.right + 6f * dp, ty, btnBack.right + 56f * dp, ty + 30f * dp);
        btnReset.set(rx - 54f * dp, ty, rx, ty + 30f * dp);
        btnSpeed.set(btnReset.left - 6f * dp - 48f * dp, ty, btnReset.left - 6f * dp, ty + 30f * dp);

        // 四人座位（横屏：2=顶部，1=右侧，3=左侧，0=底部左下）
        float sideW = Math.min(132f * dp, (rx - lx) * 0.17f);
        float sideH = Math.min(132f * dp, (by - ty) * 0.36f);
        float topW = Math.min(240f * dp, (rx - lx) * 0.34f);
        float topH = Math.min(72f * dp, (by - ty) * 0.21f);

        seatRects[2].set((lx + rx - topW) / 2f, ty + 2f * dp, (lx + rx + topW) / 2f, ty + 2f * dp + topH);
        seatRects[3].set(lx, (ty + by - sideH) / 2f - 10f * dp, lx + sideW, (ty + by + sideH) / 2f - 10f * dp);
        seatRects[1].set(rx - sideW, (ty + by - sideH) / 2f - 10f * dp, rx, (ty + by + sideH) / 2f - 10f * dp);

        float meW = Math.min(182f * dp, (rx - lx) * 0.23f);
        float meH = Math.min(116f * dp, (by - ty) * 0.33f);
        seatRects[0].set(lx, by - meH, lx + meW, by);

        // 技能按钮紧贴己方铭牌上方
        btnSkill.set(lx, seatRects[0].top - 34f * dp, lx + 90f * dp, seatRects[0].top - 5f * dp);

        // 右下动作区
        float actW = Math.min(92f * dp, (rx - lx) * 0.125f);
        btnEnd.set(rx - actW, by - 40f * dp, rx, by);
        btnPlay.set(rx - actW, by - 88f * dp, rx, by - 48f * dp);
        btnPass.set(rx - actW, by - 88f * dp, rx, by - 48f * dp);

        // 结算弹窗
        float mw = Math.min(380f * dp, (rx - lx) * 0.65f);
        float mh = 216f * dp;
        modalRect.set((w - mw) / 2f, (h - mh) / 2f, (w + mw) / 2f, (h + mh) / 2f);
        modalRetry.set(modalRect.left + 28f * dp, modalRect.bottom - 54f * dp, modalRect.centerX() - 8f * dp, modalRect.bottom - 16f * dp);
        modalHome.set(modalRect.centerX() + 8f * dp, modalRect.bottom - 54f * dp, modalRect.right - 28f * dp, modalRect.bottom - 16f * dp);
    }

    private PointF seatCenter(int seat) {
        if (seat < 0 || seat >= 4) return new PointF(getWidth() / 2f, getHeight() * 0.44f);
        return new PointF(seatRects[seat].centerX(), seatRects[seat].centerY());
    }

    private void spawnParticles(float x, float y, int col, int count) {
        float dp = dp();
        for (int i = 0; i < count; i++) {
            double a = rng.nextDouble() * Math.PI * 2.0;
            float sp = (55f + rng.nextFloat() * 175f) * dp;
            particles.add(new InkParticle(x, y, (float) Math.cos(a) * sp, (float) Math.sin(a) * sp - 30f * dp,
                (3f + rng.nextFloat() * 4.5f) * dp, 0.36f + rng.nextFloat() * 0.25f,
                i % 3 == 0 ? UiUtil.INK : col, (rng.nextFloat() - 0.5f) * 12f));
        }
    }

    private void consumeFx() {
        float dp = dp();
        while (!engine.fxQueue.isEmpty()) {
            FxEvent ev = engine.fxQueue.poll();
            if (ev == null) break;
            PointF fPt = seatCenter(ev.fromSeat);
            PointF tPt = seatCenter(ev.toSeat);
            if (ev.card != null && ev.type != FxEvent.Type.FLY_CARD) {
                tableHistory.add(ev.card);
                if (tableHistory.size() > 3) tableHistory.remove(0);
            }
            switch (ev.type) {
                case FLY_CARD:
                    flying.add(new FlyingCard(fPt.x, fPt.y, ev.toSeat < 0 ? getWidth() / 2f : tPt.x, ev.toSeat < 0 ? getHeight() * 0.44f : tPt.y,
                        0.32f, ev.card, ev.label, ev.color, (rng.nextFloat() - 0.5f) * 18f));
                    audio.card();
                    break;
                case SLASH_ARC:
                    slashes.add(new SlashFx(fPt.x, fPt.y, tPt.x, tPt.y, 0.28f, ev.color));
                    spawnParticles(tPt.x, tPt.y, ev.color, 10);
                    hitstop = Math.max(hitstop, 0.038f);
                    shakePow = Math.max(shakePow, 7f * dp);
                    audio.slash();
                    haptics.heavy();
                    break;
                case DODGE_BLUR:
                    if (ev.toSeat >= 0) engine.players[ev.toSeat].dodgeShift = 1f;
                    stamps.add(new StampFx(tPt.x, tPt.y, ev.label, ev.color, 0.62f, (rng.nextFloat() - 0.5f) * 0.16f));
                    audio.dodge();
                    haptics.tap();
                    break;
                case STAMP_SLAM:
                    stamps.add(new StampFx(ev.toSeat < 0 ? getWidth() / 2f : tPt.x, ev.toSeat < 0 ? getHeight() * 0.42f : tPt.y,
                        ev.label, ev.color, 0.78f, (rng.nextFloat() - 0.5f) * 0.20f));
                    spawnParticles(ev.toSeat < 0 ? getWidth() / 2f : tPt.x, ev.toSeat < 0 ? getHeight() * 0.42f : tPt.y, ev.color, 12);
                    shakePow = Math.max(shakePow, 9f * dp);
                    audio.stamp();
                    haptics.stamp();
                    break;
                case HEAL_BLOOM:
                    if (ev.toSeat >= 0) engine.players[ev.toSeat].healGlow = 1f;
                    stamps.add(new StampFx(ev.toSeat < 0 ? getWidth() / 2f : tPt.x, ev.toSeat < 0 ? getHeight() * 0.42f : tPt.y,
                        ev.label.isEmpty() ? "+1" : ev.label, UiUtil.BAMBOO, 0.72f, 0f));
                    audio.heal();
                    haptics.pop();
                    break;
                case HURT_FLASH:
                    if (ev.toSeat >= 0) {
                        engine.players[ev.toSeat].shakeT = 1f;
                        engine.players[ev.toSeat].flashT = 1f;
                    }
                    spawnParticles(tPt.x, tPt.y, UiUtil.CINNABAR, 14);
                    shakePow = Math.max(shakePow, 10f * dp);
                    hitstop = Math.max(hitstop, 0.042f);
                    audio.hurt();
                    haptics.hurt();
                    break;
                case LINK_ARROW:
                    slashes.add(new SlashFx(fPt.x, fPt.y, tPt.x, tPt.y, 0.26f, ev.color));
                    audio.card();
                    break;
                case DEATH_STAMP:
                    if (ev.toSeat >= 0) engine.players[ev.toSeat].deathStamp = 1f;
                    stamps.add(new StampFx(tPt.x, tPt.y, ev.label, UiUtil.CINNABAR, 1.4f, -0.18f));
                    spawnParticles(tPt.x, tPt.y, UiUtil.INK, 22);
                    shakePow = Math.max(shakePow, 14f * dp);
                    audio.stamp();
                    haptics.stamp();
                    break;
                case SHUFFLE:
                    stamps.add(new StampFx(getWidth() / 2f, getHeight() * 0.42f, "重洗牌堆", UiUtil.OCHRE, 0.9f, 0f));
                    audio.card();
                    break;
                default:
                    break;
            }
        }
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
        float rawDt = Math.min(0.05f, Math.max(0.001f, (frameTimeNanos - lastNs) / 1e9f));
        lastNs = frameTimeNanos;
        animTime += rawDt;

        float dp = dp();
        shakePow = Math.max(0f, shakePow - rawDt * 45f * dp);
        float dt = rawDt;
        if (hitstop > 0f) { hitstop = Math.max(0f, hitstop - rawDt); dt = 0f; }

        consumeFx();

        if (!engine.gameOver) {
            if (engine.phase == CardEngine.Phase.AI_WAIT) {
                aiTimer -= dt;
                if (aiTimer <= 0f) {
                    engine.step();
                    consumeFx();
                    aiTimer = fastSpeed ? 0.36f : 0.62f;
                }
            } else {
                // 保持待处理队列流动
                if (engine.phase != CardEngine.Phase.PLAY && engine.phase != CardEngine.Phase.NEED_DODGE
                    && engine.phase != CardEngine.Phase.NEED_SHA && engine.phase != CardEngine.Phase.NEED_PEACH) {
                    engine.step();
                }
            }
        } else if (!resultRecorded) {
            resultRecorded = true;
            PlayerState me = engine.players[0];
            boolean win = (engine.winningTeam == me.role)
                || (engine.winningTeam == CardTypes.Role.LORD && me.role == CardTypes.Role.LOYAL);
            prefs.recordCardResult(win, me.role.name());
            if (win) audio.win(); else audio.invalid();
        }

        // 更新动效
        for (PlayerState ps : engine.players) {
            ps.shakeT = Math.max(0f, ps.shakeT - rawDt * 3.8f);
            ps.flashT = Math.max(0f, ps.flashT - rawDt * 4.5f);
            ps.healGlow = Math.max(0f, ps.healGlow - rawDt * 2.2f);
            ps.dodgeShift = Math.max(0f, ps.dodgeShift - rawDt * 3.6f);
            if (ps.bubbleTimer > 0f) ps.bubbleTimer = Math.max(0f, ps.bubbleTimer - rawDt);
        }
        for (int i = flying.size() - 1; i >= 0; i--) {
            FlyingCard f = flying.get(i);
            f.t += rawDt / f.dur;
            if (f.t >= 1f) flying.remove(i);
        }
        for (int i = slashes.size() - 1; i >= 0; i--) {
            SlashFx s = slashes.get(i);
            s.life -= rawDt;
            if (s.life <= 0f) slashes.remove(i);
        }
        for (int i = stamps.size() - 1; i >= 0; i--) {
            StampFx s = stamps.get(i);
            s.life -= rawDt;
            if (s.life <= 0f) stamps.remove(i);
        }
        for (int i = particles.size() - 1; i >= 0; i--) {
            InkParticle pt = particles.get(i);
            pt.life -= rawDt;
            if (pt.life <= 0f) { particles.remove(i); continue; }
            pt.vy += 380f * dp * rawDt;
            pt.x += pt.vx * rawDt;
            pt.y += pt.vy * rawDt;
            pt.rot += pt.vr * rawDt;
        }

        invalidate();
        Choreographer.getInstance().postFrameCallback(this);
    }

    private void layoutHandSlots() {
        handSlots.clear();
        PlayerState me = engine.players[0];
        if (!me.alive || me.hand.isEmpty()) return;
        float dp = dp();
        float startX = seatRects[0].right + 14f * dp;
        float endX = btnPlay.left - 12f * dp;
        float availW = Math.max(120f * dp, endX - startX);
        int count = me.hand.size();
        float cw = Math.min(72f * dp, Math.max(50f * dp, availW / Math.max(count, 4) * 1.12f));
        float ch = Math.min(104f * dp, getHeight() * 0.29f);
        float step = count <= 1 ? 0f : Math.min(cw * 0.90f, (availW - cw) / (count - 1));
        float totalW = cw + step * (count - 1);
        float ox = startX + (availW - totalW) / 2f;
        float baseBottom = seatRects[0].bottom;

        for (int i = 0; i < count; i++) {
            CardInst c = me.hand.get(i);
            HandSlot hs = new HandSlot();
            hs.card = c;
            float lift = (c == selectedCard) ? 20f * dp : (isCardHighlighted(c) ? 8f * dp : 0f);
            float lx = ox + i * step;
            hs.rect.set(lx, baseBottom - ch - lift, lx + cw, baseBottom - lift);
            handSlots.add(hs);
        }
    }

    private boolean isCardHighlighted(CardInst c) {
        PlayerState me = engine.players[0];
        if (engine.phase == CardEngine.Phase.NEED_DODGE) return engine.canUseCardAsDodge(me, c);
        if (engine.phase == CardEngine.Phase.NEED_SHA) return engine.canUseCardAsSha(me, c);
        if (engine.phase == CardEngine.Phase.NEED_PEACH) return engine.canUseCardAsPeach(me, c, true);
        if (engine.phase == CardEngine.Phase.PLAY && engine.turnSeat == 0) {
            if ("peach".equals(c.def.id)) return me.hp < me.maxHp;
            if ("wine".equals(c.def.id)) return !me.drunk;
            return true;
        }
        return false;
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float dp = dp();
        // 胡桃木案几底纹
        c.drawRect(0, 0, w, h, woodPaint);

        float sx = 0f, sy = 0f;
        if (shakePow > 0.2f) {
            sx = (rng.nextFloat() * 2f - 1f) * shakePow;
            sy = (rng.nextFloat() * 2f - 1f) * shakePow;
        }
        c.save();
        c.translate(sx, sy);

        // 中央宣纸案几垫
        RectF mat = new RectF(
            Math.max(leftInset, 12f * dp) + 12f * dp,
            Math.max(topInset, 8f * dp) + 18f * dp,
            w - Math.max(rightInset, 12f * dp) - 12f * dp,
            h - Math.max(bottomInset, 8f * dp) - 20f * dp
        );
        p.setShader(paperShader);
        p.setStyle(Paint.Style.FILL);
        c.drawRoundRect(mat, 22f * dp, 22f * dp, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.6f * dp);
        p.setColor(0x99201B18);
        c.drawRoundRect(mat, 22f * dp, 22f * dp, p);
        p.setStrokeWidth(1.2f * dp);
        p.setColor(0x448A6F4D);
        c.drawRoundRect(mat.left + 8f * dp, mat.top + 8f * dp, mat.right - 8f * dp, mat.bottom - 8f * dp, 16f * dp, 16f * dp, p);

        // 顶部快捷按钮
        UiUtil.drawButton(c, btnBack, "‹ 大厅", UiUtil.PAPER_CARD, UiUtil.INK, 1.8f * dp, 2f * dp, 0f, p, 11.5f * dp);
        UiUtil.drawButton(c, btnLog, showLog ? "收战报" : "战报", showLog ? UiUtil.OCHRE_LIGHT : UiUtil.PAPER_CARD, UiUtil.INK, 1.8f * dp, 2f * dp, 0f, p, 11f * dp);
        UiUtil.drawButton(c, btnSpeed, fastSpeed ? "1.5x" : "1x", fastSpeed ? UiUtil.OCHRE_LIGHT : UiUtil.PAPER_CARD, UiUtil.INK, 1.8f * dp, 2f * dp, 0f, p, 11f * dp);
        UiUtil.drawButton(c, btnReset, "重开", UiUtil.PAPER_CARD, UiUtil.INK, 1.8f * dp, 2f * dp, 0f, p, 11f * dp);

        // 中央牌堆与近期打出牌
        float midX = w / 2f, midY = h * 0.44f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x20201B18);
        c.drawRoundRect(midX - 150f * dp, midY - 46f * dp, midX + 150f * dp, midY + 54f * dp, 16f * dp, 16f * dp, p);
        // 牌库叠
        RectF deckR = new RectF(midX - 134f * dp, midY - 38f * dp, midX - 80f * dp, midY + 42f * dp);
        UiUtil.drawPaperCard(c, deckR, 7f * dp, UiUtil.INDIGO, UiUtil.INK, 1.8f * dp, 3.5f * dp, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(UiUtil.PAPER_CARD);
        p.setTypeface(UiUtil.serifBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(15f * dp);
        c.drawText("牌库", deckR.centerX(), deckR.centerY() - 2f * dp, p);
        p.setTypeface(UiUtil.sansBold());
        p.setTextSize(12f * dp);
        c.drawText(String.valueOf(engine.drawPile.size()), deckR.centerX(), deckR.centerY() + 18f * dp, p);

        // 最近打出的 3 张牌
        for (int i = 0; i < tableHistory.size(); i++) {
            CardInst hc = tableHistory.get(i);
            float hx = midX - 42f * dp + i * 54f * dp;
            drawCardFace(c, new RectF(hx, midY - 38f * dp, hx + 54f * dp, midY + 42f * dp), hc, false, dp, 0.85f);
        }

        // 回合指示与当前提示
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(UiUtil.sansBold());
        p.setColor(UiUtil.INK_SOFT);
        p.setTextSize(11.5f * dp);
        String turnLine = "第 " + engine.roundCount + " 轮 · 当前：" + engine.seatTag(engine.turnSeat);
        c.drawText(turnLine, midX, midY - 56f * dp, p);

        // 四个座位
        for (int s = 0; s < 4; s++) {
            boolean isValidTgt = isTargetableNow(s);
            drawSeat(c, engine.players[s], seatRects[s], s == engine.turnSeat, isValidTgt, dp);
        }

        // 虚线目标指示箭头
        if (selectedCard != null && engine.phase == CardEngine.Phase.PLAY && engine.needsTarget(selectedCard)) {
            PointF from = seatCenter(0);
            for (int s = 1; s < 4; s++) {
                if (isTargetableNow(s)) {
                    PointF to = seatCenter(s);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(2.6f * dp);
                    p.setColor(UiUtil.CINNABAR);
                    p.setPathEffect(new DashPathEffect(new float[]{8f * dp, 6f * dp}, -animTime * 40f * dp));
                    c.drawLine(from.x, from.y - 24f * dp, to.x, to.y, p);
                    p.setPathEffect(null);
                }
            }
        }

        // 技能按钮（玩家回合且武将有主动技）
        PlayerState me = engine.players[0];
        SkillDef activeSkill = findActiveSkill(me);
        if (activeSkill != null && me.alive && engine.phase == CardEngine.Phase.PLAY && engine.turnSeat == 0) {
            int bg = me.skillUsed ? UiUtil.PAPER_WARM : (skillMode ? UiUtil.CINNABAR : UiUtil.OCHRE_LIGHT);
            int fg = skillMode ? UiUtil.PAPER_CARD : UiUtil.INK;
            UiUtil.drawButton(c, btnSkill, activeSkill.name + (me.skillUsed ? "·已用" : ""), bg, fg, 1.8f * dp, 2f * dp, skillMode ? 0.4f : 0f, p, 12f * dp);
        }

        // 手牌与说明行
        layoutHandSlots();
        for (HandSlot hs : handSlots) {
            if (hs.card != selectedCard) drawCardFace(c, hs.rect, hs.card, isCardHighlighted(hs.card), dp, 1f);
        }
        for (HandSlot hs : handSlots) {
            if (hs.card == selectedCard) drawCardFace(c, hs.rect, hs.card, true, dp, 1.06f);
        }

        // 一行清爽说明
        String cap = "";
        if (engine.phase == CardEngine.Phase.NEED_DODGE || engine.phase == CardEngine.Phase.NEED_SHA || engine.phase == CardEngine.Phase.NEED_PEACH) {
            cap = engine.respPrompt;
        } else if (skillMode && activeSkill != null) {
            cap = "【" + activeSkill.name + "】" + activeSkill.shortText + (selectedCard != null ? "（再点目标）" : "（先选 1 张牌）");
        } else if (selectedCard != null) {
            cap = "【" + selectedCard.def.name + "】" + selectedCard.def.shortRule;
        } else if (engine.phase == CardEngine.Phase.PLAY && engine.turnSeat == 0) {
            cap = "你的回合：点选牌后点「出牌」或目标座位；亦可上滑直接打出";
        }
        if (!cap.isEmpty()) {
            p.setTextSize(11.5f * dp);
            float cy = seatRects[0].top - 16f * dp;
            float cw = Math.min(w * 0.56f, p.measureText(cap) + 32f * dp);
            RectF cr = new RectF(midX - Math.max(120f * dp, cw * 0.52f), cy - 15f * dp, midX + Math.max(120f * dp, cw * 0.52f), cy + 12f * dp);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xE8FAF5EB);
            c.drawRoundRect(cr, 8f * dp, 8f * dp, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.4f * dp);
            p.setColor(engine.respSeat == 0 ? UiUtil.CINNABAR : 0xAA201B18);
            c.drawRoundRect(cr, 8f * dp, 8f * dp, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(engine.respSeat == 0 ? UiUtil.CINNABAR : UiUtil.INK);
            p.setTypeface(UiUtil.sansBold());
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(11.5f * dp);
            c.drawText(cap, midX, cr.centerY() + 4f * dp, p);
        }

        // 右下按钮（响应 vs 正常出牌）
        if (engine.phase == CardEngine.Phase.NEED_DODGE || engine.phase == CardEngine.Phase.NEED_SHA || engine.phase == CardEngine.Phase.NEED_PEACH) {
            UiUtil.drawButton(c, btnPass, "放弃", UiUtil.CINNABAR, UiUtil.PAPER_CARD, 2f * dp, 2.5f * dp, 0f, p, 13f * dp);
            UiUtil.drawButton(c, btnEnd, "出所选", selectedCard != null ? UiUtil.BAMBOO : UiUtil.PAPER_WARM, selectedCard != null ? UiUtil.PAPER_CARD : UiUtil.INK_MUTED, 2f * dp, 2.5f * dp, 0f, p, 12.5f * dp);
        } else if (engine.phase == CardEngine.Phase.PLAY && engine.turnSeat == 0) {
            boolean canQuickPlay = selectedCard != null && !engine.needsTarget(selectedCard) && !skillMode;
            UiUtil.drawButton(c, btnPlay, "出牌", canQuickPlay ? UiUtil.CINNABAR : UiUtil.PAPER_WARM, canQuickPlay ? UiUtil.PAPER_CARD : UiUtil.INK_MUTED, 2f * dp, 2.5f * dp, 0f, p, 13f * dp);
            UiUtil.drawButton(c, btnEnd, "结束回合", UiUtil.OCHRE_LIGHT, UiUtil.INK, 2f * dp, 2.5f * dp, 0f, p, 12.5f * dp);
        }

        // 战报浮层（置于左侧铭牌右侧，避免遮挡）
        if (showLog) {
            float logLeft = seatRects[3].right + 10f * dp;
            RectF lr = new RectF(logLeft, seatRects[2].bottom + 8f * dp, logLeft + 210f * dp, seatRects[2].bottom + 178f * dp);
            UiUtil.drawPaperCard(c, lr, 12f * dp, 0xF5FAF5EB, UiUtil.INK, 1.8f * dp, 3f * dp, p);
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(UiUtil.sansBold());
            p.setTextSize(10.5f * dp);
            p.setColor(UiUtil.INK_SOFT);
            int start = Math.max(0, engine.logs.size() - 7);
            float ly = lr.top + 20f * dp;
            for (int i = start; i < engine.logs.size(); i++) {
                String txt = engine.logs.get(i);
                if (txt.length() > 17) txt = txt.substring(0, 17) + "…";
                c.drawText("· " + txt, lr.left + 10f * dp, ly, p);
                ly += 21f * dp;
            }
        }

        // 飞牌、刀光、印章、墨点粒子
        for (FlyingCard f : flying) {
            float e = UiUtil.easeOutCubic(Math.min(1f, f.t));
            float x = f.x0 + (f.x1 - f.x0) * e;
            float y = f.y0 + (f.y1 - f.y0) * e - (float) Math.sin(e * Math.PI) * 18f * dp;
            c.save();
            c.translate(x, y);
            c.rotate(f.rot0 + (f.rot1 - f.rot0) * e);
            RectF r = new RectF(-26f * dp, -37f * dp, 26f * dp, 37f * dp);
            if (f.card != null) drawCardFace(c, r, f.card, false, dp, 0.9f);
            else UiUtil.drawPaperCard(c, r, 6f * dp, UiUtil.INDIGO, UiUtil.INK, 1.6f * dp, 2f * dp, p);
            c.restore();
        }
        for (SlashFx s : slashes) {
            float a = UiUtil.clamp01(s.life / s.maxLife);
            float mx = (s.x1 + s.x2) / 2f + 16f * dp;
            float my = (s.y1 + s.y2) / 2f - 28f * dp;
            Path sp = new Path();
            sp.moveTo(s.x1, s.y1);
            sp.quadTo(mx, my, s.x2, s.y2);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(14f * dp * a);
            p.setColor(UiUtil.withAlpha(s.col, (int) (220 * a)));
            c.drawPath(sp, p);
            p.setStrokeWidth(4f * dp * a);
            p.setColor(UiUtil.withAlpha(UiUtil.PAPER_CARD, (int) (240 * a)));
            c.drawPath(sp, p);
        }
        for (InkParticle pt : particles) {
            float a = UiUtil.clamp01(pt.life / pt.maxLife);
            c.save();
            c.translate(pt.x, pt.y);
            c.rotate((float) Math.toDegrees(pt.rot));
            p.setStyle(Paint.Style.FILL);
            p.setColor(UiUtil.withAlpha(pt.col, (int) (245 * a)));
            float sz = pt.sz * a;
            c.drawRect(-sz, -sz * 0.7f, sz, sz * 0.7f, p);
            c.restore();
        }
        for (StampFx s : stamps) {
            float t0 = 1f - UiUtil.clamp01(s.life / s.maxLife);
            float sc = t0 < 0.16f ? 2.0f - (t0 / 0.16f) * 1.05f : (t0 < 0.28f ? 0.95f + (t0 - 0.16f) / 0.12f * 0.08f : 1.03f);
            float alpha = t0 > 0.72f ? 1f - (t0 - 0.72f) / 0.28f : 1f;
            c.save();
            c.translate(s.x, s.y);
            c.rotate((float) Math.toDegrees(s.rot));
            c.scale(sc, sc);
            float tw = Math.max(66f * dp, s.text.length() * 20f * dp + 22f * dp);
            RectF sr = new RectF(-tw / 2f, -20f * dp, tw / 2f, 20f * dp);
            p.setStyle(Paint.Style.FILL);
            p.setColor(UiUtil.withAlpha(UiUtil.PAPER_CARD, (int) (220 * alpha)));
            c.drawRoundRect(sr, 8f * dp, 8f * dp, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3.2f * dp);
            p.setColor(UiUtil.withAlpha(s.col, (int) (255 * alpha)));
            c.drawRoundRect(sr, 8f * dp, 8f * dp, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(UiUtil.withAlpha(s.col, (int) (255 * alpha)));
            p.setTypeface(UiUtil.serifBold());
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(19f * dp);
            c.drawText(s.text, 0, 7f * dp, p);
            c.restore();
        }

        // 玩家濒死呼吸边晕
        if (me.alive && me.hp <= 1 && !engine.gameOver) {
            int al = (int) (45 + 35 * (0.5f + 0.5f * Math.sin(animTime * 6.5f)));
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(18f * dp);
            p.setColor(UiUtil.withAlpha(UiUtil.CINNABAR, al));
            c.drawRect(0, 0, w, h, p);
        }

        c.restore();

        // 结算弹窗
        if (engine.gameOver) {
            c.drawColor(0x70201B18);
            UiUtil.drawPaperCard(c, modalRect, 20f * dp, UiUtil.PAPER_CARD, UiUtil.INK, 2.8f * dp, 6f * dp, p);
            UiUtil.drawSeal(c, modalRect.centerX(), modalRect.top + 42f * dp, 48f * dp, "终", engine.winningTeam.color, true, p);
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(UiUtil.serifBold());
            p.setColor(UiUtil.INK);
            p.setTextSize(22f * dp);
            c.drawText(engine.winnerText, modalRect.centerX(), modalRect.top + 96f * dp, p);

            p.setTypeface(UiUtil.sansBold());
            p.setColor(UiUtil.INK_MUTED);
            p.setTextSize(12.5f * dp);
            String mine = "你的身份：" + me.role.label + " · 武将：" + me.general.name;
            c.drawText(mine, modalRect.centerX(), modalRect.top + 124f * dp, p);
            String allRoles = "";
            for (int i = 0; i < 4; i++) {
                if (i > 0) allRoles += "  ";
                allRoles += engine.players[i].general.name + "(" + engine.players[i].role.seal + ")";
            }
            c.drawText(allRoles, modalRect.centerX(), modalRect.top + 146f * dp, p);

            UiUtil.drawButton(c, modalRetry, "再来一局", UiUtil.CINNABAR, UiUtil.PAPER_CARD, 2f * dp, 3f * dp, 0f, p, 14f * dp);
            UiUtil.drawButton(c, modalHome, "返回大厅", UiUtil.PAPER_WARM, UiUtil.INK, 2f * dp, 3f * dp, 0f, p, 14f * dp);
        }
    }

    private void drawSeat(Canvas c, PlayerState ps, RectF r, boolean isTurn, boolean isTargetable, float dp) {
        float sx = ps.shakeT > 0f ? (float) Math.sin(ps.shakeT * 36f) * 6f * dp * ps.shakeT : 0f;
        float dx = ps.dodgeShift > 0f ? (float) Math.sin(ps.dodgeShift * Math.PI) * 14f * dp : 0f;
        c.save();
        c.translate(sx + dx, 0f);

        int border = isTargetable ? UiUtil.CINNABAR : (isTurn ? UiUtil.OCHRE : UiUtil.INK);
        float bw = (isTargetable || isTurn) ? 3.2f * dp : 2.0f * dp;
        int bg = ps.alive ? UiUtil.PAPER_CARD : 0xFFD9D2C7;
        UiUtil.drawPaperCard(c, r, 14f * dp, bg, border, bw, 4f * dp, p);

        if (ps.healGlow > 0.05f) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(6f * dp * ps.healGlow);
            p.setColor(UiUtil.withAlpha(UiUtil.BAMBOO, (int) (180 * ps.healGlow)));
            c.drawRoundRect(r.left - 3f * dp, r.top - 3f * dp, r.right + 3f * dp, r.bottom + 3f * dp, 16f * dp, 16f * dp, p);
        }
        if (ps.flashT > 0.05f) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(UiUtil.withAlpha(UiUtil.CINNABAR, (int) (110 * ps.flashT)));
            c.drawRoundRect(r, 14f * dp, 14f * dp, p);
        }

        // 印章与武将名
        float sealSz = Math.min(34f * dp, r.height() * 0.44f);
        UiUtil.drawSeal(c, r.left + sealSz / 2f + 10f * dp, r.top + sealSz / 2f + 10f * dp, sealSz,
            ps.general.seal, ps.general.accentColor, true, p);

        float tx = r.left + sealSz + 18f * dp;
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(UiUtil.serifBold());
        p.setColor(ps.alive ? UiUtil.INK : UiUtil.INK_MUTED);
        p.setTextSize(15f * dp);
        c.drawText(ps.general.name, tx, r.top + 26f * dp, p);

        // 身份标（自己或主公或已阵亡明置）
        boolean showRole = ps.isHuman || ps.revealedRole || !ps.alive;
        String roleStr = showRole ? ps.role.label : "暗置";
        int roleCol = showRole ? ps.role.color : UiUtil.INK_MUTED;
        p.setTypeface(UiUtil.sansBold());
        p.setColor(roleCol);
        p.setTextSize(10.5f * dp);
        c.drawText(roleStr + " · 手牌 " + ps.hand.size(), tx, r.top + 42f * dp, p);

        // 体力勾玉
        float hpY = r.top + 56f * dp;
        for (int i = 0; i < ps.maxHp; i++) {
            float hx = r.left + 14f * dp + i * 14f * dp;
            p.setStyle(Paint.Style.FILL);
            p.setColor(i < ps.hp ? (ps.hp == 1 ? UiUtil.CINNABAR : UiUtil.BAMBOO) : 0x33201B18);
            c.drawCircle(hx, hpY, 4.8f * dp, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.2f * dp);
            p.setColor(UiUtil.INK);
            c.drawCircle(hx, hpY, 4.8f * dp, p);
        }

        // 装备与判定紧凑标签
        String eq = "";
        if (ps.weapon != null) eq += ps.weapon.def.seal + " ";
        if (ps.armor != null) eq += ps.armor.def.seal + " ";
        if (ps.horsePlus != null) eq += "+1 ";
        if (ps.horseMinus != null) eq += "-1 ";
        if (!ps.judges.isEmpty()) eq += "乐 ";
        if (!eq.isEmpty() && r.height() >= 82f * dp) {
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.LEFT);
            p.setColor(UiUtil.INDIGO);
            p.setTextSize(10.5f * dp);
            c.drawText("装：" + eq.trim(), r.left + 12f * dp, r.bottom - 10f * dp, p);
        }

        // 阵亡盖印
        if (!ps.alive) {
            c.save();
            c.translate(r.centerX(), r.centerY());
            c.rotate(-14f);
            UiUtil.drawSeal(c, 0, 0, 40f * dp, "亡", UiUtil.CINNABAR, false, p);
            c.restore();
        }

        // 简短台词气泡
        if (ps.bubbleTimer > 0f && !ps.bubbleText.isEmpty() && ps.alive) {
            float bx = r.centerX(), by = ps.seat == 2 ? r.bottom + 14f * dp : r.top - 14f * dp;
            p.setTextSize(10.5f * dp);
            float bw2 = p.measureText(ps.bubbleText) + 18f * dp;
            RectF br = new RectF(bx - bw2 / 2f, by - 11f * dp, bx + bw2 / 2f, by + 11f * dp);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xF5FAF5EB);
            c.drawRoundRect(br, 6f * dp, 6f * dp, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.2f * dp);
            p.setColor(UiUtil.INK);
            c.drawRoundRect(br, 6f * dp, 6f * dp, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(UiUtil.INK);
            p.setTextAlign(Paint.Align.CENTER);
            c.drawText(ps.bubbleText, bx, by + 4f * dp, p);
        }

        c.restore();
    }

    private void drawCardFace(Canvas c, RectF r, CardInst card, boolean highlight, float dp, float textScale) {
        UiUtil.drawPaperCard(c, r, 9f * dp, UiUtil.PAPER_CARD, highlight ? UiUtil.CINNABAR : UiUtil.INK,
            (highlight ? 2.6f : 1.8f) * dp, 3f * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.0f * dp);
        p.setColor(UiUtil.withAlpha(card.def.color, 110));
        c.drawRoundRect(r.left + 4f * dp, r.top + 4f * dp, r.right - 4f * dp, r.bottom - 4f * dp, 6f * dp, 6f * dp, p);

        // 左上角花色与点数
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(UiUtil.sansBold());
        p.setColor(card.suit.color);
        p.setTextSize(10.5f * dp * textScale);
        c.drawText(card.suit.glyph + card.rankLabel(), r.left + 6f * dp, r.top + 15f * dp, p);

        // 中央牌名
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(UiUtil.serifBold());
        p.setColor(card.def.color);
        String nm = card.def.name;
        p.setTextSize((nm.length() <= 2 ? 20f : 12.5f) * dp * textScale);
        c.drawText(nm, r.centerX(), r.centerY() + 2f * dp, p);

        // 底部印章
        UiUtil.drawSeal(c, r.centerX(), r.bottom - 18f * dp, 18f * dp, card.def.seal, card.def.color, true, p);
    }

    private SkillDef findActiveSkill(PlayerState p) {
        for (SkillDef s : p.general.skills) if (s.active) return s;
        return null;
    }

    private boolean isTargetableNow(int seat) {
        PlayerState me = engine.players[0];
        if (!engine.players[seat].alive) return false;
        if (engine.phase != CardEngine.Phase.PLAY || engine.turnSeat != 0) return false;
        if (skillMode) {
            String gid = me.general.id;
            if ("liubei".equals(gid)) return seat != 0 && selectedCard != null;
            if ("zhouyu".equals(gid)) return seat != 0 && selectedCard != null && !selectedCard.suit.isBlack && engine.distance(0, seat) <= 2;
            if ("huatuo".equals(gid)) return selectedCard != null && !selectedCard.suit.isBlack && engine.players[seat].hp < engine.players[seat].maxHp;
            return false;
        }
        if (selectedCard == null) return false;
        return engine.isValidTarget(me, selectedCard, seat);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        if (engine.gameOver) {
            if (e.getAction() == MotionEvent.ACTION_UP) {
                if (modalRetry.contains(x, y)) { audio.select(); haptics.tap(); startNewMatch(); }
                else if (modalHome.contains(x, y)) { audio.select(); haptics.tap(); onBack.run(); }
            }
            return true;
        }
        if (e.getAction() == MotionEvent.ACTION_DOWN) {
            downY = y;
            return true;
        }
        if (e.getAction() != MotionEvent.ACTION_UP) return true;

        if (btnBack.contains(x, y)) { audio.select(); haptics.tap(); onBack.run(); return true; }
        if (btnReset.contains(x, y)) { audio.select(); haptics.tap(); startNewMatch(); return true; }
        if (btnSpeed.contains(x, y)) { fastSpeed = !fastSpeed; audio.select(); haptics.tap(); return true; }
        if (btnLog.contains(x, y)) { showLog = !showLog; audio.select(); haptics.tap(); return true; }

        // 响应阶段
        if (engine.phase == CardEngine.Phase.NEED_DODGE || engine.phase == CardEngine.Phase.NEED_SHA || engine.phase == CardEngine.Phase.NEED_PEACH) {
            if (btnPass.contains(x, y)) {
                audio.select(); selectedCard = null;
                engine.humanRespond(null);
                return true;
            }
            if (btnEnd.contains(x, y) && selectedCard != null) {
                CardInst c = selectedCard; selectedCard = null;
                engine.humanRespond(c);
                return true;
            }
            CardInst hit = hitHand(x, y);
            if (hit != null && isCardHighlighted(hit)) {
                if (selectedCard == hit || (downY - y) > 32f * dp()) {
                    selectedCard = null;
                    engine.humanRespond(hit);
                } else {
                    selectedCard = hit;
                    audio.select(); haptics.tap();
                }
            }
            return true;
        }

        if (engine.phase != CardEngine.Phase.PLAY || engine.turnSeat != 0) return true;

        if (btnEnd.contains(x, y)) {
            audio.select(); haptics.tap();
            selectedCard = null; skillMode = false;
            engine.humanEndPlay();
            aiTimer = 0.5f;
            return true;
        }

        SkillDef act = findActiveSkill(engine.players[0]);
        if (act != null && btnSkill.contains(x, y) && !engine.players[0].skillUsed) {
            if ("sunquan".equals(engine.players[0].general.id)) {
                engine.tryHumanSkill(0, null);
                selectedCard = null; skillMode = false;
            } else {
                skillMode = !skillMode;
                audio.select(); haptics.tap();
            }
            return true;
        }

        if (btnPlay.contains(x, y) && selectedCard != null && !engine.needsTarget(selectedCard) && !skillMode) {
            CardInst c = selectedCard;
            if (engine.humanPlayCard(c, -1)) { selectedCard = null; consumeFx(); }
            else { audio.invalid(); haptics.invalid(); }
            return true;
        }

        // 点座位出牌或发动技能
        for (int s = 0; s < 4; s++) {
            if (seatRects[s].contains(x, y)) {
                if (skillMode && selectedCard != null) {
                    if (engine.tryHumanSkill(s, selectedCard)) { selectedCard = null; skillMode = false; consumeFx(); }
                    else { audio.invalid(); haptics.invalid(); }
                    return true;
                }
                if (selectedCard != null && engine.isValidTarget(engine.players[0], selectedCard, s)) {
                    CardInst c = selectedCard; selectedCard = null;
                    engine.humanPlayCard(c, s);
                    consumeFx();
                    return true;
                }
            }
        }

        // 点选或上滑打出非指向性手牌
        CardInst hit = hitHand(x, y);
        if (hit != null) {
            if ((hit == selectedCard || (downY - y) > 36f * dp()) && !engine.needsTarget(hit) && !skillMode) {
                if (engine.humanPlayCard(hit, -1)) { selectedCard = null; consumeFx(); }
                else { audio.invalid(); haptics.invalid(); }
            } else {
                selectedCard = (selectedCard == hit ? null : hit);
                audio.select(); haptics.tap();
            }
        } else {
            selectedCard = null;
        }
        return true;
    }

    private CardInst hitHand(float x, float y) {
        for (int i = handSlots.size() - 1; i >= 0; i--) {
            if (handSlots.get(i).rect.contains(x, y)) return handSlots.get(i).card;
        }
        return null;
    }
}
