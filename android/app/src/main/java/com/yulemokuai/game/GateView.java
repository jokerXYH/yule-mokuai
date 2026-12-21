package com.yulemokuai.game;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * 跃门突击（原地守桥 · 3D 火柴人割草防线）—— 原生 60/120fps 2.5D 透视防线阻击爽游。
 *
 * 核心循环：
 * 1. 我方 3D 蓝火柴人方阵稳站近端能量防线掩体后，单手左右滑动瞄准齐射；
 * 2. 海量 3D 红火柴人大潮、铁盾重装、旋转钢锯、战术能量门与军火补给桶从远端红潮裂隙持续涌来；
 * 3. 射击红门翻蓝倍增兵力、打爆滚桶换装散弹/加特林/穿透激光/追踪微导/护卫无人机；
 * 4. 击杀红火柴人触发击飞布娃娃、冲击波纹与连斩计数，蓄满超载槽自动开启黄金穿透割草狂潮！
 */
public final class GateView extends View implements Choreographer.FrameCallback {

    private static final int STATE_READY = 0;
    private static final int STATE_PLAY = 1;
    private static final int STATE_WIN = 2;
    private static final int STATE_LOSE = 3;

    private static final int WEAP_RIFLE = 0;
    private static final int WEAP_SHOTGUN = 1;
    private static final int WEAP_MINIGUN = 2;
    private static final int WEAP_LASER = 3;
    private static final int WEAP_MISSILE = 4;

    private static final String[] WEAP_NAMES = {"脉冲步枪", "重型散弹", "星陨加特林", "穿透激光", "追踪微导"};
    private static final int[] WEAP_COLS = {0xFF47D4FF, 0xFFFFB84D, 0xFFFFE066, 0xFF74FFF0, 0xFFFF6848};

    private static final int GATE_ADD = 0;
    private static final int GATE_MUL = 1;
    private static final int GATE_RATE = 2;

    private static final class GateObj {
        int pairId;
        int kind;
        float laneX;
        float z;
        int value;
        float charge;
        float stepHp;
        float flash;
        float kick;
        boolean consumed;
    }

    private static final class BarrelObj {
        float laneX;
        float z;
        int weaponType;
        int hp, maxHp;
        float flash;
        boolean broken;
    }

    private static final class EnemyObj {
        float laneX;
        float z;
        float speed;
        int hp, maxHp;
        boolean brute;
        boolean boss;
        float flash;
        float wobble;
        int coinDrop;
    }

    private static final class SawObj {
        float laneX;
        float z;
        float radius;
        float angle;
        float hitCooldown;
    }

    private static final class BulletObj {
        float laneX, z;
        float vx, vz;
        int dmg;
        int weapon;
        int pierce;
        boolean fever;
        boolean alive;
    }

    private static final class BossOrb {
        float laneX, z;
        float vz;
        float radius;
        boolean alive;
    }

    private static final class SparkFx {
        float x, y, vx, vy, size, life, maxLife;
        int col;
        SparkFx(float x, float y, float vx, float vy, float size, float maxLife, int col) {
            this.x = x; this.y = y; this.vx = vx; this.vy = vy;
            this.size = size; this.life = maxLife; this.maxLife = maxLife; this.col = col;
        }
    }

    private static final class RingFx {
        float x, y, r, maxR, life, maxLife;
        int col;
        RingFx(float x, float y, float maxR, float maxLife, int col) {
            this.x = x; this.y = y; this.r = maxR * 0.16f; this.maxR = maxR;
            this.life = maxLife; this.maxLife = maxLife; this.col = col;
        }
    }

    private static final class RagdollFx {
        float x, y, vx, vy, rot, vrot, sc, life, maxLife;
        int col;
        RagdollFx(float x, float y, float vx, float vy, float rot, float vrot, float sc, float maxLife, int col) {
            this.x = x; this.y = y; this.vx = vx; this.vy = vy;
            this.rot = rot; this.vrot = vrot; this.sc = sc;
            this.life = maxLife; this.maxLife = maxLife; this.col = col;
        }
    }

    private static final class FloatPop {
        float x, y, vy, life, maxLife, size;
        String text;
        int col;
        FloatPop(float x, float y, float vy, float size, float maxLife, String text, int col) {
            this.x = x; this.y = y; this.vy = vy; this.size = size;
            this.life = maxLife; this.maxLife = maxLife; this.text = text; this.col = col;
        }
    }

    private static final class DrawItem implements Comparable<DrawItem> {
        float z;
        int type;
        Object ref;
        DrawItem(float z, int type, Object ref) { this.z = z; this.type = type; this.ref = ref; }
        @Override public int compareTo(DrawItem o) { return Float.compare(o.z, this.z); }
    }

    private final GamePrefs prefs;
    private final GameAudio audio;
    private final GameHaptics haptics;
    private final Runnable onBack;
    private final Random rng = new Random();

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint flashPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Bitmap bmpTrooper, bmpGrunt, bmpBrute, bmpBoss, bmpBarrel, bmpSaw, bmpDrone;
    private final Path tmpPath = new Path();
    private final RectF tmpRect = new RectF();
    private LinearGradient skyGrad;
    private int lastSkyH = -1;

    private final List<GateObj> gates = new ArrayList<>();
    private final List<BarrelObj> barrels = new ArrayList<>();
    private final List<EnemyObj> enemies = new ArrayList<>();
    private final List<SawObj> saws = new ArrayList<>();
    private final List<BulletObj> bullets = new ArrayList<>();
    private final List<BossOrb> bossOrbs = new ArrayList<>();
    private final List<SparkFx> sparks = new ArrayList<>();
    private final List<RingFx> rings = new ArrayList<>();
    private final List<RagdollFx> ragdolls = new ArrayList<>();
    private final List<FloatPop> pops = new ArrayList<>();
    private final List<DrawItem> drawQueue = new ArrayList<>();

    private final float[] formOx = new float[56];
    private final float[] formOz = new float[56];

    private final float[] starX = new float[38];
    private final float[] starY = new float[38];
    private final float[] starS = new float[38];

    private int state = STATE_READY;
    private int stage = 1;
    private int squadCount = 2;
    private int peakSquad = 2;
    private int weaponType = WEAP_RIFLE;
    private int drones = 0;
    private float bonusRateMul = 1.0f;
    private float squadX = 0f;
    private float targetSquadX = 0f;
    private float squadPulse = 0f;
    private float hurtFlash = 0f;
    private float muzzleFlash = 0f;
    private float recoilKick = 0f;
    private float fireAccum = 0f;
    private float droneFireAccum = 0f;
    private float stageDuration = 40f;
    private float stageElapsed = 0f;
    private int nextEventIdx = 0;
    private int nextPairId = 1;
    private boolean bossSpawned = false;
    private EnemyObj activeBoss = null;
    private float bossAttackCd = 2.0f;
    private float bossSummonCd = 4.6f;
    private float bossWarnLane = 0f;
    private float bossWarnTimer = 0f;

    private int runCoins = 0;
    private int runKills = 0;
    private int combo = 0;
    private int maxCombo = 0;
    private float comboTimer = 0f;
    private float comboPop = 0f;
    private float fever = 0f;
    private float feverTimer = 0f;
    private float portalPulse = 0f;
    private float threatLevel = 0f;

    private String bannerText = "";
    private float bannerTimer = 0f;
    private int bannerColor = UiUtil.OCHRE_LIGHT;

    private float time = 0f;
    private float shakePow = 0f;
    private float hitstop = 0f;
    private long lastNs = 0L;
    private boolean running = false;

    private float topInset = 0f, bottomInset = 0f;
    private float horizonY, squadY, nearHalfW, farHalfW;

    private final RectF btnBack = new RectF();
    private final RectF cardRect = new RectF();
    private final RectF[] upgRects = {new RectF(), new RectF(), new RectF()};
    private final RectF btnMainAction = new RectF();
    private final RectF btnSecondary = new RectF();
    private int pressedCtrl = -1;
    private boolean draggingLane = false;
    private float dragAnchorX = 0f;
    private float dragStartSquadX = 0f;

    public GateView(Context ctx, GamePrefs prefs, GameAudio audio, GameHaptics haptics, Runnable onBack) {
        super(ctx);
        this.prefs = prefs;
        this.audio = audio;
        this.haptics = haptics;
        this.onBack = onBack;
        this.stage = prefs.getGateStage();

        flashPaint.setColorFilter(new PorterDuffColorFilter(0xBBFFFFFF, PorterDuff.Mode.SRC_ATOP));
        bmpTrooper = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.gate_trooper);
        bmpGrunt = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.gate_enemy_grunt);
        bmpBrute = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.gate_enemy_brute);
        bmpBoss = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.gate_boss);
        bmpBarrel = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.gate_barrel);
        bmpSaw = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.gate_saw);
        bmpDrone = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.gate_drone);

        formOx[0] = 0f; formOz[0] = 0f;
        for (int i = 1; i < 56; i++) {
            double ang = i * 2.39996323;
            double rad = Math.sqrt(i / 55.0);
            formOx[i] = (float) (Math.cos(ang) * rad * 0.27f);
            formOz[i] = (float) (Math.sin(ang) * rad * 0.048f) - 0.012f;
        }
        Random sr = new Random(77);
        for (int i = 0; i < starX.length; i++) {
            starX[i] = sr.nextFloat();
            starY[i] = sr.nextFloat();
            starS[i] = 1.0f + sr.nextFloat() * 2.0f;
        }
        setLayerType(LAYER_TYPE_HARDWARE, null);
        prepareStage(true);
    }

    private float dp() {
        int w = getWidth();
        float d = getResources().getDisplayMetrics().density;
        return w > 0 ? Math.min(d, w / 340f) : d;
    }

    private int startSquadForLevel() {
        int lv = prefs.getGateUpgrade("squad");
        return 2 + lv * 2;
    }

    private float damageMultiplier() {
        return 1.0f + prefs.getGateUpgrade("power") * 0.24f;
    }

    private float rateMultiplier() {
        return (1.0f + prefs.getGateUpgrade("rate") * 0.14f) * bonusRateMul * (feverTimer > 0f ? 1.72f : 1.0f);
    }

    private int upgradeCost(String key) {
        int lv = prefs.getGateUpgrade(key);
        return 40 + lv * 35 + lv * lv * 12;
    }

    private void prepareStage(boolean showReadyCard) {
        stage = prefs.getGateStage();
        gates.clear();
        barrels.clear();
        enemies.clear();
        saws.clear();
        bullets.clear();
        bossOrbs.clear();
        sparks.clear();
        rings.clear();
        ragdolls.clear();
        pops.clear();

        squadCount = startSquadForLevel();
        peakSquad = squadCount;
        weaponType = WEAP_RIFLE;
        drones = 0;
        bonusRateMul = 1.0f;
        squadX = 0f;
        targetSquadX = 0f;
        squadPulse = 0f;
        hurtFlash = 0f;
        muzzleFlash = 0f;
        recoilKick = 0f;
        fireAccum = 0f;
        droneFireAccum = 0f;
        stageDuration = 40f + Math.min(12f, (stage - 1) * 2.5f);
        stageElapsed = 0f;
        nextEventIdx = 0;
        bossSpawned = false;
        activeBoss = null;
        bossAttackCd = 2.0f;
        bossSummonCd = 4.6f;
        bossWarnTimer = 0f;
        runCoins = 0;
        runKills = 0;
        combo = 0;
        maxCombo = 0;
        comboTimer = 0f;
        comboPop = 0f;
        fever = 0f;
        feverTimer = 0f;
        portalPulse = 0f;
        threatLevel = 0f;
        bannerText = "";
        bannerTimer = 0f;

        state = showReadyCard ? STATE_READY : STATE_PLAY;
        spawnGatePair(0.76f, false, false);
        spawnBarrel(0.58f, 0.48f, WEAP_SHOTGUN);
        spawnEnemyHorde(-0.34f, 0.72f, 16 + stage * 2, 0, false);
        if (!showReadyCard) {
            showBanner("第 " + stage + " 关 · 坚守桥头防线，红潮来袭！", UiUtil.OCHRE_LIGHT, 2.0f);
        }
    }

    private void showBanner(String txt, int col, float dur) {
        bannerText = txt;
        bannerColor = col;
        bannerTimer = dur;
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
        float pad = 14f * dp;
        float topY = Math.max(topInset + 10f * dp, 20f * dp);
        btnBack.set(pad, topY, pad + 64f * dp, topY + 34f * dp);

        horizonY = Math.max(topY + 98f * dp, h * 0.22f);
        squadY = h - Math.max(bottomInset, 16f * dp) - 88f * dp;
        nearHalfW = w * 0.46f;
        farHalfW = nearHalfW * 0.36f;

        float cw = Math.min(w - 30f * dp, 348f * dp);
        float ch = 372f * dp;
        float cx = w / 2f;
        float cy = h * 0.54f;
        cardRect.set(cx - cw / 2f, cy - ch / 2f, cx + cw / 2f, cy + ch / 2f);

        float ugTop = cardRect.top + 152f * dp;
        float ugGap = 8f * dp;
        float ugW = (cw - 32f * dp - ugGap * 2f) / 3f;
        for (int i = 0; i < 3; i++) {
            float ux = cardRect.left + 16f * dp + i * (ugW + ugGap);
            upgRects[i].set(ux, ugTop, ux + ugW, ugTop + 106f * dp);
        }

        float btnY = cardRect.bottom - 58f * dp;
        float btnW = (cw - 42f * dp) / 2f;
        btnMainAction.set(cardRect.left + 16f * dp, btnY, cardRect.left + 16f * dp + btnW, cardRect.bottom - 16f * dp);
        btnSecondary.set(btnMainAction.right + 10f * dp, btnY, cardRect.right - 16f * dp, cardRect.bottom - 16f * dp);
    }

    private float perspScale(float z) {
        float cz = Math.max(-0.08f, Math.min(1.18f, z));
        return 1f / (1f + cz * 1.72f);
    }

    private float projY(float z) {
        float d = perspScale(z);
        float dFar = 1f / 2.72f;
        float t = (d - dFar) / (1f - dFar);
        return horizonY + (squadY - horizonY) * t;
    }

    private float projHalfW(float z) {
        float d = perspScale(z);
        float dFar = 1f / 2.72f;
        float t = (d - dFar) / (1f - dFar);
        return farHalfW + (nearHalfW - farHalfW) * t;
    }

    private float projX(float laneX, float z) {
        return getWidth() / 2f + laneX * projHalfW(z);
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
        time += rawDt;

        if (shakePow > 0f) shakePow = Math.max(0f, shakePow - rawDt * 40f * dp());
        if (hurtFlash > 0f) hurtFlash = Math.max(0f, hurtFlash - rawDt * 2.8f);
        if (muzzleFlash > 0f) muzzleFlash = Math.max(0f, muzzleFlash - rawDt * 13f);
        if (recoilKick > 0f) recoilKick = Math.max(0f, recoilKick - rawDt * 14f);
        if (squadPulse > 0f) squadPulse = Math.max(0f, squadPulse - rawDt * 4.5f);
        if (bannerTimer > 0f) bannerTimer = Math.max(0f, bannerTimer - rawDt);
        if (portalPulse > 0f) portalPulse = Math.max(0f, portalPulse - rawDt * 2.2f);
        if (comboPop > 0f) comboPop = Math.max(0f, comboPop - rawDt * 6.5f);

        float dt = rawDt;
        if (hitstop > 0f) {
            hitstop = Math.max(0f, hitstop - rawDt);
            dt = rawDt * 0.18f;
        }

        if (state == STATE_PLAY) {
            updatePlay(dt);
        }
        updateFx(rawDt);

        invalidate();
        Choreographer.getInstance().postFrameCallback(this);
    }

    private void triggerFever() {
        fever = 0f;
        feverTimer = 4.5f;
        shakePow = Math.max(shakePow, 8f * dp());
        float sx = projX(squadX, 0.04f);
        float sy = projY(0.04f) - 18f * dp();
        spawnRing(sx, sy, 145f * dp(), 0.48f, 0xFFFFE066);
        spawnBurst(sx, sy, 0xFFFFE066, 26);
        audio.orb();
        haptics.stamp();
        showBanner("【超载割草】全军黄金穿透火力全开！", 0xFFFFE066, 2.1f);
    }

    private void updatePlay(float dt) {
        float advanceSpeed = bossSpawned ? 0.14f : 0.245f;

        squadX += (targetSquadX - squadX) * Math.min(1f, dt * 18f);
        squadX = Math.max(-0.82f, Math.min(0.82f, squadX));

        if (feverTimer > 0f) feverTimer = Math.max(0f, feverTimer - dt);
        if (comboTimer > 0f) {
            comboTimer -= dt;
            if (comboTimer <= 0f) combo = 0;
        }

        if (!bossSpawned) {
            stageElapsed += dt;
            runStageDirector();
            if (stageElapsed >= stageDuration) {
                spawnBoss();
            }
        } else if (activeBoss != null) {
            updateBossAi(dt);
        }

        updateShooting(dt);
        updateBullets(dt);

        // 能量门滑向防线
        for (int i = gates.size() - 1; i >= 0; i--) {
            GateObj g = gates.get(i);
            g.flash = Math.max(0f, g.flash - dt * 6f);
            g.kick = Math.max(0f, g.kick - dt * 6f);
            g.z -= dt * advanceSpeed;
            if (!g.consumed && g.z <= 0.05f && g.z >= -0.05f) {
                if (Math.abs(squadX - g.laneX) <= 0.52f) {
                    applyGate(g);
                }
            }
            if (g.consumed || g.z < -0.10f) gates.remove(i);
        }

        // 补给油桶推进
        for (int i = barrels.size() - 1; i >= 0; i--) {
            BarrelObj b = barrels.get(i);
            b.flash = Math.max(0f, b.flash - dt * 7f);
            b.z -= dt * (advanceSpeed * 0.85f);
            if (b.broken || b.z < -0.06f) barrels.remove(i);
        }

        // 旋转钢锯
        for (int i = saws.size() - 1; i >= 0; i--) {
            SawObj s = saws.get(i);
            s.angle += dt * 8.5f;
            s.hitCooldown = Math.max(0f, s.hitCooldown - dt);
            s.z -= dt * (advanceSpeed * 1.08f);
            if (s.z <= 0.05f && s.z >= -0.04f && s.hitCooldown <= 0f) {
                if (Math.abs(squadX - s.laneX) < s.radius + 0.16f) {
                    s.hitCooldown = 0.28f;
                    int loss = Math.max(2, Math.min(squadCount, Math.max(3, squadCount / 5)));
                    damageSquad(loss, s.laneX);
                }
            }
            if (s.z < -0.10f) saws.remove(i);
        }

        // 海量红火柴人冲向防线掩体（破防必扣兵）
        float closestZ = 1.0f;
        for (int i = enemies.size() - 1; i >= 0; i--) {
            EnemyObj e = enemies.get(i);
            e.flash = Math.max(0f, e.flash - dt * 8f);
            e.wobble += dt * (e.brute ? 8.5f : 13.5f);
            if (e.z < closestZ) closestZ = e.z;
            if (e.boss) {
                e.z = Math.max(0.08f, e.z - dt * e.speed);
                e.laneX = (float) Math.sin(time * 0.85f) * 0.36f;
                if (e.z <= 0.095f) {
                    damageSquad(squadCount, e.laneX);
                }
            } else {
                e.z -= dt * e.speed;
                if (e.z < 0.38f) {
                    e.laneX += Math.signum(squadX - e.laneX) * dt * 0.42f;
                }
                boolean hitDirect = e.z <= 0.06f && Math.abs(e.laneX - squadX) < (e.brute ? 0.36f : 0.26f);
                boolean breachLine = e.z <= 0.025f;
                if (hitDirect || breachLine) {
                    int loss = e.brute ? Math.max(4, squadCount / 5) : 1;
                    damageSquad(loss, e.laneX);
                    enemies.remove(i);
                    continue;
                }
            }
        }
        float targetThreat = closestZ < 0.28f ? Math.min(1f, (0.28f - closestZ) / 0.22f) : 0f;
        threatLevel += (targetThreat - threatLevel) * Math.min(1f, dt * 10f);

        // Boss 能量球
        for (int i = bossOrbs.size() - 1; i >= 0; i--) {
            BossOrb o = bossOrbs.get(i);
            o.z -= dt * o.vz;
            if (o.z <= 0.06f && o.z >= -0.04f && Math.abs(o.laneX - squadX) < o.radius + 0.16f) {
                int loss = Math.max(3, squadCount / 5);
                damageSquad(loss, o.laneX);
                bossOrbs.remove(i);
                continue;
            }
            if (!o.alive || o.z < -0.08f) bossOrbs.remove(i);
        }
    }

    private void runStageDirector() {
        float frac = stageElapsed / stageDuration;
        float[] marks = {0.08f, 0.17f, 0.26f, 0.36f, 0.46f, 0.55f, 0.65f, 0.74f, 0.84f, 0.93f};
        while (nextEventIdx < marks.length && frac >= marks[nextEventIdx]) {
            int idx = nextEventIdx++;
            switch (idx) {
                case 0:
                    spawnEnemyHorde(-0.22f, 1.15f, 24 + stage * 4, 0, false);
                    spawnGatePair(1.04f, true, false);
                    showBanner("第一波 · 红潮突袭！", 0xFFFF8A7A, 1.5f);
                    break;
                case 1:
                    spawnBarrel(1.02f, -0.48f, WEAP_MINIGUN);
                    spawnEnemyHorde(0.32f, 0.95f, 22 + stage * 3, 0, true);
                    break;
                case 2:
                    spawnSaw(0.98f, rng.nextBoolean() ? -0.46f : 0.46f);
                    spawnGatePair(1.04f, false, true);
                    spawnEnemyHorde(0f, 1.52f, 28 + stage * 4, 1, false);
                    break;
                case 3:
                    spawnBarrel(1.00f, rng.nextBoolean() ? 0.50f : -0.50f, 5);
                    spawnEnemyHorde(0f, 1.48f, 28 + stage * 4, 2, false);
                    showBanner("第二波 · 铁盾重装压境！", 0xFFFFB84D, 1.6f);
                    break;
                case 4:
                    spawnGatePair(1.04f, true, false);
                    spawnEnemyHorde(-0.18f, 1.35f, 32 + stage * 4, 1, true);
                    break;
                case 5:
                    spawnBarrel(1.00f, 0.46f, WEAP_LASER);
                    spawnEnemyHorde(-0.25f, 1.30f, 36 + stage * 5, 2, false);
                    break;
                case 6:
                    spawnSaw(0.96f, 0f);
                    spawnGatePair(1.04f, false, true);
                    spawnEnemyHorde(0.20f, 1.42f, 32 + stage * 4, 1, true);
                    break;
                case 7:
                    spawnBarrel(1.02f, -0.46f, WEAP_MISSILE);
                    spawnEnemyHorde(0f, 1.56f, 38 + stage * 5, 3, false);
                    showBanner("第三波 · 红潮狂涌总攻！", 0xFFFF6B6B, 1.8f);
                    break;
                case 8:
                    spawnGatePair(1.04f, true, false);
                    spawnEnemyHorde(0f, 1.62f, 44 + stage * 6, 3, false);
                    break;
                case 9:
                    spawnGatePair(1.02f, false, false);
                    spawnEnemyHorde(0f, 1.35f, 24 + stage * 3, 1, true);
                    break;
            }
        }
    }

    private void spawnGatePair(float z, boolean includeMul, boolean includeRate) {
        int pid = nextPairId++;
        boolean leftIsRed = rng.nextBoolean();
        GateObj left = new GateObj();
        GateObj right = new GateObj();
        left.pairId = pid; right.pairId = pid;
        left.laneX = -0.50f; right.laneX = 0.50f;
        left.z = z; right.z = z;

        float baseStep = (20f + stage * 9f) * (1f + stageElapsed * 0.028f);

        if (includeMul) {
            GateObj mul = leftIsRed ? left : right;
            GateObj add = leftIsRed ? right : left;
            mul.kind = GATE_MUL;
            mul.value = 1;
            mul.stepHp = baseStep * 3.9f;
            add.kind = GATE_ADD;
            add.value = -(5 + rng.nextInt(6));
            add.stepHp = baseStep * 0.68f;
        } else if (includeRate) {
            GateObj rate = leftIsRed ? right : left;
            GateObj add = leftIsRed ? left : right;
            rate.kind = GATE_RATE;
            rate.value = 25;
            rate.stepHp = baseStep * 1.45f;
            add.kind = GATE_ADD;
            add.value = -(6 + rng.nextInt(6));
            add.stepHp = baseStep * 0.72f;
        } else {
            GateObj red = leftIsRed ? left : right;
            GateObj blue = leftIsRed ? right : left;
            red.kind = GATE_ADD;
            red.value = -(5 + rng.nextInt(6));
            red.stepHp = baseStep * 0.62f;
            blue.kind = GATE_ADD;
            blue.value = 3 + rng.nextInt(4);
            blue.stepHp = baseStep * 1.25f;
        }
        gates.add(left);
        gates.add(right);
    }

    private void spawnBarrel(float z, float laneX, int weapon) {
        BarrelObj b = new BarrelObj();
        b.z = z;
        b.laneX = laneX;
        b.weaponType = weapon;
        int hp = Math.round((110 + stage * 52) * (1f + stageElapsed * 0.04f));
        b.hp = b.maxHp = hp;
        barrels.add(b);
    }

    private void spawnSaw(float z, float laneX) {
        SawObj s = new SawObj();
        s.z = z;
        s.laneX = laneX;
        s.radius = 0.24f;
        saws.add(s);
    }

    private void spawnEnemyHorde(float centerLane, float spreadWidth, int count, int bruteCount, boolean fastPack) {
        portalPulse = 1.0f;
        int cap = Math.max(0, 138 - enemies.size());
        int actual = Math.min(count, cap);
        int cols = Math.min(8, Math.max(4, Math.round((float) Math.sqrt(actual * 1.6))));
        for (int i = 0; i < actual; i++) {
            EnemyObj e = new EnemyObj();
            int col = i % cols;
            int row = i / cols;
            float frac = (cols <= 1) ? 0f : (col / (float) (cols - 1)) - 0.5f;
            e.laneX = Math.max(-0.86f, Math.min(0.86f, centerLane + frac * spreadWidth + (rng.nextFloat() - 0.5f) * 0.09f));
            e.z = 1.00f + row * 0.044f + rng.nextFloat() * 0.025f;
            e.speed = (0.24f + Math.min(0.11f, stage * 0.013f) + rng.nextFloat() * 0.035f) * (fastPack ? 1.24f : 1.0f);
            float baseHp = (34f + stage * 17f) * (1f + stageElapsed * 0.032f) * (fastPack ? 0.82f : 1.0f);
            e.hp = e.maxHp = Math.max(24, Math.round(baseHp));
            e.wobble = rng.nextFloat() * (float) (Math.PI * 2.0);
            e.coinDrop = 2;
            enemies.add(e);
        }
        for (int b = 0; b < bruteCount && enemies.size() < 144; b++) {
            EnemyObj br = new EnemyObj();
            float off = bruteCount == 1 ? 0f : ((b / (float) (bruteCount - 1)) - 0.5f) * Math.min(0.95f, spreadWidth * 0.75f);
            br.laneX = Math.max(-0.72f, Math.min(0.72f, centerLane + off));
            br.z = 1.04f + b * 0.035f;
            br.speed = 0.18f + Math.min(0.06f, stage * 0.008f);
            br.brute = true;
            br.hp = br.maxHp = Math.round((330f + stage * 165f) * (1f + stageElapsed * 0.042f));
            br.wobble = rng.nextFloat() * 4f;
            br.coinDrop = 14;
            enemies.add(br);
        }
    }

    private void spawnBoss() {
        bossSpawned = true;
        portalPulse = 1.2f;
        EnemyObj boss = new EnemyObj();
        boss.boss = true;
        boss.laneX = 0f;
        boss.z = 0.96f;
        boss.speed = 0.030f;
        boss.hp = boss.maxHp = 3800 + stage * 2650 + (stage - 1) * (stage - 1) * 720;
        boss.coinDrop = 85 + stage * 30;
        activeBoss = boss;
        enemies.add(boss);
        spawnEnemyHorde(0f, 1.45f, 18 + stage * 3, 2, false);
        shakePow = 12f * dp();
        audio.bomb();
        haptics.heavy();
        showBanner("【警报】巨型火柴人霸主率军压境！", 0xFFFF8A7A, 2.4f);
    }

    private void updateBossAi(float dt) {
        bossSummonCd -= dt;
        if (bossSummonCd <= 0f) {
            bossSummonCd = Math.max(3.6f, 5.2f - stage * 0.15f);
            spawnEnemyHorde(0f, 1.50f, 16 + stage * 2, 1, true);
        }
        if (bossWarnTimer > 0f) {
            bossWarnTimer -= dt;
            if (bossWarnTimer <= 0f) {
                BossOrb orb = new BossOrb();
                orb.laneX = bossWarnLane;
                orb.z = activeBoss.z - 0.05f;
                orb.vz = 0.64f;
                orb.radius = 0.21f;
                orb.alive = true;
                bossOrbs.add(orb);
                audio.rocket();
            }
            return;
        }
        bossAttackCd -= dt;
        if (bossAttackCd <= 0f) {
            bossAttackCd = Math.max(1.50f, 2.50f - stage * 0.12f);
            bossWarnLane = Math.max(-0.68f, Math.min(0.68f, squadX + (rng.nextFloat() - 0.5f) * 0.26f));
            bossWarnTimer = 0.85f;
        }
    }

    private void updateShooting(float dt) {
        float baseInterval;
        switch (weaponType) {
            case WEAP_SHOTGUN: baseInterval = 0.24f; break;
            case WEAP_MINIGUN: baseInterval = 0.072f; break;
            case WEAP_LASER:   baseInterval = 0.175f; break;
            case WEAP_MISSILE: baseInterval = 0.24f; break;
            default:           baseInterval = 0.135f; break;
        }
        float interval = baseInterval / rateMultiplier();
        fireAccum += dt;
        if (fireAccum >= interval) {
            fireAccum -= interval;
            fireSquadVolley();
        }
        if (drones > 0) {
            droneFireAccum += dt;
            if (droneFireAccum >= 0.20f / rateMultiplier()) {
                droneFireAccum = 0f;
                int dmg = Math.round(16 * damageMultiplier() * (1f + Math.min(4.5f, squadCount * 0.032f)));
                for (int d = 0; d < drones; d++) {
                    float side = d == 0 ? -0.36f : 0.36f;
                    spawnBullet(squadX + side, 0.05f, 0f, 1.70f, dmg, WEAP_LASER, 2, feverTimer > 0f);
                }
            }
        }
    }

    private void fireSquadVolley() {
        muzzleFlash = 1f;
        recoilKick = 1f;
        boolean feverOn = feverTimer > 0f;
        int streams = Math.min(8, 1 + (int) Math.floor(Math.sqrt(squadCount * 0.92)));
        float totalPower = (14f + squadCount * 3.1f) * damageMultiplier() * (feverOn ? 1.25f : 1.0f);
        float weapMul = weaponType == WEAP_MINIGUN ? 0.78f : (weaponType == WEAP_MISSILE ? 1.70f : (weaponType == WEAP_LASER ? 1.35f : 1.0f));
        int perBulletDmg = Math.max(5, Math.round((totalPower * weapMul) / streams));
        int extraPierce = feverOn ? 1 : 0;

        float spreadSpan = Math.min(0.38f, (streams - 1) * 0.056f);
        for (int i = 0; i < streams; i++) {
            float off = streams == 1 ? 0f : (-spreadSpan / 2f + spreadSpan * (i / (float) (streams - 1)));
            float bx = Math.max(-0.92f, Math.min(0.92f, squadX + off));
            float zStagger = 0.04f + ((i % 2) * 0.02f) + rng.nextFloat() * 0.012f;
            if (weaponType == WEAP_SHOTGUN) {
                for (int k = -2; k <= 2; k++) {
                    spawnBullet(bx, zStagger, k * 0.22f, 1.50f, Math.max(4, Math.round(perBulletDmg * 0.42f)), WEAP_SHOTGUN, 1 + extraPierce, feverOn);
                }
            } else if (weaponType == WEAP_LASER) {
                spawnBullet(bx, zStagger, 0f, 2.05f + (i % 3) * 0.08f, perBulletDmg, WEAP_LASER, 5 + extraPierce, feverOn);
            } else if (weaponType == WEAP_MISSILE) {
                spawnBullet(bx, zStagger, off * 0.36f, 1.32f, perBulletDmg, WEAP_MISSILE, 1 + extraPierce, feverOn);
            } else if (weaponType == WEAP_MINIGUN) {
                spawnBullet(bx, zStagger, (rng.nextFloat() - 0.5f) * 0.11f, 1.85f, perBulletDmg, WEAP_MINIGUN, 1 + extraPierce, feverOn);
            } else {
                spawnBullet(bx, zStagger, 0f, 1.68f, perBulletDmg, WEAP_RIFLE, 1 + extraPierce, feverOn);
            }
        }
        if (weaponType == WEAP_MINIGUN && sparks.size() < 180) {
            float dp = dp();
            float sx = projX(squadX, 0.02f) + 14f * dp;
            float sy = squadY - 20f * dp;
            sparks.add(new SparkFx(sx, sy, (75f + rng.nextFloat() * 65f) * dp, -(50f + rng.nextFloat() * 45f) * dp, 2.6f * dp, 0.18f, 0xFFFFE066));
        }
    }

    private void spawnBullet(float lx, float z, float vx, float vz, int dmg, int weap, int pierce, boolean fever) {
        if (bullets.size() > 190) return;
        BulletObj b = new BulletObj();
        b.laneX = lx; b.z = z; b.vx = vx; b.vz = vz;
        b.dmg = dmg; b.weapon = weap; b.pierce = pierce; b.fever = fever; b.alive = true;
        bullets.add(b);
    }

    private void updateBullets(float dt) {
        for (int i = bullets.size() - 1; i >= 0; i--) {
            BulletObj b = bullets.get(i);
            if (!b.alive) { bullets.remove(i); continue; }

            if (b.weapon == WEAP_MISSILE && !enemies.isEmpty()) {
                EnemyObj best = null;
                float bestD = 9f;
                for (EnemyObj e : enemies) {
                    if (e.z >= b.z && e.z < 1.06f) {
                        float d = (e.z - b.z) + Math.abs(e.laneX - b.laneX) * 0.75f;
                        if (d < bestD) { bestD = d; best = e; }
                    }
                }
                if (best != null) {
                    b.vx += Math.signum(best.laneX - b.laneX) * dt * 4.2f;
                    b.vx = Math.max(-1.25f, Math.min(1.25f, b.vx));
                }
            }

            float prevZ = b.z;
            b.laneX += b.vx * dt;
            b.z += b.vz * dt;
            if (b.z > 1.08f || Math.abs(b.laneX) > 1.15f) {
                bullets.remove(i);
                continue;
            }

            // 1. 射击能量门
            boolean consumedByGate = false;
            for (GateObj g : gates) {
                if (g.consumed) continue;
                if (prevZ <= g.z + 0.04f && b.z >= g.z - 0.04f && Math.abs(b.laneX - g.laneX) <= 0.48f) {
                    hitGate(g, b);
                    consumedByGate = true;
                    break;
                }
            }
            if (consumedByGate) {
                bullets.remove(i);
                continue;
            }

            // 2. 射击武装补给油桶
            boolean hitBarrel = false;
            for (BarrelObj br : barrels) {
                if (br.broken) continue;
                if (Math.abs(b.z - br.z) <= 0.065f && Math.abs(b.laneX - br.laneX) <= 0.23f) {
                    br.hp -= b.dmg;
                    br.flash = 1f;
                    spawnBurst(projX(br.laneX, br.z), projY(br.z) - 14f * dp() * perspScale(br.z), 0xFFFFD36B, 3);
                    if (br.hp <= 0) {
                        breakBarrel(br);
                    }
                    b.pierce--;
                    hitBarrel = true;
                    if (b.pierce <= 0) break;
                }
            }
            if (hitBarrel && b.pierce <= 0) {
                bullets.remove(i);
                continue;
            }

            // 3. 射击红潮火柴人与霸主
            for (int j = enemies.size() - 1; j >= 0; j--) {
                EnemyObj e = enemies.get(j);
                float hitW = e.boss ? 0.38f : (e.brute ? 0.22f : 0.15f);
                float hitZ = e.boss ? 0.095f : 0.06f;
                if (Math.abs(b.z - e.z) <= hitZ && Math.abs(b.laneX - e.laneX) <= hitW) {
                    e.hp -= b.dmg;
                    e.flash = 1f;
                    float sc = perspScale(e.z);
                    float ex = projX(e.laneX, e.z);
                    float ey = projY(e.z) - 16f * dp() * sc;
                    spawnBurst(ex, ey, b.fever ? 0xFFFFE066 : WEAP_COLS[b.weapon], b.weapon == WEAP_MISSILE ? 10 : 3);

                    if (b.weapon == WEAP_MISSILE) {
                        spawnRing(ex, ey, 72f * dp() * sc, 0.30f, 0xFFFF8A4C);
                        for (int k = enemies.size() - 1; k >= 0; k--) {
                            if (k == j) continue;
                            EnemyObj oe = enemies.get(k);
                            if (Math.abs(oe.z - e.z) < 0.16f && Math.abs(oe.laneX - e.laneX) < 0.40f) {
                                oe.hp -= Math.round(b.dmg * 0.65f);
                                oe.flash = 0.9f;
                                if (oe.hp <= 0) {
                                    enemies.remove(k);
                                    if (k < j) j--;
                                    registerKill(oe);
                                }
                            }
                        }
                    }

                    b.pierce--;
                    if (e.hp <= 0) {
                        enemies.remove(j);
                        registerKill(e);
                    }
                    if (b.pierce <= 0) {
                        b.alive = false;
                        break;
                    }
                }
            }
            if (!b.alive) bullets.remove(i);
        }
    }

    private void hitGate(GateObj g, BulletObj b) {
        g.flash = 1f;
        g.kick = 1f;
        g.charge += b.dmg;
        float sc = perspScale(g.z);
        float gx = projX(g.laneX, g.z);
        float gy = projY(g.z) - 52f * dp() * sc;
        if (g.charge >= g.stepHp) {
            g.charge -= g.stepHp;
            if (g.kind == GATE_ADD) {
                int before = g.value;
                g.value++;
                if (before <= 0 && g.value > 0) {
                    audio.orb();
                    haptics.pop();
                    spawnBurst(gx, gy, 0xFF47C8FF, 16);
                    spawnRing(gx, gy, 56f * dp() * sc, 0.34f, 0xFF7CE8FF);
                    addPop(gx, gy - 12f * dp(), -50f * dp(), 17f * dp(), 0.8f, "红门翻蓝！", 0xFF7CE8FF);
                } else {
                    spawnBurst(gx, gy, g.value > 0 ? 0xFF56D4FF : 0xFFFFB84D, 3);
                }
            } else if (g.kind == GATE_MUL) {
                if (g.value < 3) {
                    g.value++;
                    audio.orb();
                    haptics.pop();
                    spawnBurst(gx, gy, 0xFFFFE066, 14);
                    spawnRing(gx, gy, 58f * dp() * sc, 0.34f, 0xFFFFE066);
                    addPop(gx, gy - 12f * dp(), -50f * dp(), 18f * dp(), 0.85f, "门升级 ×" + g.value + "!", 0xFFFFE066);
                }
            } else if (g.kind == GATE_RATE) {
                g.value = Math.min(80, g.value + 5);
                spawnBurst(gx, gy, 0xFF5CE0A4, 3);
            }
        }
    }

    private void applyGate(GateObj g) {
        for (GateObj o : gates) {
            if (o.pairId == g.pairId) o.consumed = true;
        }
        float sx = projX(squadX, 0.02f);
        float sy = squadY - 38f * dp();
        int before = squadCount;

        if (g.kind == GATE_ADD) {
            if (g.value > 0) {
                squadCount = Math.min(999, squadCount + g.value);
                audio.popCombo(2);
                haptics.pop();
                squadPulse = 1f;
                spawnBurst(sx, sy, 0xFF56D4FF, 18);
                spawnRing(sx, sy, 66f * dp(), 0.34f, 0xFF7CE8FF);
                addPop(sx, sy - 16f * dp(), -56f * dp(), 24f * dp(), 0.9f, "+" + g.value + " 兵力!", 0xFF7CE8FF);
            } else {
                damageSquad(Math.min(squadCount, Math.abs(g.value)), squadX);
            }
        } else if (g.kind == GATE_MUL) {
            int mul = Math.max(1, g.value);
            squadCount = Math.min(999, squadCount * mul);
            if (mul >= 2) {
                audio.orb();
                haptics.stamp();
                squadPulse = 1.25f;
                shakePow = Math.max(shakePow, 7f * dp());
                spawnBurst(sx, sy, 0xFFFFD36B, 26);
                spawnRing(sx, sy, 88f * dp(), 0.40f, 0xFFFFE066);
                addPop(sx, sy - 18f * dp(), -60f * dp(), 26f * dp(), 1.0f, "方阵 ×" + mul + "！", 0xFFFFE066);
            }
        } else if (g.kind == GATE_RATE) {
            bonusRateMul = Math.min(2.8f, bonusRateMul + g.value / 100f);
            audio.orb();
            haptics.pop();
            squadPulse = 1f;
            spawnBurst(sx, sy, 0xFF5CE0A4, 18);
            spawnRing(sx, sy, 62f * dp(), 0.34f, 0xFF7CF5C0);
            addPop(sx, sy - 16f * dp(), -56f * dp(), 22f * dp(), 0.9f, "射速 +" + g.value + "%!", 0xFF7CF5C0);
        }

        if (squadCount > peakSquad) {
            peakSquad = squadCount;
            prefs.updateBest("gate_max_squad", peakSquad);
        }
        if (squadCount <= 0 && before > 0 && state == STATE_PLAY) {
            triggerLose();
        }
    }

    private void breakBarrel(BarrelObj br) {
        br.broken = true;
        float sc = perspScale(br.z);
        float bx = projX(br.laneX, br.z);
        float by = projY(br.z) - 18f * dp() * sc;
        spawnBurst(bx, by, 0xFFFFD36B, 22);
        spawnRing(bx, by, 72f * dp() * sc, 0.36f, 0xFFFFE066);
        shakePow = Math.max(shakePow, 8f * dp());
        hitstop = 0.04f;
        audio.bomb();
        haptics.stamp();
        runCoins += 12;

        if (feverTimer <= 0f) {
            fever = Math.min(100f, fever + 12f);
            if (fever >= 100f) triggerFever();
        }

        if (br.weaponType == 5) {
            drones = Math.min(2, drones + 1);
            showBanner("解锁浮空护卫无人机 ×" + drones + "！", 0xFF7CE8FF, 1.8f);
            addPop(bx, by, -54f * dp(), 20f * dp(), 0.95f, "+护卫无人机!", 0xFF7CE8FF);
        } else {
            weaponType = br.weaponType;
            String wn = WEAP_NAMES[weaponType];
            showBanner("全军换装：" + wn + "！", WEAP_COLS[weaponType], 1.8f);
            addPop(bx, by, -54f * dp(), 21f * dp(), 0.95f, wn + "!", WEAP_COLS[weaponType]);
        }
    }

    private void registerKill(EnemyObj e) {
        runKills++;
        runCoins += e.coinDrop;
        combo++;
        if (combo > maxCombo) maxCombo = combo;
        comboTimer = 2.4f;
        comboPop = 1f;
        if (feverTimer <= 0f) {
            fever = Math.min(100f, fever + (e.brute ? 12f : 2.6f));
            if (fever >= 100f) triggerFever();
        }

        float sc = perspScale(e.z);
        float ex = projX(e.laneX, e.z);
        float ey = projY(e.z) - 18f * dp() * sc;
        if (e.boss) {
            activeBoss = null;
            spawnBurst(ex, ey, 0xFFFFD36B, 44);
            spawnBurst(ex, ey, 0xFFFF4D42, 34);
            spawnRing(ex, ey, 160f * dp(), 0.55f, 0xFFFFE066);
            shakePow = 16f * dp();
            hitstop = 0.16f;
            audio.win();
            haptics.stamp();
            addPop(ex, ey - 10f * dp(), -40f * dp(), 28f * dp(), 1.2f, "霸主击溃！", 0xFFFFE066);
            triggerWin();
        } else {
            spawnRagdoll(ex, ey, sc, e.brute);
            spawnBurst(ex, ey, e.brute ? 0xFFFF9A3C : 0xFFF03E38, e.brute ? 16 : 6);
            if (e.brute) {
                spawnRing(ex, ey, 68f * dp() * sc, 0.34f, 0xFFFFB84D);
                shakePow = Math.max(shakePow, 5.5f * dp());
                audio.bomb();
                haptics.heavy();
                addPop(ex, ey - 10f * dp(), -50f * dp(), 16f * dp(), 0.78f, "铁盾击破 +" + e.coinDrop, 0xFFFFE066);
            }
        }
    }

    private void damageSquad(int loss, float laneX) {
        squadCount = Math.max(0, squadCount - loss);
        hurtFlash = 0.92f;
        shakePow = Math.max(shakePow, 9f * dp());
        audio.invalid();
        haptics.heavy();
        float sx = projX(laneX, 0.04f);
        spawnBurst(sx, projY(0.05f) - 10f * dp(), 0xFFFF4D52, 14);
        spawnRing(sx, projY(0.05f) - 8f * dp(), 48f * dp(), 0.28f, 0xFFFF5C5C);
        addPop(sx, squadY - 30f * dp(), -48f * dp(), 20f * dp(), 0.8f, "-" + loss, 0xFFFF6B6B);
        if (squadCount <= 0) {
            triggerLose();
        }
    }

    private void triggerWin() {
        prefs.addGateCoins(runCoins);
        prefs.unlockGateStage(stage + 1);
        prefs.updateBest("gate_max_squad", peakSquad);
        state = STATE_WIN;
        pressedCtrl = -1;
        draggingLane = false;
    }

    private void triggerLose() {
        if (state == STATE_LOSE) return;
        prefs.addGateCoins(Math.max(12, runCoins));
        prefs.updateBest("gate_max_squad", peakSquad);
        state = STATE_LOSE;
        pressedCtrl = -1;
        draggingLane = false;
    }

    private void spawnBurst(float x, float y, int col, int count) {
        float dp = dp();
        for (int i = 0; i < count; i++) {
            if (sparks.size() > 210) break;
            double ang = rng.nextDouble() * Math.PI * 2.0;
            float sp = (70f + rng.nextFloat() * 210f) * dp;
            float sz = (2.6f + rng.nextFloat() * 4.4f) * dp;
            float life = 0.22f + rng.nextFloat() * 0.26f;
            sparks.add(new SparkFx(x, y, (float) Math.cos(ang) * sp, (float) Math.sin(ang) * sp - 45f * dp, sz, life, i % 4 == 0 ? 0xFFFFF8E6 : col));
        }
    }

    private void spawnRing(float x, float y, float maxR, float life, int col) {
        if (rings.size() < 28) rings.add(new RingFx(x, y, maxR, life, col));
    }

    private void spawnRagdoll(float x, float y, float sc, boolean isBrute) {
        if (ragdolls.size() >= 48) ragdolls.remove(0);
        float dp = dp();
        float dir = (rng.nextBoolean() ? -1f : 1f) * (0.45f + rng.nextFloat() * 0.9f);
        ragdolls.add(new RagdollFx(
            x, y,
            dir * (115f + rng.nextFloat() * 145f) * dp,
            -(165f + rng.nextFloat() * 145f) * dp,
            (rng.nextFloat() - 0.5f) * 0.8f,
            dir * (7f + rng.nextFloat() * 9f),
            sc * (isBrute ? 1.35f : 0.95f),
            0.48f + rng.nextFloat() * 0.18f,
            isBrute ? 0xFFA61C3C : 0xFFEF2D32
        ));
    }

    private void addPop(float x, float y, float vy, float size, float life, String text, int col) {
        if (pops.size() < 36) pops.add(new FloatPop(x, y, vy, size, life, text, col));
    }

    private void updateFx(float dt) {
        float dp = dp();
        for (int i = sparks.size() - 1; i >= 0; i--) {
            SparkFx s = sparks.get(i);
            s.life -= dt;
            if (s.life <= 0f) { sparks.remove(i); continue; }
            s.vy += 430f * dp * dt;
            s.x += s.vx * dt;
            s.y += s.vy * dt;
        }
        for (int i = rings.size() - 1; i >= 0; i--) {
            RingFx r = rings.get(i);
            r.life -= dt;
            if (r.life <= 0f) rings.remove(i);
        }
        for (int i = ragdolls.size() - 1; i >= 0; i--) {
            RagdollFx rd = ragdolls.get(i);
            rd.life -= dt;
            if (rd.life <= 0f) { ragdolls.remove(i); continue; }
            rd.vy += 620f * dp * dt;
            rd.x += rd.vx * dt;
            rd.y += rd.vy * dt;
            rd.rot += rd.vrot * dt;
        }
        for (int i = pops.size() - 1; i >= 0; i--) {
            FloatPop fp = pops.get(i);
            fp.life -= dt;
            if (fp.life <= 0f) { pops.remove(i); continue; }
            fp.y += fp.vy * dt;
            fp.vy *= 0.94f;
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float dp = dp();

        float sx = 0f, sy = 0f;
        if (shakePow > 0.2f) {
            sx = (rng.nextFloat() * 2f - 1f) * shakePow;
            sy = (rng.nextFloat() * 2f - 1f) * shakePow;
        }

        c.save();
        c.translate(sx, sy);

        drawBackdropAndBridge(c, w, h, dp);

        if (bossWarnTimer > 0f && activeBoss != null) {
            drawBossWarningLane(c, dp);
        }

        drawQueue.clear();
        for (GateObj g : gates) if (!g.consumed && g.z <= 1.06f) drawQueue.add(new DrawItem(g.z, 0, g));
        for (BarrelObj b : barrels) if (!b.broken && b.z <= 1.06f) drawQueue.add(new DrawItem(b.z, 1, b));
        for (EnemyObj e : enemies) if (e.z <= 1.12f) drawQueue.add(new DrawItem(e.z, 2, e));
        for (SawObj s : saws) if (s.z <= 1.06f) drawQueue.add(new DrawItem(s.z, 3, s));
        for (BossOrb o : bossOrbs) if (o.alive && o.z <= 1.06f) drawQueue.add(new DrawItem(o.z, 4, o));
        Collections.sort(drawQueue);

        for (DrawItem item : drawQueue) {
            if (item.type == 0) drawGate(c, (GateObj) item.ref, dp);
            else if (item.type == 1) drawBarrel(c, (BarrelObj) item.ref, dp);
            else if (item.type == 2) drawEnemy(c, (EnemyObj) item.ref, dp);
            else if (item.type == 3) drawSaw(c, (SawObj) item.ref, dp);
            else if (item.type == 4) drawBossOrb(c, (BossOrb) item.ref, dp);
        }

        drawBullets(c, dp);

        if (squadCount > 0) {
            drawSquad(c, dp);
        }

        drawFx(c, dp);

        c.restore();

        // 超载金边 / 受击红边
        if (feverTimer > 0f && state == STATE_PLAY) {
            float fa = 0.28f + 0.16f * (float) Math.sin(time * 16f);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(10f * dp);
            p.setColor(UiUtil.withAlpha(0xFFFFE066, (int) (fa * 255)));
            c.drawRect(0, 0, w, h, p);
        }
        if (hurtFlash > 0.04f) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(14f * dp);
            p.setColor(UiUtil.withAlpha(0xFFE83838, (int) (hurtFlash * 175)));
            c.drawRect(0, 0, w, h, p);
        }

        drawTopHud(c, w, dp);

        if (bannerTimer > 0f && !bannerText.isEmpty() && state == STATE_PLAY) {
            float alpha = Math.min(1f, bannerTimer * 2.2f);
            float bw = Math.min(w - 40f * dp, 308f * dp);
            tmpRect.set((w - bw) / 2f, horizonY - 56f * dp, (w + bw) / 2f, horizonY - 20f * dp);
            p.setStyle(Paint.Style.FILL);
            p.setColor(UiUtil.withAlpha(0xFF0E1B2E, (int) (228 * alpha)));
            c.drawRoundRect(tmpRect, 18f * dp, 18f * dp, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.8f * dp);
            p.setColor(UiUtil.withAlpha(bannerColor, (int) (240 * alpha)));
            c.drawRoundRect(tmpRect, 18f * dp, 18f * dp, p);
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(UiUtil.serifBold());
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(13f * dp);
            p.setColor(UiUtil.withAlpha(bannerColor, (int) (255 * alpha)));
            c.drawText(bannerText, tmpRect.centerX(), tmpRect.centerY() + 4.5f * dp, p);
        }

        if (state != STATE_PLAY) {
            drawPaperOverlay(c, w, h, dp);
        }
    }

    private void drawBackdropAndBridge(Canvas c, int w, int h, float dp) {
        if (skyGrad == null || lastSkyH != h) {
            lastSkyH = h;
            skyGrad = new LinearGradient(0, 0, 0, h,
                new int[]{0xFF0A1526, 0xFF162B46, 0xFF1C3652, 0xFF0F1E32},
                new float[]{0f, 0.24f, 0.58f, 1f}, Shader.TileMode.CLAMP);
        }
        p.setShader(skyGrad);
        p.setStyle(Paint.Style.FILL);
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        // 星盘与星空
        float astroCx = w * 0.5f, astroCy = horizonY - 26f * dp;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * dp);
        p.setColor(0x28E7C67D);
        c.drawCircle(astroCx, astroCy, w * 0.30f, p);
        c.drawCircle(astroCx, astroCy, w * 0.44f, p);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < starX.length; i++) {
            float tw = 0.45f + 0.55f * (float) Math.sin(time * 2.1f + i * 1.3f);
            p.setColor(UiUtil.withAlpha(i % 3 == 0 ? 0xFFF3D186 : 0xFFD9ECFF, (int) (175 * tw)));
            c.drawCircle(starX[i] * w, starY[i] * (horizonY + 14f * dp), starS[i] * dp * 0.7f, p);
        }

        float botY = h + 12f * dp;
        float botHalf = projHalfW(-0.12f);
        float topHalf = farHalfW;

        // 桥侧厚石墙
        tmpPath.reset();
        tmpPath.moveTo(w / 2f - topHalf - 8f * dp, horizonY);
        tmpPath.lineTo(w / 2f + topHalf + 8f * dp, horizonY);
        tmpPath.lineTo(w / 2f + botHalf + 22f * dp, botY);
        tmpPath.lineTo(w / 2f - botHalf - 22f * dp, botY);
        tmpPath.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF162335);
        c.drawPath(tmpPath, p);

        // 桥面主基底
        tmpPath.reset();
        tmpPath.moveTo(w / 2f - topHalf, horizonY);
        tmpPath.lineTo(w / 2f + topHalf, horizonY);
        tmpPath.lineTo(w / 2f + botHalf, botY);
        tmpPath.lineTo(w / 2f - botHalf, botY);
        tmpPath.close();
        p.setColor(0xFF24374D);
        c.drawPath(tmpPath, p);

        // 固定石板横纹（原地守桥，不再滚屏）
        for (int i = 0; i < 10; i++) {
            float z1 = 0.08f + i * 0.095f;
            float z2 = Math.min(0.99f, z1 + 0.044f);
            if (z1 > 0.99f) continue;
            float y1 = projY(z1), y2 = projY(z2);
            float hw1 = projHalfW(z1), hw2 = projHalfW(z2);
            tmpPath.reset();
            tmpPath.moveTo(w / 2f - hw2, y2);
            tmpPath.lineTo(w / 2f + hw2, y2);
            tmpPath.lineTo(w / 2f + hw1, y1);
            tmpPath.lineTo(w / 2f - hw1, y1);
            tmpPath.close();
            p.setColor(i % 2 == 0 ? 0xFF2C415A : 0xFF283C53);
            c.drawPath(tmpPath, p);
        }

        // 固定中轴虚线
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.0f * dp);
        p.setColor(0x55E7C67D);
        for (int i = 0; i < 8; i++) {
            float z1 = 0.10f + i * 0.11f;
            float z2 = Math.min(0.98f, z1 + 0.055f);
            c.drawLine(w / 2f, projY(z1), w / 2f, projY(z2), p);
        }

        // 两侧黄铜护栏
        p.setStrokeWidth(3.2f * dp);
        p.setColor(0xFFD19A3C);
        c.drawLine(w / 2f - topHalf, horizonY, w / 2f - botHalf, botY, p);
        c.drawLine(w / 2f + topHalf, horizonY, w / 2f + botHalf, botY, p);

        // 固定桥墩灯柱（空间静态锚点）
        p.setStyle(Paint.Style.FILL);
        float[] lampZs = {0.22f, 0.44f, 0.68f, 0.90f};
        for (float lz : lampZs) {
            float sc = perspScale(lz), ly = projY(lz), hw = projHalfW(lz);
            float pw = Math.max(3f, 7f * dp * sc), ph = 24f * dp * sc;
            for (int side = -1; side <= 1; side += 2) {
                float px = w / 2f + side * (hw + 4f * dp * sc);
                p.setColor(0xFF1C2C40);
                c.drawRect(px - pw * 0.5f, ly - ph, px + pw * 0.5f, ly, p);
                p.setColor(0xFFE7C67D);
                c.drawRect(px - pw * 0.65f, ly - ph, px + pw * 0.65f, ly - ph + 3.2f * dp * sc, p);
                p.setColor(0x59FFD678);
                c.drawCircle(px, ly - ph - 2f * dp * sc, 7f * dp * sc, p);
                p.setColor(0xFFFFF1BE);
                c.drawCircle(px, ly - ph - 2f * dp * sc, 2.8f * dp * sc, p);
            }
        }

        // 远端红潮裂隙拱门
        float pGlow = 0.55f + 0.45f * (float) Math.sin(time * 4.5f) + portalPulse * 0.65f;
        float archW = topHalf * 1.06f, archH = 38f * dp;
        tmpRect.set(w / 2f - archW * 0.92f, horizonY - archH * 0.85f, w / 2f + archW * 0.92f, horizonY + archH * 0.85f);
        p.setStyle(Paint.Style.FILL);
        p.setColor(UiUtil.withAlpha(0xFFE62D38, (int) (Math.min(0.65f, 0.24f * pGlow) * 255)));
        c.drawArc(tmpRect, 180f, 180f, true, p);

        tmpRect.set(w / 2f - archW, horizonY + 2f * dp - archH, w / 2f + archW, horizonY + 2f * dp + archH);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(4.2f * dp);
        p.setColor(0xFFD19A3C);
        c.drawArc(tmpRect, 180f, 180f, false, p);

        tmpRect.set(w / 2f - archW * 0.86f, horizonY + 2f * dp - archH * 0.82f, w / 2f + archW * 0.86f, horizonY + 2f * dp + archH * 0.82f);
        p.setStrokeWidth(2.2f * dp);
        p.setColor(UiUtil.withAlpha(0xFFFF695F, (int) (Math.min(1f, 0.55f * pGlow) * 255)));
        c.drawArc(tmpRect, 180f, 180f, false, p);

        // 近端守桥能量防线掩体（z = 0.075）
        float barZ = 0.075f, barY = projY(barZ), barHW = projHalfW(barZ);
        int barFill;
        int barEdge;
        if (threatLevel > 0.25f) {
            float pulse = 0.45f + 0.35f * (float) Math.sin(time * 22f);
            barFill = UiUtil.withAlpha(0xFFFF524E, (int) (pulse * 255));
            barEdge = 0xFFFF685C;
        } else if (feverTimer > 0f) {
            barFill = 0xB8FFE066;
            barEdge = 0xFFFFE066;
        } else {
            barFill = 0x8547D4FF;
            barEdge = 0xFF7CE8FF;
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(barFill);
        c.drawRect(w / 2f - barHW, barY - 12f * dp, w / 2f + barHW, barY - 2f * dp, p);
        p.setColor(0xFF1A2B3E);
        tmpRect.set(w / 2f - barHW - 4f * dp, barY - 4f * dp, w / 2f + barHW + 4f * dp, barY + 5f * dp);
        c.drawRoundRect(tmpRect, 4f * dp, 4f * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.2f * dp);
        p.setColor(barEdge);
        c.drawLine(w / 2f - barHW, barY - 12f * dp, w / 2f + barHW, barY - 12f * dp, p);

        p.setStyle(Paint.Style.FILL);
        for (int side = -1; side <= 1; side += 2) {
            float px = w / 2f + side * (barHW - 2f * dp);
            p.setColor(0xFFD19A3C);
            tmpRect.set(px - 6f * dp, barY - 22f * dp, px + 6f * dp, barY + 2f * dp);
            c.drawRoundRect(tmpRect, 3f * dp, 3f * dp, p);
            p.setColor(threatLevel > 0.25f ? 0xFFFF5C52 : 0xFF7CE8FF);
            c.drawCircle(px, barY - 17f * dp, 3.6f * dp, p);
        }
    }

    private void drawBossWarningLane(Canvas c, float dp) {
        float pulse = 0.35f + 0.35f * (float) Math.sin(time * 24f);
        float zTop = activeBoss.z - 0.04f;
        float zBot = 0.02f;
        float yTop = projY(zTop), yBot = projY(zBot);
        float xLTop = projX(bossWarnLane - 0.21f, zTop), xRTop = projX(bossWarnLane + 0.21f, zTop);
        float xLBot = projX(bossWarnLane - 0.21f, zBot), xRBot = projX(bossWarnLane + 0.21f, zBot);
        tmpPath.reset();
        tmpPath.moveTo(xLTop, yTop);
        tmpPath.lineTo(xRTop, yTop);
        tmpPath.lineTo(xRBot, yBot);
        tmpPath.lineTo(xLBot, yBot);
        tmpPath.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(UiUtil.withAlpha(0xFFFF384C, (int) (115 * pulse)));
        c.drawPath(tmpPath, p);
    }

    private void drawGate(Canvas c, GateObj g, float dp) {
        float sc = perspScale(g.z);
        float yBase = projY(g.z) - g.kick * 6f * dp * sc;
        float hw = projHalfW(g.z) * 0.47f;
        float cx = projX(g.laneX, g.z);
        float gh = 68f * dp * sc;

        boolean positive = (g.kind == GATE_ADD && g.value > 0)
            || (g.kind == GATE_MUL && g.value >= 2)
            || (g.kind == GATE_RATE);

        int fillCol = g.kind == GATE_RATE ? 0xCC1E8E68 : (positive ? 0xCC1D7CC2 : 0xCCC93338);
        int edgeCol = g.kind == GATE_RATE ? 0xFF7CF5C0 : (positive ? 0xFF7CE8FF : 0xFFFF8C8C);
        if (g.flash > 0.1f) {
            fillCol = UiUtil.mixColor(fillCol, 0xEEFFFFFF, g.flash * 0.55f);
        }

        tmpRect.set(cx - hw, yBase - gh, cx + hw, yBase);
        p.setStyle(Paint.Style.FILL);
        p.setColor(fillCol);
        c.drawRoundRect(tmpRect, 8f * dp * sc, 8f * dp * sc, p);

        p.setColor(0x28FFFFFF);
        c.drawRoundRect(tmpRect.left + 4f * dp * sc, tmpRect.top + 4f * dp * sc, tmpRect.right - 4f * dp * sc, tmpRect.top + gh * 0.32f, 5f * dp * sc, 5f * dp * sc, p);

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.5f, 2.8f * dp * sc));
        p.setColor(edgeCol);
        c.drawRoundRect(tmpRect, 8f * dp * sc, 8f * dp * sc, p);

        float postW = Math.max(3f, 6.5f * dp * sc);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFE7C67D);
        c.drawRoundRect(tmpRect.left - postW * 0.5f, tmpRect.top - 4f * dp * sc, tmpRect.left + postW * 0.5f, yBase + 2f * dp * sc, 3f * dp * sc, 3f * dp * sc, p);
        c.drawRoundRect(tmpRect.right - postW * 0.5f, tmpRect.top - 4f * dp * sc, tmpRect.right + postW * 0.5f, yBase + 2f * dp * sc, 3f * dp * sc, 3f * dp * sc, p);

        float prog = UiUtil.clamp01(g.charge / Math.max(1f, g.stepHp));
        if (prog > 0.02f) {
            float barH = Math.max(2.5f, 5f * dp * sc);
            p.setColor(0x660B1628);
            c.drawRoundRect(tmpRect.left + 6f * dp * sc, tmpRect.bottom - barH - 4f * dp * sc,
                tmpRect.right - 6f * dp * sc, tmpRect.bottom - 4f * dp * sc, barH / 2f, barH / 2f, p);
            p.setColor(0xFFFFE066);
            float bw = (tmpRect.width() - 12f * dp * sc) * prog;
            c.drawRoundRect(tmpRect.left + 6f * dp * sc, tmpRect.bottom - barH - 4f * dp * sc,
                tmpRect.left + 6f * dp * sc + bw, tmpRect.bottom - 4f * dp * sc, barH / 2f, barH / 2f, p);
        }

        String label;
        if (g.kind == GATE_ADD) label = (g.value > 0 ? "+" : "") + g.value;
        else if (g.kind == GATE_MUL) label = "×" + g.value;
        else label = "射速+" + g.value + "%";

        p.setTypeface(UiUtil.serifBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(Math.max(11f, (g.kind == GATE_RATE ? 17f : 26f) * dp * sc));
        p.setColor(0xAA0A1322);
        c.drawText(label, cx + 1.5f * dp * sc, tmpRect.centerY() + 8f * dp * sc + 1.5f * dp * sc, p);
        p.setColor(0xFFFFFCF5);
        c.drawText(label, cx, tmpRect.centerY() + 8f * dp * sc, p);
    }

    private void drawBarrel(Canvas c, BarrelObj b, float dp) {
        float sc = perspScale(b.z);
        float cx = projX(b.laneX, b.z);
        float cy = projY(b.z);
        float sz = 68f * dp * sc;

        p.setStyle(Paint.Style.FILL);
        p.setColor(0x66060C16);
        c.drawOval(cx - sz * 0.40f, cy - sz * 0.08f, cx + sz * 0.40f, cy + sz * 0.14f, p);

        int glowCol = b.weaponType == 5 ? 0xFF7CE8FF : WEAP_COLS[b.weaponType];
        p.setColor(UiUtil.withAlpha(glowCol, 72));
        c.drawCircle(cx, cy - sz * 0.46f, sz * 0.46f, p);

        tmpRect.set(cx - sz * 0.5f, cy - sz * 0.94f, cx + sz * 0.5f, cy + sz * 0.06f);
        if (bmpBarrel != null) {
            c.drawBitmap(bmpBarrel, null, tmpRect, b.flash > 0.12f ? flashPaint : bmpPaint);
        }

        String wLabel = b.weaponType == 5 ? "护卫无人机" : WEAP_NAMES[b.weaponType];
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(UiUtil.sansBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(Math.max(9.5f, 12f * dp * sc));
        p.setColor(0xCC0A1322);
        c.drawText(wLabel, cx + 1f, tmpRect.top - 9f * dp * sc + 1f, p);
        p.setColor(glowCol);
        c.drawText(wLabel, cx, tmpRect.top - 9f * dp * sc, p);

        float bw = sz * 0.88f, bh = Math.max(3.5f, 5.5f * dp * sc);
        float hpRatio = UiUtil.clamp01(b.hp / (float) Math.max(1, b.maxHp));
        p.setColor(0xBB0A1322);
        c.drawRoundRect(cx - bw / 2f, tmpRect.top - bh - 1f * dp * sc, cx + bw / 2f, tmpRect.top - 1f * dp * sc, bh / 2f, bh / 2f, p);
        p.setColor(0xFFFFD36B);
        c.drawRoundRect(cx - bw / 2f, tmpRect.top - bh - 1f * dp * sc, cx - bw / 2f + bw * hpRatio, tmpRect.top - 1f * dp * sc, bh / 2f, bh / 2f, p);
    }

    private void drawSaw(Canvas c, SawObj s, float dp) {
        float sc = perspScale(s.z);
        float cx = projX(s.laneX, s.z);
        float cy = projY(s.z);
        float rad = projHalfW(s.z) * s.radius * 1.12f;

        p.setStyle(Paint.Style.FILL);
        p.setColor(0x77050A14);
        c.drawOval(cx - rad * 1.05f, cy - rad * 0.50f, cx + rad * 1.05f, cy + rad * 0.22f, p);

        c.save();
        c.translate(cx, cy - rad * 0.16f);
        c.scale(1f, 0.56f);
        c.rotate((float) Math.toDegrees(s.angle));
        tmpRect.set(-rad, -rad, rad, rad);
        if (bmpSaw != null) {
            c.drawBitmap(bmpSaw, null, tmpRect, bmpPaint);
        }
        c.restore();
    }

    private void drawEnemy(Canvas c, EnemyObj e, float dp) {
        float sc = perspScale(e.z);
        float cx = projX(e.laneX, e.z);
        float cy = projY(e.z);

        if (e.boss) {
            drawBossModel(c, e, cx, cy, sc, dp);
            return;
        }

        float sz = (e.brute ? 86f : 56f) * dp * sc;
        float strideSin = (float) Math.sin(e.wobble);
        float bob = Math.abs(strideSin) * (e.brute ? 3.2f : 5.0f) * dp * sc;

        p.setStyle(Paint.Style.FILL);
        p.setColor(0x6B060C16);
        c.drawOval(cx - sz * 0.34f, cy - sz * 0.08f, cx + sz * 0.34f, cy + sz * 0.12f, p);

        Bitmap bmp = e.brute ? bmpBrute : bmpGrunt;
        float y = cy - sz * 0.94f - bob;
        if (bmp != null) {
            c.save();
            c.translate(cx, y + sz * 0.5f);
            if (!e.brute) {
                float flip = strideSin < 0f ? -1f : 1f;
                c.scale(flip, 1f);
                c.rotate(strideSin * 3.5f);
            } else {
                c.rotate(strideSin * 2.2f);
            }
            tmpRect.set(-sz * 0.5f, -sz * 0.5f, sz * 0.5f, sz * 0.5f);
            c.drawBitmap(bmp, null, tmpRect, e.flash > 0.12f ? flashPaint : bmpPaint);
            c.restore();
        }

        if (e.brute || e.hp < e.maxHp) {
            float bw = sz * 0.68f, bh = Math.max(2.6f, 4.2f * dp * sc);
            float ratio = UiUtil.clamp01(e.hp / (float) Math.max(1, e.maxHp));
            float by = y - bh - 2f * dp * sc;
            p.setColor(0xBB0A1322);
            c.drawRoundRect(cx - bw / 2f, by, cx + bw / 2f, by + bh, bh / 2f, bh / 2f, p);
            p.setColor(0xFFFF5A52);
            c.drawRoundRect(cx - bw / 2f, by, cx - bw / 2f + bw * ratio, by + bh, bh / 2f, bh / 2f, p);
        }
    }

    private void drawBossModel(Canvas c, EnemyObj b, float cx, float cy, float sc, float dp) {
        float sz = 212f * dp * sc;
        float bob = (float) Math.sin(time * 5.2f) * 4.5f * dp * sc;

        p.setStyle(Paint.Style.FILL);
        p.setColor(0x80050A14);
        c.drawOval(cx - sz * 0.44f, cy - sz * 0.08f, cx + sz * 0.44f, cy + sz * 0.14f, p);
        float glow = 0.70f + 0.30f * (float) Math.sin(time * 9f);
        p.setColor(UiUtil.withAlpha(0xFFFF4252, (int) (72 * glow)));
        c.drawCircle(cx, cy - sz * 0.52f + bob, sz * 0.36f, p);

        tmpRect.set(cx - sz * 0.5f, cy - sz * 0.94f + bob, cx + sz * 0.5f, cy + sz * 0.06f + bob);
        if (bmpBoss != null) {
            c.drawBitmap(bmpBoss, null, tmpRect, b.flash > 0.12f ? flashPaint : bmpPaint);
        }

        float bw = sz * 0.84f, bh = Math.max(7f, 10.5f * dp * sc);
        float hpRatio = UiUtil.clamp01(b.hp / (float) Math.max(1, b.maxHp));
        float by = tmpRect.top - bh - 6f * dp * sc;
        p.setColor(0xCC0A1220);
        c.drawRoundRect(cx - bw / 2f, by, cx + bw / 2f, by + bh, bh / 2f, bh / 2f, p);
        p.setColor(0xFFFF424E);
        c.drawRoundRect(cx - bw / 2f, by, cx - bw / 2f + bw * hpRatio, by + bh, bh / 2f, bh / 2f, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * dp);
        p.setColor(0xFFE7C67D);
        c.drawRoundRect(cx - bw / 2f, by, cx + bw / 2f, by + bh, bh / 2f, bh / 2f, p);
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(UiUtil.serifBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(Math.max(10.5f, 13f * dp * sc));
        p.setColor(0xFFFFE7A0);
        c.drawText("火柴人霸主  " + Math.max(0, b.hp), cx, by - 5f * dp * sc, p);
    }

    private void drawBossOrb(Canvas c, BossOrb o, float dp) {
        float sc = perspScale(o.z);
        float cx = projX(o.laneX, o.z);
        float cy = projY(o.z) - 16f * dp * sc;
        float rad = 18f * dp * sc;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x55FF3548);
        c.drawCircle(cx, cy, rad * 1.45f, p);
        p.setColor(0xFFFF4B5C);
        c.drawCircle(cx, cy, rad, p);
        p.setColor(0xFFFFF4C2);
        c.drawCircle(cx, cy, rad * 0.45f, p);
    }

    private void drawBullets(Canvas c, float dp) {
        p.setStyle(Paint.Style.FILL);
        for (BulletObj b : bullets) {
            if (!b.alive) continue;
            float sc = perspScale(b.z);
            float cx = projX(b.laneX, b.z);
            float cy = projY(b.z) - 16f * dp * sc;
            int col = b.fever ? 0xFFFFE066 : WEAP_COLS[b.weapon];
            if (b.weapon == WEAP_LASER) {
                float bw = Math.max(2.4f, 4.6f * dp * sc);
                float bh = Math.max(14f, 34f * dp * sc);
                p.setColor(UiUtil.withAlpha(col, 145));
                c.drawRoundRect(cx - bw * 1.6f, cy - bh, cx + bw * 1.6f, cy + 6f * dp * sc, bw, bw, p);
                p.setColor(0xFFFFFFFF);
                c.drawRoundRect(cx - bw * 0.65f, cy - bh, cx + bw * 0.65f, cy + 2f * dp * sc, bw, bw, p);
            } else if (b.weapon == WEAP_MISSILE) {
                float r = Math.max(3.2f, 6.2f * dp * sc);
                p.setColor(0x73FF8C42);
                c.drawOval(cx - r * 0.7f, cy - r * 0.6f, cx + r * 0.7f, cy + r * 3.0f, p);
                p.setColor(0xFFFF5B3C);
                c.drawRoundRect(cx - r * 0.7f, cy - r * 2.1f, cx + r * 0.7f, cy + r * 0.9f, r, r, p);
                p.setColor(0xFFFFF4BD);
                c.drawCircle(cx, cy + r * 0.8f, r * 0.65f, p);
            } else {
                float bw = Math.max(2.1f, (b.weapon == WEAP_MINIGUN ? 3.2f : 3.9f) * dp * sc);
                float bh = Math.max(8f, (b.weapon == WEAP_MINIGUN ? 18f : 14f) * dp * sc);
                p.setColor(col);
                c.drawRoundRect(cx - bw, cy - bh, cx + bw, cy + bh * 0.4f, bw, bw, p);
                p.setColor(0xFFFFFEF4);
                c.drawRoundRect(cx - bw * 0.5f, cy - bh * 0.85f, cx + bw * 0.5f, cy, bw * 0.5f, bw * 0.5f, p);
            }
        }
    }

    private void drawSquad(Canvas c, float dp) {
        int visible = Math.min(56, squadCount);
        float spreadBoost = 1f + Math.min(0.45f, squadCount * 0.0045f);
        float kickY = state == STATE_PLAY ? recoilKick * 3.2f * dp : 0f;
        for (int i = visible - 1; i >= 0; i--) {
            float lx = Math.max(-0.90f, Math.min(0.90f, squadX + formOx[i] * spreadBoost));
            float z = formOz[i];
            float sc = perspScale(z);
            float cx = projX(lx, z);
            float cy = projY(z);
            float sz = 52f * dp * sc;
            float breath = (float) Math.sin(time * 4.5f + i * 0.7f) * 0.8f * dp * sc;
            float rk = (i < 12 ? kickY : kickY * 0.5f) * sc;

            p.setStyle(Paint.Style.FILL);
            p.setColor(0x70060C16);
            c.drawOval(cx - sz * 0.34f, cy - sz * 0.08f, cx + sz * 0.34f, cy + sz * 0.12f, p);

            tmpRect.set(cx - sz * 0.5f, cy - sz * 0.92f + breath + rk, cx + sz * 0.5f, cy + sz * 0.08f + breath + rk);
            if (bmpTrooper != null) {
                c.drawBitmap(bmpTrooper, null, tmpRect, bmpPaint);
            }

            if (i < 6 && muzzleFlash > 0.30f && state == STATE_PLAY) {
                int mc = feverTimer > 0f ? 0xFFFFE066 : WEAP_COLS[weaponType];
                p.setColor(UiUtil.withAlpha(mc, (int) (220 * muzzleFlash)));
                c.drawCircle(cx + sz * 0.30f, tmpRect.top + sz * 0.30f, sz * 0.14f * muzzleFlash, p);
                p.setColor(0xFFFFFFFF);
                c.drawCircle(cx + sz * 0.30f, tmpRect.top + sz * 0.30f, sz * 0.07f * muzzleFlash, p);
            }
        }

        for (int d = 0; d < drones; d++) {
            float side = d == 0 ? -0.38f : 0.38f;
            float dx = projX(Math.max(-0.92f, Math.min(0.92f, squadX + side)), 0.04f);
            float dy = projY(0.04f) - 44f * dp + (float) Math.sin(time * 6f + d * 2f) * 4.5f * dp;
            float dsz = 48f * dp;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x447CE8FF);
            c.drawCircle(dx, dy, dsz * 0.36f, p);
            tmpRect.set(dx - dsz * 0.5f, dy - dsz * 0.5f, dx + dsz * 0.5f, dy + dsz * 0.5f);
            if (bmpDrone != null) {
                c.drawBitmap(bmpDrone, null, tmpRect, bmpPaint);
            }
        }

        float badgeCx = projX(squadX, 0f);
        float badgeCy = squadY + 40f * dp;
        float bScale = 1f + squadPulse * 0.22f;
        c.save();
        c.translate(badgeCx, badgeCy);
        c.scale(bScale, bScale);
        tmpRect.set(-36f * dp, -13f * dp, 36f * dp, 13f * dp);
        p.setStyle(Paint.Style.FILL);
        p.setColor(feverTimer > 0f ? 0xF03C2C0E : 0xF010243C);
        c.drawRoundRect(tmpRect, 13f * dp, 13f * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2f * dp);
        p.setColor(feverTimer > 0f ? 0xFFFFE066 : 0xFFE7C67D);
        c.drawRoundRect(tmpRect, 13f * dp, 13f * dp, p);
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(UiUtil.serifBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(15f * dp);
        p.setColor(0xFFFFF8E6);
        c.drawText("×" + squadCount, 0, 5.5f * dp, p);
        c.restore();
    }

    private void drawFx(Canvas c, float dp) {
        // 冲击波纹
        p.setStyle(Paint.Style.STROKE);
        for (RingFx rg : rings) {
            float t = 1f - UiUtil.clamp01(rg.life / rg.maxLife);
            float curR = rg.r + (rg.maxR - rg.r) * (1f - (1f - t) * (1f - t));
            p.setStrokeWidth(Math.max(1.5f, 5.5f * (1f - t) * dp));
            p.setColor(UiUtil.withAlpha(rg.col, (int) ((1f - t) * 215)));
            c.drawOval(rg.x - curR, rg.y - curR * 0.62f, rg.x + curR, rg.y + curR * 0.62f, p);
        }

        // 击飞红火柴人翻滚布娃娃
        p.setStrokeCap(Paint.Cap.ROUND);
        for (RagdollFx rd : ragdolls) {
            float a = Math.min(1f, UiUtil.clamp01(rd.life / rd.maxLife) * 1.4f);
            float s = 15f * dp * rd.sc;
            int col = UiUtil.withAlpha(rd.col, (int) (a * 255));
            c.save();
            c.translate(rd.x, rd.y);
            c.rotate((float) Math.toDegrees(rd.rot));
            p.setStyle(Paint.Style.STROKE);
            p.setColor(col);
            p.setStrokeWidth(Math.max(2.2f, s * 0.34f));
            c.drawLine(0f, -s * 0.4f, 0f, s * 0.45f, p);
            p.setStrokeWidth(Math.max(1.8f, s * 0.25f));
            c.drawLine(-s * 0.58f, -s * 0.12f, s * 0.58f, -s * 0.24f, p);
            c.drawLine(0f, s * 0.42f, -s * 0.46f, s * 0.95f, p);
            c.drawLine(0f, s * 0.42f, s * 0.48f, s * 0.86f, p);
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(0f, -s * 0.72f, s * 0.34f, p);
            p.setColor(UiUtil.withAlpha(0xFFFFFFFF, (int) (a * 115)));
            c.drawCircle(-s * 0.1f, -s * 0.82f, s * 0.11f, p);
            c.restore();
        }

        // 火花与飘字
        p.setStyle(Paint.Style.FILL);
        for (SparkFx s : sparks) {
            float a = UiUtil.clamp01(s.life / s.maxLife);
            p.setColor(UiUtil.withAlpha(s.col, (int) (255 * a)));
            c.drawCircle(s.x, s.y, s.size * a, p);
        }
        for (FloatPop fp : pops) {
            float t = 1f - UiUtil.clamp01(fp.life / fp.maxLife);
            float sc = t < 0.22f ? 0.65f + t * 2.2f : 1.12f - (t - 0.22f) * 0.2f;
            p.setTypeface(UiUtil.serifBold());
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(fp.size * sc);
            p.setColor(UiUtil.withAlpha(0xFF0A1322, (int) (210 * (1f - t))));
            c.drawText(fp.text, fp.x + 1.5f * dp, fp.y + 1.5f * dp, p);
            p.setColor(UiUtil.withAlpha(fp.col, (int) (255 * (1f - t))));
            c.drawText(fp.text, fp.x, fp.y, p);
        }
    }

    private void drawTopHud(Canvas c, int w, float dp) {
        UiUtil.drawButton(c, btnBack, "‹ 大厅", UiUtil.PAPER_CARD, UiUtil.INK, 1.8f * dp, 2.2f * dp, pressedCtrl == 0 ? 1f : 0f, p, 12.5f * dp);

        int totalCoins = prefs.getGateCoins() + (state == STATE_PLAY ? runCoins : 0);
        tmpRect.set(w - 14f * dp - 92f * dp, btnBack.top, w - 14f * dp, btnBack.bottom);
        UiUtil.drawPaperCard(c, tmpRect, 11f * dp, 0xEE13243B, 0xFFE7C67D, 1.6f * dp, 0f, p);
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(UiUtil.serifBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(13f * dp);
        p.setColor(0xFFFFE066);
        c.drawText("◈ " + totalCoins, tmpRect.centerX(), tmpRect.centerY() + 4.8f * dp, p);

        float midL = btnBack.right + 10f * dp;
        float midR = tmpRect.left - 10f * dp;
        float midW = Math.max(80f * dp, midR - midL);
        float prog = bossSpawned ? 1f : UiUtil.clamp01(stageElapsed / stageDuration);

        p.setTypeface(UiUtil.sansBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(11f * dp);
        p.setColor(0xFFE7C67D);
        c.drawText("第 " + stage + " 关 · " + WEAP_NAMES[weaponType], (midL + midR) / 2f, btnBack.top + 10f * dp, p);

        float barY = btnBack.top + 18f * dp;
        p.setColor(0xBF0A1322);
        c.drawRoundRect(midL, barY, midR, barY + 6.5f * dp, 3.2f * dp, 3.2f * dp, p);
        p.setColor(bossSpawned ? 0xFFFF4A52 : 0xFF56D4FF);
        c.drawRoundRect(midL, barY, midL + midW * prog, barY + 6.5f * dp, 3.2f * dp, 3.2f * dp, p);

        // 超载割草槽
        float fvY = barY + 9f * dp;
        float fvRatio = feverTimer > 0f ? UiUtil.clamp01(feverTimer / 4.5f) : UiUtil.clamp01(fever / 100f);
        p.setColor(0xB80A1322);
        c.drawRoundRect(midL, fvY, midR, fvY + 4.5f * dp, 2.2f * dp, 2.2f * dp, p);
        p.setColor(feverTimer > 0f ? 0xFFFFF08A : 0xFFF2A93B);
        c.drawRoundRect(midL, fvY, midL + midW * fvRatio, fvY + 4.5f * dp, 2.2f * dp, 2.2f * dp, p);

        // 右上角实时连斩计数
        if (combo >= 3 && state == STATE_PLAY) {
            float cs = 1f + comboPop * 0.24f;
            float cx = w - 18f * dp;
            float cy = btnBack.bottom + 24f * dp;
            c.save();
            c.translate(cx, cy);
            c.scale(cs, cs);
            p.setTypeface(UiUtil.serifBold());
            p.setTextAlign(Paint.Align.RIGHT);
            p.setTextSize(18f * dp);
            int cCol = combo >= 40 ? 0xFFFFE066 : (combo >= 18 ? 0xFFFF944D : 0xFF7CE8FF);
            p.setColor(0xC80A1322);
            c.drawText("连斩 ×" + combo, 1.5f * dp, 1.5f * dp, p);
            p.setColor(cCol);
            c.drawText("连斩 ×" + combo, 0f, 0f, p);
            c.restore();
        }
    }

    private void drawPaperOverlay(Canvas c, int w, int h, float dp) {
        c.drawColor(0x7008101C);
        UiUtil.drawPaperCard(c, cardRect, 20f * dp, UiUtil.PAPER_CARD, UiUtil.INK, 2.6f * dp, 6f * dp, p);

        String title;
        String sub;
        String primaryLabel;
        if (state == STATE_READY) {
            title = "跃门突击 · 第 " + stage + " 关";
            sub = "原地守桥阻击红潮 · 射门翻蓝倍增 · 爆桶割草清屏";
            primaryLabel = "坚守开战";
        } else if (state == STATE_WIN) {
            title = "第 " + stage + " 关凯旋！";
            sub = "击破 " + runKills + " 红军 · 最高连斩 ×" + maxCombo + " · 金币 +" + runCoins;
            primaryLabel = "下一关";
        } else {
            title = "桥头防线失守";
            sub = "击破 " + runKills + " 红军 · 峰值兵力 ×" + peakSquad + " · 战利品 +" + Math.max(12, runCoins);
            primaryLabel = "再守一局";
        }

        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(UiUtil.serifBold());
        p.setColor(state == STATE_WIN ? UiUtil.CINNABAR : UiUtil.INK);
        p.setTextSize(22f * dp);
        c.drawText(title, cardRect.centerX(), cardRect.top + 44f * dp, p);

        p.setTypeface(UiUtil.sansBold());
        p.setColor(UiUtil.INK_SOFT);
        p.setTextSize(11.8f * dp);
        c.drawText(sub, cardRect.centerX(), cardRect.top + 74f * dp, p);

        tmpRect.set(cardRect.left + 20f * dp, cardRect.top + 92f * dp, cardRect.right - 20f * dp, cardRect.top + 130f * dp);
        UiUtil.drawPaperCard(c, tmpRect, 10f * dp, UiUtil.PAPER_WARM, 0x44201B18, 1.2f * dp, 0f, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(UiUtil.CINNABAR_DARK);
        p.setTypeface(UiUtil.serifBold());
        p.setTextSize(13.5f * dp);
        c.drawText("军需金币 ◈ " + prefs.getGateCoins() + "　·　初始兵力 ×" + startSquadForLevel(),
            tmpRect.centerX(), tmpRect.centerY() + 4.8f * dp, p);

        String[] keys = {"squad", "power", "rate"};
        String[] names = {"初始兵力", "武器火力", "射速增幅"};
        String[] vals = {
            "×" + startSquadForLevel(),
            "+" + (prefs.getGateUpgrade("power") * 24) + "%",
            "+" + (prefs.getGateUpgrade("rate") * 14) + "%"
        };
        int curCoins = prefs.getGateCoins();
        for (int i = 0; i < 3; i++) {
            RectF r = upgRects[i];
            int cost = upgradeCost(keys[i]);
            boolean canBuy = curCoins >= cost;
            int bg = canBuy ? 0xFFF7EBD5 : UiUtil.PAPER;
            float pr = pressedCtrl == (20 + i) ? 1f : 0f;
            float dy = pr * 2.5f * dp;
            tmpRect.set(r.left, r.top + dy, r.right, r.bottom + dy);
            UiUtil.drawPaperCard(c, tmpRect, 13f * dp, bg, canBuy ? UiUtil.OCHRE : 0x55201B18, 1.8f * dp, Math.max(0f, 2.5f * dp - dy), p);

            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(UiUtil.sansBold());
            p.setColor(UiUtil.INK);
            p.setTextSize(12f * dp);
            c.drawText(names[i], tmpRect.centerX(), tmpRect.top + 24f * dp, p);

            p.setTypeface(UiUtil.serifBold());
            p.setColor(UiUtil.INDIGO);
            p.setTextSize(17.5f * dp);
            c.drawText(vals[i], tmpRect.centerX(), tmpRect.top + 54f * dp, p);

            p.setTypeface(UiUtil.sansBold());
            p.setColor(UiUtil.INK_MUTED);
            p.setTextSize(10f * dp);
            c.drawText("Lv." + (prefs.getGateUpgrade(keys[i]) + 1), tmpRect.centerX(), tmpRect.top + 72f * dp, p);

            RectF pill = new RectF(tmpRect.left + 8f * dp, tmpRect.bottom - 26f * dp, tmpRect.right - 8f * dp, tmpRect.bottom - 7f * dp);
            p.setColor(canBuy ? UiUtil.OCHRE : 0x33201B18);
            c.drawRoundRect(pill, 7f * dp, 7f * dp, p);
            p.setColor(canBuy ? UiUtil.INK : UiUtil.INK_MUTED);
            p.setTextSize(10.8f * dp);
            c.drawText("◈ " + cost, pill.centerX(), pill.centerY() + 3.8f * dp, p);
        }

        UiUtil.drawButton(c, btnMainAction, primaryLabel, UiUtil.CINNABAR, UiUtil.PAPER_CARD, 2f * dp, 3f * dp, pressedCtrl == 10 ? 1f : 0f, p, 14.5f * dp);
        UiUtil.drawButton(c, btnSecondary, "返回大厅", UiUtil.PAPER_WARM, UiUtil.INK, 2f * dp, 3f * dp, pressedCtrl == 11 ? 1f : 0f, p, 14f * dp);
    }

    private int hitOverlayButton(float x, float y) {
        if (btnBack.contains(x, y)) return 0;
        if (state != STATE_PLAY) {
            if (btnMainAction.contains(x, y)) return 10;
            if (btnSecondary.contains(x, y)) return 11;
            for (int i = 0; i < 3; i++) {
                if (upgRects[i].contains(x, y)) return 20 + i;
            }
        }
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        int action = e.getActionMasked();

        if (action == MotionEvent.ACTION_DOWN) {
            int hit = hitOverlayButton(x, y);
            if (hit >= 0) {
                pressedCtrl = hit;
                haptics.tap();
                invalidate();
                return true;
            }
            pressedCtrl = -1;
            if (state == STATE_PLAY) {
                draggingLane = true;
                dragAnchorX = x;
                dragStartSquadX = squadX;
                return true;
            }
            return true;
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (pressedCtrl >= 0) {
                if (hitOverlayButton(x, y) != pressedCtrl) {
                    pressedCtrl = -1;
                    invalidate();
                }
                return true;
            }
            if (state == STATE_PLAY && draggingLane && nearHalfW > 1f) {
                float deltaLane = (x - dragAnchorX) / (nearHalfW * 0.92f);
                targetSquadX = Math.max(-0.82f, Math.min(0.82f, dragStartSquadX + deltaLane));
            }
            return true;
        } else if (action == MotionEvent.ACTION_UP) {
            draggingLane = false;
            if (pressedCtrl >= 0) {
                int id = pressedCtrl;
                pressedCtrl = -1;
                if (hitOverlayButton(x, y) == id) {
                    handleCtrl(id);
                }
                invalidate();
            }
            return true;
        } else if (action == MotionEvent.ACTION_CANCEL) {
            pressedCtrl = -1;
            draggingLane = false;
            invalidate();
            return true;
        }
        return true;
    }

    private void handleCtrl(int id) {
        if (id == 0 || id == 11) {
            audio.select(); haptics.tap();
            onBack.run();
        } else if (id == 10) {
            audio.stamp(); haptics.pop();
            prepareStage(false);
        } else if (id >= 20 && id <= 22) {
            String[] keys = {"squad", "power", "rate"};
            String k = keys[id - 20];
            int cost = upgradeCost(k);
            if (prefs.spendGateCoins(cost)) {
                prefs.incGateUpgrade(k);
                audio.orb(); haptics.pop();
                squadCount = startSquadForLevel();
            } else {
                audio.invalid();
            }
        }
    }
}
