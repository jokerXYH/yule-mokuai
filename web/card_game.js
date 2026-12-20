// 星海四舰 —— 复古星图策略卡牌网页引擎（高清微缩动态飞船骨骼 + 物理受击/闪避/解体 + 23卡蚀刻徽纹 + 22类多阶段特殊技能演出）
window.CardGameModule = (() => {
  const { SUITS, ROLES, GENERALS, SHIP_RIGS, buildDeck } = window.CardData;
  const rankLbl = (r) => (r === 1 ? "A" : r === 11 ? "J" : r === 12 ? "Q" : r === 13 ? "K" : String(r));
  const isRed = (c) => !SUITS[c.suit].black;

  const IVORY = "#f5efe2", IVORY_DIM = "#d8cfbd", BRASS = "#d49a38", BRASS_SOFT = "#e7c67d";
  const CYAN = "#56b0cc", EMERALD = "#4aad82", CORAL = "#cf4e3d", AMBER = "#e0873b";
  const W = 1280, H = 720;

  let canvas, ctx, raf = 0, lastT = 0, onModal = () => {}, onStats = () => {};
  // 离屏小画布用于精准给飞船精灵叠白炽/钴青色调而不污染背景
  const tintCanvas = document.createElement("canvas");
  tintCanvas.width = 256; tintCanvas.height = 256;
  const tintCtx = tintCanvas.getContext("2d");

  const spaceImg = new Image(); spaceImg.src = "assets/tex_deep_space.png";
  const shipImgs = {};
  ["cruiser","striker","recon","carrier","blade","interceptor","tender","corona","medic","dread"].forEach((k) => {
    const im = new Image();
    im.src = `assets/ship_${k}.png`;
    shipImgs[k] = im;
  });

  const stars = Array.from({ length: 64 }, (_, i) => ({
    x: Math.random(), y: Math.random(), r: 0.9 + Math.random() * 1.9,
    ph: Math.random() * 6.28, sp: 0.9 + Math.random() * 2.1,
    cross: i % 11 === 0,
    col: i % 5 === 0 ? "#f2cf94" : (i % 3 === 0 ? "#bddaf0" : "#f4eee0")
  }));

  const specialFx = window.CardSpecialFx ? window.CardSpecialFx.create() : null;
  let pixiVfx = null, lastShakeX = 0, lastShakeY = 0;

  let players = [], drawPile = [], discardPile = [], logs = [];
  let turnSeat = 0, round = 1, phase = "PLAY", gameOver = false, winnerText = "";
  let resp = null, queue = [], fxQueue = [], showcase = null;
  let selected = null, skillMode = false, showLog = false, showRules = false, fast = false;
  let inspectSeat = -1;
  let rigs = [], ambSmokes = [];
  const speeds = [1, 1.5, 2, 3];
  let speedIndex = 0, stalled = 0, pressed = null, downAt = 0, hover = -1, convert = false, hint = "", hintUntil = 0;
  let aiTimer = 0.72, fxBeat = 0, hitstop = 0, shake = 0, time = 0, downY = 0;

  // 紧凑舰桥铭牌 + 4 个独立开阔太空停泊航位（大尺寸动态飞船主角！）
  const seats = [
    { x: 18, y: 506, w: 266, h: 190 },   // 0: 己方左下
    { x: 1094, y: 158, w: 168, h: 202 }, // 1: 右侧敌舰
    { x: 456, y: 16, w: 368, h: 92 },    // 2: 顶部敌舰
    { x: 18, y: 158, w: 168, h: 202 },   // 3: 左侧敌舰
  ];
  const shipAnchors = [
    { x: 230, y: 432, sz: 112, baseAng: -0.42 },      // 0: 悬浮于己方铭牌上方偏右，朝东北
    { x: 1018, y: 260, sz: 104, baseAng: Math.PI },   // 1: 悬浮于右侧铭牌左侧，朝左
    { x: 640, y: 162, sz: 98, baseAng: Math.PI / 2 }, // 2: 悬浮于顶部铭牌正下方，朝下
    { x: 262, y: 260, sz: 104, baseAng: 0 },          // 3: 悬浮于左侧铭牌右侧，朝右
  ];

  const btnSkill = { x: 18, y: 458, w: 136, h: 38 };
  const btnPlay = { x: 1122, y: 544, w: 136, h: 60 };
  const btnConvert = { ...btnPlay, y: 472 };
  const canConvert = c => c && players[0].gen.id === "chifeng" && isRed(c) && !["sha","dodge"].includes(c.def.id);
  const btnEnd = { x: 1122, y: 618, w: 136, h: 62 };
  const btnLog = { x: 22, y: 18, w: 82, h: 38 };
  const btnRules = { x: 112, y: 18, w: 82, h: 38 };
  const btnSpeed = { x: 1176, y: 18, w: 82, h: 38 };
  let handSlots = [];

  function initRigs() {
    rigs = shipAnchors.map((a) => ({
      baseAngle: a.baseAng, curAngle: a.baseAng, targetAngle: a.baseAng, aimHold: 0,
      ox: 0, oy: 0, vx: 0, vy: 0,
      tilt: 0, tiltVel: 0, hitFlash: 0, fireGlow: 0,
      smokeTimer: 0.25, destroyStage: 0, destroyT: 0,
      ghosts: []
    }));
  }

  function lerpAngle(a, b, t) {
    let diff = b - a;
    while (diff > Math.PI) diff -= Math.PI * 2;
    while (diff < -Math.PI) diff += Math.PI * 2;
    return a + diff * t;
  }

  // 实体飞船实时坐标（含巡航悬浮与击退/后坐/闪避物理偏移）
  function shipPos(s) {
    if (s < 0 || s >= 4) return [W / 2, H * 0.45];
    const a = shipAnchors[s], r = rigs[s];
    const hx = Math.cos(time * 1.45 + s * 2.1) * 2.6;
    const hy = Math.sin(time * 2.15 + s * 1.7) * 5.0;
    return [a.x + hx + (r?.ox || 0), a.y + hy + (r?.oy || 0)];
  }

  const scenter = (s) => shipPos(s);
  const inRect = (r, x, y) => x >= r.x && x <= r.x + r.w && y >= r.y && y <= r.y + r.h;
  const hitSeatOrShip = (s, x, y) => {
    if (inRect(seats[s], x, y)) return true;
    const [sx, sy] = shipPos(s);
    return Math.hypot(x - sx, y - sy) <= shipAnchors[s].sz * 0.56;
  };
  const trace = [], discards = new Set();
  function record(action) {
    trace.push({ round, turnSeat, phase, pending: queue.length, action });
    if (trace.length > 48) trace.shift();
  }
  const logMsg = (m) => { record(m); logs.push(m); if (logs.length > 10) logs.shift(); };
  const tag = (s) => (players[s].human ? "你·" : "") + players[s].gen.name;
  const pushFx = (type, from, to, card, label, col, extra) => fxQueue.push({ type, from, to, card, label, col, extra });
  const isWaitingResp = () => ["NEED_DODGE", "NEED_SHA", "NEED_PEACH", "NEED_NULLIFY"].includes(phase);

  // 响应 Codex 特殊特效引擎传来的动态飞船物理冲量
  function applyShipImpulse(seat, imp) {
    if (seat < 0 || seat >= 4 || !rigs[seat] || !imp) return;
    const r = rigs[seat], [cx, cy] = shipPos(seat);
    if (imp.aimTo) {
      r.targetAngle = Math.atan2(imp.aimTo[1] - cy, imp.aimTo[0] - cx);
      r.aimHold = Math.max(r.aimHold, fast ? 0.52 : 0.85);
    }
    if (imp.recoil) {
      r.vx += imp.recoil[0] * 18;
      r.vy += imp.recoil[1] * 18;
      r.fireGlow = 1;
    }
    if (imp.knockback) {
      r.vx += imp.knockback[0] * 26;
      r.vy += imp.knockback[1] * 26;
      players[seat].shake = 1;
      players[seat].flash = 1;
    }
    if (imp.tilt) r.tiltVel += imp.tilt * 26;
    if (imp.hitFlash) r.hitFlash = Math.max(r.hitFlash, imp.hitFlash);
    if (imp.dodgeDir) {
      const sideAng = r.curAngle + (Math.PI / 2) * imp.dodgeDir;
      for (let i = 0; i < 3; i++) {
        r.ghosts.push({ x: cx + Math.cos(sideAng) * i * 7, y: cy + Math.sin(sideAng) * i * 7, ang: r.curAngle, a: 0.62 - i * 0.16 });
      }
      r.vx += Math.cos(sideAng) * 320;
      r.vy += Math.sin(sideAng) * 320;
      players[seat].dodge = 1;
    }
    if (imp.smokeBurst) {
      const cnt = Math.min(10, Math.max(2, Math.round(imp.smokeBurst / 3)));
      for (let i = 0; i < cnt; i++) {
        const a = Math.random() * Math.PI * 2, sp = 24 + Math.random() * 68;
        ambSmokes.push({ x: cx + (Math.random() - 0.5) * 20, y: cy + (Math.random() - 0.5) * 20, vx: Math.cos(a) * sp, vy: Math.sin(a) * sp - 12, r: 8 + Math.random() * 10, life: 0.65, max: 0.65, col: "#7c726c", spark: false });
      }
    }
    if (imp.destroyStage) {
      r.destroyStage = Math.max(r.destroyStage, imp.destroyStage);
      if (imp.destroyStage >= 1) r.tiltVel += (imp.destroyStage % 2 ? 1 : -1) * 14;
    }
  }

  function playFx(ev) {
    const [fx, fy] = scenter(ev.from), [tx, ty] = scenter(ev.to);
    const who = ev.from >= 0 ? players[ev.from].gen.name : "牌堆";
    const tgt = ev.to >= 0 ? players[ev.to].gen.name : "";

    if (ev.card && ev.type !== "FLY") {
      const capTxt = ev.type === "TETHER" && ev.to < 0
        ? `${ev.label || "拆毁"} · ${who}【${ev.card.def.name}】`
        : ev.type === "TETHER" && tgt
        ? `${tgt} 掠夺 ${who} ·【${ev.card.def.name}】`
        : !tgt || ev.from === ev.to ? `${who} ·【${ev.card.def.name}】` : `${who} → ${tgt} ·【${ev.card.def.name}】`;
      showcase = {
        card: ev.card, x0: fx, y0: fy, t: 0, dur: fast ? 0.52 : 0.84, col: ev.col || BRASS,
        caption: capTxt
      };
    }

    if (ev.type === "HEAL" && ev.to >= 0) players[ev.to].heal = 1;
    if (ev.type === "SHIELD" && ev.to >= 0) players[ev.to].shield = 1;
    if (ev.type === "HURT" && ev.to >= 0) { players[ev.to].shake = 1; players[ev.to].flash = 1; }

    if (specialFx) {
      const beat = specialFx.trigger(ev, {
        scenter,
        seatRect: (i) => seats[i],
        players,
        W, H,
        fast,
        audio: window.GameAudio,
        onShake: (n) => { shake = Math.max(shake, n); },
        onHitstop: (sec) => { hitstop = Math.max(hitstop, sec); },
        onShipImpulse: applyShipImpulse,
      });
      fxBeat = beat > 0 ? beat : (fast ? 0.16 : 0.28);
    } else {
      fxBeat = fast ? 0.16 : 0.28;
    }
    pixiVfx?.trigger(ev, { scenter, players, W, H, fast });
  }

  // ---------------- 规则逻辑（与原生安卓 CardEngine.java 1:1 同步） ----------------
  let safetyTicks = 0;
  const f32 = Math.fround;
  function observe(a, t, delta) {
    if (a < 0 || t < 0 || a === t || players[a].role === "LORD") return;
    let s = 0;
    if (players[t].role === "LORD") s = delta;
    else {
      const avg = players.reduce((acc, p) => acc + p.guess[t], 0) / 4;
      if (Math.abs(avg) > f32(0.35)) s = f32(delta * Math.sign(avg) * f32(0.55));
    }
    if (s) players.forEach((p) => { p.guess[a] = Math.max(-2.5, Math.min(2.5, f32(p.guess[a] + s))); });
  }
  function hostil(me, t) {
    if (me.seat === t.seat || !t.alive) return -999;
    const g = me.guess[t.seat], low = f32(t.hp <= 1 ? 0.9 : t.hp === 2 ? 0.35 : 0);
    if (me.role === "LORD") {
      if (players.filter(p => p.alive).length === 2) return 4;
      return g < f32(-0.2) ? f32(f32(2 - g) + low) : g > f32(0.5) ? -0.1 : 0.4 + (t.hand.length > me.hand.length ? 0.3 : 0);
    }
    if (me.role === "LOYAL") return t.role === "LORD" ? -10 : g < f32(-0.2) ? 2.1 - g + low : 0.8 + low * 0.5;
    if (me.role === "REBEL") return t.role === "LORD" ? f32(f32(3.2) + f32(low * f32(1.4))) : g > f32(0.4) ? f32(f32(1.5 + g) + low) : g < f32(-0.4) ? -1.6 : -0.2;
    const alive = players.filter((p) => p.alive).length;
    if (alive <= 2) return t.role === "LORD" ? 4 + low : 2;
    if (t.role === "LORD") return t.hp >= 4 && t.hp > me.hp + 1 && alive === 3 ? 1.2 : -2.6;
    const strength = f32(f32(t.hp * f32(0.4)) + f32(t.hand.length * f32(0.32)));
    const threat = f32(strength + f32(eqList(t).length * f32(0.35)));
    return f32(f32(1 + threat) + f32(low * f32(1.9)));
  }

  function shuffle(list) {
    for (let i = list.length - 1; i > 0; i--) {
      const j = Math.floor(Math.random() * (i + 1));
      [list[i], list[j]] = [list[j], list[i]];
    }
    return list;
  }

  function worst(p) {
    const many = p.hand.filter(c => c.def.id === "sha").length >= 3;
    const score = c => c.def.ai + (c.def.id === "peach" && p.hp < p.maxHp ? 50 :
      c.def.id === "dodge" && p.hp <= 2 ? 35 : c.def.id === "nullify" ? 15 :
      c.def.id === "sha" && many ? -18 : 0);
    return p.hand.reduce((a, b) => score(a) <= score(b) ? a : b);
  }

  function dist(a, b) {
    const ring = players.filter((p) => p.alive).map((p) => p.seat);
    const fi = ring.indexOf(a), ti = ring.indexOf(b);
    if (fi < 0 || ti < 0) return 9;
    let d = Math.min(Math.abs(fi - ti), ring.length - Math.abs(fi - ti));
    if (players[b].eq.hp) d++;
    if (players[a].eq.hm) d--;
    return Math.max(1, d);
  }
  const rangeOf = (p) => (p.eq.w ? Math.max(1, p.eq.w.def.range) : 1);
  const canSha = (me, t) => players[t].alive && t !== me.seat && me.shaUsed < ((me.eq.w?.def.id === "crossbow" ? 99 : me.gen.id === "chifeng" ? 2 : 1) + me.extraSha) && dist(me.seat, t) <= rangeOf(me);
  const asSha = (me, c) => c.def.id === "sha" || (me.gen.id === "chifeng" && isRed(c)) || (me.gen.id === "baisun" && c.def.id === "dodge");
  const asDodge = (me, c) => c.def.id === "dodge" || (me.gen.id === "baisun" && c.def.id === "sha");
  const asPeach = (me, c, dying) => c.def.id === "peach" || (dying && c.def.id === "wine" && me.seat === resp?.dying) || (dying && me.gen.id === "suwen" && isRed(c));
  const asNullify = (c) => c.def.id === "nullify";
  const needsTarget = (c) => ["sha","dismantle","snatch","duel","indulge","fire","swap_hand"].includes(c.def.id) || (players[turnSeat]?.human && !["peach","wine","draw2","garden","barbarian","arrows","nullify","scan"].includes(c.def.id) && c.def.kind !== "EQUIP" && asSha(players[turnSeat], c));
  const validTgt = (me, c, ts) => {
    const t = players[ts]; if (!t?.alive || ts === me.seat) return false;
    const id = c.def.id;
    if (id === "sha" || (!["dismantle","snatch","duel","indulge","fire","swap_hand","peach"].includes(id) && asSha(me, c))) return canSha(me, ts);
    if (id === "dismantle") return t.hand.length + eqList(t).length + t.judges.length > 0;
    if (id === "snatch") return dist(me.seat, ts) <= 1 && t.hand.length + eqList(t).length > 0;
    if (id === "duel") return true;
    if (id === "indulge") return !t.judges.length;
    if (id === "fire") return true;
    if (id === "swap_hand") return t.hand.length > 0 && me.hand.length >= 2;
    return false;
  };
  const eqList = (p) => [p.eq.w, p.eq.a, p.eq.hp, p.eq.hm].filter(Boolean);
  const removeEq = (p, c) => { for (const k of ["w","a","hp","hm"]) if (p.eq[k] === c) { p.eq[k] = null; return; } };
  const discard = (p, c) => { p.hand = p.hand.filter((x) => x !== c); removeEq(p, c); discardPile.push(c); };
  function drawOne() {
    if (!drawPile.length) {
      if (!discardPile.length) return null;
      drawPile = shuffle(discardPile); discardPile = [];
      pushFx("STAMP", -1, -1, null, "牌堆重洗", BRASS);
    }
    return drawPile.pop();
  }
  function drawCards(s, n, fx = true) {
    for (let i = 0; i < n; i++) {
      const c = drawOne(); if (!c) break;
      players[s].hand.push(c);
      if (fx) pushFx("FLY", -1, s, c, "", IVORY);
    }
  }
  function steal(actor, victim) {
    const pool = [...victim.hand, ...eqList(victim)];
    if (!pool.length) return;
    const c = pool[Math.floor(Math.random() * pool.length)];
    victim.hand = victim.hand.filter((x) => x !== c); removeEq(victim, c);
    actor.hand.push(c);
    pushFx("TETHER", victim.seat, actor.seat, c, "掠夺", CYAN);
    observe(actor.seat, victim.seat, -1);
  }
  const say = (p, t) => { p.bubble = t; p.bTimer = 1.9; };

  function checkOver(forceDraw = false) {
    if (gameOver) return true;
    const lord = players.find((p) => p.role === "LORD");
    const rebels = players.filter((p) => p.alive && p.role === "REBEL").length;
    const spies = players.filter((p) => p.alive && p.role === "SPY").length;
    let winRole = null;
    if (!lord?.alive) { winRole = (rebels === 0 && spies === 1) ? "SPY" : "REBEL"; winnerText = winRole === "SPY" ? "独行客胜 · 独揽星门" : "叛军胜 · 夺舰改航"; }
    else if (rebels === 0 && spies === 0) { winRole = "LORD"; winnerText = "旗舰胜 · 航道平定"; }
    if (forceDraw || safetyTicks > 3500) { winRole = "Draw"; winnerText = "能源耗尽 · 和局返航"; }
    if (winRole) {
      gameOver = true; phase = "OVER"; players.forEach((p) => p.revealed = true);
      localStorage.setItem("ym_card_games", String(Number(localStorage.getItem("ym_card_games") || 0) + 1)); onStats();
      const me = players[0], win = me.role === winRole;
      setTimeout(() => {
        if (!gameOver) return;
        if (win) GameAudio.win(); else GameAudio.invalid();
        onModal({ seal: "终", title: winnerText, body: `你的身份：${ROLES[me.role].label}（${me.gen.name} · ${me.gen.ship}）\n${players.map(p => `${p.gen.name}(${ROLES[p.role].seal})`).join("  ")}`, actions: [["再来一航", startNew], ["返回大厅", () => window.AppNav.home()]] });
      }, 1150);
      return true;
    }
    return false;
  }

  function applyDamage(src, ts, dmg, card) {
    const t = players[ts]; if (!t.alive) return;
    if (round >= 11) dmg++;
    t.hp -= dmg; say(t, t.gen.qHurt);
    pushFx("HURT", src, ts, card, `-${dmg}`, CORAL);
    logMsg(`${tag(ts)} 受 ${dmg} 伤（余 ${Math.max(0, t.hp)} 耐久）`);
    if (t.hp > 0) {
      if (t.gen.id === "linzhou") drawCards(ts, t.hp <= 2 ? 2 : 1);
      else if (t.gen.id === "shenmo" && src >= 0 && players[src].alive) steal(t, players[src]);
    }
    resolveDying(src, ts);
  }

  function resolveDying(src, ts) {
    const t = players[ts];
    while (t.hp <= 0 && t.alive) {
      if (!t.human) {
        const selfP = t.hand.find((c) => c.def.id === "peach" || c.def.id === "wine" || (t.gen.id === "suwen" && isRed(c)));
        if (selfP) { discard(t, selfP); t.hp++; pushFx("HEAL", ts, ts, selfP, "紧急修复"); continue; }
      }
      let saved = false;
      for (let k = 1; k < 4; k++) {
        const ps = players[(ts + k) % 4];
        if (!ps.alive || ps.human || ps.seat === ts) continue;
        if (ps.role === "SPY") {
          if (t.role !== "LORD" || players.filter(p => p.alive).length < 3) continue;
        } else if (hostil(ps, t) >= f32(-1.2) || Math.random() >= f32(ps.gen.aiPeach)) continue;
        const p = ps.hand.find((c) => c.def.id === "peach" || (ps.gen.id === "suwen" && isRed(c)));
        if (p) { discard(ps, p); t.hp++; pushFx("HEAL", ps.seat, ts, p, "抢修成功"); observe(ps.seat, ts, 2); saved = true; break; }
      }
      if (saved) continue;
      const hu = players[0];
      if (hu.human && hu.alive && hu.hand.some((c) => c.def.id === "peach" || (hu.seat === ts && c.def.id === "wine") || (hu.gen.id === "suwen" && isRed(c))) && phase !== "NEED_PEACH") {
        phase = "NEED_PEACH"; resp = { seat: 0, dying: ts, src, need: 1, prompt: `${tag(ts)} 濒毁，是否出【修复】相救？`, ok: () => { t.hp++; pushFx("HEAL", 0, ts, null, "抢修成功"); observe(0, ts, 2); resolveDying(src, ts); }, fail: () => kill(src, ts) };
        return;
      }
      kill(src, ts); return;
    }
  }

  function kill(k, v) {
    const vp = players[v]; if (!vp.alive) return;
    vp.alive = false; vp.revealed = true;
    pushFx("DEATH", k, v, null, `坠毁 · ${ROLES[vp.role].label}`, CORAL);
    logMsg(`${tag(v)} 坠毁（${ROLES[vp.role].label}）`);
    [...vp.hand, ...eqList(vp)].forEach((c) => discard(vp, c));
    discardPile.push(...vp.judges.splice(0));
    if (checkOver()) return;
    if (k >= 0 && players[k].alive && vp.role === "REBEL") drawCards(k, 3);
  }

  function aiNullifyNeg(t, trick) {
    for (const p of players) {
      if (!p.alive || p.human) continue;
      const nu = p.hand.find((c) => c.def.id === "nullify");
      if (p === t && p.hp > 1 && p.hand.some(c =>
        (["arrows","fire"].includes(trick.def.id) && c.def.id === "dodge") ||
        (trick.def.id === "barbarian" && c.def.id === "sha"))) continue;
      if (nu && (p.seat === t.seat || (hostil(p, t) < -1 && (t.hp <= 2 || t.role === "LORD")))) {
        discard(p, nu); observe(p.seat, t.seat, 1);
        pushFx("NULLIFY", p.seat, t.seat, nu, "反制截断", CYAN, { targetCard: trick });
        logMsg(`${tag(p.seat)} 反制【${trick.def.name}】`);
        return true;
      }
    }
    return false;
  }

  function aiNullifyPos(actor, trick) {
    for (const p of players) {
      if (!p.alive || p.human || p.seat === actor.seat) continue;
      const nu = p.hand.find((c) => c.def.id === "nullify");
      if (nu && hostil(p, actor) > f32(2.2) && Math.random() < f32(p.gen.aiNullify)) {
        discard(p, nu); observe(p.seat, actor.seat, -1);
        pushFx("NULLIFY", p.seat, actor.seat, nu, "反制截断", CYAN, { targetCard: trick });
        logMsg(`${tag(p.seat)} 反制【${trick.def.name}】`);
        return true;
      }
    }
    return false;
  }

  function resolveNegNullify(actor, target, trick, onProceed, onBlocked) {
    if (aiNullifyNeg(target, trick)) { onBlocked?.(); return; }
    if (players[0].human && players[0].alive && !actor.human && players[0].hand.some(asNullify)) {
      phase = "NEED_NULLIFY";
      resp = {
        seat: 0, src: actor.seat, need: 1, card: trick,
        prompt: `${tag(actor.seat)} → ${tag(target.seat)}【${trick.def.name}】是否反制？`,
        ok: () => { observe(0, target.seat, 1); onBlocked?.(); },
        fail: () => onProceed?.()
      };
      return;
    }
    onProceed?.();
  }

  function askDodge(t, src, need, card, ok, fail) {
    if (t.human) {
      const n = t.hand.filter(c => asDodge(t, c)).length;
      if (n < need) { logMsg(`护盾不足（${n}/${need}），未消耗护盾`); fail(); return; }
      phase = "NEED_DODGE"; resp = { seat: 0, src, need, prompt: need > 1 ? `铁岳重炮：需 ${need} 张护盾 · 可用 ${n}` : "来袭警报：请打出【护盾】抵消", ok, fail }; return;
    }
    const used = [];
    for (let i = 0; i < need; i++) { const d = t.hand.find(c => c.def.id === "dodge" && !used.includes(c)) || t.hand.find(c => asDodge(t, c) && !used.includes(c)); if (!d) break; used.push(d); }
    if (used.length === need) { used.forEach((d) => discard(t, d)); pushFx("DODGE", src, t.seat, used[0], "护盾抵消", CYAN, { attacker: src }); if (t.gen.id === "baisun") drawCards(t.seat, 1); ok?.(); }
    else { for (const c of used) t.hand.push(t.hand.splice(t.hand.indexOf(c), 1)[0]); fail?.(); }
  }
  function askSha(t, src, need, card, ok, fail) {
    if (t.human && t.hand.some((c) => asSha(t, c))) {
      phase = "NEED_SHA"; resp = { seat: 0, src, need, prompt: need > 1 ? `请出 ${need} 张【主炮】` : "请打出【主炮】响应", ok, fail }; return;
    }
    const used = [];
    for (let i = 0; i < need; i++) { const d = t.hand.find(c => c.def.id === "sha" && !used.includes(c)) || t.hand.find(c => asSha(t, c) && !used.includes(c)); if (!d) break; used.push(d); }
    if (used.length === need) { used.forEach((d) => discard(t, d)); pushFx("LASER", t.seat, src, used[0], "主炮反击", CORAL); ok?.(); }
    else fail?.();
  }
  function restore() {
    if (gameOver || isWaitingResp() || phase === "DISCARD") return;
    if (queue.length) { phase = "RESOLVING"; return; }
    if (!players[turnSeat].alive) { endTurn(); return; }
    phase = players[turnSeat].human ? "PLAY" : "AI";
  }

  function respond(success) {
    const next = success ? resp.ok : resp.fail;
    record(success ? "respond" : "pass");
    resp = selected = null;
    phase = "RESOLVING";
    next?.();
    if (!checkOver() && phase === "RESOLVING") restore();
  }

  function useSha(me, ts, card) {
    const t = players[ts]; discard(me, card); me.shaUsed++;
    const dmg = me.drunk ? 2 : 1; me.drunk = false;
    const heavyTie = me.gen.id === "tieyue" && me.shaUsed === 1;
    observe(me.seat, ts, -1); say(me, me.gen.qPlay);
    const bType = dmg > 1 ? "OVERLOAD_BEAM" : heavyTie ? "HEAVY_BEAM" : "LASER";
    pushFx(bType, me.seat, ts, card, dmg > 1 ? "蓄能主炮" : heavyTie ? "重炮破甲" : "主炮", dmg > 1 ? BRASS : heavyTie ? AMBER : CORAL);
    logMsg(`${tag(me.seat)} 向 ${tag(ts)} 发射【${card.def.name}】`);
    const ign = me.eq.w?.def.id === "qingfeng" || heavyTie;
    if (!ign && t.eq.a?.def.id === "renwang" && !isRed(card)) { pushFx("SHIELD", me.seat, ts, t.eq.a, "玄钢抵消", CYAN, { attacker: me.seat }); restore(me); return; }
    let need = heavyTie ? 2 : 1;
    if (!ign && t.eq.a?.def.id === "bagua") {
      const j = drawOne(); if (j) { discardPile.push(j); if (isRed(j)) { need--; pushFx("SHIELD", me.seat, ts, j, "光镜反弹", CYAN, { attacker: me.seat }); } }
    }
    if (need <= 0) { restore(me); return; }
    askDodge(t, me.seat, need, card, () => restore(me), () => {
      if (me.gen.id === "chifeng") drawCards(me.seat, 1);
      else if (heavyTie) drawCards(me.seat, 1);
      applyDamage(me.seat, ts, dmg, card);
      function disarm() {
        if (!t.alive || !t.hand.length) return;
        const drop = t.hand[Math.floor(Math.random() * t.hand.length)];
        discard(t, drop);
        pushFx("TETHER", ts, -1, drop, "电磁震落", CYAN, { mode: "iceblade" });
        logMsg(`${tag(me.seat)} 电磁炮震落 ${tag(ts)} 1 牌`);
      }
      if (!gameOver && t.alive && me.eq.w?.def.id === "iceblade") {
        if (phase === "NEED_PEACH") queue.unshift(() => { disarm(); restore(); });
        else disarm();
      }
      restore(me);
    });
  }

  function useTrick(me, ts, card) {
    const t = players[ts], id = card.def.id; discard(me, card);
    observe(me.seat, ts, -1);
    resolveNegNullify(me, t, card, () => {
      if (!t.alive || gameOver) { restore(me); return; }
      if (id === "dismantle") {
        const pool = [...t.hand, ...eqList(t)];
        if (t.judges.length) { discardPile.push(t.judges.pop()); pushFx("TETHER", ts, -1, card, "解除禁航", "#52657c", { mode: "dismantle" }); }
        else if (pool.length) { const rm = pool[Math.floor(Math.random() * pool.length)]; discard(t, rm); pushFx("TETHER", ts, -1, rm, "拆毁", "#52657c", { mode: "dismantle" }); }
        logMsg(`${tag(me.seat)} 拆毁 ${tag(ts)} 1 张牌`); restore(me);
      } else if (id === "snatch") { steal(me, t); logMsg(`${tag(me.seat)} 掠夺 ${tag(ts)} 1 张牌`); restore(me); }
      else if (id === "indulge") { discardPile.splice(discardPile.indexOf(card), 1); t.judges.push(card); pushFx("LOCK", me.seat, ts, card, "禁航锁定", BRASS); restore(me); }
      else if (id === "swap_hand") {
        if (me.hand.length && t.hand.length) {
          const a = me.hand.splice(Math.floor(Math.random() * me.hand.length), 1)[0];
          const b = t.hand.splice(Math.floor(Math.random() * t.hand.length), 1)[0];
          me.hand.push(b); t.hand.push(a); pushFx("SWAP", me.seat, ts, card, "互换手牌", CYAN, { otherCard: b });
          logMsg(`${tag(me.seat)} 与 ${tag(ts)} 互换 1 张手牌`);
        }
        restore(me);
      } else if (id === "duel") {
        pushFx("DUEL", me.seat, ts, card, "对射交火", CORAL);
        function exchange(source, target) {
          askSha(target, source.seat, 1, card, () => exchange(target, source), () => {
            applyDamage(source.seat, target.seat, 1, card);
            restore();
          });
        }
        exchange(me, t);
      } else if (id === "fire") {
        pushFx("MISSILE", me.seat, ts, card, "追踪导弹", AMBER);
        logMsg(`${tag(me.seat)} 向 ${tag(ts)} 发射【追踪弹】`);
        if (t.eq.a?.def.id === "bagua") {
          const j = drawOne(); if (j) { discardPile.push(j); if (isRed(j)) { pushFx("SHIELD", me.seat, ts, j, "光镜反弹", CYAN, { attacker: me.seat }); restore(me); return; } }
        }
        askDodge(t, me.seat, 1, card, () => restore(me), () => { applyDamage(me.seat, ts, 1, card); restore(me); });
      } else restore(me);
    }, () => restore(me));
  }

  function useAoe(me, card) {
    phase = "RESOLVING";
    const isAr = card.def.id === "arrows"; discard(me, card);
    pushFx(isAr ? "METEOR" : "WAVE", me.seat, -1, card, isAr ? "流星雨来袭" : "敌群突袭", isAr ? AMBER : CORAL);
    logMsg(`${tag(me.seat)} 触发【${card.def.name}】`);
    for (let k = 1; k < 4; k++) {
      const ts = (me.seat + k) % 4;
      queue.push(() => {
        if (gameOver || !players[ts].alive) return;
        resolveNegNullify(me, players[ts], card, () => {
          if (gameOver || !players[ts].alive) return;
          if (isAr) askDodge(players[ts], me.seat, 1, card, null, () => applyDamage(me.seat, ts, 1, card));
          else askSha(players[ts], me.seat, 1, card, null, () => applyDamage(me.seat, ts, 1, card));
        }, () => {});
      });
    }
    queue.push(() => restore(me));
  }

  function beginTurn(seat) {
    if (checkOver()) return;
    while (!players[seat].alive) {
      seat = (seat + 1) % 4;
      if (players[seat].role === "LORD") round++;
      if (++safetyTicks > 3000) { checkOver(true); return; }
    }
    turnSeat = seat; const me = players[seat];
    me.shaUsed = 0; me.extraSha = 0; me.drunk = false; me.skillUsed = false;
    let skip = false;
    while (me.judges.length) {
      const j = me.judges.shift(), f = drawOne();
      if (f) {
        discardPile.push(f);
        const ok = f.suit === "H";
        pushFx("STAMP", seat, seat, f, ok ? "禁航解除" : "禁航锁定", ok ? EMERALD : CORAL);
        if (!ok) skip = true;
      }
      discardPile.push(j);
    }
    const dn = 2 + (round >= 9 ? 1 : 0);
    if (me.gen.id === "luyuan") {
      let st = 0;
      const preferred = players.filter(p => p.alive && p !== me).sort((a,b) => hostil(me,b) - hostil(me,a))[0].seat;
      for (let i = 0; i < 4 && !st; i++) {
        const p = players[(preferred + i) % 4];
        if (p.alive && p !== me && (p.hand.length + eqList(p).length) && (me.human || hostil(me, p) > f32(0.1))) { steal(me, p); st++; }
      }
      drawCards(seat, me.hp > 1 ? dn - st : dn);
    } else drawCards(seat, dn);
    if (skip) { endTurn(); return; }
    phase = me.human ? "PLAY" : "AI";
  }

  const discardCount = () => Math.max(0, players[0].hand.length - Math.max(0, players[0].hp));

  function endTurn() {
    const p = players[turnSeat];
    const lim = Math.max(0, p.hp);
    if (p.alive && p.human && p.hand.length > lim) {
      phase = "DISCARD"; discards.clear(); record("discard"); return;
    }
    while (p.hand.length > lim) discard(p, worst(p));
    if (p.alive && p.gen.id === "baisun" && p.hp <= 3 && p.hand.length <= 1) drawCards(p.seat, 1);
    if (checkOver()) return;
    const nxt = (turnSeat + 1) % 4; if (players[nxt].role === "LORD") round++;
    beginTurn(nxt);
  }

  const difficulties = ["休闲","标准","困难","专家"];
  const difficultyBtn = { x: 398, y: 392, w: 185, h: 44 };
  let difficulty = 1;
  function chooseMove(me) {
    let best = { score: 0 };
    function offer(score, card, seat = -1, cannon = false) {
      if (!difficulty) score += Math.floor(Math.random() * 55) - 27;
      if (score > best.score) best = { score, card, seat, cannon };
    }
    const shots = me.hand.filter(c => asSha(me, c)).length;
    const shields = me.hand.filter(c => asDodge(me, c)).length;
    const wine = me.hand.find(c => c.def.id === "wine");
    const bonus = round >= 11 ? 1 : 0;
    let blast = 0, healing = 0;
    for (const t of players) {
      if (!t.alive) continue;
      const h = hostil(me, t);
      const side = t === me || h < -1 ? -1 : h > 0.2 ? 1 : 0;
      if (t.hp < t.maxHp) healing -= side * (t.hp <= 1 ? 64 : 30);
      if (t === me) continue;
      const fatal = t.hp <= 1 + bonus;
      if (me.role === "SPY" && t.role === "LORD" && h < 0 && fatal) blast -= 300;
      else blast += side * (fatal ? 70 : 28) - (side === 0 ? 12 : 0);
      if (h <= 0.2) continue;
      let priority = Math.min(45, h * 9);
      if (difficulty >= 2) priority += !t.hand.length ? 14 : Math.min(10, eqList(t).length * 4);
      const pierce = me.eq.w?.def.id === "qingfeng" || (me.gen.id === "tieyue" && me.shaUsed === 0);
      for (const c of me.hand) {
        const id = c.def.id;
        if (asSha(me, c) && canSha(me, t.seat) && (pierce || t.eq.a?.def.id !== "renwang" || isRed(c))) {
          const boost = wine && wine !== c && !me.drunk && !fatal && (me.hp > 1 || t.hp <= 2 + bonus);
          const damage = 1 + bonus + (me.drunk || boost ? 1 : 0);
          let v = 32 + priority + (t.hp <= damage ? 80 : 0);
          if (id !== "sha") v -= 12;
          if (id === "peach" || (asDodge(me, c) && shields === 1)) v -= me.hp <= 2 ? 80 : 36;
          if (difficulty >= 2 && t.eq.a && !pierce) v -= 14;
          if (difficulty === 3 && t.hp > damage && shots >= 2 && t.hp <= damage + 1 + bonus &&
              (me.gen.id === "chifeng" || me.extraSha > 0 || me.eq.w?.def.id === "crossbow")) v += 24;
          offer(v, boost ? wine : c, t.seat, !boost);
        }
        if (!["dismantle","snatch","duel","indulge","fire","swap_hand"].includes(id) || !validTgt(me, c, t.seat)) continue;
        let v = priority + 25;
        switch (id) {
          case "fire": v += fatal ? 85 : 10; break;
          case "duel": v += (fatal ? 59 : 0) + (!shots && t.hand.length ? -68 : 5);
            if (difficulty === 3) v += Math.min(22, shots * 8 - t.hand.length * 3); break;
          case "dismantle": case "snatch":
            if (id === "dismantle" && t.judges.length) continue;
            v += t.eq.a && shots && canSha(me, t.seat) ? 60 : 10;
            if (id === "snatch") v += 7;
            break;
          case "indulge": v += Math.min(22, t.hand.length * 5); break;
          case "swap_hand": v -= me.hand.length <= 2 ? 36 : 15; break;
        }
        offer(v, c, t.seat);
      }
    }
    for (const c of me.hand) {
      switch (c.def.id) {
        case "peach": if (me.hp < me.maxHp) offer(me.hp <= 1 ? 144 : 57, c); break;
        case "draw2": offer(78, c); break;
        case "scan": offer(shots > 1 ? 82 : 46, c); break;
        case "garden": if (healing > 0) offer(healing, c); break;
        case "barbarian": case "arrows": if (blast > 0) offer(blast, c); break;
      }
      if (c.def.kind === "EQUIP" && !me.eq[{WEAPON:"w",ARMOR:"a",HORSE_PLUS:"hp",HORSE_MINUS:"hm"}[c.def.sub]]) {
        offer(c.def.sub === "WEAPON" && shots ? 87 : 62, c);
      }
    }
    return best;
  }

  function stepAi() {
    const me = players[turnSeat]; if (!me.alive) { endTurn(); return; }
    const move = chooseMove(me);
    if (move.score < 70 && !me.skillUsed) {
      if (me.gen.id === "jiangheng" && me.hand.length) {
        const n = me.hand.length > 2 ? 2 : 1;
        for (let i = 0; i < n; i++) discard(me, worst(me));
        drawCards(me.seat, n + (me.hp < me.maxHp ? 1 : 0)); me.skillUsed = true; say(me, me.gen.qPlay); pushFx("STAMP", me.seat, me.seat, null, "调仓换牌", BRASS); return;
      }
      if (me.gen.id === "zhouning" && me.hand.length && me.hp < me.maxHp) {
        const ally = players.filter((p) => p.alive && p.seat !== me.seat).sort((a, b) => hostil(me, a) - hostil(me, b))[0];
        if (ally && hostil(me, ally) < 0) {
          const give = worst(me); me.hand.splice(me.hand.indexOf(give), 1); ally.hand.push(give); me.hp++; drawCards(me.seat, me.hp <= 3 ? 2 : 1); me.skillUsed = true; say(me, me.gen.qPlay);
          pushFx("FLY", me.seat, ally.seat, give, "补给", EMERALD);
          pushFx("HEAL", me.seat, me.seat, null, "+1 耐久", EMERALD);
          return;
        }
      }
      if (me.gen.id === "suwen") {
        const red = me.hand.find((c) => isRed(c) && c.def.id !== "peach");
        const inj = me.hp < me.maxHp ? me : players.filter(p => p.alive && p.hp < p.maxHp && hostil(me,p) < 0).sort((a,b) => hostil(me,a) - hostil(me,b))[0];
        if (red && inj) { discard(me, red); inj.hp++; drawCards(me.seat, 1); me.skillUsed = true; say(me, me.gen.qPlay); pushFx("HEAL", me.seat, inj.seat, red, "救护 +1", EMERALD); return; }
      }
      if (me.gen.id === "xingzhuo" && me.hand.length >= 2) {
        const fuel = worst(me);
        const tgt = players.filter((p) => p.alive && p.seat !== me.seat && dist(me.seat, p.seat) <= 2).sort((a, b) => hostil(me, b) - hostil(me, a))[0];
        if (fuel.def.id !== "peach" && tgt && hostil(me, tgt) > f32(0.35)) { discard(me, fuel); me.skillUsed = true; say(me, me.gen.qPlay); pushFx("FIRE", me.seat, tgt.seat, fuel, "烈焰灼烧", AMBER); applyDamage(me.seat, tgt.seat, 1, null); return; }
      }
    }
    if (move.cannon) { useSha(me, move.seat, move.card); return; }
    if (move.seat >= 0) { useTrick(me, move.seat, move.card); return; }
    if (move.card && playCard(me, move.card)) return;
    endTurn();
  }

  function step() {
    if (gameOver || isWaitingResp() || phase === "DISCARD") return;
    stalled = 0; record("step");
    if (++safetyTicks <= 3500) {
      if (queue.length) queue.shift()();
      else if (players[turnSeat].human) restore();
      else stepAi();
    }
    checkOver();
  }

  function startNew() {
    safetyTicks = 0; discards.clear(); trace.length = 0; handSlots = []; pressed = null; hover = -1; convert = false; stalled = hintUntil = 0;
    drawPile = buildDeck(); discardPile = []; logs = [];
    specialFx?.clear(); pixiVfx?.clear(); ambSmokes = [];
    queue = []; fxQueue = []; showcase = null; resp = null;
    selected = null; skillMode = false; inspectSeat = -1; showRules = false; gameOver = false; round = 1; aiTimer = 0.72; fxBeat = 0;
    initRigs();
    const rList = shuffle(["LORD","REBEL","REBEL","SPY"]);
    const gList = shuffle([...GENERALS]);
    players = [0,1,2,3].map((i) => ({
      seat: i, human: i === 0, role: rList[i], gen: gList[i],
      hp: gList[i].hp + (rList[i] === "LORD" ? 1 : 0), maxHp: gList[i].hp + (rList[i] === "LORD" ? 1 : 0),
      alive: true, hand: [], eq: { w: null, a: null, hp: null, hm: null }, judges: [],
      shaUsed: 0, extraSha: 0, drunk: false, skillUsed: false, revealed: rList[i] === "LORD",
      guess: [0,0,0,0], bubble: "", bTimer: 0, shake: 0, flash: 0, heal: 0, shield: 0, dodge: 0
    }));
    for (let i = 0; i < 4; i++) drawCards(i, 4, false);
    const lord = players.find((p) => p.role === "LORD").seat;
    logMsg(`开航！旗舰为 ${tag(lord)}，星门争夺开始`);
    beginTurn(lord); GameAudio.card();
  }

  // ---------------- 绘制工具 ----------------
  function rr(x, y, w, h, r) {
    ctx.beginPath(); ctx.moveTo(x + r, y);
    ctx.arcTo(x + w, y, x + w, y + h, r); ctx.arcTo(x + w, y + h, x, y + h, r);
    ctx.arcTo(x, y + h, x, y, r); ctx.arcTo(x, y, x + w, y, r); ctx.closePath();
  }
  function cornerTicks(r, col, len = 9, lw = 1.8) {
    ctx.save(); ctx.strokeStyle = col; ctx.lineWidth = lw; ctx.lineCap = "square";
    const x1 = r.x + 6, y1 = r.y + 6, x2 = r.x + r.w - 6, y2 = r.y + r.h - 6;
    ctx.beginPath();
    ctx.moveTo(x1, y1 + len); ctx.lineTo(x1, y1); ctx.lineTo(x1 + len, y1);
    ctx.moveTo(x2 - len, y1); ctx.lineTo(x2, y1); ctx.lineTo(x2, y1 + len);
    ctx.moveTo(x1, y2 - len); ctx.lineTo(x1, y2); ctx.lineTo(x1 + len, y2);
    ctx.moveTo(x2 - len, y2); ctx.lineTo(x2, y2); ctx.lineTo(x2, y2 - len);
    ctx.stroke(); ctx.restore();
  }
  function seal(cx, cy, sz, txt, col, filled = true) {
    rr(cx - sz / 2, cy - sz / 2, sz, sz, sz * 0.18);
    if (filled) {
      ctx.fillStyle = col; ctx.fill();
      ctx.strokeStyle = "rgba(245,239,226,0.55)"; ctx.lineWidth = 1.4;
      rr(cx - sz * 0.38, cy - sz * 0.38, sz * 0.76, sz * 0.76, sz * 0.1); ctx.stroke();
      ctx.fillStyle = IVORY;
    } else {
      ctx.fillStyle = "rgba(15,24,39,0.92)"; ctx.fill();
      ctx.strokeStyle = col; ctx.lineWidth = 2.6; ctx.stroke();
      ctx.fillStyle = col;
    }
    ctx.textAlign = "center"; ctx.textBaseline = "middle";
    ctx.font = `bold ${txt.length === 1 ? sz * 0.56 : sz * 0.36}px "SimSun",serif`;
    ctx.fillText(txt, cx, cy + 1);
  }
  function drawDarkBtn(r, label, bg, fg = IVORY, active = false) {
    ctx.fillStyle = bg; rr(r.x, r.y, r.w, r.h, 10); ctx.fill();
    ctx.strokeStyle = active ? BRASS_SOFT : "rgba(212,154,56,0.72)"; ctx.lineWidth = active ? 2.4 : 1.7; ctx.stroke();
    ctx.fillStyle = fg; ctx.font = `bold 14.5px "Microsoft YaHei",sans-serif`;
    ctx.textAlign = "center"; ctx.textBaseline = "middle"; ctx.fillText(label, r.x + r.w / 2, r.y + r.h / 2 + 1);
  }

  // 离屏精准染色绘制飞船精灵（用于受击白炽闪帧与闪避钴青残影）
  function drawTintedShip(img, sz, col, alpha) {
    if (!img || !img.complete || !img.naturalWidth) return;
    tintCtx.clearRect(0, 0, 256, 256);
    tintCtx.globalCompositeOperation = "source-over";
    tintCtx.drawImage(img, 0, 0, 256, 256);
    tintCtx.globalCompositeOperation = "source-atop";
    tintCtx.fillStyle = col;
    tintCtx.fillRect(0, 0, 256, 256);
    tintCtx.globalCompositeOperation = "source-over";
    ctx.save();
    ctx.globalAlpha *= alpha;
    ctx.drawImage(tintCanvas, -sz / 2, -sz / 2, sz, sz);
    ctx.restore();
  }

  // 绘制实体大尺寸动态飞船模型（精准多喷口离子尾焰 + 装备力场 + 瞄准转向 + 受击白炽闪帧 + 闪避残影 + 坠毁解体）
  function drawDynamicShip(s) {
    const ps = players[s], r = rigs[s], a = shipAnchors[s];
    if (!ps.alive && (r.destroyStage === 0 || r.destroyT >= 1)) return;
    const img = shipImgs[ps.gen.shape];
    const [px, py] = shipPos(s);
    const sz = a.sz;
    const rigMeta = SHIP_RIGS?.[ps.gen.shape] || { thrusters: [[-0.42, -0.15, 1], [-0.42, 0.15, 1]], flame: CYAN };

    // 1. 闪避钴青残影
    r.ghosts.forEach((g) => {
      ctx.save(); ctx.translate(g.x, g.y); ctx.rotate(g.ang);
      drawTintedShip(img, sz, CYAN, g.a * 0.72);
      ctx.restore();
    });

    // 2. 可选目标动态星轨准星圈
    if (isTargetable(s)) {
      const pulse = 1 + 0.07 * Math.sin(time * 7);
      ctx.save(); ctx.translate(px, py);
      ctx.strokeStyle = hover === s ? CORAL : EMERALD; ctx.lineWidth = 2.4;
      ctx.setLineDash([10, 7]); ctx.lineDashOffset = -time * 38;
      ctx.beginPath(); ctx.arc(0, 0, sz * 0.56 * pulse, 0, Math.PI * 2); ctx.stroke();
      ctx.setLineDash([]);
      ctx.restore();
    }

    ctx.save();
    ctx.translate(px, py);
    ctx.rotate(r.curAngle + r.tilt * 0.28);
    const aliveAlpha = r.destroyStage >= 4 ? Math.max(0, 1 - r.destroyT) : 1;
    const sc = r.destroyStage >= 4 ? (1 - r.destroyT * 0.25) : 1;
    ctx.scale(sc, sc);
    ctx.globalAlpha = aliveAlpha;

    // 3. 精准多喷口动态离子尾焰
    if (ps.alive) {
      const flicker = ps.hp === 1 ? (0.35 + 0.65 * Math.random()) : (0.78 + 0.22 * Math.sin(time * 19 + s * 3));
      const lenMul = (ps.drunk ? 1.55 : 1.0) * flicker;
      const flameCol = ps.drunk ? BRASS_SOFT : rigMeta.flame;
      rigMeta.thrusters.forEach(([tx, ty, k]) => {
        const ex = tx * sz, ey = ty * sz;
        const flen = sz * 0.28 * k * lenMul;
        const fw = sz * 0.068 * k;
        const fg = ctx.createLinearGradient(ex, ey, ex - flen, ey);
        fg.addColorStop(0, "#fff8e8");
        fg.addColorStop(0.32, flameCol);
        fg.addColorStop(1, "rgba(0,0,0,0)");
        ctx.fillStyle = fg;
        ctx.beginPath(); ctx.moveTo(ex, ey - fw); ctx.lineTo(ex - flen, ey); ctx.lineTo(ex, ey + fw); ctx.closePath(); ctx.fill();
        ctx.fillStyle = "rgba(255,250,236,0.88)";
        ctx.beginPath(); ctx.moveTo(ex, ey - fw * 0.42); ctx.lineTo(ex - flen * 0.54, ey); ctx.lineTo(ex, ey + fw * 0.42); ctx.closePath(); ctx.fill();
      });
    }

    // 4. 柔和深空底影 + 256px 高清立体飞船模型图
    if (img && img.complete && img.naturalWidth) {
      ctx.save();
      ctx.shadowColor = "rgba(3,7,14,0.68)"; ctx.shadowBlur = 12; ctx.shadowOffsetY = 6;
      ctx.drawImage(img, -sz / 2, -sz / 2, sz, sz);
      ctx.restore();
      // 5. 受击白炽/朱砂闪白帧
      if (r.hitFlash > 0.04) {
        drawTintedShip(img, sz, r.hitFlash > 0.5 ? "#ffffff" : CORAL, r.hitFlash * 0.88);
      }
    }

    // 6. 动态实体装备挂载（护甲力场弧 / 引擎星轨翼流 / 蓄能金环）
    if (ps.alive) {
      if (ps.eq.a) {
        ctx.strokeStyle = ps.eq.a.def.id === "renwang" ? "rgba(148,176,204,0.62)" : "rgba(86,176,204,0.68)";
        ctx.lineWidth = 2.4;
        ctx.beginPath(); ctx.arc(0, 0, sz * 0.54, -1.05, 1.05); ctx.stroke();
      }
      if (ps.eq.hp || ps.eq.hm) {
        ctx.strokeStyle = "rgba(231,198,125,0.52)"; ctx.lineWidth = 1.6;
        ctx.beginPath();
        ctx.moveTo(-sz * 0.44, -sz * 0.34); ctx.lineTo(-sz * 0.72, -sz * 0.40);
        ctx.moveTo(-sz * 0.44, sz * 0.34); ctx.lineTo(-sz * 0.72, sz * 0.40);
        ctx.stroke();
      }
      if (ps.drunk) {
        const pGlow = 0.52 + 0.42 * Math.sin(time * 8.5);
        ctx.strokeStyle = `rgba(231,198,125,${pGlow})`; ctx.lineWidth = 2.4;
        ctx.setLineDash([8, 6]); ctx.lineDashOffset = -time * 42;
        ctx.beginPath(); ctx.arc(0, 0, sz * 0.53, 0, Math.PI * 2); ctx.stroke();
        ctx.setLineDash([]);
      }
      if (r.fireGlow > 0.05) {
        ctx.fillStyle = `rgba(255,232,175,${r.fireGlow * 0.82})`;
        ctx.beginPath(); ctx.arc(sz * 0.44, 0, 12 * r.fireGlow, 0, Math.PI * 2); ctx.fill();
      }
    }
    ctx.restore();

    // 7. 战舰实体上方对话气泡
    if (ps.bTimer > 0 && ps.alive) {
      const bx = px, by = py - sz * 0.56 - 14;
      ctx.save();
      ctx.font = `bold 12.5px "Microsoft YaHei",sans-serif`;
      const bw = ctx.measureText(ps.bubble).width + 22;
      ctx.fillStyle = "rgba(245,239,226,0.96)"; rr(bx - bw / 2, by - 13, bw, 26, 7); ctx.fill();
      ctx.strokeStyle = "#1c2638"; ctx.lineWidth = 1.4; ctx.stroke();
      ctx.fillStyle = "#182233"; ctx.textAlign = "center"; ctx.textBaseline = "middle";
      ctx.fillText(ps.bubble, bx, by + 1);
      ctx.restore();
    }
  }

  // 象牙手作指令牌（集成 Codex 23张铜版蚀刻星图徽纹 + 特殊牌边角饰件 + 4~6字精炼功能副标）
  function drawCard(r, c, hl, dimmed = false) {
    ctx.save();
    if (dimmed) ctx.globalAlpha = 0.44;
    ctx.fillStyle = "rgba(5,9,17,0.48)"; rr(r.x + 2, r.y + 6, r.w, r.h, 10); ctx.fill();
    ctx.fillStyle = IVORY; rr(r.x, r.y, r.w, r.h, 10); ctx.fill();
    ctx.strokeStyle = hl ? BRASS : "#222e40"; ctx.lineWidth = hl ? 3.2 : 1.9; ctx.stroke();

    // 顶部类别色条
    ctx.fillStyle = c.def.color;
    rr(r.x + 5, r.y + 5, r.w - 10, 5, 2.5); ctx.fill();

    // 内细框
    ctx.strokeStyle = c.def.color + "52"; ctx.lineWidth = 1.2;
    rr(r.x + 5, r.y + 13, r.w - 10, r.h - 18, 6); ctx.stroke();

    // 23 卡专属复古铜版蚀刻星图徽纹（背景层次柔和，不干扰文字阅读）
    if (window.CardArt && r.w >= 66) {
      ctx.save();
      ctx.globalAlpha *= 0.28;
      window.CardArt.drawCardEmblem(ctx, c.def.id, r.x + r.w / 2, r.y + r.h * 0.47, Math.min(r.w * 0.78, r.h * 0.56), c.def.color, time);
      ctx.restore();
      window.CardArt.drawCardFrameAccent(ctx, r, c, hl, time);
    }

    // 左上花色点数 & 右上极简类别字
    ctx.fillStyle = SUITS[c.suit].c; ctx.textAlign = "left"; ctx.textBaseline = "top";
    ctx.font = `bold 13.5px system-ui,sans-serif`;
    ctx.fillText(SUITS[c.suit].g + rankLbl(c.rank), r.x + 8, r.y + 16);
    const kindLbl = c.def.kind === "BASIC" ? "基" : c.def.kind === "TRICK" ? "术" : "装";
    ctx.fillStyle = "rgba(32,42,58,0.52)"; ctx.textAlign = "right";
    ctx.font = `bold 10.5px "Microsoft YaHei",sans-serif`;
    ctx.fillText(kindLbl, r.x + r.w - 8, r.y + 17);

    // 居中卡名（微暖白底晕保字迹绝对锐利）
    ctx.textAlign = "center"; ctx.textBaseline = "middle";
    const nm = c.def.name;
    const fsz = nm.length <= 2 ? 23 : nm.length === 3 ? 18 : 15;
    ctx.font = `bold ${fsz}px "SimSun",serif`;
    ctx.lineWidth = 3.2; ctx.strokeStyle = "rgba(245,239,226,0.88)";
    ctx.strokeText(nm, r.x + r.w / 2, r.y + r.h * 0.46);
    ctx.fillStyle = c.def.color;
    ctx.fillText(nm, r.x + r.w / 2, r.y + r.h * 0.46);

    // 卡面精炼功能副标
    if (c.def.tag && r.w >= 70) {
      ctx.font = `600 ${r.w >= 82 ? 10.5 : 9.5}px "Microsoft YaHei",sans-serif`;
      ctx.lineWidth = 2.6; ctx.strokeStyle = "rgba(245,239,226,0.9)";
      ctx.strokeText(c.def.tag, r.x + r.w / 2, r.y + r.h * 0.65);
      ctx.fillStyle = "#3f3934";
      ctx.fillText(c.def.tag, r.x + r.w / 2, r.y + r.h * 0.65);
    }

    seal(r.x + r.w / 2, r.y + r.h - 20, 20, c.def.seal, c.def.color);
    ctx.restore();
  }

  function isTargetable(s) {
    const me = players[0]; if (!players[s].alive || phase !== "PLAY" || turnSeat !== 0) return false;
    if (skillMode) {
      if (me.gen.id === "zhouning") return s !== 0 && selected;
      if (me.gen.id === "xingzhuo") return s !== 0 && selected && dist(0, s) <= 2;
      if (me.gen.id === "suwen") return selected && isRed(selected) && players[s].hp < players[s].maxHp;
      return false;
    }
    return selected && (convert ? canSha(me, s) : needsTarget(selected) && validTgt(me, selected, s));
  }
  const isHl = (c) => {
    const me = players[0];
    if (phase === "NEED_DODGE") return asDodge(me, c);
    if (phase === "NEED_SHA") return asSha(me, c);
    if (phase === "NEED_PEACH") return asPeach(me, c, true);
    if (phase === "NEED_NULLIFY") return asNullify(c);
    if (phase === "PLAY" && turnSeat === 0) {
      if (skillMode) {
        if (me.gen.id === "suwen") return isRed(c);
        return true;
      }
      if (canConvert(c)) return true;
      if (needsTarget(c)) return players.some(p => validTgt(me, c, p.seat));
      return c.def.id === "peach" ? me.hp < me.maxHp : c.def.id === "wine" ? !me.drunk : c.def.id === "nullify" ? false : true;
    }
    return false;
  };

  // ---------------- 主渲染循环 ----------------
  function draw() {
    ctx.save();
    ctx.fillStyle = "#0b121f"; ctx.fillRect(0, 0, W, H);
    if (spaceImg.complete && spaceImg.naturalWidth) ctx.drawImage(spaceImg, 0, 0, W, H);

    // 闪烁星尘
    stars.forEach((s) => {
      const a = 0.28 + 0.52 * (0.5 + 0.5 * Math.sin(time * s.sp + s.ph));
      const sx0 = s.x * W, sy0 = s.y * H;
      ctx.fillStyle = s.col; ctx.globalAlpha = a;
      ctx.beginPath(); ctx.arc(sx0, sy0, s.r, 0, Math.PI * 2); ctx.fill();
      if (s.cross && a > 0.58) {
        ctx.strokeStyle = s.col; ctx.lineWidth = 1; ctx.globalAlpha = a * 0.55;
        ctx.beginPath(); ctx.moveTo(sx0 - 5, sy0); ctx.lineTo(sx0 + 5, sy0); ctx.moveTo(sx0, sy0 - 5); ctx.lineTo(sx0, sy0 + 5); ctx.stroke();
      }
    });
    ctx.globalAlpha = 1;

    // 右上立体带环行星
    ctx.save(); ctx.translate(W * 0.885, H * 0.14);
    ctx.save(); ctx.rotate(-0.34);
    ctx.strokeStyle = "rgba(218,176,102,0.34)"; ctx.lineWidth = 3;
    ctx.beginPath(); ctx.ellipse(0, 0, 78, 16, 0, Math.PI, Math.PI * 2); ctx.stroke();
    ctx.restore();
    const spg = ctx.createRadialGradient(-16, -14, 5, 0, 0, 44);
    spg.addColorStop(0, "#517a9c"); spg.addColorStop(0.55, "#28415b"); spg.addColorStop(1, "#121f32");
    ctx.fillStyle = spg; ctx.beginPath(); ctx.arc(0, 0, 44, 0, Math.PI * 2); ctx.fill();
    ctx.strokeStyle = "rgba(232,208,162,0.26)"; ctx.lineWidth = 1.3; ctx.stroke();
    ctx.save(); ctx.rotate(-0.34);
    ctx.strokeStyle = "rgba(228,192,124,0.52)"; ctx.lineWidth = 3;
    ctx.beginPath(); ctx.ellipse(0, 0, 78, 16, 0, 0, Math.PI); ctx.stroke();
    ctx.restore();
    ctx.restore();

    const sx = shake > 0.2 ? (Math.random() * 2 - 1) * shake : 0, sy = shake > 0.2 ? (Math.random() * 2 - 1) * shake : 0;
    lastShakeX = sx; lastShakeY = sy;
    ctx.translate(sx, sy);

    // 中央蚀刻黄铜星盘罗盘
    const midX = W / 2, midY = H * 0.455;
    ctx.save(); ctx.translate(midX, midY);
    ctx.strokeStyle = "rgba(212,154,56,0.20)"; ctx.lineWidth = 1.6;
    ctx.beginPath(); ctx.arc(0, 0, 204, 0, Math.PI * 2); ctx.stroke();
    ctx.save(); ctx.rotate(time * 0.03);
    for (let i = 0; i < 24; i++) {
      const a = (i * Math.PI) / 12, major = i % 6 === 0;
      ctx.strokeStyle = major ? "rgba(231,198,125,0.38)" : "rgba(212,154,56,0.18)";
      ctx.lineWidth = major ? 1.8 : 1;
      ctx.beginPath();
      ctx.moveTo(Math.cos(a) * (major ? 188 : 196), Math.sin(a) * (major ? 188 : 196));
      ctx.lineTo(Math.cos(a) * 204, Math.sin(a) * 204);
      ctx.stroke();
    }
    ctx.restore();
    ctx.strokeStyle = "rgba(86,176,204,0.20)"; ctx.lineWidth = 1.4;
    ctx.setLineDash([7, 11]); ctx.lineDashOffset = -time * 12;
    ctx.beginPath(); ctx.arc(0, 0, 150, 0, Math.PI * 2); ctx.stroke();
    ctx.setLineDash([]);
    ctx.restore();

    // 底层特效（天幕压暗、深红雷达扫描网格、全舰休整维修星阵）
    specialFx?.drawBackdropEffects(ctx, time);

    // 顶部控制栏
    drawDarkBtn(btnLog, showLog ? "收战报" : "战报", showLog ? BRASS : "#162438", showLog ? "#101724" : IVORY, showLog);
    drawDarkBtn(btnRules, showRules ? "收规则" : "规则", showRules ? BRASS : "#162438", showRules ? "#101724" : IVORY, showRules);
    drawDarkBtn(btnSpeed, speeds[speedIndex] + "x", fast ? BRASS : "#162438", fast ? "#101724" : IVORY, fast);

    ctx.fillStyle = "#cfd8e4"; ctx.font = `bold 14.5px "Microsoft YaHei",sans-serif`; ctx.textAlign = "left"; ctx.textBaseline = "middle";
    ctx.fillText(`第 ${round} 轮 · 当前行动：${tag(turnSeat)}`, btnRules.x + btnRules.w + 16, btnRules.y + btnRules.h / 2 + 1);

    // 中央厚叠质感牌堆
    for (let k = 2; k >= 1; k--) {
      ctx.fillStyle = "#142236"; rr(midX - 158 + k * 2.5, midY - 48 + k * 2.5, 70, 98, 9); ctx.fill();
      ctx.strokeStyle = "rgba(212,154,56,0.35)"; ctx.lineWidth = 1.2; ctx.stroke();
    }
    ctx.fillStyle = "#192b44"; rr(midX - 158, midY - 48, 70, 98, 9); ctx.fill();
    ctx.strokeStyle = BRASS; ctx.lineWidth = 2.2; ctx.stroke();
    ctx.strokeStyle = "rgba(231,198,125,0.28)"; ctx.lineWidth = 1; rr(midX - 152, midY - 42, 58, 86, 6); ctx.stroke();
    ctx.fillStyle = "#f2dfb5"; ctx.textAlign = "center"; ctx.textBaseline = "middle";
    ctx.font = `bold 16.5px "SimSun",serif`; ctx.fillText("牌堆", midX - 123, midY - 10);
    ctx.font = `bold 16px system-ui`; ctx.fillStyle = BRASS_SOFT; ctx.fillText(String(drawPile.length), midX - 123, midY + 17);

    if (!showLog) {
      ctx.save(); ctx.textAlign="right"; ctx.fillStyle="#d4e4ec"; ctx.font='600 14px "Microsoft YaHei",sans-serif';
      for (let i=0;i<Math.min(2,logs.length);i++) ctx.fillText(logs[logs.length-1-i],1258,100-i*21,390);
      ctx.restore();
    }
    // 4 个紧凑舰桥铭牌
    players.forEach((ps, s) => {
      const r = seats[s], isT = s === turnSeat, tgt = isTargetable(s);
      ctx.save();
      ctx.translate(ps.shake > 0 ? Math.sin(ps.shake * 38) * 6 * ps.shake : 0, 0);

      ctx.fillStyle = ps.alive ? "rgba(17,29,46,0.92)" : "rgba(15,21,33,0.74)";
      rr(r.x, r.y, r.w, r.h, 13); ctx.fill();
      ctx.strokeStyle = tgt ? (hover === s ? CORAL : EMERALD) : isT ? BRASS : "rgba(116,136,164,0.48)";
      ctx.lineWidth = tgt || isT ? 3.0 : 1.7; ctx.stroke();
      cornerTicks(r, tgt ? (hover === s ? CORAL : EMERALD) : isT ? BRASS_SOFT : "rgba(212,154,56,0.34)", 8, 1.6);

      if (ps.heal > 0.05) { ctx.strokeStyle = `rgba(74,173,130,${ps.heal * 0.85})`; ctx.lineWidth = 5.5 * ps.heal; rr(r.x - 3, r.y - 3, r.w + 6, r.h + 6, 15); ctx.stroke(); }
      if (ps.shield > 0.05) { ctx.strokeStyle = `rgba(86,176,204,${ps.shield * 0.85})`; ctx.lineWidth = 5.5 * ps.shield; rr(r.x - 3, r.y - 3, r.w + 6, r.h + 6, 15); ctx.stroke(); }
      if (ps.flash > 0.05) { ctx.fillStyle = `rgba(207,78,61,${ps.flash * 0.44})`; rr(r.x, r.y, r.w, r.h, 13); ctx.fill(); }

      ctx.fillStyle = ps.alive ? IVORY : "#7c8899"; ctx.textAlign = "left"; ctx.textBaseline = "middle";
      ctx.font = `bold 18.5px "SimSun",serif`; ctx.fillText(ps.gen.name, r.x + 14, r.y + 24);
      const showR = ps.human || ps.revealed || !ps.alive;
      ctx.fillStyle = showR ? ROLES[ps.role].color : "#98a9bf";
      ctx.font = `bold 12px "Microsoft YaHei",sans-serif`;
      ctx.fillText(`${showR ? ROLES[ps.role].label : "暗置"} · 牌 ${ps.hand.length}`, r.x + 14, r.y + 44);

      if (s !== 0 && ps.alive) {
        if (selected && ps.eq.a) seal(r.x+r.w-21,r.y+r.h-18,19,"甲",BRASS);
        const dVal = dist(0, s);
        const bx = r.x + r.w - 44, by = r.y + 10;
        ctx.fillStyle = tgt ? "#28765e" : "rgba(13,22,36,0.85)";
        rr(bx, by, 34, 19, 6); ctx.fill();
        ctx.strokeStyle = tgt ? EMERALD : "rgba(212,154,56,0.48)"; ctx.lineWidth = 1.2; ctx.stroke();
        ctx.fillStyle = tgt ? IVORY : BRASS_SOFT; ctx.textAlign = "center";
        ctx.font = `bold 11px "Microsoft YaHei",sans-serif`;
        ctx.fillText(`距${dVal}`, bx + 17, by + 10);
      }
      if (ps.judges.length && ps.alive) seal(r.x + r.w - 20, r.y + 46, 20, "禁", BRASS, true);
      if (ps.drunk && ps.alive) seal(r.x + r.w - (ps.judges.length ? 44 : 20), r.y + 46, 20, "蓄", AMBER, true);

      // 菱形耐久格
      const hpY = r.y + 68;
      for (let i = 0; i < ps.maxHp; i++) {
        const hx = r.x + 20 + i * 19;
        ctx.save(); ctx.translate(hx, hpY); ctx.rotate(Math.PI / 4);
        ctx.fillStyle = i < ps.hp ? (ps.hp === 1 ? CORAL : EMERALD) : "rgba(245,239,226,0.16)";
        ctx.fillRect(-5, -5, 10, 10);
        ctx.strokeStyle = i < ps.hp ? "rgba(245,239,226,0.82)" : "rgba(245,239,226,0.34)";
        ctx.lineWidth = 1.3; ctx.strokeRect(-5, -5, 10, 10);
        ctx.restore();
      }

      ctx.textAlign = "left";
      const eqNames = [ps.eq.w?.def.name, ps.eq.a?.def.name, ps.eq.hp ? "远+1" : "", ps.eq.hm ? "追-1" : ""].filter(Boolean);
      if (s === 2) {
        ctx.fillStyle = "#c8d5e4"; ctx.font = `600 12px "Microsoft YaHei",sans-serif`;
        ctx.fillText(`技：${ps.gen.skillName} · ${ps.gen.skillBadge}`, r.x + 132, r.y + 68);
        if (eqNames.length) {
          ctx.fillStyle = "#8cd0e4"; ctx.font = `bold 11.5px "Microsoft YaHei",sans-serif`;
          ctx.fillText("装：" + eqNames.join(" / "), r.x + 132, r.y + 44);
        }
      } else {
        ctx.fillStyle = BRASS_SOFT; ctx.font = `bold 12.5px "Microsoft YaHei",sans-serif`;
        ctx.fillText(`【${ps.gen.skillName}】`, r.x + 12, r.y + 98);
        ctx.fillStyle = "#c5d1e0"; ctx.font = `600 11.5px "Microsoft YaHei",sans-serif`;
        ctx.fillText(ps.gen.skillBadge, r.x + 14, r.y + 118);
        if (eqNames.length) {
          ctx.fillStyle = "#8cd0e4"; ctx.font = `bold 11.5px "Microsoft YaHei",sans-serif`;
          ctx.fillText("装：" + eqNames.join(" · "), r.x + 14, r.y + r.h - 18);
        } else if (s === 0) {
          ctx.fillStyle = "rgba(200,213,228,0.50)"; ctx.font = `600 11px "Microsoft YaHei",sans-serif`;
          ctx.fillText("点击战舰或铭牌可查看舰况", r.x + 14, r.y + r.h - 18);
        }
      }
      if (!ps.alive) {
        ctx.save(); ctx.translate(r.x + r.w / 2, r.y + r.h / 2); ctx.rotate(-0.18);
        seal(0, 0, 50, "毁", CORAL, false); ctx.restore();
      }
      ctx.restore();
    });

    // 战损烟尘与火花（位于飞船附近）
    ambSmokes.forEach((sm) => {
      const a = Math.max(0, sm.life / sm.max);
      ctx.save();
      ctx.globalAlpha = sm.spark ? a * 0.9 : a * 0.34;
      ctx.fillStyle = sm.col;
      ctx.beginPath(); ctx.arc(sm.x, sm.y, sm.spark ? sm.r * a : sm.r * (1.7 - 0.7 * a), 0, Math.PI * 2); ctx.fill();
      ctx.restore();
    });

    // 4 艘实体动态飞船模型！
    for (let s = 0; s < 4; s++) drawDynamicShip(s);

    // 目标瞄准引导线（精准连向飞船实体）
    if (selected && phase === "PLAY" && (convert || needsTarget(selected) || skillMode)) {
      const [fx, fy] = shipPos(0);
      ctx.save(); ctx.strokeStyle = BRASS_SOFT; ctx.lineWidth = 2.6; ctx.setLineDash([10, 7]); ctx.lineDashOffset = -time * 46;
      [0, 1, 2, 3].forEach((s) => {
        if (isTargetable(s)) {
          const [tx, ty] = shipPos(s);
          ctx.beginPath(); ctx.moveTo(fx, fy); ctx.lineTo(tx, ty); ctx.stroke();
        }
      });
      ctx.restore();
    }

    const me = players[0];
    if (me.gen.active && me.alive && phase === "PLAY" && turnSeat === 0) {
      drawDarkBtn(btnSkill, me.gen.active.name + (me.skillUsed ? "·已用" : ""), me.skillUsed ? "#222f42" : skillMode ? CORAL : BRASS, me.skillUsed ? "#8d9db0" : skillMode ? IVORY : "#121a28", skillMode);
    }

    // 手牌扇区
    handSlots = [];
    if (me.alive && me.hand.length) {
      const sx0 = 312, ex0 = 1106, avail = ex0 - sx0, cnt = me.hand.length;
      const cw = Math.min(102, Math.max(72, (avail / Math.max(cnt, 4)) * 1.1));
      const ch = 152, step = cnt <= 1 ? 0 : Math.min(cw * 0.94, (avail - cw) / (cnt - 1));
      const ox = sx0 + (avail - (cw + step * (cnt - 1))) / 2;
      const waiting = isWaitingResp();
      me.hand.forEach((c, i) => {
        const hl = isHl(c);
        const lift = c === selected || discards.has(c) ? 18 : hl ? 6 : 0;
        const r = { x: ox + i * step, y: 696 - ch - lift, w: cw, h: ch };
        handSlots.push({ c, r });
        if (c !== selected) drawCard(r, c, hl || discards.has(c), (waiting || (turnSeat === 0 && phase === "PLAY")) && !hl);
      });
      handSlots.filter((hs) => hs.c === selected).forEach((hs) => {
        ctx.save();
        ctx.strokeStyle = BRASS_SOFT; ctx.lineWidth = 3;
        rr(hs.r.x - 4, hs.r.y - 4, hs.r.w + 8, hs.r.h + 8, 12); ctx.stroke();
        ctx.restore();
        drawCard(hs.r, hs.c, true, false);
      });
    }

    // 中下操作提示条
    let cap = "";
    if (phase === "DISCARD") cap = `手牌上限 ${me.hp} · 请选择弃牌 ${discards.size}/${discardCount()}`;
    else if (isWaitingResp()) cap = resp.prompt;
    else if (queue.length) cap = `群攻结算中 · ${Math.min(3, 4 - queue.length)}/3`;
    else if (phase === "AI") cap = `${tag(turnSeat)} 正在行动`;
    else if (hintUntil > time) cap = hint;
    else if (selected && (convert || (selected.def.id === "dodge" && needsTarget(selected)))) cap = `${selected.def.name}转主炮 · 选择目标`;
    else if (skillMode && me.gen.active) cap = `【${me.gen.active.name}】${me.gen.active.text}`;
    else if (selected) cap = `【${selected.def.name}】${selected.def.rule}`;
    else if (phase === "PLAY" && turnSeat === 0) cap = "你的回合：点选指令牌后点「出牌」或目标战舰（双击/上滑可快出）";
    if (cap) {
      ctx.font = `bold 13.5px "Microsoft YaHei",sans-serif`;
      const bw = Math.min(720, ctx.measureText(cap).width + 34);
      ctx.fillStyle = "rgba(18,30,48,0.92)"; rr(W / 2 - bw / 2, 494, bw, 30, 9); ctx.fill();
      ctx.strokeStyle = resp ? CORAL : "rgba(212,154,56,0.65)"; ctx.lineWidth = 1.5; ctx.stroke();
      ctx.fillStyle = resp ? "#ffb9aa" : IVORY; ctx.textAlign = "center"; ctx.textBaseline = "middle";
      ctx.fillText(cap, W / 2, 509, bw - 14);
    }

    if (phase === "DISCARD") {
      drawDarkBtn(btnPlay, "推荐弃牌", CYAN, IVORY);
      drawDarkBtn(btnEnd, "确认弃置", discards.size === discardCount() ? BRASS : "#222f42", IVORY);
    } else if (isWaitingResp()) {
      drawDarkBtn(btnPlay, "放弃", CORAL, IVORY, false);
      drawDarkBtn(btnEnd, "打出所选", selected ? EMERALD : "#222f42", selected ? "#0d1624" : "#8d9db0", Boolean(selected));
    } else if (phase === "PLAY" && turnSeat === 0) {
      if (!skillMode && canConvert(selected)) drawDarkBtn(btnConvert, convert ? "恢复原牌" : "转为主炮", BRASS, "#101724");
      const okQ = !convert && selected && !needsTarget(selected) && !skillMode && isHl(selected);
      drawDarkBtn(btnPlay, selected && (convert || skillMode || needsTarget(selected)) ? "点选目标" : "出牌", okQ ? CORAL : "#222f42", okQ ? IVORY : "#8d9db0", okQ);
      drawDarkBtn(btnEnd, "结束回合", BRASS, "#121a28", false);
    }

    // 中央卡牌特写
    if (showcase) {
      const tt = Math.min(1, showcase.t), cx = midX + 36, cy = midY;
      const e = 1 - (1 - Math.min(1, tt / 0.24)) ** 3;
      const x = tt < 0.24 ? showcase.x0 + (cx - showcase.x0) * e : cx;
      const y = tt < 0.24 ? showcase.y0 + (cy - showcase.y0) * e : cy;
      const sc = tt < 0.24 ? 0.68 + 0.48 * e : (tt > 0.78 ? 1.16 - (tt - 0.78) * 1.1 : 1.16);
      const al = tt > 0.78 ? 1 - (tt - 0.78) / 0.22 : 1;
      ctx.save(); ctx.translate(x, y); ctx.scale(sc, sc); ctx.globalAlpha = al;
      ctx.strokeStyle = showcase.col; ctx.lineWidth = 2.6; ctx.globalAlpha = al * 0.55;
      rr(-50, -70, 100, 140, 14); ctx.stroke();
      ctx.globalAlpha = al; drawCard({ x: -45, y: -64, w: 90, h: 128 }, showcase.card, true, false);
      ctx.restore();

      ctx.save(); ctx.globalAlpha = al; ctx.font = `bold 14px "Microsoft YaHei",sans-serif`;
      const bwC = ctx.measureText(showcase.caption).width + 28;
      ctx.fillStyle = "rgba(13,22,36,0.92)"; rr(cx - bwC / 2, cy + 76, bwC, 30, 9); ctx.fill();
      ctx.strokeStyle = BRASS; ctx.lineWidth = 1.6; ctx.stroke();
      ctx.fillStyle = "#f7dfab"; ctx.textAlign = "center"; ctx.textBaseline = "middle";
      ctx.fillText(showcase.caption, cx, cy + 91); ctx.restore();
    }

    // 前景 22 类电影级特殊技能与战斗特效层（Codex 精雕引擎）
    specialFx?.drawForegroundEffects(ctx, drawCard, time);

    // 濒毁柔和红框警示
    if (me.alive && me.hp <= 1 && !gameOver) {
      ctx.strokeStyle = `rgba(207,78,61,${0.18 + 0.14 * (0.5 + 0.5 * Math.sin(time * 5.2))})`;
      ctx.lineWidth = 20; ctx.strokeRect(0, 0, W, H);
    }

    // 顶层信息浮层（永远置顶，绝不被特效遮挡）
    if (showLog) {
      ctx.fillStyle = "rgba(16,27,44,0.96)"; rr(224, 152, 274, 246, 12); ctx.fill();
      ctx.strokeStyle = BRASS; ctx.lineWidth = 1.8; ctx.stroke();
      ctx.fillStyle = BRASS_SOFT; ctx.textAlign = "left"; ctx.font = `bold 13px "Microsoft YaHei",sans-serif`;
      ctx.fillText("近期战报", 238, 174);
      ctx.fillStyle = "#e1e7f0"; ctx.font = `600 12px "Microsoft YaHei",sans-serif`;
      logs.forEach((m, i) => ctx.fillText("· " + m.slice(0, 21), 238, 198 + i * 20));
    }
    if (inspectSeat >= 0 && players[inspectSeat]) {
      const ip = players[inspectSeat];
      ctx.fillStyle = "rgba(8,14,24,0.52)"; ctx.fillRect(0, 0, W, H);
      const box = { x: W / 2 - 220, y: H * 0.24, w: 440, h: 252 };
      ctx.fillStyle = "rgba(14,24,39,0.98)"; rr(box.x, box.y, box.w, box.h, 14); ctx.fill();
      ctx.strokeStyle = BRASS; ctx.lineWidth = 2.2; ctx.stroke();
      cornerTicks(box, BRASS_SOFT, 10, 1.8);
      const im = shipImgs[ip.gen.shape];
      if (im && im.complete && im.naturalWidth) ctx.drawImage(im, box.x + 16, box.y + 14, 64, 64);
      ctx.textAlign = "left"; ctx.fillStyle = IVORY; ctx.font = `bold 21px "SimSun",serif`;
      ctx.fillText(`${ip.gen.name} · ${ip.gen.ship}`, box.x + 88, box.y + 34);
      const sr = ip.human || ip.revealed || !ip.alive;
      ctx.fillStyle = sr ? ROLES[ip.role].color : "#98a9bf"; ctx.font = `bold 13px "Microsoft YaHei",sans-serif`;
      const distTxt = ip.seat === 0 ? "己方战舰" : `与你距离 ${dist(0, ip.seat)}`;
      ctx.fillText(`身份：${sr ? ROLES[ip.role].label : "暗置"}   耐久：${ip.hp}/${ip.maxHp}   ${distTxt}`, box.x + 88, box.y + 58);
      ctx.fillStyle = BRASS_SOFT; ctx.font = `bold 13.5px "Microsoft YaHei",sans-serif`;
      ctx.fillText(`招牌技【${ip.gen.skillName}】`, box.x + 22, box.y + 98);
      ctx.fillStyle = IVORY_DIM; ctx.font = `600 13px "Microsoft YaHei",sans-serif`;
      ctx.fillText(ip.gen.active ? ip.gen.active.text : ip.gen.skillShort, box.x + 22, box.y + 120);
      const eqs = eqList(ip);
      ctx.fillStyle = "#8cd0e4"; ctx.font = `bold 13px "Microsoft YaHei",sans-serif`;
      ctx.fillText("已装舰装：", box.x + 22, box.y + 154);
      ctx.fillStyle = "#d5e3ef"; ctx.font = `600 12.5px "Microsoft YaHei",sans-serif`;
      if (!eqs.length) ctx.fillText("暂无装备", box.x + 92, box.y + 154);
      else eqs.slice(0, 3).forEach((ec, idx) => ctx.fillText(`• ${ec.def.name}：${ec.def.tag}`, box.x + 26, box.y + 176 + idx * 20));
      ctx.fillStyle = "rgba(212,154,56,0.75)"; ctx.textAlign = "right"; ctx.font = `600 11.5px "Microsoft YaHei",sans-serif`;
      ctx.fillText("点击任意处关闭", box.x + box.w - 18, box.y + box.h - 14);
    }
    if (showRules) {
      ctx.fillStyle = "rgba(8,14,24,0.56)"; ctx.fillRect(0, 0, W, H);
      const box = { x: W / 2 - 270, y: 120, w: 540, h: 332 };
      ctx.fillStyle = "rgba(13,22,36,0.98)"; rr(box.x, box.y, box.w, box.h, 16); ctx.fill();
      ctx.strokeStyle = BRASS; ctx.lineWidth = 2.2; ctx.stroke();
      cornerTicks(box, BRASS_SOFT, 12, 1.8);
      ctx.textAlign = "center"; ctx.fillStyle = IVORY; ctx.font = `bold 22px "SimSun",serif`;
      ctx.fillText("星海四舰 · 一分钟上手", W / 2, box.y + 36);
      const lines = [
        ["身份胜负", "1 旗舰（5耐久，开局亮明）：击沉全部叛军与独行客获胜"],
        ["", "2 叛军（4耐久）：联手击沉旗舰即胜；击破叛军摸 3 牌"],
        ["", "1 独行客（4耐久）：活到最后与旗舰单挑并击沉旗舰获胜"],
        ["回合流程", "摸2牌→出牌限1炮→弃至耐久，第9轮起多摸1，第11轮起伤害+1"],
        ["距离与射程", "相邻战舰距 1、对角距 2；武器决定主炮射程，引擎改距离"],
        ["出牌秘诀", "点牌可看详细说明；敌舰右上标有距离；有【反制】可截断敌方战术"],
      ];
      ctx.textAlign = "left";
      lines.forEach(([k, v], idx) => {
        const ly = box.y + 78 + idx * 36;
        if (k) { ctx.fillStyle = BRASS_SOFT; ctx.font = `bold 13.5px "Microsoft YaHei",sans-serif`; ctx.fillText(k, box.x + 26, ly); }
        ctx.fillStyle = IVORY_DIM; ctx.font = `600 13px "Microsoft YaHei",sans-serif`;
        ctx.fillText(v, box.x + 114, ly);
      });
      ctx.fillStyle = BRASS_SOFT; ctx.textAlign = "center"; ctx.font = `600 12px "Microsoft YaHei",sans-serif`;
      ctx.fillText("点击其他区域关闭", W / 2 + 100, box.y + box.h - 36);
      drawDarkBtn(difficultyBtn, `AI · ${difficulties[difficulty]}  ›`, BRASS, "#101724");
    }
    ctx.restore();
  }

  function tick(ts) {
    const elapsed = Math.min(0.05, Math.max(0.001, (ts - lastT) / 1000));
    if (gameOver || isWaitingResp() || phase === "DISCARD" || (turnSeat === 0 && phase === "PLAY" && !queue.length)) stalled = 0;
    else if ((stalled += elapsed) > 5) {
      record("recover"); restore(); stalled = aiTimer = fxBeat = 0;
      if (queue.length || phase === "AI") step();
    }
    const rawDt = elapsed * speeds[speedIndex] / (fast ? 1.5 : 1); lastT = ts; time += rawDt;
    shake = Math.max(0, shake - rawDt * 44);
    const dt = hitstop > 0 ? ((hitstop = Math.max(0, hitstop - rawDt)), 0) : rawDt;
    if (fxBeat > 0) fxBeat = Math.max(0, fxBeat - rawDt);
    if (fxBeat <= 0 && fxQueue.length) playFx(fxQueue.shift());

    if (!gameOver && !fxQueue.length && fxBeat <= 0) {
      if (queue.length && !isWaitingResp()) {
        aiTimer -= dt; if (aiTimer <= 0) { step(); aiTimer = fast ? 0.34 : 0.58; }
      } else if (phase === "AI") {
        aiTimer -= dt; if (aiTimer <= 0) { step(); aiTimer = fast ? 0.36 : 0.66; }
      }
    }

    // 更新 4 艘动态飞船骨骼物理 + 低耐久战损烟火
    players.forEach((p, i) => {
      p.shake = Math.max(0, p.shake - rawDt * 3.8); p.flash = Math.max(0, p.flash - rawDt * 4.2);
      p.heal = Math.max(0, p.heal - rawDt * 2.1); p.shield = Math.max(0, p.shield - rawDt * 2.1);
      p.dodge = Math.max(0, p.dodge - rawDt * 3.2); p.bTimer = Math.max(0, p.bTimer - rawDt);

      const r = rigs[i]; if (!r) return;
      r.vx += (-r.ox * 95 - r.vx * 11) * rawDt;
      r.vy += (-r.oy * 95 - r.vy * 11) * rawDt;
      r.ox += r.vx * rawDt; r.oy += r.vy * rawDt;
      r.tiltVel += (-r.tilt * 120 - r.tiltVel * 10) * rawDt;
      r.tilt += r.tiltVel * rawDt;
      r.hitFlash = Math.max(0, r.hitFlash - rawDt * 5.0);
      r.fireGlow = Math.max(0, r.fireGlow - rawDt * 4.5);
      if (r.aimHold > 0) {
        r.aimHold = Math.max(0, r.aimHold - rawDt);
        if (r.aimHold <= 0) r.targetAngle = r.baseAngle;
      }
      r.curAngle = lerpAngle(r.curAngle, r.targetAngle, Math.min(1, rawDt * 11));
      r.ghosts = r.ghosts.filter((g) => (g.a -= rawDt * 2.4) > 0);
      if (r.destroyStage >= 1) {
        r.curAngle += r.tiltVel * rawDt * 0.25;
        if (r.destroyStage >= 4) r.destroyT = Math.min(1, r.destroyT + rawDt * 1.45);
      }
      if (p.alive && p.hp <= 2) {
        r.smokeTimer -= rawDt;
        if (r.smokeTimer <= 0) {
          const [sx0, sy0] = shipPos(i);
          ambSmokes.push({ x: sx0 + (Math.random() - 0.5) * 26, y: sy0 + (Math.random() - 0.5) * 22, vx: (Math.random() - 0.5) * 18, vy: -18 - Math.random() * 24, r: 7 + Math.random() * 6, life: 0.72, max: 0.72, col: "#717480", spark: false });
          if (p.hp === 1 && Math.random() < 0.72) {
            ambSmokes.push({ x: sx0 + (Math.random() - 0.5) * 28, y: sy0 + (Math.random() - 0.5) * 24, vx: (Math.random() - 0.5) * 140, vy: (Math.random() - 0.5) * 140, r: 3.4, life: 0.28, max: 0.28, col: AMBER, spark: true });
          }
          r.smokeTimer = p.hp === 1 ? 0.14 : 0.34;
        }
      }
    });

    ambSmokes = ambSmokes.filter((sm) => { sm.life -= rawDt; sm.x += sm.vx * rawDt; sm.y += sm.vy * rawDt; sm.vx *= 0.96; sm.vy *= 0.96; return sm.life > 0; });
    if (showcase && (showcase.t += rawDt / showcase.dur) >= 1) showcase = null;
    specialFx?.update(rawDt, time);

    draw();
    if (pixiVfx) {
      const shipStates = players.map((p, i) => {
        const [x, y] = shipPos(i);
        const r = rigs[i];
        return {
          x, y, ang: r ? r.curAngle : 0, size: shipAnchors[i].sz,
          alive: p.alive, isTurn: i === turnSeat && !gameOver,
          charged: p.drunk, hasShield: Boolean(p.eq.a),
          hp: p.hp, maxHp: p.maxHp,
        };
      });
      pixiVfx.update(rawDt, {
        time, shakeX: lastShakeX, shakeY: lastShakeY,
        overlayOpen: showRules || inspectSeat >= 0,
        ships: shipStates,
      });
    }
    raf = requestAnimationFrame(tick);
  }

  // ---------------- 交互控制 ----------------
  const pt = (e) => { const r = canvas.getBoundingClientRect(); return [((e.clientX - r.left) * W) / r.width, ((e.clientY - r.top) * H) / r.height]; };
  const hitHand = (x, y) => { for (let i = handSlots.length - 1; i >= 0; i--) if (inRect(handSlots[i].r, x, y)) return handSlots[i].c; return null; };

  function playSelf(c) {
    const me = players[0];
    if (phase !== "PLAY" || turnSeat !== 0 || !me.hand.includes(c)) return false;
    return playCard(me, c);
  }

  function playCard(me, c) {
    const s = me.seat;
    if (c.def.kind === "EQUIP") {
      me.hand = me.hand.filter((x) => x !== c);
      const k = c.def.sub === "WEAPON" ? "w" : c.def.sub === "ARMOR" ? "a" : c.def.sub === "HORSE_PLUS" ? "hp" : "hm";
      if (me.eq[k]) discardPile.push(me.eq[k]); me.eq[k] = c; pushFx("STAMP", s, s, c, `装配·${c.def.name}`, BRASS); return true;
    }
    if (c.def.id === "peach" && me.hp < me.maxHp) { discard(me, c); me.hp++; pushFx("HEAL", s, s, c, "+1 耐久", EMERALD); return true; }
    if (c.def.id === "wine" && !me.drunk) { discard(me, c); me.drunk = true; pushFx("OVERLOAD", s, s, c, "蓄能就绪", BRASS); return true; }
    if (c.def.id === "draw2") { discard(me, c); pushFx("STAMP", s, s, c, "补给 +2", CYAN); if (!aiNullifyPos(me, c)) { drawCards(s, 2); logMsg(`${tag(s)}使用【补给】摸 2 张`); } return true; }
    if (c.def.id === "scan") { discard(me, c); me.extraSha++; pushFx("SCAN", s, s, c, "速射令", BRASS); drawCards(s, 1); return true; }
    if (c.def.id === "garden") { discard(me, c); players.forEach((p) => { if (p.alive && p.hp < p.maxHp) p.hp++; }); pushFx("GARDEN", s, -1, c, "全舰休整", EMERALD); return true; }
    if (c.def.id === "barbarian" || c.def.id === "arrows") { useAoe(me, c); return true; }
    return false;
  }

  function onUp(e) {
    if (gameOver) return;
    const [x, y] = pt(e);
    const origin = pressed; pressed = null; hover = -1;
    if (origin && !players[0].hand.includes(origin)) return;
    if (origin && e.timeStamp - downAt >= 450 && Math.abs(y - downY) < 18) {
      hint = `【${origin.def.name}】${origin.def.rule}`; hintUntil = time + 4;
      if (phase === "PLAY") { selected = origin; convert = false; }
      return;
    }
    if (showRules) { if (inRect(difficultyBtn, x, y)) { difficulty = (difficulty + 1) % 4; return; } showRules = false; GameAudio.select(); return; }
    if (inspectSeat >= 0) { inspectSeat = -1; GameAudio.select(); return; }
    if (inRect(btnLog, x, y)) { showLog = !showLog; GameAudio.select(); return; }
    if (inRect(btnRules, x, y)) { showRules = !showRules; showLog = false; GameAudio.select(); return; }
    if (inRect(btnSpeed, x, y)) { speedIndex = (speedIndex + 1) % speeds.length; fast = speedIndex > 0; GameAudio.select(); return; }

    if (phase === "DISCARD") {
      const hit = origin || hitHand(x, y);
      if (inRect(btnPlay, x, y)) {
        discards.clear();
        const pool = { ...players[0], hand: [...players[0].hand] };
        while (discards.size < discardCount()) {
          const c = worst(pool); discards.add(c); pool.hand.splice(pool.hand.indexOf(c), 1);
        }
      } else if (inRect(btnEnd, x, y) && discards.size === discardCount()) {
        discards.forEach(c => discard(players[0], c)); discards.clear(); endTurn();
      } else if (hit && players[0].hand.includes(hit) && !discards.delete(hit) && discards.size < discardCount()) discards.add(hit);
      return;
    }
    if (isWaitingResp()) {
      if (inRect(btnPlay, x, y)) { respond(false); return; }
      const hit = origin || hitHand(x, y);
      const chosen = inRect(btnEnd, x, y) ? selected : (hit && isHl(hit) && (hit === selected || downY - y > 35) ? hit : null);
      if (chosen && players[0].hand.includes(chosen) && isHl(chosen)) {
        const me = players[0]; discard(me, chosen); selected = null;
        if (phase === "NEED_DODGE") { pushFx("DODGE", resp.src, 0, chosen, "护盾抵消", CYAN, { attacker: resp.src }); if (me.gen.id === "baisun") drawCards(0, 1); }
        else if (phase === "NEED_SHA") pushFx("LASER", 0, resp.src, chosen, "主炮反击", CORAL);
        else if (phase === "NEED_NULLIFY") { pushFx("NULLIFY", 0, resp.src, chosen, "反制截断", CYAN, { targetCard: resp.card }); logMsg(`你打出【反制】截断【${resp.card?.def.name || "战术"}】`); }
        if (--resp.need <= 0) respond(true);
        else resp.prompt = `还需 ${resp.need} 张护盾`;
      } else if (hit && isHl(hit)) { selected = hit; GameAudio.select(); }
      return;
    }

    if (phase !== "PLAY" || turnSeat !== 0) {
      for (let s = 0; s < 4; s++) if (hitSeatOrShip(s, x, y)) { inspectSeat = s; GameAudio.select(); return; }
      return;
    }

    if (!skillMode && canConvert(selected) && inRect(btnConvert, x, y)) { convert = !convert; return; }
    if (inRect(btnEnd, x, y)) { convert = false; selected = null; skillMode = false; GameAudio.select(); endTurn(); aiTimer = 0.6; return; }
    const me = players[0];
    if (me.gen.active && inRect(btnSkill, x, y) && !me.skillUsed) {
      if (me.gen.id === "jiangheng" && me.hand.length) {
        const n = me.hand.length > 2 ? 2 : 1;
        for (let i = 0; i < n; i++) discard(me, worst(me));
        drawCards(0, n + (me.hp < me.maxHp ? 1 : 0)); me.skillUsed = true; pushFx("STAMP", 0, 0, null, "调仓换牌", BRASS); return;
      }
      convert = false; skillMode = !skillMode; GameAudio.select(); return;
    }
    if (!convert && inRect(btnPlay, x, y) && selected && !needsTarget(selected) && !skillMode) { if (playSelf(selected)) selected = null; else GameAudio.invalid(); return; }

    for (let s = 0; s < 4; s++) {
      if (hitSeatOrShip(s, x, y)) {
        if (skillMode && selected && isTargetable(s)) {
          if (me.gen.id === "zhouning") {
            me.hand = me.hand.filter((c) => c !== selected); players[s].hand.push(selected);
            pushFx("FLY", 0, s, selected, "补给", EMERALD);
            if (me.hp < me.maxHp) { me.hp++; pushFx("HEAL", 0, 0, null, "+1 耐久", EMERALD); }
            drawCards(0, me.hp <= 3 ? 2 : 1); observe(0, s, 1);
          } else if (me.gen.id === "xingzhuo") { discard(me, selected); pushFx("FIRE", 0, s, selected, "烈焰灼烧", AMBER); applyDamage(0, s, 1, null); }
          else if (me.gen.id === "suwen") { discard(me, selected); players[s].hp++; observe(0, s, 1); drawCards(0, 1); pushFx("HEAL", 0, s, selected, "救护 +1", EMERALD); }
          me.skillUsed = true; skillMode = false; selected = null; return;
        }
        if (selected && !skillMode && me.hand.includes(selected) && isTargetable(s)) {
          const c = selected; selected = null;
          if (convert) { convert = false; useSha(me, s, c); }
          else if (c.def.id === "sha" || (!["dismantle","snatch","duel","indulge","fire","swap_hand"].includes(c.def.id) && asSha(me, c))) useSha(me, s, c);
          else useTrick(me, s, c);
          return;
        }
        if (selected && (!origin || needsTarget(selected) || convert || skillMode)) {
          hint = "该目标不符合出牌条件";
          if (s && players[s].alive && !skillMode) {
            if (convert || ["sha","dodge"].includes(selected.def.id)) {
              hint = !asSha(me, selected) ? "护盾只能用于防御" : dist(0, s) > rangeOf(me) ?
                `射程 ${rangeOf(me)} · 目标距离 ${dist(0, s)}` : "主炮次数已用完，可使用速射令";
            } else if (selected.def.id === "snatch") hint = "掠夺需要距离 1 且目标有牌";
            else if (!needsTarget(selected)) hint = "此牌无需目标，请点出牌";
          }
          hintUntil = time + 2.5; GameAudio.invalid(); return;
        }
        if (!selected && !skillMode) { inspectSeat = s; GameAudio.select(); return; }
      }
    }

    const hit = origin || hitHand(x, y);
    if (hit && me.hand.includes(hit)) {
      convert = false;
      if ((hit === selected || downY - y > 40) && !needsTarget(hit) && !skillMode) { if (playSelf(hit)) selected = null; else GameAudio.invalid(); }
      else { selected = selected === hit ? null : hit; GameAudio.select(); }
    } else { selected = null; convert = false; }
  }

  return {
    init(cbModal, cbStats) {
      canvas = document.getElementById("card-canvas"); ctx = canvas.getContext("2d");
      onModal = cbModal; onStats = cbStats;
      if (window.PixiVfx && !pixiVfx) pixiVfx = window.PixiVfx.create(canvas.parentElement, W, H);
      canvas.addEventListener("pointerdown", e => {
        const [x, y] = pt(e);
        downY = y; downAt = e.timeStamp; hintUntil = 0;
        pressed = !showRules && inspectSeat < 0 ? hitHand(x, y) : null;
        if (pressed) canvas.setPointerCapture(e.pointerId);
      });
      canvas.addEventListener("pointercancel", () => { pressed = null; hover = -1; });
      canvas.addEventListener("pointermove", e => {
        const [x, y] = pt(e);
        if (pressed && phase === "PLAY" && downY - y > 18) {
          if (selected !== pressed) convert = false;
          selected = pressed; hover = players.findIndex(p => hitSeatOrShip(p.seat, x, y));
        }
      });
      canvas.addEventListener("pointerup", onUp);
      document.getElementById("card-new-game").onclick = () => { GameAudio.card(); startNew(); };
    },
    start() { startNew(); cancelAnimationFrame(raf); lastT = performance.now(); raf = requestAnimationFrame(tick); },
    stop() { cancelAnimationFrame(raf); pixiVfx?.clear(); },
  };
})();
