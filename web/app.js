const $ = (s) => document.querySelector(s);
const paths = {
  play: "M6 4L19 12 6 20Z",
  heart: "M12 21L3 12C-2 5 7 0 12 6C17 0 26 5 21 12Z",
  cup: "M6 3H18V9A6 6 0 0 1 6 9ZM6 5H2Q2 12 7 12M18 5H22Q22 12 17 12M12 15V20M8 21H16",
  on: "M3 9H7L12 5V19L7 15H3ZM16 9Q19 12 16 15M19 5Q25 12 19 19",
  off: "M3 9H7L12 5V19L7 15H3ZM16 10L21 15M21 10L16 15",
  settings:
    "M9 2H15L16 5L19 5L22 10L20 12L22 15L19 20L16 19L14 22H10L8 19L5 20L2 15L4 12L2 9L5 4L8 5ZM16 12A4 4 0 1 0 8 12A4 4 0 1 0 16 12",
};
const icon = (k) =>
  `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="${paths[k]}"/></svg>`;
const home = $("#home"),
  game = $("#game"),
  dialog = $("dialog"),
  board = $("#board"),
  tools = $("#tools");
const store = localStorage;
let filter = "全部游戏",
  current,
  stop,
  ac,
  points,
  daily = false,
  registration;
const best = (id) => Number(store["best-" + id] || 0);
const day = () => new Date().toLocaleDateString("sv-SE");
function effect(ok = true) {
  if (store.mute === "1" || !window.AudioContext) return;
  ac ??= new AudioContext();
  const o = ac.createOscillator(),
    g = ac.createGain(),
    t = ac.currentTime;
  o.frequency.value = ok ? 640 : 180;
  o.frequency.exponentialRampToValueAtTime(70, t + 0.065);
  g.gain.value = 0.09;
  g.gain.exponentialRampToValueAtTime(0.001, t + 0.07);
  o.connect(g).connect(ac.destination);
  o.start();
  o.stop(t + 0.08);
}
function sound() {
  $("#sound").innerHTML = icon(store.mute === "1" ? "off" : "on");
}
sound();
$("#sound").onclick = () => {
  store.mute = store.mute === "1" ? "0" : "1";
  sound();
  effect();
};
function button(el, label, fn) {
  const b = document.createElement("button");
  b.textContent = label;
  b.onclick = fn;
  el.append(b);
  return b;
}
function popup(title, body, actions) {
  $("dialog h2").textContent = title;
  $("dialog p").textContent = body;
  $("dialog div").replaceChildren();
  for (const [label, fn] of actions)
    button($("dialog div"), label, () => {
      dialog.close();
      fn?.();
    });
  dialog.showModal();
}
dialog.oncancel = (e) => e.preventDefault();
$("#settings").innerHTML = icon("settings");
$("#settings").onclick = () =>
  popup(
    "设置",
    "娱乐模块 v1.0.0\n成绩和收藏保存在这台设备上。\n手机浏览器菜单中可选择“添加到主屏幕”。",
    [
      ["知道了"],
      ...(!current && registration
        ? [
            [
              "检查更新",
              async () => {
                try {
                  await registration.update();
                  const worker = registration.installing;
                  if (worker)
                    await new Promise((resolve) => {
                      worker.addEventListener("statechange", () => {
                        if (["installed", "redundant"].includes(worker.state))
                          resolve();
                      });
                    });
                  if (worker?.state === "redundant") throw Error();
                  if (registration.waiting)
                    popup("有新版本", "更新完成后会重新打开大厅。", [
                      [
                        "立即更新",
                        () => {
                          navigator.serviceWorker.addEventListener(
                            "controllerchange",
                            () => location.reload(),
                            { once: true },
                          );
                          registration.waiting.postMessage("activate");
                        },
                      ],
                      ["稍后"],
                    ]);
                  else popup("检查更新", "当前已是最新版本。", [["确定"]]);
                } catch {
                  popup("无法检查更新", "请检查网络连接。", [["确定"]]);
                }
              },
            ],
          ]
        : []),
    ],
  );
$(".hero b").insertAdjacentHTML("afterbegin", icon("cup"));
$("#challenge").innerHTML += icon("play");
$("#challenge").onclick = () => start("tower", true);
function render() {
  $("#mission").textContent =
    store.clear === day() ? "今日已通关 · 再战一局" : "守住城堡，抵御 5 波进攻";
  $("nav").replaceChildren();
  for (const f of ["全部游戏", "益智", "休闲", "策略", "我的收藏"]) {
    const b = button($("nav"), f, () => {
      filter = f;
      render();
    });
    if (f === filter) b.className = "active";
    if (f === "我的收藏") b.innerHTML = icon("heart") + f;
  }
  const cards = $("#cards");
  cards.replaceChildren();
  for (const [id, [name, desc, cat, bg]] of Object.entries(games)) {
    const liked = store["like-" + id] === "1";
    if (
      filter !== "全部游戏" &&
      (filter === "我的收藏" ? !liked : filter !== cat)
    )
      continue;
    const item = document.createElement("article");
    cards.append(item);
    item.style.setProperty("--bg", bg);
    const b = button(item, "", () => start(id));
    b.className = "play";
    b.innerHTML = `<img alt="" src="${id}.png"><strong>${name}</strong><small>${desc}</small><span>${icon("cup")}最高分　${best(id)}<i>${icon("play")}</i></span>`;
    const fav = button(item, "", () => {
      store["like-" + id] = liked ? "0" : "1";
      render();
    });
    fav.className = "heart" + (liked ? " liked" : "");
    fav.innerHTML = icon("heart");
    fav.setAttribute("aria-label", (liked ? "取消收藏" : "收藏") + name);
  }
  if (!cards.children.length)
    cards.textContent = "点游戏右上角的爱心，即可收藏。";
}
function leave() {
  stop?.();
  stop = null;
  current = null;
  game.hidden = true;
  home.hidden = false;
  render();
}
$("#back").onclick = leave;
$("#again").onclick = () => start(current, daily);
function score(n, detail = "") {
  points = n;
  if (n > best(current)) store["best-" + current] = n;
  $("#score").innerHTML =
    `<span>得分 ${n}</span><span>${detail || "最高分 " + best(current)}</span>`;
}
function end(title = "本局结束") {
  stop?.();
  stop = null;
  popup(title, `本局 ${points} 分 · 最高 ${best(current)} 分`, [
    ["再来一局", () => start(current, daily)],
    ["返回大厅", leave],
  ]);
}
function start(id, challenge = false) {
  stop?.();
  effect();
  current = id;
  daily = challenge;
  home.hidden = true;
  game.hidden = false;
  $(".bar strong").textContent = games[id][0];
  board.replaceChildren();
  board.removeAttribute("style");
  tools.replaceChildren();
  $("#hint").textContent = "";
  score(0);
  stop = games[id][4]();
  scrollTo(0, 0);
}
render();
if ("serviceWorker" in navigator && location.protocol !== "file:") {
  navigator.serviceWorker
    .register("sw.js")
    .then((r) => {
      registration = r;
    })
    .catch(() => {});
}
