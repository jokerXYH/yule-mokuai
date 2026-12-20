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
import java.util.Locale;
import java.util.Random;

/**
 * 跃门突击（兵团跃门）—— 原生 60/120fps 2.5D 透视人群倍增射门爽游。
 *
 * 核心循环：
 * 1. 单手左右滑动操控蓝甲星兵方阵自动齐射；
 * 2. 射击养门：子弹持续命中前方红门（如 -8）可实时将数值打成蓝门（+12 / ×2），穿门瞬间兵团暴涨；
 * 3. 打爆滚桶换神装：重型散弹、星陨加特林、穿透激光、追踪导弹、护卫无人机；
 * 4. 走位躲避锯齿路障与红甲兵潮，关底迎战巨型星甲 Boss，掉落金币用于局外三项轻养成。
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
    private static final int[] WEAP_COLS = {0xFF56D4FF, 0xFFFFB84D, 0xFFFFE066, 0xFF7CFFF2, 0xFFFF6A4D};

    private static final int GATE_ADD = 0;   // +N / -N（射击持续涨值，<=0 红门，>0 蓝门）
    private static final int GATE_MUL = 1;   // ×2 / ×3（起始可为红门 ×1 或 ÷2，射击充能翻倍）
    private static final int GATE_RATE = 2;  // 射速 +25%

    private static final class GateObj {
        int pairId;
        int kind;
        float laneX; // -0.50f 左门, +0.50f 右门
        float z;
        int value;   // GATE_ADD: 增减人数; GATE_MUL: 0 表示 ÷2, 1..3 表示 ×1..×3; GATE_RATE: 百分比
        float charge;
        float stepHp;
        float flash;
        float kick;
        boolean consumed;
    }

    private static final class BarrelObj {
        float laneX;
        float z;
        int weaponType; // 1..4 武器, 5=护卫无人机
        int hp, maxHp;
        float flash;
        float rot;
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
        float radius; // lane units
        float angle;
        float hitCooldown;
    }

    private static final class BulletObj {
        float laneX, z;
        float vx, vz;
        int dmg;
        int weapon;
        int pierce;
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
        int type; // 0=gate, 1=barrel, 2=enemy, 3=saw, 4=orb
        Object ref;
        DrawItem(float z, int type, Object ref) { this.z = z; this.type = type; this.ref = ref; }
        @Override public int compareTo(DrawItem o) { return Float.compare(o.z, this.z); } // 远 -> 近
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
    private final List<FloatPop> pops = new ArrayList<>();
    private final List<DrawItem> drawQueue = new ArrayList<>();

    // 固定 48 人编队偏移表（黄金螺旋分布，整齐不抖动）
    private final float[] formOx = new float[48];
    private final float[] formOz = new float[48];

    // 星空装饰
    private final float[] starX = new float[36];
    private final float[] starY = new float[36];
    private final float[] starS = new float[36];

    private int state = STATE_READY;
    private int stage = 1;
    private int squadCount = 1;
    private int peakSquad = 1;
    private int weaponType = WEAP_RIFLE;
    private int drones = 0;
    private float bonusRateMul = 1.0f;
    private float squadX = 0f;
    private float targetSquadX = 0f;
    private float squadPulse = 0f;
    private float hurtFlash = 0f;
    private float muzzleFlash = 0f;
    private float fireAccum = 0f;
    private float droneFireAccum = 0f;
    private float scrollDist = 0f;
    private float stageDuration = 36f;
    private float stageElapsed = 0f;
    private int nextEventIdx = 0;
    private int nextPairId = 1;
    private boolean bossSpawned = false;
    private EnemyObj activeBoss = null;
    private float bossAttackCd = 2.4f;
    private float bossWarnLane = 0f;
    private float bossWarnTimer = 0f;

    private int runCoins = 0;
    private int runKills = 0;
    private String bannerText = "";
    private float bannerTimer = 0f;
    private int bannerColor = UiUtil.OCHRE_LIGHT;

    private float time = 0f;
    private float shakePow = 0f;
    private float hitstop = 0f;
    private long lastNs = 0L;
    private boolean running = false;

    // 布局几何
    private float topInset = 0f, bottomInset = 0f;
    private float horizonY, squadY, nearHalfW, farHalfW;

    // 交互区域与防穿透状态
    private final RectF btnBack = new RectF();
    private final RectF cardRect = new RectF();
    private final RectF[] upgRects = {new RectF(), new RectF(), new RectF()};
    private final RectF btnMainAction = new RectF();
    private final RectF btnSecondary = new RectF();
    private int pressedCtrl = -1; // 0=back, 10=main, 11=sec, 20..22=upg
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

        // 预计算 48 人紧密方阵偏移
        formOx[0] = 0f; formOz[0] = 0f;
        for (int i = 1; i < 48; i++) {
            double ang = i * 2.39996323; // 黄金角
            double rad = Math.sqrt(i / 47.0);
            formOx[i] = (float) (Math.cos(ang) * rad * 0.24f);
            formOz[i] = (float) (Math.sin(ang) * rad * 0.055f);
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
        return 1 + lv * 2;
    }

    private float damageMultiplier() {
        return 1.0f + prefs.getGateUpgrade("power") * 0.24f;
    }

    private float rateMultiplier() {
        return (1.0f + prefs.getGateUpgrade("rate") * 0.14f) * bonusRateMul;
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
        fireAccum = 0f;
        droneFireAccum = 0f;
        stageDuration = 34f + Math.min(12f, (stage - 1) * 2.5f);
        stageElapsed = 0f;
        nextEventIdx = 0;
        bossSpawned = false;
        activeBoss = null;
        bossAttackCd = 2.2f;
        bossWarnTimer = 0f;
        runCoins = 0;
        runKills = 0;
        bannerText = "";
        bannerTimer = 0f;

        state = showReadyCard ? STATE_READY : STATE_PLAY;
        // 预先在视野中摆一对直观的红/蓝门，让准备画面和开局瞬间就充满期待感！
        spawnGatePair(0.76f, false, false);
        spawnBarrel(0.56f, 0.48f, WEAP_SHOTGUN);
        if (!showReadyCard) {
            showBanner("第 " + stage + " 关 · 射击养门，壮大兵团！", UiUtil.OCHRE_LIGHT, 1.8f);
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

        horizonY = Math.max(topY + 96f * dp, h * 0.22f);
        squadY = h - Math.max(bottomInset, 16f * dp) - 92f * dp;
        nearHalfW = w * 0.45f;
        farHalfW = w * 0.165f;

        // 宣纸手作准备/结算卡片
        float cw = Math.min(w - 30f * dp, 348f * dp);
        float ch = 368f * dp;
        float cx = w / 2f;
        float cy = h * 0.54f;
        cardRect.set(cx - cw / 2f, cy - ch / 2f, cx + cw / 2f, cy + ch / 2f);

        float ugTop = cardRect.top + 148f * dp;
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

    // 2.5D 透视投影工具（z=0 在玩家脚下，z=1 在远端地平线）
    private float perspScale(float z) {
        float cz = Math.max(-0.08f, Math.min(1.15f, z));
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

        if (shakePow > 0f) shakePow = Math.max(0f, shakePow - rawDt * 38f * dp());
        if (hurtFlash > 0f) hurtFlash = Math.max(0f, hurtFlash - rawDt * 2.8f);
        if (muzzleFlash > 0f) muzzleFlash = Math.max(0f, muzzleFlash - rawDt * 12f);
        if (squadPulse > 0f) squadPulse = Math.max(0f, squadPulse - rawDt * 4.5f);
        if (bannerTimer > 0f) bannerTimer = Math.max(0f, bannerTimer - rawDt);

        float dt = rawDt;
        if (hitstop > 0f) {
            hitstop = Math.max(0f, hitstop - rawDt);
            dt = rawDt * 0.18f;
        }

        if (state == STATE_PLAY) {
            updatePlay(dt);
        } else {
            // 准备/结算态仍保持缓慢道路流动，画面鲜活
            scrollDist += rawDt * 0.22f;
        }
        updateFx(rawDt);

        invalidate();
        Choreographer.getInstance().postFrameCallback(this);
    }

    private void updatePlay(float dt) {
        float roadSpeed = bossSpawned ? 0.14f : 0.30f;
        scrollDist += dt * roadSpeed;

        // 丝滑左右滑动跟随
        squadX += (targetSquadX - squadX) * Math.min(1f, dt * 18f);
        squadX = Math.max(-0.82f, Math.min(0.82f, squadX));

        // 关卡剧本推进
        if (!bossSpawned) {
            stageElapsed += dt;
            runStageDirector();
            if (stageElapsed >= stageDuration) {
                spawnBoss();
            }
        } else if (activeBoss != null) {
            updateBossAi(dt);
        }

        // 兵团自动齐射
        updateShooting(dt);

        // 子弹移动与碰撞（门 -> 油桶 -> 敌人/Boss）
        updateBullets(dt);

        // 门推进与穿门判定
        for (int i = gates.size() - 1; i >= 0; i--) {
            GateObj g = gates.get(i);
            g.flash = Math.max(0f, g.flash - dt * 6f);
            g.kick = Math.max(0f, g.kick - dt * 6f);
            g.z -= dt * roadSpeed;
            if (!g.consumed && g.z <= 0.03f && g.z >= -0.05f) {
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
            b.rot += dt * 4.2f;
            b.z -= dt * (roadSpeed * 0.88f);
            if (b.broken || b.z < -0.08f) barrels.remove(i);
        }

        // 锯齿陷阱推进与碰伤
        for (int i = saws.size() - 1; i >= 0; i--) {
            SawObj s = saws.get(i);
            s.angle += dt * 7.5f;
            s.hitCooldown = Math.max(0f, s.hitCooldown - dt);
            s.z -= dt * roadSpeed;
            if (s.z <= 0.04f && s.z >= -0.04f && s.hitCooldown <= 0f) {
                if (Math.abs(squadX - s.laneX) < s.radius + 0.16f) {
                    s.hitCooldown = 0.28f;
                    int loss = Math.max(1, Math.min(squadCount, Math.max(2, squadCount / 5)));
                    damageSquad(loss, s.laneX);
                }
            }
            if (s.z < -0.10f) saws.remove(i);
        }

        // 敌人推进与近身冲撞
        for (int i = enemies.size() - 1; i >= 0; i--) {
            EnemyObj e = enemies.get(i);
            e.flash = Math.max(0f, e.flash - dt * 8f);
            e.wobble += dt * 10f;
            if (e.boss) {
                e.z = Math.max(0.08f, e.z - dt * e.speed);
                e.laneX = (float) Math.sin(time * 0.9f) * 0.34f;
                if (e.z <= 0.09f) {
                    // Boss 压到防线，直接战败
                    damageSquad(squadCount, e.laneX);
                }
            } else {
                e.z -= dt * e.speed;
                // 靠近玩家时略微向玩家靠拢增加压迫感
                if (e.z < 0.34f) {
                    e.laneX += Math.signum(squadX - e.laneX) * dt * 0.32f;
                }
                if (e.z <= 0.04f) {
                    if (Math.abs(e.laneX - squadX) < (e.brute ? 0.34f : 0.24f)) {
                        int loss = e.brute ? Math.max(3, squadCount / 4) : 1;
                        damageSquad(loss, e.laneX);
                        spawnBurst(projX(e.laneX, 0.02f), projY(0.02f), 0xFFE04438, 10);
                        enemies.remove(i);
                        continue;
                    }
                }
                if (e.z < -0.08f) enemies.remove(i);
            }
        }

        // Boss 能量球
        for (int i = bossOrbs.size() - 1; i >= 0; i--) {
            BossOrb o = bossOrbs.get(i);
            o.z -= dt * o.vz;
            if (o.z <= 0.05f && o.z >= -0.04f && Math.abs(o.laneX - squadX) < o.radius + 0.15f) {
                int loss = Math.max(2, squadCount / 5);
                damageSquad(loss, o.laneX);
                spawnBurst(projX(o.laneX, 0.02f), projY(0.02f), 0xFFFF4D5A, 14);
                bossOrbs.remove(i);
                continue;
            }
            if (!o.alive || o.z < -0.08f) bossOrbs.remove(i);
        }
    }

    private void runStageDirector() {
        float frac = stageElapsed / stageDuration;
        // 10 个紧凑有节奏的关卡波次，每 3 秒必有爽点（养门 / 爆桶 / 兵潮 / 锯齿）
        float[] marks = {0.06f, 0.14f, 0.24f, 0.34f, 0.44f, 0.54f, 0.64f, 0.74f, 0.84f, 0.92f};
        while (nextEventIdx < marks.length && frac >= marks[nextEventIdx]) {
            int idx = nextEventIdx++;
            switch (idx) {
                case 0:
                    spawnEnemyWave(-0.46f, 6 + stage, false);
                    break;
                case 1:
                    spawnGatePair(1.02f, true, false);
                    break;
                case 2:
                    spawnBarrel(1.02f, -0.45f, WEAP_MINIGUN);
                    spawnEnemyWave(0.45f, 8 + stage * 2, false);
                    break;
                case 3:
                    spawnSaw(0.98f, rng.nextBoolean() ? -0.46f : 0.46f);
                    spawnGatePair(1.04f, false, true);
                    break;
                case 4:
                    spawnEnemyWave(0f, 10 + stage * 2, true);
                    spawnBarrel(0.98f, rng.nextBoolean() ? 0.50f : -0.50f, 5); // 护卫无人机！
                    break;
                case 5:
                    spawnGatePair(1.04f, true, false);
                    break;
                case 6:
                    spawnBarrel(1.00f, 0.44f, WEAP_LASER);
                    spawnEnemyWave(-0.42f, 12 + stage * 2, true);
                    break;
                case 7:
                    spawnSaw(0.96f, 0f);
                    spawnGatePair(1.04f, false, true);
                    break;
                case 8:
                    spawnBarrel(1.02f, -0.44f, WEAP_MISSILE);
                    spawnEnemyWave(0.38f, 14 + stage * 3, true);
                    break;
                case 9:
                    spawnGatePair(1.04f, true, false);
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

        float baseStep = (16f + stage * 7f) * (1f + stageElapsed * 0.025f);

        if (includeMul) {
            GateObj mul = leftIsRed ? left : right;
            GateObj add = leftIsRed ? right : left;
            mul.kind = GATE_MUL;
            mul.value = 1; // 起始 ×1（微红/黄），打满升级 ×2，再打满 ×3！
            mul.stepHp = baseStep * 3.8f;
            add.kind = GATE_ADD;
            add.value = -(4 + rng.nextInt(5)); // 红门 -4..-8，射几秒就翻成正数蓝门
            add.stepHp = baseStep * 0.72f;
        } else if (includeRate) {
            GateObj rate = leftIsRed ? right : left;
            GateObj add = leftIsRed ? left : right;
            rate.kind = GATE_RATE;
            rate.value = 25;
            rate.stepHp = baseStep * 1.4f;
            add.kind = GATE_ADD;
            add.value = -(5 + rng.nextInt(6));
            add.stepHp = baseStep * 0.75f;
        } else {
            // 经典红蓝双门：一个负门（养起来上限更高！）vs 一个小正门
            GateObj red = leftIsRed ? left : right;
            GateObj blue = leftIsRed ? right : left;
            red.kind = GATE_ADD;
            red.value = -(5 + rng.nextInt(6));
            red.stepHp = baseStep * 0.65f; // 涨值快，鼓励贪输出刷门
            blue.kind = GATE_ADD;
            blue.value = 2 + rng.nextInt(4);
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
        int hp = Math.round((85 + stage * 42) * (1f + stageElapsed * 0.04f));
        b.hp = b.maxHp = hp;
        barrels.add(b);
    }

    private void spawnSaw(float z, float laneX) {
        SawObj s = new SawObj();
        s.z = z;
        s.laneX = laneX;
        s.radius = 0.25f;
        saws.add(s);
    }

    private void spawnEnemyWave(float centerLane, int count, boolean withBrute) {
        int cols = Math.min(5, Math.max(3, count / 3));
        for (int i = 0; i < count; i++) {
            EnemyObj e = new EnemyObj();
            int col = i % cols;
            int row = i / cols;
            float spread = (cols <= 1) ? 0f : ((col / (float) (cols - 1)) - 0.5f) * 0.62f;
            e.laneX = Math.max(-0.82f, Math.min(0.82f, centerLane + spread + (rng.nextFloat() - 0.5f) * 0.08f));
            e.z = 1.02f + row * 0.065f + rng.nextFloat() * 0.02f;
            e.speed = 0.25f + Math.min(0.10f, stage * 0.012f);
            e.hp = e.maxHp = Math.round((26 + stage * 14) * (1f + stageElapsed * 0.03f));
            e.coinDrop = 2;
            enemies.add(e);
        }
        if (withBrute) {
            EnemyObj b = new EnemyObj();
            b.laneX = Math.max(-0.65f, Math.min(0.65f, centerLane));
            b.z = 1.12f;
            b.speed = 0.20f;
            b.brute = true;
            b.hp = b.maxHp = Math.round((220 + stage * 110) * (1f + stageElapsed * 0.04f));
            b.coinDrop = 14;
            enemies.add(b);
        }
    }

    private void spawnBoss() {
        bossSpawned = true;
        EnemyObj boss = new EnemyObj();
        boss.boss = true;
        boss.laneX = 0f;
        boss.z = 0.96f;
        boss.speed = 0.034f;
        boss.hp = boss.maxHp = 2600 + stage * 1950 + (stage - 1) * (stage - 1) * 520;
        boss.coinDrop = 65 + stage * 25;
        activeBoss = boss;
        enemies.add(boss);
        shakePow = 10f * dp();
        audio.bomb();
        haptics.heavy();
        showBanner("⚠ 巨型星甲领主降临！全军集火！", 0xFFFF8A7A, 2.2f);
    }

    private void updateBossAi(float dt) {
        if (bossWarnTimer > 0f) {
            bossWarnTimer -= dt;
            if (bossWarnTimer <= 0f) {
                BossOrb orb = new BossOrb();
                orb.laneX = bossWarnLane;
                orb.z = activeBoss.z - 0.05f;
                orb.vz = 0.62f;
                orb.radius = 0.20f;
                orb.alive = true;
                bossOrbs.add(orb);
                audio.rocket();
            }
            return;
        }
        bossAttackCd -= dt;
        if (bossAttackCd <= 0f) {
            bossAttackCd = Math.max(1.55f, 2.65f - stage * 0.12f);
            bossWarnLane = Math.max(-0.68f, Math.min(0.68f, squadX + (rng.nextFloat() - 0.5f) * 0.28f));
            bossWarnTimer = 0.85f;
        }
    }

    private void updateShooting(float dt) {
        // 射速随武器类型与兵力动态增强，满屏弹幕但不掉帧
        float baseInterval;
        switch (weaponType) {
            case WEAP_SHOTGUN: baseInterval = 0.25f; break;
            case WEAP_MINIGUN: baseInterval = 0.085f; break;
            case WEAP_LASER:   baseInterval = 0.19f; break;
            case WEAP_MISSILE: baseInterval = 0.26f; break;
            default:           baseInterval = 0.145f; break;
        }
        float interval = baseInterval / rateMultiplier();
        fireAccum += dt;
        if (fireAccum >= interval) {
            fireAccum -= interval;
            fireSquadVolley();
        }
        if (drones > 0) {
            droneFireAccum += dt;
            if (droneFireAccum >= 0.22f / rateMultiplier()) {
                droneFireAccum = 0f;
                int dmg = Math.round(14 * damageMultiplier() * (1f + Math.min(4f, squadCount * 0.03f)));
                for (int d = 0; d < drones; d++) {
                    float side = d == 0 ? -0.34f : 0.34f;
                    spawnBullet(squadX + side, 0.04f, 0f, 1.55f, dmg, WEAP_LASER, 1);
                }
            }
        }
    }

    private void fireSquadVolley() {
        muzzleFlash = 1f;
        // 视觉弹幕流数 1..7 路，单发伤害按兵团实际人数比例放大，保证 100 人和 10 人火力差距巨大且 60/120fps 丝滑
        int streams = Math.min(7, 1 + (int) Math.floor(Math.sqrt(squadCount * 0.85)));
        float totalPower = (12f + squadCount * 3.8f) * damageMultiplier();
        float weapMul = weaponType == WEAP_MINIGUN ? 0.82f : (weaponType == WEAP_MISSILE ? 1.65f : (weaponType == WEAP_LASER ? 1.35f : 1.0f));
        int perBulletDmg = Math.max(4, Math.round((totalPower * weapMul) / streams));

        float spreadSpan = Math.min(0.32f, (streams - 1) * 0.055f);
        for (int i = 0; i < streams; i++) {
            float off = streams == 1 ? 0f : (-spreadSpan / 2f + spreadSpan * (i / (float) (streams - 1)));
            float bx = Math.max(-0.92f, Math.min(0.92f, squadX + off));
            float zStagger = 0.03f + ((i % 2) * 0.022f) + rng.nextFloat() * 0.012f;
            if (weaponType == WEAP_SHOTGUN) {
                for (int k = -1; k <= 1; k++) {
                    spawnBullet(bx, zStagger, k * 0.26f, 1.45f, Math.max(4, perBulletDmg / 2), WEAP_SHOTGUN, 1);
                }
            } else if (weaponType == WEAP_LASER) {
                spawnBullet(bx, zStagger, 0f, 1.95f + (i % 3) * 0.10f, perBulletDmg, WEAP_LASER, 3);
            } else if (weaponType == WEAP_MISSILE) {
                spawnBullet(bx, zStagger, off * 0.35f, 1.25f, perBulletDmg, WEAP_MISSILE, 1);
            } else if (weaponType == WEAP_MINIGUN) {
                spawnBullet(bx, zStagger, (rng.nextFloat() - 0.5f) * 0.08f, 1.75f, perBulletDmg, WEAP_MINIGUN, 1);
            } else {
                spawnBullet(bx, zStagger, 0f, 1.60f, perBulletDmg, WEAP_RIFLE, 1);
            }
        }
    }

    private void spawnBullet(float lx, float z, float vx, float vz, int dmg, int weap, int pierce) {
        if (bullets.size() > 140) return;
        BulletObj b = new BulletObj();
        b.laneX = lx; b.z = z; b.vx = vx; b.vz = vz;
        b.dmg = dmg; b.weapon = weap; b.pierce = pierce; b.alive = true;
        bullets.add(b);
    }

    private void updateBullets(float dt) {
        for (int i = bullets.size() - 1; i >= 0; i--) {
            BulletObj b = bullets.get(i);
            if (!b.alive) { bullets.remove(i); continue; }

            // 追踪导弹自动拐向最近敌人或 Boss
            if (b.weapon == WEAP_MISSILE && !enemies.isEmpty()) {
                EnemyObj best = null;
                float bestD = 9f;
                for (EnemyObj e : enemies) {
                    if (e.z >= b.z && e.z < 1.05f) {
                        float d = (e.z - b.z) + Math.abs(e.laneX - b.laneX) * 0.8f;
                        if (d < bestD) { bestD = d; best = e; }
                    }
                }
                if (best != null) {
                    b.vx += Math.signum(best.laneX - b.laneX) * dt * 3.4f;
                    b.vx = Math.max(-1.1f, Math.min(1.1f, b.vx));
                }
            }

            float prevZ = b.z;
            b.laneX += b.vx * dt;
            b.z += b.vz * dt;
            if (b.z > 1.08f || Math.abs(b.laneX) > 1.15f) {
                bullets.remove(i);
                continue;
            }

            // 1. 先检查命中前方数字门（核心爽点：射击养门！）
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

            // 2. 检查命中武装补给油桶
            boolean hitBarrel = false;
            for (BarrelObj br : barrels) {
                if (br.broken) continue;
                if (Math.abs(b.z - br.z) <= 0.06f && Math.abs(b.laneX - br.laneX) <= 0.22f) {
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

            // 3. 检查命中敌人与 Boss
            for (int j = enemies.size() - 1; j >= 0; j--) {
                EnemyObj e = enemies.get(j);
                float hitW = e.boss ? 0.36f : (e.brute ? 0.20f : 0.14f);
                float hitZ = e.boss ? 0.09f : 0.055f;
                if (Math.abs(b.z - e.z) <= hitZ && Math.abs(b.laneX - e.laneX) <= hitW) {
                    e.hp -= b.dmg;
                    e.flash = 1f;
                    float ex = projX(e.laneX, e.z);
                    float ey = projY(e.z) - 14f * dp() * perspScale(e.z);
                    spawnBurst(ex, ey, b.weapon == WEAP_MISSILE ? 0xFFFF7A3D : WEAP_COLS[b.weapon], b.weapon == WEAP_MISSILE ? 8 : 3);
                    if (b.weapon == WEAP_MISSILE) {
                        // 导弹小范围溅射
                        for (EnemyObj oe : enemies) {
                            if (oe != e && Math.abs(oe.z - e.z) < 0.14f && Math.abs(oe.laneX - e.laneX) < 0.34f) {
                                oe.hp -= b.dmg / 2;
                                oe.flash = 0.8f;
                            }
                        }
                    }
                    b.pierce--;
                    if (e.hp <= 0) {
                        killEnemy(e, j);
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
        float gx = projX(g.laneX, g.z);
        float gy = projY(g.z) - 54f * dp() * perspScale(g.z);
        if (g.charge >= g.stepHp) {
            g.charge -= g.stepHp;
            if (g.kind == GATE_ADD) {
                int before = g.value;
                g.value++;
                if (before <= 0 && g.value > 0) {
                    // 红门翻蓝的高光反馈！
                    audio.orb();
                    haptics.pop();
                    spawnBurst(gx, gy, 0xFF47C8FF, 14);
                    pops.add(new FloatPop(gx, gy - 12f * dp(), -50f * dp(), 17f * dp(), 0.8f, "红翻蓝！", 0xFF7CE8FF));
                } else {
                    spawnBurst(gx, gy, g.value > 0 ? 0xFF56D4FF : 0xFFFFB84D, 3);
                }
            } else if (g.kind == GATE_MUL) {
                if (g.value < 3) {
                    g.value++;
                    audio.orb();
                    haptics.pop();
                    spawnBurst(gx, gy, 0xFF56D4FF, 12);
                    pops.add(new FloatPop(gx, gy - 12f * dp(), -50f * dp(), 17f * dp(), 0.8f, "升级 ×" + g.value + "!", 0xFFFFE066));
                }
            } else if (g.kind == GATE_RATE) {
                g.value = Math.min(80, g.value + 5);
                spawnBurst(gx, gy, 0xFF5CE0A4, 3);
            }
        }
    }

    private void applyGate(GateObj g) {
        // 同排另一扇门同步碎裂，不可双吃
        for (GateObj o : gates) {
            if (o.pairId == g.pairId) o.consumed = true;
        }
        float sx = projX(squadX, 0f);
        float sy = squadY - 38f * dp();
        int before = squadCount;

        if (g.kind == GATE_ADD) {
            squadCount = Math.max(0, Math.min(999, squadCount + g.value));
            if (g.value > 0) {
                audio.popCombo(2);
                haptics.pop();
                squadPulse = 1f;
                spawnBurst(sx, sy, 0xFF56D4FF, 16);
                pops.add(new FloatPop(sx, sy - 16f * dp(), -56f * dp(), 24f * dp(), 0.9f, "+" + g.value + " 兵力!", 0xFF7CE8FF));
            } else {
                hurtFlash = 0.85f;
                shakePow = 7f * dp();
                audio.invalid();
                haptics.heavy();
                pops.add(new FloatPop(sx, sy - 16f * dp(), -46f * dp(), 22f * dp(), 0.9f, g.value + " 减员", 0xFFFF6B6B));
            }
        } else if (g.kind == GATE_MUL) {
            int mul = Math.max(1, g.value);
            squadCount = Math.min(999, squadCount * mul);
            if (mul >= 2) {
                audio.orb();
                haptics.stamp();
                squadPulse = 1.2f;
                shakePow = 6f * dp();
                spawnBurst(sx, sy, 0xFFFFD36B, 22);
                pops.add(new FloatPop(sx, sy - 18f * dp(), -60f * dp(), 26f * dp(), 1.0f, "兵团 ×" + mul + "！", 0xFFFFE066));
            }
        } else if (g.kind == GATE_RATE) {
            bonusRateMul = Math.min(2.6f, bonusRateMul + g.value / 100f);
            audio.orb();
            haptics.pop();
            squadPulse = 1f;
            spawnBurst(sx, sy, 0xFF5CE0A4, 16);
            pops.add(new FloatPop(sx, sy - 16f * dp(), -56f * dp(), 22f * dp(), 0.9f, "射速 +" + g.value + "%!", 0xFF7CF5C0));
        }

        if (squadCount > peakSquad) {
            peakSquad = squadCount;
            prefs.updateBest("gate_max_squad", peakSquad);
        }
        if (squadCount <= 0 && before > 0) {
            triggerLose();
        }
    }

    private void breakBarrel(BarrelObj br) {
        br.broken = true;
        float bx = projX(br.laneX, br.z);
        float by = projY(br.z) - 18f * dp() * perspScale(br.z);
        spawnBurst(bx, by, 0xFFFFD36B, 18);
        shakePow = Math.max(shakePow, 7f * dp());
        hitstop = 0.04f;
        audio.bomb();
        haptics.stamp();
        runCoins += 10;

        if (br.weaponType == 5) {
            drones = Math.min(2, drones + 1);
            showBanner("解锁护卫无人机 ×" + drones + "！", 0xFF7CE8FF, 1.8f);
            pops.add(new FloatPop(bx, by, -54f * dp(), 20f * dp(), 0.95f, "+护卫无人机!", 0xFF7CE8FF));
        } else {
            weaponType = br.weaponType;
            String wn = WEAP_NAMES[weaponType];
            showBanner("全队换装：" + wn + "！", WEAP_COLS[weaponType], 1.8f);
            pops.add(new FloatPop(bx, by, -54f * dp(), 21f * dp(), 0.95f, wn + "!", WEAP_COLS[weaponType]));
        }
    }

    private void killEnemy(EnemyObj e, int idx) {
        enemies.remove(idx);
        runKills++;
        runCoins += e.coinDrop;
        float ex = projX(e.laneX, e.z);
        float ey = projY(e.z) - 18f * dp() * perspScale(e.z);
        if (e.boss) {
            activeBoss = null;
            spawnBurst(ex, ey, 0xFFFFD36B, 36);
            spawnBurst(ex, ey, 0xFFFF5A4D, 28);
            shakePow = 16f * dp();
            hitstop = 0.16f;
            audio.win();
            haptics.stamp();
            pops.add(new FloatPop(ex, ey - 10f * dp(), -40f * dp(), 28f * dp(), 1.2f, "领主击溃！", 0xFFFFE066));
            triggerWin();
        } else {
            spawnBurst(ex, ey, e.brute ? 0xFFFF9A3C : 0xFFE5534B, e.brute ? 16 : 7);
            if (e.brute) {
                audio.bomb();
                haptics.heavy();
                pops.add(new FloatPop(ex, ey, -48f * dp(), 18f * dp(), 0.8f, "+" + e.coinDrop + " 金币", 0xFFFFE066));
            }
        }
    }

    private void damageSquad(int loss, float laneX) {
        squadCount = Math.max(0, squadCount - loss);
        hurtFlash = 0.9f;
        shakePow = Math.max(shakePow, 8f * dp());
        audio.invalid();
        haptics.heavy();
        float sx = projX(laneX, 0.02f);
        pops.add(new FloatPop(sx, squadY - 26f * dp(), -48f * dp(), 20f * dp(), 0.8f, "-" + loss, 0xFFFF6B6B));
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
        prefs.addGateCoins(Math.max(8, runCoins)); // 战败也保留本局金币，让玩家立刻升级再战！
        prefs.updateBest("gate_max_squad", peakSquad);
        state = STATE_LOSE;
        pressedCtrl = -1;
        draggingLane = false;
    }

    private void spawnBurst(float x, float y, int col, int count) {
        float dp = dp();
        for (int i = 0; i < count; i++) {
            if (sparks.size() > 160) break;
            double ang = rng.nextDouble() * Math.PI * 2.0;
            float sp = (60f + rng.nextFloat() * 190f) * dp;
            float sz = (2.8f + rng.nextFloat() * 4.6f) * dp;
            float life = 0.25f + rng.nextFloat() * 0.26f;
            sparks.add(new SparkFx(x, y, (float) Math.cos(ang) * sp, (float) Math.sin(ang) * sp - 40f * dp, sz, life, i % 4 == 0 ? 0xFFFFF8E6 : col));
        }
    }

    private void updateFx(float dt) {
        float dp = dp();
        for (int i = sparks.size() - 1; i >= 0; i--) {
            SparkFx s = sparks.get(i);
            s.life -= dt;
            if (s.life <= 0f) { sparks.remove(i); continue; }
            s.vy += 420f * dp * dt;
            s.x += s.vx * dt;
            s.y += s.vy * dt;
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

        // 地面 Boss 攻击预警红带
        if (bossWarnTimer > 0f && activeBoss != null) {
            drawBossWarningLane(c, dp);
        }

        // 按深度从远到近排序绘制全部实体
        drawQueue.clear();
        for (GateObj g : gates) if (!g.consumed && g.z <= 1.06f) drawQueue.add(new DrawItem(g.z, 0, g));
        for (BarrelObj b : barrels) if (!b.broken && b.z <= 1.06f) drawQueue.add(new DrawItem(b.z, 1, b));
        for (EnemyObj e : enemies) if (e.z <= 1.08f) drawQueue.add(new DrawItem(e.z, 2, e));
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

        // 子弹弹幕
        drawBullets(c, dp);

        // 蓝甲星兵方阵
        if (squadCount > 0) {
            drawSquad(c, dp);
        }

        // 粒子与飘字
        drawFx(c, dp);

        c.restore();

        // 受击红边
        if (hurtFlash > 0.04f) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(14f * dp);
            p.setColor(UiUtil.withAlpha(0xFFE03838, (int) (hurtFlash * 170)));
            c.drawRect(0, 0, w, h, p);
        }

        // 顶部 HUD
        drawTopHud(c, w, dp);

        // 换装/Boss 横幅
        if (bannerTimer > 0f && !bannerText.isEmpty() && state == STATE_PLAY) {
            float alpha = Math.min(1f, bannerTimer * 2.2f);
            float bw = Math.min(w - 40f * dp, 300f * dp);
            tmpRect.set((w - bw) / 2f, horizonY - 54f * dp, (w + bw) / 2f, horizonY - 18f * dp);
            p.setStyle(Paint.Style.FILL);
            p.setColor(UiUtil.withAlpha(0xFF0E1B2E, (int) (220 * alpha)));
            c.drawRoundRect(tmpRect, 18f * dp, 18f * dp, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.8f * dp);
            p.setColor(UiUtil.withAlpha(bannerColor, (int) (240 * alpha)));
            c.drawRoundRect(tmpRect, 18f * dp, 18f * dp, p);
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(UiUtil.serifBold());
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(14f * dp);
            p.setColor(UiUtil.withAlpha(bannerColor, (int) (255 * alpha)));
            c.drawText(bannerText, tmpRect.centerX(), tmpRect.centerY() + 5f * dp, p);
        }

        // 宣纸手作准备 / 胜利 / 失败弹层
        if (state != STATE_PLAY) {
            drawPaperOverlay(c, w, h, dp);
        }
    }

    private void drawBackdropAndBridge(Canvas c, int w, int h, float dp) {
        if (skyGrad == null || lastSkyH != h) {
            lastSkyH = h;
            skyGrad = new LinearGradient(0, 0, 0, h,
                new int[]{0xFF0B1628, 0xFF172D4A, 0xFF1E3B59, 0xFF102035},
                new float[]{0f, 0.24f, 0.56f, 1f}, Shader.TileMode.CLAMP);
        }
        p.setShader(skyGrad);
        p.setStyle(Paint.Style.FILL);
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        // 复古星图星盘装饰与闪烁星点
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
            c.drawCircle(starX[i] * w, starY[i] * (horizonY + 18f * dp), starS[i] * dp * 0.7f, p);
        }

        // 透视石桥外沿与主路面
        float botY = h + 10f * dp;
        float botHalf = projHalfW(-0.12f);
        float topHalf = farHalfW;

        // 桥侧暗壁
        tmpPath.reset();
        tmpPath.moveTo(w / 2f - topHalf - 7f * dp, horizonY);
        tmpPath.lineTo(w / 2f + topHalf + 7f * dp, horizonY);
        tmpPath.lineTo(w / 2f + botHalf + 18f * dp, botY);
        tmpPath.lineTo(w / 2f - botHalf - 18f * dp, botY);
        tmpPath.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF1A283A);
        c.drawPath(tmpPath, p);

        // 桥面主色
        tmpPath.reset();
        tmpPath.moveTo(w / 2f - topHalf, horizonY);
        tmpPath.lineTo(w / 2f + topHalf, horizonY);
        tmpPath.lineTo(w / 2f + botHalf, botY);
        tmpPath.lineTo(w / 2f - botHalf, botY);
        tmpPath.close();
        p.setColor(0xFF283C52);
        c.drawPath(tmpPath, p);

        // 滚动石板条纹（强化奔跑速度感）
        int bands = 11;
        float phase = scrollDist % 0.14f;
        for (int i = 0; i < bands; i++) {
            float z1 = i * 0.10f - phase;
            float z2 = z1 + 0.05f;
            if (z2 < -0.08f || z1 > 1.0f) continue;
            float cz1 = Math.max(-0.08f, z1), cz2 = Math.min(1.0f, z2);
            float y1 = projY(cz1), y2 = projY(cz2);
            float hw1 = projHalfW(cz1), hw2 = projHalfW(cz2);
            tmpPath.reset();
            tmpPath.moveTo(w / 2f - hw2, y2);
            tmpPath.lineTo(w / 2f + hw2, y2);
            tmpPath.lineTo(w / 2f + hw1, y1);
            tmpPath.lineTo(w / 2f - hw1, y1);
            tmpPath.close();
            p.setColor(0xFF314860);
            c.drawPath(tmpPath, p);
        }

        // 中央分割虚线（清晰区分左门 / 右门跑道）
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.2f * dp);
        p.setColor(0x66E7C67D);
        for (int i = 0; i < 9; i++) {
            float z1 = i * 0.12f - (scrollDist % 0.12f);
            float z2 = z1 + 0.055f;
            if (z2 < 0f || z1 > 0.98f) continue;
            c.drawLine(w / 2f, projY(Math.max(0f, z1)), w / 2f, projY(Math.min(0.98f, z2)), p);
        }

        // 两侧蚀刻黄铜护栏
        p.setStrokeWidth(3.2f * dp);
        p.setColor(0xFFD19A3C);
        c.drawLine(w / 2f - topHalf, horizonY, w / 2f - botHalf, botY, p);
        c.drawLine(w / 2f + topHalf, horizonY, w / 2f + botHalf, botY, p);

        // 地平线微光过渡
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x3365B8E6);
        c.drawRect(w / 2f - topHalf - 20f * dp, horizonY - 2f * dp, w / 2f + topHalf + 20f * dp, horizonY + 3f * dp, p);
    }

    private void drawBossWarningLane(Canvas c, float dp) {
        float pulse = 0.35f + 0.35f * (float) Math.sin(time * 24f);
        float zTop = activeBoss.z - 0.04f;
        float zBot = -0.04f;
        float yTop = projY(zTop), yBot = projY(zBot);
        float xLTop = projX(bossWarnLane - 0.20f, zTop), xRTop = projX(bossWarnLane + 0.20f, zTop);
        float xLBot = projX(bossWarnLane - 0.20f, zBot), xRBot = projX(bossWarnLane + 0.20f, zBot);
        tmpPath.reset();
        tmpPath.moveTo(xLTop, yTop);
        tmpPath.lineTo(xRTop, yTop);
        tmpPath.lineTo(xRBot, yBot);
        tmpPath.lineTo(xLBot, yBot);
        tmpPath.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(UiUtil.withAlpha(0xFFFF384C, (int) (110 * pulse)));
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

        // 门玻璃面板
        tmpRect.set(cx - hw, yBase - gh, cx + hw, yBase);
        p.setStyle(Paint.Style.FILL);
        p.setColor(fillCol);
        c.drawRoundRect(tmpRect, 8f * dp * sc, 8f * dp * sc, p);

        // 高光斜条
        p.setColor(0x28FFFFFF);
        c.drawRoundRect(tmpRect.left + 4f * dp * sc, tmpRect.top + 4f * dp * sc, tmpRect.right - 4f * dp * sc, tmpRect.top + gh * 0.32f, 5f * dp * sc, 5f * dp * sc, p);

        // 亮边框与两侧黄铜门柱
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.5f, 2.8f * dp * sc));
        p.setColor(edgeCol);
        c.drawRoundRect(tmpRect, 8f * dp * sc, 8f * dp * sc, p);

        float postW = Math.max(3f, 6.5f * dp * sc);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFE7C67D);
        c.drawRoundRect(tmpRect.left - postW * 0.5f, tmpRect.top - 4f * dp * sc, tmpRect.left + postW * 0.5f, yBase + 2f * dp * sc, 3f * dp * sc, 3f * dp * sc, p);
        c.drawRoundRect(tmpRect.right - postW * 0.5f, tmpRect.top - 4f * dp * sc, tmpRect.right + postW * 0.5f, yBase + 2f * dp * sc, 3f * dp * sc, 3f * dp * sc, p);

        // 射击充能进度条（提示玩家继续射就能涨值/翻蓝！）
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

        // 巨大清晰数值文字
        String label;
        if (g.kind == GATE_ADD) label = (g.value > 0 ? "+" : "") + g.value;
        else if (g.kind == GATE_MUL) label = "×" + g.value;
        else label = "射速+" + g.value + "%";

        p.setTypeface(UiUtil.serifBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(Math.max(11f, (g.kind == GATE_RATE ? 18f : 26f) * dp * sc));
        p.setColor(0xAA0A1322);
        c.drawText(label, cx + 1.5f * dp * sc, tmpRect.centerY() + 8f * dp * sc + 1.5f * dp * sc, p);
        p.setColor(0xFFFFFCF5);
        c.drawText(label, cx, tmpRect.centerY() + 8f * dp * sc, p);
    }

    private void drawBarrel(Canvas c, BarrelObj b, float dp) {
        float sc = perspScale(b.z);
        float cx = projX(b.laneX, b.z);
        float cy = projY(b.z);
        float sz = 66f * dp * sc;

        // 阴影
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x66060C16);
        c.drawOval(cx - sz * 0.40f, cy - sz * 0.08f, cx + sz * 0.40f, cy + sz * 0.14f, p);

        // 武器色彩光环提示
        int glowCol = b.weaponType == 5 ? 0xFF7CE8FF : WEAP_COLS[b.weaponType];
        p.setColor(UiUtil.withAlpha(glowCol, 64));
        c.drawCircle(cx, cy - sz * 0.46f, sz * 0.46f, p);

        // 3D PBR 立体补给桶贴图
        tmpRect.set(cx - sz * 0.5f, cy - sz * 0.94f, cx + sz * 0.5f, cy + sz * 0.06f);
        if (bmpBarrel != null) {
            c.drawBitmap(bmpBarrel, null, tmpRect, b.flash > 0.12f ? flashPaint : bmpPaint);
        }

        // 顶部武器标签 + 血条
        String wLabel = b.weaponType == 5 ? "无人机" : WEAP_NAMES[b.weaponType];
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

        // 地面槽影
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

        float sz = (e.brute ? 82f : 54f) * dp * sc;
        float bob = Math.abs((float) Math.sin(e.wobble)) * 3.8f * dp * sc;

        // 脚底阴影
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x66060C16);
        c.drawOval(cx - sz * 0.36f, cy - sz * 0.08f, cx + sz * 0.36f, cy + sz * 0.12f, p);

        // 3D PBR 立体敌人贴图（冲锋兵 / 铁盾重装兵）
        Bitmap bmp = e.brute ? bmpBrute : bmpGrunt;
        tmpRect.set(cx - sz * 0.5f, cy - sz * 0.94f - bob, cx + sz * 0.5f, cy + sz * 0.06f - bob);
        if (bmp != null) {
            c.drawBitmap(bmp, null, tmpRect, e.flash > 0.12f ? flashPaint : bmpPaint);
        }

        // 铁盾重装或残血敌人血条
        if (e.brute || e.hp < e.maxHp) {
            float bw = sz * 0.72f, bh = Math.max(2.8f, 4.5f * dp * sc);
            float ratio = UiUtil.clamp01(e.hp / (float) Math.max(1, e.maxHp));
            float by = tmpRect.top - bh - 2f * dp * sc;
            p.setColor(0xBB0A1322);
            c.drawRoundRect(cx - bw / 2f, by, cx + bw / 2f, by + bh, bh / 2f, bh / 2f, p);
            p.setColor(0xFFFF5A52);
            c.drawRoundRect(cx - bw / 2f, by, cx - bw / 2f + bw * ratio, by + bh, bh / 2f, bh / 2f, p);
        }
    }

    private void drawBossModel(Canvas c, EnemyObj b, float cx, float cy, float sc, float dp) {
        float sz = 198f * dp * sc;
        float bob = (float) Math.sin(time * 5.2f) * 4.5f * dp * sc;

        // 巨大阴影与核心暗红光晕
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x77050A14);
        c.drawOval(cx - sz * 0.44f, cy - sz * 0.08f, cx + sz * 0.44f, cy + sz * 0.14f, p);
        float glow = 0.70f + 0.30f * (float) Math.sin(time * 9f);
        p.setColor(UiUtil.withAlpha(0xFFFF4252, (int) (72 * glow)));
        c.drawCircle(cx, cy - sz * 0.52f + bob, sz * 0.36f, p);

        // 512x512 3D PBR 巨型星甲领主贴图
        tmpRect.set(cx - sz * 0.5f, cy - sz * 0.94f + bob, cx + sz * 0.5f, cy + sz * 0.06f + bob);
        if (bmpBoss != null) {
            c.drawBitmap(bmpBoss, null, tmpRect, b.flash > 0.12f ? flashPaint : bmpPaint);
        }

        // 顶部 Boss 血条与数值
        float bw = sz * 0.82f, bh = Math.max(7f, 10.5f * dp * sc);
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
        c.drawText("星甲领主  " + Math.max(0, b.hp), cx, by - 5f * dp * sc, p);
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
            float cy = projY(b.z) - 15f * dp * sc;
            int col = WEAP_COLS[b.weapon];
            if (b.weapon == WEAP_LASER) {
                float bw = Math.max(2.2f, 4.2f * dp * sc);
                float bh = Math.max(10f, 26f * dp * sc);
                p.setColor(UiUtil.withAlpha(col, 150));
                c.drawRoundRect(cx - bw * 1.5f, cy - bh, cx + bw * 1.5f, cy + 4f * dp * sc, bw, bw, p);
                p.setColor(0xFFFFFFFF);
                c.drawRoundRect(cx - bw * 0.6f, cy - bh, cx + bw * 0.6f, cy + 2f * dp * sc, bw, bw, p);
            } else if (b.weapon == WEAP_MISSILE) {
                float r = Math.max(3.2f, 6.2f * dp * sc);
                p.setColor(0xFFFF6A3D);
                c.drawRoundRect(cx - r * 0.7f, cy - r * 2.2f, cx + r * 0.7f, cy + r, r, r, p);
                p.setColor(0xFFFFF3B0);
                c.drawCircle(cx, cy + r, r * 0.7f, p);
            } else {
                float bw = Math.max(2f, 3.8f * dp * sc);
                float bh = Math.max(6f, 13f * dp * sc);
                p.setColor(col);
                c.drawRoundRect(cx - bw, cy - bh, cx + bw, cy + bh * 0.3f, bw, bw, p);
                p.setColor(0xFFFFFCF0);
                c.drawRoundRect(cx - bw * 0.5f, cy - bh * 0.8f, cx + bw * 0.5f, cy, bw * 0.5f, bw * 0.5f, p);
            }
        }
    }

    private void drawSquad(Canvas c, float dp) {
        int visible = Math.min(48, squadCount);
        float spreadBoost = 1f + Math.min(0.45f, squadCount * 0.005f);
        // 从后排到前排画 3D 立体蓝甲星兵
        for (int i = visible - 1; i >= 0; i--) {
            float lx = Math.max(-0.90f, Math.min(0.90f, squadX + formOx[i] * spreadBoost));
            float z = formOz[i];
            float sc = perspScale(z);
            float cx = projX(lx, z);
            float cy = projY(z);
            float sz = 48f * dp * sc;
            float bob = Math.abs((float) Math.sin(time * 12f + i * 0.9f)) * 3.0f * dp * sc;

            // 阴影
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x66060C16);
            c.drawOval(cx - sz * 0.34f, cy - sz * 0.08f, cx + sz * 0.34f, cy + sz * 0.12f, p);

            // 3D 蓝甲星兵贴图
            tmpRect.set(cx - sz * 0.5f, cy - sz * 0.92f - bob, cx + sz * 0.5f, cy + sz * 0.08f - bob);
            if (bmpTrooper != null) {
                c.drawBitmap(bmpTrooper, null, tmpRect, bmpPaint);
            }

            // 前排枪口火光
            if (i < 5 && muzzleFlash > 0.35f && state == STATE_PLAY) {
                p.setColor(UiUtil.withAlpha(WEAP_COLS[weaponType], (int) (210 * muzzleFlash)));
                c.drawCircle(cx + sz * 0.18f, tmpRect.top + sz * 0.06f, sz * 0.12f, p);
            }
        }

        // 3D 护卫无人机
        for (int d = 0; d < drones; d++) {
            float side = d == 0 ? -0.36f : 0.36f;
            float dx = projX(Math.max(-0.92f, Math.min(0.92f, squadX + side)), 0.05f);
            float dy = projY(0.05f) - 42f * dp + (float) Math.sin(time * 6f + d * 2f) * 4.5f * dp;
            float dsz = 46f * dp;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x447CE8FF);
            c.drawCircle(dx, dy, dsz * 0.36f, p);
            tmpRect.set(dx - dsz * 0.5f, dy - dsz * 0.5f, dx + dsz * 0.5f, dy + dsz * 0.5f);
            if (bmpDrone != null) {
                c.drawBitmap(bmpDrone, null, tmpRect, bmpPaint);
            }
        }

        // 兵团人数醒目徽标（位于方阵正下方，不遮挡小兵）
        float badgeCx = projX(squadX, 0f);
        float badgeCy = squadY + 42f * dp;
        float bScale = 1f + squadPulse * 0.22f;
        c.save();
        c.translate(badgeCx, badgeCy);
        c.scale(bScale, bScale);
        tmpRect.set(-34f * dp, -13f * dp, 34f * dp, 13f * dp);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xEE10243C);
        c.drawRoundRect(tmpRect, 13f * dp, 13f * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2f * dp);
        p.setColor(0xFFE7C67D);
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

        // 右上角金币胶囊
        int totalCoins = prefs.getGateCoins() + (state == STATE_PLAY ? runCoins : 0);
        tmpRect.set(w - 14f * dp - 92f * dp, btnBack.top, w - 14f * dp, btnBack.bottom);
        UiUtil.drawPaperCard(c, tmpRect, 11f * dp, 0xEE13243B, 0xFFE7C67D, 1.6f * dp, 0f, p);
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(UiUtil.serifBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(13f * dp);
        p.setColor(0xFFFFE066);
        c.drawText("◈ " + totalCoins, tmpRect.centerX(), tmpRect.centerY() + 4.8f * dp, p);

        // 中央关卡进度条 + 当前武器
        float midL = btnBack.right + 10f * dp;
        float midR = tmpRect.left - 10f * dp;
        float midW = Math.max(80f * dp, midR - midL);
        float prog = bossSpawned ? 1f : UiUtil.clamp01(stageElapsed / stageDuration);

        p.setTypeface(UiUtil.sansBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(11f * dp);
        p.setColor(0xFFE7C67D);
        c.drawText("第 " + stage + " 关 · " + WEAP_NAMES[weaponType], (midL + midR) / 2f, btnBack.top + 12f * dp, p);

        float barY = btnBack.bottom - 10f * dp;
        p.setColor(0xAA0A1322);
        c.drawRoundRect(midL, barY, midR, barY + 7f * dp, 3.5f * dp, 3.5f * dp, p);
        p.setColor(bossSpawned ? 0xFFFF4A52 : 0xFF56D4FF);
        c.drawRoundRect(midL, barY, midL + midW * prog, barY + 7f * dp, 3.5f * dp, 3.5f * dp, p);
    }

    private void drawPaperOverlay(Canvas c, int w, int h, float dp) {
        c.drawColor(0x6608101C);
        UiUtil.drawPaperCard(c, cardRect, 20f * dp, UiUtil.PAPER_CARD, UiUtil.INK, 2.6f * dp, 6f * dp, p);

        String title;
        String sub;
        String primaryLabel;
        if (state == STATE_READY) {
            title = "兵团跃门 · 第 " + stage + " 关";
            sub = "左右滑操控方阵 · 射红门翻蓝 · 爆桶换神装";
            primaryLabel = "开始突击";
        } else if (state == STATE_WIN) {
            title = "第 " + stage + " 关凯旋！";
            sub = "峰值兵力 ×" + peakSquad + " · 击破 " + runKills + " 敌 · 获金币 +" + runCoins;
            primaryLabel = "下一关";
        } else {
            title = "防线失守";
            sub = "峰值兵力 ×" + peakSquad + " · 获战利品金币 +" + Math.max(8, runCoins);
            primaryLabel = "再战本关";
        }

        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(UiUtil.serifBold());
        p.setColor(state == STATE_WIN ? UiUtil.CINNABAR : UiUtil.INK);
        p.setTextSize(22f * dp);
        c.drawText(title, cardRect.centerX(), cardRect.top + 44f * dp, p);

        p.setTypeface(UiUtil.sansBold());
        p.setColor(UiUtil.INK_SOFT);
        p.setTextSize(12.2f * dp);
        c.drawText(sub, cardRect.centerX(), cardRect.top + 74f * dp, p);

        // 金币与当前兵团战力条
        tmpRect.set(cardRect.left + 20f * dp, cardRect.top + 92f * dp, cardRect.right - 20f * dp, cardRect.top + 128f * dp);
        UiUtil.drawPaperCard(c, tmpRect, 10f * dp, UiUtil.PAPER_WARM, 0x44201B18, 1.2f * dp, 0f, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(UiUtil.CINNABAR_DARK);
        p.setTypeface(UiUtil.serifBold());
        p.setTextSize(13.5f * dp);
        c.drawText("军需金币 ◈ " + prefs.getGateCoins() + "　·　初始兵力 ×" + startSquadForLevel(),
            tmpRect.centerX(), tmpRect.centerY() + 4.8f * dp, p);

        // 三张局外轻养成卡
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
                squadCount = startSquadForLevel();
                audio.orb(); haptics.pop();
            } else {
                audio.invalid(); haptics.invalid();
            }
        }
    }
}
