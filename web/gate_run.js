// 跃门突击（兵团跃门）—— 1:1 对应安卓原生 GateView.java 的 2.5D 透视人群倍增射门爽游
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
  const WEAP_COLS = ["#56d4ff", "#ffb84d", "#ffe066", "#7cfff2", "#ff6a4d"];
  const GATE_ADD = 0, GATE_MUL = 1, GATE_RATE = 2;

  const PAPER_CARD = "#faf5eb", PAPER_WARM = "#ede3ce", PAPER = "#f2ece0";
  const INK = "#201b18", INK_SOFT = "#4a4038", INK_MUTED = "#70655b";
  const CINNABAR = "#c1352b", CINNABAR_DARK = "#8c2119", INDIGO = "#274c5e", OCHRE = "#d18f2a";

  const formOx = [], formOz = [];
  formOx[0] = 0; formOz[0] = 0;
  for (let i = 1; i < 48; i++) {
    const ang = i * 2.39996323, rad = Math.sqrt(i / 47);
    formOx[i] = Math.cos(ang) * rad * 0.24;
    formOz[i] = Math.sin(ang) * rad * 0.055;
  }
  const stars = Array.from({ length: 36 }, (_, i) => ({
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
  const startSquad = () => 1 + getUpg("squad") * 2;
  const dmgMul = () => 1 + getUpg("power") * 0.24;
  const rateMul = () => (1 + getUpg("rate") * 0.14) * bonusRateMul;

  let active = false, raf = 0, lastTs = 0, time = 0;
  let W = 390, H = 844, dpr = 1, dp = 1;
  let horizonY = 180, squadY = 740, nearHalfW = 175, farHalfW = 64;

  let state = STATE_READY, stage = 1, squadCount = 1, peakSquad = 1, weaponType = WEAP_RIFLE, drones = 0;
  let bonusRateMul = 1, squadX = 0, targetSquadX = 0, squadPulse = 0, hurtFlash = 0, muzzleFlash = 0;
  let fireAccum = 0, droneFireAccum = 0, scrollDist = 0, stageDuration = 34, stageElapsed = 0;
  let nextEventIdx = 0, nextPairId = 1, bossSpawned = false, activeBoss = null;
  let bossAttackCd = 2.2, bossWarnLane = 0, bossWarnTimer = 0;
  let runCoins = 0, runKills = 0, bannerText = "", bannerTimer = 0, bannerColor = "#f3c86a";
  let shakePow = 0, hitstop = 0;

  let gates = [], barrels = [], enemies = [], saws = [], bullets = [], bossOrbs = [], sparks = [], pops = [];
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
    horizonY = Math.max(topY + 94 * dp, H * 0.22);
    squadY = H - 92 * dp;
    nearHalfW = Math.min(W * 0.45, 240 * dp);
    farHalfW = nearHalfW * 0.365;

    const cw = Math.min(W - 30 * dp, 348 * dp), ch = 368 * dp;
    Object.assign(cardRect, { x: (W - cw) / 2, y: H * 0.54 - ch / 2, w: cw, h: ch });
    const ugGap = 8 * dp, ugW = (cw - 32 * dp - ugGap * 2) / 3;
    for (let i = 0; i < 3; i++) {
      Object.assign(upgRects[i], { x: cardRect.x + 16 * dp + i * (ugW + ugGap), y: cardRect.y + 148 * dp, w: ugW, h: 106 * dp });
    }
    const bw = (cw - 42 * dp) / 2;
    Object.assign(btnMain, { x: cardRect.x + 16 * dp, y: cardRect.y + cardRect.h - 58 * dp, w: bw, h: 42 * dp });
    Object.assign(btnSec, { x: btnMain.x + bw + 10 * dp, y: btnMain.y, w: bw, h: 42 * dp });
  }

  function perspScale(z) { const cz = Math.max(-0.08, Math.min(1.15, z)); return 1 / (1 + cz * 1.72); }
  function projY(z) { const d = perspScale(z), dFar = 1 / 2.72; return horizonY + (squadY - horizonY) * ((d - dFar) / (1 - dFar)); }
  function projHalfW(z) { const d = perspScale(z), dFar = 1 / 2.72; return farHalfW + (nearHalfW - farHalfW) * ((d - dFar) / (1 - dFar)); }
  function projX(lx, z) { return W / 2 + lx * projHalfW(z); }

  function showBanner(txt, col, dur) { bannerText = txt; bannerColor = col; bannerTimer = dur; }

  function spawnGatePair(z, includeMul, includeRate) {
    const pid = nextPairId++, leftRed = Math.random() < 0.5;
    const baseStep = (16 + stage * 7) * (1 + stageElapsed * 0.025);
    const L = { pairId: pid, laneX: -0.5, z, charge: 0, flash: 0, kick: 0, consumed: false };
    const R = { pairId: pid, laneX: 0.5, z, charge: 0, flash: 0, kick: 0, consumed: false };
    if (includeMul) {
      const m = leftRed ? L : R, a = leftRed ? R : L;
      m.kind = GATE_MUL; m.value = 1; m.stepHp = baseStep * 3.8;
      a.kind = GATE_ADD; a.value = -(4 + Math.floor(Math.random() * 5)); a.stepHp = baseStep * 0.72;
    } else if (includeRate) {
      const rt = leftRed ? R : L, a = leftRed ? L : R;
      rt.kind = GATE_RATE; rt.value = 25; rt.stepHp = baseStep * 1.4;
      a.kind = GATE_ADD; a.value = -(5 + Math.floor(Math.random() * 6)); a.stepHp = baseStep * 0.75;
    } else {
      const r = leftRed ? L : R, b = leftRed ? R : L;
      r.kind = GATE_ADD; r.value = -(5 + Math.floor(Math.random() * 6)); r.stepHp = baseStep * 0.65;
      b.kind = GATE_ADD; b.value = 2 + Math.floor(Math.random() * 4); b.stepHp = baseStep * 1.25;
    }
    gates.push(L, R);
  }

  function spawnBarrel(z, laneX, weaponType) {
    const hp = Math.round((85 + stage * 42) * (1 + stageElapsed * 0.04));
    barrels.push({ laneX, z, weaponType, hp, maxHp: hp, flash: 0, broken: false });
  }

  function spawnSaw(z, laneX) { saws.push({ laneX, z, radius: 0.25, angle: 0, hitCooldown: 0 }); }

  function spawnEnemyWave(centerLane, count, withBrute) {
    const cols = Math.min(5, Math.max(3, Math.floor(count / 3)));
    for (let i = 0; i < count; i++) {
      const col = i % cols, row = Math.floor(i / cols);
      const spread = cols <= 1 ? 0 : ((col / (cols - 1)) - 0.5) * 0.62;
      const hp = Math.round((26 + stage * 14) * (1 + stageElapsed * 0.03));
      enemies.push({
        laneX: Math.max(-0.82, Math.min(0.82, centerLane + spread + (Math.random() - 0.5) * 0.08)),
        z: 1.02 + row * 0.065 + Math.random() * 0.02,
        speed: 0.25 + Math.min(0.10, stage * 0.012),
        hp, maxHp: hp, brute: false, boss: false, flash: 0, wobble: Math.random() * 6, coinDrop: 2,
      });
    }
    if (withBrute) {
      const hp = Math.round((220 + stage * 110) * (1 + stageElapsed * 0.04));
      enemies.push({
        laneX: Math.max(-0.65, Math.min(0.65, centerLane)), z: 1.12, speed: 0.20,
        hp, maxHp: hp, brute: true, boss: false, flash: 0, wobble: 0, coinDrop: 14,
      });
    }
  }

  function spawnBoss() {
    bossSpawned = true;
    const hp = 2600 + stage * 1950 + (stage - 1) * (stage - 1) * 520;
    activeBoss = { laneX: 0, z: 0.96, speed: 0.034, hp, maxHp: hp, brute: false, boss: true, flash: 0, wobble: 0, coinDrop: 65 + stage * 25 };
    enemies.push(activeBoss);
    shakePow = 10 * dp;
    window.GameAudio?.bomb?.();
    showBanner("⚠ 巨型星甲领主降临！全军集火！", "#ff8a7a", 2.2);
  }

  function prepareStage(showReady) {
    stage = getStage();
    gates = []; barrels = []; enemies = []; saws = []; bullets = []; bossOrbs = []; sparks = []; pops = [];
    squadCount = startSquad(); peakSquad = squadCount;
    weaponType = WEAP_RIFLE; drones = 0; bonusRateMul = 1;
    squadX = 0; targetSquadX = 0; squadPulse = 0; hurtFlash = 0; muzzleFlash = 0;
    fireAccum = 0; droneFireAccum = 0; stageDuration = 34 + Math.min(12, (stage - 1) * 2.5);
    stageElapsed = 0; nextEventIdx = 0; bossSpawned = false; activeBoss = null;
    bossAttackCd = 2.2; bossWarnTimer = 0; runCoins = 0; runKills = 0; bannerText = ""; bannerTimer = 0;
    state = showReady ? STATE_READY : STATE_PLAY;
    spawnGatePair(0.76, false, false);
    spawnBarrel(0.56, 0.48, WEAP_SHOTGUN);
    if (!showReady) showBanner(`第 ${stage} 关 · 射击养门，壮大兵团！`, "#f3c86a", 1.8);
  }

  function spawnBurst(x, y, col, count) {
    for (let i = 0; i < count && sparks.length < 160; i++) {
      const ang = Math.random() * Math.PI * 2, sp = (60 + Math.random() * 190) * dp;
      const life = 0.25 + Math.random() * 0.26;
      sparks.push({ x, y, vx: Math.cos(ang) * sp, vy: Math.sin(ang) * sp - 40 * dp, size: (2.8 + Math.random() * 4.5) * dp, life, maxLife: life, col: i % 4 === 0 ? "#fff8e6" : col });
    }
  }
  function addPop(x, y, vy, size, life, text, col) { pops.push({ x, y, vy, size, life, maxLife: life, text, col }); }

  function updatePlay(dt) {
    const roadSpeed = bossSpawned ? 0.14 : 0.30;
    scrollDist += dt * roadSpeed;
    squadX += (targetSquadX - squadX) * Math.min(1, dt * 18);
    squadX = Math.max(-0.82, Math.min(0.82, squadX));

    if (!bossSpawned) {
      stageElapsed += dt;
      const frac = stageElapsed / stageDuration;
      const marks = [0.06, 0.14, 0.24, 0.34, 0.44, 0.54, 0.64, 0.74, 0.84, 0.92];
      while (nextEventIdx < marks.length && frac >= marks[nextEventIdx]) {
        const idx = nextEventIdx++;
        if (idx === 0) spawnEnemyWave(-0.46, 6 + stage, false);
        else if (idx === 1) spawnGatePair(1.02, true, false);
        else if (idx === 2) { spawnBarrel(1.02, -0.45, WEAP_MINIGUN); spawnEnemyWave(0.45, 8 + stage * 2, false); }
        else if (idx === 3) { spawnSaw(0.98, Math.random() < 0.5 ? -0.46 : 0.46); spawnGatePair(1.04, false, true); }
        else if (idx === 4) { spawnEnemyWave(0, 10 + stage * 2, true); spawnBarrel(0.98, Math.random() < 0.5 ? 0.5 : -0.5, 5); }
        else if (idx === 5) spawnGatePair(1.04, true, false);
        else if (idx === 6) { spawnBarrel(1.0, 0.44, WEAP_LASER); spawnEnemyWave(-0.42, 12 + stage * 2, true); }
        else if (idx === 7) { spawnSaw(0.96, 0); spawnGatePair(1.04, false, true); }
        else if (idx === 8) { spawnBarrel(1.02, -0.44, WEAP_MISSILE); spawnEnemyWave(0.38, 14 + stage * 3, true); }
        else if (idx === 9) spawnGatePair(1.04, true, false);
      }
      if (stageElapsed >= stageDuration) spawnBoss();
    } else if (activeBoss) {
      if (bossWarnTimer > 0) {
        bossWarnTimer -= dt;
        if (bossWarnTimer <= 0) bossOrbs.push({ laneX: bossWarnLane, z: activeBoss.z - 0.05, vz: 0.62, radius: 0.20, alive: true });
      } else {
        bossAttackCd -= dt;
        if (bossAttackCd <= 0) {
          bossAttackCd = Math.max(1.55, 2.65 - stage * 0.12);
          bossWarnLane = Math.max(-0.68, Math.min(0.68, squadX + (Math.random() - 0.5) * 0.28));
          bossWarnTimer = 0.85;
        }
      }
    }

    // Shooting
    const baseInt = [0.145, 0.25, 0.085, 0.19, 0.26][weaponType];
    const interval = baseInt / rateMul();
    fireAccum += dt;
    if (fireAccum >= interval) {
      fireAccum -= interval;
      muzzleFlash = 1;
      const streams = Math.min(7, 1 + Math.floor(Math.sqrt(squadCount * 0.85)));
      const totalPower = (12 + squadCount * 3.8) * dmgMul();
      const weapMul = weaponType === WEAP_MINIGUN ? 0.82 : (weaponType === WEAP_MISSILE ? 1.65 : (weaponType === WEAP_LASER ? 1.35 : 1));
      const perDmg = Math.max(4, Math.round((totalPower * weapMul) / streams));
      const span = Math.min(0.32, (streams - 1) * 0.055);
      for (let i = 0; i < streams; i++) {
        const off = streams === 1 ? 0 : (-span / 2 + span * (i / (streams - 1)));
        const bx = Math.max(-0.92, Math.min(0.92, squadX + off));
        const zStag = 0.03 + (i % 2) * 0.022 + Math.random() * 0.012;
        if (weaponType === WEAP_SHOTGUN) {
          for (let k = -1; k <= 1; k++) if (bullets.length < 140) bullets.push({ laneX: bx, z: zStag, vx: k * 0.26, vz: 1.45, dmg: Math.max(4, Math.floor(perDmg / 2)), weapon: weaponType, pierce: 1, alive: true });
        } else if (weaponType === WEAP_LASER) {
          if (bullets.length < 140) bullets.push({ laneX: bx, z: zStag, vx: 0, vz: 1.95 + (i % 3) * 0.10, dmg: perDmg, weapon: weaponType, pierce: 3, alive: true });
        } else if (weaponType === WEAP_MISSILE) {
          if (bullets.length < 140) bullets.push({ laneX: bx, z: zStag, vx: off * 0.35, vz: 1.25, dmg: perDmg, weapon: weaponType, pierce: 1, alive: true });
        } else if (weaponType === WEAP_MINIGUN) {
          if (bullets.length < 140) bullets.push({ laneX: bx, z: zStag, vx: (Math.random() - 0.5) * 0.08, vz: 1.75, dmg: perDmg, weapon: weaponType, pierce: 1, alive: true });
        } else {
          if (bullets.length < 140) bullets.push({ laneX: bx, z: zStag, vx: 0, vz: 1.60, dmg: perDmg, weapon: weaponType, pierce: 1, alive: true });
        }
      }
    }
    if (drones > 0) {
      droneFireAccum += dt;
      if (droneFireAccum >= 0.22 / rateMul()) {
        droneFireAccum = 0;
        const dmg = Math.round(14 * dmgMul() * (1 + Math.min(4, squadCount * 0.03)));
        for (let d = 0; d < drones; d++) {
          bullets.push({ laneX: squadX + (d === 0 ? -0.34 : 0.34), z: 0.04, vx: 0, vz: 1.55, dmg, weapon: WEAP_LASER, pierce: 1, alive: true });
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
          if (e.z >= b.z && e.z < 1.05) {
            const d = (e.z - b.z) + Math.abs(e.laneX - b.laneX) * 0.8;
            if (d < bestD) { bestD = d; best = e; }
          }
        }
        if (best) b.vx = Math.max(-1.1, Math.min(1.1, b.vx + Math.sign(best.laneX - b.laneX) * dt * 3.4));
      }
      const prevZ = b.z;
      b.laneX += b.vx * dt; b.z += b.vz * dt;
      if (b.z > 1.08 || Math.abs(b.laneX) > 1.15) { bullets.splice(i, 1); continue; }

      let used = false;
      for (const g of gates) {
        if (!g.consumed && prevZ <= g.z + 0.04 && b.z >= g.z - 0.04 && Math.abs(b.laneX - g.laneX) <= 0.48) {
          g.flash = 1; g.kick = 1; g.charge += b.dmg;
          const gx = projX(g.laneX, g.z), gy = projY(g.z) - 54 * dp * perspScale(g.z);
          if (g.charge >= g.stepHp) {
            g.charge -= g.stepHp;
            if (g.kind === GATE_ADD) {
              const before = g.value; g.value++;
              if (before <= 0 && g.value > 0) {
                spawnBurst(gx, gy, "#47c8ff", 14);
                addPop(gx, gy - 12 * dp, -50 * dp, 17 * dp, 0.8, "红翻蓝！", "#7ce8ff");
              } else spawnBurst(gx, gy, g.value > 0 ? "#56d4ff" : "#ffb84d", 3);
            } else if (g.kind === GATE_MUL && g.value < 3) {
              g.value++; spawnBurst(gx, gy, "#56d4ff", 12);
              addPop(gx, gy - 12 * dp, -50 * dp, 17 * dp, 0.8, `升级 ×${g.value}!`, "#ffe066");
            } else if (g.kind === GATE_RATE) {
              g.value = Math.min(80, g.value + 5); spawnBurst(gx, gy, "#5ce0a4", 3);
            }
          }
          used = true; break;
        }
      }
      if (used) { bullets.splice(i, 1); continue; }

      for (const br of barrels) {
        if (!br.broken && Math.abs(b.z - br.z) <= 0.06 && Math.abs(b.laneX - br.laneX) <= 0.22) {
          br.hp -= b.dmg; br.flash = 1;
          spawnBurst(projX(br.laneX, br.z), projY(br.z) - 14 * dp * perspScale(br.z), "#ffd36b", 3);
          if (br.hp <= 0) {
            br.broken = true; runCoins += 10; shakePow = Math.max(shakePow, 7 * dp); hitstop = 0.04;
            const bx = projX(br.laneX, br.z), by = projY(br.z) - 18 * dp * perspScale(br.z);
            spawnBurst(bx, by, "#ffd36b", 18);
            if (br.weaponType === 5) {
              drones = Math.min(2, drones + 1);
              showBanner(`解锁护卫无人机 ×${drones}！`, "#7ce8ff", 1.8);
              addPop(bx, by, -54 * dp, 20 * dp, 0.95, "+护卫无人机!", "#7ce8ff");
            } else {
              weaponType = br.weaponType;
              showBanner(`全队换装：${WEAP_NAMES[weaponType]}！`, WEAP_COLS[weaponType], 1.8);
              addPop(bx, by, -54 * dp, 21 * dp, 0.95, WEAP_NAMES[weaponType] + "!", WEAP_COLS[weaponType]);
            }
          }
          b.pierce--; if (b.pierce <= 0) { b.alive = false; break; }
        }
      }
      if (!b.alive) { bullets.splice(i, 1); continue; }

      for (let j = enemies.length - 1; j >= 0; j--) {
        const e = enemies[j];
        const hitW = e.boss ? 0.36 : (e.brute ? 0.20 : 0.14), hitZ = e.boss ? 0.09 : 0.055;
        if (Math.abs(b.z - e.z) <= hitZ && Math.abs(b.laneX - e.laneX) <= hitW) {
          e.hp -= b.dmg; e.flash = 1;
          const ex = projX(e.laneX, e.z), ey = projY(e.z) - 14 * dp * perspScale(e.z);
          spawnBurst(ex, ey, WEAP_COLS[b.weapon], b.weapon === WEAP_MISSILE ? 8 : 3);
          b.pierce--;
          if (e.hp <= 0) {
            enemies.splice(j, 1); runKills++; runCoins += e.coinDrop;
            if (e.boss) {
              activeBoss = null; spawnBurst(ex, ey, "#ffd36b", 36); spawnBurst(ex, ey, "#ff5a4d", 26);
              shakePow = 15 * dp; hitstop = 0.16;
              store.setInt("gate_coins", getCoins() + runCoins);
              store.setInt("gate_stage", Math.max(getStage(), stage + 1));
              state = STATE_WIN;
            } else spawnBurst(ex, ey, e.brute ? "#ff9a3c" : "#e5534b", e.brute ? 14 : 6);
          }
          if (b.pierce <= 0) { b.alive = false; break; }
        }
      }
      if (!b.alive) bullets.splice(i, 1);
    }

    // Gates advance & apply
    for (let i = gates.length - 1; i >= 0; i--) {
      const g = gates[i];
      g.flash = Math.max(0, g.flash - dt * 6); g.kick = Math.max(0, g.kick - dt * 6);
      g.z -= dt * roadSpeed;
      if (!g.consumed && g.z <= 0.03 && g.z >= -0.05 && Math.abs(squadX - g.laneX) <= 0.52) {
        for (const o of gates) if (o.pairId === g.pairId) o.consumed = true;
        const sx = projX(squadX, 0), sy = squadY - 38 * dp;
        if (g.kind === GATE_ADD) {
          squadCount = Math.max(0, Math.min(999, squadCount + g.value));
          if (g.value > 0) { squadPulse = 1; spawnBurst(sx, sy, "#56d4ff", 16); addPop(sx, sy - 16 * dp, -56 * dp, 24 * dp, 0.9, `+${g.value} 兵力!`, "#7ce8ff"); }
          else { hurtFlash = 0.85; shakePow = 7 * dp; addPop(sx, sy - 16 * dp, -46 * dp, 22 * dp, 0.9, `${g.value} 减员`, "#ff6b6b"); }
        } else if (g.kind === GATE_MUL) {
          const mul = Math.max(1, g.value); squadCount = Math.min(999, squadCount * mul);
          if (mul >= 2) { squadPulse = 1.2; shakePow = 6 * dp; spawnBurst(sx, sy, "#ffd36b", 22); addPop(sx, sy - 18 * dp, -60 * dp, 26 * dp, 1, `兵团 ×${mul}！`, "#ffe066"); }
        } else {
          bonusRateMul = Math.min(2.6, bonusRateMul + g.value / 100); squadPulse = 1;
          spawnBurst(sx, sy, "#5ce0a4", 16); addPop(sx, sy - 16 * dp, -56 * dp, 22 * dp, 0.9, `射速 +${g.value}%!`, "#7cf5c0");
        }
        if (squadCount > peakSquad) peakSquad = squadCount;
        if (squadCount <= 0) { store.setInt("gate_coins", getCoins() + Math.max(8, runCoins)); state = STATE_LOSE; }
      }
      if (g.consumed || g.z < -0.10) gates.splice(i, 1);
    }

    for (let i = barrels.length - 1; i >= 0; i--) {
      const b = barrels[i]; b.flash = Math.max(0, b.flash - dt * 7); b.z -= dt * roadSpeed * 0.88;
      if (b.broken || b.z < -0.08) barrels.splice(i, 1);
    }

    for (let i = saws.length - 1; i >= 0; i--) {
      const s = saws[i]; s.angle += dt * 7.5; s.hitCooldown = Math.max(0, s.hitCooldown - dt); s.z -= dt * roadSpeed;
      if (s.z <= 0.04 && s.z >= -0.04 && s.hitCooldown <= 0 && Math.abs(squadX - s.laneX) < s.radius + 0.16) {
        s.hitCooldown = 0.28;
        const loss = Math.max(1, Math.min(squadCount, Math.max(2, Math.floor(squadCount / 5))));
        squadCount -= loss; hurtFlash = 0.9; shakePow = 8 * dp;
        addPop(projX(s.laneX, 0.02), squadY - 26 * dp, -48 * dp, 20 * dp, 0.8, "-" + loss, "#ff6b6b");
        if (squadCount <= 0) { store.setInt("gate_coins", getCoins() + Math.max(8, runCoins)); state = STATE_LOSE; }
      }
      if (s.z < -0.10) saws.splice(i, 1);
    }

    for (let i = enemies.length - 1; i >= 0; i--) {
      const e = enemies[i]; e.flash = Math.max(0, e.flash - dt * 8); e.wobble += dt * 10;
      if (e.boss) {
        e.z = Math.max(0.08, e.z - dt * e.speed); e.laneX = Math.sin(time * 0.9) * 0.34;
        if (e.z <= 0.09) { squadCount = 0; store.setInt("gate_coins", getCoins() + Math.max(8, runCoins)); state = STATE_LOSE; }
      } else {
        e.z -= dt * e.speed;
        if (e.z < 0.34) e.laneX += Math.sign(squadX - e.laneX) * dt * 0.32;
        if (e.z <= 0.04 && Math.abs(e.laneX - squadX) < (e.brute ? 0.34 : 0.24)) {
          const loss = e.brute ? Math.max(3, Math.floor(squadCount / 4)) : 1;
          squadCount = Math.max(0, squadCount - loss); hurtFlash = 0.9; shakePow = 8 * dp;
          spawnBurst(projX(e.laneX, 0.02), projY(0.02), "#e04438", 10); enemies.splice(i, 1);
          if (squadCount <= 0) { store.setInt("gate_coins", getCoins() + Math.max(8, runCoins)); state = STATE_LOSE; }
          continue;
        }
        if (e.z < -0.08) enemies.splice(i, 1);
      }
    }

    for (let i = bossOrbs.length - 1; i >= 0; i--) {
      const o = bossOrbs[i]; o.z -= dt * o.vz;
      if (o.z <= 0.05 && o.z >= -0.04 && Math.abs(o.laneX - squadX) < o.radius + 0.15) {
        const loss = Math.max(2, Math.floor(squadCount / 5));
        squadCount = Math.max(0, squadCount - loss); hurtFlash = 0.9; shakePow = 8 * dp;
        spawnBurst(projX(o.laneX, 0.02), projY(0.02), "#ff4d5a", 14); bossOrbs.splice(i, 1);
        if (squadCount <= 0) { store.setInt("gate_coins", getCoins() + Math.max(8, runCoins)); state = STATE_LOSE; }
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

  function draw() {
    ctx.save(); ctx.scale(dpr, dpr);
    const sx = shakePow > 0.2 ? (Math.random() * 2 - 1) * shakePow : 0;
    const sy = shakePow > 0.2 ? (Math.random() * 2 - 1) * shakePow : 0;
    ctx.save(); ctx.translate(sx, sy);

    // Sky
    const grad = ctx.createLinearGradient(0, 0, 0, H);
    grad.addColorStop(0, "#0b1628"); grad.addColorStop(0.24, "#172d4a"); grad.addColorStop(0.56, "#1e3b59"); grad.addColorStop(1, "#102035");
    ctx.fillStyle = grad; ctx.fillRect(0, 0, W, H);

    // Astrolabe & stars
    ctx.strokeStyle = "rgba(231,198,125,0.16)"; ctx.lineWidth = 1.2 * dp;
    ctx.beginPath(); ctx.arc(W / 2, horizonY - 26 * dp, W * 0.30, 0, Math.PI * 2); ctx.stroke();
    ctx.beginPath(); ctx.arc(W / 2, horizonY - 26 * dp, W * 0.44, 0, Math.PI * 2); ctx.stroke();
    for (let i = 0; i < stars.length; i++) {
      const tw = 0.45 + 0.55 * Math.sin(time * 2.1 + i * 1.3);
      ctx.fillStyle = i % 3 === 0 ? `rgba(243,209,134,${0.7 * tw})` : `rgba(217,236,255,${0.7 * tw})`;
      ctx.beginPath(); ctx.arc(stars[i].x * W, stars[i].y * (horizonY + 18 * dp), stars[i].s * dp * 0.7, 0, Math.PI * 2); ctx.fill();
    }

    // Bridge
    const botY = H + 10 * dp, botHalf = projHalfW(-0.12), topHalf = farHalfW;
    ctx.fillStyle = "#1a283a";
    ctx.beginPath(); ctx.moveTo(W / 2 - topHalf - 7 * dp, horizonY); ctx.lineTo(W / 2 + topHalf + 7 * dp, horizonY);
    ctx.lineTo(W / 2 + botHalf + 18 * dp, botY); ctx.lineTo(W / 2 - botHalf - 18 * dp, botY); ctx.closePath(); ctx.fill();
    ctx.fillStyle = "#283c52";
    ctx.beginPath(); ctx.moveTo(W / 2 - topHalf, horizonY); ctx.lineTo(W / 2 + topHalf, horizonY);
    ctx.lineTo(W / 2 + botHalf, botY); ctx.lineTo(W / 2 - botHalf, botY); ctx.closePath(); ctx.fill();

    const phase = scrollDist % 0.14;
    ctx.fillStyle = "#314860";
    for (let i = 0; i < 11; i++) {
      const z1 = i * 0.10 - phase, z2 = z1 + 0.05;
      if (z2 < -0.08 || z1 > 1) continue;
      const cz1 = Math.max(-0.08, z1), cz2 = Math.min(1, z2);
      const y1 = projY(cz1), y2 = projY(cz2), hw1 = projHalfW(cz1), hw2 = projHalfW(cz2);
      ctx.beginPath(); ctx.moveTo(W / 2 - hw2, y2); ctx.lineTo(W / 2 + hw2, y2);
      ctx.lineTo(W / 2 + hw1, y1); ctx.lineTo(W / 2 - hw1, y1); ctx.closePath(); ctx.fill();
    }
    ctx.strokeStyle = "rgba(231,198,125,0.4)"; ctx.lineWidth = 2.2 * dp;
    for (let i = 0; i < 9; i++) {
      const z1 = i * 0.12 - (scrollDist % 0.12), z2 = z1 + 0.055;
      if (z2 < 0 || z1 > 0.98) continue;
      ctx.beginPath(); ctx.moveTo(W / 2, projY(Math.max(0, z1))); ctx.lineTo(W / 2, projY(Math.min(0.98, z2))); ctx.stroke();
    }
    ctx.strokeStyle = "#d19a3c"; ctx.lineWidth = 3.2 * dp;
    ctx.beginPath(); ctx.moveTo(W / 2 - topHalf, horizonY); ctx.lineTo(W / 2 - botHalf, botY); ctx.stroke();
    ctx.beginPath(); ctx.moveTo(W / 2 + topHalf, horizonY); ctx.lineTo(W / 2 + botHalf, botY); ctx.stroke();

    // Boss warning lane
    if (bossWarnTimer > 0 && activeBoss) {
      const pulse = 0.35 + 0.35 * Math.sin(time * 24);
      const zT = activeBoss.z - 0.04, zB = -0.04;
      ctx.fillStyle = `rgba(255,56,76,${0.42 * pulse})`;
      ctx.beginPath();
      ctx.moveTo(projX(bossWarnLane - 0.20, zT), projY(zT)); ctx.lineTo(projX(bossWarnLane + 0.20, zT), projY(zT));
      ctx.lineTo(projX(bossWarnLane + 0.20, zB), projY(zB)); ctx.lineTo(projX(bossWarnLane - 0.20, zB), projY(zB));
      ctx.closePath(); ctx.fill();
    }

    // Depth-sorted entities
    const q = [];
    for (const g of gates) if (!g.consumed && g.z <= 1.06) q.push({ z: g.z, t: 0, o: g });
    for (const b of barrels) if (!b.broken && b.z <= 1.06) q.push({ z: b.z, t: 1, o: b });
    for (const e of enemies) if (e.z <= 1.08) q.push({ z: e.z, t: 2, o: e });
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

    // Bullets
    for (const b of bullets) {
      const sc = perspScale(b.z), cx = projX(b.laneX, b.z), cy = projY(b.z) - 15 * dp * sc;
      if (b.weapon === WEAP_LASER) {
        const bw = Math.max(2.2, 4.2 * dp * sc), bh = Math.max(10, 26 * dp * sc);
        ctx.fillStyle = "rgba(124,255,242,0.6)"; rrect(cx - bw * 1.5, cy - bh, bw * 3, bh + 4 * dp * sc, bw); ctx.fill();
        ctx.fillStyle = "#fff"; rrect(cx - bw * 0.6, cy - bh, bw * 1.2, bh + 2 * dp * sc, bw); ctx.fill();
      } else {
        const bw = Math.max(2, 3.8 * dp * sc), bh = Math.max(6, 13 * dp * sc);
        ctx.fillStyle = WEAP_COLS[b.weapon]; rrect(cx - bw, cy - bh, bw * 2, bh * 1.3, bw); ctx.fill();
        ctx.fillStyle = "#fffcf0"; rrect(cx - bw * 0.5, cy - bh * 0.8, bw, bh * 0.8, bw * 0.5); ctx.fill();
      }
    }

    // Squad
    if (squadCount > 0) drawSquad();

    // Sparks & pops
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

    // Top HUD
    paperBtn(btnBack, "‹ 大厅", PAPER_CARD, INK, pressedCtrl === 0 ? 1 : 0, 12.5 * dp);
    const coinX = W - 14 * dp - 92 * dp;
    paperCard(coinX, btnBack.y, 92 * dp, btnBack.h, 11 * dp, "rgba(19,36,59,0.93)", "#e7c67d", 1.6 * dp, 0);
    ctx.fillStyle = "#ffe066"; ctx.font = `700 ${13 * dp}px serif`; ctx.textAlign = "center"; ctx.textBaseline = "middle";
    ctx.fillText("◈ " + (getCoins() + (state === STATE_PLAY ? runCoins : 0)), coinX + 46 * dp, btnBack.y + btnBack.h / 2);

    const midL = btnBack.x + btnBack.w + 10 * dp, midR = coinX - 10 * dp, midW = Math.max(70 * dp, midR - midL);
    const prog = bossSpawned ? 1 : Math.min(1, stageElapsed / stageDuration);
    ctx.fillStyle = "#e7c67d"; ctx.font = `700 ${11 * dp}px "Microsoft YaHei",sans-serif`;
    ctx.fillText(`第 ${stage} 关 · ${WEAP_NAMES[weaponType]}`, (midL + midR) / 2, btnBack.y + 10 * dp);
    const barY = btnBack.y + btnBack.h - 9 * dp;
    ctx.fillStyle = "rgba(10,19,34,0.7)"; rrect(midL, barY, midW, 7 * dp, 3.5 * dp); ctx.fill();
    ctx.fillStyle = bossSpawned ? "#ff4a52" : "#56d4ff"; rrect(midL, barY, midW * prog, 7 * dp, 3.5 * dp); ctx.fill();

    if (bannerTimer > 0 && bannerText && state === STATE_PLAY) {
      const a = Math.min(1, bannerTimer * 2.2), bw = Math.min(W - 40 * dp, 300 * dp);
      ctx.globalAlpha = a;
      paperCard((W - bw) / 2, horizonY - 54 * dp, bw, 34 * dp, 17 * dp, "rgba(14,27,46,0.88)", bannerColor, 1.8 * dp, 0);
      ctx.fillStyle = bannerColor; ctx.font = `700 ${13.5 * dp}px "SimSun","Songti SC",serif`;
      ctx.fillText(bannerText, W / 2, horizonY - 37 * dp);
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
    const sc = perspScale(b.z), cx = projX(b.laneX, b.z), cy = projY(b.z), sz = 66 * dp * sc;
    ctx.fillStyle = "rgba(6,12,22,0.4)"; ctx.beginPath(); ctx.ellipse(cx, cy + sz * 0.03, sz * 0.4, sz * 0.11, 0, 0, Math.PI * 2); ctx.fill();
    const glow = b.weaponType === 5 ? "#7ce8ff" : WEAP_COLS[b.weaponType];
    ctx.globalAlpha = 0.26; ctx.fillStyle = glow; ctx.beginPath(); ctx.arc(cx, cy - sz * 0.46, sz * 0.46, 0, Math.PI * 2); ctx.fill(); ctx.globalAlpha = 1;
    const x = cx - sz * 0.5, y = cy - sz * 0.94;
    if (sprites.barrel && sprites.barrel.complete) {
      ctx.save();
      if (b.flash > 0.12) ctx.filter = "brightness(2.2)";
      ctx.drawImage(sprites.barrel, x, y, sz, sz);
      ctx.restore();
    }
    ctx.fillStyle = glow; ctx.font = `700 ${Math.max(9.5, 12 * dp * sc)}px "Microsoft YaHei",sans-serif`; ctx.textAlign = "center";
    ctx.fillText(b.weaponType === 5 ? "无人机" : WEAP_NAMES[b.weaponType], cx, y - 10 * dp * sc);
    const bw = sz * 0.88, bh = Math.max(3.5, 5.5 * dp * sc), r = Math.max(0, b.hp / Math.max(1, b.maxHp));
    ctx.fillStyle = "rgba(10,19,34,0.75)"; rrect(cx - bw / 2, y - bh - 1 * dp * sc, bw, bh, bh / 2); ctx.fill();
    ctx.fillStyle = "#ffd36b"; rrect(cx - bw / 2, y - bh - 1 * dp * sc, bw * r, bh, bh / 2); ctx.fill();
  }

  function drawSaw(s) {
    const sc = perspScale(s.z), cx = projX(s.laneX, s.z), cy = projY(s.z), rad = projHalfW(s.z) * s.radius * 1.12;
    ctx.fillStyle = "rgba(5,10,20,0.46)"; ctx.beginPath(); ctx.ellipse(cx, cy - rad * 0.14, rad * 1.05, rad * 0.36, 0, 0, Math.PI * 2); ctx.fill();
    ctx.save(); ctx.translate(cx, cy - rad * 0.16); ctx.scale(1, 0.56); ctx.rotate(s.angle);
    if (sprites.saw && sprites.saw.complete) ctx.drawImage(sprites.saw, -rad, -rad, rad * 2, rad * 2);
    ctx.restore();
  }

  function drawEnemy(e) {
    const sc = perspScale(e.z), cx = projX(e.laneX, e.z), cy = projY(e.z);
    if (e.boss) {
      const sz = 198 * dp * sc, bob = Math.sin(time * 5.2) * 4.5 * dp * sc;
      ctx.fillStyle = "rgba(5,10,20,0.46)"; ctx.beginPath(); ctx.ellipse(cx, cy + sz * 0.03, sz * 0.44, sz * 0.11, 0, 0, Math.PI * 2); ctx.fill();
      ctx.globalAlpha = 0.28; ctx.fillStyle = "#ff4252"; ctx.beginPath(); ctx.arc(cx, cy - sz * 0.52 + bob, sz * 0.36, 0, Math.PI * 2); ctx.fill(); ctx.globalAlpha = 1;
      const bx = cx - sz * 0.5, by = cy - sz * 0.94 + bob;
      if (sprites.boss && sprites.boss.complete) {
        ctx.save();
        if (e.flash > 0.12) ctx.filter = "brightness(2.0)";
        ctx.drawImage(sprites.boss, bx, by, sz, sz);
        ctx.restore();
      }
      const hpW = sz * 0.82, hpH = Math.max(7, 10.5 * dp * sc), hpY = by - hpH - 6 * dp * sc;
      ctx.fillStyle = "rgba(10,18,32,0.82)"; rrect(cx - hpW / 2, hpY, hpW, hpH, hpH / 2); ctx.fill();
      ctx.fillStyle = "#ff424e"; rrect(cx - hpW / 2, hpY, hpW * Math.max(0, e.hp / e.maxHp), hpH, hpH / 2); ctx.fill();
      ctx.strokeStyle = "#e7c67d"; ctx.lineWidth = 1.2 * dp; rrect(cx - hpW / 2, hpY, hpW, hpH, hpH / 2); ctx.stroke();
      ctx.fillStyle = "#ffe7a0"; ctx.font = `700 ${Math.max(10.5, 13 * dp * sc)}px serif`; ctx.textAlign = "center";
      ctx.fillText("星甲领主  " + Math.max(0, e.hp), cx, hpY - 7 * dp * sc);
      return;
    }
    const sz = (e.brute ? 82 : 54) * dp * sc, bob = Math.abs(Math.sin(e.wobble)) * 3.8 * dp * sc;
    ctx.fillStyle = "rgba(6,12,22,0.4)"; ctx.beginPath(); ctx.ellipse(cx, cy + sz * 0.02, sz * 0.36, sz * 0.10, 0, 0, Math.PI * 2); ctx.fill();
    const img = e.brute ? sprites.brute : sprites.grunt;
    const x = cx - sz * 0.5, y = cy - sz * 0.94 - bob;
    if (img && img.complete) {
      ctx.save();
      if (e.flash > 0.12) ctx.filter = "brightness(2.1)";
      ctx.drawImage(img, x, y, sz, sz);
      ctx.restore();
    }
    if (e.brute || e.hp < e.maxHp) {
      const bw = sz * 0.72, bh = Math.max(2.8, 4.5 * dp * sc), by = y - bh - 2 * dp * sc;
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
    const vis = Math.min(48, squadCount), sb = 1 + Math.min(0.45, squadCount * 0.005);
    for (let i = vis - 1; i >= 0; i--) {
      const lx = Math.max(-0.9, Math.min(0.9, squadX + formOx[i] * sb)), z = formOz[i];
      const sc = perspScale(z), cx = projX(lx, z), cy = projY(z), sz = 48 * dp * sc;
      const bob = Math.abs(Math.sin(time * 12 + i * 0.9)) * 3.0 * dp * sc;
      ctx.fillStyle = "rgba(6,12,22,0.4)"; ctx.beginPath(); ctx.ellipse(cx, cy + sz * 0.02, sz * 0.34, sz * 0.10, 0, 0, Math.PI * 2); ctx.fill();
      const x = cx - sz * 0.5, y = cy - sz * 0.92 - bob;
      if (sprites.trooper && sprites.trooper.complete) ctx.drawImage(sprites.trooper, x, y, sz, sz);
      if (i < 5 && muzzleFlash > 0.35 && state === STATE_PLAY) {
        ctx.fillStyle = WEAP_COLS[weaponType]; ctx.beginPath(); ctx.arc(cx + sz * 0.18, y + sz * 0.06, sz * 0.12, 0, Math.PI * 2); ctx.fill();
      }
    }
    for (let d = 0; d < drones; d++) {
      const dx = projX(Math.max(-0.92, Math.min(0.92, squadX + (d === 0 ? -0.36 : 0.36))), 0.05);
      const dy = projY(0.05) - 42 * dp + Math.sin(time * 6 + d * 2) * 4.5 * dp, dsz = 46 * dp;
      ctx.fillStyle = "rgba(124,232,255,0.26)"; ctx.beginPath(); ctx.arc(dx, dy, dsz * 0.36, 0, Math.PI * 2); ctx.fill();
      if (sprites.drone && sprites.drone.complete) ctx.drawImage(sprites.drone, dx - dsz * 0.5, dy - dsz * 0.5, dsz, dsz);
    }
    const bx = projX(squadX, 0), by = squadY + 42 * dp, bs = 1 + squadPulse * 0.22;
    ctx.save(); ctx.translate(bx, by); ctx.scale(bs, bs);
    paperCard(-34 * dp, -13 * dp, 68 * dp, 26 * dp, 13 * dp, "rgba(16,36,60,0.94)", "#e7c67d", 2 * dp, 0);
    ctx.fillStyle = "#fff8e6"; ctx.font = `700 ${15 * dp}px serif`; ctx.textAlign = "center"; ctx.textBaseline = "middle";
    ctx.fillText("×" + squadCount, 0, 1);
    ctx.restore();
  }

  function drawOverlay() {
    ctx.fillStyle = "rgba(8,16,28,0.42)"; ctx.fillRect(0, 0, W, H);
    paperCard(cardRect.x, cardRect.y, cardRect.w, cardRect.h, 20 * dp, PAPER_CARD, INK, 2.6 * dp, 6 * dp);
    const title = state === STATE_READY ? `兵团跃门 · 第 ${stage} 关` : (state === STATE_WIN ? `第 ${stage} 关凯旋！` : "防线失守");
    const sub = state === STATE_READY ? "左右滑操控方阵 · 射红门翻蓝 · 爆桶换神装" : (state === STATE_WIN ? `峰值兵力 ×${peakSquad} · 击破 ${runKills} 敌 · 获金币 +${runCoins}` : `峰值兵力 ×${peakSquad} · 获战利品金币 +${Math.max(8, runCoins)}`);
    const primary = state === STATE_READY ? "开始突击" : (state === STATE_WIN ? "下一关" : "再战本关");

    ctx.fillStyle = state === STATE_WIN ? CINNABAR : INK;
    ctx.font = `700 ${21 * dp}px "SimSun","Songti SC",serif`; ctx.textAlign = "center"; ctx.textBaseline = "middle";
    ctx.fillText(title, cardRect.x + cardRect.w / 2, cardRect.y + 38 * dp);
    ctx.fillStyle = INK_SOFT; ctx.font = `700 ${12 * dp}px "Microsoft YaHei",sans-serif`;
    ctx.fillText(sub, cardRect.x + cardRect.w / 2, cardRect.y + 68 * dp);

    paperCard(cardRect.x + 20 * dp, cardRect.y + 92 * dp, cardRect.w - 40 * dp, 36 * dp, 10 * dp, PAPER_WARM, "rgba(32,27,24,0.25)", 1.2 * dp, 0);
    ctx.fillStyle = CINNABAR_DARK; ctx.font = `700 ${13.5 * dp}px serif`;
    ctx.fillText(`军需金币 ◈ ${getCoins()}　·　初始兵力 ×${startSquad()}`, cardRect.x + cardRect.w / 2, cardRect.y + 110 * dp);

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
    if (shakePow > 0) shakePow = Math.max(0, shakePow - rawDt * 38 * dp);
    if (hurtFlash > 0) hurtFlash = Math.max(0, hurtFlash - rawDt * 2.8);
    if (muzzleFlash > 0) muzzleFlash = Math.max(0, muzzleFlash - rawDt * 12);
    if (squadPulse > 0) squadPulse = Math.max(0, squadPulse - rawDt * 4.5);
    if (bannerTimer > 0) bannerTimer = Math.max(0, bannerTimer - rawDt);
    const dt = hitstop > 0 ? ((hitstop = Math.max(0, hitstop - rawDt)), rawDt * 0.18) : rawDt;
    if (state === STATE_PLAY) updatePlay(dt); else scrollDist += rawDt * 0.22;
    for (let i = sparks.length - 1; i >= 0; i--) { const s = sparks[i]; s.life -= rawDt; if (s.life <= 0) sparks.splice(i, 1); else { s.vy += 420 * dp * rawDt; s.x += s.vx * rawDt; s.y += s.vy * rawDt; } }
    for (let i = pops.length - 1; i >= 0; i--) { const f = pops[i]; f.life -= rawDt; if (f.life <= 0) pops.splice(i, 1); else { f.y += f.vy * rawDt; f.vy *= 0.94; } }
    draw();
    raf = requestAnimationFrame(loop);
  }

  return {
    start() { active = true; resize(); prepareStage(true); lastTs = performance.now(); raf = requestAnimationFrame(loop); },
    stop() { active = false; cancelAnimationFrame(raf); },
    // 供本地验收截图脚本触发指定精彩瞬间（不影响正常游玩）
    _demoSnapshot(mode) {
      if (mode === "combat") {
        prepareStage(false);
        squadCount = 26; peakSquad = 26; weaponType = WEAP_SHOTGUN; drones = 1; squadX = -0.35; targetSquadX = -0.35;
        gates = [
          { pairId: 9, kind: GATE_ADD, laneX: -0.5, z: 0.42, value: 14, charge: 12, stepHp: 22, flash: 0.4, kick: 0.3, consumed: false },
          { pairId: 9, kind: GATE_ADD, laneX: 0.5, z: 0.42, value: -6, charge: 8, stepHp: 22, flash: 0, kick: 0, consumed: false },
        ];
        barrels = [{ laneX: 0.46, z: 0.68, weaponType: WEAP_LASER, hp: 52, maxHp: 120, flash: 0, broken: false }];
        enemies = [];
        spawnEnemyWave(-0.35, 10, true);
        for (const e of enemies) e.z -= 0.22;
        saws = [{ laneX: 0.48, z: 0.26, radius: 0.24, angle: 0.8, hitCooldown: 0 }];
        for (let i = 0; i < 6; i++) updatePlay(0.045);
        showBanner("全队换装：重型散弹！", WEAP_COLS[WEAP_SHOTGUN], 1.5);
        draw();
      } else if (mode === "boss") {
        prepareStage(false);
        squadCount = 68; peakSquad = 68; weaponType = WEAP_LASER; drones = 2; squadX = -0.32; targetSquadX = -0.32;
        gates = []; barrels = []; enemies = []; saws = [];
        spawnBoss();
        activeBoss.z = 0.56; activeBoss.hp = Math.round(activeBoss.maxHp * 0.62);
        bossWarnLane = 0.35; bossWarnTimer = 0.5;
        for (let i = 0; i < 8; i++) updatePlay(0.04);
        showBanner("⚠ 巨型星甲领主降临！全军集火！", "#ff8a7a", 1.8);
        draw();
      }
    },
  };
})();
