package com.yulemokuai.game;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;

/**
 * 《梦想甜品屋》原生 Android 手机竖屏单手旗舰视图（60 FPS Choreographer、零 WebView）。
 * 顶栏精简状态 → 上区 16:9 2.5D 立体实景甜品屋（支持一键展开全屏巡店）→ 3 列紧凑订单条 →
 * 满宽大格子 7×7 合成盘（每格 >52dp 单手零误触）→ 实体保鲜冷柜 + 5秒撤销回收桶 → 底部 6 键拇指功能栏。
 */
public final class BakeryView extends View implements Choreographer.FrameCallback {
    private static final String SAVE_PREF = "ym_bakery_save_v1";
    private static final String KEY_PRIMARY = "primary";
    private static final String KEY_BACKUP = "backup";

    private final GameAudio audio;
    private final GameHaptics haptics;
    private final Runnable onExit;
    private final SharedPreferences saveSp;

    private final BakeryEngine engine;
    private final BakeryAtlasManager atlas;
    private final BakerySceneEngine scene;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF topBarRect = new RectF();
    private final RectF stageViewport = new RectF();
    private final RectF playPanel = new RectF();
    private final RectF boardRect = new RectF();
    private final RectF fridgeRect = new RectF();
    private final RectF trashRect = new RectF();
    private final RectF bottomNavRect = new RectF();

    private final RectF btnBack = new RectF();
    private final RectF btnTour = new RectF();
    private final RectF btnTourChip = new RectF();
    private final RectF btnTea = new RectF();
    private final RectF btnNextDay = new RectF();
    private final RectF btnDecor = new RectF();
    private final RectF btnRd = new RectF();
    private final RectF btnContest = new RectF();
    private final RectF btnAlbum = new RectF();

    private final RectF[] orderRects = { new RectF(), new RectF(), new RectF(), new RectF() };
    private final RectF[] fridgeSlotRects = new RectF[8];
    private final RectF drawerRect = new RectF();
    private final RectF drawerClose = new RectF();
    private final RectF[] drawerItems = new RectF[12];
    private final RectF tmpR = new RectF();

    private float topInset = 0f, bottomInset = 0f;
    private boolean running = false;
    private long lastNs = 0L;

    // 交互与巡店展开状态
    private boolean tourExpanded = false;
    private int selectedCell = -1;
    private int dragCell = -1;
    private float dragX = 0f, dragY = 0f;
    private boolean dragMoved = false;
    private boolean hoverTrash = false, hoverFridge = false;
    private boolean panningScene = false;
    private float panStartX = 0f, panStartY = 0f;
    private String toastMsg = "";
    private float toastTimer = 0f;

    // 0=无, 1=装修相性, 2=创意研发, 3=7日大赛, 4=图鉴与二周目
    private int drawerMode = 0;

    public BakeryView(Context ctx, GamePrefs prefs, GameAudio audio, GameHaptics haptics, Runnable onExit) {
        super(ctx);
        this.audio = audio;
        this.haptics = haptics;
        this.onExit = onExit;
        this.saveSp = ctx.getApplicationContext().getSharedPreferences(SAVE_PREF, Context.MODE_PRIVATE);

        for (int i = 0; i < fridgeSlotRects.length; i++) fridgeSlotRects[i] = new RectF();
        for (int i = 0; i < drawerItems.length; i++) drawerItems[i] = new RectF();

        this.engine = new BakeryEngine(20261221);
        loadDualSlotSave();
        this.atlas = new BakeryAtlasManager(ctx);
        this.scene = new BakerySceneEngine(engine, atlas);
        textPaint.setFakeBoldText(true);
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    private void loadDualSlotSave() {
        String p1 = saveSp.getString(KEY_PRIMARY, null);
        if (p1 != null && engine.loadChecked(p1)) return;
        String p2 = saveSp.getString(KEY_BACKUP, null);
        if (p2 != null) engine.loadChecked(p2);
    }

    private void saveDualSlot() {
        String packed = engine.serializeChecked();
        String prev = saveSp.getString(KEY_PRIMARY, null);
        SharedPreferences.Editor ed = saveSp.edit();
        if (prev != null) ed.putString(KEY_BACKUP, prev);
        ed.putString(KEY_PRIMARY, packed);
        ed.apply();
    }

    private void showToast(String msg) {
        toastMsg = msg;
        toastTimer = 2.4f;
    }

    private void toggleTour() {
        tourExpanded = !tourExpanded;
        scene.zoom = tourExpanded ? 1.18f : 1.0f;
        scene.panX = 0f;
        scene.panY = 0f;
        layoutRegions(getWidth(), getHeight());
        audio.select();
        haptics.tap();
    }

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            topInset = sys.top;
            bottomInset = sys.bottom;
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
        float dp = Math.min(getResources().getDisplayMetrics().density, w / 360f);
        float pad = 7f * dp;

        // 1. 顶部精简状态栏（避开状态栏安全区）
        float topH = topInset + 44f * dp;
        topBarRect.set(0, 0, w, topH);
        float bh = 30f * dp;
        float by = topH - 7f * dp - bh;
        btnBack.set(pad, by, pad + 34f * dp, by + bh);
        btnTour.set(w - pad - 64f * dp, by, w - pad, by + bh);

        // 2. 底部 6 键拇指导航栏
        float navH = 52f * dp + bottomInset;
        bottomNavRect.set(0, h - navH, w, h);
        float navBtnW = (w - pad * 2f - 5f * 5f * dp) / 6f;
        float navTop = bottomNavRect.top + 5f * dp;
        float navBot = bottomNavRect.top + 46f * dp;
        RectF[] navBtns = { btnTea, btnNextDay, btnDecor, btnRd, btnContest, btnAlbum };
        for (int i = 0; i < 6; i++) {
            float x = pad + i * (navBtnW + 5f * dp);
            navBtns[i].set(x, navTop, x + navBtnW, navBot);
        }

        float bodyH = bottomNavRect.top - topH;

        if (tourExpanded) {
            // 展开巡店全景模式：实景铺满整个主视窗！
            stageViewport.set(0, topH, w, bottomNavRect.top);
            playPanel.setEmpty();
            boardRect.setEmpty();
            fridgeRect.setEmpty();
            trashRect.setEmpty();
            for (RectF r : orderRects) r.setEmpty();
        } else {
            // 正常单手竖屏合成模式：
            // 优先保障满宽大格子 7×7 合成盘（每格 >= 50dp！）与底部冷柜/回收桶，剩余上方正好给 16:9 立体实景甜品屋！
            float dockH = 56f * dp;
            float ordH = 66f * dp;
            float maxBoardSide = Math.min(w - pad * 2f, bodyH * 0.50f);
            float stageH = Math.max(150f * dp, Math.min(w * 0.56f, bodyH - maxBoardSide - ordH - dockH - 22f * dp));

            stageViewport.set(0, topH, w, topH + stageH);
            playPanel.set(0, stageViewport.bottom, w, bottomNavRect.top);

            // 3 列紧凑订单横条
            float ordTop = stageViewport.bottom + 5f * dp;
            int ordN = Math.min(3, Math.max(3, engine.orders.size()));
            float ow = (w - pad * 2f - (ordN - 1) * 5f * dp) / ordN;
            for (int i = 0; i < 4; i++) {
                if (i < ordN) orderRects[i].set(pad + i * (ow + 5f * dp), ordTop, pad + i * (ow + 5f * dp) + ow, ordTop + ordH);
                else orderRects[i].setEmpty();
            }

            // 底部保鲜冷柜 + 5 秒撤销脚踏回收桶
            float dockTop = bottomNavRect.top - dockH - 5f * dp;
            float trashW = 72f * dp;
            fridgeRect.set(pad, dockTop, w - pad - trashW - 6f * dp, dockTop + dockH);
            trashRect.set(fridgeRect.right + 6f * dp, dockTop, w - pad, dockTop + dockH);

            float slotLeft = fridgeRect.left + dockH * 0.86f;
            float slotAvail = Math.max(60f * dp, fridgeRect.right - slotLeft - 5f * dp);
            float slotSz = Math.min(dockH - 14f * dp, slotAvail / 6.3f);
            for (int i = 0; i < fridgeSlotRects.length; i++) {
                float sx = slotLeft + i * (slotSz + 3.5f * dp);
                if (sx + slotSz <= fridgeRect.right - 3f * dp) {
                    fridgeSlotRects[i].set(sx, fridgeRect.centerY() - slotSz * 0.5f + 2f * dp, sx + slotSz, fridgeRect.centerY() + slotSz * 0.5f + 2f * dp);
                } else {
                    fridgeSlotRects[i].setEmpty();
                }
            }

            // 满宽大格子 7×7 合成盘（严格正正方形）
            float availBoardH = dockTop - (ordTop + ordH + 5f * dp) - 5f * dp;
            float bSide = Math.max(180f * dp, Math.min(w - pad * 2f, availBoardH));
            float bx = (w - bSide) * 0.5f;
            float by2 = ordTop + ordH + 5f * dp + (availBoardH - bSide) * 0.5f;
            boardRect.set(bx, by2, bx + bSide, by2 + bSide);
        }

        // 实景右下角悬浮「展开巡店 / 回到合成」胶囊按钮
        btnTourChip.set(stageViewport.right - 84f * dp, stageViewport.bottom - 30f * dp, stageViewport.right - 8f * dp, stageViewport.bottom - 6f * dp);

        // 底部弹起抽屉（适配竖屏单手操作）
        float dh = Math.min(h * 0.74f, 540f * dp);
        drawerRect.set(pad, h - dh - bottomInset, w - pad, h - bottomInset - pad);
        drawerClose.set(drawerRect.right - 72f * dp, drawerRect.top + 10f * dp, drawerRect.right - 10f * dp, drawerRect.top + 38f * dp);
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
        saveDualSlot();
    }

    public void release() {
        pause();
        atlas.release();
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (!running) return;
        float dt = Math.min(0.05f, Math.max(0.001f, (frameTimeNanos - lastNs) / 1e9f));
        lastNs = frameTimeNanos;
        scene.update(dt);
        if (toastTimer > 0f) toastTimer = Math.max(0f, toastTimer - dt);
        if (engine.trashUndo != null && System.currentTimeMillis() > engine.trashUndo.expireMs) {
            engine.trashUndo = null;
        }
        invalidate();
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float dp = Math.min(getResources().getDisplayMetrics().density, Math.max(1f, getWidth() / 360f));

        // 1) 上区 16:9 2.5D 立体实景甜品屋（或展开态全屏巡店）
        scene.render(canvas, stageViewport);

        drawTag(canvas, stageViewport.left + 8f * dp, stageViewport.top + 7f * dp,
                BakeryData.findTheme(engine.theme).name + " · 相性 " + engine.activeSynergies.size() + "/18", dp);
        drawBtn(canvas, btnTourChip, tourExpanded ? "⤡ 回到合成" : "⤢ 展开巡店", 0xF2FFF4DE, 0xFF7B4412);

        // 2) 中部工作区（非展开巡店态）
        if (!tourExpanded && !playPanel.isEmpty()) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFF6EAD7);
            canvas.drawRect(playPanel, p);
            p.setColor(0xFFDCC3A3);
            canvas.drawRect(0, playPanel.top, getWidth(), playPanel.top + 2f, p);

            drawOrders(canvas, dp);
            drawBoard(canvas);
            drawDock(canvas, dp);
        }

        // 3) 顶栏 & 底部 6 键拇指功能栏
        drawTopBar(canvas, dp);
        drawBottomNav(canvas, dp);

        if (toastTimer > 0f && !toastMsg.isEmpty()) {
            textPaint.setTextSize(12.5f * dp);
            textPaint.setTextAlign(Paint.Align.CENTER);
            float tw = Math.min(getWidth() - 28f * dp, textPaint.measureText(toastMsg) + 26f * dp);
            float cx = getWidth() * 0.5f;
            float cy = stageViewport.top + 44f * dp;
            p.setColor(0xEB543422);
            tmpR.set(cx - tw * 0.5f, cy - 14f * dp, cx + tw * 0.5f, cy + 14f * dp);
            canvas.drawRoundRect(tmpR, 14f * dp, 14f * dp, p);
            textPaint.setColor(0xFFFFF8EE);
            canvas.drawText(toastMsg, cx, cy + 4.5f * dp, textPaint);
        }

        if (drawerMode != 0) drawDrawer(canvas, dp);
    }

    private void drawTopBar(Canvas canvas, float dp) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFF8ED);
        canvas.drawRect(topBarRect, p);
        p.setColor(0xFFDCC3A3);
        canvas.drawRect(0, topBarRect.bottom - 1.5f * dp, topBarRect.right, topBarRect.bottom, p);

        drawBtn(canvas, btnBack, "‹", 0xFFF4E3CC, 0xFF5A3822);
        drawBtn(canvas, btnTour, tourExpanded ? "🧩合成" : "🔍巡店", 0xFFE39B3F, 0xFFFFFFFF);

        BakeryData.WeatherDef w = BakeryData.WEATHERS[engine.weatherIdx];
        String stats = "D" + engine.day + w.icon + "  💰" + engine.coins + "  ★" + engine.reputation + "  ⚡" + engine.energy;
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setColor(0xFF583823);
        textPaint.setTextSize(12.5f * dp);
        canvas.drawText(stats, btnBack.right + 8f * dp, btnBack.centerY() + 4.5f * dp, textPaint);
    }

    private void drawBottomNav(Canvas canvas, float dp) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFF3E2CA);
        canvas.drawRect(bottomNavRect, p);
        p.setColor(0xFFD9BC97);
        canvas.drawRect(0, bottomNavRect.top, getWidth(), bottomNavRect.top + 1.5f * dp, p);

        drawBtn(canvas, btnTea, "🍵早茶", engine.morningTeaClaimed ? 0xFFE4DBD0 : 0xFF72BC9E, 0xFFFFFFFF);
        drawBtn(canvas, btnNextDay, "🌙次日", 0xFFE39B3F, 0xFFFFFFFF);
        drawBtn(canvas, btnDecor, "🏡装修", 0xFFFFFAF2, 0xFF5A3822);
        drawBtn(canvas, btnRd, "🧪研发", 0xFFFFFAF2, 0xFF5A3822);
        boolean hasC = engine.getActiveContest() != null;
        drawBtn(canvas, btnContest, hasC ? "🏆开赛" : "🏆大赛", hasC ? 0xFFE68398 : 0xFFFFFAF2, hasC ? 0xFFFFFFFF : 0xFF5A3822);
        drawBtn(canvas, btnAlbum, "📚图鉴", 0xFFFFFAF2, 0xFF5A3822);
    }

    private void drawOrders(Canvas canvas, float dp) {
        int n = Math.min(3, engine.orders.size());
        for (int i = 0; i < n; i++) {
            RectF r = orderRects[i];
            if (r.isEmpty()) continue;
            BakeryEngine.Order ord = engine.orders.get(i);
            boolean ready = engine.canDeliverOrder(ord.uid);

            p.setStyle(Paint.Style.FILL);
            p.setColor(ready ? 0xFFFFF4D2 : 0xFFFFFCF7);
            canvas.drawRoundRect(r, 10f * dp, 10f * dp, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(ready ? 2.4f * dp : 1.2f * dp);
            p.setColor(ready ? 0xFFE4A336 : 0xFFE1C8A9);
            canvas.drawRoundRect(r, 10f * dp, 10f * dp, p);
            p.setStyle(Paint.Style.FILL);

            float iconSz = Math.min(34f * dp, r.height() * 0.56f);
            atlas.drawFrameSimple(canvas, ord.itemKey, r.left + iconSz * 0.58f, r.top + r.height() * 0.36f, iconSz);

            textPaint.setTextAlign(Paint.Align.LEFT);
            textPaint.setTextSize(10.5f * dp);
            textPaint.setColor(0xFF5B3A24);
            canvas.drawText((ord.isVip ? "★" : "") + ord.customerName, r.left + iconSz + 4f * dp, r.top + 15f * dp, textPaint);
            textPaint.setTextSize(9.8f * dp);
            textPaint.setColor(0xFF8A5D3B);
            canvas.drawText("💰" + ord.rewardCoins + " ⚡+" + ord.energyRefund, r.left + iconSz + 4f * dp, r.top + 29f * dp, textPaint);

            tmpR.set(r.left + 4f * dp, r.bottom - 20f * dp, r.right - 4f * dp, r.bottom - 4f * dp);
            p.setColor(ready ? 0xFFE29632 : 0xFFEDE0CC);
            canvas.drawRoundRect(tmpR, 6f * dp, 6f * dp, p);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTextSize(10f * dp);
            textPaint.setColor(ready ? 0xFFFFFFFF : 0xFF8B684D);
            canvas.drawText(ready ? "飞餐交单 ▸" : ord.itemName, tmpR.centerX(), tmpR.centerY() + 3.5f * dp, textPaint);
        }
    }

    private void drawBoard(Canvas canvas) {
        if (boardRect.isEmpty()) return;
        float cellSz = boardRect.width() / 7f;
        for (int r = 0; r < 7; r++) {
            for (int c = 0; c < 7; c++) {
                int idx = r * 7 + c;
                float x = boardRect.left + c * cellSz;
                float y = boardRect.top + r * cellSz;
                float pad = cellSz * 0.055f;
                tmpR.set(x + pad, y + pad, x + cellSz - pad, y + cellSz - pad);
                p.setStyle(Paint.Style.FILL);
                p.setColor((r + c) % 2 == 0 ? 0xFFFFF8EE : 0xFFF5E7D3);
                canvas.drawRoundRect(tmpR, cellSz * 0.16f, cellSz * 0.16f, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(idx == selectedCell ? 3.2f : 1.2f);
                p.setColor(idx == selectedCell ? 0xFFDF8E2B : 0xFFE5CFAF);
                canvas.drawRoundRect(tmpR, cellSz * 0.16f, cellSz * 0.16f, p);
            }
        }
        p.setStyle(Paint.Style.FILL);

        for (int i = 0; i < 49; i++) {
            if (dragMoved && i == dragCell) continue;
            BakeryEngine.Cell cell = engine.board[i];
            if (cell == null) continue;
            float cx = boardRect.left + (i % 7 + 0.5f) * cellSz;
            float cy = boardRect.top + (i / 7 + 0.5f) * cellSz;
            drawCellEntity(canvas, cell, cx, cy, cellSz);
        }

        if (dragMoved && dragCell >= 0 && engine.board[dragCell] != null) {
            drawCellEntity(canvas, engine.board[dragCell], dragX, dragY, cellSz * 1.18f);
        }
    }

    private void drawCellEntity(Canvas canvas, BakeryEngine.Cell cell, float cx, float cy, float cellSz) {
        if (cell.kind == BakeryEngine.KIND_PRODUCER) {
            BakeryData.ProducerDef pd = BakeryData.findProducer(cell.producerId);
            if (pd == null) return;
            p.setColor(0x42F4C672);
            canvas.drawCircle(cx, cy, cellSz * 0.39f, p);
            atlas.drawFrameSimple(canvas, pd.sprite, cx, cy, cellSz * 0.88f);
            drawMiniBadge(canvas, cx + cellSz * 0.28f, cy - cellSz * 0.28f, "L" + engine.producerLevels.getOrDefault(pd.id, 1), 0xFFDF8E2B, cellSz * 0.17f);
        } else if (cell.kind == BakeryEngine.KIND_OBSTACLE) {
            String key = cell.obstacleLevel == 1 ? "prop_cardboard_box" : cell.obstacleLevel == 2 ? "prop_crate_box" : "prop_mystery_box";
            atlas.drawFrameSimple(canvas, key, cx, cy, cellSz * 0.86f);
            drawMiniBadge(canvas, cx + cellSz * 0.27f, cy + cellSz * 0.27f, String.valueOf(cell.hp), 0xFFC4624A, cellSz * 0.16f);
        } else {
            BakeryData.ItemDef def = BakeryData.getItem(cell.chainIdx, cell.tier);
            atlas.drawFrameSimple(canvas, def.key, cx, cy, cellSz * 0.84f);
            drawMiniBadge(canvas, cx + cellSz * 0.28f, cy + cellSz * 0.28f, String.valueOf(cell.tier), BakeryData.CHAINS[cell.chainIdx].color, cellSz * 0.16f);
            if (cell.locked) drawMiniBadge(canvas, cx - cellSz * 0.28f, cy - cellSz * 0.28f, "锁", 0xFF6B5648, cellSz * 0.16f);
        }
    }

    private void drawMiniBadge(Canvas canvas, float cx, float cy, String txt, int bg, float r) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(bg);
        canvas.drawCircle(cx, cy, r, p);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setColor(0xFFFFFFFF);
        textPaint.setTextSize(r * 1.15f);
        canvas.drawText(txt, cx, cy + r * 0.38f, textPaint);
    }

    private void drawDock(Canvas canvas, float dp) {
        if (fridgeRect.isEmpty()) return;
        p.setStyle(Paint.Style.FILL);
        p.setColor(hoverFridge ? 0xFFC8EBF9 : 0xFFE5F4FA);
        canvas.drawRoundRect(fridgeRect, 12f * dp, 12f * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.8f * dp);
        p.setColor(hoverFridge ? 0xFF3F98C7 : 0xFF9EC7DA);
        canvas.drawRoundRect(fridgeRect, 12f * dp, 12f * dp, p);
        p.setStyle(Paint.Style.FILL);

        float fIconSz = fridgeRect.height() * 0.84f;
        atlas.drawFrameSimple(canvas, "prop_fridge", fridgeRect.left + fIconSz * 0.55f, fridgeRect.centerY(), fIconSz);

        for (int i = 0; i < fridgeSlotRects.length && i < engine.fridgeCapacity; i++) {
            RectF sr = fridgeSlotRects[i];
            if (sr.isEmpty()) continue;
            p.setColor(0xB8FFFFFF);
            canvas.drawRoundRect(sr, 8f * dp, 8f * dp, p);
            if (i < engine.fridge.size()) {
                BakeryEngine.Cell it = engine.fridge.get(i);
                atlas.drawFrameSimple(canvas, BakeryData.getItem(it.chainIdx, it.tier).key, sr.centerX(), sr.centerY(), sr.width() * 0.86f);
            } else {
                textPaint.setTextAlign(Paint.Align.CENTER);
                textPaint.setColor(0xFF79A7BE);
                textPaint.setTextSize(14f * dp);
                canvas.drawText("+", sr.centerX(), sr.centerY() + 5f * dp, textPaint);
            }
        }

        // 脚踏回收桶（拖近自动弹盖 + 5秒倒计时撤销）
        p.setStyle(Paint.Style.FILL);
        p.setColor(hoverTrash ? 0xFFFBD8D1 : 0xFFE6F4EC);
        canvas.drawRoundRect(trashRect, 12f * dp, 12f * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.8f * dp);
        p.setColor(hoverTrash ? 0xFFE06D58 : 0xFF93C4AE);
        canvas.drawRoundRect(trashRect, 12f * dp, 12f * dp, p);
        p.setStyle(Paint.Style.FILL);

        atlas.drawFrameSimple(canvas, hoverTrash ? "prop_trash_open" : "prop_trash_closed",
                trashRect.centerX(), trashRect.centerY() - 5f * dp, trashRect.height() * 0.64f);

        if (engine.trashUndo != null) {
            long leftMs = Math.max(0L, engine.trashUndo.expireMs - System.currentTimeMillis());
            p.setColor(0xF5FFF9EC);
            canvas.drawRoundRect(trashRect, 12f * dp, 12f * dp, p);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setColor(0xFFB45D14);
            textPaint.setTextSize(11.5f * dp);
            canvas.drawText("↩ " + String.format("%.1fs", leftMs / 1000f), trashRect.centerX(), trashRect.centerY() + 4f * dp, textPaint);
        } else {
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setColor(0xFF3F6D57);
            textPaint.setTextSize(9.5f * dp);
            canvas.drawText("回收5s", trashRect.centerX(), trashRect.bottom - 5f * dp, textPaint);
        }
    }

    private void drawDrawer(Canvas canvas, float dp) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x7A362214);
        canvas.drawRect(0, 0, getWidth(), getHeight(), p);

        p.setColor(0xFFFFFAF2);
        canvas.drawRoundRect(drawerRect, 18f * dp, 18f * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.2f * dp);
        p.setColor(0xFFD9BC96);
        canvas.drawRoundRect(drawerRect, 18f * dp, 18f * dp, p);
        p.setStyle(Paint.Style.FILL);

        String title = drawerMode == 1 ? "🏡 实景装修 · 开罗相性 (" + engine.activeSynergies.size() + "/18)"
                : drawerMode == 2 ? "🧪 创意甜品研发台"
                : drawerMode == 3 ? "🏆 7 日城市甜品大赛"
                : "📚 图鉴 (" + engine.discoveredItems.size() + "/32) · 二周目";
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setColor(0xFF4F2F1A);
        textPaint.setTextSize(15f * dp);
        canvas.drawText(title, drawerRect.left + 14f * dp, drawerRect.top + 30f * dp, textPaint);
        drawBtn(canvas, drawerClose, "✕ 关闭", 0xFFF4E3CC, 0xFF5A3822);

        for (RectF r : drawerItems) r.setEmpty();
        float x0 = drawerRect.left + 12f * dp, y0 = drawerRect.top + 48f * dp;
        float fullW = drawerRect.width() - 24f * dp;
        float cw = (fullW - 8f * dp) / 2f;
        float ch = 66f * dp;

        if (drawerMode == 1) {
            for (int i = 0; i < Math.min(12, BakeryData.FURNITURE.length); i++) {
                BakeryData.FurnitureDef f = BakeryData.FURNITURE[i];
                int col = i % 2, row = i / 2;
                RectF r = drawerItems[i];
                float ry = y0 + row * (ch + 6f * dp);
                if (ry + ch > drawerRect.bottom - 8f * dp) break;
                r.set(x0 + col * (cw + 8f * dp), ry, x0 + col * (cw + 8f * dp) + cw, ry + ch);
                boolean owned = engine.ownedFurniture.contains(f.id);
                p.setColor(owned ? 0xFFF2FBF5 : 0xFFFFFCF7);
                canvas.drawRoundRect(r, 10f * dp, 10f * dp, p);
                atlas.drawFrameSimple(canvas, f.sprite, r.left + 26f * dp, r.centerY(), 42f * dp);
                textPaint.setTextAlign(Paint.Align.LEFT);
                textPaint.setTextSize(11.5f * dp);
                textPaint.setColor(0xFF4F2F1A);
                canvas.drawText(f.name, r.left + 50f * dp, r.top + 24f * dp, textPaint);
                textPaint.setTextSize(10.8f * dp);
                textPaint.setColor(owned ? 0xFF2D7A51 : 0xFFC9781D);
                canvas.drawText(owned ? "✔ 已摆放" : "💰 " + f.cost + " 购入", r.left + 50f * dp, r.top + 45f * dp, textPaint);
            }
        } else if (drawerMode == 2) {
            drawerItems[0].set(x0, y0, x0 + fullW, y0 + 52f * dp);
            drawBtn(canvas, drawerItems[0], "✨ 试配宇治抹茶奶油招牌（💰45）", 0xFFE39B3F, 0xFFFFFFFF);
            drawerItems[1].set(x0, y0 + 62f * dp, x0 + fullW, y0 + 114f * dp);
            drawBtn(canvas, drawerItems[1], "🍓 试配草莓金箔星光特饮（💰45）", 0xFFE68398, 0xFFFFFFFF);
            textPaint.setTextAlign(Paint.Align.LEFT);
            textPaint.setColor(0xFF5A3822);
            textPaint.setTextSize(13f * dp);
            float ry = y0 + 144f * dp;
            canvas.drawText("已研发招牌配方：" + engine.recipes.size() + " 道", x0, ry, textPaint);
            for (int i = 0; i < Math.min(5, engine.recipes.size()); i++) {
                BakeryEngine.Recipe rec = engine.recipes.get(i);
                ry += 26f * dp;
                canvas.drawText("👑 " + rec.name + " · 总分 " + rec.total, x0, ry, textPaint);
            }
        } else if (drawerMode == 3) {
            BakeryData.ContestDef ac = engine.getActiveContest();
            if (ac != null) {
                drawerItems[0].set(x0, y0, x0 + fullW, y0 + 54f * dp);
                drawBtn(canvas, drawerItems[0], "🏆 登台参加【" + ac.name + "】💰" + ac.rewardCoins, 0xFFE39B3F, 0xFFFFFFFF);
            }
            textPaint.setTextAlign(Paint.Align.LEFT);
            textPaint.setColor(0xFF5A3822);
            textPaint.setTextSize(13.5f * dp);
            float ty = y0 + 82f * dp;
            canvas.drawText("🏅 冠军奖杯荣誉墙：" + engine.trophies.size() + " / 6 座", x0, ty, textPaint);
            for (int i = 0; i < BakeryData.CONTESTS.length; i++) {
                BakeryData.ContestDef c = BakeryData.CONTESTS[i];
                ty += 28f * dp;
                boolean won = engine.contestDoneDays.contains(c.id);
                canvas.drawText((won ? "🏆 " : "🔒 ") + c.trophyName + "（第" + c.day + "天）", x0, ty, textPaint);
            }
        } else {
            drawerItems[0].set(x0, y0, x0 + fullW, y0 + 48f * dp);
            drawBtn(canvas, drawerItems[0], "🎨 切换实景主题（当前：" + BakeryData.findTheme(engine.theme).name + "）", 0xFF72BC9E, 0xFFFFFFFF);
            drawerItems[1].set(x0, y0 + 56f * dp, x0 + fullW, y0 + 104f * dp);
            drawBtn(canvas, drawerItems[1], "✨ 开启开罗式二周目继承（保留图鉴与招牌）", 0xFFE68398, 0xFFFFFFFF);
            drawerItems[2].set(x0, y0 + 114f * dp, x0 + cw, y0 + 160f * dp);
            drawBtn(canvas, drawerItems[2], "🍓 鲜果台 Lv." + engine.producerLevels.getOrDefault("fruit", 0), 0xFFE39B3F, 0xFFFFFFFF);
            drawerItems[3].set(x0 + cw + 8f * dp, y0 + 114f * dp, x0 + fullW, y0 + 160f * dp);
            drawBtn(canvas, drawerItems[3], "🎁 礼盒台 Lv." + engine.producerLevels.getOrDefault("gift", 0), 0xFFB47EC8, 0xFFFFFFFF);

            textPaint.setTextAlign(Paint.Align.LEFT);
            textPaint.setColor(0xFF5A3822);
            textPaint.setTextSize(13f * dp);
            canvas.drawText("美食图鉴：" + engine.discoveredItems.size() + "/32 · 开罗相性：" + engine.activeSynergies.size() + "/18", x0, y0 + 194f * dp, textPaint);
        }
    }

    private void drawBtn(Canvas canvas, RectF r, String label, int bg, int fg) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(bg);
        canvas.drawRoundRect(r, 9f, 9f, p);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setColor(fg);
        textPaint.setTextSize(Math.min(34f, r.height() * 0.42f));
        canvas.drawText(label, r.centerX(), r.centerY() + textPaint.getTextSize() * 0.35f, textPaint);
    }

    private void drawTag(Canvas canvas, float x, float y, String txt, float dp) {
        textPaint.setTextSize(10.5f * dp);
        textPaint.setTextAlign(Paint.Align.LEFT);
        float tw = textPaint.measureText(txt) + 16f * dp;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xE6FFFAF2);
        tmpR.set(x, y, x + tw, y + 22f * dp);
        canvas.drawRoundRect(tmpR, 11f * dp, 11f * dp, p);
        textPaint.setColor(0xFF633F27);
        canvas.drawText(txt, x + 8f * dp, y + 15f * dp, textPaint);
    }

    private int cellAt(float x, float y) {
        if (boardRect.isEmpty() || !boardRect.contains(x, y)) return -1;
        int c = Math.max(0, Math.min(6, (int) ((x - boardRect.left) / (boardRect.width() / 7f))));
        int r = Math.max(0, Math.min(6, (int) ((y - boardRect.top) / (boardRect.height() / 7f))));
        return r * 7 + c;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        float x = ev.getX(), y = ev.getY();
        int act = ev.getActionMasked();

        if (drawerMode != 0) {
            if (act == MotionEvent.ACTION_UP) handleDrawerClick(x, y);
            return true;
        }

        if (act == MotionEvent.ACTION_DOWN) {
            if (!tourExpanded && boardRect.contains(x, y)) {
                dragCell = cellAt(x, y);
                dragX = x; dragY = y;
                dragMoved = false;
                return true;
            }
            if (stageViewport.contains(x, y) && !btnTourChip.contains(x, y)) {
                panningScene = true;
                panStartX = x; panStartY = y;
                return true;
            }
            return true;
        } else if (act == MotionEvent.ACTION_MOVE) {
            if (dragCell >= 0) {
                if (Math.hypot(x - dragX, y - dragY) > 14f) dragMoved = true;
                dragX = x; dragY = y;
                BakeryEngine.Cell src = engine.board[dragCell];
                if (dragMoved && src != null && src.kind == BakeryEngine.KIND_ITEM) {
                    hoverTrash = trashRect.contains(x, y);
                    hoverFridge = fridgeRect.contains(x, y);
                }
                return true;
            }
            if (panningScene) {
                scene.panX = Math.max(-110f, Math.min(110f, scene.panX + (x - panStartX)));
                scene.panY = Math.max(-90f, Math.min(90f, scene.panY + (y - panStartY)));
                panStartX = x; panStartY = y;
                return true;
            }
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            if (dragCell >= 0) {
                int from = dragCell;
                dragCell = -1;
                BakeryEngine.Cell src = engine.board[from];
                if (dragMoved && src != null && src.kind == BakeryEngine.KIND_ITEM) {
                    if (fridgeRect.contains(x, y)) {
                        BakeryEngine.ActionResult r = engine.storeInFridge(from);
                        if (r.ok) { audio.select(); showToast("已存入双层保鲜冷柜"); saveDualSlot(); }
                        else { audio.invalid(); showToast("冷柜已满，点冷柜扩容"); }
                    } else if (trashRect.contains(x, y)) {
                        BakeryEngine.ActionResult r = engine.trashItem(from, System.currentTimeMillis());
                        if (r.ok) { audio.land(); showToast(r.message + "（5秒可撤回）"); saveDualSlot(); }
                        else { audio.invalid(); showToast("物品已锁定无法回收"); }
                    } else {
                        int to = cellAt(x, y);
                        if (to >= 0 && to != from) handleMoveOrMerge(from, to);
                    }
                } else {
                    handleBoardTap(from);
                }
                hoverTrash = false; hoverFridge = false; dragMoved = false;
                return true;
            }
            if (panningScene) {
                panningScene = false;
                if (scene.tipJarHit.contains(x, y)) {
                    BakeryEngine.ActionResult r = engine.collectTipJar();
                    if (r.ok) { audio.tileOk(3); showToast(r.message); saveDualSlot(); }
                } else if (scene.rdTableHit.contains(x, y)) {
                    drawerMode = 2;
                } else if (scene.trophyWallHit.contains(x, y)) {
                    drawerMode = 3;
                }
                return true;
            }
            handleChromeTap(x, y);
        }
        return true;
    }

    private void handleBoardTap(int idx) {
        BakeryEngine.Cell cell = engine.board[idx];
        if (cell != null && cell.kind == BakeryEngine.KIND_PRODUCER) {
            BakeryEngine.ActionResult r = engine.tapProducer(idx);
            if (r.ok) { audio.select(); haptics.tap(); saveDualSlot(); }
            else { audio.invalid(); showToast("精力不足！点底栏「早茶」或「次日」回满~"); }
            return;
        }
        if (cell != null && cell.kind == BakeryEngine.KIND_ITEM) {
            if (selectedCell >= 0 && selectedCell != idx) {
                BakeryEngine.Cell prev = engine.board[selectedCell];
                if (prev != null && prev.kind == BakeryEngine.KIND_ITEM && prev.chainIdx == cell.chainIdx && prev.tier == cell.tier) {
                    handleMoveOrMerge(selectedCell, idx);
                    selectedCell = -1;
                    return;
                }
            }
            selectedCell = (selectedCell == idx) ? -1 : idx;
            audio.select();
        } else if (cell == null && selectedCell >= 0) {
            handleMoveOrMerge(selectedCell, idx);
            selectedCell = -1;
        }
    }

    private void handleMoveOrMerge(int from, int to) {
        BakeryEngine.ActionResult r = engine.moveOrMerge(from, to);
        if (!r.ok) return;
        if ("merge".equals(r.action)) {
            audio.popCombo(2);
            haptics.pop();
            if (r.value > 0) showToast("拆开封箱惊喜！获得甜品与金币");
        } else {
            audio.select();
        }
        selectedCell = to;
        saveDualSlot();
    }

    private void handleChromeTap(float x, float y) {
        if (btnBack.contains(x, y)) { audio.select(); saveDualSlot(); onExit.run(); return; }
        if (btnTour.contains(x, y) || btnTourChip.contains(x, y)) { toggleTour(); return; }
        if (btnTea.contains(x, y)) {
            BakeryEngine.ActionResult r = engine.claimMorningTea();
            if (r.ok) { audio.heal(); showToast(r.message); saveDualSlot(); }
            else showToast("今日免费早茶已领完");
            return;
        }
        if (btnNextDay.contains(x, y)) {
            engine.advanceNextDay();
            audio.win();
            showToast("第 " + engine.day + " 营业日开启，精力已回满！");
            saveDualSlot();
            if (engine.getActiveContest() != null) drawerMode = 3;
            return;
        }
        if (btnDecor.contains(x, y)) { audio.select(); drawerMode = 1; return; }
        if (btnRd.contains(x, y)) { audio.select(); drawerMode = 2; return; }
        if (btnContest.contains(x, y)) { audio.select(); drawerMode = 3; return; }
        if (btnAlbum.contains(x, y)) { audio.select(); drawerMode = 4; return; }

        if (tourExpanded) return;

        for (int i = 0; i < Math.min(3, engine.orders.size()); i++) {
            if (orderRects[i].contains(x, y)) {
                BakeryEngine.Order ord = engine.orders.get(i);
                if (engine.canDeliverOrder(ord.uid)) {
                    BakeryEngine.ActionResult r = engine.deliverOrder(ord.uid);
                    if (r.ok) {
                        audio.win();
                        haptics.pop();
                        scene.triggerOrderServed(r.order);
                        showToast("送达 " + r.order.itemName + "！+" + r.order.rewardCoins + "金币 ⚡+" + r.order.energyRefund);
                        saveDualSlot();
                    }
                }
                return;
            }
        }

        if (fridgeRect.contains(x, y)) {
            for (int i = 0; i < fridgeSlotRects.length && i < engine.fridge.size(); i++) {
                if (fridgeSlotRects[i].contains(x, y)) {
                    if (engine.takeFromFridge(i).ok) { audio.select(); saveDualSlot(); }
                    else showToast("盘面暂无空位");
                    return;
                }
            }
            if (selectedCell >= 0) {
                if (engine.storeInFridge(selectedCell).ok) { selectedCell = -1; audio.select(); saveDualSlot(); return; }
            }
            BakeryEngine.ActionResult exp = engine.expandFridge();
            if (exp.ok) { audio.tileOk(3); showToast(exp.message); saveDualSlot(); }
            return;
        }

        if (trashRect.contains(x, y)) {
            if (engine.trashUndo != null) {
                if (engine.undoTrash(System.currentTimeMillis()).ok) { audio.select(); showToast("已 5 秒内无损撤回！"); saveDualSlot(); }
            } else if (selectedCell >= 0) {
                BakeryEngine.ActionResult r = engine.trashItem(selectedCell, System.currentTimeMillis());
                if (r.ok) { selectedCell = -1; audio.land(); showToast(r.message); saveDualSlot(); }
            }
        }
    }

    private void handleDrawerClick(float x, float y) {
        if (!drawerRect.contains(x, y) || drawerClose.contains(x, y)) {
            audio.select();
            drawerMode = 0;
            return;
        }
        if (drawerMode == 1) {
            for (int i = 0; i < Math.min(12, BakeryData.FURNITURE.length); i++) {
                if (drawerItems[i].contains(x, y)) {
                    BakeryEngine.ActionResult r = engine.buyFurniture(BakeryData.FURNITURE[i].id);
                    if (r.ok) {
                        audio.win();
                        scene.highlightSynTimer = 4.0f;
                        showToast("已摆放 " + r.message + (r.value > 0 ? " · 激活新开罗相性！" : ""));
                        saveDualSlot();
                    } else if ("no_coins".equals(r.action)) {
                        audio.invalid(); showToast("需要 💰" + r.value);
                    }
                    return;
                }
            }
        } else if (drawerMode == 2) {
            if (drawerItems[0].contains(x, y)) {
                BakeryEngine.ActionResult r = engine.researchDessert(0, 6, "matcha", "cream", "宇治奶油招牌蛋糕");
                if (r.ok) { audio.win(); showToast("研发成功！总分 " + r.value); saveDualSlot(); }
                else { audio.invalid(); showToast("研发需要 💰45"); }
            } else if (drawerItems[1].contains(x, y)) {
                BakeryEngine.ActionResult r = engine.researchDessert(2, 6, "jam", "gold", "草莓金箔星光特饮");
                if (r.ok) { audio.win(); showToast("研发成功！总分 " + r.value); saveDualSlot(); }
                else { audio.invalid(); showToast("研发需要 💰45"); }
            }
        } else if (drawerMode == 3) {
            BakeryData.ContestDef ac = engine.getActiveContest();
            if (ac != null && drawerItems[0].contains(x, y)) {
                BakeryEngine.ActionResult r = engine.enterContest(ac.id, Math.max(0, engine.signatureRecipeIdx));
                if (r.ok) { audio.win(); showToast("赢得【" + r.trophy.trophyName + "】总分 " + r.trophy.score + "！"); saveDualSlot(); }
            }
        } else if (drawerMode == 4) {
            if (drawerItems[0].contains(x, y)) {
                String nextTh = "french".equals(engine.theme) ? "wood" : "wood".equals(engine.theme) ? "sunroom" : "french";
                BakeryEngine.ActionResult r = engine.selectOrUnlockTheme(nextTh);
                if (r.ok) { audio.win(); showToast("已切换至 " + r.message); saveDualSlot(); }
                else { audio.invalid(); showToast("解锁此主题需要 💰" + r.value); }
            } else if (drawerItems[1].contains(x, y)) {
                engine.resetNewGame(true);
                audio.win();
                showToast("✨ 开启第 " + (engine.ngPlusCount + 1) + " 周目继承！");
                saveDualSlot();
                drawerMode = 0;
            } else if (drawerItems[2].contains(x, y)) {
                BakeryEngine.ActionResult r = engine.upgradeOrUnlockProducer("fruit");
                if (r.ok) { audio.win(); showToast(r.message); saveDualSlot(); }
                else { audio.invalid(); showToast("需要 💰" + r.value); }
            } else if (drawerItems[3].contains(x, y)) {
                BakeryEngine.ActionResult r = engine.upgradeOrUnlockProducer("gift");
                if (r.ok) { audio.win(); showToast(r.message); saveDualSlot(); }
                else { audio.invalid(); showToast("需要 💰" + r.value); }
            }
        }
    }
}
