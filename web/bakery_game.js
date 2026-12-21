// 《梦想甜品屋》宣纸手作竖屏交互主控（零 Emoji · 5 步实操新手教程 · 与 Android BakeryView.java 1:1 严格同构）
window.BakeryModule = (() => {
  const Data = window.BakeryData;
  const EngineCls = window.BakeryEngine;
  const SceneNS = window.BakeryScene;
  const TUT_STORAGE_KEY = "ym_bakery_tut_done_v1";

  let engine = null;
  let atlas = null;
  let isoScene = null;
  let rafId = 0;
  let lastTs = 0;
  let running = false;

  // 7x7 合成盘与交互状态
  let boardCanvas = null;
  let boardCtx = null;
  let selectedCell = -1;
  let dragCell = -1;
  let dragX = 0, dragY = 0;
  let dragMoved = false;
  let longPressTimer = 0;
  let hoverTrash = false;
  let hoverFridge = false;
  let boardFx = [];
  let coldMistFx = 0;
  let toastTimer = 0;
  let tourExpanded = false;

  // 5 步实操新手教程（-1=未开启/已完成，0..4=当前步骤）
  let tutStep = -1;
  const TUT_STEPS = [
    {
      title: "轻点石窑烤箱出料",
      desc: "轻点高亮的「石窑烘焙烤箱」，取出第一份烘焙原料。每次出料消耗 1 点精力，交付订单会自动返还精力。",
      hint: "请轻点左上角烤箱",
      waitAction: "spawn",
    },
    {
      title: "二合一合成升级",
      desc: "把盘面上两件相同的食材拖到一起，或依次轻点它们，即可二合一升级。在封箱旁合成还能震开惊喜礼盒。",
      hint: "请完成一次二合一合成",
      waitAction: "merge",
    },
    {
      title: "飞餐上桌赚金币",
      desc: "备齐顾客所需甜品后，点亮起的「上餐」按钮。甜品会飞到上方实景餐桌，客人品尝后付款、涨好感并返还精力。",
      hint: "请轻点高亮订单的「上餐」",
      waitAction: "deliver",
    },
    {
      title: "保鲜冷柜与 5 秒撤回",
      desc: "暂时用不到的高阶成品可拖入底部冷柜保鲜；误丢进回收桶的物品 5 秒内可点「撤回」无损找回，长按棋子还能上锁。",
      hint: "了解后继续下一步",
      waitAction: "next",
    },
    {
      title: "巡店收小费与开罗相性",
      desc: "点「巡店」可放大赏店并点击小费罐收金币；底栏可购置家具激活 18 组相性加成、研发招牌甜品并参加每 7 日城市大赛。",
      hint: "随时可在「图鉴」里重看教程",
      waitAction: "finish",
    },
  ];

  let dom = {};

  function toast(msg) {
    if (!dom.toast) return;
    dom.toast.textContent = msg;
    dom.toast.classList.add("show");
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => dom.toast.classList.remove("show"), 2200);
  }

  function playSfx(name) {
    try {
      if (!window.GameAudio) return;
      if (name === "merge") GameAudio.popCombo?.(2);
      else if (name === "deliver") GameAudio.win?.();
      else if (name === "spawn") GameAudio.select?.();
      else if (name === "coin") GameAudio.tileOk?.(3);
      else if (name === "trash") GameAudio.land?.();
      else if (name === "error") GameAudio.invalid?.();
      else GameAudio.select?.();
    } catch (_e) {}
  }

  function init() {
    dom = {
      root: document.getElementById("view-bakery"),
      phoneShell: document.getElementById("bk-phone-shell"),
      stageWrap: document.getElementById("bk-stage-wrap"),
      sceneCanvas: document.getElementById("bk-scene-canvas"),
      boardCanvas: document.getElementById("bk-board-canvas"),
      dayPill: document.getElementById("bk-day-pill"),
      weatherPill: document.getElementById("bk-weather-pill"),
      coinVal: document.getElementById("bk-coin-val"),
      repVal: document.getElementById("bk-rep-val"),
      energyVal: document.getElementById("bk-energy-val"),
      stageBadge: document.getElementById("bk-stage-badge"),
      ordersWrap: document.getElementById("bk-orders"),
      selBar: document.getElementById("bk-sel-bar"),
      overflowBtn: document.getElementById("bk-overflow-btn"),
      fridgeDock: document.getElementById("bk-fridge-dock"),
      fridgeIcon: document.getElementById("bk-fridge-icon"),
      fridgeSlots: document.getElementById("bk-fridge-slots"),
      fridgeCap: document.getElementById("bk-fridge-cap"),
      trashDock: document.getElementById("bk-trash-dock"),
      trashCanvas: document.getElementById("bk-trash-canvas"),
      undoBadge: document.getElementById("bk-undo-badge"),
      toast: document.getElementById("bk-toast"),
      btnTour: document.getElementById("bk-btn-tour"),
      tourLabel: document.getElementById("bk-tour-label"),
      tourChip: document.getElementById("bk-tour-chip"),
      btnTea: document.getElementById("bk-btn-tea"),
      btnNextDay: document.getElementById("bk-btn-nextday"),
      btnDecor: document.getElementById("bk-btn-decor"),
      btnRd: document.getElementById("bk-btn-rd"),
      btnContest: document.getElementById("bk-btn-contest"),
      contestLbl: document.getElementById("bk-contest-lbl"),
      btnAlbum: document.getElementById("bk-btn-album"),
      drawerBackdrop: document.getElementById("bk-drawer-backdrop"),
      drawerTitle: document.getElementById("bk-drawer-title"),
      drawerBody: document.getElementById("bk-drawer-body"),
      drawerClose: document.getElementById("bk-drawer-close"),
      tutLayer: document.getElementById("bk-tut-layer"),
      tutSpot: document.getElementById("bk-tut-spot"),
      tutCard: document.getElementById("bk-tut-card"),
      tutAvatar: document.getElementById("bk-tut-avatar"),
      tutStep: document.getElementById("bk-tut-step"),
      tutTitle: document.getElementById("bk-tut-title"),
      tutDesc: document.getElementById("bk-tut-desc"),
      tutHint: document.getElementById("bk-tut-hint"),
      tutSkip: document.getElementById("bk-tut-skip"),
      tutNext: document.getElementById("bk-tut-next"),
    };
    boardCanvas = dom.boardCanvas;
    boardCtx = boardCanvas.getContext("2d");

    engine = new EngineCls(20261221);
    engine.loadFromStorage();
    atlas = new SceneNS.AtlasManager("assets/bakery/");

    const toggleTour = () => {
      tourExpanded = !tourExpanded;
      dom.phoneShell.classList.toggle("tour-expanded", tourExpanded);
      dom.tourLabel.textContent = tourExpanded ? "合成" : "巡店";
      dom.tourChip.textContent = tourExpanded ? "回到合成" : "展开巡店";
      if (isoScene) { isoScene.zoom = tourExpanded ? 1.18 : 1.0; isoScene.panX = 0; isoScene.panY = 0; }
      playSfx("spawn");
      setTimeout(resizeCanvases, 60);
      requestAnimationFrame(resizeCanvases);
    };
    dom.btnTour.onclick = toggleTour;
    dom.tourChip.onclick = toggleTour;

    dom.tutSkip.onclick = () => {
      playSfx("spawn");
      finishTutorial(true);
    };
    dom.tutNext.onclick = () => {
      playSfx("spawn");
      if (tutStep === 3) setTutorialStep(4);
      else finishTutorial(false);
    };

    dom.btnTea.onclick = () => {
      const r = engine.claimMorningTea();
      if (r.ok) {
        playSfx("coin");
        toast("享用早茶，恢复 40 点精力");
        saveAndRefresh();
      } else {
        toast("今日早茶已领完，随时可打烊进入次日");
      }
    };
    dom.btnNextDay.onclick = () => {
      const r = engine.advanceNextDay();
      playSfx("deliver");
      toast(`第 ${r.day} 营业日 · ${Data.WEATHERS[engine.weatherIdx].name}，精力已回满`);
      saveAndRefresh();
      if (r.contestDue) openContestDrawer(r.contestDue);
      else if (r.day30Due) openDay30ReviewDrawer();
    };
    dom.btnDecor.onclick = () => openDecorDrawer("furniture");
    dom.btnRd.onclick = () => openRdDrawer();
    dom.btnContest.onclick = () => openContestDrawer(engine.getActiveContest());
    dom.btnAlbum.onclick = () => openAlbumDrawer("items");
    dom.drawerClose.onclick = closeDrawer;
    dom.drawerBackdrop.onclick = (e) => { if (e.target === dom.drawerBackdrop) closeDrawer(); };

    dom.overflowBtn.onclick = () => {
      const r = engine.popOverflowToBoard();
      if (r.ok) { playSfx("spawn"); saveAndRefresh(); }
      else toast("盘面已满，请先合成或存入冷柜");
    };

    dom.fridgeIcon.onclick = () => {
      if (selectedCell >= 0) {
        const r = engine.storeInFridge(selectedCell);
        if (r.ok) {
          coldMistFx = 1.0;
          selectedCell = -1;
          playSfx("spawn");
          toast("已存入保鲜冷柜");
          saveAndRefresh();
        } else {
          toast(r.reason === "fridge_full" ? "冷柜已满，可点右侧扩容" : "先选中盘面甜品再存入冷柜");
        }
      } else {
        const exp = engine.expandFridge();
        if (exp.ok) {
          playSfx("coin");
          toast(`保鲜冷柜扩容至 ${exp.capacity} 格`);
          saveAndRefresh();
        } else if (exp.reason === "max_cap") {
          toast("保鲜冷柜已达 18 格上限");
        } else {
          toast(`扩容冷柜需要 ${exp.cost} 金币`);
        }
      }
    };

    dom.trashDock.onclick = () => {
      if (engine.trashUndo && Date.now() <= engine.trashUndo.expireMs) {
        const u = engine.undoTrash(Date.now());
        if (u.ok) {
          playSfx("spawn");
          toast("已撤回上一件回收物品");
          saveAndRefresh();
        }
        return;
      }
      if (selectedCell >= 0) {
        const r = engine.trashItem(selectedCell, Date.now());
        if (r.ok) {
          selectedCell = -1;
          playSfx("trash");
          toast(`回收获得 ${r.sellCoins} 金币，5 秒内可撤回`);
          saveAndRefresh();
        } else if (r.reason === "locked") {
          playSfx("error");
          toast("该物品已上锁，解锁后才可回收");
        }
      } else {
        toast("拖动或选中物品点此回收，支持 5 秒撤回");
      }
    };

    bindBoardPointer();
  }

  // ---------- 5 步实操新手教程控制 ----------
  function startTutorial(forceReplay = false) {
    if (!forceReplay && localStorage.getItem(TUT_STORAGE_KEY) === "1") return;
    if (tourExpanded) dom.btnTour.click();
    closeDrawer();
    drawCharAvatar(dom.tutAvatar, "mgr");
    setTutorialStep(0);
  }

  function finishTutorial(skipped) {
    tutStep = -1;
    localStorage.setItem(TUT_STORAGE_KEY, "1");
    dom.tutLayer.hidden = true;
    dom.tutLayer.classList.remove("modal-block");
    toast(skipped ? "已跳过新手引导，可随时在「图鉴」里重看" : "新手引导完成，祝甜品屋生意兴隆");
  }

  function ensureTutorialReadyOrder() {
    // 进入第 3 步交单教学时，确保第 1 张订单刚好对应盘面上已有的一件成品，保证玩家立刻体验飞餐上桌
    if (engine.orders.some(o => engine.canDeliverOrder(o.uid))) return;
    let pick = null;
    for (let i = 0; i < 49; i++) {
      const c = engine.board[i];
      if (c && c.kind === "item" && (!pick || c.tier > pick.tier)) pick = c;
    }
    if (!pick || engine.orders.length === 0) return;
    const def = Data.getItemDef(pick.chainIdx, pick.tier);
    const o0 = engine.orders[0];
    o0.chainIdx = pick.chainIdx;
    o0.tier = pick.tier;
    o0.itemKey = def.key;
    o0.itemName = def.name;
    o0.rewardCoins = Math.max(24, Math.round(def.price * 1.8));
    o0.energyRefund = 18;
    refreshAllUi();
  }

  function setTutorialStep(step) {
    tutStep = step;
    if (step < 0 || step >= TUT_STEPS.length) {
      finishTutorial(false);
      return;
    }
    if (step === 2) ensureTutorialReadyOrder();

    const cfg = TUT_STEPS[step];
    dom.tutLayer.hidden = false;
    const blocking = cfg.waitAction === "next" || cfg.waitAction === "finish";
    dom.tutLayer.classList.toggle("modal-block", blocking);
    dom.tutStep.textContent = `新手引导 · ${step + 1}/5`;
    dom.tutTitle.textContent = cfg.title;
    dom.tutDesc.textContent = cfg.desc;
    dom.tutHint.textContent = cfg.hint;
    dom.tutNext.hidden = !blocking;
    dom.tutNext.textContent = cfg.waitAction === "finish" ? "开始营业" : "下一步";
    requestAnimationFrame(positionTutorialOverlay);
  }

  function positionTutorialOverlay() {
    if (tutStep < 0 || dom.tutLayer.hidden) return;
    const shell = dom.phoneShell.getBoundingClientRect();
    let spot = { left: 16, top: 80, width: shell.width - 32, height: 120 };
    let cardBottom = true;

    if (tutStep === 0) {
      const br = boardCanvas.getBoundingClientRect();
      const cell = br.width / 7;
      spot = { left: br.left - shell.left - 3, top: br.top - shell.top - 3, width: cell + 6, height: cell + 6 };
      cardBottom = true;
    } else if (tutStep === 1) {
      // 找到盘面上第一对可合成物品并框住它们
      const br = boardCanvas.getBoundingClientRect();
      const cell = br.width / 7;
      const seen = new Map();
      let pair = null;
      for (let i = 0; i < 49; i++) {
        const c = engine.board[i];
        if (!c || c.kind !== "item" || c.tier >= Data.MAX_TIER) continue;
        const k = `${c.chainIdx}_${c.tier}`;
        if (seen.has(k)) { pair = [seen.get(k), i]; break; }
        seen.set(k, i);
      }
      if (pair) {
        const r0 = Math.floor(pair[0] / 7), c0 = pair[0] % 7;
        const r1 = Math.floor(pair[1] / 7), c1 = pair[1] % 7;
        const minC = Math.min(c0, c1), maxC = Math.max(c0, c1);
        const minR = Math.min(r0, r1), maxR = Math.max(r0, r1);
        spot = {
          left: br.left - shell.left + minC * cell - 3,
          top: br.top - shell.top + minR * cell - 3,
          width: (maxC - minC + 1) * cell + 6,
          height: (maxR - minR + 1) * cell + 6,
        };
      } else {
        spot = { left: br.left - shell.left, top: br.top - shell.top, width: br.width, height: cell * 2 };
      }
      cardBottom = true;
    } else if (tutStep === 2) {
      const readyCard = dom.ordersWrap.querySelector(".bk-order-card.ready") || dom.ordersWrap;
      const cr = readyCard.getBoundingClientRect();
      spot = { left: cr.left - shell.left - 3, top: cr.top - shell.top - 3, width: cr.width + 6, height: cr.height + 6 };
      cardBottom = true;
    } else if (tutStep === 3) {
      const dr = dom.fridgeDock.parentElement.getBoundingClientRect();
      spot = { left: dr.left - shell.left - 3, top: dr.top - shell.top - 3, width: dr.width + 6, height: dr.height + 6 };
      cardBottom = false;
    } else if (tutStep === 4) {
      const sr = dom.stageWrap.getBoundingClientRect();
      spot = { left: sr.left - shell.left + 4, top: sr.top - shell.top + 4, width: sr.width - 8, height: sr.height - 8 };
      cardBottom = true;
    }

    dom.tutSpot.style.left = `${Math.round(spot.left)}px`;
    dom.tutSpot.style.top = `${Math.round(spot.top)}px`;
    dom.tutSpot.style.width = `${Math.round(spot.width)}px`;
    dom.tutSpot.style.height = `${Math.round(spot.height)}px`;

    if (cardBottom) {
      dom.tutCard.style.top = "auto";
      dom.tutCard.style.bottom = "62px";
    } else {
      dom.tutCard.style.bottom = "auto";
      dom.tutCard.style.top = "72px";
    }
  }

  function onTutorialEvent(evt) {
    if (tutStep < 0) return;
    if (tutStep === 0 && evt === "spawn") setTutorialStep(1);
    else if (tutStep === 1 && evt === "merge") setTutorialStep(2);
    else if (tutStep === 2 && evt === "deliver") setTutorialStep(3);
  }

  function bindBoardPointer() {
    const cellFromClient = (cx, cy) => {
      const rect = boardCanvas.getBoundingClientRect();
      const x = (cx - rect.left) / rect.width;
      const y = (cy - rect.top) / rect.height;
      if (x < 0 || x > 1 || y < 0 || y > 1) return -1;
      const c = Math.min(6, Math.max(0, Math.floor(x * 7)));
      const r = Math.min(6, Math.max(0, Math.floor(y * 7)));
      return r * 7 + c;
    };

    const isOverEl = (el, cx, cy) => {
      const r = el.getBoundingClientRect();
      return cx >= r.left && cx <= r.right && cy >= r.top && cy <= r.bottom;
    };

    boardCanvas.addEventListener("pointerdown", (e) => {
      const idx = cellFromClient(e.clientX, e.clientY);
      if (idx < 0) return;
      const cell = engine.board[idx];
      dragCell = idx;
      dragMoved = false;
      const rect = boardCanvas.getBoundingClientRect();
      dragX = (e.clientX - rect.left) * (boardCanvas.width / rect.width);
      dragY = (e.clientY - rect.top) * (boardCanvas.height / rect.height);
      boardCanvas.setPointerCapture?.(e.pointerId);

      clearTimeout(longPressTimer);
      if (cell && cell.kind === "item") {
        longPressTimer = setTimeout(() => {
          if (!dragMoved && dragCell === idx) {
            const lk = engine.toggleLock(idx);
            if (lk.ok) {
              playSfx("spawn");
              toast(lk.locked ? "已上锁，防止误回收" : "已解除锁定");
              dragCell = -1;
              saveAndRefresh();
            }
          }
        }, 450);
      }
    });

    boardCanvas.addEventListener("pointermove", (e) => {
      if (dragCell < 0) return;
      const rect = boardCanvas.getBoundingClientRect();
      const nx = (e.clientX - rect.left) * (boardCanvas.width / rect.width);
      const ny = (e.clientY - rect.top) * (boardCanvas.height / rect.height);
      if (Math.hypot(nx - dragX, ny - dragY) > 10) {
        dragMoved = true;
        clearTimeout(longPressTimer);
      }
      dragX = nx;
      dragY = ny;

      const src = engine.board[dragCell];
      if (dragMoved && src && src.kind === "item") {
        hoverTrash = isOverEl(dom.trashDock, e.clientX, e.clientY);
        hoverFridge = isOverEl(dom.fridgeDock, e.clientX, e.clientY);
        dom.trashDock.classList.toggle("drag-hover", hoverTrash);
        dom.fridgeDock.classList.toggle("drag-hover", hoverFridge);
        drawTrashIcon();
      }
    });

    const finishPointer = (e) => {
      clearTimeout(longPressTimer);
      if (dragCell < 0) return;
      const from = dragCell;
      dragCell = -1;
      dom.trashDock.classList.remove("drag-hover");
      dom.fridgeDock.classList.remove("drag-hover");

      const src = engine.board[from];
      if (dragMoved && src && src.kind === "item") {
        if (isOverEl(dom.fridgeDock, e.clientX, e.clientY)) {
          const r = engine.storeInFridge(from);
          hoverFridge = false;
          if (r.ok) {
            coldMistFx = 1.0;
            selectedCell = -1;
            playSfx("spawn");
            toast("已存入保鲜冷柜");
            saveAndRefresh();
          } else {
            playSfx("error");
            toast("冷柜已满，可点扩容增加槽位");
          }
          return;
        }
        if (isOverEl(dom.trashDock, e.clientX, e.clientY)) {
          hoverTrash = false;
          drawTrashIcon();
          const r = engine.trashItem(from, Date.now());
          if (r.ok) {
            selectedCell = -1;
            playSfx("trash");
            toast(`回收获得 ${r.sellCoins} 金币，5 秒内可撤回`);
            saveAndRefresh();
          } else if (r.reason === "locked") {
            playSfx("error");
            toast("该物品已上锁，解锁后才可回收");
          }
          return;
        }
        const to = cellFromClient(e.clientX, e.clientY);
        if (to >= 0 && to !== from) {
          handleMoveOrMerge(from, to);
        }
      } else {
        if (src && src.kind === "producer") {
          const r = engine.tapProducer(from);
          if (r.ok) {
            playSfx("spawn");
            if (r.overflow) toast("盘面已满，新品已放入暂存气泡");
            else spawnBoardFx(r.toCell, "spawn");
            saveAndRefresh();
            onTutorialEvent("spawn");
          } else if (r.reason === "no_energy") {
            playSfx("error");
            toast(engine.morningTeaClaimed ? "精力不足，点底栏「次日」回满精力" : "精力不足，点底栏「早茶」恢复 40 精力");
          }
        } else if (src && src.kind === "item") {
          if (selectedCell >= 0 && selectedCell !== from) {
            const prev = engine.board[selectedCell];
            if (prev && prev.kind === "item" && prev.chainIdx === src.chainIdx && prev.tier === src.tier && src.tier < Data.MAX_TIER) {
              handleMoveOrMerge(selectedCell, from);
              selectedCell = -1;
            } else {
              selectedCell = from;
              playSfx("spawn");
              refreshSelectionBar();
            }
          } else {
            selectedCell = (selectedCell === from) ? -1 : from;
            playSfx("spawn");
            refreshSelectionBar();
          }
        } else if (!src && selectedCell >= 0) {
          handleMoveOrMerge(selectedCell, from);
          selectedCell = -1;
        }
      }
      hoverTrash = false;
      hoverFridge = false;
      drawTrashIcon();
    };

    boardCanvas.addEventListener("pointerup", finishPointer);
    boardCanvas.addEventListener("pointercancel", finishPointer);
  }

  function handleMoveOrMerge(from, to) {
    const r = engine.moveOrMerge(from, to);
    if (!r.ok) return;
    if (r.action === "merge") {
      playSfx("merge");
      spawnBoardFx(to, "merge");
      const def = Data.getItemDef(r.item.chainIdx, r.item.tier);
      if (r.unboxed && r.unboxed.length > 0) {
        for (const u of r.unboxed) spawnBoardFx(u.cellIdx, u.cracked ? "crack" : "unbox");
        const opened = r.unboxed.find(u => !u.cracked);
        if (opened) toast(`拆开封箱获得 ${Data.getItemDef(opened.item.chainIdx, opened.item.tier).name} 与 ${opened.coins} 金币`);
      } else if (r.item.tier >= 5) {
        toast(`合成高阶成品「${def.name}」，可存入冷柜或研发招牌`);
      }
      selectedCell = to;
      saveAndRefresh();
      onTutorialEvent("merge");
      return;
    }
    playSfx("spawn");
    selectedCell = to;
    saveAndRefresh();
  }

  function spawnBoardFx(cellIdx, kind) {
    boardFx.push({ cellIdx, kind, t: 0, dur: 0.42 });
  }

  async function start() {
    if (!engine) init();
    await atlas.loadAll();
    if (!isoScene) {
      isoScene = new SceneNS.IsoSceneLayer(dom.sceneCanvas, engine, atlas);
      isoScene.onObjectClick = (id) => {
        if (id === "tip_jar") {
          const r = engine.collectTipJar();
          if (r.ok) {
            playSfx("coin");
            toast(`收取小费罐 ${r.amount} 金币`);
            isoScene.behavior.spawnParticle(0.56, 0.26, "coin", `+${r.amount}`);
            saveAndRefresh();
          }
        } else if (id === "rd_table") {
          openRdDrawer();
        } else if (id === "trophy_wall") {
          openContestDrawer(engine.getActiveContest());
        } else if (id === "fridge") {
          toast("双层保鲜冷柜：可存 6 至 18 件高阶甜品");
        }
      };
    }

    resizeCanvases();
    window.addEventListener("resize", resizeCanvases);
    refreshAllUi();
    running = true;
    lastTs = performance.now();
    rafId = requestAnimationFrame(loop);

    // 首次进入自动弹出 5 步实操新手教程（可跳过、图鉴可重看）
    startTutorial(false);
  }

  function stop() {
    running = false;
    cancelAnimationFrame(rafId);
    window.removeEventListener("resize", resizeCanvases);
    engine?.saveToStorage();
  }

  function resizeCanvases() {
    if (!dom.sceneCanvas || !boardCanvas) return;
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    const sRect = dom.sceneCanvas.parentElement.getBoundingClientRect();
    if (sRect.width > 0 && sRect.height > 0) {
      dom.sceneCanvas.width = Math.round(sRect.width * dpr);
      dom.sceneCanvas.height = Math.round(sRect.height * dpr);
    }
    const bWrap = boardCanvas.parentElement.getBoundingClientRect();
    if (bWrap.width > 40 && bWrap.height > 40) {
      const bSide = Math.max(220, Math.floor(Math.min(bWrap.width - 2, bWrap.height - 2)));
      boardCanvas.style.width = bSide + "px";
      boardCanvas.style.height = bSide + "px";
      boardCanvas.width = Math.round(bSide * dpr);
      boardCanvas.height = Math.round(bSide * dpr);
    }
    positionTutorialOverlay();
  }

  function loop(ts) {
    if (!running) return;
    const dt = Math.min(0.05, Math.max(0.001, (ts - lastTs) / 1000));
    lastTs = ts;

    isoScene.update(dt);
    isoScene.render();
    updateAndRenderBoard(dt);
    updateUndoCountdown();

    rafId = requestAnimationFrame(loop);
  }

  function updateUndoCountdown() {
    if (!engine.trashUndo) {
      dom.undoBadge.hidden = true;
      return;
    }
    const leftMs = engine.trashUndo.expireMs - Date.now();
    if (leftMs <= 0) {
      engine.trashUndo = null;
      dom.undoBadge.hidden = true;
      return;
    }
    dom.undoBadge.hidden = false;
    dom.undoBadge.innerHTML = `<span>撤回</span><small>${(leftMs / 1000).toFixed(1)}s</small>`;
  }

  function updateAndRenderBoard(dt) {
    const ctx = boardCtx;
    const w = boardCanvas.width;
    const cellSz = w / 7;
    ctx.clearRect(0, 0, w, w);

    for (let r = 0; r < 7; r++) {
      for (let c = 0; c < 7; c++) {
        const idx = r * 7 + c;
        const x = c * cellSz, y = r * cellSz;
        const pad = cellSz * 0.055;
        ctx.fillStyle = (r + c) % 2 === 0 ? "#FAF5EB" : "#F1E7D6";
        roundRect(ctx, x + pad, y + pad, cellSz - pad * 2, cellSz - pad * 2, cellSz * 0.14);
        ctx.fill();
        ctx.strokeStyle = idx === selectedCell ? "#C9852C" : "rgba(38, 29, 23, 0.14)";
        ctx.lineWidth = idx === selectedCell ? Math.max(2.5, cellSz * 0.05) : 1.1;
        ctx.stroke();

        if (selectedCell >= 0 && selectedCell !== idx) {
          const sel = engine.board[selectedCell];
          const cur = engine.board[idx];
          if (sel && cur && sel.kind === "item" && cur.kind === "item" &&
              sel.chainIdx === cur.chainIdx && sel.tier === cur.tier && sel.tier < Data.MAX_TIER) {
            ctx.save();
            ctx.strokeStyle = "#C9852C";
            ctx.lineWidth = Math.max(2.0, cellSz * 0.04);
            ctx.setLineDash([4, 3]);
            roundRect(ctx, x + pad + 2, y + pad + 2, cellSz - (pad + 2) * 2, cellSz - (pad + 2) * 2, cellSz * 0.12);
            ctx.stroke();
            ctx.restore();
          }
        }
      }
    }

    for (let i = 0; i < 49; i++) {
      if (dragMoved && i === dragCell) continue;
      const cell = engine.board[i];
      if (!cell) continue;
      const r = Math.floor(i / 7), c = i % 7;
      drawBoardCellEntity(ctx, cell, (c + 0.5) * cellSz, (r + 0.5) * cellSz, cellSz);
    }

    for (let i = boardFx.length - 1; i >= 0; i--) {
      const fx = boardFx[i];
      fx.t += dt;
      if (fx.t >= fx.dur) { boardFx.splice(i, 1); continue; }
      const p = fx.t / fx.dur;
      const r = Math.floor(fx.cellIdx / 7), c = fx.cellIdx % 7;
      ctx.save();
      ctx.globalAlpha = 1 - p;
      ctx.strokeStyle = fx.kind === "merge" ? "#C9852C" : fx.kind === "unbox" ? "#B84A39" : "#3E7057";
      ctx.lineWidth = 2.5 * (1 - p);
      ctx.beginPath();
      ctx.arc((c + 0.5) * cellSz, (r + 0.5) * cellSz, cellSz * (0.20 + p * 0.42), 0, Math.PI * 2);
      ctx.stroke();
      ctx.restore();
    }

    if (dragMoved && dragCell >= 0 && engine.board[dragCell]) {
      drawBoardCellEntity(ctx, engine.board[dragCell], dragX, dragY, cellSz * 1.15);
    }

    if (coldMistFx > 0) {
      coldMistFx = Math.max(0, coldMistFx - dt * 1.8);
      dom.fridgeDock.style.background = coldMistFx > 0.1 ? "#dcecf0" : "";
    }
  }

  function drawBoardCellEntity(ctx, cell, cx, cy, cellSz) {
    if (cell.kind === "producer") {
      const pDef = Data.PRODUCERS.find(p => p.id === cell.producerId);
      const lvl = engine.producerLevels[cell.producerId] || 1;
      ctx.save();
      ctx.fillStyle = "rgba(201, 133, 44, 0.14)";
      ctx.beginPath();
      ctx.arc(cx, cy + cellSz * 0.04, cellSz * 0.38, 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();
      atlas.drawFrame(ctx, pDef.sprite, cx, cy - cellSz * 0.02, cellSz * 0.88, cellSz * 0.88);
      drawCornerBadge(ctx, cx + cellSz * 0.29, cy - cellSz * 0.29, `L${lvl}`, "#C9852C");
      drawCornerBadge(ctx, cx - cellSz * 0.28, cy + cellSz * 0.29, "出", "#3E7057");
    } else if (cell.kind === "obstacle") {
      const key = cell.level === 1 ? "prop_cardboard_box" : cell.level === 2 ? "prop_crate_box" : "prop_mystery_box";
      atlas.drawFrame(ctx, key, cx, cy, cellSz * 0.86, cellSz * 0.86);
      drawCornerBadge(ctx, cx + cellSz * 0.27, cy + cellSz * 0.27, `${cell.hp}`, "#B84A39");
    } else if (cell.kind === "item") {
      const def = Data.getItemDef(cell.chainIdx, cell.tier);
      const needed = engine.orders.some(o => o.chainIdx === cell.chainIdx && o.tier === cell.tier);
      if (needed) {
        ctx.save();
        ctx.fillStyle = "rgba(243, 200, 106, 0.38)";
        ctx.beginPath();
        ctx.arc(cx, cy, cellSz * 0.41, 0, Math.PI * 2);
        ctx.fill();
        ctx.restore();
      }
      atlas.drawFrame(ctx, def.key, cx, cy, cellSz * 0.84, cellSz * 0.84);
      drawCornerBadge(ctx, cx + cellSz * 0.29, cy + cellSz * 0.29, `${cell.tier}`, Data.CHAINS[cell.chainIdx].color);
      if (cell.locked) {
        drawCornerBadge(ctx, cx - cellSz * 0.28, cy - cellSz * 0.28, "锁", "#4A3B30");
      }
    }
  }

  function drawCornerBadge(ctx, x, y, text, bg) {
    const r = Math.max(8.5, boardCanvas.width * 0.017);
    ctx.save();
    ctx.fillStyle = bg;
    ctx.beginPath();
    ctx.arc(x, y, r, 0, Math.PI * 2);
    ctx.fill();
    ctx.strokeStyle = "#FAF5EB";
    ctx.lineWidth = 1.4;
    ctx.stroke();
    ctx.fillStyle = "#FAF5EB";
    ctx.font = `700 ${Math.round(r * 1.12)}px "Microsoft YaHei", sans-serif`;
    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    ctx.fillText(text, x, y + 0.5);
    ctx.restore();
  }

  function roundRect(ctx, x, y, w, h, r) {
    ctx.beginPath();
    ctx.moveTo(x + r, y);
    ctx.arcTo(x + w, y, x + w, y + h, r);
    ctx.arcTo(x + w, y + h, x, y + h, r);
    ctx.arcTo(x, y + h, x, y, r);
    ctx.arcTo(x, y, x + w, y, r);
    ctx.closePath();
  }

  function drawThumb(canvas, frameKey, size = 48) {
    canvas.width = size * 2;
    canvas.height = size * 2;
    const ctx = canvas.getContext("2d");
    ctx.clearRect(0, 0, canvas.width, canvas.height);
    atlas.drawFrame(ctx, frameKey, size, size, size * 1.85, size * 1.85);
  }

  function drawCharAvatar(canvas, custId) {
    canvas.width = 56;
    canvas.height = 56;
    const ctx = canvas.getContext("2d");
    ctx.clearRect(0, 0, 56, 56);
    atlas.drawFrame(ctx, `char_${custId}_head`, 28, 30, 52, 52);
    atlas.drawFrame(ctx, "face_normal", 28, 30, 52, 52);
  }

  function drawTrashIcon() {
    if (!dom.trashCanvas || !atlas?.ready) return;
    drawThumb(dom.trashCanvas, hoverTrash ? "prop_trash_open" : "prop_trash_closed", 36);
  }

  function saveAndRefresh() {
    engine.saveToStorage();
    refreshAllUi();
    positionTutorialOverlay();
  }

  function refreshSelectionBar() {
    const cell = selectedCell >= 0 ? engine.board[selectedCell] : null;
    if (!cell || cell.kind !== "item") {
      dom.selBar.innerHTML = `<span>点设备出料，同级二合一升级，长按棋子上锁</span>`;
      return;
    }
    const def = Data.getItemDef(cell.chainIdx, cell.tier);
    const ch = Data.CHAINS[cell.chainIdx];
    dom.selBar.innerHTML = `<span><b>${def.name}</b> · ${ch.name} Lv.${cell.tier}${cell.locked ? " [已锁]" : ""}</span>` +
      `<span style="display:flex;gap:5px"><button class="bk-mini-act" id="bk-sel-lock">${cell.locked ? "解锁" : "锁定"}</button><button class="bk-mini-act accent" id="bk-sel-fridge">存冷柜</button></span>`;
    document.getElementById("bk-sel-lock").onclick = () => {
      engine.toggleLock(selectedCell);
      playSfx("spawn");
      saveAndRefresh();
    };
    document.getElementById("bk-sel-fridge").onclick = () => {
      const r = engine.storeInFridge(selectedCell);
      if (r.ok) { coldMistFx = 1.0; selectedCell = -1; playSfx("spawn"); saveAndRefresh(); }
      else toast("冷柜已满，可点冷柜扩容");
    };
  }

  function refreshAllUi() {
    const w = Data.WEATHERS[engine.weatherIdx];
    const todNames = ["晨", "午", "暮", "夜"];
    const todIdx = engine.timeOfDay < 0.35 ? 0 : engine.timeOfDay < 0.65 ? 1 : engine.timeOfDay < 0.84 ? 2 : 3;

    dom.dayPill.textContent = `第${engine.day}天·${todNames[todIdx]}`;
    dom.weatherPill.textContent = w.name;
    dom.coinVal.textContent = String(engine.coins);
    dom.repVal.textContent = String(engine.reputation);
    dom.energyVal.textContent = String(engine.energy);

    dom.btnTea.disabled = engine.morningTeaClaimed;
    dom.btnTea.style.opacity = engine.morningTeaClaimed ? "0.48" : "1";

    const contest = engine.getActiveContest();
    dom.btnContest.classList.toggle("has-badge", Boolean(contest));
    dom.contestLbl.textContent = contest ? "开赛" : "大赛";

    const themeDef = Data.THEMES.find(t => t.id === engine.theme) || Data.THEMES[0];
    dom.stageBadge.textContent = `${themeDef.name} · 相性 ${engine.activeSynergies.length}/18`;

    if (engine.overflowQueue.length > 0) {
      dom.overflowBtn.hidden = false;
      dom.overflowBtn.textContent = `暂存气泡 ×${engine.overflowQueue.length}`;
    } else {
      dom.overflowBtn.hidden = true;
    }

    // 3 列顾客订单卡（零 Emoji、等宽数值）
    dom.ordersWrap.innerHTML = "";
    for (const ord of engine.orders) {
      const ready = engine.canDeliverOrder(ord.uid);
      const card = document.createElement("div");
      card.className = "bk-order-card" + (ready ? " ready" : "");
      card.innerHTML = `
        <div class="bk-order-row">
          <canvas class="bk-order-item-canvas"></canvas>
          <div class="bk-order-meta">
            <b>${ord.isVip ? "[贵]" : ""}${ord.customerName}${ord.isHot ? " · 热" : ""}</b>
            <span>${ord.rewardCoins}金 · +${ord.energyRefund}精</span>
          </div>
        </div>
        <button class="bk-deliver-btn">${ready ? "上餐" : ord.itemName}</button>
      `;
      drawThumb(card.querySelector(".bk-order-item-canvas"), ord.itemKey, 34);
      if (ready) {
        card.querySelector(".bk-deliver-btn").onclick = () => {
          const r = engine.deliverOrder(ord.uid);
          if (r.ok) {
            playSfx("deliver");
            isoScene.behavior.triggerOrderServed(r.order, { x: 0.50, y: 0.96 });
            toast(`已为${r.order.customerName}送上${r.order.itemName}，获 ${r.order.rewardCoins} 金币`);
            saveAndRefresh();
            onTutorialEvent("deliver");
          }
        };
      }
      dom.ordersWrap.appendChild(card);
    }

    drawThumb(dom.fridgeIcon, "prop_fridge", 44);
    dom.fridgeCap.textContent = `${engine.fridge.length}/${engine.fridgeCapacity}`;
    dom.fridgeSlots.innerHTML = "";
    for (let i = 0; i < engine.fridgeCapacity; i++) {
      const slot = document.createElement("div");
      const item = engine.fridge[i];
      if (item) {
        slot.className = "bk-fridge-slot";
        const cv = document.createElement("canvas");
        const def = Data.getItemDef(item.chainIdx, item.tier);
        drawThumb(cv, def.key, 32);
        slot.appendChild(cv);
        slot.title = `取出 ${def.name}`;
        slot.onclick = () => {
          const r = engine.takeFromFridge(i);
          if (r.ok) { playSfx("spawn"); coldMistFx = 0.7; saveAndRefresh(); }
          else toast("盘面暂无空位");
        };
      } else {
        slot.className = "bk-fridge-slot empty";
        slot.textContent = "+";
      }
      dom.fridgeSlots.appendChild(slot);
    }
    if (engine.fridgeCapacity < Data.MAX_FRIDGE_SLOTS) {
      const expBtn = document.createElement("button");
      expBtn.className = "bk-btn";
      expBtn.style.height = "36px";
      expBtn.textContent = "+扩";
      expBtn.onclick = () => {
        const r = engine.expandFridge();
        if (r.ok) { playSfx("coin"); toast(`冷柜扩容至 ${r.capacity} 格`); saveAndRefresh(); }
        else toast(`扩容冷柜需要 ${r.cost} 金币`);
      };
      dom.fridgeSlots.appendChild(expBtn);
    }

    drawTrashIcon();
    refreshSelectionBar();
  }

  // ---------- 宣纸手作抽屉（与 Android 端 1:1 严格同构） ----------
  function openDrawer(title, htmlBuilder) {
    dom.drawerTitle.textContent = title;
    dom.drawerBody.innerHTML = "";
    htmlBuilder(dom.drawerBody);
    dom.drawerBackdrop.hidden = false;
  }

  function closeDrawer() {
    dom.drawerBackdrop.hidden = true;
  }

  function openDecorDrawer(tab = "furniture") {
    openDrawer("店铺装修与相性", (body) => {
      const tabs = document.createElement("div");
      tabs.className = "bk-tabs";
      [
        ["furniture", "家具 (12)"],
        ["synergy", `相性 (${engine.activeSynergies.length}/18)`],
        ["machines", "设备 (4)"],
        ["themes", "主题 (3)"],
      ].forEach(([id, label]) => {
        const b = document.createElement("button");
        b.className = "bk-tab" + (tab === id ? " active" : "");
        b.textContent = label;
        b.onclick = () => openDecorDrawer(id);
        tabs.appendChild(b);
      });
      body.appendChild(tabs);

      const grid = document.createElement("div");
      grid.className = "bk-grid";

      if (tab === "furniture") {
        for (const f of Data.FURNITURE) {
          const owned = engine.ownedFurniture.has(f.id);
          const card = document.createElement("div");
          card.className = "bk-card" + (owned ? " owned" : "");
          card.innerHTML = `
            <div class="bk-card-row">
              <canvas class="bk-card-thumb"></canvas>
              <div>
                <b style="font-size:12px">${f.name}</b>
                <div style="font-size:10.5px;color:#8c7a6b">${f.zone}</div>
              </div>
            </div>
            <div style="font-size:11px;color:#5e4d40">${f.desc}</div>
            <button class="bk-btn ${owned ? "" : "accent"}">${owned ? "已摆入店铺" : `${f.cost} 金币购入`}</button>
          `;
          drawThumb(card.querySelector("canvas"), f.sprite, 44);
          if (!owned) {
            card.querySelector("button").onclick = () => {
              const r = engine.buyFurniture(f.id);
              if (r.ok) {
                playSfx("deliver");
                isoScene.highlightSynTimer = 4.0;
                const synMsg = r.newSyns.length > 0 ? `，激活相性「${r.newSyns.map(s => s.name).join("、")}」` : "";
                toast(`已摆放${f.name}${synMsg}`);
                saveAndRefresh();
                openDecorDrawer("furniture");
              } else {
                playSfx("error");
                toast(`金币不足，需要 ${r.cost} 金币`);
              }
            };
          }
          grid.appendChild(card);
        }
      } else if (tab === "synergy") {
        for (const syn of Data.SYNERGIES) {
          const active = engine.activeSynergies.some(s => s.id === syn.id);
          const card = document.createElement("div");
          card.className = "bk-card" + (active ? " active-syn" : "");
          card.innerHTML = `
            <b style="font-size:12px">${syn.name}</b>
            <div style="font-size:11px;color:#5e4d40">${syn.desc}</div>
            <div style="font-size:10.5px;color:${active ? "#3e7057" : "#8c7a6b"};font-weight:600">${active ? "已激活" : "未集齐"}</div>
          `;
          grid.appendChild(card);
        }
      } else if (tab === "machines") {
        for (const p of Data.PRODUCERS) {
          const lvl = engine.producerLevels[p.id] || 0;
          const nextCost = lvl === 0 ? p.unlockCost : (lvl < 4 ? p.upgradeCosts[lvl] : 0);
          const card = document.createElement("div");
          card.className = "bk-card" + (lvl > 0 ? " owned" : "");
          card.innerHTML = `
            <div class="bk-card-row">
              <canvas class="bk-card-thumb"></canvas>
              <div>
                <b style="font-size:12px">${p.name}</b>
                <div style="font-size:10.5px;color:#8c7a6b">${lvl === 0 ? "未解锁" : `Lv.${lvl} / 4`}</div>
              </div>
            </div>
            <button class="bk-btn ${lvl < 4 ? "accent" : ""}">${lvl >= 4 ? "已满级" : lvl === 0 ? `${nextCost} 金币解锁` : `${nextCost} 金币升级`}</button>
          `;
          drawThumb(card.querySelector("canvas"), p.sprite, 44);
          if (lvl < 4) {
            card.querySelector("button").onclick = () => {
              const r = engine.upgradeOrUnlockProducer(p.id);
              if (r.ok) {
                playSfx("deliver");
                toast(`${p.name} 升至 Lv.${r.level}`);
                saveAndRefresh();
                openDecorDrawer("machines");
              } else {
                playSfx("error");
                toast(`需要 ${r.cost} 金币`);
              }
            };
          }
          grid.appendChild(card);
        }
      } else {
        for (const th of Data.THEMES) {
          const unlocked = engine.unlockedThemes.has(th.id);
          const cur = engine.theme === th.id;
          const card = document.createElement("div");
          card.className = "bk-card" + (cur ? " active-syn" : unlocked ? " owned" : "");
          card.innerHTML = `
            <img src="assets/bakery/${th.bg}" style="width:100%;height:86px;object-fit:cover;border-radius:6px;border:1px solid rgba(38,29,23,0.18)" />
            <b style="font-size:12px">${th.name}</b>
            <div style="font-size:10.5px;color:#685649">${th.desc}</div>
            <button class="bk-btn ${cur ? "" : "accent"}">${cur ? "当前使用" : unlocked ? "切换主题" : `${th.cost} 金币解锁`}</button>
          `;
          if (!cur) {
            card.querySelector("button").onclick = () => {
              const r = engine.selectOrUnlockTheme(th.id);
              if (r.ok) {
                playSfx("deliver");
                toast(`已切换至${th.name}`);
                saveAndRefresh();
                openDecorDrawer("themes");
              } else {
                playSfx("error");
                toast(`解锁需要 ${r.cost} 金币`);
              }
            };
          }
          grid.appendChild(card);
        }
      }

      body.appendChild(grid);
    });
  }

  function openRdDrawer() {
    openDrawer("创意甜品研发台", (body) => {
      let chosenChain = 0, chosenTier = 5, top1 = "matcha", top2 = "cream";
      const wrap = document.createElement("div");
      wrap.className = "bk-rd-panel";

      const left = document.createElement("div");
      left.innerHTML = `
        <div class="bk-card">
          <div class="bk-card-row">
            <canvas id="bk-rd-thumb" class="bk-card-thumb"></canvas>
            <div>
              <b style="font-size:13px">选择 5~8 级甜品基底</b>
              <div style="font-size:11px;color:#685649">每次调配 45 金币，招牌陈列橱窗售价提升 18%</div>
            </div>
          </div>
          <label style="font-size:12px;font-weight:600">基底：
            <select id="bk-rd-chain" style="margin-left:4px;padding:4px;border-radius:6px;border:1px solid #8c7a6b;background:#fff">
              ${Data.CHAINS.map((c, idx) => `<option value="${idx}">${c.name}</option>`).join("")}
            </select>
            <select id="bk-rd-tier" style="margin-left:4px;padding:4px;border-radius:6px;border:1px solid #8c7a6b;background:#fff">
              <option value="5">Lv.5</option><option value="6">Lv.6</option><option value="7">Lv.7</option><option value="8">Lv.8</option>
            </select>
          </label>
          <label style="font-size:12px;font-weight:600">辅料一：
            <select id="bk-rd-t1" style="margin-left:4px;padding:4px;border-radius:6px;border:1px solid #8c7a6b;background:#fff">
              ${Data.TOPPINGS.map(t => `<option value="${t.id}">${t.name}</option>`).join("")}
            </select>
          </label>
          <label style="font-size:12px;font-weight:600">辅料二：
            <select id="bk-rd-t2" style="margin-left:4px;padding:4px;border-radius:6px;border:1px solid #8c7a6b;background:#fff">
              ${Data.TOPPINGS.map((t, i) => `<option value="${t.id}" ${i === 1 ? "selected" : ""}>${t.name}</option>`).join("")}
            </select>
          </label>
          <input id="bk-rd-name" placeholder="招牌名称（留空自动生成）" style="padding:6px 8px;border:1.2px solid #8c7a6b;border-radius:7px;background:#fff;font-size:12px" />
          <button class="bk-btn accent" id="bk-rd-go" style="padding:7px">开始调配（45 金币）</button>
        </div>
      `;

      const right = document.createElement("div");
      right.innerHTML = `<div style="font-size:12.5px;font-weight:700;margin-bottom:6px">已研发配方 (${engine.recipes.length})</div>`;
      const list = document.createElement("div");
      list.style.display = "flex";
      list.style.flexDirection = "column";
      list.style.gap = "6px";
      if (engine.recipes.length === 0) {
        list.innerHTML = `<div class="bk-card" style="color:#685649;font-size:11.5px">尚未研发招牌配方，完成调配后可携招牌参加每 7 日甜品大赛。</div>`;
      } else {
        engine.recipes.forEach((rec, idx) => {
          const isSig = idx === engine.signatureRecipeIdx;
          const card = document.createElement("div");
          card.className = "bk-card" + (isSig ? " active-syn" : "");
          card.innerHTML = `
            <div style="display:flex;justify-content:space-between;align-items:center">
              <b style="font-size:12.5px">${isSig ? "[招牌] " : ""}${rec.name}</b>
              <span style="font-weight:700;color:#b46d1e;font-variant-numeric:tabular-nums">总分 ${rec.total}</span>
            </div>
            <div style="font-size:11px;color:#685649">口感 ${rec.taste} · 香气 ${rec.aroma} · 颜值 ${rec.visual}</div>
            <div class="bk-score-bar"><div class="bk-score-fill" style="width:${Math.min(100, Math.round(rec.total / 3))}%"></div></div>
          `;
          list.appendChild(card);
        });
      }
      right.appendChild(list);

      wrap.appendChild(left);
      wrap.appendChild(right);
      body.appendChild(wrap);

      const syncThumb = () => {
        const def = Data.getItemDef(chosenChain, chosenTier);
        drawThumb(document.getElementById("bk-rd-thumb"), def.key, 44);
      };
      syncThumb();
      document.getElementById("bk-rd-chain").onchange = (e) => { chosenChain = Number(e.target.value); syncThumb(); };
      document.getElementById("bk-rd-tier").onchange = (e) => { chosenTier = Number(e.target.value); syncThumb(); };
      document.getElementById("bk-rd-t1").onchange = (e) => { top1 = e.target.value; };
      document.getElementById("bk-rd-t2").onchange = (e) => { top2 = e.target.value; };
      document.getElementById("bk-rd-go").onclick = () => {
        const name = document.getElementById("bk-rd-name").value;
        const r = engine.researchDessert(chosenChain, chosenTier, top1, top2, name);
        if (r.ok) {
          playSfx("deliver");
          toast(`研发完成「${r.recipe.name}」，总分 ${r.recipe.total}`);
          saveAndRefresh();
          openRdDrawer();
        } else {
          playSfx("error");
          toast(`研发需要 ${r.cost} 金币`);
        }
      };
    });
  }

  function openContestDrawer(activeContest) {
    openDrawer("城市甜品大赛与奖杯墙", (body) => {
      if (activeContest) {
        const box = document.createElement("div");
        box.className = "bk-card active-syn";
        box.style.marginBottom = "10px";
        box.innerHTML = `
          <b style="font-size:13.5px">${activeContest.name}（第 ${activeContest.day} 天）</b>
          <div style="font-size:11.5px;color:#5e4d40">主题品类：${Data.CHAINS[activeContest.focusChain].name} · 夺冠线 ${activeContest.targetScore} 分 · 奖金 ${activeContest.rewardCoins} 金币</div>
          <button class="bk-btn accent" id="bk-contest-enter" style="align-self:flex-start;margin-top:4px">携招牌登台参赛</button>
          <div id="bk-contest-stage"></div>
        `;
        body.appendChild(box);
        document.getElementById("bk-contest-enter").onclick = () => {
          const r = engine.enterContest(activeContest.id, Math.max(0, engine.signatureRecipeIdx));
          if (!r.ok) return;
          playSfx("deliver");
          const st = document.getElementById("bk-contest-stage");
          const medal = r.trophy.rank === "gold" ? "金奖夺冠" : r.trophy.rank === "silver" ? "银奖" : "铜奖";
          st.innerHTML = `
            <div class="bk-judge-lights">
              <div class="bk-judge-box"><span style="font-size:11px">莫评委</span><b>${r.trophy.judges[0]}</b></div>
              <div class="bk-judge-box"><span style="font-size:11px">橘子酱</span><b>${r.trophy.judges[1]}</b></div>
              <div class="bk-judge-box"><span style="font-size:11px">糖果奶奶</span><b>${r.trophy.judges[2]}</b></div>
            </div>
            <div style="text-align:center;font-weight:700;font-size:13px;color:#261d17">
              ${medal} · 总分 ${r.trophy.score} · 获「${r.trophy.trophyName}」及 ${r.coinAward} 金币
            </div>
          `;
          document.getElementById("bk-contest-enter").remove();
          saveAndRefresh();
        };
      } else {
        const nextC = Data.CONTESTS.find(c => !engine.contestDoneDays.has(c.id));
        const info = document.createElement("div");
        info.className = "bk-card";
        info.style.marginBottom = "10px";
        info.innerHTML = nextC
          ? `<b style="font-size:12.5px">下一场：${nextC.name}</b><div style="font-size:11.5px;color:#685649">第 ${nextC.day} 营业日开启（当前第 ${engine.day} 天）。先布置相性家具并研发招牌。</div>`
          : `<b style="font-size:12.5px">全部 6 场城市甜品大赛已完成</b>`;
        body.appendChild(info);
      }

      const wallTitle = document.createElement("div");
      wallTitle.style.cssText = "font-size:12.5px;font-weight:700;margin:6px 0";
      wallTitle.textContent = `冠军奖杯墙 (${engine.trophies.length}/6)`;
      body.appendChild(wallTitle);

      const grid = document.createElement("div");
      grid.className = "bk-grid";
      for (const c of Data.CONTESTS) {
        const tr = engine.trophies.find(t => t.contestId === c.id);
        const card = document.createElement("div");
        card.className = "bk-card" + (tr ? " active-syn" : "");
        card.innerHTML = tr
          ? `<b style="font-size:12px">${tr.trophyName}</b><div style="font-size:11px;color:#5e4d40">${tr.contestName} · ${tr.score} 分</div><div style="font-size:10.5px;color:#8c7a6b">${tr.recipeName}</div>`
          : `<b style="font-size:12px;color:#8c7a6b">${c.trophyName}</b><div style="font-size:11px;color:#8c7a6b">${c.name}（第 ${c.day} 天）</div>`;
        grid.appendChild(card);
      }
      body.appendChild(grid);
    });
  }

  function openAlbumDrawer(tab = "items") {
    openDrawer("图鉴、常客与周目", (body) => {
      const tabs = document.createElement("div");
      tabs.className = "bk-tabs";
      [
        ["items", `美食 (${engine.discoveredItems.size}/32)`],
        ["customers", "常客 (15)"],
        ["ngplus", "评星与教程"],
      ].forEach(([id, label]) => {
        const b = document.createElement("button");
        b.className = "bk-tab" + (tab === id ? " active" : "");
        b.textContent = label;
        b.onclick = () => openAlbumDrawer(id);
        tabs.appendChild(b);
      });
      body.appendChild(tabs);

      if (tab === "items") {
        const grid = document.createElement("div");
        grid.className = "bk-grid";
        for (const ch of Data.CHAINS) {
          for (const it of ch.items) {
            const seen = engine.discoveredItems.has(it.key);
            const card = document.createElement("div");
            card.className = "bk-card" + (seen ? " owned" : "");
            card.innerHTML = `
              <div class="bk-card-row">
                <canvas class="bk-card-thumb" style="opacity:${seen ? 1 : 0.22};filter:${seen ? "none" : "grayscale(1)"}"></canvas>
                <div>
                  <b style="font-size:12px">${seen ? it.name : "未解锁"}</b>
                  <div style="font-size:10.5px;color:#8c7a6b">${ch.name} · Lv.${it.tier}</div>
                </div>
              </div>
            `;
            drawThumb(card.querySelector("canvas"), it.key, 44);
            grid.appendChild(card);
          }
        }
        body.appendChild(grid);
      } else if (tab === "customers") {
        const grid = document.createElement("div");
        grid.className = "bk-grid";
        for (const cust of Data.CUSTOMERS) {
          const fav = engine.customerFavor[cust.id] || 0;
          const lv = Math.min(5, Math.floor(fav / 100) + 1);
          const card = document.createElement("div");
          card.className = "bk-card" + (cust.role === "vip" ? " active-syn" : "");
          card.innerHTML = `
            <div class="bk-card-row">
              <canvas class="bk-card-thumb"></canvas>
              <div>
                <b style="font-size:12px">${cust.role === "vip" ? "[贵] " : ""}${cust.name}</b>
                <div style="font-size:10.5px;color:#b84a39;font-weight:600">好感 Lv.${lv}/5</div>
              </div>
            </div>
            <div style="font-size:11px;color:#5e4d40">${cust.stories[lv - 1]}</div>
          `;
          drawCharAvatar(card.querySelector("canvas"), cust.id);
          grid.appendChild(card);
        }
        body.appendChild(grid);
      } else {
        const rev = engine.computeStarReview();
        const box = document.createElement("div");
        box.className = "bk-card";
        box.innerHTML = `
          <b style="font-size:14px">当前评星：${rev.stars} 星 · ${rev.title}</b>
          <p style="font-size:12px;color:#5e4d40;line-height:1.55;margin:4px 0 8px">
            累计营业 ${engine.day} 天，已交付 ${engine.totalDelivered} 单，当前为第 ${engine.ngPlusCount + 1} 周目。30 天评星后可继续无尽经营，或保留全图鉴、招牌与主题开启二周目继承。
          </p>
          <div style="display:flex;gap:8px;flex-wrap:wrap">
            <button class="bk-btn" id="bk-replay-tut">重看新手教程</button>
            <button class="bk-btn" id="bk-endless-go">无尽经营</button>
            <button class="bk-btn accent" id="bk-ngplus-go">开启二周目继承</button>
          </div>
        `;
        body.appendChild(box);
        document.getElementById("bk-replay-tut").onclick = () => {
          closeDrawer();
          startTutorial(true);
        };
        document.getElementById("bk-endless-go").onclick = () => {
          engine.endlessMode = true;
          closeDrawer();
          toast("已开启无尽经营模式");
        };
        document.getElementById("bk-ngplus-go").onclick = () => {
          engine.resetNewGame(true);
          saveAndRefresh();
          closeDrawer();
          toast(`第 ${engine.ngPlusCount + 1} 周目启程，已继承全部图鉴与招牌`);
        };
      }
    });
  }

  function openDay30ReviewDrawer() {
    openAlbumDrawer("ngplus");
  }

  return { init, start, stop };
})();
