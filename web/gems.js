// 琉璃消消 —— 双模式（点消 + 滑换三消）网页预览引擎，与原生安卓 GemsGameView 1:1 对应。
window.GemsModule = (() => {
  const N = 7, COLORS = 5;
  const GEM_COL = ["#c8372d", "#dda02e", "#3d8a68", "#2c6485", "#7b4b85"];
  const GEM_NAME = ["朱砂玉", "藤黄珀", "竹青翠", "靛蓝晶", "藕紫梅"];
  const B_NONE = 0, B_ROW = 1, B_COL = 2, B_BOMB = 3, B_ORB = 4;

  const imgs = {};
  let imgsLoaded = false;
  function loadImgs() {
    if (imgsLoaded) return;
    imgsLoaded = true;
    const list = ["gem_0","gem_1","gem_2","gem_3","gem_4","booster_row","booster_col","booster_bomb","booster_orb","overlay_ice"];
    for (const k of list) {
      const im = new Image();
      im.src = `assets/${k}.png`;
      imgs[k] = im;
    }
  }

  let canvas, ctx, raf = 0, lastT = 0;
  let swapMode = false, stageMode = true, singleTap = localStorage.getItem("ym_single_tap") === "1";
  let stage = Number(localStorage.getItem("ym_gem_stage") || 1);
  let score = 0, moves = 22, targetColor = 0, targetNeed = 20, targetGot = 0, iceNeed = 0, combo = 0;
  let grid = [], preview = new Set(), particles = [], beams = [], rings = [], floats = [];
  let state = "IDLE", stateT = 0, hitstop = 0, shake = 0, time = 0;
  let swapA = null, swapB = null, dragStart = null, downPos = null;
  let pendingBoost = B_NONE, pendingPos = null, pendingCol = 0;
  let onModal = () => {}, onStats = () => {};

  const valid = (x, y) => x >= 0 && x < N && y >= 0 && y < N;
  const key = (x, y) => y * N + x;
  const cellSize = () => (canvas.width - 16) / N;
  const cxOf = (gx) => 8 + (gx + 0.5) * cellSize();
  const cyOf = (gy) => 8 + (gy + 0.5) * cellSize();

  function bestKey() { return swapMode ? "ym_best_gems_swap" : "ym_best_gems_tap"; }
  function getBest() { return Number(localStorage.getItem(bestKey()) || 0); }
  function setBest(v) { if (v > getBest()) localStorage.setItem(bestKey(), String(v)); onStats(); }

  function mkTile(color, gx, gy) {
    return { color, booster: B_NONE, ice: 0, dx: gx, dy: gy, vy: 2, sx: 1, sy: 1, flash: 0, dying: false, dt: 0 };
  }

  function findGroup(sx, sy) {
    const res = new Set();
    const start = grid[sy]?.[sx];
    if (!start || start.dying) return res;
    if (start.booster === B_ORB) { res.add(key(sx, sy)); return res; }
    const q = [[sx, sy]];
    res.add(key(sx, sy));
    while (q.length) {
      const [x, y] = q.shift();
      for (const [dx, dy] of [[1,0],[-1,0],[0,1],[0,-1]]) {
        const nx = x + dx, ny = y + dy;
        if (!valid(nx, ny)) continue;
        const t = grid[ny][nx], k = key(nx, ny);
        if (t && !t.dying && t.booster !== B_ORB && t.color === start.color && !res.has(k)) {
          res.add(k); q.push([nx, ny]);
        }
      }
    }
    return res;
  }

  function findRuns() {
    const runs = [];
    for (let y = 0; y < N; y++) {
      let x = 0;
      while (x < N) {
        const t = grid[y][x];
        if (!t || t.dying || t.booster === B_ORB) { x++; continue; }
        let e = x + 1;
        while (e < N && grid[y][e] && !grid[y][e].dying && grid[y][e].booster !== B_ORB && grid[y][e].color === t.color) e++;
        if (e - x >= 3) {
          const s = new Set();
          for (let k = x; k < e; k++) s.add(key(k, y));
          runs.push(s);
        }
        x = e;
      }
    }
    for (let x = 0; x < N; x++) {
      let y = 0;
      while (y < N) {
        const t = grid[y][x];
        if (!t || t.dying || t.booster === B_ORB) { y++; continue; }
        let e = y + 1;
        while (e < N && grid[e][x] && !grid[e][x].dying && grid[e][x].booster !== B_ORB && grid[e][x].color === t.color) e++;
        if (e - y >= 3) {
          const s = new Set();
          for (let k = y; k < e; k++) s.add(key(x, k));
          runs.push(s);
        }
        y = e;
      }
    }
    return runs;
  }

  function hasMove() {
    if (!swapMode) {
      for (let y = 0; y < N; y++) for (let x = 0; x < N; x++) {
        const t = grid[y][x];
        if (t && (t.booster !== B_NONE || findGroup(x, y).size >= 2)) return true;
      }
      return false;
    }
    for (let y = 0; y < N; y++) for (let x = 0; x < N; x++) {
      for (const [dx, dy] of [[1,0],[0,1]]) {
        const nx = x + dx, ny = y + dy;
        if (!valid(nx, ny)) continue;
        const a = grid[y][x], b = grid[ny][nx];
        if (!a || !b) continue;
        if (a.booster === B_ORB || b.booster === B_ORB || (a.booster && b.booster)) return true;
        grid[y][x] = b; grid[ny][nx] = a;
        const ok = findRuns().length > 0;
        grid[y][x] = a; grid[ny][nx] = b;
        if (ok) return true;
      }
    }
    return false;
  }

  function ensurePlayable() {
    if (hasMove()) return;
    for (let tr = 0; tr < 24; tr++) {
      for (let y = 0; y < N; y++) for (let x = 0; x < N; x++) {
        if (grid[y][x] && !grid[y][x].booster) {
          grid[y][x].color = Math.floor(Math.random() * COLORS);
          grid[y][x].sx = grid[y][x].sy = 0.65;
        }
      }
      if (hasMove() && (!swapMode || !findRuns().length)) {
        floats.push({ x: canvas.width / 2, y: canvas.height / 2, vy: -35, size: 22, life: 0.9, maxLife: 0.9, text: "重洗棋局", col: "#274c5e" });
        return;
      }
    }
    if (grid[0][0] && grid[0][1]) grid[0][1].color = grid[0][0].color;
  }

  function spawnShards(gx, gy, col, count, mul = 1) {
    const cx = cxOf(gx), cy = cyOf(gy);
    for (let i = 0; i < count; i++) {
      const a = Math.random() * Math.PI * 2;
      const sp = (80 + Math.random() * 190) * mul;
      particles.push({
        x: cx, y: cy, vx: Math.cos(a) * sp, vy: Math.sin(a) * sp - 50,
        size: 4 + Math.random() * 6, life: 0.34 + Math.random() * 0.28, maxLife: 0.62,
        col: i % 4 === 0 ? "#faf5eb" : col, rot: Math.random() * 6, vr: (Math.random() - 0.5) * 14, kind: i % 3 === 0 ? 1 : 0
      });
    }
  }

  function mostCommonColor() {
    const cnt = [0,0,0,0,0];
    for (let y = 0; y < N; y++) for (let x = 0; x < N; x++) if (grid[y][x] && !grid[y][x].dying) cnt[grid[y][x].color]++;
    return cnt.indexOf(Math.max(...cnt));
  }

  function expandBoosters(initial) {
    const out = new Set(initial), q = [...initial], fired = new Set();
    while (q.length) {
      const k = q.shift();
      if (fired.has(k)) continue;
      const x = k % N, y = Math.floor(k / N), t = grid[y][x];
      if (!t || !t.booster) continue;
      fired.add(k);
      if (t.booster === B_ROW) {
        GameAudio.rocket(); shake = Math.max(shake, 8);
        beams.push({ x1: 8, y1: cyOf(y), x2: canvas.width - 8, y2: cyOf(y), w: cellSize() * 0.58, life: 0.28, maxLife: 0.28, col: "#c1352b" });
        for (let nx = 0; nx < N; nx++) if (!out.has(key(nx, y))) { out.add(key(nx, y)); q.push(key(nx, y)); }
      } else if (t.booster === B_COL) {
        GameAudio.rocket(); shake = Math.max(shake, 8);
        beams.push({ x1: cxOf(x), y1: 8, x2: cxOf(x), y2: canvas.height - 8, w: cellSize() * 0.58, life: 0.28, maxLife: 0.28, col: "#c1352b" });
        for (let ny = 0; ny < N; ny++) if (!out.has(key(x, ny))) { out.add(key(x, ny)); q.push(key(x, ny)); }
      } else if (t.booster === B_BOMB) {
        GameAudio.bomb(); hitstop = Math.max(hitstop, 0.045); shake = Math.max(shake, 13);
        rings.push({ x: cxOf(x), y: cyOf(y), r0: cellSize() * 0.2, r1: cellSize() * 2.15, life: 0.36, maxLife: 0.36, col: "#d18f2a" });
        for (let dy = -1; dy <= 1; dy++) for (let dx = -1; dx <= 1; dx++) {
          if (valid(x + dx, y + dy)) {
            const nk = key(x + dx, y + dy);
            if (!out.has(nk)) { out.add(nk); q.push(nk); }
          }
        }
      } else if (t.booster === B_ORB) {
        const tc = mostCommonColor();
        GameAudio.orb(); hitstop = Math.max(hitstop, 0.055); shake = Math.max(shake, 14);
        for (let ny = 0; ny < N; ny++) for (let nx = 0; nx < N; nx++) {
          if (grid[ny][nx]?.color === tc) {
            beams.push({ x1: cxOf(x), y1: cyOf(y), x2: cxOf(nx), y2: cyOf(ny), w: 5, life: 0.34, maxLife: 0.34, col: GEM_COL[tc] });
            const nk = key(nx, ny);
            if (!out.has(nk)) { out.add(nk); q.push(nk); }
          }
        }
      }
    }
    return out;
  }

  function triggerBurst(rawSet, spBoost, spPos, spCol, spendMove) {
    if (spendMove && moves > 0) moves--;
    const all = expandBoosters(rawSet);
    pendingBoost = spBoost; pendingPos = spPos; pendingCol = spCol;
    const count = all.size;
    const gain = swapMode ? Math.round(count * 12 * (1 + combo * 0.45)) : Math.round(count * count * 10 * (count >= 7 ? 1.4 : 1));
    score += gain; setBest(score);
    if (count >= 6 || spBoost) { hitstop = Math.max(hitstop, 0.036); shake = Math.max(shake, Math.min(12, 3 + count * 0.7)); }
    GameAudio.popCombo(combo);
    let sx = 0, sy = 0, n = 0;
    for (const k of all) {
      const x = k % N, y = Math.floor(k / N), t = grid[y][x];
      if (!t) continue;
      t.dying = true; t.dt = 0; t.flash = 1;
      sx += cxOf(x); sy += cyOf(y); n++;
      if (stageMode && t.color === targetColor) targetGot++;
      if (t.ice > 0) { t.ice = 0; iceNeed = Math.max(0, iceNeed - 1); spawnShards(x, y, "#d9f1fa", 7, 1.1); }
      spawnShards(x, y, GEM_COL[t.color], count >= 7 ? 6 : 9, count >= 7 ? 1.18 : 0.95);
      rings.push({ x: cxOf(x), y: cyOf(y), r0: cellSize() * 0.14, r1: cellSize() * 0.7, life: 0.24, maxLife: 0.24, col: GEM_COL[t.color] });
    }
    if (n > 0) {
      const fx = sx / n, fy = sy / n;
      floats.push({ x: fx, y: fy - 6, vy: -58, size: count >= 6 ? 26 : 21, life: 0.8, maxLife: 0.8, text: `+${gain}`, col: count >= 6 ? "#c1352b" : "#201b18" });
      if (combo >= 1) floats.push({ x: fx, y: fy - 36, vy: -42, size: 19, life: 0.88, maxLife: 0.88, text: `连消 ×${combo + 1}`, col: "#d18f2a" });
      else if (count >= 8) floats.push({ x: fx, y: fy - 36, vy: -42, size: 21, life: 0.95, maxLife: 0.95, text: "妙绝!", col: "#c1352b" });
      else if (count >= 5) floats.push({ x: fx, y: fy - 36, vy: -42, size: 19, life: 0.85, maxLife: 0.85, text: "好手!", col: "#3e7057" });
    }
    combo++; preview.clear(); state = "BURST"; stateT = 0.2; syncHud();
  }

  function tryDual(aPos, bPos) {
    const a = grid[aPos[1]][aPos[0]], b = grid[bPos[1]][bPos[0]];
    const blast = new Set();
    if (a.booster === B_ORB && b.booster === B_ORB) {
      for (let y = 0; y < N; y++) for (let x = 0; x < N; x++) blast.add(key(x, y));
      GameAudio.orb(); GameAudio.bomb();
      floats.push({ x: canvas.width / 2, y: canvas.height / 2, vy: -35, size: 28, life: 1, maxLife: 1, text: "万象清屏!", col: "#c1352b" });
    } else if (a.booster === B_ORB || b.booster === B_ORB) {
      const orbP = a.booster === B_ORB ? aPos : bPos, oth = a.booster === B_ORB ? b : a;
      blast.add(key(aPos[0], aPos[1])); blast.add(key(bPos[0], bPos[1]));
      for (let y = 0; y < N; y++) for (let x = 0; x < N; x++) {
        const t = grid[y][x];
        if (t && t.color === oth.color) {
          if (oth.booster === B_ROW || oth.booster === B_COL) t.booster = Math.random() < 0.5 ? B_ROW : B_COL;
          else if (oth.booster === B_BOMB) t.booster = B_BOMB;
          beams.push({ x1: cxOf(orbP[0]), y1: cyOf(orbP[1]), x2: cxOf(x), y2: cyOf(y), w: 5, life: 0.35, maxLife: 0.35, col: GEM_COL[oth.color] });
          blast.add(key(x, y));
        }
      }
      GameAudio.orb();
    } else if ((a.booster === B_ROW || a.booster === B_COL) && (b.booster === B_ROW || b.booster === B_COL)) {
      for (let k = 0; k < N; k++) { blast.add(key(k, bPos[1])); blast.add(key(bPos[0], k)); }
      beams.push({ x1: 8, y1: cyOf(bPos[1]), x2: canvas.width - 8, y2: cyOf(bPos[1]), w: cellSize() * 0.7, life: 0.32, maxLife: 0.32, col: "#c1352b" });
      beams.push({ x1: cxOf(bPos[0]), y1: 8, x2: cxOf(bPos[0]), y2: canvas.height - 8, w: cellSize() * 0.7, life: 0.32, maxLife: 0.32, col: "#c1352b" });
      GameAudio.rocket();
    } else if (a.booster === B_BOMB && b.booster === B_BOMB) {
      for (let dy = -2; dy <= 2; dy++) for (let dx = -2; dx <= 2; dx++) if (valid(bPos[0] + dx, bPos[1] + dy)) blast.add(key(bPos[0] + dx, bPos[1] + dy));
      rings.push({ x: cxOf(bPos[0]), y: cyOf(bPos[1]), r0: 15, r1: cellSize() * 3.1, life: 0.42, maxLife: 0.42, col: "#c1352b" });
      GameAudio.bomb();
    } else {
      for (let d = -1; d <= 1; d++) {
        if (bPos[1] + d >= 0 && bPos[1] + d < N) {
          beams.push({ x1: 8, y1: cyOf(bPos[1] + d), x2: canvas.width - 8, y2: cyOf(bPos[1] + d), w: cellSize() * 0.56, life: 0.32, maxLife: 0.32, col: "#d18f2a" });
          for (let x = 0; x < N; x++) blast.add(key(x, bPos[1] + d));
        }
        if (bPos[0] + d >= 0 && bPos[0] + d < N) {
          beams.push({ x1: cxOf(bPos[0] + d), y1: 8, x2: cxOf(bPos[0] + d), y2: canvas.height - 8, w: cellSize() * 0.56, life: 0.32, maxLife: 0.32, col: "#d18f2a" });
          for (let y = 0; y < N; y++) blast.add(key(bPos[0] + d, y));
        }
      }
      GameAudio.rocket(); GameAudio.bomb();
    }
    triggerBurst(blast, B_NONE, null, 0, true);
  }

  function finishBurst() {
    for (let y = 0; y < N; y++) for (let x = 0; x < N; x++) {
      if (grid[y][x]?.dying) {
        if (pendingBoost && pendingPos && pendingPos[0] === x && pendingPos[1] === y) {
          const nb = mkTile(pendingCol, x, y);
          nb.booster = pendingBoost; nb.sx = nb.sy = 1.45; nb.flash = 0.8;
          grid[y][x] = nb;
        } else grid[y][x] = null;
      }
    }
    pendingBoost = B_NONE; pendingPos = null;
    for (let x = 0; x < N; x++) {
      let wy = N - 1;
      for (let y = N - 1; y >= 0; y--) {
        if (grid[y][x]) {
          if (wy !== y) { grid[wy][x] = grid[y][x]; grid[y][x] = null; grid[wy][x].vy = 1.2; }
          wy--;
        }
      }
      let sp = 0;
      for (let y = wy; y >= 0; y--) {
        const nt = mkTile(Math.floor(Math.random() * COLORS), x, -1 - sp * 0.92);
        nt.vy = 2.4; grid[y][x] = nt; sp++;
      }
    }
    state = "FALL";
  }

  function checkAfterFall() {
    if (swapMode) {
      const runs = findRuns();
      if (runs.length) {
        const merged = new Set();
        let spB = B_NONE, spPos = null, spCol = 0;
        for (const r of runs) {
          for (const k of r) merged.add(k);
          const any = [...r][0], ax = any % N, ay = Math.floor(any / N);
          if (r.size >= 5 && spB !== B_ORB) { spB = B_ORB; spPos = [ax, ay]; spCol = grid[ay][ax].color; }
          else if (r.size === 4 && !spB) { spB = Math.random() < 0.5 ? B_ROW : B_COL; spPos = [ax, ay]; spCol = grid[ay][ax].color; }
        }
        if (runs.length >= 2 && !spB) {
          const any = [...runs[0]][0], ax = any % N, ay = Math.floor(any / N);
          spB = B_BOMB; spPos = [ax, ay]; spCol = grid[ay][ax].color;
        }
        triggerBurst(merged, spB, spPos, spCol, false);
        return;
      }
    }
    if (stageMode && targetGot >= targetNeed && iceNeed <= 0) {
      const bonus = moves * 120; score += bonus; setBest(score);
      const stars = moves >= 8 ? 3 : (moves >= 3 ? 2 : 1);
      stage++; localStorage.setItem("ym_gem_stage", String(stage));
      GameAudio.win(); state = "OVER"; onStats();
      onModal({
        seal: "胜",
        title: `第 ${stage - 1} 关通关`,
        body: `${"★".repeat(stars)}${"☆".repeat(3 - stars)}\n总分 ${score}（余步奖励 +${bonus}）`,
        actions: [["下一关", () => startNew(true)], ["返回大厅", () => window.AppNav.home()]],
      });
      return;
    }
    if (moves <= 0) {
      setBest(score); state = "OVER";
      if (stageMode) GameAudio.invalid(); else GameAudio.win();
      onModal({
        seal: stageMode ? "惜" : "终",
        title: stageMode ? "步数用尽" : "本局结算",
        body: `得分 ${score} · 本模式最高 ${getBest()}`,
        actions: [["再来一局", () => startNew(stageMode)], ["返回大厅", () => window.AppNav.home()]],
      });
      return;
    }
    combo = 0; ensurePlayable(); state = "IDLE"; syncHud();
  }

  function syncHud() {
    document.getElementById("gems-score").textContent = score;
    const mv = document.getElementById("gems-moves");
    mv.textContent = moves;
    mv.style.color = moves <= 5 ? "#c1352b" : "#274c5e";
    document.getElementById("gems-mode-tap").classList.toggle("active", !swapMode);
    document.getElementById("gems-mode-swap").classList.toggle("active", swapMode);
    const sBtn = document.getElementById("gems-single-tap");
    sBtn.style.display = swapMode ? "none" : "inline-block";
    sBtn.textContent = singleTap ? "单击直消" : "二次确认";
    document.getElementById("gems-stage-btn").textContent = stageMode ? `第 ${stage} 关` : "无尽";
    if (stageMode) {
      document.getElementById("gems-tgt-label").textContent = GEM_NAME[targetColor] + (iceNeed > 0 ? " · 冰" : "");
      document.getElementById("gems-tgt-val").textContent = `${Math.min(targetGot, targetNeed)}/${targetNeed}` + (iceNeed > 0 ? ` ❄${iceNeed}` : "");
    } else {
      document.getElementById("gems-tgt-label").textContent = "历史最高";
      document.getElementById("gems-tgt-val").textContent = getBest();
    }
    if (!swapMode && preview.size >= 2) {
      const n = preview.size, pts = Math.round(n * n * 10 * (n >= 7 ? 1.4 : 1));
      const bTip = n >= 9 ? " · 合彩球" : (n >= 7 ? " · 合炸弹" : (n >= 5 ? " · 合火箭" : ""));
      document.getElementById("gems-hint").textContent = `已选 ${n} 颗 · 再点引爆 +${pts}${bTip}`;
    } else {
      document.getElementById("gems-hint").textContent = swapMode
        ? "按住滑动交换相邻玉石，双道具互换可触发组合大爆破"
        : (singleTap ? "单击相连同色玉石直接引爆，5 颗以上合成道具" : "先点选预览得分与道具，再点一次引爆");
    }
  }

  function startNew(isStage) {
    stageMode = isStage; score = 0; combo = 0; preview.clear();
    particles = []; beams = []; rings = []; floats = []; pendingBoost = B_NONE;
    moves = stageMode ? 20 + Math.min(8, Math.floor(stage / 2)) : 25;
    targetColor = (stage - 1) % COLORS; targetNeed = 16 + stage * 4; targetGot = 0;
    grid = Array.from({ length: N }, (_, y) => Array.from({ length: N }, (_, x) => {
      let c = Math.floor(Math.random() * COLORS);
      if (swapMode) {
        let tr = 0;
        while (tr++ < 15 && ((x >= 2 && grid[y]?.[x - 1]?.color === c && grid[y]?.[x - 2]?.color === c))) c = Math.floor(Math.random() * COLORS);
      }
      return mkTile(c, x, y - 1.2 - (N - y) * 0.14);
    }));
    // 纵向也避开初始三连
    if (swapMode) {
      for (let y = 2; y < N; y++) for (let x = 0; x < N; x++) {
        while (grid[y - 1][x].color === grid[y][x].color && grid[y - 2][x].color === grid[y][x].color) {
          grid[y][x].color = Math.floor(Math.random() * COLORS);
        }
      }
    }
    iceNeed = 0;
    if (stageMode) {
      const cnt = Math.min(12, 3 + stage);
      let put = 0, guard = 0;
      while (put < cnt && guard++ < 80) {
        const ix = 1 + Math.floor(Math.random() * (N - 2)), iy = 1 + Math.floor(Math.random() * (N - 2));
        if (!grid[iy][ix].ice) { grid[iy][ix].ice = 1; put++; }
      }
      iceNeed = put;
    }
    ensurePlayable(); state = "FALL"; syncHud();
  }

  function update(rawDt) {
    time += rawDt;
    shake = Math.max(0, shake - rawDt * 42);
    const dt = hitstop > 0 ? ((hitstop = Math.max(0, hitstop - rawDt)), 0) : rawDt;

    particles = particles.filter((pt) => {
      pt.life -= rawDt; pt.vy += 460 * rawDt; pt.x += pt.vx * rawDt; pt.y += pt.vy * rawDt; pt.rot += pt.vr * rawDt;
      return pt.life > 0;
    });
    beams = beams.filter((b) => (b.life -= rawDt) > 0);
    rings = rings.filter((r) => (r.life -= rawDt) > 0);
    floats = floats.filter((f) => { f.life -= rawDt; f.y += f.vy * rawDt; f.vy *= 0.94; return f.life > 0; });

    if (!dt) return;
    for (let y = 0; y < N; y++) for (let x = 0; x < N; x++) {
      const t = grid[y][x]; if (!t) continue;
      t.flash = Math.max(0, t.flash - dt * 5);
      if (!t.dying) { t.sx += (1 - t.sx) * Math.min(1, dt * 15); t.sy += (1 - t.sy) * Math.min(1, dt * 15); }
    }
    if (state === "SWAP" || state === "REVERT") {
      stateT -= dt;
      const dur = state === "SWAP" ? 0.14 : 0.16;
      const p0 = 1 - (1 - Math.max(0, stateT) / dur) ** 3;
      const a = grid[swapA[1]][swapA[0]], b = grid[swapB[1]][swapB[0]];
      if (state === "SWAP") {
        a.dx = swapA[0] + (swapB[0] - swapA[0]) * p0; a.dy = swapA[1] + (swapB[1] - swapA[1]) * p0;
        b.dx = swapB[0] + (swapA[0] - swapB[0]) * p0; b.dy = swapB[1] + (swapA[1] - swapB[1]) * p0;
      } else {
        a.dx = swapB[0] + (swapA[0] - swapB[0]) * p0; a.dy = swapB[1] + (swapA[1] - swapB[1]) * p0;
        b.dx = swapA[0] + (swapB[0] - swapA[0]) * p0; b.dy = swapA[1] + (swapB[1] - swapA[1]) * p0;
      }
      if (stateT <= 0) {
        if (state === "SWAP") {
          grid[swapA[1]][swapA[0]] = b; grid[swapB[1]][swapB[0]] = a;
          b.dx = swapA[0]; b.dy = swapA[1]; a.dx = swapB[0]; a.dy = swapB[1];
          if (a.booster === B_ORB || b.booster === B_ORB || (a.booster && b.booster)) {
            combo = 0; tryDual(swapA, swapB); return;
          }
          const runs = findRuns();
          if (runs.length) {
            const merged = new Set(); let spB = B_NONE, spPos = swapB, spCol = grid[swapB[1]][swapB[0]].color;
            for (const r of runs) {
              for (const k of r) merged.add(k);
              if (r.size >= 5) spB = B_ORB;
              else if (r.size === 4 && !spB) spB = Math.abs(swapB[0] - swapA[0]) > 0 ? B_COL : B_ROW;
            }
            if (runs.length >= 2 && !spB) spB = B_BOMB;
            if (!merged.has(key(swapB[0], swapB[1]))) {
              const any = [...merged][0]; spPos = [any % N, Math.floor(any / N)];
            }
            spCol = grid[spPos[1]][spPos[0]].color; combo = 0;
            triggerBurst(merged, spB, spPos, spCol, true);
          } else { GameAudio.invalid(); state = "REVERT"; stateT = 0.16; }
        } else {
          a.dx = swapA[0]; a.dy = swapA[1]; b.dx = swapB[0]; b.dy = swapB[1]; state = "IDLE";
        }
      }
    } else if (state === "BURST") {
      stateT -= dt;
      for (let y = 0; y < N; y++) for (let x = 0; x < N; x++) {
        const t = grid[y][x];
        if (t?.dying) {
          t.dt += dt; const p0 = Math.min(1, t.dt / 0.2);
          t.sx = t.sy = p0 < 0.35 ? 1 + p0 * 0.7 : Math.max(0, 1.24 * (1 - (p0 - 0.35) / 0.65));
        }
      }
      if (stateT <= 0) finishBurst();
    } else if (state === "FALL") {
      let moving = false, landed = false;
      for (let y = 0; y < N; y++) for (let x = 0; x < N; x++) {
        const t = grid[y][x]; if (!t) continue;
        t.dx += (x - t.dx) * Math.min(1, dt * 18);
        if (t.dy < y - 0.01) {
          t.vy = Math.min(24, t.vy + 34 * dt); t.dy += t.vy * dt;
          if (t.dy >= y) {
            t.dy = y; const imp = Math.min(1, t.vy / 15);
            t.sx = 1 + 0.22 * imp; t.sy = 1 - 0.2 * imp; t.vy = 0; landed = true;
          } else moving = true;
        } else t.dy = y;
      }
      if (landed) GameAudio.land();
      if (!moving) checkAfterFall();
    }
  }

  function draw() {
    const W = canvas.width, H = canvas.height, cs = cellSize();
    const sx = shake > 0.2 ? (Math.random() * 2 - 1) * shake : 0;
    const sy = shake > 0.2 ? (Math.random() * 2 - 1) * shake : 0;
    ctx.save();
    ctx.fillStyle = "#3b2b20";
    ctx.fillRect(0, 0, W, H);
    ctx.translate(sx, sy);

    for (let y = 0; y < N; y++) for (let x = 0; x < N; x++) {
      const inP = preview.has(key(x, y));
      ctx.fillStyle = inP ? "#f2e2b6" : ((x + y) % 2 === 0 ? "#ede3ce" : "#e3d7be");
      ctx.beginPath();
      ctx.roundRect(8 + x * cs + 2, 8 + y * cs + 2, cs - 4, cs - 4, 9);
      ctx.fill();
      if (inP) { ctx.strokeStyle = "#c1352b"; ctx.lineWidth = 2.6; ctx.stroke(); }
    }

    for (let y = 0; y < N; y++) for (let x = 0; x < N; x++) {
      const t = grid[y][x]; if (!t) continue;
      const cx = 8 + (t.dx + 0.5) * cs, cy = 8 + (t.dy + 0.5) * cs;
      const pulse = preview.has(key(x, y)) ? 1.06 + 0.05 * Math.sin(time * 9) : 1;
      ctx.save(); ctx.translate(cx, cy); ctx.scale(t.sx * pulse, t.sy * pulse);
      const sz = cs * 0.9;
      if (t.booster === B_ORB) ctx.drawImage(imgs.booster_orb, -sz / 2, -sz / 2, sz, sz);
      else {
        ctx.drawImage(imgs[`gem_${t.color}`], -sz / 2, -sz / 2, sz, sz);
        if (t.booster === B_ROW) ctx.drawImage(imgs.booster_row, -sz / 2, -sz / 2, sz, sz);
        else if (t.booster === B_COL) ctx.drawImage(imgs.booster_col, -sz / 2, -sz / 2, sz, sz);
        else if (t.booster === B_BOMB) ctx.drawImage(imgs.booster_bomb, -sz / 2, -sz / 2, sz, sz);
      }
      if (t.ice > 0) ctx.drawImage(imgs.overlay_ice, -cs * 0.49, -cs * 0.49, cs * 0.98, cs * 0.98);
      if (t.flash > 0.05) {
        ctx.fillStyle = `rgba(255,252,242,${t.flash * 0.8})`;
        ctx.beginPath(); ctx.arc(0, 0, cs * 0.42, 0, Math.PI * 2); ctx.fill();
      }
      ctx.restore();
    }

    for (const b of beams) {
      const a = Math.max(0, b.life / b.maxLife);
      ctx.strokeStyle = b.col; ctx.globalAlpha = a * 0.85; ctx.lineWidth = b.w * a; ctx.lineCap = "round";
      ctx.beginPath(); ctx.moveTo(b.x1, b.y1); ctx.lineTo(b.x2, b.y2); ctx.stroke();
      ctx.strokeStyle = "#faf5eb"; ctx.lineWidth = b.w * 0.35 * a; ctx.stroke();
      ctx.globalAlpha = 1;
    }
    for (const r of rings) {
      const t0 = 1 - Math.max(0, r.life / r.maxLife);
      ctx.strokeStyle = r.col; ctx.globalAlpha = (1 - t0) * 0.85; ctx.lineWidth = (1 - t0) * 5;
      ctx.beginPath(); ctx.arc(r.x, r.y, r.r0 + (r.r1 - r.r0) * (1 - (1 - t0) ** 3), 0, Math.PI * 2); ctx.stroke();
      ctx.globalAlpha = 1;
    }
    for (const pt of particles) {
      const a = Math.max(0, pt.life / pt.maxLife);
      ctx.save(); ctx.translate(pt.x, pt.y); ctx.rotate(pt.rot);
      ctx.fillStyle = pt.col; ctx.globalAlpha = a;
      if (pt.kind === 1) { ctx.beginPath(); ctx.arc(0, 0, pt.size * 0.65 * a, 0, Math.PI * 2); ctx.fill(); }
      else ctx.fillRect(-pt.size * a, -pt.size * 0.7 * a, pt.size * 2 * a, pt.size * 1.4 * a);
      ctx.restore();
    }
    ctx.globalAlpha = 1;
    for (const f of floats) {
      const t0 = 1 - Math.max(0, f.life / f.maxLife);
      const sc = t0 < 0.2 ? 0.6 + t0 * 2.6 : 1.12 - (t0 - 0.2) * 0.25;
      ctx.save(); ctx.translate(f.x, f.y); ctx.scale(sc, sc);
      ctx.globalAlpha = 1 - t0; ctx.textAlign = "center";
      ctx.font = `bold ${f.size}px "SimSun","Songti SC",serif`;
      ctx.fillStyle = "#faf5eb"; ctx.fillText(f.text, 1.5, 1.5);
      ctx.fillStyle = f.col; ctx.fillText(f.text, 0, 0);
      ctx.restore();
    }
    ctx.restore();
  }

  function tick(ts) {
    const dt = Math.min(0.05, Math.max(0.001, (ts - lastT) / 1000));
    lastT = ts; update(dt); draw(); raf = requestAnimationFrame(tick);
  }

  function canvasPt(e) {
    const rect = canvas.getBoundingClientRect();
    return [((e.clientX - rect.left) * canvas.width) / rect.width, ((e.clientY - rect.top) * canvas.height) / rect.height];
  }

  function onDown(e) {
    if (state !== "IDLE") return;
    const [x, y] = canvasPt(e), cs = cellSize();
    const gx = Math.floor((x - 8) / cs), gy = Math.floor((y - 8) / cs);
    if (!valid(gx, gy) || !grid[gy][gx]) { preview.clear(); syncHud(); return; }
    if (swapMode) { dragStart = [gx, gy]; downPos = [x, y]; return; }
    const t = grid[gy][gx];
    if (t.booster) { combo = 0; triggerBurst(new Set([key(gx, gy)]), B_NONE, null, 0, true); return; }
    const g = findGroup(gx, gy);
    if (g.size < 2) {
      GameAudio.invalid(); preview.clear(); t.sx = 1.22; t.sy = 0.8; syncHud(); return;
    }
    if (!singleTap && !preview.has(key(gx, gy))) {
      preview = g; GameAudio.select();
      for (const k of g) { const gt = grid[Math.floor(k / N)][k % N]; gt.sx = 1.15; gt.sy = 0.88; }
      syncHud();
    } else {
      const spB = g.size >= 9 ? B_ORB : (g.size >= 7 ? B_BOMB : (g.size >= 5 ? (Math.random() < 0.5 ? B_ROW : B_COL) : B_NONE));
      combo = 0; triggerBurst(g, spB, [gx, gy], t.color, true);
    }
  }

  function onMove(e) {
    if (!swapMode || !dragStart || state !== "IDLE") return;
    const [x, y] = canvasPt(e), dx = x - downPos[0], dy = y - downPos[1];
    if (Math.max(Math.abs(dx), Math.abs(dy)) >= cellSize() * 0.32) {
      let [tx, ty] = dragStart;
      if (Math.abs(dx) > Math.abs(dy)) tx += dx > 0 ? 1 : -1;
      else ty += dy > 0 ? 1 : -1;
      const src = dragStart; dragStart = null;
      if (valid(tx, ty) && grid[ty][tx]) {
        swapA = src; swapB = [tx, ty]; GameAudio.select(); state = "SWAP"; stateT = 0.14;
      }
    }
  }

  return {
    init(cbModal, cbStats) {
      loadImgs(); canvas = document.getElementById("gems-canvas"); ctx = canvas.getContext("2d");
      onModal = cbModal; onStats = cbStats;
      canvas.addEventListener("pointerdown", onDown);
      window.addEventListener("pointermove", onMove);
      window.addEventListener("pointerup", () => { dragStart = null; });
      document.getElementById("gems-reset").onclick = () => { GameAudio.select(); startNew(stageMode); };
      document.getElementById("gems-mode-tap").onclick = () => { if (swapMode) { swapMode = false; GameAudio.select(); startNew(stageMode); } };
      document.getElementById("gems-mode-swap").onclick = () => { if (!swapMode) { swapMode = true; GameAudio.select(); startNew(stageMode); } };
      document.getElementById("gems-stage-btn").onclick = () => { GameAudio.select(); startNew(!stageMode); };
      document.getElementById("gems-single-tap").onclick = () => {
        singleTap = !singleTap; localStorage.setItem("ym_single_tap", singleTap ? "1" : "0");
        preview.clear(); GameAudio.select(); syncHud();
      };
    },
    start() {
      startNew(stageMode); cancelAnimationFrame(raf); lastT = performance.now(); raf = requestAnimationFrame(tick);
    },
    stop() { cancelAnimationFrame(raf); },
  };
})();
