package com.yulemokuai.game;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;

import com.yulemokuai.game.CardTypes.CardInst;
import com.yulemokuai.game.CardTypes.CardKind;
import com.yulemokuai.game.CardTypes.FxEvent;
import com.yulemokuai.game.CardTypes.PlayerState;
import com.yulemokuai.game.CardTypes.SkillDef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 星海四舰 —— 原生安卓横屏复古星图策略卡牌渲染、动态立体飞船骨骼与多阶段特殊卡牌特效引擎。
 */
public class CardGameView extends View implements Choreographer.FrameCallback {
    private static final class Star {
        float x, y, r, phase, speed;
        boolean cross;
        int col;
    }

    /** 单艘动态飞船的物理姿态、转向、后坐力、受击击退、闪避残影与战损状态 */
    private static final class ShipRig {
        float baseAngle;       // 默认星阵朝向（弧度）
        float curAngle;        // 当前实时朝向（弧度）
        float targetAngle;     // 目标瞄准朝向
        float aimHold;         // 瞄准维持倒计时
        float ox, oy;          // 物理位移偏移（击退/后坐力/闪避）
        float vx, vy;          // 弹簧回位速度
        float tilt, tiltVel;   // 受击偏斜角与角速度
        float hitFlash;        // 受击白炽闪帧强度 [0..1]
        float fireGlow;        // 开火炮口余辉
        float smokeTimer;      // 低耐久战损烟尘计时
        float destroyT;        // 坠毁解体进度 [0..1]
        boolean destroying;
        final List<float[]> ghosts = new ArrayList<>(); // 闪避残影 [x, y, ang, alpha]
    }

    private static final class ShowcaseFx {
        CardInst card;
        String caption;
        float x0, y0, t, dur;
        int col;
    }

    private static final class SplitCardFx {
        CardInst card;
        float x, y, life, maxLife;
    }

    private static final class AnchorDropFx {
        float x, y, life, maxLife;
    }

    private static final class RadarRaidFx {
        float cx, cy, maxR, life, maxLife;
        final float[] squadX = new float[3], squadY = new float[3], squadVx = new float[3], squadVy = new float[3];
    }

    private static final class GardenArrayFx {
        float cx, cy, life, maxLife;
    }

    private static final class ScanRingFx {
        float x, y, life, maxLife;
    }

    private static final class DelayedBlast {
        float x, y, delay, r;
        int col;
        boolean big;
        DelayedBlast(float x, float y, float delay, float r, int col, boolean big) {
            this.x = x; this.y = y; this.delay = delay; this.r = r; this.col = col; this.big = big;
        }
    }

    private static final class FloatNumFx {
        float x, y, vx, vy, life, maxLife;
        String text;
        int col;
        FloatNumFx(float x, float y, float vx, float vy, String text, int col, float maxLife) {
            this.x = x; this.y = y; this.vx = vx; this.vy = vy; this.text = text; this.col = col;
            this.life = maxLife; this.maxLife = maxLife;
        }
    }

    private static final class BeamFx {
        float x1, y1, x2, y2, life, maxLife, width;
        int col;
        int kind; // 0=主炮 1=牵引 2=对射 3=烈焰 4=蓄能重炮 5=反制射线 6=重炮双联
        BeamFx(float x1, float y1, float x2, float y2, float width, float maxLife, int col, int kind) {
            this.x1 = x1; this.y1 = y1; this.x2 = x2; this.y2 = y2;
            this.width = width; this.life = maxLife; this.maxLife = maxLife; this.col = col; this.kind = kind;
        }
    }

    private static final class MissileFx {
        float x0, y0, cx, cy, x1, y1, t, dur, hoverT;
        int col;
        final List<PointF> trail = new ArrayList<>();
        MissileFx(float x0, float y0, float cx, float cy, float x1, float y1, float dur, int col) {
            this.x0 = x0; this.y0 = y0; this.cx = cx; this.cy = cy;
            this.x1 = x1; this.y1 = y1; this.dur = dur; this.col = col;
            this.hoverT = 0.08f;
        }
    }

    private static final class ArcFx {
        final float[] xs, ys;
        float life, maxLife;
        int col;
        ArcFx(float[] xs, float[] ys, int col, float maxLife) {
            this.xs = xs; this.ys = ys; this.col = col; this.life = maxLife; this.maxLife = maxLife;
        }
    }

    private static final class FlashFx {
        float x, y, r, life, maxLife;
        int col;
        FlashFx(float x, float y, float r, float maxLife, int col) {
            this.x = x; this.y = y; this.r = r; this.life = maxLife; this.maxLife = maxLife; this.col = col;
        }
    }

    private static final class MeteorFx {
        float x, y, vx, vy, len, w, life, maxLife;
        int col;
    }

    private static final class WaveFx {
        float x, y, r0, r1, life, maxLife, aimAngle;
        int col;
        int mode; // 0=burst 1=hex 2=lock 3=portal 4=radar 5=shieldArc
        WaveFx(float x, float y, float r0, float r1, float maxLife, int col, int mode, float aimAngle) {
            this.x = x; this.y = y; this.r0 = r0; this.r1 = r1;
            this.life = maxLife; this.maxLife = maxLife; this.col = col; this.mode = mode; this.aimAngle = aimAngle;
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
        float x, y, vx, vy, sz, life, maxLife, rot, vrot;
        int col;
        int kind; // 0=spark 1=diamond 2=shard 3=smoke
        Spark(float x, float y, float vx, float vy, float sz, float maxLife, float rot, float vrot, int col, int kind) {
            this.x = x; this.y = y; this.vx = vx; this.vy = vy; this.sz = sz;
            this.life = maxLife; this.maxLife = maxLife; this.rot = rot; this.vrot = vrot; this.col = col; this.kind = kind;
        }
    }

    private static final class HandSlot {
        CardInst card;
        RectF rect = new RectF();
    }

    private static final int SKY_BG = 0xFF0B121F;
    private static final int CARD_IVORY = 0xFFF5EFE2;
    private static final int IVORY_DIM = 0xFFD8CFBD;
    private static final int BRASS = 0xFFD49A38;
    private static final int BRASS_SOFT = 0xFFE7C67D;
    private static final int CYAN = 0xFF56B0CC;
    private static final int EMERALD = 0xFF4AAD82;
    private static final int CORAL = 0xFFCF4E3D;
    private static final int AMBER = 0xFFE0873B;

    private final GamePrefs prefs;
    private final GameAudio audio;
    private final GameHaptics haptics;
    private final Runnable onBack;
    private final Random rng = new Random();

    private final Bitmap spaceBmp;
    private final Map<String, Bitmap> shipBmps = new HashMap<>();
    private final VfxRenderer vfxRenderer;
    private final VfxRenderer.CoordProvider vfxCoords = new VfxRenderer.CoordProvider() {
        @Override public PointF shipCenter(int seat) { return shipPos(seat); }
        @Override public float shipAngle(int seat) { return (seat >= 0 && seat < 4) ? rigs[seat].curAngle : 0f; }
        @Override public float shipSize(int seat) { return (seat >= 0 && seat < 4) ? shipSizes[seat] : 96f * dp(); }
    };
    private final Paint spacePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    private CardEngine engine;
    private final Star[] stars = new Star[60];
    private final RectF[] seatRects = {new RectF(), new RectF(), new RectF(), new RectF()};
    private final PointF[] shipAnchors = {new PointF(), new PointF(), new PointF(), new PointF()};
    private final float[] shipSizes = new float[4];
    private final ShipRig[] rigs = {new ShipRig(), new ShipRig(), new ShipRig(), new ShipRig()};

    private final List<HandSlot> handSlots = new ArrayList<>();
    private final List<FlyingCard> flying = new ArrayList<>();
    private final List<BeamFx> beams = new ArrayList<>();
    private final List<MissileFx> missiles = new ArrayList<>();
    private final List<ArcFx> arcs = new ArrayList<>();
    private final List<FlashFx> flashes = new ArrayList<>();
    private final List<WaveFx> waves = new ArrayList<>();
    private final List<MeteorFx> meteors = new ArrayList<>();
    private final List<StampFx> stamps = new ArrayList<>();
    private final List<Spark> sparks = new ArrayList<>();
    private final List<SplitCardFx> splitCards = new ArrayList<>();
    private final List<AnchorDropFx> anchorDrops = new ArrayList<>();
    private final List<RadarRaidFx> radarRaids = new ArrayList<>();
    private final List<GardenArrayFx> gardenArrays = new ArrayList<>();
    private final List<ScanRingFx> scanRings = new ArrayList<>();
    private final List<DelayedBlast> delayedBlasts = new ArrayList<>();
    private final List<FloatNumFx> floatNums = new ArrayList<>();
    private final Deque<FxEvent> pacedQueue = new ArrayDeque<>();
    private ShowcaseFx showcase = null;
    private float skyDim = 0f;

    private final RectF btnBack = new RectF();
    private final RectF btnLog = new RectF();
    private final RectF btnRules = new RectF();
    private final RectF btnReset = new RectF();
    private final RectF btnSpeed = new RectF();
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
    private boolean showRules = false;
    private boolean fastSpeed = false;
    private final float[] speeds = {1f, 1.5f, 2f, 3f};
    private int speedIndex;
    private float stalled, hintUntil;
    private String hint = "";
    private CardInst pressed;
    private int hover = -1;
    private boolean convert;
    private final RectF difficultyBtn = new RectF();
    private final String[] difficulties = {"休闲", "标准", "困难", "专家"};
    private final RectF convertBtn = new RectF();
    private boolean resultRecorded = false;
    private int inspectSeat = -1;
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
        spaceBmp = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.tex_deep_space);
        loadShipSprites(ctx);
        vfxRenderer = new VfxRenderer(ctx);
        for (int i = 0; i < stars.length; i++) {
            Star s = new Star();
            s.x = rng.nextFloat(); s.y = rng.nextFloat();
            s.r = 0.8f + rng.nextFloat() * 1.8f;
            s.phase = rng.nextFloat() * 6.28f;
            s.speed = 0.9f + rng.nextFloat() * 2.1f;
            s.cross = (i % 11 == 0);
            s.col = i % 5 == 0 ? 0xFFF2CF94 : (i % 3 == 0 ? 0xFFBDDAF0 : 0xFFF4EEE0);
            stars[i] = s;
        }
        setLayerType(LAYER_TYPE_HARDWARE, null);
        startNewMatch();
    }

    private void loadShipSprites(Context ctx) {
        String[] keys = {"cruiser", "striker", "recon", "carrier", "blade", "interceptor", "tender", "corona", "medic", "dread"};
        int[] ids = {
            R.drawable.ship_cruiser, R.drawable.ship_striker, R.drawable.ship_recon, R.drawable.ship_carrier, R.drawable.ship_blade,
            R.drawable.ship_interceptor, R.drawable.ship_tender, R.drawable.ship_corona, R.drawable.ship_medic, R.drawable.ship_dread
        };
        for (int i = 0; i < keys.length; i++) {
            shipBmps.put(keys[i], BitmapFactory.decodeResource(ctx.getResources(), ids[i]));
        }
    }

    private void resetRigs() {
        float[] baseAngles = {(float) Math.toRadians(-24), (float) Math.PI, (float) (Math.PI * 0.5), 0f};
        for (int i = 0; i < 4; i++) {
            ShipRig r = rigs[i];
            r.baseAngle = baseAngles[i];
            r.curAngle = baseAngles[i];
            r.targetAngle = baseAngles[i];
            r.aimHold = 0f; r.ox = 0f; r.oy = 0f; r.vx = 0f; r.vy = 0f;
            r.tilt = 0f; r.tiltVel = 0f; r.hitFlash = 0f; r.fireGlow = 0f;
            r.smokeTimer = 0f; r.destroyT = 0f; r.destroying = false;
            r.ghosts.clear();
        }
    }

    private void startNewMatch() {
        int difficulty = engine == null ? 1 : engine.difficulty;
        engine = new CardEngine(System.nanoTime(), false);
        engine.difficulty = difficulty;
        pressed = null; hover = -1; convert = false; hintUntil = stalled = 0; handSlots.clear();
        selectedCard = null; skillMode = false; resultRecorded = false;
        inspectSeat = -1; showRules = false; skyDim = 0f;
        flying.clear(); beams.clear(); missiles.clear(); arcs.clear(); flashes.clear();
        waves.clear(); meteors.clear(); stamps.clear(); sparks.clear();
        splitCards.clear(); anchorDrops.clear(); radarRaids.clear();
        gardenArrays.clear(); scanRings.clear(); delayedBlasts.clear(); floatNums.clear();
        pacedQueue.clear(); showcase = null;
        if (vfxRenderer != null) vfxRenderer.clear();
        resetRigs();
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
        if (vfxRenderer != null) vfxRenderer.setViewport(w, h);
        float dp = dp();
        float lx = Math.max(leftInset + 8f * dp, 12f * dp);
        float rx = w - Math.max(rightInset + 8f * dp, 12f * dp);
        float ty = Math.max(topInset + 6f * dp, 8f * dp);
        float by = h - Math.max(bottomInset + 6f * dp, 8f * dp);

        btnBack.set(lx, ty, lx + 58f * dp, ty + 28f * dp);
        btnLog.set(btnBack.right + 5f * dp, ty, btnBack.right + 53f * dp, ty + 28f * dp);
        btnRules.set(btnLog.right + 5f * dp, ty, btnLog.right + 53f * dp, ty + 28f * dp);
        btnReset.set(rx - 50f * dp, ty, rx, ty + 28f * dp);
        btnSpeed.set(btnReset.left - 5f * dp - 44f * dp, ty, btnReset.left - 5f * dp, ty + 28f * dp);

        float sideW = Math.min(126f * dp, (rx - lx) * 0.155f);
        float sideH = Math.min(124f * dp, (by - ty) * 0.34f);
        float topW = Math.min(256f * dp, (rx - lx) * 0.34f);
        float topH = Math.min(62f * dp, (by - ty) * 0.175f);

        seatRects[2].set((lx + rx - topW) / 2f, ty + 1f * dp, (lx + rx + topW) / 2f, ty + 1f * dp + topH);
        float sideTop = ty + (by - ty) * 0.22f;
        seatRects[3].set(lx, sideTop, lx + sideW, sideTop + sideH);
        seatRects[1].set(rx - sideW, sideTop, rx, sideTop + sideH);

        float meW = Math.min(188f * dp, (rx - lx) * 0.235f);
        float meH = Math.min(108f * dp, (by - ty) * 0.30f);
        seatRects[0].set(lx, by - meH, lx + meW, by);

        // 4 艘实体动态飞船的独立太空停泊航位（大尺寸、开阔无遮挡）
        float baseShip = Math.min(76f * dp, Math.min((rx - lx) * 0.105f, (by - ty) * 0.21f));
        shipSizes[0] = baseShip * 1.06f;
        shipSizes[1] = baseShip;
        shipSizes[2] = baseShip * 0.96f;
        shipSizes[3] = baseShip;

        shipAnchors[0].set(seatRects[0].right - baseShip * 0.34f, seatRects[0].top - baseShip * 0.56f);
        shipAnchors[1].set(seatRects[1].left - baseShip * 0.62f, seatRects[1].centerY());
        shipAnchors[2].set(seatRects[2].centerX(), seatRects[2].bottom + baseShip * 0.52f);
        shipAnchors[3].set(seatRects[3].right + baseShip * 0.62f, seatRects[3].centerY());

        btnSkill.set(lx, seatRects[0].top - 32f * dp, lx + 96f * dp, seatRects[0].top - 4f * dp);

        float actW = Math.min(92f * dp, (rx - lx) * 0.125f);
        btnEnd.set(rx - actW, by - 38f * dp, rx, by);
        btnPlay.set(rx - actW, by - 84f * dp, rx, by - 46f * dp);
        btnPass.set(rx - actW, by - 84f * dp, rx, by - 46f * dp);

        float mw = Math.min(390f * dp, (rx - lx) * 0.65f);
        float mh = 224f * dp;
        modalRect.set((w - mw) / 2f, (h - mh) / 2f, (w + mw) / 2f, (h + mh) / 2f);
        modalRetry.set(modalRect.left + 28f * dp, modalRect.bottom - 54f * dp, modalRect.centerX() - 8f * dp, modalRect.bottom - 16f * dp);
        modalHome.set(modalRect.centerX() + 8f * dp, modalRect.bottom - 54f * dp, modalRect.right - 28f * dp, modalRect.bottom - 16f * dp);
    }

    /** 获取战舰实体实时中心（含悬浮微动与击退位移） */
    private PointF shipPos(int seat) {
        if (seat < 0 || seat >= 4) return new PointF(getWidth() / 2f, getHeight() * 0.46f);
        float dp = dp();
        float hx = (float) Math.cos(animTime * 1.45f + seat * 2.1f) * 2.2f * dp;
        float hy = (float) Math.sin(animTime * 2.15f + seat * 1.7f) * 4.2f * dp;
        return new PointF(shipAnchors[seat].x + hx + rigs[seat].ox, shipAnchors[seat].y + hy + rigs[seat].oy);
    }

    /** 计算飞船炮口世界坐标 */
    private PointF muzzlePos(int seat, float lateralOffset) {
        PointF c = shipPos(seat);
        if (seat < 0 || seat >= 4) return c;
        float r = shipSizes[seat] * 0.42f;
        float a = rigs[seat].curAngle;
        float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
        return new PointF(c.x + cos * r - sin * lateralOffset, c.y + sin * r + cos * lateralOffset);
    }

    private void aimShipAt(int seat, PointF target, float holdSec) {
        if (seat < 0 || seat >= 4) return;
        PointF c = shipPos(seat);
        rigs[seat].targetAngle = (float) Math.atan2(target.y - c.y, target.x - c.x);
        rigs[seat].aimHold = Math.max(rigs[seat].aimHold, holdSec);
    }

    private void applyShipRecoil(int seat, PointF target, float strength) {
        if (seat < 0 || seat >= 4) return;
        PointF c = shipPos(seat);
        float ang = (float) Math.atan2(target.y - c.y, target.x - c.x);
        rigs[seat].vx -= (float) Math.cos(ang) * strength;
        rigs[seat].vy -= (float) Math.sin(ang) * strength;
        rigs[seat].fireGlow = 1f;
    }

    private void applyShipHit(int seat, PointF fromPt, float power) {
        if (seat < 0 || seat >= 4) return;
        PointF c = shipPos(seat);
        float ang = (float) Math.atan2(c.y - fromPt.y, c.x - fromPt.x);
        rigs[seat].vx += (float) Math.cos(ang) * power;
        rigs[seat].vy += (float) Math.sin(ang) * power;
        rigs[seat].tiltVel += (rng.nextBoolean() ? 1f : -1f) * 9.5f;
        rigs[seat].hitFlash = 1f;
    }

    private void applyShipDodge(int seat, PointF fromPt) {
        if (seat < 0 || seat >= 4) return;
        PointF c = shipPos(seat);
        float ang = (float) Math.atan2(c.y - fromPt.y, c.x - fromPt.x) + (float) (Math.PI / 2.0);
        float dp = dp();
        for (int i = 0; i < 3; i++) {
            rigs[seat].ghosts.add(new float[]{c.x + (float) Math.cos(ang) * i * 5f * dp, c.y + (float) Math.sin(ang) * i * 5f * dp, rigs[seat].curAngle, 0.55f - i * 0.14f});
        }
        rigs[seat].vx += (float) Math.cos(ang) * 240f * dp;
        rigs[seat].vy += (float) Math.sin(ang) * 240f * dp;
        rigs[seat].tiltVel += 6.5f;
    }

    private void spawnParticles(float x, float y, int col, int count, int kind, float mul) {
        spawnDirectedParticles(x, y, col, count, kind, mul, 0f, (float) (Math.PI * 2.0));
    }

    private void spawnDirectedParticles(float x, float y, int col, int count, int kind, float mul, float baseAng, float spread) {
        float dp = dp();
        if (sparks.size() > 260) return;
        for (int i = 0; i < count; i++) {
            double a = baseAng + (rng.nextDouble() - 0.5) * spread;
            float baseSp = kind == 1 ? (22f + rng.nextFloat() * 58f) : kind == 3 ? (16f + rng.nextFloat() * 44f) : (72f + rng.nextFloat() * 215f);
            float sp = baseSp * dp * mul;
            float maxL = kind == 3 ? (0.45f + rng.nextFloat() * 0.35f) : kind == 1 ? (0.50f + rng.nextFloat() * 0.36f) : (0.30f + rng.nextFloat() * 0.32f);
            float sz = (kind == 3 ? (6f + rng.nextFloat() * 8f) : kind == 2 ? (3.5f + rng.nextFloat() * 5f) : (2.2f + rng.nextFloat() * 3.8f)) * dp;
            float vx = (float) Math.cos(a) * sp;
            float vy = kind == 1 ? -(Math.abs((float) Math.sin(a) * sp) + 20f * dp) : (float) Math.sin(a) * sp;
            int pc = (i % 4 == 0 && kind == 0) ? 0xFFFFF4DC : col;
            sparks.add(new Spark(x + (rng.nextFloat() - 0.5f) * 10f * dp, y + (rng.nextFloat() - 0.5f) * 10f * dp,
                vx, vy, sz, maxL, rng.nextFloat() * 6.28f, (rng.nextFloat() - 0.5f) * 11f, pc, kind));
        }
    }

    private void spawnArc(float x1, float y1, float x2, float y2, int col, int segs, float amp, float life) {
        float[] xs = new float[segs + 1], ys = new float[segs + 1];
        float dx = x2 - x1, dy = y2 - y1, len = Math.max(1f, (float) Math.hypot(dx, dy));
        for (int i = 0; i <= segs; i++) {
            float t = (float) i / segs;
            float j = (i == 0 || i == segs) ? 0f : (rng.nextFloat() * 2f - 1f) * amp;
            xs[i] = x1 + dx * t - (dy / len) * j;
            ys[i] = y1 + dy * t + (dx / len) * j;
        }
        arcs.add(new ArcFx(xs, ys, col, life));
    }

    private void spawnRingArcs(float cx, float cy, float r, int col, int cnt) {
        float dp = dp();
        for (int i = 0; i < cnt; i++) {
            double a0 = rng.nextDouble() * Math.PI * 2.0;
            double a1 = a0 + 0.8 + rng.nextDouble() * 0.9;
            spawnArc(cx + (float) Math.cos(a0) * r, cy + (float) Math.sin(a0) * r,
                cx + (float) Math.cos(a1) * r, cy + (float) Math.sin(a1) * r, col, 5, 9f * dp, 0.34f);
        }
    }

    private void drainEngineFx() {
        while (!engine.fxQueue.isEmpty()) pacedQueue.add(engine.fxQueue.poll());
    }

    private void playNextFx(FxEvent ev) {
        float dp = dp();
        float midX = getWidth() / 2f, midY = getHeight() * 0.46f;
        PointF fPt = shipPos(ev.fromSeat);
        PointF tPt = shipPos(ev.toSeat);
        if (vfxRenderer != null) vfxRenderer.trigger(ev, vfxCoords, engine.players, fastSpeed);

        String who = ev.fromSeat >= 0 ? engine.players[ev.fromSeat].general.name : "牌堆";
        String tgt = ev.toSeat >= 0 ? engine.players[ev.toSeat].general.name : "";
        if (ev.card != null && ev.type != FxEvent.Type.FLY_CARD) {
            ShowcaseFx sc = new ShowcaseFx();
            sc.card = ev.card;
            sc.x0 = fPt.x; sc.y0 = fPt.y; sc.t = 0f;
            sc.dur = fastSpeed ? 0.50f : 0.80f;
            sc.col = ev.color;
            if (ev.type == FxEvent.Type.TETHER_PULL && ev.toSeat < 0) {
                sc.caption = (ev.label.isEmpty() ? "拆毁" : ev.label) + " · " + who + "【" + ev.card.def.name + "】";
            } else if (ev.type == FxEvent.Type.TETHER_PULL && !tgt.isEmpty()) {
                sc.caption = tgt + " 掠夺 " + who + " ·【" + ev.card.def.name + "】";
            } else {
                sc.caption = tgt.isEmpty() || ev.fromSeat == ev.toSeat
                    ? who + " ·【" + ev.card.def.name + "】"
                    : who + " → " + tgt + " ·【" + ev.card.def.name + "】";
            }
            showcase = sc;
        }

        switch (ev.type) {
            case FLY_CARD:
                flying.add(new FlyingCard(fPt.x, fPt.y, ev.toSeat < 0 ? midX : tPt.x, ev.toSeat < 0 ? midY : tPt.y, 0.28f, ev.card, (rng.nextFloat() - 0.5f) * 16f));
                audio.card();
                fxBeat = fastSpeed ? 0.06f : 0.10f;
                break;
            case LASER_BEAM:
            case OVERLOAD_BEAM:
            case HEAVY_BEAM: {
                boolean over = ev.type == FxEvent.Type.OVERLOAD_BEAM;
                boolean heavy = ev.type == FxEvent.Type.HEAVY_BEAM;
                aimShipAt(ev.fromSeat, tPt, 0.78f);
                applyShipRecoil(ev.fromSeat, tPt, (over ? 210f : heavy ? 175f : 130f) * dp);
                float hitAng = (float) Math.atan2(fPt.y - tPt.y, fPt.x - tPt.x);
                if (heavy) {
                    PointF m1 = muzzlePos(ev.fromSeat, -7f * dp);
                    PointF m2 = muzzlePos(ev.fromSeat, 7f * dp);
                    beams.add(new BeamFx(m1.x, m1.y, tPt.x, tPt.y - 4f * dp, 11f * dp, 0.44f, AMBER, 6));
                    beams.add(new BeamFx(m2.x, m2.y, tPt.x, tPt.y + 4f * dp, 11f * dp, 0.44f, CORAL, 6));
                    flashes.add(new FlashFx(m1.x, m1.y, 24f * dp, 0.24f, BRASS_SOFT));
                    flashes.add(new FlashFx(m2.x, m2.y, 24f * dp, 0.24f, BRASS_SOFT));
                    stamps.add(new StampFx((fPt.x + tPt.x) / 2f, (fPt.y + tPt.y) / 2f - 18f * dp, "重炮破甲", AMBER, 0.76f, -0.04f));
                } else {
                    PointF mz = muzzlePos(ev.fromSeat, 0f);
                    beams.add(new BeamFx(mz.x, mz.y, tPt.x, tPt.y, (over ? 19f : 12f) * dp, over ? 0.48f : 0.36f, ev.color, over ? 4 : 0));
                    flashes.add(new FlashFx(mz.x, mz.y, (over ? 32f : 22f) * dp, 0.22f, over ? BRASS_SOFT : 0xFFFFD6A8));
                }
                flashes.add(new FlashFx(tPt.x, tPt.y, (over ? 48f : 34f) * dp, 0.28f, over ? BRASS : CORAL));
                waves.add(new WaveFx(tPt.x, tPt.y, 10f * dp, (over ? 96f : 66f) * dp, 0.36f, over ? BRASS : CORAL, 0, 0f));
                spawnDirectedParticles(tPt.x, tPt.y, over ? BRASS_SOFT : CORAL, over ? 26 : 18, 0, over ? 1.35f : 1.15f, hitAng, 1.45f);
                if (over) {
                    spawnArc(fPt.x, fPt.y, tPt.x, tPt.y, BRASS_SOFT, 9, 16f * dp, 0.38f);
                    spawnArc(fPt.x, fPt.y, tPt.x, tPt.y, 0xFFFFF4D6, 7, 10f * dp, 0.30f);
                    stamps.add(new StampFx((fPt.x + tPt.x) / 2f, (fPt.y + tPt.y) / 2f - 16f * dp, ev.label, BRASS, 0.78f, -0.05f));
                }
                hitstop = Math.max(hitstop, over ? 0.060f : 0.044f);
                shakePow = Math.max(shakePow, (over ? 13.5f : heavy ? 11f : 8.5f) * dp);
                audio.laser(); if (over || heavy) audio.bomb();
                haptics.heavy();
                fxBeat = fastSpeed ? 0.24f : 0.42f;
                break;
            }
            case MISSILE_ARC: {
                aimShipAt(ev.fromSeat, tPt, 0.75f);
                applyShipRecoil(ev.fromSeat, tPt, 95f * dp);
                PointF mz = muzzlePos(ev.fromSeat, 0f);
                float mx = (mz.x + tPt.x) / 2f + (tPt.y - mz.y) * 0.30f;
                float my = (mz.y + tPt.y) / 2f - Math.abs(tPt.x - mz.x) * 0.24f - 40f * dp;
                missiles.add(new MissileFx(mz.x, mz.y, mx, my, tPt.x, tPt.y, fastSpeed ? 0.32f : 0.46f, AMBER));
                flashes.add(new FlashFx(mz.x, mz.y, 20f * dp, 0.22f, 0xFFFFD18C));
                spawnParticles(mz.x, mz.y, 0xFFD8CFC0, 7, 3, 0.65f);
                audio.rocket(); haptics.tap();
                fxBeat = fastSpeed ? 0.32f : 0.52f;
                break;
            }
            case DODGE_WARP: {
                float inAng = (float) Math.atan2(fPt.y - tPt.y, fPt.x - tPt.x);
                applyShipDodge(ev.toSeat, ev.fromSeat >= 0 && ev.fromSeat != ev.toSeat ? fPt : new PointF(midX, midY));
                waves.add(new WaveFx(tPt.x, tPt.y, 16f * dp, 72f * dp, 0.46f, CYAN, 5, inAng));
                waves.add(new WaveFx(tPt.x, tPt.y, 12f * dp, 64f * dp, 0.42f, CYAN, 1, 0f));
                spawnParticles(tPt.x, tPt.y, CYAN, 14, 1, 0.90f);
                stamps.add(new StampFx(tPt.x, tPt.y - 24f * dp, ev.label, CYAN, 0.66f, -0.05f));
                audio.shield(); haptics.tap();
                fxBeat = fastSpeed ? 0.18f : 0.30f;
                break;
            }
            case SHIELD_HEX:
                if (ev.toSeat >= 0) engine.players[ev.toSeat].shieldGlow = 1f;
                waves.add(new WaveFx(tPt.x, tPt.y, 18f * dp, 84f * dp, 0.50f, CYAN, 1, 0f));
                waves.add(new WaveFx(tPt.x, tPt.y, 10f * dp, 62f * dp, 0.40f, BRASS_SOFT, 1, 0f));
                stamps.add(new StampFx(tPt.x, tPt.y - 22f * dp, ev.label, CYAN, 0.78f, 0f));
                spawnParticles(tPt.x, tPt.y, CYAN, 16, 0, 0.95f);
                audio.shield(); haptics.pop();
                fxBeat = fastSpeed ? 0.20f : 0.34f;
                break;
            case NULLIFY_BREAK: {
                float cx = midX + 34f * dp, cy = midY;
                aimShipAt(ev.fromSeat, new PointF(cx, cy), 0.6f);
                beams.add(new BeamFx(fPt.x, fPt.y, cx, cy, 10f * dp, 0.42f, CYAN, 5));
                waves.add(new WaveFx(cx, cy, 12f * dp, 92f * dp, 0.48f, CYAN, 1, 0f));
                waves.add(new WaveFx(cx, cy, 6f * dp, 68f * dp, 0.38f, BRASS_SOFT, 0, 0f));
                // 真实半空劈裂展示卡成左右两半飞散！
                if (ev.card != null) {
                    SplitCardFx scf = new SplitCardFx();
                    scf.card = ev.card; scf.x = cx; scf.y = cy; scf.life = 0.62f; scf.maxLife = 0.62f;
                    splitCards.add(scf);
                }
                spawnParticles(cx, cy, CYAN, 18, 2, 1.1f);
                spawnParticles(cx, cy, BRASS_SOFT, 12, 0, 1.0f);
                stamps.add(new StampFx(cx, cy - 12f * dp, ev.label, CYAN, 0.86f, -0.04f));
                shakePow = Math.max(shakePow, 8f * dp);
                audio.shield(); audio.stamp(); haptics.heavy();
                fxBeat = fastSpeed ? 0.28f : 0.46f;
                break;
            }
            case FIRE_CORONA:
                aimShipAt(ev.fromSeat, tPt, 0.78f);
                applyShipRecoil(ev.fromSeat, tPt, 145f * dp);
                beams.add(new BeamFx(fPt.x, fPt.y, tPt.x, tPt.y, 17f * dp, 0.46f, AMBER, 3));
                waves.add(new WaveFx(tPt.x, tPt.y, 12f * dp, 98f * dp, 0.46f, CORAL, 0, 0f));
                waves.add(new WaveFx(tPt.x, tPt.y, 6f * dp, 68f * dp, 0.36f, BRASS_SOFT, 0, 0f));
                spawnParticles(tPt.x, tPt.y, 0xFFFFB25E, 26, 0, 1.35f);
                spawnParticles(tPt.x, tPt.y, 0xFFE8783E, 9, 3, 0.85f);
                shakePow = Math.max(shakePow, 11.5f * dp);
                audio.bomb(); haptics.heavy();
                fxBeat = fastSpeed ? 0.26f : 0.42f;
                break;
            case METEOR_RAIN:
                skyDim = 0.58f;
                for (int i = 0; i < 26; i++) {
                    MeteorFx m = new MeteorFx();
                    float depth = 0.65f + rng.nextFloat() * 0.7f;
                    m.x = getWidth() * (0.12f + rng.nextFloat() * 0.98f);
                    m.y = -20f * dp - rng.nextFloat() * 140f * dp;
                    m.vx = -(380f + rng.nextFloat() * 270f) * dp * depth;
                    m.vy = (270f + rng.nextFloat() * 210f) * dp * depth;
                    m.len = (46f + rng.nextFloat() * 58f) * dp * depth;
                    m.w = (2.8f + rng.nextFloat() * 4.0f) * dp * depth;
                    m.life = 0.56f + rng.nextFloat() * 0.32f;
                    m.maxLife = m.life;
                    m.col = i % 3 == 0 ? 0xFFFFD280 : (i % 2 == 0 ? AMBER : CORAL);
                    meteors.add(m);
                }
                stamps.add(new StampFx(midX, midY - 12f * dp, ev.label, AMBER, 0.92f, -0.04f));
                shakePow = Math.max(shakePow, 11f * dp);
                audio.rocket(); haptics.stamp();
                fxBeat = fastSpeed ? 0.34f : 0.54f;
                break;
            case GRAVITY_WAVE: {
                skyDim = 0.42f;
                RadarRaidFx rrFx = new RadarRaidFx();
                rrFx.cx = midX; rrFx.cy = midY; rrFx.maxR = getWidth() * 0.44f;
                rrFx.life = 0.88f; rrFx.maxLife = 0.88f;
                for (int i = 0; i < 3; i++) {
                    rrFx.squadX[i] = -60f * dp - i * 42f * dp;
                    rrFx.squadY[i] = midY + (i - 1) * 58f * dp;
                    rrFx.squadVx[i] = getWidth() * 1.45f;
                    rrFx.squadVy[i] = (i - 1) * 18f * dp;
                }
                radarRaids.add(rrFx);
                waves.add(new WaveFx(fPt.x, fPt.y, 20f * dp, getWidth() * 0.72f, 0.64f, CORAL, 4, 0f));
                waves.add(new WaveFx(fPt.x, fPt.y, 8f * dp, getWidth() * 0.54f, 0.48f, BRASS, 0, 0f));
                stamps.add(new StampFx(midX, midY - 12f * dp, ev.label, CORAL, 0.92f, 0.04f));
                shakePow = Math.max(shakePow, 12f * dp);
                audio.bomb(); haptics.stamp();
                fxBeat = fastSpeed ? 0.34f : 0.54f;
                break;
            }
            case TETHER_PULL:
                aimShipAt(ev.fromSeat, tPt, 0.55f);
                beams.add(new BeamFx(fPt.x, fPt.y, ev.toSeat < 0 ? midX : tPt.x, ev.toSeat < 0 ? midY : tPt.y, 8f * dp, 0.44f, ev.color, 1));
                flying.add(new FlyingCard(fPt.x, fPt.y, ev.toSeat < 0 ? midX : tPt.x, ev.toSeat < 0 ? midY : tPt.y, 0.36f, ev.card, 14f));
                spawnParticles(fPt.x, fPt.y, ev.color, 14, 2, 0.9f);
                if ("电磁震落".equals(ev.label)) spawnArc(fPt.x - 28f * dp, fPt.y, fPt.x + 28f * dp, fPt.y, CYAN, 7, 14f * dp, 0.36f);
                audio.card(); haptics.tap();
                fxBeat = fastSpeed ? 0.18f : 0.30f;
                break;
            case DUEL_CLASH: {
                aimShipAt(ev.fromSeat, tPt, 0.90f);
                aimShipAt(ev.toSeat, fPt, 0.90f);
                applyShipRecoil(ev.fromSeat, tPt, 115f * dp);
                applyShipRecoil(ev.toSeat, fPt, 115f * dp);
                float cx = (fPt.x + tPt.x) / 2f, cy = (fPt.y + tPt.y) / 2f;
                beams.add(new BeamFx(fPt.x, fPt.y, cx, cy, 14f * dp, 0.50f, CORAL, 2));
                beams.add(new BeamFx(tPt.x, tPt.y, cx, cy, 14f * dp, 0.50f, CYAN, 2));
                flashes.add(new FlashFx(cx, cy, 48f * dp, 0.40f, 0xFFFFE3A3));
                spawnRingArcs(cx, cy, 42f * dp, BRASS_SOFT, 6);
                spawnParticles(cx, cy, 0xFFFAD17A, 26, 0, 1.35f);
                stamps.add(new StampFx(cx, cy, ev.label, BRASS, 0.82f, 0f));
                shakePow = Math.max(shakePow, 10f * dp);
                audio.slash(); haptics.heavy();
                fxBeat = fastSpeed ? 0.28f : 0.44f;
                break;
            }
            case OVERLOAD_AURA:
                waves.add(new WaveFx(fPt.x, fPt.y, 16f * dp, 96f * dp, 0.52f, BRASS, 0, 0f));
                spawnRingArcs(fPt.x, fPt.y, 54f * dp, BRASS_SOFT, 6);
                spawnParticles(fPt.x, fPt.y, 0xFFF7D16A, 20, 1, 0.95f);
                stamps.add(new StampFx(fPt.x, fPt.y - 24f * dp, ev.label, BRASS, 0.80f, 0f));
                audio.orb(); haptics.heavy();
                fxBeat = fastSpeed ? 0.22f : 0.36f;
                break;
            case LOCK_RING: {
                AnchorDropFx ad = new AnchorDropFx();
                ad.x = tPt.x; ad.y = tPt.y; ad.life = 0.78f; ad.maxLife = 0.78f;
                anchorDrops.add(ad);
                waves.add(new WaveFx(tPt.x, tPt.y, 108f * dp, 34f * dp, 0.50f, BRASS, 2, 0f));
                spawnParticles(tPt.x, tPt.y, BRASS_SOFT, 14, 0, 0.80f);
                stamps.add(new StampFx(tPt.x, tPt.y + 30f * dp, ev.label, BRASS, 0.84f, 0f));
                audio.stamp(); haptics.stamp();
                fxBeat = fastSpeed ? 0.24f : 0.40f;
                break;
            }
            case SWAP_PORTAL:
                waves.add(new WaveFx(fPt.x, fPt.y, 10f * dp, 78f * dp, 0.52f, CYAN, 3, 0f));
                waves.add(new WaveFx(tPt.x, tPt.y, 10f * dp, 78f * dp, 0.52f, BRASS, 3, 0f));
                flying.add(new FlyingCard(fPt.x, fPt.y, tPt.x, tPt.y, 0.38f, ev.card, -14f));
                flying.add(new FlyingCard(tPt.x, tPt.y, fPt.x, fPt.y, 0.38f, null, 14f));
                audio.shield(); haptics.pop();
                fxBeat = fastSpeed ? 0.26f : 0.42f;
                break;
            case GARDEN_ARRAY: {
                GardenArrayFx ga = new GardenArrayFx();
                ga.cx = midX; ga.cy = midY; ga.life = 0.82f; ga.maxLife = 0.82f;
                gardenArrays.add(ga);
                stamps.add(new StampFx(midX, midY - 12f * dp, ev.label, EMERALD, 0.86f, 0f));
                for (int s = 0; s < 4; s++) {
                    if (engine.players[s].alive) {
                        PointF sp = shipPos(s);
                        spawnParticles(sp.x, sp.y, EMERALD, 10, 1, 0.85f);
                    }
                }
                audio.heal(); haptics.pop();
                fxBeat = fastSpeed ? 0.26f : 0.44f;
                break;
            }
            case SCAN_RING: {
                ScanRingFx sr = new ScanRingFx();
                sr.x = fPt.x; sr.y = fPt.y; sr.life = 0.68f; sr.maxLife = 0.68f;
                scanRings.add(sr);
                spawnParticles(fPt.x, fPt.y, BRASS_SOFT, 14, 1, 0.85f);
                stamps.add(new StampFx(fPt.x, fPt.y - 26f * dp, ev.label, BRASS, 0.78f, 0f));
                audio.orb(); haptics.pop();
                fxBeat = fastSpeed ? 0.22f : 0.36f;
                break;
            }
            case HEAL_BLOOM: {
                PointF hp = ev.toSeat < 0 ? new PointF(midX, midY) : tPt;
                if (ev.toSeat >= 0) engine.players[ev.toSeat].healGlow = 1f;
                waves.add(new WaveFx(hp.x, hp.y, 12f * dp, 84f * dp, 0.50f, EMERALD, 0, 0f));
                spawnParticles(hp.x, hp.y, EMERALD, 16, 1, 0.90f);
                floatNums.add(new FloatNumFx(hp.x, hp.y - 16f * dp, (rng.nextFloat() - 0.5f) * 20f * dp, -72f * dp, ev.label.isEmpty() ? "+1" : ev.label, EMERALD, 0.86f));
                audio.heal(); haptics.pop();
                fxBeat = fastSpeed ? 0.16f : 0.26f;
                break;
            }
            case HURT_FLASH: {
                if (ev.toSeat >= 0) {
                    engine.players[ev.toSeat].shakeT = 1f;
                    engine.players[ev.toSeat].flashT = 1f;
                    applyShipHit(ev.toSeat, ev.fromSeat >= 0 && ev.fromSeat != ev.toSeat ? fPt : new PointF(midX, midY), 230f * dp);
                }
                float hitAng = (float) Math.atan2(tPt.y - fPt.y, tPt.x - fPt.x);
                spawnDirectedParticles(tPt.x, tPt.y, CORAL, 22, 0, 1.25f, hitAng, 1.8f);
                spawnParticles(tPt.x, tPt.y, 0xFF9EAAC0, 10, 2, 1.05f);
                spawnParticles(tPt.x, tPt.y, 0xFF5A4E48, 5, 3, 0.7f);
                floatNums.add(new FloatNumFx(tPt.x, tPt.y - 14f * dp, (rng.nextFloat() - 0.5f) * 65f * dp, -130f * dp, ev.label, CORAL, 0.92f));
                hitstop = Math.max(hitstop, 0.052f);
                shakePow = Math.max(shakePow, 11.5f * dp);
                audio.hurt(); haptics.hurt();
                fxBeat = fastSpeed ? 0.22f : 0.36f;
                break;
            }
            case STAMP_SLAM: {
                PointF sp = ev.toSeat < 0 ? new PointF(midX, midY) : tPt;
                stamps.add(new StampFx(sp.x, sp.y - 20f * dp, ev.label, ev.color, 0.76f, (rng.nextFloat() - 0.5f) * 0.10f));
                spawnParticles(sp.x, sp.y, ev.color, 10, 1, 0.85f);
                shakePow = Math.max(shakePow, 6f * dp);
                audio.stamp(); haptics.stamp();
                fxBeat = fastSpeed ? 0.16f : 0.28f;
                break;
            }
            case DEATH_STAMP:
                if (ev.toSeat >= 0) {
                    rigs[ev.toSeat].destroying = true;
                    rigs[ev.toSeat].destroyT = 0f;
                    rigs[ev.toSeat].tiltVel = 14f;
                }
                // 分阶段三连次级爆燃 + 最终白金核心解体爆破
                delayedBlasts.add(new DelayedBlast(tPt.x - 16f * dp, tPt.y - 10f * dp, 0.00f, 34f * dp, AMBER, false));
                delayedBlasts.add(new DelayedBlast(tPt.x + 18f * dp, tPt.y + 12f * dp, 0.14f, 40f * dp, CORAL, false));
                delayedBlasts.add(new DelayedBlast(tPt.x - 6f * dp, tPt.y + 16f * dp, 0.28f, 46f * dp, 0xFFFFC978, false));
                delayedBlasts.add(new DelayedBlast(tPt.x, tPt.y, 0.42f, 88f * dp, 0xFFFFF0CC, true));
                stamps.add(new StampFx(tPt.x, tPt.y, ev.label, CORAL, 1.55f, -0.08f));
                shakePow = Math.max(shakePow, 16f * dp);
                audio.bomb(); haptics.stamp();
                fxBeat = fastSpeed ? 0.46f : 0.72f;
                break;
            case SHUFFLE:
                stamps.add(new StampFx(midX, midY, "牌堆重洗", BRASS, 0.9f, 0f));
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

    private float lerpAngle(float a, float b, float t) {
        float diff = b - a;
        while (diff > Math.PI) diff -= (float) (Math.PI * 2.0);
        while (diff < -Math.PI) diff += (float) (Math.PI * 2.0);
        return a + diff * t;
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (!running) return;
        float rawDt = Math.min(0.05f, Math.max(0.001f, (frameTimeNanos - lastNs) / 1e9f));
        lastNs = frameTimeNanos;
        if (!engine.gameOver && !engine.isWaitingHumanResponse() && engine.phase != CardEngine.Phase.DISCARD
                && !(engine.phase == CardEngine.Phase.PLAY && engine.turnSeat == 0 && engine.remainingSteps() == 0)) {
            stalled += rawDt;
            if (stalled > 5f) {
                engine.recover();
                aiTimer = fxBeat = stalled = 0;
                engine.step();
            }
        } else stalled = 0;
        rawDt *= speeds[speedIndex] / (fastSpeed ? 1.5f : 1f);
        animTime += rawDt;

        float dp = dp();
        shakePow = Math.max(0f, shakePow - rawDt * 42f * dp);
        skyDim = Math.max(0f, skyDim - rawDt * 0.9f);
        float dt = rawDt;
        if (hitstop > 0f) { hitstop = Math.max(0f, hitstop - rawDt); dt = 0f; }

        drainEngineFx();
        if (fxBeat > 0f) fxBeat = Math.max(0f, fxBeat - rawDt);
        if (fxBeat <= 0f && !pacedQueue.isEmpty()) playNextFx(pacedQueue.poll());

        if (!engine.gameOver && pacedQueue.isEmpty() && fxBeat <= 0f) {
            if (engine.phase == CardEngine.Phase.AI_WAIT || engine.phase == CardEngine.Phase.RESOLVING) {
                aiTimer -= dt;
                if (aiTimer <= 0f) {
                    engine.step(); stalled = 0;
                    drainEngineFx();
                    aiTimer = fastSpeed ? 0.35f : 0.64f;
                }
            } else if (engine.phase != CardEngine.Phase.PLAY && engine.phase != CardEngine.Phase.DISCARD && !engine.isWaitingHumanResponse()) {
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

        // 更新 4 艘动态飞船骨骼物理与低耐久战损烟火
        for (int i = 0; i < 4; i++) {
            PlayerState ps = engine.players[i];
            ShipRig r = rigs[i];
            ps.shakeT = Math.max(0f, ps.shakeT - rawDt * 3.8f);
            ps.flashT = Math.max(0f, ps.flashT - rawDt * 4.2f);
            ps.healGlow = Math.max(0f, ps.healGlow - rawDt * 2.1f);
            ps.shieldGlow = Math.max(0f, ps.shieldGlow - rawDt * 2.1f);
            ps.dodgeShift = Math.max(0f, ps.dodgeShift - rawDt * 3.2f);
            if (ps.bubbleTimer > 0f) ps.bubbleTimer = Math.max(0f, ps.bubbleTimer - rawDt);

            // 阻尼弹簧位移（击退/后坐力/闪避）
            r.vx += (-r.ox * 95f - r.vx * 11f) * rawDt;
            r.vy += (-r.oy * 95f - r.vy * 11f) * rawDt;
            r.ox += r.vx * rawDt;
            r.oy += r.vy * rawDt;
            // 偏斜角弹簧
            r.tiltVel += (-r.tilt * 120f - r.tiltVel * 10f) * rawDt;
            r.tilt += r.tiltVel * rawDt;
            r.hitFlash = Math.max(0f, r.hitFlash - rawDt * 5.2f);
            r.fireGlow = Math.max(0f, r.fireGlow - rawDt * 4.5f);
            if (r.aimHold > 0f) {
                r.aimHold = Math.max(0f, r.aimHold - rawDt);
                if (r.aimHold <= 0f) r.targetAngle = r.baseAngle;
            }
            r.curAngle = lerpAngle(r.curAngle, r.targetAngle, Math.min(1f, rawDt * 11f));
            for (int g = r.ghosts.size() - 1; g >= 0; g--) {
                r.ghosts.get(g)[3] -= rawDt * 2.4f;
                if (r.ghosts.get(g)[3] <= 0f) r.ghosts.remove(g);
            }
            if (r.destroying) {
                r.destroyT = Math.min(1f, r.destroyT + rawDt * 1.45f);
                r.curAngle += r.tiltVel * rawDt * 0.35f;
            }
            // 低耐久战损烟缕与短路火花
            if (ps.alive && ps.hp <= 2) {
                r.smokeTimer -= rawDt;
                if (r.smokeTimer <= 0f) {
                    PointF sp = shipPos(i);
                    spawnParticles(sp.x, sp.y, 0xFF6B6E78, 1, 3, 0.45f);
                    if (ps.hp == 1 && rng.nextFloat() < 0.65f) {
                        spawnParticles(sp.x, sp.y, AMBER, 3, 0, 0.55f);
                    }
                    r.smokeTimer = ps.hp == 1 ? 0.14f : 0.32f;
                }
            }
        }

        // 更新分阶段坠毁次级爆燃队列
        for (int i = delayedBlasts.size() - 1; i >= 0; i--) {
            DelayedBlast db = delayedBlasts.get(i);
            db.delay -= rawDt;
            if (db.delay <= 0f) {
                flashes.add(new FlashFx(db.x, db.y, db.r, db.big ? 0.46f : 0.24f, db.col));
                waves.add(new WaveFx(db.x, db.y, 8f * dp, db.big ? 150f * dp : 58f * dp, db.big ? 0.70f : 0.36f, db.big ? CORAL : AMBER, 0, 0f));
                spawnParticles(db.x, db.y, 0xFFFFB25E, db.big ? 32 : 10, 0, db.big ? 1.6f : 0.9f);
                if (db.big) {
                    spawnParticles(db.x, db.y, 0xFF7B879B, 18, 2, 1.4f);
                    spawnParticles(db.x, db.y, 0xFFD97A54, 12, 3, 1.05f);
                    shakePow = Math.max(shakePow, 18f * dp);
                }
                audio.bomb();
                delayedBlasts.remove(i);
            }
        }

        if (showcase != null && (showcase.t += rawDt / showcase.dur) >= 1f) showcase = null;
        for (int i = flying.size() - 1; i >= 0; i--) if ((flying.get(i).t += rawDt / flying.get(i).dur) >= 1f) flying.remove(i);
        for (int i = beams.size() - 1; i >= 0; i--) if ((beams.get(i).life -= rawDt) <= 0f) beams.remove(i);
        for (int i = arcs.size() - 1; i >= 0; i--) if ((arcs.get(i).life -= rawDt) <= 0f) arcs.remove(i);
        for (int i = flashes.size() - 1; i >= 0; i--) if ((flashes.get(i).life -= rawDt) <= 0f) flashes.remove(i);
        for (int i = waves.size() - 1; i >= 0; i--) if ((waves.get(i).life -= rawDt) <= 0f) waves.remove(i);
        for (int i = stamps.size() - 1; i >= 0; i--) if ((stamps.get(i).life -= rawDt) <= 0f) stamps.remove(i);
        for (int i = splitCards.size() - 1; i >= 0; i--) if ((splitCards.get(i).life -= rawDt) <= 0f) splitCards.remove(i);
        for (int i = anchorDrops.size() - 1; i >= 0; i--) if ((anchorDrops.get(i).life -= rawDt) <= 0f) anchorDrops.remove(i);
        for (int i = gardenArrays.size() - 1; i >= 0; i--) if ((gardenArrays.get(i).life -= rawDt) <= 0f) gardenArrays.remove(i);
        for (int i = scanRings.size() - 1; i >= 0; i--) if ((scanRings.get(i).life -= rawDt) <= 0f) scanRings.remove(i);
        for (int i = radarRaids.size() - 1; i >= 0; i--) {
            RadarRaidFx rr = radarRaids.get(i);
            rr.life -= rawDt;
            for (int k = 0; k < 3; k++) { rr.squadX[k] += rr.squadVx[k] * rawDt; rr.squadY[k] += rr.squadVy[k] * rawDt; }
            if (rr.life <= 0f) radarRaids.remove(i);
        }
        for (int i = floatNums.size() - 1; i >= 0; i--) {
            FloatNumFx fn = floatNums.get(i);
            fn.life -= rawDt; fn.x += fn.vx * rawDt; fn.y += fn.vy * rawDt; fn.vy += 260f * dp * rawDt;
            if (fn.life <= 0f) floatNums.remove(i);
        }
        for (int i = meteors.size() - 1; i >= 0; i--) {
            MeteorFx m = meteors.get(i);
            m.life -= rawDt; m.x += m.vx * rawDt; m.y += m.vy * rawDt;
            if (m.life <= 0f) {
                if (rng.nextFloat() < 0.35f) spawnParticles(m.x, m.y, m.col, 6, 0, 0.7f);
                meteors.remove(i);
            }
        }
        for (int i = missiles.size() - 1; i >= 0; i--) {
            MissileFx m = missiles.get(i);
            if (m.hoverT > 0f) { m.hoverT -= rawDt; continue; }
            m.t += rawDt / m.dur;
            float u = Math.min(1f, m.t), inv = 1f - u;
            float mx = inv * inv * m.x0 + 2f * inv * u * m.cx + u * u * m.x1;
            float my = inv * inv * m.y0 + 2f * inv * u * m.cy + u * u * m.y1;
            m.trail.add(new PointF(mx, my));
            if (m.trail.size() > 14) m.trail.remove(0);
            if (rng.nextFloat() < 0.55f) spawnParticles(mx, my, 0xFFE0A56B, 1, 3, 0.5f);
            if (m.t >= 1f) {
                flashes.add(new FlashFx(m.x1, m.y1, 46f * dp, 0.30f, 0xFFFFD27D));
                waves.add(new WaveFx(m.x1, m.y1, 12f * dp, 92f * dp, 0.44f, AMBER, 0, 0f));
                spawnParticles(m.x1, m.y1, 0xFFFFBE6B, 24, 0, 1.25f);
                spawnParticles(m.x1, m.y1, 0xFFD97A4A, 8, 3, 0.9f);
                shakePow = Math.max(shakePow, 10f * dp);
                audio.bomb(); haptics.heavy();
                missiles.remove(i);
            }
        }
        for (int i = sparks.size() - 1; i >= 0; i--) {
            Spark s = sparks.get(i);
            s.life -= rawDt; s.x += s.vx * rawDt; s.y += s.vy * rawDt; s.rot += s.vrot * rawDt;
            float drag = s.kind == 3 ? 0.94f : 0.955f;
            s.vx *= drag; s.vy *= drag;
            if (s.life <= 0f) sparks.remove(i);
        }
        if (vfxRenderer != null) vfxRenderer.update(rawDt, engine.players, vfxCoords);

        invalidate();
        Choreographer.getInstance().postFrameCallback(this);
    }

    private void layoutHandSlots() {
        handSlots.clear();
        PlayerState me = engine.players[0];
        if (!me.alive || me.hand.isEmpty()) return;
        float dp = dp();
        float startX = seatRects[0].right + 12f * dp;
        float endX = btnPlay.left - 10f * dp;
        float availW = Math.max(120f * dp, endX - startX);
        int count = me.hand.size();
        float cw = Math.min(76f * dp, Math.max(52f * dp, availW / Math.max(count, 4) * 1.12f));
        float ch = Math.min(108f * dp, getHeight() * 0.30f);
        float step = count <= 1 ? 0f : Math.min(cw * 0.92f, (availW - cw) / (count - 1));
        float totalW = cw + step * (count - 1);
        float ox = startX + (availW - totalW) / 2f;
        float baseBottom = seatRects[0].bottom;

        for (int i = 0; i < count; i++) {
            CardInst c = me.hand.get(i);
            HandSlot hs = new HandSlot();
            hs.card = c;
            float lift = (c == selectedCard || engine.discards.contains(c)) ? 20f * dp : (isCardHighlighted(c) ? 7f * dp : 0f);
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
        if (engine.phase == CardEngine.Phase.NEED_NULLIFY) return engine.canUseCardAsNullify(c);
        if (engine.phase == CardEngine.Phase.PLAY && engine.turnSeat == 0) {
            if (skillMode) {
                if ("suwen".equals(me.general.id)) return !c.suit.isBlack;
                return true;
            }
            if (canConvert(c)) return true;
            if (engine.needsTarget(c)) {
                for (int s = 1; s < 4; s++) if (engine.isValidTarget(me, c, s)) return true;
                return false;
            }
            if ("peach".equals(c.def.id)) return me.hp < me.maxHp;
            if ("wine".equals(c.def.id)) return !me.drunk;
            if ("nullify".equals(c.def.id)) return false;
            return true;
        }
        return false;
    }

    private void drawCornerTicks(Canvas c, RectF r, int col, float len, float stroke) {
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(stroke); p.setStrokeCap(Paint.Cap.SQUARE); p.setColor(col);
        float x1 = r.left + 4f * dp(), y1 = r.top + 4f * dp(), x2 = r.right - 4f * dp(), y2 = r.bottom - 4f * dp();
        c.drawLine(x1, y1 + len, x1, y1, p); c.drawLine(x1, y1, x1 + len, y1, p);
        c.drawLine(x2 - len, y1, x2, y1, p); c.drawLine(x2, y1, x2, y1 + len, p);
        c.drawLine(x1, y2 - len, x1, y2, p); c.drawLine(x1, y2, x1 + len, y2, p);
        c.drawLine(x2 - len, y2, x2, y2, p); c.drawLine(x2, y2, x2, y2 - len, p);
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float dp = dp();
        c.drawColor(SKY_BG);
        c.drawBitmap(spaceBmp, null, new RectF(0, 0, w, h), spacePaint);

        // 闪烁星辰
        for (Star s : stars) {
            int al = (int) (72 + 135 * (0.5f + 0.5f * Math.sin(animTime * s.speed + s.phase)));
            float sx0 = s.x * w, sy0 = s.y * h;
            p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(s.col, al));
            c.drawCircle(sx0, sy0, s.r * dp * 0.55f, p);
            if (s.cross && al > 145) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(0.9f * dp);
                p.setColor(UiUtil.withAlpha(s.col, (int) (al * 0.55f)));
                c.drawLine(sx0 - 4f * dp, sy0, sx0 + 4f * dp, sy0, p);
                c.drawLine(sx0, sy0 - 4f * dp, sx0, sy0 + 4f * dp, p);
            }
        }

        // 右上立体带环行星
        float px = w * 0.88f, py = h * 0.145f, pr = Math.min(w, h) * 0.068f;
        c.save(); c.translate(px, py);
        c.save(); c.rotate(-20f);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.2f * dp); p.setColor(0x55DAB066);
        c.drawArc(-pr * 1.75f, -pr * 0.36f, pr * 1.75f, pr * 0.36f, 180f, 180f, false, p);
        c.restore();
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(-pr * 0.36f, -pr * 0.32f, pr * 1.15f,
            new int[]{0xFF517A9C, 0xFF28415B, 0xFF121F32}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(0, 0, pr, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.1f * dp); p.setColor(0x44E8D0A2);
        c.drawCircle(0, 0, pr, p);
        c.save(); c.rotate(-20f);
        p.setStrokeWidth(2.2f * dp); p.setColor(0x88E4C07C);
        c.drawArc(-pr * 1.75f, -pr * 0.36f, pr * 1.75f, pr * 0.36f, 0f, 180f, false, p);
        c.restore();
        c.restore();

        float sx = shakePow > 0.2f ? (rng.nextFloat() * 2f - 1f) * shakePow : 0f;
        float sy = shakePow > 0.2f ? (rng.nextFloat() * 2f - 1f) * shakePow : 0f;
        c.save();
        c.translate(sx, sy);

        // 中央蚀刻黄铜星盘罗盘
        float midX = w / 2f, midY = h * 0.46f;
        float outerR = Math.min(w, h) * 0.29f;
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.2f * dp); p.setColor(0x30D49A38);
        c.drawCircle(midX, midY, outerR, p);
        c.save(); c.translate(midX, midY); c.rotate(animTime * 1.8f);
        for (int i = 0; i < 24; i++) {
            double a = i * Math.PI / 12.0;
            boolean maj = i % 6 == 0;
            p.setStrokeWidth((maj ? 1.5f : 0.9f) * dp);
            p.setColor(maj ? 0x5EE7C67D : 0x2BD49A38);
            float rIn = outerR - (maj ? 9f : 4.5f) * dp;
            c.drawLine((float) Math.cos(a) * rIn, (float) Math.sin(a) * rIn, (float) Math.cos(a) * outerR, (float) Math.sin(a) * outerR, p);
        }
        c.restore();
        p.setStrokeWidth(1.1f * dp);
        p.setPathEffect(new DashPathEffect(new float[]{6f * dp, 9f * dp}, -animTime * 10f * dp));
        p.setColor(0x3056B0CC);
        c.drawCircle(midX, midY, Math.min(w, h) * 0.21f, p);
        p.setPathEffect(null);

        // 底层大片氛围特效（流星雨暗天幕 / 雷达警戒网 / 全舰休整星阵）
        if (skyDim > 0.01f) c.drawColor(UiUtil.withAlpha(0xFF040812, (int) (130 * skyDim)));
        for (RadarRaidFx rr : radarRaids) drawRadarRaid(c, rr, dp);
        for (GardenArrayFx ga : gardenArrays) drawGardenArray(c, ga, dp);

        // 顶部快捷按钮
        drawDarkBtn(c, btnBack, "‹ 大厅", 0xFF162438, CARD_IVORY, dp, 10.5f * dp);
        drawDarkBtn(c, btnLog, showLog ? "收战报" : "战报", showLog ? BRASS : 0xFF162438, showLog ? 0xFF101724 : CARD_IVORY, dp, 10f * dp);
        drawDarkBtn(c, btnRules, showRules ? "收规则" : "规则", showRules ? BRASS : 0xFF162438, showRules ? 0xFF101724 : CARD_IVORY, dp, 10f * dp);
        drawDarkBtn(c, btnSpeed, speedIndex == 1 ? "1.5x" : (int) speeds[speedIndex] + "x", fastSpeed ? BRASS : 0xFF162438, fastSpeed ? 0xFF101724 : CARD_IVORY, dp, 10f * dp);
        drawDarkBtn(c, btnReset, "重开", 0xFF162438, CARD_IVORY, dp, 10f * dp);

        // 中央厚叠牌堆
        RectF deckR = new RectF(midX - 110f * dp, midY - 36f * dp, midX - 58f * dp, midY + 36f * dp);
        for (int k = 2; k >= 1; k--) {
            RectF sh = new RectF(deckR.left + k * 2f * dp, deckR.top + k * 2f * dp, deckR.right + k * 2f * dp, deckR.bottom + k * 2f * dp);
            p.setStyle(Paint.Style.FILL); p.setColor(0xFF142236); c.drawRoundRect(sh, 8f * dp, 8f * dp, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1f * dp); p.setColor(0x55D49A38); c.drawRoundRect(sh, 8f * dp, 8f * dp, p);
        }
        UiUtil.drawPaperCard(c, deckR, 8f * dp, 0xFF192B44, BRASS, 2f * dp, 3f * dp, p);
        p.setStyle(Paint.Style.FILL); p.setColor(0xFFF2DFB5); p.setTypeface(UiUtil.serifBold());
        p.setTextAlign(Paint.Align.CENTER); p.setTextSize(13f * dp);
        c.drawText("牌堆", deckR.centerX(), deckR.centerY() - 2f * dp, p);
        p.setTypeface(UiUtil.sansBold()); p.setColor(BRASS_SOFT); p.setTextSize(12f * dp);
        c.drawText(String.valueOf(engine.drawPile.size()), deckR.centerX(), deckR.centerY() + 16f * dp, p);

        p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(UiUtil.sansBold()); p.setColor(0xFFCFD8E4); p.setTextSize(10.5f * dp);
        String turn = "第 " + engine.roundCount + " 轮 · " + engine.seatTag(engine.turnSeat);
        float space = seatRects[2].left - btnRules.right - 12f * dp;
        if (space > 45f * dp) {
            p.setTextScaleX(Math.min(1f, space / p.measureText(turn)));
            c.drawText(turn, btnRules.right + 6f * dp, btnRules.centerY() + 3.5f * dp, p);
            p.setTextScaleX(1f);
        }
        if (!showLog) {
            p.setTextSize(9.5f * dp); p.setColor(0xFFD4E4EC); p.setTextAlign(Paint.Align.RIGHT);
            for (int i = 0; i < Math.min(2,engine.logs.size()); i++) {
                String line = engine.logs.get(engine.logs.size()-1-i);
                float max = seatRects[1].right - seatRects[2].right - 12f*dp;
                int len = p.breakText(line, true, max, null);
                c.drawText(len == line.length() ? line : line.substring(0,Math.max(0,len-1))+"…",
                        seatRects[1].right, btnReset.bottom + (25f-12f*i)*dp, p);
            }
        }

        // 四艘战舰铭牌 + 常驻微光星阵 + 独立实体动态飞船模型
        for (int s = 0; s < 4; s++) drawSeat(c, engine.players[s], seatRects[s], s == engine.turnSeat, isTargetableNow(s), dp);
        if (vfxRenderer != null) vfxRenderer.drawAmbient(c, engine.players, engine.turnSeat, vfxCoords, animTime);
        for (int s = 0; s < 4; s++) drawDynamicShip(c, s, dp);

        // 目标引导线（直连真实飞船位置）
        if (selectedCard != null && engine.phase == CardEngine.Phase.PLAY && (convert || engine.needsTarget(selectedCard) || skillMode)) {
            PointF from = shipPos(0);
            for (int s = 0; s < 4; s++) {
                if (isTargetableNow(s)) {
                    PointF to = shipPos(s);
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.4f * dp); p.setColor(BRASS_SOFT);
                    p.setPathEffect(new DashPathEffect(new float[]{8f * dp, 6f * dp}, -animTime * 42f * dp));
                    c.drawLine(from.x, from.y, to.x, to.y, p);
                    p.setPathEffect(null);
                }
            }
        }

        PlayerState me = engine.players[0];
        SkillDef activeSkill = findActiveSkill(me);
        if (activeSkill != null && me.alive && engine.phase == CardEngine.Phase.PLAY && engine.turnSeat == 0) {
            int bg = me.skillUsed ? 0xFF222F42 : (skillMode ? CORAL : BRASS);
            int fg = me.skillUsed ? 0xFF8D9DB0 : (skillMode ? CARD_IVORY : 0xFF121A28);
            UiUtil.drawButton(c, btnSkill, activeSkill.name + (me.skillUsed ? "·已用" : ""), bg, fg, 1.8f * dp, 2f * dp, skillMode ? 0.4f : 0f, p, 11f * dp);
        }

        layoutHandSlots();
        boolean waiting = engine.isWaitingHumanResponse();
        for (HandSlot hs : handSlots) if (hs.card != selectedCard) drawCardFace(c, hs.rect, hs.card, engine.discards.contains(hs.card) || isCardHighlighted(hs.card), (waiting || engine.phase == CardEngine.Phase.PLAY) && !isCardHighlighted(hs.card), dp, 1f);
        for (HandSlot hs : handSlots) if (hs.card == selectedCard) drawCardFace(c, hs.rect, hs.card, true, false, dp, 1.05f);

        // 操作提示条
        String cap = "";
        if (engine.phase == CardEngine.Phase.DISCARD) cap = "手牌上限 " + me.handLimit() + " · 请选择弃牌 " + engine.discards.size() + "/" + engine.discardCount();
        else if (waiting) cap = engine.respPrompt;
        else if (engine.remainingSteps() > 0) cap = "群攻结算中 · " + Math.min(3, 4 - engine.remainingSteps()) + "/3";
        else if (engine.phase == CardEngine.Phase.AI_WAIT) cap = engine.seatTag(engine.turnSeat) + " 正在行动";
        else if (hintUntil > animTime) cap = hint;
        else if (convert && selectedCard != null) cap = "【" + selectedCard.def.name + "】转主炮 · 选择目标";
        else if (selectedCard != null && "dodge".equals(selectedCard.def.id) && engine.needsTarget(selectedCard)) cap = "护盾转主炮 · 选择目标";
        else if (skillMode && activeSkill != null) cap = "【" + activeSkill.name + "】" + activeSkill.shortText;
        else if (selectedCard != null) cap = "【" + selectedCard.def.name + "】" + selectedCard.def.shortRule;
        else if (engine.phase == CardEngine.Phase.PLAY && engine.turnSeat == 0) cap = "你的回合：点牌后点「出牌」或目标战舰（双击/上滑可快出）";
        if (!cap.isEmpty()) {
            p.setTextSize(10.5f * dp);
            float cy = seatRects[0].top - 14f * dp;
            for (HandSlot slot : handSlots) cy = Math.min(cy, slot.rect.top - 16f * dp);
            float cw = Math.min(w * 0.56f, p.measureText(cap) + 26f * dp);
            RectF cr = new RectF(midX - Math.max(120f * dp, cw * 0.52f), cy - 12f * dp, midX + Math.max(120f * dp, cw * 0.52f), cy + 11f * dp);
            p.setStyle(Paint.Style.FILL); p.setColor(0xEC121E30); c.drawRoundRect(cr, 8f * dp, 8f * dp, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.4f * dp); p.setColor(engine.respSeat == 0 ? CORAL : 0x99D49A38); c.drawRoundRect(cr, 8f * dp, 8f * dp, p);
            p.setStyle(Paint.Style.FILL); p.setColor(engine.respSeat == 0 ? 0xFFFFB9AA : CARD_IVORY);
            p.setTypeface(UiUtil.sansBold()); p.setTextAlign(Paint.Align.CENTER);
            if (p.measureText(cap) > cr.width() - 12f * dp) p.setTextSize(p.getTextSize() * (cr.width() - 12f * dp) / p.measureText(cap));
            c.drawText(cap, midX, cr.centerY() + 3.5f * dp, p);
        }

        convertBtn.setEmpty();
        if (engine.phase == CardEngine.Phase.DISCARD) {
            boolean ready = engine.discards.size() == engine.discardCount();
            drawDarkBtn(c, btnPlay, "推荐弃牌", CYAN, CARD_IVORY, dp, 11f * dp);
            drawDarkBtn(c, btnEnd, "确认弃置", ready ? BRASS : 0xFF222F42, ready ? 0xFF101724 : 0xFF8D9DB0, dp, 11f * dp);
        } else if (waiting) {
            UiUtil.drawButton(c, btnPass, "放弃", CORAL, CARD_IVORY, 2f * dp, 2.5f * dp, 0f, p, 12f * dp);
            UiUtil.drawButton(c, btnEnd, "打出所选", selectedCard != null ? EMERALD : 0xFF222F42, selectedCard != null ? 0xFF0D1624 : 0xFF8D9DB0, 2f * dp, 2.5f * dp, 0f, p, 11.5f * dp);
        } else if (engine.phase == CardEngine.Phase.PLAY && engine.turnSeat == 0) {
            if (!skillMode && canConvert(selectedCard)) {
                convertBtn.set(btnPlay); convertBtn.offset(0, -44f * dp);
                drawDarkBtn(c, convertBtn, convert ? "恢复原牌" : "转为主炮", BRASS, 0xFF101724, dp, 11f * dp);
            }
            boolean okQ = !convert && selectedCard != null && !engine.needsTarget(selectedCard) && !skillMode && isCardHighlighted(selectedCard);
            UiUtil.drawButton(c, btnPlay, selectedCard != null && (skillMode || convert || engine.needsTarget(selectedCard)) ? "点选目标" : "出牌", okQ ? CORAL : 0xFF222F42, okQ ? CARD_IVORY : 0xFF8D9DB0, 2f * dp, 2.5f * dp, 0f, p, 12.5f * dp);
            UiUtil.drawButton(c, btnEnd, "结束回合", BRASS, 0xFF121A28, 2f * dp, 2.5f * dp, 0f, p, 11.5f * dp);
        }

        // 中央卡牌出牌特写
        if (showcase != null) {
            float tt = UiUtil.clamp01(showcase.t);
            float cx = midX + 34f * dp, cy = midY;
            float x = tt < 0.24f ? showcase.x0 + (cx - showcase.x0) * UiUtil.easeOutCubic(tt / 0.24f) : cx;
            float y = tt < 0.24f ? showcase.y0 + (cy - showcase.y0) * UiUtil.easeOutCubic(tt / 0.24f) : cy;
            float sc = tt < 0.24f ? 0.65f + 0.54f * UiUtil.easeOutBack(tt / 0.24f) : (tt > 0.78f ? 1.15f - (tt - 0.78f) * 0.9f : 1.15f);
            float al = tt > 0.78f ? 1f - (tt - 0.78f) / 0.22f : 1f;
            c.save(); c.translate(x, y); c.scale(sc, sc);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.2f * dp);
            p.setColor(UiUtil.withAlpha(showcase.col, (int) (140 * al)));
            c.drawRoundRect(-40f * dp, -56f * dp, 40f * dp, 56f * dp, 12f * dp, 12f * dp, p);
            drawCardFace(c, new RectF(-36f * dp, -50f * dp, 36f * dp, 50f * dp), showcase.card, true, false, dp, 1.0f);
            c.restore();

            p.setTextSize(11f * dp);
            float bwCap = p.measureText(showcase.caption) + 22f * dp;
            RectF capR = new RectF(cx - bwCap / 2f, cy + 58f * dp, cx + bwCap / 2f, cy + 80f * dp);
            p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(0xFF0D1624, (int) (230 * al))); c.drawRoundRect(capR, 8f * dp, 8f * dp, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.4f * dp); p.setColor(UiUtil.withAlpha(BRASS, (int) (210 * al))); c.drawRoundRect(capR, 8f * dp, 8f * dp, p);
            p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(UiUtil.sansBold());
            p.setColor(UiUtil.withAlpha(0xFFF7DFAB, (int) (255 * al)));
            c.drawText(showcase.caption, cx, capR.centerY() + 3.5f * dp, p);
        }

        // 前景多层次战斗特效层
        drawForegroundFx(c, dp);

        // 濒毁柔和红框警示
        if (me.alive && me.hp <= 1 && !engine.gameOver) {
            int al = (int) (42 + 34 * (0.5f + 0.5f * Math.sin(animTime * 5.2f)));
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(16f * dp);
            p.setColor(UiUtil.withAlpha(CORAL, al)); c.drawRect(0, 0, w, h, p);
        }

        // 顶层信息浮层
        drawTopModals(c, w, h, midX, dp);
        c.restore();

        if (engine.gameOver && pacedQueue.isEmpty()) drawGameOverModal(c, me, dp);
    }

    /** 绘制带实时尾焰、装备力场、受击闪白、闪避残影与坠毁旋转的实体飞船模型 */
    private void drawDynamicShip(Canvas c, int seat, float dp) {
        PlayerState ps = engine.players[seat];
        ShipRig r = rigs[seat];
        if (!ps.alive && (!r.destroying || r.destroyT >= 1f)) return;

        PointF pos = shipPos(seat);
        float sz = shipSizes[seat];
        Bitmap bmp = shipBmps.get(ps.general.shipShape);

        // 闪避残影
        for (float[] g : r.ghosts) {
            c.save(); c.translate(g[0], g[1]); c.rotate((float) Math.toDegrees(g[2]));
            bmpPaint.setAlpha((int) (g[3] * 180));
            bmpPaint.setColorFilter(new PorterDuffColorFilter(CYAN, PorterDuff.Mode.SRC_ATOP));
            if (bmp != null) c.drawBitmap(bmp, null, new RectF(-sz / 2f, -sz / 2f, sz / 2f, sz / 2f), bmpPaint);
            bmpPaint.setColorFilter(null); bmpPaint.setAlpha(255);
            c.restore();
        }

        // 可选目标环绕星轨准星
        if (isTargetableNow(seat)) {
            float pulse = 1f + 0.08f * (float) Math.sin(animTime * 7f);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2f * dp); p.setColor(hover == seat ? CORAL : EMERALD);
            p.setPathEffect(new DashPathEffect(new float[]{8f * dp, 6f * dp}, -animTime * 28f * dp));
            c.drawCircle(pos.x, pos.y, sz * 0.56f * pulse, p);
            p.setPathEffect(null);
        }

        c.save();
        c.translate(pos.x, pos.y);
        c.rotate((float) Math.toDegrees(r.curAngle + r.tilt * 0.25f));
        float alpha = r.destroying ? Math.max(0f, 1f - r.destroyT) : 1f;
        float sc = r.destroying ? (1f - r.destroyT * 0.28f) : 1f;
        c.scale(sc, sc);

        // 动态双引擎离子尾焰
        if (ps.alive) {
            float flicker = ps.hp == 1 ? (0.4f + 0.6f * rng.nextFloat()) : (0.78f + 0.22f * (float) Math.sin(animTime * 18f + seat * 3f));
            float lenMul = (ps.drunk ? 1.55f : 1.0f) * flicker;
            int flameCol = ps.drunk ? BRASS_SOFT : ps.general.accentColor;
            float[] ys = "carrier".equals(ps.general.shipShape) ? new float[]{-0.21f, -0.09f, 0.09f, 0.21f} : new float[]{-0.15f, 0.15f};
            for (float ny : ys) {
                float ex = -sz * 0.42f, ey = ny * sz, flen = sz * 0.28f * lenMul, fw = sz * 0.075f;
                Path fl = new Path();
                fl.moveTo(ex, ey - fw); fl.lineTo(ex - flen, ey); fl.lineTo(ex, ey + fw); fl.close();
                p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(flameCol, 175)); c.drawPath(fl, p);
                Path core = new Path();
                core.moveTo(ex, ey - fw * 0.48f); core.lineTo(ex - flen * 0.58f, ey); core.lineTo(ex, ey + fw * 0.48f); core.close();
                p.setColor(0xEEFFF9EB); c.drawPath(core, p);
            }
        }

        // 实体飞船高精度精灵图
        RectF dst = new RectF(-sz / 2f, -sz / 2f, sz / 2f, sz / 2f);
        bmpPaint.setAlpha((int) (255 * alpha));
        if (bmp != null) c.drawBitmap(bmp, null, dst, bmpPaint);

        // 受击白炽高亮闪帧
        if (r.hitFlash > 0.04f && bmp != null) {
            bmpPaint.setAlpha((int) (220 * r.hitFlash * alpha));
            bmpPaint.setColorFilter(new PorterDuffColorFilter(r.hitFlash > 0.5f ? 0xFFFFFFFF : CORAL, PorterDuff.Mode.SRC_ATOP));
            c.drawBitmap(bmp, null, dst, bmpPaint);
            bmpPaint.setColorFilter(null);
        }
        bmpPaint.setAlpha(255);

        // 装备实体力场与蓄能外弧
        if (ps.alive) {
            if (ps.armor != null) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2f * dp);
                p.setColor(UiUtil.withAlpha("renwang".equals(ps.armor.def.id) ? 0xFF8CA4BE : CYAN, 145));
                c.drawArc(-sz * 0.54f, -sz * 0.54f, sz * 0.54f, sz * 0.54f, -62f, 124f, false, p);
            }
            if (ps.horsePlus != null || ps.horseMinus != null) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); p.setColor(0x99E7C67D);
                c.drawLine(-sz * 0.46f, -sz * 0.34f, -sz * 0.68f, -sz * 0.40f, p);
                c.drawLine(-sz * 0.46f, sz * 0.34f, -sz * 0.68f, sz * 0.40f, p);
            }
            if (ps.drunk) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.2f * dp);
                p.setColor(UiUtil.withAlpha(BRASS_SOFT, (int) (130 + 95 * Math.sin(animTime * 8f))));
                c.drawCircle(0, 0, sz * 0.52f, p);
            }
        }
        c.restore();

        // 战舰上方对话气泡
        if (ps.bubbleTimer > 0f && !ps.bubbleText.isEmpty() && ps.alive) {
            float bx = pos.x, by = pos.y - sz * 0.56f - 10f * dp;
            p.setTextSize(10f * dp); p.setTypeface(UiUtil.sansBold());
            float bw2 = p.measureText(ps.bubbleText) + 18f * dp;
            RectF br = new RectF(bx - bw2 / 2f, by - 10f * dp, bx + bw2 / 2f, by + 10f * dp);
            p.setStyle(Paint.Style.FILL); p.setColor(0xF5F5EFE2); c.drawRoundRect(br, 6f * dp, 6f * dp, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.2f * dp); p.setColor(0xFF1A2233); c.drawRoundRect(br, 6f * dp, 6f * dp, p);
            p.setStyle(Paint.Style.FILL); p.setColor(0xFF1A2233); p.setTextAlign(Paint.Align.CENTER);
            c.drawText(ps.bubbleText, bx, by + 3.5f * dp, p);
        }
    }

    private void drawRadarRaid(Canvas c, RadarRaidFx rr, float dp) {
        float t0 = 1f - UiUtil.clamp01(rr.life / rr.maxLife);
        float al = t0 > 0.72f ? (1f - t0) / 0.28f : 1f;
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.2f * dp); p.setColor(UiUtil.withAlpha(CORAL, (int) (95 * al)));
        for (int k = 1; k <= 3; k++) c.drawCircle(rr.cx, rr.cy, rr.maxR * k / 3f, p);
        p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(CORAL, (int) (45 * al)));
        c.drawArc(rr.cx - rr.maxR, rr.cy - rr.maxR, rr.cx + rr.maxR, rr.cy + rr.maxR, t0 * 320f, 48f, true, p);
        // 3 艘暗影敌群楔形编队虚影掠阵
        p.setColor(UiUtil.withAlpha(0xFFFF8E78, (int) (210 * al)));
        for (int i = 0; i < 3; i++) {
            float x = rr.squadX[i], y = rr.squadY[i], s = 18f * dp;
            Path sh = new Path();
            sh.moveTo(x + s, y); sh.lineTo(x - s * 0.7f, y - s * 0.55f); sh.lineTo(x - s * 0.35f, y); sh.lineTo(x - s * 0.7f, y + s * 0.55f); sh.close();
            c.drawPath(sh, p);
        }
    }

    private void drawGardenArray(Canvas c, GardenArrayFx ga, float dp) {
        float t0 = 1f - UiUtil.clamp01(ga.life / ga.maxLife);
        float al = t0 > 0.7f ? (1f - t0) / 0.3f : Math.min(1f, t0 * 4f);
        float rad = (60f + 130f * UiUtil.easeOutCubic(t0)) * dp;
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.4f * dp); p.setColor(UiUtil.withAlpha(EMERALD, (int) (185 * al)));
        c.drawCircle(ga.cx, ga.cy, rad, p);
        for (int s = 0; s < 4; s++) {
            if (engine.players[s].alive) {
                PointF sp = shipPos(s);
                p.setStrokeWidth(2.6f * dp * al); p.setColor(UiUtil.withAlpha(EMERALD, (int) (155 * al)));
                c.drawLine(ga.cx, ga.cy, sp.x, sp.y, p);
            }
        }
    }

    private void drawForegroundFx(Canvas c, float dp) {
        // 飞牌
        for (FlyingCard f : flying) {
            float e = UiUtil.easeOutCubic(Math.min(1f, f.t));
            float x = f.x0 + (f.x1 - f.x0) * e;
            float y = f.y0 + (f.y1 - f.y0) * e - (float) Math.sin(e * Math.PI) * 18f * dp;
            c.save(); c.translate(x, y); c.rotate(f.rot0 * (1f - e));
            if (f.card != null) drawCardFace(c, new RectF(-24f * dp, -34f * dp, 24f * dp, 34f * dp), f.card, false, false, dp, 0.78f);
            else UiUtil.drawPaperCard(c, new RectF(-22f * dp, -32f * dp, 22f * dp, 32f * dp), 6f * dp, 0xFF192B44, BRASS, 1.6f * dp, 2f * dp, p);
            c.restore();
        }
        // 反制劈裂卡（左右两半旋转分离淡出）
        for (SplitCardFx sc : splitCards) {
            float t0 = 1f - UiUtil.clamp01(sc.life / sc.maxLife);
            float sep = 42f * dp * UiUtil.easeOutCubic(t0);
            float al = 1f - t0;
            for (int side = -1; side <= 1; side += 2) {
                int save = c.saveLayerAlpha(sc.x - 100f * dp, sc.y - 100f * dp, sc.x + 100f * dp, sc.y + 100f * dp, (int) (255 * al));
                c.translate(sc.x + side * sep, sc.y + t0 * 16f * dp);
                c.rotate(side * t0 * 32f);
                c.clipRect(side < 0 ? -42f * dp : 0f, -56f * dp, side < 0 ? 0f : 42f * dp, 56f * dp);
                drawCardFace(c, new RectF(-34f * dp, -48f * dp, 34f * dp, 48f * dp), sc.card, true, false, dp, 0.95f);
                c.restoreToCount(save);
            }
        }
        // 禁航黄铜星锚从天而降
        for (AnchorDropFx ad : anchorDrops) {
            float t0 = 1f - UiUtil.clamp01(ad.life / ad.maxLife);
            float dropY = ad.y - (1f - UiUtil.easeOutCubic(Math.min(1f, t0 * 2.5f))) * 90f * dp;
            float al = t0 > 0.72f ? (1f - t0) / 0.28f : 1f;
            float r = 24f * dp;
            c.save(); c.translate(ad.x, dropY);
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(3.6f * dp);
            p.setColor(UiUtil.withAlpha(BRASS_SOFT, (int) (245 * al)));
            c.drawLine(0, -r, 0, r, p);
            c.drawLine(-r * 0.65f, -r * 0.45f, r * 0.65f, -r * 0.45f, p);
            c.drawArc(-r * 0.85f, -r * 0.25f, r * 0.85f, r * 0.95f, 18f, 144f, false, p);
            c.drawCircle(0, -r * 1.15f, r * 0.22f, p);
            c.restore();
        }
        // 速射令黄铜装填刻度环
        for (ScanRingFx sr : scanRings) {
            float t0 = 1f - UiUtil.clamp01(sr.life / sr.maxLife);
            float al = t0 > 0.72f ? (1f - t0) / 0.28f : 1f;
            float rad = (44f + 16f * t0) * dp;
            c.save(); c.translate(sr.x, sr.y); c.rotate(t0 * 220f);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.4f * dp); p.setColor(UiUtil.withAlpha(BRASS_SOFT, (int) (220 * al)));
            p.setPathEffect(new DashPathEffect(new float[]{10f * dp, 6f * dp}, 0));
            c.drawCircle(0, 0, rad, p); p.setPathEffect(null);
            c.restore();
        }
        // 追踪导弹弧线尾迹
        for (MissileFx m : missiles) {
            if (m.trail.size() > 1) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
                for (int i = 1; i < m.trail.size(); i++) {
                    float frac = (float) i / m.trail.size();
                    p.setColor(UiUtil.withAlpha(frac > 0.65f ? 0xFFFFD48A : m.col, (int) (210 * frac)));
                    p.setStrokeWidth((1.8f + frac * 5.8f) * dp);
                    PointF a0 = m.trail.get(i - 1), a1 = m.trail.get(i);
                    c.drawLine(a0.x, a0.y, a1.x, a1.y, p);
                }
                PointF hd = m.trail.get(m.trail.size() - 1);
                p.setStyle(Paint.Style.FILL); p.setColor(0xFFFFF8E6);
                c.drawCircle(hd.x, hd.y, 5.2f * dp, p);
            }
        }
        // 多层光束
        for (BeamFx b : beams) {
            float a = UiUtil.clamp01(b.life / b.maxLife);
            float mx = (b.x1 + b.x2) / 2f + (b.kind == 1 ? 18f * dp : 0f);
            float my = (b.y1 + b.y2) / 2f - (b.kind == 1 ? 28f * dp : 0f);
            Path bp = new Path(); bp.moveTo(b.x1, b.y1); bp.quadTo(mx, my, b.x2, b.y2);
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(b.width * 2.0f * a); p.setColor(UiUtil.withAlpha(b.col, (int) (95 * a))); c.drawPath(bp, p);
            if (b.kind == 1) p.setPathEffect(new DashPathEffect(new float[]{10f * dp, 7f * dp}, -animTime * 95f * dp));
            p.setStrokeWidth(b.width * 1.0f * a); p.setColor(UiUtil.withAlpha(b.kind == 4 ? BRASS_SOFT : b.col, (int) (215 * a))); c.drawPath(bp, p);
            p.setPathEffect(null);
            p.setStrokeWidth(b.width * 0.42f * a); p.setColor(UiUtil.withAlpha(0xFFFFF9EB, (int) (248 * a))); c.drawPath(bp, p);
        }
        // 电弧
        for (ArcFx ar : arcs) {
            float a = UiUtil.clamp01(ar.life / ar.maxLife);
            Path ap = new Path();
            for (int i = 0; i < ar.xs.length; i++) if (i == 0) ap.moveTo(ar.xs[i], ar.ys[i]); else ap.lineTo(ar.xs[i], ar.ys[i]);
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(3.8f * dp * a); p.setColor(UiUtil.withAlpha(ar.col, (int) (185 * a))); c.drawPath(ap, p);
            p.setStrokeWidth(1.5f * dp * a); p.setColor(UiUtil.withAlpha(0xFFFFF9EB, (int) (245 * a))); c.drawPath(ap, p);
        }
        // 十字星芒爆闪
        for (FlashFx fl : flashes) {
            float a = UiUtil.clamp01(fl.life / fl.maxLife), rad = fl.r * (1.2f - 0.4f * a);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(fl.x, fl.y, Math.max(1f, rad),
                new int[]{UiUtil.withAlpha(0xFFFFFDF5, (int) (255 * a)), UiUtil.withAlpha(fl.col, (int) (175 * a)), 0x00000000},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(fl.x, fl.y, rad, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2f * dp * a); p.setColor(UiUtil.withAlpha(0xFFFFF8E8, (int) (235 * a)));
            c.drawLine(fl.x - rad * 1.1f, fl.y, fl.x + rad * 1.1f, fl.y, p);
            c.drawLine(fl.x, fl.y - rad * 1.1f, fl.x, fl.y + rad * 1.1f, p);
        }
        // 流星雨
        for (MeteorFx m : meteors) {
            float a = UiUtil.clamp01(m.life / m.maxLife);
            float mag = (float) Math.hypot(m.vx, m.vy);
            float tx = m.x - m.vx / mag * m.len, ty = m.y - m.vy / mag * m.len;
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(m.w * a);
            p.setShader(new LinearGradient(m.x, m.y, tx, ty,
                UiUtil.withAlpha(0xFFFFF7DF, (int) (255 * a)), 0x00000000, Shader.TileMode.CLAMP));
            c.drawLine(m.x, m.y, tx, ty, p);
            p.setShader(null);
            p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(0xFFFFFBF0, (int) (255 * a)));
            c.drawCircle(m.x, m.y, m.w * 0.65f * a, p);
        }
        // 波纹、护盾弧幕、六角晶格、封锁环、传送门
        for (WaveFx wv : waves) {
            float t0 = 1f - UiUtil.clamp01(wv.life / wv.maxLife);
            float rad = wv.r0 + (wv.r1 - wv.r0) * UiUtil.easeOutCubic(t0);
            c.save(); c.translate(wv.x, wv.y);
            if (wv.mode == 5) {
                c.rotate((float) Math.toDegrees(wv.aimAngle));
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((1f - t0) * 6.5f * dp);
                p.setColor(UiUtil.withAlpha(wv.col, (int) ((1f - t0) * 245)));
                c.drawArc(-rad, -rad, rad, rad, -58f, 116f, false, p);
                p.setStrokeWidth(2f * dp); p.setColor(UiUtil.withAlpha(0xFFE6F6FF, (int) ((1f - t0) * 200)));
                c.drawArc(-rad * 0.84f, -rad * 0.84f, rad * 0.84f, rad * 0.84f, -46f, 92f, false, p);
            } else if (wv.mode == 1) {
                Path hp = new Path();
                for (int i = 0; i < 6; i++) {
                    double ang = Math.toRadians(60 * i + t0 * 28);
                    float hx = (float) Math.cos(ang) * rad, hy = (float) Math.sin(ang) * rad;
                    if (i == 0) hp.moveTo(hx, hy); else hp.lineTo(hx, hy);
                }
                hp.close();
                p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(wv.col, (int) ((1f - t0) * 42))); c.drawPath(hp, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((1f - t0) * 4.5f * dp); p.setColor(UiUtil.withAlpha(wv.col, (int) ((1f - t0) * 235))); c.drawPath(hp, p);
            } else if (wv.mode == 2) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3f * dp); p.setColor(UiUtil.withAlpha(wv.col, (int) (Math.min(1f, (1f - t0) * 1.4f) * 255)));
                c.drawCircle(0, 0, rad, p);
                c.rotate(t0 * 120f);
                for (int i = 0; i < 4; i++) {
                    double a = i * Math.PI / 2.0;
                    c.drawLine((float) Math.cos(a) * (rad - 8f * dp), (float) Math.sin(a) * (rad - 8f * dp),
                        (float) Math.cos(a) * (rad + 6f * dp), (float) Math.sin(a) * (rad + 6f * dp), p);
                }
            } else if (wv.mode == 3) {
                c.rotate(t0 * 180f);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3f * dp * (1f - t0));
                p.setColor(UiUtil.withAlpha(wv.col, (int) ((1f - t0) * 225)));
                p.setPathEffect(new DashPathEffect(new float[]{8f * dp, 5f * dp}, 0));
                c.drawCircle(0, 0, rad, p); p.setPathEffect(null);
            } else {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((1f - t0) * 4.8f * dp);
                p.setColor(UiUtil.withAlpha(wv.col, (int) ((1f - t0) * 225)));
                c.drawCircle(0, 0, rad, p);
            }
            c.restore();
        }
        // 多形态粒子
        for (Spark sp : sparks) {
            float a = UiUtil.clamp01(sp.life / sp.maxLife);
            if (sp.kind == 0) {
                float mag = Math.max(1f, (float) Math.hypot(sp.vx, sp.vy));
                float len = Math.max(3.5f * dp, mag * 0.045f);
                p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(sp.sz * 0.7f * a); p.setColor(UiUtil.withAlpha(sp.col, (int) (245 * a)));
                c.drawLine(sp.x, sp.y, sp.x - (sp.vx / mag) * len, sp.y - (sp.vy / mag) * len, p);
            } else if (sp.kind == 1) {
                c.save(); c.translate(sp.x, sp.y); c.rotate((float) Math.toDegrees(sp.rot));
                float s = sp.sz * (0.4f + 0.6f * a);
                Path dpth = new Path(); dpth.moveTo(0, -s); dpth.lineTo(s * 0.7f, 0); dpth.lineTo(0, s); dpth.lineTo(-s * 0.7f, 0); dpth.close();
                p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(sp.col, (int) (240 * a))); c.drawPath(dpth, p);
                c.restore();
            } else if (sp.kind == 2) {
                c.save(); c.translate(sp.x, sp.y); c.rotate((float) Math.toDegrees(sp.rot));
                p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(sp.col, (int) (235 * a)));
                c.drawRect(-sp.sz * 0.6f, -sp.sz * 0.35f, sp.sz * 0.6f, sp.sz * 0.35f, p);
                c.restore();
            } else {
                p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(sp.col, (int) (80 * a)));
                c.drawCircle(sp.x, sp.y, sp.sz * (1.6f - 0.6f * a), p);
            }
        }
        // GPU 硬件加色辉光 + Kenney CC0 贴图特效合成层（暗烟衬底 + 加色火光/电弧/法阵/冲击波）
        if (vfxRenderer != null) vfxRenderer.drawForeground(c);
        // 抛物线物理伤害/回复飘字
        for (FloatNumFx fn : floatNums) {
            float a = UiUtil.clamp01(fn.life / fn.maxLife);
            p.setStyle(Paint.Style.FILL); p.setTypeface(UiUtil.serifBold());
            p.setTextAlign(Paint.Align.CENTER); p.setTextSize(22f * dp * (0.85f + 0.3f * a));
            p.setColor(UiUtil.withAlpha(0xFF0A101A, (int) (220 * a)));
            c.drawText(fn.text, fn.x + 1.5f * dp, fn.y + 1.5f * dp, p);
            p.setColor(UiUtil.withAlpha(fn.col, (int) (255 * a)));
            c.drawText(fn.text, fn.x, fn.y, p);
        }
        // 动作印记标牌
        for (StampFx s : stamps) {
            float t0 = 1f - UiUtil.clamp01(s.life / s.maxLife);
            float sc = t0 < 0.16f ? 1.8f - (t0 / 0.16f) * 0.85f : (t0 < 0.28f ? 0.95f + (t0 - 0.16f) / 0.12f * 0.07f : 1.02f);
            float alpha = t0 > 0.72f ? 1f - (t0 - 0.72f) / 0.28f : 1f;
            c.save(); c.translate(s.x, s.y); c.rotate((float) Math.toDegrees(s.rot)); c.scale(sc, sc);
            p.setTypeface(UiUtil.serifBold()); p.setTextSize(16f * dp);
            float tw = Math.max(70f * dp, p.measureText(s.text) + 26f * dp);
            RectF sr = new RectF(-tw / 2f, -17f * dp, tw / 2f, 17f * dp);
            p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(0xFF0D1624, (int) (232 * alpha))); c.drawRoundRect(sr, 9f * dp, 9f * dp, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.4f * dp); p.setColor(UiUtil.withAlpha(s.col, (int) (255 * alpha))); c.drawRoundRect(sr, 9f * dp, 9f * dp, p);
            p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(0xFFFFF4DF, (int) (255 * alpha)));
            p.setTextAlign(Paint.Align.CENTER); c.drawText(s.text, 0, 5.5f * dp, p);
            c.restore();
        }
    }

    private void drawTopModals(Canvas c, int w, int h, float midX, float dp) {
        if (showLog) {
            float ll = seatRects[3].right + 10f * dp;
            RectF lr = new RectF(ll, seatRects[2].bottom + 8f * dp, ll + 228f * dp, seatRects[2].bottom + 186f * dp);
            UiUtil.drawPaperCard(c, lr, 11f * dp, 0xF5101B2C, BRASS, 1.8f * dp, 3f * dp, p);
            p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(UiUtil.sansBold()); p.setTextSize(10.5f * dp); p.setColor(0xFFE1E7F0);
            int st = Math.max(0, engine.logs.size() - 8);
            float ly = lr.top + 20f * dp;
            for (int i = st; i < engine.logs.size(); i++) {
                String txt = engine.logs.get(i);
                if (txt.length() > 19) txt = txt.substring(0, 19) + "…";
                c.drawText("· " + txt, lr.left + 10f * dp, ly, p);
                ly += 20f * dp;
            }
        }
        if (inspectSeat >= 0 && inspectSeat < 4) {
            c.drawColor(0x70080E18);
            PlayerState ip = engine.players[inspectSeat];
            float bw = Math.min(316f * dp, w * 0.56f), bh = 178f * dp;
            RectF box = new RectF(midX - bw / 2f, h * 0.23f, midX + bw / 2f, h * 0.23f + bh);
            UiUtil.drawPaperCard(c, box, 12f * dp, 0xFA0E1827, BRASS, 2f * dp, 4f * dp, p);
            drawCornerTicks(c, box, BRASS_SOFT, 8f * dp, 1.4f * dp);
            Bitmap bmp = shipBmps.get(ip.general.shipShape);
            if (bmp != null) c.drawBitmap(bmp, null, new RectF(box.left + 14f * dp, box.top + 12f * dp, box.left + 58f * dp, box.top + 56f * dp), bmpPaint);
            p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(UiUtil.serifBold()); p.setColor(CARD_IVORY); p.setTextSize(16f * dp);
            c.drawText(ip.general.name + " · " + ip.general.shipClass, box.left + 64f * dp, box.top + 27f * dp, p);
            boolean sr = ip.isHuman || ip.revealedRole || !ip.alive;
            p.setTypeface(UiUtil.sansBold()); p.setColor(sr ? ip.role.color : 0xFF98A9BF); p.setTextSize(10.5f * dp);
            String dTxt = ip.seat == 0 ? "己方战舰" : "与你距离 " + engine.distance(0, ip.seat);
            c.drawText("身份：" + (sr ? ip.role.label : "暗置") + "  耐久：" + ip.hp + "/" + ip.maxHp + "  " + dTxt, box.left + 64f * dp, box.top + 44f * dp, p);
            SkillDef sk = ip.general.skills[0];
            p.setColor(BRASS_SOFT); p.setTextSize(11f * dp);
            c.drawText("招牌技【" + sk.name + "】", box.left + 16f * dp, box.top + 74f * dp, p);
            p.setColor(IVORY_DIM); p.setTextSize(10.5f * dp);
            c.drawText(sk.shortText, box.left + 16f * dp, box.top + 92f * dp, p);
            p.setColor(0xFF8CD0E4); p.setTextSize(10.5f * dp);
            String eqAll = buildEquipSummary(ip);
            c.drawText("装备：" + (eqAll.isEmpty() ? "暂无" : eqAll), box.left + 16f * dp, box.top + 122f * dp, p);
            p.setColor(0xC0D49A38); p.setTextAlign(Paint.Align.RIGHT); p.setTextSize(9.5f * dp);
            c.drawText("点击任意处关闭", box.right - 14f * dp, box.bottom - 12f * dp, p);
        }
        if (showRules) {
            c.drawColor(0x82080E18);
            float bw = Math.min(410f * dp, w * 0.72f), bh = 236f * dp;
            RectF box = new RectF(midX - bw / 2f, h * 0.16f, midX + bw / 2f, h * 0.16f + bh);
            UiUtil.drawPaperCard(c, box, 14f * dp, 0xFA0D1624, BRASS, 2f * dp, 5f * dp, p);
            drawCornerTicks(c, box, BRASS_SOFT, 10f * dp, 1.5f * dp);
            p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(UiUtil.serifBold()); p.setColor(CARD_IVORY); p.setTextSize(17f * dp);
            c.drawText("星海四舰 · 一分钟上手", midX, box.top + 28f * dp, p);
            String[] lines = {
                "旗舰（5耐久，开局亮明）：击沉全部叛军与独行客获胜",
                "叛军×2（4耐久）：联手击沉旗舰即胜；击破叛军摸 3 牌",
                "独行客（4耐久）：活到最后与旗舰单挑并击沉旗舰获胜",
                "摸2牌→出牌限1炮→弃至耐久，第9轮起多摸1，第11轮起伤害+1",
                "距离：相邻距 1、对角距 2；武器改射程，引擎改距离",
                "秘诀：卡面副标即用途；敌舰右上标距离；【反制】可截断战术"
            };
            p.setTextAlign(Paint.Align.LEFT); p.setTypeface(UiUtil.sansBold()); p.setColor(IVORY_DIM); p.setTextSize(10.5f * dp);
            float ly = box.top + 60f * dp;
            for (String ln : lines) { c.drawText("• " + ln, box.left + 18f * dp, ly, p); ly += 24f * dp; }
            p.setTextAlign(Paint.Align.CENTER); p.setColor(BRASS_SOFT); p.setTextSize(10f * dp);
            c.drawText("点击其他区域关闭", midX + 60f * dp, box.bottom - 21f * dp, p);
            difficultyBtn.set(box.left + 16f * dp, box.bottom - 42f * dp, box.left + 114f * dp, box.bottom - 8f * dp);
            drawDarkBtn(c, difficultyBtn, "AI · " + difficulties[engine.difficulty] + "  ›", BRASS, 0xFF101724, dp, 11f * dp);
        }
    }

    private void drawGameOverModal(Canvas c, PlayerState me, float dp) {
        c.drawColor(0x990A101B);
        UiUtil.drawPaperCard(c, modalRect, 20f * dp, CARD_IVORY, BRASS, 2.8f * dp, 6f * dp, p);
        UiUtil.drawSeal(c, modalRect.centerX(), modalRect.top + 42f * dp, 48f * dp, "终", engine.winningTeam == null ? 0xFF64748A : engine.winningTeam.color, true, p);
        p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(UiUtil.serifBold()); p.setColor(0xFF1A2233); p.setTextSize(22f * dp);
        c.drawText(engine.winnerText, modalRect.centerX(), modalRect.top + 96f * dp, p);
        p.setTypeface(UiUtil.sansBold()); p.setColor(0xFF566073); p.setTextSize(12.5f * dp);
        c.drawText("你的身份：" + me.role.label + " · 战舰：" + me.general.name + "（" + me.general.shipClass + "）", modalRect.centerX(), modalRect.top + 124f * dp, p);
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < 4; i++) { if (i > 0) all.append("  "); all.append(engine.players[i].general.name).append("(").append(engine.players[i].role.seal).append(")"); }
        c.drawText(all.toString(), modalRect.centerX(), modalRect.top + 146f * dp, p);
        UiUtil.drawButton(c, modalRetry, "再来一航", CORAL, CARD_IVORY, 2f * dp, 3f * dp, 0f, p, 14f * dp);
        UiUtil.drawButton(c, modalHome, "返回大厅", 0xFFE5DECF, 0xFF1A2233, 2f * dp, 3f * dp, 0f, p, 14f * dp);
    }

    private String buildEquipSummary(PlayerState ps) {
        List<String> list = new ArrayList<>();
        if (ps.weapon != null) list.add(ps.weapon.def.name);
        if (ps.armor != null) list.add(ps.armor.def.name);
        if (ps.horsePlus != null) list.add("远距+1");
        if (ps.horseMinus != null) list.add("追击-1");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) { if (i > 0) sb.append(" · "); sb.append(list.get(i)); }
        return sb.toString();
    }

    private void drawDarkBtn(Canvas c, RectF r, String txt, int bg, int fg, float dp, float tsz) {
        p.setStyle(Paint.Style.FILL); p.setColor(bg); c.drawRoundRect(r, 9f * dp, 9f * dp, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); p.setColor(0xB8D49A38);
        c.drawRoundRect(r, 9f * dp, 9f * dp, p);
        p.setStyle(Paint.Style.FILL); p.setColor(fg);
        p.setTypeface(UiUtil.sansBold()); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(tsz);
        Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText(txt, r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2f, p);
    }

    private void drawSeat(Canvas c, PlayerState ps, RectF r, boolean isTurn, boolean isTargetable, float dp) {
        float sx = ps.shakeT > 0f ? (float) Math.sin(ps.shakeT * 38f) * 5f * dp * ps.shakeT : 0f;
        c.save(); c.translate(sx, 0f);

        int border = isTargetable ? (hover == ps.seat ? CORAL : EMERALD) : (isTurn ? BRASS : 0x7A7488A4);
        int bg = ps.alive ? 0xEB121E30 : 0xBC0F1521;
        p.setStyle(Paint.Style.FILL); p.setColor(bg); c.drawRoundRect(r, 11f * dp, 11f * dp, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((isTargetable || isTurn ? 2.4f : 1.4f) * dp);
        p.setColor(border); c.drawRoundRect(r, 11f * dp, 11f * dp, p);
        drawCornerTicks(c, r, isTargetable ? (hover == ps.seat ? CORAL : EMERALD) : (isTurn ? BRASS_SOFT : 0x55D49A38), 6f * dp, 1.3f * dp);

        if (ps.healGlow > 0.05f) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4f * dp * ps.healGlow); p.setColor(UiUtil.withAlpha(EMERALD, (int) (185 * ps.healGlow)));
            c.drawRoundRect(r.left - 3f * dp, r.top - 3f * dp, r.right + 3f * dp, r.bottom + 3f * dp, 13f * dp, 13f * dp, p);
        }
        if (ps.flashT > 0.05f) {
            p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(CORAL, (int) (115 * ps.flashT)));
            c.drawRoundRect(r, 11f * dp, 11f * dp, p);
        }

        float tx = r.left + 11f * dp;
        p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(UiUtil.serifBold()); p.setColor(ps.alive ? CARD_IVORY : 0xFF7C8899); p.setTextSize(13.5f * dp);
        c.drawText(ps.general.name, tx, r.top + 19f * dp, p);

        boolean showRole = ps.isHuman || ps.revealedRole || !ps.alive;
        p.setTypeface(UiUtil.sansBold()); p.setColor(showRole ? ps.role.color : 0xFF98A9BF); p.setTextSize(9.5f * dp);
        c.drawText((showRole ? ps.role.label : "暗置") + " · 牌 " + ps.hand.size(), tx, r.top + 33f * dp, p);

        if (ps.seat != 0 && ps.alive) {
            int dVal = engine.distance(0, ps.seat);
            RectF dr = new RectF(r.right - 32f * dp, r.top + 7f * dp, r.right - 6f * dp, r.top + 21f * dp);
            p.setStyle(Paint.Style.FILL); p.setColor(isTargetable ? 0xFF28765E : 0xD80D1624); c.drawRoundRect(dr, 5f * dp, 5f * dp, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1f * dp); p.setColor(isTargetable ? EMERALD : 0x7AD49A38); c.drawRoundRect(dr, 5f * dp, 5f * dp, p);
            p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER); p.setColor(isTargetable ? CARD_IVORY : BRASS_SOFT); p.setTextSize(8.8f * dp);
            c.drawText("距" + dVal, dr.centerX(), dr.centerY() + 3f * dp, p);
            if (selectedCard != null && ps.armor != null) UiUtil.drawSeal(c, r.right - 15f*dp, r.bottom-13f*dp, 15f*dp, "甲", BRASS, true, p);
        }
        if (!ps.judges.isEmpty() && ps.alive) UiUtil.drawSeal(c, r.right - 15f * dp, r.top + 34f * dp, 15f * dp, "禁", BRASS, true, p);
        if (ps.drunk && ps.alive) UiUtil.drawSeal(c, r.right - (!ps.judges.isEmpty() ? 33f : 15f) * dp, r.top + 34f * dp, 15f * dp, "蓄", AMBER, true, p);

        // 菱形耐久格
        float hpY = r.top + 47f * dp;
        for (int i = 0; i < ps.maxHp; i++) {
            float hx = r.left + 14f * dp + i * 13f * dp;
            c.save(); c.translate(hx, hpY); c.rotate(45f);
            p.setStyle(Paint.Style.FILL);
            p.setColor(i < ps.hp ? (ps.hp == 1 ? CORAL : EMERALD) : 0x28F5EFE2);
            c.drawRect(-3.5f * dp, -3.5f * dp, 3.5f * dp, 3.5f * dp, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1f * dp);
            p.setColor(i < ps.hp ? 0xCCF5EFE2 : 0x55F5EFE2);
            c.drawRect(-3.5f * dp, -3.5f * dp, 3.5f * dp, 3.5f * dp, p);
            c.restore();
        }

        SkillDef sk = ps.general.skills[0];
        String eqAll = buildEquipSummary(ps);
        p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.LEFT); p.setTypeface(UiUtil.sansBold());
        if (ps.seat == 2) {
            p.setColor(0xFFC8D5E4); p.setTextSize(9f * dp);
            c.drawText("技：" + sk.name + " · " + sk.badgeText, r.left + 96f * dp, r.top + 49f * dp, p);
            if (!eqAll.isEmpty()) { p.setColor(0xFF8CD0E4); c.drawText("装：" + eqAll, r.left + 96f * dp, r.top + 33f * dp, p); }
        } else {
            p.setColor(BRASS_SOFT); p.setTextSize(9.2f * dp);
            c.drawText("【" + sk.name + "】", r.left + 9f * dp, r.top + 66f * dp, p);
            p.setColor(0xFFC5D1E0); p.setTextSize(8.8f * dp);
            c.drawText(sk.badgeText, r.left + 10f * dp, r.top + 80f * dp, p);
            if (!eqAll.isEmpty()) {
                p.setColor(0xFF8CD0E4); p.setTextSize(8.8f * dp);
                c.drawText("装：" + eqAll, r.left + 10f * dp, r.bottom - 9f * dp, p);
            }
        }
        if (!ps.alive) {
            c.save(); c.translate(r.centerX(), r.centerY()); c.rotate(-12f);
            UiUtil.drawSeal(c, 0, 0, 36f * dp, "毁", CORAL, false, p);
            c.restore();
        }
        c.restore();
    }

    private void drawCardFace(Canvas c, RectF r, CardInst card, boolean highlight, boolean dimmed, float dp, float textScale) {
        int save = dimmed ? c.saveLayerAlpha(r.left - 4f * dp, r.top - 4f * dp, r.right + 4f * dp, r.bottom + 6f * dp, 115) : c.save();
        UiUtil.drawPaperCard(c, r, 9f * dp, CARD_IVORY, highlight ? BRASS : 0xFF222E40,
            (highlight ? 2.6f : 1.7f) * dp, 3f * dp, p);
        p.setStyle(Paint.Style.FILL); p.setColor(card.def.color);
        c.drawRoundRect(r.left + 4f * dp, r.top + 4f * dp, r.right - 4f * dp, r.top + 8f * dp, 2f * dp, 2f * dp, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.0f * dp); p.setColor(UiUtil.withAlpha(card.def.color, 90));
        c.drawRoundRect(r.left + 4f * dp, r.top + 10f * dp, r.right - 4f * dp, r.bottom - 4f * dp, 5f * dp, 5f * dp, p);

        // 23 张牌各自专属的铜版蚀刻星图徽纹与特殊边框饰件
        if (r.width() >= 52f * dp) {
            CardArt.drawCardEmblem(c, card.def.id, r.centerX(), r.top + r.height() * 0.48f, r.width() * 0.72f, card.def.color, dp, p);
            CardArt.drawCardFrameAccent(c, r, card, highlight, dp, p);
        }

        p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(UiUtil.sansBold()); p.setColor(card.suit.color); p.setTextSize(10f * dp * textScale);
        c.drawText(card.suit.glyph + card.rankLabel(), r.left + 6f * dp, r.top + 21f * dp, p);
        String kLbl = card.def.kind == CardKind.BASIC ? "基" : card.def.kind == CardKind.TRICK ? "术" : "装";
        p.setTextAlign(Paint.Align.RIGHT); p.setColor(0x74202A3A); p.setTextSize(8.5f * dp * textScale);
        c.drawText(kLbl, r.right - 6f * dp, r.top + 20f * dp, p);

        p.setTextAlign(Paint.Align.CENTER); p.setTypeface(UiUtil.serifBold()); p.setColor(card.def.color);
        String nm = card.def.name;
        float nsz = nm.length() <= 2 ? 17.5f : nm.length() == 3 ? 13.5f : 11.2f;
        p.setTextSize(nsz * dp * textScale);
        c.drawText(nm, r.centerX(), r.top + r.height() * 0.49f, p);

        if (card.def.tag != null && !card.def.tag.isEmpty() && r.width() >= 54f * dp) {
            p.setTypeface(UiUtil.sansBold()); p.setColor(0xFF47413B); p.setTextSize(8f * dp * textScale);
            c.drawText(card.def.tag, r.centerX(), r.top + r.height() * 0.67f, p);
        }
        UiUtil.drawSeal(c, r.centerX(), r.bottom - 15f * dp, 16f * dp, card.def.seal, card.def.color, true, p);
        c.restoreToCount(save);
    }

    private SkillDef findActiveSkill(PlayerState p) {
        for (SkillDef s : p.general.skills) if (s.active) return s;
        return null;
    }

    private boolean canConvert(CardInst c) {
        return c != null && "chifeng".equals(engine.players[0].general.id) && !c.suit.isBlack
            && !"sha".equals(c.def.id) && !"dodge".equals(c.def.id);
    }

    private void explain(int s) {
        PlayerState me = engine.players[0];
        hint = "该目标不符合出牌条件";
        if (s > 0 && engine.players[s].alive && !skillMode) {
            if (convert || "sha".equals(selectedCard.def.id) || "dodge".equals(selectedCard.def.id)) {
                int d = engine.distance(0, s);
                hint = !engine.canUseCardAsSha(me, selectedCard) ? "护盾只能用于防御" :
                    d > me.attackRange() ? "射程 " + me.attackRange() + " · 目标距离 " + d : "主炮次数已用完，可使用速射令";
            } else if ("snatch".equals(selectedCard.def.id)) hint = "掠夺需要距离 1 且目标有牌";
            else if (!engine.needsTarget(selectedCard)) hint = "此牌无需目标，请点出牌";
        }
        hintUntil = animTime + 2.5f;
        audio.invalid();
    }

    private boolean isTargetableNow(int seat) {
        PlayerState me = engine.players[0];
        if (!engine.players[seat].alive) return false;
        if (engine.phase != CardEngine.Phase.PLAY || engine.turnSeat != 0) return false;
        if (skillMode) {
            String gid = me.general.id;
            if ("zhouning".equals(gid)) return seat != 0 && selectedCard != null;
            if ("xingzhuo".equals(gid)) return seat != 0 && selectedCard != null && engine.distance(0, seat) <= 2;
            if ("suwen".equals(gid)) return selectedCard != null && !selectedCard.suit.isBlack && engine.players[seat].hp < engine.players[seat].maxHp;
            return false;
        }
        return selectedCard != null && (convert ? engine.canSha(me, seat) : engine.needsTarget(selectedCard) && engine.isValidTarget(me, selectedCard, seat));
    }

    private boolean hitSeatOrShip(int s, float x, float y) {
        if (seatRects[s].contains(x, y)) return true;
        PointF sp = shipPos(s);
        float rad = shipSizes[s] * 0.56f;
        return Math.hypot(x - sp.x, y - sp.y) <= rad;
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
            downY = y; hover = -1; hintUntil = 0;
            pressed = !showRules && inspectSeat < 0 ? hitHand(x, y) : null;
            return true;
        }
        if (e.getAction() == MotionEvent.ACTION_CANCEL) { pressed = null; hover = -1; return true; }
        if (e.getAction() == MotionEvent.ACTION_MOVE && pressed != null && downY - y > 12f * dp() && engine.phase == CardEngine.Phase.PLAY) {
            if (selectedCard != pressed) convert = false;
            selectedCard = pressed; hover = -1;
            for (int s = 0; s < 4; s++) if (hitSeatOrShip(s, x, y)) hover = s;
        }
        if (e.getAction() != MotionEvent.ACTION_UP) return true;
        CardInst origin = pressed; pressed = null; hover = -1;
        if (origin != null && !engine.players[0].hand.contains(origin)) return true;
        if (origin != null && e.getEventTime() - e.getDownTime() >= 450 && Math.abs(y - downY) < 12f * dp()) {
            hint = "【" + origin.def.name + "】" + origin.def.shortRule; hintUntil = animTime + 4f;
            if (engine.phase == CardEngine.Phase.PLAY) { selectedCard = origin; convert = false; }
            return true;
        }

        if (showRules) { if (difficultyBtn.contains(x, y)) { engine.difficulty = (engine.difficulty + 1) % 4; return true; } showRules = false; audio.select(); return true; }
        if (inspectSeat >= 0) { inspectSeat = -1; audio.select(); return true; }

        if (btnBack.contains(x, y)) { audio.select(); haptics.tap(); onBack.run(); return true; }
        if (btnReset.contains(x, y)) { audio.select(); haptics.tap(); startNewMatch(); return true; }
        if (btnSpeed.contains(x, y)) { speedIndex = (speedIndex + 1) % speeds.length; fastSpeed = speedIndex > 0; audio.select(); haptics.tap(); return true; }
        if (btnLog.contains(x, y)) { showLog = !showLog; audio.select(); haptics.tap(); return true; }
        if (btnRules.contains(x, y)) { showRules = !showRules; showLog = false; audio.select(); haptics.tap(); return true; }

        if (engine.phase == CardEngine.Phase.DISCARD) {
            if (btnPlay.contains(x, y)) engine.chooseDiscard(null);
            else if (btnEnd.contains(x, y)) engine.confirmDiscard();
            else if (origin != null) engine.chooseDiscard(origin);
            return true;
        }
        if (engine.isWaitingHumanResponse()) {
            if (btnPass.contains(x, y)) { audio.select(); selectedCard = null; engine.humanRespond(null); drainEngineFx(); return true; }
            if (btnEnd.contains(x, y) && selectedCard != null) { CardInst c = selectedCard; selectedCard = null; engine.humanRespond(c); drainEngineFx(); return true; }
            CardInst hit = origin != null ? origin : hitHand(x, y);
            if (hit != null && isCardHighlighted(hit)) {
                if (selectedCard == hit || (downY - y) > 32f * dp()) { selectedCard = null; engine.humanRespond(hit); drainEngineFx(); }
                else { selectedCard = hit; audio.select(); haptics.tap(); }
            }
            return true;
        }

        if (engine.phase != CardEngine.Phase.PLAY || engine.turnSeat != 0) {
            for (int s = 0; s < 4; s++) if (hitSeatOrShip(s, x, y)) { inspectSeat = s; audio.select(); return true; }
            return true;
        }
        if (convertBtn.contains(x, y) && canConvert(selectedCard)) { convert = !convert; return true; }
        if (btnEnd.contains(x, y)) {
            convert = false;
            audio.select(); haptics.tap(); selectedCard = null; skillMode = false;
            engine.humanEndPlay(); drainEngineFx(); aiTimer = 0.65f; return true;
        }
        SkillDef act = findActiveSkill(engine.players[0]);
        if (act != null && btnSkill.contains(x, y) && !engine.players[0].skillUsed) {
            if ("jiangheng".equals(engine.players[0].general.id)) {
                engine.tryHumanSkill(0, null); drainEngineFx(); selectedCard = null; skillMode = false;
            } else { convert = false; skillMode = !skillMode; audio.select(); haptics.tap(); }
            return true;
        }
        if (!convert && btnPlay.contains(x, y) && selectedCard != null && !engine.needsTarget(selectedCard) && !skillMode) {
            if (engine.humanPlayCard(selectedCard, -1)) { selectedCard = null; drainEngineFx(); }
            else { audio.invalid(); haptics.invalid(); }
            return true;
        }
        for (int s = 0; s < 4; s++) {
            if (hitSeatOrShip(s, x, y)) {
                if (skillMode && selectedCard != null) {
                    if (engine.tryHumanSkill(s, selectedCard)) { selectedCard = null; skillMode = false; drainEngineFx(); }
                    else { audio.invalid(); haptics.invalid(); }
                    return true;
                }
                if (selectedCard != null && isTargetableNow(s)) {
                    CardInst c = selectedCard; selectedCard = null;
                    if (convert) engine.humanConvert(c, s); else engine.humanPlayCard(c, s);
                    convert = false; drainEngineFx(); return true;
                }
                if (selectedCard != null && (origin == null || engine.needsTarget(selectedCard) || convert)) { explain(s); return true; }
                if (selectedCard == null && !skillMode) { inspectSeat = s; audio.select(); return true; }
            }
        }
        CardInst hit = origin != null ? origin : hitHand(x, y);
        if (hit != null) {
            convert = false;
            if ((hit == selectedCard || (downY - y) > 36f * dp()) && !engine.needsTarget(hit) && !skillMode) {
                if (engine.humanPlayCard(hit, -1)) { selectedCard = null; drainEngineFx(); }
                else { audio.invalid(); haptics.invalid(); }
            } else { selectedCard = (selectedCard == hit ? null : hit); audio.select(); haptics.tap(); }
        } else { selectedCard = null; convert = false; }
        return true;
    }

    private CardInst hitHand(float x, float y) {
        for (int i = handSlots.size() - 1; i >= 0; i--) {
            if (handSlots.get(i).rect.contains(x, y)) return handSlots.get(i).card;
        }
        return null;
    }
}
