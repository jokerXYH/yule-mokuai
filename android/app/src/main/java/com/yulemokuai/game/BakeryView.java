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

import java.util.HashMap;
import java.util.Map;

/**
 * 《梦想甜品屋》原生 Android 宣纸手作竖屏单手视图（与网页端 1:1 严格同构）：
 * - 零系统 Emoji：全界面使用 BakeryIcons 统一 1.6dp 单色手作线框图标与 UiUtil 实体压边纸卡；
 * - 完整 6 段竖屏排版：顶栏 → 16:9 实景甜品屋（一键展开全景巡店）→ 3 列订单卡 →
 *   28dp 选中锁定/存冷柜条 → 满宽大格 7×7 合成盘 → 冷柜+5秒撤回回收桶 → 底部 6 键线框导航；
 * - 完整多标签抽屉（家具/18组相性/4台设备/3套主题 · 创意研发 · 7日大赛评委打分 · 图鉴/常客/评星与重看教程）；
 * - 完整 5 步实操聚光灯新手教程（可随时跳过、图鉴随时重看）。
 */
public final class BakeryView extends View implements Choreographer.FrameCallback {
    private static final String SAVE_PREF = "ym_bakery_save_v1";
    private static final String KEY_PRIMARY = "primary";
    private static final String KEY_BACKUP = "backup";
    private static final String KEY_TUT_DONE = "tut_done_v1";

    private static final int PAPER_BG = 0xFFF2ECE0;
    private static final int PAPER_CARD = 0xFFFAF5EB;
    private static final int PAPER_MUTED = 0xFFEDE3CE;
    private static final int INK = 0xFF261D17;
    private static final int INK_SUB = 0xFF5E4D40;
    private static final int INK_MUTED = 0xFF8C7A6B;
    private static final int ACCENT = 0xFFF3C86A;
    private static final int ACCENT_DARK = 0xFFC9852C;

    private static final String[] TUT_TITLES = {
        "轻点石窑烤箱出料",
        "二合一合成升级",
        "飞餐上桌赚金币",
        "保鲜冷柜与 5 秒撤回",
        "巡店收小费与开罗相性"
    };
    private static final String[] TUT_DESCS = {
        "轻点高亮的「石窑烘焙烤箱」，取出烘焙原料。每次出料耗 1 点精力，交单会自动返还精力。",
        "把盘面上两件相同的食材拖到一起，或依次轻点，即可二合一升级。在封箱旁合成还能震开礼盒。",
        "备齐甜品后轻点「上餐」，甜品会飞到上方实景餐桌，客人品尝后付款、涨好感并返还精力。",
        "暂时用不到的高阶成品可拖入底部冷柜保鲜；误丢进回收桶 5 秒内可撤回，长按棋子可上锁。",
        "点「巡店」可放大赏店并点小费罐收金币；底栏可装修激活 18 组相性、研发招牌并参加 7 日大赛。"
    };
    private static final String[] TUT_HINTS = {
        "请轻点左上角烤箱",
        "请完成一次二合一合成",
        "请轻点高亮订单的「上餐」",
        "了解后继续下一步",
        "随时可在「图鉴」里重看教程"
    };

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
    private final RectF selBarRect = new RectF();
    private final RectF selLockBtn = new RectF();
    private final RectF selFridgeBtn = new RectF();
    private final RectF boardRect = new RectF();
    private final RectF fridgeRect = new RectF();
    private final RectF fridgeExpandBtn = new RectF();
    private final RectF trashRect = new RectF();
    private final RectF bottomNavRect = new RectF();

    private final RectF btnBack = new RectF();
    private final RectF btnTour = new RectF();
    private final RectF btnTourChip = new RectF();
    private final RectF[] navBtns = new RectF[6]; // 0早茶 1次日 2装修 3研发 4大赛 5图鉴
    private final RectF[] orderRects = { new RectF(), new RectF(), new RectF() };
    private final RectF[] fridgeSlotRects = new RectF[6];

    // 抽屉区域
    private final RectF drawerRect = new RectF();
    private final RectF drawerClose = new RectF();
    private final RectF[] drawerTabs = { new RectF(), new RectF(), new RectF(), new RectF() };
    private final RectF[] drawerItems = new RectF[12];
    private final RectF tmpR = new RectF();

    // 5 步实操新手教程区域
    private final RectF tutSpotRect = new RectF();
    private final RectF tutCardRect = new RectF();
    private final RectF tutSkipBtn = new RectF();
    private final RectF tutNextBtn = new RectF();

    private float topInset = 0f, bottomInset = 0f;
    private boolean running = false;
    private long lastNs = 0L;

    private boolean tourExpanded = false;
    private int selectedCell = -1;
    private int dragCell = -1;
    private float dragX = 0f, dragY = 0f;
    private boolean dragMoved = false;
    private long downTimeMs = 0L;
    private boolean longPressHandled = false;
    private boolean hoverTrash = false, hoverFridge = false;
    private boolean panningScene = false;
    private float panStartX = 0f, panStartY = 0f;
    private String toastMsg = "";
    private float toastTimer = 0f;

    // 抽屉与标签页状态：drawerMode 0=关,1=装修,2=研发,3=大赛,4=图鉴；drawerTab 0..3
    private int drawerMode = 0;
    private int drawerTab = 0;
    private int rdChain = 0, rdTier = 5, rdTop1 = 0, rdTop2 = 1;

    // 新手教程步骤：-1=关闭, 0..4=引导中
    private int tutStep = -1;

    public BakeryView(Context ctx, GamePrefs prefs, GameAudio audio, GameHaptics haptics, Runnable onExit) {
        super(ctx);
        this.audio = audio;
        this.haptics = haptics;
        this.onExit = onExit;
        this.saveSp = ctx.getApplicationContext().getSharedPreferences(SAVE_PREF, Context.MODE_PRIVATE);

        for (int i = 0; i < navBtns.length; i++) navBtns[i] = new RectF();
        for (int i = 0; i < fridgeSlotRects.length; i++) fridgeSlotRects[i] = new RectF();
        for (int i = 0; i < drawerItems.length; i++) drawerItems[i] = new RectF();

        this.engine = new BakeryEngine(20261221);
        loadDualSlotSave();
        this.atlas = new BakeryAtlasManager(ctx);
        this.scene = new BakerySceneEngine(engine, atlas);
        textPaint.setTypeface(UiUtil.sansBold());
        setLayerType(LAYER_TYPE_HARDWARE, null);

        if (!saveSp.getBoolean(KEY_TUT_DONE, false)) {
            tutStep = 0;
        }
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
        toastTimer = 2.3f;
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

    private void startTutorial(boolean force) {
        if (!force && saveSp.getBoolean(KEY_TUT_DONE, false)) return;
        if (tourExpanded) toggleTour();
        drawerMode = 0;
        setTutorialStep(0);
    }

    private void setTutorialStep(int step) {
        tutStep = step;
        if (step < 0 || step >= TUT_TITLES.length) {
            finishTutorial(false);
            return;
        }
        if (step == 2) ensureTutorialReadyOrder();
        updateTutorialRects();
    }

    private void finishTutorial(boolean skipped) {
        tutStep = -1;
        saveSp.edit().putBoolean(KEY_TUT_DONE, true).apply();
        showToast(skipped ? "已跳过新手引导，可在图鉴中重看" : "新手引导完成，祝甜品屋生意兴隆");
    }

    private void ensureTutorialReadyOrder() {
        for (BakeryEngine.Order o : engine.orders) {
            if (engine.canDeliverOrder(o.uid)) return;
        }
        BakeryEngine.Cell pick = null;
        for (BakeryEngine.Cell c : engine.board) {
            if (c != null && c.kind == BakeryEngine.KIND_ITEM && (pick == null || c.tier > pick.tier)) pick = c;
        }
        if (pick == null || engine.orders.isEmpty()) return;
        BakeryData.ItemDef def = BakeryData.getItem(pick.chainIdx, pick.tier);
        BakeryEngine.Order old = engine.orders.get(0);
        engine.orders.set(0, new BakeryEngine.Order(
                old.uid, old.customerId, old.customerName, old.isVip,
                pick.chainIdx, pick.tier, def.key, def.name,
                Math.max(24, Math.round(def.price * 1.8f)), old.rewardRep, 18, old.isHot));
    }

    private void onTutorialEvent(String evt) {
        if (tutStep < 0) return;
        if (tutStep == 0 && "spawn".equals(evt)) setTutorialStep(1);
        else if (tutStep == 1 && "merge".equals(evt)) setTutorialStep(2);
        else if (tutStep == 2 && "deliver".equals(evt)) setTutorialStep(3);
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
        float pad = 8f * dp;

        // 1. 顶栏（44dp）
        float topH = topInset + 44f * dp;
        topBarRect.set(0, 0, w, topH);
        float bh = 28f * dp;
        float by = topH - 8f * dp - bh;
        btnBack.set(pad, by, pad + 30f * dp, by + bh);
        btnTour.set(w - pad - 58f * dp, by, w - pad, by + bh);

        // 2. 底部 6 键手作线框导航栏（50dp）
        float navH = 50f * dp + bottomInset;
        bottomNavRect.set(0, h - navH, w, h);
        float navBtnW = (w - pad * 2f - 5f * 5f * dp) / 6f;
        float navTop = bottomNavRect.top + 4f * dp;
        float navBot = bottomNavRect.top + 45f * dp;
        for (int i = 0; i < 6; i++) {
            float x = pad + i * (navBtnW + 5f * dp);
            navBtns[i].set(x, navTop, x + navBtnW, navBot);
        }

        float bodyH = bottomNavRect.top - topH;

        if (tourExpanded) {
            stageViewport.set(0, topH, w, bottomNavRect.top);
            playPanel.setEmpty();
            selBarRect.setEmpty();
            boardRect.setEmpty();
            fridgeRect.setEmpty();
            trashRect.setEmpty();
            for (RectF r : orderRects) r.setEmpty();
        } else {
            float dockH = 56f * dp;
            float ordH = 66f * dp;
            float selH = 28f * dp;
            float maxBoardSide = Math.min(w - pad * 2f, bodyH * 0.48f);
            float stageH = Math.max(148f * dp, Math.min(w * 0.54f, bodyH - maxBoardSide - ordH - selH - dockH - 26f * dp));

            stageViewport.set(0, topH, w, topH + stageH);
            playPanel.set(0, stageViewport.bottom, w, bottomNavRect.top);

            float ordTop = stageViewport.bottom + 6f * dp;
            float ow = (w - pad * 2f - 12f * dp) / 3f;
            for (int i = 0; i < 3; i++) {
                float ox = pad + i * (ow + 6f * dp);
                orderRects[i].set(ox, ordTop, ox + ow, ordTop + ordH);
            }

            float selTop = ordTop + ordH + 5f * dp;
            selBarRect.set(pad, selTop, w - pad, selTop + selH);
            selFridgeBtn.set(selBarRect.right - 56f * dp, selBarRect.top + 4f * dp, selBarRect.right - 6f * dp, selBarRect.bottom - 4f * dp);
            selLockBtn.set(selFridgeBtn.left - 48f * dp, selBarRect.top + 4f * dp, selFridgeBtn.left - 6f * dp, selBarRect.bottom - 4f * dp);

            float dockTop = bottomNavRect.top - dockH - 5f * dp;
            float trashW = 68f * dp;
            fridgeRect.set(pad, dockTop, w - pad - trashW - 6f * dp, dockTop + dockH);
            trashRect.set(fridgeRect.right + 6f * dp, dockTop, w - pad, dockTop + dockH);

            float expW = 34f * dp;
            fridgeExpandBtn.set(fridgeRect.right - expW - 4f * dp, fridgeRect.centerY() - 16f * dp + 2f * dp, fridgeRect.right - 4f * dp, fridgeRect.centerY() + 16f * dp + 2f * dp);

            float slotLeft = fridgeRect.left + dockH * 0.80f;
            float slotAvail = Math.max(60f * dp, fridgeExpandBtn.left - slotLeft - 4f * dp);
            float slotSz = Math.min(36f * dp, (slotAvail - 16f * dp) / 5f);
            for (int i = 0; i < fridgeSlotRects.length; i++) {
                float sx = slotLeft + i * (slotSz + 3.5f * dp);
                if (sx + slotSz <= fridgeExpandBtn.left - 3f * dp) {
                    fridgeSlotRects[i].set(sx, fridgeRect.centerY() - slotSz * 0.5f + 2f * dp, sx + slotSz, fridgeRect.centerY() + slotSz * 0.5f + 2f * dp);
                } else {
                    fridgeSlotRects[i].setEmpty();
                }
            }

            float boardTopAvail = selBarRect.bottom + 5f * dp;
            float availBoardH = dockTop - boardTopAvail - 5f * dp;
            float bSide = Math.max(180f * dp, Math.min(w - pad * 2f, availBoardH));
            float bx = (w - bSide) * 0.5f;
            float by2 = boardTopAvail + (availBoardH - bSide) * 0.5f;
            boardRect.set(bx, by2, bx + bSide, by2 + bSide);
        }

        btnTourChip.set(stageViewport.right - 72f * dp, stageViewport.bottom - 28f * dp, stageViewport.right - 8f * dp, stageViewport.bottom - 6f * dp);

        float dh = Math.min(h * 0.78f, 560f * dp);
        drawerRect.set(pad, h - dh - bottomInset, w - pad, h - bottomInset - pad);
        drawerClose.set(drawerRect.right - 60f * dp, drawerRect.top + 10f * dp, drawerRect.right - 10f * dp, drawerRect.top + 36f * dp);

        updateTutorialRects();
    }

    private void updateTutorialRects() {
        if (tutStep < 0 || getWidth() <= 0) return;
        float dp = Math.min(getResources().getDisplayMetrics().density, getWidth() / 360f);
        boolean cardAtBottom = true;

        if (tutStep == 0 && !boardRect.isEmpty()) {
            float cell = boardRect.width() / 7f;
            tutSpotRect.set(boardRect.left - 3f * dp, boardRect.top - 3f * dp, boardRect.left + cell + 3f * dp, boardRect.top + cell + 3f * dp);
        } else if (tutStep == 1 && !boardRect.isEmpty()) {
            float cell = boardRect.width() / 7f;
            Map<String, Integer> seen = new HashMap<>();
            int p0 = -1, p1 = -1;
            for (int i = 0; i < 49; i++) {
                BakeryEngine.Cell c = engine.board[i];
                if (c == null || c.kind != BakeryEngine.KIND_ITEM || c.tier >= BakeryData.MAX_TIER) continue;
                String k = c.chainIdx + "_" + c.tier;
                if (seen.containsKey(k)) { p0 = seen.get(k); p1 = i; break; }
                seen.put(k, i);
            }
            if (p0 >= 0) {
                int minC = Math.min(p0 % 7, p1 % 7), maxC = Math.max(p0 % 7, p1 % 7);
                int minR = Math.min(p0 / 7, p1 / 7), maxR = Math.max(p0 / 7, p1 / 7);
                tutSpotRect.set(boardRect.left + minC * cell - 3f * dp, boardRect.top + minR * cell - 3f * dp,
                        boardRect.left + (maxC + 1) * cell + 3f * dp, boardRect.top + (maxR + 1) * cell + 3f * dp);
            } else {
                tutSpotRect.set(boardRect.left, boardRect.top, boardRect.right, boardRect.top + cell * 2f);
            }
        } else if (tutStep == 2) {
            RectF tgt = orderRects[0];
            for (int i = 0; i < Math.min(3, engine.orders.size()); i++) {
                if (engine.canDeliverOrder(engine.orders.get(i).uid)) { tgt = orderRects[i]; break; }
            }
            tutSpotRect.set(tgt.left - 3f * dp, tgt.top - 3f * dp, tgt.right + 3f * dp, tgt.bottom + 3f * dp);
        } else if (tutStep == 3) {
            tutSpotRect.set(fridgeRect.left - 3f * dp, fridgeRect.top - 3f * dp, trashRect.right + 3f * dp, trashRect.bottom + 3f * dp);
            cardAtBottom = false;
        } else {
            tutSpotRect.set(stageViewport.left + 4f * dp, stageViewport.top + 4f * dp, stageViewport.right - 4f * dp, stageViewport.bottom - 4f * dp);
        }

        float cardH = 128f * dp;
        float cyTop = cardAtBottom ? (bottomNavRect.top - cardH - 12f * dp) : (topBarRect.bottom + 18f * dp);
        tutCardRect.set(12f * dp, cyTop, getWidth() - 12f * dp, cyTop + cardH);
        tutSkipBtn.set(tutCardRect.right - 76f * dp, tutCardRect.top + 10f * dp, tutCardRect.right - 12f * dp, tutCardRect.top + 34f * dp);
        tutNextBtn.set(tutCardRect.right - 84f * dp, tutCardRect.bottom - 38f * dp, tutCardRect.right - 12f * dp, tutCardRect.bottom - 10f * dp);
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
        // 长按 450ms 自动上锁/解锁
        if (dragCell >= 0 && !dragMoved && !longPressHandled && (System.currentTimeMillis() - downTimeMs) >= 450L) {
            BakeryEngine.Cell c = engine.board[dragCell];
            if (c != null && c.kind == BakeryEngine.KIND_ITEM) {
                longPressHandled = true;
                BakeryEngine.ActionResult lk = engine.toggleLock(dragCell);
                if (lk.ok) {
                    audio.select();
                    haptics.tap();
                    showToast(lk.value == 1 ? "已上锁，防止误回收" : "已解除锁定");
                    saveDualSlot();
                }
                dragCell = -1;
            }
        }
        invalidate();
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float dp = Math.min(getResources().getDisplayMetrics().density, Math.max(1f, getWidth() / 360f));

        // 1) 上区 16:9 2.5D 实景甜品屋
        scene.render(canvas, stageViewport);
        drawQuietTag(canvas, stageViewport.left + 8f * dp, stageViewport.top + 6f * dp,
                BakeryData.findTheme(engine.theme).name + " · 相性 " + engine.activeSynergies.size() + "/18", dp, false);
        drawQuietTag(canvas, stageViewport.right - 8f * dp, stageViewport.top + 6f * dp,
                BakeryData.WEATHERS[engine.weatherIdx].name, dp, true);
        drawPaperBtn(canvas, btnTourChip, tourExpanded ? "回到合成" : "展开巡店", PAPER_CARD, INK, dp, 11f * dp);

        // 2) 中部工作区
        if (!tourExpanded && !playPanel.isEmpty()) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(PAPER_BG);
            canvas.drawRect(playPanel, p);
            p.setColor(INK);
            canvas.drawRect(0, playPanel.top, getWidth(), playPanel.top + 1.5f * dp, p);

            drawOrders(canvas, dp);
            drawSelectionBar(canvas, dp);
            drawBoard(canvas, dp);
            drawDock(canvas, dp);
        }

        // 3) 顶栏 & 底部 6 键手作线框导航栏
        drawTopBar(canvas, dp);
        drawBottomNav(canvas, dp);

        // 4) 轻提示条
        if (toastTimer > 0f && !toastMsg.isEmpty()) {
            textPaint.setTypeface(UiUtil.sansBold());
            textPaint.setTextSize(11.5f * dp);
            textPaint.setTextAlign(Paint.Align.CENTER);
            float tw = Math.min(getWidth() - 28f * dp, textPaint.measureText(toastMsg) + 24f * dp);
            float cx = getWidth() * 0.5f;
            float cy = stageViewport.top + 38f * dp;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xEB261D17);
            tmpR.set(cx - tw * 0.5f, cy - 13f * dp, cx + tw * 0.5f, cy + 13f * dp);
            canvas.drawRoundRect(tmpR, 8f * dp, 8f * dp, p);
            textPaint.setColor(PAPER_CARD);
            canvas.drawText(toastMsg, cx, cy + 4f * dp, textPaint);
        }

        // 5) 宣纸抽屉与 5 步实操新手教程
        if (drawerMode != 0) drawDrawer(canvas, dp);
        if (tutStep >= 0 && drawerMode == 0) drawTutorial(canvas, dp);
    }

    private void drawTopBar(Canvas canvas, float dp) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(PAPER_CARD);
        canvas.drawRect(topBarRect, p);
        p.setColor(INK);
        canvas.drawRect(0, topBarRect.bottom - 1.5f * dp, topBarRect.right, topBarRect.bottom, p);

        // 左返回键（线框箭头）
        UiUtil.drawPaperCard(canvas, btnBack, 8f * dp, PAPER_CARD, INK, 1.5f * dp, 2f * dp, p);
        BakeryIcons.draw(canvas, BakeryIcons.BACK, btnBack.centerX(), btnBack.centerY(), 15f * dp, INK, p);

        // 右巡店键（线框放大镜 + 汉字）
        UiUtil.drawPaperCard(canvas, btnTour, 8f * dp, ACCENT, INK, 1.5f * dp, 2f * dp, p);
        BakeryIcons.draw(canvas, BakeryIcons.SEARCH, btnTour.left + 14f * dp, btnTour.centerY(), 12.5f * dp, INK, p);
        textPaint.setTypeface(UiUtil.sansBold());
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setColor(INK);
        textPaint.setTextSize(11.5f * dp);
        canvas.drawText(tourExpanded ? "合成" : "巡店", btnTour.left + 24f * dp, btnTour.centerY() + 4f * dp, textPaint);

        // 居中 4 项安静等宽数值（零 Emoji）
        String[] todNames = {"晨", "午", "暮", "夜"};
        int tid = engine.timeOfDay < 0.35f ? 0 : engine.timeOfDay < 0.65f ? 1 : engine.timeOfDay < 0.84f ? 2 : 3;
        float x = btnBack.right + 10f * dp;
        float cy = btnBack.centerY();
        textPaint.setTextSize(11.5f * dp);
        textPaint.setColor(INK_SUB);
        String dayStr = "第" + engine.day + "天·" + todNames[tid];
        canvas.drawText(dayStr, x, cy + 4f * dp, textPaint);
        x += textPaint.measureText(dayStr) + 12f * dp;

        x = drawStatItem(canvas, x, cy, BakeryIcons.COIN, String.valueOf(engine.coins), dp);
        x = drawStatItem(canvas, x, cy, BakeryIcons.STAR, String.valueOf(engine.reputation), dp);
        drawStatItem(canvas, x, cy, BakeryIcons.BOLT, String.valueOf(engine.energy), dp);
    }

    private float drawStatItem(Canvas c, float x, float cy, int icon, String val, float dp) {
        BakeryIcons.draw(c, icon, x + 6f * dp, cy, 12.5f * dp, INK_SUB, p);
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setColor(INK);
        textPaint.setTextSize(12f * dp);
        c.drawText(val, x + 15f * dp, cy + 4f * dp, textPaint);
        return x + 15f * dp + textPaint.measureText(val) + 11f * dp;
    }

    private void drawBottomNav(Canvas canvas, float dp) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFEAE1D0);
        canvas.drawRect(bottomNavRect, p);
        p.setColor(INK);
        canvas.drawRect(0, bottomNavRect.top, getWidth(), bottomNavRect.top + 1.5f * dp, p);

        int[] icons = { BakeryIcons.TEA, BakeryIcons.MOON, BakeryIcons.HOUSE, BakeryIcons.FLASK, BakeryIcons.TROPHY, BakeryIcons.BOOK };
        String[] labels = { "早茶", "次日", "装修", "研发", engine.getActiveContest() != null ? "开赛" : "大赛", "图鉴" };

        for (int i = 0; i < 6; i++) {
            RectF r = navBtns[i];
            boolean isNext = (i == 1);
            boolean disabled = (i == 0 && engine.morningTeaClaimed);
            int bg = isNext ? ACCENT : PAPER_CARD;
            int fg = disabled ? INK_MUTED : INK;
            UiUtil.drawPaperCard(canvas, r, 8f * dp, bg, INK, 1.4f * dp, 2f * dp, p);
            BakeryIcons.draw(canvas, icons[i], r.centerX(), r.top + 14.5f * dp, 15f * dp, fg, p);
            textPaint.setTypeface(UiUtil.sansBold());
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setColor(fg);
            textPaint.setTextSize(10f * dp);
            canvas.drawText(labels[i], r.centerX(), r.bottom - 5.5f * dp, textPaint);

            if (i == 4 && engine.getActiveContest() != null) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(UiUtil.CINNABAR);
                canvas.drawCircle(r.right - 7f * dp, r.top + 7f * dp, 3.2f * dp, p);
            }
        }
    }

    private void drawOrders(Canvas canvas, float dp) {
        int n = Math.min(3, engine.orders.size());
        for (int i = 0; i < n; i++) {
            RectF r = orderRects[i];
            if (r.isEmpty()) continue;
            BakeryEngine.Order ord = engine.orders.get(i);
            boolean ready = engine.canDeliverOrder(ord.uid);

            UiUtil.drawPaperCard(canvas, r, 10f * dp, PAPER_CARD,
                    ready ? INK : 0x48261D17, 1.5f * dp, ready ? 2f * dp : 1f * dp, p);

            float iconSz = Math.min(34f * dp, r.height() * 0.54f);
            tmpR.set(r.left + 5f * dp, r.top + 5f * dp, r.left + 5f * dp + iconSz, r.top + 5f * dp + iconSz);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFEFE6D6);
            canvas.drawRoundRect(tmpR, 7f * dp, 7f * dp, p);
            atlas.drawFrameSimple(canvas, ord.itemKey, tmpR.centerX(), tmpR.centerY(), iconSz * 0.92f);

            textPaint.setTypeface(UiUtil.sansBold());
            textPaint.setTextAlign(Paint.Align.LEFT);
            textPaint.setTextSize(10.5f * dp);
            textPaint.setColor(INK);
            canvas.drawText((ord.isVip ? "[贵] " : "") + ord.customerName, tmpR.right + 5f * dp, r.top + 16f * dp, textPaint);
            textPaint.setTextSize(9.8f * dp);
            textPaint.setColor(INK_SUB);
            canvas.drawText(ord.rewardCoins + "金 · +" + ord.energyRefund + "精", tmpR.right + 5f * dp, r.top + 31f * dp, textPaint);

            tmpR.set(r.left + 5f * dp, r.bottom - 21f * dp, r.right - 5f * dp, r.bottom - 4.5f * dp);
            p.setStyle(Paint.Style.FILL);
            p.setColor(ready ? ACCENT : PAPER_MUTED);
            canvas.drawRoundRect(tmpR, 6f * dp, 6f * dp, p);
            if (ready) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.3f * dp);
                p.setColor(INK);
                canvas.drawRoundRect(tmpR, 6f * dp, 6f * dp, p);
                p.setStyle(Paint.Style.FILL);
            }
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTextSize(10.2f * dp);
            textPaint.setColor(ready ? INK : INK_SUB);
            canvas.drawText(ready ? "上餐" : ord.itemName, tmpR.centerX(), tmpR.centerY() + 3.5f * dp, textPaint);
        }
    }

    private void drawSelectionBar(Canvas canvas, float dp) {
        if (selBarRect.isEmpty()) return;
        UiUtil.drawPaperCard(canvas, selBarRect, 8f * dp, PAPER_CARD, 0x30261D17, 1f * dp, 0f, p);
        BakeryEngine.Cell sel = (selectedCell >= 0 && selectedCell < 49) ? engine.board[selectedCell] : null;
        textPaint.setTypeface(UiUtil.sansBold());
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setTextSize(10.8f * dp);
        if (sel != null && sel.kind == BakeryEngine.KIND_ITEM) {
            BakeryData.ItemDef def = BakeryData.getItem(sel.chainIdx, sel.tier);
            textPaint.setColor(INK);
            canvas.drawText(def.name + " · Lv." + sel.tier + (sel.locked ? " [已锁]" : ""),
                    selBarRect.left + 8f * dp, selBarRect.centerY() + 4f * dp, textPaint);
            drawPaperBtn(canvas, selLockBtn, sel.locked ? "解锁" : "锁定", PAPER_CARD, INK, dp, 10f * dp);
            drawPaperBtn(canvas, selFridgeBtn, "存冷柜", ACCENT, INK, dp, 10f * dp);
        } else {
            textPaint.setColor(INK_SUB);
            canvas.drawText("点设备出料，同级二合一升级，长按棋子上锁",
                    selBarRect.left + 8f * dp, selBarRect.centerY() + 4f * dp, textPaint);
        }
    }

    private void drawBoard(Canvas canvas, float dp) {
        if (boardRect.isEmpty()) return;
        UiUtil.drawPaperCard(canvas, boardRect, 12f * dp, PAPER_MUTED, 0x40261D17, 1.4f * dp, 0f, p);
        float cellSz = boardRect.width() / 7f;
        for (int r = 0; r < 7; r++) {
            for (int c = 0; c < 7; c++) {
                int idx = r * 7 + c;
                float x = boardRect.left + c * cellSz;
                float y = boardRect.top + r * cellSz;
                float pad = cellSz * 0.055f;
                tmpR.set(x + pad, y + pad, x + cellSz - pad, y + cellSz - pad);
                p.setStyle(Paint.Style.FILL);
                p.setColor((r + c) % 2 == 0 ? PAPER_CARD : 0xFFF1E7D6);
                canvas.drawRoundRect(tmpR, cellSz * 0.14f, cellSz * 0.14f, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(idx == selectedCell ? 2.6f * dp : 1f);
                p.setColor(idx == selectedCell ? ACCENT_DARK : 0x24261D17);
                canvas.drawRoundRect(tmpR, cellSz * 0.14f, cellSz * 0.14f, p);
            }
        }
        p.setStyle(Paint.Style.FILL);

        for (int i = 0; i < 49; i++) {
            if (dragMoved && i == dragCell) continue;
            BakeryEngine.Cell cell = engine.board[i];
            if (cell == null) continue;
            drawCellEntity(canvas, cell, boardRect.left + (i % 7 + 0.5f) * cellSz, boardRect.top + (i / 7 + 0.5f) * cellSz, cellSz);
        }
        if (dragMoved && dragCell >= 0 && engine.board[dragCell] != null) {
            drawCellEntity(canvas, engine.board[dragCell], dragX, dragY, cellSz * 1.15f);
        }
    }

    private void drawCellEntity(Canvas canvas, BakeryEngine.Cell cell, float cx, float cy, float cellSz) {
        if (cell.kind == BakeryEngine.KIND_PRODUCER) {
            BakeryData.ProducerDef pd = BakeryData.findProducer(cell.producerId);
            if (pd == null) return;
            p.setColor(0x24C9852C);
            canvas.drawCircle(cx, cy, cellSz * 0.38f, p);
            atlas.drawFrameSimple(canvas, pd.sprite, cx, cy, cellSz * 0.88f);
            drawMiniBadge(canvas, cx + cellSz * 0.28f, cy - cellSz * 0.28f, "L" + engine.producerLevels.getOrDefault(pd.id, 1), ACCENT_DARK, cellSz * 0.17f);
            drawMiniBadge(canvas, cx - cellSz * 0.28f, cy + cellSz * 0.28f, "出", UiUtil.BAMBOO, cellSz * 0.16f);
        } else if (cell.kind == BakeryEngine.KIND_OBSTACLE) {
            String key = cell.obstacleLevel == 1 ? "prop_cardboard_box" : cell.obstacleLevel == 2 ? "prop_crate_box" : "prop_mystery_box";
            atlas.drawFrameSimple(canvas, key, cx, cy, cellSz * 0.86f);
            drawMiniBadge(canvas, cx + cellSz * 0.27f, cy + cellSz * 0.27f, String.valueOf(cell.hp), UiUtil.CINNABAR, cellSz * 0.16f);
        } else {
            BakeryData.ItemDef def = BakeryData.getItem(cell.chainIdx, cell.tier);
            for (BakeryEngine.Order o : engine.orders) {
                if (o.chainIdx == cell.chainIdx && o.tier == cell.tier) {
                    p.setColor(0x58F3C86A);
                    canvas.drawCircle(cx, cy, cellSz * 0.41f, p);
                    break;
                }
            }
            atlas.drawFrameSimple(canvas, def.key, cx, cy, cellSz * 0.84f);
            drawMiniBadge(canvas, cx + cellSz * 0.28f, cy + cellSz * 0.28f, String.valueOf(cell.tier), BakeryData.CHAINS[cell.chainIdx].color, cellSz * 0.16f);
            if (cell.locked) drawMiniBadge(canvas, cx - cellSz * 0.28f, cy - cellSz * 0.28f, "锁", 0xFF4A3B30, cellSz * 0.16f);
        }
    }

    private void drawMiniBadge(Canvas canvas, float cx, float cy, String txt, int bg, float r) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(bg);
        canvas.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.4f);
        p.setColor(PAPER_CARD);
        canvas.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.FILL);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setColor(PAPER_CARD);
        textPaint.setTextSize(r * 1.12f);
        canvas.drawText(txt, cx, cy + r * 0.38f, textPaint);
    }

    private void drawDock(Canvas canvas, float dp) {
        if (fridgeRect.isEmpty()) return;
        UiUtil.drawPaperCard(canvas, fridgeRect, 10f * dp, hoverFridge ? 0xFFD8E9EE : 0xFFE7F0F2,
                hoverFridge ? INK : 0xFF6B8894, 1.5f * dp, 0f, p);

        float fIconSz = fridgeRect.height() * 0.82f;
        atlas.drawFrameSimple(canvas, "prop_fridge", fridgeRect.left + fIconSz * 0.52f, fridgeRect.centerY(), fIconSz);

        textPaint.setTextAlign(Paint.Align.RIGHT);
        textPaint.setColor(0xFF466470);
        textPaint.setTextSize(9.5f * dp);
        canvas.drawText(engine.fridge.size() + "/" + engine.fridgeCapacity, fridgeRect.right - 6f * dp, fridgeRect.top + 11f * dp, textPaint);

        for (int i = 0; i < fridgeSlotRects.length && i < engine.fridgeCapacity; i++) {
            RectF sr = fridgeSlotRects[i];
            if (sr.isEmpty()) continue;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xCCFFFFFF);
            canvas.drawRoundRect(sr, 7f * dp, 7f * dp, p);
            if (i < engine.fridge.size()) {
                BakeryEngine.Cell it = engine.fridge.get(i);
                atlas.drawFrameSimple(canvas, BakeryData.getItem(it.chainIdx, it.tier).key, sr.centerX(), sr.centerY(), sr.width() * 0.86f);
            } else {
                textPaint.setTextAlign(Paint.Align.CENTER);
                textPaint.setColor(0xFF6B8894);
                textPaint.setTextSize(13f * dp);
                canvas.drawText("+", sr.centerX(), sr.centerY() + 4.5f * dp, textPaint);
            }
        }
        if (engine.fridgeCapacity < BakeryData.MAX_FRIDGE_SLOTS) {
            drawPaperBtn(canvas, fridgeExpandBtn, "+扩", PAPER_CARD, INK, dp, 10f * dp);
        }

        // 脚踏回收桶
        UiUtil.drawPaperCard(canvas, trashRect, 10f * dp, hoverTrash ? 0xFFF8E5E2 : PAPER_CARD,
                hoverTrash ? UiUtil.CINNABAR : 0x58261D17, 1.5f * dp, 0f, p);
        atlas.drawFrameSimple(canvas, hoverTrash ? "prop_trash_open" : "prop_trash_closed",
                trashRect.centerX(), trashRect.centerY() - 5f * dp, trashRect.height() * 0.60f);

        if (engine.trashUndo != null) {
            long leftMs = Math.max(0L, engine.trashUndo.expireMs - System.currentTimeMillis());
            UiUtil.drawPaperCard(canvas, trashRect, 10f * dp, ACCENT, INK, 1.5f * dp, 0f, p);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setColor(INK);
            textPaint.setTextSize(11f * dp);
            canvas.drawText("撤回 " + String.format("%.1fs", leftMs / 1000f), trashRect.centerX(), trashRect.centerY() + 4f * dp, textPaint);
        } else {
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setColor(INK_SUB);
            textPaint.setTextSize(9.5f * dp);
            canvas.drawText("回收 5s", trashRect.centerX(), trashRect.bottom - 5f * dp, textPaint);
        }
    }

    private void drawTutorial(Canvas canvas, float dp) {
        updateTutorialRects();
        // 柔和四周暗幕（避开高亮聚光灯矩形）
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x66201B18);
        canvas.drawRect(0, 0, getWidth(), tutSpotRect.top, p);
        canvas.drawRect(0, tutSpotRect.bottom, getWidth(), getHeight(), p);
        canvas.drawRect(0, tutSpotRect.top, tutSpotRect.left, tutSpotRect.bottom, p);
        canvas.drawRect(tutSpotRect.right, tutSpotRect.top, getWidth(), tutSpotRect.bottom, p);

        // 焦糖赭金聚光灯框
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.6f * dp);
        p.setColor(ACCENT_DARK);
        canvas.drawRoundRect(tutSpotRect, 12f * dp, 12f * dp, p);
        p.setStyle(Paint.Style.FILL);

        // 店长宣纸手账教学卡片
        UiUtil.drawPaperCard(canvas, tutCardRect, 14f * dp, PAPER_CARD, INK, 2f * dp, 4f * dp, p);
        float avCx = tutCardRect.left + 28f * dp;
        float avCy = tutCardRect.top + 28f * dp;
        p.setColor(PAPER_MUTED);
        canvas.drawCircle(avCx, avCy, 17f * dp, p);
        atlas.drawFrameSimple(canvas, "char_mgr_head", avCx, avCy + 1f * dp, 30f * dp);
        atlas.drawFrameSimple(canvas, "face_normal", avCx, avCy + 1f * dp, 30f * dp);

        textPaint.setTypeface(UiUtil.sansBold());
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setColor(INK_MUTED);
        textPaint.setTextSize(10f * dp);
        canvas.drawText("新手引导 · " + (tutStep + 1) + "/5", avCx + 24f * dp, tutCardRect.top + 20f * dp, textPaint);

        textPaint.setTypeface(UiUtil.serifBold());
        textPaint.setColor(INK);
        textPaint.setTextSize(15f * dp);
        canvas.drawText(TUT_TITLES[tutStep], avCx + 24f * dp, tutCardRect.top + 38f * dp, textPaint);

        // 随时跳过按钮
        drawPaperBtn(canvas, tutSkipBtn, "跳过教程", PAPER_BG, INK_SUB, dp, 10.5f * dp);

        // 两行清晰教学正文
        textPaint.setTypeface(UiUtil.sansBold());
        textPaint.setColor(INK_SUB);
        textPaint.setTextSize(11.5f * dp);
        drawWrappedText(canvas, TUT_DESCS[tutStep], tutCardRect.left + 14f * dp, tutCardRect.top + 62f * dp, tutCardRect.width() - 28f * dp, 17f * dp);

        textPaint.setColor(ACCENT_DARK);
        textPaint.setTextSize(11f * dp);
        canvas.drawText(TUT_HINTS[tutStep], tutCardRect.left + 14f * dp, tutCardRect.bottom - 18f * dp, textPaint);

        if (tutStep == 3 || tutStep == 4) {
            drawPaperBtn(canvas, tutNextBtn, tutStep == 4 ? "开始营业" : "下一步", ACCENT, INK, dp, 11.5f * dp);
        }
    }

    private void drawWrappedText(Canvas c, String text, float x, float y, float maxW, float lineH) {
        int start = 0;
        float curY = y;
        while (start < text.length()) {
            int count = textPaint.breakText(text, start, text.length(), true, maxW, null);
            if (count <= 0) break;
            c.drawText(text, start, start + count, x, curY, textPaint);
            start += count;
            curY += lineH;
        }
    }

    private void drawDrawer(Canvas canvas, float dp) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x73201B18);
        canvas.drawRect(0, 0, getWidth(), getHeight(), p);

        UiUtil.drawPaperCard(canvas, drawerRect, 16f * dp, PAPER_BG, INK, 2f * dp, 0f, p);
        tmpR.set(drawerRect.left + 2f, drawerRect.top + 2f, drawerRect.right - 2f, drawerRect.top + 46f * dp);
        p.setStyle(Paint.Style.FILL);
        p.setColor(PAPER_CARD);
        canvas.drawRoundRect(tmpR, 14f * dp, 14f * dp, p);
        p.setColor(INK);
        canvas.drawRect(drawerRect.left, drawerRect.top + 46f * dp, drawerRect.right, drawerRect.top + 47.5f * dp, p);

        String title = drawerMode == 1 ? "店铺装修与相性"
                : drawerMode == 2 ? "创意甜品研发台"
                : drawerMode == 3 ? "城市甜品大赛与奖杯墙"
                : "图鉴、常客与周目";
        textPaint.setTypeface(UiUtil.serifBold());
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setColor(INK);
        textPaint.setTextSize(16f * dp);
        canvas.drawText(title, drawerRect.left + 14f * dp, drawerRect.top + 30f * dp, textPaint);
        drawPaperBtn(canvas, drawerClose, "关闭", PAPER_CARD, INK, dp, 11.5f * dp);

        for (RectF r : drawerTabs) r.setEmpty();
        for (RectF r : drawerItems) r.setEmpty();

        float x0 = drawerRect.left + 12f * dp;
        float fullW = drawerRect.width() - 24f * dp;
        float yContent = drawerRect.top + 56f * dp;

        if (drawerMode == 1) {
            String[] tLabels = { "家具(12)", "相性(" + engine.activeSynergies.size() + "/18)", "设备(4)", "主题(3)" };
            drawDrawerTabRow(canvas, x0, yContent, fullW, tLabels, dp);
            float gy = yContent + 34f * dp;
            float cw = (fullW - 8f * dp) / 2f;

            if (drawerTab == 0) {
                float ch = 62f * dp;
                for (int i = 0; i < Math.min(12, BakeryData.FURNITURE.length); i++) {
                    BakeryData.FurnitureDef f = BakeryData.FURNITURE[i];
                    float ry = gy + (i / 2) * (ch + 6f * dp);
                    if (ry + ch > drawerRect.bottom - 8f * dp) break;
                    RectF r = drawerItems[i];
                    r.set(x0 + (i % 2) * (cw + 8f * dp), ry, x0 + (i % 2) * (cw + 8f * dp) + cw, ry + ch);
                    boolean owned = engine.ownedFurniture.contains(f.id);
                    UiUtil.drawPaperCard(canvas, r, 10f * dp, PAPER_CARD, owned ? UiUtil.BAMBOO : 0x40261D17, 1.4f * dp, 0f, p);
                    atlas.drawFrameSimple(canvas, f.sprite, r.left + 24f * dp, r.centerY(), 38f * dp);
                    textPaint.setTypeface(UiUtil.sansBold());
                    textPaint.setTextAlign(Paint.Align.LEFT);
                    textPaint.setTextSize(11f * dp);
                    textPaint.setColor(INK);
                    canvas.drawText(f.name, r.left + 46f * dp, r.top + 24f * dp, textPaint);
                    textPaint.setTextSize(10.5f * dp);
                    textPaint.setColor(owned ? UiUtil.BAMBOO : ACCENT_DARK);
                    canvas.drawText(owned ? "已摆入" : f.cost + " 金币购入", r.left + 46f * dp, r.top + 44f * dp, textPaint);
                }
            } else if (drawerTab == 1) {
                float ch = 50f * dp;
                for (int i = 0; i < Math.min(12, BakeryData.SYNERGIES.length); i++) {
                    BakeryData.SynergyDef syn = BakeryData.SYNERGIES[i];
                    float ry = gy + (i / 2) * (ch + 6f * dp);
                    if (ry + ch > drawerRect.bottom - 8f * dp) break;
                    RectF r = drawerItems[i];
                    r.set(x0 + (i % 2) * (cw + 8f * dp), ry, x0 + (i % 2) * (cw + 8f * dp) + cw, ry + ch);
                    boolean act = engine.activeSynergies.contains(syn);
                    UiUtil.drawPaperCard(canvas, r, 9f * dp, act ? 0xFFFFFBF2 : PAPER_CARD, act ? ACCENT_DARK : 0x35261D17, 1.3f * dp, 0f, p);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                    textPaint.setColor(act ? INK : INK_SUB);
                    textPaint.setTextSize(11f * dp);
                    canvas.drawText(syn.name, r.left + 8f * dp, r.top + 20f * dp, textPaint);
                    textPaint.setColor(act ? UiUtil.BAMBOO : INK_MUTED);
                    textPaint.setTextSize(10f * dp);
                    canvas.drawText(syn.desc, r.left + 8f * dp, r.top + 38f * dp, textPaint);
                }
            } else if (drawerTab == 2) {
                float ch = 74f * dp;
                for (int i = 0; i < BakeryData.PRODUCERS.length; i++) {
                    BakeryData.ProducerDef pr = BakeryData.PRODUCERS[i];
                    int lv = engine.producerLevels.getOrDefault(pr.id, 0);
                    int cost = lv == 0 ? pr.unlockCost : (lv < 4 ? pr.upgradeCosts[lv] : 0);
                    RectF r = drawerItems[i];
                    r.set(x0 + (i % 2) * (cw + 8f * dp), gy + (i / 2) * (ch + 8f * dp), x0 + (i % 2) * (cw + 8f * dp) + cw, gy + (i / 2) * (ch + 8f * dp) + ch);
                    UiUtil.drawPaperCard(canvas, r, 10f * dp, PAPER_CARD, lv > 0 ? UiUtil.BAMBOO : 0x40261D17, 1.4f * dp, 0f, p);
                    atlas.drawFrameSimple(canvas, pr.sprite, r.left + 26f * dp, r.centerY(), 42f * dp);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                    textPaint.setColor(INK);
                    textPaint.setTextSize(11.5f * dp);
                    canvas.drawText(pr.name, r.left + 50f * dp, r.top + 28f * dp, textPaint);
                    textPaint.setColor(lv >= 4 ? UiUtil.BAMBOO : ACCENT_DARK);
                    textPaint.setTextSize(10.5f * dp);
                    canvas.drawText(lv >= 4 ? "已满级 Lv.4" : lv == 0 ? cost + " 金币解锁" : "Lv." + lv + " · " + cost + "金升", r.left + 50f * dp, r.top + 50f * dp, textPaint);
                }
            } else {
                float ch = 76f * dp;
                for (int i = 0; i < BakeryData.THEMES.length; i++) {
                    BakeryData.ThemeDef th = BakeryData.THEMES[i];
                    boolean cur = engine.theme.equals(th.id);
                    boolean unl = engine.unlockedThemes.contains(th.id);
                    RectF r = drawerItems[i];
                    r.set(x0, gy + i * (ch + 8f * dp), x0 + fullW, gy + i * (ch + 8f * dp) + ch);
                    UiUtil.drawPaperCard(canvas, r, 10f * dp, cur ? 0xFFFFFBF2 : PAPER_CARD, cur ? ACCENT_DARK : 0x40261D17, 1.5f * dp, 0f, p);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                    textPaint.setColor(INK);
                    textPaint.setTextSize(13f * dp);
                    canvas.drawText(th.name, r.left + 12f * dp, r.top + 26f * dp, textPaint);
                    textPaint.setColor(INK_SUB);
                    textPaint.setTextSize(11f * dp);
                    canvas.drawText(th.desc, r.left + 12f * dp, r.top + 48f * dp, textPaint);
                    textPaint.setTextAlign(Paint.Align.RIGHT);
                    textPaint.setColor(cur ? UiUtil.BAMBOO : ACCENT_DARK);
                    textPaint.setTextSize(11.5f * dp);
                    canvas.drawText(cur ? "当前使用" : unl ? "点击切换" : th.cost + " 金币解锁", r.right - 12f * dp, r.centerY() + 4f * dp, textPaint);
                }
            }
        } else if (drawerMode == 2) {
            // 创意研发台（可切基底链/阶数/2种辅料 + 配方列表）
            float bw = (fullW - 8f * dp) / 2f;
            drawerItems[0].set(x0, yContent, x0 + bw, yContent + 40f * dp);
            drawPaperBtn(canvas, drawerItems[0], "基底：" + BakeryData.CHAINS[rdChain].name + " Lv." + rdTier, PAPER_CARD, INK, dp, 11.5f * dp);
            drawerItems[1].set(x0 + bw + 8f * dp, yContent, x0 + fullW, yContent + 40f * dp);
            drawPaperBtn(canvas, drawerItems[1], "辅料：" + BakeryData.TOPPINGS[rdTop1].name.substring(0, 2) + "+" + BakeryData.TOPPINGS[rdTop2].name.substring(0, 2), PAPER_CARD, INK, dp, 11.5f * dp);
            drawerItems[2].set(x0, yContent + 48f * dp, x0 + fullW, yContent + 90f * dp);
            drawPaperBtn(canvas, drawerItems[2], "开始调配打分（45 金币）", ACCENT, INK, dp, 12.5f * dp);

            float ry = yContent + 114f * dp;
            textPaint.setTextAlign(Paint.Align.LEFT);
            textPaint.setColor(INK);
            textPaint.setTextSize(12.5f * dp);
            canvas.drawText("已研发配方 (" + engine.recipes.size() + ")", x0, ry, textPaint);
            for (int i = 0; i < Math.min(5, engine.recipes.size()); i++) {
                BakeryEngine.Recipe rec = engine.recipes.get(i);
                ry += 28f * dp;
                textPaint.setColor(i == engine.signatureRecipeIdx ? ACCENT_DARK : INK_SUB);
                textPaint.setTextSize(11.5f * dp);
                canvas.drawText((i == engine.signatureRecipeIdx ? "[招牌] " : "") + rec.name + " · 总分 " + rec.total
                        + "（口" + rec.taste + " 香" + rec.aroma + " 颜" + rec.visual + "）", x0, ry, textPaint);
            }
        } else if (drawerMode == 3) {
            BakeryData.ContestDef ac = engine.getActiveContest();
            if (ac != null) {
                drawerItems[0].set(x0, yContent, x0 + fullW, yContent + 46f * dp);
                drawPaperBtn(canvas, drawerItems[0], "登台参加「" + ac.name + "」（奖金 " + ac.rewardCoins + " 金币）", ACCENT, INK, dp, 12f * dp);
            }
            float ty = yContent + 70f * dp;
            textPaint.setTextAlign(Paint.Align.LEFT);
            textPaint.setColor(INK);
            textPaint.setTextSize(13f * dp);
            canvas.drawText("冠军奖杯荣誉墙 (" + engine.trophies.size() + "/6)", x0, ty, textPaint);
            for (int i = 0; i < BakeryData.CONTESTS.length; i++) {
                BakeryData.ContestDef c = BakeryData.CONTESTS[i];
                ty += 30f * dp;
                boolean won = engine.contestDoneDays.contains(c.id);
                textPaint.setColor(won ? ACCENT_DARK : INK_MUTED);
                textPaint.setTextSize(12f * dp);
                canvas.drawText((won ? "[已夺冠] " : "[未开启] ") + c.trophyName + " · " + c.name + "（第" + c.day + "天）", x0, ty, textPaint);
            }
        } else {
            String[] tLabels = { "美食(" + engine.discoveredItems.size() + "/32)", "常客(15)", "评星与教程" };
            drawDrawerTabRow(canvas, x0, yContent, fullW, tLabels, dp);
            float gy = yContent + 34f * dp;
            float cw = (fullW - 8f * dp) / 2f;

            if (drawerTab == 0) {
                float ch = 54f * dp;
                int shown = 0;
                for (BakeryData.ChainDef chDef : BakeryData.CHAINS) {
                    for (BakeryData.ItemDef it : chDef.items) {
                        if (shown >= 12) break;
                        float ry = gy + (shown / 2) * (ch + 6f * dp);
                        if (ry + ch > drawerRect.bottom - 8f * dp) break;
                        tmpR.set(x0 + (shown % 2) * (cw + 8f * dp), ry, x0 + (shown % 2) * (cw + 8f * dp) + cw, ry + ch);
                        boolean seen = engine.discoveredItems.contains(it.key);
                        UiUtil.drawPaperCard(canvas, tmpR, 9f * dp, PAPER_CARD, seen ? UiUtil.BAMBOO : 0x30261D17, 1.2f * dp, 0f, p);
                        atlas.drawFrame(canvas, it.key, tmpR.left + 22f * dp, tmpR.centerY(), 34f * dp, 34f * dp, seen ? 255 : 65, 1f, 1f, 0f);
                        textPaint.setTextAlign(Paint.Align.LEFT);
                        textPaint.setColor(seen ? INK : INK_MUTED);
                        textPaint.setTextSize(11f * dp);
                        canvas.drawText(seen ? it.name : "未解锁", tmpR.left + 42f * dp, tmpR.top + 22f * dp, textPaint);
                        textPaint.setColor(INK_MUTED);
                        textPaint.setTextSize(10f * dp);
                        canvas.drawText(chDef.name + " Lv." + it.tier, tmpR.left + 42f * dp, tmpR.top + 39f * dp, textPaint);
                        shown++;
                    }
                }
            } else if (drawerTab == 1) {
                float ch = 56f * dp;
                for (int i = 0; i < Math.min(10, BakeryData.CUSTOMERS.length); i++) {
                    BakeryData.CustomerDef cust = BakeryData.CUSTOMERS[i];
                    float ry = gy + (i / 2) * (ch + 6f * dp);
                    if (ry + ch > drawerRect.bottom - 8f * dp) break;
                    tmpR.set(x0 + (i % 2) * (cw + 8f * dp), ry, x0 + (i % 2) * (cw + 8f * dp) + cw, ry + ch);
                    UiUtil.drawPaperCard(canvas, tmpR, 9f * dp, PAPER_CARD, 0x35261D17, 1.2f * dp, 0f, p);
                    atlas.drawFrameSimple(canvas, "char_" + cust.id + "_head", tmpR.left + 22f * dp, tmpR.centerY(), 34f * dp);
                    atlas.drawFrameSimple(canvas, "face_normal", tmpR.left + 22f * dp, tmpR.centerY(), 34f * dp);
                    int fav = engine.customerFavor.getOrDefault(cust.id, 0);
                    int lv = Math.min(5, fav / 100 + 1);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                    textPaint.setColor(INK);
                    textPaint.setTextSize(11f * dp);
                    canvas.drawText(cust.name + " · Lv." + lv, tmpR.left + 42f * dp, tmpR.top + 22f * dp, textPaint);
                    textPaint.setColor(INK_SUB);
                    textPaint.setTextSize(9.8f * dp);
                    canvas.drawText(cust.stories[lv - 1], tmpR.left + 42f * dp, tmpR.top + 40f * dp, textPaint);
                }
            } else {
                int stars = engine.computeStarCount();
                textPaint.setTextAlign(Paint.Align.LEFT);
                textPaint.setColor(INK);
                textPaint.setTextSize(14f * dp);
                canvas.drawText("当前店铺评星：" + stars + " 星 · 第 " + (engine.ngPlusCount + 1) + " 周目", x0, gy + 18f * dp, textPaint);
                textPaint.setColor(INK_SUB);
                textPaint.setTextSize(11.5f * dp);
                canvas.drawText("累计营业 " + engine.day + " 天，已交付 " + engine.totalDelivered + " 单。", x0, gy + 42f * dp, textPaint);

                drawerItems[0].set(x0, gy + 60f * dp, x0 + fullW, gy + 104f * dp);
                drawPaperBtn(canvas, drawerItems[0], "重看新手教程（5 步实操引导）", PAPER_CARD, INK, dp, 12f * dp);
                drawerItems[1].set(x0, gy + 114f * dp, x0 + fullW, gy + 158f * dp);
                drawPaperBtn(canvas, drawerItems[1], "开启开罗式二周目继承（保留图鉴与招牌）", ACCENT, INK, dp, 12f * dp);
            }
        }
    }

    private void drawDrawerTabRow(Canvas canvas, float x0, float y, float fullW, String[] labels, float dp) {
        float tw = (fullW - (labels.length - 1) * 6f * dp) / labels.length;
        for (int i = 0; i < labels.length; i++) {
            drawerTabs[i].set(x0 + i * (tw + 6f * dp), y, x0 + i * (tw + 6f * dp) + tw, y + 28f * dp);
            drawPaperBtn(canvas, drawerTabs[i], labels[i], drawerTab == i ? ACCENT : PAPER_CARD, INK, dp, 10.8f * dp);
        }
    }

    private void drawPaperBtn(Canvas canvas, RectF r, String label, int bg, int fg, float dp, float ts) {
        UiUtil.drawPaperCard(canvas, r, 8f * dp, bg, INK, 1.4f * dp, 2f * dp, p);
        textPaint.setTypeface(UiUtil.sansBold());
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setColor(fg);
        textPaint.setTextSize(ts);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        canvas.drawText(label, r.centerX(), r.centerY() - (fm.ascent + fm.descent) * 0.5f, textPaint);
    }

    private void drawQuietTag(Canvas canvas, float edgeX, float y, String txt, float dp, boolean alignRight) {
        textPaint.setTypeface(UiUtil.sansBold());
        textPaint.setTextSize(10.2f * dp);
        textPaint.setTextAlign(Paint.Align.LEFT);
        float tw = textPaint.measureText(txt) + 14f * dp;
        float x = alignRight ? (edgeX - tw) : edgeX;
        tmpR.set(x, y, x + tw, y + 20f * dp);
        UiUtil.drawPaperCard(canvas, tmpR, 6f * dp, 0xEAFAF5EB, 0x40261D17, 1f * dp, 0f, p);
        textPaint.setColor(0xFF4A3B30);
        canvas.drawText(txt, x + 7f * dp, y + 13.5f * dp, textPaint);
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

        // 新手教程浮层优先处理「跳过教程」与「下一步/开始营业」；步骤 0/1/2 允许直接穿透操作高亮目标！
        if (tutStep >= 0) {
            if (act == MotionEvent.ACTION_UP) {
                if (tutSkipBtn.contains(x, y)) { audio.select(); finishTutorial(true); return true; }
                if ((tutStep == 3 || tutStep == 4) && tutNextBtn.contains(x, y)) {
                    audio.select();
                    if (tutStep == 3) setTutorialStep(4);
                    else finishTutorial(false);
                    return true;
                }
            }
            if (tutStep == 3 || tutStep == 4 || tutCardRect.contains(x, y)) {
                return true;
            }
        }

        if (act == MotionEvent.ACTION_DOWN) {
            if (!tourExpanded && boardRect.contains(x, y)) {
                dragCell = cellAt(x, y);
                dragX = x; dragY = y;
                dragMoved = false;
                longPressHandled = false;
                downTimeMs = System.currentTimeMillis();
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
                        if (r.ok) { audio.select(); showToast("已存入保鲜冷柜"); saveDualSlot(); }
                        else { audio.invalid(); showToast("冷柜已满，可点扩容"); }
                    } else if (trashRect.contains(x, y)) {
                        BakeryEngine.ActionResult r = engine.trashItem(from, System.currentTimeMillis());
                        if (r.ok) { audio.land(); showToast(r.message + "，5 秒内可撤回"); saveDualSlot(); }
                        else { audio.invalid(); showToast("物品已上锁，无法回收"); }
                    } else {
                        int to = cellAt(x, y);
                        if (to >= 0 && to != from) handleMoveOrMerge(from, to);
                    }
                } else if (!longPressHandled) {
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
                    drawerMode = 2; drawerTab = 0;
                } else if (scene.trophyWallHit.contains(x, y)) {
                    drawerMode = 3; drawerTab = 0;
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
            if (r.ok) { audio.select(); haptics.tap(); saveDualSlot(); onTutorialEvent("spawn"); }
            else { audio.invalid(); showToast("精力不足，点底栏「早茶」或「次日」回满"); }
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
            if (r.value > 0) showToast("拆开封箱获得甜品与金币");
            selectedCell = to;
            saveDualSlot();
            onTutorialEvent("merge");
            return;
        }
        audio.select();
        selectedCell = to;
        saveDualSlot();
    }

    private void handleChromeTap(float x, float y) {
        if (btnBack.contains(x, y)) { audio.select(); saveDualSlot(); onExit.run(); return; }
        if (btnTour.contains(x, y) || btnTourChip.contains(x, y)) { toggleTour(); return; }
        if (navBtns[0].contains(x, y)) {
            BakeryEngine.ActionResult r = engine.claimMorningTea();
            if (r.ok) { audio.heal(); showToast("享用早茶，恢复 40 点精力"); saveDualSlot(); }
            else showToast("今日早茶已领完");
            return;
        }
        if (navBtns[1].contains(x, y)) {
            engine.advanceNextDay();
            audio.win();
            showToast("第 " + engine.day + " 营业日开启，精力已回满");
            saveDualSlot();
            if (engine.getActiveContest() != null) { drawerMode = 3; drawerTab = 0; }
            return;
        }
        if (navBtns[2].contains(x, y)) { audio.select(); drawerMode = 1; drawerTab = 0; return; }
        if (navBtns[3].contains(x, y)) { audio.select(); drawerMode = 2; drawerTab = 0; return; }
        if (navBtns[4].contains(x, y)) { audio.select(); drawerMode = 3; drawerTab = 0; return; }
        if (navBtns[5].contains(x, y)) { audio.select(); drawerMode = 4; drawerTab = 0; return; }

        if (tourExpanded) return;

        // 选中操作条按钮（锁定 / 存冷柜）
        if (selectedCell >= 0 && engine.board[selectedCell] != null && engine.board[selectedCell].kind == BakeryEngine.KIND_ITEM) {
            if (selLockBtn.contains(x, y)) {
                BakeryEngine.ActionResult lk = engine.toggleLock(selectedCell);
                if (lk.ok) { audio.select(); showToast(lk.value == 1 ? "已上锁" : "已解锁"); saveDualSlot(); }
                return;
            }
            if (selFridgeBtn.contains(x, y)) {
                if (engine.storeInFridge(selectedCell).ok) { selectedCell = -1; audio.select(); showToast("已存入保鲜冷柜"); saveDualSlot(); }
                else showToast("冷柜已满，可点扩容");
                return;
            }
        }

        // 订单卡上餐
        for (int i = 0; i < Math.min(3, engine.orders.size()); i++) {
            if (orderRects[i].contains(x, y)) {
                BakeryEngine.Order ord = engine.orders.get(i);
                if (engine.canDeliverOrder(ord.uid)) {
                    BakeryEngine.ActionResult r = engine.deliverOrder(ord.uid);
                    if (r.ok) {
                        audio.win();
                        haptics.pop();
                        scene.triggerOrderServed(r.order);
                        showToast("已送上" + r.order.itemName + "，获 " + r.order.rewardCoins + " 金币");
                        saveDualSlot();
                        onTutorialEvent("deliver");
                    }
                }
                return;
            }
        }

        // 冷柜槽与扩容
        if (fridgeRect.contains(x, y)) {
            if (fridgeExpandBtn.contains(x, y)) {
                BakeryEngine.ActionResult exp = engine.expandFridge();
                if (exp.ok) { audio.tileOk(3); showToast(exp.message); saveDualSlot(); }
                else showToast("扩容冷柜需要 " + exp.value + " 金币");
                return;
            }
            for (int i = 0; i < fridgeSlotRects.length && i < engine.fridge.size(); i++) {
                if (fridgeSlotRects[i].contains(x, y)) {
                    if (engine.takeFromFridge(i).ok) { audio.select(); saveDualSlot(); }
                    else showToast("盘面暂无空位");
                    return;
                }
            }
            if (selectedCell >= 0 && engine.storeInFridge(selectedCell).ok) {
                selectedCell = -1; audio.select(); saveDualSlot();
            }
            return;
        }

        // 回收桶撤回 / 丢弃
        if (trashRect.contains(x, y)) {
            if (engine.trashUndo != null) {
                if (engine.undoTrash(System.currentTimeMillis()).ok) { audio.select(); showToast("已撤回回收物品"); saveDualSlot(); }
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
        for (int t = 0; t < drawerTabs.length; t++) {
            if (!drawerTabs[t].isEmpty() && drawerTabs[t].contains(x, y)) {
                audio.select();
                drawerTab = t;
                return;
            }
        }

        if (drawerMode == 1) {
            if (drawerTab == 0) {
                for (int i = 0; i < Math.min(12, BakeryData.FURNITURE.length); i++) {
                    if (!drawerItems[i].isEmpty() && drawerItems[i].contains(x, y)) {
                        BakeryEngine.ActionResult r = engine.buyFurniture(BakeryData.FURNITURE[i].id);
                        if (r.ok) {
                            audio.win(); scene.highlightSynTimer = 4.0f;
                            showToast("已摆放" + r.message + (r.value > 0 ? "，激活新相性" : ""));
                            saveDualSlot();
                        } else if ("no_coins".equals(r.action)) {
                            audio.invalid(); showToast("需要 " + r.value + " 金币");
                        }
                        return;
                    }
                }
            } else if (drawerTab == 2) {
                for (int i = 0; i < BakeryData.PRODUCERS.length; i++) {
                    if (!drawerItems[i].isEmpty() && drawerItems[i].contains(x, y)) {
                        BakeryEngine.ActionResult r = engine.upgradeOrUnlockProducer(BakeryData.PRODUCERS[i].id);
                        if (r.ok) { audio.win(); showToast(r.message); saveDualSlot(); }
                        else if ("no_coins".equals(r.action)) { audio.invalid(); showToast("需要 " + r.value + " 金币"); }
                        return;
                    }
                }
            } else if (drawerTab == 3) {
                for (int i = 0; i < BakeryData.THEMES.length; i++) {
                    if (!drawerItems[i].isEmpty() && drawerItems[i].contains(x, y)) {
                        BakeryEngine.ActionResult r = engine.selectOrUnlockTheme(BakeryData.THEMES[i].id);
                        if (r.ok) { audio.win(); showToast("已切换至" + r.message); saveDualSlot(); }
                        else if ("no_coins".equals(r.action)) { audio.invalid(); showToast("解锁需要 " + r.value + " 金币"); }
                        return;
                    }
                }
            }
        } else if (drawerMode == 2) {
            if (drawerItems[0].contains(x, y)) {
                audio.select();
                rdTier++;
                if (rdTier > 8) { rdTier = 5; rdChain = (rdChain + 1) % 4; }
            } else if (drawerItems[1].contains(x, y)) {
                audio.select();
                rdTop2 = (rdTop2 + 1) % BakeryData.TOPPINGS.length;
                if (rdTop2 == rdTop1) rdTop1 = (rdTop1 + 1) % BakeryData.TOPPINGS.length;
            } else if (drawerItems[2].contains(x, y)) {
                BakeryEngine.ActionResult r = engine.researchDessert(rdChain, rdTier,
                        BakeryData.TOPPINGS[rdTop1].id, BakeryData.TOPPINGS[rdTop2].id, "");
                if (r.ok) { audio.win(); showToast("研发完成「" + r.recipe.name + "」，总分 " + r.value); saveDualSlot(); }
                else { audio.invalid(); showToast("研发需要 45 金币"); }
            }
        } else if (drawerMode == 3) {
            BakeryData.ContestDef ac = engine.getActiveContest();
            if (ac != null && drawerItems[0].contains(x, y)) {
                BakeryEngine.ActionResult r = engine.enterContest(ac.id, Math.max(0, engine.signatureRecipeIdx));
                if (r.ok) { audio.win(); showToast("赢得「" + r.trophy.trophyName + "」，总分 " + r.trophy.score); saveDualSlot(); }
            }
        } else if (drawerMode == 4 && drawerTab == 2) {
            if (drawerItems[0].contains(x, y)) {
                audio.select();
                startTutorial(true);
            } else if (drawerItems[1].contains(x, y)) {
                engine.resetNewGame(true);
                audio.win();
                showToast("第 " + (engine.ngPlusCount + 1) + " 周目启程，已继承全部图鉴与招牌");
                saveDualSlot();
                drawerMode = 0;
            }
        }
    }
}
