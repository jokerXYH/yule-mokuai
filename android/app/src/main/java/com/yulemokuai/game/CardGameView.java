package com.yulemokuai.game;

import android.content.Context;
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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;

/**
 * 星海四舰 —— 原生安卓横屏深空奇幻策略卡牌渲染与编排式特效引擎。
 * 背景：深空绒蓝星云 + 闪烁星辰 + 简约黄铜星盘环 + 10 款极简飞船模型。
 * 特效：编排式中央卡牌展示、脉冲激光、护盾六边阵、流星雨、引力波、日冕火环、牵引光束、相位跃迁、超载电弧、顿帧震屏。
 */
public class CardGameView extends View implements Choreographer.FrameCallback {
    private static final class Star {
        float x, y, r, phase, speed;
        int col;
    }

    private static final class ShowcaseFx {
        CardInst card;
        String caption;
        float x0, y0, t, dur;
        int col;
    }

    private static final class BeamFx {
        float x1, y1, x2, y2, life, maxLife, width;
        int col;
        int kind; // 0=激光 1=牵引 2=对撞 3=火环 4=电弧
        BeamFx(float x1, float y1, float x2, float y2, float width, float maxLife, int col, int kind) {
            this.x1 = x1; this.y1 = y1; this.x2 = x2; this.y2 = y2;
            this.width = width; this.life = maxLife; this.maxLife = maxLife; this.col = col; this.kind = kind;
        }
    }

    private static final class MeteorFx {
        float x, y, vx, vy, len, life, maxLife;
        int col;
    }

    private static final class WaveFx {
        float x, y, r0, r1, life, maxLife;
        int col;
        boolean hex;
        WaveFx(float x, float y, float r0, float r1, float maxLife, int col, boolean hex) {
            this.x = x; this.y = y; this.r0 = r0; this.r1 = r1;
            this.life = maxLife; this.maxLife = maxLife; this.col = col; this.hex = hex;
        }
    }

    private static final class FlyingCard {
        float x0, y0, x1, y1, t, dur, rot0;
        CardInst card;
        FlyingCard(float x0, float y0, float x1, float y1, float dur, CardInst card, float rot0) {
            this.x0 = x0; this.y0 = y0; this.x1 = x1; this.y1 = y1; this.dur = dur; this.card = card; this.rot0 = rot0;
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

    private static final class Spark {
        float x, y, vx, vy, sz, life, maxLife;
        int col;
        Spark(float x, float y, float vx, float vy, float sz, float maxLife, int col) {
            this.x = x; this.y = y; this.vx = vx; this.vy = vy; this.sz = sz;
            this.life = maxLife; this.maxLife = maxLife; this.col = col;
        }
    }

    private static final class HandSlot {
        CardInst card;
        RectF rect = new RectF();
    }

    private static final int SKY_BG = 0xFF0E1626;
    private static final int CARD_IVORY = 0xFFF5EFE2;
    private static final int BRASS = 0xFFD19335;
    private static final int CYAN = 0xFF5FB8D4;
    private static final int EMERALD = 0xFF4EB285;
    private static final int CORAL = 0xFFD95843;

    private final GamePrefs prefs;
    private final GameAudio audio;
    private final GameHaptics haptics;
    private final Runnable onBack;
    private final Random rng = new Random();

    private final android.graphics.Bitmap spaceBmp;
    private final Paint spacePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    private CardEngine engine;
    private final Star[] stars = new Star[52];
    private final RectF[] seatRects = {new RectF(), new RectF(), new RectF(), new RectF()};
    private final List<HandSlot> handSlots = new ArrayList<>();
    private final List<FlyingCard> flying = new ArrayList<>();
    private final List<BeamFx> beams = new ArrayList<>();
    private final List<WaveFx> waves = new ArrayList<>();
    private final List<MeteorFx> meteors = new ArrayList<>();
    private final List<StampFx> stamps = new ArrayList<>();
    private final List<Spark> sparks = new ArrayList<>();
    private final Deque<FxEvent> pacedQueue = new ArrayDeque<>();
    private ShowcaseFx showcase = null;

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
    private float aiTimer = 0.7f;
    private float fxBeat = 0f;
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
        spaceBmp = android.graphics.BitmapFactory.decodeResource(ctx.getResources(), R.drawable.tex_deep_space);
        for (int i = 0; i < stars.length; i++) {
            Star s = new Star();
            s.x = rng.nextFloat(); s.y = rng.nextFloat();
            s.r = 0.8f + rng.nextFloat() * 1.9f;
            s.phase = rng.nextFloat() * 6.28f;
            s.speed = 1.2f + rng.nextFloat() * 2.6f;
            s.col = i % 5 == 0 ? 0xFFF7D59C : (i % 3 == 0 ? 0xFFBDE3F7 : 0xFFF5F1E6);
            stars[i] = s;
        }
        setLayerType(LAYER_TYPE_HARDWARE, null);
        startNewMatch();
    }

    private void startNewMatch() {
        engine = new CardEngine(System.nanoTime(), false);
        selectedCard = null; skillMode = false; resultRecorded = false;
        flying.clear(); beams.clear(); waves.clear(); meteors.clear();
        stamps.clear(); sparks.clear(); pacedQueue.clear(); showcase = null;
        aiTimer = 0.75f; fxBeat = 0f;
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

        btnBack.set(lx, ty, lx + 64f * dp, ty + 30f * dp);
        btnLog.set(btnBack.right + 6f * dp, ty, btnBack.right + 56f * dp, ty + 30f * dp);
        btnReset.set(rx - 54f * dp, ty, rx, ty + 30f * dp);
        btnSpeed.set(btnReset.left - 6f * dp - 48f * dp, ty, btnReset.left - 6f * dp, ty + 30f * dp);

        float sideW = Math.min(138f * dp, (rx - lx) * 0.175f);
        float sideH = Math.min(134f * dp, (by - ty) * 0.37f);
        float topW = Math.min(248f * dp, (rx - lx) * 0.35f);
        float topH = Math.min(76f * dp, (by - ty) * 0.22f);

        seatRects[2].set((lx + rx - topW) / 2f, ty + 2f * dp, (lx + rx + topW) / 2f, ty + 2f * dp + topH);
        seatRects[3].set(lx, (ty + by - sideH) / 2f - 10f * dp, lx + sideW, (ty + by + sideH) / 2f - 10f * dp);
        seatRects[1].set(rx - sideW, (ty + by - sideH) / 2f - 10f * dp, rx, (ty + by + sideH) / 2f - 10f * dp);

        float meW = Math.min(188f * dp, (rx - lx) * 0.24f);
        float meH = Math.min(118f * dp, (by - ty) * 0.33f);
        seatRects[0].set(lx, by - meH, lx + meW, by);

        btnSkill.set(lx, seatRects[0].top - 34f * dp, lx + 94f * dp, seatRects[0].top - 5f * dp);

        float actW = Math.min(94f * dp, (rx - lx) * 0.128f);
        btnEnd.set(rx - actW, by - 40f * dp, rx, by);
        btnPlay.set(rx - actW, by - 88f * dp, rx, by - 48f * dp);
        btnPass.set(rx - actW, by - 88f * dp, rx, by - 48f * dp);

        float mw = Math.min(390f * dp, (rx - lx) * 0.65f);
        float mh = 220f * dp;
        modalRect.set((w - mw) / 2f, (h - mh) / 2f, (w + mw) / 2f, (h + mh) / 2f);
        modalRetry.set(modalRect.left + 28f * dp, modalRect.bottom - 54f * dp, modalRect.centerX() - 8f * dp, modalRect.bottom - 16f * dp);
        modalHome.set(modalRect.centerX() + 8f * dp, modalRect.bottom - 54f * dp, modalRect.right - 28f * dp, modalRect.bottom - 16f * dp);
    }

    private PointF seatCenter(int seat) {
        if (seat < 0 || seat >= 4) return new PointF(getWidth() / 2f, getHeight() * 0.43f);
        return new PointF(seatRects[seat].centerX(), seatRects[seat].centerY());
    }

    private void burstSparks(float x, float y, int col, int count, float mul) {
        float dp = dp();
        for (int i = 0; i < count; i++) {
            double a = rng.nextDouble() * Math.PI * 2.0;
            float sp = (50f + rng.nextFloat() * 190f) * dp * mul;
            sparks.add(new Spark(x, y, (float) Math.cos(a) * sp, (float) Math.sin(a) * sp,
                (2.2f + rng.nextFloat() * 3.8f) * dp, 0.34f + rng.nextFloat() * 0.28f,
                i % 4 == 0 ? 0xFFFDF5E0 : col));
        }
    }

    private void drainEngineFx() {
        while (!engine.fxQueue.isEmpty()) pacedQueue.add(engine.fxQueue.poll());
    }

    private void playNextFx(FxEvent ev) {
        float dp = dp();
        float midX = getWidth() / 2f, midY = getHeight() * 0.43f;
        PointF fPt = seatCenter(ev.fromSeat);
        PointF tPt = seatCenter(ev.toSeat);

        String who = ev.fromSeat >= 0 ? engine.players[ev.fromSeat].general.name : "星仓";
        String tgt = ev.toSeat >= 0 ? engine.players[ev.toSeat].general.name : "";
        if (ev.card != null && ev.type != FxEvent.Type.FLY_CARD) {
            ShowcaseFx sc = new ShowcaseFx();
            sc.card = ev.card;
            sc.x0 = fPt.x; sc.y0 = fPt.y; sc.t = 0f;
            sc.dur = fastSpeed ? 0.46f : 0.72f;
            sc.col = ev.color;
            sc.caption = tgt.isEmpty() || ev.fromSeat == ev.toSeat
                ? who + " ·【" + ev.card.def.name + "】"
                : who + " → " + tgt + " ·【" + ev.card.def.name + "】";
            showcase = sc;
        }

        switch (ev.type) {
            case FLY_CARD:
                flying.add(new FlyingCard(fPt.x, fPt.y, ev.toSeat < 0 ? midX : tPt.x, ev.toSeat < 0 ? midY : tPt.y, 0.28f, ev.card, (rng.nextFloat() - 0.5f) * 16f));
                audio.card();
                fxBeat = fastSpeed ? 0.06f : 0.10f;
                break;
            case LASER_BEAM:
                beams.add(new BeamFx(fPt.x, fPt.y, tPt.x, tPt.y, 12f * dp, 0.36f, ev.color, 0));
                burstSparks(tPt.x, tPt.y, ev.color, 16, 1.15f);
                hitstop = Math.max(hitstop, 0.042f);
                shakePow = Math.max(shakePow, 8.5f * dp);
                audio.laser(); haptics.heavy();
                fxBeat = fastSpeed ? 0.22f : 0.36f;
                break;
            case DODGE_WARP:
                if (ev.toSeat >= 0) engine.players[ev.toSeat].dodgeShift = 1f;
                waves.add(new WaveFx(tPt.x, tPt.y, 12f * dp, 66f * dp, 0.38f, CYAN, true));
                stamps.add(new StampFx(tPt.x, tPt.y, ev.label, CYAN, 0.65f, -0.08f));
                audio.shield(); haptics.tap();
                fxBeat = fastSpeed ? 0.18f : 0.28f;
                break;
            case SHIELD_HEX:
                if (ev.toSeat >= 0) engine.players[ev.toSeat].shieldGlow = 1f;
                waves.add(new WaveFx(tPt.x, tPt.y, 18f * dp, 84f * dp, 0.45f, CYAN, true));
                stamps.add(new StampFx(tPt.x, tPt.y, ev.label, CYAN, 0.78f, 0f));
                burstSparks(tPt.x, tPt.y, CYAN, 14, 1.0f);
                audio.shield(); haptics.pop();
                fxBeat = fastSpeed ? 0.20f : 0.34f;
                break;
            case FIRE_CORONA:
                beams.add(new BeamFx(fPt.x, fPt.y, tPt.x, tPt.y, 15f * dp, 0.42f, 0xFFE07638, 3));
                waves.add(new WaveFx(tPt.x, tPt.y, 10f * dp, 90f * dp, 0.42f, 0xFFD96A34, false));
                burstSparks(tPt.x, tPt.y, 0xFFFFB25E, 22, 1.3f);
                shakePow = Math.max(shakePow, 11f * dp);
                audio.bomb(); haptics.heavy();
                fxBeat = fastSpeed ? 0.24f : 0.40f;
                break;
            case METEOR_RAIN:
                for (int i = 0; i < 14; i++) {
                    MeteorFx m = new MeteorFx();
                    m.x = getWidth() * (0.2f + rng.nextFloat() * 0.9f);
                    m.y = -20f * dp - rng.nextFloat() * 90f * dp;
                    m.vx = -(380f + rng.nextFloat() * 240f) * dp;
                    m.vy = (280f + rng.nextFloat() * 190f) * dp;
                    m.len = (46f + rng.nextFloat() * 44f) * dp;
                    m.life = 0.52f + rng.nextFloat() * 0.25f;
                    m.maxLife = m.life;
                    m.col = i % 2 == 0 ? 0xFFFFC168 : 0xFFD95843;
                    meteors.add(m);
                }
                stamps.add(new StampFx(midX, midY - 10f * dp, ev.label, CORAL, 0.85f, -0.06f));
                shakePow = Math.max(shakePow, 10f * dp);
                audio.rocket(); haptics.stamp();
                fxBeat = fastSpeed ? 0.28f : 0.46f;
                break;
            case GRAVITY_WAVE:
                waves.add(new WaveFx(fPt.x, fPt.y, 20f * dp, getWidth() * 0.7f, 0.56f, CORAL, false));
                waves.add(new WaveFx(fPt.x, fPt.y, 8f * dp, getWidth() * 0.55f, 0.44f, BRASS, false));
                stamps.add(new StampFx(midX, midY - 10f * dp, ev.label, CORAL, 0.85f, 0.05f));
                shakePow = Math.max(shakePow, 12f * dp);
                audio.bomb(); haptics.stamp();
                fxBeat = fastSpeed ? 0.28f : 0.46f;
                break;
            case TETHER_PULL:
                beams.add(new BeamFx(fPt.x, fPt.y, ev.toSeat < 0 ? midX : tPt.x, ev.toSeat < 0 ? midY : tPt.y, 8f * dp, 0.38f, CYAN, 1));
                flying.add(new FlyingCard(fPt.x, fPt.y, ev.toSeat < 0 ? midX : tPt.x, ev.toSeat < 0 ? midY : tPt.y, 0.34f, ev.card, 12f));
                audio.card(); haptics.tap();
                fxBeat = fastSpeed ? 0.16f : 0.28f;
                break;
            case DUEL_CLASH:
                float cx = (fPt.x + tPt.x) / 2f, cy = (fPt.y + tPt.y) / 2f;
                beams.add(new BeamFx(fPt.x, fPt.y, cx, cy, 12f * dp, 0.38f, CORAL, 2));
                beams.add(new BeamFx(tPt.x, tPt.y, cx, cy, 12f * dp, 0.38f, CYAN, 2));
                burstSparks(cx, cy, 0xFFFAD17A, 22, 1.3f);
                stamps.add(new StampFx(cx, cy, ev.label, BRASS, 0.72f, 0f));
                audio.slash(); haptics.heavy();
                fxBeat = fastSpeed ? 0.22f : 0.38f;
                break;
            case OVERLOAD_AURA:
                waves.add(new WaveFx(fPt.x, fPt.y, 16f * dp, 96f * dp, 0.48f, BRASS, false));
                burstSparks(fPt.x, fPt.y, 0xFFF7D16A, 18, 1.0f);
                stamps.add(new StampFx(fPt.x, fPt.y, ev.label, BRASS, 0.76f, 0f));
                audio.orb(); haptics.heavy();
                fxBeat = fastSpeed ? 0.20f : 0.34f;
                break;
            case SWAP_PORTAL:
                waves.add(new WaveFx(fPt.x, fPt.y, 10f * dp, 72f * dp, 0.46f, CYAN, false));
                waves.add(new WaveFx(tPt.x, tPt.y, 10f * dp, 72f * dp, 0.46f, BRASS, false));
                flying.add(new FlyingCard(fPt.x, fPt.y, tPt.x, tPt.y, 0.36f, ev.card, -14f));
                flying.add(new FlyingCard(tPt.x, tPt.y, fPt.x, fPt.y, 0.36f, null, 14f));
                audio.shield(); haptics.pop();
                fxBeat = fastSpeed ? 0.24f : 0.40f;
                break;
            case HEAL_BLOOM:
                PointF hp = ev.toSeat < 0 ? new PointF(midX, midY) : tPt;
                if (ev.toSeat >= 0) engine.players[ev.toSeat].healGlow = 1f;
                waves.add(new WaveFx(hp.x, hp.y, 12f * dp, 84f * dp, 0.50f, EMERALD, false));
                burstSparks(hp.x, hp.y, EMERALD, 12, 0.75f);
                stamps.add(new StampFx(hp.x, hp.y, ev.label.isEmpty() ? "+1" : ev.label, EMERALD, 0.72f, 0f));
                audio.heal(); haptics.pop();
                fxBeat = fastSpeed ? 0.16f : 0.26f;
                break;
            case HURT_FLASH:
                if (ev.toSeat >= 0) { engine.players[ev.toSeat].shakeT = 1f; engine.players[ev.toSeat].flashT = 1f; }
                burstSparks(tPt.x, tPt.y, CORAL, 18, 1.1f);
                stamps.add(new StampFx(tPt.x, tPt.y - 16f * dp, ev.label, CORAL, 0.75f, 0f));
                hitstop = Math.max(hitstop, 0.045f);
                shakePow = Math.max(shakePow, 10.5f * dp);
                audio.hurt(); haptics.hurt();
                fxBeat = fastSpeed ? 0.20f : 0.34f;
                break;
            case STAMP_SLAM:
                PointF sp = ev.toSeat < 0 ? new PointF(midX, midY) : tPt;
                stamps.add(new StampFx(sp.x, sp.y, ev.label, ev.color, 0.76f, (rng.nextFloat() - 0.5f) * 0.16f));
                burstSparks(sp.x, sp.y, ev.color, 10, 0.9f);
                shakePow = Math.max(shakePow, 6.5f * dp);
                audio.stamp(); haptics.stamp();
                fxBeat = fastSpeed ? 0.16f : 0.28f;
                break;
            case DEATH_STAMP:
                waves.add(new WaveFx(tPt.x, tPt.y, 12f * dp, 128f * dp, 0.65f, CORAL, false));
                burstSparks(tPt.x, tPt.y, 0xFFFFB25E, 28, 1.5f);
                stamps.add(new StampFx(tPt.x, tPt.y, ev.label, CORAL, 1.35f, -0.15f));
                shakePow = Math.max(shakePow, 16f * dp);
                audio.bomb(); haptics.stamp();
                fxBeat = fastSpeed ? 0.35f : 0.56f;
                break;
            case SHUFFLE:
                stamps.add(new StampFx(midX, midY, "星仓重洗", BRASS, 0.9f, 0f));
                audio.card();
                fxBeat = 0.25f;
                break;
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
        shakePow = Math.max(0f, shakePow - rawDt * 42f * dp);
        float dt = rawDt;
        if (hitstop > 0f) { hitstop = Math.max(0f, hitstop - rawDt); dt = 0f; }

        drainEngineFx();
        if (fxBeat > 0f) fxBeat = Math.max(0f, fxBeat - rawDt);
        if (fxBeat <= 0f && !pacedQueue.isEmpty()) {
            playNextFx(pacedQueue.poll());
        }

        if (!engine.gameOver && pacedQueue.isEmpty() && fxBeat <= 0f) {
            if (engine.phase == CardEngine.Phase.AI_WAIT) {
                aiTimer -= dt;
                if (aiTimer <= 0f) {
                    engine.step();
                    drainEngineFx();
                    aiTimer = fastSpeed ? 0.36f : 0.65f;
                }
            } else if (engine.phase != CardEngine.Phase.PLAY && engine.phase != CardEngine.Phase.NEED_DODGE
                && engine.phase != CardEngine.Phase.NEED_SHA && engine.phase != CardEngine.Phase.NEED_PEACH) {
                engine.step();
                drainEngineFx();
            }
        } else if (engine.gameOver && !resultRecorded && pacedQueue.isEmpty()) {
            resultRecorded = true;
            PlayerState me = engine.players[0];
            boolean win = (engine.winningTeam == me.role)
                || (engine.winningTeam == CardTypes.Role.LORD && me.role == CardTypes.Role.LOYAL);
            prefs.recordCardResult(win, me.role.name());
            if (win) audio.win(); else audio.invalid();
        }

        for (PlayerState ps : engine.players) {
            ps.shakeT = Math.max(0f, ps.shakeT - rawDt * 3.8f);
            ps.flashT = Math.max(0f, ps.flashT - rawDt * 4.2f);
            ps.healGlow = Math.max(0f, ps.healGlow - rawDt * 2.1f);
            ps.shieldGlow = Math.max(0f, ps.shieldGlow - rawDt * 2.1f);
            ps.dodgeShift = Math.max(0f, ps.dodgeShift - rawDt * 3.2f);
            if (ps.bubbleTimer > 0f) ps.bubbleTimer = Math.max(0f, ps.bubbleTimer - rawDt);
        }
        if (showcase != null) {
            showcase.t += rawDt / showcase.dur;
            if (showcase.t >= 1f) showcase = null;
        }
        for (int i = flying.size() - 1; i >= 0; i--) if ((flying.get(i).t += rawDt / flying.get(i).dur) >= 1f) flying.remove(i);
        for (int i = beams.size() - 1; i >= 0; i--) if ((beams.get(i).life -= rawDt) <= 0f) beams.remove(i);
        for (int i = waves.size() - 1; i >= 0; i--) if ((waves.get(i).life -= rawDt) <= 0f) waves.remove(i);
        for (int i = stamps.size() - 1; i >= 0; i--) if ((stamps.get(i).life -= rawDt) <= 0f) stamps.remove(i);
        for (int i = meteors.size() - 1; i >= 0; i--) {
            MeteorFx m = meteors.get(i);
            m.life -= rawDt; m.x += m.vx * rawDt; m.y += m.vy * rawDt;
            if (m.life <= 0f) meteors.remove(i);
        }
        for (int i = sparks.size() - 1; i >= 0; i--) {
            Spark s = sparks.get(i);
            s.life -= rawDt; s.x += s.vx * rawDt; s.y += s.vy * rawDt; s.vx *= 0.96f; s.vy *= 0.96f;
            if (s.life <= 0f) sparks.remove(i);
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
            float lift = (c == selectedCard) ? 20f * dp : (isCardHighlighted(c) ? 7f * dp : 0f);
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
        c.drawColor(SKY_BG);
        c.drawBitmap(spaceBmp, null, new RectF(0, 0, w, h), spacePaint);

        // 闪烁星辰
        p.setStyle(Paint.Style.FILL);
        for (Star s : stars) {
            int al = (int) (95 + 135 * (0.5f + 0.5f * Math.sin(animTime * s.speed + s.phase)));
            p.setColor(UiUtil.withAlpha(s.col, al));
            c.drawCircle(s.x * w, s.y * h, s.r * dp * 0.55f, p);
        }
        // 右上柔和弯月行星
        float px = w * 0.87f, py = h * 0.16f, pr = Math.min(w, h) * 0.08f;
        p.setColor(0x28D19335);
        c.drawCircle(px, py, pr * 1.45f, p);
        p.setColor(0xFF2B435E);
        c.drawCircle(px, py, pr, p);
        p.setColor(0xFF3F6180);
        c.drawCircle(px - pr * 0.16f, py - pr * 0.14f, pr * 0.72f, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.6f * dp);
        p.setColor(0x55E8C884);
        c.save(); c.translate(px, py); c.rotate(-22f);
        c.drawOval(-pr * 1.55f, -pr * 0.36f, pr * 1.55f, pr * 0.36f, p);
        c.restore();

        float sx = shakePow > 0.2f ? (rng.nextFloat() * 2f - 1f) * shakePow : 0f;
        float sy = shakePow > 0.2f ? (rng.nextFloat() * 2f - 1f) * shakePow : 0f;
        c.save();
        c.translate(sx, sy);

        // 中央星盘轨道环
        float midX = w / 2f, midY = h * 0.43f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * dp);
        p.setColor(0x26D19335);
        c.drawCircle(midX, midY, Math.min(w, h) * 0.32f, p);
        p.setPathEffect(new DashPathEffect(new float[]{6f * dp, 8f * dp}, -animTime * 12f * dp));
        p.setColor(0x325FB8D4);
        c.drawCircle(midX, midY, Math.min(w, h) * 0.24f, p);
        p.setPathEffect(null);

        // 顶部快捷按钮
        drawDarkBtn(c, btnBack, "‹ 大厅", 0xFF1A283D, CARD_IVORY, dp, 11.5f * dp);
        drawDarkBtn(c, btnLog, showLog ? "收战报" : "战报", showLog ? BRASS : 0xFF1A283D, showLog ? 0xFF141B29 : CARD_IVORY, dp, 11f * dp);
        drawDarkBtn(c, btnSpeed, fastSpeed ? "1.5x" : "1x", fastSpeed ? BRASS : 0xFF1A283D, fastSpeed ? 0xFF141B29 : CARD_IVORY, dp, 11f * dp);
        drawDarkBtn(c, btnReset, "重开", 0xFF1A283D, CARD_IVORY, dp, 11f * dp);

        // 中央牌库
        RectF deckR = new RectF(midX - 118f * dp, midY - 38f * dp, midX - 66f * dp, midY + 38f * dp);
        UiUtil.drawPaperCard(c, deckR, 8f * dp, 0xFF1B2E48, BRASS, 2f * dp, 3.5f * dp, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFF3E2B8);
        p.setTypeface(UiUtil.serifBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(14f * dp);
        c.drawText("星仓", deckR.centerX(), deckR.centerY() - 2f * dp, p);
        p.setTypeface(UiUtil.sansBold());
        p.setTextSize(12f * dp);
        c.drawText(String.valueOf(engine.drawPile.size()), deckR.centerX(), deckR.centerY() + 17f * dp, p);

        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(UiUtil.sansBold());
        p.setColor(0xFFD5DCE6);
        p.setTextSize(11.5f * dp);
        c.drawText("第 " + engine.roundCount + " 轮 · 当前：" + engine.seatTag(engine.turnSeat), btnLog.right + 12f * dp, btnLog.centerY() + 4f * dp, p);

        // 四艘舰长铭牌 + 极简飞船模型
        for (int s = 0; s < 4; s++) drawSeat(c, engine.players[s], seatRects[s], s == engine.turnSeat, isTargetableNow(s), dp);

        // 目标虚线引导
        if (selectedCard != null && engine.phase == CardEngine.Phase.PLAY && engine.needsTarget(selectedCard)) {
            PointF from = seatCenter(0);
            for (int s = 1; s < 4; s++) {
                if (isTargetableNow(s)) {
                    PointF to = seatCenter(s);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(2.6f * dp);
                    p.setColor(BRASS);
                    p.setPathEffect(new DashPathEffect(new float[]{8f * dp, 6f * dp}, -animTime * 42f * dp));
                    c.drawLine(from.x, from.y - 24f * dp, to.x, to.y, p);
                    p.setPathEffect(null);
                }
            }
        }

        PlayerState me = engine.players[0];
        SkillDef activeSkill = findActiveSkill(me);
        if (activeSkill != null && me.alive && engine.phase == CardEngine.Phase.PLAY && engine.turnSeat == 0) {
            int bg = me.skillUsed ? 0xFF283549 : (skillMode ? CORAL : BRASS);
            int fg = me.skillUsed ? 0xFF9AA8BA : (skillMode ? CARD_IVORY : 0xFF141B29);
            UiUtil.drawButton(c, btnSkill, activeSkill.name + (me.skillUsed ? "·已用" : ""), bg, fg, 1.8f * dp, 2f * dp, skillMode ? 0.4f : 0f, p, 12f * dp);
        }

        layoutHandSlots();
        for (HandSlot hs : handSlots) if (hs.card != selectedCard) drawCardFace(c, hs.rect, hs.card, isCardHighlighted(hs.card), dp, 1f);
        for (HandSlot hs : handSlots) if (hs.card == selectedCard) drawCardFace(c, hs.rect, hs.card, true, dp, 1.06f);

        // 提示行
        String cap = "";
        if (engine.phase == CardEngine.Phase.NEED_DODGE || engine.phase == CardEngine.Phase.NEED_SHA || engine.phase == CardEngine.Phase.NEED_PEACH) cap = engine.respPrompt;
        else if (skillMode && activeSkill != null) cap = "【" + activeSkill.name + "】" + activeSkill.shortText;
        else if (selectedCard != null) cap = "【" + selectedCard.def.name + "】" + selectedCard.def.shortRule;
        else if (engine.phase == CardEngine.Phase.PLAY && engine.turnSeat == 0) cap = "你的回合：点选牌后点「出牌」或目标飞船；亦可上滑打出";
        if (!cap.isEmpty()) {
            p.setTextSize(11.5f * dp);
            float cy = seatRects[0].top - 16f * dp;
            float cw = Math.min(w * 0.56f, p.measureText(cap) + 30f * dp);
            RectF cr = new RectF(midX - Math.max(120f * dp, cw * 0.52f), cy - 14f * dp, midX + Math.max(120f * dp, cw * 0.52f), cy + 12f * dp);
            p.setStyle(Paint.Style.FILL); p.setColor(0xE8162338); c.drawRoundRect(cr, 8f * dp, 8f * dp, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.4f * dp); p.setColor(engine.respSeat == 0 ? CORAL : 0x88D19335); c.drawRoundRect(cr, 8f * dp, 8f * dp, p);
            p.setStyle(Paint.Style.FILL); p.setColor(engine.respSeat == 0 ? 0xFFFFB2A3 : CARD_IVORY);
            p.setTypeface(UiUtil.sansBold()); p.setTextAlign(Paint.Align.CENTER);
            c.drawText(cap, midX, cr.centerY() + 4f * dp, p);
        }

        if (engine.phase == CardEngine.Phase.NEED_DODGE || engine.phase == CardEngine.Phase.NEED_SHA || engine.phase == CardEngine.Phase.NEED_PEACH) {
            UiUtil.drawButton(c, btnPass, "放弃", CORAL, CARD_IVORY, 2f * dp, 2.5f * dp, 0f, p, 13f * dp);
            UiUtil.drawButton(c, btnEnd, "出所选", selectedCard != null ? EMERALD : 0xFF283549, selectedCard != null ? 0xFF0E1626 : 0xFF9AA8BA, 2f * dp, 2.5f * dp, 0f, p, 12.5f * dp);
        } else if (engine.phase == CardEngine.Phase.PLAY && engine.turnSeat == 0) {
            boolean okQ = selectedCard != null && !engine.needsTarget(selectedCard) && !skillMode;
            UiUtil.drawButton(c, btnPlay, "出牌", okQ ? CORAL : 0xFF283549, okQ ? CARD_IVORY : 0xFF9AA8BA, 2f * dp, 2.5f * dp, 0f, p, 13f * dp);
            UiUtil.drawButton(c, btnEnd, "结束回合", BRASS, 0xFF141B29, 2f * dp, 2.5f * dp, 0f, p, 12.5f * dp);
        }

        // 战报浮层（置于左侧铭牌右侧）
        if (showLog) {
            float ll = seatRects[3].right + 10f * dp;
            RectF lr = new RectF(ll, seatRects[2].bottom + 8f * dp, ll + 218f * dp, seatRects[2].bottom + 176f * dp);
            UiUtil.drawPaperCard(c, lr, 12f * dp, 0xF2152236, BRASS, 1.8f * dp, 3f * dp, p);
            p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(UiUtil.sansBold()); p.setTextSize(10.5f * dp); p.setColor(0xFFE4E9F0);
            int st = Math.max(0, engine.logs.size() - 7);
            float ly = lr.top + 20f * dp;
            for (int i = st; i < engine.logs.size(); i++) {
                String txt = engine.logs.get(i);
                if (txt.length() > 18) txt = txt.substring(0, 18) + "…";
                c.drawText("· " + txt, lr.left + 10f * dp, ly, p);
                ly += 21f * dp;
            }
        }

        // 中央卡牌出牌特写展示（让每一次出牌清清楚楚！）
        if (showcase != null) {
            float tt = UiUtil.clamp01(showcase.t);
            float cx = midX + 36f * dp, cy = midY;
            float x = tt < 0.25f ? showcase.x0 + (cx - showcase.x0) * UiUtil.easeOutCubic(tt / 0.25f) : cx;
            float y = tt < 0.25f ? showcase.y0 + (cy - showcase.y0) * UiUtil.easeOutCubic(tt / 0.25f) : cy;
            float sc = tt < 0.25f ? 0.65f + 0.56f * UiUtil.easeOutBack(tt / 0.25f) : (tt > 0.78f ? 1.15f - (tt - 0.78f) * 0.9f : 1.15f);
            float al = tt > 0.78f ? 1f - (tt - 0.78f) / 0.22f : 1f;
            c.save();
            c.translate(x, y);
            c.scale(sc, sc);
            p.setStyle(Paint.Style.FILL);
            p.setColor(UiUtil.withAlpha(showcase.col, (int) (75 * al)));
            c.drawRoundRect(-40f * dp, -54f * dp, 40f * dp, 54f * dp, 12f * dp, 12f * dp, p);
            drawCardFace(c, new RectF(-34f * dp, -48f * dp, 34f * dp, 48f * dp), showcase.card, true, dp, 1.0f);
            c.restore();

            p.setTextSize(12f * dp);
            float bwCap = p.measureText(showcase.caption) + 22f * dp;
            RectF capR = new RectF(cx - bwCap / 2f, cy + 58f * dp, cx + bwCap / 2f, cy + 82f * dp);
            p.setStyle(Paint.Style.FILL);
            p.setColor(UiUtil.withAlpha(0xFF101929, (int) (220 * al)));
            c.drawRoundRect(capR, 8f * dp, 8f * dp, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.4f * dp);
            p.setColor(UiUtil.withAlpha(BRASS, (int) (210 * al)));
            c.drawRoundRect(capR, 8f * dp, 8f * dp, p);
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(UiUtil.sansBold());
            p.setColor(UiUtil.withAlpha(0xFFFFE5AE, (int) (255 * al)));
            c.drawText(showcase.caption, cx, capR.centerY() + 4f * dp, p);
        }

        // 飞牌
        for (FlyingCard f : flying) {
            float e = UiUtil.easeOutCubic(Math.min(1f, f.t));
            float x = f.x0 + (f.x1 - f.x0) * e;
            float y = f.y0 + (f.y1 - f.y0) * e - (float) Math.sin(e * Math.PI) * 18f * dp;
            c.save(); c.translate(x, y); c.rotate(f.rot0 * (1f - e));
            if (f.card != null) drawCardFace(c, new RectF(-24f * dp, -34f * dp, 24f * dp, 34f * dp), f.card, false, dp, 0.8f);
            else UiUtil.drawPaperCard(c, new RectF(-22f * dp, -32f * dp, 22f * dp, 32f * dp), 6f * dp, 0xFF1B2E48, BRASS, 1.6f * dp, 2f * dp, p);
            c.restore();
        }

        // 激光束 / 火环 / 牵引光束 / 对撞
        for (BeamFx b : beams) {
            float a = UiUtil.clamp01(b.life / b.maxLife);
            float mx = (b.x1 + b.x2) / 2f + (b.kind == 1 ? 16f * dp : 0f);
            float my = (b.y1 + b.y2) / 2f - (b.kind == 1 ? 26f * dp : 0f);
            Path bp = new Path(); bp.moveTo(b.x1, b.y1); bp.quadTo(mx, my, b.x2, b.y2);
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(b.width * 1.6f * a); p.setColor(UiUtil.withAlpha(b.col, (int) (130 * a))); c.drawPath(bp, p);
            p.setStrokeWidth(b.width * 0.65f * a); p.setColor(UiUtil.withAlpha(0xFFFFF8E6, (int) (245 * a))); c.drawPath(bp, p);
        }

        // 流星雨
        for (MeteorFx m : meteors) {
            float a = UiUtil.clamp01(m.life / m.maxLife);
            float mag = (float) Math.hypot(m.vx, m.vy);
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(4.5f * dp * a); p.setColor(UiUtil.withAlpha(m.col, (int) (235 * a)));
            c.drawLine(m.x, m.y, m.x - m.vx / mag * m.len, m.y - m.vy / mag * m.len, p);
            p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(0xFFFFF8E6, (int) (255 * a)));
            c.drawCircle(m.x, m.y, 4f * dp * a, p);
        }

        // 扩散波纹 & 六边形护盾阵
        for (WaveFx wv : waves) {
            float t0 = 1f - UiUtil.clamp01(wv.life / wv.maxLife);
            float rad = wv.r0 + (wv.r1 - wv.r0) * UiUtil.easeOutCubic(t0);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((1f - t0) * 5.2f * dp);
            p.setColor(UiUtil.withAlpha(wv.col, (int) ((1f - t0) * 230)));
            if (wv.hex) {
                Path hp = new Path();
                for (int i = 0; i < 6; i++) {
                    double ang = Math.toRadians(60 * i + t0 * 35);
                    float hx = wv.x + (float) Math.cos(ang) * rad, hy = wv.y + (float) Math.sin(ang) * rad;
                    if (i == 0) hp.moveTo(hx, hy); else hp.lineTo(hx, hy);
                }
                hp.close(); c.drawPath(hp, p);
            } else {
                c.drawCircle(wv.x, wv.y, rad, p);
            }
        }

        // 火花粒子
        p.setStyle(Paint.Style.FILL);
        for (Spark sp : sparks) {
            float a = UiUtil.clamp01(sp.life / sp.maxLife);
            p.setColor(UiUtil.withAlpha(sp.col, (int) (250 * a)));
            c.drawCircle(sp.x, sp.y, sp.sz * a, p);
        }

        // 重印标牌
        for (StampFx s : stamps) {
            float t0 = 1f - UiUtil.clamp01(s.life / s.maxLife);
            float sc = t0 < 0.16f ? 1.9f - (t0 / 0.16f) * 0.95f : (t0 < 0.28f ? 0.95f + (t0 - 0.16f) / 0.12f * 0.08f : 1.03f);
            float alpha = t0 > 0.72f ? 1f - (t0 - 0.72f) / 0.28f : 1f;
            c.save(); c.translate(s.x, s.y); c.rotate((float) Math.toDegrees(s.rot)); c.scale(sc, sc);
            float tw = Math.max(68f * dp, s.text.length() * 19f * dp + 24f * dp);
            RectF sr = new RectF(-tw / 2f, -19f * dp, tw / 2f, 19f * dp);
            p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(0xFF101929, (int) (220 * alpha))); c.drawRoundRect(sr, 9f * dp, 9f * dp, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.8f * dp); p.setColor(UiUtil.withAlpha(s.col, (int) (255 * alpha))); c.drawRoundRect(sr, 9f * dp, 9f * dp, p);
            p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(0xFFFFF4DE, (int) (255 * alpha)));
            p.setTypeface(UiUtil.serifBold()); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(17.5f * dp);
            c.drawText(s.text, 0, 6f * dp, p);
            c.restore();
        }

        // 濒毁红晕
        if (me.alive && me.hp <= 1 && !engine.gameOver) {
            int al = (int) (45 + 38 * (0.5f + 0.5f * Math.sin(animTime * 6.5f)));
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(18f * dp);
            p.setColor(UiUtil.withAlpha(CORAL, al)); c.drawRect(0, 0, w, h, p);
        }

        c.restore();

        if (engine.gameOver && pacedQueue.isEmpty()) {
            c.drawColor(0x990A101B);
            UiUtil.drawPaperCard(c, modalRect, 20f * dp, CARD_IVORY, BRASS, 2.8f * dp, 6f * dp, p);
            UiUtil.drawSeal(c, modalRect.centerX(), modalRect.top + 42f * dp, 48f * dp, "终", engine.winningTeam.color, true, p);
            p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(UiUtil.serifBold()); p.setColor(0xFF1A2233); p.setTextSize(22f * dp);
            c.drawText(engine.winnerText, modalRect.centerX(), modalRect.top + 96f * dp, p);
            p.setTypeface(UiUtil.sansBold()); p.setColor(0xFF566073); p.setTextSize(12.5f * dp);
            c.drawText("你的身份：" + me.role.label + " · 舰长：" + me.general.name + "（" + me.general.shipClass + "）", modalRect.centerX(), modalRect.top + 124f * dp, p);
            String all = "";
            for (int i = 0; i < 4; i++) { if (i > 0) all += "  "; all += engine.players[i].general.name + "(" + engine.players[i].role.seal + ")"; }
            c.drawText(all, modalRect.centerX(), modalRect.top + 146f * dp, p);
            UiUtil.drawButton(c, modalRetry, "再来一航", CORAL, CARD_IVORY, 2f * dp, 3f * dp, 0f, p, 14f * dp);
            UiUtil.drawButton(c, modalHome, "返回大厅", 0xFFE5DECF, 0xFF1A2233, 2f * dp, 3f * dp, 0f, p, 14f * dp);
        }
    }

    private void drawDarkBtn(Canvas c, RectF r, String txt, int bg, int fg, float dp, float tsz) {
        p.setStyle(Paint.Style.FILL); p.setColor(bg); c.drawRoundRect(r, 9f * dp, 9f * dp, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.6f * dp); p.setColor(0xAAD19335);
        c.drawRoundRect(r, 9f * dp, 9f * dp, p);
        p.setStyle(Paint.Style.FILL); p.setColor(fg);
        p.setTypeface(UiUtil.sansBold()); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(tsz);
        Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText(txt, r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2f, p);
    }

    /** 简约几何飞船模型（10 款可辨识轮廓，干净轻巧） */
    private void drawShipIcon(Canvas c, float cx, float cy, float sz, String shape, int col, float dp) {
        c.save(); c.translate(cx, cy);
        // 微弱尾焰
        p.setStyle(Paint.Style.FILL); p.setColor(0x88F7CA74);
        c.drawCircle(-sz * 0.44f, 0, sz * 0.14f, p);
        Path hull = new Path();
        if ("striker".equals(shape) || "interceptor".equals(shape)) {
            hull.moveTo(sz * 0.48f, 0); hull.lineTo(-sz * 0.28f, -sz * 0.36f);
            hull.lineTo(-sz * 0.12f, 0); hull.lineTo(-sz * 0.28f, sz * 0.36f); hull.close();
        } else if ("dread".equals(shape) || "tender".equals(shape)) {
            hull.addRoundRect(-sz * 0.38f, -sz * 0.28f, sz * 0.40f, sz * 0.28f, sz * 0.10f, sz * 0.10f, Path.Direction.CW);
        } else if ("corona".equals(shape)) {
            hull.addCircle(0, 0, sz * 0.26f, Path.Direction.CW);
        } else {
            hull.moveTo(sz * 0.46f, 0); hull.lineTo(sz * 0.08f, -sz * 0.26f);
            hull.lineTo(-sz * 0.38f, -sz * 0.22f); hull.lineTo(-sz * 0.30f, 0);
            hull.lineTo(-sz * 0.38f, sz * 0.22f); hull.lineTo(sz * 0.08f, sz * 0.26f); hull.close();
        }
        p.setColor(col); c.drawPath(hull, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.4f * dp); p.setColor(CARD_IVORY); c.drawPath(hull, p);
        // 驾驶舱/星核小窗
        p.setStyle(Paint.Style.FILL); p.setColor(CARD_IVORY);
        c.drawCircle(sz * 0.08f, 0, sz * 0.10f, p);
        c.restore();
    }

    private void drawSeat(Canvas c, PlayerState ps, RectF r, boolean isTurn, boolean isTargetable, float dp) {
        float sx = ps.shakeT > 0f ? (float) Math.sin(ps.shakeT * 36f) * 6f * dp * ps.shakeT : 0f;
        float dx = ps.dodgeShift > 0f ? (float) Math.sin(ps.dodgeShift * Math.PI) * 14f * dp : 0f;
        c.save(); c.translate(sx + dx, 0f);

        int border = isTargetable ? CORAL : (isTurn ? BRASS : 0x88687A96);
        int bg = ps.alive ? 0xE618263C : 0xBB141B29;
        p.setStyle(Paint.Style.FILL); p.setColor(bg); c.drawRoundRect(r, 14f * dp, 14f * dp, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((isTargetable || isTurn ? 3f : 1.8f) * dp);
        p.setColor(border); c.drawRoundRect(r, 14f * dp, 14f * dp, p);

        if (ps.healGlow > 0.05f) {
            p.setStrokeWidth(5f * dp * ps.healGlow); p.setColor(UiUtil.withAlpha(EMERALD, (int) (190 * ps.healGlow)));
            c.drawRoundRect(r.left - 3f * dp, r.top - 3f * dp, r.right + 3f * dp, r.bottom + 3f * dp, 16f * dp, 16f * dp, p);
        }
        if (ps.shieldGlow > 0.05f) {
            p.setStrokeWidth(5f * dp * ps.shieldGlow); p.setColor(UiUtil.withAlpha(CYAN, (int) (190 * ps.shieldGlow)));
            c.drawRoundRect(r.left - 3f * dp, r.top - 3f * dp, r.right + 3f * dp, r.bottom + 3f * dp, 16f * dp, 16f * dp, p);
        }
        if (ps.flashT > 0.05f) {
            p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(CORAL, (int) (125 * ps.flashT)));
            c.drawRoundRect(r, 14f * dp, 14f * dp, p);
        }

        // 简约飞船图标
        float shipSz = Math.min(34f * dp, r.height() * 0.44f);
        drawShipIcon(c, r.left + shipSz / 2f + 10f * dp, r.top + shipSz / 2f + 10f * dp, shipSz, ps.general.shipShape, ps.general.accentColor, dp);

        float tx = r.left + shipSz + 18f * dp;
        p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(UiUtil.serifBold()); p.setColor(ps.alive ? CARD_IVORY : 0xFF7B8799); p.setTextSize(15f * dp);
        c.drawText(ps.general.name, tx, r.top + 25f * dp, p);

        boolean showRole = ps.isHuman || ps.revealedRole || !ps.alive;
        p.setTypeface(UiUtil.sansBold()); p.setColor(showRole ? ps.role.color : 0xFF93A3B8); p.setTextSize(10.5f * dp);
        c.drawText((showRole ? ps.role.label : "暗置") + " · 牌 " + ps.hand.size(), tx, r.top + 41f * dp, p);

        float hpY = r.top + 56f * dp;
        for (int i = 0; i < ps.maxHp; i++) {
            float hx = r.left + 14f * dp + i * 14f * dp;
            p.setStyle(Paint.Style.FILL);
            p.setColor(i < ps.hp ? (ps.hp == 1 ? CORAL : EMERALD) : 0x33F5EFE2);
            c.drawCircle(hx, hpY, 4.6f * dp, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.2f * dp); p.setColor(0xBBF5EFE2);
            c.drawCircle(hx, hpY, 4.6f * dp, p);
        }

        String eq = "";
        if (ps.weapon != null) eq += ps.weapon.def.seal + " ";
        if (ps.armor != null) eq += ps.armor.def.seal + " ";
        if (ps.horsePlus != null) eq += "+1 ";
        if (ps.horseMinus != null) eq += "-1 ";
        if (!ps.judges.isEmpty()) eq += "锚 ";
        if (!eq.isEmpty() && r.height() >= 82f * dp) {
            p.setStyle(Paint.Style.FILL); p.setColor(0xFF9ED4E6); p.setTextSize(10.5f * dp);
            c.drawText("装：" + eq.trim(), r.left + 12f * dp, r.bottom - 10f * dp, p);
        }
        if (!ps.alive) {
            c.save(); c.translate(r.centerX(), r.centerY()); c.rotate(-14f);
            UiUtil.drawSeal(c, 0, 0, 40f * dp, "毁", CORAL, false, p);
            c.restore();
        }
        if (ps.bubbleTimer > 0f && !ps.bubbleText.isEmpty() && ps.alive) {
            float bx = r.centerX(), by = ps.seat == 2 ? r.bottom + 14f * dp : r.top - 14f * dp;
            p.setTextSize(10.5f * dp); float bw2 = p.measureText(ps.bubbleText) + 18f * dp;
            RectF br = new RectF(bx - bw2 / 2f, by - 11f * dp, bx + bw2 / 2f, by + 11f * dp);
            p.setStyle(Paint.Style.FILL); p.setColor(0xF5F5EFE2); c.drawRoundRect(br, 6f * dp, 6f * dp, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.2f * dp); p.setColor(0xFF1A2233); c.drawRoundRect(br, 6f * dp, 6f * dp, p);
            p.setStyle(Paint.Style.FILL); p.setColor(0xFF1A2233); p.setTextAlign(Paint.Align.CENTER);
            c.drawText(ps.bubbleText, bx, by + 4f * dp, p);
        }
        c.restore();
    }

    private void drawCardFace(Canvas c, RectF r, CardInst card, boolean highlight, float dp, float textScale) {
        UiUtil.drawPaperCard(c, r, 9f * dp, CARD_IVORY, highlight ? BRASS : 0xFF202A3A,
            (highlight ? 2.8f : 1.8f) * dp, 3f * dp, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.0f * dp); p.setColor(UiUtil.withAlpha(card.def.color, 120));
        c.drawRoundRect(r.left + 4f * dp, r.top + 4f * dp, r.right - 4f * dp, r.bottom - 4f * dp, 6f * dp, 6f * dp, p);
        p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(UiUtil.sansBold()); p.setColor(card.suit.color); p.setTextSize(10.5f * dp * textScale);
        c.drawText(card.suit.glyph + card.rankLabel(), r.left + 6f * dp, r.top + 15f * dp, p);
        p.setTextAlign(Paint.Align.CENTER); p.setTypeface(UiUtil.serifBold()); p.setColor(card.def.color);
        String nm = card.def.name;
        p.setTextSize((nm.length() <= 2 ? 19f : 12.5f) * dp * textScale);
        c.drawText(nm, r.centerX(), r.centerY() + 2f * dp, p);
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
            if ("zhouning".equals(gid)) return seat != 0 && selectedCard != null;
            if ("xingzhuo".equals(gid)) return seat != 0 && selectedCard != null && !selectedCard.suit.isBlack && engine.distance(0, seat) <= 2;
            if ("suwen".equals(gid)) return selectedCard != null && !selectedCard.suit.isBlack && engine.players[seat].hp < engine.players[seat].maxHp;
            return false;
        }
        return selectedCard != null && engine.isValidTarget(me, selectedCard, seat);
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
        if (e.getAction() == MotionEvent.ACTION_DOWN) { downY = y; return true; }
        if (e.getAction() != MotionEvent.ACTION_UP) return true;

        if (btnBack.contains(x, y)) { audio.select(); haptics.tap(); onBack.run(); return true; }
        if (btnReset.contains(x, y)) { audio.select(); haptics.tap(); startNewMatch(); return true; }
        if (btnSpeed.contains(x, y)) { fastSpeed = !fastSpeed; audio.select(); haptics.tap(); return true; }
        if (btnLog.contains(x, y)) { showLog = !showLog; audio.select(); haptics.tap(); return true; }

        if (engine.phase == CardEngine.Phase.NEED_DODGE || engine.phase == CardEngine.Phase.NEED_SHA || engine.phase == CardEngine.Phase.NEED_PEACH) {
            if (btnPass.contains(x, y)) { audio.select(); selectedCard = null; engine.humanRespond(null); drainEngineFx(); return true; }
            if (btnEnd.contains(x, y) && selectedCard != null) { CardInst c = selectedCard; selectedCard = null; engine.humanRespond(c); drainEngineFx(); return true; }
            CardInst hit = hitHand(x, y);
            if (hit != null && isCardHighlighted(hit)) {
                if (selectedCard == hit || (downY - y) > 32f * dp()) { selectedCard = null; engine.humanRespond(hit); drainEngineFx(); }
                else { selectedCard = hit; audio.select(); haptics.tap(); }
            }
            return true;
        }

        if (engine.phase != CardEngine.Phase.PLAY || engine.turnSeat != 0) return true;
        if (btnEnd.contains(x, y)) {
            audio.select(); haptics.tap(); selectedCard = null; skillMode = false;
            engine.humanEndPlay(); drainEngineFx(); aiTimer = 0.65f; return true;
        }
        SkillDef act = findActiveSkill(engine.players[0]);
        if (act != null && btnSkill.contains(x, y) && !engine.players[0].skillUsed) {
            if ("jiangheng".equals(engine.players[0].general.id)) {
                engine.tryHumanSkill(0, null); drainEngineFx(); selectedCard = null; skillMode = false;
            } else { skillMode = !skillMode; audio.select(); haptics.tap(); }
            return true;
        }
        if (btnPlay.contains(x, y) && selectedCard != null && !engine.needsTarget(selectedCard) && !skillMode) {
            if (engine.humanPlayCard(selectedCard, -1)) { selectedCard = null; drainEngineFx(); }
            else { audio.invalid(); haptics.invalid(); }
            return true;
        }
        for (int s = 0; s < 4; s++) {
            if (seatRects[s].contains(x, y)) {
                if (skillMode && selectedCard != null) {
                    if (engine.tryHumanSkill(s, selectedCard)) { selectedCard = null; skillMode = false; drainEngineFx(); }
                    else { audio.invalid(); haptics.invalid(); }
                    return true;
                }
                if (selectedCard != null && engine.isValidTarget(engine.players[0], selectedCard, s)) {
                    CardInst c = selectedCard; selectedCard = null;
                    engine.humanPlayCard(c, s); drainEngineFx(); return true;
                }
            }
        }
        CardInst hit = hitHand(x, y);
        if (hit != null) {
            if ((hit == selectedCard || (downY - y) > 36f * dp()) && !engine.needsTarget(hit) && !skillMode) {
                if (engine.humanPlayCard(hit, -1)) { selectedCard = null; drainEngineFx(); }
                else { audio.invalid(); haptics.invalid(); }
            } else { selectedCard = (selectedCard == hit ? null : hit); audio.select(); haptics.tap(); }
        } else selectedCard = null;
        return true;
    }

    private CardInst hitHand(float x, float y) {
        for (int i = handSlots.size() - 1; i >= 0; i--) {
            if (handSlots.get(i).rect.contains(x, y)) return handSlots.get(i).card;
        }
        return null;
    }
}
