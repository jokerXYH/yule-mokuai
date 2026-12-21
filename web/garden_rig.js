// 《植灵庭院 · 奇植合演》v3.0 核心骨骼渲染器：
// 1) PvZ 2/3 级「亮晶晶黑豆萌眼」& 僵尸「暖米色半垂困倦大小眼」（彻底告别惊悚白眼圈！）
// 2) 真·丧尸蹒跚拖步运动学（垮步前扑 -> 踩地顿足 -> 僵腿擦地拖回 -> 弓背歪头 + 垂腕前伸双臂，绝不小鸡碎步！）
// 3) 四大流派迥异动效（悬灯钟摆摇晃、倒垂水晶摇铃、双叉蓄电火花、龙首蓄气喷焰、磁轨后坐力）
window.GardenRig = (() => {
  const Data = window.GardenData;

  class GardenAtlas {
    constructor(basePath = "assets/garden/") {
      this.basePath = basePath;
      this.manifest = null;
      this.sheet = null;
      this.lawn = null;
      this.ready = false;
      this._whiteCanvas = document.createElement("canvas");
      this._whiteCanvas.width = 160;
      this._whiteCanvas.height = 160;
      this._whiteCtx = this._whiteCanvas.getContext("2d");
      this._tintCanvas = document.createElement("canvas");
      this._tintCanvas.width = 160;
      this._tintCanvas.height = 160;
      this._tintCtx = this._tintCanvas.getContext("2d");
    }

    async load() {
      if (this.ready) return true;
      const resp = await fetch(this.basePath + "garden_atlas.json?v=3.0");
      this.manifest = await resp.json();
      const [sheet, lawn] = await Promise.all([
        this._loadImg(this.basePath + this.manifest.atlas + "?v=3.0"),
        this._loadImg(this.basePath + "garden_lawn.png?v=3.0"),
      ]);
      this.sheet = sheet;
      this.lawn = lawn;
      this.ready = true;
      return true;
    }

    _loadImg(src) {
      return new Promise((resolve) => {
        const im = new Image();
        im.onload = () => resolve(im);
        im.onerror = () => resolve(null);
        im.src = src;
      });
    }

    frame(name) {
      return this.manifest?.frames?.[name] || null;
    }

    drawPart(ctx, name, x, y, opts = {}) {
      const f = this.frame(name);
      if (!f || !this.sheet) return;
      const sx = opts.scaleX ?? opts.scale ?? 1;
      const sy = opts.scaleY ?? opts.scale ?? 1;
      const rot = opts.rot ?? 0;
      const alpha = opts.alpha ?? 1;
      const flash = opts.flash ?? 0;
      const frost = opts.frost ?? 0;
      const w = f.w, h = f.h;
      const ox = -w * f.px, oy = -h * f.py;

      ctx.save();
      if (alpha < 0.999) ctx.globalAlpha *= alpha;
      ctx.translate(x, y);
      if (rot !== 0) ctx.rotate(rot);
      if (sx !== 1 || sy !== 1) ctx.scale(sx, sy);

      ctx.drawImage(this.sheet, f.x, f.y, w, h, ox, oy, w, h);

      if (frost > 0.04) {
        const tc = this._tintCtx;
        tc.clearRect(0, 0, w, h);
        tc.globalCompositeOperation = "source-over";
        tc.drawImage(this.sheet, f.x, f.y, w, h, 0, 0, w, h);
        tc.globalCompositeOperation = "source-atop";
        tc.fillStyle = `rgba(98, 206, 255, ${(frost * 0.44).toFixed(3)})`;
        tc.fillRect(0, 0, w, h);
        tc.globalCompositeOperation = "source-over";
        ctx.drawImage(this._tintCanvas, 0, 0, w, h, ox, oy, w, h);
      }

      if (flash > 0.04) {
        const wc = this._whiteCtx;
        wc.clearRect(0, 0, w, h);
        wc.globalCompositeOperation = "source-over";
        wc.drawImage(this.sheet, f.x, f.y, w, h, 0, 0, w, h);
        wc.globalCompositeOperation = "source-atop";
        wc.fillStyle = `rgba(255, 252, 238, ${(flash * 0.78).toFixed(3)})`;
        wc.fillRect(0, 0, w, h);
        wc.globalCompositeOperation = "source-over";
        ctx.drawImage(this._whiteCanvas, 0, 0, w, h, ox, oy, w, h);
      }

      ctx.restore();
    }
  }

  // =========================================================================
  // 2. PvZ 2/3 经典眼部美学绘制（亮晶晶黑豆萌眼 + 柔白大瞳眼 + 丧尸困倦大小眼）
  // =========================================================================
  function getBlink(time, phase) {
    const period = 3.5 + (phase % 1.6);
    const cyc = (time + phase * 1.9) % period;
    return cyc < 0.14 ? Math.sin((cyc / 0.14) * Math.PI) : 0;
  }

  /**
   * 经典 PvZ 1/2/3 植物「亮晶晶黑豆萌眼」：
   * 纯黑/深焦糖竖椭圆 + 左上大亮白高光 + 右下微亮小点 + 底部柔反光，无丑白眼圈！
   */
  function drawCuteBeanEye(ctx, x, y, rx, ry, opts = {}) {
    const blink = opts.blink ?? 0;
    const lookX = (opts.lookX ?? 0) * 1.4;
    const lookY = (opts.lookY ?? 0) * 1.0;
    const mood = opts.mood ?? "normal"; // normal | happy | fierce | worried
    const color = opts.color ?? "#181512";
    const glowRim = opts.glowRim ?? null; // e.g., cyan rim for frost/tech plants

    ctx.save();
    ctx.translate(x + lookX, y + lookY);

    if (mood === "happy") {
      ctx.strokeStyle = color;
      ctx.lineWidth = Math.max(2.0, rx * 0.42);
      ctx.lineCap = "round";
      ctx.beginPath();
      ctx.arc(0, ry * 0.22, rx * 1.05, Math.PI * 1.12, Math.PI * 1.88);
      ctx.stroke();
      ctx.restore();
      return;
    }

    if (blink > 0.80) {
      ctx.strokeStyle = color;
      ctx.lineWidth = Math.max(1.8, rx * 0.36);
      ctx.lineCap = "round";
      ctx.beginPath();
      ctx.moveTo(-rx * 1.05, 0.5);
      ctx.quadraticCurveTo(0, ry * 0.38, rx * 1.05, 0.5);
      ctx.stroke();
      ctx.restore();
      return;
    }

    const openY = Math.max(0.22, 1 - blink * 0.86);
    ctx.save();
    ctx.scale(1, openY);

    // Optional soft luminous rim for magical/electric plants
    if (glowRim) {
      ctx.fillStyle = glowRim;
      ctx.beginPath();
      ctx.ellipse(0, 0, rx + 1.3, ry + 1.3, 0, 0, Math.PI * 2);
      ctx.fill();
    }

    // Glossy onyx-bean vertical oval eye!
    ctx.fillStyle = color;
    ctx.beginPath();
    ctx.ellipse(0, 0, rx, ry, 0, 0, Math.PI * 2);
    ctx.fill();

    // Soft warm lower-rim reflection crescent inside eye (PvZ 3 vinyl toy sheen!)
    ctx.fillStyle = opts.bottomTint || "rgba(130, 180, 140, 0.32)";
    ctx.beginPath();
    ctx.ellipse(0, ry * 0.48, rx * 0.58, ry * 0.26, 0, 0, Math.PI * 2);
    ctx.fill();

    // Iconic PvZ big bright upper-left catchlight + tiny lower-right sparkle!
    ctx.fillStyle = "#ffffff";
    ctx.beginPath();
    ctx.ellipse(-rx * 0.24 + lookX * 0.2, -ry * 0.30 + lookY * 0.15, rx * 0.38, ry * 0.34, -0.25, 0, Math.PI * 2);
    ctx.fill();
    ctx.fillStyle = "rgba(255, 255, 255, 0.78)";
    ctx.beginPath();
    ctx.arc(rx * 0.30, ry * 0.26, Math.max(0.85, rx * 0.18), 0, Math.PI * 2);
    ctx.fill();

    ctx.restore();

    // Expressive cute eyebrow only when fierce or worried
    if (mood === "fierce") {
      const dir = opts.browDir ?? 1;
      ctx.strokeStyle = color;
      ctx.lineWidth = 2.4;
      ctx.lineCap = "round";
      ctx.beginPath();
      ctx.moveTo(-rx * 1.2, -ry * (dir > 0 ? 1.05 : 0.58));
      ctx.lineTo(rx * 1.2, -ry * (dir > 0 ? 0.58 : 1.05));
      ctx.stroke();
    } else if (mood === "worried") {
      const dir = opts.browDir ?? 1;
      ctx.strokeStyle = color;
      ctx.lineWidth = 2.0;
      ctx.lineCap = "round";
      ctx.beginPath();
      ctx.moveTo(-rx * 1.1, -ry * (dir > 0 ? 0.72 : 1.22));
      ctx.lineTo(rx * 1.1, -ry * (dir > 0 ? 1.22 : 0.72));
      ctx.stroke();
    }
    ctx.restore();
  }

  /**
   * 憨厚石灵/巨龙专用「大瞳仁柔白眼」（瞳孔占 74% 绝不露惊悚大眼白！）
   */
  function drawBigPupilEye(ctx, x, y, rx, ry, opts = {}) {
    const blink = opts.blink ?? 0;
    const lookX = opts.lookX ?? 0;
    const lookY = opts.lookY ?? 0;
    const mood = opts.mood ?? "normal";
    const iris = opts.iris ?? "#201a16";

    ctx.save();
    ctx.translate(x, y);
    if (blink > 0.80) {
      ctx.strokeStyle = "#201a16";
      ctx.lineWidth = 2.2;
      ctx.lineCap = "round";
      ctx.beginPath();
      ctx.moveTo(-rx, 1); ctx.quadraticCurveTo(0, ry * 0.4, rx, 1); ctx.stroke();
      ctx.restore();
      return;
    }

    ctx.scale(1, Math.max(0.2, 1 - blink * 0.85));
    // Soft warm cream sclera (thin, gentle rim — never harsh thick black!)
    ctx.fillStyle = "#fbf6ea";
    ctx.strokeStyle = "rgba(42, 34, 28, 0.65)";
    ctx.lineWidth = 1.2;
    ctx.beginPath(); ctx.ellipse(0, 0, rx, ry, 0, 0, Math.PI * 2); ctx.fill(); ctx.stroke();

    ctx.save();
    ctx.beginPath(); ctx.ellipse(0, 0, rx - 0.5, ry - 0.5, 0, 0, Math.PI * 2); ctx.clip();
    // Large lovable pupil filling ~74% of the eye!
    const px = lookX * rx * 0.26;
    const py = lookY * ry * 0.22;
    ctx.fillStyle = iris;
    ctx.beginPath(); ctx.ellipse(px, py, rx * 0.72, ry * 0.76, 0, 0, Math.PI * 2); ctx.fill();
    ctx.fillStyle = "#ffffff";
    ctx.beginPath(); ctx.arc(px - rx * 0.24, py - ry * 0.28, rx * 0.28, 0, Math.PI * 2); ctx.fill();
    ctx.fillStyle = "rgba(255,255,255,0.72)";
    ctx.beginPath(); ctx.arc(px + rx * 0.24, py + ry * 0.24, rx * 0.14, 0, Math.PI * 2); ctx.fill();
    ctx.restore();

    if (mood === "fierce") {
      const dir = opts.browDir ?? 1;
      ctx.strokeStyle = opts.browCol || "#281410";
      ctx.lineWidth = 2.6; ctx.lineCap = "round";
      ctx.beginPath();
      ctx.moveTo(-rx * 1.15, -ry * (dir > 0 ? 1.15 : 0.55));
      ctx.lineTo(rx * 1.15, -ry * (dir > 0 ? 0.55 : 1.15));
      ctx.stroke();
    } else if (mood === "worried") {
      const dir = opts.browDir ?? 1;
      ctx.strokeStyle = "#281e18";
      ctx.lineWidth = 2.1; ctx.lineCap = "round";
      ctx.beginPath();
      ctx.moveTo(-rx * 1.0, -ry * (dir > 0 ? 0.72 : 1.25));
      ctx.lineTo(rx * 1.0, -ry * (dir > 0 ? 1.25 : 0.72));
      ctx.stroke();
    }
    ctx.restore();
  }

  /**
   * PvZ 2/3 经典滑稽丧尸眼：暖米黄眼白 + 绿头皮自然半耷拉上眼皮 + 不对称大小眼 + 微偏下小黑瞳！
   */
  function drawZombieEye(ctx, x, y, r, opts = {}) {
    const mood = opts.mood ?? "shamble"; // shamble | eat | enraged
    const lidCol = opts.lidCol ?? "#788d68";
    const lookX = opts.lookX ?? -0.25;
    const lookY = opts.lookY ?? 0.22;

    ctx.save();
    ctx.translate(x, y);

    // Warm yellowish sclera with subtle dark crease (not harsh thick outline)
    ctx.fillStyle = mood === "enraged" ? "#ffd6cc" : "#f4ecc8";
    ctx.strokeStyle = "rgba(44, 50, 36, 0.75)";
    ctx.lineWidth = 1.1;
    ctx.beginPath(); ctx.arc(0, 0, r, 0, Math.PI * 2); ctx.fill(); ctx.stroke();

    ctx.save();
    ctx.beginPath(); ctx.arc(0, 0, r - 0.5, 0, Math.PI * 2); ctx.clip();

    // Tiny bloodshot veins when enraged!
    if (mood === "enraged") {
      ctx.strokeStyle = "rgba(204, 34, 28, 0.75)";
      ctx.lineWidth = 1.0;
      ctx.beginPath();
      ctx.moveTo(-r, -r * 0.2); ctx.lineTo(-r * 0.35, 0);
      ctx.moveTo(r, r * 0.1); ctx.lineTo(r * 0.35, -r * 0.15);
      ctx.stroke();
    }

    // Small goofy off-center zombie pupil (tiny pinprick when enraged!)
    const pr = r * (mood === "enraged" ? 0.28 : 0.34);
    const px = lookX * (r - pr) * 0.55;
    const py = lookY * (r - pr) * 0.55;
    ctx.fillStyle = mood === "enraged" ? "#8c100e" : "#181814";
    ctx.beginPath(); ctx.arc(px, py, pr, 0, Math.PI * 2); ctx.fill();
    ctx.fillStyle = "rgba(255,255,255,0.85)";
    ctx.beginPath(); ctx.arc(px - pr * 0.3, py - pr * 0.35, Math.max(0.7, pr * 0.32), 0, Math.PI * 2); ctx.fill();

    // Signature heavy drooping green zombie upper eyelid (gives authentic undead slouch!)
    if (mood === "shamble") {
      ctx.fillStyle = lidCol;
      ctx.beginPath();
      ctx.moveTo(-r - 2, -r - 2);
      ctx.lineTo(r + 2, -r - 2);
      ctx.lineTo(r + 2, -r * 0.08);
      ctx.quadraticCurveTo(0, -r * 0.25, -r - 2, -r * 0.28);
      ctx.closePath();
      ctx.fill();
      ctx.strokeStyle = "rgba(38, 46, 32, 0.8)";
      ctx.lineWidth = 1.2;
      ctx.beginPath();
      ctx.moveTo(-r, -r * 0.25);
      ctx.quadraticCurveTo(0, -r * 0.22, r, -r * 0.08);
      ctx.stroke();
    } else if (mood === "enraged") {
      // Slanted furious brow shadow
      const dir = opts.browDir ?? 1;
      ctx.fillStyle = lidCol;
      ctx.beginPath();
      ctx.moveTo(-r - 2, -r - 2); ctx.lineTo(r + 2, -r - 2);
      ctx.lineTo(r + 2, dir > 0 ? -r * 0.05 : -r * 0.55);
      ctx.lineTo(-r - 2, dir > 0 ? -r * 0.55 : -r * 0.05);
      ctx.closePath();
      ctx.fill();
    }
    ctx.restore();
    ctx.restore();
  }

  // =========================================================================
  // 3. 真·丧尸蹒跚拖步运动学（垮步前扑 -> 重踩顿足 -> 僵腿擦地拖回 -> 歪头垂臂）
  // =========================================================================
  /**
   * 将连续相位 phase 映射到非均匀丧尸步态进度 u ∈ [0, 1)：
   * - u ∈ [0.00, 0.42]：垮步前扑阶段（推进最快，前腿弯膝跨出）
   * - u ∈ [0.42, 0.60]：重踩顿足阶段（身体惯性前顿，速度骤降）
   * - u ∈ [0.60, 1.00]：僵腿擦地拖步阶段（几乎原地停顿，后腿直膝生生拖过来）
   */
  function shambleCycle(wp) {
    const u = ((wp / (Math.PI * 2)) % 1 + 1) % 1;
    return u;
  }

  function gaitVelocityFactor(z) {
    const def = Data.ZOMBIES[z.type];
    const g = (z.enraged && def.enragedGait) ? def.enragedGait : def.gait;
    const u = shambleCycle(z.walkPhase);

    if (g.mode === "sprint") {
      // Enraged newspaper sprint: fast aggressive pumping strides
      return 0.85 + 0.45 * Math.abs(Math.sin(u * Math.PI * 2));
    }
    if (g.mode === "march") {
      // Clockwork heavy mechanical stomp: heavy step-pause-step-pause!
      const s = Math.pow(Math.abs(Math.sin(u * Math.PI * 2)), 1.5);
      return 0.35 + 1.15 * s;
    }

    // Authentic Zombie Shamble & Drag!
    if (u < 0.42) {
      // Lurching forward lunge with lead leg
      const t = u / 0.42;
      return 0.45 + Math.sin(t * Math.PI) * 1.65;
    }
    if (u < 0.62) {
      // Heavy foot plant & momentum stall!
      return 0.18;
    }
    // Dragging dead back leg across the grass (barely moves forward!)
    const t = (u - 0.62) / 0.38;
    return 0.14 + Math.sin(t * Math.PI) * 0.42;
  }

  // =========================================================================
  // 4. 多流派迥异植灵骨骼渲染（12 种独立剪影 + 亮晶晶黑豆萌眼）
  // =========================================================================
  function drawPlantRig(ctx, atlas, p, time) {
    const x = p.x, y = p.y;
    const t = time + p.phase;
    const def = Data.PLANTS[p.type];
    const hitWobble = p.hitTimer > 0 ? Math.sin(p.hitTimer * 52) * p.hitTimer * 0.45 : 0;
    const flash = Math.min(1, p.hitTimer * 5.2);
    const popS = p.spawnScale ?? 1;
    const blink = getBlink(time, p.phase);
    const lookX = p.lookX ?? 0.35;
    const lookY = p.lookY ?? 0;
    const alert = !!p.alertTarget;

    // Grounded contact shadow
    ctx.save();
    ctx.fillStyle = "rgba(22, 40, 14, 0.30)";
    ctx.beginPath();
    ctx.ellipse(x, y + 3, 28 * popS, 10 * popS, 0, 0, Math.PI * 2);
    ctx.fill();
    ctx.restore();

    ctx.save();
    ctx.translate(x, y);
    ctx.scale(popS, popS);

    if (def.hybrid) {
      const pulse = 0.55 + 0.45 * Math.sin(t * 3.6);
      ctx.save();
      ctx.strokeStyle = def.badgeColor;
      ctx.globalAlpha = 0.45 + pulse * 0.30;
      ctx.lineWidth = 2.6;
      ctx.beginPath();
      ctx.ellipse(0, 2, 33 + pulse * 3, 12 + pulse * 1.4, 0, 0, Math.PI * 2);
      ctx.stroke();
      ctx.restore();
    }

    // --- A. 【古风】司晨灯笼莲 & 【古风×魔法】月华甘露莲（弯枝悬灯钟摆摇曳！）---
    if (p.type === "sunflower" || p.type === "hybrid_icesun") {
      const isIce = p.type === "hybrid_icesun";
      const branchSway = Math.sin(t * def.swayFreq) * 0.08 + hitWobble * 0.3;
      const podSwing = Math.sin(t * def.swayFreq - 0.85) * 0.16; // genuine pendulum lag!
      const charge = p.sunGlow || 0;
      const pop = p.sunPop || 0;

      atlas.drawPart(ctx, isIce ? "p_icelot_branch" : "p_lantern_branch", 0, 4, {
        scale: 0.78, rot: branchSway, flash,
      });

      const hookX = 11 + Math.sin(branchSway) * 52;
      const hookY = -56 - pop * 4;
      if (charge > 0.05) {
        ctx.save();
        const gr = 42 + charge * 18;
        const grad = ctx.createRadialGradient(hookX, hookY + 22, 6, hookX, hookY + 22, gr);
        grad.addColorStop(0, isIce ? `rgba(148, 236, 255, ${charge * 0.70})` : `rgba(255, 226, 98, ${charge * 0.78})`);
        grad.addColorStop(1, "rgba(255, 226, 98, 0)");
        ctx.fillStyle = grad;
        ctx.beginPath(); ctx.arc(hookX, hookY + 22, gr, 0, Math.PI * 2); ctx.fill();
        ctx.restore();
      }

      ctx.save();
      ctx.translate(hookX, hookY);
      ctx.rotate(podSwing);
      const pKey = isIce
        ? (charge > 0.45 ? "p_icelot_pod_glow" : "p_icelot_pod")
        : (charge > 0.45 ? "p_lantern_pod_glow" : "p_lantern_pod");
      const ps = 0.76 * (1 + charge * 0.08 + pop * 0.14);
      atlas.drawPart(ctx, pKey, 0, 0, { scaleX: ps, scaleY: ps * (1 + pop * 0.08), flash: Math.max(flash, charge * 0.2) });

      // Adorable glossy onyx bean eyes painted on lantern face!
      const happy = charge > 0.45 || pop > 0.15;
      const mood = happy ? "happy" : (p.hitTimer > 0.04 ? "worried" : "normal");
      drawCuteBeanEye(ctx, -6.2, 22, 3.6, 4.6, { blink, lookX, lookY, mood, color: isIce ? "#12344e" : "#24140a", bottomTint: isIce ? "rgba(180,240,255,0.45)" : "rgba(255,210,120,0.4)" });
      drawCuteBeanEye(ctx, 6.2, 22, 3.6, 4.6, { blink, lookX, lookY, mood, color: isIce ? "#12344e" : "#24140a", bottomTint: isIce ? "rgba(180,240,255,0.45)" : "rgba(255,210,120,0.4)" });
      ctx.strokeStyle = isIce ? "#12344e" : "#3a1e0c";
      ctx.lineWidth = 1.9; ctx.lineCap = "round";
      ctx.beginPath();
      if (happy) ctx.arc(0, 27.5, 4.8, 0.1, Math.PI - 0.1);
      else ctx.arc(0, 27, 4.0, 0.18, Math.PI - 0.18);
      ctx.stroke();
      ctx.restore();
      ctx.restore();
      return;
    }

    // --- B. 【魔法】霜铃水母兰（倒垂发光水晶风铃，开火摇铃甩冰星！）---
    if (p.type === "snowpea") {
      const charge = p.fireCharge || 0;
      const kick = p.fireKick || 0;
      const stemSway = Math.sin(t * def.swayFreq) * 0.08 - charge * 0.12 + kick * 0.16 + hitWobble * 0.3;
      const bellSwing = Math.sin(t * def.swayFreq - 0.7) * 0.14 - charge * 0.25 + kick * 0.45;

      atlas.drawPart(ctx, "p_frostbell_stem", 0, 4, { scale: 0.78, rot: stemSway, flash });
      const hx = 10 + Math.sin(stemSway) * 52;
      const hy = -58;
      ctx.save();
      ctx.translate(hx, hy);
      ctx.rotate(bellSwing);
      atlas.drawPart(ctx, "p_frostbell_crown", 0, 0, {
        scaleX: 0.78 * (1 + charge * 0.12 + kick * 0.14),
        scaleY: 0.78 * (1 - charge * 0.10 + kick * 0.12),
        flash,
      });
      // Sparkling frosty onyx bean eyes on translucent bellflower!
      drawCuteBeanEye(ctx, -3, 21, 3.6, 4.8, { blink, lookX, lookY, mood: alert && charge > 0.2 ? "fierce" : "normal", color: "#0e2b48", glowRim: "rgba(180,242,255,0.5)", bottomTint: "rgba(150,234,255,0.48)", browDir: 1 });
      drawCuteBeanEye(ctx, 8.5, 21, 3.8, 5.0, { blink, lookX, lookY, mood: alert && charge > 0.2 ? "fierce" : "normal", color: "#0e2b48", glowRim: "rgba(180,242,255,0.5)", bottomTint: "rgba(150,234,255,0.48)", browDir: -1 });
      ctx.restore();
      ctx.restore();
      return;
    }

    // --- C. 【科技】青铜电弧苇 & 【魔法×科技】极光雷霜塔（蓄电叉尖噼啪火花！）---
    if (p.type === "repeater" || p.type === "hybrid_frostrep") {
      const isAurora = p.type === "hybrid_frostrep";
      const charge = p.fireCharge || 0;
      const kick = p.fireKick || 0;
      const sway = Math.sin(t * def.swayFreq) * 0.06 + hitWobble * 0.35;
      const sx = 0.80 * (1 + charge * 0.10 - kick * 0.08);
      const sy = 0.80 * (1 - charge * 0.08 + kick * 0.12);

      atlas.drawPart(ctx, isAurora ? "p_aurora_spire" : "p_tesla_reed", 0, 5, {
        scaleX: sx, scaleY: sy, rot: sway, flash: Math.max(flash, kick * 0.35),
      });

      // Crackling electric arc dancing between prongs / around apex orb!
      if (charge > 0.15 || kick > 0.1 || Math.random() < 0.25) {
        ctx.save();
        ctx.rotate(sway);
        ctx.strokeStyle = isAurora ? "#b4f4ff" : "#7cf6ff";
        ctx.lineWidth = 1.8 + charge * 2.0 + kick * 2.2;
        ctx.beginPath();
        if (isAurora) {
          ctx.arc(0, -60, 14 + charge * 6, time * 8, time * 8 + 2.4);
        } else {
          ctx.moveTo(-16, -61);
          ctx.lineTo(-4 + (Math.random() - 0.5) * 8, -64 + (Math.random() - 0.5) * 10);
          ctx.lineTo(6 + (Math.random() - 0.5) * 8, -58 + (Math.random() - 0.5) * 10);
          ctx.lineTo(16, -61);
        }
        ctx.stroke();
        ctx.restore();
      }

      // Expressive glossy bean eyes on reed/spire body!
      ctx.save();
      ctx.rotate(sway);
      const ey = isAurora ? -35 : -30;
      const mood = (charge > 0.25 || kick > 0.15) ? "fierce" : "normal";
      drawCuteBeanEye(ctx, -5.5, ey, 3.6, 4.8, { blink, lookX, lookY, mood, color: "#0c222a", glowRim: "rgba(128,242,255,0.55)", bottomTint: "rgba(110,236,255,0.45)", browDir: 1 });
      drawCuteBeanEye(ctx, 6.5, ey, 3.8, 5.0, { blink, lookX, lookY, mood, color: "#0c222a", glowRim: "rgba(128,242,255,0.55)", bottomTint: "rgba(110,236,255,0.45)", browDir: -1 });
      ctx.restore();
      ctx.restore();
      return;
    }

    // --- D. 【自然×科技】星轨电磁弩（藤蔓黄铜双磁轨炮！）---
    if (p.type === "hybrid_magpulse") {
      const charge = p.fireCharge || 0;
      const kick = p.fireKick || 0;
      const stemSway = Math.sin(t * def.swayFreq) * 0.07 - charge * 0.10 - kick * 0.22 + hitWobble * 0.3;
      atlas.drawPart(ctx, "p_base_mag", 0, 2, { scale: 0.74, flash });
      atlas.drawPart(ctx, "p_stem_green", 0, -2, { scale: 0.74, rot: stemSway, flash });

      const hx = Math.sin(stemSway) * 32 - kick * 10;
      const hy = -42 + Math.sin(t * def.swayFreq * 2) * 1.8;
      ctx.save();
      ctx.translate(hx, hy);
      ctx.rotate(-kick * 0.16);
      atlas.drawPart(ctx, "p_railgun_head", 0, 0, {
        scaleX: 0.76 * (1 - kick * 0.10), scaleY: 0.76 * (1 + kick * 0.12), flash,
      });
      // Plasma charge glow between brass rails
      if (charge > 0.1 || kick > 0.1) {
        ctx.fillStyle = `rgba(176, 134, 255, ${(0.4 + charge * 0.5).toFixed(2)})`;
        ctx.beginPath(); ctx.arc(28, -11, 5 + charge * 6, 0, Math.PI * 2); ctx.fill();
      }
      drawCuteBeanEye(ctx, 2, -16, 4.4, 5.6, { blink, lookX, lookY, mood: alert ? "fierce" : "normal", color: "#1c0e32", glowRim: "rgba(210,170,255,0.55)", bottomTint: "rgba(180,140,255,0.5)", browDir: 1 });
      ctx.restore();
      ctx.restore();
      return;
    }

    // --- E. 护盾 & 龙息家族（青苔镇岳石 / 赤炎龙首壁 / 重甲棘刺堡）---
    if (p.type === "wallnut" || p.type === "hybrid_lavawall" || p.type === "hybrid_thornwall") {
      const ratio = p.hp / p.maxHp;
      const stage = ratio > 0.66 ? 0 : (ratio > 0.33 ? 1 : 2);
      const breath = Math.sin(t * def.swayFreq);
      const wobbleSquash = p.hitTimer > 0 ? Math.sin(p.hitTimer * 44) * p.hitTimer * 0.36 : 0;
      const charge = p.fireCharge || 0;
      const kick = p.fireKick || 0;
      const sx = (1.0 - breath * 0.024 + wobbleSquash + kick * 0.10 - charge * 0.08) * 0.86;
      const sy = (1.0 + breath * 0.028 - wobbleSquash - kick * 0.06 + charge * 0.08) * 0.86;
      const tilt = Math.sin(t * def.swayFreq * 0.7) * 0.03 + hitWobble * 0.4 - charge * 0.12 + kick * 0.10;
      const mode = p.type === "hybrid_lavawall" ? "dragon" : (p.type === "hybrid_thornwall" ? "thorn" : "moss");
      atlas.drawPart(ctx, `p_${mode}_${stage}`, 0, 4, { scaleX: sx, scaleY: sy, rot: tilt, flash });

      ctx.save();
      ctx.rotate(tilt);
      ctx.scale(sx / 0.86, sy / 0.86);
      const jitter = p.hitTimer > 0.04 ? Math.sin(time * 70) * 1.4 : 0;
      if (mode === "dragon") {
        // Fierce glowing amber dragon side-eye!
        drawBigPupilEye(ctx, 5 + jitter, -44, 6.2, 6.6, {
          blink, lookX: Math.max(0.3, lookX), lookY, mood: "fierce",
          iris: "#320a06", browCol: "#ffe070", browDir: 1,
        });
      } else {
        const mood = (p.hitTimer > 0.04 || stage === 2) ? "worried" : "normal";
        drawBigPupilEye(ctx, -9 + jitter, -36, 5.6, 6.4, { blink, lookX, lookY, mood, iris: "#1a241e", browDir: 1 });
        drawBigPupilEye(ctx, 9 + jitter, -36, 5.6, 6.4, { blink, lookX, lookY, mood, iris: "#1a241e", browDir: -1 });
        ctx.strokeStyle = "#241c16";
        ctx.lineWidth = 2.1; ctx.lineCap = "round";
        ctx.beginPath();
        if (stage === 2 || p.hitTimer > 0.05) ctx.arc(0, -18, 5.8, Math.PI * 1.15, Math.PI * 1.85);
        else if (stage === 1) { ctx.moveTo(-5, -22); ctx.lineTo(5, -23); }
        else ctx.arc(0, -24, 5.5, Math.PI * 0.14, Math.PI * 0.86);
        ctx.stroke();
      }
      ctx.restore();
      ctx.restore();
      return;
    }

    // --- F. 【古风】星爆红莲炮（层叠绯红莲苞急速蓄气引爆！）---
    if (p.type === "cherry") {
      const prog = Math.min(1, p.fuseProgress || 0);
      const swell = 1.0 + prog * prog * 0.56;
      const shakeX = Math.sin(time * 75) * prog * 4.5;
      const shakeY = Math.cos(time * 68) * prog * 3.0;
      const rot = Math.sin(time * 55) * 0.14 * prog;
      atlas.drawPart(ctx, "p_lotus_bomb", shakeX, 4 + shakeY, {
        scaleX: swell * 0.88, scaleY: swell * 0.88, rot,
        flash: prog > 0.72 ? (prog - 0.72) * 3.2 : 0,
      });
      ctx.save();
      ctx.translate(shakeX, -28 + shakeY);
      ctx.rotate(rot);
      ctx.scale(swell, swell);
      drawCuteBeanEye(ctx, -8, -2, 4.0, 5.0, { blink: prog > 0.65 ? 0.9 : 0, lookX: 0.3, mood: "fierce", color: "#28080c", browDir: 1 });
      drawCuteBeanEye(ctx, 8, -2, 4.0, 5.0, { blink: prog > 0.65 ? 0.9 : 0, lookX: -0.3, mood: "fierce", color: "#28080c", browDir: -1 });
      ctx.restore();
      ctx.restore();
      return;
    }

    // --- G. 【自然】翡翠弹丸芽 & 【古风×自然】曜阳浮灯炮（经典亮晶晶大萌豆眼 + 短巧花苞嘴！）---
    const isGold = p.type === "hybrid_sunpea";
    const v = isGold ? "sunpea" : "jade";
    const charge = p.fireCharge || 0;
    const kick = p.fireKick || 0;
    const stemSway = Math.sin(t * def.swayFreq) * 0.085 - charge * 0.14 - kick * 0.17 + hitWobble * 0.3;
    const headBob = Math.sin(t * def.swayFreq * 2.0) * 2.0;

    atlas.drawPart(ctx, isGold ? "p_base_gold" : "p_base_green", 0, 2, { scale: 0.74, flash });
    atlas.drawPart(ctx, "p_stem_green", 0, -2, {
      scaleX: 0.76 + charge * 0.06, scaleY: 0.76 - charge * 0.06 + kick * 0.05, rot: stemSway, flash,
    });

    const hx = Math.sin(stemSway) * 34 - charge * 4.5 - kick * 7.5;
    const hy = -42 + headBob + charge * 2.5;
    const headRot = Math.sin(t * def.swayFreq - 0.35) * 0.07 - charge * 0.14 - kick * 0.15;
    const headSX = 0.76 * (1 + charge * 0.15 - kick * 0.10);
    const headSY = 0.76 * (1 - charge * 0.10 + kick * 0.12);

    if (isGold && (p.sunGlow || 0) > 0.05) {
      ctx.save();
      const grad = ctx.createRadialGradient(hx, hy, 6, hx, hy, 48);
      grad.addColorStop(0, `rgba(255, 224, 92, ${p.sunGlow * 0.65})`);
      grad.addColorStop(1, "rgba(255, 224, 92, 0)");
      ctx.fillStyle = grad;
      ctx.beginPath(); ctx.arc(hx, hy, 48, 0, Math.PI * 2); ctx.fill();
      ctx.restore();
    }

    ctx.save();
    ctx.translate(hx, hy);
    ctx.rotate(headRot);
    atlas.drawPart(ctx, `p_head_${v}`, 0, 0, { scaleX: headSX, scaleY: headSY, flash });
    // Short cute blossom mouth snugly attached to front cheek!
    atlas.drawPart(ctx, `p_mouth_${v}`, 14 - charge * 3.2 + kick * 5.2, -12, {
      scaleX: 0.72 * (1 - charge * 0.14 + kick * 0.24),
      scaleY: 0.72 * (1 + charge * 0.14 + kick * 0.28),
      flash,
    });
    // Iconic PvZ glossy onyx oval bean eye!
    drawCuteBeanEye(ctx, 6.5 * (headSX / 0.76), -19 * (headSY / 0.76), 4.6, 6.2, {
      blink: charge > 0.55 ? 0 : blink,
      lookX: alert ? Math.max(0.35, lookX) : lookX,
      lookY,
      mood: p.hitTimer > 0.05 ? "worried" : (charge > 0.35 ? "fierce" : "normal"),
      color: "#141d12",
      bottomTint: isGold ? "rgba(255, 224, 108, 0.42)" : "rgba(130, 232, 130, 0.38)",
      browDir: 1,
    });
    ctx.restore();
    ctx.restore();
  }

  // =========================================================================
  // 5. 真·丧尸蹒跚拖步骨骼渲染（慢节拍垮步-顿足-拖腿 + 弓背歪头 + 垂腕前伸双臂！）
  // =========================================================================
  function drawZombieRig(ctx, atlas, z, time, showHpBar = false) {
    const def = Data.ZOMBIES[z.type];
    const g = (z.enraged && def.enragedGait) ? def.enragedGait : def.gait;
    const s = def.scale * 0.61;
    const varLimb = def.rigVariant === "clockwork" ? "clockwork" : "suit";
    const frost = z.slowTimer > 0 ? Math.min(1, 0.55 + Math.min(z.slowTimer, 1) * 0.45) : 0;
    const flashBody = Math.min(1, z.hitFlashBody * 7.5);
    const flashArmor = Math.min(1, z.hitFlashArmor * 7.5);

    const wp = z.walkPhase;
    const u = shambleCycle(wp);
    const eating = z.eating && !z.dying;
    const surprised = z.surpriseTimer > 0;
    const dying = z.dying;

    // Grounded contact shadow
    ctx.save();
    const fallT = dying ? Math.min(1, z.fallProgress) : 0;
    ctx.fillStyle = `rgba(24, 34, 16, ${(0.30 * (z.fadeAlpha ?? 1)).toFixed(3)})`;
    ctx.beginPath();
    ctx.ellipse(z.x + fallT * -26 * s, z.y + 3, (26 + fallT * 24) * s, 9.5 * s, 0, 0, Math.PI * 2);
    ctx.fill();
    ctx.restore();

    ctx.save();
    ctx.globalAlpha = z.fadeAlpha ?? 1;
    ctx.translate(z.x, z.y);

    if (dying) {
      const easeFall = fallT < 0.35 ? 0 : Math.pow((fallT - 0.35) / 0.65, 2.1);
      ctx.rotate(-easeFall * 1.48);
    }

    let hipY = -58 * s;
    let backThighA = 0.08, backKneeA = 0.14;
    let frontThighA = -0.10, frontKneeA = 0.10;
    let torsoLean = g.hunch;
    let headNod = g.headTilt;
    let backArmA = -0.05;
    let frontArmA = 0.12;
    let jawOpen = 0.06;

    if (surprised) {
      const shiver = Math.sin(time * 58) * 0.09;
      hipY = -62 * s;
      torsoLean = 0.24 + shiver;
      headNod = -0.26 + shiver;
      backArmA = 0.95 + shiver;
      frontArmA = 1.15 - shiver;
      jawOpen = 0.62;
    } else if (eating) {
      const chomp = Math.sin(z.eatPhase * 11.0);
      const chompPos = Math.max(0, chomp);
      hipY = (-55 + chompPos * 2.8) * s;
      backThighA = 0.24; backKneeA = 0.28;
      frontThighA = -0.28; frontKneeA = 0.36;
      torsoLean = g.hunch - 0.20 - chompPos * 0.14;
      headNod = -0.08 - chompPos * 0.22;
      backArmA = 0.08 + Math.sin(z.eatPhase * 7.5) * 0.22;
      frontArmA = -0.16 - Math.sin(z.eatPhase * 7.5) * 0.24;
      jawOpen = 0.12 + chompPos * 0.58;
    } else if (g.mode === "sprint") {
      // Enraged furious newspaper sprint!
      const sF = Math.sin(wp), cF = Math.cos(wp);
      hipY = (-60 - Math.abs(sF) * 7.5) * s;
      frontThighA = sF * 0.68 - 0.08;
      frontKneeA = Math.max(0.08, (-cF * 0.5 + 0.5) * 0.85);
      backThighA = -sF * 0.68 + 0.04;
      backKneeA = Math.max(0.08, (cF * 0.5 + 0.5) * 0.85);
      torsoLean = g.hunch + Math.sin(wp * 2) * 0.06;
      headNod = g.headTilt + Math.sin(wp * 2 - 0.8) * 0.10;
      backArmA = -0.22 + sF * 0.65;
      frontArmA = 0.10 - sF * 0.65;
      jawOpen = 0.32 + Math.abs(sF) * 0.18;
    } else if (g.mode === "march") {
      // Clockwork heavy mechanical stomp (stiff powerful strides!)
      const sF = Math.sin(wp), cF = Math.cos(wp);
      const stomp = Math.pow(Math.abs(sF), 0.7);
      hipY = (-59 - stomp * 5.2) * s;
      frontThighA = sF * 0.54 - 0.08;
      frontKneeA = Math.max(0.08, (-cF * 0.5 + 0.5) * 0.70);
      backThighA = -sF * 0.54 + 0.04;
      backKneeA = Math.max(0.08, (cF * 0.5 + 0.5) * 0.70);
      torsoLean = g.hunch - stomp * 0.06;
      headNod = g.headTilt + Math.sin(wp * 2 - 0.6) * 0.08;
      backArmA = -0.18 + sF * 0.44;
      frontArmA = 0.14 - sF * 0.44;
      jawOpen = 0.10;
    } else {
      // --- TRUE ZOMBIE SHAMBLE & DRAG WALK CYCLE (Zero chicken-bobbing!) ---
      // Phase 0..0.42: Lead (front) leg lunges forward & bends knee, body leans & dips into step
      // Phase 0.42..0.62: Heavy weight plant — body drops low & lurches forward, head nods lazily
      // Phase 0.62..1.00: Dead stiff back leg drags heavily across grass while body sways back slightly!
      let dip = 0;
      if (u < 0.42) {
        const t = u / 0.42;
        const ease = 0.5 - 0.5 * Math.cos(t * Math.PI);
        // Lead leg swings forward (negative angle = leg forward left), back leg trails behind
        frontThighA = 0.22 - ease * (0.22 + g.strideAmp);
        frontKneeA = 0.16 + Math.sin(t * Math.PI) * 0.64; // lifts foot clear of grass
        backThighA = -0.10 + ease * 0.44;
        backKneeA = 0.12 + ease * 0.14; // stiff dragging back leg!
        dip = -Math.sin(t * Math.PI) * 2.5 + ease * 5.0; // sinks down as weight shifts onto front step
        torsoLean = g.hunch - ease * 0.16;
        headNod = g.headTilt + Math.sin(t * Math.PI) * 0.14;
      } else if (u < 0.62) {
        const t = (u - 0.42) / 0.20;
        // Heavy foot plant & undead pause — slight recoil slump!
        frontThighA = -g.strideAmp + t * 0.10;
        frontKneeA = 0.24 + Math.sin(t * Math.PI) * 0.12;
        backThighA = 0.34;
        backKneeA = 0.26;
        dip = 5.0 + Math.sin(t * Math.PI) * 3.0; // heavy downward thud!
        torsoLean = g.hunch - 0.16 - Math.sin(t * Math.PI) * 0.08;
        headNod = g.headTilt + 0.12 + Math.sin(t * Math.PI) * 0.12; // head flops forward on foot plant!
      } else {
        const t = (u - 0.62) / 0.38;
        const ease = 0.5 - 0.5 * Math.cos(t * Math.PI);
        // Stiff dead back leg slowly drags forward across grass!
        frontThighA = (-g.strideAmp + 0.10) * (1 - ease) + 0.22 * ease;
        frontKneeA = 0.22 - ease * 0.06;
        backThighA = 0.34 * (1 - ease) + (-0.10) * ease;
        backKneeA = 0.14; // straight stiff dragging leg!
        dip = 5.0 * (1 - ease);
        torsoLean = g.hunch - 0.16 * (1 - ease) + Math.sin(t * Math.PI) * 0.07; // sways slightly upright while dragging
        headNod = g.headTilt + 0.12 * (1 - ease) - Math.sin(t * Math.PI) * 0.10;
      }

      hipY = (-58 + dip) * s;

      // Iconic outstretched asymmetric zombie reaching arms (high-low staggered, lagged sway!)
      if ((z.type === "newspaper" && z.armorHp > 0) || (z.type === "screendoor" && z.armorHp > 0)) {
        const steady = Math.sin(wp) * 0.04;
        backArmA = -0.06 + steady;
        frontArmA = 0.04 - steady;
      } else {
        // One arm held higher reaching forward, the other droops lower — lazy undead bob!
        backArmA = -0.22 + Math.sin(wp - 0.9) * 0.12;
        frontArmA = 0.16 + Math.sin(wp - 1.4) * 0.14;
      }
      jawOpen = 0.10 + Math.max(0, Math.sin(wp - 0.5)) * 0.18;
    }

    const hitPitch = z.hitPitch || 0;
    const hitSquash = Math.min(0.14, Math.abs(hitPitch) * 0.25);
    const thighLen = 30 * s;
    const hipX = 4 * s;

    const drawLeg = (isBack, thighAng, kneeAng) => {
      const hx = hipX + (isBack ? -6 : 6) * s;
      const hy = hipY;
      const kx = hx - Math.sin(thighAng) * thighLen;
      const ky = hy + Math.cos(thighAng) * thighLen;
      atlas.drawPart(ctx, `z_thigh_${isBack ? "back" : "front"}_${varLimb}`, hx, hy, {
        scale: s, rot: thighAng, frost, flash: flashBody * 0.7,
      });
      atlas.drawPart(ctx, `z_shin_${isBack ? "back" : "front"}_${varLimb}`, kx, ky, {
        scale: s, rot: thighAng + kneeAng, frost, flash: flashBody * 0.7,
      });
    };

    // 1) Back leg
    drawLeg(true, backThighA, backKneeA);

    // 2) Hunched upper body
    ctx.save();
    ctx.translate(hipX, hipY);
    ctx.rotate(torsoLean + hitPitch * 0.72);
    ctx.scale(1 - hitSquash * 0.4, 1 + hitSquash * 0.45);

    // Clockwork elite spinning golden wind-up key behind back
    if (def.clockwork && !dying) {
      const keyScaleY = Math.cos(z.clockAngle || 0);
      atlas.drawPart(ctx, "z_clock_key", 24 * s, -34 * s, {
        scaleX: s * 1.15, scaleY: s * 1.15 * (0.28 + 0.72 * Math.abs(keyScaleY)),
        rot: 0.08, frost: frost * 0.5, flash: flashArmor * 0.5,
      });
    }

    const shoulderX = -4 * s;
    const shoulderY = -39 * s;

    // 3) Back outstretched drooping-wrist zombie arm
    atlas.drawPart(ctx, `z_arm_back_${varLimb}`, shoulderX - 5 * s, shoulderY, {
      scale: s, rot: backArmA, frost, flash: flashBody * 0.85,
    });

    // 4) Hunched Torso
    const torsoKey = def.rigVariant === "clockwork"
      ? "z_torso_clockwork"
      : (def.rigVariant === "paper" ? "z_torso_paper" : "z_torso_suit");
    atlas.drawPart(ctx, torsoKey, 0, 2 * s, { scale: s, frost, flash: flashBody });

    // 5) Forward-craned Head + Jaw + Iconic Droopy Zombie Eyes + Armor
    if (!z.headLost) {
      const neckX = -9 * s; // craned forward for authentic zombie posture!
      const neckY = -50 * s;
      ctx.save();
      ctx.translate(neckX, neckY);
      ctx.rotate(headNod + hitPitch * 0.95);

      atlas.drawPart(ctx, "z_jaw", -2 * s, 2 * s, { scale: s, rot: -jawOpen, frost, flash: flashBody });

      const headKey = z.type === "newspaper"
        ? (z.enraged || surprised ? "z_head_angry" : "z_head_paper")
        : (def.clockwork ? "z_head_clockwork" : "z_head_normal");
      atlas.drawPart(ctx, headKey, 0, 0, { scale: s, frost, flash: flashBody });

      // Iconic PvZ droopy-lid asymmetric zombie eyes!
      const zMood = (z.enraged || surprised) ? "enraged" : (eating ? "eat" : "shamble");
      const zLid = frost > 0.3 ? "#62a6c4" : "#788d68";
      const gazeX = eating ? -0.65 : (-0.30 + Math.sin(time * 1.1 + z.y) * 0.25);
      const gazeY = eating ? 0.35 : 0.22;
      drawZombieEye(ctx, -16 * s, -21 * s, 5.8 * s, { mood: zMood, lidCol: zLid, lookX: gazeX, lookY: gazeY, browDir: -1 });
      drawZombieEye(ctx, -1 * s, -21 * s, 8.2 * s, { mood: zMood, lidCol: zLid, lookX: gazeX + 0.12, lookY: gazeY - 0.12, browDir: 1 });

      if (z.type === "newspaper" && !z.enraged && !surprised) {
        ctx.save();
        ctx.strokeStyle = "#32261e"; ctx.lineWidth = 1.6;
        ctx.beginPath();
        ctx.ellipse(-16 * s, -21 * s, 7.2 * s, 6.2 * s, 0, 0, Math.PI * 2);
        ctx.ellipse(-1 * s, -21 * s, 8.8 * s, 7.2 * s, 0, 0, Math.PI * 2);
        ctx.moveTo(7.5 * s, -22 * s); ctx.lineTo(17 * s, -20 * s);
        ctx.stroke();
        ctx.restore();
      }

      if (def.hat === "gardener") {
        atlas.drawPart(ctx, "z_hat_gardener", -2 * s, -34 * s, {
          scale: s * 1.05, rot: -0.14 + Math.sin(wp - 1.0) * 0.07, frost: frost * 0.5, flash: flashBody * 0.6,
        });
      }

      if (z.armorHp > 0 && (def.armorType === "pot" || def.armorType === "kettle" || def.armorType === "helm")) {
        const dmgIdx = z.armorHp < z.maxArmorHp * 0.5 ? 1 : 0;
        const wobble = Math.sin(wp - 1.2) * 0.08 + hitPitch * 0.65;
        if (def.armorType === "pot") {
          atlas.drawPart(ctx, `z_pot_${dmgIdx}`, -2 * s, -28 * s, { scale: s * 1.06, rot: wobble - 0.06, frost: frost * 0.4, flash: flashArmor });
        } else if (def.armorType === "kettle") {
          atlas.drawPart(ctx, `z_kettle_${dmgIdx}`, -4 * s, -24 * s, { scale: s * 1.08, rot: wobble - 0.10, frost: frost * 0.45, flash: flashArmor });
        } else if (def.armorType === "helm") {
          atlas.drawPart(ctx, `z_helm_${dmgIdx}`, -3 * s, -18 * s, { scale: s * 1.12, rot: wobble * 0.45, frost: frost * 0.4, flash: flashArmor });
        }
      }
      ctx.restore();
    }

    // 6) Front drooping-wrist zombie arm (detaches at <= 52% HP!)
    if (!z.armLost) {
      atlas.drawPart(ctx, `z_arm_front_${varLimb}`, shoulderX + 6 * s, shoulderY + 2 * s, {
        scale: s, rot: frontArmA, frost, flash: flashBody,
      });
    }

    // 7) Handheld Shield (Newspaper / Star-Ribbed Umbrella)
    if (z.armorHp > 0 && (def.armorType === "paper" || def.armorType === "umbrella")) {
      const dmgIdx = z.armorHp < z.maxArmorHp * 0.5 ? 1 : 0;
      const shShake = flashArmor * Math.sin(time * 90) * 4.5;
      if (def.armorType === "paper") {
        atlas.drawPart(ctx, `z_paper_${dmgIdx}`, -44 * s + shShake, -40 * s, {
          scale: s * 1.08, rot: -0.06 + Math.sin(wp) * 0.05 + hitPitch * 0.5, flash: flashArmor,
        });
      } else {
        atlas.drawPart(ctx, `z_umbrella_${dmgIdx}`, -36 * s + shShake, -34 * s, {
          scale: s * 1.14, rot: -0.06 + Math.sin(wp) * 0.04 + hitPitch * 0.35, frost: frost * 0.3, flash: flashArmor,
        });
      }
    }

    ctx.restore(); // end upper body

    // 8) Front leg
    drawLeg(false, frontThighA, frontKneeA);

    if (surprised) {
      ctx.save();
      const pop = 1 + Math.sin(time * 32) * 0.12;
      ctx.translate(-8 * s, -132 * s);
      ctx.scale(pop, pop);
      ctx.fillStyle = "#d92b24"; ctx.strokeStyle = "#241612"; ctx.lineWidth = 3;
      ctx.beginPath(); ctx.arc(0, 0, 16, 0, Math.PI * 2); ctx.fill(); ctx.stroke();
      ctx.fillStyle = "#fff9e8"; ctx.font = "900 21px system-ui, sans-serif";
      ctx.textAlign = "center"; ctx.textBaseline = "middle"; ctx.fillText("?!", 0, 1);
      ctx.restore();
    }

    if (z.enraged && !dying) {
      ctx.save();
      ctx.strokeStyle = "rgba(232, 54, 34, 0.55)"; ctx.lineWidth = 2.4;
      const rOff = (time * 120) % 24;
      ctx.beginPath();
      ctx.moveTo(22 * s, -80 * s); ctx.lineTo(44 * s + rOff * 0.4, -80 * s);
      ctx.moveTo(26 * s, -58 * s); ctx.lineTo(50 * s + rOff * 0.5, -58 * s);
      ctx.stroke();
      ctx.restore();
    }

    // Optional crisp HP/Armor bar positioned cleanly ABOVE head/hat/pot/kettle (never over face!)
    if (showHpBar && !dying && (z.hp < z.maxHp || (z.maxArmorHp > 0 && z.armorHp < z.maxArmorHp))) {
      const hasTopGear = z.armorHp > 0 && (def.armorType === "pot" || def.armorType === "kettle" || def.armorType === "helm");
      const topH = (hasTopGear || def.hat) ? (def.topOffset || 156) : (def.topOffsetBare || 140);
      const bw = 42;
      const bx = -bw * 0.5 - 4 * s;
      const by = -topH * s;
      // Soft rounded backing pill
      ctx.fillStyle = "rgba(22, 18, 14, 0.72)";
      ctx.beginPath();
      ctx.roundRect(bx - 1.5, by - 1.5, bw + 3, 7.5, 3);
      ctx.fill();
      const hpPct = Math.max(0, z.hp / z.maxHp);
      ctx.fillStyle = hpPct > 0.45 ? "#72d648" : (hpPct > 0.22 ? "#f2b830" : "#e5483a");
      ctx.fillRect(bx, by, bw * hpPct, 4.5);
      if (z.maxArmorHp > 0 && z.armorHp > 0) {
        const arPct = Math.max(0, z.armorHp / z.maxArmorHp);
        ctx.fillStyle = "rgba(22, 18, 14, 0.68)";
        ctx.fillRect(bx - 1, by - 5.5, bw + 2, 4.5);
        ctx.fillStyle = def.armorMat === "metal" ? "#dceaf6" : "#f5a623";
        ctx.fillRect(bx, by - 4.5, bw * arPct, 2.8);
      }
    }

    ctx.restore();
  }

  function drawDebris(ctx, atlas, d) {
    ctx.save();
    const heightAbove = Math.max(0, d.groundY - d.y);
    const shScale = Math.max(0.35, 1 - heightAbove / 180);
    ctx.fillStyle = `rgba(24, 34, 16, ${(0.24 * shScale * d.alpha).toFixed(3)})`;
    ctx.beginPath();
    ctx.ellipse(d.x, d.groundY + 2, 16 * shScale, 5.5 * shScale, 0, 0, Math.PI * 2);
    ctx.fill();
    atlas.drawPart(ctx, d.sprite, d.x, d.y, { scale: d.scale, rot: d.rot, alpha: d.alpha });
    ctx.restore();
  }

  return { GardenAtlas, gaitVelocityFactor, drawPlantRig, drawZombieRig, drawDebris, drawCuteBeanEye };
})();
