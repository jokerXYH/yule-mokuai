package com.yulemokuai.game;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * 《植灵庭院 · 奇植合演》原生安卓横屏 60FPS 硬件加速主视图（零 WebView）：
 * 完整 1:1 复刻 Web v3.1：四大流派反超模平衡、6 组同格杂交融合、两章 6 关渐进解锁、
 * 晨风坠露/裂地伏兵/雷云天雷事件、无尽三选一赐福、头顶可选血条、动效展台与 0.5× 慢放。
 */
public final class GardenView extends View implements Choreographer.FrameCallback {
    private final GamePrefs prefs;
    private final GameAudio audio;
    private final GameHaptics haptics;
    private final Runnable onExit;

    private final GardenAtlas atlas;
    private final GardenRigRenderer rig = new GardenRigRenderer();
    private final Random rng = new Random();

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint addPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lawnPaint = new Paint();
    private final RectF tmpR = new RectF();
    private final Path tmpP = new Path();

    // Runtime entities
    private static final class Mower {
        int row; float x, y; int state; // 0=idle, 1=active, 2=gone
    }
    private static final class Proj {
        int row, pierceLeft, bounce;
        float x, y, vx, vy, dmg, slowDur;
        String kind;
        boolean pierceShield, bounced;
        final Set<Integer> hitIds = new HashSet<>();
        final float[] trailX = new float[6];
        final float[] trailY = new float[6];
        int trailN;
    }
    private static final class SunToken {
        float x, y, vx, vy, targetY, life, scale;
        int val;
        boolean ice, collecting, arc;
    }
    private static final class Bolt {
        float[] xs, ys;
        int count, color, core;
        float life, maxLife;
    }
    private static final class Flame {
        float x, y, range, life, maxLife;
    }
    private static final class Ambush {
        int row; float x, y, timer, maxTimer; String ztype;
    }
    private static final class Particle {
        float x, y, vx, vy, r, life, maxLife;
        int color, kind; // 0=chip, 1=spark, 2=dust
    }
    private static final class Ring {
        float x, y, r, maxR, life, maxLife; int color;
    }
    private static final class FloatText {
        float x, y, vy, size, life, maxLife; String text; int color;
    }
    private static final class Mote {
        float x, y, vx, vy, r, phase;
    }

    // Modal system (native Xuan-paper overlays: recipes/unlock, stage select, victory/defeat, endless 3-choice blessing)
    private static final class ModalAction {
        final String label; final int bg; final Runnable fn;
        final RectF rect = new RectF();
        ModalAction(String label, int bg, Runnable fn) { this.label = label; this.bg = bg; this.fn = fn; }
    }
    private boolean modalOpen = false;
    private String modalSeal = "合", modalTitle = "", modalBody = "";
    private final List<ModalAction> modalActions = new ArrayList<>();
    private final RectF modalBox = new RectF();

    // Game state
    private GardenData.LevelDef level;
    private boolean sandbox = false;
    private boolean paused = false;
    private boolean gameOver = false;
    private boolean showHpBars;
    private float timeScale = 1.0f;
    private float time = 0f, skySunCd = 5.5f, skyFlash = 0f, shake = 0f, hitstop = 0f;
    private int sun = 150, waveIdx = 0, endlessWave = 0, lastBlessingWave = 0, kills = 0, score = 0;
    private float endlessTimer = 4.5f;
    private String bannerText = ""; private float bannerTimer = 0f;
    private String selectedCard = null; private boolean shovelMode = false;
    private float buffHaste = 1f, buffDmg = 1f, buffSlow = 1f; private int buffHybridDiscount = 0;
    private int nextZombieUid = 1;

    private final Set<String> unlockedCards = new HashSet<>();
    private final Map<String, Float> cooldowns = new HashMap<>();
    private final GardenRigRenderer.Plant[][] grid = new GardenRigRenderer.Plant[GardenData.ROWS][GardenData.COLS];
    private final Mower[] mowers = new Mower[GardenData.ROWS];
    private final List<GardenRigRenderer.Zombie> zombies = new ArrayList<>();
    private final List<Proj> projectiles = new ArrayList<>();
    private final List<SunToken> suns = new ArrayList<>();
    private final List<GardenRigRenderer.Debris> debris = new ArrayList<>();
    private final List<Bolt> bolts = new ArrayList<>();
    private final List<Flame> flames = new ArrayList<>();
    private final List<Ambush> ambushes = new ArrayList<>();
    private final List<Particle> particles = new ArrayList<>();
    private final List<Ring> rings = new ArrayList<>();
    private final List<FloatText> texts = new ArrayList<>();
    private final Mote[] motes = new Mote[22];

    // Layout & Coordinate mapping (world 1280x720 fitted cleanly below compact HUD bar)
    private float safeLeft, safeRight, safeTop, safeBottom;
    private float worldScale = 1f, worldOffX = 0f, worldOffY = 0f;
    private final RectF stageRect = new RectF();
    private final RectF topHudRect = new RectF();
    private final RectF btnBack = new RectF(), btnLevel = new RectF(), btnHp = new RectF();
    private final RectF btnRecipes = new RectF(), btnShowcase = new RectF(), btnSpeed = new RectF(), btnRestart = new RectF();
    private final RectF sunBankRect = new RectF(), shovelRect = new RectF();
    private final RectF[] cardRects = new RectF[GardenData.CARD_ORDER.length];
    private final RectF[] sbSpawnRects = new RectF[6];
    private static final String[] SB_ZOMBIE_IDS = {"basic", "conehead", "buckethead", "newspaper", "screendoor", "football"};
    private static final String[] SB_ZOMBIE_SHORT = {"草帽", "陶盆", "铜壶", "快报", "铁伞", "发条"};

    private long lastNs = 0L;
    private boolean running = false;

    public GardenView(Context ctx, GamePrefs prefs, GameAudio audio, GameHaptics haptics, Runnable onExit) {
        super(ctx);
        this.prefs = prefs;
        this.audio = audio;
        this.haptics = haptics;
        this.onExit = onExit;
        this.atlas = new GardenAtlas(ctx);
        this.showHpBars = prefs.isGardenHpBarOn();

        addPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
        for (int i = 0; i < cardRects.length; i++) cardRects[i] = new RectF();
        for (int i = 0; i < sbSpawnRects.length; i++) sbSpawnRects[i] = new RectF();
        for (int i = 0; i < motes.length; i++) {
            Mote m = new Mote();
            m.x = rng.nextFloat() * GardenData.WORLD_W;
            m.y = 120f + rng.nextFloat() * 560f;
            m.vx = 6f + rng.nextFloat() * 12f;
            m.vy = -3f + rng.nextFloat() * 6f;
            m.r = 1.4f + rng.nextFloat() * 2.2f;
            m.phase = rng.nextFloat() * 6.28f;
            motes[i] = m;
        }

        setLayerType(LAYER_TYPE_HARDWARE, null);
        startLevel(Math.min(getMaxPlayableLevel(), Math.max(1, prefs.getGardenCleared() + 1)));
    }

    private int getMaxPlayableLevel() {
        if (prefs.isGardenUnlockAll() || prefs.getGardenCleared() >= 6) return 7;
        return Math.min(7, prefs.getGardenCleared() + 1);
    }

    private void computeUnlockedCards(GardenData.LevelDef lv, boolean isSandbox) {
        unlockedCards.clear();
        if (isSandbox || prefs.isGardenUnlockAll() || prefs.getGardenCleared() >= 6) {
            unlockedCards.addAll(Arrays.asList(GardenData.CARD_ORDER));
            return;
        }
        int cleared = prefs.getGardenCleared();
        if (lv.availableCards != null) unlockedCards.addAll(Arrays.asList(lv.availableCards));
        if (cleared >= 1) unlockedCards.add("wallnut");
        if (cleared >= 2) unlockedCards.add("snowpea");
        if (cleared >= 3) unlockedCards.add("repeater");
        if (cleared >= 4) unlockedCards.add("cherry");
    }

    private void resetCommon(GardenData.LevelDef cfg, boolean isSandbox) {
        this.level = cfg;
        this.sandbox = isSandbox;
        this.paused = false;
        this.gameOver = false;
        this.modalOpen = false;
        this.time = 0f;
        this.sun = isSandbox ? 9999 : cfg.startSun;
        this.skySunCd = 5.5f;
        this.skyFlash = 0f; this.shake = 0f; this.hitstop = 0f;
        this.waveIdx = 0; this.endlessWave = 0; this.lastBlessingWave = 0; this.endlessTimer = 4.5f;
        this.kills = 0; this.score = 0;
        this.selectedCard = null; this.shovelMode = false;
        this.buffHaste = 1f; this.buffDmg = 1f; this.buffSlow = 1f; this.buffHybridDiscount = 0;
        computeUnlockedCards(cfg, isSandbox);
        cooldowns.clear();
        for (String id : GardenData.CARD_ORDER) cooldowns.put(id, 0f);
        for (int r = 0; r < GardenData.ROWS; r++) {
            Arrays.fill(grid[r], null);
            Mower m = new Mower();
            m.row = r; m.x = GardenData.MOWER_X; m.y = GardenData.cellCenterY(r) + 2f; m.state = 0;
            mowers[r] = m;
        }
        zombies.clear(); projectiles.clear(); suns.clear(); debris.clear();
        bolts.clear(); flames.clear(); ambushes.clear(); particles.clear(); rings.clear(); texts.clear();
    }

    public void startLevel(int levelId) {
        int id = Math.max(1, Math.min(getMaxPlayableLevel(), levelId));
        GardenData.LevelDef cfg = GardenData.getLevel(id);
        resetCommon(cfg, false);
        showBanner(cfg.chapter + " · " + cfg.name, 2.5f);
    }

    public void startSandbox() {
        GardenData.LevelDef cfg = new GardenData.LevelDef(0, "自由检阅", "四大流派展台", 9999, false,
            GardenData.CARD_ORDER, null, "可点血条开关与 0.5× 慢放检阅黑豆萌眼、四大流派与丧尸拖步！");
        resetCommon(cfg, true);

        placePlant(0, 0, "sunflower", false);
        placePlant(0, 1, "peashooter", false);
        placePlant(0, 3, "hybrid_thornwall", false);
        placePlant(1, 0, "hybrid_sunpea", false);
        placePlant(1, 2, "snowpea", false);
        placePlant(2, 0, "hybrid_icesun", false);
        placePlant(2, 2, "hybrid_frostrep", false);
        placePlant(2, 4, "hybrid_lavawall", false);
        placePlant(3, 1, "hybrid_magpulse", false);
        placePlant(3, 3, "wallnut", false);
        placePlant(4, 0, "hybrid_sunpea", false);
        placePlant(4, 2, "repeater", false);

        spawnZombie("basic", 0, 920f);
        spawnZombie("conehead", 0, 1080f);
        spawnZombie("newspaper", 1, 960f);
        spawnZombie("buckethead", 2, 790f);
        spawnZombie("conehead", 2, 910f);
        spawnZombie("screendoor", 3, 940f);
        spawnZombie("football", 4, 880f);
        showBanner("四大流派展台 · 全奇植与真丧尸步态检阅", 2.6f);
    }

    private void showBanner(String txt, float dur) { bannerText = txt; bannerTimer = dur; }

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            safeLeft = sys.left; safeRight = sys.right; safeTop = sys.top; safeBottom = sys.bottom;
        } else {
            safeLeft = insets.getSystemWindowInsetLeft();
            safeRight = insets.getSystemWindowInsetRight();
            safeTop = insets.getSystemWindowInsetTop();
            safeBottom = insets.getSystemWindowInsetBottom();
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
        float dp = Math.min(getResources().getDisplayMetrics().density, h / 350f);
        float padL = Math.max(safeLeft, 8f * dp);
        float padR = Math.max(safeRight, 8f * dp);
        float padT = Math.max(safeTop, 4f * dp);
        float padB = Math.max(safeBottom, 4f * dp);

        // Compact top bar combining navigation + sun bank + 6 plant cards + shovel + utility chips!
        float hudH = Math.min(62f * dp, Math.max(48f * dp, h * 0.145f));
        topHudRect.set(padL, padT, w - padR, padT + hudH);

        float x = topHudRect.left + 4f * dp;
        float y1 = topHudRect.top + 3f * dp;
        float y2 = topHudRect.bottom - 3f * dp;
        float midY = (y1 + y2) * 0.5f;
        float smallBtnH = (y2 - y1 - 3f * dp) * 0.5f;

        // Left utility stack (Back + Level Select)
        float leftW = 84f * dp;
        btnBack.set(x, y1, x + leftW, y1 + smallBtnH);
        btnLevel.set(x, midY + 1.5f * dp, x + leftW, y2);
        x += leftW + 5f * dp;

        // Sun bank
        float sunW = 54f * dp;
        sunBankRect.set(x, y1, x + sunW, y2);
        x += sunW + 5f * dp;

        // Right utility buttons (2x2 + 1 grid: HpBar, Recipes, Showcase, Speed, Restart)
        float rightBtnW = 56f * dp;
        float rightGap = 4f * dp;
        float rightBlockW = rightBtnW * 3f + rightGap * 2f;
        float rx0 = topHudRect.right - 4f * dp - rightBlockW;

        btnHp.set(rx0, y1, rx0 + rightBtnW, y1 + smallBtnH);
        btnShowcase.set(rx0 + rightBtnW + rightGap, y1, rx0 + rightBtnW * 2f + rightGap, y1 + smallBtnH);
        btnSpeed.set(rx0 + (rightBtnW + rightGap) * 2f, y1, rx0 + rightBlockW, y1 + smallBtnH);

        btnRecipes.set(rx0, midY + 1.5f * dp, rx0 + rightBtnW * 1.48f, y2);
        btnRestart.set(rx0 + rightBtnW * 1.48f + rightGap, midY + 1.5f * dp, rx0 + rightBlockW, y2);

        // Shovel right before rightBlock
        float shovelW = 46f * dp;
        shovelRect.set(rx0 - 5f * dp - shovelW, y1, rx0 - 5f * dp, y2);

        // 6 adaptive plant cards fill the exact middle span!
        float cardsL = x;
        float cardsR = shovelRect.left - 5f * dp;
        float cGap = 4f * dp;
        float cardW = Math.max(36f * dp, (cardsR - cardsL - cGap * 5f) / 6f);
        for (int i = 0; i < 6; i++) {
            float cl = cardsL + i * (cardW + cGap);
            cardRects[i].set(cl, y1, cl + cardW, y2);
        }

        // Main 16:9 lawn stage below HUD
        float availX = padL, availY = topHudRect.bottom + 4f * dp;
        float availW = w - padL - padR, availH = h - availY - padB;
        float scale = Math.min(availW / GardenData.WORLD_W, availH / GardenData.WORLD_H);
        worldScale = scale;
        float dw = GardenData.WORLD_W * scale;
        float dh = GardenData.WORLD_H * scale;
        worldOffX = availX + (availW - dw) * 0.5f;
        worldOffY = availY + (availH - dh) * 0.5f;
        stageRect.set(worldOffX, worldOffY, worldOffX + dw, worldOffY + dh);

        // Sandbox quick-spawn pills docked along top grass edge of stage when sandbox=true
        float sbW = 54f * dp, sbH = 24f * dp, sbGap = 5f * dp;
        float sbStartX = stageRect.right - (sbW * 6f + sbGap * 5f) - 8f * dp;
        float sbY = stageRect.top + 6f * dp;
        for (int i = 0; i < 6; i++) {
            float sx = sbStartX + i * (sbW + sbGap);
            sbSpawnRects[i].set(sx, sbY, sx + sbW, sbY + sbH);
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

    public void release() {
        pause();
        atlas.recycle();
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (!running) return;
        float rawDt = Math.min(0.05f, Math.max(0.001f, (frameTimeNanos - lastNs) / 1e9f));
        lastNs = frameTimeNanos;
        update(rawDt);
        invalidate();
        Choreographer.getInstance().postFrameCallback(this);
    }

    // =========================================================================
    // Core Simulation Update (1:1 Parity with Web v3.1)
    // =========================================================================
    private void update(float rawDt) {
        for (Mote m : motes) {
            m.x += m.vx * rawDt;
            m.y += (m.vy + (float) Math.sin(time * 1.4f + m.phase) * 4f) * rawDt;
            if (m.x > GardenData.WORLD_W + 10f) { m.x = -10f; m.y = 120f + rng.nextFloat() * 560f; }
        }
        if (gameOver || paused || modalOpen) return;

        if (hitstop > 0f) {
            hitstop = Math.max(0f, hitstop - rawDt);
            shake = Math.max(0f, shake - rawDt * 24f);
            return;
        }

        float dt = rawDt * timeScale;
        time += dt;
        if (bannerTimer > 0f) bannerTimer = Math.max(0f, bannerTimer - rawDt);
        if (skyFlash > 0f) skyFlash = Math.max(0f, skyFlash - rawDt);
        if (shake > 0f) shake = Math.max(0f, shake - rawDt * 28f);

        for (String id : GardenData.CARD_ORDER) {
            float cd = cooldowns.getOrDefault(id, 0f);
            if (cd > 0f) cooldowns.put(id, Math.max(0f, cd - dt));
        }

        if (!sandbox) {
            skySunCd -= dt;
            if (skySunCd <= 0f) {
                skySunCd = 8.4f + rng.nextFloat() * 3.0f;
                int col = rng.nextInt(GardenData.COLS);
                int row = rng.nextInt(GardenData.ROWS);
                spawnSun(GardenData.cellCenterX(col) + (rng.nextFloat() * 40f - 20f), 78f,
                    0f, 58f, GardenData.cellCenterY(row) - 16f, 25, false, false);
            }
        }

        updateWaves(dt);
        updateAmbushes(dt);
        updatePlants(dt);
        updateProjectiles(dt);
        updateZombies(dt);
        updateMowers(dt);
        updateSuns(dt);
        updateDebris(dt);
        updateEffects(dt);
        checkWinLoss();
    }

    private void spawnSun(float x, float y, float vx, float vy, float targetY, int val, boolean ice, boolean arc) {
        SunToken s = new SunToken();
        s.x = x; s.y = y; s.vx = vx; s.vy = vy; s.targetY = targetY;
        s.val = val; s.ice = ice; s.arc = arc; s.life = 11.5f; s.scale = arc ? 0.72f : 0.90f;
        suns.add(s);
    }

    private void triggerStageEvent(String event, int ambushCount) {
        if (event == null) return;
        if ("sun_shower".equals(event)) {
            audio.gSun();
            for (int i = 0; i < 4; i++) {
                int col = 1 + rng.nextInt(7), row = rng.nextInt(GardenData.ROWS);
                spawnSun(GardenData.cellCenterX(col) + (rng.nextFloat() * 36f - 18f), 60f - i * 34f,
                    0f, 72f, GardenData.cellCenterY(row) - 14f, 25, false, false);
            }
        } else if ("ambush".equals(event)) {
            Set<Integer> used = new HashSet<>();
            int cnt = Math.max(1, ambushCount);
            for (int i = 0; i < cnt; i++) {
                int r = rng.nextInt(GardenData.ROWS);
                while (used.contains(r) && used.size() < GardenData.ROWS) r = (r + 1) % GardenData.ROWS;
                used.add(r);
                int col = 4 + rng.nextInt(3);
                Ambush a = new Ambush();
                a.row = r; a.x = GardenData.cellCenterX(col); a.y = GardenData.cellCenterY(r);
                a.timer = 2.0f; a.maxTimer = 2.0f; a.ztype = (i == 0) ? "conehead" : "basic";
                ambushes.add(a);
            }
            shake = 5.5f; audio.land(); haptics.heavy();
        } else if ("thunder_strike".equals(event)) {
            skyFlash = 0.35f; shake = 7.5f; audio.laser(); haptics.heavy();
            List<GardenRigRenderer.Zombie> cands = new ArrayList<>();
            for (GardenRigRenderer.Zombie z : zombies) {
                if (!z.dying && z.x < GardenData.WORLD_W - 20f) cands.add(z);
            }
            Collections.sort(cands, (a, b) -> Float.compare(b.hp + b.armorHp, a.hp + a.armorHp));
            int n = Math.min(2, cands.size());
            for (int i = 0; i < n; i++) {
                GardenRigRenderer.Zombie z = cands.get(i);
                Bolt b = new Bolt();
                b.count = 2; b.xs = new float[]{z.x + rng.nextFloat() * 60f - 30f, z.x};
                b.ys = new float[]{18f, z.y - 46f}; b.color = 0xFFFFE470; b.core = Color.WHITE;
                b.life = 0.34f; b.maxLife = 0.34f;
                bolts.add(b);
                applyHitToZombie(z, 260f, "shock", 0f, z.x, z.y - 46f, false, true);
            }
        }
    }

    private void updateWaves(float dt) {
        if (sandbox) return;
        if (level.endless) {
            endlessTimer -= dt;
            if (endlessTimer <= 0f) {
                if (endlessWave > 0 && endlessWave % 3 == 0 && lastBlessingWave != endlessWave) {
                    lastBlessingWave = endlessWave;
                    openEndlessBlessingModal();
                    return;
                }
                endlessWave++;
                prefs.updateGardenEndlessBest(endlessWave);
                int n = Math.min(14, 2 + (int) (endlessWave * 1.1f));
                String[] pool = endlessWave < 3 ? new String[]{"basic", "conehead"}
                    : (endlessWave < 6 ? new String[]{"basic", "conehead", "newspaper", "buckethead"}
                        : new String[]{"conehead", "newspaper", "buckethead", "screendoor", "football"});
                if (endlessWave % 3 == 0) {
                    showBanner("无尽第 " + endlessWave + " 波 · 精英波次！守住即获赐福", 2.6f);
                    audio.stamp();
                    if (endlessWave >= 6) triggerStageEvent("ambush", 2);
                }
                for (int i = 0; i < n; i++) {
                    spawnZombie(pool[rng.nextInt(pool.length)], rng.nextInt(GardenData.ROWS), GardenData.SPAWN_X + i * 38f);
                }
                endlessTimer = Math.max(10.5f, 17.5f - endlessWave * 0.42f);
            }
            return;
        }
        while (waveIdx < level.waves.length && time >= level.waves[waveIdx].t) {
            GardenData.WaveDef w = level.waves[waveIdx++];
            if (w.flag || w.banner != null) {
                showBanner(w.banner != null ? w.banner : "一大波丧尸正在逼近！", 2.8f);
                audio.stamp();
            }
            if (w.event != null) triggerStageEvent(w.event, w.ambushCount);
            for (int i = 0; i < w.list.length; i++) {
                int row = w.flag ? (i % GardenData.ROWS) : rng.nextInt(GardenData.ROWS);
                spawnZombie(w.list[i], row, GardenData.SPAWN_X + i * 34f);
            }
        }
    }

    private void updateAmbushes(float dt) {
        for (int i = ambushes.size() - 1; i >= 0; i--) {
            Ambush a = ambushes.get(i);
            a.timer -= dt;
            if (rng.nextFloat() < dt * 12f) spawnDust(a.x, a.y + 2f, 1, 0xFF7C5E3C);
            if (a.timer <= 0f) {
                spawnDust(a.x, a.y + 2f, 12, 0xFF6E5234);
                audio.land();
                spawnZombie(a.ztype, a.row, a.x);
                ambushes.remove(i);
            }
        }
    }

    private void updatePlants(float dt) {
        float actDt = dt * buffHaste;
        for (int r = 0; r < GardenData.ROWS; r++) {
            GardenRigRenderer.Zombie nearestZ = null;
            float nearestX = Float.MAX_VALUE;
            for (GardenRigRenderer.Zombie z : zombies) {
                if (!z.dying && z.row == r && z.x < nearestX && z.x < GardenData.WORLD_W - 10f) {
                    nearestX = z.x; nearestZ = z;
                }
            }
            for (int c = 0; c < GardenData.COLS; c++) {
                GardenRigRenderer.Plant pl = grid[r][c];
                if (pl == null) continue;
                GardenData.PlantDef def = GardenData.PLANTS.get(pl.type);
                if (def == null) continue;
                pl.spawnScale = Math.min(1f, pl.spawnScale + dt * 5.2f);
                if (pl.hitTimer > 0f) pl.hitTimer = Math.max(0f, pl.hitTimer - dt);
                if (pl.sunPop > 0f) pl.sunPop = Math.max(0f, pl.sunPop - dt * 3.2f);
                if (pl.fireKick > 0f) pl.fireKick = Math.max(0f, pl.fireKick - dt * 4.4f);

                if (nearestZ != null && nearestZ.x > pl.x - 36f) {
                    float dx = nearestZ.x - pl.x, dy = (nearestZ.y - 44f) - (pl.y - 44f);
                    float dist = (float) Math.hypot(dx, dy);
                    if (dist < 1f) dist = 1f;
                    pl.lookX += (Math.max(-0.85f, Math.min(0.95f, dx / dist)) - pl.lookX) * Math.min(1f, dt * 8f);
                    pl.lookY += (Math.max(-0.6f, Math.min(0.6f, dy / dist)) - pl.lookY) * Math.min(1f, dt * 8f);
                    pl.alertTarget = true;
                } else {
                    pl.lookX += ((float) Math.sin(time * 0.7f + pl.phase) * 0.5f - pl.lookX) * Math.min(1f, dt * 4f);
                    pl.lookY += ((float) Math.cos(time * 0.5f + pl.phase) * 0.2f - pl.lookY) * Math.min(1f, dt * 4f);
                    pl.alertTarget = false;
                }

                if ("bomb".equals(def.role)) {
                    pl.fuseTimer -= dt;
                    pl.fuseProgress = Math.min(1f, 1f - pl.fuseTimer / def.fuse);
                    if (pl.fuseTimer <= 0f && !pl.exploded) {
                        pl.exploded = true;
                        triggerExplosion(pl.x, pl.y - 26f, def.bombRadius, def.dmg * buffDmg, 0xFFFF4D58);
                        grid[r][c] = null;
                        continue;
                    }
                }

                if (def.sunVal > 0) {
                    pl.sunCd -= actDt;
                    pl.sunGlow = pl.sunCd < 1.1f ? Math.min(1f, (1.1f - pl.sunCd) / 1.1f) : Math.max(0f, pl.sunGlow - dt * 2.5f);
                    if (pl.sunCd <= 0f) {
                        pl.sunCd = def.sunInterval; pl.sunPop = 1f;
                        float dir = rng.nextBoolean() ? 1f : -1f;
                        spawnSun(pl.x + 8f, pl.y - 42f, dir * (28f + rng.nextFloat() * 24f), -135f,
                            pl.y + 4f, def.sunVal, "hybrid_icesun".equals(pl.type), true);
                    }
                }

                if ("hybrid_icesun".equals(pl.type)) {
                    pl.auraCd -= actDt;
                    if (pl.auraCd <= 0f) {
                        pl.auraCd = def.auraInterval;
                        boolean hitAny = false;
                        for (GardenRigRenderer.Zombie z : zombies) {
                            if (!z.dying && Math.hypot(z.x - pl.x, z.y - pl.y) <= def.auraRadius) {
                                z.slowTimer = Math.max(z.slowTimer, def.auraSlow * buffSlow);
                                hitAny = true;
                            }
                        }
                        for (int nr = Math.max(0, r - 1); nr <= Math.min(GardenData.ROWS - 1, r + 1); nr++) {
                            for (int nc = Math.max(0, c - 1); nc <= Math.min(GardenData.COLS - 1, c + 1); nc++) {
                                GardenRigRenderer.Plant np = grid[nr][nc];
                                if (np != null && np.hp < np.maxHp) {
                                    np.hp = Math.min(np.maxHp, np.hp + def.healAmt);
                                    spawnChips(np.x, np.y - 36f, 0xFF9AF4C2, 4);
                                    hitAny = true;
                                }
                            }
                        }
                        if (hitAny) {
                            audio.gIce();
                            addRing(pl.x, pl.y - 26f, 16f, def.auraRadius, 0.55f, 0xFF76D8FF);
                        }
                    }
                }

                if ("lightning".equals(def.role) || "lightning_frost".equals(def.role)) {
                    List<GardenRigRenderer.Zombie> targets = findLightningTargets(pl, def.rangePx, def.chainCount);
                    if (!targets.isEmpty()) {
                        pl.fireCd -= actDt;
                        if (pl.fireCd <= 0.30f && pl.fireCd > 0f) pl.fireCharge = Math.min(1f, (0.30f - pl.fireCd) / 0.30f);
                        else if (pl.fireCd <= 0f) {
                            pl.fireCharge = 0f; pl.fireKick = 1f; pl.fireCd = def.fireInterval;
                            fireLightning(pl, def, targets);
                        }
                    } else { pl.fireCd = Math.min(pl.fireCd, 0.35f); pl.fireCharge = Math.max(0f, pl.fireCharge - dt * 5f); }
                } else if ("wall_dragon".equals(def.role)) {
                    List<GardenRigRenderer.Zombie> targets = new ArrayList<>();
                    for (GardenRigRenderer.Zombie z : zombies) {
                        if (!z.dying && Math.abs(z.row - r) <= 1 && z.x > pl.x - 10f && z.x <= pl.x + def.breathRange) {
                            targets.add(z);
                        }
                    }
                    if (!targets.isEmpty()) {
                        pl.fireCd -= actDt;
                        if (pl.fireCd <= 0.32f && pl.fireCd > 0f) pl.fireCharge = Math.min(1f, (0.32f - pl.fireCd) / 0.32f);
                        else if (pl.fireCd <= 0f) {
                            pl.fireCharge = 0f; pl.fireKick = 1f; pl.fireCd = def.breathInterval;
                            fireDragonBreath(pl, def, targets);
                        }
                    } else { pl.fireCd = Math.min(pl.fireCd, 0.4f); pl.fireCharge = Math.max(0f, pl.fireCharge - dt * 4f); }
                } else if (def.dmg > 0f && def.fireInterval > 0f) {
                    float maxR = def.rangePx > 0f ? def.rangePx : 1200f;
                    boolean hasT = false;
                    for (GardenRigRenderer.Zombie z : zombies) {
                        if (!z.dying && z.row == r && z.x > pl.x - 10f && z.x <= pl.x + maxR && z.x < GardenData.WORLD_W - 10f) {
                            hasT = true; break;
                        }
                    }
                    if (hasT) {
                        pl.fireCd -= actDt;
                        if (pl.fireCd <= 0.22f && pl.fireCd > 0f) pl.fireCharge = Math.min(1f, (0.22f - pl.fireCd) / 0.22f);
                        else if (pl.fireCd <= 0f) { pl.fireCharge = 0f; pl.fireCd = def.fireInterval; fireProjectile(pl, def); }
                        else pl.fireCharge = Math.max(0f, pl.fireCharge - dt * 5f);
                    } else { pl.fireCd = Math.min(pl.fireCd, 0.35f); pl.fireCharge = Math.max(0f, pl.fireCharge - dt * 5f); }
                }
            }
        }
    }

    private List<GardenRigRenderer.Zombie> findLightningTargets(GardenRigRenderer.Plant pl, float rangePx, int maxChains) {
        List<GardenRigRenderer.Zombie> pool = new ArrayList<>();
        for (GardenRigRenderer.Zombie z : zombies) {
            if (!z.dying && z.x > pl.x - 20f && z.x < GardenData.WORLD_W - 10f && Math.abs(z.row - pl.row) <= 1
                && Math.hypot(z.x - pl.x, z.y - pl.y) <= rangePx) {
                pool.add(z);
            }
        }
        if (pool.isEmpty()) return pool;
        Collections.sort(pool, (a, b) -> Double.compare(Math.hypot(a.x - pl.x, a.y - pl.y), Math.hypot(b.x - pl.x, b.y - pl.y)));
        List<GardenRigRenderer.Zombie> chosen = new ArrayList<>();
        chosen.add(pool.get(0));
        while (chosen.size() < maxChains) {
            GardenRigRenderer.Zombie last = chosen.get(chosen.size() - 1);
            GardenRigRenderer.Zombie next = null; float bestD = 240f;
            for (GardenRigRenderer.Zombie z : zombies) {
                if (z.dying || chosen.contains(z)) continue;
                float d = (float) Math.hypot(z.x - last.x, z.y - last.y);
                if (d < bestD) { bestD = d; next = z; }
            }
            if (next == null) break;
            chosen.add(next);
        }
        return chosen;
    }

    private void fireLightning(GardenRigRenderer.Plant pl, GardenData.PlantDef def, List<GardenRigRenderer.Zombie> targets) {
        boolean isFrost = "lightning_frost".equals(def.role);
        float decay = isFrost ? 0.75f : 0.80f;
        audio.laser();
        Bolt b = new Bolt();
        b.count = targets.size() + 1;
        b.xs = new float[b.count]; b.ys = new float[b.count];
        b.xs[0] = pl.x; b.ys[0] = pl.y - 62f;
        for (int i = 0; i < targets.size(); i++) {
            GardenRigRenderer.Zombie z = targets.get(i);
            b.xs[i + 1] = z.x; b.ys[i + 1] = z.y - 44f;
            float dmg = def.dmg * buffDmg * (float) Math.pow(decay, i);
            applyHitToZombie(z, dmg, isFrost ? "ice_shock" : "shock", def.slowDur * buffSlow, z.x, z.y - 44f, false, true);
        }
        b.color = isFrost ? 0xFF90E8FF : 0xFF5CF2FF; b.core = Color.WHITE; b.life = 0.26f; b.maxLife = 0.26f;
        bolts.add(b);
    }

    private void fireDragonBreath(GardenRigRenderer.Plant pl, GardenData.PlantDef def, List<GardenRigRenderer.Zombie> targets) {
        audio.rocket();
        shake = Math.max(shake, 3.5f);
        Flame f = new Flame();
        f.x = pl.x + 26f; f.y = pl.y - 42f; f.range = def.breathRange; f.life = 0.40f; f.maxLife = 0.40f;
        flames.add(f);
        for (int i = 0; i < 16; i++) {
            float ang = (rng.nextFloat() - 0.5f) * 0.68f, spd = 190f + rng.nextFloat() * 210f;
            Particle pt = new Particle();
            pt.x = f.x; pt.y = f.y; pt.vx = (float) Math.cos(ang) * spd; pt.vy = (float) Math.sin(ang) * spd;
            pt.r = 4f + rng.nextFloat() * 4.5f; pt.life = 0.32f + rng.nextFloat() * 0.14f; pt.maxLife = 0.46f;
            pt.color = (i % 3 == 0) ? 0xFFFFF088 : ((i % 2 == 0) ? 0xFFFF8820 : 0xFFE8341C); pt.kind = 2;
            particles.add(pt);
        }
        for (GardenRigRenderer.Zombie z : targets) {
            applyHitToZombie(z, def.breathDmg * buffDmg, "fire", 0f, z.x, z.y - 44f, false, true);
        }
    }

    private void fireProjectile(GardenRigRenderer.Plant pl, GardenData.PlantDef def) {
        pl.fireKick = 1f;
        String kind = def.proj != null ? def.proj : "pea";
        if ("mag".equals(kind)) audio.laser(); else audio.gShoot();
        Proj pr = new Proj();
        pr.row = pl.row; pr.x = pl.x + 28f; pr.y = pl.y - 46f;
        pr.vx = "mag".equals(kind) ? 510f : ("sun".equals(kind) ? 410f : 380f);
        pr.dmg = def.dmg * buffDmg; pr.kind = kind; pr.slowDur = def.slowDur * buffSlow;
        pr.pierceLeft = def.pierceCount > 1 ? def.pierceCount - 1 : 0;
        pr.pierceShield = "mag".equals(kind);
        pr.bounce = def.bounce;
        projectiles.add(pr);
        int pc = "ice".equals(kind) ? 0xFFA6ECFF : ("mag".equals(kind) ? 0xFFC896FF : ("sun".equals(kind) ? 0xFFFFE066 : 0xFFA8F078));
        addRing(pr.x + 4f, pr.y, 4f, "mag".equals(kind) ? 20f : 15f, 0.16f, pc);
    }

    private void updateProjectiles(float dt) {
        for (int i = projectiles.size() - 1; i >= 0; i--) {
            Proj pr = projectiles.get(i);
            pr.x += pr.vx * dt; pr.y += pr.vy * dt;
            if (pr.trailN < 6) { pr.trailX[pr.trailN] = pr.x; pr.trailY[pr.trailN] = pr.y; pr.trailN++; }
            else {
                System.arraycopy(pr.trailX, 1, pr.trailX, 0, 5);
                System.arraycopy(pr.trailY, 1, pr.trailY, 0, 5);
                pr.trailX[5] = pr.x; pr.trailY[5] = pr.y;
            }
            if (pr.x > GardenData.WORLD_W + 30f || pr.y < 80f || pr.y > GardenData.WORLD_H) {
                projectiles.remove(i); continue;
            }
            GardenRigRenderer.Zombie hitZ = null; float bestD = Float.MAX_VALUE;
            for (GardenRigRenderer.Zombie z : zombies) {
                if (z.dying || pr.hitIds.contains(z.uid)) continue;
                boolean same = pr.bounced ? Math.abs((z.y - 42f) - pr.y) < 42f : (z.row == pr.row);
                if (!same) continue;
                float dx = Math.abs(z.x - pr.x);
                if (dx < 28f && dx < bestD) { bestD = dx; hitZ = z; }
            }
            if (hitZ != null) {
                pr.hitIds.add(hitZ.uid);
                applyHitToZombie(hitZ, pr.dmg, pr.kind, pr.slowDur, pr.x, pr.y, false, pr.pierceShield);
                if (pr.pierceLeft > 0) { pr.pierceLeft--; pr.dmg *= 0.65f; continue; }
                if (pr.bounce > 0) {
                    GardenRigRenderer.Zombie next = null; float minD = 220f;
                    for (GardenRigRenderer.Zombie oz : zombies) {
                        if (oz.dying || pr.hitIds.contains(oz.uid)) continue;
                        float d = (float) Math.hypot(oz.x - pr.x, (oz.y - 42f) - pr.y);
                        if (d < minD) { minD = d; next = oz; }
                    }
                    if (next != null) {
                        pr.bounce--; pr.bounced = true; pr.dmg *= 0.65f;
                        double ang = Math.atan2((next.y - 42f) - pr.y, next.x - pr.x);
                        pr.vx = (float) Math.cos(ang) * 420f; pr.vy = (float) Math.sin(ang) * 420f;
                        continue;
                    }
                }
                projectiles.remove(i);
            }
        }
    }

    private void applyHitToZombie(GardenRigRenderer.Zombie z, float baseDmg, String projKind, float slowDur,
                                  float hx, float hy, boolean isSplash, boolean pierceShield) {
        if (z.dying) return;
        GardenData.ZombieDef def = GardenData.ZOMBIES.get(z.type);
        if (def == null) return;
        boolean hasArmor = z.armorHp > 0f;
        float dmg = baseDmg;

        if ("fire".equals(projKind) && z.slowTimer > 0.25f && !isSplash) {
            dmg = Math.round(dmg * 1.75f);
            z.slowTimer = 0f;
            addRing(hx, hy, 8f, 48f, 0.28f, 0xFFFF9E38);
            addText(z.x, z.y - 104f, "✦融冰暴击 " + (int) dmg + "!", 0xFFFFE46B, 15f);
        }
        if (("shock".equals(projKind) || "ice_shock".equals(projKind)) && def.shockVulnerable > 1f && hasArmor) {
            dmg *= def.shockVulnerable;
            spawnSparks(hx, hy, Color.WHITE, 0xFF66F2FF, 8);
        } else if (def.iceVulnerable > 1f && ("ice".equals(projKind) || "ice_shock".equals(projKind) || z.slowTimer > 0f) && hasArmor) {
            dmg *= def.iceVulnerable;
        }
        if (def.shieldBlock < 1f && hasArmor && !pierceShield && !"mag".equals(projKind)) {
            dmg *= def.shieldBlock;
        } else if ("mag".equals(projKind) && hasArmor && "metal".equals(def.armorMat)) {
            dmg *= 1.65f;
            addRing(hx, hy, 6f, 44f, 0.26f, 0xFFC28CFF);
            addText(z.x, z.y - 104f, "⚡磁轨破甲!", 0xFFD6A8FF, 14f);
        }

        z.hitPitchVel += (hasArmor ? 2.5f : 4.2f) * (isSplash ? 0.45f : 1.0f);
        if (slowDur > 0f) z.slowTimer = Math.max(z.slowTimer, slowDur);

        if (hasArmor) {
            z.hitFlashArmor = 0.14f;
            z.armorHp -= dmg;
            if (!isSplash) {
                if ("metal".equals(def.armorMat)) { audio.gMetal(); spawnSparks(hx, hy, 0xFFFFF4B8, "mag".equals(projKind) ? 0xFFC28CFF : 0xFFFFBE42, 7); }
                else if ("ceramic".equals(def.armorMat)) { audio.gPlastic(); spawnChips(hx, hy, 0xFFD86438, 6); }
                else { audio.gSplat(); spawnChips(hx, hy, 0xFFEFE6D2, 6); }
            }
            if (z.armorHp <= 0f) {
                float ov = -z.armorHp; z.armorHp = 0f;
                launchDebris(armorDebrisSprite(def.armorType), z.x - 10f, z.y - 68f, z.y + 4f, 0.68f, 55f, -225f);
                if ("newspaper".equals(z.type) && !z.enraged) {
                    z.surpriseTimer = 0.58f; z.enraged = true; audio.gPaper();
                    spawnChips(z.x - 24f, z.y - 48f, 0xFFF5EEE0, 12);
                    addText(z.x, z.y - 108f, "报纸破了！暴走!", 0xFFFF4638, 16f);
                }
                if (ov > 0f) { z.hp -= ov; z.hitFlashBody = 0.14f; }
            }
        } else {
            z.hitFlashBody = 0.15f; z.hp -= dmg;
            if (!isSplash) {
                if ("ice".equals(projKind) || "ice_shock".equals(projKind)) { audio.gIce(); spawnChips(hx, hy, 0xFF8AE6FF, 6); }
                else if ("fire".equals(projKind)) { audio.gSplat(); spawnSparks(hx, hy, 0xFFFFE878, 0xFFFF6824, 6); }
                else if ("shock".equals(projKind) || "mag".equals(projKind)) { audio.gMetal(); spawnSparks(hx, hy, 0xFFE2C2FF, 0xFF7EEEFF, 7); }
                else { audio.gSplat(); spawnChips(hx, hy, 0xFF72D846, 5); }
            }
        }

        if (!z.armLost && z.hp > 0f && z.hp <= z.maxHp * 0.52f) {
            z.armLost = true;
            String lv = "clockwork".equals(def.rigVariant) ? "clockwork" : "suit";
            launchDebris("z_arm_front_" + lv, z.x - 6f, z.y - 54f, z.y + 4f, 0.62f, 42f, -165f);
            spawnChips(z.x - 6f, z.y - 54f, 0xFF8AA072, 5);
        }
        if (z.hp <= 0f && !z.dying) killZombie(z, false);
    }

    private String armorDebrisSprite(String armorType) {
        if ("pot".equals(armorType)) return "z_pot_1";
        if ("kettle".equals(armorType)) return "z_kettle_1";
        if ("helm".equals(armorType)) return "z_helm_1";
        if ("paper".equals(armorType)) return "z_paper_1";
        return "z_umbrella_1";
    }

    private void killZombie(GardenRigRenderer.Zombie z, boolean charred) {
        if (z.dying) return;
        GardenData.ZombieDef def = GardenData.ZOMBIES.get(z.type);
        z.dying = true; z.hp = 0f; z.eating = false; z.surpriseTimer = 0f; z.headLost = true;
        kills++; if (def != null) score += def.score;
        if (!charred && def != null) {
            String hk = "newspaper".equals(z.type) ? (z.enraged ? "z_head_angry" : "z_head_paper")
                : (def.clockwork ? "z_head_clockwork" : "z_head_normal");
            launchDebris(hk, z.x - 6f, z.y - 74f, z.y + 4f, 0.62f, 68f, -245f);
            if (def.clockwork) launchDebris("z_clock_key", z.x + 12f, z.y - 60f, z.y + 4f, 0.66f, 95f, -210f);
            if (z.armorHp > 0f && def.armorType != null) {
                launchDebris(armorDebrisSprite(def.armorType), z.x - 10f, z.y - 86f, z.y + 4f, 0.64f, 95f, -280f);
                z.armorHp = 0f;
            }
        } else {
            z.fallProgress = 0.6f; spawnDust(z.x, z.y - 30f, 14, 0xFF2C2420);
        }
    }

    private void triggerExplosion(float cx, float cy, float radius, float dmg, int color) {
        audio.bomb(); haptics.heavy();
        hitstop = 0.045f; shake = 11f;
        addRing(cx, cy, 14f, radius, 0.42f, color);
        addRing(cx, cy, 10f, radius * 0.72f, 0.30f, 0xFFFFD8E0);
        spawnSparks(cx, cy, 0xFFFFF6C0, 0xFFFF4254, 22);
        spawnDust(cx, cy, 12, 0xFF583232);
        addText(cx, cy - 36f, "✦ 红莲星爆!", 0xFFFFEA74, 20f);
        for (GardenRigRenderer.Zombie z : zombies) {
            if (z.dying) continue;
            if (Math.hypot(z.x - cx, (z.y - 36f) - cy) <= radius) {
                float rem = dmg;
                if (z.armorHp > 0f) { float take = Math.min(z.armorHp, rem); z.armorHp -= take; rem -= take; }
                if (rem > 0f) z.hp -= rem;
                if (z.hp <= 0f) killZombie(z, true);
                else { z.hitFlashBody = 0.2f; z.hitPitchVel += 6f; }
            }
        }
    }

    private void updateZombies(float dt) {
        for (int i = zombies.size() - 1; i >= 0; i--) {
            GardenRigRenderer.Zombie z = zombies.get(i);
            GardenData.ZombieDef def = GardenData.ZOMBIES.get(z.type);
            if (def == null) continue;
            if (z.hitFlashBody > 0f) z.hitFlashBody = Math.max(0f, z.hitFlashBody - dt);
            if (z.hitFlashArmor > 0f) z.hitFlashArmor = Math.max(0f, z.hitFlashArmor - dt);
            if (z.slowTimer > 0f) z.slowTimer = Math.max(0f, z.slowTimer - dt);

            float acc = -170f * z.hitPitch - 14f * z.hitPitchVel;
            z.hitPitchVel += acc * dt;
            z.hitPitch = Math.max(-0.25f, Math.min(0.45f, z.hitPitch + z.hitPitchVel * dt));

            if (z.dying) {
                float prevF = z.fallProgress;
                z.fallProgress += dt * 1.15f;
                if (z.fallProgress < 0.36f) { z.x -= 14f * dt; z.walkPhase += dt * 2.2f; }
                if (prevF < 0.96f && z.fallProgress >= 0.96f) { spawnDust(z.x - 28f, z.y + 2f, 8, 0xFF9A8A68); audio.land(); }
                if (z.fallProgress > 1.5f) {
                    z.fadeAlpha = Math.max(0f, 1f - (z.fallProgress - 1.5f) / 0.8f);
                    if (z.fadeAlpha <= 0f) zombies.remove(i);
                }
                continue;
            }
            if (z.surpriseTimer > 0f) { z.surpriseTimer = Math.max(0f, z.surpriseTimer - dt); continue; }

            float slowMul = z.slowTimer > 0f ? (def.clockwork ? 0.42f : 0.55f) : 1.0f;
            if (def.clockwork) z.clockAngle += dt * (z.slowTimer > 0f ? 1.8f : 7.5f);

            if ("kettle".equals(def.armorType) && z.armorHp > 0f && z.slowTimer <= 0f) {
                z.steamCd -= dt;
                if (z.steamCd <= 0f) {
                    z.steamCd = 0.24f + rng.nextFloat() * 0.16f;
                    Particle pt = new Particle();
                    pt.x = z.x - 22f; pt.y = z.y - 84f; pt.vx = -14f - rng.nextFloat() * 14f; pt.vy = -26f - rng.nextFloat() * 16f;
                    pt.r = 4f + rng.nextFloat() * 3f; pt.life = 0.65f; pt.maxLife = 0.65f; pt.color = 0xD8FFFCF5; pt.kind = 2;
                    particles.add(pt);
                }
            }

            int col = (int) Math.floor((z.x - 16f - GardenData.GRID_X0) / GardenData.CELL_W);
            GardenRigRenderer.Plant tp = null;
            if (col >= 0 && col < GardenData.COLS) {
                GardenRigRenderer.Plant cand = grid[z.row][col];
                if (cand != null && Math.abs(z.x - cand.x) < 42f) tp = cand;
            }

            if (tp != null) {
                z.eating = true;
                z.eatPhase += dt * slowMul * (z.enraged ? 1.65f : 1.0f);
                float dps = (z.enraged && def.enragedEatDps > 0f) ? def.enragedEatDps : def.eatDps;
                tp.hp -= dps * slowMul * dt;
                z.eatSfxCd -= dt * slowMul;
                if (z.eatSfxCd <= 0f) {
                    z.eatSfxCd = z.enraged ? 0.34f : 0.56f;
                    tp.hitTimer = 0.18f;
                    audio.gChomp();
                    spawnChips(tp.x + 8f, tp.y - 32f, tp.type.contains("wall") ? 0xFF96A298 : 0xFF62C444, 4);
                    GardenData.PlantDef pd = GardenData.PLANTS.get(tp.type);
                    if (pd != null && pd.reflectDps > 0f) {
                        applyHitToZombie(z, pd.reflectDps * 0.55f, "fire", 0f, z.x - 14f, z.y - 44f, true, false);
                        spawnSparks(z.x - 12f, z.y - 44f, 0xFFFFDD60, 0xFFFF5418, 4);
                    }
                }
                if (tp.hp <= 0f) {
                    GardenData.PlantDef pd = GardenData.PLANTS.get(tp.type);
                    grid[tp.row][tp.col] = null;
                    if (pd != null && pd.deathBombDmg > 0f) triggerExplosion(tp.x, tp.y - 26f, pd.deathBombRadius, pd.deathBombDmg, 0xFFFF5820);
                    else spawnChips(tp.x, tp.y - 24f, 0xFF68BA42, 8);
                }
            } else {
                z.eating = false;
                GardenData.GaitDef g = (z.enraged && def.enragedGait != null) ? def.enragedGait : def.gait;
                float baseSp = (z.enraged && def.enragedSpeed > 0f) ? def.enragedSpeed : def.speed;
                float prevU = GardenRigRenderer.shambleCycle(z.walkPhase);
                z.walkPhase += dt * g.freq * (float) (Math.PI * 2.0) * slowMul;
                float curU = GardenRigRenderer.shambleCycle(z.walkPhase);
                z.x -= baseSp * GardenRigRenderer.gaitVelocityFactor(z) * slowMul * dt;
                if (prevU < 0.42f && curU >= 0.42f && (def.clockwork || z.enraged || "buckethead".equals(z.type))) {
                    spawnDust(z.x - 4f, z.y + 2f, def.clockwork ? 4 : 2, 0xFF8F9A66);
                }
            }

            Mower m = mowers[z.row];
            if (m != null && m.state == 0 && z.x <= GardenData.GRID_X0 + 10f) {
                m.state = 1; audio.gMower(); haptics.heavy(); shake = 6.5f;
                addText(m.x + 28f, m.y - 48f, "黄铜割草机出击!", 0xFFFFE066, 17f);
            }
            if (z.x <= GardenData.LOSE_X && !sandbox) { triggerGameOver(false); return; }
            if (z.x <= GardenData.LOSE_X && sandbox) z.x = GardenData.SPAWN_X;
        }
    }

    private void updateMowers(float dt) {
        for (Mower m : mowers) {
            if (m == null || m.state != 1) continue;
            m.x += 540f * dt;
            if (rng.nextFloat() < dt * 32f) spawnDust(m.x - 24f, m.y + 2f, 2, 0xFF76B848);
            for (GardenRigRenderer.Zombie z : zombies) {
                if (!z.dying && z.row == m.row && Math.abs(z.x - m.x) < 42f) {
                    z.armorHp = 0f; killZombie(z, false); shake = Math.max(shake, 4f);
                }
            }
            if (m.x > GardenData.WORLD_W + 80f) m.state = 2;
        }
    }

    private void collectSun(SunToken s) {
        s.collecting = true;
        audio.gSun();
        haptics.tap();
        sun += s.val;
        addText(s.x, s.y - 14f, "+" + s.val, s.ice ? 0xFF7BE6FF : 0xFFFFE658, 16f);
    }

    private void updateSuns(float dt) {
        for (int i = suns.size() - 1; i >= 0; i--) {
            SunToken s = suns.get(i);
            if (s.collecting) {
                s.x += (88f - s.x) * Math.min(1f, dt * 11f);
                s.y += (32f - s.y) * Math.min(1f, dt * 11f);
                s.scale = Math.max(0.25f, s.scale - dt * 1.4f);
                if (Math.hypot(s.x - 88f, s.y - 32f) < 24f) suns.remove(i);
                continue;
            }
            if (s.arc) {
                s.vy += 380f * dt; s.x += s.vx * dt; s.y += s.vy * dt;
                if (s.y >= s.targetY && s.vy > 0f) { s.y = s.targetY; s.vx *= 0.4f; s.vy = 0f; s.arc = false; }
            } else if (s.y < s.targetY) s.y = Math.min(s.targetY, s.y + s.vy * dt);
            s.life -= dt;
            if (s.life < 1.2f) collectSun(s);
        }
    }

    private void launchDebris(String sprite, float x, float y, float groundY, float scale, float vx, float vy) {
        GardenRigRenderer.Debris d = new GardenRigRenderer.Debris();
        d.sprite = sprite; d.x = x; d.y = y; d.groundY = groundY; d.scale = scale;
        d.vx = vx + (rng.nextFloat() * 44f - 22f); d.vy = vy + (rng.nextFloat() * 30f - 15f);
        d.vrot = (rng.nextBoolean() ? 1f : -1f) * (5.5f + rng.nextFloat() * 5.0f); d.life = 2.3f;
        debris.add(d);
    }

    private void updateDebris(float dt) {
        for (int i = debris.size() - 1; i >= 0; i--) {
            GardenRigRenderer.Debris d = debris.get(i);
            d.vy += 760f * dt; d.x += d.vx * dt; d.y += d.vy * dt; d.rot += d.vrot * dt;
            if (d.y >= d.groundY && d.vy > 0f) {
                d.y = d.groundY;
                if (d.bounces < 2 && Math.abs(d.vy) > 65f) {
                    d.vy = -d.vy * 0.42f; d.vx *= 0.62f; d.vrot *= 0.58f; d.bounces++;
                    spawnDust(d.x, d.groundY + 2f, 3, 0xFF968868);
                } else { d.vy = 0f; d.vx *= 0.85f; d.vrot = 0f; }
            }
            d.life -= dt;
            if (d.life < 0.7f) d.alpha = Math.max(0f, d.life / 0.7f);
            if (d.life <= 0f) debris.remove(i);
        }
    }

    private void updateEffects(float dt) {
        for (int i = bolts.size() - 1; i >= 0; i--) { bolts.get(i).life -= dt; if (bolts.get(i).life <= 0f) bolts.remove(i); }
        for (int i = flames.size() - 1; i >= 0; i--) { flames.get(i).life -= dt; if (flames.get(i).life <= 0f) flames.remove(i); }
        for (int i = particles.size() - 1; i >= 0; i--) {
            Particle pt = particles.get(i);
            pt.x += pt.vx * dt; pt.y += pt.vy * dt;
            if (pt.kind == 0) pt.vy += 380f * dt;
            else if (pt.kind == 2) { pt.vx *= 0.94f; pt.r += dt * 7f; }
            pt.life -= dt; if (pt.life <= 0f) particles.remove(i);
        }
        for (int i = rings.size() - 1; i >= 0; i--) {
            Ring r = rings.get(i); r.life -= dt;
            r.r = r.maxR * (0.2f + 0.8f * (float) Math.sqrt(Math.max(0f, 1f - r.life / r.maxLife)));
            if (r.life <= 0f) rings.remove(i);
        }
        for (int i = texts.size() - 1; i >= 0; i--) {
            FloatText tx = texts.get(i); tx.y += tx.vy * dt; tx.vy *= 0.95f; tx.life -= dt;
            if (tx.life <= 0f) texts.remove(i);
        }
    }

    private void spawnChips(float x, float y, int color, int count) {
        for (int i = 0; i < count; i++) {
            float a = rng.nextFloat() * 6.283f, sp = 55f + rng.nextFloat() * 110f;
            Particle pt = new Particle();
            pt.x = x; pt.y = y; pt.vx = (float) Math.cos(a) * sp; pt.vy = (float) Math.sin(a) * sp - 65f;
            pt.r = 2.5f + rng.nextFloat() * 2.8f; pt.life = 0.45f + rng.nextFloat() * 0.2f; pt.maxLife = 0.65f;
            pt.color = color; pt.kind = 0; particles.add(pt);
        }
    }

    private void spawnSparks(float x, float y, int c1, int c2, int count) {
        for (int i = 0; i < count; i++) {
            float a = rng.nextFloat() * 6.283f, sp = 95f + rng.nextFloat() * 185f;
            Particle pt = new Particle();
            pt.x = x; pt.y = y; pt.vx = (float) Math.cos(a) * sp; pt.vy = (float) Math.sin(a) * sp - 45f;
            pt.r = 2.2f + rng.nextFloat() * 2.2f; pt.life = 0.28f + rng.nextFloat() * 0.16f; pt.maxLife = 0.44f;
            pt.color = (i % 2 == 0) ? c1 : c2; pt.kind = 1; particles.add(pt);
        }
    }

    private void spawnDust(float x, float y, int count, int color) {
        for (int i = 0; i < count; i++) {
            Particle pt = new Particle();
            pt.x = x + rng.nextFloat() * 18f - 9f; pt.y = y + rng.nextFloat() * 8f - 4f;
            pt.vx = (rng.nextFloat() - 0.5f) * 40f; pt.vy = -14f - rng.nextFloat() * 32f;
            pt.r = 4f + rng.nextFloat() * 4.5f; pt.life = 0.45f + rng.nextFloat() * 0.25f; pt.maxLife = 0.7f;
            pt.color = color; pt.kind = 2; particles.add(pt);
        }
    }

    private void addRing(float x, float y, float r, float maxR, float dur, int color) {
        Ring rg = new Ring(); rg.x = x; rg.y = y; rg.r = r; rg.maxR = maxR; rg.life = dur; rg.maxLife = dur; rg.color = color;
        rings.add(rg);
    }

    private void addText(float x, float y, String text, int color, float size) {
        FloatText t = new FloatText(); t.x = x; t.y = y; t.vy = -38f; t.text = text; t.color = color; t.size = size; t.life = 1.15f; t.maxLife = 1.15f;
        texts.add(t);
    }

    private void placePlant(int row, int col, String type, boolean isHybrid) {
        GardenData.PlantDef def = GardenData.PLANTS.get(type);
        if (def == null) return;
        GardenRigRenderer.Plant pl = new GardenRigRenderer.Plant();
        pl.type = type; pl.row = row; pl.col = col;
        pl.x = GardenData.cellCenterX(col); pl.y = GardenData.cellCenterY(row);
        pl.hp = def.hp; pl.maxHp = def.hp; pl.phase = rng.nextFloat() * 6.283f;
        pl.fireCd = (def.fireInterval > 0f || def.breathInterval > 0f) ? 0.5f + rng.nextFloat() * 0.35f : 0f;
        pl.sunCd = def.firstSun > 0f ? def.firstSun : def.sunInterval;
        pl.auraCd = def.auraInterval > 0f ? def.auraInterval : 4f;
        pl.fuseTimer = def.fuse;
        grid[row][col] = pl;

        if (isHybrid) {
            audio.gHybrid(); haptics.heavy(); shake = Math.max(shake, 5.5f);
            addRing(pl.x, pl.y - 26f, 10f, 76f, 0.55f, 0xFFFFE46B);
            addRing(pl.x, pl.y - 26f, 6f, 54f, 0.40f, def.badgeColor);
            spawnSparks(pl.x, pl.y - 26f, 0xFFFFF6B0, def.badgeColor, 18);
            addText(pl.x, pl.y - 76f, "✦ 奇植融合 · " + def.name + "!", 0xFFFFE46B, 18f);
        } else {
            audio.land(); haptics.tap(); spawnDust(pl.x, pl.y + 2f, 8, 0xFF8C7250);
        }
    }

    private void spawnZombie(String type, int row, float xPos) {
        GardenData.ZombieDef def = GardenData.ZOMBIES.get(type);
        if (def == null) return;
        float sc = level != null && level.endless ? (1f + Math.max(0, endlessWave - 3) * 0.08f) : 1f;
        GardenRigRenderer.Zombie z = new GardenRigRenderer.Zombie();
        z.uid = nextZombieUid++; z.type = type; z.row = row;
        z.x = xPos + rng.nextFloat() * 20f - 10f; z.y = GardenData.cellCenterY(row) + 4f;
        z.hp = Math.round(def.hp * sc); z.maxHp = z.hp;
        z.armorHp = Math.round(def.armorHp * sc); z.maxArmorHp = z.armorHp;
        z.walkPhase = rng.nextFloat() * 6.283f; z.clockAngle = rng.nextFloat() * 6.283f;
        zombies.add(z);
    }

    private void checkWinLoss() {
        if (sandbox || level.endless) return;
        if (waveIdx >= level.waves.length && zombies.isEmpty() && ambushes.isEmpty()) triggerGameOver(true);
    }

    private void triggerGameOver(boolean won) {
        gameOver = true;
        if (won) {
            audio.win(); haptics.heavy();
            prefs.setGardenCleared(level.id);
            prefs.updateBest("garden", score);
            StringBuilder sb = new StringBuilder();
            sb.append("击退丧尸 ").append(kills).append(" 位 · 得分 ").append(score).append(" 分");
            if ("endless".equals(level.unlockReward)) {
                sb.append("\n\n✦ 通关全部战役！已解锁「无尽奇园 · 赐福试炼」模式！");
            } else if (level.unlockReward != null && GardenData.PLANTS.containsKey(level.unlockReward)) {
                GardenData.PlantDef rp = GardenData.PLANTS.get(level.unlockReward);
                sb.append("\n\n✦ 解锁新奇植：【").append(rp.name).append("】（").append(rp.style).append("）\n").append(rp.desc);
            }
            int nextId = Math.min(7, level.id + 1);
            openModal(level.unlockReward != null ? "启" : "胜", level.name + " · 守卫成功！", sb.toString(),
                Arrays.asList(
                    new ModalAction(level.id < 6 ? "携新奇植进入下一关" : "开启无尽赐福试炼", UiUtil.BAMBOO, () -> startLevel(nextId)),
                    new ModalAction("再玩本关", UiUtil.INDIGO, () -> startLevel(level.id))
                ));
        } else {
            audio.hurt(); haptics.heavy();
            String extra = level.endless ? "\n无尽最高记录：第 " + prefs.getGardenEndlessBest() + " 波"
                : "\n提示：善用前排承伤 + 减速控场 + 针对性破甲！";
            openModal("破", "防线被突破了！", "本局击退 " + kills + " 位敌人，得分 " + score + "。" + extra,
                Collections.singletonList(new ModalAction("重整防线", UiUtil.CINNABAR, () -> startLevel(level.id))));
        }
    }

    private void openEndlessBlessingModal() {
        paused = true;
        List<GardenData.BlessingDef> pool = new ArrayList<>(Arrays.asList(GardenData.BLESSINGS));
        Collections.shuffle(pool, rng);
        List<GardenData.BlessingDef> picks = pool.subList(0, 3);
        StringBuilder sb = new StringBuilder("已守住无尽第 " + endlessWave + " 波！选择一项「奇园赐福」：\n\n");
        List<ModalAction> acts = new ArrayList<>();
        int[] cols = {UiUtil.BAMBOO, UiUtil.INDIGO, UiUtil.CINNABAR};
        for (int i = 0; i < picks.size(); i++) {
            GardenData.BlessingDef b = picks.get(i);
            sb.append(i + 1).append(". 【").append(b.name).append("】").append(b.desc).append("\n");
            acts.add(new ModalAction(b.name, cols[i], () -> {
                applyBlessing(b.id);
                audio.gHybrid(); haptics.pop();
                addText(GardenData.WORLD_W * 0.5f, 220f, "✦ 获得赐福 · " + b.name + "!", 0xFFFFE46B, 20f);
                paused = false;
            }));
        }
        openModal("福", "无尽第 " + endlessWave + " 波 · 奇园赐福", sb.toString().trim(), acts);
    }

    private void applyBlessing(String id) {
        if ("haste".equals(id)) buffHaste *= 1.14f;
        else if ("power".equals(id)) buffDmg *= 1.15f;
        else if ("discount".equals(id)) buffHybridDiscount += 25;
        else if ("dew_gift".equals(id)) { sun += 200; for (String k : GardenData.CARD_ORDER) cooldowns.put(k, 0f); }
        else if ("frost_ext".equals(id)) buffSlow *= 1.35f;
        else if ("heal_all".equals(id)) {
            for (int r = 0; r < GardenData.ROWS; r++) {
                for (int c = 0; c < GardenData.COLS; c++) if (grid[r][c] != null) grid[r][c].hp = grid[r][c].maxHp;
                if (mowers[r].state == 2) { mowers[r].x = GardenData.MOWER_X; mowers[r].state = 0; }
            }
        }
    }

    private void openRecipesModal() {
        paused = true;
        boolean allOn = prefs.isGardenUnlockAll() || prefs.getGardenCleared() >= 6;
        StringBuilder sb = new StringBuilder("流派定位：古风(经济/盾) · 自然(全屏稳射) · 魔法(控场/近距龙息) · 科技(绕盾/破甲)\n\n");
        for (GardenData.HybridRecipe h : GardenData.HYBRIDS) {
            GardenData.PlantDef pa = GardenData.PLANTS.get(h.a), pb = GardenData.PLANTS.get(h.b), pr = GardenData.PLANTS.get(h.result);
            sb.append("• ").append(pa.shortName).append("+").append(pb.shortName).append(" → ").append(pr.name)
              .append("（补").append(getHybridCost(h)).append("露）\n");
        }
        openModal("合", "奇植杂交与解锁进度", sb.toString().trim(), Arrays.asList(
            new ModalAction(allOn ? "恢复渐进解锁" : "一键全解锁", UiUtil.OCHRE, () -> {
                if (allOn) { prefs.setGardenUnlockAll(false); prefs.resetGardenCleared(); }
                else { prefs.setGardenUnlockAll(true); }
                startLevel(Math.min(getMaxPlayableLevel(), Math.max(1, level.id)));
            }),
            new ModalAction("继续战斗", UiUtil.INDIGO, () -> paused = false)
        ));
    }

    private void openLevelSelectModal() {
        paused = true;
        int maxLv = getMaxPlayableLevel();
        List<ModalAction> acts = new ArrayList<>();
        for (GardenData.LevelDef lv : GardenData.LEVELS) {
            boolean locked = lv.id > maxLv;
            String lbl = locked ? "🔒" + lv.name.substring(0, Math.min(4, lv.name.length())) : lv.name;
            int bg = locked ? 0xFF9A9288 : (lv.endless ? UiUtil.CINNABAR : (lv.id == level.id ? UiUtil.OCHRE : UiUtil.INDIGO));
            final int targetId = lv.id;
            acts.add(new ModalAction(lbl, bg, () -> {
                if (locked) { audio.invalid(); return; }
                startLevel(targetId);
            }));
        }
        acts.add(new ModalAction("关闭", 0xFF6B6056, () -> paused = false));
        openModal("关", "选择战役关卡（已解锁至第 " + maxLv + " 项）",
            "通关 1-1 ~ 2-3 逐关解锁新奇植与无尽模式；也可在「图鉴」里一键全解锁。", acts);
    }

    private void openModal(String seal, String title, String body, List<ModalAction> actions) {
        modalOpen = true; modalSeal = seal; modalTitle = title; modalBody = body;
        modalActions.clear(); modalActions.addAll(actions);
    }

    private int getHybridCost(GardenData.HybridRecipe h) {
        return Math.max(25, h.extraCost - buffHybridDiscount);
    }

    // =========================================================================
    // Rendering Pipeline (Hardware Accelerated Canvas)
    // =========================================================================
    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float dp = Math.min(getResources().getDisplayMetrics().density, h / 350f);

        // Warm Xuan-paper gallery frame background
        c.drawColor(0xFF282018);

        // 1) Render 16:9 World Stage
        c.save();
        c.clipRect(stageRect);
        c.translate(worldOffX, worldOffY);
        c.scale(worldScale, worldScale);
        if (shake > 0.1f) c.translate((rng.nextFloat() * 2f - 1f) * shake, (rng.nextFloat() * 2f - 1f) * shake * 0.7f);

        if (atlas.getLawn() != null) {
            tmpR.set(0f, 0f, GardenData.WORLD_W, GardenData.WORLD_H);
            c.drawBitmap(atlas.getLawn(), null, tmpR, lawnPaint);
        } else {
            c.drawColor(0xFF567C2C);
        }

        boolean storm = !sandbox && level != null && level.id >= 4 && level.id <= 6;
        drawSceneAtmosphereBack(c, storm);
        drawPlacementHighlights(c);
        drawAmbushes(c);

        // Back-to-front row depth sorting
        for (int r = 0; r < GardenData.ROWS; r++) {
            Mower m = mowers[r];
            if (m != null && m.state != 2) {
                atlas.drawPart(c, "mower", m.x, m.y, 0.76f, 0.76f, m.state == 1 ? (float) Math.sin(time * 40f) * 0.04f : 0f, 1f, 0f, 0f);
            }
            for (int col = 0; col < GardenData.COLS; col++) {
                if (grid[r][col] != null) rig.drawPlant(c, atlas, grid[r][col], time);
            }
            for (GardenRigRenderer.Zombie z : zombies) {
                if (z.row == r) rig.drawZombie(c, atlas, z, time, showHpBars);
            }
        }

        for (GardenRigRenderer.Debris d : debris) rig.drawDebris(c, atlas, d);
        drawCombatEffects(c);
        drawSunsAndTexts(c);

        if (skyFlash > 0f) {
            c.drawColor(Color.argb((int) (skyFlash * 225f), 230, 246, 255));
        }
        if (bannerTimer > 0f && !bannerText.isEmpty()) {
            int a = (int) (Math.min(1f, bannerTimer * 2.2f) * 255f);
            float bw = 580f, bh = 54f, bx = (GardenData.WORLD_W - bw) * 0.5f, by = 186f;
            tmpR.set(bx, by, bx + bw, by + bh);
            p.setStyle(Paint.Style.FILL); p.setColor(Color.argb((int) (a * 0.80f), 26, 20, 16));
            c.drawRoundRect(tmpR, 14f, 14f, p);
            p.setStyle(Paint.Style.STROKE); p.setColor(Color.argb(a, 242, 198, 94)); p.setStrokeWidth(3f);
            c.drawRoundRect(tmpR, 14f, 14f, p);
            p.setStyle(Paint.Style.FILL); p.setColor(Color.argb(a, 255, 245, 216));
            p.setTypeface(UiUtil.serifBold()); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(22f);
            c.drawText(bannerText, GardenData.WORLD_W * 0.5f, by + 35f, p);
        }
        c.restore();

        // 2) Render Top Retro Wood & Paper HUD Bar
        drawHud(c, dp);

        // 3) Sandbox quick spawn chips overlaid neatly at top-right of grass stage
        if (sandbox) {
            for (int i = 0; i < 6; i++) {
                UiUtil.drawButton(c, sbSpawnRects[i], "+" + SB_ZOMBIE_SHORT[i], UiUtil.PAPER_CARD, UiUtil.INK,
                    1.6f * dp, 2f * dp, 0f, p, 10.5f * dp);
            }
        }

        // 4) Native Xuan-paper Modal Overlay
        if (modalOpen) drawModal(c, w, h, dp);
    }

    private void drawSceneAtmosphereBack(Canvas c, boolean storm) {
        // 1) Swaying dappled tree-canopy shadows across upper rough lawn (zero-GC)
        float sway = (float) Math.sin(time * 0.75f) * 9f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(storm ? Color.argb(36, 12, 20, 32) : Color.argb(22, 24, 38, 12));
        tmpR.set(270f + sway - 118f, 185f - 34f, 270f + sway + 118f, 185f + 34f); c.drawOval(tmpR, p);
        tmpR.set(560f - sway * 0.7f - 132f, 174f - 30f, 560f - sway * 0.7f + 132f, 174f + 30f); c.drawOval(tmpR, p);
        tmpR.set(895f + sway * 0.85f - 124f, 186f - 32f, 895f + sway * 0.85f + 124f, 186f + 32f); c.drawOval(tmpR, p);
        tmpR.set(340f + sway * 0.5f - 140f, 650f - 26f, 340f + sway * 0.5f + 140f, 650f + 26f); c.drawOval(tmpR, p);

        // 2) Flickering warm porch lantern aura at (88, 156) (zero-GC concentric falloff)
        float flick = 0.88f + 0.12f * (float) (Math.sin(time * 6.4f) * Math.cos(time * 2.7f));
        float baseR = (storm ? 114f : 86f) * flick;
        int baseA = storm ? 42 : 24;
        for (int k = 3; k >= 1; k--) {
            float r = baseR * (k / 3f);
            p.setColor(Color.argb(baseA / k + (k == 1 ? 24 : 0), 255, 212, 108));
            c.drawCircle(88f, 156f, r, p);
        }

        // 3) Chapter 2 (星轨雷庭) overcast dusk-storm grading
        if (storm) {
            p.setColor(Color.argb(56, 18, 30, 52));
            c.drawRect(0f, 0f, GardenData.WORLD_W, GardenData.WORLD_H, p);
        }
    }

    private void drawCornerBrackets(Canvas c, float x0, float y0, float w, float h, int strokeCol, int fillCol, float corner, float lineW) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(fillCol);
        c.drawRect(x0 + 3f, y0 + 3f, x0 + w - 3f, y0 + h - 3f, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.SQUARE);
        p.setStrokeWidth(lineW);
        p.setColor(strokeCol);
        float x1 = x0 + 4f, y1 = y0 + 4f, x2 = x0 + w - 4f, y2 = y0 + h - 4f;
        tmpP.reset();
        tmpP.moveTo(x1, y1 + corner); tmpP.lineTo(x1, y1); tmpP.lineTo(x1 + corner, y1);
        tmpP.moveTo(x2 - corner, y1); tmpP.lineTo(x2, y1); tmpP.lineTo(x2, y1 + corner);
        tmpP.moveTo(x2, y2 - corner); tmpP.lineTo(x2, y2); tmpP.lineTo(x2 - corner, y2);
        tmpP.moveTo(x1 + corner, y2); tmpP.lineTo(x1, y2); tmpP.lineTo(x1, y2 - corner);
        c.drawPath(tmpP, p);
    }

    private void drawPlacementHighlights(Canvas c) {
        if (selectedCard == null) return;
        for (int r = 0; r < GardenData.ROWS; r++) {
            for (int col = 0; col < GardenData.COLS; col++) {
                GardenRigRenderer.Plant ex = grid[r][col];
                if (ex == null) continue;
                GardenData.HybridRecipe hyb = GardenData.findHybrid(ex.type, selectedCard);
                if (hyb != null) {
                    float x0 = GardenData.GRID_X0 + col * GardenData.CELL_W;
                    float y0 = GardenData.GRID_Y0 + r * GardenData.CELL_H;
                    float pulse = 0.55f + 0.45f * (float) Math.sin(time * 7f);
                    drawCornerBrackets(
                        c, x0, y0, GardenData.CELL_W, GardenData.CELL_H,
                        Color.argb((int) ((0.78f + pulse * 0.22f) * 255f), 255, 224, 78),
                        Color.argb((int) ((0.10f + pulse * 0.10f) * 255f), 255, 218, 66),
                        17f, 3.4f
                    );
                    p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(13f);
                    p.setTypeface(UiUtil.sansBold());
                    p.setColor(0xFF2B1C0C);
                    c.drawText("✦可融合(" + getHybridCost(hyb) + ")", x0 + GardenData.CELL_W * 0.5f + 1f, y0 + 19f, p);
                    p.setColor(0xFFFFF7C8);
                    c.drawText("✦可融合(" + getHybridCost(hyb) + ")", x0 + GardenData.CELL_W * 0.5f, y0 + 18f, p);
                }
            }
        }
    }

    private void drawAmbushes(Canvas c) {
        for (Ambush a : ambushes) {
            float prog = 1f - a.timer / a.maxTimer;
            float pulse = 0.5f + 0.5f * (float) Math.sin(time * 24f);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.argb((int) ((0.55f + prog * 0.35f) * 255f), 92, 62, 34));
            tmpR.set(a.x - (26f + prog * 10f), a.y + 2f - (11f + prog * 4f), a.x + (26f + prog * 10f), a.y + 2f + (11f + prog * 4f));
            c.drawOval(tmpR, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3f);
            p.setColor(Color.argb((int) ((0.55f + pulse * 0.45f) * 255f), 236, 62, 42));
            tmpR.inset(-4f - pulse * 5f, -2f - pulse * 2f);
            c.drawOval(tmpR, p);
            p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(18f);
            p.setTypeface(UiUtil.sansBold()); p.setColor(0xFFFFE868);
            c.drawText("⚠ 伏兵!", a.x, a.y - 18f - pulse * 5f, p);
        }
    }

    private void drawCombatEffects(Canvas c) {
        // Dragon breath cones
        for (Flame f : flames) {
            float a = Math.max(0f, f.life / f.maxLife);
            float len = f.range * (0.45f + 0.55f * (1f - a));
            addPaint.setStyle(Paint.Style.FILL);
            addPaint.setShader(new RadialGradient(f.x + len * 0.35f, f.y, Math.max(10f, len),
                new int[]{Color.argb((int) (a * 215), 255, 244, 156), Color.argb((int) (a * 165), 255, 118, 28), 0x00DC2412},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            tmpR.set(f.x - len, f.y - len, f.x + len, f.y + len);
            c.drawArc(tmpR, -24f, 48f, true, addPaint);
            addPaint.setShader(null);
        }
        // Chain lightning arcs
        for (Bolt b : bolts) {
            float a = Math.max(0f, b.life / b.maxLife);
            int alpha = (int) (a * 255f);
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
            for (int pass = 0; pass < 2; pass++) {
                p.setColor(UiUtil.withAlpha(pass == 0 ? b.color : b.core, alpha));
                p.setStrokeWidth(pass == 0 ? 7.5f : 2.6f);
                tmpP.reset();
                for (int k = 0; k < b.count - 1; k++) {
                    float x0 = b.xs[k], y0 = b.ys[k], x1 = b.xs[k + 1], y1 = b.ys[k + 1];
                    tmpP.moveTo(x0, y0);
                    for (int s = 1; s < 5; s++) {
                        float t = s / 5f;
                        tmpP.lineTo(x0 + (x1 - x0) * t + (rng.nextFloat() - 0.5f) * 18f,
                            y0 + (y1 - y0) * t + (rng.nextFloat() - 0.5f) * 24f);
                    }
                    tmpP.lineTo(x1, y1);
                }
                c.drawPath(tmpP, p);
            }
        }
        // Projectiles
        for (Proj pr : projectiles) {
            int tc = "ice".equals(pr.kind) ? 0xFF82E8FF : ("mag".equals(pr.kind) ? 0xFFC68AFF : ("sun".equals(pr.kind) ? 0xFFFFE060 : 0xFF84EA80));
            p.setStyle(Paint.Style.FILL);
            for (int t = 0; t < pr.trailN; t++) {
                p.setColor(UiUtil.withAlpha(tc, (int) (((t + 1f) / Math.max(1, pr.trailN)) * 92f)));
                c.drawCircle(pr.trailX[t] - 3f, pr.trailY[t], 3.8f + t * 1.0f, p);
            }
            float rot = ("ice".equals(pr.kind) || "sun".equals(pr.kind)) ? time * 7f : 0f;
            atlas.drawPart(c, "proj_" + pr.kind, pr.x, pr.y, 0.78f, 0.78f, rot, 1f, 0f, 0f);
        }
        // Rings & particles
        for (Ring r : rings) {
            float a = Math.max(0f, r.life / r.maxLife);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.5f + a * 3.5f);
            p.setColor(UiUtil.withAlpha(r.color, (int) (a * 210f)));
            c.drawCircle(r.x, r.y, r.r, p);
        }
        for (Particle pt : particles) {
            float a = Math.max(0f, pt.life / pt.maxLife);
            int col = UiUtil.withAlpha(pt.color, (int) (a * 255f));
            if (pt.kind == 1) {
                p.setStyle(Paint.Style.STROKE); p.setColor(col); p.setStrokeWidth(pt.r); p.setStrokeCap(Paint.Cap.ROUND);
                c.drawLine(pt.x, pt.y, pt.x - pt.vx * 0.045f, pt.y - pt.vy * 0.045f, p);
            } else {
                p.setStyle(Paint.Style.FILL); p.setColor(col);
                c.drawCircle(pt.x, pt.y, pt.r, p);
            }
        }
        // Ambient weather: Chapter 2 diagonal storm rain vs Chapter 1 morning dandelion pollen
        boolean storm = !sandbox && level != null && level.id >= 4 && level.id <= 6;
        if (storm) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(1.5f);
            p.setColor(Color.argb(78, 196, 226, 255));
            for (int i = 0; i < 42; i++) {
                float seed = i * 197.3f;
                float spanX = GardenData.WORLD_W + 160f;
                float rx = (((seed * 3.1f - time * 240f) % spanX) + spanX) % spanX - 80f;
                float ry = ((seed * 5.7f + time * 620f) % (GardenData.WORLD_H + 120f)) - 60f;
                c.drawLine(rx, ry, rx - 9f, ry + 24f, p);
            }
            p.setStrokeWidth(1.2f);
            for (int i = 0; i < 10; i++) {
                float raw = time * 2.1f + i * 0.37f;
                float cyc = raw - (float) Math.floor(raw);
                int step = (int) Math.floor(raw);
                float sx = 140f + ((i * 113 + step * 67) & 0x7FFFFFFF) % 1020;
                float sy = 170f + ((i * 89 + step * 53) & 0x7FFFFFFF) % 490;
                p.setColor(Color.argb((int) ((1f - cyc) * 110f), 206, 234, 255));
                tmpR.set(sx - (3f + cyc * 9f), sy - (1.4f + cyc * 3.2f), sx + (3f + cyc * 9f), sy + (1.4f + cyc * 3.2f));
                c.drawOval(tmpR, p);
            }
        } else {
            p.setStyle(Paint.Style.FILL);
            for (Mote m : motes) {
                int a = (int) ((0.20f + 0.22f * (0.5f + 0.5f * (float) Math.sin(time * 2.2f + m.phase))) * 255f);
                p.setColor(Color.argb(a, 255, 248, 206));
                c.drawCircle(m.x, m.y, m.r, p);
            }
        }
    }

    private void drawSunsAndTexts(Canvas c) {
        for (SunToken s : suns) {
            float pulse = 1f + (float) Math.sin(time * 6f + s.x) * 0.06f;
            float gr = 36f * s.scale;
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(s.x, s.y, Math.max(6f, gr),
                s.ice ? 0x8C9CF0FF : 0x9EFFEA6E, 0x00FFEA6E, Shader.TileMode.CLAMP));
            c.drawCircle(s.x, s.y, gr, p);
            p.setShader(null);
            atlas.drawPart(c, s.ice ? "sun_ice" : "sun_token", s.x, s.y, s.scale * 0.86f * pulse, s.scale * 0.86f * pulse, time * 0.9f, 1f, 0f, 0f);
        }
        p.setTextAlign(Paint.Align.CENTER); p.setTypeface(UiUtil.sansBold());
        for (FloatText tx : texts) {
            int a = (int) (Math.min(1f, (tx.life / tx.maxLife) * 1.6f) * 255f);
            p.setTextSize(tx.size);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3.5f); p.setColor(Color.argb((int) (a * 0.85f), 32, 22, 16));
            c.drawText(tx.text, tx.x, tx.y, p);
            p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.withAlpha(tx.color, a));
            c.drawText(tx.text, tx.x, tx.y, p);
        }
    }

    private void drawHud(Canvas c, float dp) {
        // Dark walnut wood HUD bar
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, topHudRect.top, 0, topHudRect.bottom, 0xFF5C402C, 0xFF3E291A, Shader.TileMode.CLAMP));
        c.drawRoundRect(topHudRect, 10f * dp, 10f * dp, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE); p.setColor(UiUtil.INK); p.setStrokeWidth(2f * dp);
        c.drawRoundRect(topHudRect, 10f * dp, 10f * dp, p);

        UiUtil.drawButton(c, btnBack, "‹ 大厅", UiUtil.PAPER_CARD, UiUtil.INK, 1.6f * dp, 2f * dp, 0f, p, 10.5f * dp);
        String lvLabel = sandbox ? "展台模式" : (level.endless ? "无尽 W" + endlessWave : level.name.substring(0, Math.min(5, level.name.length())));
        UiUtil.drawButton(c, btnLevel, lvLabel + " ▾", UiUtil.PAPER_WARM, UiUtil.INK, 1.6f * dp, 2f * dp, 0f, p, 9.5f * dp);

        // Sun bank
        UiUtil.drawPaperCard(c, sunBankRect, 8f * dp, 0xFFFFF2C2, UiUtil.INK, 1.8f * dp, 2f * dp, p);
        p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(UiUtil.sansBold());
        p.setColor(0xFF6C4610); p.setTextSize(9f * dp);
        c.drawText("星露", sunBankRect.centerX(), sunBankRect.top + 13f * dp, p);
        p.setColor(0xFF2A1808); p.setTextSize(15f * dp);
        c.drawText(sandbox ? "∞" : String.valueOf(sun), sunBankRect.centerX(), sunBankRect.bottom - 9f * dp, p);

        // 6 Plant Cards with glossy bean-eye miniature icons!
        for (int i = 0; i < GardenData.CARD_ORDER.length; i++) {
            String id = GardenData.CARD_ORDER[i];
            GardenData.PlantDef def = GardenData.PLANTS.get(id);
            RectF r = cardRects[i];
            boolean unlocked = unlockedCards.contains(id);
            boolean sel = unlocked && id.equals(selectedCard);
            float cd = cooldowns.getOrDefault(id, 0f);
            boolean ready = unlocked && (sandbox || (cd <= 0f && (sun >= def.cost || canHybridAny(id))));
            int bg = sel ? 0xFFFFEB9C : (ready ? 0xFFFBF4E4 : 0xFFC7BDA8);
            UiUtil.drawPaperCard(c, r, 8f * dp, bg, sel ? 0xFFB83224 : UiUtil.INK, (sel ? 2.4f : 1.6f) * dp, 2f * dp, p);

            // Mini plant icon
            c.save();
            float icx = r.centerX(), icy = r.top + r.height() * 0.44f;
            float isc = Math.min(r.width() / 68f, r.height() / 68f) * 0.56f;
            drawCardMiniIcon(c, id, icx, icy, isc);
            c.restore();

            p.setStyle(Paint.Style.FILL); p.setTypeface(UiUtil.sansBold());
            p.setTextAlign(Paint.Align.CENTER); p.setColor(UiUtil.INK); p.setTextSize(9.2f * dp);
            c.drawText(def.shortName, r.centerX(), r.bottom - 4f * dp, p);
            p.setTextAlign(Paint.Align.RIGHT); p.setColor(0xFF704408); p.setTextSize(8.8f * dp);
            c.drawText(String.valueOf(def.cost), r.right - 3.5f * dp, r.top + 10.5f * dp, p);

            if (!unlocked) {
                p.setStyle(Paint.Style.FILL); p.setColor(0x9918120E);
                c.drawRoundRect(r, 8f * dp, 8f * dp, p);
                p.setColor(0xFFF6E7C4); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(9.5f * dp);
                c.drawText("待解锁", r.centerX(), r.centerY() + 3f * dp, p);
            } else if (!sandbox && cd > 0f && def.cd > 0f) {
                float pct = Math.min(1f, cd / def.cd);
                p.setStyle(Paint.Style.FILL); p.setColor(0x88181412);
                c.drawRect(r.left + 1.5f * dp, r.top + 1.5f * dp, r.right - 1.5f * dp, r.top + r.height() * pct, p);
            }
        }

        // Shovel
        UiUtil.drawButton(c, shovelRect, shovelMode ? "取消" : "铲除",
            shovelMode ? 0xFFE56A5A : 0xFFDFD4C2, shovelMode ? Color.WHITE : UiUtil.INK, 1.6f * dp, 2f * dp, 0f, p, 10.5f * dp);

        // Right controls
        UiUtil.drawButton(c, btnHp, showHpBars ? "血条·开" : "血条·关",
            showHpBars ? UiUtil.OCHRE_LIGHT : UiUtil.PAPER_CARD, UiUtil.INK, 1.5f * dp, 1.8f * dp, 0f, p, 9.2f * dp);
        UiUtil.drawButton(c, btnShowcase, sandbox ? "回闯关" : "展台",
            UiUtil.OCHRE_LIGHT, UiUtil.INK, 1.5f * dp, 1.8f * dp, 0f, p, 9.2f * dp);
        String spTxt = timeScale < 0.7f ? "0.5×" : (timeScale > 1.2f ? "1.5×" : "1.0×");
        UiUtil.drawButton(c, btnSpeed, spTxt, UiUtil.PAPER_CARD, UiUtil.INK, 1.5f * dp, 1.8f * dp, 0f, p, 9.2f * dp);
        UiUtil.drawButton(c, btnRecipes, "图鉴/解锁", UiUtil.PAPER_CARD, UiUtil.INK, 1.5f * dp, 1.8f * dp, 0f, p, 9.2f * dp);
        UiUtil.drawButton(c, btnRestart, "重开", UiUtil.PAPER_CARD, UiUtil.INK, 1.5f * dp, 1.8f * dp, 0f, p, 9.2f * dp);
    }

    private void drawCardMiniIcon(Canvas c, String id, float cx, float cy, float s) {
        if ("sunflower".equals(id)) {
            atlas.drawPart(c, "p_lantern_pod", cx, cy - 22f * s, s * 0.95f);
            rig.drawCuteBeanEye(c, cx - 7f * s, cy + 4f * s, 4f * s, 5.2f * s, 0f, 0f, 0f, "normal", 0xFF24140A, 0, 0, 1);
            rig.drawCuteBeanEye(c, cx + 7f * s, cy + 4f * s, 4f * s, 5.2f * s, 0f, 0f, 0f, "normal", 0xFF24140A, 0, 0, -1);
        } else if ("peashooter".equals(id)) {
            atlas.drawPart(c, "p_head_jade", cx - 8f * s, cy + 16f * s, s * 0.92f);
            atlas.drawPart(c, "p_mouth_jade", cx + 10f * s, cy + 1f * s, s * 0.88f);
            rig.drawCuteBeanEye(c, cx + 1f * s, cy - 7f * s, 5f * s, 6.5f * s, 0f, 0.3f, 0f, "normal", 0xFF141D12, 0, 0, 1);
        } else if ("wallnut".equals(id)) {
            atlas.drawPart(c, "p_moss_0", cx, cy + 32f * s, s * 0.86f);
            rig.drawCuteBeanEye(c, cx - 7f * s, cy - 4f * s, 4.2f * s, 5.2f * s, 0f, 0f, 0f, "normal", 0xFF1A241E, 0, 0, 1);
            rig.drawCuteBeanEye(c, cx + 7f * s, cy - 4f * s, 4.2f * s, 5.2f * s, 0f, 0f, 0f, "normal", 0xFF1A241E, 0, 0, -1);
        } else if ("snowpea".equals(id)) {
            atlas.drawPart(c, "p_frostbell_crown", cx, cy - 26f * s, s * 0.98f);
            rig.drawCuteBeanEye(c, cx - 6f * s, cy + 4f * s, 4f * s, 5.2f * s, 0f, 0f, 0f, "normal", 0xFF0E2B48, 0, 0, 1);
            rig.drawCuteBeanEye(c, cx + 6f * s, cy + 4f * s, 4f * s, 5.2f * s, 0f, 0f, 0f, "normal", 0xFF0E2B48, 0, 0, -1);
        } else if ("repeater".equals(id)) {
            atlas.drawPart(c, "p_tesla_reed", cx, cy + 32f * s, s * 0.86f);
            rig.drawCuteBeanEye(c, cx - 6f * s, cy + 4f * s, 3.8f * s, 5f * s, 0f, 0f, 0f, "normal", 0xFF0C222A, 0, 0, 1);
            rig.drawCuteBeanEye(c, cx + 6f * s, cy + 4f * s, 3.8f * s, 5f * s, 0f, 0f, 0f, "normal", 0xFF0C222A, 0, 0, -1);
        } else if ("cherry".equals(id)) {
            atlas.drawPart(c, "p_lotus_bomb", cx, cy + 32f * s, s * 0.92f);
            rig.drawCuteBeanEye(c, cx - 7f * s, cy + 3f * s, 4f * s, 5f * s, 0f, 0f, 0f, "normal", 0xFF28080C, 0, 0, 1);
            rig.drawCuteBeanEye(c, cx + 7f * s, cy + 3f * s, 4f * s, 5f * s, 0f, 0f, 0f, "normal", 0xFF28080C, 0, 0, -1);
        }
    }

    private void drawModal(Canvas c, int w, int h, float dp) {
        c.drawColor(0x881A1410);
        float mw = Math.min(w - 40f * dp, 480f * dp);
        float mh = Math.min(h - 32f * dp, 300f * dp);
        modalBox.set((w - mw) * 0.5f, (h - mh) * 0.5f, (w + mw) * 0.5f, (h + mh) * 0.5f);
        UiUtil.drawPaperCard(c, modalBox, 16f * dp, UiUtil.PAPER_CARD, UiUtil.INK, 2.5f * dp, 5f * dp, p);

        UiUtil.drawSeal(c, modalBox.left + 32f * dp, modalBox.top + 30f * dp, 28f * dp, modalSeal, UiUtil.CINNABAR, true, p);
        p.setStyle(Paint.Style.FILL); p.setColor(UiUtil.INK); p.setTypeface(UiUtil.serifBold());
        p.setTextAlign(Paint.Align.LEFT); p.setTextSize(17f * dp);
        c.drawText(modalTitle, modalBox.left + 54f * dp, modalBox.top + 36f * dp, p);

        p.setTypeface(UiUtil.sansBold()); p.setColor(UiUtil.INK_SOFT); p.setTextSize(11.2f * dp);
        String[] lines = modalBody.split("\n");
        float ly = modalBox.top + 62f * dp;
        float lineH = 16.5f * dp;
        for (String ln : lines) {
            if (ly > modalBox.bottom - 88f * dp) break;
            c.drawText(ln, modalBox.left + 18f * dp, ly, p);
            ly += lineH;
        }

        // Layout modal action buttons cleanly (1 or 2 rows)
        int n = modalActions.size();
        int cols = n <= 3 ? n : 4;
        int rows = (n + cols - 1) / cols;
        float btnH = rows > 1 ? 30f * dp : 36f * dp;
        float gap = 8f * dp;
        float areaW = modalBox.width() - 32f * dp;
        float startY = modalBox.bottom - 14f * dp - rows * btnH - (rows - 1) * gap;
        for (int i = 0; i < n; i++) {
            int r = i / cols, col = i % cols;
            int rowCnt = Math.min(cols, n - r * cols);
            float bw = (areaW - gap * (rowCnt - 1)) / rowCnt;
            float bx = modalBox.left + 16f * dp + col * (bw + gap);
            float by = startY + r * (btnH + gap);
            ModalAction act = modalActions.get(i);
            act.rect.set(bx, by, bx + bw, by + btnH);
            UiUtil.drawButton(c, act.rect, act.label, act.bg, UiUtil.PAPER_CARD, 1.8f * dp, 2.5f * dp, 0f, p, (rows > 1 ? 10.5f : 12.2f) * dp);
        }
    }

    private boolean canHybridAny(String cardId) {
        for (int r = 0; r < GardenData.ROWS; r++) {
            for (int c = 0; c < GardenData.COLS; c++) {
                if (grid[r][c] == null) continue;
                GardenData.HybridRecipe h = GardenData.findHybrid(grid[r][c].type, cardId);
                if (h != null && sun >= getHybridCost(h)) return true;
            }
        }
        return false;
    }

    // =========================================================================
    // Touch Handling
    // =========================================================================
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        int act = e.getAction();

        if (modalOpen) {
            if (act == MotionEvent.ACTION_UP) {
                for (ModalAction ma : modalActions) {
                    if (ma.rect.contains(x, y)) {
                        audio.select(); haptics.tap();
                        modalOpen = false;
                        if (ma.fn != null) ma.fn.run();
                        return true;
                    }
                }
            }
            return true;
        }

        // Swipe-collect suns effortlessly on mobile!
        if (act == MotionEvent.ACTION_MOVE && stageRect.contains(x, y)) {
            float wx = (x - worldOffX) / worldScale;
            float wy = (y - worldOffY) / worldScale;
            for (SunToken s : suns) {
                if (!s.collecting && Math.hypot(s.x - wx, s.y - wy) < 46f) collectSun(s);
            }
            return true;
        }

        if (act != MotionEvent.ACTION_DOWN) return true;

        // Top HUD controls
        if (btnBack.contains(x, y)) { audio.select(); haptics.tap(); onExit.run(); return true; }
        if (btnLevel.contains(x, y)) { audio.select(); haptics.tap(); openLevelSelectModal(); return true; }
        if (btnHp.contains(x, y)) {
            showHpBars = !showHpBars; prefs.setGardenHpBarOn(showHpBars);
            audio.select(); haptics.tap(); return true;
        }
        if (btnRecipes.contains(x, y)) { audio.select(); haptics.tap(); openRecipesModal(); return true; }
        if (btnShowcase.contains(x, y)) {
            audio.stamp(); haptics.pop();
            if (sandbox) startLevel(Math.min(getMaxPlayableLevel(), 1));
            else startSandbox();
            return true;
        }
        if (btnSpeed.contains(x, y)) {
            if (timeScale == 1.0f) timeScale = 1.5f;
            else if (timeScale == 1.5f) timeScale = 0.5f;
            else timeScale = 1.0f;
            audio.select(); haptics.tap(); return true;
        }
        if (btnRestart.contains(x, y)) {
            audio.select(); haptics.tap();
            if (sandbox) startSandbox(); else startLevel(level.id);
            return true;
        }
        if (shovelRect.contains(x, y)) {
            shovelMode = !shovelMode; if (shovelMode) selectedCard = null;
            audio.select(); haptics.tap(); return true;
        }

        // 6 Plant cards
        for (int i = 0; i < cardRects.length; i++) {
            if (cardRects[i].contains(x, y)) {
                String id = GardenData.CARD_ORDER[i];
                if (!unlockedCards.contains(id)) {
                    audio.invalid(); haptics.tap();
                    addText(GardenData.WORLD_W * 0.5f, 180f, "通关后续关卡解锁（或点图鉴全解锁）", 0xFFFFE082, 16f);
                    return true;
                }
                if (id.equals(selectedCard)) { selectedCard = null; audio.select(); return true; }
                if (!sandbox && cooldowns.getOrDefault(id, 0f) > 0f) { audio.invalid(); return true; }
                selectedCard = id; shovelMode = false; audio.select(); haptics.tap();
                return true;
            }
        }

        // Sandbox quick-spawn buttons
        if (sandbox) {
            for (int i = 0; i < 6; i++) {
                if (sbSpawnRects[i].contains(x, y)) {
                    spawnZombie(SB_ZOMBIE_IDS[i], rng.nextInt(GardenData.ROWS), GardenData.SPAWN_X - 24f);
                    audio.select(); haptics.tap(); return true;
                }
            }
        }

        // World canvas clicks: Sun collect -> Grid plant/hybrid/shovel
        if (stageRect.contains(x, y)) {
            float wx = (x - worldOffX) / worldScale;
            float wy = (y - worldOffY) / worldScale;
            for (SunToken s : suns) {
                if (!s.collecting && Math.hypot(s.x - wx, s.y - wy) < 52f) { collectSun(s); return true; }
            }
            int col = (int) Math.floor((wx - GardenData.GRID_X0) / GardenData.CELL_W);
            int row = (int) Math.floor((wy - GardenData.GRID_Y0) / GardenData.CELL_H);
            if (row >= 0 && row < GardenData.ROWS && col >= 0 && col < GardenData.COLS) {
                handleCellClick(row, col);
            } else {
                selectedCard = null; shovelMode = false;
            }
        }
        return true;
    }

    private void handleCellClick(int row, int col) {
        GardenRigRenderer.Plant ex = grid[row][col];
        if (shovelMode) {
            if (ex != null) { spawnChips(ex.x, ex.y - 24f, 0xFF6EC848, 10); grid[row][col] = null; audio.popCombo(1); haptics.pop(); }
            shovelMode = false; return;
        }
        if (selectedCard == null) return;
        GardenData.PlantDef def = GardenData.PLANTS.get(selectedCard);
        if (def == null) return;

        if (ex == null) {
            int cost = sandbox ? 0 : def.cost;
            if (sun < cost) { audio.invalid(); addText(GardenData.cellCenterX(col), GardenData.cellCenterY(row) - 44f, "星露不足!", 0xFFE84A3C, 16f); return; }
            sun -= cost;
            if (!sandbox) cooldowns.put(selectedCard, def.cd);
            placePlant(row, col, selectedCard, false);
            selectedCard = null;
            return;
        }
        GardenData.HybridRecipe hyb = GardenData.findHybrid(ex.type, selectedCard);
        if (hyb != null) {
            int cost = sandbox ? 0 : getHybridCost(hyb);
            if (sun < cost) { audio.invalid(); addText(ex.x, ex.y - 52f, "融合需 " + cost + " 星露!", 0xFFF0A524, 16f); return; }
            sun -= cost;
            if (!sandbox) cooldowns.put(selectedCard, def.cd * 0.8f);
            placePlant(row, col, hyb.result, true);
            selectedCard = null;
            return;
        }
        audio.invalid();
    }
}
