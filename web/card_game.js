// 星海四舰 —— 深空奇幻四人策略卡牌网页预览（编排式中央卡牌特写 + 全套科幻招式特效 + 极简飞船模型）
window.CardGameModule = (() => {
  const { SUITS, ROLES, GENERALS, buildDeck } = window.CardData;
  const rankLbl = (r) => (r === 1 ? "A" : r === 11 ? "J" : r === 12 ? "Q" : r === 13 ? "K" : String(r));
  const isRed = (c) => !SUITS[c.suit].black;

  const IVORY = "#f5efe2", BRASS = "#d19335", CYAN = "#5fb8d4", EMERALD = "#4eb285", CORAL = "#d95843";
  const W = 1280, H = 720;
  let canvas, ctx, raf = 0, lastT = 0, onModal = () => {}, onStats = () => {};
  const spaceImg = new Image(); spaceImg.src = "assets/tex_deep_space.png";
  const stars = Array.from({ length: 56 }, (_, i) => ({
    x: Math.random(), y: Math.random(), r: 1 + Math.random() * 2.2,
    ph: Math.random() * 6.28, sp: 1.2 + Math.random() * 2.8,
    col: i % 5 === 0 ? "#f7d59c" : (i % 3 === 0 ? "#bde3f7" : "#f5f1e6")
  }));

  let players = [], drawPile = [], discardPile = [], logs = [];
  let turnSeat = 0, round = 1, phase = "PLAY", gameOver = false, winnerText = "";
  let resp = null, queue = [], fxQueue = [], showcase = null;
  let selected = null, skillMode = false, showLog = false, fast = false;
  let flying = [], beams = [], waves = [], meteors = [], stamps = [], sparks = [];
  let aiTimer = 0.72, fxBeat = 0, hitstop = 0, shake = 0, time = 0, downY = 0;

  const seats = [
    { x: 26, y: 518, w: 266, h: 174 },
    { x: 1080, y: 244, w: 174, h: 198 },
    { x: 452, y: 24, w: 376, h: 112 },
    { x: 26, y: 244, w: 174, h: 198 },
  ];
  const btnSkill = { x: 26, y: 468, w: 128, h: 40 };
  const btnPlay = { x: 1128, y: 562, w: 126, h: 56 };
  const btnEnd = { x: 1128, y: 632, w: 126, h: 58 };
  const btnLog = { x: 26, y: 24, w: 94, h: 42 };
  const btnSpeed = { x: 1160, y: 24, w: 94, h: 42 };
  let handSlots = [];

  const scenter = (s) => (s < 0 || s >= 4 ? [W / 2, H * 0.43] : [seats[s].x + seats[s].w / 2, seats[s].y + seats[s].h / 2]);
  const inRect = (r, x, y) => x >= r.x && x <= r.x + r.w && y >= r.y && y <= r.y + r.h;
  const logMsg = (m) => { logs.push(m); if (logs.length > 9) logs.shift(); };
  const tag = (s) => (players[s].human ? "你·" : "") + players[s].gen.name;
  const pushFx = (type, from, to, card, label, col) => fxQueue.push({ type, from, to, card, label, col });

  function burstSparks(x, y, col, cnt, mul = 1) {
    for (let i = 0; i < cnt; i++) {
      const a = Math.random() * Math.PI * 2, sp = (60 + Math.random() * 230) * mul;
      sparks.push({ x, y, vx: Math.cos(a) * sp, vy: Math.sin(a) * sp, sz: 2.5 + Math.random() * 4.5, life: 0.35 + Math.random() * 0.28, max: 0.63, col: i % 4 === 0 ? "#fdf5e0" : col });
    }
  }

  function playFx(ev) {
    const [fx, fy] = scenter(ev.from), [tx, ty] = scenter(ev.to);
    const who = ev.from >= 0 ? players[ev.from].gen.name : "星仓";
    const tgt = ev.to >= 0 ? players[ev.to].gen.name : "";
    if (ev.card && ev.type !== "FLY") {
      showcase = {
        card: ev.card, x0: fx, y0: fy, t: 0, dur: fast ? 0.48 : 0.78, col: ev.col || BRASS,
        caption: !tgt || ev.from === ev.to ? `${who} ·【${ev.card.def.name}】` : `${who} → ${tgt} ·【${ev.card.def.name}】`
      };
    }
    if (ev.type === "FLY") { flying.push({ x0: fx, y0: fy, x1: tx, y1: ty, t: 0, dur: 0.3, card: ev.card, rot: (Math.random() - 0.5) * 0.28 }); GameAudio.card(); fxBeat = fast ? 0.06 : 0.12; }
    else if (ev.type === "LASER") { beams.push({ x1: fx, y1: fy, x2: tx, y2: ty, w: 14, life: 0.38, max: 0.38, col: ev.col, kind: 0 }); burstSparks(tx, ty, ev.col, 18, 1.15); hitstop = Math.max(hitstop, 0.044); shake = Math.max(shake, 10); GameAudio.laser(); fxBeat = fast ? 0.24 : 0.40; }
    else if (ev.type === "DODGE") { if (ev.to >= 0) players[ev.to].dodge = 1; waves.push({ x: tx, y: ty, r0: 14, r1: 86, life: 0.4, max: 0.4, col: CYAN, hex: true }); stamps.push({ x: tx, y: ty, text: ev.label, col: CYAN, life: 0.68, max: 0.68, rot: -0.08 }); GameAudio.shield(); fxBeat = fast ? 0.18 : 0.30; }
    else if (ev.type === "SHIELD") { if (ev.to >= 0) players[ev.to].shield = 1; waves.push({ x: tx, y: ty, r0: 20, r1: 108, life: 0.48, max: 0.48, col: CYAN, hex: true }); burstSparks(tx, ty, CYAN, 16); stamps.push({ x: tx, y: ty, text: ev.label, col: CYAN, life: 0.8, max: 0.8, rot: 0 }); GameAudio.shield(); fxBeat = fast ? 0.22 : 0.36; }
    else if (ev.type === "FIRE") { beams.push({ x1: fx, y1: fy, x2: tx, y2: ty, w: 18, life: 0.44, max: 0.44, col: "#e07638", kind: 3 }); waves.push({ x: tx, y: ty, r0: 14, r1: 112, life: 0.44, max: 0.44, col: "#d96a34", hex: false }); burstSparks(tx, ty, "#ffb25e", 24, 1.35); shake = Math.max(shake, 13); GameAudio.bomb(); fxBeat = fast ? 0.24 : 0.42; }
    else if (ev.type === "METEOR") {
      for (let i = 0; i < 16; i++) meteors.push({ x: W * (0.2 + Math.random() * 0.9), y: -30 - Math.random() * 100, vx: -(460 + Math.random() * 260), vy: 320 + Math.random() * 210, len: 56 + Math.random() * 48, life: 0.55 + Math.random() * 0.25, max: 0.8, col: i % 2 === 0 ? "#ffc168" : CORAL });
      stamps.push({ x: W / 2, y: H * 0.42, text: ev.label, col: CORAL, life: 0.9, max: 0.9, rot: -0.06 }); shake = Math.max(shake, 12); GameAudio.rocket(); fxBeat = fast ? 0.30 : 0.48;
    } else if (ev.type === "WAVE") {
      waves.push({ x: fx, y: fy, r0: 24, r1: W * 0.72, life: 0.6, max: 0.6, col: CORAL, hex: false });
      waves.push({ x: fx, y: fy, r0: 10, r1: W * 0.56, life: 0.46, max: 0.46, col: BRASS, hex: false });
      stamps.push({ x: W / 2, y: H * 0.42, text: ev.label, col: CORAL, life: 0.9, max: 0.9, rot: 0.05 }); shake = Math.max(shake, 14); GameAudio.bomb(); fxBeat = fast ? 0.30 : 0.48;
    } else if (ev.type === "TETHER") { beams.push({ x1: fx, y1: fy, x2: tx, y2: ty, w: 9, life: 0.4, max: 0.4, col: CYAN, kind: 1 }); flying.push({ x0: fx, y0: fy, x1: tx, y1: ty, t: 0, dur: 0.36, card: ev.card, rot: 0.2 }); GameAudio.card(); fxBeat = fast ? 0.18 : 0.30; }
    else if (ev.type === "DUEL") {
      const cx = (fx + tx) / 2, cy = (fy + ty) / 2;
      beams.push({ x1: fx, y1: fy, x2: cx, y2: cy, w: 14, life: 0.4, max: 0.4, col: CORAL, kind: 2 });
      beams.push({ x1: tx, y1: ty, x2: cx, y2: cy, w: 14, life: 0.4, max: 0.4, col: CYAN, kind: 2 });
      burstSparks(cx, cy, "#fad17a", 24, 1.3); stamps.push({ x: cx, y: cy, text: ev.label, col: BRASS, life: 0.78, max: 0.78, rot: 0 }); GameAudio.slash(); fxBeat = fast ? 0.24 : 0.40;
    } else if (ev.type === "OVERLOAD") { waves.push({ x: fx, y: fy, r0: 18, r1: 118, life: 0.5, max: 0.5, col: BRASS, hex: false }); burstSparks(fx, fy, "#f7d16a", 20); stamps.push({ x: fx, y: fy, text: ev.label, col: BRASS, life: 0.8, max: 0.8, rot: 0 }); GameAudio.orb(); fxBeat = fast ? 0.22 : 0.36; }
    else if (ev.type === "SWAP") {
      waves.push({ x: fx, y: fy, r0: 12, r1: 92, life: 0.48, max: 0.48, col: CYAN, hex: false });
      waves.push({ x: tx, y: ty, r0: 12, r1: 92, life: 0.48, max: 0.48, col: BRASS, hex: false });
      flying.push({ x0: fx, y0: fy, x1: tx, y1: ty, t: 0, dur: 0.38, card: ev.card, rot: -0.25 });
      flying.push({ x0: tx, y0: ty, x1: fx, y1: fy, t: 0, dur: 0.38, card: null, rot: 0.25 });
      GameAudio.shield(); fxBeat = fast ? 0.26 : 0.42;
    } else if (ev.type === "HEAL") {
      if (ev.to >= 0) players[ev.to].heal = 1;
      waves.push({ x: tx, y: ty, r0: 14, r1: 102, life: 0.52, max: 0.52, col: EMERALD, hex: false }); burstSparks(tx, ty, EMERALD, 14, 0.8);
      stamps.push({ x: tx, y: ty, text: ev.label || "+1", col: EMERALD, life: 0.76, max: 0.76, rot: 0 }); GameAudio.heal(); fxBeat = fast ? 0.16 : 0.28;
    } else if (ev.type === "HURT") {
      if (ev.to >= 0) { players[ev.to].shake = 1; players[ev.to].flash = 1; }
      burstSparks(tx, ty, CORAL, 20, 1.15); stamps.push({ x: tx, y: ty - 18, text: ev.label, col: CORAL, life: 0.78, max: 0.78, rot: 0 });
      hitstop = Math.max(hitstop, 0.046); shake = Math.max(shake, 13); GameAudio.hurt(); fxBeat = fast ? 0.22 : 0.36;
    } else if (ev.type === "STAMP") {
      stamps.push({ x: tx, y: ty, text: ev.label, col: ev.col || BRASS, life: 0.8, max: 0.8, rot: (Math.random() - 0.5) * 0.16 });
      burstSparks(tx, ty, ev.col || BRASS, 12); shake = Math.max(shake, 8); GameAudio.stamp(); fxBeat = fast ? 0.18 : 0.30;
    } else if (ev.type === "DEATH") {
      waves.push({ x: tx, y: ty, r0: 14, r1: 150, life: 0.68, max: 0.68, col: CORAL, hex: false }); burstSparks(tx, ty, "#ffb25e", 30, 1.55);
      stamps.push({ x: tx, y: ty, text: ev.label, col: CORAL, life: 1.45, max: 1.45, rot: -0.15 }); shake = Math.max(shake, 19); GameAudio.bomb(); fxBeat = fast ? 0.36 : 0.58;
    }
  }

  function observe(a, t, delta) {
    if (a < 0 || t < 0 || a === t || players[a].role === "LORD") return;
    let s = 0;
    if (players[t].role === "LORD") s = delta;
    else {
      const avg = players.reduce((acc, p) => acc + p.guess[t], 0) / 4;
      if (Math.abs(avg) > 0.35) s = delta * Math.sign(avg) * 0.55;
    }
    if (s) players.forEach((p) => { p.guess[a] = Math.max(-2.5, Math.min(2.5, p.guess[a] + s)); });
  }
  function hostil(me, t) {
    if (me.seat === t.seat || !t.alive) return -999;
    const g = me.guess[t.seat], low = t.hp <= 1 ? 0.9 : t.hp === 2 ? 0.35 : 0;
    if (me.role === "LORD") return g < -0.2 ? 2 - g + low : g > 0.5 ? -2 - g : 0.4;
    if (me.role === "LOYAL") return t.role === "LORD" ? -10 : g < -0.2 ? 2.1 - g + low : 0.8;
    if (me.role === "REBEL") return t.role === "LORD" ? 3.2 + low * 1.4 : g > 0.4 ? 1.5 + g + low : -0.2;
    const alive = players.filter((p) => p.alive).length;
    if (alive <= 2) return t.role === "LORD" ? 4 + low : 2;
    if (t.role === "LORD") return t.hp >= 4 ? 0.8 : -2.6;
    return 1 + t.hp * 0.4 + t.hand.length * 0.3;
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
  const asPeach = (me, c, dying) => c.def.id === "peach" || (dying && c.def.id === "wine" && me.seat === resp?.seat) || (dying && me.gen.id === "suwen" && isRed(c));
  const needsTarget = (c) => ["sha","dismantle","snatch","duel","indulge","fire","swap_hand"].includes(c.def.id) || (players[turnSeat]?.human && !["peach","wine","draw2","garden","barbarian","arrows","nullify","scan"].includes(c.def.id) && c.def.kind !== "EQUIP" && asSha(players[turnSeat], c));
  const validTgt = (me, c, ts) => {
    const t = players[ts]; if (!t?.alive || ts === me.seat) return false;
    const id = c.def.id;
    if (id === "sha" || (!["dismantle","snatch","duel","indulge","fire","swap_hand","peach","dodge"].includes(id) && asSha(me, c))) return canSha(me, ts);
    if (id === "dismantle") return t.hand.length + eqList(t).length + t.judges.length > 0;
    if (id === "snatch") return dist(me.seat, ts) <= 1 && t.hand.length + eqList(t).length > 0;
    if (id === "duel") return true;
    if (id === "indulge") return !t.judges.length;
    if (id === "fire") return t.hand.length > 0;
    if (id === "swap_hand") return t.hand.length > 0 && me.hand.length >= 2;
    return false;
  };
  const eqList = (p) => [p.eq.w, p.eq.a, p.eq.hp, p.eq.hm].filter(Boolean);
  const removeEq = (p, c) => { for (const k of ["w","a","hp","hm"]) if (p.eq[k] === c) { p.eq[k] = null; return; } };
  const discard = (p, c) => { p.hand = p.hand.filter((x) => x !== c); removeEq(p, c); discardPile.push(c); };
  function drawOne() {
    if (!drawPile.length) {
      if (!discardPile.length) return null;
      drawPile = discardPile.sort(() => Math.random() - 0.5); discardPile = [];
      pushFx("STAMP", -1, -1, null, "星仓重洗", BRASS);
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
    pushFx("TETHER", victim.seat, actor.seat, c, "牵引", CYAN);
    observe(actor.seat, victim.seat, -1);
  }
  const say = (p, t) => { p.bubble = t; p.bTimer = 1.9; };

  function checkOver() {
    if (gameOver) return true;
    const lord = players.find((p) => p.role === "LORD");
    const rebels = players.filter((p) => p.alive && p.role === "REBEL").length;
    const spies = players.filter((p) => p.alive && p.role === "SPY").length;
    let winRole = null;
    if (!lord?.alive) { winRole = (rebels === 0 && spies === 1) ? "SPY" : "REBEL"; winnerText = winRole === "SPY" ? "独行客胜 · 独揽星门" : "叛军胜 · 夺舰改航"; }
    else if (rebels === 0 && spies === 0) { winRole = "LORD"; winnerText = "船长胜 · 航道平定"; }
    if (winRole) {
      gameOver = true; phase = "OVER"; players.forEach((p) => p.revealed = true);
      localStorage.setItem("ym_card_games", String(Number(localStorage.getItem("ym_card_games") || 0) + 1)); onStats();
      const me = players[0], win = me.role === winRole;
      setTimeout(() => {
        if (!gameOver) return;
        if (win) GameAudio.win(); else GameAudio.invalid();
        onModal({ seal: "终", title: winnerText, body: `你的身份：${ROLES[me.role].label}（${me.gen.name} · ${me.gen.ship}）\n${players.map(p => `${p.gen.name}(${ROLES[p.role].seal})`).join("  ")}`, actions: [["再来一航", startNew], ["返回大厅", () => window.AppNav.home()]] });
      }, 900);
      return true;
    }
    return false;
  }

  function applyDamage(src, ts, dmg, card) {
    const t = players[ts]; if (!t.alive) return;
    t.hp -= dmg; say(t, t.gen.qHurt);
    pushFx("HURT", src, ts, card, `-${dmg}`, CORAL);
    logMsg(`${tag(ts)} 受 ${dmg} 伤（余 ${Math.max(0, t.hp)}）`);
    if (t.hp > 0) {
      if (t.gen.id === "linzhou") drawCards(ts, t.role === "LORD" ? 2 : 1);
      else if (t.gen.id === "shenmo" && src >= 0 && players[src].alive) steal(t, players[src]);
    }
    while (t.hp <= 0 && t.alive) {
      if (!t.human) {
        const selfP = t.hand.find((c) => c.def.id === "peach" || c.def.id === "wine" || (t.gen.id === "suwen" && isRed(c)));
        if (selfP) { discard(t, selfP); t.hp++; pushFx("HEAL", ts, ts, selfP, "紧急修复+1"); continue; }
      }
      let saved = false;
      for (const ps of players) {
        if (!ps.alive || ps.human || ps.seat === ts) continue;
        if (hostil(ps, t) >= -1.2) continue;
        const p = ps.hand.find((c) => c.def.id === "peach" || (ps.gen.id === "suwen" && isRed(c)));
        if (p) { discard(ps, p); t.hp++; pushFx("HEAL", ps.seat, ts, p, "救回!"); observe(ps.seat, ts, 2); saved = true; break; }
      }
      if (saved) continue;
      const hu = players[0];
      if (hu.human && hu.alive && hu.hand.some((c) => asPeach(hu, c, hu.seat === ts)) && phase !== "NEED_PEACH") {
        phase = "NEED_PEACH"; resp = { seat: 0, src, need: 1, prompt: `${tag(ts)} 濒毁，是否出【修复】相救？`, ok: () => { t.hp++; pushFx("HEAL", 0, ts, null, "救回!"); observe(0, ts, 2); }, fail: () => kill(src, ts) };
        return;
      }
      kill(src, ts); return;
    }
  }

  function kill(k, v) {
    const vp = players[v]; if (!vp.alive) return;
    vp.alive = false; vp.revealed = true;
    pushFx("DEATH", k, v, null, `坠毁·${ROLES[vp.role].label}`, CORAL);
    logMsg(`${tag(v)} 坠毁（${ROLES[vp.role].label}）`);
    [...vp.hand, ...eqList(vp)].forEach((c) => discard(vp, c));
    if (checkOver()) return;
    if (k >= 0 && players[k].alive && vp.role === "REBEL") drawCards(k, 3);
  }

  function aiNullifyNeg(t, trick) {
    for (const p of players) {
      if (!p.alive || p.human) continue;
      const nu = p.hand.find((c) => c.def.id === "nullify");
      if (nu && (p.seat === t.seat || (hostil(p, t) < -1 && (t.hp <= 2 || t.role === "LORD")))) {
        discard(p, nu); pushFx("SHIELD", p.seat, t.seat, nu, "干扰截断!", CYAN); logMsg(`${tag(p.seat)} 干扰【${trick.def.name}】`); return true;
      }
    }
    return false;
  }

  function askDodge(t, src, need, card, ok, fail) {
    if (t.human && t.hand.some((c) => asDodge(t, c))) {
      phase = "NEED_DODGE"; resp = { seat: 0, src, need, prompt: need > 1 ? `铁岳重炮：请出 ${need} 张【护盾】` : "请打出【护盾】抵消", ok, fail }; return;
    }
    const used = [];
    for (let i = 0; i < need; i++) { const d = t.hand.find((c) => asDodge(t, c) && !used.includes(c)); if (!d) break; used.push(d); }
    if (used.length === need) { used.forEach((d) => discard(t, d)); pushFx("DODGE", t.seat, t.seat, used[0], "护盾", CYAN); if (t.gen.id === "baisun") drawCards(t.seat, 1); ok?.(); }
    else fail?.();
  }
  function askSha(t, src, need, card, ok, fail) {
    if (t.human && t.hand.some((c) => asSha(t, c))) {
      phase = "NEED_SHA"; resp = { seat: 0, src, need, prompt: need > 1 ? `请出 ${need} 张【脉冲】` : "请打出【脉冲】响应", ok, fail }; return;
    }
    const used = [];
    for (let i = 0; i < need; i++) { const d = t.hand.find((c) => asSha(t, c) && !used.includes(c)); if (!d) break; used.push(d); }
    if (used.length === need) { used.forEach((d) => discard(t, d)); pushFx("LASER", t.seat, src, used[0], "反击", CORAL); ok?.(); }
    else fail?.();
  }
  const restore = (actor) => { if (!gameOver && !["NEED_DODGE","NEED_SHA","NEED_PEACH"].includes(phase)) phase = actor.human ? "PLAY" : "AI"; };

  function useSha(me, ts, card) {
    const t = players[ts]; discard(me, card); me.shaUsed++;
    const dmg = me.drunk ? 2 : 1; me.drunk = false;
    observe(me.seat, ts, -1); say(me, me.gen.qPlay);
    pushFx("LASER", me.seat, ts, card, dmg > 1 ? "超载脉冲!" : "脉冲", CORAL);
    logMsg(`${tag(me.seat)} 对 ${tag(ts)} 发射【${card.def.name}】`);
    const ign = me.eq.w?.def.id === "qingfeng" || (me.gen.id === "tieyue" && me.shaUsed === 1);
    if (!ign && t.eq.a?.def.id === "renwang" && !isRed(card)) { pushFx("SHIELD", ts, ts, t.eq.a, "偏导抵消", CYAN); restore(me); return; }
    let need = me.gen.id === "tieyue" ? 2 : 1;
    if (!ign && t.eq.a?.def.id === "bagua") {
      const j = drawOne(); if (j) { discardPile.push(j); if (isRed(j)) { need--; pushFx("SHIELD", ts, ts, j, "折射抵消", CYAN); } }
    }
    if (need <= 0) { restore(me); return; }
    askDodge(t, me.seat, need, card, () => restore(me), () => {
      if (me.gen.id === "chifeng") drawCards(me.seat, 1);
      if (me.gen.id === "tieyue" && me.shaUsed === 1 && me.hand.length <= 2) drawCards(me.seat, 1);
      applyDamage(me.seat, ts, dmg, card); restore(me);
    });
  }

  function useTrick(me, ts, card) {
    const t = players[ts], id = card.def.id; discard(me, card);
    if (aiNullifyNeg(t, card)) { restore(me); return; }
    observe(me.seat, ts, -1);
    if (id === "dismantle") {
      const pool = [...t.hand, ...eqList(t)];
      if (t.judges.length) { discardPile.push(t.judges.pop()); pushFx("TETHER", ts, -1, card, "拆锁", CYAN); }
      else if (pool.length) { const rm = pool[Math.floor(Math.random() * pool.length)]; discard(t, rm); pushFx("TETHER", ts, -1, rm, "拆解", "#5a6b82"); }
      logMsg(`${tag(me.seat)} 拆解 ${tag(ts)} 1 张牌`); restore(me);
    } else if (id === "snatch") { steal(me, t); logMsg(`${tag(me.seat)} 牵引夺走 ${tag(ts)} 1 张牌`); restore(me); }
    else if (id === "indulge") { t.judges.push(card); pushFx("STAMP", me.seat, ts, card, "锚定锁定", "#9c7b32"); restore(me); }
    else if (id === "swap_hand") {
      if (me.hand.length && t.hand.length) {
        const a = me.hand.splice(Math.floor(Math.random() * me.hand.length), 1)[0];
        const b = t.hand.splice(Math.floor(Math.random() * t.hand.length), 1)[0];
        me.hand.push(b); t.hand.push(a); pushFx("SWAP", me.seat, ts, card, "相位互换", CYAN);
        logMsg(`${tag(me.seat)} 与 ${tag(ts)} 互换 1 张手牌`);
      }
      restore(me);
    } else if (id === "duel") {
      pushFx("DUEL", me.seat, ts, card, "对轰!", CORAL);
      askSha(t, me.seat, me.gen.id === "tieyue" ? 2 : 1, card, () => {
        const bk = me.hand.find((c) => asSha(me, c));
        if (bk) { discard(me, bk); pushFx("LASER", me.seat, ts, bk, "再击!", CORAL); applyDamage(me.seat, ts, 1, card); }
        else applyDamage(ts, me.seat, 1, card);
        restore(me);
      }, () => { applyDamage(me.seat, ts, 1, card); restore(me); });
    } else if (id === "fire") {
      if (t.hand.length) {
        const sh = t.hand[Math.floor(Math.random() * t.hand.length)];
        const m = me.hand.find((c) => c.suit === sh.suit);
        if (m) { discard(me, m); pushFx("FIRE", me.seat, ts, m, "日冕命中!", "#d96a34"); applyDamage(me.seat, ts, 1, card); }
        else pushFx("STAMP", me.seat, ts, sh, "未匹配", "#5d6b7e");
      }
      restore(me);
    }
  }

  function useAoe(me, card) {
    const isAr = card.def.id === "arrows"; discard(me, card);
    pushFx(isAr ? "METEOR" : "WAVE", me.seat, -1, card, isAr ? "流星雨!" : "引力震!", isAr ? "#d96a34" : CORAL);
    logMsg(`${tag(me.seat)} 触发【${card.def.name}】`);
    for (let k = 1; k < 4; k++) {
      const ts = (me.seat + k) % 4;
      queue.push(() => {
        if (gameOver || !players[ts].alive) return;
        if (aiNullifyNeg(players[ts], card)) return;
        if (isAr) askDodge(players[ts], me.seat, 1, card, null, () => applyDamage(me.seat, ts, 1, card));
        else askSha(players[ts], me.seat, 1, card, null, () => applyDamage(me.seat, ts, 1, card));
      });
    }
    queue.push(() => restore(me));
  }

  function beginTurn(seat) {
    if (checkOver()) return;
    while (!players[seat].alive) seat = (seat + 1) % 4;
    turnSeat = seat; const me = players[seat];
    me.shaUsed = 0; me.extraSha = 0; me.drunk = false; me.skillUsed = false;
    let skip = false;
    while (me.judges.length) {
      const j = me.judges.shift(), f = drawOne();
      if (f) {
        discardPile.push(f);
        if (me.gen.id === "shenmo" && !isRed(f)) drawCards(seat, 1);
        const ok = f.suit === "H";
        pushFx("STAMP", seat, seat, f, ok ? "锚定·解除" : "锚定·锁定", ok ? EMERALD : CORAL);
        if (!ok) skip = true;
      }
      discardPile.push(j);
    }
    const dn = 2 + (round >= 14 ? 1 : 0);
    if (me.gen.id === "luyuan") {
      let st = 0;
      for (const p of players) if (st < 1 && p.alive && p.seat !== seat && (p.hand.length + eqList(p).length) && (me.human || hostil(me, p) > 0.1)) { steal(me, p); st++; }
      drawCards(seat, Math.max(1, dn - st));
    } else drawCards(seat, dn);
    if (skip) { endTurn(); return; }
    phase = me.human ? "PLAY" : "AI";
  }

  function endTurn() {
    const p = players[turnSeat];
    const lim = Math.max(0, p.hp) + (p.gen.id === "tieyue" ? 1 : 0);
    while (p.hand.length > lim) { p.hand.sort((a, b) => a.def.ai - b.def.ai); discard(p, p.hand[0]); }
    if (p.alive && p.gen.id === "baisun" && p.hand.length <= 1) drawCards(p.seat, 1);
    if (checkOver()) return;
    const nxt = (turnSeat + 1) % 4; if (nxt === 0) round++;
    beginTurn(nxt);
  }

  function stepAi() {
    const me = players[turnSeat]; if (!me.alive) { endTurn(); return; }
    if (me.hp < me.maxHp) {
      const pch = me.hand.find((c) => c.def.id === "peach");
      if (pch) { discard(me, pch); me.hp++; pushFx("HEAL", me.seat, me.seat, pch, "+1"); return; }
    }
    if (!me.skillUsed) {
      if (me.gen.id === "jiangheng" && me.hand.length >= 2) {
        const n = Math.min(2, me.hand.length), rem = me.hand.length - n;
        me.hand.sort((a, b) => a.def.ai - b.def.ai); for (let i = 0; i < n; i++) discard(me, me.hand[0]);
        drawCards(me.seat, n >= 2 && rem <= 1 ? n + 1 : n); me.skillUsed = true; pushFx("STAMP", me.seat, me.seat, null, "整备", BRASS); return;
      }
      if (me.gen.id === "suwen") {
        const red = me.hand.find((c) => isRed(c) && c.def.id !== "peach");
        const inj = players.find((p) => p.alive && p.hp < p.maxHp && (p.seat === me.seat || hostil(me, p) < 0));
        if (red && inj) { discard(me, red); inj.hp++; if (inj.seat !== me.seat || me.hand.length <= 2) drawCards(me.seat, 1); me.skillUsed = true; pushFx("HEAL", me.seat, inj.seat, red, "急救+1"); return; }
      }
      if (me.gen.id === "xingzhuo") {
        const red = me.hand.find((c) => isRed(c) && c.def.id !== "peach");
        const tgt = players.filter((p) => p.alive && p.seat !== me.seat && dist(me.seat, p.seat) <= 2).sort((a, b) => hostil(me, b) - hostil(me, a))[0];
        if (red && tgt && hostil(me, tgt) > 0.5) { discard(me, red); me.skillUsed = true; pushFx("FIRE", me.seat, tgt.seat, red, "灼心", "#d96a34"); applyDamage(me.seat, tgt.seat, 1, null); return; }
      }
    }
    const eq = me.hand.find((c) => c.def.kind === "EQUIP" && ((c.def.sub === "WEAPON" && !me.eq.w) || (c.def.sub === "ARMOR" && !me.eq.a) || (c.def.sub === "HORSE_PLUS" && !me.eq.hp) || (c.def.sub === "HORSE_MINUS" && !me.eq.hm)));
    if (eq) { me.hand = me.hand.filter((x) => x !== eq); me.eq[eq.def.sub === "WEAPON" ? "w" : eq.def.sub === "ARMOR" ? "a" : eq.def.sub === "HORSE_PLUS" ? "hp" : "hm"] = eq; pushFx("STAMP", me.seat, me.seat, eq, `装配·${eq.def.name}`, BRASS); logMsg(`${tag(me.seat)} 装配【${eq.def.name}】`); return; }
    const d2 = me.hand.find((c) => c.def.id === "draw2");
    if (d2) { discard(me, d2); pushFx("STAMP", me.seat, me.seat, d2, "补给 +2", CYAN); drawCards(me.seat, 2); logMsg(`${tag(me.seat)} 补给摸 2 张`); return; }
    const sc = me.hand.find((c) => c.def.id === "scan");
    if (sc) { discard(me, sc); me.extraSha++; pushFx("STAMP", me.seat, me.seat, sc, "星图扫描", BRASS); drawCards(me.seat, 1); return; }
    const gdn = me.hand.find((c) => c.def.id === "garden");
    if (gdn && me.hp < me.maxHp) { discard(me, gdn); players.forEach((p) => { if (p.alive && p.hp < p.maxHp) p.hp++; }); pushFx("HEAL", me.seat, -1, gdn, "共鸣 +1"); return; }

    const enemies = players.filter((p) => p.alive && p.seat !== me.seat).sort((a, b) => hostil(me, b) - hostil(me, a));
    const best = enemies[0];
    if (best && hostil(me, best) > 0.3) {
      const tr = me.hand.find((c) => ["snatch","dismantle","indulge","duel","fire","swap_hand"].includes(c.def.id) && validTgt(me, c, best.seat));
      if (tr) { useTrick(me, best.seat, tr); return; }
      const aoe = me.hand.find((c) => ["barbarian","arrows"].includes(c.def.id));
      if (aoe && me.hand.length >= 2) { useAoe(me, aoe); return; }
    }
    const shaT = enemies.find((p) => canSha(me, p.seat) && hostil(me, p) > 0.2);
    if (shaT) {
      const wn = me.hand.find((c) => c.def.id === "wine");
      if (wn && !me.drunk && me.hand.some((c) => asSha(me, c))) { discard(me, wn); me.drunk = true; pushFx("OVERLOAD", me.seat, me.seat, wn, "超载+1", BRASS); return; }
      const atk = me.hand.find((c) => c.def.id === "sha") || (me.gen.id === "chifeng" ? me.hand.find((c) => isRed(c) && !["peach","dodge"].includes(c.def.id)) : null) || (me.gen.id === "baisun" && me.hand.filter((c) => c.def.id === "dodge").length >= 2 ? me.hand.find((c) => c.def.id === "dodge") : null);
      if (atk) { useSha(me, shaT.seat, atk); return; }
    }
    endTurn();
  }

  function startNew() {
    drawPile = buildDeck(); discardPile = []; logs = [];
    flying = []; beams = []; waves = []; meteors = []; stamps = []; sparks = [];
    queue = []; fxQueue = []; showcase = null; resp = null;
    selected = null; skillMode = false; gameOver = false; round = 1; aiTimer = 0.72; fxBeat = 0;
    const rList = ["LORD","REBEL","REBEL","SPY"].sort(() => Math.random() - 0.5);
    const gList = [...GENERALS].sort(() => Math.random() - 0.5);
    players = [0,1,2,3].map((i) => ({
      seat: i, human: i === 0, role: rList[i], gen: gList[i],
      hp: gList[i].hp + (rList[i] === "LORD" ? 1 : 0), maxHp: gList[i].hp + (rList[i] === "LORD" ? 1 : 0),
      alive: true, hand: [], eq: { w: null, a: null, hp: null, hm: null }, judges: [],
      shaUsed: 0, extraSha: 0, drunk: false, skillUsed: false, revealed: rList[i] === "LORD",
      guess: [0,0,0,0], bubble: "", bTimer: 0, shake: 0, flash: 0, heal: 0, shield: 0, dodge: 0
    }));
    for (let i = 0; i < 4; i++) drawCards(i, 4, false);
    const lord = players.find((p) => p.role === "LORD").seat;
    logMsg(`开航！船长为 ${tag(lord)}，星门争夺开始。`);
    beginTurn(lord); GameAudio.card();
  }

  function rr(x, y, w, h, r) {
    ctx.beginPath(); ctx.moveTo(x + r, y);
    ctx.arcTo(x + w, y, x + w, y + h, r); ctx.arcTo(x + w, y + h, x, y + h, r);
    ctx.arcTo(x, y + h, x, y, r); ctx.arcTo(x, y, x + w, y, r); ctx.closePath();
  }
  function seal(cx, cy, sz, txt, col, filled = true) {
    rr(cx - sz / 2, cy - sz / 2, sz, sz, sz * 0.18);
    if (filled) { ctx.fillStyle = col; ctx.fill(); ctx.strokeStyle = "rgba(245,239,226,0.55)"; ctx.lineWidth = 1.8; rr(cx - sz * 0.39, cy - sz * 0.39, sz * 0.78, sz * 0.78, sz * 0.1); ctx.stroke(); ctx.fillStyle = IVORY; }
    else { ctx.fillStyle = "rgba(16,25,41,0.9)"; ctx.fill(); ctx.strokeStyle = col; ctx.lineWidth = 3; ctx.stroke(); ctx.fillStyle = col; }
    ctx.textAlign = "center"; ctx.textBaseline = "middle";
    ctx.font = `bold ${txt.length === 1 ? sz * 0.56 : sz * 0.36}px "SimSun",serif`; ctx.fillText(txt, cx, cy + 1);
  }
  function drawShip(cx, cy, sz, shape, col) {
    ctx.save(); ctx.translate(cx, cy);
    ctx.fillStyle = "rgba(247,202,116,0.58)"; ctx.beginPath(); ctx.arc(-sz * 0.44, 0, sz * 0.14, 0, Math.PI * 2); ctx.fill();
    ctx.fillStyle = col; ctx.strokeStyle = IVORY; ctx.lineWidth = 1.8;
    ctx.beginPath();
    if (shape === "striker" || shape === "interceptor") {
      ctx.moveTo(sz * 0.48, 0); ctx.lineTo(-sz * 0.28, -sz * 0.36); ctx.lineTo(-sz * 0.12, 0); ctx.lineTo(-sz * 0.28, sz * 0.36); ctx.closePath();
    } else if (shape === "dread" || shape === "tender") {
      rr(-sz * 0.38, -sz * 0.28, sz * 0.78, sz * 0.56, sz * 0.1);
    } else if (shape === "corona") {
      ctx.arc(0, 0, sz * 0.28, 0, Math.PI * 2);
    } else {
      ctx.moveTo(sz * 0.46, 0); ctx.lineTo(sz * 0.08, -sz * 0.26); ctx.lineTo(-sz * 0.38, -sz * 0.22);
      ctx.lineTo(-sz * 0.30, 0); ctx.lineTo(-sz * 0.38, sz * 0.22); ctx.lineTo(sz * 0.08, sz * 0.26); ctx.closePath();
    }
    ctx.fill(); ctx.stroke();
    ctx.fillStyle = IVORY; ctx.beginPath(); ctx.arc(sz * 0.08, 0, sz * 0.1, 0, Math.PI * 2); ctx.fill();
    ctx.restore();
  }
  function drawDarkBtn(r, label, bg, fg = IVORY) {
    ctx.fillStyle = bg; rr(r.x, r.y, r.w, r.h, 11); ctx.fill();
    ctx.strokeStyle = BRASS; ctx.lineWidth = 2; ctx.stroke();
    ctx.fillStyle = fg; ctx.font = `bold 16px "Microsoft YaHei",sans-serif`;
    ctx.textAlign = "center"; ctx.textBaseline = "middle"; ctx.fillText(label, r.x + r.w / 2, r.y + r.h / 2 + 1);
  }
  function drawCard(r, c, hl) {
    ctx.fillStyle = "rgba(6,10,18,0.45)"; rr(r.x + 2, r.y + 5, r.w, r.h, 10); ctx.fill();
    ctx.fillStyle = IVORY; rr(r.x, r.y, r.w, r.h, 10); ctx.fill();
    ctx.strokeStyle = hl ? BRASS : "#202a3a"; ctx.lineWidth = hl ? 3.2 : 2; ctx.stroke();
    ctx.strokeStyle = c.def.color + "66"; ctx.lineWidth = 1.4; rr(r.x + 5, r.y + 5, r.w - 10, r.h - 10, 7); ctx.stroke();
    ctx.fillStyle = SUITS[c.suit].c; ctx.textAlign = "left"; ctx.textBaseline = "top";
    ctx.font = `bold 14px system-ui,sans-serif`; ctx.fillText(SUITS[c.suit].g + rankLbl(c.rank), r.x + 8, r.y + 7);
    ctx.fillStyle = c.def.color; ctx.textAlign = "center"; ctx.textBaseline = "middle";
    ctx.font = `bold ${c.def.name.length <= 2 ? 25 : 16}px "SimSun",serif`; ctx.fillText(c.def.name, r.x + r.w / 2, r.y + r.h * 0.48);
    seal(r.x + r.w / 2, r.y + r.h - 22, 22, c.def.seal, c.def.color);
  }
  function isTargetable(s) {
    const me = players[0]; if (!players[s].alive || phase !== "PLAY" || turnSeat !== 0) return false;
    if (skillMode) {
      if (me.gen.id === "zhouning") return s !== 0 && selected;
      if (me.gen.id === "xingzhuo") return s !== 0 && selected && isRed(selected) && dist(0, s) <= 2;
      if (me.gen.id === "suwen") return selected && isRed(selected) && players[s].hp < players[s].maxHp;
      return false;
    }
    return selected && validTgt(me, selected, s);
  }
  const isHl = (c) => {
    const me = players[0];
    if (phase === "NEED_DODGE") return asDodge(me, c);
    if (phase === "NEED_SHA") return asSha(me, c);
    if (phase === "NEED_PEACH") return asPeach(me, c, true);
    if (phase === "PLAY" && turnSeat === 0) return c.def.id === "peach" ? me.hp < me.maxHp : c.def.id === "wine" ? !me.drunk : true;
    return false;
  };

  function draw() {
    ctx.save();
    ctx.fillStyle = "#0e1626"; ctx.fillRect(0, 0, W, H);
    if (spaceImg.complete && spaceImg.naturalWidth) { ctx.drawImage(spaceImg, 0, 0, W, H); }
    stars.forEach((s) => {
      const a = 0.35 + 0.55 * (0.5 + 0.5 * Math.sin(time * s.sp + s.ph));
      ctx.fillStyle = s.col; ctx.globalAlpha = a; ctx.beginPath(); ctx.arc(s.x * W, s.y * H, s.r, 0, Math.PI * 2); ctx.fill();
    });
    ctx.globalAlpha = 1;
    // 右上柔和带环行星
    ctx.save(); ctx.translate(W * 0.87, H * 0.16);
    ctx.fillStyle = "rgba(209,147,53,0.16)"; ctx.beginPath(); ctx.arc(0, 0, 82, 0, Math.PI * 2); ctx.fill();
    ctx.fillStyle = "#2b435e"; ctx.beginPath(); ctx.arc(0, 0, 56, 0, Math.PI * 2); ctx.fill();
    ctx.fillStyle = "#3f6180"; ctx.beginPath(); ctx.arc(-9, -8, 40, 0, Math.PI * 2); ctx.fill();
    ctx.rotate(-0.36); ctx.strokeStyle = "rgba(232,200,132,0.4)"; ctx.lineWidth = 2.6;
    ctx.beginPath(); ctx.ellipse(0, 0, 88, 20, 0, 0, Math.PI * 2); ctx.stroke();
    ctx.restore();

    const sx = shake > 0.2 ? (Math.random() * 2 - 1) * shake : 0, sy = shake > 0.2 ? (Math.random() * 2 - 1) * shake : 0;
    ctx.translate(sx, sy);

    // 星盘轨道环
    const midX = W / 2, midY = H * 0.43;
    ctx.strokeStyle = "rgba(209,147,53,0.16)"; ctx.lineWidth = 1.6;
    ctx.beginPath(); ctx.arc(midX, midY, 224, 0, Math.PI * 2); ctx.stroke();
    ctx.save(); ctx.strokeStyle = "rgba(95,184,212,0.22)"; ctx.setLineDash([8, 10]); ctx.lineDashOffset = -time * 14;
    ctx.beginPath(); ctx.arc(midX, midY, 170, 0, Math.PI * 2); ctx.stroke(); ctx.restore();

    drawDarkBtn(btnLog, showLog ? "收战报" : "战报", showLog ? BRASS : "#1a283d", showLog ? "#141b29" : IVORY);
    drawDarkBtn(btnSpeed, fast ? "1.5x" : "1x", fast ? BRASS : "#1a283d", fast ? "#141b29" : IVORY);

    // 中央星仓牌堆
    ctx.fillStyle = "#1b2e48"; rr(midX - 166, midY - 48, 72, 102, 9); ctx.fill();
    ctx.strokeStyle = BRASS; ctx.lineWidth = 2.4; ctx.stroke();
    ctx.fillStyle = "#f3e2b8"; ctx.textAlign = "center"; ctx.textBaseline = "middle";
    ctx.font = `bold 18px "SimSun",serif`; ctx.fillText("星仓", midX - 130, midY - 8);
    ctx.font = `bold 15px system-ui`; ctx.fillText(String(drawPile.length), midX - 130, midY + 18);
    ctx.fillStyle = "#d5dce6"; ctx.font = `bold 15px "Microsoft YaHei",sans-serif`; ctx.textAlign = "left";
    ctx.fillText(`第 ${round} 轮 · 当前：${tag(turnSeat)}`, btnLog.x + btnLog.w + 18, btnLog.y + btnLog.h / 2 + 1);

    players.forEach((ps, s) => {
      const r = seats[s], isT = s === turnSeat, tgt = isTargetable(s);
      ctx.save();
      ctx.translate(ps.shake > 0 ? Math.sin(ps.shake * 36) * 7 * ps.shake : 0, 0);
      ctx.translate(ps.dodge > 0 ? Math.sin(ps.dodge * Math.PI) * 16 : 0, 0);
      ctx.fillStyle = ps.alive ? "rgba(24,38,60,0.9)" : "rgba(20,27,41,0.72)"; rr(r.x, r.y, r.w, r.h, 16); ctx.fill();
      ctx.strokeStyle = tgt ? CORAL : isT ? BRASS : "rgba(104,122,150,0.6)"; ctx.lineWidth = tgt || isT ? 4 : 2.2; ctx.stroke();
      if (ps.heal > 0.05) { ctx.strokeStyle = `rgba(78,178,133,${ps.heal * 0.85})`; ctx.lineWidth = 7 * ps.heal; rr(r.x - 3, r.y - 3, r.w + 6, r.h + 6, 18); ctx.stroke(); }
      if (ps.shield > 0.05) { ctx.strokeStyle = `rgba(95,184,212,${ps.shield * 0.85})`; ctx.lineWidth = 7 * ps.shield; rr(r.x - 3, r.y - 3, r.w + 6, r.h + 6, 18); ctx.stroke(); }
      if (ps.flash > 0.05) { ctx.fillStyle = `rgba(217,88,67,${ps.flash * 0.48})`; rr(r.x, r.y, r.w, r.h, 16); ctx.fill(); }
      drawShip(r.x + 38, r.y + 38, 42, ps.gen.shape, ps.gen.color);
      ctx.fillStyle = ps.alive ? IVORY : "#7b8799"; ctx.textAlign = "left"; ctx.textBaseline = "middle";
      ctx.font = `bold 19px "SimSun",serif`; ctx.fillText(ps.gen.name, r.x + 68, r.y + 28);
      const showR = ps.human || ps.revealed || !ps.alive;
      ctx.fillStyle = showR ? ROLES[ps.role].color : "#93a3b8";
      ctx.font = `bold 12.5px "Microsoft YaHei",sans-serif`;
      ctx.fillText(`${showR ? ROLES[ps.role].label : "暗置"} · 牌 ${ps.hand.length}`, r.x + 68, r.y + 50);
      for (let i = 0; i < ps.maxHp; i++) {
        ctx.beginPath(); ctx.arc(r.x + 22 + i * 20, r.y + 82, 6.4, 0, Math.PI * 2);
        ctx.fillStyle = i < ps.hp ? (ps.hp === 1 ? CORAL : EMERALD) : "rgba(245,239,226,0.2)"; ctx.fill();
        ctx.strokeStyle = "rgba(245,239,226,0.75)"; ctx.lineWidth = 1.5; ctx.stroke();
      }
      const eq = [ps.eq.w?.def.seal, ps.eq.a?.def.seal, ps.eq.hp ? "+1" : "", ps.eq.hm ? "-1" : "", ps.judges.length ? "锚" : ""].filter(Boolean).join(" ");
      if (eq && r.h >= 120) { ctx.fillStyle = "#9ed4e6"; ctx.font = `bold 13px sans-serif`; ctx.fillText("装：" + eq, r.x + 16, r.y + r.h - 22); }
      if (!ps.alive) { ctx.save(); ctx.translate(r.x + r.w / 2, r.y + r.h / 2); ctx.rotate(-0.22); seal(0, 0, 56, "毁", CORAL, false); ctx.restore(); }
      if (ps.bTimer > 0 && ps.alive) {
        const bx = r.x + r.w / 2, by = s === 2 ? r.y + r.h + 20 : r.y - 18;
        ctx.font = `bold 13px "Microsoft YaHei",sans-serif`;
        const bw = ctx.measureText(ps.bubble).width + 24;
        ctx.fillStyle = "rgba(245,239,226,0.95)"; rr(bx - bw / 2, by - 14, bw, 28, 7); ctx.fill();
        ctx.fillStyle = "#1a2233"; ctx.textAlign = "center"; ctx.fillText(ps.bubble, bx, by + 1);
      }
      ctx.restore();
    });

    if (selected && phase === "PLAY" && needsTarget(selected)) {
      const [fx, fy] = scenter(0);
      ctx.save(); ctx.strokeStyle = BRASS; ctx.lineWidth = 3.2; ctx.setLineDash([10, 7]); ctx.lineDashOffset = -time * 48;
      [1,2,3].forEach((s) => { if (isTargetable(s)) { const [tx, ty] = scenter(s); ctx.beginPath(); ctx.moveTo(fx, fy - 40); ctx.lineTo(tx, ty); ctx.stroke(); } });
      ctx.restore();
    }

    const me = players[0];
    if (me.gen.active && me.alive && phase === "PLAY" && turnSeat === 0) {
      drawDarkBtn(btnSkill, me.gen.active.name + (me.skillUsed ? "·已用" : ""), me.skillUsed ? "#283549" : skillMode ? CORAL : BRASS, me.skillUsed ? "#9aa8ba" : skillMode ? IVORY : "#141b29");
    }
    handSlots = [];
    if (me.alive && me.hand.length) {
      const sx0 = 314, ex0 = 1106, avail = ex0 - sx0, cnt = me.hand.length;
      const cw = Math.min(98, Math.max(68, (avail / Math.max(cnt, 4)) * 1.1));
      const ch = 148, step = cnt <= 1 ? 0 : Math.min(cw * 0.92, (avail - cw) / (cnt - 1));
      const ox = sx0 + (avail - (cw + step * (cnt - 1))) / 2;
      me.hand.forEach((c, i) => {
        const lift = c === selected ? 28 : isHl(c) ? 10 : 0;
        const r = { x: ox + i * step, y: 692 - ch - lift, w: cw, h: ch };
        handSlots.push({ c, r });
        if (c !== selected) drawCard(r, c, isHl(c));
      });
      handSlots.filter((hs) => hs.c === selected).forEach((hs) => drawCard(hs.r, hs.c, true));
    }

    let cap = "";
    if (["NEED_DODGE","NEED_SHA","NEED_PEACH"].includes(phase)) cap = resp.prompt;
    else if (skillMode && me.gen.active) cap = `【${me.gen.active.name}】${me.gen.active.text}`;
    else if (selected) cap = `【${selected.def.name}】${selected.def.rule}`;
    else if (phase === "PLAY" && turnSeat === 0) cap = "你的回合：点选牌后点「出牌」或目标飞船；亦可上滑打出";
    if (cap) {
      ctx.font = `bold 14.5px "Microsoft YaHei",sans-serif`;
      const bw = Math.min(720, ctx.measureText(cap).width + 36);
      ctx.fillStyle = "rgba(22,35,56,0.9)"; rr(W / 2 - bw / 2, 480, bw, 32, 9); ctx.fill();
      ctx.strokeStyle = resp ? CORAL : "rgba(209,147,53,0.65)"; ctx.lineWidth = 1.6; ctx.stroke();
      ctx.fillStyle = resp ? "#ffb2a3" : IVORY; ctx.textAlign = "center"; ctx.textBaseline = "middle";
      ctx.fillText(cap, W / 2, 496);
    }

    if (["NEED_DODGE","NEED_SHA","NEED_PEACH"].includes(phase)) {
      drawDarkBtn(btnPlay, "放弃", CORAL, IVORY);
      drawDarkBtn(btnEnd, "出所选", selected ? EMERALD : "#283549", selected ? "#0e1626" : "#9aa8ba");
    } else if (phase === "PLAY" && turnSeat === 0) {
      const okQ = selected && !needsTarget(selected) && !skillMode;
      drawDarkBtn(btnPlay, "出牌", okQ ? CORAL : "#283549", okQ ? IVORY : "#9aa8ba");
      drawDarkBtn(btnEnd, "结束回合", BRASS, "#141b29");
    }

    if (showLog) {
      ctx.fillStyle = "rgba(21,34,54,0.95)"; rr(214, 154, 246, 224, 14); ctx.fill();
      ctx.strokeStyle = BRASS; ctx.lineWidth = 2; ctx.stroke();
      ctx.fillStyle = "#e4e9f0"; ctx.textAlign = "left"; ctx.font = `bold 12.5px "Microsoft YaHei",sans-serif`;
      logs.forEach((m, i) => ctx.fillText("· " + m.slice(0, 18), 226, 178 + i * 22));
    }

    // 中央卡牌特写展示
    if (showcase) {
      const tt = Math.min(1, showcase.t), cx = midX + 38, cy = midY;
      const e = 1 - (1 - Math.min(1, tt / 0.25)) ** 3;
      const x = tt < 0.25 ? showcase.x0 + (cx - showcase.x0) * e : cx;
      const y = tt < 0.25 ? showcase.y0 + (cy - showcase.y0) * e : cy;
      const sc = tt < 0.25 ? 0.68 + 0.52 * e : (tt > 0.78 ? 1.18 - (tt - 0.78) * 1.1 : 1.18);
      const al = tt > 0.78 ? 1 - (tt - 0.78) / 0.22 : 1;
      ctx.save(); ctx.translate(x, y); ctx.scale(sc, sc); ctx.globalAlpha = al;
      ctx.fillStyle = showcase.col; ctx.globalAlpha = al * 0.35; rr(-50, -68, 100, 136, 14); ctx.fill();
      ctx.globalAlpha = al; drawCard({ x: -42, y: -60, w: 84, h: 120 }, showcase.card, true);
      ctx.restore();
      ctx.save(); ctx.globalAlpha = al; ctx.font = `bold 15px "Microsoft YaHei",sans-serif`;
      const bwC = ctx.measureText(showcase.caption).width + 28;
      ctx.fillStyle = "rgba(16,25,41,0.88)"; rr(cx - bwC / 2, cy + 72, bwC, 32, 9); ctx.fill();
      ctx.strokeStyle = BRASS; ctx.lineWidth = 1.6; ctx.stroke();
      ctx.fillStyle = "#ffe5ae"; ctx.textAlign = "center"; ctx.textBaseline = "middle";
      ctx.fillText(showcase.caption, cx, cy + 88); ctx.restore();
    }

    flying.forEach((f) => {
      const e = 1 - (1 - Math.min(1, f.t)) ** 3;
      const x = f.x0 + (f.x1 - f.x0) * e, y = f.y0 + (f.y1 - f.y0) * e - Math.sin(e * Math.PI) * 20;
      ctx.save(); ctx.translate(x, y); ctx.rotate(f.rot * (1 - e));
      if (f.card) drawCard({ x: -28, y: -40, w: 56, h: 80 }, f.card, false);
      else { ctx.fillStyle = "#1b2e48"; rr(-26, -38, 52, 76, 8); ctx.fill(); ctx.strokeStyle = BRASS; ctx.lineWidth = 2; ctx.stroke(); }
      ctx.restore();
    });
    beams.forEach((b) => {
      const a = Math.max(0, b.life / b.max);
      ctx.save(); ctx.lineCap = "round"; ctx.strokeStyle = b.col; ctx.globalAlpha = a * 0.65; ctx.lineWidth = b.w * 1.65 * a;
      ctx.beginPath(); ctx.moveTo(b.x1, b.y1);
      ctx.quadraticCurveTo((b.x1 + b.x2) / 2 + (b.kind === 1 ? 20 : 0), (b.y1 + b.y2) / 2 - (b.kind === 1 ? 30 : 0), b.x2, b.y2);
      ctx.stroke(); ctx.strokeStyle = "#fff8e6"; ctx.globalAlpha = a * 0.95; ctx.lineWidth = b.w * 0.65 * a; ctx.stroke(); ctx.restore();
    });
    meteors.forEach((m) => {
      const a = Math.max(0, m.life / m.max), mag = Math.hypot(m.vx, m.vy);
      ctx.save(); ctx.globalAlpha = a; ctx.strokeStyle = m.col; ctx.lineWidth = 6 * a; ctx.lineCap = "round";
      ctx.beginPath(); ctx.moveTo(m.x, m.y); ctx.lineTo(m.x - (m.vx / mag) * m.len, m.y - (m.vy / mag) * m.len); ctx.stroke();
      ctx.fillStyle = "#fff8e6"; ctx.beginPath(); ctx.arc(m.x, m.y, 4.8 * a, 0, Math.PI * 2); ctx.fill(); ctx.restore();
    });
    waves.forEach((wv) => {
      const t0 = 1 - Math.max(0, wv.life / wv.max), rad = wv.r0 + (wv.r1 - wv.r0) * (1 - (1 - t0) ** 3);
      ctx.save(); ctx.strokeStyle = wv.col; ctx.globalAlpha = (1 - t0) * 0.9; ctx.lineWidth = (1 - t0) * 6;
      ctx.beginPath();
      if (wv.hex) {
        for (let i = 0; i < 6; i++) { const ang = (60 * i + t0 * 35) * Math.PI / 180; const px = wv.x + Math.cos(ang) * rad, py = wv.y + Math.sin(ang) * rad; if (i === 0) ctx.moveTo(px, py); else ctx.lineTo(px, py); }
        ctx.closePath();
      } else ctx.arc(wv.x, wv.y, rad, 0, Math.PI * 2);
      ctx.stroke(); ctx.restore();
    });
    sparks.forEach((sp) => {
      const a = Math.max(0, sp.life / sp.max); ctx.fillStyle = sp.col; ctx.globalAlpha = a;
      ctx.beginPath(); ctx.arc(sp.x, sp.y, sp.sz * a, 0, Math.PI * 2); ctx.fill();
    });
    ctx.globalAlpha = 1;
    stamps.forEach((s) => {
      const t0 = 1 - Math.max(0, s.life / s.max);
      const sc = t0 < 0.16 ? 1.9 - (t0 / 0.16) * 0.95 : (t0 < 0.28 ? 0.95 + (t0 - 0.16) / 0.12 * 0.08 : 1.03);
      const al = t0 > 0.72 ? 1 - (t0 - 0.72) / 0.28 : 1;
      ctx.save(); ctx.translate(s.x, s.y); ctx.rotate(s.rot); ctx.scale(sc, sc); ctx.globalAlpha = al;
      const tw = Math.max(96, s.text.length * 26 + 30);
      ctx.fillStyle = "rgba(16,25,41,0.9)"; rr(-tw / 2, -25, tw, 50, 11); ctx.fill();
      ctx.strokeStyle = s.col; ctx.lineWidth = 3.5; ctx.stroke();
      ctx.fillStyle = "#fff4de"; ctx.font = `bold 23px "SimSun",serif`; ctx.textAlign = "center"; ctx.textBaseline = "middle";
      ctx.fillText(s.text, 0, 1); ctx.restore();
    });
    if (me.alive && me.hp <= 1 && !gameOver) {
      ctx.strokeStyle = `rgba(217,88,67,${0.22 + 0.16 * (0.5 + 0.5 * Math.sin(time * 6.5))})`;
      ctx.lineWidth = 24; ctx.strokeRect(0, 0, W, H);
    }
    ctx.restore();
  }

  function tick(ts) {
    const rawDt = Math.min(0.05, Math.max(0.001, (ts - lastT) / 1000)); lastT = ts; time += rawDt;
    shake = Math.max(0, shake - rawDt * 42);
    const dt = hitstop > 0 ? ((hitstop = Math.max(0, hitstop - rawDt)), 0) : rawDt;
    if (fxBeat > 0) fxBeat = Math.max(0, fxBeat - rawDt);
    if (fxBeat <= 0 && fxQueue.length) playFx(fxQueue.shift());

    if (!gameOver && !fxQueue.length && fxBeat <= 0) {
      if (queue.length && !["NEED_DODGE","NEED_SHA","NEED_PEACH"].includes(phase)) {
        aiTimer -= dt; if (aiTimer <= 0) { queue.shift()(); checkOver(); aiTimer = fast ? 0.35 : 0.6; }
      } else if (phase === "AI") {
        aiTimer -= dt; if (aiTimer <= 0) { stepAi(); checkOver(); aiTimer = fast ? 0.38 : 0.68; }
      }
    }
    players.forEach((p) => { p.shake = Math.max(0, p.shake - rawDt * 3.8); p.flash = Math.max(0, p.flash - rawDt * 4.2); p.heal = Math.max(0, p.heal - rawDt * 2.1); p.shield = Math.max(0, p.shield - rawDt * 2.1); p.dodge = Math.max(0, p.dodge - rawDt * 3.2); p.bTimer = Math.max(0, p.bTimer - rawDt); });
    if (showcase && (showcase.t += rawDt / showcase.dur) >= 1) showcase = null;
    flying = flying.filter((f) => (f.t += rawDt / f.dur) < 1);
    beams = beams.filter((b) => (b.life -= rawDt) > 0);
    waves = waves.filter((w) => (w.life -= rawDt) > 0);
    meteors = meteors.filter((m) => { m.life -= rawDt; m.x += m.vx * rawDt; m.y += m.vy * rawDt; return m.life > 0; });
    stamps = stamps.filter((s) => (s.life -= rawDt) > 0);
    sparks = sparks.filter((sp) => { sp.life -= rawDt; sp.x += sp.vx * rawDt; sp.y += sp.vy * rawDt; sp.vx *= 0.96; sp.vy *= 0.96; return sp.life > 0; });
    draw(); raf = requestAnimationFrame(tick);
  }

  const pt = (e) => { const r = canvas.getBoundingClientRect(); return [((e.clientX - r.left) * W) / r.width, ((e.clientY - r.top) * H) / r.height]; };
  const hitHand = (x, y) => { for (let i = handSlots.length - 1; i >= 0; i--) if (inRect(handSlots[i].r, x, y)) return handSlots[i].c; return null; };
  function playSelf(c) {
    const me = players[0];
    if (c.def.kind === "EQUIP") {
      me.hand = me.hand.filter((x) => x !== c);
      const k = c.def.sub === "WEAPON" ? "w" : c.def.sub === "ARMOR" ? "a" : c.def.sub === "HORSE_PLUS" ? "hp" : "hm";
      if (me.eq[k]) discardPile.push(me.eq[k]); me.eq[k] = c; pushFx("STAMP", 0, 0, c, `装配·${c.def.name}`, BRASS); return true;
    }
    if (c.def.id === "peach" && me.hp < me.maxHp) { discard(me, c); me.hp++; pushFx("HEAL", 0, 0, c, "+1"); return true; }
    if (c.def.id === "wine" && !me.drunk) { discard(me, c); me.drunk = true; pushFx("OVERLOAD", 0, 0, c, "超载+1", BRASS); return true; }
    if (c.def.id === "draw2") { discard(me, c); pushFx("STAMP", 0, 0, c, "补给 +2", CYAN); drawCards(0, 2); logMsg("你使用【补给】摸 2 张"); return true; }
    if (c.def.id === "scan") { discard(me, c); me.extraSha++; pushFx("STAMP", 0, 0, c, "星图扫描", BRASS); drawCards(0, 1); return true; }
    if (c.def.id === "garden") { discard(me, c); players.forEach((p) => { if (p.alive && p.hp < p.maxHp) p.hp++; }); pushFx("HEAL", 0, -1, c, "共鸣 +1"); return true; }
    if (c.def.id === "barbarian" || c.def.id === "arrows") { useAoe(me, c); return true; }
    return false;
  }

  function onUp(e) {
    if (gameOver) return;
    const [x, y] = pt(e);
    if (inRect(btnLog, x, y)) { showLog = !showLog; GameAudio.select(); return; }
    if (inRect(btnSpeed, x, y)) { fast = !fast; GameAudio.select(); return; }
    if (["NEED_DODGE","NEED_SHA","NEED_PEACH"].includes(phase)) {
      if (inRect(btnPlay, x, y)) { const f = resp.fail; resp = null; phase = "AI"; selected = null; f?.(); checkOver(); return; }
      const hit = hitHand(x, y);
      const chosen = inRect(btnEnd, x, y) ? selected : (hit && isHl(hit) && (hit === selected || downY - y > 35) ? hit : null);
      if (chosen && isHl(chosen)) {
        const me = players[0]; discard(me, chosen); selected = null;
        if (phase === "NEED_DODGE") { pushFx("DODGE", 0, 0, chosen, "护盾", CYAN); if (me.gen.id === "baisun") drawCards(0, 1); }
        else if (phase === "NEED_SHA") pushFx("LASER", 0, resp.src, chosen, "反击", CORAL);
        resp.need--; if (resp.need <= 0) { const ok = resp.ok; resp = null; phase = "AI"; ok?.(); checkOver(); }
      } else if (hit && isHl(hit)) { selected = hit; GameAudio.select(); }
      return;
    }
    if (phase !== "PLAY" || turnSeat !== 0) return;
    if (inRect(btnEnd, x, y)) { selected = null; skillMode = false; GameAudio.select(); endTurn(); aiTimer = 0.6; return; }
    const me = players[0];
    if (me.gen.active && inRect(btnSkill, x, y) && !me.skillUsed) {
      if (me.gen.id === "jiangheng" && me.hand.length) {
        const n = Math.min(2, me.hand.length), rem = me.hand.length - n;
        me.hand.sort((a, b) => a.def.ai - b.def.ai); for (let i = 0; i < n; i++) discard(me, me.hand[0]);
        drawCards(0, n >= 2 && rem <= 1 ? n + 1 : n); me.skillUsed = true; pushFx("STAMP", 0, 0, null, "整备", BRASS); return;
      }
      skillMode = !skillMode; GameAudio.select(); return;
    }
    if (inRect(btnPlay, x, y) && selected && !needsTarget(selected) && !skillMode) { if (playSelf(selected)) selected = null; else GameAudio.invalid(); return; }
    for (let s = 0; s < 4; s++) {
      if (inRect(seats[s], x, y)) {
        if (skillMode && selected && isTargetable(s)) {
          if (me.gen.id === "zhouning") { me.hand = me.hand.filter((c) => c !== selected); players[s].hand.push(selected); if (me.hp < me.maxHp) me.hp++; if (me.hand.length <= 2) drawCards(0, 1); pushFx("FLY", 0, s, selected, "补给", EMERALD); }
          else if (me.gen.id === "xingzhuo") { discard(me, selected); pushFx("FIRE", 0, s, selected, "灼心", "#d96a34"); applyDamage(0, s, 1, null); }
          else if (me.gen.id === "suwen") { discard(me, selected); players[s].hp++; if (s !== 0 || me.hand.length <= 2) drawCards(0, 1); pushFx("HEAL", 0, s, selected, "急救+1"); }
          me.skillUsed = true; skillMode = false; selected = null; return;
        }
        if (selected && validTgt(me, selected, s)) {
          const c = selected; selected = null;
          if (c.def.id === "sha" || (!["dismantle","snatch","duel","indulge","fire","swap_hand"].includes(c.def.id) && asSha(me, c))) useSha(me, s, c);
          else useTrick(me, s, c);
          return;
        }
      }
    }
    const hit = hitHand(x, y);
    if (hit) {
      if ((hit === selected || downY - y > 40) && !needsTarget(hit) && !skillMode) { if (playSelf(hit)) selected = null; else GameAudio.invalid(); }
      else { selected = selected === hit ? null : hit; GameAudio.select(); }
    } else selected = null;
  }

  return {
    init(cbModal, cbStats) {
      canvas = document.getElementById("card-canvas"); ctx = canvas.getContext("2d");
      onModal = cbModal; onStats = cbStats;
      canvas.addEventListener("pointerdown", (e) => { downY = pt(e)[1]; });
      canvas.addEventListener("pointerup", onUp);
      document.getElementById("card-new-game").onclick = () => { GameAudio.card(); startNew(); };
    },
    start() { startNew(); cancelAnimationFrame(raf); lastT = performance.now(); raf = requestAnimationFrame(tick); },
    stop() { cancelAnimationFrame(raf); },
  };
})();
