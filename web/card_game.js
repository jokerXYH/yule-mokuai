// 烽火四局 —— 横屏 4 人水墨策略卡牌网页交互预览（与原生安卓 CardEngine + CardGameView 同构）
window.CardGameModule = (() => {
  const { SUITS, ROLES, GENERALS, buildDeck } = window.CardData;
  const rankLbl = (r) => (r === 1 ? "A" : r === 11 ? "J" : r === 12 ? "Q" : r === 13 ? "K" : String(r));
  const isRed = (c) => !SUITS[c.suit].black;

  let canvas, ctx, raf = 0, lastT = 0, onModal = () => {}, onStats = () => {};
  let woodImg = new Image(), paperImg = new Image();
  woodImg.src = "assets/tex_desk_wood.png";
  paperImg.src = "assets/tex_xuan_paper.png";

  let players = [], drawPile = [], discardPile = [], logs = [], history = [];
  let turnSeat = 0, round = 1, phase = "PLAY", gameOver = false, winnerText = "";
  let resp = null, queue = [];
  let selected = null, skillMode = false, showLog = false, fast = false;
  let flying = [], slashes = [], stamps = [], parts = [];
  let aiTimer = 0.6, hitstop = 0, shake = 0, time = 0, downY = 0;

  const W = 1280, H = 720;
  const seats = [
    { x: 26, y: 518, w: 262, h: 174 },  // 0 我方
    { x: 1084, y: 248, w: 170, h: 196 }, // 1 右
    { x: 460, y: 24, w: 360, h: 112 },   // 2 上
    { x: 26, y: 248, w: 170, h: 196 },   // 3 左
  ];
  const btnSkill = { x: 26, y: 468, w: 126, h: 40 };
  const btnPlay = { x: 1130, y: 562, w: 124, h: 56 };
  const btnEnd = { x: 1130, y: 632, w: 124, h: 58 };
  const btnLog = { x: 26, y: 24, w: 94, h: 42 };
  const btnSpeed = { x: 1160, y: 24, w: 94, h: 42 };
  let handSlots = [];

  const scenter = (s) => s < 0 || s >= 4 ? [W / 2, H * 0.44] : [seats[s].x + seats[s].w / 2, seats[s].y + seats[s].h / 2];
  const inRect = (r, x, y) => x >= r.x && x <= r.x + r.w && y >= r.y && y <= r.y + r.h;
  const logMsg = (m) => { logs.push(m); if (logs.length > 9) logs.shift(); };
  const tag = (s) => (players[s].human ? "你·" : "") + players[s].gen.name;

  function addParts(x, y, col, cnt) {
    for (let i = 0; i < cnt; i++) {
      const a = Math.random() * Math.PI * 2, sp = 70 + Math.random() * 220;
      parts.push({ x, y, vx: Math.cos(a) * sp, vy: Math.sin(a) * sp - 40, sz: 4 + Math.random() * 5, life: 0.4 + Math.random() * 0.25, max: 0.65, col: i % 3 === 0 ? "#201b18" : col, rot: Math.random() * 6, vr: (Math.random() - 0.5) * 12 });
    }
  }
  function pushFx(type, from, to, card, label, col) {
    const [fx, fy] = scenter(from), [tx, ty] = scenter(to);
    if (card && type !== "FLY") { history.push(card); if (history.length > 3) history.shift(); }
    if (type === "FLY") { flying.push({ x0: fx, y0: fy, x1: tx, y1: ty, t: 0, dur: 0.34, card, rot: (Math.random() - 0.5) * 0.3 }); GameAudio.card(); }
    if (type === "SLASH") { slashes.push({ x1: fx, y1: fy, x2: tx, y2: ty, life: 0.3, max: 0.3, col }); addParts(tx, ty, col, 12); hitstop = Math.max(hitstop, 0.04); shake = Math.max(shake, 10); GameAudio.slash(); }
    if (type === "DODGE") { if (to >= 0) players[to].dodge = 1; stamps.push({ x: tx, y: ty, text: label, col, life: 0.65, max: 0.65, rot: -0.1 }); GameAudio.dodge(); }
    if (type === "STAMP") { stamps.push({ x: tx, y: ty, text: label, col, life: 0.85, max: 0.85, rot: (Math.random() - 0.5) * 0.2 }); addParts(tx, ty, col, 14); shake = Math.max(shake, 12); GameAudio.stamp(); }
    if (type === "HEAL") { if (to >= 0) players[to].heal = 1; stamps.push({ x: tx, y: ty, text: label || "+1", col: "#3e7057", life: 0.78, max: 0.78, rot: 0 }); GameAudio.heal(); }
    if (type === "HURT") { if (to >= 0) { players[to].shake = 1; players[to].flash = 1; } addParts(tx, ty, "#c1352b", 16); shake = Math.max(shake, 13); hitstop = Math.max(hitstop, 0.045); GameAudio.hurt(); }
    if (type === "DEATH") { stamps.push({ x: tx, y: ty, text: label, col: "#c1352b", life: 1.5, max: 1.5, rot: -0.18 }); addParts(tx, ty, "#201b18", 24); shake = Math.max(shake, 18); GameAudio.stamp(); }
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
  const canSha = (me, t) => players[t].alive && t !== me.seat && me.shaUsed < (me.eq.w?.def.id === "crossbow" ? 99 : me.gen.id === "guanyu" ? 2 : 1) && dist(me.seat, t) <= rangeOf(me);
  const asSha = (me, c) => c.def.id === "sha" || (me.gen.id === "guanyu" && isRed(c)) || (me.gen.id === "zhaoyun" && c.def.id === "dodge");
  const asDodge = (me, c) => c.def.id === "dodge" || (me.gen.id === "zhaoyun" && c.def.id === "sha");
  const asPeach = (me, c, dying) => c.def.id === "peach" || (dying && c.def.id === "wine" && me.seat === resp?.seat) || (dying && me.gen.id === "huatuo" && isRed(c));
  const needsTarget = (c) => ["sha","dismantle","snatch","duel","indulge","fire"].includes(c.def.id) || (players[turnSeat]?.human && !["peach","wine","draw2","garden","barbarian","arrows","nullify"].includes(c.def.id) && c.def.kind !== "EQUIP" && asSha(players[turnSeat], c));
  const validTgt = (me, c, ts) => {
    const t = players[ts]; if (!t?.alive || ts === me.seat) return false;
    const id = c.def.id;
    if (id === "sha" || (!["dismantle","snatch","duel","indulge","fire","peach","dodge"].includes(id) && asSha(me, c))) return canSha(me, ts);
    if (id === "dismantle") return t.hand.length + eqList(t).length + t.judges.length > 0;
    if (id === "snatch") return dist(me.seat, ts) <= 1 && t.hand.length + eqList(t).length > 0;
    if (id === "duel") return true;
    if (id === "indulge") return !t.judges.length;
    if (id === "fire") return t.hand.length > 0;
    return false;
  };
  const eqList = (p) => [p.eq.w, p.eq.a, p.eq.hp, p.eq.hm].filter(Boolean);
  const removeEq = (p, c) => { for (const k of ["w","a","hp","hm"]) if (p.eq[k] === c) { p.eq[k] = null; return; } };
  const discard = (p, c) => { p.hand = p.hand.filter((x) => x !== c); removeEq(p, c); discardPile.push(c); };
  function drawOne() {
    if (!drawPile.length) {
      if (!discardPile.length) return null;
      drawPile = discardPile.sort(() => Math.random() - 0.5); discardPile = [];
      pushFx("STAMP", -1, -1, null, "重洗牌堆", "#d18f2a");
    }
    return drawPile.pop();
  }
  function drawCards(s, n, fx = true) {
    for (let i = 0; i < n; i++) {
      const c = drawOne(); if (!c) break;
      players[s].hand.push(c);
      if (fx) pushFx("FLY", -1, s, c, "", "#faf5eb");
    }
  }
  function steal(actor, victim) {
    const pool = [...victim.hand, ...eqList(victim)];
    if (!pool.length) return;
    const c = pool[Math.floor(Math.random() * pool.length)];
    victim.hand = victim.hand.filter((x) => x !== c); removeEq(victim, c);
    actor.hand.push(c);
    pushFx("FLY", victim.seat, actor.seat, c, "夺", "#d18f2a");
    observe(actor.seat, victim.seat, -1);
  }
  const say = (p, t) => { p.bubble = t; p.bTimer = 1.9; };

  function checkOver() {
    if (gameOver) return true;
    const lord = players.find((p) => p.role === "LORD");
    const rebels = players.filter((p) => p.alive && p.role === "REBEL").length;
    const spies = players.filter((p) => p.alive && p.role === "SPY").length;
    let winRole = null;
    if (!lord?.alive) { winRole = (rebels === 0 && spies === 1) ? "SPY" : "REBEL"; winnerText = winRole === "SPY" ? "内奸独胜 · 笑到最后" : "反贼胜 · 倾覆王权"; }
    else if (rebels === 0 && spies === 0) { winRole = "LORD"; winnerText = "主忠胜 · 烽火平息"; }
    if (winRole) {
      gameOver = true; phase = "OVER"; players.forEach((p) => p.revealed = true);
      const games = Number(localStorage.getItem("ym_card_games") || 0) + 1;
      localStorage.setItem("ym_card_games", String(games)); onStats();
      const me = players[0], win = me.role === winRole || (winRole === "LORD" && me.role === "LOYAL");
      if (win) GameAudio.win(); else GameAudio.invalid();
      setTimeout(() => {
        if (!gameOver) return;
        onModal({
          seal: "终",
          title: winnerText,
          body: `你的身份：${ROLES[me.role].label}（${me.gen.name}）\n${players.map(p => `${p.gen.name}(${ROLES[p.role].seal})`).join("  ")}`,
          actions: [["再来一局", startNew], ["返回大厅", () => window.AppNav.home()]],
        });
      }, 650);
      return true;
    }
    return false;
  }

  function applyDamage(src, ts, dmg, card) {
    const t = players[ts]; if (!t.alive) return;
    t.hp -= dmg; say(t, t.gen.qHurt);
    pushFx("HURT", src, ts, card, `-${dmg}`, "#c1352b");
    logMsg(`${tag(ts)} 受 ${dmg} 伤（余 ${Math.max(0, t.hp)}）`);
    if (t.hp > 0) {
      if (t.gen.id === "caocao") drawCards(ts, 2 * dmg);
      else if (t.gen.id === "simayi" && src >= 0 && players[src].alive) steal(t, players[src]);
    }
    while (t.hp <= 0 && t.alive) {
      if (!t.human) {
        const selfP = t.hand.find((c) => c.def.id === "peach" || c.def.id === "wine" || (t.gen.id === "huatuo" && isRed(c)));
        if (selfP) { discard(t, selfP); t.hp++; pushFx("HEAL", ts, ts, selfP, "自救+1"); continue; }
      }
      let saved = false;
      for (const ps of players) {
        if (!ps.alive || ps.human || ps.seat === ts) continue;
        const okSave = (ps.role === "LOYAL" && t.role === "LORD") || hostil(ps, t) < -1.2;
        if (!okSave) continue;
        const p = ps.hand.find((c) => c.def.id === "peach" || (ps.gen.id === "huatuo" && isRed(c)));
        if (p) { discard(ps, p); t.hp++; pushFx("HEAL", ps.seat, ts, p, "救起!"); observe(ps.seat, ts, 2); saved = true; break; }
      }
      if (saved) continue;
      const hu = players[0];
      if (hu.human && hu.alive && hu.hand.some((c) => asPeach(hu, c, hu.seat === ts)) && phase !== "NEED_PEACH") {
        phase = "NEED_PEACH";
        resp = { seat: 0, src, need: 1, prompt: `${tag(ts)} 濒死，是否出【桃】相救？`,
          ok: () => { t.hp++; pushFx("HEAL", 0, ts, null, "救起!"); observe(0, ts, 2); },
          fail: () => kill(src, ts) };
        return;
      }
      kill(src, ts); return;
    }
  }

  function kill(k, v) {
    const vp = players[v]; if (!vp.alive) return;
    vp.alive = false; vp.revealed = true;
    pushFx("DEATH", k, v, null, `亡·${ROLES[vp.role].label}`, "#c1352b");
    logMsg(`${tag(v)} 阵亡（${ROLES[vp.role].label}）`);
    [...vp.hand, ...eqList(vp)].forEach((c) => discard(vp, c));
    if (checkOver()) return;
    if (k >= 0 && players[k].alive) {
      if (vp.role === "REBEL") drawCards(k, 3);
      else if (vp.role === "LOYAL" && players[k].role === "LORD") [...players[k].hand, ...eqList(players[k])].forEach((c) => discard(players[k], c));
    }
  }

  const findNullify = (p) => p.hand.find((c) => c.def.id === "nullify");
  function aiNullifyNeg(t, trick) {
    for (const p of players) {
      if (!p.alive || p.human) continue;
      const nu = findNullify(p);
      if (nu && (p.seat === t.seat || (hostil(p, t) < -1 && (t.hp <= 2 || t.role === "LORD")))) {
        discard(p, nu); pushFx("STAMP", p.seat, t.seat, nu, "无懈!", "#274c5e"); logMsg(`${tag(p.seat)} 无懈【${trick.def.name}】`); return true;
      }
    }
    return false;
  }

  function askDodge(t, src, need, card, ok, fail) {
    if (t.human && t.hand.some((c) => asDodge(t, c))) {
      phase = "NEED_DODGE"; resp = { seat: 0, src, need, prompt: need > 1 ? `吕布骁勇：请出 ${need} 张【闪】` : "请打出【闪】抵消", ok, fail }; return;
    }
    const used = [];
    for (let i = 0; i < need; i++) {
      const d = t.hand.find((c) => asDodge(t, c) && !used.includes(c));
      if (!d) break; used.push(d);
    }
    if (used.length === need) { used.forEach((d) => discard(t, d)); pushFx("DODGE", t.seat, t.seat, used[0], "闪", "#274c5e"); ok?.(); }
    else fail?.();
  }
  function askSha(t, src, need, card, ok, fail) {
    if (t.human && t.hand.some((c) => asSha(t, c))) {
      phase = "NEED_SHA"; resp = { seat: 0, src, need, prompt: need > 1 ? `请出 ${need} 张【杀】抵消` : "请打出【杀】抵消", ok, fail }; return;
    }
    const used = [];
    for (let i = 0; i < need; i++) {
      const d = t.hand.find((c) => asSha(t, c) && !used.includes(c));
      if (!d) break; used.push(d);
    }
    if (used.length === need) { used.forEach((d) => discard(t, d)); pushFx("SLASH", t.seat, src, used[0], "出杀", "#c1352b"); ok?.(); }
    else fail?.();
  }

  const restore = (actor) => { if (!gameOver && !["NEED_DODGE","NEED_SHA","NEED_PEACH"].includes(phase)) phase = actor.human ? "PLAY" : "AI"; };
  function useSha(me, ts, card) {
    const t = players[ts]; discard(me, card); me.shaUsed++;
    const dmg = me.drunk ? 2 : 1; me.drunk = false;
    observe(me.seat, ts, -1); say(me, me.gen.qPlay);
    pushFx("SLASH", me.seat, ts, card, dmg > 1 ? "酒杀!" : "杀", "#c1352b");
    logMsg(`${tag(me.seat)} 对 ${tag(ts)} 出【${card.def.name}】`);
    const ign = me.eq.w?.def.id === "qingfeng";
    if (!ign && t.eq.a?.def.id === "renwang" && !isRed(card)) { pushFx("STAMP", ts, ts, t.eq.a, "盾挡", "#274c5e"); restore(me); return; }
    let need = me.gen.id === "lvbu" ? 2 : 1;
    if (!ign && t.eq.a?.def.id === "bagua") {
      const j = drawOne(); if (j) { discardPile.push(j); if (isRed(j)) { need--; pushFx("DODGE", ts, ts, j, "阵闪", "#274c5e"); } }
    }
    if (need <= 0) { restore(me); return; }
    askDodge(t, me.seat, need, card, () => restore(me), () => { applyDamage(me.seat, ts, dmg, card); restore(me); });
  }

  function useTrick(me, ts, card) {
    const t = players[ts], id = card.def.id; discard(me, card);
    if (aiNullifyNeg(t, card)) { restore(me); return; }
    if (id === "dismantle") {
      observe(me.seat, ts, -1);
      const pool = [...t.hand, ...eqList(t)];
      if (t.judges.length) discardPile.push(t.judges.pop());
      else if (pool.length) { const rm = pool[Math.floor(Math.random() * pool.length)]; discard(t, rm); pushFx("FLY", ts, -1, rm, "弃", "#70655b"); }
      logMsg(`${tag(me.seat)} 拆除了 ${tag(ts)} 1 张牌`); restore(me);
    } else if (id === "snatch") { observe(me.seat, ts, -1); steal(me, t); logMsg(`${tag(me.seat)} 牵走了 ${tag(ts)} 1 张牌`); restore(me); }
    else if (id === "indulge") { observe(me.seat, ts, -1); t.judges.push(card); pushFx("STAMP", me.seat, ts, card, "乐", "#d18f2a"); restore(me); }
    else if (id === "duel") {
      observe(me.seat, ts, -1); logMsg(`${tag(me.seat)} 与 ${tag(ts)} 决斗！`);
      askSha(t, me.seat, me.gen.id === "lvbu" ? 2 : 1, card,
        () => {
          const bk = me.hand.find((c) => asSha(me, c));
          if (bk) { discard(me, bk); pushFx("SLASH", me.seat, ts, bk, "再杀", "#c1352b"); applyDamage(me.seat, ts, 1, card); }
          else applyDamage(ts, me.seat, 1, card);
          restore(me);
        }, () => { applyDamage(me.seat, ts, 1, card); restore(me); });
    } else if (id === "fire") {
      observe(me.seat, ts, -1);
      if (t.hand.length) {
        const sh = t.hand[Math.floor(Math.random() * t.hand.length)];
        const m = me.hand.find((c) => c.suit === sh.suit);
        if (m) { discard(me, m); pushFx("STAMP", me.seat, ts, m, "火攻!", "#c95b3c"); applyDamage(me.seat, ts, 1, card); }
      }
      restore(me);
    }
  }

  function useAoe(me, card) {
    const isAr = card.def.id === "arrows"; discard(me, card);
    pushFx("STAMP", me.seat, -1, card, isAr ? "万箭!" : "南蛮!", "#8c2119");
    logMsg(`${tag(me.seat)} 开启【${card.def.name}】`);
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
    me.shaUsed = 0; me.drunk = false; me.skillUsed = false;
    let skip = false;
    while (me.judges.length) {
      const j = me.judges.shift(), f = drawOne();
      if (f) {
        discardPile.push(f);
        if (me.gen.id === "simayi" && !isRed(f)) drawCards(seat, 1);
        const ok = f.suit === "H";
        pushFx("STAMP", seat, seat, f, ok ? "乐·无事" : "乐·中招", ok ? "#3e7057" : "#c1352b");
        if (!ok) skip = true;
      }
      discardPile.push(j);
    }
    const dn = me.gen.id === "zhouyu" ? 3 : 2;
    if (me.gen.id === "zhangliao") {
      let st = 0;
      for (const p of players) if (st < 2 && p.alive && p.seat !== seat && p.hand.length && (me.human || hostil(me, p) > 0.2)) { steal(me, p); st++; }
      drawCards(seat, Math.max(1, dn - st));
    } else drawCards(seat, dn);
    if (skip) { endTurn(); return; }
    phase = me.human ? "PLAY" : "AI";
  }

  function endTurn() {
    const p = players[turnSeat];
    while (p.hand.length > Math.max(0, p.hp)) {
      p.hand.sort((a, b) => a.def.ai - b.def.ai);
      discard(p, p.hand[0]);
    }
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
    if (!me.skillUsed && me.gen.id === "sunquan" && me.hand.length >= 2) {
      const n = Math.min(2, me.hand.length);
      me.hand.sort((a, b) => a.def.ai - b.def.ai);
      for (let i = 0; i < n; i++) discard(me, me.hand[0]);
      drawCards(me.seat, n + 1); me.skillUsed = true; pushFx("STAMP", me.seat, me.seat, null, "理牌", "#d18f2a"); return;
    }
    const eq = me.hand.find((c) => c.def.kind === "EQUIP" && ((c.def.sub === "WEAPON" && !me.eq.w) || (c.def.sub === "ARMOR" && !me.eq.a) || (c.def.sub === "HORSE_PLUS" && !me.eq.hp) || (c.def.sub === "HORSE_MINUS" && !me.eq.hm)));
    if (eq) {
      me.hand = me.hand.filter((x) => x !== eq);
      const key = eq.def.sub === "WEAPON" ? "w" : eq.def.sub === "ARMOR" ? "a" : eq.def.sub === "HORSE_PLUS" ? "hp" : "hm";
      me.eq[key] = eq; pushFx("FLY", me.seat, me.seat, eq, "装", "#d18f2a"); logMsg(`${tag(me.seat)} 装备【${eq.def.name}】`); return;
    }
    const d2 = me.hand.find((c) => c.def.id === "draw2");
    if (d2) { discard(me, d2); drawCards(me.seat, 2); logMsg(`${tag(me.seat)} 无中生有摸 2 张`); return; }
    const gdn = me.hand.find((c) => c.def.id === "garden");
    if (gdn && me.hp < me.maxHp) { discard(me, gdn); players.forEach((p) => { if (p.alive && p.hp < p.maxHp) p.hp++; }); pushFx("HEAL", me.seat, -1, gdn, "桃园"); return; }

    const enemies = players.filter((p) => p.alive && p.seat !== me.seat).sort((a, b) => hostil(me, b) - hostil(me, a));
    const best = enemies[0];
    if (best && hostil(me, best) > 0.3) {
      const tr = me.hand.find((c) => ["snatch","dismantle","indulge","duel","fire"].includes(c.def.id) && validTgt(me, c, best.seat));
      if (tr) { useTrick(me, best.seat, tr); return; }
      const aoe = me.hand.find((c) => ["barbarian","arrows"].includes(c.def.id));
      if (aoe && me.hand.length >= 2) { useAoe(me, aoe); return; }
    }
    const shaT = enemies.find((p) => canSha(me, p.seat) && hostil(me, p) > 0.2);
    if (shaT) {
      const wn = me.hand.find((c) => c.def.id === "wine");
      if (wn && !me.drunk && me.hand.some((c) => asSha(me, c))) { discard(me, wn); me.drunk = true; pushFx("STAMP", me.seat, me.seat, wn, "醉饮", "#7b4b85"); return; }
      const sc = me.hand.find((c) => asSha(me, c) && c.def.id !== "peach" && c.def.id !== "dodge");
      if (sc) { useSha(me, shaT.seat, sc); return; }
    }
    endTurn();
  }

  function startNew() {
    drawPile = buildDeck(); discardPile = []; logs = []; history = [];
    flying = []; slashes = []; stamps = []; parts = []; queue = []; resp = null;
    selected = null; skillMode = false; gameOver = false; round = 1; aiTimer = 0.65;
    const rList = ["LORD","REBEL","REBEL","SPY"].sort(() => Math.random() - 0.5);
    const gList = [...GENERALS].sort(() => Math.random() - 0.5);
    players = [0,1,2,3].map((i) => ({
      seat: i, human: i === 0, role: rList[i], gen: gList[i],
      hp: gList[i].hp + (rList[i] === "LORD" ? 1 : 0), maxHp: gList[i].hp + (rList[i] === "LORD" ? 1 : 0),
      alive: true, hand: [], eq: { w: null, a: null, hp: null, hm: null }, judges: [],
      shaUsed: 0, drunk: false, skillUsed: false, revealed: rList[i] === "LORD",
      guess: [0,0,0,0], bubble: "", bTimer: 0, shake: 0, flash: 0, heal: 0, dodge: 0
    }));
    for (let i = 0; i < 4; i++) drawCards(i, 4, false);
    const lord = players.find((p) => p.role === "LORD").seat;
    logMsg(`开局！主公为 ${tag(lord)}。`);
    beginTurn(lord); GameAudio.card();
  }

  function rr(x, y, w, h, r) {
    ctx.beginPath(); ctx.moveTo(x + r, y);
    ctx.arcTo(x + w, y, x + w, y + h, r); ctx.arcTo(x + w, y + h, x, y + h, r);
    ctx.arcTo(x, y + h, x, y, r); ctx.arcTo(x, y, x + w, y, r); ctx.closePath();
  }
  function seal(cx, cy, sz, txt, col, filled = true) {
    rr(cx - sz / 2, cy - sz / 2, sz, sz, sz * 0.16);
    if (filled) { ctx.fillStyle = col; ctx.fill(); ctx.strokeStyle = "rgba(250,245,235,0.5)"; ctx.lineWidth = 2; rr(cx - sz * 0.39, cy - sz * 0.39, sz * 0.78, sz * 0.78, sz * 0.1); ctx.stroke(); ctx.fillStyle = "#faf5eb"; }
    else { ctx.fillStyle = "rgba(250,245,235,0.9)"; ctx.fill(); ctx.strokeStyle = col; ctx.lineWidth = 3; ctx.stroke(); ctx.fillStyle = col; }
    ctx.textAlign = "center"; ctx.textBaseline = "middle";
    ctx.font = `bold ${txt.length === 1 ? sz * 0.56 : sz * 0.36}px "SimSun","Songti SC",serif`;
    ctx.fillText(txt, cx, cy + 1);
  }
  function drawBtn(r, label, bg, fg = "#201b18") {
    ctx.fillStyle = "#201b18"; rr(r.x, r.y + 3, r.w, r.h, 11); ctx.fill();
    ctx.fillStyle = bg; rr(r.x, r.y, r.w, r.h, 11); ctx.fill();
    ctx.strokeStyle = "#201b18"; ctx.lineWidth = 2.4; ctx.stroke();
    ctx.fillStyle = fg; ctx.font = `bold 17px "Microsoft YaHei",sans-serif`;
    ctx.textAlign = "center"; ctx.textBaseline = "middle"; ctx.fillText(label, r.x + r.w / 2, r.y + r.h / 2 + 1);
  }
  function drawCard(r, c, hl) {
    ctx.fillStyle = "rgba(32,27,24,0.28)"; rr(r.x + 2, r.y + 4, r.w, r.h, 10); ctx.fill();
    ctx.fillStyle = "#faf5eb"; rr(r.x, r.y, r.w, r.h, 10); ctx.fill();
    ctx.strokeStyle = hl ? "#c1352b" : "#201b18"; ctx.lineWidth = hl ? 3.2 : 2; ctx.stroke();
    ctx.strokeStyle = c.def.color + "66"; ctx.lineWidth = 1.4; rr(r.x + 5, r.y + 5, r.w - 10, r.h - 10, 7); ctx.stroke();
    ctx.fillStyle = SUITS[c.suit].c; ctx.textAlign = "left"; ctx.textBaseline = "top";
    ctx.font = `bold 14px system-ui,sans-serif`; ctx.fillText(SUITS[c.suit].g + rankLbl(c.rank), r.x + 8, r.y + 7);
    ctx.fillStyle = c.def.color; ctx.textAlign = "center"; ctx.textBaseline = "middle";
    ctx.font = `bold ${c.def.name.length <= 2 ? 26 : 16}px "SimSun","Songti SC",serif`;
    ctx.fillText(c.def.name, r.x + r.w / 2, r.y + r.h * 0.48);
    seal(r.x + r.w / 2, r.y + r.h - 22, 22, c.def.seal, c.def.color);
  }

  function isTargetable(s) {
    const me = players[0]; if (!players[s].alive || phase !== "PLAY" || turnSeat !== 0) return false;
    if (skillMode) {
      if (me.gen.id === "liubei") return s !== 0 && selected;
      if (me.gen.id === "zhouyu") return s !== 0 && selected && isRed(selected) && dist(0, s) <= 2;
      if (me.gen.id === "huatuo") return selected && isRed(selected) && players[s].hp < players[s].maxHp;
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
    if (woodImg.complete && woodImg.naturalWidth) {
      ctx.fillStyle = ctx.createPattern(woodImg, "repeat"); ctx.fillRect(0, 0, W, H);
    } else { ctx.fillStyle = "#3b2b20"; ctx.fillRect(0, 0, W, H); }
    const sx = shake > 0.2 ? (Math.random() * 2 - 1) * shake : 0, sy = shake > 0.2 ? (Math.random() * 2 - 1) * shake : 0;
    ctx.translate(sx, sy);

    // 宣纸桌垫
    if (paperImg.complete && paperImg.naturalWidth) ctx.fillStyle = ctx.createPattern(paperImg, "repeat");
    else ctx.fillStyle = "#f2ece0";
    rr(18, 16, W - 36, H - 32, 26); ctx.fill();
    ctx.strokeStyle = "rgba(32,27,24,0.65)"; ctx.lineWidth = 3.2; ctx.stroke();

    // 顶部按钮与中央案几
    drawBtn(btnLog, showLog ? "收战报" : "战报", showLog ? "#f3c86a" : "#faf5eb");
    drawBtn(btnSpeed, fast ? "1.5x" : "1x", fast ? "#f3c86a" : "#faf5eb");

    ctx.fillStyle = "rgba(32,27,24,0.12)"; rr(W / 2 - 190, H * 0.44 - 58, 380, 128, 18); ctx.fill();
    ctx.fillStyle = "#274c5e"; rr(W / 2 - 170, H * 0.44 - 46, 72, 102, 9); ctx.fill();
    ctx.strokeStyle = "#201b18"; ctx.lineWidth = 2.4; ctx.stroke();
    ctx.fillStyle = "#faf5eb"; ctx.textAlign = "center"; ctx.textBaseline = "middle";
    ctx.font = `bold 18px "SimSun",serif`; ctx.fillText("牌库", W / 2 - 134, H * 0.44 - 8);
    ctx.font = `bold 15px system-ui`; ctx.fillText(String(drawPile.length), W / 2 - 134, H * 0.44 + 18);
    history.forEach((c, i) => drawCard({ x: W / 2 - 70 + i * 78, y: H * 0.44 - 46, w: 72, h: 102 }, c, false));
    ctx.fillStyle = "#4a4038"; ctx.font = `bold 15px "Microsoft YaHei",sans-serif`;
    ctx.fillText(`第 ${round} 轮 · 当前：${tag(turnSeat)}`, W / 2, H * 0.44 - 76);

    // 座位
    players.forEach((ps, s) => {
      const r = seats[s], isT = s === turnSeat, tgt = isTargetable(s);
      ctx.save();
      ctx.translate(ps.shake > 0 ? Math.sin(ps.shake * 36) * 7 * ps.shake : 0, 0);
      ctx.translate(ps.dodge > 0 ? Math.sin(ps.dodge * Math.PI) * 16 : 0, 0);
      ctx.fillStyle = "rgba(32,27,24,0.28)"; rr(r.x + 2, r.y + 5, r.w, r.h, 16); ctx.fill();
      ctx.fillStyle = ps.alive ? "#faf5eb" : "#d9d2c7"; rr(r.x, r.y, r.w, r.h, 16); ctx.fill();
      ctx.strokeStyle = tgt ? "#c1352b" : isT ? "#d18f2a" : "#201b18"; ctx.lineWidth = tgt || isT ? 4 : 2.5; ctx.stroke();
      if (ps.heal > 0.05) { ctx.strokeStyle = `rgba(62,112,87,${ps.heal * 0.8})`; ctx.lineWidth = 8 * ps.heal; rr(r.x - 3, r.y - 3, r.w + 6, r.h + 6, 18); ctx.stroke(); }
      if (ps.flash > 0.05) { ctx.fillStyle = `rgba(193,53,43,${ps.flash * 0.4})`; rr(r.x, r.y, r.w, r.h, 16); ctx.fill(); }
      seal(r.x + 36, r.y + 38, 46, ps.gen.seal, ps.gen.color);
      ctx.fillStyle = ps.alive ? "#201b18" : "#70655b"; ctx.textAlign = "left"; ctx.textBaseline = "middle";
      ctx.font = `bold 20px "SimSun",serif`; ctx.fillText(ps.gen.name, r.x + 68, r.y + 30);
      const showR = ps.human || ps.revealed || !ps.alive;
      ctx.fillStyle = showR ? ROLES[ps.role].color : "#70655b";
      ctx.font = `bold 13px "Microsoft YaHei",sans-serif`;
      ctx.fillText(`${showR ? ROLES[ps.role].label : "暗置"} · 牌 ${ps.hand.length}`, r.x + 68, r.y + 52);
      for (let i = 0; i < ps.maxHp; i++) {
        ctx.beginPath(); ctx.arc(r.x + 22 + i * 20, r.y + 82, 6.8, 0, Math.PI * 2);
        ctx.fillStyle = i < ps.hp ? (ps.hp === 1 ? "#c1352b" : "#3e7057") : "rgba(32,27,24,0.2)"; ctx.fill();
        ctx.strokeStyle = "#201b18"; ctx.lineWidth = 1.6; ctx.stroke();
      }
      const eq = [ps.eq.w?.def.seal, ps.eq.a?.def.seal, ps.eq.hp ? "+1" : "", ps.eq.hm ? "-1" : "", ps.judges.length ? "乐" : ""].filter(Boolean).join(" ");
      if (eq && r.h >= 120) { ctx.fillStyle = "#274c5e"; ctx.font = `bold 13px sans-serif`; ctx.fillText("装：" + eq, r.x + 16, r.y + r.h - 22); }
      if (!ps.alive) { ctx.save(); ctx.translate(r.x + r.w / 2, r.y + r.h / 2); ctx.rotate(-0.24); seal(0, 0, 56, "亡", "#c1352b", false); ctx.restore(); }
      if (ps.bTimer > 0 && ps.alive) {
        const bx = r.x + r.w / 2, by = s === 2 ? r.y + r.h + 20 : r.y - 18;
        ctx.font = `bold 13px "Microsoft YaHei",sans-serif`;
        const bw = ctx.measureText(ps.bubble).width + 24;
        ctx.fillStyle = "rgba(250,245,235,0.95)"; rr(bx - bw / 2, by - 14, bw, 28, 7); ctx.fill();
        ctx.strokeStyle = "#201b18"; ctx.lineWidth = 1.5; ctx.stroke();
        ctx.fillStyle = "#201b18"; ctx.textAlign = "center"; ctx.fillText(ps.bubble, bx, by + 1);
      }
      ctx.restore();
    });

    // 目标虚线
    if (selected && phase === "PLAY" && needsTarget(selected)) {
      const [fx, fy] = scenter(0);
      ctx.save(); ctx.strokeStyle = "#c1352b"; ctx.lineWidth = 3.2; ctx.setLineDash([10, 7]); ctx.lineDashOffset = -time * 48;
      [1,2,3].forEach((s) => { if (isTargetable(s)) { const [tx, ty] = scenter(s); ctx.beginPath(); ctx.moveTo(fx, fy - 40); ctx.lineTo(tx, ty); ctx.stroke(); } });
      ctx.restore();
    }

    // 主动技能按钮
    const me = players[0];
    if (me.gen.active && me.alive && phase === "PLAY" && turnSeat === 0) {
      drawBtn(btnSkill, me.gen.active.name + (me.skillUsed ? "·已用" : ""), me.skillUsed ? "#ede3ce" : skillMode ? "#c1352b" : "#f3c86a", skillMode ? "#faf5eb" : "#201b18");
    }

    // 手牌
    handSlots = [];
    if (me.alive && me.hand.length) {
      const sx0 = 312, ex0 = 1106, avail = ex0 - sx0, cnt = me.hand.length;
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

    // 提示行
    let cap = "";
    if (["NEED_DODGE","NEED_SHA","NEED_PEACH"].includes(phase)) cap = resp.prompt;
    else if (skillMode && me.gen.active) cap = `【${me.gen.active.name}】${me.gen.active.text}`;
    else if (selected) cap = `【${selected.def.name}】${selected.def.rule}`;
    else if (phase === "PLAY" && turnSeat === 0) cap = "你的回合：点选牌后点「出牌」或目标座位；亦可上滑直接打出";
    if (cap) {
      ctx.font = `bold 15px "Microsoft YaHei",sans-serif`;
      const bw = Math.min(700, ctx.measureText(cap).width + 36);
      ctx.fillStyle = "rgba(250,245,235,0.92)"; rr(W / 2 - bw / 2, 480, bw, 32, 9); ctx.fill();
      ctx.strokeStyle = resp ? "#c1352b" : "#201b18"; ctx.lineWidth = 1.6; ctx.stroke();
      ctx.fillStyle = resp ? "#c1352b" : "#201b18"; ctx.textAlign = "center"; ctx.textBaseline = "middle";
      ctx.fillText(cap, W / 2, 496);
    }

    // 右下动作
    if (["NEED_DODGE","NEED_SHA","NEED_PEACH"].includes(phase)) {
      drawBtn(btnPlay, "放弃", "#c1352b", "#faf5eb");
      drawBtn(btnEnd, "出所选", selected ? "#3e7057" : "#ede3ce", selected ? "#faf5eb" : "#70655b");
    } else if (phase === "PLAY" && turnSeat === 0) {
      const okQ = selected && !needsTarget(selected) && !skillMode;
      drawBtn(btnPlay, "出牌", okQ ? "#c1352b" : "#ede3ce", okQ ? "#faf5eb" : "#70655b");
      drawBtn(btnEnd, "结束回合", "#f3c86a");
    }

    // 战报（置于左翼铭牌右侧空档，不遮挡武将信息）
    if (showLog) {
      ctx.fillStyle = "rgba(250,245,235,0.96)"; rr(214, 154, 242, 224, 14); ctx.fill();
      ctx.strokeStyle = "#201b18"; ctx.lineWidth = 2; ctx.stroke();
      ctx.fillStyle = "#4a4038"; ctx.textAlign = "left"; ctx.font = `bold 12.5px "Microsoft YaHei",sans-serif`;
      logs.forEach((m, i) => ctx.fillText("· " + m.slice(0, 18), 226, 178 + i * 22));
    }

    // 特效层（柔和抛物线，不越出桌框）
    flying.forEach((f) => {
      const e = 1 - (1 - Math.min(1, f.t)) ** 3;
      const x = f.x0 + (f.x1 - f.x0) * e, y = f.y0 + (f.y1 - f.y0) * e - Math.sin(e * Math.PI) * 20;
      ctx.save(); ctx.translate(x, y); ctx.rotate(f.rot * (1 - e));
      if (f.card) drawCard({ x: -30, y: -42, w: 60, h: 84 }, f.card, false);
      ctx.restore();
    });
    slashes.forEach((s) => {
      const a = Math.max(0, s.life / s.max);
      ctx.save(); ctx.strokeStyle = s.col; ctx.globalAlpha = a * 0.9; ctx.lineWidth = 18 * a; ctx.lineCap = "round";
      ctx.beginPath(); ctx.moveTo(s.x1, s.y1); ctx.quadraticCurveTo((s.x1 + s.x2) / 2 + 20, (s.y1 + s.y2) / 2 - 40, s.x2, s.y2); ctx.stroke();
      ctx.strokeStyle = "#faf5eb"; ctx.lineWidth = 5 * a; ctx.stroke(); ctx.restore();
    });
    parts.forEach((pt) => {
      const a = Math.max(0, pt.life / pt.max);
      ctx.save(); ctx.translate(pt.x, pt.y); ctx.rotate(pt.rot); ctx.fillStyle = pt.col; ctx.globalAlpha = a;
      ctx.fillRect(-pt.sz * a, -pt.sz * 0.7 * a, pt.sz * 2 * a, pt.sz * 1.4 * a); ctx.restore();
    });
    stamps.forEach((s) => {
      const t0 = 1 - Math.max(0, s.life / s.max);
      const sc = t0 < 0.16 ? 2.0 - (t0 / 0.16) * 1.05 : (t0 < 0.28 ? 0.95 + (t0 - 0.16) / 0.12 * 0.08 : 1.03);
      const al = t0 > 0.72 ? 1 - (t0 - 0.72) / 0.28 : 1;
      ctx.save(); ctx.translate(s.x, s.y); ctx.rotate(s.rot); ctx.scale(sc, sc); ctx.globalAlpha = al;
      const tw = Math.max(92, s.text.length * 28 + 30);
      ctx.fillStyle = "rgba(250,245,235,0.9)"; rr(-tw / 2, -26, tw, 52, 10); ctx.fill();
      ctx.strokeStyle = s.col; ctx.lineWidth = 4; ctx.stroke();
      ctx.fillStyle = s.col; ctx.font = `bold 26px "SimSun",serif`; ctx.textAlign = "center"; ctx.textBaseline = "middle";
      ctx.fillText(s.text, 0, 1); ctx.restore();
    });
    if (me.alive && me.hp <= 1 && !gameOver) {
      const al = 0.2 + 0.16 * (0.5 + 0.5 * Math.sin(time * 6.5));
      ctx.strokeStyle = `rgba(193,53,43,${al})`; ctx.lineWidth = 24; ctx.strokeRect(0, 0, W, H);
    }
    ctx.restore();
  }

  function tick(ts) {
    const rawDt = Math.min(0.05, Math.max(0.001, (ts - lastT) / 1000)); lastT = ts; time += rawDt;
    shake = Math.max(0, shake - rawDt * 45);
    const dt = hitstop > 0 ? ((hitstop = Math.max(0, hitstop - rawDt)), 0) : rawDt;
    if (!gameOver) {
      if (queue.length && !["NEED_DODGE","NEED_SHA","NEED_PEACH"].includes(phase)) {
        aiTimer -= dt;
        if (aiTimer <= 0) { queue.shift()(); checkOver(); aiTimer = fast ? 0.35 : 0.6; }
      } else if (phase === "AI") {
        aiTimer -= dt;
        if (aiTimer <= 0) { stepAi(); checkOver(); aiTimer = fast ? 0.35 : 0.62; }
      }
    }
    players.forEach((p) => { p.shake = Math.max(0, p.shake - rawDt * 3.8); p.flash = Math.max(0, p.flash - rawDt * 4.5); p.heal = Math.max(0, p.heal - rawDt * 2.2); p.dodge = Math.max(0, p.dodge - rawDt * 3.6); p.bTimer = Math.max(0, p.bTimer - rawDt); });
    flying = flying.filter((f) => (f.t += rawDt / f.dur) < 1);
    slashes = slashes.filter((s) => (s.life -= rawDt) > 0);
    stamps = stamps.filter((s) => (s.life -= rawDt) > 0);
    parts = parts.filter((pt) => { pt.life -= rawDt; pt.vy += 420 * rawDt; pt.x += pt.vx * rawDt; pt.y += pt.vy * rawDt; pt.rot += pt.vr * rawDt; return pt.life > 0; });
    draw(); raf = requestAnimationFrame(tick);
  }

  function pt(e) {
    const r = canvas.getBoundingClientRect();
    return [((e.clientX - r.left) * W) / r.width, ((e.clientY - r.top) * H) / r.height];
  }
  function hitHand(x, y) {
    for (let i = handSlots.length - 1; i >= 0; i--) if (inRect(handSlots[i].r, x, y)) return handSlots[i].c;
    return null;
  }
  function playSelf(c) {
    const me = players[0];
    if (c.def.kind === "EQUIP") {
      me.hand = me.hand.filter((x) => x !== c);
      const k = c.def.sub === "WEAPON" ? "w" : c.def.sub === "ARMOR" ? "a" : c.def.sub === "HORSE_PLUS" ? "hp" : "hm";
      if (me.eq[k]) discardPile.push(me.eq[k]); me.eq[k] = c; pushFx("FLY", 0, 0, c, "装", "#d18f2a"); return true;
    }
    if (c.def.id === "peach" && me.hp < me.maxHp) { discard(me, c); me.hp++; pushFx("HEAL", 0, 0, c, "+1"); return true; }
    if (c.def.id === "wine" && !me.drunk) { discard(me, c); me.drunk = true; pushFx("STAMP", 0, 0, c, "醉饮", "#7b4b85"); return true; }
    if (c.def.id === "draw2") { discard(me, c); drawCards(0, 2); logMsg("你使用【无中生有】摸 2 张"); return true; }
    if (c.def.id === "garden") { discard(me, c); players.forEach((p) => { if (p.alive && p.hp < p.maxHp) p.hp++; }); pushFx("HEAL", 0, -1, c, "桃园"); return true; }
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
        if (phase === "NEED_DODGE") pushFx("DODGE", 0, 0, chosen, "闪", "#274c5e");
        else if (phase === "NEED_SHA") pushFx("SLASH", 0, resp.src, chosen, "杀", "#c1352b");
        resp.need--;
        if (resp.need <= 0) { const ok = resp.ok; resp = null; phase = "AI"; ok?.(); checkOver(); }
      } else if (hit && isHl(hit)) { selected = hit; GameAudio.select(); }
      return;
    }
    if (phase !== "PLAY" || turnSeat !== 0) return;
    if (inRect(btnEnd, x, y)) { selected = null; skillMode = false; GameAudio.select(); endTurn(); aiTimer = 0.55; return; }
    const me = players[0];
    if (me.gen.active && inRect(btnSkill, x, y) && !me.skillUsed) {
      if (me.gen.id === "sunquan" && me.hand.length) {
        const n = Math.min(2, me.hand.length);
        me.hand.sort((a, b) => a.def.ai - b.def.ai);
        for (let i = 0; i < n; i++) discard(me, me.hand[0]);
        drawCards(0, n + 1); me.skillUsed = true; pushFx("STAMP", 0, 0, null, "理牌", "#d18f2a"); return;
      }
      skillMode = !skillMode; GameAudio.select(); return;
    }
    if (inRect(btnPlay, x, y) && selected && !needsTarget(selected) && !skillMode) {
      if (playSelf(selected)) selected = null; else GameAudio.invalid(); return;
    }
    for (let s = 0; s < 4; s++) {
      if (inRect(seats[s], x, y)) {
        if (skillMode && selected && isTargetable(s)) {
          if (me.gen.id === "liubei") { me.hand = me.hand.filter((c) => c !== selected); players[s].hand.push(selected); if (me.hp < me.maxHp) me.hp++; pushFx("FLY", 0, s, selected, "赠", "#3e7057"); }
          else if (me.gen.id === "zhouyu") { discard(me, selected); pushFx("STAMP", 0, s, selected, "攻心", "#c1352b"); applyDamage(0, s, 1, null); }
          else if (me.gen.id === "huatuo") { discard(me, selected); players[s].hp++; pushFx("HEAL", 0, s, selected, "青囊+1"); }
          me.skillUsed = true; skillMode = false; selected = null; return;
        }
        if (selected && validTgt(me, selected, s)) {
          const c = selected; selected = null;
          if (c.def.id === "sha" || (!["dismantle","snatch","duel","indulge","fire"].includes(c.def.id) && asSha(me, c))) useSha(me, s, c);
          else useTrick(me, s, c);
          return;
        }
      }
    }
    const hit = hitHand(x, y);
    if (hit) {
      if ((hit === selected || downY - y > 40) && !needsTarget(hit) && !skillMode) {
        if (playSelf(hit)) selected = null; else GameAudio.invalid();
      } else { selected = selected === hit ? null : hit; GameAudio.select(); }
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
