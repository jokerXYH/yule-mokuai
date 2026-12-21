// 《梦想甜品屋》横屏全功能交互主控（7×7 合成盘、冷柜透视抽屉、5秒撤销回收桶、18组相性装修、创意研发、7日大赛、全图鉴与二周目）
window.BakeryModule = (() => {
  const Data = window.BakeryData;
  const EngineCls = window.BakeryEngine;
  const SceneNS = window.BakeryScene;

  let engine = null;
  let atlas = null;
  let isoScene = null;
  let rafId = 0;
  let lastTs = 0;
  let running = false;

  // 7x7 合成盘交互状态（支持拖拽与点击双操作 + 长按锁定）
  let boardCanvas = null;
  let boardCtx = null;
  let selectedCell = -1;
  let dragCell = -1;
  let dragX = 0, dragY = 0;
  let dragMoved = false;
  let longPressTimer = 0;
  let hoverTrash = false;
  let hoverFridge = false;
  let boardFx = []; // 合成星光、开箱碎片、出料弹跳动画
  let coldMistFx = 0;
  let toastTimer = 0;

  let tourExpanded = false;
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
      coinPill: document.getElementById("bk-coin-pill"),
      repPill: document.getElementById("bk-rep-pill"),
      energyPill: document.getElementById("bk-energy-pill"),
      synBadge: document.getElementById("bk-syn-badge"),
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
      tourChip: document.getElementById("bk-tour-chip"),
      btnTea: document.getElementById("bk-btn-tea"),
      btnNextDay: document.getElementById("bk-btn-nextday"),
      btnDecor: document.getElementById("bk-btn-decor"),
      btnRd: document.getElementById("bk-btn-rd"),
      btnContest: document.getElementById("bk-btn-contest"),
      btnAlbum: document.getElementById("bk-btn-album"),
      drawerBackdrop: document.getElementById("bk-drawer-backdrop"),
      drawerTitle: document.getElementById("bk-drawer-title"),
      drawerBody: document.getElementById("bk-drawer-body"),
      drawerClose: document.getElementById("bk-drawer-close"),
    };
    boardCanvas = dom.boardCanvas;
    boardCtx = boardCanvas.getContext("2d");

    const toggleTour = () => {
      tourExpanded = !tourExpanded;
      dom.phoneShell.classList.toggle("tour-expanded", tourExpanded);
      dom.btnTour.textContent = tourExpanded ? "🧩合成" : "🔍巡店";
      dom.tourChip.textContent = tourExpanded ? "⤡ 回到合成" : "⤢ 展开巡店";
      if (isoScene) { isoScene.zoom = tourExpanded ? 1.18 : 1.0; isoScene.panX = 0; isoScene.panY = 0; }
      playSfx("spawn");
      setTimeout(resizeCanvases, 260);
      requestAnimationFrame(resizeCanvases);
    };
    dom.btnTour.onclick = toggleTour;
    dom.tourChip.onclick = toggleTour;

    engine = new EngineCls(20261221);
    engine.loadFromStorage();
    atlas = new SceneNS.AtlasManager("assets/bakery/");

    // 绑定顶部按钮
    dom.btnTea.onclick = () => {
      const r = engine.claimMorningTea();
      if (r.ok) {
        playSfx("coin");
        toast("享用免费早茶，恢复 +40 精力！");
        saveAndRefresh();
      } else {
        toast("今日免费早茶已领完，随时可打烊进入下一天~");
      }
    };
    dom.btnNextDay.onclick = () => {
      const r = engine.advanceNextDay();
      playSfx("deliver");
      toast(`第 ${r.day} 营业日开启！今日天气：${Data.WEATHERS[engine.weatherIdx].name}（精力已回满）`);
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
      else toast("盘面暂无空位，可先合成或存入冷柜！");
    };
    dom.fridgeIcon.onclick = () => {
      if (selectedCell >= 0) {
        const r = engine.storeInFridge(selectedCell);
        if (r.ok) {
          coldMistFx = 1.0;
          selectedCell = -1;
          playSfx("spawn");
          toast("已存入双层保鲜冷柜，透过玻璃随时可见！");
          saveAndRefresh();
        } else {
          toast(r.reason === "fridge_full" ? "保鲜冷柜已满，点击「+扩」扩容！" : "先点选盘面上的甜品再存入冷柜~");
        }
      } else {
        const exp = engine.expandFridge();
        if (exp.ok) {
          playSfx("coin");
          toast(`保鲜冷柜已扩容至 ${exp.capacity} 格！`);
          saveAndRefresh();
        } else if (exp.reason === "max_cap") {
          toast("保鲜冷柜已扩至最大 18 格！");
        } else {
          toast(`扩容冷柜需要 ${exp.cost} 金币（选中盘面甜品点冷柜即可存入）`);
        }
      }
    };
    dom.trashDock.onclick = () => {
      if (engine.trashUndo && Date.now() <= engine.trashUndo.expireMs) {
        const u = engine.undoTrash(Date.now());
        if (u.ok) {
          playSfx("spawn");
          toast("已 5 秒内无损撤回物品！");
          saveAndRefresh();
        }
        return;
      }
      if (selectedCell >= 0) {
        const r = engine.trashItem(selectedCell, Date.now());
        if (r.ok) {
          selectedCell = -1;
          playSfx("trash");
          toast(`回收获得 +${r.sellCoins} 金币（5 秒内点击回收桶可撤回）`);
          saveAndRefresh();
        } else if (r.reason === "locked") {
          playSfx("error");
          toast("该物品已锁定保护，解锁后才可回收~");
        }
      } else {
        toast("拖动或选中甜品点击回收桶即可回收（支持 5 秒撤销）");
      }
    };

    bindBoardPointer();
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

      // 长按 450ms 锁定/解锁防误卖
      clearTimeout(longPressTimer);
      if (cell && cell.kind === "item") {
        longPressTimer = setTimeout(() => {
          if (!dragMoved && dragCell === idx) {
            const lk = engine.toggleLock(idx);
            if (lk.ok) {
              playSfx("spawn");
              toast(lk.locked ? "🔒 已锁定，防止误回收" : "🔓 已解除锁定");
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
        // 拖入实体保鲜冷柜
        if (isOverEl(dom.fridgeDock, e.clientX, e.clientY)) {
          const r = engine.storeInFridge(from);
          hoverFridge = false;
          if (r.ok) {
            coldMistFx = 1.0;
            selectedCell = -1;
            playSfx("spawn");
            toast("已存入双层玻璃保鲜冷柜！");
            saveAndRefresh();
          } else {
            playSfx("error");
            toast("保鲜冷柜已满，可点击冷柜扩容至 18 格~");
          }
          return;
        }
        // 拖入脚踏回收桶（5秒撤销）
        if (isOverEl(dom.trashDock, e.clientX, e.clientY)) {
          hoverTrash = false;
          drawTrashIcon();
          const r = engine.trashItem(from, Date.now());
          if (r.ok) {
            selectedCell = -1;
            playSfx("trash");
            toast(`已回收 +${r.sellCoins} 金币（5 秒内可一键撤销）`);
            saveAndRefresh();
          } else if (r.reason === "locked") {
            playSfx("error");
            toast("该物品已锁定，长按解锁后才能回收~");
          }
          return;
        }
        // 拖到目标格：移动 / 二合一合成 / 平滑互换
        const to = cellFromClient(e.clientX, e.clientY);
        if (to >= 0 && to !== from) {
          handleMoveOrMerge(from, to);
        }
      } else {
        // 点击逻辑：点母体设备出料；点物品选中或直接二合一
        if (src && src.kind === "producer") {
          const r = engine.tapProducer(from);
          if (r.ok) {
            playSfx("spawn");
            if (r.overflow) {
              toast("盘面已满，新品已安全暂存至溢出气泡！");
            } else {
              spawnBoardFx(r.toCell, "spawn");
            }
            saveAndRefresh();
          } else if (r.reason === "no_energy") {
            playSfx("error");
            toast(engine.morningTeaClaimed
              ? "精力用完啦！点顶栏「打烊进次日」立刻满精力开启明天~"
              : "精力用完啦！点顶栏「免费早茶」立刻回 +40 精力！");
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
        for (const u of r.unboxed) {
          spawnBoardFx(u.cellIdx, u.cracked ? "crack" : "unbox");
        }
        const opened = r.unboxed.find(u => !u.cracked);
        if (opened) toast(`拆开封箱惊喜！获得 ${Data.getItemDef(opened.item.chainIdx, opened.item.tier).name} & +${opened.coins} 金币！`);
      } else if (r.item.tier >= 5) {
        toast(`✨ 合成高阶甜品：${def.name}（可存入保鲜冷柜或研发招牌！）`);
      }
    } else {
      playSfx("spawn");
    }
    selectedCell = to;
    saveAndRefresh();
  }

  function spawnBoardFx(cellIdx, kind) {
    boardFx.push({ cellIdx, kind, t: 0, dur: 0.45 });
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
            toast(`收取柜台小费玻璃罐 +${r.amount} 金币！`);
            isoScene.behavior.spawnParticle(0.56, 0.26, "coin", `+${r.amount}`);
            saveAndRefresh();
          }
        } else if (id === "rd_table") {
          openRdDrawer();
        } else if (id === "trophy_wall") {
          openContestDrawer(engine.getActiveContest());
        } else if (id === "fridge") {
          toast("双层玻璃保鲜冷柜：免费 6 格起可扩至 18 格，保护你的高阶成品~");
        }
      };
    }

    resizeCanvases();
    window.addEventListener("resize", resizeCanvases);
    refreshAllUi();
    running = true;
    lastTs = performance.now();
    rafId = requestAnimationFrame(loop);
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
    dom.undoBadge.innerHTML = `<span>↩ 撤销</span><small>${(leftMs / 1000).toFixed(1)}s</small>`;
  }

  function updateAndRenderBoard(dt) {
    const ctx = boardCtx;
    const w = boardCanvas.width;
    const h = boardCanvas.height;
    const cellSz = w / 7;

    ctx.clearRect(0, 0, w, h);

    // 1) 温暖手绘棋盘网格底
    for (let r = 0; r < 7; r++) {
      for (let c = 0; c < 7; c++) {
        const idx = r * 7 + c;
        const x = c * cellSz, y = r * cellSz;
        const pad = cellSz * 0.055;
        ctx.fillStyle = (r + c) % 2 === 0 ? "#FFF8EE" : "#F5E7D3";
        roundRect(ctx, x + pad, y + pad, cellSz - pad * 2, cellSz - pad * 2, cellSz * 0.16);
        ctx.fill();
        ctx.strokeStyle = idx === selectedCell ? "#DF8E2B" : "#E5CFAF";
        ctx.lineWidth = idx === selectedCell ? Math.max(2.5, cellSz * 0.05) : 1.2;
        ctx.stroke();

        // 高亮与选中物品可二合一的配对格！
        if (selectedCell >= 0 && selectedCell !== idx) {
          const sel = engine.board[selectedCell];
          const cur = engine.board[idx];
          if (sel && cur && sel.kind === "item" && cur.kind === "item" &&
              sel.chainIdx === cur.chainIdx && sel.tier === cur.tier && sel.tier < Data.MAX_TIER) {
            ctx.save();
            ctx.strokeStyle = "#E89E30";
            ctx.lineWidth = Math.max(2.2, cellSz * 0.045);
            ctx.setLineDash([4, 3]);
            roundRect(ctx, x + pad + 2, y + pad + 2, cellSz - (pad + 2) * 2, cellSz - (pad + 2) * 2, cellSz * 0.14);
            ctx.stroke();
            ctx.restore();
          }
        }
      }
    }

    // 2) 绘制 7×7 盘面内容（4 台母体设备、3 级封箱障碍、32 件立体美食）
    for (let i = 0; i < 49; i++) {
      if (dragMoved && i === dragCell) continue;
      const cell = engine.board[i];
      if (!cell) continue;
      const r = Math.floor(i / 7), c = i % 7;
      const cx = (c + 0.5) * cellSz;
      const cy = (r + 0.5) * cellSz;
      drawBoardCellEntity(ctx, cell, cx, cy, cellSz);
    }

    // 3) 合成/开箱/出料微粒特效
    for (let i = boardFx.length - 1; i >= 0; i--) {
      const fx = boardFx[i];
      fx.t += dt;
      if (fx.t >= fx.dur) { boardFx.splice(i, 1); continue; }
      const p = fx.t / fx.dur;
      const r = Math.floor(fx.cellIdx / 7), c = fx.cellIdx % 7;
      const cx = (c + 0.5) * cellSz, cy = (r + 0.5) * cellSz;
      ctx.save();
      ctx.globalAlpha = 1 - p;
      ctx.strokeStyle = fx.kind === "merge" ? "#F2A832" : fx.kind === "unbox" ? "#E26C86" : "#74C4A4";
      ctx.lineWidth = 3 * (1 - p);
      ctx.beginPath();
      ctx.arc(cx, cy, cellSz * (0.20 + p * 0.44), 0, Math.PI * 2);
      ctx.stroke();
      ctx.restore();
    }

    // 4) 正在拖拽中的 3D 甜品跟随手指放大微浮
    if (dragMoved && dragCell >= 0 && engine.board[dragCell]) {
      drawBoardCellEntity(ctx, engine.board[dragCell], dragX, dragY, cellSz * 1.18);
    }

    // 冷柜存入白雾淡出
    if (coldMistFx > 0) {
      coldMistFx = Math.max(0, coldMistFx - dt * 1.6);
      dom.fridgeDock.style.boxShadow = `inset 0 0 ${Math.round(28 * coldMistFx)}px rgba(175, 232, 255, ${(coldMistFx * 0.75).toFixed(2)})`;
    }
  }

  function drawBoardCellEntity(ctx, cell, cx, cy, cellSz) {
    if (cell.kind === "producer") {
      const pDef = Data.PRODUCERS.find(p => p.id === cell.producerId);
      const lvl = engine.producerLevels[cell.producerId] || 1;
      // 暖光母体底座
      ctx.save();
      ctx.fillStyle = "rgba(244, 198, 114, 0.26)";
      ctx.beginPath();
      ctx.arc(cx, cy + cellSz * 0.05, cellSz * 0.39, 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();
      atlas.drawFrame(ctx, pDef.sprite, cx, cy - cellSz * 0.03, cellSz * 0.88, cellSz * 0.88);
      // 等级与闪电出料角标
      drawCornerBadge(ctx, cx + cellSz * 0.29, cy - cellSz * 0.30, `L${lvl}`, "#DF8E2B");
      drawCornerBadge(ctx, cx - cellSz * 0.28, cy + cellSz * 0.29, "⚡", "#4AA077");
    } else if (cell.kind === "obstacle") {
      const key = cell.level === 1 ? "prop_cardboard_box" : cell.level === 2 ? "prop_crate_box" : "prop_mystery_box";
      atlas.drawFrame(ctx, key, cx, cy, cellSz * 0.86, cellSz * 0.86);
      drawCornerBadge(ctx, cx + cellSz * 0.27, cy + cellSz * 0.27, `${cell.hp}`, "#C4624A");
    } else if (cell.kind === "item") {
      const def = Data.getItemDef(cell.chainIdx, cell.tier);
      const needed = engine.orders.some(o => o.chainIdx === cell.chainIdx && o.tier === cell.tier);
      if (needed) {
        ctx.save();
        ctx.fillStyle = "rgba(248, 200, 74, 0.34)";
        ctx.beginPath();
        ctx.arc(cx, cy, cellSz * 0.42, 0, Math.PI * 2);
        ctx.fill();
        ctx.restore();
      }
      atlas.drawFrame(ctx, def.key, cx, cy, cellSz * 0.84, cellSz * 0.84);
      // 阶数微徽章
      const chColor = Data.CHAINS[cell.chainIdx].color;
      drawCornerBadge(ctx, cx + cellSz * 0.29, cy + cellSz * 0.29, `${cell.tier}`, chColor);
      if (cell.locked) {
        drawCornerBadge(ctx, cx - cellSz * 0.28, cy - cellSz * 0.28, "🔒", "#6B5648");
      }
    }
  }

  function drawCornerBadge(ctx, x, y, text, bg) {
    const r = Math.max(9, boardCanvas.width * 0.017);
    ctx.save();
    ctx.fillStyle = bg;
    ctx.beginPath();
    ctx.arc(x, y, r, 0, Math.PI * 2);
    ctx.fill();
    ctx.strokeStyle = "#FFFDF8";
    ctx.lineWidth = 1.5;
    ctx.stroke();
    ctx.fillStyle = "#FFF";
    ctx.font = `700 ${Math.round(r * 1.15)}px "Microsoft YaHei", sans-serif`;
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
    drawThumb(dom.trashCanvas, hoverTrash ? "prop_trash_open" : "prop_trash_closed", 46);
  }

  function saveAndRefresh() {
    engine.saveToStorage();
    refreshAllUi();
  }

  function refreshSelectionBar() {
    const cell = selectedCell >= 0 ? engine.board[selectedCell] : null;
    if (!cell) {
      dom.selBar.innerHTML = `<span>💡 点母体设备出料 · 同级二合一 · 拖入冷柜保鲜 · 长按锁定</span>`;
      return;
    }
    if (cell.kind === "item") {
      const def = Data.getItemDef(cell.chainIdx, cell.tier);
      const ch = Data.CHAINS[cell.chainIdx];
      dom.selBar.innerHTML = `<span><b>${def.name}</b>（${ch.name} · Lv.${cell.tier}/8）${cell.locked ? " 🔒已锁" : ""}</span>` +
        `<span style="display:flex;gap:5px"><button class="bk-btn" id="bk-sel-lock">${cell.locked ? "解锁" : "锁定"}</button><button class="bk-btn mint" id="bk-sel-fridge">存冷柜</button></span>`;
      document.getElementById("bk-sel-lock").onclick = () => {
        engine.toggleLock(selectedCell);
        playSfx("spawn");
        saveAndRefresh();
      };
      document.getElementById("bk-sel-fridge").onclick = () => {
        const r = engine.storeInFridge(selectedCell);
        if (r.ok) { coldMistFx = 1.0; selectedCell = -1; playSfx("spawn"); saveAndRefresh(); }
        else toast("冷柜已满，可点击冷柜扩容~");
      };
    }
  }

  function refreshAllUi() {
    const w = Data.WEATHERS[engine.weatherIdx];
    const todNames = ["晨光", "午后", "黄昏", "暖夜"];
    const todIdx = engine.timeOfDay < 0.35 ? 0 : engine.timeOfDay < 0.65 ? 1 : engine.timeOfDay < 0.84 ? 2 : 3;

    dom.dayPill.textContent = `D${engine.day}·${todNames[todIdx]}`;
    dom.weatherPill.textContent = `${w.icon} ${w.name}`;
    dom.coinPill.textContent = `💰${engine.coins}`;
    dom.repPill.textContent = `★${engine.reputation}`;
    dom.energyPill.textContent = `⚡${engine.energy}`;
    dom.btnTea.disabled = engine.morningTeaClaimed;
    dom.btnTea.style.opacity = engine.morningTeaClaimed ? "0.52" : "1";

    const contest = engine.getActiveContest();
    dom.btnContest.classList.toggle("pulse", Boolean(contest));
    dom.btnContest.innerHTML = contest ? `<span>🏆</span><small>开赛!</small>` : `<span>🏆</span><small>大赛</small>`;

    const themeDef = Data.THEMES.find(t => t.id === engine.theme) || Data.THEMES[0];
    dom.synBadge.textContent = `✨ 相性 ${engine.activeSynergies.length}/18`;
    dom.stageBadge.textContent = `🏠 ${themeDef.name} · ${engine.shopStage}/4`;

    // 溢出气泡显示
    if (engine.overflowQueue.length > 0) {
      dom.overflowBtn.hidden = false;
      dom.overflowBtn.textContent = `🫧 溢出×${engine.overflowQueue.length}`;
    } else {
      dom.overflowBtn.hidden = true;
    }

    // 渲染紧凑 3 列顾客订单横条（手机竖屏单手一眼看全！）
    dom.ordersWrap.innerHTML = "";
    for (const ord of engine.orders) {
      const ready = engine.canDeliverOrder(ord.uid);
      const card = document.createElement("div");
      card.className = "bk-order-card" + (ready ? " ready" : "");
      card.innerHTML = `
        <div class="bk-order-row">
          <canvas class="bk-order-item-canvas"></canvas>
          <div class="bk-order-meta">
            <b>${ord.isVip ? "★" : ""}${ord.customerName}</b>
            <span>💰${ord.rewardCoins} ⚡+${ord.energyRefund}${ord.isHot ? "🔥" : ""}</span>
          </div>
        </div>
        <button class="bk-deliver-btn">${ready ? "飞餐交单 ▸" : ord.itemName}</button>
      `;
      drawThumb(card.querySelector(".bk-order-item-canvas"), ord.itemKey, 34);
      if (ready) {
        card.querySelector(".bk-deliver-btn").onclick = () => {
          const r = engine.deliverOrder(ord.uid);
          if (r.ok) {
            playSfx("deliver");
            isoScene.behavior.triggerOrderServed(r.order, { x: 0.50, y: 0.96 });
            toast(`已为 ${r.order.customerName} 送上 ${r.order.itemName}！+${r.order.rewardCoins}金币 ⚡+${r.order.energyRefund}`);
            saveAndRefresh();
          }
        };
      }
      dom.ordersWrap.appendChild(card);
    }

    // 渲染实体【保鲜冷柜】抽屉槽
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
        drawThumb(cv, def.key, 38);
        slot.appendChild(cv);
        slot.title = `点击取出：${def.name}`;
        slot.onclick = () => {
          const r = engine.takeFromFridge(i);
          if (r.ok) { playSfx("spawn"); coldMistFx = 0.7; saveAndRefresh(); }
          else toast("盘面暂无空位，腾出一格即可取出~");
        };
      } else {
        slot.className = "bk-fridge-slot empty";
        slot.textContent = "+";
        slot.title = "拖入或选中甜品存进冷柜";
      }
      dom.fridgeSlots.appendChild(slot);
    }
    if (engine.fridgeCapacity < Data.MAX_FRIDGE_SLOTS) {
      const expBtn = document.createElement("button");
      expBtn.className = "bk-btn";
      expBtn.style.height = "44px";
      expBtn.textContent = "+扩";
      expBtn.onclick = () => {
        const r = engine.expandFridge();
        if (r.ok) { playSfx("coin"); toast(`冷柜扩容至 ${r.capacity} 格！`); saveAndRefresh(); }
        else toast(`扩容冷柜需 ${r.cost} 金币`);
      };
      dom.fridgeSlots.appendChild(expBtn);
    }

    drawTrashIcon();
    refreshSelectionBar();
  }

  // =========================================================================
  // 开罗深度功能抽屉：1) 装修与18组相性+主题+设备升级  2) 创意研发  3) 7日大赛  4) 全图鉴与二周目
  // =========================================================================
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
    openDrawer("🏡 实景装修 · 18 组开罗相性 · 设备进化", (body) => {
      const tabs = document.createElement("div");
      tabs.className = "bk-tabs";
      [
        ["furniture", "实景家具 (12)"],
        ["synergy", `开罗相性 (${engine.activeSynergies.length}/18)`],
        ["machines", "4 台母体进化设备"],
        ["themes", "3 套实景店铺主题"],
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
                <b>${f.name}</b>
                <div style="font-size:11px;color:#856145">${f.zone}</div>
              </div>
            </div>
            <div style="font-size:11.5px;color:#6c4c34">${f.desc}</div>
            <button class="bk-btn ${owned ? "" : "primary"}">${owned ? "✔ 已摆入实景店铺" : `💰 ${f.cost} 购入摆放`}</button>
          `;
          drawThumb(card.querySelector("canvas"), f.sprite, 52);
          if (!owned) {
            card.querySelector("button").onclick = () => {
              const r = engine.buyFurniture(f.id);
              if (r.ok) {
                playSfx("deliver");
                isoScene.highlightSynTimer = 4.0;
                const synMsg = r.newSyns.length > 0 ? ` 激活相性【${r.newSyns.map(s => s.name).join("、")}】！` : "";
                toast(`已将 ${f.name} 摆入实景店铺！${synMsg}`);
                saveAndRefresh();
                openDecorDrawer("furniture");
              } else {
                playSfx("error");
                toast(`金币不足，需要 ${r.cost} 金币~`);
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
            <b>${active ? "✨ " : "🔒 "}${syn.name}</b>
            <div style="font-size:12px;color:#6d4a30">${syn.desc}</div>
            <div style="font-size:11px;color:${active ? "#317a53" : "#9c7e65"};font-weight:700">${active ? "已激活金色连线加成" : "购齐对应两件家具自动触发"}</div>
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
                <b>${p.name}</b>
                <div style="font-size:11.5px;color:#7a5538">${lvl === 0 ? "未解锁" : `当前 Lv.${lvl}/4（提高高阶直出率）`}</div>
              </div>
            </div>
            <button class="bk-btn ${lvl < 4 ? "primary" : ""}">${lvl >= 4 ? "★ 已进化至满级" : lvl === 0 ? `💰 ${nextCost} 解锁入盘` : `💰 ${nextCost} 进化至 Lv.${lvl + 1}`}</button>
          `;
          drawThumb(card.querySelector("canvas"), p.sprite, 52);
          if (lvl < 4) {
            card.querySelector("button").onclick = () => {
              const r = engine.upgradeOrUnlockProducer(p.id);
              if (r.ok) {
                playSfx("deliver");
                toast(`${p.name} 已升级至 Lv.${r.level}！`);
                saveAndRefresh();
                openDecorDrawer("machines");
              } else {
                playSfx("error");
                toast(`需要 ${r.cost} 金币~`);
              }
            };
          }
          grid.appendChild(card);
        }
      } else if (tab === "themes") {
        for (const th of Data.THEMES) {
          const unlocked = engine.unlockedThemes.has(th.id);
          const cur = engine.theme === th.id;
          const card = document.createElement("div");
          card.className = "bk-card" + (cur ? " active-syn" : unlocked ? " owned" : "");
          card.innerHTML = `
            <img src="assets/bakery/${th.bg}" style="width:100%;height:110px;object-fit:cover;border-radius:8px;border:1px solid #dcc4a3" />
            <b>${th.name}</b>
            <div style="font-size:11.5px;color:#725036">${th.desc}</div>
            <button class="bk-btn ${cur ? "" : "primary"}">${cur ? "✔ 当前使用中" : unlocked ? "切换此主题" : `💰 ${th.cost} 解锁并切换`}</button>
          `;
          if (!cur) {
            card.querySelector("button").onclick = () => {
              const r = engine.selectOrUnlockTheme(th.id);
              if (r.ok) {
                playSfx("deliver");
                toast(`已切换至「${th.name}」实景甜品屋！`);
                saveAndRefresh();
                openDecorDrawer("themes");
              } else {
                playSfx("error");
                toast(`解锁需要 ${r.cost} 金币~`);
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
    openDrawer("🧪 创意甜品研发台（6 种独立辅料 · 三维评分）", (body) => {
      let chosenChain = 0, chosenTier = 5, top1 = "matcha", top2 = "cream";
      const wrap = document.createElement("div");
      wrap.className = "bk-rd-panel";

      const left = document.createElement("div");
      left.innerHTML = `
        <div class="bk-card">
          <div style="display:flex;align-items:center;gap:10px">
            <canvas id="bk-rd-thumb" class="bk-card-thumb"></canvas>
            <div>
              <b>选择 5~8 级甜品基底</b>
              <div style="font-size:11px;color:#7d593e">研发费 💰45 · 高分招牌自动陈列于 C 位橱窗并提升订单售价 +18%</div>
            </div>
          </div>
          <label style="font-size:12px;font-weight:700">基底品类：
            <select id="bk-rd-chain" style="margin-left:6px;padding:4px;border-radius:6px">
              ${Data.CHAINS.map((c, idx) => `<option value="${idx}">${c.name}</option>`).join("")}
            </select>
            <select id="bk-rd-tier" style="margin-left:6px;padding:4px;border-radius:6px">
              <option value="5">Lv.5 进阶甜品</option>
              <option value="6">Lv.6 精致甜品</option>
              <option value="7">Lv.7 明星甜品</option>
              <option value="8">Lv.8 镇店臻品</option>
            </select>
          </label>
          <label style="font-size:12px;font-weight:700">辅料一：
            <select id="bk-rd-t1" style="margin-left:6px;padding:4px;border-radius:6px">
              ${Data.TOPPINGS.map(t => `<option value="${t.id}">${t.name}</option>`).join("")}
            </select>
          </label>
          <label style="font-size:12px;font-weight:700">辅料二：
            <select id="bk-rd-t2" style="margin-left:6px;padding:4px;border-radius:6px">
              ${Data.TOPPINGS.map((t, i) => `<option value="${t.id}" ${i === 1 ? "selected" : ""}>${t.name}</option>`).join("")}
            </select>
          </label>
          <label style="font-size:12px;font-weight:700">招牌命名：
            <input id="bk-rd-name" placeholder="留空自动起名，如：雪顶宇治莓果慕斯" style="width:100%;margin-top:4px;padding:6px 8px;border:1.5px solid #dcc2a2;border-radius:8px" />
          </label>
          <button class="bk-btn primary" id="bk-rd-go" style="justify-content:center;padding:8px">✨ 开始调配打分（💰45）</button>
        </div>
      `;

      const right = document.createElement("div");
      right.innerHTML = `<h4 style="margin:0 0 8px">📖 已研发招牌配方 (${engine.recipes.length})</h4>`;
      const list = document.createElement("div");
      list.style.display = "flex";
      list.style.flexDirection = "column";
      list.style.gap = "8px";
      if (engine.recipes.length === 0) {
        list.innerHTML = `<div class="bk-card" style="color:#8b694f;font-size:12px">还没有招牌配方，选一套基底与 2 种辅料试配，可带去参加 7 日城市甜品大赛夺冠！</div>`;
      } else {
        engine.recipes.forEach((rec, idx) => {
          const isSig = idx === engine.signatureRecipeIdx;
          const card = document.createElement("div");
          card.className = "bk-card" + (isSig ? " active-syn" : "");
          card.innerHTML = `
            <div style="display:flex;justify-content:space-between;align-items:center">
              <b>${isSig ? "👑 " : ""}${rec.name}</b>
              <span style="font-weight:800;color:#c97319">总分 ${rec.total}</span>
            </div>
            <div style="font-size:11px;color:#73523a">口感 ${rec.taste} · 香气 ${rec.aroma} · 颜值 ${rec.visual}</div>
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
        drawThumb(document.getElementById("bk-rd-thumb"), def.key, 52);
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
          toast(`研发成功「${r.recipe.name}」！三维总分 ${r.recipe.total} 分！`);
          saveAndRefresh();
          openRdDrawer();
        } else {
          playSfx("error");
          toast(`研发需要 ${r.cost} 金币~`);
        }
      };
    });
  }

  function openContestDrawer(activeContest) {
    openDrawer("🏆 7 日城市甜品大赛 & 冠军奖杯荣誉墙", (body) => {
      if (activeContest) {
        const box = document.createElement("div");
        box.className = "bk-card active-syn";
        box.style.marginBottom = "12px";
        box.innerHTML = `
          <h4 style="margin:0;color:#9b5310">🎉 正在报名：${activeContest.name}（第 ${activeContest.day} 天开启）</h4>
          <div style="font-size:12px;color:#6d4a30">主题聚焦：<b>${Data.CHAINS[activeContest.focusChain].name}</b> · 夺冠目标分 ${activeContest.targetScore} · 冠军奖金 💰${activeContest.rewardCoins}</div>
          <div style="margin-top:8px;display:flex;gap:8px;align-items:center">
            <button class="bk-btn primary" id="bk-contest-enter">✨ 携带招牌配方登台参赛！</button>
          </div>
          <div id="bk-contest-stage"></div>
        `;
        body.appendChild(box);
        document.getElementById("bk-contest-enter").onclick = () => {
          const r = engine.enterContest(activeContest.id, Math.max(0, engine.signatureRecipeIdx));
          if (!r.ok) return;
          playSfx("deliver");
          const st = document.getElementById("bk-contest-stage");
          const medal = r.trophy.rank === "gold" ? "🥇 金奖夺冠！" : r.trophy.rank === "silver" ? "🥈 银奖殊荣" : "🥉 铜奖鼓励";
          st.innerHTML = `
            <div class="bk-judge-lights">
              <div class="bk-judge-box"><span>莫评委·口感</span><b>${r.trophy.judges[0]}</b></div>
              <div class="bk-judge-box"><span>橘子酱·颜值</span><b>${r.trophy.judges[1]}</b></div>
              <div class="bk-judge-box"><span>糖果奶奶·氛围</span><b>${r.trophy.judges[2]}</b></div>
            </div>
            <div style="text-align:center;font-weight:800;color:#b25d12;font-size:15px">
              ${medal} 总分 ${r.trophy.score} 分 · 获得【${r.trophy.trophyName}】+ 💰${r.coinAward} + ★口碑 ${r.repAward}
            </div>
          `;
          document.getElementById("bk-contest-enter").remove();
          saveAndRefresh();
        };
      } else {
        const nextC = Data.CONTESTS.find(c => !engine.contestDoneDays.has(c.id));
        const info = document.createElement("div");
        info.className = "bk-card";
        info.style.marginBottom = "12px";
        info.innerHTML = nextC
          ? `<b>下一场赛事：${nextC.name}</b><div style="font-size:12px;color:#78553b">将在第 ${nextC.day} 营业日开启（当前第 ${engine.day} 天）。先多激活相性家具并研发高分招牌准备夺冠吧！</div>`
          : `<b>👑 全部 6 场城市甜品大赛已通关！</b>`;
        body.appendChild(info);
      }

      const wallTitle = document.createElement("h4");
      wallTitle.style.margin = "8px 0";
      wallTitle.textContent = `🏅 冠军奖杯荣誉墙 (${engine.trophies.length}/6)`;
      body.appendChild(wallTitle);

      const grid = document.createElement("div");
      grid.className = "bk-grid";
      for (const c of Data.CONTESTS) {
        const tr = engine.trophies.find(t => t.contestId === c.id);
        const card = document.createElement("div");
        card.className = "bk-card" + (tr ? " active-syn" : "");
        card.innerHTML = tr
          ? `<b>🏆 ${tr.trophyName}</b><div style="font-size:12px;color:#7b5233">${tr.contestName} · ${tr.score} 分</div><div style="font-size:11px;color:#9a7254">参赛招牌：${tr.recipeName}（第 ${tr.day} 天）</div>`
          : `<b style="color:#a48871">🔒 ${c.trophyName}</b><div style="font-size:11.5px;color:#9d836e">${c.name}（第 ${c.day} 天解锁）</div>`;
        grid.appendChild(card);
      }
      body.appendChild(grid);
    });
  }

  function openAlbumDrawer(tab = "items") {
    openDrawer("📚 全图鉴 · 常客 5 级故事册 · 二周目传承", (body) => {
      const tabs = document.createElement("div");
      tabs.className = "bk-tabs";
      [
        ["items", `32 美食图鉴 (${engine.discoveredItems.size}/32)`],
        ["customers", "15 常客与贵宾故事"],
        ["ngplus", "30 天评星与二周目"],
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
                  <b>${seen ? it.name : "？？？"}</b>
                  <div style="font-size:11px;color:#826045">${ch.name} · Lv.${it.tier} · 基准 💰${it.price}</div>
                </div>
              </div>
            `;
            drawThumb(card.querySelector("canvas"), it.key, 52);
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
                <b>${cust.role === "vip" ? "★ " : ""}${cust.name}</b>
                <div style="font-size:11px;color:#b45c76;font-weight:700">好感 Lv.${lv}/5（${fav}/500）</div>
              </div>
            </div>
            <div style="font-size:11.5px;color:#6c4c34">${cust.stories[lv - 1]}</div>
          `;
          drawCharAvatar(card.querySelector("canvas"), cust.id);
          grid.appendChild(card);
        }
        body.appendChild(grid);
      } else {
        const rev = engine.computeStarReview();
        const box = document.createElement("div");
        box.className = "bk-card active-syn";
        box.innerHTML = `
          <h4 style="margin:0">🌟 当前店铺综合评星：${"★".repeat(rev.stars)}${"☆".repeat(5 - rev.stars)} · ${rev.title}</h4>
          <p style="font-size:12.5px;color:#69472e">
            累计营业 <b>${engine.day}</b> 天 · 累计交单 <b>${engine.totalDelivered}</b> 单 · 已开周目：<b>第 ${engine.ngPlusCount + 1} 周目</b><br/>
            30 天主线评星后既可无限惬意经营，也可开启<b>开罗式二周目继承</b>（保留全美食图鉴、招牌配方、已解锁主题与大赛奖杯，起步即赠 💰260 与好感基础，极速冲五星！）。
          </p>
          <div style="display:flex;gap:10px;flex-wrap:wrap">
            <button class="bk-btn mint" id="bk-endless-go">继续惬意无尽经营</button>
            <button class="bk-btn pink" id="bk-ngplus-go">✨ 开启开罗式二周目继承</button>
          </div>
        `;
        body.appendChild(box);
        document.getElementById("bk-endless-go").onclick = () => {
          engine.endlessMode = true;
          closeDrawer();
          toast("已开启惬意无尽经营模式！");
        };
        document.getElementById("bk-ngplus-go").onclick = () => {
          engine.resetNewGame(true);
          saveAndRefresh();
          closeDrawer();
          toast(`✨ 第 ${engine.ngPlusCount + 1} 周目启程！已继承全部图鉴、招牌与主题！`);
        };
      }
    });
  }

  function openDay30ReviewDrawer() {
    openAlbumDrawer("ngplus");
  }

  return { init, start, stop };
})();
