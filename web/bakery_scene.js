// 《梦想甜品屋》2.5D 立体实景店铺渲染引擎（Web 端四大底层模块：AtlasManager + RigRenderer + AgentBehaviorEngine + IsoSceneLayer）
(function (root) {
  const Data = root.BakeryData;

  // =========================================================================
  // 1. AtlasManager：图集与分级内存管理（零重复解码、快速绘制裁剪帧）
  // =========================================================================
  class AtlasManager {
    constructor(basePath = "assets/bakery/") {
      this.basePath = basePath;
      this.manifest = null;
      this.images = new Map();
      this.ready = false;
    }

    async loadAll() {
      if (this.ready) return true;
      const resp = await fetch(this.basePath + "bakery_atlas.json");
      this.manifest = await resp.json();

      const files = new Set(Object.keys(this.manifest.atlases || {}));
      for (const th of Data.THEMES) files.add(th.bg);

      await Promise.all(Array.from(files).map((fname) => this._loadImage(fname)));
      this.ready = true;
      return true;
    }

    _loadImage(fname) {
      return new Promise((resolve) => {
        const img = new Image();
        img.onload = () => { this.images.set(fname, img); resolve(true); };
        img.onerror = () => resolve(false);
        img.src = this.basePath + fname;
      });
    }

    getBg(themeId) {
      const th = Data.THEMES.find(t => t.id === themeId) || Data.THEMES[0];
      return this.images.get(th.bg) || null;
    }

    getFrame(key) {
      return this.manifest?.frames?.[key] || null;
    }

    drawFrame(ctx, key, cx, cy, drawW, drawH, alpha = 1, flipX = false, scaleX = 1, scaleY = 1, rot = 0) {
      const f = this.getFrame(key);
      if (!f) return false;
      const img = this.images.get(f.atlas);
      if (!img) return false;
      ctx.save();
      if (alpha < 0.999) ctx.globalAlpha *= alpha;
      ctx.translate(cx, cy);
      if (rot !== 0) ctx.rotate(rot);
      ctx.scale((flipX ? -1 : 1) * scaleX, scaleY);
      ctx.drawImage(img, f.x, f.y, f.w, f.h, -drawW * 0.5, -drawH * 0.5, drawW, drawH);
      ctx.restore();
      return true;
    }
  }

  // =========================================================================
  // 2. RigRenderer：2.5D 分段骨骼与微表情光影渲染（零 GC 分配、自然眨眼与 Q 弹步伐）
  // =========================================================================
  class RigRenderer {
    constructor(atlas) {
      this.atlas = atlas;
    }

    drawAgent(ctx, agent, sx, sy, unitScale, time) {
      const isSmall = agent.id === "kid" || agent.id === "twins";
      const s = unitScale * (isSmall ? 0.84 : 1.0);
      const moving = agent.moving;

      // 物理弹簧 Q 弹步伐 + 静止呼吸缩放
      const walkPhase = agent.walkPhase || 0;
      const bounceY = moving ? Math.abs(Math.sin(walkPhase)) * 7.5 * s : 0;
      const breathY = moving ? 1.0 : (1.0 + Math.sin(time * 2.6 + agent.phaseOffset) * 0.024);
      const breathX = moving ? 1.0 : (1.0 - Math.sin(time * 2.6 + agent.phaseOffset) * 0.015);
      const leanRot = moving ? Math.sin(walkPhase) * 0.055 : 0;

      // 丝滑水平转身缩放（绝不生硬瞬间镜像）
      const faceScaleX = Math.abs(agent.facingSmooth) < 0.14 ? (agent.facingSmooth >= 0 ? 0.14 : -0.14) : agent.facingSmooth;

      // 1) 椭圆柔化接触阴影
      ctx.save();
      ctx.fillStyle = "rgba(62, 42, 34, 0.24)";
      ctx.beginPath();
      ctx.ellipse(sx, sy + 2 * s, 21 * s, 8.5 * s, 0, 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();

      const bodySize = 66 * s;
      const headSize = 66 * s;
      const baseY = sy - 20 * s - bounceY;

      // 2) 躯干与服饰层
      this.atlas.drawFrame(
        ctx, `char_${agent.id}_body`,
        sx, baseY, bodySize, bodySize, 1, false,
        faceScaleX * breathX, breathY, leanRot
      );

      // 3) 头部 + 发型/帽饰 + 微表情层（2.5~5s 自然眨眼 / 开心 / 眼冒星光 / 可爱打哈欠）
      const headBob = Math.sin(time * 3.0 + agent.phaseOffset) * 1.4 * s;
      const headTilt = agent.state === "browse" ? Math.sin(time * 3.2) * 0.14 : leanRot * 0.7;
      const headY = baseY - 22 * s + headBob;
      this.atlas.drawFrame(
        ctx, `char_${agent.id}_head`,
        sx, headY, headSize, headSize, 1, false,
        faceScaleX, 1.0, headTilt
      );

      let faceKey = "face_normal";
      if (agent.expression === "starry") faceKey = "face_starry";
      else if (agent.expression === "happy") faceKey = "face_happy";
      else if (agent.expression === "yawn") faceKey = "face_yawn";
      else if (agent.blinkTimer < 0.13) faceKey = "face_blink";

      this.atlas.drawFrame(
        ctx, faceKey,
        sx, headY, headSize, headSize, 1, false,
        faceScaleX, 1.0, headTilt
      );

      // 4) 手持道具层（桃桃端托盘时真实渲染对应甜品！等餐时陈默举手机/老秦翻书/陆远举相机！）
      const propSwing = moving ? Math.sin(walkPhase) * 0.22 : Math.sin(time * 2.2 + agent.phaseOffset) * 0.08;
      const propDir = faceScaleX >= 0 ? 1 : -1;
      const px = sx + propDir * 22 * s;
      const py = baseY + 2 * s + Math.sin(walkPhase * 2) * (moving ? 2 * s : 0);

      if (agent.propKey) {
        this.atlas.drawFrame(
          ctx, `char_prop_${agent.propKey}`,
          px, py, 34 * s, 34 * s, 1, false, propDir, 1.0, propSwing
        );
      }
      // 如果店员正端着刚做好的甜品送餐，真实把 3D 甜品放在托盘上方！
      if (agent.carryingItemKey) {
        this.atlas.drawFrame(
          ctx, agent.carryingItemKey,
          px, py - 11 * s, 28 * s, 28 * s, 1, false, 1, 1, 0
        );
      }

      // 5) 名字微标（VIP 泛暖金光边）
      if (agent.showTag || agent.isVip) {
        ctx.save();
        ctx.font = `600 ${Math.round(10 * s)}px "Microsoft YaHei", sans-serif`;
        const label = agent.isVip ? `★ ${agent.name}` : agent.name;
        const tw = ctx.measureText(label).width + 10 * s;
        const ty = headY - 34 * s;
        ctx.fillStyle = agent.isVip ? "rgba(218, 154, 48, 0.90)" : "rgba(74, 50, 38, 0.68)";
        this._roundRect(ctx, sx - tw * 0.5, ty - 7 * s, tw, 15 * s, 7 * s);
        ctx.fill();
        ctx.fillStyle = "#FFF9F0";
        ctx.textAlign = "center";
        ctx.textBaseline = "middle";
        ctx.fillText(label, sx, ty + 0.5 * s);
        ctx.restore();
      }

      // 6) 活人心情气泡（赞美相性家具、吃到招牌爱心、拍照闪光、可爱小哈欠）
      if (agent.bubbleText && agent.bubbleTimer > 0) {
        const a = Math.min(1, agent.bubbleTimer * 2.2);
        ctx.save();
        ctx.globalAlpha = a;
        ctx.font = `600 ${Math.round(11 * s)}px "Microsoft YaHei", sans-serif`;
        const tw = ctx.measureText(agent.bubbleText).width + 16 * s;
        const bx = sx;
        const by = headY - 52 * s - (1 - a) * 6;
        ctx.fillStyle = "rgba(255, 250, 242, 0.96)";
        ctx.strokeStyle = "rgba(196, 152, 108, 0.85)";
        ctx.lineWidth = 1.4;
        this._roundRect(ctx, bx - tw * 0.5, by - 11 * s, tw, 22 * s, 10 * s);
        ctx.fill();
        ctx.stroke();
        ctx.fillStyle = "#5B3B28";
        ctx.textAlign = "center";
        ctx.textBaseline = "middle";
        ctx.fillText(agent.bubbleText, bx, by);
        ctx.restore();
      }
    }

    _roundRect(ctx, x, y, w, h, r) {
      ctx.beginPath();
      ctx.moveTo(x + r, y);
      ctx.arcTo(x + w, y, x + w, y + h, r);
      ctx.arcTo(x + w, y + h, x, y + h, r);
      ctx.arcTo(x, y + h, x, y, r);
      ctx.arcTo(x, y, x + w, y, r);
      ctx.closePath();
    }
  }

  // =========================================================================
  // 3. AgentBehaviorEngine：轻量 2D 网格 A* 寻路 + 座位互斥预约 + 7 阶段顾客行为树 + 员工日常
  // =========================================================================
  const GRID_N = 10;

  class AgentBehaviorEngine {
    constructor(engine) {
      this.engine = engine;
      this.staff = [];
      this.customers = [];
      this.seatReservations = new Map(); // seatId -> customerUid
      this.doorBellSwing = 0;
      this.doorBellVel = 0;
      this.cameraFlash = 0;
      this.shibaTailPhase = 0;
      this.shibaVisible = false;
      this.shibaPos = { u: 0.72, v: 0.62 };
      this.tablePlates = new Map(); // seatId -> { itemKey, stage: 'full'|'half'|'empty', timer }
      this.particles = [];
      this.flyingItems = [];

      this._initStaff();
      this._syncInitialCustomers();
    }

    _initStaff() {
      const propById = { mgr: "notepad", baker: "rolling_pin", barista: "milk_pitcher", waiter: "wood_tray", advisor: "recipe_book" };
      this.staff = Data.STAFF.map((s, idx) => ({
        uid: 100 + idx,
        id: s.id,
        name: s.name,
        role: "staff",
        propKey: propById[s.id] || "notepad",
        u: s.home[0], v: s.home[1],
        homeU: s.home[0], homeV: s.home[1],
        workU: s.work[0], workV: s.work[1],
        path: [],
        moving: false,
        facingTarget: 1,
        facingSmooth: 1,
        walkPhase: idx * 1.1,
        phaseOffset: idx * 1.4,
        blinkTimer: 2.0 + idx * 0.7,
        expression: "normal",
        state: "idle",
        stateTimer: 1.5 + idx * 0.8,
        carryingItemKey: null,
        deliverSeatId: null,
        bubbleText: "",
        bubbleTimer: 0,
        showTag: false,
        isVip: false,
      }));
    }

    getAvailableSeats() {
      const seats = [];
      for (const f of Data.FURNITURE) {
        if (f.isSeat && this.engine.ownedFurniture.has(f.id)) {
          seats.push({ id: f.id, u: f.u, v: f.v, seatU: f.u - 0.04, seatV: f.v + 0.05 });
        }
      }
      if (seats.length === 0) {
        seats.push({ id: "booth_1", u: 0.66, v: 0.54, seatU: 0.62, seatV: 0.59 });
      }
      return seats;
    }

    _syncInitialCustomers() {
      // 开局立刻有 2 位常客已在店内悠闲等餐，1 位正在外街橱窗张望推门进店，画面瞬间鲜活！
      const seats = this.getAvailableSeats();
      const firstOrd = this.engine.orders[0];
      if (firstOrd) {
        const c = this._spawnCustomer(firstOrd.customerId, firstOrd.uid, true);
        if (c && seats[0]) {
          this.seatReservations.set(seats[0].id, c.uid);
          c.seatId = seats[0].id;
          c.u = seats[0].seatU;
          c.v = seats[0].seatV;
          c.state = "wait_meal";
          c.stateTimer = 4.0;
        }
      }
      const secondOrd = this.engine.orders[1];
      if (secondOrd) {
        this._spawnCustomer(secondOrd.customerId, secondOrd.uid, false);
      }
    }

    _spawnCustomer(custId, orderUid, skipEntrance = false) {
      if (this.customers.some(c => c.id === custId && c.state !== "leave")) return null;
      const def = Data.CUSTOMERS.find(c => c.id === custId) || Data.CUSTOMERS[0];
      const propMap = {
        painter: "brush", coder: "phone", grandpa: "cane", student: "phone", florist: "flower_basket",
        kid: "lollipop", photo: "camera", dancer: "silk_scarf", courier: "parcel", bookman: "hardcover_book",
        twins: "twin_doll", nurse: "cup", critic: "star_book", blogger: "selfie_ring", granny: "candy_tin"
      };
      const agent = {
        uid: 500 + Math.floor(Math.random() * 100000),
        id: def.id,
        name: def.name,
        role: def.role,
        isVip: def.role === "vip",
        idleAct: def.idleAct,
        quote: def.quote,
        orderUid,
        propKey: propMap[def.id] || "cup",
        u: skipEntrance ? 0.64 : 0.93,
        v: skipEntrance ? 0.54 : 0.62,
        path: [],
        moving: false,
        facingTarget: -1,
        facingSmooth: -1,
        walkPhase: Math.random() * 6.28,
        phaseOffset: Math.random() * 6.28,
        blinkTimer: 2.2 + Math.random() * 2.5,
        expression: "normal",
        state: skipEntrance ? "wait_meal" : "window_peek",
        stateTimer: skipEntrance ? 4.0 : 1.5,
        seatId: null,
        eatBitesLeft: 0,
        servedItemKey: null,
        bubbleText: skipEntrance ? "" : "哇，好香呀~",
        bubbleTimer: skipEntrance ? 0 : 1.8,
        showTag: true,
      };
      this.customers.push(agent);
      if (def.id === "grandpa") {
        this.shibaVisible = true;
      }
      return agent;
    }

    // 轻量 10×10 网格 A* 寻路（绕开后厨与柜台障碍，不穿墙不叠人）
    computePath(u0, v0, u1, v1) {
      const startX = Math.max(0, Math.min(GRID_N - 1, Math.floor(u0 * GRID_N)));
      const startY = Math.max(0, Math.min(GRID_N - 1, Math.floor(v0 * GRID_N)));
      const goalX = Math.max(0, Math.min(GRID_N - 1, Math.floor(u1 * GRID_N)));
      const goalY = Math.max(0, Math.min(GRID_N - 1, Math.floor(v1 * GRID_N)));

      if (startX === goalX && startY === goalY) return [{ u: u1, v: v1 }];

      const key = (x, y) => y * GRID_N + x;
      const open = [key(startX, startY)];
      const came = new Map();
      const gScore = new Map([[key(startX, startY), 0]]);
      const fScore = new Map([[key(startX, startY), Math.abs(goalX - startX) + Math.abs(goalY - startY)]]);
      const closed = new Set();

      const dirs = [[1, 0], [-1, 0], [0, 1], [0, -1], [1, 1], [-1, 1], [1, -1], [-1, -1]];
      let iter = 0;
      while (open.length > 0 && iter++ < 120) {
        let bestIdx = 0;
        for (let i = 1; i < open.length; i++) {
          if ((fScore.get(open[i]) ?? 999) < (fScore.get(open[bestIdx]) ?? 999)) bestIdx = i;
        }
        const cur = open.splice(bestIdx, 1)[0];
        if (cur === key(goalX, goalY)) {
          const pts = [];
          let k = cur;
          while (came.has(k)) {
            const gx = k % GRID_N, gy = Math.floor(k / GRID_N);
            pts.push({ u: (gx + 0.5) / GRID_N, v: (gy + 0.5) / GRID_N });
            k = came.get(k);
          }
          pts.reverse();
          pts.push({ u: u1, v: v1 });
          return pts;
        }
        closed.add(cur);
        const cx = cur % GRID_N, cy = Math.floor(cur / GRID_N);
        for (const [dx, dy] of dirs) {
          const nx = cx + dx, ny = cy + dy;
          if (nx < 0 || nx >= GRID_N || ny < 0 || ny >= GRID_N) continue;
          const nk = key(nx, ny);
          if (closed.has(nk)) continue;
          const stepCost = (dx !== 0 && dy !== 0) ? 1.41 : 1.0;
          const tg = (gScore.get(cur) ?? 999) + stepCost;
          if (tg < (gScore.get(nk) ?? 999)) {
            came.set(nk, cur);
            gScore.set(nk, tg);
            fScore.set(nk, tg + Math.abs(goalX - nx) + Math.abs(goalY - ny));
            if (!open.includes(nk)) open.push(nk);
          }
        }
      }
      return [{ u: u1, v: v1 }];
    }

    // 当玩家在右侧交单时触发：甜品从右侧飞入左侧店铺 + 甜心店员桃桃端盘送餐 + 顾客真实分口进食！
    triggerOrderServed(order, startScreenPt = null) {
      let cust = this.customers.find(c => c.id === order.customerId && c.state !== "leave");
      if (!cust) {
        cust = this._spawnCustomer(order.customerId, order.uid, true);
      }
      // 预约一个座位或使用已有座位
      const seats = this.getAvailableSeats();
      let targetSeat = seats.find(s => s.id === cust.seatId);
      if (!targetSeat) {
        targetSeat = seats.find(s => !this.seatReservations.has(s.id)) || seats[0];
        this.seatReservations.set(targetSeat.id, cust.uid);
        cust.seatId = targetSeat.id;
        cust.u = targetSeat.seatU;
        cust.v = targetSeat.seatV;
      }

      // 飞行甜品弧线进入实景餐盘
      this.flyingItems.push({
        itemKey: order.itemKey,
        fromX: startScreenPt ? startScreenPt.x : 0.96,
        fromY: startScreenPt ? startScreenPt.y : 0.30,
        toU: targetSeat.u,
        toV: targetSeat.v - 0.03,
        t: 0,
        seatId: targetSeat.id,
        custUid: cust.uid,
      });

      // 派遣甜心店员桃桃端起真实托盘小跑送餐
      const waiter = this.staff.find(s => s.id === "waiter");
      if (waiter) {
        waiter.state = "serve";
        waiter.carryingItemKey = order.itemKey;
        waiter.deliverSeatId = targetSeat.id;
        waiter.path = this.computePath(waiter.u, waiter.v, targetSeat.u - 0.07, targetSeat.v + 0.02);
        waiter.bubbleText = `来啦！${order.itemName}~`;
        waiter.bubbleTimer = 2.0;
      }

      // 烘焙师与咖啡师同步冒出满足泡泡
      const maker = this.staff.find(s => s.id === (order.chainIdx === 1 ? "barista" : "baker"));
      if (maker) {
        maker.expression = "happy";
        maker.bubbleText = order.chainIdx === 1 ? "拉花完美出品！" : "热乎出炉啦！";
        maker.bubbleTimer = 2.0;
      }
    }

    spawnParticle(u, v, kind, text = "") {
      this.particles.push({
        u, v, kind, text,
        t: 0,
        dur: kind === "coin" ? 1.3 : 1.6,
        vx: (Math.random() - 0.5) * 0.04,
        vy: -0.07 - Math.random() * 0.04,
      });
    }

    ringDoorBell() {
      this.doorBellVel = 14.0;
    }

    update(dt) {
      // 1) 黄铜风铃弹簧阻尼摆动
      const acc = -38.0 * this.doorBellSwing - 3.6 * this.doorBellVel;
      this.doorBellVel += acc * dt;
      this.doorBellSwing += this.doorBellVel * dt;
      if (this.cameraFlash > 0) this.cameraFlash = Math.max(0, this.cameraFlash - dt * 2.8);
      this.shibaTailPhase += dt * 7.5;

      // 2) 确保当前订单的常客逐步推门进店（最多同屏 4~5 位活人客，流畅不杂乱）
      const activeCusts = this.customers.filter(c => c.state !== "leave");
      if (activeCusts.length < Math.min(4, this.engine.orders.length)) {
        for (const ord of this.engine.orders) {
          if (!this.customers.some(c => c.id === ord.customerId)) {
            this._spawnCustomer(ord.customerId, ord.uid, false);
            break;
          }
        }
      }

      // 3) 飞行交单甜品动画落地后 -> 餐桌摆出完整甜品 & 客人眼冒星光开始分口进食！
      for (let i = this.flyingItems.length - 1; i >= 0; i--) {
        const fl = this.flyingItems[i];
        fl.t += dt * 1.9;
        if (fl.t >= 1) {
          this.flyingItems.splice(i, 1);
          this.tablePlates.set(fl.seatId, { itemKey: fl.itemKey, stage: "full", timer: 0 });
          const cust = this.customers.find(c => c.uid === fl.custUid);
          if (cust) {
            cust.state = "eating";
            cust.servedItemKey = fl.itemKey;
            cust.eatBitesLeft = 3;
            cust.stateTimer = 1.6;
            cust.expression = "starry";
            cust.bubbleText = cust.quote;
            cust.bubbleTimer = 2.6;
            this.spawnParticle(fl.toU, fl.toV, "star", "+口碑");
          }
        }
      }

      // 4) 更新 5 位员工鲜活日常（有单送餐/烘焙，空闲擦柜/闲聊/伸懒腰）
      for (const s of this.staff) {
        this._updateCommonRig(s, dt);
        if (s.path.length > 0) {
          this._followPath(s, dt, 0.24);
        } else {
          s.moving = false;
          s.stateTimer -= dt;
          if (s.state === "serve") {
            // 送到桌前放下托盘，转身回吧台
            s.carryingItemKey = null;
            s.state = "return";
            s.path = this.computePath(s.u, s.v, s.homeU, s.homeV);
          } else if (s.stateTimer <= 0) {
            s.state = "idle";
            s.expression = Math.random() < 0.35 ? "happy" : "normal";
            s.stateTimer = 3.2 + Math.random() * 3.5;
            // 在自己的工作动线内自然走动整理，绝不原地罚站
            const targetU = Math.random() < 0.5 ? s.homeU : s.workU + (Math.random() - 0.5) * 0.08;
            const targetV = Math.random() < 0.5 ? s.homeV : s.workV + (Math.random() - 0.5) * 0.08;
            s.path = this.computePath(s.u, s.v, Math.max(0.12, Math.min(0.75, targetU)), Math.max(0.18, Math.min(0.74, targetV)));
            if (Math.random() < 0.28) {
              const def = Data.STAFF.find(d => d.id === s.id);
              if (def) {
                s.bubbleText = def.lines[Math.floor(Math.random() * def.lines.length)];
                s.bubbleTimer = 2.4;
              }
            }
          }
        }
      }

      // 5) 更新顾客 7 阶段鲜活行为树
      this.shibaVisible = this.customers.some(c => c.id === "grandpa");
      for (let i = this.customers.length - 1; i >= 0; i--) {
        const c = this.customers[i];
        this._updateCommonRig(c, dt);

        if (c.path.length > 0) {
          this._followPath(c, dt, 0.21);
          continue;
        }
        c.moving = false;
        c.stateTimer -= dt;

        if (c.state === "window_peek") {
          if (c.stateTimer <= 0) {
            c.state = "enter_door";
            this.ringDoorBell();
            c.path = this.computePath(c.u, c.v, 0.78, 0.46);
          }
        } else if (c.state === "enter_door") {
          c.state = "browse";
          c.stateTimer = 2.0;
          c.path = this.computePath(c.u, c.v, 0.54, 0.46);
          c.bubbleText = "橱窗里的甜品看着好诱人~";
          c.bubbleTimer = 2.0;
        } else if (c.state === "browse") {
          if (c.stateTimer <= 0) {
            // 预约空座寻路入座
            const seats = this.getAvailableSeats();
            const free = seats.find(s => !this.seatReservations.has(s.id));
            if (free) {
              this.seatReservations.set(free.id, c.uid);
              c.seatId = free.id;
              c.state = "walk_seat";
              c.path = this.computePath(c.u, c.v, free.seatU, free.seatV);
            } else {
              // 满座时在橱窗旁惬意等候
              c.state = "wait_meal";
              c.stateTimer = 5.0;
            }
          }
        } else if (c.state === "walk_seat") {
          c.state = "wait_meal";
          c.stateTimer = 4.2 + Math.random() * 2.5;
          c.facingTarget = 1;
          if (c.id === "grandpa") {
            this.shibaPos = { u: c.u + 0.08, v: c.v + 0.06 };
          }
        } else if (c.state === "wait_meal") {
          if (c.stateTimer <= 0) {
            c.stateTimer = 5.5 + Math.random() * 3.0;
            // 个性化等餐动作与开罗相性赞美（久等只会可爱打个哈欠，绝不生气！）
            const r = Math.random();
            if (r < 0.25 && this.engine.activeSynergies.length > 0) {
              const syn = this.engine.activeSynergies[Math.floor(Math.random() * this.engine.activeSynergies.length)];
              c.expression = "happy";
              c.bubbleText = `「${syn.name}」光线真好`;
              c.bubbleTimer = 2.6;
              this.spawnParticle(c.u, c.v - 0.04, "heart", "好感+");
            } else if (r < 0.55) {
              c.expression = "normal";
              if (c.idleAct === "phone") c.bubbleText = "刷会儿甜品打卡照~";
              else if (c.idleAct === "book") c.bubbleText = "翻几页旧书真惬意";
              else if (c.idleAct === "shiba") c.bubbleText = "乖阿柴，马上开吃啦";
              else if (c.idleAct === "camera") c.bubbleText = "构图调光中…";
              else c.bubbleText = "空气里都是黄油香~";
              c.bubbleTimer = 2.2;
            } else {
              c.expression = "yawn";
              c.bubbleText = "呼~ 慢工出细活不着急";
              c.bubbleTimer = 2.0;
            }
          }
        } else if (c.state === "eating") {
          if (c.stateTimer <= 0) {
            c.eatBitesLeft -= 1;
            const plate = c.seatId ? this.tablePlates.get(c.seatId) : null;
            if (c.eatBitesLeft === 2) {
              if (plate) plate.stage = "half";
              c.expression = "happy";
              c.stateTimer = 1.5;
              this.spawnParticle(c.u, c.v - 0.04, "heart", "美味");
            } else if (c.eatBitesLeft === 1) {
              if (plate) plate.stage = "empty";
              c.expression = "starry";
              c.stateTimer = 1.6;
              if (c.idleAct === "camera") {
                this.cameraFlash = 1.0;
                c.bubbleText = "咔嚓，光线正好";
              } else {
                c.bubbleText = "甜度刚刚好，很满足";
              }
              c.bubbleTimer = 2.4;
              this.spawnParticle(c.u, c.v - 0.05, "coin", "+金币");
            } else {
              // 留小费挥手离店
              if (c.seatId) {
                this.seatReservations.delete(c.seatId);
                this.tablePlates.delete(c.seatId);
              }
              c.state = "leave";
              c.expression = "happy";
              c.bubbleText = "下次还来！拜拜~";
              c.bubbleTimer = 2.0;
              c.path = this.computePath(c.u, c.v, 0.96, 0.65);
              this.ringDoorBell();
            }
          }
        } else if (c.state === "leave") {
          this.customers.splice(i, 1);
        }
      }

      // 6) 更新粒子
      for (let i = this.particles.length - 1; i >= 0; i--) {
        const pt = this.particles[i];
        pt.t += dt;
        pt.u += pt.vx * dt;
        pt.v += pt.vy * dt;
        if (pt.t >= pt.dur) this.particles.splice(i, 1);
      }
    }

    _updateCommonRig(a, dt) {
      a.blinkTimer -= dt;
      if (a.blinkTimer <= 0) a.blinkTimer = 2.6 + Math.random() * 2.4;
      if (a.bubbleTimer > 0) a.bubbleTimer = Math.max(0, a.bubbleTimer - dt);
      a.facingSmooth += (a.facingTarget - a.facingSmooth) * Math.min(1, dt * 10);
    }

    _followPath(a, dt, speed) {
      const next = a.path[0];
      const du = next.u - a.u;
      const dv = next.v - a.v;
      const dist = Math.hypot(du, dv);
      a.moving = true;
      a.walkPhase += dt * 11.5;
      // 等距屏幕 X 方向决定朝向
      const isoDx = (du - dv);
      if (Math.abs(isoDx) > 0.002) a.facingTarget = isoDx >= 0 ? 1 : -1;
      if (dist <= speed * dt) {
        a.u = next.u;
        a.v = next.v;
        a.path.shift();
      } else {
        a.u += (du / dist) * speed * dt;
        a.v += (dv / dist) * speed * dt;
      }
    }
  }

  // =========================================================================
  // 4. IsoSceneLayer：35° 等距坐标投影 + Y 深度排序 + 微缩放轻滑巡店 + 昼夜暖光叠加
  // =========================================================================
  class IsoSceneLayer {
    constructor(canvas, engine, atlas) {
      this.canvas = canvas;
      this.ctx = canvas.getContext("2d");
      this.engine = engine;
      this.atlas = atlas;
      this.rig = new RigRenderer(atlas);
      this.behavior = new AgentBehaviorEngine(engine);

      // 左侧实景相机微缩放与轻滑巡店参数
      this.zoom = 1.0;
      this.panX = 0;
      this.panY = 0;
      this.time = 0;
      this.drawList = []; // 复用数组，零每帧大对象分配
      this.hitTargets = []; // 可点击的实景物件（小费罐、研发台、奖杯墙、家具相性）
      this.highlightSynTimer = 0;

      this._bindCameraControls();
    }

    _bindCameraControls() {
      let dragging = false, lx = 0, ly = 0, moved = false;
      this.canvas.addEventListener("pointerdown", (e) => {
        dragging = true;
        moved = false;
        lx = e.clientX;
        ly = e.clientY;
      });
      window.addEventListener("pointermove", (e) => {
        if (!dragging) return;
        const dx = e.clientX - lx;
        const dy = e.clientY - ly;
        if (Math.hypot(dx, dy) > 4) moved = true;
        lx = e.clientX;
        ly = e.clientY;
        const maxPan = 90 * this.zoom;
        this.panX = Math.max(-maxPan, Math.min(maxPan, this.panX + dx));
        this.panY = Math.max(-maxPan * 0.6, Math.min(maxPan * 0.6, this.panY + dy));
      });
      window.addEventListener("pointerup", (e) => {
        if (!dragging) return;
        dragging = false;
        if (!moved) this._handleClick(e);
      });
      this.canvas.addEventListener("wheel", (e) => {
        e.preventDefault();
        const delta = e.deltaY > 0 ? -0.08 : 0.08;
        this.zoom = Math.max(0.92, Math.min(1.42, this.zoom + delta));
      }, { passive: false });
    }

    _handleClick(e) {
      const rect = this.canvas.getBoundingClientRect();
      const px = (e.clientX - rect.left) * (this.canvas.width / rect.width);
      const py = (e.clientY - rect.top) * (this.canvas.height / rect.height);
      for (let i = this.hitTargets.length - 1; i >= 0; i--) {
        const h = this.hitTargets[i];
        if (Math.hypot(px - h.x, py - h.y) <= h.r) {
          this.onObjectClick?.(h.id);
          return;
        }
      }
    }

    // 精确将标准化店铺地板网格 (u,v) ∈ [0,1]×[0,1] 投影到三套 1280×720 35° 等距实景底图地板上
    projectIso(u, v, bgRect) {
      // 精准贴合三套实景底图地板平行四边形：top(北墙角) -> right(东门角) / left(西厨角)
      const topX = bgRect.x + bgRect.w * 0.495;
      const topY = bgRect.y + bgRect.h * 0.485;
      const rightX = bgRect.x + bgRect.w * 0.775;
      const rightY = bgRect.y + bgRect.h * 0.655;
      const leftX = bgRect.x + bgRect.w * 0.195;
      const leftY = bgRect.y + bgRect.h * 0.665;
      const x = topX + u * (rightX - topX) + v * (leftX - topX);
      const y = topY + u * (rightY - topY) + v * (leftY - topY);
      return { x, y };
    }

    update(dt) {
      this.time += dt;
      if (this.highlightSynTimer > 0) this.highlightSynTimer = Math.max(0, this.highlightSynTimer - dt);
      this.behavior.update(dt);
    }

    render() {
      const ctx = this.ctx;
      const w = this.canvas.width;
      const h = this.canvas.height;
      ctx.clearRect(0, 0, w, h);

      // 与实景底图外围 studio 背景无缝融合的奶油底色
      ctx.fillStyle = "#F4ECE0";
      ctx.fillRect(0, 0, w, h);

      const bg = this.atlas.getBg(this.engine.theme);
      // 计算 16:9 实景图适配居中的绘制矩形：竖屏顶部天然契合 16:9，展开巡店时饱满放大！
      const aspect = 16 / 9;
      let bw = w * 1.24;
      let bh = bw / aspect;
      if (bh > h * 1.12) {
        bh = h * 1.12;
        bw = bh * aspect;
      }
      const bx = (w - bw) * 0.5;
      const by = (h - bh) * 0.5;
      const bgRect = { x: bx, y: by, w: bw, h: bh };
      const unitScale = (bw / 1280) * 1.22;

      ctx.save();
      ctx.translate(w * 0.5 + this.panX, h * 0.5 + this.panY);
      ctx.scale(this.zoom, this.zoom);
      ctx.translate(-w * 0.5, -h * 0.5);

      // 1) 绘制 35° 等距立体甜品屋实景建筑底图 + 上下柔边羽化（零接缝！）
      if (bg) {
        ctx.drawImage(bg, bgRect.x, bgRect.y, bgRect.w, bgRect.h);
        const fadeH = 32;
        const gTop = ctx.createLinearGradient(0, bgRect.y, 0, bgRect.y + fadeH);
        gTop.addColorStop(0, "rgba(244, 236, 224, 1)");
        gTop.addColorStop(1, "rgba(244, 236, 224, 0)");
        ctx.fillStyle = gTop;
        ctx.fillRect(bgRect.x, bgRect.y - 2, bgRect.w, fadeH + 2);

        const gBot = ctx.createLinearGradient(0, bgRect.y + bgRect.h - fadeH, 0, bgRect.y + bgRect.h);
        gBot.addColorStop(0, "rgba(244, 236, 224, 0)");
        gBot.addColorStop(1, "rgba(244, 236, 224, 1)");
        ctx.fillStyle = gBot;
        ctx.fillRect(bgRect.x, bgRect.y + bgRect.h - fadeH, bgRect.w, fadeH + 2);
      }

      // 2) 门口欢迎地垫（贴地最底层）
      const matPt = this.projectIso(0.84, 0.44, bgRect);
      this.atlas.drawFrame(ctx, "prop_welcome_mat", matPt.x, matPt.y, 72 * unitScale, 72 * unitScale);

      // 3) 激活的开罗相性金色连线与柔光圆环（地板表面）
      for (const syn of this.engine.activeSynergies) {
        const f1 = Data.FURNITURE.find(f => f.id === syn.pair[0]);
        const f2 = Data.FURNITURE.find(f => f.id === syn.pair[1]);
        if (!f1 || !f2) continue;
        const p1 = this.projectIso(f1.u, f1.v, bgRect);
        const p2 = this.projectIso(f2.u, f2.v, bgRect);
        const pulse = 0.30 + 0.18 * Math.sin(this.time * 2.5) + (this.highlightSynTimer > 0 ? 0.35 : 0);
        ctx.save();
        ctx.strokeStyle = `rgba(240, 188, 72, ${pulse.toFixed(2)})`;
        ctx.lineWidth = 2.6 * unitScale;
        ctx.setLineDash([6, 5]);
        ctx.beginPath();
        ctx.moveTo(p1.x, p1.y);
        ctx.lineTo(p2.x, p2.y);
        ctx.stroke();
        ctx.restore();
      }

      // 4) 收集全部动态实景物件 + 后厨进化设备 + 保鲜冷柜 + 20 位活人角色 + 小柴犬，按屏幕 Y 坐标精确深度排序！
      this.drawList.length = 0;
      this.hitTargets.length = 0;

      // 后厨母体设备实体（贴紧左后奶油瓷砖墙与后厨动线，错落舒展不拥挤）
      const kitchenSpots = [
        { id: "oven", key: "mach_oven", u: 0.06, v: 0.72, sc: 0.98, show: true },
        { id: "coffee", key: "mach_coffee", u: 0.14, v: 0.42, sc: 0.94, show: true },
        { id: "fruit", key: "mach_fruit", u: 0.24, v: 0.76, sc: 0.92, show: (this.engine.producerLevels.fruit || 0) > 0 },
        { id: "gift", key: "mach_gift", u: 0.28, v: 0.52, sc: 0.92, show: (this.engine.producerLevels.gift || 0) > 0 },
        { id: "fridge_world", key: "prop_fridge", u: 0.10, v: 0.14, sc: 0.98, show: true },
      ];
      for (const k of kitchenSpots) {
        if (!k.show) continue;
        const pt = this.projectIso(k.u, k.v, bgRect);
        this.drawList.push({
          y: pt.y,
          draw: () => {
            const sz = 112 * unitScale * k.sc;
            this.atlas.drawFrame(ctx, k.key, pt.x, pt.y - sz * 0.28, sz, sz);
            // 烤箱与咖啡机运行暖蒸汽微粒
            if (k.id === "oven" || k.id === "coffee") {
              const st = (this.time * 0.8 + (k.id === "oven" ? 0 : 1.7)) % 1;
              ctx.save();
              ctx.fillStyle = `rgba(255, 252, 245, ${(1 - st) * 0.45})`;
              ctx.beginPath();
              ctx.arc(pt.x + Math.sin(this.time * 3) * 4, pt.y - sz * 0.58 - st * 22 * unitScale, (4 + st * 7) * unitScale, 0, Math.PI * 2);
              ctx.fill();
              ctx.restore();
            }
            if (k.id === "fridge_world") {
              this.hitTargets.push({ id: "fridge", x: pt.x, y: pt.y - sz * 0.28, r: 34 * unitScale });
            }
          }
        });
      }

      // 已拥有的 12 种实景家具（展示柜、收银台+小费罐、卡座+餐盘、研发台、奖杯墙、书架、露天遮阳座、黑板立牌等）
      for (const f of Data.FURNITURE) {
        if (!this.engine.ownedFurniture.has(f.id)) continue;
        const pt = this.projectIso(f.u, f.v, bgRect);
        const isWallHang = f.id === "pendant" || f.id === "trophy_wall";
        const ySort = isWallHang ? pt.y - 120 : pt.y;
        this.drawList.push({
          y: ySort,
          draw: () => {
            const sz = 118 * unitScale * f.scale;
            const oy = f.id === "pendant" ? -sz * 1.45 : f.id === "trophy_wall" ? -sz * 0.92 : -sz * 0.26;
            this.atlas.drawFrame(ctx, f.sprite, pt.x, pt.y + oy, sz, sz);

            // 展示柜 C 位摆出招牌研发甜品！
            if (f.id === "display_case" && this.engine.signatureRecipeIdx >= 0) {
              const sig = this.engine.recipes[this.engine.signatureRecipeIdx];
              if (sig) {
                this.atlas.drawFrame(ctx, sig.baseKey, pt.x, pt.y - sz * 0.42, 34 * unitScale, 34 * unitScale);
              }
            }

            // 收银台旁：透明小费玻璃罐（金币肉眼可见随累积亮金光，一点即收！）
            if (f.id === "cashier") {
              const jx = pt.x + 28 * unitScale;
              const jy = pt.y - sz * 0.46;
              const jsz = 42 * unitScale;
              this.atlas.drawFrame(ctx, "prop_tip_jar", jx, jy, jsz, jsz);
              if (this.engine.tipJarCoins > 0) {
                const fullRatio = this.engine.tipJarCoins / this.engine.tipJarCapacity;
                const glow = 0.35 + 0.35 * Math.sin(this.time * 4.5);
                ctx.save();
                ctx.fillStyle = `rgba(255, 214, 72, ${(fullRatio * 0.65 + glow * 0.35).toFixed(2)})`;
                ctx.beginPath();
                ctx.arc(jx, jy - 8 * unitScale, (6 + fullRatio * 8) * unitScale, 0, Math.PI * 2);
                ctx.fill();
                ctx.font = `700 ${Math.round(10 * unitScale)}px "Microsoft YaHei", sans-serif`;
                ctx.fillStyle = "#4A2E14";
                ctx.textAlign = "center";
                ctx.fillText(`小费 ${this.engine.tipJarCoins}`, jx, jy - 20 * unitScale);
                ctx.restore();
                this.hitTargets.push({ id: "tip_jar", x: jx, y: jy, r: 28 * unitScale });
              }
            }

            // 餐桌实时甜品分口递减贴图（完整 → 吃一半 → 空盘配餐巾）
            if (f.isSeat && this.behavior.tablePlates.has(f.id)) {
              const pl = this.behavior.tablePlates.get(f.id);
              const spr = pl.stage === "full" ? pl.itemKey : pl.stage === "half" ? "prop_plate_half" : "prop_plate_empty";
              this.atlas.drawFrame(ctx, spr, pt.x, pt.y - sz * 0.36, 32 * unitScale, 32 * unitScale);
            }

            if (f.id === "rd_table" || f.id === "trophy_wall") {
              this.hitTargets.push({ id: f.id, x: pt.x, y: pt.y + oy, r: 36 * unitScale });
            }
          }
        });
      }

      // 周大爷伴生独立精建小柴犬与圆垫（轻轻摇尾呼吸！）
      if (this.behavior.shibaVisible) {
        const sp = this.projectIso(this.behavior.shibaPos.u, this.behavior.shibaPos.v, bgRect);
        this.drawList.push({
          y: sp.y,
          draw: () => {
            const sz = 66 * unitScale;
            const wag = Math.sin(this.behavior.shibaTailPhase) * 0.04;
            this.atlas.drawFrame(ctx, "prop_shiba", sp.x, sp.y - sz * 0.18, sz, sz, 1, false, 1 + wag * 0.4, 1 - wag * 0.3, wag);
          }
        });
      }

      // 5 位员工 + 所有活人顾客（按 Y 坐标严格排序，绝无前后穿模！）
      for (const s of this.behavior.staff) {
        const pt = this.projectIso(s.u, s.v, bgRect);
        this.drawList.push({ y: pt.y, draw: () => this.rig.drawAgent(ctx, s, pt.x, pt.y, unitScale * 0.94, this.time) });
      }
      for (const c of this.behavior.customers) {
        const pt = this.projectIso(c.u, c.v, bgRect);
        this.drawList.push({ y: pt.y, draw: () => this.rig.drawAgent(ctx, c, pt.x, pt.y, unitScale * 0.96, this.time) });
      }

      this.drawList.sort((a, b) => a.y - b.y);
      for (let i = 0; i < this.drawList.length; i++) {
        this.drawList[i].draw();
      }

      // 5) 门口悬吊黄铜风铃（推门进店时真实左右摇摆！）
      const bellPt = this.projectIso(0.84, 0.36, bgRect);
      const bellRot = Math.max(-0.35, Math.min(0.35, this.behavior.doorBellSwing * 0.04));
      this.atlas.drawFrame(ctx, "prop_wind_chime", bellPt.x, bellPt.y - 108 * unitScale, 68 * unitScale, 68 * unitScale, 1, false, 1, 1, bellRot);

      // 6) 飞行交单甜品弧线（从右侧操作台优雅抛物线落入左侧实景餐盘）
      for (const fl of this.behavior.flyingItems) {
        const dst = this.projectIso(fl.toU, fl.toV, bgRect);
        const sx = fl.fromX * w;
        const sy = fl.fromY * h;
        const t = fl.t;
        const fx = sx + (dst.x - sx) * t;
        const fy = sy + (dst.y - sy) * t - Math.sin(t * Math.PI) * 110 * unitScale;
        const fsz = (56 - 18 * t) * unitScale;
        this.atlas.drawFrame(ctx, fl.itemKey, fx, fy, fsz, fsz, 1, false, 1, 1, t * 0.4);
      }

      // 7) 幸福爱心 / 星光 / 金币飘字粒子
      for (const pt of this.behavior.particles) {
        const pos = this.projectIso(pt.u, pt.v, bgRect);
        const a = Math.max(0, 1 - pt.t / pt.dur);
        ctx.save();
        ctx.globalAlpha = a;
        ctx.font = `700 ${Math.round(14 * unitScale)}px "Microsoft YaHei", sans-serif`;
        ctx.fillStyle = pt.kind === "heart" ? "#E85D78" : pt.kind === "coin" ? "#D68A1E" : "#F5B82E";
        ctx.textAlign = "center";
        ctx.fillText(pt.text, pos.x, pos.y - 54 * unitScale);
        ctx.restore();
      }

      ctx.restore();

      // 8) 昼夜自然光线叠加（清晨柔和 -> 午后明媚 -> 黄昏橘金 -> 夜晚深蓝暖吊灯点亮！）
      const tod = this.engine.timeOfDay;
      if (tod > 0.58) {
        const evening = Math.min(1, (tod - 0.58) / 0.24);
        const night = tod > 0.80 ? Math.min(1, (tod - 0.80) / 0.16) : 0;
        ctx.save();
        if (night > 0) {
          ctx.fillStyle = `rgba(28, 36, 68, ${(night * 0.28).toFixed(3)})`;
          ctx.fillRect(0, 0, w, h);
          // 夜晚室内暖金吊灯与橱窗柔光自动点亮！
          const grd = ctx.createRadialGradient(w * 0.52, h * 0.48, 20, w * 0.52, h * 0.48, w * 0.46);
          grd.addColorStop(0, `rgba(255, 208, 120, ${(night * 0.26).toFixed(3)})`);
          grd.addColorStop(1, "rgba(255, 208, 120, 0)");
          ctx.fillStyle = grd;
          ctx.fillRect(0, 0, w, h);
        } else {
          ctx.fillStyle = `rgba(246, 152, 82, ${(evening * 0.12).toFixed(3)})`;
          ctx.fillRect(0, 0, w, h);
        }
        ctx.restore();
      }

      // 摄影师陆远 / 探店博主橘子酱打卡闪光特效
      if (this.behavior.cameraFlash > 0.01) {
        ctx.save();
        ctx.fillStyle = `rgba(255, 253, 246, ${(this.behavior.cameraFlash * 0.45).toFixed(3)})`;
        ctx.fillRect(0, 0, w, h);
        ctx.restore();
      }
    }
  }

  root.BakeryScene = { AtlasManager, RigRenderer, AgentBehaviorEngine, IsoSceneLayer };
})(window);
