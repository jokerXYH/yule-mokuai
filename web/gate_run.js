// 跃门突击（原地守桥 · 3D 火柴人割草防线）—— 1:1 对应安卓原生 GateView.java
window.GateRun = (() => {
  const glCanvas = document.getElementById("gate-gl");
  const canvas = document.getElementById("gate-hud");
  const ctx = canvas.getContext("2d");

  const sprites = {};
  for (const [k, f] of [
    ["trooper", "assets/gate_trooper.png"],
    ["grunt", "assets/gate_enemy_grunt.png"],
    ["brute", "assets/gate_enemy_brute.png"],
    ["boss", "assets/gate_boss.png"],
    ["barrel", "assets/gate_barrel.png"],
    ["saw", "assets/gate_saw.png"],
    ["drone", "assets/gate_drone.png"],
  ]) {
    const im = new Image();
    im.src = f;
    sprites[k] = im;
  }

  const STATE_READY = 0, STATE_PLAY = 1, STATE_WIN = 2, STATE_LOSE = 3;
  const WEAP_RIFLE = 0, WEAP_SHOTGUN = 1, WEAP_MINIGUN = 2, WEAP_LASER = 3, WEAP_MISSILE = 4;
  const WEAP_NAMES = ["脉冲步枪", "重型散弹", "星陨加特林", "穿透激光", "追踪微导"];
  const WEAP_COLS = ["#47d4ff", "#ffb84d", "#ffe066", "#74fff0", "#ff6848"];
  const GATE_ADD = 0, GATE_MUL = 1, GATE_RATE = 2;

  const PAPER_CARD = "#faf5eb", PAPER_WARM = "#ede3ce", PAPER = "#f2ece0";
  const INK = "#201b18", INK_SOFT = "#4a4038", INK_MUTED = "#70655b";
  const CINNABAR = "#c1352b", CINNABAR_DARK = "#8c2119", INDIGO = "#274c5e", OCHRE = "#d18f2a";

  // 紧凑防御横阵偏移（前宽后窄，稳站防线后方）
  const formOx = [], formOz = [];
  formOx[0] = 0; formOz[0] = 0;
  for (let i = 1; i < 56; i++) {
    const ang = i * 2.39996323, rad = Math.sqrt(i / 55);
    formOx[i] = Math.cos(ang) * rad * 0.27;
    formOz[i] = Math.sin(ang) * rad * 0.048 - 0.012;
  }
  const stars = Array.from({ length: 38 }, (_, i) => ({
    x: ((i * 73 + 19) % 97) / 97,
    y: ((i * 41 + 11) % 89) / 89,
    s: 1.1 + (i % 3) * 0.75,
  }));

  const store = {
    getInt(k, def) { const v = Number(localStorage.getItem("ym_" + k)); return Number.isFinite(v) && v >= 0 ? v : def; },
    setInt(k, v) { localStorage.setItem("ym_" + k, String(Math.max(0, Math.floor(v)))); },
  };
  const getStage = () => Math.max(1, store.getInt("gate_stage", 1));
  const getCoins = () => store.getInt("gate_coins", 0);
  const getUpg = (k) => store.getInt("gate_up_" + k, 0);
  const upgCost = (k) => { const lv = getUpg(k); return 40 + lv * 35 + lv * lv * 12; };
  const startSquad = () => 2 + getUpg("squad") * 2;
  const dmgMul = () => 1 + getUpg("power") * 0.24;
  const rateMul = () => (1 + getUpg("rate") * 0.14) * bonusRateMul * (feverTimer > 0 ? 1.72 : 1);

  let active = false, raf = 0, lastTs = 0, time = 0;
  let W = 390, H = 844, dpr = 1, dp = 1;
  let horizonY = 180, squadY = 740, nearHalfW = 175, farHalfW = 64;

  let state = STATE_READY, stage = 1, squadCount = 2, peakSquad = 2, weaponType = WEAP_RIFLE, drones = 0;
  let bonusRateMul = 1, squadX = 0, targetSquadX = 0, squadPulse = 0, hurtFlash = 0, muzzleFlash = 0, recoilKick = 0;
  let fireAccum = 0, droneFireAccum = 0, stageDuration = 40, stageElapsed = 0;
  let nextEventIdx = 0, nextPairId = 1, bossSpawned = false, activeBoss = null;
  let bossAttackCd = 2.0, bossSummonCd = 4.6, bossWarnLane = 0, bossWarnTimer = 0;
  let runCoins = 0, runKills = 0, bannerText = "", bannerTimer = 0, bannerColor = "#f3c86a";
  let shakePow = 0, hitstop = 0, portalPulse = 0, threatLevel = 0;
  let combo = 0, maxCombo = 0, comboTimer = 0, comboPop = 0;
  let fever = 0, feverTimer = 0;

  let gates = [], barrels = [], enemies = [], saws = [], bullets = [], bossOrbs = [];
  let sparks = [], pops = [], rings = [], ragdolls = [];
  let pressedCtrl = -1, draggingLane = false, dragAnchorX = 0, dragStartSquadX = 0;

  const btnBack = { x: 0, y: 0, w: 0, h: 0 };
  const cardRect = { x: 0, y: 0, w: 0, h: 0 };
  const upgRects = [{}, {}, {}];
  const btnMain = {}, btnSec = {};

  function inRect(r, x, y) { return x >= r.x && x <= r.x + r.w && y >= r.y && y <= r.y + r.h; }

  function resize() {
    dpr = Math.min(2, window.devicePixelRatio || 1);
    W = window.innerWidth; H = window.innerHeight;
    canvas.width = Math.round(W * dpr); canvas.height = Math.round(H * dpr);
    canvas.style.width = W + "px"; canvas.style.height = H + "px";
    if (glCanvas) glCanvas.style.display = "none";
    dp = Math.min(1.15, W / 350);
    const pad = 14 * dp, topY = 16 * dp;
    Object.assign(btnBack, { x: pad, y: topY, w: 64 * dp, h: 34 * dp });
    horizonY = Math.max(topY + 98 * dp, H * 0.22);
    squadY = H - 88 * dp;
    nearHalfW = Math.min(W * 0.46, 244 * dp);
    farHalfW = nearHalfW * 0.36;

    const cw = Math.min(W - 30 * dp, 348 * dp), ch = 372 * dp;
    Object.assign(cardRect, { x: (W - cw) / 2, y: H * 0.54 - ch / 2, w: cw, h: ch });
    const ugGap = 8 * dp, ugW = (cw - 32 * dp - ugGap * 2) / 3;
    for (let i = 0; i < 3; i++) {
      Object.assign(upgRects[i], { x: cardRect.x + 16 * dp + i * (ugW + ugGap), y: cardRect.y + 152 * dp, w: ugW, h: 106 * dp });
    }
    const bw = (cw - 42 * dp) / 2;
    Object.assign(btnMain, { x: cardRect.x + 16 * dp, y: cardRect.y + cardRect.h - 58 * dp, w: bw, h: 42 * dp });
    Object.assign(btnSec, { x: btnMain.x + bw + 10 * dp, y: btnMain.y, w: bw, h: 42 * dp });
  }

  function perspScale(z) { const cz = Math.max(-0.08, Math.min(1.18, z)); return 1 / (1 + cz * 1.72); }
  function projY(z) { const d = perspScale(z), dFar = 1 / 2.72; return horizonY + (squadY - horizonY) * ((d - dFar) / (1 - dFar)); }
  function projHalfW(z) { const d = perspScale(z), dFar = 1 / 2.72; return farHalfW + (nearHalfW - farHalfW) * ((d - dFar) / (1 - dFar)); }
  function projX(lx, z) { return W / 2 + lx * projHalfW(z); }

  function showBanner(txt, col, dur) { bannerText = txt; bannerColor = col; bannerTimer = dur; }

  function spawnRing(x, y, maxR, col, life = 0.36) {
    if (rings.length < 28) rings.push({ x, y, r: maxR * 0.16, maxR, col, life, maxLife: life });
  }

  function spawnRagdoll(x, y, sc, isBrute) {
    if (ragdolls.length >= 48) ragdolls.shift();
    const dir = (Math.random() < 0.5 ? -1 : 1) * (0.45 + Math.random() * 0.9);
    ragdolls.push({
      x, y,
      vx: dir * (115 + Math.random() * 145) * dp,
      vy: -(165 + Math.random() * 145) * dp,
      rot: (Math.random() - 0.5) * 0.8,
      vrot: dir * (7 + Math.random() * 9),
      sc: sc * (isBrute ? 1.35 : 0.95),
      col: isBrute ? "#a61c3c" : "#ef2d32",
      life: 0.48 + Math.random() * 0.18,
      maxLife: 0.62,
    });
  }

  function spawnGatePair(z, includeMul, includeRate) {
    const pid = nextPairId++, leftRed = Math.random() < 0.5;
    const baseStep = (20 + stage * 9) * (1 + stageElapsed * 0.028);
    const L = { pairId: pid, laneX: -0.5, z, charge: 0, flash: 0, kick: 0, consumed: false };
    const R = { pairId: pid, laneX: 0.5, z, charge: 0, flash: 0, kick: 0, consumed: false };
    if (includeMul) {
      const m = leftRed ? L : R, a = leftRed ? R : L;
      m.kind = GATE_MUL; m.value = 1; m.stepHp = baseStep * 3.9;
      a.kind = GATE_ADD; a.value = -(5 + Math.floor(Math.random() * 6)); a.stepHp = baseStep * 0.68;
    } else if (includeRate) {
      const rt = leftRed ? R : L, a = leftRed ? L : R;
      rt.kind = GATE_RATE; rt.value = 25; rt.stepHp = baseStep * 1.45;
      a.kind = GATE_ADD; a.value = -(6 + Math.floor(Math.random() * 6)); a.stepHp = baseStep * 0.72;
    } else {
      const r = leftRed ? L : R, b = leftRed ? R : L;
      r.kind = GATE_ADD; r.value = -(5 + Math.floor(Math.random() * 6)); r.stepHp = baseStep * 0.62;
      b.kind = GATE_ADD; b.value = 3 + Math.floor(Math.random() * 4); b.stepHp = baseStep * 1.25;
    }
    gates.push(L, R);
  }

  function spawnBarrel(z, laneX, weaponType) {
    const hp = Math.round((110 + stage * 52) * (1 + stageElapsed * 0.04));
    barrels.push({ laneX, z, weaponType, hp, maxHp: hp, flash: 0, broken: false });
  }

  function spawnSaw(z, laneX) { saws.push({ laneX, z, radius: 0.24, angle: 0, hitCooldown: 0 }); }

  function spawnEnemyHorde(centerLane, spreadWidth, count, bruteCount, fastPack) {
    portalPulse = 1;
    const cap = Math.max(0, 138 - enemies.length);
    const actual = Math.min(count, cap);
    const cols = Math.min(8, Math.max(4, Math.round(Math.sqrt(actual * 1.6))));
    for (let i = 0; i < actual; i++) {
      const col = i % cols, row = Math.floor(i / cols);
      const frac = cols <= 1 ? 0 : (col / (cols - 1)) - 0.5;
      const lx = Math.max(-0.86, Math.min(0.86, centerLane + frac * spreadWidth + (Math.random() - 0.5) * 0.09));
      const baseHp = (34 + stage * 17) * (1 + stageElapsed * 0.032) * (fastPack ? 0.82 : 1.0);
      const hp = Math.max(24, Math.round(baseHp));
      const spd = (0.24 + Math.min(0.11, stage * 0.013) + Math.random() * 0.035) * (fastPack ? 1.24 : 1.0);
      enemies.push({
        laneX: lx,
        z: 1.00 + row * 0.044 + Math.random() * 0.025,
        speed: spd,
        hp, maxHp: hp, brute: false, boss: false, flash: 0,
        wobble: Math.random() * Math.PI * 2,
        coinDrop: 2,
      });
    }
    for (let b = 0; b < bruteCount && enemies.length < 144; b++) {
      const off = bruteCount === 1 ? 0 : ((b / (bruteCount - 1)) - 0.5) * Math.min(0.95, spreadWidth * 0.75);
      const hp = Math.round((330 + stage * 165) * (1 + stageElapsed * 0.042));
      enemies.push({
        laneX: Math.max(-0.72, Math.min(0.72, centerLane + off)),
        z: 1.04 + b * 0.035,
        speed: 0.18 + Math.min(0.06, stage * 0.008),
        hp, maxHp: hp, brute: true, boss: false, flash: 0,
        wobble: Math.random() * 4,
        coinDrop: 14,
      });
    }
  }

  function spawnBoss() {
    bossSpawned = true;
    portalPulse = 1.2;
    const hp = 3800 + stage * 2650 + (stage - 1) * (stage - 1) * 720;
    activeBoss = { laneX: 0, z: 0.96, speed: 0.030, hp, maxHp: hp, brute: false, boss: true, flash: 0, wobble: 0, coinDrop: 85 + stage * 30 };
    enemies.push(activeBoss);
    spawnEnemyHorde(0, 1.45, 18 + stage * 3, 2, false);
    shakePow = 12 * dp;
    window.GameAudio?.bomb?.();
    showBanner("【警报】巨型火柴人霸主率军压境！", "#ff8a7a", 2.4);
  }

  function prepareStage(showReady) {
    stage = getStage();
    gates = []; barrels = []; enemies = []; saws = []; bullets = []; bossOrbs = [];
    sparks = []; pops = []; rings = []; ragdolls = [];
    squadCount = startSquad(); peakSquad = squadCount;
    weaponType = WEAP_RIFLE; drones = 0; bonusRateMul = 1;
    squadX = 0; targetSquadX = 0; squadPulse = 0; hurtFlash = 0; muzzleFlash = 0; recoilKick = 0;
    fireAccum = 0; droneFireAccum = 0; stageDuration = 40 + Math.min(12, (stage - 1) * 2.5);
    stageElapsed = 0; nextEventIdx = 0; bossSpawned = false; activeBoss = null;
    bossAttackCd = 2.0; bossSummonCd = 4.6; bossWarnTimer = 0;
    runCoins = 0; runKills = 0; bannerText = ""; bannerTimer = 0;
    portalPulse = 0; threatLevel = 0;
    combo = 0; maxCombo = 0; comboTimer = 0; comboPop = 0;
    fever = 0; feverTimer = 0;
    state = showReady ? STATE_READY : STATE_PLAY;

    // 准备画面与开局即见压境红火柴人先锋 + 战术红蓝门 + 散弹补给桶
    spawnGatePair(0.76, false, false);
    spawnBarrel(0.58, 0.48, WEAP_SHOTGUN);
    spawnEnemyHorde(-0.34, 0.72, 16 + stage * 2, 0, false);
    if (!showReady) showBanner(`第 ${stage} 关 · 坚守桥头防线，红潮来袭！`, "#f3c86a", 2.0);
  }

  function spawnBurst(x, y, col, count) {
    for (let i = 0; i < count && sparks.length < 210; i++) {
      const ang = Math.random() * Math.PI * 2, sp = (70 + Math.random() * 210) * dp;
      const life = 0.22 + Math.random() * 0.26;
      sparks.push({ x, y, vx: Math.cos(ang) * sp, vy: Math.sin(ang) * sp - 45 * dp, size: (2.6 + Math.random() * 4.4) * dp, life, maxLife: life, col: i % 4 === 0 ? "#fff8e6" : col });
    }
  }
  function addPop(x, y, vy, size, life, text, col) {
    if (pops.length < 36) pops.push({ x, y, vy, size, life, maxLife: life, text, col });
  }

  function triggerFever() {
    fever = 0;
    feverTimer = 4.5;
    shakePow = Math.max(shakePow, 8 * dp);
    const sx = projX(squadX, 0.04), sy = projY(0.04) - 18 * dp;
    spawnRing(sx, sy, 145 * dp, "#ffe066", 0.48);
    spawnBurst(sx, sy, "#ffe066", 26);
    showBanner("【超载割草】全军黄金穿透火力全开！", "#ffe066", 2.1);
    window.GameAudio?.orb?.();
  }

  function registerKill(e, ex, ey, sc) {
    runKills++;
    runCoins += e.coinDrop;
    combo++;
    if (combo > maxCombo) maxCombo = combo;
    comboTimer = 2.4;
    comboPop = 1;
    if (feverTimer <= 0) {
      fever = Math.min(100, fever + (e.brute ? 12 : 2.6));
      if (fever >= 100) triggerFever();
    }
    if (e.boss) {
      activeBoss = null;
      spawnBurst(ex, ey, "#ffd36b", 44); spawnBurst(ex, ey, "#ff4d42", 34);
      spawnRing(ex, ey, 160 * dp, "#ffe066", 0.55);
      shakePow = 16 * dp; hitstop = 0.16;
      store.setInt("gate_coins", getCoins() + runCoins);
      store.setInt("gate_stage", Math.max(getStage(), stage + 1));
      window.GameAudio?.win?.();
      state = STATE_WIN;
    } else {
      spawnRagdoll(ex, ey, sc, e.brute);
      spawnBurst(ex, ey, e.brute ? "#ff9a3c" : "#f03e38", e.brute ? 16 : 6);
      if (e.brute) {
        spawnRing(ex, ey, 68 * dp * sc, "#ffb84d", 0.34);
        shakePow = Math.max(shakePow, 5.5 * dp);
        window.GameAudio?.bomb?.();
        addPop(ex, ey - 10 * dp, -50 * dp, 16 * dp, 0.78, `铁盾击破 +${e.coinDrop}`, "#ffe066");
      }
    }
  }

  function damageSquad(loss, laneX) {
    squadCount = Math.max(0, squadCount - loss);
    hurtFlash = 0.92;
    shakePow = Math.max(shakePow, 9 * dp);
    const sx = projX(laneX, 0.04);
    spawnBurst(sx, projY(0.05) - 10 * dp, "#ff4d52", 14);
    spawnRing(sx, projY(0.05) - 8 * dp, 48 * dp, "#ff5c5c", 0.28);
    addPop(sx, squadY - 30 * dp, -48 * dp, 20 * dp, 0.8, "-" + loss, "#ff6b6b");
    window.GameAudio?.invalid?.();
    if (squadCount <= 0) {
      store.setInt("gate_coins", getCoins() + Math.max(12, runCoins));
      state = STATE_LOSE;
    }
  }

  function updatePlay(dt) {
    const advanceSpeed = bossSpawned ? 0.14 : 0.245;
    squadX += (targetSquadX - squadX) * Math.min(1, dt * 18);
    squadX = Math.max(-0.82, Math.min(0.82, squadX));

    if (feverTimer > 0) feverTimer = Math.max(0, feverTimer - dt);
    if (comboTimer > 0) {
      comboTimer -= dt;
      if (comboTimer <= 0) combo = 0;
    }

    if (!bossSpawned) {
      stageElapsed += dt;
      const frac = stageElapsed / stageDuration;
      const marks = [0.08, 0.17, 0.26, 0.36, 0.46, 0.55, 0.65, 0.74, 0.84, 0.93];
      while (nextEventIdx < marks.length && frac >= marks[nextEventIdx]) {
        const idx = nextEventIdx++;
        if (idx === 0) {
          spawnEnemyHorde(-0.22, 1.15, 24 + stage * 4, 0, false);
          spawnGatePair(1.04, true, false);
          showBanner("第一波 · 红潮突袭！", "#ff8a7a", 1.5);
        } else if (idx === 1) {
          spawnBarrel(1.02, -0.48, WEAP_MINIGUN);
          spawnEnemyHorde(0.32, 0.95, 22 + stage * 3, 0, true);
        } else if (idx === 2) {
          spawnSaw(0.98, Math.random() < 0.5 ? -0.46 : 0.46);
          spawnGatePair(1.04, false, true);
          spawnEnemyHorde(0, 1.52, 28 + stage * 4, 1, false);
        } else if (idx === 3) {
          spawnBarrel(1.0, Math.random() < 0.5 ? 0.5 : -0.5, 5);
          spawnEnemyHorde(0, 1.48, 28 + stage * 4, 2, false);
          showBanner("第二波 · 铁盾重装压境！", "#ffb84d", 1.6);
        } else if (idx === 4) {
          spawnGatePair(1.04, true, false);
          spawnEnemyHorde(-0.18, 1.35, 32 + stage * 4, 1, true);
        } else if (idx === 5) {
          spawnBarrel(1.0, 0.46, WEAP_LASER);
          spawnEnemyHorde(-0.25, 1.30, 36 + stage * 5, 2, false);
        } else if (idx === 6) {
          spawnSaw(0.96, 0);
          spawnGatePair(1.04, false, true);
          spawnEnemyHorde(0.20, 1.42, 32 + stage * 4, 1, true);
        } else if (idx === 7) {
          spawnBarrel(1.02, -0.46, WEAP_MISSILE);
          spawnEnemyHorde(0, 1.56, 38 + stage * 5, 3, false);
          showBanner("第三波 · 红潮狂涌总攻！", "#ff6b6b", 1.8);
        } else if (idx === 8) {
          spawnGatePair(1.04, true, false);
          spawnEnemyHorde(0, 1.62, 44 + stage * 6, 3, false);
        } else if (idx === 9) {
          spawnGatePair(1.02, false, false);
          spawnEnemyHorde(0, 1.35, 24 + stage * 3, 1, true);
        }
      }
      if (stageElapsed >= stageDuration) spawnBoss();
    } else if (activeBoss) {
      bossSummonCd -= dt;
      if (bossSummonCd <= 0) {
        bossSummonCd = Math.max(3.6, 5.2 - stage * 0.15);
        spawnEnemyHorde(0, 1.50, 16 + stage * 2, 1, true);
      }
      if (bossWarnTimer > 0) {
        bossWarnTimer -= dt;
        if (bossWarnTimer <= 0) bossOrbs.push({ laneX: bossWarnLane, z: activeBoss.z - 0.05, vz: 0.64, radius: 0.21, alive: true });
      } else {
        bossAttackCd -= dt;
        if (bossAttackCd <= 0) {
          bossAttackCd = Math.max(1.5, 2.5 - stage * 0.12);
          bossWarnLane = Math.max(-0.68, Math.min(0.68, squadX + (Math.random() - 0.5) * 0.26));
          bossWarnTimer = 0.85;
        }
      }
    }

    // Shooting
    const baseInt = [0.135, 0.24, 0.072, 0.175, 0.24][weaponType];
    const interval = baseInt / rateMul();
    fireAccum += dt;
    if (fireAccum >= interval) {
      fireAccum -= interval;
      muzzleFlash = 1;
      recoilKick = 1;
      const feverOn = feverTimer > 0;
      const streams = Math.min(8, 1 + Math.floor(Math.sqrt(squadCount * 0.92)));
      const totalPower = (14 + squadCount * 3.1) * dmgMul() * (feverOn ? 1.25 : 1);
      const weapMul = weaponType === WEAP_MINIGUN ? 0.78 : (weaponType === WEAP_MISSILE ? 1.70 : (weaponType === WEAP_LASER ? 1.35 : 1));
      const perDmg = Math.max(5, Math.round((totalPower * weapMul) / streams));
      const span = Math.min(0.38, (streams - 1) * 0.056);
      const extraPierce = feverOn ? 1 : 0;

      for (let i = 0; i < streams; i++) {
        const off = streams === 1 ? 0 : (-span / 2 + span * (i / (streams - 1)));
        const bx = Math.max(-0.92, Math.min(0.92, squadX + off));
        const zStag = 0.04 + (i % 2) * 0.02 + Math.random() * 0.012;
        if (weaponType === WEAP_SHOTGUN) {
          for (let k = -2; k <= 2; k++) {
            if (bullets.length < 190) bullets.push({ laneX: bx, z: zStag, vx: k * 0.22, vz: 1.50, dmg: Math.max(4, Math.floor(perDmg * 0.42)), weapon: weaponType, pierce: 1 + extraPierce, fever: feverOn, alive: true });
          }
        } else if (weaponType === WEAP_LASER) {
          if (bullets.length < 190) bullets.push({ laneX: bx, z: zStag, vx: 0, vz: 2.05 + (i % 3) * 0.08, dmg: perDmg, weapon: weaponType, pierce: 5 + extraPierce, fever: feverOn, alive: true });
        } else if (weaponType === WEAP_MISSILE) {
          if (bullets.length < 190) bullets.push({ laneX: bx, z: zStag, vx: off * 0.36, vz: 1.32, dmg: perDmg, weapon: weaponType, pierce: 1 + extraPierce, fever: feverOn, alive: true });
        } else if (weaponType === WEAP_MINIGUN) {
          if (bullets.length < 190) bullets.push({ laneX: bx, z: zStag, vx: (Math.random() - 0.5) * 0.11, vz: 1.85, dmg: perDmg, weapon: weaponType, pierce: 1 + extraPierce, fever: feverOn, alive: true });
        } else {
          if (bullets.length < 190) bullets.push({ laneX: bx, z: zStag, vx: 0, vz: 1.68, dmg: perDmg, weapon: weaponType, pierce: 1 + extraPierce, fever: feverOn, alive: true });
        }
      }
      // 加特林弹壳微火星
      if (weaponType === WEAP_MINIGUN && sparks.length < 180) {
        const sx = projX(squadX, 0.02) + 14 * dp, sy = squadY - 20 * dp;
        sparks.push({ x: sx, y: sy, vx: (75 + Math.random() * 65) * dp, vy: -(50 + Math.random() * 45) * dp, size: 2.6 * dp, life: 0.18, maxLife: 0.18, col: "#ffe066" });
      }
    }
    if (drones > 0) {
      droneFireAccum += dt;
      if (droneFireAccum >= 0.20 / rateMul()) {
        droneFireAccum = 0;
        const dmg = Math.round(16 * dmgMul() * (1 + Math.min(4.5, squadCount * 0.032)));
        for (let d = 0; d < drones; d++) {
          bullets.push({ laneX: squadX + (d === 0 ? -0.36 : 0.36), z: 0.05, vx: 0, vz: 1.70, dmg, weapon: WEAP_LASER, pierce: 2, fever: feverTimer > 0, alive: true });
        }
      }
    }

    // Bullets
    for (let i = bullets.length - 1; i >= 0; i--) {
      const b = bullets[i];
      if (!b.alive) { bullets.splice(i, 1); continue; }
      if (b.weapon === WEAP_MISSILE && enemies.length) {
        let best = null, bestD = 9;
        for (const e of enemies) {
          if (e.z >= b.z && e.z < 1.06) {
            const d = (e.z - b.z) + Math.abs(e.laneX - b.laneX) * 0.75;
            if (d < bestD) { bestD = d; best = e; }
          }
        }
        if (best) b.vx = Math.max(-1.25, Math.min(1.25, b.vx + Math.sign(best.laneX - b.laneX) * dt * 4.2));
      }
      const prevZ = b.z;
      b.laneX += b.vx * dt; b.z += b.vz * dt;
      if (b.z > 1.08 || Math.abs(b.laneX) > 1.15) { bullets.splice(i, 1); continue; }

      // 1. 射击能量门
      let used = false;
      for (const g of gates) {
        if (!g.consumed && prevZ <= g.z + 0.04 && b.z >= g.z - 0.04 && Math.abs(b.laneX - g.laneX) <= 0.48) {
          g.flash = 1; g.kick = 1; g.charge += b.dmg;
          const gx = projX(g.laneX, g.z), gy = projY(g.z) - 52 * dp * perspScale(g.z);
          if (g.charge >= g.stepHp) {
            g.charge -= g.stepHp;
            if (g.kind === GATE_ADD) {
              const before = g.value; g.value++;
              if (before <= 0 && g.value > 0) {
                spawnBurst(gx, gy, "#47c8ff", 16);
                spawnRing(gx, gy, 56 * dp * perspScale(g.z), "#7ce8ff", 0.34);
                addPop(gx, gy - 12 * dp, -50 * dp, 17 * dp, 0.8, "红门翻蓝！", "#7ce8ff");
                window.GameAudio?.orb?.();
              } else spawnBurst(gx, gy, g.value > 0 ? "#56d4ff" : "#ffb84d", 3);
            } else if (g.kind === GATE_MUL && g.value < 3) {
              g.value++; spawnBurst(gx, gy, "#ffe066", 14);
              spawnRing(gx, gy, 58 * dp * perspScale(g.z), "#ffe066", 0.34);
              addPop(gx, gy - 12 * dp, -50 * dp, 18 * dp, 0.85, `门升级 ×${g.value}!`, "#ffe066");
              window.GameAudio?.orb?.();
            } else if (g.kind === GATE_RATE) {
              g.value = Math.min(80, g.value + 5); spawnBurst(gx, gy, "#5ce0a4", 3);
            }
          }
          used = true; break;
        }
      }
      if (used) { bullets.splice(i, 1); continue; }

      // 2. 射击武装补给桶
      for (const br of barrels) {
        if (!br.broken && Math.abs(b.z - br.z) <= 0.065 && Math.abs(b.laneX - br.laneX) <= 0.23) {
          br.hp -= b.dmg; br.flash = 1;
          spawnBurst(projX(br.laneX, br.z), projY(br.z) - 14 * dp * perspScale(br.z), "#ffd36b", 3);
          if (br.hp <= 0) {
            br.broken = true; runCoins += 12; shakePow = Math.max(shakePow, 8 * dp); hitstop = 0.04;
            if (feverTimer <= 0) { fever = Math.min(100, fever + 12); if (fever >= 100) triggerFever(); }
            const bx = projX(br.laneX, br.z), by = projY(br.z) - 18 * dp * perspScale(br.z);
            spawnBurst(bx, by, "#ffd36b", 22);
            spawnRing(bx, by, 72 * dp * perspScale(br.z), "#ffe066", 0.36);
            window.GameAudio?.bomb?.();
            if (br.weaponType === 5) {
              drones = Math.min(2, drones + 1);
              showBanner(`解锁浮空护卫无人机 ×${drones}！`, "#7ce8ff", 1.8);
              addPop(bx, by, -54 * dp, 20 * dp, 0.95, "+护卫无人机!", "#7ce8ff");
            } else {
              weaponType = br.weaponType;
              showBanner(`全军换装：${WEAP_NAMES[weaponType]}！`, WEAP_COLS[weaponType], 1.8);
              addPop(bx, by, -54 * dp, 21 * dp, 0.95, WEAP_NAMES[weaponType] + "!", WEAP_COLS[weaponType]);
            }
          }
          b.pierce--; if (b.pierce <= 0) { b.alive = false; break; }
        }
      }
      if (!b.alive) { bullets.splice(i, 1); continue; }

      // 3. 射击红潮火柴人 & 霸主
      for (let j = enemies.length - 1; j >= 0; j--) {
        const e = enemies[j];
        const hitW = e.boss ? 0.38 : (e.brute ? 0.22 : 0.15), hitZ = e.boss ? 0.095 : 0.06;
        if (Math.abs(b.z - e.z) <= hitZ && Math.abs(b.laneX - e.laneX) <= hitW) {
          e.hp -= b.dmg; e.flash = 1;
          const sc = perspScale(e.z), ex = projX(e.laneX, e.z), ey = projY(e.z) - 16 * dp * sc;
          spawnBurst(ex, ey, b.fever ? "#ffe066" : WEAP_COLS[b.weapon], b.weapon === WEAP_MISSILE ? 10 : 3);

          // 追踪微导大范围溅射清群！
          if (b.weapon === WEAP_MISSILE) {
            spawnRing(ex, ey, 72 * dp * sc, "#ff8a4c", 0.30);
            for (let k = enemies.length - 1; k >= 0; k--) {
              if (k === j) continue;
              const oe = enemies[k];
              if (Math.abs(oe.z - e.z) < 0.16 && Math.abs(oe.laneX - e.laneX) < 0.40) {
                oe.hp -= Math.round(b.dmg * 0.65);
                oe.flash = 0.9;
                if (oe.hp <= 0) {
                  const osc = perspScale(oe.z);
                  enemies.splice(k, 1);
                  if (k < j) j--;
                  registerKill(oe, projX(oe.laneX, oe.z), projY(oe.z) - 16 * dp * osc, osc);
                }
              }
            }
          }

          b.pierce--;
          if (e.hp <= 0) {
            enemies.splice(j, 1);
            registerKill(e, ex, ey, sc);
          }
          if (b.pierce <= 0) { b.alive = false; break; }
        }
      }
      if (!b.alive) bullets.splice(i, 1);
    }

    // 能量门滑向防线
    for (let i = gates.length - 1; i >= 0; i--) {
      const g = gates[i];
      g.flash = Math.max(0, g.flash - dt * 6); g.kick = Math.max(0, g.kick - dt * 6);
      g.z -= dt * advanceSpeed;
      if (!g.consumed && g.z <= 0.05 && g.z >= -0.05 && Math.abs(squadX - g.laneX) <= 0.52) {
        for (const o of gates) if (o.pairId === g.pairId) o.consumed = true;
        const sx = projX(squadX, 0.02), sy = squadY - 38 * dp;
        if (g.kind === GATE_ADD) {
          squadCount = Math.max(0, Math.min(999, squadCount + g.value));
          if (g.value > 0) {
            squadPulse = 1; spawnBurst(sx, sy, "#56d4ff", 18); spawnRing(sx, sy, 66 * dp, "#7ce8ff", 0.34);
            addPop(sx, sy - 16 * dp, -56 * dp, 24 * dp, 0.9, `+${g.value} 兵力!`, "#7ce8ff");
            window.GameAudio?.popCombo?.(2);
          } else {
            damageSquad(Math.min(squadCount, Math.abs(g.value)), squadX);
          }
        } else if (g.kind === GATE_MUL) {
          const mul = Math.max(1, g.value); squadCount = Math.min(999, squadCount * mul);
          if (mul >= 2) {
            squadPulse = 1.25; shakePow = Math.max(shakePow, 7 * dp);
            spawnBurst(sx, sy, "#ffd36b", 26); spawnRing(sx, sy, 88 * dp, "#ffe066", 0.40);
            addPop(sx, sy - 18 * dp, -60 * dp, 26 * dp, 1.0, `方阵 ×${mul}！`, "#ffe066");
            window.GameAudio?.orb?.();
          }
        } else {
          bonusRateMul = Math.min(2.8, bonusRateMul + g.value / 100); squadPulse = 1;
          spawnBurst(sx, sy, "#5ce0a4", 18); spawnRing(sx, sy, 62 * dp, "#7cf5c0", 0.34);
          addPop(sx, sy - 16 * dp, -56 * dp, 22 * dp, 0.9, `射速 +${g.value}%!`, "#7cf5c0");
          window.GameAudio?.orb?.();
        }
        if (squadCount > peakSquad) peakSquad = squadCount;
        if (squadCount <= 0 && state === STATE_PLAY) { store.setInt("gate_coins", getCoins() + Math.max(12, runCoins)); state = STATE_LOSE; }
      }
      if (g.consumed || g.z < -0.10) gates.splice(i, 1);
    }

    for (let i = barrels.length - 1; i >= 0; i--) {
      const b = barrels[i]; b.flash = Math.max(0, b.flash - dt * 7); b.z -= dt * advanceSpeed * 0.85;
      if (b.broken || b.z < -0.06) barrels.splice(i, 1);
    }

    for (let i = saws.length - 1; i >= 0; i--) {
      const s = saws[i]; s.angle += dt * 8.5; s.hitCooldown = Math.max(0, s.hitCooldown - dt); s.z -= dt * advanceSpeed * 1.08;
      if (s.z <= 0.05 && s.z >= -0.04 && s.hitCooldown <= 0 && Math.abs(squadX - s.laneX) < s.radius + 0.16) {
        s.hitCooldown = 0.28;
        const loss = Math.max(2, Math.min(squadCount, Math.max(3, Math.floor(squadCount / 5))));
        damageSquad(loss, s.laneX);
      }
      if (s.z < -0.10) saws.splice(i, 1);
    }

    // 敌人冲向防线掩体（任何突破防线的红火柴人都会强行扣兵，杜绝放空逃课）
    let closestZ = 1.0;
    for (let i = enemies.length - 1; i >= 0; i--) {
      const e = enemies[i]; e.flash = Math.max(0, e.flash - dt * 8); e.wobble += dt * (e.brute ? 8.5 : 13.5);
      if (e.z < closestZ) closestZ = e.z;
      if (e.boss) {
        e.z = Math.max(0.08, e.z - dt * e.speed); e.laneX = Math.sin(time * 0.85) * 0.36;
        if (e.z <= 0.095) { damageSquad(squadCount, e.laneX); }
      } else {
        e.z -= dt * e.speed;
        if (e.z < 0.38) e.laneX += Math.sign(squadX - e.laneX) * dt * 0.42;
        const hitDirect = e.z <= 0.06 && Math.abs(e.laneX - squadX) < (e.brute ? 0.36 : 0.26);
        const breachLine = e.z <= 0.025;
        if (hitDirect || breachLine) {
          const loss = e.brute ? Math.max(4, Math.floor(squadCount / 5)) : 1;
          damageSquad(loss, e.laneX);
          enemies.splice(i, 1);
          continue;
        }
      }
    }
    const targetThreat = closestZ < 0.28 ? Math.min(1, (0.28 - closestZ) / 0.22) : 0;
    threatLevel += (targetThreat - threatLevel) * Math.min(1, dt * 10);

    for (let i = bossOrbs.length - 1; i >= 0; i--) {
      const o = bossOrbs[i]; o.z -= dt * o.vz;
      if (o.z <= 0.06 && o.z >= -0.04 && Math.abs(o.laneX - squadX) < o.radius + 0.16) {
        const loss = Math.max(3, Math.floor(squadCount / 5));
        damageSquad(loss, o.laneX);
        bossOrbs.splice(i, 1);
        continue;
      }
      if (o.z < -0.08) bossOrbs.splice(i, 1);
    }
  }

  function rrect(x, y, w, h, r) {
    r = Math.min(r, w / 2, h / 2);
    ctx.beginPath(); ctx.moveTo(x + r, y); ctx.arcTo(x + w, y, x + w, y + h, r);
    ctx.arcTo(x + w, y + h, x, y + h, r); ctx.arcTo(x, y + h, x, y, r); ctx.arcTo(x, y, x + w, y, r); ctx.closePath();
  }
  function paperCard(x, y, w, h, r, fill, border, sw, shadow) {
    if (shadow > 0) { ctx.fillStyle = "rgba(32,27,24,0.22)"; rrect(x + shadow * 0.4, y + shadow, w, h, r); ctx.fill(); }
    ctx.fillStyle = fill; rrect(x, y, w, h, r); ctx.fill();
    ctx.strokeStyle = border; ctx.lineWidth = sw; rrect(x, y, w, h, r); ctx.stroke();
  }
  function paperBtn(r, label, bg, fg, pr, ts) {
    const dy = pr * 2.5 * dp, rad = Math.min(r.h * 0.32, 12 * dp);
    if (2.5 * dp - dy > 0.5) { ctx.fillStyle = INK; rrect(r.x, r.y + 2.5 * dp, r.w, r.h, rad); ctx.fill(); }
    ctx.fillStyle = bg; rrect(r.x, r.y + dy, r.w, r.h, rad); ctx.fill();
    ctx.strokeStyle = INK; ctx.lineWidth = 1.9 * dp; rrect(r.x, r.y + dy, r.w, r.h, rad); ctx.stroke();
    ctx.fillStyle = fg; ctx.font = `700 ${ts}px "Microsoft YaHei",sans-serif`; ctx.textAlign = "center"; ctx.textBaseline = "middle";
    ctx.fillText(label, r.x + r.w / 2, r.y + dy + r.h / 2);
  }

  function drawStaticBridge() {
    const botY = H + 12 * dp, botHalf = projHalfW(-0.12), topHalf = farHalfW;
    // 桥侧厚石墙
    ctx.fillStyle = "#162335";
    ctx.beginPath(); ctx.moveTo(W / 2 - topHalf - 8 * dp, horizonY); ctx.lineTo(W / 2 + topHalf + 8 * dp, horizonY);
    ctx.lineTo(W / 2 + botHalf + 22 * dp, botY); ctx.lineTo(W / 2 - botHalf - 22 * dp, botY); ctx.closePath(); ctx.fill();
    // 桥面主基底
    ctx.fillStyle = "#24374d";
    ctx.beginPath(); ctx.moveTo(W / 2 - topHalf, horizonY); ctx.lineTo(W / 2 + topHalf, horizonY);
    ctx.lineTo(W / 2 + botHalf, botY); ctx.lineTo(W / 2 - botHalf, botY); ctx.closePath(); ctx.fill();

    // 固定不滚动的石板横纹（彻底确立“原地守桥”空间锚点）
    for (let i = 0; i < 10; i++) {
      const z1 = 0.08 + i * 0.095, z2 = z1 + 0.044;
      if (z1 > 0.99) continue;
      const cz2 = Math.min(0.99, z2);
      const y1 = projY(z1), y2 = projY(cz2), hw1 = projHalfW(z1), hw2 = projHalfW(cz2);
      ctx.fillStyle = i % 2 === 0 ? "#2c415a" : "#283c53";
      ctx.beginPath(); ctx.moveTo(W / 2 - hw2, y2); ctx.lineTo(W / 2 + hw2, y2);
      ctx.lineTo(W / 2 + hw1, y1); ctx.lineTo(W / 2 - hw1, y1); ctx.closePath(); ctx.fill();
    }

    // 固定中轴虚线
    ctx.strokeStyle = "rgba(231,198,125,0.34)"; ctx.lineWidth = 2 * dp;
    for (let i = 0; i < 8; i++) {
      const z1 = 0.10 + i * 0.11, z2 = Math.min(0.98, z1 + 0.055);
      ctx.beginPath(); ctx.moveTo(W / 2, projY(z1)); ctx.lineTo(W / 2, projY(z2)); ctx.stroke();
    }

    // 两侧蚀刻黄铜护栏 + 固定桥墩灯柱（强化静态阵地参照物！）
    ctx.strokeStyle = "#d19a3c"; ctx.lineWidth = 3.2 * dp;
    ctx.beginPath(); ctx.moveTo(W / 2 - topHalf, horizonY); ctx.lineTo(W / 2 - botHalf, botY); ctx.stroke();
    ctx.beginPath(); ctx.moveTo(W / 2 + topHalf, horizonY); ctx.lineTo(W / 2 + botHalf, botY); ctx.stroke();

    const lampZs = [0.22, 0.44, 0.68, 0.90];
    for (const lz of lampZs) {
      const sc = perspScale(lz), ly = projY(lz), hw = projHalfW(lz);
      const pw = Math.max(3, 7 * dp * sc), ph = 24 * dp * sc;
      for (const side of [-1, 1]) {
        const px = W / 2 + side * (hw + 4 * dp * sc);
        ctx.fillStyle = "#1c2c40";
        ctx.fillRect(px - pw * 0.5, ly - ph, pw, ph);
        ctx.fillStyle = "#e7c67d";
        ctx.fillRect(px - pw * 0.65, ly - ph, pw * 1.3, 3.2 * dp * sc);
        ctx.fillStyle = "rgba(255,214,120,0.35)";
        ctx.beginPath(); ctx.arc(px, ly - ph - 2 * dp * sc, 7 * dp * sc, 0, Math.PI * 2); ctx.fill();
        ctx.fillStyle = "#fff1be";
        ctx.beginPath(); ctx.arc(px, ly - ph - 2 * dp * sc, 2.8 * dp * sc, 0, Math.PI * 2); ctx.fill();
      }
    }

    // 远端红潮裂隙桥头门（敌人刷出源头）
    const pGlow = 0.55 + 0.45 * Math.sin(time * 4.5) + portalPulse * 0.65;
    const archW = topHalf * 1.06, archH = 38 * dp;
    ctx.fillStyle = `rgba(230,45,56,${Math.min(0.65, 0.24 * pGlow)})`;
    ctx.beginPath();
    ctx.ellipse(W / 2, horizonY, archW * 0.92, archH * 0.85, 0, Math.PI, Math.PI * 2);
    ctx.fill();
    ctx.strokeStyle = "#d19a3c"; ctx.lineWidth = 4.2 * dp;
    ctx.beginPath();
    ctx.ellipse(W / 2, horizonY + 2 * dp, archW, archH, 0, Math.PI, Math.PI * 2);
    ctx.stroke();
    ctx.strokeStyle = `rgba(255,105,95,${Math.min(1, 0.55 * pGlow)})`; ctx.lineWidth = 2.2 * dp;
    ctx.beginPath();
    ctx.ellipse(W / 2, horizonY + 2 * dp, archW * 0.86, archH * 0.82, 0, Math.PI, Math.PI * 2);
    ctx.stroke();

    // 近端我方守桥防线掩体（z = 0.075，清晰划出防守线！）
    const barZ = 0.075, barY = projY(barZ), barHW = projHalfW(barZ);
    const barCol = threatLevel > 0.25 ? `rgba(255,82,78,${0.45 + 0.35 * Math.sin(time * 22)})` : (feverTimer > 0 ? "rgba(255,224,102,0.72)" : "rgba(71,212,255,0.52)");
    // 地面警戒线与能量护盾带
    ctx.fillStyle = barCol;
    ctx.fillRect(W / 2 - barHW, barY - 12 * dp, barHW * 2, 10 * dp);
    ctx.fillStyle = "#1a2b3e";
    rrect(W / 2 - barHW - 4 * dp, barY - 4 * dp, barHW * 2 + 8 * dp, 9 * dp, 4 * dp); ctx.fill();
    ctx.strokeStyle = threatLevel > 0.25 ? "#ff685c" : (feverTimer > 0 ? "#ffe066" : "#7ce8ff");
    ctx.lineWidth = 2.2 * dp;
    ctx.beginPath(); ctx.moveTo(W / 2 - barHW, barY - 12 * dp); ctx.lineTo(W / 2 + barHW, barY - 12 * dp); ctx.stroke();
    // 防线两侧黄铜掩体桩
    for (const side of [-1, 1]) {
      const px = W / 2 + side * (barHW - 2 * dp);
      ctx.fillStyle = "#d19a3c";
      rrect(px - 6 * dp, barY - 22 * dp, 12 * dp, 24 * dp, 3 * dp); ctx.fill();
      ctx.fillStyle = threatLevel > 0.25 ? "#ff5c52" : "#7ce8ff";
      ctx.beginPath(); ctx.arc(px, barY - 17 * dp, 3.6 * dp, 0, Math.PI * 2); ctx.fill();
    }
  }

  function draw() {
    ctx.save(); ctx.scale(dpr, dpr);
    const sx = shakePow > 0.2 ? (Math.random() * 2 - 1) * shakePow : 0;
    const sy = shakePow > 0.2 ? (Math.random() * 2 - 1) * shakePow : 0;
    ctx.save(); ctx.translate(sx, sy);

    // Sky
    const grad = ctx.createLinearGradient(0, 0, 0, H);
    grad.addColorStop(0, "#0a1526"); grad.addColorStop(0.24, "#162b46"); grad.addColorStop(0.58, "#1c3652"); grad.addColorStop(1, "#0f1e32");
    ctx.fillStyle = grad; ctx.fillRect(0, 0, W, H);

    // Astrolabe & stars
    ctx.strokeStyle = "rgba(231,198,125,0.16)"; ctx.lineWidth = 1.2 * dp;
    ctx.beginPath(); ctx.arc(W / 2, horizonY - 26 * dp, W * 0.30, 0, Math.PI * 2); ctx.stroke();
    ctx.beginPath(); ctx.arc(W / 2, horizonY - 26 * dp, W * 0.44, 0, Math.PI * 2); ctx.stroke();
    for (let i = 0; i < stars.length; i++) {
      const tw = 0.45 + 0.55 * Math.sin(time * 2.1 + i * 1.3);
      ctx.fillStyle = i % 3 === 0 ? `rgba(243,209,134,${0.7 * tw})` : `rgba(217,236,255,${0.7 * tw})`;
      ctx.beginPath(); ctx.arc(stars[i].x * W, stars[i].y * (horizonY + 14 * dp), stars[i].s * dp * 0.7, 0, Math.PI * 2); ctx.fill();
    }

    drawStaticBridge();

    // Boss warning lane
    if (bossWarnTimer > 0 && activeBoss) {
      const pulse = 0.35 + 0.35 * Math.sin(time * 24);
      const zT = activeBoss.z - 0.04, zB = 0.02;
      ctx.fillStyle = `rgba(255,56,76,${0.44 * pulse})`;
      ctx.beginPath();
      ctx.moveTo(projX(bossWarnLane - 0.21, zT), projY(zT)); ctx.lineTo(projX(bossWarnLane + 0.21, zT), projY(zT));
      ctx.lineTo(projX(bossWarnLane + 0.21, zB), projY(zB)); ctx.lineTo(projX(bossWarnLane - 0.21, zB), projY(zB));
      ctx.closePath(); ctx.fill();
    }

    // Depth-sorted entities (far -> near)
    const q = [];
    for (const g of gates) if (!g.consumed && g.z <= 1.06) q.push({ z: g.z, t: 0, o: g });
    for (const b of barrels) if (!b.broken && b.z <= 1.06) q.push({ z: b.z, t: 1, o: b });
    for (const e of enemies) if (e.z <= 1.12) q.push({ z: e.z, t: 2, o: e });
    for (const s of saws) if (s.z <= 1.06) q.push({ z: s.z, t: 3, o: s });
    for (const o of bossOrbs) if (o.alive && o.z <= 1.06) q.push({ z: o.z, t: 4, o });
    q.sort((a, b) => b.z - a.z);

    for (const item of q) {
      if (item.t === 0) drawGate(item.o);
      else if (item.t === 1) drawBarrel(item.o);
      else if (item.t === 2) drawEnemy(item.o);
      else if (item.t === 3) drawSaw(item.o);
      else drawOrb(item.o);
    }

    // Bullets with punchy weapon trails
    for (const b of bullets) {
      const sc = perspScale(b.z), cx = projX(b.laneX, b.z), cy = projY(b.z) - 16 * dp * sc;
      const col = b.fever ? "#ffe066" : WEAP_COLS[b.weapon];
      if (b.weapon === WEAP_LASER) {
        const bw = Math.max(2.4, 4.6 * dp * sc), bh = Math.max(14, 34 * dp * sc);
        ctx.fillStyle = b.fever ? "rgba(255,224,102,0.55)" : "rgba(116,255,240,0.55)";
        rrect(cx - bw * 1.6, cy - bh, bw * 3.2, bh + 6 * dp * sc, bw); ctx.fill();
        ctx.fillStyle = "#ffffff";
        rrect(cx - bw * 0.65, cy - bh, bw * 1.3, bh + 2 * dp * sc, bw); ctx.fill();
      } else if (b.weapon === WEAP_MISSILE) {
        const r = Math.max(3.2, 6.2 * dp * sc);
        ctx.fillStyle = "rgba(255,140,66,0.45)";
        ctx.beginPath(); ctx.ellipse(cx, cy + r * 1.2, r * 0.7, r * 1.8, 0, 0, Math.PI * 2); ctx.fill();
        ctx.fillStyle = "#ff5b3c";
        rrect(cx - r * 0.7, cy - r * 2.1, r * 1.4, r * 3.0, r); ctx.fill();
        ctx.fillStyle = "#fff4bd";
        ctx.beginPath(); ctx.arc(cx, cy + r * 0.8, r * 0.65, 0, Math.PI * 2); ctx.fill();
      } else {
        const bw = Math.max(2.1, (b.weapon === WEAP_MINIGUN ? 3.2 : 3.9) * dp * sc);
        const bh = Math.max(8, (b.weapon === WEAP_MINIGUN ? 18 : 14) * dp * sc);
        ctx.fillStyle = col;
        rrect(cx - bw, cy - bh, bw * 2, bh * 1.4, bw); ctx.fill();
        ctx.fillStyle = "#fffef4";
        rrect(cx - bw * 0.5, cy - bh * 0.85, bw, bh * 0.85, bw * 0.5); ctx.fill();
      }
    }

    // Squad behind barricade
    if (squadCount > 0) drawSquad();

    // Shockwave rings
    for (const rg of rings) {
      const t = 1 - Math.max(0, rg.life / rg.maxLife);
      const curR = rg.r + (rg.maxR - rg.r) * (1 - (1 - t) * (1 - t));
      ctx.save();
      ctx.globalAlpha = (1 - t) * 0.85;
      ctx.strokeStyle = rg.col;
      ctx.lineWidth = Math.max(1.5, (5.5 * (1 - t)) * dp);
      ctx.beginPath(); ctx.ellipse(rg.x, rg.y, curR, curR * 0.62, 0, 0, Math.PI * 2); ctx.stroke();
      ctx.restore();
    }

    // Tumbling killed stickman ragdolls
    for (const rd of ragdolls) {
      const a = Math.max(0, rd.life / rd.maxLife);
      const s = 15 * dp * rd.sc;
      ctx.save();
      ctx.globalAlpha = Math.min(1, a * 1.4);
      ctx.translate(rd.x, rd.y);
      ctx.rotate(rd.rot);
      ctx.strokeStyle = rd.col;
      ctx.lineCap = "round";
      ctx.lineWidth = Math.max(2.2, s * 0.34);
      ctx.beginPath(); ctx.moveTo(0, -s * 0.4); ctx.lineTo(0, s * 0.45); ctx.stroke();
      ctx.lineWidth = Math.max(1.8, s * 0.25);
      ctx.beginPath();
      ctx.moveTo(-s * 0.58, -s * 0.12); ctx.lineTo(s * 0.58, -s * 0.24);
      ctx.moveTo(0, s * 0.42); ctx.lineTo(-s * 0.46, s * 0.95);
      ctx.moveTo(0, s * 0.42); ctx.lineTo(s * 0.48, s * 0.86);
      ctx.stroke();
      ctx.fillStyle = rd.col;
      ctx.beginPath(); ctx.arc(0, -s * 0.72, s * 0.34, 0, Math.PI * 2); ctx.fill();
      ctx.fillStyle = "rgba(255,255,255,0.45)";
      ctx.beginPath(); ctx.arc(-s * 0.1, -s * 0.82, s * 0.11, 0, Math.PI * 2); ctx.fill();
      ctx.restore();
    }

    // Sparks & floating pops
    for (const s of sparks) {
      const a = Math.max(0, s.life / s.maxLife);
      ctx.globalAlpha = a; ctx.fillStyle = s.col;
      ctx.beginPath(); ctx.arc(s.x, s.y, s.size * a, 0, Math.PI * 2); ctx.fill();
    }
    ctx.globalAlpha = 1;
    for (const fp of pops) {
      const t = 1 - Math.max(0, fp.life / fp.maxLife);
      ctx.globalAlpha = 1 - t;
      ctx.font = `700 ${fp.size}px "SimSun","Songti SC",serif`; ctx.textAlign = "center"; ctx.textBaseline = "middle";
      ctx.fillStyle = "#0a1322"; ctx.fillText(fp.text, fp.x + 1.5, fp.y + 1.5);
      ctx.fillStyle = fp.col; ctx.fillText(fp.text, fp.x, fp.y);
    }
    ctx.globalAlpha = 1;
    ctx.restore();

    // Screen-edge combat feedback (Fever gold glow / Breach crimson flash)
    if (feverTimer > 0 && state === STATE_PLAY) {
      const fa = 0.28 + 0.16 * Math.sin(time * 16);
      ctx.strokeStyle = `rgba(255,224,102,${fa})`; ctx.lineWidth = 10 * dp;
      ctx.strokeRect(0, 0, W, H);
    }
    if (hurtFlash > 0.04) {
      ctx.strokeStyle = `rgba(232,56,56,${hurtFlash * 0.68})`; ctx.lineWidth = 14 * dp;
      ctx.strokeRect(0, 0, W, H);
    }

    // Top HUD
    paperBtn(btnBack, "‹ 大厅", PAPER_CARD, INK, pressedCtrl === 0 ? 1 : 0, 12.5 * dp);
    const coinX = W - 14 * dp - 92 * dp;
    paperCard(coinX, btnBack.y, 92 * dp, btnBack.h, 11 * dp, "rgba(19,36,59,0.93)", "#e7c67d", 1.6 * dp, 0);
    ctx.fillStyle = "#ffe066"; ctx.font = `700 ${13 * dp}px serif`; ctx.textAlign = "center"; ctx.textBaseline = "middle";
    ctx.fillText("◈ " + (getCoins() + (state === STATE_PLAY ? runCoins : 0)), coinX + 46 * dp, btnBack.y + btnBack.h / 2);

    const midL = btnBack.x + btnBack.w + 10 * dp, midR = coinX - 10 * dp, midW = Math.max(70 * dp, midR - midL);
    const prog = bossSpawned ? 1 : Math.min(1, stageElapsed / stageDuration);
    ctx.fillStyle = "#e7c67d"; ctx.font = `700 ${11 * dp}px "Microsoft YaHei",sans-serif`;
    ctx.fillText(`第 ${stage} 关 · ${WEAP_NAMES[weaponType]}`, (midL + midR) / 2, btnBack.y + 8 * dp);

    // 关卡波次进度条
    const barY = btnBack.y + 18 * dp;
    ctx.fillStyle = "rgba(10,19,34,0.75)"; rrect(midL, barY, midW, 6.5 * dp, 3.2 * dp); ctx.fill();
    ctx.fillStyle = bossSpawned ? "#ff4a52" : "#56d4ff"; rrect(midL, barY, midW * prog, 6.5 * dp, 3.2 * dp); ctx.fill();

    // 超载割草槽（紧贴进度条下方）
    const fvY = barY + 9 * dp;
    const fvRatio = feverTimer > 0 ? (feverTimer / 4.5) : (fever / 100);
    ctx.fillStyle = "rgba(10,19,34,0.72)"; rrect(midL, fvY, midW, 4.5 * dp, 2.2 * dp); ctx.fill();
    ctx.fillStyle = feverTimer > 0 ? "#fff08a" : "#f2a93b";
    rrect(midL, fvY, midW * Math.max(0, Math.min(1, fvRatio)), 4.5 * dp, 2.2 * dp); ctx.fill();

    // 右上角连斩割草徽章
    if (combo >= 3 && state === STATE_PLAY) {
      const cs = 1 + comboPop * 0.24;
      const cx = W - 18 * dp, cy = btnBack.y + btnBack.h + 24 * dp;
      ctx.save(); ctx.translate(cx, cy); ctx.scale(cs, cs);
      ctx.textAlign = "right"; ctx.textBaseline = "middle";
      ctx.font = `700 ${18 * dp}px "SimSun","Songti SC",serif`;
      const cCol = combo >= 40 ? "#ffe066" : (combo >= 18 ? "#ff944d" : "#7ce8ff");
      ctx.fillStyle = "rgba(10,19,34,0.78)"; ctx.fillText(`连斩 ×${combo}`, 1.5, 1.5);
      ctx.fillStyle = cCol; ctx.fillText(`连斩 ×${combo}`, 0, 0);
      ctx.restore();
    }

    if (bannerTimer > 0 && bannerText && state === STATE_PLAY) {
      const a = Math.min(1, bannerTimer * 2.2), bw = Math.min(W - 40 * dp, 308 * dp);
      ctx.globalAlpha = a;
      paperCard((W - bw) / 2, horizonY - 56 * dp, bw, 34 * dp, 17 * dp, "rgba(14,27,46,0.90)", bannerColor, 1.8 * dp, 0);
      ctx.fillStyle = bannerColor; ctx.font = `700 ${13 * dp}px "SimSun","Songti SC",serif`;
      ctx.textAlign = "center"; ctx.textBaseline = "middle";
      ctx.fillText(bannerText, W / 2, horizonY - 39 * dp);
      ctx.globalAlpha = 1;
    }

    if (state !== STATE_PLAY) drawOverlay();
    ctx.restore();
  }

  function drawGate(g) {
    const sc = perspScale(g.z), yBase = projY(g.z) - g.kick * 6 * dp * sc;
    const hw = projHalfW(g.z) * 0.47, cx = projX(g.laneX, g.z), gh = 68 * dp * sc;
    const pos = (g.kind === GATE_ADD && g.value > 0) || (g.kind === GATE_MUL && g.value >= 2) || g.kind === GATE_RATE;
    const fill = g.kind === GATE_RATE ? "rgba(30,142,104,0.82)" : (pos ? "rgba(29,124,194,0.82)" : "rgba(201,51,56,0.82)");
    const edge = g.kind === GATE_RATE ? "#7cf5c0" : (pos ? "#7ce8ff" : "#ff8c8c");
    ctx.fillStyle = fill; rrect(cx - hw, yBase - gh, hw * 2, gh, 8 * dp * sc); ctx.fill();
    ctx.fillStyle = "rgba(255,255,255,0.16)"; rrect(cx - hw + 4 * dp * sc, yBase - gh + 4 * dp * sc, hw * 2 - 8 * dp * sc, gh * 0.3, 5 * dp * sc); ctx.fill();
    ctx.strokeStyle = edge; ctx.lineWidth = Math.max(1.5, 2.8 * dp * sc); rrect(cx - hw, yBase - gh, hw * 2, gh, 8 * dp * sc); ctx.stroke();

    const pw = Math.max(3, 6.5 * dp * sc);
    ctx.fillStyle = "#e7c67d";
    rrect(cx - hw - pw / 2, yBase - gh - 4 * dp * sc, pw, gh + 6 * dp * sc, 3 * dp * sc); ctx.fill();
    rrect(cx + hw - pw / 2, yBase - gh - 4 * dp * sc, pw, gh + 6 * dp * sc, 3 * dp * sc); ctx.fill();

    const prog = Math.min(1, g.charge / Math.max(1, g.stepHp));
    if (prog > 0.02) {
      const bh = Math.max(2.5, 5 * dp * sc);
      ctx.fillStyle = "rgba(11,22,40,0.45)"; rrect(cx - hw + 6 * dp * sc, yBase - bh - 4 * dp * sc, hw * 2 - 12 * dp * sc, bh, bh / 2); ctx.fill();
      ctx.fillStyle = "#ffe066"; rrect(cx - hw + 6 * dp * sc, yBase - bh - 4 * dp * sc, (hw * 2 - 12 * dp * sc) * prog, bh, bh / 2); ctx.fill();
    }
    const label = g.kind === GATE_ADD ? ((g.value > 0 ? "+" : "") + g.value) : (g.kind === GATE_MUL ? ("×" + g.value) : (`射速+${g.value}%`));
    ctx.font = `700 ${Math.max(11, (g.kind === GATE_RATE ? 17 : 26) * dp * sc)}px "SimSun","Songti SC",serif`;
    ctx.textAlign = "center"; ctx.textBaseline = "middle";
    ctx.fillStyle = "rgba(10,19,34,0.68)"; ctx.fillText(label, cx + 1.5, yBase - gh / 2 + 1.5);
    ctx.fillStyle = "#fffcf5"; ctx.fillText(label, cx, yBase - gh / 2);
  }

  function drawBarrel(b) {
    const sc = perspScale(b.z), cx = projX(b.laneX, b.z), cy = projY(b.z), sz = 68 * dp * sc;
    ctx.fillStyle = "rgba(6,12,22,0.42)"; ctx.beginPath(); ctx.ellipse(cx, cy + sz * 0.03, sz * 0.4, sz * 0.11, 0, 0, Math.PI * 2); ctx.fill();
    const glow = b.weaponType === 5 ? "#7ce8ff" : WEAP_COLS[b.weaponType];
    ctx.globalAlpha = 0.28; ctx.fillStyle = glow; ctx.beginPath(); ctx.arc(cx, cy - sz * 0.46, sz * 0.46, 0, Math.PI * 2); ctx.fill(); ctx.globalAlpha = 1;
    const x = cx - sz * 0.5, y = cy - sz * 0.94;
    if (sprites.barrel && sprites.barrel.complete && sprites.barrel.naturalWidth > 0) {
      ctx.save();
      if (b.flash > 0.12) ctx.filter = "brightness(2.2)";
      ctx.drawImage(sprites.barrel, x, y, sz, sz);
      ctx.restore();
    }
    ctx.fillStyle = glow; ctx.font = `700 ${Math.max(9.5, 12 * dp * sc)}px "Microsoft YaHei",sans-serif`; ctx.textAlign = "center";
    ctx.fillText(b.weaponType === 5 ? "护卫无人机" : WEAP_NAMES[b.weaponType], cx, y - 10 * dp * sc);
    const bw = sz * 0.88, bh = Math.max(3.5, 5.5 * dp * sc), r = Math.max(0, b.hp / Math.max(1, b.maxHp));
    ctx.fillStyle = "rgba(10,19,34,0.75)"; rrect(cx - bw / 2, y - bh - 1 * dp * sc, bw, bh, bh / 2); ctx.fill();
    ctx.fillStyle = "#ffd36b"; rrect(cx - bw / 2, y - bh - 1 * dp * sc, bw * r, bh, bh / 2); ctx.fill();
  }

  function drawSaw(s) {
    const sc = perspScale(s.z), cx = projX(s.laneX, s.z), cy = projY(s.z), rad = projHalfW(s.z) * s.radius * 1.12;
    ctx.fillStyle = "rgba(5,10,20,0.46)"; ctx.beginPath(); ctx.ellipse(cx, cy - rad * 0.14, rad * 1.05, rad * 0.36, 0, 0, Math.PI * 2); ctx.fill();
    ctx.save(); ctx.translate(cx, cy - rad * 0.16); ctx.scale(1, 0.56); ctx.rotate(s.angle);
    if (sprites.saw && sprites.saw.complete && sprites.saw.naturalWidth > 0) ctx.drawImage(sprites.saw, -rad, -rad, rad * 2, rad * 2);
    ctx.restore();
  }

  function drawEnemy(e) {
    const sc = perspScale(e.z), cx = projX(e.laneX, e.z), cy = projY(e.z);
    if (e.boss) {
      const sz = 212 * dp * sc, bob = Math.sin(time * 5.2) * 4.5 * dp * sc;
      ctx.fillStyle = "rgba(5,10,20,0.50)"; ctx.beginPath(); ctx.ellipse(cx, cy + sz * 0.03, sz * 0.44, sz * 0.11, 0, 0, Math.PI * 2); ctx.fill();
      ctx.globalAlpha = 0.28; ctx.fillStyle = "#ff4252"; ctx.beginPath(); ctx.arc(cx, cy - sz * 0.52 + bob, sz * 0.36, 0, Math.PI * 2); ctx.fill(); ctx.globalAlpha = 1;
      const bx = cx - sz * 0.5, by = cy - sz * 0.94 + bob;
      if (sprites.boss && sprites.boss.complete && sprites.boss.naturalWidth > 0) {
        ctx.save();
        if (e.flash > 0.12) ctx.filter = "brightness(2.0)";
        ctx.drawImage(sprites.boss, bx, by, sz, sz);
        ctx.restore();
      }
      const hpW = sz * 0.84, hpH = Math.max(7, 10.5 * dp * sc), hpY = by - hpH - 6 * dp * sc;
      ctx.fillStyle = "rgba(10,18,32,0.82)"; rrect(cx - hpW / 2, hpY, hpW, hpH, hpH / 2); ctx.fill();
      ctx.fillStyle = "#ff424e"; rrect(cx - hpW / 2, hpY, hpW * Math.max(0, e.hp / e.maxHp), hpH, hpH / 2); ctx.fill();
      ctx.strokeStyle = "#e7c67d"; ctx.lineWidth = 1.2 * dp; rrect(cx - hpW / 2, hpY, hpW, hpH, hpH / 2); ctx.stroke();
      ctx.fillStyle = "#ffe7a0"; ctx.font = `700 ${Math.max(10.5, 13 * dp * sc)}px serif`; ctx.textAlign = "center";
      ctx.fillText("火柴人霸主  " + Math.max(0, e.hp), cx, hpY - 7 * dp * sc);
      return;
    }
    const sz = (e.brute ? 86 : 56) * dp * sc;
    const strideSin = Math.sin(e.wobble);
    const bob = Math.abs(strideSin) * (e.brute ? 3.2 : 5.0) * dp * sc;
    ctx.fillStyle = "rgba(6,12,22,0.42)"; ctx.beginPath(); ctx.ellipse(cx, cy + sz * 0.02, sz * 0.34, sz * 0.10, 0, 0, Math.PI * 2); ctx.fill();
    const img = e.brute ? sprites.brute : sprites.grunt;
    const y = cy - sz * 0.94 - bob;
    if (img && img.complete && img.naturalWidth > 0) {
      ctx.save();
      ctx.translate(cx, y + sz * 0.5);
      // 红火柴人冲锋兵左右交替迈步翻转，群体奔跑超有活力！
      if (!e.brute) {
        const flip = strideSin < 0 ? -1 : 1;
        ctx.scale(flip, 1);
        ctx.rotate(strideSin * 0.06);
      } else {
        ctx.rotate(strideSin * 0.04);
      }
      if (e.flash > 0.12) ctx.filter = "brightness(2.1)";
      ctx.drawImage(img, -sz * 0.5, -sz * 0.5, sz, sz);
      ctx.restore();
    }
    if (e.brute || e.hp < e.maxHp) {
      const bw = sz * 0.68, bh = Math.max(2.6, 4.2 * dp * sc), by = y - bh - 2 * dp * sc;
      ctx.fillStyle = "rgba(10,19,34,0.75)"; rrect(cx - bw / 2, by, bw, bh, bh / 2); ctx.fill();
      ctx.fillStyle = "#ff5a52"; rrect(cx - bw / 2, by, bw * Math.max(0, e.hp / e.maxHp), bh, bh / 2); ctx.fill();
    }
  }

  function drawOrb(o) {
    const sc = perspScale(o.z), cx = projX(o.laneX, o.z), cy = projY(o.z) - 16 * dp * sc, r = 18 * dp * sc;
    ctx.fillStyle = "rgba(255,53,72,0.34)"; ctx.beginPath(); ctx.arc(cx, cy, r * 1.45, 0, Math.PI * 2); ctx.fill();
    ctx.fillStyle = "#ff4b5c"; ctx.beginPath(); ctx.arc(cx, cy, r, 0, Math.PI * 2); ctx.fill();
    ctx.fillStyle = "#fff4c2"; ctx.beginPath(); ctx.arc(cx, cy, r * 0.45, 0, Math.PI * 2); ctx.fill();
  }

  function drawSquad() {
    const vis = Math.min(56, squadCount), sb = 1 + Math.min(0.45, squadCount * 0.0045);
    const kickY = state === STATE_PLAY ? recoilKick * 3.2 * dp : 0;
    for (let i = vis - 1; i >= 0; i--) {
      const lx = Math.max(-0.9, Math.min(0.9, squadX + formOx[i] * sb)), z = formOz[i];
      const sc = perspScale(z), cx = projX(lx, z), cy = projY(z), sz = 52 * dp * sc;
      // 原地站桩呼吸 + 射击后坐力（不再上下跑动！）
      const breath = Math.sin(time * 4.5 + i * 0.7) * 0.8 * dp * sc;
      const rk = (i < 12 ? kickY : kickY * 0.5) * sc;
      ctx.fillStyle = "rgba(6,12,22,0.44)"; ctx.beginPath(); ctx.ellipse(cx, cy + sz * 0.02, sz * 0.34, sz * 0.10, 0, 0, Math.PI * 2); ctx.fill();
      const x = cx - sz * 0.5, y = cy - sz * 0.92 + breath + rk;
      if (sprites.trooper && sprites.trooper.complete && sprites.trooper.naturalWidth > 0) ctx.drawImage(sprites.trooper, x, y, sz, sz);
      if (i < 6 && muzzleFlash > 0.30 && state === STATE_PLAY) {
        const mc = feverTimer > 0 ? "#ffe066" : WEAP_COLS[weaponType];
        ctx.fillStyle = mc; ctx.beginPath(); ctx.arc(cx + sz * 0.30, y + sz * 0.30, sz * 0.14 * muzzleFlash, 0, Math.PI * 2); ctx.fill();
        ctx.fillStyle = "#ffffff"; ctx.beginPath(); ctx.arc(cx + sz * 0.30, y + sz * 0.30, sz * 0.07 * muzzleFlash, 0, Math.PI * 2); ctx.fill();
      }
    }
    for (let d = 0; d < drones; d++) {
      const dx = projX(Math.max(-0.92, Math.min(0.92, squadX + (d === 0 ? -0.38 : 0.38))), 0.04);
      const dy = projY(0.04) - 44 * dp + Math.sin(time * 6 + d * 2) * 4.5 * dp, dsz = 48 * dp;
      ctx.fillStyle = "rgba(124,232,255,0.26)"; ctx.beginPath(); ctx.arc(dx, dy, dsz * 0.36, 0, Math.PI * 2); ctx.fill();
      if (sprites.drone && sprites.drone.complete && sprites.drone.naturalWidth > 0) ctx.drawImage(sprites.drone, dx - dsz * 0.5, dy - dsz * 0.5, dsz, dsz);
    }
    const bx = projX(squadX, 0), by = squadY + 40 * dp, bs = 1 + squadPulse * 0.22;
    ctx.save(); ctx.translate(bx, by); ctx.scale(bs, bs);
    paperCard(-36 * dp, -13 * dp, 72 * dp, 26 * dp, 13 * dp, feverTimer > 0 ? "rgba(60,44,14,0.94)" : "rgba(16,36,60,0.94)", feverTimer > 0 ? "#ffe066" : "#e7c67d", 2 * dp, 0);
    ctx.fillStyle = "#fff8e6"; ctx.font = `700 ${15 * dp}px serif`; ctx.textAlign = "center"; ctx.textBaseline = "middle";
    ctx.fillText("×" + squadCount, 0, 1);
    ctx.restore();
  }

  function drawOverlay() {
    ctx.fillStyle = "rgba(8,16,28,0.44)"; ctx.fillRect(0, 0, W, H);
    paperCard(cardRect.x, cardRect.y, cardRect.w, cardRect.h, 20 * dp, PAPER_CARD, INK, 2.6 * dp, 6 * dp);
    const title = state === STATE_READY ? `跃门突击 · 第 ${stage} 关` : (state === STATE_WIN ? `第 ${stage} 关凯旋！` : "桥头防线失守");
    const sub = state === STATE_READY
      ? "原地守桥阻击红潮 · 射门翻蓝倍增 · 爆桶割草清屏"
      : (state === STATE_WIN
        ? `击破 ${runKills} 红军 · 最高连斩 ×${maxCombo} · 金币 +${runCoins}`
        : `击破 ${runKills} 红军 · 峰值兵力 ×${peakSquad} · 战利品 +${Math.max(12, runCoins)}`);
    const primary = state === STATE_READY ? "坚守开战" : (state === STATE_WIN ? "下一关" : "再守一局");

    ctx.fillStyle = state === STATE_WIN ? CINNABAR : INK;
    ctx.font = `700 ${21 * dp}px "SimSun","Songti SC",serif`; ctx.textAlign = "center"; ctx.textBaseline = "middle";
    ctx.fillText(title, cardRect.x + cardRect.w / 2, cardRect.y + 38 * dp);
    ctx.fillStyle = INK_SOFT; ctx.font = `700 ${11.8 * dp}px "Microsoft YaHei",sans-serif`;
    ctx.fillText(sub, cardRect.x + cardRect.w / 2, cardRect.y + 68 * dp);

    paperCard(cardRect.x + 20 * dp, cardRect.y + 92 * dp, cardRect.w - 40 * dp, 38 * dp, 10 * dp, PAPER_WARM, "rgba(32,27,24,0.25)", 1.2 * dp, 0);
    ctx.fillStyle = CINNABAR_DARK; ctx.font = `700 ${13.5 * dp}px serif`;
    ctx.fillText(`军需金币 ◈ ${getCoins()}　·　初始兵力 ×${startSquad()}`, cardRect.x + cardRect.w / 2, cardRect.y + 111 * dp);

    const keys = ["squad", "power", "rate"], names = ["初始兵力", "武器火力", "射速增幅"];
    const vals = [`×${startSquad()}`, `+${getUpg("power") * 24}%`, `+${getUpg("rate") * 14}%`];
    const coins = getCoins();
    for (let i = 0; i < 3; i++) {
      const r = upgRects[i], cost = upgCost(keys[i]), can = coins >= cost;
      paperCard(r.x, r.y, r.w, r.h, 13 * dp, can ? "#f7ebd5" : PAPER, can ? OCHRE : "rgba(32,27,24,0.3)", 1.8 * dp, 2.5 * dp);
      ctx.fillStyle = INK; ctx.font = `700 ${12 * dp}px "Microsoft YaHei",sans-serif`; ctx.fillText(names[i], r.x + r.w / 2, r.y + 22 * dp);
      ctx.fillStyle = INDIGO; ctx.font = `700 ${17.5 * dp}px serif`; ctx.fillText(vals[i], r.x + r.w / 2, r.y + 50 * dp);
      ctx.fillStyle = INK_MUTED; ctx.font = `700 ${10 * dp}px sans-serif`; ctx.fillText("Lv." + (getUpg(keys[i]) + 1), r.x + r.w / 2, r.y + 68 * dp);
      ctx.fillStyle = can ? OCHRE : "rgba(32,27,24,0.18)"; rrect(r.x + 8 * dp, r.y + r.h - 26 * dp, r.w - 16 * dp, 19 * dp, 7 * dp); ctx.fill();
      ctx.fillStyle = can ? INK : INK_MUTED; ctx.font = `700 ${10.5 * dp}px sans-serif`; ctx.fillText("◈ " + cost, r.x + r.w / 2, r.y + r.h - 16.5 * dp);
    }
    paperBtn(btnMain, primary, CINNABAR, PAPER_CARD, pressedCtrl === 10 ? 1 : 0, 14.5 * dp);
    paperBtn(btnSec, "返回大厅", PAPER_WARM, INK, pressedCtrl === 11 ? 1 : 0, 14 * dp);
  }

  function hitCtrl(x, y) {
    if (inRect(btnBack, x, y)) return 0;
    if (state !== STATE_PLAY) {
      if (inRect(btnMain, x, y)) return 10;
      if (inRect(btnSec, x, y)) return 11;
      for (let i = 0; i < 3; i++) if (inRect(upgRects[i], x, y)) return 20 + i;
    }
    return -1;
  }

  function handleCtrl(id) {
    if (id === 0 || id === 11) { window.AppNav?.home?.(); return; }
    if (id === 10) { prepareStage(false); return; }
    if (id >= 20 && id <= 22) {
      const k = ["squad", "power", "rate"][id - 20], cost = upgCost(k);
      if (getCoins() >= cost) { store.setInt("gate_coins", getCoins() - cost); store.setInt("gate_up_" + k, getUpg(k) + 1); squadCount = startSquad(); }
    }
  }

  canvas.addEventListener("pointerdown", (e) => {
    const r = canvas.getBoundingClientRect(), x = e.clientX - r.left, y = e.clientY - r.top;
    const h = hitCtrl(x, y);
    if (h >= 0) { pressedCtrl = h; return; }
    if (state === STATE_PLAY) { draggingLane = true; dragAnchorX = x; dragStartSquadX = squadX; }
  });
  canvas.addEventListener("pointermove", (e) => {
    const r = canvas.getBoundingClientRect(), x = e.clientX - r.left, y = e.clientY - r.top;
    if (pressedCtrl >= 0) { if (hitCtrl(x, y) !== pressedCtrl) pressedCtrl = -1; return; }
    if (state === STATE_PLAY && draggingLane && nearHalfW > 1) {
      targetSquadX = Math.max(-0.82, Math.min(0.82, dragStartSquadX + (x - dragAnchorX) / (nearHalfW * 0.92)));
    }
  });
  window.addEventListener("pointerup", (e) => {
    draggingLane = false;
    if (pressedCtrl >= 0) {
      const r = canvas.getBoundingClientRect(), x = e.clientX - r.left, y = e.clientY - r.top;
      const id = pressedCtrl; pressedCtrl = -1;
      if (hitCtrl(x, y) === id) handleCtrl(id);
    }
  });
  window.addEventListener("resize", () => { if (active) resize(); });

  function loop(ts) {
    if (!active) return;
    const rawDt = Math.min(0.05, Math.max(0.001, (ts - (lastTs || ts)) / 1000));
    lastTs = ts; time += rawDt;
    if (shakePow > 0) shakePow = Math.max(0, shakePow - rawDt * 40 * dp);
    if (hurtFlash > 0) hurtFlash = Math.max(0, hurtFlash - rawDt * 2.8);
    if (muzzleFlash > 0) muzzleFlash = Math.max(0, muzzleFlash - rawDt * 13);
    if (recoilKick > 0) recoilKick = Math.max(0, recoilKick - rawDt * 14);
    if (squadPulse > 0) squadPulse = Math.max(0, squadPulse - rawDt * 4.5);
    if (bannerTimer > 0) bannerTimer = Math.max(0, bannerTimer - rawDt);
    if (portalPulse > 0) portalPulse = Math.max(0, portalPulse - rawDt * 2.2);
    if (comboPop > 0) comboPop = Math.max(0, comboPop - rawDt * 6.5);

    const dt = hitstop > 0 ? ((hitstop = Math.max(0, hitstop - rawDt)), rawDt * 0.18) : rawDt;
    if (state === STATE_PLAY) updatePlay(dt);

    for (let i = sparks.length - 1; i >= 0; i--) {
      const s = sparks[i]; s.life -= rawDt;
      if (s.life <= 0) sparks.splice(i, 1); else { s.vy += 430 * dp * rawDt; s.x += s.vx * rawDt; s.y += s.vy * rawDt; }
    }
    for (let i = pops.length - 1; i >= 0; i--) {
      const f = pops[i]; f.life -= rawDt;
      if (f.life <= 0) pops.splice(i, 1); else { f.y += f.vy * rawDt; f.vy *= 0.94; }
    }
    for (let i = rings.length - 1; i >= 0; i--) {
      const r = rings[i]; r.life -= rawDt;
      if (r.life <= 0) rings.splice(i, 1);
    }
    for (let i = ragdolls.length - 1; i >= 0; i--) {
      const rd = ragdolls[i]; rd.life -= rawDt;
      if (rd.life <= 0) ragdolls.splice(i, 1);
      else { rd.vy += 620 * dp * rawDt; rd.x += rd.vx * rawDt; rd.y += rd.vy * rawDt; rd.rot += rd.vrot * rawDt; }
    }

    draw();
    raf = requestAnimationFrame(loop);
  }

  return {
    start() { active = true; resize(); prepareStage(true); lastTs = performance.now(); raf = requestAnimationFrame(loop); },
    stop() { active = false; cancelAnimationFrame(raf); },
    _demoSnapshot(mode) {
      if (mode === "horde") {
        prepareStage(false);
        squadCount = 34; peakSquad = 34; weaponType = WEAP_LASER; drones = 1; squadX = -0.18; targetSquadX = -0.18;
        combo = 46; maxCombo = 46; comboTimer = 2.2; comboPop = 0.7; fever = 82;
        gates = [
          { pairId: 9, kind: GATE_MUL, laneX: -0.5, z: 0.44, value: 2, charge: 18, stepHp: 40, flash: 0.35, kick: 0.2, consumed: false },
          { pairId: 9, kind: GATE_ADD, laneX: 0.5, z: 0.44, value: -6, charge: 10, stepHp: 24, flash: 0, kick: 0, consumed: false },
        ];
        barrels = [{ laneX: 0.48, z: 0.66, weaponType: WEAP_MISSILE, hp: 55, maxHp: 140, flash: 0, broken: false }];
        enemies = [];
        spawnEnemyHorde(0, 1.56, 52, 3, false);
        for (const e of enemies) e.z -= 0.42;
        for (let i = 0; i < 8; i++) updatePlay(0.042);
        showBanner("第三波 · 红潮狂涌总攻！", "#ff6b6b", 1.8);
        draw();
      } else if (mode === "boss") {
        prepareStage(false);
        squadCount = 64; peakSquad = 64; weaponType = WEAP_MINIGUN; drones = 2; squadX = -0.22; targetSquadX = -0.22;
        combo = 88; maxCombo = 88; comboTimer = 2.0; feverTimer = 3.2;
        gates = []; barrels = []; enemies = []; saws = [];
        spawnBoss();
        activeBoss.z = 0.56; activeBoss.hp = Math.round(activeBoss.maxHp * 0.58);
        for (const e of enemies) if (!e.boss) e.z -= 0.44;
        bossWarnLane = 0.35; bossWarnTimer = 0.5;
        for (let i = 0; i < 8; i++) updatePlay(0.04);
        showBanner("【超载割草】全军黄金穿透火力全开！", "#ffe066", 1.8);
        draw();
      }
    },
  };
})();
