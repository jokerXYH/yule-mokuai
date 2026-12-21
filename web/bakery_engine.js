// 《梦想甜品屋》纯逻辑原子事务内核（无 DOM 依赖，与 Android BakeryEngine.java 1:1 同构）
(function (root) {
  const Data = (typeof module !== "undefined" && module.exports)
    ? require("./bakery_data.js")
    : root.BakeryData;

  const SAVE_VERSION = 1;
  const PRIMARY_KEY = "ym_bakery_save_v1_primary";
  const BACKUP_KEY = "ym_bakery_save_v1_backup";

  // 确定性伪随机（Mulberry32）保证蒙特卡洛测试可复现
  function createRng(seed) {
    let a = (seed >>> 0) || 0x9e3779b9;
    return function next() {
      a = (a + 0x6D2B79F5) >>> 0;
      let t = Math.imul(a ^ (a >>> 15), 1 | a);
      t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
      return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
    };
  }

  function fnv1a(str) {
    let h = 0x811c9dc5;
    for (let i = 0; i < str.length; i++) {
      h ^= str.charCodeAt(i);
      h = Math.imul(h, 0x01000193) >>> 0;
    }
    return h.toString(16).padStart(8, "0");
  }

  class BakeryEngine {
    constructor(seed = 20261221) {
      this.rng = createRng(seed);
      this.seed = seed >>> 0;
      this.nextUid = 1;
      this.listeners = [];
      this.resetNewGame(false);
    }

    onEvent(fn) {
      this.listeners.push(fn);
    }

    emit(type, payload) {
      for (let i = 0; i < this.listeners.length; i++) {
        this.listeners[i](type, payload);
      }
    }

    allocUid() {
      return this.nextUid++;
    }

    resetNewGame(isNgPlus = false) {
      const keepDiscovered = isNgPlus ? new Set(this.discoveredItems) : new Set();
      const keepRecipes = isNgPlus ? this.recipes.slice() : [];
      const keepThemes = isNgPlus ? new Set(this.unlockedThemes) : new Set(["french"]);
      const keepTrophies = isNgPlus ? this.trophies.slice() : [];
      const keepNgCount = isNgPlus ? (this.ngPlusCount + 1) : 0;

      this.day = 1;
      this.timeOfDay = 0.16; // 0..1: 0.0-0.35 晨光, 0.35-0.65 午后, 0.65-0.84 黄昏, 0.84-1.0 夜晚
      this.weatherIdx = 0;
      this.coins = isNgPlus ? 260 : 120;
      this.reputation = isNgPlus ? 40 : 10;
      this.energy = 100;
      this.maxEnergy = 100;
      this.morningTeaClaimed = false;
      this.tipJarCoins = 12;
      this.tipJarCapacity = 120;
      this.shopStage = 1; // 1..4 扩建阶段
      this.theme = "french";
      this.unlockedThemes = keepThemes;
      this.ngPlusCount = keepNgCount;
      this.endlessMode = false;
      this.day30Reviewed = false;

      // 4 台设备等级（0=未解锁, 1..4=进化等级）
      this.producerLevels = { oven: 1, coffee: 1, fruit: 0, gift: 0 };
      // 每台设备的 10 连洗牌袋伪随机保底池
      this.shuffleBags = { oven: [], coffee: [], fruit: [], gift: [] };

      // 7x7 盘面（索引 0..48）
      this.board = new Array(49).fill(null);

      // 实体保鲜冷柜（免费 6 格起，可金币扩至 18 格）
      this.fridgeCapacity = 6;
      this.fridge = [];

      // 满盘溢出安全气泡暂存区（确保绝不死局/吞物品）
      this.overflowQueue = [];

      // 5 秒脚踏回收桶撤销栈
      this.trashUndo = null; // { item, prevCell, sellCoins, expireMs }

      // 顾客并行订单（3~4 单）
      this.orders = [];

      // 家具拥有与摆设状态
      this.ownedFurniture = new Set(["display_case", "cashier", "booth_1"]);
      this.activeSynergies = [];

      // 图鉴、常客好感（0..500 -> Lv1..5）、招牌甜品与大赛奖杯
      this.discoveredItems = keepDiscovered;
      this.customerFavor = {};
      for (const c of Data.CUSTOMERS) {
        this.customerFavor[c.id] = isNgPlus ? 50 : 0;
      }
      this.recipes = keepRecipes;
      this.signatureRecipeIdx = this.recipes.length > 0 ? 0 : -1;
      this.trophies = keepTrophies;
      this.contestDoneDays = new Set();
      this.deliveredToday = 0;
      this.totalDelivered = 0;

      // 初始化 7x7 盘面：顶排 4 台设备槽（已解锁设备放盘面），中间送首批起步素材 + 3 级封箱惊喜障碍
      this._placeInitialBoard();
      this.recomputeSynergies();
      this.ensureOrders();
      this.assertInvariants();
    }

    _placeInitialBoard() {
      // 固定母体设备槽：idx 0=烤箱, 1=咖啡机（解锁后 idx 2=果饮台, idx 3=礼盒台）
      this.board[0] = { uid: this.allocUid(), kind: "producer", producerId: "oven", locked: true };
      this.board[1] = { uid: this.allocUid(), kind: "producer", producerId: "coffee", locked: true };

      // 起步可立刻合成的爽快开局素材
      const starter = [
        [8, 0, 1], [9, 0, 1], [10, 0, 2], [11, 0, 3],
        [15, 1, 1], [16, 1, 1], [17, 1, 2],
      ];
      for (const [idx, ch, tier] of starter) {
        this.board[idx] = this._makeItem(ch, tier);
      }

      // 盘面右下角放置 3 级独立建模封箱障碍物（牛皮纸快递箱、缠麻绳木条箱、丝带神秘礼盒）
      this.board[33] = { uid: this.allocUid(), kind: "obstacle", level: 1, hp: 1, locked: true };
      this.board[34] = { uid: this.allocUid(), kind: "obstacle", level: 1, hp: 1, locked: true };
      this.board[40] = { uid: this.allocUid(), kind: "obstacle", level: 2, hp: 2, locked: true };
      this.board[41] = { uid: this.allocUid(), kind: "obstacle", level: 2, hp: 2, locked: true };
      this.board[47] = { uid: this.allocUid(), kind: "obstacle", level: 3, hp: 3, locked: true };
      this.board[48] = { uid: this.allocUid(), kind: "obstacle", level: 3, hp: 3, locked: true };
    }

    _makeItem(chainIdx, tier) {
      const clampedTier = Math.max(1, Math.min(Data.MAX_TIER, tier));
      const def = Data.getItemDef(chainIdx, clampedTier);
      if (def) this.discoveredItems.add(def.key);
      return {
        uid: this.allocUid(),
        kind: "item",
        chainIdx,
        tier: clampedTier,
        locked: false,
      };
    }

    getUnlockedChains() {
      const list = [];
      for (const p of Data.PRODUCERS) {
        if ((this.producerLevels[p.id] || 0) > 0) list.push(p.chainIdx);
      }
      return list;
    }

    recomputeSynergies() {
      const active = [];
      for (const syn of Data.SYNERGIES) {
        if (this.ownedFurniture.has(syn.pair[0]) && this.ownedFurniture.has(syn.pair[1])) {
          active.push(syn);
        }
      }
      this.activeSynergies = active;
      // 根据家具数与口碑自动升级店铺扩建阶段 1..4
      const fCount = this.ownedFurniture.size;
      this.shopStage = fCount >= 10 ? 4 : fCount >= 7 ? 3 : fCount >= 5 ? 2 : 1;
      return active;
    }

    getBonus(type) {
      let sum = 0;
      for (const s of this.activeSynergies) {
        if (s.bonusType === type) sum += s.value;
      }
      return sum;
    }

    getEmptyBoardCells() {
      const out = [];
      for (let i = 0; i < 49; i++) {
        if (!this.board[i]) out.push(i);
      }
      return out;
    }

    // 10 连洗牌袋伪随机保底：高阶设备提高 2~3 级直出概率，且绝不连黑
    _drawTierFromBag(producerId, chainIdx) {
      const lvl = this.producerLevels[producerId] || 1;
      let bag = this.shuffleBags[producerId];
      if (!bag || bag.length === 0) {
        if (lvl === 1) bag = [1, 1, 1, 1, 1, 1, 1, 2, 2, 2];
        else if (lvl === 2) bag = [1, 1, 1, 1, 1, 2, 2, 2, 2, 3];
        else if (lvl === 3) bag = [1, 1, 1, 2, 2, 2, 2, 3, 3, 3];
        else bag = [1, 1, 2, 2, 2, 3, 3, 3, 3, 4];
        // Fisher-Yates 洗牌
        for (let i = bag.length - 1; i > 0; i--) {
          const j = Math.floor(this.rng() * (i + 1));
          const tmp = bag[i];
          bag[i] = bag[j];
          bag[j] = tmp;
        }
        this.shuffleBags[producerId] = bag;
      }
      let tier = bag.pop();
      // 智能照顾当前订单缺口：若当前存在该链 4+ 级订单且盘面已有 1 级，偶尔温和保底+1
      const hasNeed = this.orders.some(o => o.chainIdx === chainIdx && o.tier >= 4);
      if (hasNeed && tier === 1 && lvl >= 2 && this.rng() < 0.25) tier = 2;
      return Math.min(Data.MAX_TIER, tier);
    }

    // 原子操作 1：点击母体设备出料（无真实时间冷却，耗 1 点精力，满盘自动入溢出气泡绝不丢物品）
    tapProducer(cellIdx) {
      const cell = this.board[cellIdx];
      if (!cell || cell.kind !== "producer") return { ok: false, reason: "not_producer" };
      if (this.energy <= 0) {
        return { ok: false, reason: "no_energy" };
      }
      const pDef = Data.PRODUCERS.find(p => p.id === cell.producerId);
      if (!pDef) return { ok: false, reason: "bad_producer" };

      const tier = this._drawTierFromBag(pDef.id, pDef.chainIdx);
      const item = this._makeItem(pDef.chainIdx, tier);
      this.energy = Math.max(0, this.energy - 1);

      const empties = this.getEmptyBoardCells();
      if (empties.length > 0) {
        // 优先放在离设备最近的空格，视觉飞出更自然
        const pr = Math.floor(cellIdx / 7), pc = cellIdx % 7;
        empties.sort((a, b) => {
          const da = Math.abs(Math.floor(a / 7) - pr) + Math.abs((a % 7) - pc);
          const db = Math.abs(Math.floor(b / 7) - pr) + Math.abs((b % 7) - pc);
          return da - db;
        });
        const target = empties[0];
        this.board[target] = item;
        this.assertInvariants();
        this.emit("spawn", { fromCell: cellIdx, toCell: target, item });
        return { ok: true, toCell: target, item, overflow: false };
      } else {
        // 满盘安全溢出气泡暂存（反死局铁律！）
        this.overflowQueue.push(item);
        this.assertInvariants();
        this.emit("overflow", { fromCell: cellIdx, item });
        return { ok: true, toCell: -1, item, overflow: true };
      }
    }

    // 从溢出气泡取出到盘面空格
    popOverflowToBoard() {
      if (this.overflowQueue.length === 0) return { ok: false, reason: "empty" };
      const empties = this.getEmptyBoardCells();
      if (empties.length === 0) return { ok: false, reason: "board_full" };
      const item = this.overflowQueue.shift();
      const target = empties[0];
      this.board[target] = item;
      this.assertInvariants();
      this.emit("overflow_pop", { toCell: target, item });
      return { ok: true, toCell: target, item };
    }

    // 原子操作 2：拖拽/点击移动或二合一合成（合成相邻震裂封箱障碍物）
    moveOrMerge(fromIdx, toIdx) {
      if (fromIdx === toIdx || fromIdx < 0 || fromIdx >= 49 || toIdx < 0 || toIdx >= 49) {
        return { ok: false, reason: "invalid_idx" };
      }
      const src = this.board[fromIdx];
      const dst = this.board[toIdx];
      if (!src || src.kind !== "item") return { ok: false, reason: "not_item" };
      if (dst && dst.kind === "obstacle") return { ok: false, reason: "blocked_obstacle" };
      if (dst && dst.kind === "producer") return { ok: false, reason: "blocked_producer" };

      // 情况 A：移动到空格
      if (!dst) {
        this.board[toIdx] = src;
        this.board[fromIdx] = null;
        this.assertInvariants();
        this.emit("move", { fromIdx, toIdx, item: src });
        return { ok: true, action: "move", toIdx };
      }

      // 情况 B：同链同级且未封顶 -> 二合一升级！
      if (dst.kind === "item" && dst.chainIdx === src.chainIdx && dst.tier === src.tier && src.tier < Data.MAX_TIER) {
        const merged = this._makeItem(src.chainIdx, src.tier + 1);
        merged.locked = Boolean(src.locked || dst.locked);
        this.board[toIdx] = merged;
        this.board[fromIdx] = null;

        // 震裂相邻 4 方向封箱障碍物！
        const unboxed = this._damageAdjacentObstacles(toIdx);
        // 合成本身给予微小金币和口碑成就感
        const mergeBonus = merged.tier >= 5 ? merged.tier : 0;
        if (mergeBonus > 0) this.coins += mergeBonus;

        this.assertInvariants();
        this.emit("merge", { fromIdx, toIdx, item: merged, unboxed });
        return { ok: true, action: "merge", toIdx, item: merged, unboxed };
      }

      // 情况 C：与另一格不同物品平滑互换位置（绝不卡手）
      if (dst.kind === "item") {
        this.board[toIdx] = src;
        this.board[fromIdx] = dst;
        this.assertInvariants();
        this.emit("swap", { fromIdx, toIdx });
        return { ok: true, action: "swap", toIdx };
      }
      return { ok: false, reason: "no_op" };
    }

    _damageAdjacentObstacles(centerIdx) {
      const r = Math.floor(centerIdx / 7), c = centerIdx % 7;
      const dirs = [[-1, 0], [1, 0], [0, -1], [0, 1]];
      const unboxed = [];
      for (const [dr, dc] of dirs) {
        const nr = r + dr, nc = c + dc;
        if (nr < 0 || nr >= 7 || nc < 0 || nc >= 7) continue;
        const ni = nr * 7 + nc;
        const cell = this.board[ni];
        if (cell && cell.kind === "obstacle") {
          cell.hp -= 1;
          if (cell.hp <= 0) {
            const chains = this.getUnlockedChains();
            const ch = chains[Math.floor(this.rng() * chains.length)] || 0;
            const giftTier = Math.min(4, cell.level + 1);
            const rewardItem = this._makeItem(ch, giftTier);
            const rewardCoins = cell.level * 18;
            this.coins += rewardCoins;
            this.board[ni] = rewardItem;
            unboxed.push({ cellIdx: ni, prevLevel: cell.level, item: rewardItem, coins: rewardCoins });
          } else {
            unboxed.push({ cellIdx: ni, cracked: true, hpLeft: cell.hp });
          }
        }
      }
      return unboxed;
    }

    // 原子操作 3：长按锁定 / 解锁物品（防误卖误合）
    toggleLock(cellIdx) {
      const cell = this.board[cellIdx];
      if (!cell || cell.kind !== "item") return { ok: false };
      cell.locked = !cell.locked;
      this.assertInvariants();
      this.emit("lock", { cellIdx, locked: cell.locked });
      return { ok: true, locked: cell.locked };
    }

    // 原子操作 4：实体保鲜冷柜存入 / 取出 / 扩容
    storeInFridge(cellIdx) {
      const cell = this.board[cellIdx];
      if (!cell || cell.kind !== "item") return { ok: false, reason: "not_item" };
      if (this.fridge.length >= this.fridgeCapacity) return { ok: false, reason: "fridge_full" };
      this.fridge.push(cell);
      this.board[cellIdx] = null;
      this.assertInvariants();
      this.emit("fridge_in", { cellIdx, item: cell });
      return { ok: true, item: cell };
    }

    takeFromFridge(fridgeIdx) {
      if (fridgeIdx < 0 || fridgeIdx >= this.fridge.length) return { ok: false, reason: "bad_idx" };
      const empties = this.getEmptyBoardCells();
      if (empties.length === 0) return { ok: false, reason: "board_full" };
      const item = this.fridge.splice(fridgeIdx, 1)[0];
      const toCell = empties[0];
      this.board[toCell] = item;
      this.assertInvariants();
      this.emit("fridge_out", { toCell, item });
      return { ok: true, toCell, item };
    }

    expandFridge() {
      if (this.fridgeCapacity >= Data.MAX_FRIDGE_SLOTS) return { ok: false, reason: "max_cap" };
      const cost = 60 + (this.fridgeCapacity - 6) * 35;
      if (this.coins < cost) return { ok: false, reason: "no_coins", cost };
      this.coins -= cost;
      this.fridgeCapacity = Math.min(Data.MAX_FRIDGE_SLOTS, this.fridgeCapacity + 2);
      this.assertInvariants();
      this.emit("fridge_expand", { capacity: this.fridgeCapacity });
      return { ok: true, capacity: this.fridgeCapacity, cost };
    }

    // 原子操作 5：脚踏回收桶丢弃（带 5 秒撤销，锁定物品不可丢弃）
    trashItem(cellIdx, nowMs = Date.now()) {
      const cell = this.board[cellIdx];
      if (!cell || cell.kind !== "item") return { ok: false, reason: "not_item" };
      if (cell.locked) return { ok: false, reason: "locked" };
      const def = Data.getItemDef(cell.chainIdx, cell.tier);
      const sellCoins = Math.max(2, Math.floor((def ? def.price : 4) * 0.35));
      this.coins += sellCoins;
      this.board[cellIdx] = null;
      this.trashUndo = { item: cell, prevCell: cellIdx, sellCoins, expireMs: nowMs + 5000 };
      this.assertInvariants();
      this.emit("trash", { cellIdx, item: cell, sellCoins });
      return { ok: true, sellCoins };
    }

    undoTrash(nowMs = Date.now()) {
      if (!this.trashUndo) return { ok: false, reason: "nothing" };
      if (nowMs > this.trashUndo.expireMs) {
        this.trashUndo = null;
        return { ok: false, reason: "expired" };
      }
      const { item, prevCell, sellCoins } = this.trashUndo;
      let target = !this.board[prevCell] ? prevCell : -1;
      if (target < 0) {
        const empties = this.getEmptyBoardCells();
        target = empties.length > 0 ? empties[0] : -1;
      }
      if (target < 0) return { ok: false, reason: "board_full" };
      this.coins = Math.max(0, this.coins - sellCoins);
      this.board[target] = item;
      this.trashUndo = null;
      this.assertInvariants();
      this.emit("undo_trash", { toCell: target, item });
      return { ok: true, toCell: target, item };
    }

    // 订单系统：3~4 单并行，85% 在 3~6 级舒适区间
    ensureOrders() {
      const targetCount = this.shopStage >= 3 ? 4 : 3;
      const unlocked = this.getUnlockedChains();
      while (this.orders.length < targetCount) {
        this.orders.push(this._generateOrder(unlocked));
      }
    }

    _generateOrder(unlocked) {
      const chainIdx = unlocked[Math.floor(this.rng() * unlocked.length)] || 0;
      const prodDef = Data.PRODUCERS.find(p => p.chainIdx === chainIdx);
      const prodLvl = prodDef ? (this.producerLevels[prodDef.id] || 1) : 1;

      // 85% 常规订单在 3~6 级，新手前 3 单温和在 2~4 级
      let tier;
      if (this.totalDelivered < 3) {
        tier = 2 + Math.floor(this.rng() * 3); // 2..4
      } else {
        const r = this.rng();
        if (r < 0.28) tier = 3;
        else if (r < 0.58) tier = 4;
        else if (r < 0.82) tier = Math.min(5, 3 + prodLvl);
        else if (r < 0.94) tier = Math.min(6, 4 + prodLvl);
        else tier = Math.min(7, 5 + Math.floor(prodLvl / 2));
      }
      tier = Math.max(2, Math.min(Data.MAX_TIER, tier));

      // 挑选不重复的活人常客/贵宾
      const busyIds = new Set(this.orders.map(o => o.customerId));
      const vipChance = this.reputation >= 45 ? 0.22 : 0.08;
      const pool = Data.CUSTOMERS.filter(c => !busyIds.has(c.id) && (this.rng() < vipChance ? true : c.role === "regular"));
      const cust = pool.length > 0
        ? pool[Math.floor(this.rng() * pool.length)]
        : Data.CUSTOMERS[Math.floor(this.rng() * Data.CUSTOMERS.length)];

      const def = Data.getItemDef(chainIdx, tier);
      const weather = Data.WEATHERS[this.weatherIdx];
      const hotMult = weather.hotChain === chainIdx ? 1.25 : 1.0;
      const sigMult = (this.signatureRecipeIdx >= 0 && this.recipes[this.signatureRecipeIdx]?.chainIdx === chainIdx) ? 1.18 : 1.0;
      const vipMult = cust.role === "vip" ? 1.35 : 1.0;
      const priceMult = 1.0 + this.getBonus("price");

      const rewardCoins = Math.round(def.price * 1.45 * hotMult * sigMult * vipMult * priceMult);
      const rewardRep = Math.max(2, Math.round((tier * 1.6 + (cust.role === "vip" ? 4 : 0)) * (1 + this.getBonus("rep"))));
      // 反恶心人铁律 1：交付订单返还 60%~100% 精力（按阶数动态返还 8~36 点精力）
      const energyRefund = Math.min(38, Math.round(6 + tier * 4.5));

      return {
        uid: this.allocUid(),
        customerId: cust.id,
        customerName: cust.name,
        isVip: cust.role === "vip",
        chainIdx,
        tier,
        itemKey: def.key,
        itemName: def.name,
        rewardCoins,
        rewardRep,
        energyRefund,
        isHot: weather.hotChain === chainIdx,
      };
    }

    findMatchingBoardCell(chainIdx, tier) {
      for (let i = 0; i < 49; i++) {
        const c = this.board[i];
        if (c && c.kind === "item" && c.chainIdx === chainIdx && c.tier === tier) return i;
      }
      return -1;
    }

    findMatchingFridgeIdx(chainIdx, tier) {
      for (let i = 0; i < this.fridge.length; i++) {
        const c = this.fridge[i];
        if (c && c.chainIdx === chainIdx && c.tier === tier) return i;
      }
      return -1;
    }

    canDeliverOrder(orderUid) {
      const ord = this.orders.find(o => o.uid === orderUid);
      if (!ord) return false;
      return this.findMatchingBoardCell(ord.chainIdx, ord.tier) >= 0 ||
             this.findMatchingFridgeIdx(ord.chainIdx, ord.tier) >= 0;
    }

    // 原子操作 6：一键交付订单（自动飞餐入左侧实景店铺、付款、加口碑、涨好感、回精力、攒小费罐！）
    deliverOrder(orderUid) {
      const idx = this.orders.findIndex(o => o.uid === orderUid);
      if (idx < 0) return { ok: false, reason: "no_order" };
      const ord = this.orders[idx];

      let fromCell = this.findMatchingBoardCell(ord.chainIdx, ord.tier);
      let fromFridge = -1;
      if (fromCell >= 0) {
        this.board[fromCell] = null;
      } else {
        fromFridge = this.findMatchingFridgeIdx(ord.chainIdx, ord.tier);
        if (fromFridge >= 0) {
          this.fridge.splice(fromFridge, 1);
        } else {
          return { ok: false, reason: "missing_item" };
        }
      }

      this.orders.splice(idx, 1);
      this.coins += ord.rewardCoins;
      this.reputation += ord.rewardRep;
      this.energy = Math.min(this.maxEnergy, this.energy + ord.energyRefund);
      this.deliveredToday += 1;
      this.totalDelivered += 1;

      // 小费玻璃罐累积
      const tipGain = Math.max(3, Math.round(ord.rewardCoins * 0.14 * (1 + this.getBonus("tip"))));
      this.tipJarCoins = Math.min(this.tipJarCapacity, this.tipJarCoins + tipGain);

      // 常客 5 级好感增长
      const favorGain = Math.round((16 + ord.tier * 4) * (1 + this.getBonus("favor")));
      this.customerFavor[ord.customerId] = Math.min(500, (this.customerFavor[ord.customerId] || 0) + favorGain);

      // 自然推进店铺昼夜光线（早 -> 午 -> 黄昏 -> 暖灯夜色）
      this.timeOfDay = Math.min(0.95, this.timeOfDay + 0.085);

      this.ensureOrders();
      this.assertInvariants();
      this.emit("deliver", { order: ord, fromCell, fromFridge, tipGain, favorGain });
      return { ok: true, order: ord, tipGain, favorGain };
    }

    // 免费早茶补给（每日一次 +40 精力）
    claimMorningTea() {
      if (this.morningTeaClaimed) return { ok: false, reason: "claimed" };
      this.morningTeaClaimed = true;
      this.energy = Math.min(this.maxEnergy, this.energy + 40);
      this.assertInvariants();
      this.emit("morning_tea", { energy: this.energy });
      return { ok: true, energy: this.energy };
    }

    // 一键收取柜台小费玻璃罐
    collectTipJar() {
      if (this.tipJarCoins <= 0) return { ok: false, amount: 0 };
      const amount = this.tipJarCoins;
      this.coins += amount;
      this.tipJarCoins = 0;
      this.assertInvariants();
      this.emit("tip_collect", { amount });
      return { ok: true, amount };
    }

    // 随时打烊进入下一营业日（无现实等待！回满精力 + 切换天气黑板 + 7日大赛提示 + 30天评星）
    advanceNextDay() {
      this.day += 1;
      this.timeOfDay = 0.14;
      this.weatherIdx = (this.day - 1) % Data.WEATHERS.length;
      this.energy = this.maxEnergy;
      this.morningTeaClaimed = false;
      this.deliveredToday = 0;

      // 刷新一单契合今日天气的新订单
      if (this.orders.length > 0) {
        this.orders.pop();
      }
      this.ensureOrders();

      const contestDue = this.getActiveContest();
      const day30Due = (this.day >= 30 && !this.day30Reviewed);
      this.assertInvariants();
      this.emit("next_day", { day: this.day, weather: Data.WEATHERS[this.weatherIdx], contestDue, day30Due });
      return { ok: true, day: this.day, contestDue, day30Due };
    }

    // 解锁或升级 4 台母体进化设备
    upgradeOrUnlockProducer(producerId) {
      const pDef = Data.PRODUCERS.find(p => p.id === producerId);
      if (!pDef) return { ok: false, reason: "bad_id" };
      const curLvl = this.producerLevels[producerId] || 0;
      if (curLvl >= 4) return { ok: false, reason: "max_lvl" };

      const cost = curLvl === 0 ? pDef.unlockCost : pDef.upgradeCosts[curLvl];
      if (this.coins < cost) return { ok: false, reason: "no_coins", cost };

      if (curLvl === 0) {
        // 放置设备到顶排 0..3，如果该格有物品则安全移到空位或溢出气泡
        const slot = pDef.chainIdx;
        const existing = this.board[slot];
        if (existing && existing.kind === "item") {
          const empties = this.getEmptyBoardCells();
          if (empties.length > 0) this.board[empties[0]] = existing;
          else this.overflowQueue.push(existing);
        }
        this.board[slot] = { uid: this.allocUid(), kind: "producer", producerId: pDef.id, locked: true };
      }
      this.coins -= cost;
      this.producerLevels[producerId] = curLvl + 1;
      this.shuffleBags[producerId] = [];
      this.assertInvariants();
      this.emit("producer_upgrade", { producerId, level: curLvl + 1 });
      return { ok: true, level: curLvl + 1 };
    }

    // 购买实景家具并立刻激活开罗相性连线
    buyFurniture(furnId) {
      const fDef = Data.FURNITURE.find(f => f.id === furnId);
      if (!fDef) return { ok: false, reason: "bad_id" };
      if (this.ownedFurniture.has(furnId)) return { ok: false, reason: "owned" };
      if (this.coins < fDef.cost) return { ok: false, reason: "no_coins", cost: fDef.cost };

      const prevSyns = new Set(this.activeSynergies.map(s => s.id));
      this.coins -= fDef.cost;
      this.ownedFurniture.add(furnId);
      this.recomputeSynergies();
      const newSyns = this.activeSynergies.filter(s => !prevSyns.has(s.id));
      this.reputation += 12 + newSyns.length * 10;
      this.ensureOrders();
      this.assertInvariants();
      this.emit("furniture_buy", { furn: fDef, newSyns });
      return { ok: true, furn: fDef, newSyns };
    }

    // 切换或解锁三大实景店铺主题
    selectOrUnlockTheme(themeId) {
      const tDef = Data.THEMES.find(t => t.id === themeId);
      if (!tDef) return { ok: false, reason: "bad_id" };
      if (!this.unlockedThemes.has(themeId)) {
        if (this.coins < tDef.cost) return { ok: false, reason: "no_coins", cost: tDef.cost };
        this.coins -= tDef.cost;
        this.unlockedThemes.add(themeId);
        this.reputation += 25;
      }
      this.theme = themeId;
      this.assertInvariants();
      this.emit("theme_change", { theme: tDef });
      return { ok: true, theme: tDef };
    }

    // 创意甜品研发台：基底(5级+) + 2种独立辅料 -> 口感/香气/颜值三维打分 + 命名入招牌橱窗
    researchDessert(chainIdx, baseTier, top1Id, top2Id, customName = "") {
      if (baseTier < 5 || baseTier > Data.MAX_TIER) return { ok: false, reason: "need_tier5" };
      const t1 = Data.TOPPINGS.find(t => t.id === top1Id);
      const t2 = Data.TOPPINGS.find(t => t.id === top2Id);
      if (!t1 || !t2) return { ok: false, reason: "bad_topping" };
      const cost = 45;
      if (this.coins < cost) return { ok: false, reason: "no_coins", cost };

      this.coins -= cost;
      const rdBonus = 1.0 + this.getBonus("rd");
      const baseScore = 24 + (baseTier - 4) * 11;
      const syn1 = t1.bestChain === chainIdx ? 12 : 4;
      const syn2 = t2.bestChain === chainIdx ? 12 : 4;
      const pairBonus = (top1Id !== top2Id) ? 10 : 2;

      const taste = Math.min(100, Math.round((baseScore + t1.taste + t2.taste * 0.7 + syn1) * rdBonus));
      const aroma = Math.min(100, Math.round((baseScore + t1.aroma * 0.7 + t2.aroma + syn2) * rdBonus));
      const visual = Math.min(100, Math.round((baseScore + t1.visual * 0.8 + t2.visual * 0.8 + pairBonus) * rdBonus));
      const total = taste + aroma + visual;

      const baseDef = Data.getItemDef(chainIdx, baseTier);
      const autoName = customName.trim() || `${t1.name.slice(0, 2)}${t2.name.slice(0, 2)}·${baseDef.name}`;
      const recipe = {
        uid: this.allocUid(),
        name: autoName.slice(0, 14),
        chainIdx,
        baseTier,
        baseKey: baseDef.key,
        toppings: [t1.id, t2.id],
        taste, aroma, visual, total,
        day: this.day,
      };
      this.recipes.unshift(recipe);
      if (this.recipes.length > 24) this.recipes.length = 24;
      if (this.signatureRecipeIdx < 0 || total >= (this.recipes[this.signatureRecipeIdx]?.total || 0)) {
        this.signatureRecipeIdx = 0;
      }
      this.reputation += Math.round(total / 20);
      this.assertInvariants();
      this.emit("research", { recipe });
      return { ok: true, recipe };
    }

    // 7 日周期城市甜品大赛
    getActiveContest() {
      for (const c of Data.CONTESTS) {
        if (this.day >= c.day && !this.contestDoneDays.has(c.id)) return c;
      }
      return null;
    }

    enterContest(contestId, recipeIdx = 0) {
      const cDef = Data.CONTESTS.find(c => c.id === contestId);
      if (!cDef) return { ok: false, reason: "bad_contest" };
      if (this.contestDoneDays.has(cDef.id)) return { ok: false, reason: "done" };

      const recipe = this.recipes[recipeIdx] || null;
      // 3 位评委逐项打分（开罗经典演出数据）：美味度 / 创意度 / 店面氛围
      const baseTaste = recipe ? recipe.taste : (48 + Math.min(35, this.discoveredItems.size * 1.4));
      const baseAroma = recipe ? recipe.aroma : (46 + this.activeSynergies.length * 4);
      const baseVisual = recipe ? recipe.visual : (45 + this.ownedFurniture.size * 4);
      const themeMatch = (recipe && recipe.chainIdx === cDef.focusChain) ? 28 : 10;
      const shopAura = Math.min(45, this.activeSynergies.length * 5 + this.shopStage * 6);

      const j1 = Math.min(120, Math.round(baseTaste + themeMatch * 0.5));
      const j2 = Math.min(120, Math.round(baseAroma + themeMatch * 0.5));
      const j3 = Math.min(120, Math.round(baseVisual + shopAura * 0.6));
      const total = j1 + j2 + j3;
      const rank = total >= cDef.targetScore ? "gold" : total >= cDef.targetScore * 0.8 ? "silver" : "bronze";

      this.contestDoneDays.add(cDef.id);
      const coinAward = rank === "gold" ? cDef.rewardCoins : rank === "silver" ? Math.round(cDef.rewardCoins * 0.65) : Math.round(cDef.rewardCoins * 0.4);
      const repAward = rank === "gold" ? cDef.rewardRep : Math.round(cDef.rewardRep * 0.6);
      this.coins += coinAward;
      this.reputation += repAward;

      const trophy = {
        contestId: cDef.id,
        contestName: cDef.name,
        trophyName: cDef.trophyName,
        rank,
        score: total,
        judges: [j1, j2, j3],
        recipeName: recipe ? recipe.name : "经典手作拼盘",
        day: this.day,
      };
      this.trophies.push(trophy);
      this.assertInvariants();
      this.emit("contest_result", { contest: cDef, trophy, coinAward, repAward });
      return { ok: true, trophy, coinAward, repAward };
    }

    // 30 天主线评星总结（可选择继续无尽模式或带图鉴/招牌开启开罗二周目）
    computeStarReview() {
      const score = this.reputation * 2 + this.discoveredItems.size * 18 + this.activeSynergies.length * 25 + this.trophies.length * 60 + this.recipes.length * 20;
      const stars = score >= 950 ? 5 : score >= 700 ? 4 : score >= 480 ? 3 : score >= 280 ? 2 : 1;
      const title = stars >= 5 ? "城市三星殿堂甜品屋" : stars >= 4 ? "人气排队网红名店" : stars >= 3 ? "街角治愈金牌甜品屋" : "温馨成长烘焙小馆";
      this.day30Reviewed = true;
      return { score, stars, title };
    }

    // 不变量断言：保证零吞道具、零负数、零非法阶数、零重复 UID
    assertInvariants() {
      if (this.board.length !== 49) throw new Error("Invariant: board.length !== 49");
      if (!Number.isFinite(this.coins) || this.coins < 0) throw new Error("Invariant: negative coins");
      if (!Number.isFinite(this.reputation) || this.reputation < 0) throw new Error("Invariant: negative rep");
      if (this.energy < 0 || this.energy > this.maxEnergy) throw new Error("Invariant: energy out of bounds");
      if (this.fridge.length > this.fridgeCapacity) throw new Error("Invariant: fridge overflow");
      if (this.fridgeCapacity < 6 || this.fridgeCapacity > Data.MAX_FRIDGE_SLOTS) throw new Error("Invariant: fridge cap");

      const seen = new Set();
      const checkNode = (n) => {
        if (!n) return;
        if (seen.has(n.uid)) throw new Error("Invariant: duplicate uid " + n.uid);
        seen.add(n.uid);
        if (n.kind === "item") {
          if (n.chainIdx < 0 || n.chainIdx >= Data.CHAINS.length) throw new Error("Invariant: bad chainIdx");
          if (n.tier < 1 || n.tier > Data.MAX_TIER) throw new Error("Invariant: bad tier " + n.tier);
        }
      };
      for (const c of this.board) checkNode(c);
      for (const f of this.fridge) checkNode(f);
      for (const q of this.overflowQueue) checkNode(q);
    }

    // 双槽存档序列化 + FNV-1a 校验和
    toSaveObject() {
      return {
        v: SAVE_VERSION,
        seed: this.seed,
        nextUid: this.nextUid,
        day: this.day,
        timeOfDay: this.timeOfDay,
        weatherIdx: this.weatherIdx,
        coins: this.coins,
        reputation: this.reputation,
        energy: this.energy,
        maxEnergy: this.maxEnergy,
        morningTeaClaimed: this.morningTeaClaimed,
        tipJarCoins: this.tipJarCoins,
        theme: this.theme,
        unlockedThemes: Array.from(this.unlockedThemes),
        ngPlusCount: this.ngPlusCount,
        endlessMode: this.endlessMode,
        day30Reviewed: this.day30Reviewed,
        producerLevels: this.producerLevels,
        shuffleBags: this.shuffleBags,
        board: this.board,
        fridgeCapacity: this.fridgeCapacity,
        fridge: this.fridge,
        overflowQueue: this.overflowQueue,
        orders: this.orders,
        ownedFurniture: Array.from(this.ownedFurniture),
        discoveredItems: Array.from(this.discoveredItems),
        customerFavor: this.customerFavor,
        recipes: this.recipes,
        signatureRecipeIdx: this.signatureRecipeIdx,
        trophies: this.trophies,
        contestDoneDays: Array.from(this.contestDoneDays),
        deliveredToday: this.deliveredToday,
        totalDelivered: this.totalDelivered,
      };
    }

    serializeChecked() {
      const payload = JSON.stringify(this.toSaveObject());
      return JSON.stringify({ v: SAVE_VERSION, crc: fnv1a(payload), payload });
    }

    loadChecked(envelopeStr) {
      if (!envelopeStr) return false;
      try {
        const env = JSON.parse(envelopeStr);
        if (!env || typeof env.payload !== "string" || fnv1a(env.payload) !== env.crc) return false;
        const s = JSON.parse(env.payload);
        if (!s || !Array.isArray(s.board) || s.board.length !== 49) return false;

        this.seed = s.seed || 20261221;
        this.nextUid = Math.max(1, Number(s.nextUid) || 1);
        this.day = Math.max(1, Number(s.day) || 1);
        this.timeOfDay = Math.max(0, Math.min(1, Number(s.timeOfDay) || 0.16));
        this.weatherIdx = Math.max(0, Math.min(Data.WEATHERS.length - 1, Number(s.weatherIdx) || 0));
        this.coins = Math.max(0, Number(s.coins) || 0);
        this.reputation = Math.max(0, Number(s.reputation) || 0);
        this.maxEnergy = Math.max(100, Number(s.maxEnergy) || 100);
        this.energy = Math.max(0, Math.min(this.maxEnergy, Number(s.energy) || 0));
        this.morningTeaClaimed = Boolean(s.morningTeaClaimed);
        this.tipJarCoins = Math.max(0, Math.min(this.tipJarCapacity, Number(s.tipJarCoins) || 0));
        this.theme = Data.THEMES.some(t => t.id === s.theme) ? s.theme : "french";
        this.unlockedThemes = new Set(Array.isArray(s.unlockedThemes) ? s.unlockedThemes : ["french"]);
        this.unlockedThemes.add("french");
        this.ngPlusCount = Math.max(0, Number(s.ngPlusCount) || 0);
        this.endlessMode = Boolean(s.endlessMode);
        this.day30Reviewed = Boolean(s.day30Reviewed);
        this.producerLevels = Object.assign({ oven: 1, coffee: 1, fruit: 0, gift: 0 }, s.producerLevels || {});
        this.shuffleBags = Object.assign({ oven: [], coffee: [], fruit: [], gift: [] }, s.shuffleBags || {});
        this.board = s.board;
        this.fridgeCapacity = Math.max(6, Math.min(Data.MAX_FRIDGE_SLOTS, Number(s.fridgeCapacity) || 6));
        this.fridge = Array.isArray(s.fridge) ? s.fridge.slice(0, this.fridgeCapacity) : [];
        this.overflowQueue = Array.isArray(s.overflowQueue) ? s.overflowQueue : [];
        this.orders = Array.isArray(s.orders) ? s.orders : [];
        this.ownedFurniture = new Set(Array.isArray(s.ownedFurniture) ? s.ownedFurniture : ["display_case", "cashier", "booth_1"]);
        this.discoveredItems = new Set(Array.isArray(s.discoveredItems) ? s.discoveredItems : []);
        this.customerFavor = Object.assign({}, this.customerFavor, s.customerFavor || {});
        this.recipes = Array.isArray(s.recipes) ? s.recipes : [];
        this.signatureRecipeIdx = Number.isInteger(s.signatureRecipeIdx) ? s.signatureRecipeIdx : -1;
        this.trophies = Array.isArray(s.trophies) ? s.trophies : [];
        this.contestDoneDays = new Set(Array.isArray(s.contestDoneDays) ? s.contestDoneDays : []);
        this.deliveredToday = Math.max(0, Number(s.deliveredToday) || 0);
        this.totalDelivered = Math.max(0, Number(s.totalDelivered) || 0);
        this.trashUndo = null;

        this.recomputeSynergies();
        this.ensureOrders();
        this.assertInvariants();
        return true;
      } catch (_err) {
        return false;
      }
    }

    saveToStorage(storage = (typeof localStorage !== "undefined" ? localStorage : null)) {
      if (!storage) return false;
      const packed = this.serializeChecked();
      const prevPrimary = storage.getItem(PRIMARY_KEY);
      if (prevPrimary) storage.setItem(BACKUP_KEY, prevPrimary);
      storage.setItem(PRIMARY_KEY, packed);
      return true;
    }

    loadFromStorage(storage = (typeof localStorage !== "undefined" ? localStorage : null)) {
      if (!storage) return false;
      if (this.loadChecked(storage.getItem(PRIMARY_KEY))) return true;
      if (this.loadChecked(storage.getItem(BACKUP_KEY))) return true;
      return false;
    }
  }

  if (typeof module !== "undefined" && module.exports) {
    module.exports = { BakeryEngine, fnv1a };
  } else {
    root.BakeryEngine = BakeryEngine;
  }
})(typeof window !== "undefined" ? window : globalThis);
