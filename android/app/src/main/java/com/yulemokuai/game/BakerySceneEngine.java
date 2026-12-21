package com.yulemokuai.game;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 原生 Android 2.5D 实景店铺核心模块集合（RigRenderer + AgentBehaviorEngine + IsoSceneLayer）：
 * 零每帧 Paint/Rect 分配、Y 深度精确排序、20 位独立活人分段骨骼微动画、7 阶段顾客行为树、
 * 甜品分口递减贴图、黄铜风铃阻尼摇摆、小费罐亮金光、开罗金色相性连线与昼夜暖灯渲染。
 */
public final class BakerySceneEngine {
    public static final class Agent {
        public int uid;
        public String id, name, propKey, idleAct, quote;
        public boolean isStaff, isVip, showTag, moving;
        public float u, v, homeU, homeV, workU, workV;
        public float targetU, targetV;
        public boolean hasTarget;
        public float facingTarget = 1f, facingSmooth = 1f;
        public float walkPhase, phaseOffset, blinkTimer;
        public int expr; // 0=normal,1=happy,2=starry,3=yawn
        public String state = "idle";
        public float stateTimer;
        public String seatId;
        public int eatBitesLeft;
        public String carryingItemKey;
        public String bubbleText = "";
        public float bubbleTimer;
    }

    public static final class FlyingItem {
        public String itemKey, seatId;
        public float fromX, fromY, toU, toV, t;
        public int custUid;
    }

    public static final class TablePlate {
        public String itemKey;
        public int stage; // 0=full, 1=half, 2=empty
    }

    public static final class Particle {
        public float u, v, vx, vy, t, dur;
        public String text;
        public int color;
    }

    private static final class DrawItem {
        float y;
        int kind; // 0=kitchen, 1=furn, 2=shiba, 3=agent
        String key;
        float x, sc, oy;
        Agent agent;
        BakeryData.FurnitureDef furn;
    }

    private final BakeryEngine engine;
    private final BakeryAtlasManager atlas;
    private final Random rng = new Random(2026);

    public final List<Agent> staff = new ArrayList<>();
    public final List<Agent> customers = new ArrayList<>();
    private final Map<String, Integer> seatRes = new HashMap<>();
    private final Map<String, TablePlate> tablePlates = new HashMap<>();
    private final List<FlyingItem> flyingItems = new ArrayList<>();
    private final List<Particle> particles = new ArrayList<>();
    private final List<DrawItem> drawPool = new ArrayList<>(64);
    private int drawCount = 0;

    public float zoom = 1.0f;
    public float panX = 0f, panY = 0f;
    public float time = 0f;
    public float highlightSynTimer = 0f;
    private float doorBellSwing = 0f, doorBellVel = 0f;
    private float cameraFlash = 0f;
    private boolean shibaVisible = false;
    private float shibaU = 0.72f, shibaV = 0.62f;

    // 预分配复用绘制工具，严格零 GC 抖动
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint synPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bgPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF bgRect = new RectF();
    private final RectF tmpRect = new RectF();
    private final float[] tmpPt = new float[2];
    private final float[] tmpPt2 = new float[2];
    public final RectF tipJarHit = new RectF();
    public final RectF rdTableHit = new RectF();
    public final RectF trophyWallHit = new RectF();

    public BakerySceneEngine(BakeryEngine engine, BakeryAtlasManager atlas) {
        this.engine = engine;
        this.atlas = atlas;
        synPaint.setStyle(Paint.Style.STROKE);
        synPaint.setPathEffect(new DashPathEffect(new float[]{12f, 8f}, 0f));
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(true);
        for (int i = 0; i < 64; i++) drawPool.add(new DrawItem());
        initStaff();
        syncInitialCustomers();
    }

    private void initStaff() {
        staff.clear();
        for (int i = 0; i < BakeryData.STAFF.length; i++) {
            BakeryData.StaffDef s = BakeryData.STAFF[i];
            Agent a = new Agent();
            a.uid = 100 + i;
            a.id = s.id;
            a.name = s.name;
            a.propKey = s.propKey;
            a.isStaff = true;
            a.u = a.homeU = s.homeU;
            a.v = a.homeV = s.homeV;
            a.workU = s.workU;
            a.workV = s.workV;
            a.phaseOffset = i * 1.3f;
            a.blinkTimer = 2.0f + i * 0.6f;
            a.stateTimer = 1.6f + i * 0.7f;
            staff.add(a);
        }
    }

    private void syncInitialCustomers() {
        customers.clear();
        seatRes.clear();
        if (!engine.orders.isEmpty()) {
            Agent c = spawnCustomer(engine.orders.get(0).customerId, true);
            if (c != null) {
                BakeryData.FurnitureDef seat = BakeryData.findFurniture("booth_1");
                if (seat != null) {
                    seatRes.put(seat.id, c.uid);
                    c.seatId = seat.id;
                    c.u = seat.u - 0.04f;
                    c.v = seat.v + 0.05f;
                    c.state = "wait_meal";
                    c.stateTimer = 4.0f;
                }
            }
        }
        if (engine.orders.size() > 1) {
            spawnCustomer(engine.orders.get(1).customerId, false);
        }
    }

    private Agent spawnCustomer(String custId, boolean skipEntrance) {
        for (Agent c : customers) if (c.id.equals(custId) && !"leave".equals(c.state)) return null;
        BakeryData.CustomerDef def = BakeryData.findCustomer(custId);
        Agent a = new Agent();
        a.uid = 500 + rng.nextInt(90000);
        a.id = def.id;
        a.name = def.name;
        a.isVip = def.isVip();
        a.idleAct = def.idleAct;
        a.propKey = def.propKey;
        a.quote = def.quote;
        a.showTag = true;
        a.u = skipEntrance ? 0.64f : 0.93f;
        a.v = skipEntrance ? 0.54f : 0.62f;
        a.facingTarget = -1f;
        a.facingSmooth = -1f;
        a.phaseOffset = rng.nextFloat() * 6.28f;
        a.blinkTimer = 2.2f + rng.nextFloat() * 2.5f;
        a.state = skipEntrance ? "wait_meal" : "window_peek";
        a.stateTimer = skipEntrance ? 4.0f : 1.4f;
        if (!skipEntrance) { a.bubbleText = "哇，好香呀~"; a.bubbleTimer = 1.8f; }
        customers.add(a);
        return a;
    }

    public void triggerOrderServed(BakeryEngine.Order ord) {
        Agent cust = null;
        for (Agent c : customers) {
            if (c.id.equals(ord.customerId) && !"leave".equals(c.state)) { cust = c; break; }
        }
        if (cust == null) cust = spawnCustomer(ord.customerId, true);
        if (cust == null) return;

        BakeryData.FurnitureDef targetSeat = cust.seatId != null ? BakeryData.findFurniture(cust.seatId) : null;
        if (targetSeat == null) {
            for (BakeryData.FurnitureDef f : BakeryData.FURNITURE) {
                if (f.isSeat && engine.ownedFurniture.contains(f.id) && !seatRes.containsKey(f.id)) {
                    targetSeat = f;
                    break;
                }
            }
            if (targetSeat == null) targetSeat = BakeryData.findFurniture("booth_1");
            if (targetSeat != null) {
                seatRes.put(targetSeat.id, cust.uid);
                cust.seatId = targetSeat.id;
                cust.u = targetSeat.u - 0.04f;
                cust.v = targetSeat.v + 0.05f;
            }
        }
        if (targetSeat == null) return;

        FlyingItem fl = new FlyingItem();
        fl.itemKey = ord.itemKey;
        fl.fromX = 0.96f;
        fl.fromY = 0.28f;
        fl.toU = targetSeat.u;
        fl.toV = targetSeat.v - 0.03f;
        fl.seatId = targetSeat.id;
        fl.custUid = cust.uid;
        flyingItems.add(fl);

        for (Agent s : staff) {
            if ("waiter".equals(s.id)) {
                s.state = "serve";
                s.carryingItemKey = ord.itemKey;
                s.targetU = targetSeat.u - 0.07f;
                s.targetV = targetSeat.v + 0.02f;
                s.hasTarget = true;
                s.bubbleText = "来啦！" + ord.itemName;
                s.bubbleTimer = 2.0f;
            }
        }
    }

    public void spawnParticle(float u, float v, String text, int color) {
        Particle pt = new Particle();
        pt.u = u; pt.v = v; pt.text = text; pt.color = color;
        pt.vx = (rng.nextFloat() - 0.5f) * 0.04f;
        pt.vy = -0.07f - rng.nextFloat() * 0.03f;
        pt.dur = 1.4f;
        particles.add(pt);
    }

    public void update(float dt) {
        time += dt;
        if (highlightSynTimer > 0f) highlightSynTimer = Math.max(0f, highlightSynTimer - dt);
        float acc = -38f * doorBellSwing - 3.6f * doorBellVel;
        doorBellVel += acc * dt;
        doorBellSwing += doorBellVel * dt;
        if (cameraFlash > 0f) cameraFlash = Math.max(0f, cameraFlash - dt * 2.8f);

        // 保持 3~4 位活人常客在店内活动
        int activeCount = 0;
        for (Agent c : customers) if (!"leave".equals(c.state)) activeCount++;
        if (activeCount < Math.min(4, engine.orders.size())) {
            for (BakeryEngine.Order ord : engine.orders) {
                boolean exists = false;
                for (Agent c : customers) if (c.id.equals(ord.customerId)) { exists = true; break; }
                if (!exists) { spawnCustomer(ord.customerId, false); break; }
            }
        }

        // 飞行甜品落地 -> 摆桌分口进食
        for (int i = flyingItems.size() - 1; i >= 0; i--) {
            FlyingItem fl = flyingItems.get(i);
            fl.t += dt * 1.9f;
            if (fl.t >= 1f) {
                flyingItems.remove(i);
                TablePlate tp = new TablePlate();
                tp.itemKey = fl.itemKey;
                tp.stage = 0;
                tablePlates.put(fl.seatId, tp);
                for (Agent c : customers) {
                    if (c.uid == fl.custUid) {
                        c.state = "eating";
                        c.eatBitesLeft = 3;
                        c.stateTimer = 1.6f;
                        c.expr = 2;
                        c.bubbleText = c.quote;
                        c.bubbleTimer = 2.5f;
                        spawnParticle(fl.toU, fl.toV, "+口碑", 0xFFC9852C);
                        break;
                    }
                }
            }
        }

        // 更新 5 位员工
        for (Agent s : staff) {
            updateCommon(s, dt);
            if (s.hasTarget) {
                moveToward(s, dt, 0.24f);
            } else {
                s.moving = false;
                s.stateTimer -= dt;
                if ("serve".equals(s.state)) {
                    s.carryingItemKey = null;
                    s.state = "return";
                    s.targetU = s.homeU;
                    s.targetV = s.homeV;
                    s.hasTarget = true;
                } else if (s.stateTimer <= 0f) {
                    s.state = "idle";
                    s.expr = rng.nextFloat() < 0.35f ? 1 : 0;
                    s.stateTimer = 3.0f + rng.nextFloat() * 3.5f;
                    s.targetU = Math.max(0.12f, Math.min(0.75f, rng.nextBoolean() ? s.homeU : s.workU + (rng.nextFloat() - 0.5f) * 0.08f));
                    s.targetV = Math.max(0.18f, Math.min(0.74f, rng.nextBoolean() ? s.homeV : s.workV + (rng.nextFloat() - 0.5f) * 0.08f));
                    s.hasTarget = true;
                }
            }
        }

        // 更新活人顾客 7 阶段行为树
        shibaVisible = false;
        for (int i = customers.size() - 1; i >= 0; i--) {
            Agent c = customers.get(i);
            if ("grandpa".equals(c.id)) shibaVisible = true;
            updateCommon(c, dt);
            if (c.hasTarget) {
                moveToward(c, dt, 0.21f);
                continue;
            }
            c.moving = false;
            c.stateTimer -= dt;

            if ("window_peek".equals(c.state)) {
                if (c.stateTimer <= 0f) {
                    c.state = "enter_door";
                    doorBellVel = 14f;
                    c.targetU = 0.78f; c.targetV = 0.46f; c.hasTarget = true;
                }
            } else if ("enter_door".equals(c.state)) {
                c.state = "browse";
                c.stateTimer = 1.9f;
                c.targetU = 0.54f; c.targetV = 0.46f; c.hasTarget = true;
                c.bubbleText = "橱窗里好香呀~"; c.bubbleTimer = 1.9f;
            } else if ("browse".equals(c.state)) {
                if (c.stateTimer <= 0f) {
                    BakeryData.FurnitureDef freeSeat = null;
                    for (BakeryData.FurnitureDef f : BakeryData.FURNITURE) {
                        if (f.isSeat && engine.ownedFurniture.contains(f.id) && !seatRes.containsKey(f.id)) {
                            freeSeat = f; break;
                        }
                    }
                    if (freeSeat != null) {
                        seatRes.put(freeSeat.id, c.uid);
                        c.seatId = freeSeat.id;
                        c.state = "walk_seat";
                        c.targetU = freeSeat.u - 0.04f;
                        c.targetV = freeSeat.v + 0.05f;
                        c.hasTarget = true;
                    } else {
                        c.state = "wait_meal";
                        c.stateTimer = 4.5f;
                    }
                }
            } else if ("walk_seat".equals(c.state)) {
                c.state = "wait_meal";
                c.stateTimer = 4.0f + rng.nextFloat() * 2.5f;
                c.facingTarget = 1f;
                if ("grandpa".equals(c.id)) { shibaU = c.u + 0.08f; shibaV = c.v + 0.06f; }
            } else if ("wait_meal".equals(c.state)) {
                if (c.stateTimer <= 0f) {
                    c.stateTimer = 5.2f + rng.nextFloat() * 3.0f;
                    float r = rng.nextFloat();
                    if (r < 0.28f && !engine.activeSynergies.isEmpty()) {
                        BakeryData.SynergyDef syn = engine.activeSynergies.get(rng.nextInt(engine.activeSynergies.size()));
                        c.expr = 1;
                        c.bubbleText = "「" + syn.name + "」光线真好";
                        c.bubbleTimer = 2.4f;
                        spawnParticle(c.u, c.v - 0.04f, "好感+", 0xFFC1352B);
                    } else if (r < 0.60f) {
                        c.expr = 0;
                        c.bubbleText = "book".equals(c.idleAct) ? "翻几页旧书真惬意"
                                : "phone".equals(c.idleAct) ? "刷会儿甜品打卡照~"
                                : "shiba".equals(c.idleAct) ? "乖阿柴，马上开吃"
                                : "空气里都是黄油香~";
                        c.bubbleTimer = 2.0f;
                    } else {
                        c.expr = 3;
                        c.bubbleText = "呼~ 慢工出细活不着急";
                        c.bubbleTimer = 1.9f;
                    }
                }
            } else if ("eating".equals(c.state)) {
                if (c.stateTimer <= 0f) {
                    c.eatBitesLeft--;
                    TablePlate tp = c.seatId != null ? tablePlates.get(c.seatId) : null;
                    if (c.eatBitesLeft == 2) {
                        if (tp != null) tp.stage = 1;
                        c.expr = 1; c.stateTimer = 1.5f;
                        spawnParticle(c.u, c.v - 0.04f, "美味", 0xFFC1352B);
                    } else if (c.eatBitesLeft == 1) {
                        if (tp != null) tp.stage = 2;
                        c.expr = 2; c.stateTimer = 1.6f;
                        if ("camera".equals(c.idleAct)) { cameraFlash = 1.0f; c.bubbleText = "咔嚓，光线正好"; }
                        else c.bubbleText = "甜度刚刚好，很满足";
                        c.bubbleTimer = 2.2f;
                        spawnParticle(c.u, c.v - 0.05f, "+金币", 0xFFC9852C);
                    } else {
                        if (c.seatId != null) { seatRes.remove(c.seatId); tablePlates.remove(c.seatId); }
                        c.state = "leave";
                        c.expr = 1;
                        c.bubbleText = "下次还来！拜拜~"; c.bubbleTimer = 1.8f;
                        c.targetU = 0.96f; c.targetV = 0.65f; c.hasTarget = true;
                        doorBellVel = 12f;
                    }
                }
            } else if ("leave".equals(c.state)) {
                customers.remove(i);
            }
        }

        for (int i = particles.size() - 1; i >= 0; i--) {
            Particle pt = particles.get(i);
            pt.t += dt;
            pt.u += pt.vx * dt;
            pt.v += pt.vy * dt;
            if (pt.t >= pt.dur) particles.remove(i);
        }
    }

    private void updateCommon(Agent a, float dt) {
        a.blinkTimer -= dt;
        if (a.blinkTimer <= 0f) a.blinkTimer = 2.6f + rng.nextFloat() * 2.4f;
        if (a.bubbleTimer > 0f) a.bubbleTimer = Math.max(0f, a.bubbleTimer - dt);
        a.facingSmooth += (a.facingTarget - a.facingSmooth) * Math.min(1f, dt * 10f);
    }

    private void moveToward(Agent a, float dt, float speed) {
        float du = a.targetU - a.u;
        float dv = a.targetV - a.v;
        float dist = (float) Math.hypot(du, dv);
        a.moving = true;
        a.walkPhase += dt * 11.5f;
        float isoDx = du - dv;
        if (Math.abs(isoDx) > 0.002f) a.facingTarget = isoDx >= 0f ? 1f : -1f;
        if (dist <= speed * dt) {
            a.u = a.targetU;
            a.v = a.targetV;
            a.hasTarget = false;
        } else {
            a.u += (du / dist) * speed * dt;
            a.v += (dv / dist) * speed * dt;
        }
    }

    private void projectIso(float u, float v, float[] out) {
        float topX = bgRect.left + bgRect.width() * 0.50f;
        float topY = bgRect.top + bgRect.height() * 0.455f;
        float rightX = bgRect.left + bgRect.width() * 0.785f;
        float rightY = bgRect.top + bgRect.height() * 0.675f;
        float leftX = bgRect.left + bgRect.width() * 0.215f;
        float leftY = bgRect.top + bgRect.height() * 0.680f;
        out[0] = topX + u * (rightX - topX) + v * (leftX - topX);
        out[1] = topY + u * (rightY - topY) + v * (leftY - topY);
    }

    private DrawItem nextDrawItem() {
        if (drawCount >= drawPool.size()) drawPool.add(new DrawItem());
        return drawPool.get(drawCount++);
    }

    public void render(Canvas canvas, RectF viewport) {
        float w = viewport.width();
        float h = viewport.height();
        canvas.save();
        canvas.clipRect(viewport);

        p.setColor(0xFFF4ECE0);
        p.setStyle(Paint.Style.FILL);
        canvas.drawRect(viewport, p);

        float aspect = 16f / 9f;
        float bw = w * 1.18f;
        float bh = bw / aspect;
        if (bh < h * 1.06f) { bh = h * 1.06f; bw = bh * aspect; }
        float bx = viewport.left + (w - bw) * 0.5f;
        float by = viewport.top + (h - bh) * 0.5f - h * 0.01f;
        bgRect.set(bx, by, bx + bw, by + bh);
        float unitScale = (bw / 1280f) * 1.05f;

        canvas.translate(viewport.centerX() + panX, viewport.centerY() + panY);
        canvas.scale(zoom, zoom);
        canvas.translate(-viewport.centerX(), -viewport.centerY());

        Bitmap bg = atlas.getThemeBg(engine.theme);
        if (bg != null && !bg.isRecycled()) {
            canvas.drawBitmap(bg, null, bgRect, bgPaint);
        }

        // 门口欢迎地垫
        projectIso(0.84f, 0.44f, tmpPt);
        atlas.drawFrameSimple(canvas, "prop_welcome_mat", tmpPt[0], tmpPt[1], 72f * unitScale);

        // 开罗金色相性连线
        int synAlpha = (int) (255 * Math.min(0.85f, 0.30f + 0.16f * (float) Math.sin(time * 2.5f) + (highlightSynTimer > 0f ? 0.32f : 0f)));
        synPaint.setColor((synAlpha << 24) | 0x00F0BC48);
        synPaint.setStrokeWidth(2.6f * unitScale);
        for (BakeryData.SynergyDef syn : engine.activeSynergies) {
            BakeryData.FurnitureDef f1 = BakeryData.findFurniture(syn.a);
            BakeryData.FurnitureDef f2 = BakeryData.findFurniture(syn.b);
            if (f1 == null || f2 == null) continue;
            projectIso(f1.u, f1.v, tmpPt);
            projectIso(f2.u, f2.v, tmpPt2);
            canvas.drawLine(tmpPt[0], tmpPt[1], tmpPt2[0], tmpPt2[1], synPaint);
        }

        // 收集并按 Y 坐标深度排序
        drawCount = 0;
        tipJarHit.setEmpty();
        rdTableHit.setEmpty();
        trophyWallHit.setEmpty();

        addKitchen("mach_oven", 0.06f, 0.72f, 0.98f, true);
        addKitchen("mach_coffee", 0.14f, 0.42f, 0.94f, true);
        addKitchen("mach_fruit", 0.24f, 0.76f, 0.92f, engine.producerLevels.getOrDefault("fruit", 0) > 0);
        addKitchen("mach_gift", 0.28f, 0.52f, 0.92f, engine.producerLevels.getOrDefault("gift", 0) > 0);
        addKitchen("prop_fridge", 0.10f, 0.14f, 0.98f, true);

        for (BakeryData.FurnitureDef f : BakeryData.FURNITURE) {
            if (!engine.ownedFurniture.contains(f.id)) continue;
            projectIso(f.u, f.v, tmpPt);
            DrawItem di = nextDrawItem();
            boolean wall = "pendant".equals(f.id) || "trophy_wall".equals(f.id);
            di.kind = 1;
            di.furn = f;
            di.x = tmpPt[0];
            di.y = wall ? tmpPt[1] - 120f : tmpPt[1];
            di.oy = tmpPt[1];
            di.sc = f.scale;
        }

        if (shibaVisible) {
            projectIso(shibaU, shibaV, tmpPt);
            DrawItem di = nextDrawItem();
            di.kind = 2;
            di.x = tmpPt[0];
            di.y = tmpPt[1];
        }

        for (Agent s : staff) {
            projectIso(s.u, s.v, tmpPt);
            DrawItem di = nextDrawItem();
            di.kind = 3; di.agent = s; di.x = tmpPt[0]; di.y = tmpPt[1]; di.sc = 0.94f;
        }
        for (Agent c : customers) {
            projectIso(c.u, c.v, tmpPt);
            DrawItem di = nextDrawItem();
            di.kind = 3; di.agent = c; di.x = tmpPt[0]; di.y = tmpPt[1]; di.sc = 0.96f;
        }

        Collections.sort(drawPool.subList(0, drawCount), Comparator.comparingDouble(a -> a.y));

        for (int i = 0; i < drawCount; i++) {
            DrawItem d = drawPool.get(i);
            if (d.kind == 0) {
                float sz = 112f * unitScale * d.sc;
                atlas.drawFrameSimple(canvas, d.key, d.x, d.y - sz * 0.28f, sz);
            } else if (d.kind == 1) {
                BakeryData.FurnitureDef f = d.furn;
                float sz = 118f * unitScale * d.sc;
                float dy = "pendant".equals(f.id) ? -sz * 1.45f : "trophy_wall".equals(f.id) ? -sz * 0.92f : -sz * 0.26f;
                atlas.drawFrameSimple(canvas, f.sprite, d.x, d.oy + dy, sz);
                if ("cashier".equals(f.id)) {
                    float jx = d.x + 28f * unitScale, jy = d.oy - sz * 0.46f;
                    atlas.drawFrameSimple(canvas, "prop_tip_jar", jx, jy, 42f * unitScale);
                    if (engine.tipJarCoins > 0) {
                        textPaint.setColor(0xFF4A2E14);
                        textPaint.setTextSize(11.5f * unitScale);
                        canvas.drawText("小费 " + engine.tipJarCoins, jx, jy - 18f * unitScale, textPaint);
                        tipJarHit.set(jx - 32f * unitScale, jy - 32f * unitScale, jx + 32f * unitScale, jy + 32f * unitScale);
                    }
                } else if ("rd_table".equals(f.id)) {
                    rdTableHit.set(d.x - 42f * unitScale, d.oy + dy - 42f * unitScale, d.x + 42f * unitScale, d.oy + dy + 42f * unitScale);
                } else if ("trophy_wall".equals(f.id)) {
                    trophyWallHit.set(d.x - 42f * unitScale, d.oy + dy - 42f * unitScale, d.x + 42f * unitScale, d.oy + dy + 42f * unitScale);
                }
                if (f.isSeat && tablePlates.containsKey(f.id)) {
                    TablePlate tp = tablePlates.get(f.id);
                    String spr = tp.stage == 0 ? tp.itemKey : tp.stage == 1 ? "prop_plate_half" : "prop_plate_empty";
                    atlas.drawFrameSimple(canvas, spr, d.x, d.oy - sz * 0.36f, 32f * unitScale);
                }
            } else if (d.kind == 2) {
                float sz = 66f * unitScale;
                float wag = (float) Math.sin(time * 7.5f) * 2.5f;
                atlas.drawFrame(canvas, "prop_shiba", d.x, d.y - sz * 0.18f, sz, sz, 255, 1f, 1f, wag);
            } else if (d.kind == 3) {
                drawRigAgent(canvas, d.agent, d.x, d.y, unitScale * d.sc);
            }
        }

        // 门口悬吊黄铜风铃
        projectIso(0.84f, 0.36f, tmpPt);
        float bellDeg = Math.max(-20f, Math.min(20f, doorBellSwing * 2.2f));
        atlas.drawFrame(canvas, "prop_wind_chime", tmpPt[0], tmpPt[1] - 108f * unitScale, 68f * unitScale, 68f * unitScale, 255, 1f, 1f, bellDeg);

        // 飞行交单甜品弧线
        for (FlyingItem fl : flyingItems) {
            projectIso(fl.toU, fl.toV, tmpPt);
            float sx = viewport.left + fl.fromX * w;
            float sy = viewport.top + fl.fromY * h;
            float fx = sx + (tmpPt[0] - sx) * fl.t;
            float fy = sy + (tmpPt[1] - sy) * fl.t - (float) Math.sin(fl.t * Math.PI) * 110f * unitScale;
            float fsz = (56f - 18f * fl.t) * unitScale;
            atlas.drawFrame(canvas, fl.itemKey, fx, fy, fsz, fsz, 255, 1f, 1f, fl.t * 25f);
        }

        // 漂浮粒子
        for (Particle pt : particles) {
            projectIso(pt.u, pt.v, tmpPt);
            int alpha = (int) (255 * Math.max(0f, 1f - pt.t / pt.dur));
            textPaint.setColor((alpha << 24) | (pt.color & 0x00FFFFFF));
            textPaint.setTextSize(15f * unitScale);
            canvas.drawText(pt.text, tmpPt[0], tmpPt[1] - 54f * unitScale, textPaint);
        }

        canvas.restore();

        // 昼夜自然光线叠加
        float tod = engine.timeOfDay;
        if (tod > 0.58f) {
            p.setStyle(Paint.Style.FILL);
            if (tod > 0.80f) {
                float night = Math.min(1f, (tod - 0.80f) / 0.16f);
                p.setColor(((int) (night * 72) << 24) | 0x001C2444);
                canvas.drawRect(viewport, p);
                p.setShader(new RadialGradient(viewport.centerX(), viewport.centerY(), w * 0.45f,
                        ((int) (night * 66) << 24) | 0x00FFD078, 0x00FFD078, Shader.TileMode.CLAMP));
                canvas.drawRect(viewport, p);
                p.setShader(null);
            } else {
                float eve = Math.min(1f, (tod - 0.58f) / 0.24f);
                p.setColor(((int) (eve * 32) << 24) | 0x00F69852);
                canvas.drawRect(viewport, p);
            }
        }
        if (cameraFlash > 0.01f) {
            p.setColor(((int) (cameraFlash * 115) << 24) | 0x00FFFDF6);
            canvas.drawRect(viewport, p);
        }
    }

    private void addKitchen(String key, float u, float v, float sc, boolean show) {
        if (!show) return;
        projectIso(u, v, tmpPt);
        DrawItem di = nextDrawItem();
        di.kind = 0; di.key = key; di.x = tmpPt[0]; di.y = tmpPt[1]; di.sc = sc;
    }

    private void drawRigAgent(Canvas canvas, Agent a, float sx, float sy, float unitScale) {
        boolean isSmall = "kid".equals(a.id) || "twins".equals(a.id);
        float s = unitScale * (isSmall ? 0.84f : 1.0f);
        float bounceY = a.moving ? Math.abs((float) Math.sin(a.walkPhase)) * 7.5f * s : 0f;
        float breathY = a.moving ? 1f : (1f + (float) Math.sin(time * 2.6f + a.phaseOffset) * 0.024f);
        float breathX = a.moving ? 1f : (1f - (float) Math.sin(time * 2.6f + a.phaseOffset) * 0.015f);
        float leanDeg = a.moving ? (float) Math.sin(a.walkPhase) * 3.2f : 0f;
        float faceX = Math.abs(a.facingSmooth) < 0.14f ? (a.facingSmooth >= 0f ? 0.14f : -0.14f) : a.facingSmooth;

        // 软接触椭圆阴影
        p.setColor(0x3D3E2A22);
        p.setStyle(Paint.Style.FILL);
        tmpRect.set(sx - 21f * s, sy - 6f * s, sx + 21f * s, sy + 10f * s);
        canvas.drawOval(tmpRect, p);

        float sz = 66f * s;
        float baseY = sy - 20f * s - bounceY;
        atlas.drawFrame(canvas, "char_" + a.id + "_body", sx, baseY, sz, sz, 255, faceX * breathX, breathY, leanDeg);

        float headY = baseY - 22f * s + (float) Math.sin(time * 3.0f + a.phaseOffset) * 1.4f * s;
        atlas.drawFrame(canvas, "char_" + a.id + "_head", sx, headY, sz, sz, 255, faceX, 1f, leanDeg * 0.7f);

        String faceKey = a.expr == 2 ? "face_starry" : a.expr == 1 ? "face_happy" : a.expr == 3 ? "face_yawn"
                : (a.blinkTimer < 0.13f ? "face_blink" : "face_normal");
        atlas.drawFrame(canvas, faceKey, sx, headY, sz, sz, 255, faceX, 1f, leanDeg * 0.7f);

        float dir = faceX >= 0f ? 1f : -1f;
        float px = sx + dir * 22f * s;
        float py = baseY + 2f * s;
        if (a.propKey != null) {
            atlas.drawFrame(canvas, "char_prop_" + a.propKey, px, py, 34f * s, 34f * s, 255, dir, 1f, leanDeg * 2f);
        }
        if (a.carryingItemKey != null) {
            atlas.drawFrameSimple(canvas, a.carryingItemKey, px, py - 11f * s, 28f * s);
        }

        if (a.showTag || a.isVip) {
            textPaint.setTextSize(10f * s);
            String lbl = a.isVip ? "★ " + a.name : a.name;
            float tw = textPaint.measureText(lbl) + 12f * s;
            float ty = headY - 34f * s;
            p.setColor(a.isVip ? 0xE5DA9A30 : 0xAD4A3226);
            tmpRect.set(sx - tw * 0.5f, ty - 7.5f * s, sx + tw * 0.5f, ty + 7.5f * s);
            canvas.drawRoundRect(tmpRect, 7f * s, 7f * s, p);
            textPaint.setColor(0xFFFFF9F0);
            canvas.drawText(lbl, sx, ty + 3.5f * s, textPaint);
        }

        if (a.bubbleTimer > 0f && a.bubbleText != null && !a.bubbleText.isEmpty()) {
            textPaint.setTextSize(11f * s);
            float tw = textPaint.measureText(a.bubbleText) + 16f * s;
            float by = headY - 52f * s;
            p.setColor(0xF5FFFAF2);
            tmpRect.set(sx - tw * 0.5f, by - 11f * s, sx + tw * 0.5f, by + 11f * s);
            canvas.drawRoundRect(tmpRect, 10f * s, 10f * s, p);
            textPaint.setColor(0xFF5B3B28);
            canvas.drawText(a.bubbleText, sx, by + 4f * s, textPaint);
        }
    }
}
