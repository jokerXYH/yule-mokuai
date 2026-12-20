// 窑彩辨色（OKLCH 感知均匀色差 + 釉面瓷砖质感 + 失败对比标尺）
window.ColorBlocksModule = (() => {
  const Q_LABELS = ["偏浅", "偏暗", "偏暖", "偏冷"];
  let canvas, ctx, raf = 0, lastT = 0;
  let timed = true, assist = localStorage.getItem("ym_assist") === "1";
  let score = 0, level = 1, streak = 0, lives = 3;
  let timeLeft = 45, maxTime = 45;
  let gridN = 3, targetIdx = 0, qType = 0, deltaVal = 0;
  let baseCol = "", tgtCol = "", baseEdge = "", tgtEdge = "";
  let boardPop = 0, shakeT = 0, wrongIdx = -1, wrongShake = 0, over = false, animT = 0;
  let ripples = [];
  let onModal = () => {}, onStats = () => {};

  function oklch(L, C, hDeg) {
    const rad = (hDeg * Math.PI) / 180;
    const a = C * Math.cos(rad), b = C * Math.sin(rad);
    const l_ = L + 0.3963377774 * a + 0.2158037573 * b;
    const m_ = L - 0.1055613458 * a - 0.0638541728 * b;
    const s_ = L - 0.0894841775 * a - 1.2914855480 * b;
    const l = l_ ** 3, m = m_ ** 3, s = s_ ** 3;
    const lin = (x) => {
      const c = Math.max(0, Math.min(1, x));
      return Math.round((c <= 0.0031308 ? 12.92 * c : 1.055 * c ** (1 / 2.4) - 0.055) * 255);
    };
    return `rgb(${lin(4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s)},${lin(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s)},${lin(-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s)})`;
  }

  function bestKey() { return timed ? "ym_best_color_timed" : "ym_best_color_zen"; }
  function getBest() { return Number(localStorage.getItem(bestKey()) || 0); }
  function setBest(v) { if (v > getBest()) localStorage.setItem(bestKey(), String(v)); onStats(); }

  function nextRound() {
    gridN = Math.min(7, 3 + Math.floor((level - 1) / 4));
    targetIdx = Math.floor(Math.random() * gridN * gridN);
    wrongIdx = -1;
    const h = Math.random() * 360, L = 0.56 + Math.random() * 0.14, C = 0.11 + Math.random() * 0.06;
    qType = level <= 4 ? 0 : (level <= 8 ? Math.floor(Math.random() * 2) : Math.floor(Math.random() * 4));
    if (qType <= 1) {
      const dL = Math.max(0.026, 0.145 - (level - 1) * 0.0085);
      deltaVal = dL;
      const tL = qType === 0 ? Math.min(0.88, L + dL) : Math.max(0.28, L - dL);
      baseCol = oklch(L, C, h); tgtCol = oklch(tL, C, h);
      baseEdge = oklch(L - 0.14, C, h); tgtEdge = oklch(tL - 0.14, C, h);
    } else {
      const dH = Math.max(6, 26 - (level - 6) * 1.4);
      deltaVal = dH;
      const tH = qType === 2 ? (h - dH + 360) % 360 : (h + dH) % 360;
      baseCol = oklch(L, C, h); tgtCol = oklch(L, C, tH);
      baseEdge = oklch(L - 0.14, C, h); tgtEdge = oklch(L - 0.14, C, tH);
    }
    boardPop = 1;
    syncHud();
  }

  function syncHud() {
    document.getElementById("color-q").textContent = `第 ${level} 题 · 找${Q_LABELS[qType]}`;
    document.getElementById("color-score").textContent = `${score} 分`;
    document.getElementById("color-streak").textContent = streak >= 2 ? `连对 ${streak}` : "";
    document.getElementById("color-r-label").textContent = timed ? "剩余时间" : "剩余机会";
    document.getElementById("color-r-val").textContent = timed ? `${timeLeft.toFixed(1)}s` : "●".repeat(lives) + "○".repeat(3 - lives);
    document.getElementById("color-bar-wrap").style.visibility = timed ? "visible" : "hidden";
    const fill = document.getElementById("color-bar");
    fill.style.width = `${Math.max(0, Math.min(100, (timeLeft / maxTime) * 100))}%`;
    fill.style.background = timeLeft <= 8 ? "#c1352b" : "#3e7057";
    document.getElementById("color-hint").textContent = `当前考题：找出唯一「${Q_LABELS[qType]}」的釉砖`;
    document.getElementById("color-assist").textContent = assist ? "辅助纹·开" : "辅助纹·关";
    document.getElementById("color-timed").classList.toggle("active", timed);
    document.getElementById("color-zen").classList.toggle("active", !timed);
  }

  function rank() {
    if (score >= 420) return "宗师眸光";
    if (score >= 240) return "秋毫明察";
    if (score >= 120) return "匠心识色";
    return "初窥窑门";
  }

  function finish() {
    over = true;
    setBest(score);
    GameAudio.invalid();
    const diffTxt = qType <= 1 ? `异色（ΔL ${deltaVal.toFixed(3)}）` : `异色（ΔH ${deltaVal.toFixed(1)}°）`;
    const extra = `<div class="swatch-row">
      <div><div class="swatch-box" style="background:${baseCol}"></div><div class="swatch-cap">底色</div></div>
      <div><div class="swatch-box" style="background:${tgtCol}"></div><div class="swatch-cap">${diffTxt}</div></div>
    </div>`;
    onModal({
      seal: "鉴",
      title: `${rank()} · ${score} 分`,
      body: `第 ${level} 题止步 · 本模式最高 ${getBest()} 分\n底层棋盘已标出正确答案。`,
      extra,
      actions: [
        ["再来一局", () => restart(timed)],
        ["返回大厅", () => window.AppNav.home()],
      ],
    });
  }

  function roundRect(x, y, w, h, r) {
    ctx.beginPath();
    ctx.moveTo(x + r, y);
    ctx.arcTo(x + w, y, x + w, y + h, r);
    ctx.arcTo(x + w, y + h, x, y + h, r);
    ctx.arcTo(x, y + h, x, y, r);
    ctx.arcTo(x, y, x + w, y, r);
    ctx.closePath();
  }

  function draw() {
    const W = canvas.width, H = canvas.height;
    ctx.fillStyle = "#3b2b20";
    ctx.fillRect(0, 0, W, H);
    const pad = 12, gap = Math.max(4, 12 - gridN);
    const ts = (W - pad * 2 - gap * (gridN - 1)) / gridN;
    const shx = shakeT > 0 ? Math.sin(shakeT * 38) * 7 * shakeT : 0;
    const popSc = 1 - 0.1 * boardPop;

    ctx.save();
    ctx.translate(shx, 0);
    for (let i = 0; i < gridN * gridN; i++) {
      const gx = i % gridN, gy = Math.floor(i / gridN), isT = i === targetIdx;
      const cx = pad + gx * (ts + gap) + ts / 2, cy = pad + gy * (ts + gap) + ts / 2;
      const wx = i === wrongIdx ? Math.sin(wrongShake * 32) * 5 : 0;
      ctx.save();
      ctx.translate(cx + wx, cy);
      let sc = popSc;
      if (over && isT) sc *= 1.06 + 0.05 * Math.sin(animT * 6);
      ctx.scale(sc, sc);
      const half = ts / 2, r = Math.min(14, ts * 0.22);
      // 底座厚度
      ctx.fillStyle = isT ? tgtEdge : baseEdge;
      roundRect(-half, -half + 3.5, ts, ts, r);
      ctx.fill();
      // 釉面
      ctx.fillStyle = isT ? tgtCol : baseCol;
      roundRect(-half, -half - 1.5, ts, ts, r);
      ctx.fill();
      // 顶部柔光
      ctx.fillStyle = "rgba(255,255,255,0.28)";
      roundRect(-half + ts * 0.1, -half + ts * 0.06, ts * 0.56, ts * 0.12, r * 0.45);
      ctx.fill();
      ctx.fillStyle = "rgba(255,255,255,0.18)";
      ctx.beginPath();
      ctx.arc(half - ts * 0.2, -half + ts * 0.16, ts * 0.045, 0, Math.PI * 2);
      ctx.fill();
      // 色弱微纹
      if (assist && isT) {
        ctx.strokeStyle = "rgba(255,255,255,0.38)";
        ctx.lineWidth = 1.6;
        for (let d = -ts * 0.45; d <= ts * 0.45; d += ts * 0.26) {
          ctx.beginPath();
          ctx.moveTo(d - ts * 0.12, -ts * 0.12);
          ctx.lineTo(d + ts * 0.12, ts * 0.12);
          ctx.stroke();
        }
      }
      ctx.strokeStyle = over && isT ? "#f3c86a" : (i === wrongIdx ? "#c1352b" : "rgba(32,27,24,0.34)");
      ctx.lineWidth = over && isT ? 4 : (i === wrongIdx ? 3 : 1.6);
      roundRect(-half, -half - 1.5, ts, ts, r);
      ctx.stroke();
      ctx.restore();
    }
    for (const rp of ripples) {
      const a = Math.max(0, rp.life / rp.maxLife);
      ctx.strokeStyle = `rgba(243,200,106,${a * 0.9})`;
      ctx.lineWidth = 4.5 * a;
      ctx.beginPath();
      ctx.arc(rp.x, rp.y, rp.r, 0, Math.PI * 2);
      ctx.stroke();
    }
    ctx.restore();
  }

  function tick(ts) {
    const dt = Math.min(0.05, Math.max(0.001, (ts - lastT) / 1000));
    lastT = ts;
    animT += dt;
    boardPop = Math.max(0, boardPop - dt * 4.5);
    shakeT = Math.max(0, shakeT - dt * 4);
    wrongShake = Math.max(0, wrongShake - dt * 3.8);
    ripples = ripples.filter((rp) => {
      rp.life -= dt;
      rp.r = rp.maxR * (1 - (1 - (1 - rp.life / rp.maxLife)) ** 3);
      return rp.life > 0;
    });
    if (timed && !over) {
      timeLeft -= dt;
      if (timeLeft <= 0) { timeLeft = 0; finish(); }
      syncHud();
    }
    draw();
    raf = requestAnimationFrame(tick);
  }

  function restart(isTimed) {
    timed = isTimed; score = 0; level = 1; streak = 0; lives = 3;
    timeLeft = maxTime = 45; over = false; wrongIdx = -1; ripples = [];
    nextRound();
  }

  function handleClick(e) {
    if (over) return;
    const rect = canvas.getBoundingClientRect();
    const x = ((e.clientX - rect.left) * canvas.width) / rect.width;
    const y = ((e.clientY - rect.top) * canvas.height) / rect.height;
    const pad = 12, gap = Math.max(4, 12 - gridN);
    const ts = (canvas.width - pad * 2 - gap * (gridN - 1)) / gridN;
    const gx = Math.floor((x - pad) / (ts + gap)), gy = Math.floor((y - pad) / (ts + gap));
    if (gx < 0 || gx >= gridN || gy < 0 || gy >= gridN) return;
    const idx = gy * gridN + gx;
    const cx = pad + gx * (ts + gap) + ts / 2, cy = pad + gy * (ts + gap) + ts / 2;
    if (idx === targetIdx) {
      streak++;
      score += 10 + Math.min(20, streak * 2);
      setBest(score);
      if (timed) timeLeft = Math.min(maxTime, timeLeft + 1.8);
      level++;
      ripples.push({ x: cx, y: cy, r: 0, maxR: ts * 1.45, life: 0.36, maxLife: 0.36 });
      GameAudio.tileOk(streak);
      nextRound();
    } else {
      streak = 0; wrongIdx = idx; wrongShake = 1; shakeT = 1;
      GameAudio.invalid();
      if (timed) { timeLeft = Math.max(0, timeLeft - 3.5); if (timeLeft <= 0) finish(); }
      else { lives--; if (lives <= 0) finish(); }
      syncHud();
    }
  }

  return {
    init(cbModal, cbStats) {
      canvas = document.getElementById("color-canvas");
      ctx = canvas.getContext("2d");
      onModal = cbModal; onStats = cbStats;
      canvas.addEventListener("click", handleClick);
      document.getElementById("color-reset").onclick = () => { GameAudio.select(); restart(timed); };
      document.getElementById("color-timed").onclick = () => { if (!timed) { GameAudio.select(); restart(true); } };
      document.getElementById("color-zen").onclick = () => { if (timed) { GameAudio.select(); restart(false); } };
      document.getElementById("color-assist").onclick = () => {
        assist = !assist; localStorage.setItem("ym_assist", assist ? "1" : "0");
        GameAudio.select(); syncHud();
      };
    },
    start() {
      restart(timed);
      cancelAnimationFrame(raf);
      lastT = performance.now();
      raf = requestAnimationFrame(tick);
    },
    stop() { cancelAnimationFrame(raf); },
  };
})();
