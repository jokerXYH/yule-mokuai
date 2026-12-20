package com.yulemokuai.game;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.InputFilter;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

/**
 * 琉璃消消 —— 原生 60/120fps 双手感（点消 + 滑换三消）× 四玩法（闯关 / 真·无尽 / 1分钟竞速 / 每日1分钟挑战）。
 * 特性：无尽真正不限步数、每日一分钟固定同步棋盘种子、内置宣纸手作排行榜与自定义昵称、
 *       火箭/炸弹/彩球合成与双道具组合爆破、冰霜闯关、重力落地回弹、顿帧震屏、碎晶粒子、五声音阶连击音效。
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

    private static final int MODE_STAGE = 0;
    private static final int MODE_ENDLESS = 1;
    private static final int MODE_SPRINT = 2;
    private static final int MODE_DAILY = 3;
    private static final float TIMED_SECONDS = 60.0f;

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
        int kind; // 0=碎晶 1=圆烟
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
    private Random boardRng = new Random(); // 棋盘生成与掉落专用随机源（每日1分使用确定性种子）
    private final Random fxRng = new Random(); // 粒子/震屏专用，避免干扰每日挑战棋盘序列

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
    private int playMode = MODE_STAGE; // 0=闯关, 1=无尽, 2=1分钟竞速, 3=每日1分钟
    private int stage = 1;
    private int score = 0;
    private int movesLeft = 22;
    private int movesUsed = 0;
    private int targetColor = 0, targetNeed = 18, targetGot = 0;
    private int iceNeed = 0;
    private int combo = 0;
    private int maxCombo = 0;
    private float timeLeft = TIMED_SECONDS;
    private boolean timerStarted = false;
    private boolean timeExpired = false;
    private String dailyDateKey = "";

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

    // 顶部与模式按钮
    private final RectF btnBack = new RectF();
    private final RectF btnRank = new RectF();
    private final RectF btnReset = new RectF();
    private final RectF[] btnModes = {new RectF(), new RectF(), new RectF(), new RectF()};
    private final RectF btnModeTap = new RectF();
    private final RectF btnModeSwap = new RectF();
    private final RectF btnSingleTap = new RectF();
    private final RectF hudRect = new RectF();

    // 结算弹层
    private final RectF modalRect = new RectF();
    private final RectF modalPrimary = new RectF();
    private final RectF modalSecondary = new RectF();
    private final RectF modalClose = new RectF();
    private final RectF modalNameBtn = new RectF();

    // 排行榜弹层
    private boolean showLeaderboard = false;
    private boolean lbDailyTab = true;
    private boolean lbSwapTab = false;
    private List<GamePrefs.RankEntry> lbEntries = new ArrayList<>();
    private final RectF lbRect = new RectF();
    private final RectF lbClose = new RectF();
    private final RectF lbTabDaily = new RectF();
    private final RectF lbTabAll = new RectF();
    private final RectF lbTabTap = new RectF();
    private final RectF lbTabSwap = new RectF();
    private final RectF lbNameBar = new RectF();
    private final RectF lbPlayBtn = new RectF();
    private final RectF lbBackBtn = new RectF();

    // 触摸按压状态：统一在 ACTION_DOWN 记录、ACTION_UP 触发，杜绝弹窗点击穿透闪退
    private int pressedBtn = -1; // 0=back,1=rank,2=reset,3..6=modes,7=tap,8=swap,9=single
    private boolean modalTouchActive = false;
    private boolean lbTouchActive = false;

    private boolean overWin = false;
    private String overTitle = "";
    private String overSub = "";
    private String overBadge = "";
    private String hintMsg = "";
    private int starsEarned = 0;
    private int lastRankAchieved = 0;
    private long lastRecordTs = 0L;
    private boolean lastRecordSwap = false;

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
        startNewGame(MODE_STAGE);
    }

    private boolean isTimedMode() {
        return playMode == MODE_SPRINT || playMode == MODE_DAILY;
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

    private float dp() {
        int w = getWidth();
        float d = getResources().getDisplayMetrics().density;
        return w > 0 ? Math.min(d, w / 340f) : d;
    }

    private void layoutRegions(int w, int h) {
        if (w <= 0 || h <= 0) return;
        float dp = dp();
        float pad = 15f * dp;
        float topY = Math.max(topInset + 8f * dp, 18f * dp);
        float bh = 35f * dp;
        btnBack.set(pad, topY, pad + 66f * dp, topY + bh);
        btnReset.set(w - pad - 56f * dp, topY, w - pad, topY + bh);
        btnRank.set(btnReset.left - 7f * dp - 44f * dp, topY, btnReset.left - 7f * dp, topY + bh);

        // 第一行：四档玩法切换（闯关 / 无尽 / 1分钟 / 每日1分）
        float modeY = topY + bh + 10f * dp;
        float modeGap = 6f * dp;
        float modeW = (w - pad * 2f - modeGap * 3f) / 4f;
        for (int i = 0; i < 4; i++) {
            float mx = pad + i * (modeW + modeGap);
            btnModes[i].set(mx, modeY, mx + modeW, modeY + 32f * dp);
        }

        // 第二行：点消 / 滑换 + 操作偏好
        float subY = modeY + 32f * dp + 8f * dp;
        float subH = 29f * dp;
        btnModeTap.set(pad, subY, pad + 64f * dp, subY + subH);
        btnModeSwap.set(btnModeTap.right + 6f * dp, subY, btnModeTap.right + 70f * dp, subY + subH);
        btnSingleTap.set(w - pad - 82f * dp, subY, w - pad, subY + subH);

        // 仪表卡片
        float hudTop = subY + subH + 10f * dp;
        hudRect.set(pad, hudTop, w - pad, hudTop + 60f * dp);

        // 棋盘区域
        float hudBottom = hudRect.bottom + 12f * dp;
        float availH = h - hudBottom - Math.max(bottomInset, 12f * dp) - 50f * dp;
        boardSize = Math.max(180f * dp, Math.min(w - pad * 2f, availH));
        cellSize = boardSize / N;
        boardLeft = (w - boardSize) / 2f;
        boardTop = hudBottom + Math.max(0f, (availH - boardSize) * 0.36f);

        // 结算弹层
        float mw = Math.min(w - 38f * dp, 336f * dp);
        float mh = 292f * dp;
        modalRect.set((w - mw) / 2f, (h - mh) / 2f, (w + mw) / 2f, (h + mh) / 2f);
        modalClose.set(modalRect.right - 40f * dp, modalRect.top + 10f * dp, modalRect.right - 10f * dp, modalRect.top + 40f * dp);
        modalNameBtn.set(modalRect.left + 26f * dp, modalRect.bottom - 108f * dp, modalRect.right - 26f * dp, modalRect.bottom - 72f * dp);
        modalPrimary.set(modalRect.left + 20f * dp, modalRect.bottom - 58f * dp, modalRect.centerX() - 6f * dp, modalRect.bottom - 18f * dp);
        modalSecondary.set(modalRect.centerX() + 6f * dp, modalRect.bottom - 58f * dp, modalRect.right - 20f * dp, modalRect.bottom - 18f * dp);

        // 排行榜弹层
        float lw = Math.min(w - 28f * dp, 360f * dp);
        float lh = Math.min(h - topInset - bottomInset - 36f * dp, 520f * dp);
        lbRect.set((w - lw) / 2f, (h - lh) / 2f, (w + lw) / 2f, (h + lh) / 2f);
        lbClose.set(lbRect.right - 40f * dp, lbRect.top + 10f * dp, lbRect.right - 10f * dp, lbRect.top + 40f * dp);

        float ltY = lbRect.top + 52f * dp;
        float halfTab = (lw - 32f * dp - 8f * dp) / 2f;
        lbTabDaily.set(lbRect.left + 16f * dp, ltY, lbRect.left + 16f * dp + halfTab, ltY + 32f * dp);
        lbTabAll.set(lbTabDaily.right + 8f * dp, ltY, lbRect.right - 16f * dp, ltY + 32f * dp);

        float stY = ltY + 40f * dp;
        lbTabTap.set(lbRect.left + 16f * dp, stY, lbRect.left + 16f * dp + 62f * dp, stY + 28f * dp);
        lbTabSwap.set(lbTabTap.right + 6f * dp, stY, lbTabTap.right + 68f * dp, stY + 28f * dp);

        // 留名横条（点击整条都能改名，好点醒目）
        float nameY = stY + 36f * dp;
        lbNameBar.set(lbRect.left + 16f * dp, nameY, lbRect.right - 16f * dp, nameY + 32f * dp);

        float lbBtnW = (lw - 42f * dp) / 2f;
        lbPlayBtn.set(lbRect.left + 16f * dp, lbRect.bottom - 52f * dp, lbRect.left + 16f * dp + lbBtnW, lbRect.bottom - 14f * dp);
        lbBackBtn.set(lbPlayBtn.right + 10f * dp, lbRect.bottom - 52f * dp, lbRect.right - 16f * dp, lbRect.bottom - 14f * dp);
    }

    private void startNewGame(int mode) {
        playMode = mode;
        score = 0;
        combo = 0;
        maxCombo = 0;
        movesUsed = 0;
        previewSet.clear();
        particles.clear();
        beams.clear();
        rings.clear();
        floats.clear();
        pendingSpawnBoost = BOOST_NONE;
        state = STATE_IDLE;
        overWin = false;
        starsEarned = 0;
        lastRankAchieved = 0;
        overBadge = "";
        timeLeft = TIMED_SECONDS;
        timerStarted = false;
        timeExpired = false;

        if (playMode == MODE_DAILY) {
            dailyDateKey = GamePrefs.todayDateKey();
            boardRng = new Random(GamePrefs.dailySeed(dailyDateKey, swapMode));
        } else {
            dailyDateKey = "";
            boardRng = new Random();
        }

        if (playMode == MODE_STAGE) {
            movesLeft = 20 + Math.min(8, stage / 2);
            targetColor = (stage - 1) % COLORS;
            targetNeed = 16 + stage * 4;
            targetGot = 0;
            iceNeed = 0;
        } else {
            // 无尽与 1 分钟模式均不限制步数
            movesLeft = -1;
            targetNeed = 0;
            targetGot = 0;
            iceNeed = 0;
        }

        // 生成棋盘（换位三消避免初始直接三连，点消确保至少有可消片）
        for (int y = 0; y < N; y++) {
            for (int x = 0; x < N; x++) {
                int c = boardRng.nextInt(COLORS);
                if (swapMode) {
                    int tries = 0;
                    while (tries++ < 15 && ((x >= 2 && grid[y][x - 1].color == c && grid[y][x - 2].color == c)
                        || (y >= 2 && grid[y - 1][x].color == c && grid[y - 2][x].color == c))) {
                        c = boardRng.nextInt(COLORS);
                    }
                }
                Tile t = new Tile(c, x, y - 1.2f - (N - y) * 0.14f);
                t.vy = 2f;
                grid[y][x] = t;
            }
        }
        // 闯关模式布设冰霜封层
        if (playMode == MODE_STAGE) {
            int iceCount = Math.min(12, 3 + stage);
            int placed = 0, guard = 0;
            while (placed < iceCount && guard++ < 80) {
                int ix = 1 + boardRng.nextInt(N - 2);
                int iy = 1 + boardRng.nextInt(N - 2);
                if (grid[iy][ix].ice == 0) {
                    grid[iy][ix].ice = 1;
                    placed++;
                }
            }
            iceNeed = countIce();
        }
        ensurePlayable();
        state = STATE_FALL;
        hintMsg = defaultHint();
    }

    private String defaultHint() {
        if (playMode == MODE_ENDLESS) {
            return swapMode ? "无尽畅消 · 不限步数，无解自动重洗棋盘" : "无尽畅消 · 不限步数，尽情合火箭炸弹与彩球";
        }
        if (playMode == MODE_DAILY) {
            return "每日一分钟（" + GamePrefs.todayShortLabel() + " 同步盘）· 首步落子即开始计时冲榜";
        }
        if (playMode == MODE_SPRINT) {
            return "1分钟限时竞速 · 首步开始计时，不限步数拼连击";
        }
        return swapMode ? "滑动交换相邻玉石，凑 3/4/5 触发连锁与道具"
            : (prefs.isGemSingleTap() ? "点一片同色玉石直接引爆，5 颗以上合成道具" : "先点选预览得分与道具，再点一次引爆");
    }

    private void openLeaderboard(boolean dailyFirst, boolean swapTab) {
        lbDailyTab = dailyFirst;
        lbSwapTab = swapTab;
        lbTouchActive = false;
        refreshLeaderboard();
        showLeaderboard = true;
        invalidate();
    }

    private void refreshLeaderboard() {
        lbEntries = prefs.getLeaderboard(lbDailyTab, lbSwapTab);
    }

    private void promptEditPlayerName(boolean syncLastRecord) {
        Context ctx = getContext();
        if (ctx == null) return;
        float dp = dp();
        EditText input = new EditText(ctx);
        input.setSingleLine(true);
        input.setText(prefs.getPlayerName());
        input.setSelection(input.getText().length());
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(10)});
        input.setHint("输入你的榜上名字（最多 10 字）");

        FrameLayout wrap = new FrameLayout(ctx);
        int pad = Math.round(20f * dp);
        wrap.setPadding(pad, Math.round(12f * dp), pad, Math.round(4f * dp));
        wrap.addView(input);

        new AlertDialog.Builder(ctx)
            .setTitle(syncLastRecord && lastRecordTs > 0L ? "在排行榜留下你的名字" : "设置排行榜名字")
            .setView(wrap)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存留名", (d, w) -> {
                String name = input.getText().toString();
                if (syncLastRecord && lastRecordTs > 0L) {
                    prefs.renamePlayerAndEntry(name, lastRecordTs, lastRecordSwap);
                } else {
                    prefs.setPlayerName(name);
                }
                refreshLeaderboard();
                invalidate();
            })
            .show();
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
                        grid[y][x].color = boardRng.nextInt(COLORS);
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
        if (grid[0][0] != null && grid[0][1] != null) grid[0][1].color = grid[0][0].color;
    }

    private float cellCx(int gx) { return boardLeft + (gx + 0.5f) * cellSize; }
    private float cellCy(int gy) { return boardTop + (gy + 0.5f) * cellSize; }

    private void spawnShardBurst(int gx, int gy, int color, int count, float speedMul) {
        float cx = cellCx(gx), cy = cellCy(gy);
        for (int i = 0; i < count; i++) {
            double ang = fxRng.nextDouble() * Math.PI * 2.0;
            float sp = (70f + fxRng.nextFloat() * 190f) * dp() * speedMul;
            float sz = (3.5f + fxRng.nextFloat() * 6.5f) * dp();
            float life = 0.34f + fxRng.nextFloat() * 0.28f;
            int col = i % 4 == 0 ? 0xFFFAF5EB : color;
            particles.add(new Particle(cx, cy, (float) Math.cos(ang) * sp, (float) Math.sin(ang) * sp - 45f * dp(),
                sz, life, col, i % 3 == 0 ? 1 : 0, (fxRng.nextFloat() - 0.5f) * 14f));
        }
    }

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
        if (spendMove) {
            movesUsed++;
            if (playMode == MODE_STAGE && movesLeft > 0) movesLeft--;
            if (isTimedMode() && !timerStarted) timerStarted = true;
        }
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
        if (playMode == MODE_ENDLESS) {
            prefs.updateEndlessBest(swapMode, score);
        } else if (playMode == MODE_STAGE) {
            prefs.updateBest(swapMode ? "gems_swap" : "gems_tap", score);
        }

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
            if (playMode == MODE_STAGE && t.color == targetColor) targetGot++;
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
        if (combo > maxCombo) maxCombo = combo;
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
                            t.booster = boardRng.nextBoolean() ? BOOST_ROW : BOOST_COL;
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
                Tile nt = new Tile(boardRng.nextInt(COLORS), x, -1f - spawnIdx * 0.92f);
                nt.vy = 2.4f;
                grid[y][x] = nt;
                spawnIdx++;
            }
        }
        state = STATE_FALL;
    }

    private void finishTimedGame() {
        if (state == STATE_OVER) return;
        boolean isDaily = (playMode == MODE_DAILY);
        GamePrefs.RecordResult rec = prefs.recordTimedScore(isDaily, swapMode, score, maxCombo, movesUsed);
        lastRankAchieved = rec.rank;
        lastRecordTs = rec.timestamp;
        lastRecordSwap = swapMode;
        modalTouchActive = false;
        overWin = true;
        overTitle = isDaily ? "每日一分钟结算" : "一分钟竞速结算";
        String modeLabel = swapMode ? "滑换" : "点消";
        if (lastRankAchieved == 1) {
            overBadge = (isDaily ? "今日" : "历史") + modeLabel + "榜 · 第 1 名！";
        } else if (lastRankAchieved > 0) {
            overBadge = "登上" + (isDaily ? "今日" : "历史") + modeLabel + "榜第 " + lastRankAchieved + " 名";
        } else {
            overBadge = "本局得分 " + score + " · 再冲前十！";
        }
        overSub = "总分 " + score + " · " + movesUsed + " 步 · 最高连消 ×" + Math.max(1, maxCombo);
        audio.win();
        haptics.stamp();
        state = STATE_OVER;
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
                        spBoost = boardRng.nextBoolean() ? BOOST_ROW : BOOST_COL; sx = ax; sy = ay; scol = grid[ay][ax].color;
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

        // 计时模式：若倒计时已归零，等这一轮连锁得分算完立即结算
        if (isTimedMode() && timeExpired) {
            finishTimedGame();
            return;
        }

        // 闯关模式胜负判定（无尽模式永不因步数结束）
        if (playMode == MODE_STAGE) {
            boolean stageCleared = targetGot >= targetNeed && iceNeed <= 0;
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
                overBadge = "";
                overSub = "总分 " + score + "（余步奖励 +" + bonus + "）";
                state = STATE_OVER;
                return;
            }
            if (movesLeft <= 0) {
                prefs.updateBest(swapMode ? "gems_swap" : "gems_tap", score);
                overWin = false;
                overTitle = "步数用尽";
                overBadge = "";
                overSub = "得分 " + score + " · 最高 " + prefs.getBest(swapMode ? "gems_swap" : "gems_tap");
                audio.invalid();
                state = STATE_OVER;
                return;
            }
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

        // 1 分钟倒计时（查看榜单时暂停计时，首步落子后开始）
        if (isTimedMode() && timerStarted && !timeExpired && !showLeaderboard && state != STATE_OVER) {
            timeLeft = Math.max(0f, timeLeft - rawDt);
            if (timeLeft <= 0f) {
                timeExpired = true;
                if (state == STATE_IDLE) {
                    finishTimedGame();
                }
            }
        }

        if (shakePow > 0f) shakePow = Math.max(0f, shakePow - rawDt * 42f * dp());

        float dt = rawDt;
        if (hitstop > 0f) {
            hitstop = Math.max(0f, hitstop - rawDt);
            dt = 0f;
        }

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

        if (dt > 0f && !showLeaderboard) updateBoard(dt);

        invalidate();
        Choreographer.getInstance().postFrameCallback(this);
    }

    private void updateBoard(float dt) {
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
                    grid[swapAy][swapAx] = b;
                    grid[swapBy][swapBx] = a;
                    if (b != null) { b.drawX = swapAx; b.drawY = swapAy; }
                    if (a != null) { a.drawX = swapBx; a.drawY = swapBy; }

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
                        audio.invalid();
                        haptics.invalid();
                        state = STATE_REVERT;
                        stateTimer = 0.16f;
                    }
                } else {
                    if (a != null) { a.drawX = swapAx; a.drawY = swapAy; }
                    if (b != null) { b.drawX = swapBx; b.drawY = swapBy; }
                    state = STATE_IDLE;
                    if (isTimedMode() && timeExpired) finishTimedGame();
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

        float sx = 0f, sy = 0f;
        if (shakePow > 0.2f) {
            sx = (fxRng.nextFloat() * 2f - 1f) * shakePow;
            sy = (fxRng.nextFloat() * 2f - 1f) * shakePow;
        }
        c.save();
        c.translate(sx, sy);

        // 顶部栏：大厅 + 标题 + 榜 + 重开
        UiUtil.drawButton(c, btnBack, "‹ 大厅", UiUtil.PAPER_CARD, UiUtil.INK, 1.9f * dp, 2.4f * dp, pressedBtn == 0 ? 1f : 0f, p, 12.5f * dp);
        UiUtil.drawButton(c, btnRank, "榜", UiUtil.OCHRE_LIGHT, UiUtil.INK, 1.9f * dp, 2.4f * dp, pressedBtn == 1 ? 1f : 0f, p, 13f * dp);
        UiUtil.drawButton(c, btnReset, "重开", UiUtil.PAPER_CARD, UiUtil.INK, 1.9f * dp, 2.4f * dp, pressedBtn == 2 ? 1f : 0f, p, 12.5f * dp);
        p.setStyle(Paint.Style.FILL);
        p.setColor(UiUtil.INK);
        p.setTypeface(UiUtil.serifBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(20f * dp);
        c.drawText("琉璃消消", w / 2f - 10f * dp, btnBack.centerY() + 7f * dp, p);

        // 第一行：四档玩法切换
        String[] modeLabels = {"第" + stage + "关", "无尽", "1分钟", "每日1分"};
        int[] modeColors = {UiUtil.CINNABAR, UiUtil.BAMBOO, UiUtil.INDIGO, UiUtil.OCHRE};
        for (int i = 0; i < 4; i++) {
            boolean active = (playMode == i);
            int bg = active ? modeColors[i] : UiUtil.PAPER_WARM;
            int fg = active ? (i == MODE_DAILY ? UiUtil.INK : UiUtil.PAPER_CARD) : UiUtil.INK_SOFT;
            float pr = pressedBtn == (3 + i) ? 1f : (active ? 0.35f : 0f);
            UiUtil.drawButton(c, btnModes[i], modeLabels[i], bg, fg, 1.6f * dp, 1.8f * dp, pr, p, 11.8f * dp);
        }

        // 第二行：点消 / 滑换 + 手感/每日提示
        UiUtil.drawButton(c, btnModeTap, "点消", !swapMode ? UiUtil.CINNABAR : UiUtil.PAPER_CARD, !swapMode ? UiUtil.PAPER_CARD : UiUtil.INK_SOFT, 1.5f * dp, 1.6f * dp, pressedBtn == 7 ? 1f : (!swapMode ? 0.3f : 0f), p, 11.8f * dp);
        UiUtil.drawButton(c, btnModeSwap, "滑换", swapMode ? UiUtil.INDIGO : UiUtil.PAPER_CARD, swapMode ? UiUtil.PAPER_CARD : UiUtil.INK_SOFT, 1.5f * dp, 1.6f * dp, pressedBtn == 8 ? 1f : (swapMode ? 0.3f : 0f), p, 11.8f * dp);
        if (!swapMode) {
            boolean single = prefs.isGemSingleTap();
            UiUtil.drawButton(c, btnSingleTap, single ? "单击直消" : "二次确认", UiUtil.PAPER_CARD, UiUtil.INK_SOFT, 1.4f * dp, 1.6f * dp, pressedBtn == 9 ? 1f : 0f, p, 10.8f * dp);
        } else if (playMode == MODE_DAILY) {
            UiUtil.drawPaperCard(c, btnSingleTap, 8f * dp, 0xFFF5E6C4, UiUtil.OCHRE, 1.2f * dp, 0f, p);
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(UiUtil.sansBold());
            p.setColor(UiUtil.INK);
            p.setTextSize(10.5f * dp);
            c.drawText(GamePrefs.todayShortLabel() + " 同步盘", btnSingleTap.centerX(), btnSingleTap.centerY() + 3.8f * dp, p);
        }

        // 战绩仪表条
        UiUtil.drawPaperCard(c, hudRect, 14f * dp, UiUtil.PAPER_CARD, UiUtil.INK, 2.2f * dp, 3.5f * dp, p);
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(UiUtil.sansBold());
        p.setTextAlign(Paint.Align.LEFT);
        p.setColor(UiUtil.INK_MUTED);
        p.setTextSize(10.5f * dp);
        c.drawText("得分", hudRect.left + 14f * dp, hudRect.top + 20f * dp, p);
        p.setColor(UiUtil.INK);
        p.setTypeface(UiUtil.serifBold());
        p.setTextSize(21f * dp);
        c.drawText(String.valueOf(score), hudRect.left + 14f * dp, hudRect.bottom - 12f * dp, p);

        // 中央核心指标（闯关步数 / 无尽∞ / 60秒倒计时）
        boolean urgent = ((playMode == MODE_STAGE && movesLeft <= 5) || (isTimedMode() && timerStarted && timeLeft <= 10.0f)) && state != STATE_OVER;
        float pulse = urgent ? (1f + 0.08f * (float) Math.sin(time * 10f)) : 1f;
        c.save();
        c.translate(hudRect.centerX(), hudRect.centerY());
        c.scale(pulse, pulse);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(UiUtil.sansBold());
        p.setTextSize(10.5f * dp);
        if (playMode == MODE_STAGE) {
            p.setColor(urgent ? UiUtil.CINNABAR : UiUtil.INK_MUTED);
            c.drawText("剩余步数", 0, -9f * dp, p);
            p.setTypeface(UiUtil.serifBold());
            p.setColor(urgent ? UiUtil.CINNABAR : UiUtil.INDIGO);
            p.setTextSize(24f * dp);
            c.drawText(String.valueOf(movesLeft), 0, 17f * dp, p);
        } else if (playMode == MODE_ENDLESS) {
            p.setColor(UiUtil.BAMBOO);
            c.drawText("不限步数 · 已走 " + movesUsed, 0, -9f * dp, p);
            p.setTypeface(UiUtil.serifBold());
            p.setColor(UiUtil.BAMBOO);
            p.setTextSize(26f * dp);
            c.drawText("∞", 0, 18f * dp, p);
        } else {
            p.setColor(urgent ? UiUtil.CINNABAR : UiUtil.INK_MUTED);
            String tCap = !timerStarted ? (playMode == MODE_DAILY ? "每日1分 · 待开局" : "限时1分 · 待开局")
                : (playMode == MODE_DAILY ? "每日1分倒计时" : "竞速倒计时");
            c.drawText(tCap, 0, -9f * dp, p);
            p.setTypeface(UiUtil.serifBold());
            p.setColor(urgent ? UiUtil.CINNABAR : (playMode == MODE_DAILY ? UiUtil.OCHRE : UiUtil.INDIGO));
            p.setTextSize(23f * dp);
            c.drawText(String.format(Locale.ROOT, "%.1fs", timeLeft), 0, 17f * dp, p);
        }
        c.restore();

        // 右侧目标 / 最高分
        p.setTextAlign(Paint.Align.RIGHT);
        if (playMode == MODE_STAGE) {
            p.setTypeface(UiUtil.sansBold());
            p.setColor(UiUtil.INK_MUTED);
            p.setTextSize(10.5f * dp);
            c.drawText(GEM_NAME[targetColor] + (iceNeed > 0 ? " · 冰" : ""), hudRect.right - 14f * dp, hudRect.top + 20f * dp, p);
            p.setColor(targetGot >= targetNeed ? UiUtil.BAMBOO : GEM_COL[targetColor]);
            p.setTypeface(UiUtil.serifBold());
            p.setTextSize(17.5f * dp);
            String tgt = Math.min(targetGot, targetNeed) + "/" + targetNeed + (iceNeed > 0 ? " ❄" + iceNeed : "");
            c.drawText(tgt, hudRect.right - 14f * dp, hudRect.bottom - 13f * dp, p);
        } else if (playMode == MODE_ENDLESS) {
            p.setTypeface(UiUtil.sansBold());
            p.setColor(UiUtil.INK_MUTED);
            p.setTextSize(10.5f * dp);
            c.drawText("无尽最高", hudRect.right - 14f * dp, hudRect.top + 20f * dp, p);
            p.setColor(UiUtil.BAMBOO);
            p.setTypeface(UiUtil.serifBold());
            p.setTextSize(19.5f * dp);
            c.drawText(String.valueOf(Math.max(score, prefs.getEndlessBest(swapMode))), hudRect.right - 14f * dp, hudRect.bottom - 12f * dp, p);
        } else if (playMode == MODE_DAILY) {
            p.setTypeface(UiUtil.sansBold());
            p.setColor(UiUtil.INK_MUTED);
            p.setTextSize(10.5f * dp);
            c.drawText("今日最高", hudRect.right - 14f * dp, hudRect.top + 20f * dp, p);
            p.setColor(UiUtil.OCHRE);
            p.setTypeface(UiUtil.serifBold());
            p.setTextSize(19.5f * dp);
            c.drawText(String.valueOf(Math.max(score, prefs.getDailyBest(swapMode))), hudRect.right - 14f * dp, hudRect.bottom - 12f * dp, p);
        } else {
            p.setTypeface(UiUtil.sansBold());
            p.setColor(UiUtil.INK_MUTED);
            p.setTextSize(10.5f * dp);
            c.drawText("1分钟最高", hudRect.right - 14f * dp, hudRect.top + 20f * dp, p);
            p.setColor(UiUtil.INDIGO);
            p.setTypeface(UiUtil.serifBold());
            p.setTextSize(19.5f * dp);
            c.drawText(String.valueOf(Math.max(score, prefs.getSprintBest(swapMode))), hudRect.right - 14f * dp, hudRect.bottom - 12f * dp, p);
        }

        // 棋盘托盘
        RectF tray = new RectF(boardLeft - 8f * dp, boardTop - 8f * dp, boardLeft + boardSize + 8f * dp, boardTop + boardSize + 8f * dp);
        int borderCol = urgent ? UiUtil.mixColor(UiUtil.INK, UiUtil.CINNABAR, 0.5f + 0.5f * (float) Math.sin(time * 8f)) : UiUtil.INK;
        UiUtil.drawPaperCard(c, tray, 18f * dp, UiUtil.WOOD_DARK, borderCol, (urgent ? 3.4f : 2.6f) * dp, 5f * dp, p);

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

        // 底部提示栏
        if (!swapMode && previewSet.size() >= 2 && state == STATE_IDLE) {
            int n = previewSet.size();
            int pts = Math.round(n * n * 10f * (n >= 7 ? 1.4f : 1f));
            String tip = "已选 " + n + " 颗 · 再点引爆 +" + pts + (n >= 9 ? " · 合彩球" : (n >= 7 ? " · 合炸弹" : (n >= 5 ? " · 合火箭" : "")));
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(UiUtil.sansBold());
            p.setColor(UiUtil.CINNABAR);
            p.setTextSize(13f * dp);
            c.drawText(tip, w / 2f, boardTop + boardSize + 28f * dp, p);
        } else {
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(UiUtil.sansBold());
            p.setColor(UiUtil.INK_MUTED);
            p.setTextSize(12f * dp);
            c.drawText(hintMsg, w / 2f, boardTop + boardSize + 28f * dp, p);
        }

        c.restore();

        // 结算弹层
        if (state == STATE_OVER && !showLeaderboard) {
            drawGameOverModal(c, dp);
        }

        // 宣纸手作排行榜弹层
        if (showLeaderboard) {
            drawLeaderboardModal(c, dp);
        }
    }

    private void drawGameOverModal(Canvas c, float dp) {
        c.drawColor(0x70201B18);
        UiUtil.drawPaperCard(c, modalRect, 20f * dp, UiUtil.PAPER_CARD, UiUtil.INK, 2.6f * dp, 6f * dp, p);

        // 右上角 × 返回大厅
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x18201B18);
        c.drawCircle(modalClose.centerX(), modalClose.centerY(), 14f * dp, p);
        p.setColor(UiUtil.INK_MUTED);
        p.setTypeface(UiUtil.sansBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(15f * dp);
        c.drawText("✕", modalClose.centerX(), modalClose.centerY() + 5.5f * dp, p);

        p.setTypeface(UiUtil.serifBold());
        p.setColor(overWin ? UiUtil.CINNABAR : UiUtil.INK);
        p.setTextSize(23f * dp);
        c.drawText(overTitle, modalRect.centerX(), modalRect.top + 52f * dp, p);

        if (playMode == MODE_STAGE && overWin) {
            StringBuilder stars = new StringBuilder();
            for (int i = 0; i < 3; i++) stars.append(i < starsEarned ? "★ " : "☆ ");
            p.setColor(UiUtil.OCHRE);
            p.setTextSize(27f * dp);
            c.drawText(stars.toString().trim(), modalRect.centerX(), modalRect.top + 96f * dp, p);
        } else if (!overBadge.isEmpty()) {
            RectF badge = new RectF(modalRect.left + 32f * dp, modalRect.top + 74f * dp, modalRect.right - 32f * dp, modalRect.top + 106f * dp);
            UiUtil.drawPaperCard(c, badge, 10f * dp, lastRankAchieved == 1 ? 0xFFF7E2AE : 0xFFEDE3CE, UiUtil.OCHRE, 1.4f * dp, 0f, p);
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(UiUtil.sansBold());
            p.setColor(lastRankAchieved == 1 ? UiUtil.CINNABAR_DARK : UiUtil.INDIGO);
            p.setTextSize(13.5f * dp);
            c.drawText(overBadge, badge.centerX(), badge.centerY() + 4.8f * dp, p);
        }

        p.setStyle(Paint.Style.FILL);
        p.setTypeface(UiUtil.sansBold());
        p.setColor(UiUtil.INK_SOFT);
        p.setTextSize(13.8f * dp);
        c.drawText(overSub, modalRect.centerX(), modalRect.top + 144f * dp, p);

        if (isTimedMode()) {
            UiUtil.drawPaperCard(c, modalNameBtn, 10f * dp, UiUtil.PAPER_WARM, UiUtil.OCHRE, 1.5f * dp, 1.5f * dp, p);
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(UiUtil.sansBold());
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(UiUtil.INK);
            p.setTextSize(12.5f * dp);
            c.drawText("榜上留名：" + prefs.getPlayerName() + "（点此改名）", modalNameBtn.centerX(), modalNameBtn.centerY() + 4.5f * dp, p);
        }

        String primary = (playMode == MODE_STAGE && overWin) ? "下一关" : "再来一局";
        String secondary = isTimedMode() ? "看排行榜" : "返回大厅";
        UiUtil.drawButton(c, modalPrimary, primary, UiUtil.CINNABAR, UiUtil.PAPER_CARD, 2f * dp, 3f * dp, 0f, p, 14f * dp);
        UiUtil.drawButton(c, modalSecondary, secondary, isTimedMode() ? UiUtil.OCHRE_LIGHT : UiUtil.PAPER_WARM, UiUtil.INK, 2f * dp, 3f * dp, 0f, p, 14f * dp);
    }

    private void drawLeaderboardModal(Canvas c, float dp) {
        c.drawColor(0x7A201B18);
        UiUtil.drawPaperCard(c, lbRect, 20f * dp, UiUtil.PAPER_CARD, UiUtil.INK, 2.6f * dp, 6f * dp, p);

        // 标题与右上角 ×
        p.setStyle(Paint.Style.FILL);
        p.setColor(UiUtil.INK);
        p.setTypeface(UiUtil.serifBold());
        p.setTextAlign(Paint.Align.LEFT);
        p.setTextSize(19.5f * dp);
        c.drawText("一分钟挑战榜", lbRect.left + 18f * dp, lbRect.top + 34f * dp, p);

        p.setColor(0x18201B18);
        c.drawCircle(lbClose.centerX(), lbClose.centerY(), 14f * dp, p);
        p.setColor(UiUtil.INK_MUTED);
        p.setTypeface(UiUtil.sansBold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(15f * dp);
        c.drawText("✕", lbClose.centerX(), lbClose.centerY() + 5.5f * dp, p);

        // 今日一分钟 / 历史一分钟
        UiUtil.drawButton(c, lbTabDaily, "今日榜 (" + GamePrefs.todayShortLabel() + ")",
            lbDailyTab ? UiUtil.OCHRE : UiUtil.PAPER_WARM, lbDailyTab ? UiUtil.INK : UiUtil.INK_SOFT, 1.5f * dp, 1.6f * dp, lbDailyTab ? 0.3f : 0f, p, 12f * dp);
        UiUtil.drawButton(c, lbTabAll, "历史一分钟榜",
            !lbDailyTab ? UiUtil.INDIGO : UiUtil.PAPER_WARM, !lbDailyTab ? UiUtil.PAPER_CARD : UiUtil.INK_SOFT, 1.5f * dp, 1.6f * dp, !lbDailyTab ? 0.3f : 0f, p, 12f * dp);

        // 点消 / 滑换
        UiUtil.drawButton(c, lbTabTap, "点消", !lbSwapTab ? UiUtil.CINNABAR : UiUtil.PAPER_CARD, !lbSwapTab ? UiUtil.PAPER_CARD : UiUtil.INK_SOFT, 1.4f * dp, 1.4f * dp, !lbSwapTab ? 0.25f : 0f, p, 11.5f * dp);
        UiUtil.drawButton(c, lbTabSwap, "滑换", lbSwapTab ? UiUtil.INDIGO : UiUtil.PAPER_CARD, lbSwapTab ? UiUtil.PAPER_CARD : UiUtil.INK_SOFT, 1.4f * dp, 1.4f * dp, lbSwapTab ? 0.25f : 0f, p, 11.5f * dp);

        // 醒目的“留名”横条
        UiUtil.drawPaperCard(c, lbNameBar, 10f * dp, 0xFFF4E6C8, UiUtil.OCHRE, 1.4f * dp, 1.4f * dp, p);
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(UiUtil.sansBold());
        p.setTextAlign(Paint.Align.LEFT);
        p.setColor(UiUtil.INK);
        p.setTextSize(12f * dp);
        c.drawText("我的留名：" + prefs.getPlayerName(), lbNameBar.left + 12f * dp, lbNameBar.centerY() + 4.2f * dp, p);
        p.setTextAlign(Paint.Align.RIGHT);
        p.setColor(UiUtil.CINNABAR_DARK);
        p.setTextSize(11.5f * dp);
        c.drawText("点此修改 ›", lbNameBar.right - 12f * dp, lbNameBar.centerY() + 4.2f * dp, p);

        // 列表区域
        float listTop = lbNameBar.bottom + 10f * dp;
        float listBottom = lbPlayBtn.top - 24f * dp;
        RectF listBox = new RectF(lbRect.left + 16f * dp, listTop, lbRect.right - 16f * dp, listBottom);
        UiUtil.drawPaperCard(c, listBox, 12f * dp, UiUtil.PAPER, 0x33201B18, 1.2f * dp, 0f, p);

        if (lbEntries.isEmpty()) {
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(UiUtil.sansBold());
            p.setColor(UiUtil.INK_MUTED);
            p.setTextSize(13.5f * dp);
            c.drawText(lbDailyTab ? "今日还没有一分钟挑战成绩" : "暂无一分钟竞速记录", listBox.centerX(), listBox.centerY() - 6f * dp, p);
            p.setTextSize(12f * dp);
            c.drawText("点击下方按钮，立即来一局 60 秒冲榜！", listBox.centerX(), listBox.centerY() + 18f * dp, p);
        } else {
            int maxRows = Math.min(lbEntries.size(), Math.max(5, (int) ((listBox.height() - 12f * dp) / (30f * dp))));
            float rowH = (listBox.height() - 12f * dp) / Math.max(1, maxRows);
            for (int i = 0; i < maxRows; i++) {
                GamePrefs.RankEntry e = lbEntries.get(i);
                float ry = listBox.top + 6f * dp + i * rowH;
                float cy = ry + rowH / 2f;
                if (i % 2 == 1) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0x0C201B18);
                    c.drawRoundRect(listBox.left + 6f * dp, ry + 1f * dp, listBox.right - 6f * dp, ry + rowH - 1f * dp, 6f * dp, 6f * dp, p);
                }
                // 名次徽章
                int badgeCol = i == 0 ? 0xFFD18F2A : (i == 1 ? 0xFF7E8C99 : (i == 2 ? 0xFFB06D46 : UiUtil.PAPER_WARM));
                p.setStyle(Paint.Style.FILL);
                p.setColor(badgeCol);
                c.drawCircle(listBox.left + 22f * dp, cy, 10.5f * dp, p);
                p.setColor(i < 3 ? UiUtil.PAPER_CARD : UiUtil.INK_SOFT);
                p.setTypeface(UiUtil.serifBold());
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(11.5f * dp);
                c.drawText(String.valueOf(i + 1), listBox.left + 22f * dp, cy + 4f * dp, p);

                // 昵称与连消
                p.setTextAlign(Paint.Align.LEFT);
                p.setTypeface(UiUtil.sansBold());
                p.setColor(UiUtil.INK);
                p.setTextSize(12.5f * dp);
                c.drawText(e.name, listBox.left + 40f * dp, cy + 4.2f * dp, p);

                // 时间标签
                p.setColor(UiUtil.INK_MUTED);
                p.setTextSize(10.5f * dp);
                c.drawText("×" + Math.max(1, e.maxCombo) + " · " + e.timeLabel, listBox.centerX() - 4f * dp, cy + 3.8f * dp, p);

                // 分数
                p.setTextAlign(Paint.Align.RIGHT);
                p.setTypeface(UiUtil.serifBold());
                p.setColor(i == 0 ? UiUtil.CINNABAR : UiUtil.INK);
                p.setTextSize(14.5f * dp);
                c.drawText(String.valueOf(e.score), listBox.right - 14f * dp, cy + 5f * dp, p);
            }
        }

        // 底部说明与按钮
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(UiUtil.sansBold());
        p.setColor(UiUtil.INK_MUTED);
        p.setTextSize(10.5f * dp);
        c.drawText("每日固定棋盘公平冲榜 · 本机榜（已预留联机同步接口）", lbRect.centerX(), lbPlayBtn.top - 8f * dp, p);

        UiUtil.drawButton(c, lbPlayBtn, "去冲每日1分", UiUtil.CINNABAR, UiUtil.PAPER_CARD, 1.8f * dp, 2.6f * dp, 0f, p, 13f * dp);
        UiUtil.drawButton(c, lbBackBtn, "关闭", UiUtil.PAPER_WARM, UiUtil.INK, 1.8f * dp, 2.6f * dp, 0f, p, 13f * dp);
    }

    private int hitControlButton(float x, float y) {
        if (btnBack.contains(x, y)) return 0;
        if (btnRank.contains(x, y)) return 1;
        if (btnReset.contains(x, y)) return 2;
        for (int i = 0; i < 4; i++) {
            if (btnModes[i].contains(x, y)) return 3 + i;
        }
        if (btnModeTap.contains(x, y)) return 7;
        if (btnModeSwap.contains(x, y)) return 8;
        if (!swapMode && btnSingleTap.contains(x, y)) return 9;
        return -1;
    }

    private void triggerControlButton(int id) {
        if (id == 0) {
            audio.select(); haptics.tap(); onBack.run();
        } else if (id == 1) {
            audio.select(); haptics.tap(); openLeaderboard(playMode != MODE_SPRINT, swapMode);
        } else if (id == 2) {
            audio.select(); haptics.tap(); startNewGame(playMode);
        } else if (id >= 3 && id <= 6) {
            int targetMode = id - 3;
            if (playMode != targetMode) {
                audio.select(); haptics.tap(); startNewGame(targetMode);
            }
        } else if (id == 7 && swapMode) {
            swapMode = false; audio.select(); haptics.tap(); startNewGame(playMode);
        } else if (id == 8 && !swapMode) {
            swapMode = true; audio.select(); haptics.tap(); startNewGame(playMode);
        } else if (id == 9 && !swapMode) {
            prefs.setGemSingleTap(!prefs.isGemSingleTap());
            previewSet.clear();
            audio.select(); haptics.tap();
            hintMsg = prefs.isGemSingleTap() ? "点一片同色玉石直接引爆" : "先点选预览得分，再点一次引爆";
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        int action = e.getActionMasked();

        if (showLeaderboard) {
            if (action == MotionEvent.ACTION_DOWN) {
                lbTouchActive = true;
            } else if (action == MotionEvent.ACTION_UP && lbTouchActive) {
                lbTouchActive = false;
                if (lbClose.contains(x, y) || lbBackBtn.contains(x, y) || !lbRect.contains(x, y)) {
                    audio.select(); haptics.tap();
                    showLeaderboard = false;
                } else if (lbTabDaily.contains(x, y) && !lbDailyTab) {
                    lbDailyTab = true; audio.select(); haptics.tap(); refreshLeaderboard();
                } else if (lbTabAll.contains(x, y) && lbDailyTab) {
                    lbDailyTab = false; audio.select(); haptics.tap(); refreshLeaderboard();
                } else if (lbTabTap.contains(x, y) && lbSwapTab) {
                    lbSwapTab = false; audio.select(); haptics.tap(); refreshLeaderboard();
                } else if (lbTabSwap.contains(x, y) && !lbSwapTab) {
                    lbSwapTab = true; audio.select(); haptics.tap(); refreshLeaderboard();
                } else if (lbNameBar.contains(x, y)) {
                    audio.select(); haptics.tap(); promptEditPlayerName(lastRecordTs > 0L);
                } else if (lbPlayBtn.contains(x, y)) {
                    audio.select(); haptics.tap();
                    swapMode = lbSwapTab;
                    showLeaderboard = false;
                    startNewGame(MODE_DAILY);
                }
                invalidate();
            } else if (action == MotionEvent.ACTION_CANCEL) {
                lbTouchActive = false;
            }
            return true;
        }

        if (state == STATE_OVER) {
            if (action == MotionEvent.ACTION_DOWN) {
                modalTouchActive = true;
            } else if (action == MotionEvent.ACTION_UP && modalTouchActive) {
                modalTouchActive = false;
                if (modalClose.contains(x, y)) {
                    audio.select(); haptics.tap();
                    onBack.run();
                } else if (isTimedMode() && modalNameBtn.contains(x, y)) {
                    audio.select(); haptics.tap();
                    promptEditPlayerName(true);
                } else if (modalPrimary.contains(x, y)) {
                    audio.select(); haptics.tap();
                    if (playMode == MODE_STAGE && overWin) stage++;
                    startNewGame(playMode);
                } else if (modalSecondary.contains(x, y)) {
                    audio.select(); haptics.tap();
                    if (isTimedMode()) {
                        openLeaderboard(playMode == MODE_DAILY, swapMode);
                    } else {
                        onBack.run();
                    }
                }
                invalidate();
            } else if (action == MotionEvent.ACTION_CANCEL) {
                modalTouchActive = false;
            }
            return true;
        }

        if (action == MotionEvent.ACTION_DOWN) {
            int ctrl = hitControlButton(x, y);
            if (ctrl >= 0) {
                pressedBtn = ctrl;
                haptics.tap();
                invalidate();
                return true;
            }
            pressedBtn = -1;
            if (state != STATE_IDLE || timeExpired) return true;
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
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (pressedBtn >= 0) {
                if (hitControlButton(x, y) != pressedBtn) {
                    pressedBtn = -1;
                    invalidate();
                }
                return true;
            }
            if (swapMode && draggingSwap && state == STATE_IDLE && !timeExpired) {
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
            }
            return true;
        } else if (action == MotionEvent.ACTION_UP) {
            if (pressedBtn >= 0) {
                int id = pressedBtn;
                pressedBtn = -1;
                if (hitControlButton(x, y) == id) {
                    triggerControlButton(id);
                }
                invalidate();
                return true;
            }
            draggingSwap = false;
        } else if (action == MotionEvent.ACTION_CANCEL) {
            pressedBtn = -1;
            draggingSwap = false;
            invalidate();
        }
        return true;
    }

    private void handlePointClearTap(int gx, int gy) {
        Tile t = grid[gy][gx];
        if (t == null) return;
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
            else if (g.size() >= 5) spBoost = boardRng.nextBoolean() ? BOOST_ROW : BOOST_COL;
            combo = 0;
            triggerBurst(g, spBoost, gx, gy, t.color, true);
        }
    }
}
