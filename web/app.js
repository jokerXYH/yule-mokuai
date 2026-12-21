// 墨弈游廊 网页交互预览主控
window.AppNav = (() => {
  const modal = document.getElementById("modal");
  const views = {
    ring: document.getElementById("view-ring"),
    lobby: document.getElementById("view-lobby"),
    gems: document.getElementById("view-gems"),
    color: document.getElementById("view-color"),
    runner: document.getElementById("view-runner"),
    card: document.getElementById("view-card"),
    bakery: document.getElementById("view-bakery"),
    garden: document.getElementById("view-garden"),
  };
  let cur = "lobby";

  function openModal({ seal, title, body, extra = "", actions = [["知道了"]] }) {
    const ms = document.getElementById("modal-seal");
    if (seal) { ms.hidden = false; ms.textContent = seal; } else ms.hidden = true;
    document.getElementById("modal-title").textContent = title;
    document.getElementById("modal-body").textContent = body;
    document.getElementById("modal-extra").innerHTML = extra;
    const act = document.getElementById("modal-actions");
    act.innerHTML = "";
    for (const [label, fn] of actions) {
      const b = document.createElement("button");
      b.textContent = label;
      b.onclick = () => { modal.close(); fn?.(); };
      act.appendChild(b);
    }
    if (!modal.open) modal.showModal();
  }

  function refreshStats() {
    const gBest = Math.max(Number(localStorage.getItem("ym_best_gems_tap") || 0), Number(localStorage.getItem("ym_best_gems_swap") || 0));
    const cBest = Number(localStorage.getItem("ym_best_color_timed") || 0);
    const stage = Number(localStorage.getItem("ym_gem_stage") || 1);
    const cardG = Number(localStorage.getItem("ym_card_games") || 0);
    document.getElementById("best-gems-pill").textContent = `最高 ${gBest}`;
    document.getElementById("best-color-pill").textContent = `最高 ${cBest}`;
    document.getElementById("lobby-foot").textContent = `已战卡牌 ${cardG} 局 · 消消闯关 第 ${stage} 关 · 窑彩最高 ${cBest}`;
  }

  function show(target) {
    if (cur === "ring") RingGame.stop();
    if (cur === "gems") GemsModule.stop();
    if (cur === "color") ColorBlocksModule.stop();
    if (cur === "runner") GateRun.stop();
    if (cur === "card") CardGameModule.stop?.();
    if (cur === "bakery") BakeryModule.stop?.();
    if (cur === "garden") GardenModule.stop?.();
    Object.values(views).forEach((el) => { el.hidden = true; });
    views[target].hidden = false;
    cur = target;
    window.scrollTo(0, 0);
    refreshStats();
    if (target === "ring") RingGame.start();
    if (target === "gems") GemsModule.start();
    if (target === "color") ColorBlocksModule.start();
    if (target === "runner") GateRun.start();
    if (target === "card") CardGameModule.start?.();
    if (target === "bakery") BakeryModule.start?.();
    if (target === "garden") GardenModule.start?.();
  }

  document.addEventListener("pointerdown", () => GameAudio.unlock(), { once: true });
  document.getElementById("open-ring").onclick = () => { GameAudio.select(); show("ring"); };
  document.getElementById("open-runner").onclick = () => show("runner");
  document.getElementById("open-garden").onclick = () => { GameAudio.stamp(); show("garden"); };
  document.getElementById("open-bakery").onclick = () => { GameAudio.stamp(); show("bakery"); };
  document.getElementById("open-card").onclick = () => { GameAudio.stamp(); show("card"); };
  document.getElementById("open-gems").onclick = () => { GameAudio.select(); show("gems"); };
  document.getElementById("open-color").onclick = () => { GameAudio.select(); show("color"); };
  document.querySelectorAll("[data-back]").forEach((b) => {
    b.onclick = () => { GameAudio.select(); show("lobby"); };
  });
  document.getElementById("btn-sound").onclick = () => {
    const on = GameAudio.toggle();
    document.getElementById("btn-sound").textContent = on ? "音" : "静";
  };
  document.getElementById("btn-about").onclick = () => {
    GameAudio.select();
    openModal({
      seal: "弈",
      title: "星图游廊 · 原生版说明",
      body: "五款原生游戏：\n• 星环棋（复制、跳跃、翻转 · 双难度人机对弈）\n• 跃门突击（定点防守 · 穿门增弹）\n• 星海四舰（横屏 4 人策略卡牌 · 70 张直观牌 · 10 艘特性战舰 · 复古星图特效）\n• 琉璃消消（点消 + 滑换三消双模式）\n• 窑彩辨色（釉面瓷砖质感 + OKLCH 色差）\n最终交付物为原生 Android APK 安装包。",
      actions: [["知道了"]],
    });
  };

  GemsModule.init(openModal, refreshStats);
  ColorBlocksModule.init(openModal, refreshStats);
  CardGameModule.init?.(openModal, refreshStats);
  GardenModule.init?.(openModal, refreshStats);
  document.getElementById("btn-sound").textContent = GameAudio.isOn() ? "音" : "静";
  refreshStats();
  if (window.CardData?.title) {
    document.getElementById("card-title-lobby").textContent = window.CardData.title;
  }

  function syncHash() {
    if (location.hash === "#ring") show("ring");
    else if (location.hash === "#runner") show("runner");
    else if (location.hash === "#bakery") show("bakery");
    else if (location.hash === "#garden") show("garden");
  }
  window.addEventListener("hashchange", syncHash);
  if (location.hash) queueMicrotask(syncHash);
  return { home: () => show("lobby"), show, openModal, refreshStats };
})();
