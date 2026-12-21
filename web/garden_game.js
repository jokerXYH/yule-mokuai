// 《植灵庭院 · 奇植合演》v3.1 完整战役与无尽构筑引擎：
// 两章 6 关渐进解锁 + 关卡特色事件（坠露/裂地伏兵/天雷）+ 无尽三选一赐福 + 血条显隐开关 + 反超模平衡
window.GardenModule = (() => {
  const Data = window.GardenData;
  const Rig = window.GardenRig;
  const G = Data.GRID;

  const atlas = new Rig.GardenAtlas("assets/garden/");
  let canvas, ctx;
  let rafId = 0;
  let lastTs = 0;
  let running = false;
  let modalFn = null;
  let statsFn = null;

  let st = null;
  let timeScale = 1.0;
  let paused = false;
  let showHpBars = localStorage.getItem("ym_garden_hpbar") === "1";
  let hoverCell = null;
  let pointerPos = { x: -100, y: -100 };

  const motes = Array.from({ length: 24 }, () => ({
    x: Math.random() * G.width,
    y: 120 + Math.random() * 560,
    vx: 6 + Math.random() * 12,
    vy: -3 + Math.random() * 6,
    r: 1.4 + Math.random() * 2.2,
    phase: Math.random() * Math.PI * 2,
  }));

  const dom = {};

  // Campaign progression helpers (stored cleanly in localStorage)
  function getClearedStage() {
    return Math.max(0, Math.min(6, Number(localStorage.getItem("ym_garden_cleared") || 0)));
  }
  function setClearedStage(n) {
    const prev = getClearedStage();
    if (n > prev) localStorage.setItem("ym_garden_cleared", String(Math.min(6, n)));
  }
  function isAllUnlocked() {
    return localStorage.getItem("ym_garden_unlock_all") === "1" || getClearedStage() >= 6;
  }
  function getMaxPlayableLevel() {
    if (isAllUnlocked()) return 7;
    return Math.min(7, getClearedStage() + 1);
  }
  function getAvailableCardsForLevel(lvCfg, isSandbox) {
    if (isSandbox || isAllUnlocked()) return Data.CARD_ORDER.slice();
    // Union of this level's curated cards + anything already unlocked from clearing further stages
    const cleared = getClearedStage();
    const baseSet = new Set(lvCfg.availableCards || ["sunflower", "peashooter"]);
    if (cleared >= 1) baseSet.add("wallnut");
    if (cleared >= 2) baseSet.add("snowpea");
    if (cleared >= 3) baseSet.add("repeater");
    if (cleared >= 4) baseSet.add("cherry");
    return Data.CARD_ORDER.filter((id) => baseSet.has(id));
  }

  function init(openModal, refreshStats) {
    modalFn = openModal;
    statsFn = refreshStats;
    canvas = document.getElementById("garden-canvas");
    if (!canvas) return;
    ctx = canvas.getContext("2d");

    dom.sunVal = document.getElementById("gd-sun-val");
    dom.waveText = document.getElementById("gd-wave-text");
    dom.waveFill = document.getElementById("gd-wave-fill");
    dom.levelSel = document.getElementById("gd-level-sel");
    dom.cardsWrap = document.getElementById("gd-cards");
    dom.shovelBtn = document.getElementById("gd-shovel");
    dom.hpBtn = document.getElementById("gd-hpbar");
    dom.speedBtn = document.getElementById("gd-speed");
    dom.showcaseBtn = document.getElementById("gd-showcase");
    dom.recipeBtn = document.getElementById("gd-recipes");
    dom.restartBtn = document.getElementById("gd-restart");
    dom.tipBar = document.getElementById("gd-tip-bar");
    dom.sandboxBar = document.getElementById("gd-sandbox-bar");

    buildLevelSelect();
    buildCardBar();
    syncHpButton();
    bindEvents();
  }

  function buildLevelSelect() {
    if (!dom.levelSel) return;
    const maxLv = getMaxPlayableLevel();
    const curVal = Number(dom.levelSel.value) || 1;
    dom.levelSel.innerHTML = "";
    for (const lv of Data.LEVELS) {
      const opt = document.createElement("option");
      opt.value = String(lv.id);
      const locked = lv.id > maxLv;
      opt.disabled = locked;
      opt.textContent = locked ? `🔒 ${lv.name}` : lv.name;
      dom.levelSel.appendChild(opt);
    }
    dom.levelSel.value = String(Math.min(curVal, maxLv));
  }

  function syncHpButton() {
    if (!dom.hpBtn) return;
    dom.hpBtn.textContent = showHpBars ? "血条·开" : "血条·关";
    dom.hpBtn.classList.toggle("gold", showHpBars);
  }

  function buildCardBar() {
    if (!dom.cardsWrap) return;
    dom.cardsWrap.innerHTML = "";
    for (const id of Data.CARD_ORDER) {
      const def = Data.PLANTS[id];
      const btn = document.createElement("button");
      btn.className = "gd-card";
      btn.dataset.plant = id;
      btn.innerHTML = `
        <span class="gd-card-cd"></span>
        <span class="gd-card-lock" hidden>待解锁</span>
        <canvas class="gd-card-icon" width="60" height="50"></canvas>
        <span class="gd-card-name">${def.short}</span>
        <span class="gd-card-cost">${def.cost}</span>
      `;
      btn.onclick = () => selectCard(id);
      dom.cardsWrap.appendChild(btn);
    }
  }

  function paintCardIcons() {
    if (!atlas.ready || !dom.cardsWrap) return;
    const iconMap = {
      sunflower: (c) => {
        atlas.drawPart(c, "p_lantern_pod", 30, 8, { scale: 0.46 });
        Rig.drawCuteBeanEye(c, 26, 22, 2.2, 2.8);
        Rig.drawCuteBeanEye(c, 34, 22, 2.2, 2.8);
      },
      peashooter: (c) => {
        atlas.drawPart(c, "p_head_jade", 25, 34, { scale: 0.46 });
        atlas.drawPart(c, "p_mouth_jade", 35, 26, { scale: 0.44 });
        Rig.drawCuteBeanEye(c, 30, 21, 2.8, 3.6);
      },
      wallnut: (c) => {
        atlas.drawPart(c, "p_moss_0", 30, 44, { scale: 0.44 });
        Rig.drawCuteBeanEye(c, 26, 23, 2.4, 3.0);
        Rig.drawCuteBeanEye(c, 34, 23, 2.4, 3.0);
      },
      snowpea: (c) => {
        atlas.drawPart(c, "p_frostbell_crown", 30, 10, { scale: 0.50 });
        Rig.drawCuteBeanEye(c, 26, 25, 2.2, 2.8, { color: "#0e2b48" });
        Rig.drawCuteBeanEye(c, 34, 25, 2.2, 2.8, { color: "#0e2b48" });
      },
      repeater: (c) => {
        atlas.drawPart(c, "p_tesla_reed", 30, 45, { scale: 0.46 });
        Rig.drawCuteBeanEye(c, 26.5, 28, 2.1, 2.8, { color: "#0c222a" });
        Rig.drawCuteBeanEye(c, 33.5, 28, 2.1, 2.8, { color: "#0c222a" });
      },
      cherry: (c) => {
        atlas.drawPart(c, "p_lotus_bomb", 30, 44, { scale: 0.48 });
        Rig.drawCuteBeanEye(c, 26, 27, 2.2, 2.8, { color: "#28080c" });
        Rig.drawCuteBeanEye(c, 34, 27, 2.2, 2.8, { color: "#28080c" });
      },
    };
    dom.cardsWrap.querySelectorAll(".gd-card").forEach((btn) => {
      const id = btn.dataset.plant;
      const ic = btn.querySelector("canvas");
      const ictx = ic.getContext("2d");
      ictx.clearRect(0, 0, ic.width, ic.height);
      iconMap[id]?.(ictx);
    });
  }

  function bindEvents() {
    dom.shovelBtn.onclick = () => {
      if (!st) return;
      st.shovel = !st.shovel;
      if (st.shovel) st.selectedCard = null;
      GameAudio.select();
      syncHud();
    };

    if (dom.hpBtn) {
      dom.hpBtn.onclick = () => {
        showHpBars = !showHpBars;
        localStorage.setItem("ym_garden_hpbar", showHpBars ? "1" : "0");
        syncHpButton();
        GameAudio.select();
      };
    }

    dom.speedBtn.onclick = () => {
      if (timeScale === 1.0) timeScale = 1.5;
      else if (timeScale === 1.5) timeScale = 0.5;
      else timeScale = 1.0;
      dom.speedBtn.textContent = timeScale === 0.5 ? "0.5× 慢放" : (timeScale === 1.5 ? "1.5× 加速" : "1.0× 常速");
      GameAudio.select();
    };

    dom.showcaseBtn.onclick = () => {
      if (!st) return;
      if (st.sandbox) startLevel(Number(dom.levelSel.value) || 1);
      else startSandbox();
      GameAudio.stamp();
    };

    dom.recipeBtn.onclick = () => {
      GameAudio.select();
      const lines = Data.HYBRIDS.map((h) => {
        const pa = Data.PLANTS[h.a].name;
        const pb = Data.PLANTS[h.b].name;
        const pr = Data.PLANTS[h.result];
        return `• 【${pa} + ${pb}】→ ${pr.name}（叠种补 ${h.extraCost} 露）\n  ${pr.desc}`;
      }).join("\n\n");
      const allOn = isAllUnlocked();
      modalFn?.({
        seal: "合",
        title: "奇植合演 · 四大流派杂交与解锁",
        body: `流派分工平衡：古风(经济/盾/救场) · 自然(全屏稳射) · 魔法(控场/治愈/近距龙息) · 科技(绕盾连锁/破甲)。\n通关 1-1 ~ 2-3 将逐关解锁新奇植与无尽模式。\n\n${lines}`,
        actions: [
          [allOn ? "恢复渐进解锁" : "一键全解锁体验", () => {
            if (allOn) {
              localStorage.removeItem("ym_garden_unlock_all");
              localStorage.setItem("ym_garden_cleared", "0");
            } else {
              localStorage.setItem("ym_garden_unlock_all", "1");
            }
            buildLevelSelect();
            startLevel(st?.sandbox ? 1 : Math.min(getMaxPlayableLevel(), st?.level?.id || 1));
          }],
          ["知道了"],
        ],
      });
    };

    dom.levelSel.onchange = () => { GameAudio.select(); startLevel(Number(dom.levelSel.value) || 1); };
    dom.restartBtn.onclick = () => {
      GameAudio.select();
      if (st?.sandbox) startSandbox();
      else startLevel(Number(dom.levelSel.value) || 1);
    };

    if (dom.sandboxBar) {
      dom.sandboxBar.querySelectorAll("[data-spawn]").forEach((b) => {
        b.onclick = () => {
          if (!st) return;
          spawnZombie(b.dataset.spawn, Math.floor(Math.random() * G.rows), G.spawnX - 24);
          GameAudio.select();
        };
      });
      const demoBtn = document.getElementById("gd-sb-demo");
      if (demoBtn) demoBtn.onclick = () => { startSandbox(); GameAudio.stamp(); };
    }

    const getPos = (e) => {
      const rect = canvas.getBoundingClientRect();
      return {
        x: ((e.clientX - rect.left) / rect.width) * G.width,
        y: ((e.clientY - rect.top) / rect.height) * G.height,
      };
    };

    canvas.addEventListener("pointermove", (e) => {
      pointerPos = getPos(e);
      hoverCell = posToCell(pointerPos.x, pointerPos.y);
      if (st && !st.over && !paused) {
        for (const s of st.suns) {
          if (!s.collecting && Math.hypot(s.x - pointerPos.x, s.y - pointerPos.y) < 38) collectSun(s);
        }
      }
    });

    canvas.addEventListener("pointerdown", (e) => {
      if (!st || st.over || paused) return;
      GameAudio.unlock();
      const pt = getPos(e);
      pointerPos = pt;
      for (const s of st.suns) {
        if (!s.collecting && Math.hypot(s.x - pt.x, s.y - pt.y) < 46) { collectSun(s); return; }
      }
      const cell = posToCell(pt.x, pt.y);
      if (!cell) { st.selectedCard = null; st.shovel = false; syncHud(); return; }
      handleCellClick(cell.row, cell.col);
    });

    canvas.addEventListener("contextmenu", (e) => {
      e.preventDefault();
      if (st) { st.selectedCard = null; st.shovel = false; syncHud(); }
    });
  }

  function posToCell(x, y) {
    const col = Math.floor((x - G.x0) / G.cellW);
    const row = Math.floor((y - G.y0) / G.cellH);
    return (row >= 0 && row < G.rows && col >= 0 && col < G.cols) ? { row, col } : null;
  }

  function selectCard(id) {
    if (!st || st.over || paused) return;
    if (!st.unlockedCards.includes(id)) {
      GameAudio.invalid();
      addFloatingText(G.width / 2, 180, "通关后续关卡即可解锁该奇植（或点图鉴全解锁）", "#ffe082", 15);
      return;
    }
    if (st.selectedCard === id) { st.selectedCard = null; syncHud(); return; }
    if ((st.cooldowns[id] || 0) > 0 && !st.sandbox) { GameAudio.invalid(); return; }
    st.selectedCard = id;
    st.shovel = false;
    GameAudio.select();
    syncHud();
  }

  function getHybridCost(h) {
    return Math.max(25, h.extraCost - (st?.buffs?.hybridDiscount || 0));
  }

  function handleCellClick(row, col) {
    const existing = st.grid[row][col];
    if (st.shovel) {
      if (existing) { spawnChips(existing.x, existing.y - 24, "#6ec848", 12); st.grid[row][col] = null; GameAudio.popCombo(1); }
      st.shovel = false; syncHud(); return;
    }
    if (!st.selectedCard) return;
    const cardId = st.selectedCard;
    const cardDef = Data.PLANTS[cardId];

    if (!existing) {
      const cost = st.sandbox ? 0 : cardDef.cost;
      if (st.sun < cost) { GameAudio.invalid(); addFloatingText(G.x0 + col * G.cellW + 50, G.y0 + row * G.cellH + 40, "星露不足!", "#e84a3c"); return; }
      st.sun -= cost;
      if (!st.sandbox) st.cooldowns[cardId] = cardDef.cd;
      placePlant(row, col, cardId, false);
      st.selectedCard = null; syncHud(); return;
    }

    const hybrid = Data.findHybrid(existing.type, cardId);
    if (hybrid) {
      const cost = st.sandbox ? 0 : getHybridCost(hybrid);
      if (st.sun < cost) { GameAudio.invalid(); addFloatingText(existing.x, existing.y - 52, `融合需 ${cost} 星露!`, "#f0a524"); return; }
      st.sun -= cost;
      if (!st.sandbox) st.cooldowns[cardId] = cardDef.cd * 0.8;
      placePlant(row, col, hybrid.result, true);
      st.selectedCard = null; syncHud(); return;
    }
    GameAudio.invalid();
  }

  function placePlant(row, col, type, isHybrid) {
    const def = Data.PLANTS[type];
    const c = Data.cellCenter(row, col);
    st.grid[row][col] = {
      id: Math.random().toString(36).slice(2),
      type, row, col, x: c.x, y: c.y,
      hp: def.hp, maxHp: def.hp,
      phase: Math.random() * Math.PI * 2,
      spawnScale: 0.2, hitTimer: 0,
      fireCd: (def.fireInterval || def.breathInterval) ? 0.5 + Math.random() * 0.35 : 0,
      fireCharge: 0, fireKick: 0,
      sunCd: def.firstSun || def.sunInterval || 10, sunGlow: 0, sunPop: 0,
      auraCd: def.auraInterval || 4.0,
      fuseTimer: def.fuse || 0, fuseProgress: 0, exploded: false,
      lookX: 0.4, lookY: 0, alertTarget: false,
    };
    if (isHybrid) {
      GameAudio.gHybrid();
      st.shake = Math.max(st.shake, 5.5);
      spawnHybridRing(c.x, c.y - 26, def.badgeColor);
      addFloatingText(c.x, c.y - 76, `✦ 奇植融合 · ${def.name}!`, "#ffe46b", 18);
    } else {
      GameAudio.land();
      spawnDust(c.x, c.y + 2, 8, "#8c7250");
    }
  }

  function createBaseState(levelCfg, isSandbox = false) {
    const grid = Array.from({ length: G.rows }, () => Array(G.cols).fill(null));
    const mowers = Array.from({ length: G.rows }, (_, row) => ({
      row, x: G.mowerX, y: Data.cellCenter(row, 0).y + 2, state: "idle",
    }));
    const cooldowns = {};
    for (const id of Data.CARD_ORDER) cooldowns[id] = 0;

    return {
      level: levelCfg, sandbox: isSandbox, time: 0,
      unlockedCards: getAvailableCardsForLevel(levelCfg, isSandbox),
      sun: isSandbox ? 9999 : levelCfg.startSun, skySunCd: 5.5,
      buffs: { hasteMul: 1.0, dmgMul: 1.0, slowMul: 1.0, hybridDiscount: 0 },
      grid, mowers,
      zombies: [], projectiles: [], suns: [],
      bolts: [], flames: [], ambushes: [],
      particles: [], debris: [], rings: [], texts: [],
      cooldowns, selectedCard: null, shovel: false,
      waveIdx: 0, endlessWave: 0, endlessTimer: 4.5,
      kills: 0, score: 0, bannerText: "", bannerTimer: 0,
      skyFlash: 0,
      shake: 0, hitstop: 0, over: false, won: false,
    };
  }

  function startLevel(levelNum) {
    paused = false;
    const maxLv = getMaxPlayableLevel();
    const targetId = Math.min(levelNum, maxLv);
    const cfg = Data.LEVELS.find((l) => l.id === targetId) || Data.LEVELS[0];
    st = createBaseState(cfg, false);
    buildLevelSelect();
    if (dom.levelSel) dom.levelSel.value = String(cfg.id);
    if (dom.showcaseBtn) dom.showcaseBtn.textContent = "动效展台";
    if (dom.sandboxBar) dom.sandboxBar.hidden = true;
    if (dom.tipBar) dom.tipBar.textContent = cfg.tip;
    showBanner(`${cfg.chapter} · ${cfg.name}`, 2.6);
    syncHud();
  }

  function startSandbox() {
    paused = false;
    const cfg = { id: 0, chapter: "自由检阅", name: "四大流派动效展台", startSun: 9999, waves: [] };
    st = createBaseState(cfg, true);
    if (dom.showcaseBtn) dom.showcaseBtn.textContent = "返回闯关";
    if (dom.sandboxBar) dom.sandboxBar.hidden = false;
    if (dom.tipBar) dom.tipBar.textContent = "【四大流派展台】可点顶栏「血条·开/关」和「0.5× 慢放」检阅头顶血条、黑豆萌眼与真丧尸蹒跚拖步！";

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

    spawnZombie("basic", 0, 920);
    spawnZombie("conehead", 0, 1080);
    spawnZombie("newspaper", 1, 960);
    spawnZombie("buckethead", 2, 790);
    spawnZombie("conehead", 2, 910);
    spawnZombie("screendoor", 3, 940);
    spawnZombie("football", 4, 880);

    showBanner("四大流派展台 · 全奇植与丧尸步态检阅", 2.8);
    syncHud();
  }

  function showBanner(text, dur = 2.4) { st.bannerText = text; st.bannerTimer = dur; }

  function spawnZombie(type, row, xPos = G.spawnX) {
    const def = Data.ZOMBIES[type];
    const base = Data.cellCenter(row, 0);
    const scaleHp = st?.level?.endless ? (1 + Math.max(0, st.endlessWave - 3) * 0.08) : 1.0;
    const maxHp = Math.round(def.hp * scaleHp);
    const maxArmor = Math.round(def.armorHp * scaleHp);
    st.zombies.push({
      id: Math.random().toString(36).slice(2),
      type, row, x: xPos + (Math.random() * 20 - 10), y: base.y + 4,
      hp: maxHp, maxHp, armorHp: maxArmor, maxArmorHp: maxArmor,
      walkPhase: Math.random() * Math.PI * 2,
      clockAngle: Math.random() * Math.PI * 2, steamCd: 0.3,
      eatPhase: 0, eatSfxCd: 0, eating: false, slowTimer: 0,
      hitFlashBody: 0, hitFlashArmor: 0, hitPitch: 0, hitPitchVel: 0,
      armLost: false, headLost: false, surpriseTimer: 0, enraged: false,
      dying: false, fallProgress: 0, fadeAlpha: 1,
    });
  }

  // =========================================================================
  // 关卡特色事件（晨风坠露 / 裂地伏兵 / 雷云骤雨）& 无尽三选一赐福
  // =========================================================================
  function triggerStageEvent(wave) {
    if (!wave.event) return;
    if (wave.event === "sun_shower") {
      GameAudio.gSun();
      for (let i = 0; i < 4; i++) {
        const col = 1 + Math.floor(Math.random() * 7);
        const row = Math.floor(Math.random() * G.rows);
        const dest = Data.cellCenter(row, col);
        st.suns.push({
          x: dest.x + (Math.random() * 36 - 18), y: 60 - i * 34,
          vx: 0, vy: 72, targetY: dest.y - 14,
          val: 25, ice: false, life: 12.0, collecting: false, scale: 0.92,
        });
      }
    } else if (wave.event === "ambush") {
      // Mid-lawn rumbling soil warning -> bursts out zombies 2.0s later!
      const count = wave.ambushCount || 2;
      const usedRows = new Set();
      for (let i = 0; i < count; i++) {
        let r = Math.floor(Math.random() * G.rows);
        while (usedRows.has(r) && usedRows.size < G.rows) r = (r + 1) % G.rows;
        usedRows.add(r);
        const col = 4 + Math.floor(Math.random() * 3); // columns 4..6
        const c = Data.cellCenter(r, col);
        st.ambushes.push({
          row: r, x: c.x, y: c.y, timer: 2.0, maxTimer: 2.0,
          ztype: i === 0 ? "conehead" : "basic",
        });
      }
      st.shake = 5.5;
      GameAudio.land();
    } else if (wave.event === "thunder_strike") {
      // Dramatic sky lightning strikes 2 toughest zombies on lawn!
      st.skyFlash = 0.35;
      st.shake = 7.5;
      GameAudio.laser();
      const targets = st.zombies.filter((z) => !z.dying && z.x < G.width - 20)
        .sort((a, b) => (b.hp + b.armorHp) - (a.hp + a.armorHp))
        .slice(0, 2);
      for (const z of targets) {
        st.bolts.push({
          pts: [{ x: z.x + (Math.random() * 60 - 30), y: 18 }, { x: z.x, y: z.y - 46 }],
          color: "#ffe470", core: "#ffffff", life: 0.34, maxLife: 0.34,
        });
        applyHitToZombie(z, 260, "shock", 0, z.x, z.y - 46, false, true);
      }
    }
  }

  function openEndlessBlessingModal() {
    paused = true;
    // Pick 3 distinct random blessings
    const pool = Data.BLESSINGS.slice().sort(() => Math.random() - 0.5).slice(0, 3);
    const body = `已成功守住无尽第 ${st.endlessWave} 波！请选择一项「奇园赐福」强化防线：\n\n` +
      pool.map((b, i) => `${i + 1}. 【${b.name}】${b.desc}`).join("\n");
    const helpers = {
      healAllAndMowers: () => {
        for (let r = 0; r < G.rows; r++) {
          for (let c = 0; c < G.cols; c++) {
            const p = st.grid[r][c];
            if (p) p.hp = p.maxHp;
          }
          if (st.mowers[r].state === "gone") {
            st.mowers[r] = { row: r, x: G.mowerX, y: Data.cellCenter(r, 0).y + 2, state: "idle" };
          }
        }
      },
    };
    modalFn?.({
      seal: "福",
      title: `无尽第 ${st.endlessWave} 波 · 奇园赐福三选一`,
      body,
      actions: pool.map((b) => [b.name, () => {
        b.apply(st.buffs, st, helpers);
        GameAudio.gHybrid();
        addFloatingText(G.width / 2, 220, `✦ 获得赐福 · ${b.name}!`, "#ffe46b", 20);
        paused = false;
        syncHud();
      }]),
    });
  }

  // =========================================================================
  // Core Simulation Update
  // =========================================================================
  function update(rawDt) {
    if (!st || st.over || paused) return;

    for (const m of motes) {
      m.x += m.vx * rawDt;
      m.y += (m.vy + Math.sin(st.time * 1.4 + m.phase) * 4) * rawDt;
      if (m.x > G.width + 10) { m.x = -10; m.y = 120 + Math.random() * 560; }
    }

    if (st.hitstop > 0) {
      st.hitstop = Math.max(0, st.hitstop - rawDt);
      st.shake = Math.max(0, st.shake - rawDt * 24);
      return;
    }

    const dt = rawDt * timeScale;
    st.time += dt;
    if (st.bannerTimer > 0) st.bannerTimer = Math.max(0, st.bannerTimer - rawDt);
    if (st.skyFlash > 0) st.skyFlash = Math.max(0, st.skyFlash - rawDt);
    if (st.shake > 0) st.shake = Math.max(0, st.shake - rawDt * 28);

    for (const id of Data.CARD_ORDER) {
      if (st.cooldowns[id] > 0) st.cooldowns[id] = Math.max(0, st.cooldowns[id] - dt);
    }

    if (!st.sandbox) {
      st.skySunCd -= dt;
      if (st.skySunCd <= 0) {
        st.skySunCd = 8.4 + Math.random() * 3.0;
        const dest = Data.cellCenter(Math.floor(Math.random() * G.rows), Math.floor(Math.random() * G.cols));
        st.suns.push({
          x: dest.x + (Math.random() * 40 - 20), y: 78, vx: 0, vy: 58, targetY: dest.y - 16,
          val: 25, ice: false, life: 11.0, collecting: false, scale: 0.9,
        });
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

  function updateAmbushes(dt) {
    for (let i = st.ambushes.length - 1; i >= 0; i--) {
      const a = st.ambushes[i];
      a.timer -= dt;
      if (Math.random() < dt * 12) spawnDust(a.x, a.y + 2, 1, "#7c5e3c");
      if (a.timer <= 0) {
        spawnDust(a.x, a.y + 2, 14, "#6e5234");
        GameAudio.land();
        spawnZombie(a.ztype, a.row, a.x);
        st.ambushes.splice(i, 1);
      }
    }
  }

  function updateWaves(dt) {
    if (st.sandbox) return;
    const lv = st.level;
    if (lv.endless) {
      st.endlessTimer -= dt;
      if (st.endlessTimer <= 0) {
        // Trigger 3-choice blessing after every 3 waves!
        if (st.endlessWave > 0 && st.endlessWave % 3 === 0 && st.lastBlessingWave !== st.endlessWave) {
          st.lastBlessingWave = st.endlessWave;
          openEndlessBlessingModal();
          return;
        }
        st.endlessWave++;
        const bestW = Number(localStorage.getItem("ym_garden_endless_best") || 0);
        if (st.endlessWave > bestW) localStorage.setItem("ym_garden_endless_best", String(st.endlessWave));

        const n = Math.min(14, 2 + Math.floor(st.endlessWave * 1.1));
        const pool = st.endlessWave < 3 ? ["basic", "conehead"]
          : (st.endlessWave < 6 ? ["basic", "conehead", "newspaper", "buckethead"]
            : ["conehead", "newspaper", "buckethead", "screendoor", "football"]);
        if (st.endlessWave % 3 === 0) {
          showBanner(`无尽第 ${st.endlessWave} 波 · 精英波次！守住即获赐福`, 2.6);
          GameAudio.stamp();
          if (st.endlessWave >= 6) triggerStageEvent({ event: "ambush", ambushCount: 2 });
        }
        for (let i = 0; i < n; i++) spawnZombie(pool[Math.floor(Math.random() * pool.length)], Math.floor(Math.random() * G.rows), G.spawnX + i * 38);
        st.endlessTimer = Math.max(10.5, 17.5 - st.endlessWave * 0.42);
      }
      return;
    }

    while (st.waveIdx < lv.waves.length && st.time >= lv.waves[st.waveIdx].t) {
      const w = lv.waves[st.waveIdx++];
      if (w.flag || w.banner) { showBanner(w.banner || "一大波丧尸正在逼近！", 2.8); GameAudio.stamp(); }
      if (w.event) triggerStageEvent(w);
      w.list.forEach((ztype, i) => {
        const row = (w.flag ? (i % G.rows) : Math.floor(Math.random() * G.rows));
        spawnZombie(ztype, row, G.spawnX + i * 34);
      });
    }
  }

  function updatePlants(dt) {
    const haste = st.buffs.hasteMul || 1.0;
    const actDt = dt * haste;

    for (let r = 0; r < G.rows; r++) {
      let nearestZ = null, nearestX = Infinity;
      for (const z of st.zombies) {
        if (!z.dying && z.row === r && z.x < nearestX && z.x < G.width - 10) { nearestX = z.x; nearestZ = z; }
      }

      for (let c = 0; c < G.cols; c++) {
        const p = st.grid[r][c];
        if (!p) continue;
        const def = Data.PLANTS[p.type];
        p.spawnScale = Math.min(1, p.spawnScale + dt * 5.2);
        if (p.hitTimer > 0) p.hitTimer = Math.max(0, p.hitTimer - dt);
        if (p.sunPop > 0) p.sunPop = Math.max(0, p.sunPop - dt * 3.2);
        if (p.fireKick > 0) p.fireKick = Math.max(0, p.fireKick - dt * 4.4);

        if (nearestZ && nearestZ.x > p.x - 36) {
          const dx = nearestZ.x - p.x, dy = (nearestZ.y - 44) - (p.y - 44);
          const dist = Math.hypot(dx, dy) || 1;
          p.lookX += (Math.max(-0.85, Math.min(0.95, dx / dist)) - p.lookX) * Math.min(1, dt * 8);
          p.lookY += (Math.max(-0.6, Math.min(0.6, dy / dist)) - p.lookY) * Math.min(1, dt * 8);
          p.alertTarget = true;
        } else {
          p.lookX += (Math.sin(st.time * 0.7 + p.phase) * 0.5 - p.lookX) * Math.min(1, dt * 4);
          p.lookY += (Math.cos(st.time * 0.5 + p.phase) * 0.2 - p.lookY) * Math.min(1, dt * 4);
          p.alertTarget = false;
        }

        if (def.role === "bomb") {
          p.fuseTimer -= dt;
          p.fuseProgress = Math.min(1, 1 - p.fuseTimer / def.fuse);
          if (p.fuseTimer <= 0 && !p.exploded) {
            p.exploded = true;
            triggerExplosion(p.x, p.y - 26, def.radius, Math.round(def.dmg * st.buffs.dmgMul), "#ff4d58");
            st.grid[r][c] = null;
            continue;
          }
        }

        if (def.sunVal) {
          p.sunCd -= actDt;
          p.sunGlow = p.sunCd < 1.1 ? Math.min(1, (1.1 - p.sunCd) / 1.1) : Math.max(0, p.sunGlow - dt * 2.5);
          if (p.sunCd <= 0) {
            p.sunCd = def.sunInterval; p.sunPop = 1.0;
            const dir = Math.random() < 0.5 ? -1 : 1;
            st.suns.push({
              x: p.x + 8, y: p.y - 42, vx: dir * (28 + Math.random() * 24), vy: -135, targetY: p.y + 4,
              val: def.sunVal, ice: p.type === "hybrid_icesun", life: 11.5, collecting: false, scale: 0.72, arc: true,
            });
          }
        }

        if (p.type === "hybrid_icesun") {
          p.auraCd -= actDt;
          if (p.auraCd <= 0) {
            p.auraCd = def.auraInterval;
            let hitAny = false;
            for (const z of st.zombies) {
              if (!z.dying && Math.hypot(z.x - p.x, z.y - p.y) <= def.auraRadius) { z.slowTimer = Math.max(z.slowTimer, def.auraSlow * st.buffs.slowMul); hitAny = true; }
            }
            for (let nr = Math.max(0, r - 1); nr <= Math.min(G.rows - 1, r + 1); nr++) {
              for (let nc = Math.max(0, c - 1); nc <= Math.min(G.cols - 1, c + 1); nc++) {
                const np = st.grid[nr][nc];
                if (np && np.hp < np.maxHp) { np.hp = Math.min(np.maxHp, np.hp + def.healAmt); spawnChips(np.x, np.y - 36, "#9af4c2", 4); hitAny = true; }
              }
            }
            if (hitAny) { GameAudio.gIce(); st.rings.push({ x: p.x, y: p.y - 26, r: 16, maxR: def.auraRadius, life: 0.55, maxLife: 0.55, color: "#76d8ff" }); }
          }
        }

        if (def.role === "lightning" || def.role === "lightning_frost") {
          const cand = findLightningTargets(p, def.rangePx, def.chainCount);
          if (cand.length > 0) {
            p.fireCd -= actDt;
            if (p.fireCd <= 0.30 && p.fireCd > 0) p.fireCharge = Math.min(1, (0.30 - p.fireCd) / 0.30);
            else if (p.fireCd <= 0) {
              p.fireCharge = 0; p.fireKick = 1.0; p.fireCd = def.fireInterval;
              fireLightningChain(p, def, cand);
            }
          } else { p.fireCd = Math.min(p.fireCd, 0.35); p.fireCharge = Math.max(0, p.fireCharge - dt * 5); }
        }

        if (def.role === "wall_dragon") {
          const targets = st.zombies.filter((z) => !z.dying && Math.abs(z.row - r) <= 1 && z.x > p.x - 10 && z.x <= p.x + def.breathRange);
          if (targets.length > 0) {
            p.fireCd -= actDt;
            if (p.fireCd <= 0.32 && p.fireCd > 0) p.fireCharge = Math.min(1, (0.32 - p.fireCd) / 0.32);
            else if (p.fireCd <= 0) {
              p.fireCharge = 0; p.fireKick = 1.0; p.fireCd = def.breathInterval;
              fireDragonBreath(p, def, targets);
            }
          } else { p.fireCd = Math.min(p.fireCd, 0.4); p.fireCharge = Math.max(0, p.fireCharge - dt * 4); }
        }

        if (def.dmg && def.fireInterval && def.role !== "lightning" && def.role !== "lightning_frost") {
          const maxRange = def.rangePx || 1200;
          const hasTarget = st.zombies.some((z) => !z.dying && z.row === r && z.x > p.x - 10 && z.x <= p.x + maxRange && z.x < G.width - 10);
          if (hasTarget) {
            p.fireCd -= actDt;
            if (p.fireCd <= 0.22 && p.fireCd > 0) p.fireCharge = Math.min(1, (0.22 - p.fireCd) / 0.22);
            else if (p.fireCd <= 0) { p.fireCharge = 0; p.fireCd = def.fireInterval; fireProjectile(p, def); }
            else p.fireCharge = Math.max(0, p.fireCharge - dt * 5);
          } else { p.fireCd = Math.min(p.fireCd, 0.35); p.fireCharge = Math.max(0, p.fireCharge - dt * 5); }
        }
      }
    }
  }

  function findLightningTargets(p, rangePx, maxChains) {
    const pool = st.zombies.filter((z) => !z.dying && z.x > p.x - 20 && z.x < G.width - 10 && Math.abs(z.row - p.row) <= 1 && Math.hypot(z.x - p.x, z.y - p.y) <= rangePx);
    if (pool.length === 0) return [];
    pool.sort((a, b) => Math.hypot(a.x - p.x, a.y - p.y) - Math.hypot(b.x - p.x, b.y - p.y));
    const chosen = [pool[0]];
    while (chosen.length < maxChains) {
      const last = chosen[chosen.length - 1];
      let next = null, bestD = 240;
      for (const z of st.zombies) {
        if (z.dying || chosen.includes(z)) continue;
        const d = Math.hypot(z.x - last.x, z.y - last.y);
        if (d < bestD) { bestD = d; next = z; }
      }
      if (!next) break;
      chosen.push(next);
    }
    return chosen;
  }

  function fireLightningChain(p, def, targets) {
    const isFrost = def.role === "lightning_frost";
    const decay = isFrost ? 0.75 : 0.80;
    GameAudio.laser();
    const pts = [{ x: p.x, y: p.y - 62 }];
    targets.forEach((z, idx) => {
      pts.push({ x: z.x, y: z.y - 44 });
      const dmg = Math.round(def.dmg * st.buffs.dmgMul * Math.pow(decay, idx));
      applyHitToZombie(z, dmg, isFrost ? "ice_shock" : "shock", (def.slowDur || 0) * st.buffs.slowMul, z.x, z.y - 44, false, true);
    });
    st.bolts.push({ pts, color: isFrost ? "#90e8ff" : "#5cf2ff", core: "#ffffff", life: 0.26, maxLife: 0.26 });
  }

  function fireDragonBreath(p, def, targets) {
    GameAudio.rocket();
    st.shake = Math.max(st.shake, 3.5);
    st.flames.push({ x: p.x + 26, y: p.y - 42, range: def.breathRange, life: 0.40, maxLife: 0.40 });
    for (let i = 0; i < 18; i++) {
      const ang = (Math.random() - 0.5) * 0.68, spd = 190 + Math.random() * 210;
      st.particles.push({
        x: p.x + 26, y: p.y - 42, vx: Math.cos(ang) * spd, vy: Math.sin(ang) * spd,
        r: 4 + Math.random() * 4.5, life: 0.30 + Math.random() * 0.14, maxLife: 0.45,
        color: i % 3 === 0 ? "#fff088" : (i % 2 === 0 ? "#ff8820" : "#e8341c"), kind: "dust",
      });
    }
    for (const z of targets) {
      applyHitToZombie(z, Math.round(def.breathDmg * st.buffs.dmgMul), "fire", 0, z.x, z.y - 44, false, true);
    }
  }

  function fireProjectile(p, def) {
    p.fireKick = 1.0;
    const kind = def.proj || "pea";
    if (kind === "mag") GameAudio.laser();
    else GameAudio.gShoot();

    const mx = p.x + 28, my = p.y - 46;
    st.projectiles.push({
      row: p.row, x: mx, y: my,
      vx: kind === "mag" ? 510 : (kind === "sun" ? 410 : 380),
      dmg: Math.round(def.dmg * st.buffs.dmgMul), kind,
      slowDur: (def.slowDur || 0) * st.buffs.slowMul,
      pierceLeft: def.pierceCount ? def.pierceCount - 1 : 0,
      pierceShield: kind === "mag",
      bounce: def.bounce || 0,
      hitIds: [], trail: [],
    });
    const puffCol = { ice: "#a6ecff", mag: "#c896ff", sun: "#ffe066", pea: "#a8f078" }[kind] || "#a8f078";
    st.rings.push({ x: mx + 4, y: my, r: 4, maxR: kind === "mag" ? 20 : 15, life: 0.16, maxLife: 0.16, color: puffCol });
  }

  function updateProjectiles(dt) {
    for (let i = st.projectiles.length - 1; i >= 0; i--) {
      const pr = st.projectiles[i];
      pr.x += pr.vx * dt;
      if (pr.vy) pr.y += pr.vy * dt;
      pr.trail.push({ x: pr.x, y: pr.y });
      if (pr.trail.length > 7) pr.trail.shift();

      if (pr.x > G.width + 30 || pr.y < 80 || pr.y > G.height) { st.projectiles.splice(i, 1); continue; }

      let hitZ = null, bestDist = Infinity;
      for (const z of st.zombies) {
        if (z.dying || pr.hitIds.includes(z.id)) continue;
        const sameLane = pr.bounced ? Math.abs((z.y - 42) - pr.y) < 42 : z.row === pr.row;
        if (!sameLane) continue;
        const dx = Math.abs(z.x - pr.x);
        if (dx < 28 && dx < bestDist) { bestDist = dx; hitZ = z; }
      }

      if (hitZ) {
        pr.hitIds.push(hitZ.id);
        applyHitToZombie(hitZ, pr.dmg, pr.kind, pr.slowDur, pr.x, pr.y, false, pr.pierceShield);

        if (pr.pierceLeft > 0) {
          pr.pierceLeft--;
          pr.dmg = Math.round(pr.dmg * 0.65); // Balanced secondary pierce attenuation
          continue;
        }

        if (pr.bounce > 0) {
          let nextTarget = null, minD = 220;
          for (const oz of st.zombies) {
            if (oz.dying || pr.hitIds.includes(oz.id)) continue;
            const d = Math.hypot(oz.x - pr.x, (oz.y - 42) - pr.y);
            if (d < minD) { minD = d; nextTarget = oz; }
          }
          if (nextTarget) {
            pr.bounce--; pr.bounced = true; pr.dmg = Math.round(pr.dmg * 0.65);
            const ang = Math.atan2((nextTarget.y - 42) - pr.y, nextTarget.x - pr.x);
            pr.vx = Math.cos(ang) * 420; pr.vy = Math.sin(ang) * 420;
            continue;
          }
        }
        st.projectiles.splice(i, 1);
      }
    }
  }

  function applyHitToZombie(z, baseDmg, projKind, slowDur, hx, hy, isSplash = false, pierceShield = false) {
    if (z.dying) return;
    const def = Data.ZOMBIES[z.type];
    const hasArmor = z.armorHp > 0;
    let dmg = baseDmg;

    // Balanced Thermal Shock: Fire hitting frozen target deals 1.75x Melt Crit BUT thaws frost immediately!
    if (projKind === "fire" && z.slowTimer > 0.25 && !isSplash) {
      dmg = Math.round(dmg * 1.75);
      z.slowTimer = 0; // Trade-off: high burst clears slow control!
      st.rings.push({ x: hx, y: hy, r: 8, maxR: 48, life: 0.28, maxLife: 0.28, color: "#ff9e38" });
      addFloatingText(z.x, z.y - 104, `✦融冰暴击 ${dmg}!`, "#ffe46b", 14);
    }

    if ((projKind === "shock" || projKind === "ice_shock") && def.shockVulnerable && hasArmor) {
      dmg = Math.round(dmg * def.shockVulnerable);
      spawnSparks(hx, hy, "#ffffff", "#66f2ff", 8);
    } else if (def.iceVulnerable && (projKind === "ice" || projKind === "ice_shock" || z.slowTimer > 0) && hasArmor) {
      dmg = Math.round(dmg * def.iceVulnerable);
    }

    if (def.shieldBlock && hasArmor && !pierceShield && projKind !== "mag") {
      dmg = Math.round(dmg * def.shieldBlock);
    } else if (projKind === "mag" && hasArmor && def.armorMat === "metal") {
      dmg = Math.round(dmg * 1.65); // Balanced counter multiplier (not absurdly overpowered!)
      st.rings.push({ x: hx, y: hy, r: 6, maxR: 44, life: 0.26, maxLife: 0.26, color: "#c28cff" });
      addFloatingText(z.x, z.y - 104, "⚡磁轨破甲!", "#d6a8ff", 14);
    }

    z.hitPitchVel += (hasArmor ? 2.5 : 4.2) * (isSplash ? 0.45 : 1.0);
    if (slowDur > 0) z.slowTimer = Math.max(z.slowTimer, slowDur);

    if (hasArmor) {
      z.hitFlashArmor = 0.14;
      z.armorHp -= dmg;
      if (!isSplash) {
        if (def.armorMat === "metal") { GameAudio.gMetal(); spawnSparks(hx, hy, "#fff4b8", projKind === "mag" ? "#c28cff" : "#ffbe42", 8); }
        else if (def.armorMat === "ceramic") { GameAudio.gPlastic(); spawnChips(hx, hy, "#d86438", 7); }
        else { GameAudio.gSplat(); spawnChips(hx, hy, "#efe6d2", 7); }
      }
      if (z.armorHp <= 0) {
        const overflow = -z.armorHp; z.armorHp = 0;
        const dMap = { pot: "z_pot_1", kettle: "z_kettle_1", helm: "z_helm_1", paper: "z_paper_1", umbrella: "z_umbrella_1" };
        launchDebris(dMap[def.armorType], z.x - 10, z.y - 68, z.y + 4, 0.68, 55, -225);
        if (z.type === "newspaper" && !z.enraged) {
          z.surpriseTimer = 0.58; z.enraged = true; GameAudio.gPaper();
          spawnChips(z.x - 24, z.y - 48, "#f5eee0", 14);
          addFloatingText(z.x, z.y - 108, "报纸破了！暴走!", "#ff4638", 16);
        }
        if (overflow > 0) { z.hp -= overflow; z.hitFlashBody = 0.14; }
      }
    } else {
      z.hitFlashBody = 0.15; z.hp -= dmg;
      if (!isSplash) {
        if (projKind === "ice" || projKind === "ice_shock") { GameAudio.gIce(); spawnChips(hx, hy, "#8ae6ff", 7); }
        else if (projKind === "fire") { GameAudio.gSplat(); spawnSparks(hx, hy, "#ffe878", "#ff6824", 7); }
        else if (projKind === "shock" || projKind === "mag") { GameAudio.gMetal(); spawnSparks(hx, hy, "#e2c2ff", "#7eeeff", 8); }
        else { GameAudio.gSplat(); spawnChips(hx, hy, "#72d846", 6); }
      }
    }

    if (!z.armLost && z.hp > 0 && z.hp <= z.maxHp * 0.52) {
      z.armLost = true;
      const lv = def.rigVariant === "clockwork" ? "clockwork" : "suit";
      launchDebris(`z_arm_front_${lv}`, z.x - 6, z.y - 54, z.y + 4, 0.62, 42, -165);
      spawnChips(z.x - 6, z.y - 54, "#8aa072", 6);
    }
    if (z.hp <= 0 && !z.dying) killZombie(z, false);
  }

  function killZombie(z, charred = false) {
    if (z.dying) return;
    const def = Data.ZOMBIES[z.type];
    z.dying = true; z.hp = 0; z.eating = false; z.surpriseTimer = 0; z.headLost = true;
    st.kills++; st.score += def.score;
    if (!charred) {
      const headKey = z.type === "newspaper" ? (z.enraged ? "z_head_angry" : "z_head_paper")
        : (def.clockwork ? "z_head_clockwork" : "z_head_normal");
      launchDebris(headKey, z.x - 6, z.y - 74, z.y + 4, 0.62, 68, -245);
      if (def.clockwork) launchDebris("z_clock_key", z.x + 12, z.y - 60, z.y + 4, 0.66, 95, -210);
      if (z.armorHp > 0 && def.armorType) {
        const dMap = { pot: "z_pot_1", kettle: "z_kettle_1", helm: "z_helm_1", paper: "z_paper_1", umbrella: "z_umbrella_1" };
        launchDebris(dMap[def.armorType], z.x - 10, z.y - 86, z.y + 4, 0.64, 95, -280);
        z.armorHp = 0;
      }
    } else {
      z.fallProgress = 0.6; spawnDust(z.x, z.y - 30, 16, "#2c2420");
    }
  }

  function triggerExplosion(cx, cy, radius, dmg, color) {
    GameAudio.bomb();
    st.hitstop = 0.045; st.shake = 11.0;
    st.rings.push({ x: cx, y: cy, r: 14, maxR: radius, life: 0.42, maxLife: 0.42, color });
    st.rings.push({ x: cx, y: cy, r: 10, maxR: radius * 0.72, life: 0.30, maxLife: 0.30, color: "#ffd8e0" });
    spawnSparks(cx, cy, "#fff6c0", "#ff4254", 26);
    spawnDust(cx, cy, 14, "#583232");
    addFloatingText(cx, cy - 36, "✦ 红莲星爆!", "#ffea74", 20);
    for (const z of st.zombies) {
      if (z.dying) continue;
      if (Math.hypot(z.x - cx, (z.y - 36) - cy) <= radius) {
        // Respect actual explosion dmg instead of instant infinite-kill for balanced elites!
        let rem = dmg;
        if (z.armorHp > 0) {
          const take = Math.min(z.armorHp, rem);
          z.armorHp -= take; rem -= take;
        }
        if (rem > 0) z.hp -= rem;
        if (z.hp <= 0) killZombie(z, true);
        else { z.hitFlashBody = 0.2; z.hitPitchVel += 6.0; }
      }
    }
  }

  function updateZombies(dt) {
    for (let i = st.zombies.length - 1; i >= 0; i--) {
      const z = st.zombies[i];
      const def = Data.ZOMBIES[z.type];
      if (z.hitFlashBody > 0) z.hitFlashBody = Math.max(0, z.hitFlashBody - dt);
      if (z.hitFlashArmor > 0) z.hitFlashArmor = Math.max(0, z.hitFlashArmor - dt);
      if (z.slowTimer > 0) z.slowTimer = Math.max(0, z.slowTimer - dt);

      const springAcc = -170 * z.hitPitch - 14 * z.hitPitchVel;
      z.hitPitchVel += springAcc * dt;
      z.hitPitch = Math.max(-0.25, Math.min(0.45, z.hitPitch + z.hitPitchVel * dt));

      if (z.dying) {
        const prevFall = z.fallProgress;
        z.fallProgress += dt * 1.15;
        if (z.fallProgress < 0.36) { z.x -= 14 * dt; z.walkPhase += dt * 2.2; }
        if (prevFall < 0.96 && z.fallProgress >= 0.96) { spawnDust(z.x - 28, z.y + 2, 10, "#9a8a68"); GameAudio.land(); }
        if (z.fallProgress > 1.5) {
          z.fadeAlpha = Math.max(0, 1 - (z.fallProgress - 1.5) / 0.8);
          if (z.fadeAlpha <= 0) st.zombies.splice(i, 1);
        }
        continue;
      }

      if (z.surpriseTimer > 0) { z.surpriseTimer = Math.max(0, z.surpriseTimer - dt); continue; }

      const slowMul = z.slowTimer > 0 ? (def.clockwork ? 0.42 : 0.55) : 1.0;
      if (def.clockwork) z.clockAngle += dt * (z.slowTimer > 0 ? 1.8 : 7.5);

      if (def.armorType === "kettle" && z.armorHp > 0 && z.slowTimer <= 0) {
        z.steamCd -= dt;
        if (z.steamCd <= 0) {
          z.steamCd = 0.22 + Math.random() * 0.16;
          st.particles.push({
            x: z.x - 22, y: z.y - 84, vx: -14 - Math.random() * 14, vy: -26 - Math.random() * 18,
            r: 4 + Math.random() * 3, life: 0.65, maxLife: 0.65, color: "rgba(255, 252, 245, 0.85)", kind: "dust",
          });
        }
      }

      const col = Math.floor((z.x - 16 - G.x0) / G.cellW);
      let targetPlant = null;
      if (col >= 0 && col < G.cols) {
        const cand = st.grid[z.row][col];
        if (cand && Math.abs(z.x - cand.x) < 42) targetPlant = cand;
      }

      if (targetPlant) {
        z.eating = true;
        z.eatPhase += dt * slowMul * (z.enraged ? 1.65 : 1.0);
        const dps = (z.enraged && def.enragedEatDps) ? def.enragedEatDps : def.eatDps;
        targetPlant.hp -= dps * slowMul * dt;

        z.eatSfxCd -= dt * slowMul;
        if (z.eatSfxCd <= 0) {
          z.eatSfxCd = z.enraged ? 0.34 : 0.56;
          targetPlant.hitTimer = 0.18;
          GameAudio.gChomp();
          spawnChips(targetPlant.x + 8, targetPlant.y - 32, targetPlant.type.includes("wall") ? "#96a298" : "#62c444", 5);
          const pDef = Data.PLANTS[targetPlant.type];
          if (pDef.reflectDps) {
            applyHitToZombie(z, pDef.reflectDps * 0.55, "fire", 0, z.x - 14, z.y - 44, true, false);
            spawnSparks(z.x - 12, z.y - 44, "#ffdd60", "#ff5418", 5);
          }
        }

        if (targetPlant.hp <= 0) {
          const pDef = Data.PLANTS[targetPlant.type];
          st.grid[targetPlant.row][targetPlant.col] = null;
          if (pDef.deathBombDmg) triggerExplosion(targetPlant.x, targetPlant.y - 26, pDef.deathBombRadius, pDef.deathBombDmg, "#ff5820");
          else spawnChips(targetPlant.x, targetPlant.y - 24, "#68ba42", 10);
        }
      } else {
        z.eating = false;
        const g = (z.enraged && def.enragedGait) ? def.enragedGait : def.gait;
        const baseSpeed = (z.enraged && def.enragedSpeed) ? def.enragedSpeed : def.speed;

        const prevU = ((z.walkPhase / (Math.PI * 2)) % 1 + 1) % 1;
        z.walkPhase += dt * g.freq * Math.PI * 2 * slowMul;
        const curU = ((z.walkPhase / (Math.PI * 2)) % 1 + 1) % 1;
        const vFactor = Rig.gaitVelocityFactor(z);
        z.x -= baseSpeed * vFactor * slowMul * dt;

        if (prevU < 0.42 && curU >= 0.42 && (def.clockwork || z.enraged || z.type === "buckethead")) {
          spawnDust(z.x - 4, z.y + 2, def.clockwork ? 5 : 2, "#8f9a66");
        }
      }

      const mower = st.mowers[z.row];
      if (mower && mower.state === "idle" && z.x <= G.x0 + 10) {
        mower.state = "active"; GameAudio.gMower(); st.shake = 6.5;
        addFloatingText(mower.x + 28, mower.y - 48, "黄铜割草机出击!", "#ffe066", 17);
      }

      if (z.x <= G.loseX && !st.sandbox) { triggerGameOver(false); return; }
      if (z.x <= G.loseX && st.sandbox) z.x = G.spawnX;
    }
  }

  function updateMowers(dt) {
    for (const m of st.mowers) {
      if (m.state !== "active") continue;
      m.x += 540 * dt;
      if (Math.random() < dt * 35) spawnDust(m.x - 24, m.y + 2, 2, "#76b848");
      for (const z of st.zombies) {
        if (!z.dying && z.row === m.row && Math.abs(z.x - m.x) < 42) { z.armorHp = 0; killZombie(z, false); st.shake = Math.max(st.shake, 4.0); }
      }
      if (m.x > G.width + 80) m.state = "gone";
    }
  }

  function collectSun(s) {
    s.collecting = true; GameAudio.gSun(); st.sun += s.val;
    addFloatingText(s.x, s.y - 14, `+${s.val}`, s.ice ? "#7be6ff" : "#ffe658", 16);
    syncHud();
  }

  function updateSuns(dt) {
    for (let i = st.suns.length - 1; i >= 0; i--) {
      const s = st.suns[i];
      if (s.collecting) {
        s.x += (88 - s.x) * Math.min(1, dt * 11); s.y += (42 - s.y) * Math.min(1, dt * 11);
        s.scale = Math.max(0.25, s.scale - dt * 1.4);
        if (Math.hypot(s.x - 88, s.y - 42) < 22) st.suns.splice(i, 1);
        continue;
      }
      if (s.arc) {
        s.vy += 380 * dt; s.x += s.vx * dt; s.y += s.vy * dt;
        if (s.y >= s.targetY && s.vy > 0) { s.y = s.targetY; s.vx *= 0.4; s.vy = 0; s.arc = false; }
      } else if (s.y < s.targetY) s.y = Math.min(s.targetY, s.y + s.vy * dt);
      s.life -= dt;
      if (s.life < 1.2) collectSun(s);
    }
  }

  function launchDebris(sprite, x, y, groundY, scale, vx, vy) {
    st.debris.push({
      sprite, x, y, groundY, scale,
      vx: vx + (Math.random() * 44 - 22), vy: vy + (Math.random() * 30 - 15),
      rot: 0, vrot: (Math.random() < 0.5 ? 1 : -1) * (5.5 + Math.random() * 5.0),
      bounces: 0, life: 2.3, alpha: 1,
    });
  }

  function updateDebris(dt) {
    for (let i = st.debris.length - 1; i >= 0; i--) {
      const d = st.debris[i];
      d.vy += 760 * dt; d.x += d.vx * dt; d.y += d.vy * dt; d.rot += d.vrot * dt;
      if (d.y >= d.groundY && d.vy > 0) {
        d.y = d.groundY;
        if (d.bounces < 2 && Math.abs(d.vy) > 65) { d.vy = -d.vy * 0.42; d.vx *= 0.62; d.vrot *= 0.58; d.bounces++; spawnDust(d.x, d.groundY + 2, 4, "#968868"); }
        else { d.vy = 0; d.vx *= 0.85; d.vrot = 0; }
      }
      d.life -= dt;
      if (d.life < 0.7) d.alpha = Math.max(0, d.life / 0.7);
      if (d.life <= 0) st.debris.splice(i, 1);
    }
  }

  function spawnChips(x, y, color, count) {
    for (let i = 0; i < count; i++) {
      const a = Math.random() * Math.PI * 2, sp = 55 + Math.random() * 110;
      st.particles.push({ x, y, vx: Math.cos(a) * sp, vy: Math.sin(a) * sp - 65, r: 2.5 + Math.random() * 3.0, life: 0.45 + Math.random() * 0.2, maxLife: 0.65, color, kind: "chip" });
    }
  }

  function spawnSparks(x, y, c1, c2, count) {
    for (let i = 0; i < count; i++) {
      const a = Math.random() * Math.PI * 2, sp = 95 + Math.random() * 190;
      st.particles.push({ x, y, vx: Math.cos(a) * sp, vy: Math.sin(a) * sp - 45, r: 2.2 + Math.random() * 2.2, life: 0.28 + Math.random() * 0.16, maxLife: 0.44, color: i % 2 === 0 ? c1 : c2, kind: "spark" });
    }
  }

  function spawnDust(x, y, count, color) {
    for (let i = 0; i < count; i++) {
      st.particles.push({ x: x + (Math.random() * 18 - 9), y: y + (Math.random() * 8 - 4), vx: (Math.random() - 0.5) * 40, vy: -14 - Math.random() * 32, r: 4 + Math.random() * 4.5, life: 0.45 + Math.random() * 0.25, maxLife: 0.7, color, kind: "dust" });
    }
  }

  function spawnHybridRing(x, y, color) {
    st.rings.push({ x, y, r: 10, maxR: 76, life: 0.55, maxLife: 0.55, color: "#ffe46b" });
    st.rings.push({ x, y, r: 6, maxR: 54, life: 0.40, maxLife: 0.40, color });
    spawnSparks(x, y, "#fff6b0", color, 20);
  }

  function addFloatingText(x, y, text, color = "#fff6d6", size = 15) {
    st.texts.push({ x, y, vy: -38, text, color, size, life: 1.15, maxLife: 1.15 });
  }

  function updateEffects(dt) {
    for (let i = st.bolts.length - 1; i >= 0; i--) { st.bolts[i].life -= dt; if (st.bolts[i].life <= 0) st.bolts.splice(i, 1); }
    for (let i = st.flames.length - 1; i >= 0; i--) { st.flames[i].life -= dt; if (st.flames[i].life <= 0) st.flames.splice(i, 1); }
    for (let i = st.particles.length - 1; i >= 0; i--) {
      const p = st.particles[i]; p.x += p.vx * dt; p.y += p.vy * dt;
      if (p.kind === "chip") p.vy += 380 * dt;
      else if (p.kind === "dust") { p.vx *= 0.94; p.r += dt * 7; }
      p.life -= dt; if (p.life <= 0) st.particles.splice(i, 1);
    }
    for (let i = st.rings.length - 1; i >= 0; i--) {
      const r = st.rings[i]; r.life -= dt;
      r.r = r.maxR * (0.2 + 0.8 * Math.sqrt(Math.max(0, 1 - r.life / r.maxLife)));
      if (r.life <= 0) st.rings.splice(i, 1);
    }
    for (let i = st.texts.length - 1; i >= 0; i--) {
      const tx = st.texts[i]; tx.y += tx.vy * dt; tx.vy *= 0.95; tx.life -= dt;
      if (tx.life <= 0) st.texts.splice(i, 1);
    }
  }

  function checkWinLoss() {
    if (st.sandbox || st.level.endless) return;
    if (st.waveIdx >= st.level.waves.length && st.zombies.length === 0 && st.ambushes.length === 0) triggerGameOver(true);
  }

  function triggerGameOver(won) {
    st.over = true; st.won = won;
    if (won) {
      GameAudio.win();
      setClearedStage(st.level.id);
      buildLevelSelect();
      const prevBest = Number(localStorage.getItem("ym_garden_best") || 0);
      if (st.score > prevBest) localStorage.setItem("ym_garden_best", String(st.score));

      const reward = st.level.unlockReward;
      let unlockText = "";
      if (reward === "endless") {
        unlockText = "\n\n✦ 通关全部战役！已解锁「无尽奇园 · 赐福试炼」模式！";
      } else if (reward && Data.PLANTS[reward]) {
        const rp = Data.PLANTS[reward];
        const newHybs = Data.HYBRIDS.filter((h) => h.a === reward || h.b === reward)
          .map((h) => Data.PLANTS[h.result].name).join("、");
        unlockText = `\n\n✦ 解锁新奇植：【${rp.name}】（${rp.style}）\n${rp.desc}` +
          (newHybs ? `\n可参与杂交：${newHybs}` : "");
      }

      const nextId = Math.min(7, st.level.id + 1);
      modalFn?.({
        seal: reward ? "启" : "胜",
        title: `${st.level.name} · 守卫成功！`,
        body: `击退丧尸 ${st.kills} 位 · 得分 ${st.score} 分。${unlockText}`,
        actions: [[st.level.id < 6 ? "携新奇植进入下一关" : "开启无尽赐福试炼", () => startLevel(nextId)], ["再玩本关", () => startLevel(st.level.id)]],
      });
    } else {
      GameAudio.hurt();
      const extra = st.level.endless
        ? `\n无尽最高记录：第 ${localStorage.getItem("ym_garden_endless_best") || st.endlessWave} 波`
        : "\n提示：四大流派各司其职，善用前排承伤 + 减速控场 + 针对性破甲！";
      modalFn?.({
        seal: "破", title: "防线被突破了！",
        body: `本局击退 ${st.kills} 位敌人，得分 ${st.score}。${extra}`,
        actions: [["重整防线", () => startLevel(st.level.id)]],
      });
    }
    statsFn?.();
  }

  function isStormScene() {
    return !!(st && !st.sandbox && st.level && st.level.id >= 4 && st.level.id <= 6);
  }

  function drawSceneAtmosphereBack(storm) {
    // 1) Gentle swaying dappled tree-canopy shadow across upper rough turf
    ctx.save();
    const sway = Math.sin(st.time * 0.75) * 9;
    ctx.fillStyle = storm ? "rgba(12, 20, 32, 0.14)" : "rgba(24, 38, 12, 0.085)";
    const blobs = [
      [270 + sway, 185, 118, 34, -0.10],
      [560 - sway * 0.7, 174, 132, 30, 0.08],
      [895 + sway * 0.85, 186, 124, 32, -0.06],
      [340 + sway * 0.5, 650, 140, 26, 0.04],
    ];
    for (const [bx, by, rx, ry, rot] of blobs) {
      ctx.beginPath();
      ctx.ellipse(bx, by, rx, ry, rot, 0, Math.PI * 2);
      ctx.fill();
    }

    // 2) Warm flickering brass porch lantern glow at (88, 156) spilling onto planks & stones
    const flick = 0.88 + 0.12 * Math.sin(st.time * 6.4) * Math.cos(st.time * 2.7);
    const lRad = (storm ? 118 : 88) * flick;
    const lg = ctx.createRadialGradient(88, 156, 4, 88, 156, lRad);
    lg.addColorStop(0, storm ? "rgba(255, 226, 128, 0.44)" : "rgba(255, 224, 126, 0.24)");
    lg.addColorStop(0.45, storm ? "rgba(255, 186, 78, 0.18)" : "rgba(255, 186, 78, 0.08)");
    lg.addColorStop(1, "rgba(255, 180, 70, 0)");
    ctx.fillStyle = lg;
    ctx.beginPath();
    ctx.arc(88, 156, lRad, 0, Math.PI * 2);
    ctx.fill();

    // 3) Chapter 2 (星轨雷庭) moody overcast dusk-storm tint over ground
    if (storm) {
      ctx.fillStyle = "rgba(18, 30, 52, 0.22)";
      ctx.fillRect(0, 0, G.width, G.height);
    }
    ctx.restore();
  }

  function drawSceneWeatherFront(storm) {
    ctx.save();
    if (storm) {
      // Wind-driven diagonal storm rain streaks & tiny rough-turf raindrop ripples!
      ctx.strokeStyle = "rgba(196, 226, 255, 0.30)";
      ctx.lineWidth = 1.4;
      ctx.beginPath();
      const t = st.time;
      for (let i = 0; i < 42; i++) {
        const seed = i * 197.3;
        const rx = ((seed * 3.1 - t * 240) % (G.width + 160) + (G.width + 160)) % (G.width + 160) - 80;
        const ry = ((seed * 5.7 + t * 620) % (G.height + 120)) - 60;
        ctx.moveTo(rx, ry);
        ctx.lineTo(rx - 9, ry + 24);
      }
      ctx.stroke();

      // Tiny splashes on grass & flagstones
      ctx.strokeStyle = "rgba(206, 234, 255, 0.24)";
      ctx.lineWidth = 1.2;
      for (let i = 0; i < 10; i++) {
        const cyc = (t * 2.1 + i * 0.37) % 1;
        const sx = 140 + ((i * 113 + Math.floor(t * 2.1 + i * 0.37) * 67) % 1020);
        const sy = 170 + ((i * 89 + Math.floor(t * 2.1 + i * 0.37) * 53) % 490);
        ctx.globalAlpha = (1 - cyc) * 0.45;
        ctx.beginPath();
        ctx.ellipse(sx, sy, 3 + cyc * 9, 1.4 + cyc * 3.2, 0, 0, Math.PI * 2);
        ctx.stroke();
      }
    } else {
      // Morning yard drifting dandelion seeds & warm sunlit pollen motes
      for (const m of motes) {
        const a = 0.20 + 0.22 * (0.5 + 0.5 * Math.sin(st.time * 2.2 + m.phase));
        ctx.fillStyle = `rgba(255, 248, 206, ${a.toFixed(3)})`;
        ctx.beginPath();
        ctx.arc(m.x, m.y, m.r, 0, Math.PI * 2);
        ctx.fill();
      }
    }
    ctx.restore();
  }

  function drawCornerBrackets(x0, y0, w, h, stroke, fill, corner = 15, lineW = 3) {
    ctx.fillStyle = fill;
    ctx.fillRect(x0 + 3, y0 + 3, w - 6, h - 6);
    ctx.strokeStyle = stroke;
    ctx.lineWidth = lineW;
    ctx.lineCap = "square";
    const x1 = x0 + 4, y1 = y0 + 4, x2 = x0 + w - 4, y2 = y0 + h - 4;
    ctx.beginPath();
    ctx.moveTo(x1, y1 + corner); ctx.lineTo(x1, y1); ctx.lineTo(x1 + corner, y1);
    ctx.moveTo(x2 - corner, y1); ctx.lineTo(x2, y1); ctx.lineTo(x2, y1 + corner);
    ctx.moveTo(x2, y2 - corner); ctx.lineTo(x2, y2); ctx.lineTo(x2 - corner, y2);
    ctx.moveTo(x1 + corner, y2); ctx.lineTo(x1, y2); ctx.lineTo(x1, y2 - corner);
    ctx.stroke();
  }

  // =========================================================================
  // Rendering Pipeline
  // =========================================================================
  function render() {
    if (!ctx || !st) return;
    const storm = isStormScene();
    ctx.save();
    if (st.shake > 0.1) ctx.translate((Math.random() * 2 - 1) * st.shake, (Math.random() * 2 - 1) * st.shake * 0.7);

    if (atlas.lawn) {
      const prevSmooth = ctx.imageSmoothingEnabled;
      ctx.imageSmoothingEnabled = false;
      ctx.drawImage(atlas.lawn, 0, 0, G.width, G.height);
      ctx.imageSmoothingEnabled = prevSmooth;
    } else {
      ctx.fillStyle = "#567c2c";
      ctx.fillRect(0, 0, G.width, G.height);
    }

    drawSceneAtmosphereBack(storm);
    drawPlacementHighlights();

    // Ambush rumbling soil warning cracks on grass!
    for (const a of st.ambushes) {
      const prog = 1 - a.timer / a.maxTimer;
      const pulse = 0.5 + 0.5 * Math.sin(st.time * 24);
      ctx.save();
      ctx.fillStyle = `rgba(92, 62, 34, ${(0.55 + prog * 0.35).toFixed(2)})`;
      ctx.beginPath(); ctx.ellipse(a.x, a.y + 2, 26 + prog * 10, 11 + prog * 4, 0, 0, Math.PI * 2); ctx.fill();
      ctx.strokeStyle = `rgba(236, 62, 42, ${(0.55 + pulse * 0.45).toFixed(2)})`;
      ctx.lineWidth = 3;
      ctx.beginPath(); ctx.ellipse(a.x, a.y + 2, 30 + pulse * 6, 13 + pulse * 3, 0, 0, Math.PI * 2); ctx.stroke();
      ctx.fillStyle = "#ffe868"; ctx.strokeStyle = "#3a120a"; ctx.lineWidth = 3.5;
      ctx.font = "900 18px system-ui, sans-serif"; ctx.textAlign = "center";
      ctx.strokeText("⚠ 伏兵!", a.x, a.y - 18 - pulse * 5);
      ctx.fillText("⚠ 伏兵!", a.x, a.y - 18 - pulse * 5);
      ctx.restore();
    }

    for (let r = 0; r < G.rows; r++) {
      const m = st.mowers[r];
      if (m && m.state !== "gone") atlas.drawPart(ctx, "mower", m.x, m.y, { scale: 0.76, rot: m.state === "active" ? Math.sin(st.time * 40) * 0.04 : 0 });
      for (let c = 0; c < G.cols; c++) { const p = st.grid[r][c]; if (p) Rig.drawPlantRig(ctx, atlas, p, st.time); }
      const rowZ = st.zombies.filter((z) => z.row === r).sort((a, b) => a.y - b.y || a.x - b.x);
      for (const z of rowZ) Rig.drawZombieRig(ctx, atlas, z, st.time, showHpBars);
    }

    for (const d of st.debris) Rig.drawDebris(ctx, atlas, d);

    for (const fl of st.flames) {
      const a = Math.max(0, fl.life / fl.maxLife);
      const len = fl.range * (0.45 + 0.55 * (1 - a));
      ctx.save();
      ctx.globalCompositeOperation = "lighter";
      const grad = ctx.createRadialGradient(fl.x, fl.y, 10, fl.x + len * 0.45, fl.y, len);
      grad.addColorStop(0, `rgba(255, 244, 156, ${(a * 0.85).toFixed(2)})`);
      grad.addColorStop(0.45, `rgba(255, 118, 28, ${(a * 0.65).toFixed(2)})`);
      grad.addColorStop(1, "rgba(220, 36, 18, 0)");
      ctx.fillStyle = grad;
      ctx.beginPath(); ctx.moveTo(fl.x, fl.y); ctx.arc(fl.x, fl.y, len, -0.42, 0.42); ctx.closePath(); ctx.fill();
      ctx.restore();
    }

    for (const b of st.bolts) {
      const a = Math.max(0, b.life / b.maxLife);
      ctx.save(); ctx.globalAlpha = a; ctx.lineCap = "round"; ctx.lineJoin = "round";
      const drawJagged = (width, color) => {
        ctx.strokeStyle = color; ctx.lineWidth = width; ctx.beginPath();
        for (let k = 0; k < b.pts.length - 1; k++) {
          const p0 = b.pts[k], p1 = b.pts[k + 1], segs = 5;
          ctx.moveTo(p0.x, p0.y);
          for (let s = 1; s < segs; s++) {
            const t = s / segs;
            ctx.lineTo(p0.x + (p1.x - p0.x) * t + (Math.random() - 0.5) * 18, p0.y + (p1.y - p0.y) * t + (Math.random() - 0.5) * 24);
          }
          ctx.lineTo(p1.x, p1.y);
        }
        ctx.stroke();
      };
      drawJagged(7.5, b.color); drawJagged(2.6, b.core);
      ctx.restore();
    }

    const trailColors = { ice: [130, 232, 255], mag: [198, 138, 255], sun: [255, 224, 96], pea: [132, 234, 128] };
    for (const pr of st.projectiles) {
      const rgb = trailColors[pr.kind] || trailColors.pea;
      for (let t = 0; t < pr.trail.length; t++) {
        const pt = pr.trail[t], a = ((t + 1) / pr.trail.length) * 0.36;
        ctx.fillStyle = `rgba(${rgb[0]},${rgb[1]},${rgb[2]},${a})`;
        ctx.beginPath(); ctx.arc(pt.x - 3, pt.y, 3.8 + t * 1.05, 0, Math.PI * 2); ctx.fill();
      }
      atlas.drawPart(ctx, `proj_${pr.kind}`, pr.x, pr.y, { scale: 0.78, rot: (pr.kind === "ice" || pr.kind === "sun") ? st.time * 7 : 0 });
    }

    for (const r of st.rings) {
      const a = Math.max(0, r.life / r.maxLife);
      ctx.save(); ctx.strokeStyle = r.color; ctx.globalAlpha = a * 0.82; ctx.lineWidth = 2.5 + a * 3.5;
      ctx.beginPath(); ctx.arc(r.x, r.y, r.r, 0, Math.PI * 2); ctx.stroke(); ctx.restore();
    }

    for (const p of st.particles) {
      const a = Math.max(0, p.life / p.maxLife);
      ctx.save(); ctx.globalAlpha = a; ctx.fillStyle = p.color;
      if (p.kind === "spark") {
        ctx.beginPath(); ctx.moveTo(p.x, p.y); ctx.lineTo(p.x - p.vx * 0.045, p.y - p.vy * 0.045);
        ctx.strokeStyle = p.color; ctx.lineWidth = p.r; ctx.lineCap = "round"; ctx.stroke();
      } else { ctx.beginPath(); ctx.arc(p.x, p.y, p.r, 0, Math.PI * 2); ctx.fill(); }
      ctx.restore();
    }

    drawSceneWeatherFront(storm);

    if (st.skyFlash > 0) {
      ctx.fillStyle = `rgba(230, 246, 255, ${(st.skyFlash * 0.9).toFixed(2)})`;
      ctx.fillRect(0, 0, G.width, G.height);
    }

    for (const s of st.suns) {
      const pulse = 1 + Math.sin(st.time * 6 + s.x) * 0.06;
      ctx.save();
      const grad = ctx.createRadialGradient(s.x, s.y, 6, s.x, s.y, 38 * s.scale);
      grad.addColorStop(0, s.ice ? "rgba(156, 240, 255, 0.55)" : "rgba(255, 234, 110, 0.62)");
      grad.addColorStop(1, "rgba(255, 234, 110, 0)");
      ctx.fillStyle = grad;
      ctx.beginPath(); ctx.arc(s.x, s.y, 38 * s.scale, 0, Math.PI * 2); ctx.fill();
      ctx.restore();
      atlas.drawPart(ctx, s.ice ? "sun_ice" : "sun_token", s.x, s.y, { scale: s.scale * 0.86 * pulse, rot: st.time * 0.9 });
    }

    for (const tx of st.texts) {
      const a = Math.min(1, (tx.life / tx.maxLife) * 1.6);
      ctx.save(); ctx.globalAlpha = a;
      ctx.font = `900 ${tx.size}px "Microsoft YaHei", system-ui, sans-serif`;
      ctx.textAlign = "center"; ctx.lineWidth = 4; ctx.strokeStyle = "rgba(32, 22, 16, 0.85)";
      ctx.strokeText(tx.text, tx.x, tx.y);
      ctx.fillStyle = tx.color; ctx.fillText(tx.text, tx.x, tx.y);
      ctx.restore();
    }

    if (st.bannerTimer > 0 && st.bannerText) {
      const a = Math.min(1, st.bannerTimer * 2.2);
      ctx.save(); ctx.globalAlpha = a;
      ctx.fillStyle = "rgba(26, 20, 16, 0.80)"; ctx.strokeStyle = "#f2c65e"; ctx.lineWidth = 3;
      const bw = 580, bh = 54, bx = (G.width - bw) / 2, by = 186;
      ctx.beginPath(); ctx.roundRect(bx, by, bw, bh, 14); ctx.fill(); ctx.stroke();
      ctx.fillStyle = "#fff5d8"; ctx.font = '900 22px "SimSun", "Microsoft YaHei", serif';
      ctx.textAlign = "center"; ctx.textBaseline = "middle";
      ctx.fillText(st.bannerText, G.width / 2, by + bh / 2 + 1);
      ctx.restore();
    }

    ctx.restore();
  }

  function drawPlacementHighlights() {
    if (!st.selectedCard && !st.shovel) return;
    if (st.selectedCard) {
      for (let r = 0; r < G.rows; r++) {
        for (let c = 0; c < G.cols; c++) {
          const ex = st.grid[r][c];
          if (!ex) continue;
          const hyb = Data.findHybrid(ex.type, st.selectedCard);
          if (hyb) {
            const x0 = G.x0 + c * G.cellW, y0 = G.y0 + r * G.cellH;
            const pulse = 0.55 + 0.45 * Math.sin(st.time * 7);
            const hCost = getHybridCost(hyb);
            ctx.save();
            drawCornerBrackets(
              x0, y0, G.cellW, G.cellH,
              `rgba(255, 224, 78, ${(0.78 + pulse * 0.22).toFixed(2)})`,
              `rgba(255, 218, 66, ${(0.10 + pulse * 0.10).toFixed(2)})`,
              17, 3.4
            );
            ctx.font = "900 12px system-ui, sans-serif"; ctx.textAlign = "center";
            ctx.strokeStyle = "#2b1c0c"; ctx.lineWidth = 3;
            ctx.strokeText(`✦可融合 (${hCost})`, x0 + G.cellW / 2, y0 + 18);
            ctx.fillStyle = "#fff7c8"; ctx.fillText(`✦可融合 (${hCost})`, x0 + G.cellW / 2, y0 + 18);
            ctx.restore();
          }
        }
      }
    }
    if (hoverCell) {
      const { row, col } = hoverCell;
      const x0 = G.x0 + col * G.cellW, y0 = G.y0 + row * G.cellH;
      const ex = st.grid[row][col];
      ctx.save();
      if (st.shovel) {
        drawCornerBrackets(
          x0, y0, G.cellW, G.cellH,
          ex ? "rgba(255, 118, 96, 0.92)" : "rgba(255, 248, 224, 0.45)",
          ex ? "rgba(214, 52, 42, 0.24)" : "rgba(255, 255, 255, 0.08)",
          15, 3
        );
      } else if (st.selectedCard) {
        const hyb = ex ? Data.findHybrid(ex.type, st.selectedCard) : null;
        if (!ex || hyb) {
          drawCornerBrackets(
            x0, y0, G.cellW, G.cellH,
            hyb ? "rgba(255, 226, 86, 0.96)" : "rgba(255, 250, 210, 0.84)",
            hyb ? "rgba(255, 214, 58, 0.24)" : "rgba(255, 252, 214, 0.14)",
            16, 3.2
          );
          const c = Data.cellCenter(row, col);
          ctx.globalAlpha = 0.65;
          Rig.drawPlantRig(ctx, atlas, {
            type: hyb ? hyb.result : st.selectedCard,
            x: c.x, y: c.y, hp: 100, maxHp: 100, phase: 0, spawnScale: 1, hitTimer: 0, lookX: 0.6, lookY: 0,
          }, st.time);
        } else {
          drawCornerBrackets(x0, y0, G.cellW, G.cellH, "rgba(232, 82, 70, 0.82)", "rgba(216, 54, 46, 0.18)", 14, 2.8);
        }
      }
      ctx.restore();
    }
  }

  function syncHud() {
    if (!st) return;
    if (dom.sunVal) dom.sunVal.textContent = st.sandbox ? "∞" : String(Math.floor(st.sun));
    if (dom.waveText && dom.waveFill) {
      if (st.sandbox) { dom.waveText.textContent = `展台 · 已击退 ${st.kills}`; dom.waveFill.style.width = "100%"; }
      else if (st.level.endless) { dom.waveText.textContent = `无尽第 ${st.endlessWave} 波 · 击退 ${st.kills}`; dom.waveFill.style.width = `${Math.min(100, (st.endlessWave % 3 || 3) * 33)}%`; }
      else {
        const total = st.level.waves.length;
        dom.waveText.textContent = `波次 ${st.waveIdx}/${total} · 击退 ${st.kills}`;
        dom.waveFill.style.width = `${Math.min(100, Math.round((st.waveIdx / Math.max(1, total)) * 100))}%`;
      }
    }
    if (dom.shovelBtn) dom.shovelBtn.classList.toggle("active", !!st.shovel);
    if (dom.cardsWrap) {
      dom.cardsWrap.querySelectorAll(".gd-card").forEach((btn) => {
        const id = btn.dataset.plant, def = Data.PLANTS[id], cd = st.cooldowns[id] || 0;
        const unlocked = st.unlockedCards.includes(id);
        const canAfford = st.sandbox || st.sun >= def.cost;
        btn.classList.toggle("locked", !unlocked);
        btn.classList.toggle("selected", unlocked && st.selectedCard === id);
        btn.classList.toggle("disabled", !unlocked || (!canAfford && !canHybridAny(id)) || (cd > 0 && !st.sandbox));
        const lockBadge = btn.querySelector(".gd-card-lock");
        if (lockBadge) lockBadge.hidden = unlocked;
        const cdMask = btn.querySelector(".gd-card-cd");
        if (cdMask) cdMask.style.height = `${(unlocked && !st.sandbox && def.cd > 0) ? Math.min(100, (cd / def.cd) * 100) : 0}%`;
      });
    }
  }

  function canHybridAny(cardId) {
    if (!st) return false;
    for (let r = 0; r < G.rows; r++) {
      for (let c = 0; c < G.cols; c++) {
        const ex = st.grid[r][c];
        if (!ex) continue;
        const hyb = Data.findHybrid(ex.type, cardId);
        if (hyb && st.sun >= getHybridCost(hyb)) return true;
      }
    }
    return false;
  }

  let hudTick = 0;
  function loop(ts) {
    if (!running) return;
    if (!lastTs) lastTs = ts;
    const rawDt = Math.min(0.05, (ts - lastTs) / 1000);
    lastTs = ts;
    update(rawDt);
    render();
    hudTick += rawDt;
    if (hudTick > 0.12) { hudTick = 0; syncHud(); }
    rafId = requestAnimationFrame(loop);
  }

  async function start() {
    running = true; lastTs = 0;
    await atlas.load();
    paintCardIcons();
    buildLevelSelect();
    if (!st) startLevel(Math.min(getMaxPlayableLevel(), 1));
    else syncHud();
    rafId = requestAnimationFrame(loop);
  }

  function stop() {
    running = false;
    if (rafId) cancelAnimationFrame(rafId);
    rafId = 0;
  }

  return { init, start, stop, startLevel, startSandbox };
})();
