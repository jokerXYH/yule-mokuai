// Keep the original match, tutorial and AI isolated from the other game views.
window.RingGame = (() => {
  const root = document.getElementById("view-ring");
  const $ = selector => root.querySelector(selector);
  const board = $("#board"), tools = $("#tools"), dialog = document.getElementById("modal");
  const store = localStorage;
  const effect = (ok = true) => ok ? GameAudio.select() : GameAudio.invalid();
  const hint = text => { $("#hint").textContent = text; };
  let cleanup;
  function button(parent, label, fn) {
    const b = document.createElement("button");
    b.type = "button";
    b.className = "paper-btn";
    b.textContent = label;
    b.onclick = fn;
    parent.append(b);
    return b;
  }
  function grid(size, handle) {
    return Array.from({length: size * size}, (_, i) => button(board, "", () => handle(i)));
  }
  function popup(title, body, actions) {
    // Closing the lesson or result sheet via Escape should also leave that state.
    dialog.oncancel = event => {
      event.preventDefault();
      dialog.close();
      actions[0][1]?.();
    };
    dialog.addEventListener("close", () => { dialog.oncancel = null; }, {once:true});
    AppNav.openModal({seal:"弈", title, body, actions});
  }
  function score(blue, orange) {
    localStorage.setItem("ym_best_ring", Math.max(blue, Number(store.ym_best_ring)||0));
    $("#score").innerHTML = '<span>蓝方 · 你　'+blue+'</span><span>橙方 · 电脑　'+orange+'</span>';
  }
  function end(title) {
    GameAudio.stamp();
    popup(title, $("#score").innerText+"\n最高占子 "+store.ym_best_ring+" 枚", [["再来一局", start],["返回大厅",AppNav.home]]);
  }
  function stop() {
    cleanup?.();
    cleanup = null;
    board.replaceChildren();
    tools.replaceChildren();
  }
  function start() {
    stop();
    cleanup = ataxx();
  }
  $("#ring-reset").onclick = start;
  return {start, stop};

function ataxx() {
  const SIZE = 7;
  const TOTAL = SIZE * SIZE;
  const GUIDE_KEY = "ringGuideDone";

  const a = Array(TOTAL).fill(0);
  a[0] = a[TOTAL - 1] = 1;
  a[SIZE - 1] = a[TOTAL - SIZE] = 2;

  const dist = (i, j) =>
    Math.max(
      Math.abs((i % SIZE) - (j % SIZE)),
      Math.abs(Math.floor(i / SIZE) - Math.floor(j / SIZE)),
    );
  const countOn = (arr, p) => arr.filter((v) => v === p).length;
  const legalOn = (arr, i, j) => Boolean(arr[i] && !arr[j] && dist(i, j) <= 2);
  const canOn = (arr, p) =>
    arr.some((v, i) => v === p && arr.some((_, j) => legalOn(arr, i, j)));

  const reducedMotion = () =>
    Boolean(
      window.matchMedia &&
        window.matchMedia("(prefers-reduced-motion: reduce)").matches,
    );

  function readStore(key) {
    try {
      return store[key];
    } catch {
      return "";
    }
  }

  function writeStore(key, val) {
    try {
      store[key] = val;
    } catch {
      /* ignore storage errors in restricted contexts */
    }
  }

  // Sort flipped neighbors clockwise starting from directly above the landing cell.
  function orderedFlips(arr, target, mover) {
    const cr = Math.floor(target / SIZE);
    const cc = target % SIZE;
    const dirs = [
      [-1, 0],
      [-1, 1],
      [0, 1],
      [1, 1],
      [1, 0],
      [1, -1],
      [0, -1],
      [-1, -1],
    ];
    const out = [];
    for (const [dr, dc] of dirs) {
      const nr = cr + dr;
      const nc = cc + dc;
      if (nr < 0 || nr >= SIZE || nc < 0 || nc >= SIZE) continue;
      const k = nr * SIZE + nc;
      if (arr[k] && arr[k] !== mover) out.push(k);
    }
    return out;
  }

  const GUIDE_STEPS = [
    {
      id: "copy",
      title: "复制",
      mode: "guided",
      blue: [23],
      orange: [33],
      pick: 23,
      target: 24,
      copyPick: "点亮起的蓝棋，准备落子。",
      copyTarget: "实心点是复制，原棋保留。点亮格。",
      wrongPick: "先点闪烁框里的蓝棋。",
      wrongTarget: "点右边亮格复制，再试一次。",
      doneText: "复制成功！蓝棋多了一枚。",
    },
    {
      id: "jump",
      title: "跳跃",
      mode: "guided",
      blue: [22],
      orange: [40],
      pick: 22,
      target: 24,
      copyPick: "再点这枚蓝棋，试试跳远一点。",
      copyTarget: "空心圈是跳跃，原棋移走。点亮格。",
      wrongPick: "先点闪烁框里的蓝棋。",
      wrongTarget: "沿虚线跳进空心圈试试。",
      doneText: "跳跃成功！原位置已清空。",
    },
    {
      id: "flip",
      title: "翻转",
      mode: "guided",
      blue: [23],
      orange: [17, 18, 25, 31],
      pick: 23,
      target: 24,
      copyPick: "点蓝棋，把周围橙棋翻成蓝。",
      copyTarget: "落点四周（含斜角）全变蓝。点亮格。",
      wrongPick: "先点闪烁框里的蓝棋。",
      wrongTarget: "点中间亮格，一举翻四枚橙棋。",
      doneText: "漂亮！周围 4 枚橙棋都翻蓝了。",
    },
    {
      id: "quiz",
      title: "小测",
      mode: "quiz",
      blue: [29, 37],
      orange: [15, 17, 18, 25, 32],
      goalFlips: 3,
      hintMove: [37, 24],
      copyIdle: "自由选点：一步翻 3 枚以上橙棋。",
      copySel: "挑个能翻最多橙棋的落点。",
      copyHint: "提示：用下方蓝棋跳过空位，落进橙棋中间。",
    },
  ];

  // Live match state (never touched while the tutorial is active).
  let selected = -1,
    turn = 1,
    timer = null,
    last = -1,
    history = [],
    states = [],
    hard = readStore("ringHard") === "1",
    finished = false,
    worker = null,
    resumeAI = false,
    disposed = false;

  // Tutorial state (isolated board, never updates score/best or invokes AI).
  let tutActive = false,
    tutFromMatch = false,
    tutStep = 0,
    tutPhase = "pick",
    tutBoard = Array(TOTAL).fill(0),
    tutSel = -1,
    tutLast = -1,
    tutBusy = false,
    tutFails = 0,
    tutShowHint = false,
    tutHintLocked = "";

  // Managed timers, RAFs, animations and temporary DOM layers for clean teardown.
  const timers = new Set();
  const rafs = new Set();
  const anims = new Set();
  let fxEpoch = 0;

  function after(fn, ms) {
    const id = setTimeout(() => {
      timers.delete(id);
      if (!disposed) fn();
    }, ms);
    timers.add(id);
    return id;
  }

  function nextFrame(fn) {
    if (typeof requestAnimationFrame !== "function") return null;
    const id = requestAnimationFrame(() => {
      rafs.delete(id);
      if (!disposed) fn();
    });
    rafs.add(id);
    return id;
  }

  function trackAnim(el, frames, options) {
    if (!el || !el.animate || reducedMotion()) return null;
    const anim = el.animate(frames, options);
    anims.add(anim);
    anim.onfinish = () => anims.delete(anim);
    anim.oncancel = () => anims.delete(anim);
    return anim;
  }

  function cancelAI() {
    clearTimeout(timer);
    timer = null;
    worker?.terminate();
    worker = null;
  }

  function clearFx() {
    fxEpoch++;
    for (const id of timers) clearTimeout(id);
    timers.clear();
    for (const id of rafs) cancelAnimationFrame(id);
    rafs.clear();
    for (const anim of anims) {
      try {
        anim.cancel();
      } catch {
        /* ignore already finished */
      }
    }
    anims.clear();
    fxAnim.replaceChildren();
    fxGuide.replaceChildren();
    for (const b of cells) {
      b.classList.remove(
        "fx-hide",
        "fx-pre-1",
        "fx-pre-2",
        "fx-land",
        "fx-grow",
        "fx-wrong",
        "fx-flip-flash",
      );
    }
  }

  function makeBoardState(step) {
    const b = Array(TOTAL).fill(0);
    for (const i of step.blue) b[i] = 1;
    for (const i of step.orange) b[i] = 2;
    return b;
  }

  const gameEl = root;
  const scoreEl = $("#score");
  const hintEl = $("#hint");
  const prevHintLive = hintEl.getAttribute("aria-live");
  hintEl.setAttribute("aria-live", "polite");

  const cells = grid(SIZE, handleCellClick);

  // Non-grid overlay layers mounted at the end of #board so cell indices stay intact.
  const fxLayer = document.createElement("div");
  fxLayer.className = "ataxx-fx";
  fxLayer.setAttribute("aria-hidden", "true");
  const fxGuide = document.createElement("div");
  fxGuide.className = "ataxx-fx-guide";
  const fxAnim = document.createElement("div");
  fxAnim.className = "ataxx-fx-anim";
  fxLayer.append(fxGuide, fxAnim);
  board.append(fxLayer);

  // Compact tutorial progress strip inserted right above #board only while tutorial is open.
  const tutBar = document.createElement("div");
  tutBar.className = "tut-bar";
  tutBar.hidden = true;
  const tutDots = document.createElement("div");
  tutDots.className = "tut-dots";
  const dotEls = GUIDE_STEPS.map((s, idx) => {
    const d = document.createElement("span");
    d.className = "tut-dot";
    d.setAttribute("aria-label", s.title);
    tutDots.append(d);
    return d;
  });
  const tutLabel = document.createElement("span");
  tutLabel.className = "tut-label";
  const tutCounter = document.createElement("span");
  tutCounter.className = "tut-counter";
  tutBar.append(tutDots, tutLabel, tutCounter);
  board.before(tutBar);

  // Formal match toolbar buttons.
  const undo = button(tools, "悔棋", () => {
    if (tutActive) return;
    const prev = history.pop();
    if (!prev) return;
    cancelAI();
    clearFx();
    finished = false;
    resumeAI = false;
    states.length = prev.len;
    a.splice(0, TOTAL, ...prev.a);
    turn = 1;
    selected = -1;
    last = prev.last;
    draw();
  });
  const level = button(tools, hard ? "难度 · 高手" : "难度 · 休闲", () => {
    if (tutActive) return;
    hard = !hard;
    writeStore("ringHard", hard ? "1" : "0");
    level.textContent = hard ? "难度 · 高手" : "难度 · 休闲";
  });
  const rulesBtn = button(tools, "规则", () => {
    if (tutActive) return;
    popup(
      "星环棋",
      "你执蓝棋先手。点自己的棋子，再点亮起的空格。\n\n近一格复制，远两格跳跃，斜向也可以。落点周围一圈橙棋都会变蓝。无路可走自动让行。\n\n消灭对手或双方无路时，多子者胜。相同局面第三次出现或满 160 手和棋。",
      [["明白了"]],
    );
  });
  const guideBtn = button(tools, "教学", () => {
    if (tutActive || finished) return;
    startGuide(true);
  });
  const matchButtons = [undo, level, rulesBtn, guideBtn];

  // Tutorial toolbar buttons.
  const tutPrevBtn = button(tools, "上一步", () => {
    if (!tutActive || tutStep <= 0) return;
    effect();
    enterStep(tutStep - 1);
  });
  const tutHintBtn = button(tools, "提示", () => {
    if (!tutActive || tutBusy) return;
    const step = GUIDE_STEPS[tutStep];
    if (step.mode !== "quiz") return;
    tutShowHint = true;
    tutHintLocked = step.copyHint;
    effect();
    drawGuide();
  });
  const tutSkipBtn = button(tools, "跳过教学", () => closeGuide(true));
  const tutButtons = [tutPrevBtn, tutHintBtn, tutSkipBtn];

  function syncToolbarMode() {
    for (const b of matchButtons) b.hidden = tutActive;
    for (const b of tutButtons) b.hidden = !tutActive;
    tutBar.hidden = !tutActive;
    gameEl.classList.toggle("tut-on", tutActive);
    if (tutActive) {
      const skipText = tutFromMatch ? "返回对局" : "跳过教学";
      tutSkipBtn.textContent = skipText;
      tutPrevBtn.disabled = tutStep <= 0;
      const isQuiz = GUIDE_STEPS[tutStep].mode === "quiz";
      tutHintBtn.hidden = !isQuiz;
      tutHintBtn.disabled = tutBusy || tutShowHint;
    }
  }

  function cellCenter(idx) {
    const el = cells[idx];
    return {
      x: el.offsetLeft + el.offsetWidth / 2,
      y: el.offsetTop + el.offsetHeight / 2,
      w: el.offsetWidth,
      h: el.offsetHeight,
    };
  }

  function renderBoardCells(arr, sel, lastIdx, extra) {
    const target = extra?.target ?? -1;
    const pick = extra?.pick ?? -1;
    const previewFlips = extra?.previewFlips;
    const allowAllBlue = extra?.allowAllBlue ?? false;

    cells.forEach((b, i) => {
      const r = Math.floor(i / SIZE);
      const c = i % SIZE;
      const d = sel >= 0 && legalOn(arr, sel, i) ? dist(sel, i) : 0;
      let cls = "ring r" + arr[i];
      if ((r + c) % 2 === 1) cls += " alt";
      if (i === sel) cls += " selected";
      if (d) cls += " d" + d;
      if (i === lastIdx) cls += " latest";
      if (i === pick) cls += " t-pick";
      if (i === target) cls += " t-target";
      if (previewFlips && previewFlips.has(i)) cls += " t-flip-preview";
      if (allowAllBlue && arr[i] === 1 && sel < 0) cls += " t-pick-soft";
      b.className = cls;

      const labelParts = [
        r + 1 + "行" + (c + 1) + "列",
        ["空", "蓝", "橙"][arr[i]],
      ];
      if (d === 1) labelParts.push("复制");
      else if (d === 2) labelParts.push("跳跃");
      if (i === pick) labelParts.push("点击选中");
      if (i === target) labelParts.push("教学目标");
      if (previewFlips && previewFlips.has(i)) labelParts.push("将被翻转");
      b.setAttribute("aria-label", labelParts.join(""));
    });
  }

  function drawGuideScore(bCount, oCount) {
    const step = GUIDE_STEPS[tutStep];
    scoreEl.innerHTML =
      `<span>教学 ${tutStep + 1}/${GUIDE_STEPS.length} · ${step.title}</span>` +
      `<span>蓝 ${bCount}　对　橙 ${oCount}</span>`;
  }

  function createSvgEl(tag, attrs = {}) {
    const el = document.createElementNS("http://www.w3.org/2000/svg", tag);
    for (const [k, v] of Object.entries(attrs)) el.setAttribute(k, String(v));
    return el;
  }

  function renderGuidePointer() {
    fxGuide.replaceChildren();
    if (!tutActive || tutBusy) return;

    const w = board.clientWidth;
    const h = board.clientHeight;
    if (!w || !h) {
      nextFrame(() => {
        if (tutActive && !tutBusy) renderGuidePointer();
      });
      return;
    }

    const step = GUIDE_STEPS[tutStep];
    let pickCell = -1;
    let arrowFrom = -1;
    let arrowTo = -1;
    let isJump = false;

    if (step.mode === "guided") {
      if (tutPhase === "pick") {
        pickCell = step.pick;
      } else if (tutPhase === "target") {
        pickCell = step.target;
        arrowFrom = step.pick;
        arrowTo = step.target;
        isJump = dist(arrowFrom, arrowTo) === 2;
      }
    } else if (step.mode === "quiz" && tutShowHint) {
      const [hf, ht] = step.hintMove;
      if (tutSel === hf) {
        pickCell = ht;
        arrowFrom = hf;
        arrowTo = ht;
        isJump = dist(hf, ht) === 2;
      } else {
        pickCell = hf;
        arrowFrom = hf;
        arrowTo = ht;
        isJump = dist(hf, ht) === 2;
      }
    }

    // Draw arrow / jump arc behind the pointer finger.
    if (arrowFrom >= 0 && arrowTo >= 0) {
      const p1 = cellCenter(arrowFrom);
      const p2 = cellCenter(arrowTo);
      const dx = p2.x - p1.x;
      const dy = p2.y - p1.y;
      const len = Math.hypot(dx, dy) || 1;
      const ux = dx / len;
      const uy = dy / len;
      const padStart = isJump ? p1.w * 0.22 : p1.w * 0.34;
      const padEnd = isJump ? p2.w * 0.24 : p2.w * 0.32;
      const sx = p1.x + ux * padStart;
      const sy = (isJump ? p1.y - p1.h * 0.28 : p1.y) + uy * padStart;
      const ex = p2.x - ux * padEnd;
      const ey = (isJump ? p2.y - p2.h * 0.14 : p2.y) - uy * padEnd;

      const svg = createSvgEl("svg", {
        class: isJump ? "ataxx-arrow is-jump" : "ataxx-arrow is-copy",
        viewBox: `0 0 ${w} ${h}`,
      });

      let tx = ux;
      let ty = uy;
      let dPath;
      if (isJump) {
        // Curve upward/inward so the jump arc clearly hops over the gap.
        const midX = (sx + ex) / 2;
        const midY = (sy + ey) / 2;
        const lift = Math.max(p1.w * 0.92, len * 0.36);
        let nx = -uy;
        let ny = ux;
        if (ny > 0.2) {
          nx = -nx;
          ny = -ny;
        }
        let cx = midX + nx * lift;
        let cy = midY + ny * lift;
        cx = Math.max(12, Math.min(w - 12, cx));
        cy = Math.max(8, Math.min(h - 12, cy));
        dPath = `M ${sx.toFixed(1)} ${sy.toFixed(1)} Q ${cx.toFixed(1)} ${cy.toFixed(1)} ${ex.toFixed(1)} ${ey.toFixed(1)}`;
        const ddx = ex - cx;
        const ddy = ey - cy;
        const dl = Math.hypot(ddx, ddy) || 1;
        tx = ddx / dl;
        ty = ddy / dl;
      } else {
        dPath = `M ${sx.toFixed(1)} ${sy.toFixed(1)} L ${ex.toFixed(1)} ${ey.toFixed(1)}`;
      }

      const bgPath = createSvgEl("path", {
        d: dPath,
        class: "arrow-shadow",
      });
      const fgPath = createSvgEl("path", {
        d: dPath,
        class: "arrow-line",
      });
      const headLen = Math.max(8, Math.min(12, p1.w * 0.24));
      const wing = headLen * 0.72;
      const hx1 = ex - tx * headLen - ty * wing;
      const hy1 = ey - ty * headLen + tx * wing;
      const hx2 = ex - tx * headLen + ty * wing;
      const hy2 = ey - ty * headLen - tx * wing;
      const headD = `M ${hx1.toFixed(1)} ${hy1.toFixed(1)} L ${ex.toFixed(1)} ${ey.toFixed(1)} L ${hx2.toFixed(1)} ${hy2.toFixed(1)}`;
      const headBg = createSvgEl("path", { d: headD, class: "arrow-shadow" });
      const headFg = createSvgEl("path", { d: headD, class: "arrow-head" });
      svg.append(bgPath, headBg, fgPath, headFg);
      fxGuide.append(svg);
    }

    // Draw pixel pointer hand anchored safely inside the board frame.
    if (pickCell >= 0) {
      const pt = cellCenter(pickCell);
      const r = Math.floor(pickCell / SIZE);
      const c = pickCell % SIZE;
      const handSize = Math.round(Math.max(24, Math.min(34, pt.w * 0.72)));
      const hand = document.createElement("div");
      hand.className = "ataxx-hand";
      const flipX = c >= SIZE - 1;
      const below = r < SIZE - 1;
      hand.style.width = handSize + "px";
      hand.style.height = handSize + "px";
      const px = flipX
        ? pt.x - handSize * 0.72
        : pt.x - handSize * 0.22;
      const py = below ? pt.y + pt.h * 0.28 : pt.y - pt.h * 0.24 - handSize;
      hand.style.left = Math.max(2, Math.min(w - handSize - 2, px)) + "px";
      hand.style.top = Math.max(2, Math.min(h - handSize - 2, py)) + "px";
      if (!below) hand.classList.add("is-down");
      if (flipX) hand.classList.add("is-flip");
      fxGuide.append(hand);
    }
  }

  function drawGuide(overrideHint) {
    const step = GUIDE_STEPS[tutStep];
    syncToolbarMode();
    dotEls.forEach((d, idx) => {
      d.className =
        "tut-dot" +
        (idx < tutStep ? " is-done" : idx === tutStep ? " is-now" : "");
    });
    const stageText =
      step.mode === "quiz"
        ? "自由选点实战"
        : tutPhase === "pick"
          ? step.title + " · 先选子"
          : step.title + " · 再落子";
    tutLabel.textContent = stageText;
    tutCounter.textContent = tutStep + 1 + " / " + GUIDE_STEPS.length;
    drawGuideScore(countOn(tutBoard, 1), countOn(tutBoard, 2));

    let pick = -1;
    let target = -1;
    let previewFlips = null;
    let allowAllBlue = false;

    if (step.mode === "guided" && !tutBusy) {
      if (tutPhase === "pick") {
        pick = step.pick;
      } else if (tutPhase === "target") {
        target = step.target;
        const flips = orderedFlips(tutBoard, step.target, 1);
        if (flips.length) previewFlips = new Set(flips);
      }
    } else if (step.mode === "quiz" && !tutBusy) {
      if (tutShowHint) {
        if (tutSel === step.hintMove[0]) {
          target = step.hintMove[1];
          previewFlips = new Set(orderedFlips(tutBoard, target, 1));
        } else {
          pick = step.hintMove[0];
        }
      } else {
        allowAllBlue = true;
      }
    }

    renderBoardCells(tutBoard, tutSel, tutLast, {
      pick,
      target,
      previewFlips,
      allowAllBlue,
    });

    if (overrideHint) {
      hint(overrideHint);
    } else if (tutHintLocked) {
      hint(tutHintLocked);
    } else if (step.mode === "guided") {
      hint(tutPhase === "pick" ? step.copyPick : step.copyTarget);
    } else {
      hint(tutSel >= 0 ? step.copySel : step.copyIdle);
    }
    renderGuidePointer();
  }

  function draw() {
    if (tutActive) {
      drawGuide();
      return;
    }
    syncToolbarMode();
    undo.disabled = !history.length;
    const bCount = countOn(a, 1);
    const oCount = countOn(a, 2);
    score(bCount, oCount);
    renderBoardCells(a, selected, last, null);
    fxGuide.replaceChildren();
    hint(
      turn === 2
        ? "橙方思考中…"
        : selected < 0
          ? "你执蓝棋，点一枚棋子，同化周围的橙棋。"
          : "实心点复制，空心圈跳跃。再点蓝棋可改选。",
    );
  }

  function spawnRing(idx, cls, delayMs, durationMs) {
    const pt = cellCenter(idx);
    const ring = document.createElement("div");
    ring.className = "ataxx-ripple " + cls;
    const size = Math.round(pt.w * 0.9);
    ring.style.width = size + "px";
    ring.style.height = size + "px";
    ring.style.left = pt.x - size / 2 + "px";
    ring.style.top = pt.y - size / 2 + "px";
    fxAnim.append(ring);
    after(() => {
      if (!ring.isConnected) return;
      ring.classList.add("go");
      after(() => ring.remove(), durationMs + 40);
    }, delayMs);
  }

  function playMoveFx(from, to, oldBoard, nextBoard, opts) {
    const isGuide = Boolean(opts?.isGuide);
    const mover = nextBoard[to];
    const d = dist(from, to);
    const flips = orderedFlips(oldBoard, to, mover).filter(
      (k) => oldBoard[k] && oldBoard[k] !== nextBoard[k],
    );
    const token = fxEpoch;

    if (reducedMotion()) {
      opts?.onDone?.();
      return;
    }

    const pFrom = cellCenter(from);
    const pTo = cellCenter(to);
    let flipStart = d === 2 ? (isGuide ? 360 : 230) : isGuide ? 110 : 70;
    const flightMs = d === 2 ? (isGuide ? 390 : 250) : isGuide ? 200 : 140;
    const stagger = isGuide ? 110 : 58;
    const flipDur = isGuide ? 330 : 240;

    // Hide flipped targets behind their previous face until each tile's turn to flip.
    for (const k of flips) {
      cells[k].classList.add(oldBoard[k] === 1 ? "fx-pre-1" : "fx-pre-2");
    }

    if (d === 2) {
      cells[to].classList.add("fx-hide");
      spawnRing(from, mover === 1 ? "is-blue" : "is-orange", 0, 260);

      const fly = document.createElement("div");
      fly.className = "ataxx-fly r" + mover;
      const size = Math.round(pFrom.w * 0.86);
      fly.style.width = size + "px";
      fly.style.height = size + "px";
      fly.style.left = "0px";
      fly.style.top = "0px";
      fxAnim.append(fly);

      const mx = (pFrom.x + pTo.x) / 2;
      const my = (pFrom.y + pTo.y) / 2;
      const arcLift = Math.max(pFrom.w * 0.88, Math.hypot(pTo.x - pFrom.x, pTo.y - pFrom.y) * 0.34);
      const cx = mx;
      const cy = my - arcLift;

      const sampleAt = (t) => {
        const it = 1 - t;
        return {
          x: it * it * pFrom.x + 2 * it * t * cx + t * t * pTo.x,
          y: it * it * pFrom.y + 2 * it * t * cy + t * t * pTo.y,
        };
      };

      const frames = [];
      for (let s = 0; s <= 12; s++) {
        const t = s / 12;
        const pos = sampleAt(t);
        let sx = 1;
        let sy = 1;
        if (t < 0.15) {
          sx = 0.94;
          sy = 1.08;
        } else if (t > 0.3 && t < 0.72) {
          const boost = 1 + Math.sin(t * Math.PI) * 0.2;
          sx = boost;
          sy = boost;
        } else if (t >= 0.92) {
          sx = 1.08;
          sy = 0.92;
        }
        frames.push({
          transform: `translate(${(pos.x - size / 2).toFixed(1)}px, ${(pos.y - size / 2).toFixed(1)}px) scale(${sx.toFixed(2)}, ${sy.toFixed(2)})`,
        });
      }

      // Pixel trail dots along the parabola.
      for (const ratio of [0.22, 0.48, 0.74]) {
        const tp = sampleAt(ratio);
        after(() => {
          if (token !== fxEpoch) return;
          const dot = document.createElement("div");
          dot.className = "ataxx-trail " + (mover === 1 ? "is-blue" : "is-orange");
          const ds = Math.max(6, Math.round(pFrom.w * (0.2 + ratio * 0.06)));
          dot.style.width = ds + "px";
          dot.style.height = ds + "px";
          dot.style.left = tp.x - ds / 2 + "px";
          dot.style.top = tp.y - ds / 2 + "px";
          fxAnim.append(dot);
          const aTrail = trackAnim(
            dot,
            [
              { opacity: 0.75, transform: "scale(1)" },
              { opacity: 0, transform: "scale(0.3)" },
            ],
            { duration: isGuide ? 320 : 210, easing: "ease-out", fill: "forwards" },
          );
          after(() => dot.remove(), isGuide ? 340 : 230);
          void aTrail;
        }, Math.round(flightMs * ratio * 0.78));
      }

      trackAnim(fly, frames, {
        duration: flightMs,
        easing: "cubic-bezier(0.28, 0.14, 0.34, 1)",
        fill: "forwards",
      });

      after(() => {
        if (token !== fxEpoch) return;
        fly.remove();
        cells[to].classList.remove("fx-hide");
        cells[to].classList.add("fx-land");
        spawnRing(to, mover === 1 ? "is-blue" : "is-orange", 0, 300);
        after(() => cells[to].classList.remove("fx-land"), 220);
      }, flightMs);
    } else {
      // Copy move: quick glowing bridge from origin to destination + pop-in.
      const beam = document.createElement("div");
      beam.className = "ataxx-beam " + (mover === 1 ? "is-blue" : "is-orange");
      const dx = pTo.x - pFrom.x;
      const dy = pTo.y - pFrom.y;
      const len = Math.hypot(dx, dy);
      const deg = (Math.atan2(dy, dx) * 180) / Math.PI;
      beam.style.width = Math.max(8, len) + "px";
      beam.style.left = pFrom.x + "px";
      beam.style.top = pFrom.y + "px";
      beam.style.transform = `translateY(-50%) rotate(${deg.toFixed(1)}deg)`;
      fxAnim.append(beam);
      trackAnim(
        beam,
        [
          { opacity: 0.9, transform: `translateY(-50%) rotate(${deg.toFixed(1)}deg) scaleX(0.25)` },
          { opacity: 0.75, transform: `translateY(-50%) rotate(${deg.toFixed(1)}deg) scaleX(1)` },
          { opacity: 0, transform: `translateY(-50%) rotate(${deg.toFixed(1)}deg) scaleX(1)` },
        ],
        { duration: isGuide ? 280 : 190, easing: "ease-out", fill: "forwards" },
      );
      after(() => beam.remove(), isGuide ? 300 : 210);

      cells[to].classList.add("fx-grow");
      spawnRing(to, mover === 1 ? "is-blue" : "is-orange", 0, 260);
      after(() => cells[to].classList.remove("fx-grow"), 240);
    }

    // Sequential radial flips for assimilated opponent stones.
    let liveBlue = isGuide ? countOn(oldBoard, 1) + (d === 1 ? 1 : 0) : 0;
    let liveOrange = isGuide ? countOn(oldBoard, 2) : 0;
    if (isGuide && flips.length) {
      drawGuideScore(liveBlue, liveOrange);
    }

    flips.forEach((k, idx) => {
      const start = flipStart + idx * stagger;
      after(() => {
        if (token !== fxEpoch) return;
        const cell = cells[k];
        trackAnim(
          cell,
          [
            { transform: "scaleX(1) translateY(0)" },
            { transform: "scaleX(0.08) translateY(-3px)", offset: 0.45 },
            { transform: "scaleX(1.1) translateY(-1px)", offset: 0.8 },
            { transform: "scaleX(1) translateY(0)" },
          ],
          { duration: flipDur, easing: "ease-out" },
        );
        after(() => {
          if (token !== fxEpoch) return;
          cell.classList.remove("fx-pre-1", "fx-pre-2");
          cell.classList.add("fx-flip-flash");
          spawnRing(k, mover === 1 ? "is-blue" : "is-orange", 0, 260);
          if (isGuide) {
            liveBlue++;
            liveOrange = Math.max(0, liveOrange - 1);
            drawGuideScore(liveBlue, liveOrange);
          }
          after(() => cell.classList.remove("fx-flip-flash"), 240);
        }, Math.round(flipDur * 0.45));
      }, start);
    });

    const totalMs = flips.length
      ? flipStart + (flips.length - 1) * stagger + flipDur + 30
      : flightMs + 60;

    after(() => {
      if (token !== fxEpoch) return;
      opts?.onDone?.();
    }, totalMs);
  }

  function nudgeWrong(idx, msg) {
    effect(false);
    const el = cells[idx];
    el.classList.remove("fx-wrong");
    if (!reducedMotion()) {
      void el.offsetWidth;
      el.classList.add("fx-wrong");
      after(() => el.classList.remove("fx-wrong"), 220);
    }
    hint(msg);
  }

  function applyGuideMove(from, to) {
    const step = GUIDE_STEPS[tutStep];
    const old = [...tutBoard];
    const flips = orderedFlips(old, to, 1);
    if (dist(from, to) === 2) tutBoard[from] = 0;
    tutBoard[to] = 1;
    for (const k of flips) tutBoard[k] = 1;
    tutSel = -1;
    tutLast = to;
    tutBusy = true;
    tutHintLocked = "";
    fxGuide.replaceChildren();
    syncToolbarMode();
    effect(true);

    renderBoardCells(tutBoard, -1, tutLast, null);
    if (step.mode === "guided") {
      hint(step.doneText);
      playMoveFx(from, to, old, tutBoard, {
        isGuide: true,
        onDone: () => {
          after(() => {
            if (!tutActive) return;
            enterStep(tutStep + 1);
          }, 520);
        },
      });
      return;
    }

    // Quiz step: accept any legal move, check whether at least goalFlips flipped.
    const success = flips.length >= step.goalFlips;
    if (success) {
      hint(`漂亮！一举翻转 ${flips.length} 枚橙棋！`);
      playMoveFx(from, to, old, tutBoard, {
        isGuide: true,
        onDone: () => {
          after(() => {
            if (!tutActive) return;
            showGuideComplete();
          }, 520);
        },
      });
      return;
    }

    tutFails++;
    hint(`这步只翻了 ${flips.length} 枚，再试试一次翻 3 枚以上。`);
    playMoveFx(from, to, old, tutBoard, {
      isGuide: true,
      onDone: () => {
        after(() => {
          if (!tutActive) return;
          tutBoard = makeBoardState(step);
          tutSel = -1;
          tutLast = -1;
          tutBusy = false;
          if (tutFails >= 2) {
            tutShowHint = true;
            tutHintLocked = step.copyHint;
          } else {
            tutHintLocked = `刚才只翻了 ${flips.length} 枚，换个蓝棋或落点再试。`;
          }
          drawGuide();
        }, 680);
      },
    });
  }

  function showGuideComplete() {
    if (disposed || !tutActive) return;
    writeStore(GUIDE_KEY, "1");
    tutBusy = false;
    drawGuideScore(countOn(tutBoard, 1), countOn(tutBoard, 2));
    hint("教学完成！点击开始对局。");
    const actionLabel = tutFromMatch ? "返回对局" : "开始对局";
    const desc =
      "近一格复制，隔一格跳跃。\n" +
      "落点周围一圈橙棋都会变蓝。\n\n" +
      "消灭对手或双方无路时，多子胜。\n" +
      "局面重复 3 次或满 160 手和棋。\n\n" +
      (tutFromMatch
        ? "原对局已原样保留，继续对局吧。"
        : "教学不记分，现在正式开始对局。");
    popup("教学完成！", desc, [
      [actionLabel, () => closeGuide(true)],
      ["再看一遍", () => enterStep(0)],
    ]);
  }

  function enterStep(idx) {
    clearFx();
    tutStep = Math.max(0, Math.min(GUIDE_STEPS.length - 1, idx));
    const step = GUIDE_STEPS[tutStep];
    tutBoard = makeBoardState(step);
    tutSel = -1;
    tutLast = -1;
    tutPhase = step.mode === "guided" ? "pick" : "free";
    tutBusy = false;
    tutFails = 0;
    tutShowHint = false;
    tutHintLocked = "";
    drawGuide();
  }

  function startGuide(fromMatch) {
    clearFx();
    if (fromMatch && turn === 2 && !finished) resumeAI = true;
    cancelAI();
    tutActive = true;
    tutFromMatch = fromMatch;
    enterStep(0);
  }

  function closeGuide(markDone) {
    if (markDone) writeStore(GUIDE_KEY, "1");
    clearFx();
    tutActive = false;
    tutBusy = false;
    tutSel = -1;
    tutLast = -1;
    tutHintLocked = "";
    draw();
    if (resumeAI && turn === 2 && !finished && !disposed) {
      resumeAI = false;
      timer = setTimeout(computer, 420);
    } else {
      resumeAI = false;
    }
  }

  function handleGuideClick(i) {
    if (tutBusy) return;
    const step = GUIDE_STEPS[tutStep];

    if (step.mode === "guided") {
      if (tutPhase === "pick") {
        if (i === step.pick) {
          tutSel = i;
          tutPhase = "target";
          effect(true);
          drawGuide();
        } else {
          nudgeWrong(i, step.wrongPick);
        }
        return;
      }
      if (tutPhase === "target") {
        if (i === step.target) {
          applyGuideMove(step.pick, step.target);
        } else if (i === step.pick) {
          hint(step.copyTarget);
        } else {
          nudgeWrong(i, step.wrongTarget);
        }
      }
      return;
    }

    // Free-choice quiz mode.
    if (tutBoard[i] === 1) {
      tutSel = i === tutSel ? -1 : i;
      effect(true);
      drawGuide();
      return;
    }
    if (tutSel >= 0 && legalOn(tutBoard, tutSel, i)) {
      applyGuideMove(tutSel, i);
      return;
    }
    nudgeWrong(
      i,
      tutSel < 0
        ? "先点任意一枚蓝棋。"
        : "点亮起实心点或空心圈的空格。",
    );
  }

  function handleCellClick(i) {
    if (tutActive) {
      handleGuideClick(i);
      return;
    }
    if (turn !== 1 || finished) return;
    if (a[i] === 1) {
      clearFx();
      selected = i === selected ? -1 : i;
      effect();
      draw();
      return;
    }
    if (selected >= 0 && legalOn(a, selected, i)) {
      clearFx();
      history.push({ a: [...a], last, len: states.length });
      move(selected, i);
    }
  }

  function move(i, j) {
    const old = [...a];
    if (dist(i, j) === 2) a[i] = 0;
    a[j] = turn;
    for (let k = 0; k < TOTAL; k++) {
      if (a[k] && dist(j, k) === 1) a[k] = turn;
    }
    selected = -1;
    last = j;
    turn = 3 - turn;
    const passed = !canOn(a, turn);
    if (passed) turn = 3 - turn;
    draw();
    effect();
    playMoveFx(i, j, old, a, { isGuide: false });

    const key = a.join("") + turn;
    states.push(key);
    const tie =
      states.length >= 160 || states.filter((v) => v === key).length >= 3;
    if (!countOn(a, 1) || !countOn(a, 2) || !canOn(a, turn) || tie) {
      finished = true;
      const delta = countOn(a, 1) - countOn(a, 2);
      function conclude() {
        if (disposed || tutActive) return;
        if (dialog.open) {
          timer = setTimeout(conclude, 250);
          return;
        }
        end(tie || !delta ? "平局" : delta > 0 ? "蓝方胜利" : "橙方胜利");
      }
      timer = setTimeout(conclude, 520);
      return;
    }
    if (passed) {
      hint(turn === 1 ? "橙方无路，请继续落子。" : "蓝方无路，橙方继续。");
    }
    if (turn === 2) timer = setTimeout(computer, 500);
  }

  function acceptMove(pair) {
    if (disposed || tutActive || turn !== 2 || finished) return;
    if (pair && a[pair[0]] === 2 && legalOn(a, pair[0], pair[1])) {
      return move(pair[0], pair[1]);
    }
    for (let i = 0; i < TOTAL; i++) {
      if (a[i] !== 2) continue;
      const j = a.findIndex((_, k) => legalOn(a, i, k));
      if (j >= 0) return move(i, j);
    }
  }

  function computer() {
    if (disposed || tutActive) return;
    if (dialog.open || document.hidden) {
      timer = setTimeout(computer, 300);
      return;
    }
    if (hard && window.Worker && location.protocol !== "file:") {
      try {
        worker ??= new Worker("ring-worker.js");
        worker.onmessage = ({ data }) => {
          acceptMove(data);
        };
        worker.onerror = () => {
          cancelAI();
          acceptMove(ringAI([...a], true));
        };
        worker.postMessage(a);
        return;
      } catch {
        cancelAI();
      }
    }
    acceptMove(ringAI([...a], hard));
  }

  const onResize = () => {
    if (tutActive && !tutBusy) renderGuidePointer();
  };
  window.addEventListener("resize", onResize);

  if (readStore(GUIDE_KEY) !== "1") {
    startGuide(false);
  } else {
    draw();
  }

  return function cleanup() {
    disposed = true;
    cancelAI();
    clearFx();
    window.removeEventListener("resize", onResize);
    tutBar.remove();
    fxLayer.remove();
    gameEl.classList.remove("tut-on");
    if (prevHintLive === null) hintEl.removeAttribute("aria-live");
    else hintEl.setAttribute("aria-live", prevHintLive);
  };
}

})();
