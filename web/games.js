// 图标与游戏 ID 同名。启动函数可返回清理函数。
const games = {
  colors: ["异色方块", "找出唯一的不同色", "休闲", "#e7dcff", colors],
  gems: ["宝石消消乐", "点击相连的同色宝石", "益智", "#ffdfeb", gems],
  tower: ["史莱姆防线", "建造炮塔，守护城堡", "策略", "#dbf5d9", tower],
  memo: ["记忆翻翻牌", "翻开卡片，配对图案", "益智", "#dceeff", memory],
  blocks: ["方块拼图", "拼满一行或一列", "策略", "#fff0c7", blocks],
  snake: ["像素贪吃蛇", "吃掉果实，躲开自己", "休闲", "#d4f6f1", snake],
};
const rand = (n) => Math.floor(Math.random() * n);
const range = (n) => Array.from({ length: n }, (_, i) => i);
const palette = ["#ff7885", "#ffda58", "#76dfa8", "#7fc8ff", "#c39aff"];
function hint(s) {
  $("#hint").textContent = s;
}
function grid(n, click) {
  board.replaceChildren();
  board.style.gridTemplateColumns = "repeat(" + n + ",1fr)";
  return range(n * n).map((i) => {
    const b = button(board, "", () => click(i));
    b.setAttribute("aria-label", "第" + (i + 1) + "格");
    return b;
  });
}
function colors() {
  let lives = 3,
    target;
  function next() {
    const size = Math.min(7, 3 + Math.floor(points / 40)),
      h = rand(360);
    target = rand(size * size);
    const cells = grid(size, (i) => {
      if (i === target) {
        effect();
        score(points + 10, "机会 " + lives);
        next();
      } else if (!cells[i].disabled) {
        cells[i].textContent = "×";
        cells[i].disabled = true;
        effect(false);
        score(points, "机会 " + --lives);
        if (!lives) {
          cells[target].textContent = "✓";
          end();
        }
      }
    });
    cells.forEach(
      (b, i) =>
        (b.style.background =
          "hsl(" +
          h +
          " 78% " +
          (i === target ? 61 + Math.max(4, 21 - Math.floor(points / 14)) : 61) +
          "%)"),
    );
  }
  hint("点出颜色更浅的一格，点错三次结束。");
  score(0, "机会 3");
  next();
}
function gems() {
  const n = 7,
    a = range(49).map(() => rand(5)),
    marks = ["♦", "★", "●", "▲", "♥"];
  let left = 20;
  function group(i) {
    const set = new Set([i]);
    for (const j of set)
      for (const k of [j - n, j + n, j - 1, j + 1])
        if (
          a[j] === a[k] &&
          (Math.abs(j - k) === n || Math.floor(k / n) === Math.floor(j / n))
        )
          set.add(k);
    return set;
  }
  const cells = grid(n, (i) => {
    const g = group(i);
    if (g.size < 2) {
      effect(false);
      hint("选相邻的同色宝石，至少两颗。");
      return;
    }
    effect();
    for (const j of g) a[j] = -1;
    for (let x = 0; x < n; x++) {
      const col = range(n)
        .map((y) => a[y * n + x])
        .filter((v) => v >= 0);
      for (let y = n - 1; y >= 0; y--) a[y * n + x] = col.pop() ?? rand(5);
    }
    hint("消除 " + g.size + " 颗，获得 " + g.size ** 2 + " 分");
    score(points + g.size ** 2, "剩余 " + --left + " 步");
    draw();
    if (!left) end("步数用完啦");
  });
  function draw() {
    if (!a.some((_, i) => group(i).size > 1)) a[1] = a[0];
    cells.forEach((b, i) => {
      b.style.background = palette[a[i]];
      b.textContent = marks[a[i]];
    });
  }
  score(0, "剩余 20 步");
  hint("点上下左右相连的同色宝石，数量的平方就是得分。");
  draw();
}
function memory() {
  const faces = [..."🐟🍎🐸🐣🌸🍄🐙🍉"],
    deck = faces.concat(faces);
  for (let i = 15; i > 0; i--) {
    let j = rand(i + 1);
    [deck[i], deck[j]] = [deck[j], deck[i]];
  }
  let first = -1,
    timer,
    matches = 0,
    moves = 0;
  function hide(i) {
    cells[i].textContent = "?";
    cells[i].style.background = "#c7b3ff";
  }
  const cells = grid(4, (i) => {
    if (timer || i === first) return;
    cells[i].textContent = deck[i];
    cells[i].style.background = "#fff3cf";
    if (first < 0) {
      first = i;
      effect();
      return;
    }
    moves++;
    if (deck[first] === deck[i]) {
      effect();
      cells[i].disabled = cells[first].disabled = true;
      first = -1;
      score(points + Math.max(10, 120 - moves * 5), "配对 " + ++matches + "/8");
      if (matches === 8) end(moves + " 次完成配对");
    } else {
      effect(false);
      timer = setTimeout(() => {
        hide(first);
        hide(i);
        first = -1;
        timer = null;
      }, 700);
    }
  });
  cells.forEach((_, i) => hide(i));
  hint("每次翻两张，越少次配完得分越高。");
  return () => clearTimeout(timer);
}
function blocks() {
  const a = Array(49).fill(-1);
  let piece, color;
  function rotate(p) {
    return p.map(([x, y]) => [Math.max(...p.map((t) => t[1])) - y, x]);
  }
  function fit(i, p) {
    return p.every(([x, y]) => (i % 7) + x < 7 && a[i + x + y * 7] === -1);
  }
  const cells = grid(7, (i) => {
    if (!fit(i, piece)) {
      effect(false);
      return;
    }
    effect();
    piece.forEach(([x, y]) => (a[i + x + y * 7] = color));
    const clear = new Set();
    let lines = 0;
    for (let j = 0; j < 7; j++)
      for (const row of [
        range(7).map((x) => j * 7 + x),
        range(7).map((y) => y * 7 + j),
      ])
        if (row.every((k) => a[k] >= 0)) {
          lines++;
          row.forEach((k) => clear.add(k));
        }
    clear.forEach((k) => (a[k] = -1));
    score(points + piece.length + lines ** 2 * 30);
    next();
  });
  const preview = document.createElement("div");
  tools.append(preview);
  button(tools, "旋转", () => {
    piece = rotate(piece);
    draw();
  });
  function draw() {
    cells.forEach((b, i) => (b.style.background = palette[a[i]] || "#efebfa"));
    preview.style.cssText =
      "display:grid;grid-template-columns:repeat(4,17px);grid-auto-rows:17px;gap:2px";
    preview.replaceChildren();
    for (const [x, y] of piece) {
      const el = document.createElement("i");
      preview.append(el);
      el.style.cssText =
        "border:2px solid;border-radius:4px;background:" +
        palette[color] +
        ";grid-area:" +
        (y + 1) +
        "/" +
        (x + 1);
    }
  }
  function next() {
    piece = [
      [
        [0, 0],
        [1, 0],
      ],
      [
        [0, 0],
        [1, 0],
        [0, 1],
      ],
      [
        [0, 0],
        [1, 0],
        [2, 0],
        [3, 0],
      ],
      [
        [0, 0],
        [1, 0],
        [0, 1],
        [1, 1],
      ],
      [
        [0, 0],
        [1, 0],
        [2, 0],
        [1, 1],
      ],
    ][rand(5)];
    color = rand(5);
    draw();
    for (let j = 0; j < 4; j++) {
      if (a.some((_, i) => fit(i, piece))) return;
      piece = rotate(piece);
    }
    end("没有空位啦");
  }
  hint("点棋盘放置下方图形，以左上角定位。整行或整列填满即消除。");
  next();
}
function canvas() {
  const el = document.createElement("canvas");
  el.width = el.height = 320;
  board.append(el);
  return el.getContext("2d");
}
function snake() {
  const ctx = canvas(),
    el = ctx.canvas;
  let body = [119, 118, 117],
    dir = 1,
    next = 1,
    food = 123,
    timer,
    start;
  function draw() {
    ctx.fillStyle = "#e6f8d3";
    ctx.fillRect(0, 0, 320, 320);
    for (const i of range(256)) {
      ctx.fillStyle =
        i === food
          ? "#fa4863"
          : i === body[0]
            ? "#28465b"
            : body.includes(i)
              ? "#26ab77"
              : "#d7f0c4";
      ctx.fillRect((i % 16) * 20 + 1, Math.floor(i / 16) * 20 + 1, 18, 18);
    }
  }
  function tick() {
    if (dialog.open || document.hidden) {
      timer = setTimeout(tick, 200);
      return;
    }
    dir = next;
    const i = body[0] + dir;
    if (
      i < 0 ||
      i >= 256 ||
      Math.abs((i % 16) - (body[0] % 16)) > 1 ||
      body.slice(0, -1).includes(i)
    )
      return end();
    body.unshift(i);
    if (i === food) {
      effect();
      score(points + 10);
      const free = range(256).filter((k) => !body.includes(k));
      if (!free.length) return end("吃满全场");
      food = free[rand(free.length)];
    } else body.pop();
    draw();
    timer = setTimeout(tick, Math.max(115, 285 - points / 2));
  }
  function turn(v) {
    if (v !== -dir) next = v;
    if (!timer) {
      pause.textContent = "暂停";
      timer = setTimeout(tick, 180);
    }
  }
  const pause = button(tools, "开始", () => {
    if (!timer) return turn(next);
    clearTimeout(timer);
    timer = null;
    pause.textContent = "继续";
  });
  const keys = ["ArrowLeft", "ArrowUp", "ArrowDown", "ArrowRight"],
    dirs = [-1, -16, 16, 1];
  keys.forEach((k, i) => button(tools, "←↑↓→"[i], () => turn(dirs[i])));
  function key(e) {
    if (keys.includes(e.key)) {
      e.preventDefault();
      turn(dirs[keys.indexOf(e.key)]);
    }
  }
  window.addEventListener("keydown", key);
  el.onpointerdown = (e) => {
    start = [e.clientX, e.clientY];
    el.setPointerCapture(e.pointerId);
  };
  el.onpointerup = (e) => {
    if (!start) return;
    const x = e.clientX - start[0],
      y = e.clientY - start[1];
    start = null;
    if (Math.max(Math.abs(x), Math.abs(y)) > 8)
      turn(Math.abs(x) > Math.abs(y) ? Math.sign(x) : Math.sign(y) * 16);
  };
  draw();
  hint("滑动或按方向键转弯，避开四壁和蛇身。");
  return () => {
    clearTimeout(timer);
    window.removeEventListener("keydown", key);
  };
}
function tower() {
  const ctx = canvas(),
    el = ctx.canvas;
  ctx.imageSmoothingEnabled = false;
  const sprites = ["tower", "green", "purple"].map((name) => {
    const img = new Image();
    img.src = name + ".png";
    return img;
  });
  const seed = daily ? Number(day().replaceAll("-", "")) : rand(100);
  const path = [
    [0, 41],
    [267, 41],
    [267, 160],
    [52, 160],
    [52, 277],
    [320, 277],
  ];
  const pads = [
    [60, 99],
    [158, 99],
    [220, 99],
    [105, 218],
    [167, 218],
    [258, 218],
  ].map(([x, y]) => ({ x, y, l: 0, cool: 0 }));
  if (seed % 2) {
    path.forEach((p) => (p[1] = 320 - p[1]));
    pads.forEach((p) => (p.y = 320 - p.y));
  }
  let wave = 0,
    hp = 6,
    cash = 45,
    queue = 0,
    spawn = 0,
    foes = [],
    shots = [],
    running = false,
    frame,
    last = 0,
    paused = false;
  const stamp = day();
  function status() {
    score(points, "第 " + wave + " 波 · ♥ " + hp + " · 金币 " + cash);
  }
  const go = button(tools, "开始第 1 波", () => {
    if (running) {
      paused = !paused;
      go.textContent = paused ? "继续" : "暂停";
      return;
    }
    if (!pads.some((p) => p.l)) {
      hint("先点一个 + 建造炮塔。");
      return;
    }
    running = true;
    queue = 6 + ++wave;
    spawn = 0;
    go.textContent = "暂停";
    status();
  });
  el.onclick = (e) => {
    if (paused) return;
    const rect = el.getBoundingClientRect(),
      x = ((e.clientX - rect.left) * 320) / rect.width,
      y = ((e.clientY - rect.top) * 320) / rect.height;
    const p = pads.find((t) => Math.hypot(t.x - x, t.y - y) < 29);
    if (!p) return;
    const cost = 15 + 5 * p.l;
    if (p.l === 3 || cash < cost) {
      effect(false);
      hint(p.l === 3 ? "炮塔已满级" : "金币不足，需要 " + cost + " 枚");
      return;
    }
    effect();
    cash -= cost;
    p.l++;
    status();
    instructions();
  };
  function instructions() {
    hint(
      "点 + 建塔花 15 金币，再点升级花 20 / 25。" +
        (daily ? "守住 5 波即通关。" : "挑战无限波次。"),
    );
  }
  function update(dt) {
    spawn -= dt;
    if (queue && spawn <= 0) {
      const fast = (queue + seed) % 4 === 0;
      const life =
        (3 + wave * 2 + Math.max(0, wave - 4) ** 2) * (fast ? 0.72 : 1);
      foes.push({
        x: 0,
        y: path[0][1],
        seg: 1,
        life,
        max: life,
        speed: (fast ? 62 : 41) + wave * 3,
        fast,
      });
      queue--;
      spawn = 0.78;
    }
    for (const f of foes) {
      const [x, y] = path[f.seg],
        len = Math.hypot(x - f.x, y - f.y),
        move = f.speed * dt;
      if (len <= move) {
        f.x = x;
        f.y = y;
        if (++f.seg === path.length) {
          hp--;
          f.life = 0;
          status();
          effect(false);
        }
      } else {
        f.x += ((x - f.x) * move) / len;
        f.y += ((y - f.y) * move) / len;
      }
    }
    for (const p of pads) {
      if (!p.l || (p.cool -= dt) > 0) continue;
      const target = foes.find(
        (f) => f.life > 0 && Math.hypot(p.x - f.x, p.y - f.y) < 83 + p.l * 8,
      );
      if (!target) continue;
      p.cool = 0.46 - 0.05 * p.l;
      target.life -= p.l;
      shots.push({ ...p, tx: target.x, ty: target.y, t: 0.1 });
      if (target.life <= 0) {
        cash += 2;
        points += 10;
        status();
      }
    }
    foes = foes.filter((f) => f.life > 0);
    shots = shots.filter((s) => (s.t -= dt) > 0);
    if (hp <= 0) {
      end("防线失守");
      return false;
    }
    if (!foes.length && !queue) {
      running = false;
      cash += 8;
      status();
      if (daily && wave === 5) {
        store.clear = stamp;
        end("今日挑战成功");
        return false;
      }
      go.textContent = "开始第 " + (wave + 1) + " 波";
      instructions();
    }
    return true;
  }
  function draw() {
    ctx.fillStyle = "#a5de79";
    ctx.fillRect(0, 0, 320, 320);
    ctx.fillStyle = "#82c960";
    for (let i = 0; i < 150; i++)
      ctx.fillRect((i * 47) % 320, (i * 83) % 320, 5, 3);
    ctx.beginPath();
    path.forEach(([x, y]) => ctx.lineTo(x, y));
    ctx.lineJoin = "round";
    ctx.lineWidth = 41;
    ctx.strokeStyle = "#b88754";
    ctx.stroke();
    ctx.lineWidth = 35;
    ctx.strokeStyle = "#ffda90";
    ctx.stroke();
    ctx.fillStyle = "#503246";
    ctx.font = "bold 20px sans-serif";
    ctx.fillText("➜", 4, path[0][1] + 7);
    ctx.fillText("♥", 298, path[5][1] + 7);
    for (const p of pads) {
      if (p.l) {
        ctx.drawImage(sprites[0], p.x - 24, p.y - 29, 48, 48);
        ctx.fillStyle = "#302446";
        ctx.font = "bold 14px sans-serif";
        ctx.fillText("★".repeat(p.l), p.x - p.l * 7, p.y + 29);
      } else {
        ctx.fillStyle = "#ffffcc";
        ctx.fillRect(p.x - 19, p.y - 19, 38, 38);
        ctx.fillStyle = "#33445b";
        ctx.font = "bold 24px sans-serif";
        ctx.fillText("+", p.x - 9, p.y + 8);
      }
    }
    for (const f of foes) {
      ctx.drawImage(sprites[f.fast ? 2 : 1], f.x - 14, f.y - 10, 28, 23);
      ctx.fillStyle = "#522642";
      ctx.fillRect(f.x - 12, f.y - 15, 24, 4);
      ctx.fillStyle = "#ff5373";
      ctx.fillRect(f.x - 12, f.y - 15, (24 * f.life) / f.max, 4);
    }
    for (const s of shots) {
      ctx.beginPath();
      ctx.moveTo(s.x, s.y);
      ctx.lineTo(s.tx, s.ty);
      ctx.lineWidth = 3;
      ctx.strokeStyle = "#fffbc3";
      ctx.stroke();
    }
  }
  function loop(t) {
    const dt = Math.min(0.05, (t - last) / 1000);
    last = t;
    if (running && !paused && !dialog.open && !update(dt)) return;
    draw();
    frame = requestAnimationFrame(loop);
  }
  instructions();
  status();
  frame = requestAnimationFrame(loop);
  return () => cancelAnimationFrame(frame);
}
