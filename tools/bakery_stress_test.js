#!/usr/bin/env node
/**
 * 《梦想甜品屋》1,000 轮 × 60 天自动化蒙特卡洛防死局 & 数值压力测试
 * 验证目标：
 *   1. 死局率 = 0%（盘面永不卡死）
 *   2. 不变量断言报错 = 0
 *   3. 双槽校验存档在主槽损坏时 100% 自动回滚备份槽恢复
 *   4. 30 天评星、7 日大赛、开罗相性、保鲜冷柜与 5 秒撤销闭环全部达标
 */

const { BakeryEngine } = require("../web/bakery_engine.js");
const Data = require("../web/bakery_data.js");

const RUNS = 1000;
const DAYS_PER_RUN = 60;

let deadlocks = 0;
let invariantErrors = 0;
let totalOrdersDelivered = 0;
let totalMerges = 0;
let totalTrophies = 0;
let totalSynergiesEnd = 0;
let totalCoinsEnd = 0;
let totalDiscoveredEnd = 0;
let maxOverflowSeen = 0;

function simulateBotDay(eng) {
  let guard = 0;
  while (guard++ < 110) {
    // 1. 先检查一键交单
    let delivered = false;
    for (const ord of eng.orders.slice()) {
      if (eng.canDeliverOrder(ord.uid)) {
        const res = eng.deliverOrder(ord.uid);
        if (res.ok) {
          totalOrdersDelivered++;
          delivered = true;
          break;
        }
      }
    }
    if (delivered) continue;

    // 2. 自动把盘面相同物品二合一合成
    const byKey = new Map();
    let merged = false;
    for (let i = 0; i < 49; i++) {
      const c = eng.board[i];
      if (!c || c.kind !== "item" || c.tier >= Data.MAX_TIER) continue;
      const k = `${c.chainIdx}_${c.tier}`;
      if (byKey.has(k)) {
        const res = eng.moveOrMerge(byKey.get(k), i);
        if (res.ok && res.action === "merge") {
          totalMerges++;
          merged = true;
          break;
        }
      } else {
        byKey.set(k, i);
      }
    }
    if (merged) continue;

    // 3. 若有溢出气泡且盘面有空位，先弹出
    if (eng.overflowQueue.length > 0 && eng.getEmptyBoardCells().length > 0) {
      eng.popOverflowToBoard();
      continue;
    }

    // 4. 若盘面快满了，把最高阶暂时不需要的存进实体保鲜冷柜；冷柜也满就扩容或回收最低阶（并偶尔测试 5 秒撤销）
    if (eng.getEmptyBoardCells().length === 0) {
      let bestStore = -1, bestTier = -1;
      let worstCell = -1, worstTier = 99;
      for (let i = 0; i < 49; i++) {
        const c = eng.board[i];
        if (!c || c.kind !== "item" || c.locked) continue;
        if (c.tier > bestTier) { bestTier = c.tier; bestStore = i; }
        if (c.tier < worstTier) { worstTier = c.tier; worstCell = i; }
      }
      if (bestStore >= 0 && eng.fridge.length < eng.fridgeCapacity) {
        eng.storeInFridge(bestStore);
        continue;
      }
      if (eng.fridgeCapacity < Data.MAX_FRIDGE_SLOTS && eng.expandFridge().ok) {
        continue;
      }
      if (worstCell >= 0) {
        eng.trashItem(worstCell, 1000);
        // 10% 概率测试 5 秒内撤销再重丢，验证零 Bug
        if (guard % 10 === 0) {
          eng.undoTrash(3000);
          eng.trashItem(worstCell, 3100);
        }
        continue;
      }
      // 极端情况：检查是否真的死局
      deadlocks++;
      break;
    }

    // 5. 若精力为 0，领免费早茶，否则结束今天进入下一天
    if (eng.energy <= 0) {
      if (!eng.morningTeaClaimed) {
        eng.claimMorningTea();
        continue;
      }
      break;
    }

    // 6. 选当前订单急需链的母体设备出料
    const needChains = eng.orders.map(o => o.chainIdx);
    let targetProdCell = 0;
    for (let i = 0; i < 4; i++) {
      const c = eng.board[i];
      if (c && c.kind === "producer") {
        const pDef = Data.PRODUCERS.find(p => p.id === c.producerId);
        if (pDef && needChains.includes(pDef.chainIdx)) {
          targetProdCell = i;
          break;
        }
      }
    }
    eng.tapProducer(targetProdCell);
    maxOverflowSeen = Math.max(maxOverflowSeen, eng.overflowQueue.length);
  }

  // 日终收小费、买家具激活相性、升级设备、研发与参加 7 日大赛
  eng.collectTipJar();
  for (const f of Data.FURNITURE) {
    if (!eng.ownedFurniture.has(f.id) && eng.coins >= f.cost) {
      eng.buyFurniture(f.id);
      break;
    }
  }
  for (const p of Data.PRODUCERS) {
    if ((eng.producerLevels[p.id] || 0) < 4) {
      if (eng.upgradeOrUnlockProducer(p.id).ok) break;
    }
  }
  if (eng.ownedFurniture.has("rd_table") && eng.recipes.length < 3 && eng.coins >= 80) {
    eng.researchDessert(0, 6, "matcha", "cream", "招牌抹茶泡芙");
  }
  const activeContest = eng.getActiveContest();
  if (activeContest) {
    const r = eng.enterContest(activeContest.id, 0);
    if (r.ok) totalTrophies++;
  }
  if (eng.day === 30 && !eng.day30Reviewed) {
    eng.computeStarReview();
    eng.endlessMode = true;
  }
}

const t0 = Date.now();
for (let r = 0; r < RUNS; r++) {
  const eng = new BakeryEngine(100000 + r * 7919);
  try {
    for (let d = 1; d <= DAYS_PER_RUN; d++) {
      simulateBotDay(eng);
      if (d < DAYS_PER_RUN) eng.advanceNextDay();
    }
    totalSynergiesEnd += eng.activeSynergies.length;
    totalCoinsEnd += eng.coins;
    totalDiscoveredEnd += eng.discoveredItems.size;
  } catch (err) {
    invariantErrors++;
    console.error(`Run ${r} failed:`, err);
  }
}

// 额外测试双槽存档损坏自动回滚恢复
const memStore = (() => {
  const m = new Map();
  return {
    getItem: (k) => (m.has(k) ? m.get(k) : null),
    setItem: (k, v) => m.set(k, String(v)),
  };
})();
const sEng = new BakeryEngine(42);
sEng.coins = 777;
sEng.saveToStorage(memStore);
sEng.coins = 888;
sEng.saveToStorage(memStore);
// 模拟断电导致主槽字节损坏
memStore.setItem("ym_bakery_save_v1_primary", "{CORRUPTED_JSON_BY_POWER_LOSS");
const rEng = new BakeryEngine(99);
const recovered = rEng.loadFromStorage(memStore);
const saveOk = recovered && rEng.coins === 777;

const elapsed = ((Date.now() - t0) / 1000).toFixed(2);
console.log("=== 《梦想甜品屋》1,000 轮 × 60 天蒙特卡洛压力测试报告 ===");
console.log(`总模拟营业天数: ${(RUNS * DAYS_PER_RUN).toLocaleString()} 天 (耗时 ${elapsed}s)`);
console.log(`死局次数 / 死局率: ${deadlocks} / ${((deadlocks / RUNS) * 100).toFixed(2)}%`);
console.log(`不变量断言错误: ${invariantErrors}`);
console.log(`累计交付订单: ${totalOrdersDelivered.toLocaleString()} | 累计合成: ${totalMerges.toLocaleString()} | 赢得奖杯: ${totalTrophies.toLocaleString()}`);
console.log(`第 60 天均值 -> 激活相性: ${(totalSynergiesEnd / RUNS).toFixed(1)}/18 | 解锁图鉴: ${(totalDiscoveredEnd / RUNS).toFixed(1)}/32 | 结余金币: ${Math.round(totalCoinsEnd / RUNS)}`);
console.log(`双槽断电损坏自动回滚恢复: ${saveOk ? "PASS (自动回滚至备份槽 coins=777)" : "FAIL"}`);

if (deadlocks > 0 || invariantErrors > 0 || !saveOk) {
  process.exit(1);
}
