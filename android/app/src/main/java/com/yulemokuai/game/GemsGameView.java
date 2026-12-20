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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * 琉璃消消 —— 原生 60/120fps 双模式（点消 + 滑换三消）宝石消除引擎。
 * 特性：火箭/炸弹/彩球合成与双道具组合爆破、冰霜闯关、重力落地回弹、顿帧震屏、碎晶粒子、五声音阶连击音效。
 */
public class GemsGameView extends View implements Choreographer.FrameCallback {
    private static final int N = 7;
    private static final int COLORS = 5;
    private static final int[] GEM_COL = {0xFFC8372D, 0xFFDDA02E, 0xFF3D8A68, 0xFF2C6485, 0xFF7B4B85};
    private static final String[] GEM_NAME = {"朱砂玉", "藤黄珀", "竹青翠", "靛蓝晶", "藕紫梅"};

    private static final int BOOST_NONE = 0;
    private static final int BOOST_ROW = 1;
    private static final int BOOST_COL = 2;
    private static final int BOOST_BOMB = 3;
    private static final int BOOST_ORB = 4;

    private static final int STATE_IDLE = 0;
    private static final int STATE_SWAP = 1;
    private static final int STATE_REVERT = 2;
    private static final int STATE_BURST = 3;
    private static final int STATE_FALL = 4;
    private static final int STATE_OVER = 5;

    private static final class Tile {
        int color;
        int booster;
        int ice; // 0 或 1 冰封
        float drawX, drawY; // 网格浮点坐标
        float vy;
        float scaleX = 1f, scaleY = 1f;
        float squashVel = 0f;
        float flash = 0f;
        boolean dying = false;
        float dieTimer = 0f;
        Tile(int color, float gx, float gy) {
            this.color = color;
            this.drawX = gx;
            this.drawY = gy;
        }
    }

    private static final class Particle {
        float x, y, vx, vy, size, life, maxLife, rot, vrot;
        int color;
        int kind; // 0=碎晶 1=圆烟 2=火花
        Particle(float x, float y, float vx, float vy, float size, float maxLife, int color, int kind, float vrot) {
            this.x = x; this.y = y; this.vx = vx; this.vy = vy; this.size = size;
            this.life = maxLife; this.maxLife = maxLife; this.color = color; this.kind = kind; this.vrot = vrot;
        }
    }

    private static final class BeamFx {
        float x1, y1, x2, y2, life, maxLife, width;
        int color;
        BeamFx(float x1, float y1, float x2, float y2, float width, float maxLife, int color) {
            this.x1 = x1; this.y1 = y1; this.x2 = x2; this.y2 = y2;
            this.width = width; this.life = maxLife; this.maxLife = maxLife; this.color = color;
        }
    }

    private static final class RingFx {
        float x, y, r0, r1, life, maxLife;
        int color;
        RingFx(float x, float y, float r0, float r1, float maxLife, int color) {
            this.x = x; this.y = y; this.r0 = r0; this.r1 = r1;
            this.life = maxLife; this.maxLife = maxLife; this.color = color;
        }
    }

    private static final class FloatText {
        float x, y, vy, life, maxLife, size;
        String text;
        int color;
        FloatText(float x, float y, float vy, float size, float maxLife, String text, int color) {
            this.x = x; this.y = y; this.vy = vy; this.size = size;
            this.life = maxLife; this.maxLife = maxLife; this.text = text; this.color = color;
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
    private final Bitmap[] gemBmps = new Bitmap[COLORS];
    private final Bitmap bmpRow, bmpCol, bmpBomb, bmpOrb, bmpIce;

    private final Tile[][] grid = new Tile[N][N];
    private final List<Particle> particles = new ArrayList<>();
    private final List<BeamFx> beams = new ArrayList<>();
    private final List<RingFx> rings = new ArrayList<>();
    private final List<FloatText> floats = new ArrayList<>();
    private final Set<Integer> previewSet = new HashSet<>();

    private boolean swapMode = false; // false=点消, true=滑换三消
    private boolean stageMode = true; // true=闯关, false=无尽
    private int stage = 1;
    private int score = 0;
    private int movesLeft = 22;
    private int targetColor = 0, targetNeed = 18, targetGot = 0;
    private int iceNeed = 0;
    private int combo = 0;

    private int state = STATE_IDLE;
    private float stateTimer = 0f;
    private float hitstop = 0f;
    private float shakePow = 0f;
    private float time = 0f;

    private int swapAx = -1, swapAy = -1, swapBx = -1, swapBy = -1;
    private int dragStartX = -1, dragStartY = -1;
    private float touchDownX, touchDownY;
    private boolean draggingSwap = false;

    private float boardLeft, boardTop, boardSize, cellSize;
    private float topInset = 0f, bottomInset = 0f;

    private final RectF btnBack = new RectF();
    private final RectF btnReset = new RectF();
    private final RectF btnModeTap = new RectF();
    private final RectF btnModeSwap = new RectF();
    private final RectF btnPlayType = new RectF();
    private final RectF btnSingleTap = new RectF();
    private final RectF modalRect = new RectF();
    private final RectF modalPrimary = new RectF();
    private final RectF modalSecondary = new RectF();

    private boolean overWin = false;
    private String overTitle = "";
    private String overSub = "";
    private String hintMsg = "";
    private int starsEarned = 0;

    private long lastNs = 0L;
    private boolean running = false;
    private int pendingSpawnBoost = BOOST_NONE;
    private int pendingSpawnX = -1, pendingSpawnY = -1, pendingSpawnColor = 0;

    public GemsGameView(Context ctx, GamePrefs prefs, GameAudio audio, GameHaptics haptics, Runnable onBack) {
        super(ctx);
        this.prefs = prefs;
        this.audio = audio;
        this.haptics = haptics;
        this.onBack = onBack;
        this.stage = prefs.getGemStage();

        paperShader = UiUtil.loadPattern(ctx, R.drawable.tex_xuan_paper);
        paperPaint.setShader(paperShader);

        int[] ids = {R.drawable.gem_0, R.drawable.gem_1, R.drawable.gem_2, R.drawable.gem_3, R.drawable.gem_4};
        for (int i = 0; i < COLORS; i++) gemBmps[i] = BitmapFactory.decodeResource(ctx.getResources(), ids[i]);
        bmpRow = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.booster_row);
        bmpCol = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.booster_col);
        bmpBomb = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.booster_bomb);
        bmpOrb = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.booster_orb);
        bmpIce = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.overlay_ice);

        setLayerType(LAYER_TYPE_HARDWARE, null);
        startNewGame(stageMode);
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
        float pad = 16f * dp;
        float topY = Math.max(topInset + 10f * dp, 20f * dp);
        float bh = 36f * dp;
        btnBack.set(pad, topY, pad + 68f * dp, topY + bh);
        btnReset.set(w - pad - 68f * dp, topY, w - pad, topY + bh);

        float tabY = topY + bh + 12f * dp;
        float tabW = 72f * dp;
        btnModeTap.set(pad, tabY, pad + tabW, tabY + 34f * dp);
        btnModeSwap.set(btnModeTap.right + 6f * dp, tabY, btnModeTap.right + 6f * dp + tabW, tabY + 34f * dp);
        btnPlayType.set(w - pad - 76f * dp, tabY, w - pad, tabY + 34f * dp);
        btnSingleTap.set(btnPlayType.left - 8f * dp - 76f * dp, tabY, btnPlayType.left - 8f * dp, tabY + 34f * dp);

        float hudBottom = tabY + 34f * dp + 84f * dp;
        float availH = h - hudBottom - Math.max(bottomInset, 14f * dp) - 70f * dp;
        boardSize = Math.min(w - pad * 2f, availH);
        cellSize = boardSize / N;
        boardLeft = (w - boardSize) / 2f;
        boardTop = hudBottom + Math.max(0f, (availH - boardSize) * 0.35f);

        float mw = Math.min(w - 44f * dp, 330f * dp);
        float mh = 236f * dp;
        modalRect.set((w - mw) / 2f, (h - mh) / 2f, (w + mw) / 2f, (h + mh) / 2f);
        modalPrimary.set(modalRect.left + 22f * dp, modalRect.bottom - 60f * dp, modalRect.centerX() - 6f * dp, modalRect.bottom - 20f * dp);
        modalSecondary.set(modalRect.centerX() + 6f * dp, modalRect.bottom - 60f * dp, modalRect.right - 22f * dp, modalRect.bottom - 20f * dp);
    }

    private void startNewGame(boolean isStage) {
        stageMode = isStage;
        score = 0;
        combo = 0;
        previewSet.clear();
        particles.clear();
        beams.clear();
        rings.clear();
        floats.clear();
        pendingSpawnBoost = BOOST_NONE;
        state = STATE_IDLE;
        overWin = false;
        starsEarned = 0;

        if (stageMode) {
            movesLeft = 20 + Math.min(8, stage / 2);
            targetColor = (stage - 1) % COLORS;
            targetNeed = 16 + stage * 4;
            targetGot = 0;
            iceNeed = 0;
        } else {
            movesLeft = 25;
            targetNeed = 0;
            targetGot = 0;
            iceNeed = 0;
        }

        // 生成棋盘（换位三消避免初始直接三连，点消确保至少有可消片）
        for (int y = 0; y < N; y++) {
            for (int x = 0; x < N; x++) {
                int c = rng.nextInt(COLORS);
                if (swapMode) {
                    int tries = 0;
                    while (tries++ < 15 && ((x >= 2 && grid[y][x - 1].color == c && grid[y][x - 2].color == c)
                        || (y >= 2 && grid[y - 1][x].color == c && grid[y - 2][x].color == c))) {
                        c = rng.nextInt(COLORS);
                    }
                }
                Tile t = new Tile(c, x, y - 1.2f - (N - y) * 0.14f);
                t.vy = 2f;
                grid[y][x] = t;
            }
        }
        // 闯关模式布设冰霜封层
        if (stageMode) {
            int iceCount = Math.min(12, 3 + stage);
            int placed = 0, guard = 0;
            while (placed < iceCount && guard++ < 80) {
                int ix = 1 + rng.nextInt(N - 2);
                int iy = 1 + rng.nextInt(N - 2);
                if (grid[iy][ix].ice == 0) {
                    grid[iy][ix].ice = 1;
                    placed++;
                }
            }
            iceNeed = countIce();
        }
        ensurePlayable();
        state = STATE_FALL;
        hintMsg = swapMode ? "滑动交换相邻玉石，凑 3/4/5 触发连锁与道具" : (prefs.isGemSingleTap() ? "点一片同色玉石直接引爆，5 颗以上合成道具" : "先点选预览得分与道具，再点一次引爆");
    }

    private int countIce() {
        int s = 0;
        for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) if (grid[y][x] != null && grid[y][x].ice > 0) s++;
        return s;
    }

    private boolean isValid(int x, int y) { return x >= 0 && x < N && y >= 0 && y < N; }
    private int key(int x, int y) { return y * N + x; }

    private Set<Integer> findGroup(int sx, int sy) {
        Set<Integer> res = new HashSet<>();
        if (!isValid(sx, sy) || grid[sy][sx] == null || grid[sy][sx].dying) return res;
        int col = grid[sy][sx].color;
        if (grid[sy][sx].booster == BOOST_ORB) {
            res.add(key(sx, sy));
            return res;
        }
        ArrayDeque<Integer> q = new ArrayDeque<>();
        q.add(key(sx, sy));
        res.add(key(sx, sy));
        int[] dx = {1, -1, 0, 0}, dy = {0, 0, 1, -1};
        while (!q.isEmpty()) {
            int cur = q.poll();
            int cx = cur % N, cy = cur / N;
            for (int d = 0; d < 4; d++) {
                int nx = cx + dx[d], ny = cy + dy[d];
                if (!isValid(nx, ny) || grid[ny][nx] == null || grid[ny][nx].dying) continue;
                int nk = key(nx, ny);
                if (!res.contains(nk) && grid[ny][nx].booster != BOOST_ORB && grid[ny][nx].color == col) {
                    res.add(nk);
                    q.add(nk);
                }
            }
        }
        return res;
    }

    private List<Set<Integer>> findSwapMatches() {
        List<Set<Integer>> runs = new ArrayList<>();
        // 横向
        for (int y = 0; y < N; y++) {
            int x = 0;
            while (x < N) {
                Tile t = grid[y][x];
                if (t == null || t.dying || t.booster == BOOST_ORB) { x++; continue; }
                int c = t.color, end = x + 1;
                while (end < N && grid[y][end] != null && !grid[y][end].dying && grid[y][end].booster != BOOST_ORB && grid[y][end].color == c) end++;
                if (end - x >= 3) {
                    Set<Integer> s = new HashSet<>();
                    for (int k = x; k < end; k++) s.add(key(k, y));
                    runs.add(s);
                }
                x = end;
            }
        }
        // 纵向
        for (int x = 0; x < N; x++) {
            int y = 0;
            while (y < N) {
                Tile t = grid[y][x];
                if (t == null || t.dying || t.booster == BOOST_ORB) { y++; continue; }
                int c = t.color, end = y + 1;
                while (end < N && grid[end][x] != null && !grid[end][x].dying && grid[end][x].booster != BOOST_ORB && grid[end][x].color == c) end++;
                if (end - y >= 3) {
                    Set<Integer> s = new HashSet<>();
                    for (int k = y; k < end; k++) s.add(key(x, k));
                    runs.add(s);
                }
                y = end;
            }
        }
        return runs;
    }

    private boolean hasPlayableMove() {
        if (!swapMode) {
            for (int y = 0; y < N; y++) {
                for (int x = 0; x < N; x++) {
                    Tile t = grid[y][x];
                    if (t == null) continue;
                    if (t.booster != BOOST_NONE) return true;
                    if (findGroup(x, y).size() >= 2) return true;
                }
            }
            return false;
        }
        for (int y = 0; y < N; y++) {
            for (int x = 0; x < N; x++) {
                Tile a = grid[y][x];
                if (a == null) continue;
                int[][] dirs = {{1, 0}, {0, 1}};
                for (int[] d : dirs) {
                    int nx = x + d[0], ny = y + d[1];
                    if (!isValid(nx, ny) || grid[ny][nx] == null) continue;
                    Tile b = grid[ny][nx];
                    if (a.booster == BOOST_ORB || b.booster == BOOST_ORB || (a.booster != BOOST_NONE && b.booster != BOOST_NONE)) {
                        return true;
                    }
                    grid[y][x] = b; grid[ny][nx] = a;
                    boolean ok = !findSwapMatches().isEmpty();
                    grid[y][x] = a; grid[ny][nx] = b;
                    if (ok) return true;
                }
            }
        }
        return false;
    }

    private void ensurePlayable() {
        if (hasPlayableMove()) return;
        for (int tries = 0; tries < 25; tries++) {
            for (int y = 0; y < N; y++) {
                for (int x = 0; x < N; x++) {
                    if (grid[y][x] != null && grid[y][x].booster == BOOST_NONE) {
                        grid[y][x].color = rng.nextInt(COLORS);
                        grid[y][x].scaleX = 0.6f;
                        grid[y][x].scaleY = 0.6f;
                    }
                }
            }
            if (hasPlayableMove() && (!swapMode || findSwapMatches().isEmpty())) {
                floats.add(new FloatText(boardLeft + boardSize / 2f, boardTop + boardSize / 2f, -35f, 22f * dp(), 0.9f, "重洗棋局", UiUtil.INDIGO));
                return;
            }
        }
        // 保底造一对
        if (grid[0][0] != null && grid[0][1] != null) grid[0][1].color = grid[0][0].color;
    }

    private float dp() { return getResources().getDisplayMetrics().density; }
    private float cellCx(int gx) { return boardLeft + (gx + 0.5f) * cellSize; }
    private float cellCy(int gy) { return boardTop + (gy + 0.5f) * cellSize; }

    private void spawnShardBurst(int gx, int gy, int color, int count, float speedMul) {
        float cx = cellCx(gx), cy = cellCy(gy);
        for (int i = 0; i < count; i++) {
            double ang = rng.nextDouble() * Math.PI * 2.0;
            float sp = (70f + rng.nextFloat() * 190f) * dp() * speedMul;
            float sz = (3.5f + rng.nextFloat() * 6.5f) * dp();
            float life = 0.34f + rng.nextFloat() * 0.28f;
            int col = i % 4 == 0 ? 0xFFFAF5EB : color;
            particles.add(new Particle(cx, cy, (float) Math.cos(ang) * sp, (float) Math.sin(ang) * sp - 45f * dp(),
                sz, life, col, i % 3 == 0 ? 1 : 0, (rng.nextFloat() - 0.5f) * 14f));
        }
    }

    /** 扩展道具连锁范围并触发激光/震屏/音画特效 */
    private Set<Integer> expandBoosters(Set<Integer> initial) {
        Set<Integer> out = new HashSet<>(initial);
        ArrayDeque<Integer> q = new ArrayDeque<>(initial);
        Set<Integer> fired = new HashSet<>();
        while (!q.isEmpty()) {
            int k = q.poll();
            if (fired.contains(k)) continue;
            int x = k % N, y = k / N;
            Tile t = grid[y][x];
            if (t == null || t.booster == BOOST_NONE) continue;
            fired.add(k);
            if (t.booster == BOOST_ROW) {
                audio.rocket();
                haptics.heavy();
                shakePow = Math.max(shakePow, 7f * dp());
                beams.add(new BeamFx(boardLeft, cellCy(y), boardLeft + boardSize, cellCy(y), cellSize * 0.58f, 0.28f, UiUtil.CINNABAR));
                for (int nx = 0; nx < N; nx++) {
                    int nk = key(nx, y);
                    if (out.add(nk)) q.add(nk);
                }
            } else if (t.booster == BOOST_COL) {
                audio.rocket();
                haptics.heavy();
                shakePow = Math.max(shakePow, 7f * dp());
                beams.add(new BeamFx(cellCx(x), boardTop, cellCx(x), boardTop + boardSize, cellSize * 0.58f, 0.28f, UiUtil.CINNABAR));
                for (int ny = 0; ny < N; ny++) {
                    int nk = key(x, ny);
                    if (out.add(nk)) q.add(nk);
                }
            } else if (t.booster == BOOST_BOMB) {
                audio.bomb();
                haptics.stamp();
                hitstop = Math.max(hitstop, 0.045f);
                shakePow = Math.max(shakePow, 12f * dp());
                rings.add(new RingFx(cellCx(x), cellCy(y), cellSize * 0.2f, cellSize * 2.15f, 0.36f, UiUtil.OCHRE));
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = x + dx, ny = y + dy;
                        if (isValid(nx, ny)) {
                            int nk = key(nx, ny);
                            if (out.add(nk)) q.add(nk);
                        }
                    }
                }
            } else if (t.booster == BOOST_ORB) {
                int targetCol = findMostCommonColor();
                audio.orb();
                haptics.stamp();
                hitstop = Math.max(hitstop, 0.055f);
                shakePow = Math.max(shakePow, 13f * dp());
                for (int ny = 0; ny < N; ny++) {
                    for (int nx = 0; nx < N; nx++) {
                        if (grid[ny][nx] != null && grid[ny][nx].color == targetCol) {
                            beams.add(new BeamFx(cellCx(x), cellCy(y), cellCx(nx), cellCy(ny), 5f * dp(), 0.34f, GEM_COL[targetCol]));
                            int nk = key(nx, ny);
                            if (out.add(nk)) q.add(nk);
                        }
                    }
                }
            }
        }
        return out;
    }

    private int findMostCommonColor() {
        int[] cnt = new int[COLORS];
        for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) if (grid[y][x] != null && !grid[y][x].dying) cnt[grid[y][x].color]++;
        int best = 0;
        for (int i = 1; i < COLORS; i++) if (cnt[i] > cnt[best]) best = i;
        return best;
    }

    private void triggerBurst(Set<Integer> rawCells, int spawnBoost, int sx, int sy, int sColor, boolean spendMove) {
        if (spendMove && movesLeft > 0) movesLeft--;
        Set<Integer> all = expandBoosters(rawCells);
        pendingSpawnBoost = spawnBoost;
        pendingSpawnX = sx;
        pendingSpawnY = sy;
        pendingSpawnColor = sColor;

        int count = all.size();
        int gained = swapMode
            ? Math.round(count * 12f * (1f + combo * 0.45f))
            : Math.round(count * count * 10f * (count >= 7 ? 1.4f : 1f));
        score += gained;
        prefs.updateBest(swapMode ? "gems_swap" : "gems_tap", score);

        if (count >= 6 || spawnBoost != BOOST_NONE) {
            hitstop = Math.max(hitstop, 0.036f);
            shakePow = Math.max(shakePow, Math.min(11f * dp(), (2.5f + count * 0.65f) * dp()));
            haptics.heavy();
        } else {
            haptics.pop();
        }
        audio.popCombo(combo);

        float sumX = 0f, sumY = 0f;
        int nPos = 0;
        for (int k : all) {
            int x = k % N, y = k / N;
            Tile t = grid[y][x];
            if (t == null) continue;
            t.dying = true;
            t.dieTimer = 0f;
            t.flash = 1f;
            sumX += cellCx(x);
            sumY += cellCy(y);
            nPos++;
            if (stageMode && t.color == targetColor) targetGot++;
            if (t.ice > 0) {
                t.ice = 0;
                iceNeed = Math.max(0, iceNeed - 1);
                spawnShardBurst(x, y, 0xFFD9F1FA, 7, 1.1f);
            }
            spawnShardBurst(x, y, GEM_COL[t.color], count >= 7 ? 6 : 9, count >= 7 ? 1.18f : 0.95f);
            rings.add(new RingFx(cellCx(x), cellCy(y), cellSize * 0.14f, cellSize * 0.68f, 0.24f, GEM_COL[t.color]));
        }
        if (nPos > 0) {
            float fx = sumX / nPos, fy = sumY / nPos;
            floats.add(new FloatText(fx, fy - 6f * dp(), -56f * dp(), (count >= 6 ? 25f : 20f) * dp(), 0.78f,
                "+" + gained, count >= 6 ? UiUtil.CINNABAR : UiUtil.INK));
            if (combo >= 1) {
                floats.add(new FloatText(fx, fy - 34f * dp(), -40f * dp(), 18f * dp(), 0.85f,
                    "连消 ×" + (combo + 1), UiUtil.OCHRE));
            } else if (count >= 8) {
                floats.add(new FloatText(fx, fy - 34f * dp(), -40f * dp(), 20f * dp(), 0.95f, "妙绝!", UiUtil.CINNABAR));
            } else if (count >= 5) {
                floats.add(new FloatText(fx, fy - 34f * dp(), -40f * dp(), 18f * dp(), 0.85f, "好手!", UiUtil.BAMBOO));
            }
        }
        combo++;
        previewSet.clear();
        state = STATE_BURST;
        stateTimer = 0.20f;
    }

    private void tryDualBoosterSwap(int ax, int ay, int bx, int by) {
        Tile a = grid[ay][ax], b = grid[by][bx];
        if (a == null || b == null) return;
        boolean comboDone = false;
        Set<Integer> blast = new HashSet<>();

        if (a.booster == BOOST_ORB && b.booster == BOOST_ORB) {
            for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) blast.add(key(x, y));
            audio.orb(); audio.bomb();
            floats.add(new FloatText(boardLeft + boardSize / 2f, boardTop + boardSize / 2f, -35f * dp(), 28f * dp(), 1.0f, "万象清屏!", UiUtil.CINNABAR));
            comboDone = true;
        } else if (a.booster == BOOST_ORB || b.booster == BOOST_ORB) {
            Tile orb = a.booster == BOOST_ORB ? a : b;
            Tile other = a.booster == BOOST_ORB ? b : a;
            int col = other.color;
            blast.add(key(ax, ay));
            blast.add(key(bx, by));
            for (int y = 0; y < N; y++) {
                for (int x = 0; x < N; x++) {
                    Tile t = grid[y][x];
                    if (t != null && t.color == col) {
                        if (other.booster == BOOST_ROW || other.booster == BOOST_COL) {
                            t.booster = rng.nextBoolean() ? BOOST_ROW : BOOST_COL;
                        } else if (other.booster == BOOST_BOMB) {
                            t.booster = BOOST_BOMB;
                        }
                        beams.add(new BeamFx(cellCx(orb == a ? ax : bx), cellCy(orb == a ? ay : by), cellCx(x), cellCy(y), 5f * dp(), 0.36f, GEM_COL[col]));
                        blast.add(key(x, y));
                    }
                }
            }
            audio.orb();
            comboDone = true;
        } else if (a.booster != BOOST_NONE && b.booster != BOOST_NONE) {
            if ((a.booster == BOOST_ROW || a.booster == BOOST_COL) && (b.booster == BOOST_ROW || b.booster == BOOST_COL)) {
                for (int k = 0; k < N; k++) { blast.add(key(k, by)); blast.add(key(bx, k)); }
                beams.add(new BeamFx(boardLeft, cellCy(by), boardLeft + boardSize, cellCy(by), cellSize * 0.7f, 0.32f, UiUtil.CINNABAR));
                beams.add(new BeamFx(cellCx(bx), boardTop, cellCx(bx), boardTop + boardSize, cellSize * 0.7f, 0.32f, UiUtil.CINNABAR));
                audio.rocket();
                comboDone = true;
            } else if (a.booster == BOOST_BOMB && b.booster == BOOST_BOMB) {
                for (int dy = -2; dy <= 2; dy++) for (int dx = -2; dx <= 2; dx++) if (isValid(bx + dx, by + dy)) blast.add(key(bx + dx, by + dy));
                rings.add(new RingFx(cellCx(bx), cellCy(by), cellSize * 0.3f, cellSize * 3.1f, 0.42f, UiUtil.CINNABAR));
                audio.bomb();
                comboDone = true;
            } else {
                // 火箭+炸弹：三行三列十字巨清
                for (int d = -1; d <= 1; d++) {
                    if (by + d >= 0 && by + d < N) {
                        beams.add(new BeamFx(boardLeft, cellCy(by + d), boardLeft + boardSize, cellCy(by + d), cellSize * 0.56f, 0.32f, UiUtil.OCHRE));
                        for (int x = 0; x < N; x++) blast.add(key(x, by + d));
                    }
                    if (bx + d >= 0 && bx + d < N) {
                        beams.add(new BeamFx(cellCx(bx + d), boardTop, cellCx(bx + d), boardTop + boardSize, cellSize * 0.56f, 0.32f, UiUtil.OCHRE));
                        for (int y = 0; y < N; y++) blast.add(key(bx + d, y));
                    }
                }
                audio.rocket(); audio.bomb();
                comboDone = true;
            }
        }
        if (comboDone) {
            triggerBurst(blast, BOOST_NONE, -1, -1, 0, true);
        }
    }

    private void finishBurstAndFall() {
        for (int y = 0; y < N; y++) {
            for (int x = 0; x < N; x++) {
                Tile t = grid[y][x];
                if (t != null && t.dying) {
                    if (pendingSpawnBoost != BOOST_NONE && x == pendingSpawnX && y == pendingSpawnY) {
                        Tile nb = new Tile(pendingSpawnColor, x, y);
                        nb.booster = pendingSpawnBoost;
                        nb.scaleX = 1.45f;
                        nb.scaleY = 1.45f;
                        nb.flash = 0.8f;
                        grid[y][x] = nb;
                    } else {
                        grid[y][x] = null;
                    }
                }
            }
        }
        pendingSpawnBoost = BOOST_NONE;

        // 重力下落 + 补新玉石
        for (int x = 0; x < N; x++) {
            int writeY = N - 1;
            for (int y = N - 1; y >= 0; y--) {
                if (grid[y][x] != null) {
                    if (writeY != y) {
                        Tile t = grid[y][x];
                        grid[writeY][x] = t;
                        grid[y][x] = null;
                        t.vy = 1.2f;
                    }
                    writeY--;
                }
            }
            int spawnIdx = 0;
            for (int y = writeY; y >= 0; y--) {
                Tile nt = new Tile(rng.nextInt(COLORS), x, -1f - spawnIdx * 0.92f);
                nt.vy = 2.4f;
                grid[y][x] = nt;
                spawnIdx++;
            }
        }
        state = STATE_FALL;
    }

    private void checkAfterFall() {
        if (swapMode) {
            List<Set<Integer>> runs = findSwapMatches();
            if (!runs.isEmpty()) {
                Set<Integer> merged = new HashSet<>();
                int spBoost = BOOST_NONE, sx = -1, sy = -1, scol = 0;
                for (Set<Integer> run : runs) {
                    merged.addAll(run);
                    int any = run.iterator().next();
                    int ax = any % N, ay = any / N;
                    if (run.size() >= 5 && spBoost != BOOST_ORB) {
                        spBoost = BOOST_ORB; sx = ax; sy = ay; scol = grid[ay][ax].color;
                    } else if (run.size() == 4 && spBoost == BOOST_NONE) {
                        spBoost = rng.nextBoolean() ? BOOST_ROW : BOOST_COL; sx = ax; sy = ay; scol = grid[ay][ax].color;
                    }
                }
                if (runs.size() >= 2 && spBoost == BOOST_NONE) {
                    int any = runs.get(0).iterator().next();
                    sx = any % N; sy = any / N; scol = grid[sy][sx].color;
                    spBoost = BOOST_BOMB;
                }
                triggerBurst(merged, spBoost, sx, sy, scol, false);
                return;
            }
        }

        // 检查胜负
        boolean stageCleared = stageMode && targetGot >= targetNeed && iceNeed <= 0;
        if (stageCleared) {
            int bonus = movesLeft * 120;
            score += bonus;
            prefs.updateBest(swapMode ? "gems_swap" : "gems_tap", score);
            starsEarned = movesLeft >= 8 ? 3 : (movesLeft >= 3 ? 2 : 1);
            prefs.setStageStars(stage, starsEarned);
            prefs.unlockGemStage(stage + 1);
            audio.win();
            haptics.stamp();
            overWin = true;
            overTitle = "第 " + stage + " 关通关";
            overSub = "总分 " + score + "（余步奖励 +" + bonus + "）";
            state = STATE_OVER;
            return;
        }
        if (movesLeft <= 0) {
            prefs.updateBest(swapMode ? "gems_swap" : "gems_tap", score);
            overWin = !stageMode;
            overTitle = stageMode ? "步数用尽" : "本局结算";
            overSub = "得分 " + score + " · 最高 " + prefs.getBest(swapMode ? "gems_swap" : "gems_tap");
            if (stageMode) audio.invalid(); else audio.win();
            state = STATE_OVER;
            return;
        }
        combo = 0;
        ensurePlayable();
        state = STATE_IDLE;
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

        // 震屏衰减
        if (shakePow > 0f) shakePow = Math.max(0f, shakePow - rawDt * 42f * dp());

        // 顿帧处理（短暂停格强化爆破力量感）
        float dt = rawDt;
        if (hitstop > 0f) {
            hitstop = Math.max(0f, hitstop - rawDt);
            dt = 0f;
        }

        // 更新粒子、光束、波纹、飘字
        for (int i = particles.size() - 1; i >= 0; i--) {
            Particle pt = particles.get(i);
            pt.life -= rawDt;
            if (pt.life <= 0f) { particles.remove(i); continue; }
            pt.vy += 460f * dp() * rawDt;
            pt.x += pt.vx * rawDt;
            pt.y += pt.vy * rawDt;
            pt.rot += pt.vrot * rawDt;
        }
        for (int i = beams.size() - 1; i >= 0; i--) {
            BeamFx b = beams.get(i);
            b.life -= rawDt;
            if (b.life <= 0f) beams.remove(i);
        }
        for (int i = rings.size() - 1; i >= 0; i--) {
            RingFx r = rings.get(i);
            r.life -= rawDt;
            if (r.life <= 0f) rings.remove(i);
        }
        for (int i = floats.size() - 1; i >= 0; i--) {
            FloatText ft = floats.get(i);
            ft.life -= rawDt;
            if (ft.life <= 0f) { floats.remove(i); continue; }
            ft.y += ft.vy * rawDt;
            ft.vy *= 0.94f;
        }

        if (dt > 0f) updateBoard(dt);

        invalidate();
        Choreographer.getInstance().postFrameCallback(this);
    }

    private void updateBoard(float dt) {
        // 缩放弹性回弹与闪白消散
        for (int y = 0; y < N; y++) {
            for (int x = 0; x < N; x++) {
                Tile t = grid[y][x];
                if (t == null) continue;
                t.flash = Math.max(0f, t.flash - dt * 5f);
                if (!t.dying) {
                    t.scaleX += (1f - t.scaleX) * Math.min(1f, dt * 15f);
                    t.scaleY += (1f - t.scaleY) * Math.min(1f, dt * 15f);
                }
            }
        }

        if (state == STATE_SWAP || state == STATE_REVERT) {
            stateTimer -= dt;
            float dur = state == STATE_SWAP ? 0.14f : 0.16f;
            float t = UiUtil.easeOutCubic(1f - Math.max(0f, stateTimer) / dur);
            Tile a = grid[swapAy][swapAx], b = grid[swapBy][swapBx];
            if (a != null && b != null) {
                if (state == STATE_SWAP) {
                    a.drawX = swapAx + (swapBx - swapAx) * t;
                    a.drawY = swapAy + (swapBy - swapAy) * t;
                    b.drawX = swapBx + (swapAx - swapBx) * t;
                    b.drawY = swapBy + (swapAy - swapBy) * t;
                } else {
                    a.drawX = swapBx + (swapAx - swapBx) * t;
                    a.drawY = swapBy + (swapAy - swapBy) * t;
                    b.drawX = swapAx + (swapBx - swapAx) * t;
                    b.drawY = swapAy + (swapBy - swapAy) * t;
                }
            }
            if (stateTimer <= 0f) {
                if (state == STATE_SWAP) {
                    // 实际交换
                    grid[swapAy][swapAx] = b;
                    grid[swapBy][swapBx] = a;
                    if (b != null) { b.drawX = swapAx; b.drawY = swapAy; }
                    if (a != null) { a.drawX = swapBx; a.drawY = swapBy; }

                    // 检查双道具/彩球交换
                    boolean isDual = a != null && b != null && (a.booster == BOOST_ORB || b.booster == BOOST_ORB || (a.booster != BOOST_NONE && b.booster != BOOST_NONE));
                    if (isDual) {
                        combo = 0;
                        tryDualBoosterSwap(swapAx, swapAy, swapBx, swapBy);
                        return;
                    }
                    List<Set<Integer>> runs = findSwapMatches();
                    if (!runs.isEmpty()) {
                        Set<Integer> merged = new HashSet<>();
                        int spBoost = BOOST_NONE, sx = swapBx, sy = swapBy, scol = grid[swapBy][swapBx] != null ? grid[swapBy][swapBx].color : 0;
                        for (Set<Integer> run : runs) {
                            merged.addAll(run);
                            if (run.size() >= 5) spBoost = BOOST_ORB;
                            else if (run.size() == 4 && spBoost == BOOST_NONE) spBoost = Math.abs(swapBx - swapAx) > 0 ? BOOST_COL : BOOST_ROW;
                        }
                        if (runs.size() >= 2 && spBoost == BOOST_NONE) spBoost = BOOST_BOMB;
                        if (merged.contains(key(swapBx, swapBy))) { sx = swapBx; sy = swapBy; }
                        else { int any = merged.iterator().next(); sx = any % N; sy = any / N; }
                        if (grid[sy][sx] != null) scol = grid[sy][sx].color;
                        combo = 0;
                        triggerBurst(merged, spBoost, sx, sy, scol, true);
                    } else {
                        // 弹回
                        audio.invalid();
                        haptics.invalid();
                        state = STATE_REVERT;
                        stateTimer = 0.16f;
                    }
                } else {
                    if (a != null) { a.drawX = swapAx; a.drawY = swapAy; }
                    if (b != null) { b.drawX = swapBx; b.drawY = swapBy; }
                    state = STATE_IDLE;
                }
            }
        } else if (state == STATE_BURST) {
            stateTimer -= dt;
            for (int y = 0; y < N; y++) {
                for (int x = 0; x < N; x++) {
                    Tile t = grid[y][x];
                    if (t != null && t.dying) {
                        t.dieTimer += dt;
                        float p0 = UiUtil.clamp01(t.dieTimer / 0.20f);
                        float sc = p0 < 0.35f ? 1f + p0 * 0.7f : Math.max(0f, 1.24f * (1f - (p0 - 0.35f) / 0.65f));
                        t.scaleX = sc;
                        t.scaleY = sc;
                    }
                }
            }
            if (stateTimer <= 0f) {
                finishBurstAndFall();
            }
        } else if (state == STATE_FALL) {
            boolean anyMoving = false;
            boolean landedNow = false;
            for (int y = 0; y < N; y++) {
                for (int x = 0; x < N; x++) {
                    Tile t = grid[y][x];
                    if (t == null) continue;
                    t.drawX += (x - t.drawX) * Math.min(1f, dt * 18f);
                    if (t.drawY < y - 0.01f) {
                        t.vy = Math.min(24f, t.vy + 34f * dt);
                        t.drawY += t.vy * dt;
                        if (t.drawY >= y) {
                            t.drawY = y;
                            float impact = Math.min(1f, t.vy / 15f);
                            t.scaleX = 1f + 0.22f * impact;
                            t.scaleY = 1f - 0.20f * impact;
                            t.vy = 0f;
                            landedNow = true;
                        } else {
                            anyMoving = true;
                        }
                    } else {
                        t.drawY = y;
                    }
                }
            }
            if (landedNow) audio.land();
            if (!anyMoving) checkAfterFall();
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        float dp = dp();
        int w = getWidth(), h = getHeight();
        c.drawRect(0, 0, w, h, paperPaint);

        // 震屏偏移
        float sx = 0f, sy = 0f;
        if (shakePow > 0.2f) {
            sx = (rng.nextFloat() * 2f - 1f) * shakePow;
            sy = (rng.nextFloat() * 2f - 1f) * shakePow;
        }
        c.save();
        c.translate(sx, sy);

        // 顶部栏
        UiUtil.drawButton(c, btnBack, "‹ 大厅", UiUtil.PAPER_CARD, UiUtil.INK, 2f * dp, 2.5f * dp, 0f, p, 13f * dp);
        UiUtil.drawButton(c, btnReset, "重开", UiUtil.PAPER_CARD, UiUtil.INK, 2f * dp, 2.5f * dp, 0f, p, 13f * dp);
        p.setStyle(Paint.Style.FILL);
        p.setColor(UiUtil.INK);
        p.setTypeface(UiUtil.serifBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(21f * dp);
        c.drawText("琉璃消消", w / 2f, btnBack.centerY() + 7f * dp, p);

        // 模式切换条
        UiUtil.drawButton(c, btnModeTap, "点消", !swapMode ? UiUtil.CINNABAR : UiUtil.PAPER_WARM, !swapMode ? UiUtil.PAPER_CARD : UiUtil.INK_SOFT, 1.8f * dp, 2f * dp, !swapMode ? 0.3f : 0f, p, 13f * dp);
        UiUtil.drawButton(c, btnModeSwap, "滑换", swapMode ? UiUtil.INDIGO : UiUtil.PAPER_WARM, swapMode ? UiUtil.PAPER_CARD : UiUtil.INK_SOFT, 1.8f * dp, 2f * dp, swapMode ? 0.3f : 0f, p, 13f * dp);
        if (!swapMode) {
            boolean single = prefs.isGemSingleTap();
            UiUtil.drawButton(c, btnSingleTap, single ? "单击直消" : "二次确认", UiUtil.PAPER_CARD, UiUtil.INK_SOFT, 1.5f * dp, 1.8f * dp, 0f, p, 11f * dp);
        }
        UiUtil.drawButton(c, btnPlayType, stageMode ? "第" + stage + "关" : "无尽", UiUtil.OCHRE_LIGHT, UiUtil.INK, 1.8f * dp, 2f * dp, 0f, p, 12f * dp);

        // 战绩仪表条
        RectF hud = new RectF(16f * dp, btnModeTap.bottom + 12f * dp, w - 16f * dp, btnModeTap.bottom + 72f * dp);
        UiUtil.drawPaperCard(c, hud, 14f * dp, UiUtil.PAPER_CARD, UiUtil.INK, 2.2f * dp, 3.5f * dp, p);
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(UiUtil.sansBold());
        p.setTextAlign(Paint.Align.LEFT);
        p.setColor(UiUtil.INK_MUTED);
        p.setTextSize(11f * dp);
        c.drawText("得分", hud.left + 16f * dp, hud.top + 22f * dp, p);
        p.setColor(UiUtil.INK);
        p.setTypeface(UiUtil.serifBold());
        p.setTextSize(22f * dp);
        c.drawText(String.valueOf(score), hud.left + 16f * dp, hud.bottom - 13f * dp, p);

        // 中央步数（<=5 心跳泛红！）
        boolean lowMoves = movesLeft <= 5 && state != STATE_OVER;
        float pulse = lowMoves ? (1f + 0.08f * (float) Math.sin(time * 9f)) : 1f;
        c.save();
        c.translate(hud.centerX(), hud.centerY());
        c.scale(pulse, pulse);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(UiUtil.sansBold());
        p.setColor(lowMoves ? UiUtil.CINNABAR : UiUtil.INK_MUTED);
        p.setTextSize(11f * dp);
        c.drawText("剩余步数", 0, -9f * dp, p);
        p.setTypeface(UiUtil.serifBold());
        p.setColor(lowMoves ? UiUtil.CINNABAR : UiUtil.INDIGO);
        p.setTextSize(25f * dp);
        c.drawText(String.valueOf(movesLeft), 0, 18f * dp, p);
        c.restore();

        // 右侧目标
        p.setTextAlign(Paint.Align.RIGHT);
        if (stageMode) {
            p.setTypeface(UiUtil.sansBold());
            p.setColor(UiUtil.INK_MUTED);
            p.setTextSize(11f * dp);
            c.drawText(GEM_NAME[targetColor] + (iceNeed > 0 ? " · 冰" : ""), hud.right - 16f * dp, hud.top + 22f * dp, p);
            p.setColor(targetGot >= targetNeed ? UiUtil.BAMBOO : GEM_COL[targetColor]);
            p.setTypeface(UiUtil.serifBold());
            p.setTextSize(18f * dp);
            String tgt = Math.min(targetGot, targetNeed) + "/" + targetNeed + (iceNeed > 0 ? "  ❄" + iceNeed : "");
            c.drawText(tgt, hud.right - 16f * dp, hud.bottom - 14f * dp, p);
        } else {
            p.setTypeface(UiUtil.sansBold());
            p.setColor(UiUtil.INK_MUTED);
            p.setTextSize(11f * dp);
            c.drawText("历史最高", hud.right - 16f * dp, hud.top + 22f * dp, p);
            p.setColor(UiUtil.OCHRE);
            p.setTypeface(UiUtil.serifBold());
            p.setTextSize(20f * dp);
            c.drawText(String.valueOf(prefs.getBest(swapMode ? "gems_swap" : "gems_tap")), hud.right - 16f * dp, hud.bottom - 14f * dp, p);
        }

        // 棋盘托盘
        RectF tray = new RectF(boardLeft - 8f * dp, boardTop - 8f * dp, boardLeft + boardSize + 8f * dp, boardTop + boardSize + 8f * dp);
        int borderCol = lowMoves ? UiUtil.mixColor(UiUtil.INK, UiUtil.CINNABAR, 0.5f + 0.5f * (float) Math.sin(time * 7f)) : UiUtil.INK;
        UiUtil.drawPaperCard(c, tray, 18f * dp, UiUtil.WOOD_DARK, borderCol, (lowMoves ? 3.4f : 2.6f) * dp, 5f * dp, p);

        // 格子底衬
        for (int y = 0; y < N; y++) {
            for (int x = 0; x < N; x++) {
                float lx = boardLeft + x * cellSize + 2f * dp;
                float ly = boardTop + y * cellSize + 2f * dp;
                RectF cr = new RectF(lx, ly, lx + cellSize - 4f * dp, ly + cellSize - 4f * dp);
                boolean inPrev = previewSet.contains(key(x, y));
                p.setStyle(Paint.Style.FILL);
                p.setColor(inPrev ? 0xFFF2E2B6 : ((x + y) % 2 == 0 ? 0xFFEDE3CE : 0xFFE3D7BE));
                c.drawRoundRect(cr, 9f * dp, 9f * dp, p);
                if (inPrev) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(2.4f * dp);
                    p.setColor(UiUtil.CINNABAR);
                    c.drawRoundRect(cr, 9f * dp, 9f * dp, p);
                }
            }
        }

        // 裁剪到棋盘内绘制玉石与冰层
        c.save();
        Path boardClip = new Path();
        boardClip.addRoundRect(boardLeft - 2f * dp, boardTop - 2f * dp, boardLeft + boardSize + 2f * dp, boardTop + boardSize + 2f * dp, 12f * dp, 12f * dp, Path.Direction.CW);
        c.clipPath(boardClip);
        for (int y = 0; y < N; y++) {
            for (int x = 0; x < N; x++) {
                Tile t = grid[y][x];
                if (t == null) continue;
                float cx = boardLeft + (t.drawX + 0.5f) * cellSize;
                float cy = boardTop + (t.drawY + 0.5f) * cellSize;
                boolean inPrev = previewSet.contains(key(x, y));
                float prevPulse = inPrev ? (1.06f + 0.05f * (float) Math.sin(time * 9f)) : 1f;
                c.save();
                c.translate(cx, cy);
                c.scale(t.scaleX * prevPulse, t.scaleY * prevPulse);
                float half = cellSize * 0.45f;
                RectF dst = new RectF(-half, -half, half, half);
                if (t.booster == BOOST_ORB) {
                    c.drawBitmap(bmpOrb, null, dst, p);
                } else {
                    c.drawBitmap(gemBmps[t.color], null, dst, p);
                    if (t.booster == BOOST_ROW) c.drawBitmap(bmpRow, null, dst, p);
                    else if (t.booster == BOOST_COL) c.drawBitmap(bmpCol, null, dst, p);
                    else if (t.booster == BOOST_BOMB) c.drawBitmap(bmpBomb, null, dst, p);
                }
                if (t.ice > 0) {
                    c.drawBitmap(bmpIce, null, new RectF(-cellSize * 0.49f, -cellSize * 0.49f, cellSize * 0.49f, cellSize * 0.49f), p);
                }
                if (t.flash > 0.05f) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(UiUtil.withAlpha(0xFFFFFCF2, (int) (t.flash * 210)));
                    c.drawCircle(0, 0, cellSize * 0.42f, p);
                }
                c.restore();
            }
        }
        c.restore();

        // 光束、冲击波、碎晶粒子、飘字
        for (BeamFx b : beams) {
            float a = UiUtil.clamp01(b.life / b.maxLife);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(b.width * a);
            p.setColor(UiUtil.withAlpha(b.color, (int) (210 * a)));
            c.drawLine(b.x1, b.y1, b.x2, b.y2, p);
            p.setStrokeWidth(b.width * 0.35f * a);
            p.setColor(UiUtil.withAlpha(0xFFFAF5EB, (int) (240 * a)));
            c.drawLine(b.x1, b.y1, b.x2, b.y2, p);
        }
        for (RingFx r : rings) {
            float t0 = 1f - UiUtil.clamp01(r.life / r.maxLife);
            float rad = r.r0 + (r.r1 - r.r0) * UiUtil.easeOutCubic(t0);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth((1f - t0) * 5f * dp);
            p.setColor(UiUtil.withAlpha(r.color, (int) ((1f - t0) * 210)));
            c.drawCircle(r.x, r.y, rad, p);
        }
        for (Particle pt : particles) {
            float a = UiUtil.clamp01(pt.life / pt.maxLife);
            c.save();
            c.translate(pt.x, pt.y);
            c.rotate((float) Math.toDegrees(pt.rot));
            p.setStyle(Paint.Style.FILL);
            p.setColor(UiUtil.withAlpha(pt.color, (int) (255 * a)));
            if (pt.kind == 1) {
                c.drawCircle(0, 0, pt.size * 0.65f * a, p);
            } else {
                float s = pt.size * a;
                c.drawRect(-s, -s * 0.7f, s, s * 0.7f, p);
            }
            c.restore();
        }
        for (FloatText ft : floats) {
            float t0 = 1f - UiUtil.clamp01(ft.life / ft.maxLife);
            float sc = t0 < 0.2f ? 0.6f + t0 * 2.6f : 1.12f - (t0 - 0.2f) * 0.25f;
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(UiUtil.serifBold());
            p.setTextSize(ft.size * sc);
            p.setColor(UiUtil.withAlpha(0xFFFAF5EB, (int) (230 * (1f - t0))));
            c.drawText(ft.text, ft.x + 1.5f * dp, ft.y + 1.5f * dp, p);
            p.setColor(UiUtil.withAlpha(ft.color, (int) (255 * (1f - t0))));
            c.drawText(ft.text, ft.x, ft.y, p);
        }

        // 点消预览浮标
        if (!swapMode && previewSet.size() >= 2 && state == STATE_IDLE) {
            int n = previewSet.size();
            int pts = Math.round(n * n * 10f * (n >= 7 ? 1.4f : 1f));
            String tip = "已选 " + n + " 颗 · 再点引爆 +" + pts + (n >= 9 ? " · 合彩球" : (n >= 7 ? " · 合炸弹" : (n >= 5 ? " · 合火箭" : "")));
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(UiUtil.sansBold());
            p.setColor(UiUtil.CINNABAR);
            p.setTextSize(13.5f * dp);
            c.drawText(tip, w / 2f, boardTop + boardSize + 32f * dp, p);
        } else {
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(UiUtil.sansBold());
            p.setColor(UiUtil.INK_MUTED);
            p.setTextSize(12.5f * dp);
            c.drawText(hintMsg, w / 2f, boardTop + boardSize + 32f * dp, p);
        }

        c.restore();

        // 结算弹层
        if (state == STATE_OVER) {
            c.drawColor(0x70201B18);
            UiUtil.drawPaperCard(c, modalRect, 20f * dp, UiUtil.PAPER_CARD, UiUtil.INK, 2.8f * dp, 6f * dp, p);
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(UiUtil.serifBold());
            p.setColor(overWin ? UiUtil.CINNABAR : UiUtil.INK);
            p.setTextSize(24f * dp);
            c.drawText(overTitle, modalRect.centerX(), modalRect.top + 52f * dp, p);

            if (stageMode && overWin) {
                String stars = "";
                for (int i = 0; i < 3; i++) stars += (i < starsEarned ? "★ " : "☆ ");
                p.setColor(UiUtil.OCHRE);
                p.setTextSize(28f * dp);
                c.drawText(stars.trim(), modalRect.centerX(), modalRect.top + 96f * dp, p);
            }
            p.setTypeface(UiUtil.sansBold());
            p.setColor(UiUtil.INK_SOFT);
            p.setTextSize(14f * dp);
            c.drawText(overSub, modalRect.centerX(), modalRect.top + (stageMode && overWin ? 136f : 112f) * dp, p);

            String primary = (stageMode && overWin) ? "下一关" : "再来一局";
            UiUtil.drawButton(c, modalPrimary, primary, UiUtil.CINNABAR, UiUtil.PAPER_CARD, 2f * dp, 3f * dp, 0f, p, 14f * dp);
            UiUtil.drawButton(c, modalSecondary, "返回大厅", UiUtil.PAPER_WARM, UiUtil.INK, 2f * dp, 3f * dp, 0f, p, 14f * dp);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        if (state == STATE_OVER) {
            if (e.getAction() == MotionEvent.ACTION_UP) {
                if (modalPrimary.contains(x, y)) {
                    audio.select(); haptics.tap();
                    if (stageMode && overWin) stage++;
                    startNewGame(stageMode);
                } else if (modalSecondary.contains(x, y)) {
                    audio.select(); haptics.tap();
                    onBack.run();
                }
            }
            return true;
        }
        if (e.getAction() == MotionEvent.ACTION_DOWN) {
            if (btnBack.contains(x, y)) { audio.select(); haptics.tap(); onBack.run(); return true; }
            if (btnReset.contains(x, y)) { audio.select(); haptics.tap(); startNewGame(stageMode); return true; }
            if (btnModeTap.contains(x, y) && swapMode) {
                swapMode = false; audio.select(); haptics.tap(); startNewGame(stageMode); return true;
            }
            if (btnModeSwap.contains(x, y) && !swapMode) {
                swapMode = true; audio.select(); haptics.tap(); startNewGame(stageMode); return true;
            }
            if (btnPlayType.contains(x, y)) {
                audio.select(); haptics.tap();
                startNewGame(!stageMode);
                return true;
            }
            if (!swapMode && btnSingleTap.contains(x, y)) {
                prefs.setGemSingleTap(!prefs.isGemSingleTap());
                previewSet.clear();
                audio.select(); haptics.tap();
                hintMsg = prefs.isGemSingleTap() ? "点一片同色玉石直接引爆" : "先点选预览得分，再点一次引爆";
                return true;
            }
            if (state != STATE_IDLE) return true;
            int gx = (int) Math.floor((x - boardLeft) / cellSize);
            int gy = (int) Math.floor((y - boardTop) / cellSize);
            if (!isValid(gx, gy) || grid[gy][gx] == null) { previewSet.clear(); return true; }

            if (swapMode) {
                dragStartX = gx; dragStartY = gy;
                touchDownX = x; touchDownY = y;
                draggingSwap = true;
                haptics.tap();
            } else {
                handlePointClearTap(gx, gy);
            }
            return true;
        } else if (e.getAction() == MotionEvent.ACTION_MOVE && swapMode && draggingSwap && state == STATE_IDLE) {
            float dx = x - touchDownX, dy = y - touchDownY;
            float thresh = cellSize * 0.34f;
            if (Math.max(Math.abs(dx), Math.abs(dy)) >= thresh) {
                int tx = dragStartX, ty = dragStartY;
                if (Math.abs(dx) > Math.abs(dy)) tx += dx > 0 ? 1 : -1;
                else ty += dy > 0 ? 1 : -1;
                draggingSwap = false;
                if (isValid(tx, ty) && grid[ty][tx] != null && grid[dragStartY][dragStartX] != null) {
                    swapAx = dragStartX; swapAy = dragStartY;
                    swapBx = tx; swapBy = ty;
                    audio.select();
                    state = STATE_SWAP;
                    stateTimer = 0.14f;
                }
            }
            return true;
        } else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
            draggingSwap = false;
        }
        return true;
    }

    private void handlePointClearTap(int gx, int gy) {
        Tile t = grid[gy][gx];
        if (t == null) return;
        // 直接点道具即可触发
        if (t.booster != BOOST_NONE) {
            combo = 0;
            Set<Integer> s = new HashSet<>();
            s.add(key(gx, gy));
            triggerBurst(s, BOOST_NONE, -1, -1, 0, true);
            return;
        }
        Set<Integer> g = findGroup(gx, gy);
        if (g.size() < 2) {
            audio.invalid(); haptics.invalid();
            previewSet.clear();
            t.scaleX = 1.22f; t.scaleY = 0.80f;
            hintMsg = "至少选中 2 颗相连的同色玉石";
            return;
        }
        boolean fireNow = prefs.isGemSingleTap() || previewSet.contains(key(gx, gy));
        if (!fireNow) {
            previewSet.clear();
            previewSet.addAll(g);
            audio.select(); haptics.tap();
            for (int k : g) {
                Tile gt = grid[k / N][k % N];
                if (gt != null) { gt.scaleX = 1.16f; gt.scaleY = 0.88f; }
            }
        } else {
            int spBoost = BOOST_NONE;
            if (g.size() >= 9) spBoost = BOOST_ORB;
            else if (g.size() >= 7) spBoost = BOOST_BOMB;
            else if (g.size() >= 5) spBoost = rng.nextBoolean() ? BOOST_ROW : BOOST_COL;
            combo = 0;
            triggerBurst(g, spBoost, gx, gy, t.color, true);
        }
    }
}
