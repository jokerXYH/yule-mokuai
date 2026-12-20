// 网页端 PixiJS v8 WebGL 加色辉光 VFX 引擎
// 驱动 Kenney Particle Pack (CC0 1.0) 精选 24 张特效贴图，与 2D 复古星图画面帧级同步叠合
window.PixiVfx = (() => {
  const TEX_KEYS = [
    "circle_ring", "circle_halo", "glow",
    "fire_a", "fire_b", "flame_wisp", "flame_jet",
    "flare", "light_ring", "magic_orb", "magic_lock",
    "muzzle_a", "muzzle_b", "scorch",
    "slash_arc", "slash_crescent",
    "smoke_a", "smoke_ring",
    "spark_arc", "spark_bolt",
    "star", "trace", "twirl", "debris"
  ];

  // 复古星图矿物颜料色板（严格避免荧光紫粉）
  const COL = {
    ivory: 0xf5efe2,
    brass: 0xd49a38,
    gold: 0xe7c67d,
    cyan: 0x56b0cc,
    deepCyan: 0x367696,
    crimson: 0xcf4e3d,
    vermilion: 0xc24436,
    jade: 0x4aad82,
    deepJade: 0x3a8a68,
    amber: 0xe0873b,
    slate: 0x48596e,
    smokeDark: 0x263140,
    smokeWarm: 0x6e6258,
  };

  const PI = Math.PI;
  const TAU = PI * 2;
  const clamp01 = (x) => (x < 0 ? 0 : x > 1 ? 1 : x);
  const easeOut3 = (x) => 1 - (1 - x) * (1 - x) * (1 - x);
  const easeOut2 = (x) => 1 - (1 - x) * (1 - x);
  const mix = (a, b, t) => a + (b - a) * t;
  const rand = (a, b) => a + Math.random() * (b - a);

  function parseColor(col, fallback) {
    if (typeof col === "number") return col & 0xffffff;
    if (typeof col === "string" && col.startsWith("#")) {
      const v = parseInt(col.slice(1, 7), 16);
      if (!Number.isNaN(v)) return v;
    }
    return fallback;
  }

  function create(stageEl, width = 1280, height = 720) {
    let app = null;
    let root = null;
    let ambientLayer = null;
    let smokeLayer = null;
    let addLayer = null;
    let ready = false;
    let failed = false;
    let viewCanvas = null;

    const textures = Object.create(null);
    const pool = [];
    const active = [];
    const emitters = [];
    const incoming = new Map();

    // 常驻环境微光节点（每艘战舰：行动环、蓄能涡流、引擎推光、低血冒烟计时）
    const shipAmbient = [];
    let ambientInit = false;

    async function init() {
      if (!stageEl || !window.PIXI || typeof window.PIXI.Application !== "function") {
        failed = true;
        return;
      }
      try {
        app = new window.PIXI.Application();
        await app.init({
          width,
          height,
          backgroundAlpha: 0,
          antialias: true,
          autoStart: false,
          powerPreference: "high-performance",
          resolution: 1,
        });
        viewCanvas = app.canvas;
        viewCanvas.className = "pixi-vfx-canvas";
        viewCanvas.setAttribute("aria-hidden", "true");
        stageEl.appendChild(viewCanvas);

        root = new window.PIXI.Container();
        ambientLayer = new window.PIXI.Container();
        smokeLayer = new window.PIXI.Container();
        addLayer = new window.PIXI.Container();
        root.addChild(ambientLayer, smokeLayer, addLayer);
        app.stage.addChild(root);

        // 并行加载 24 张 CC0 贴图
        await Promise.all(
          TEX_KEYS.map(async (key) => {
            try {
              const url = `assets/vfx/vfx_${key}.png`;
              const tex = await window.PIXI.Assets.load(url);
              textures[key] = tex;
            } catch (_) {
              // 单张失败不阻断其它贴图
            }
          })
        );

        // 预热精灵对象池，减少实战 GC 抖动
        for (let i = 0; i < 220; i++) {
          const sp = new window.PIXI.Sprite(textures.glow || window.PIXI.Texture.EMPTY);
          sp.anchor.set(0.5);
          sp.visible = false;
          pool.push(sp);
        }

        // 初始化 4 艘战舰的常驻微光容器
        initAmbientNodes();
        ready = true;
        app.render();
      } catch (err) {
        failed = true;
        if (viewCanvas && viewCanvas.parentNode) viewCanvas.parentNode.removeChild(viewCanvas);
        app = null;
      }
    }

    function initAmbientNodes() {
      if (ambientInit || !ambientLayer || !window.PIXI) return;
      ambientInit = true;
      for (let i = 0; i < 4; i++) {
        const turnRing = new window.PIXI.Sprite(textures.magic_orb || window.PIXI.Texture.EMPTY);
        turnRing.anchor.set(0.5);
        turnRing.blendMode = "add";
        turnRing.tint = COL.gold;
        turnRing.alpha = 0;
        turnRing.visible = false;

        const chargeTwirl = new window.PIXI.Sprite(textures.twirl || window.PIXI.Texture.EMPTY);
        chargeTwirl.anchor.set(0.5);
        chargeTwirl.blendMode = "add";
        chargeTwirl.tint = COL.amber;
        chargeTwirl.alpha = 0;
        chargeTwirl.visible = false;

        const engineGlow = new window.PIXI.Sprite(textures.glow || window.PIXI.Texture.EMPTY);
        engineGlow.anchor.set(0.5);
        engineGlow.blendMode = "add";
        engineGlow.tint = COL.cyan;
        engineGlow.alpha = 0;
        engineGlow.visible = false;

        const shieldHalo = new window.PIXI.Sprite(textures.circle_halo || window.PIXI.Texture.EMPTY);
        shieldHalo.anchor.set(0.5);
        shieldHalo.blendMode = "add";
        shieldHalo.tint = COL.cyan;
        shieldHalo.alpha = 0;
        shieldHalo.visible = false;

        ambientLayer.addChild(turnRing, chargeTwirl, engineGlow, shieldHalo);
        shipAmbient.push({
          turnRing,
          chargeTwirl,
          engineGlow,
          shieldHalo,
          damageTimer: rand(0.05, 0.35),
        });
      }
    }

    function borrowSprite(texKey, layerName) {
      const tex = textures[texKey];
      if (!tex || !ready) return null;
      const sp = pool.length ? pool.pop() : new window.PIXI.Sprite(tex);
      sp.texture = tex;
      sp.anchor.set(0.5);
      sp.visible = true;
      sp.alpha = 0;
      sp.tint = 0xffffff;
      sp.rotation = 0;
      sp.scale.set(1, 1);
      if (layerName === "smoke") {
        sp.blendMode = "normal";
        smokeLayer.addChild(sp);
      } else {
        sp.blendMode = "add";
        addLayer.addChild(sp);
      }
      return sp;
    }

    function releaseItem(item) {
      if (item.sp) {
        if (item.sp.parent) item.sp.parent.removeChild(item.sp);
        item.sp.visible = false;
        if (pool.length < 360) pool.push(item.sp);
        item.sp = null;
      }
    }

    // 发射单个 GPU 精灵粒子
    function spawn(opts) {
      if (!ready || active.length >= 340) return;
      const delay = opts.delay || 0;
      const item = {
        tex: opts.tex || "glow",
        layer: opts.layer || "add",
        sp: null,
        x: opts.x || 0,
        y: opts.y || 0,
        vx: opts.vx || 0,
        vy: opts.vy || 0,
        ax: opts.ax || 0,
        ay: opts.ay || 0,
        drag: opts.drag ?? 1,
        sx0: opts.sx0 ?? (opts.s0 ?? 0.3),
        sx1: opts.sx1 ?? (opts.s1 ?? (opts.sx0 ?? opts.s0 ?? 0.8)),
        sy0: opts.sy0 ?? (opts.s0 ?? 0.3),
        sy1: opts.sy1 ?? (opts.s1 ?? (opts.sy0 ?? opts.s0 ?? 0.8)),
        rot: opts.rot || 0,
        vrot: opts.vrot || 0,
        tint: opts.tint ?? COL.gold,
        alpha: opts.alpha ?? 0.9,
        fadeIn: opts.fadeIn ?? 0.14,
        fadeOut: opts.fadeOut ?? 0.52,
        ease: opts.ease || "out3",
        delay,
        t: 0,
        life: Math.max(0.06, opts.life || 0.45),
        rate: opts.rate || 1,
        anchorX: opts.anchorX ?? 0.5,
        anchorY: opts.anchorY ?? 0.5,
      };
      if (delay <= 0) {
        item.sp = borrowSprite(item.tex, item.layer);
        if (!item.sp) return;
        item.sp.anchor.set(item.anchorX, item.anchorY);
        item.sp.tint = item.tint;
        item.sp.position.set(item.x, item.y);
        item.sp.rotation = item.rot;
      }
      active.push(item);
    }

    // 沿两点拉伸一条加色光束或高压闪电条（tex='trace' 竖向，tex='spark_bolt' 横向）
    function spawnBeam(x1, y1, x2, y2, opts = {}) {
      const dx = x2 - x1;
      const dy = y2 - y1;
      const dist = Math.hypot(dx, dy);
      if (dist < 4) return;
      const ang = Math.atan2(dy, dx);
      const tex = opts.tex || "trace";
      const rate = opts.rate || 1;
      const delay = opts.delay || 0;
      const life = opts.life || 0.24;
      const thick = opts.thick || 28;
      const mx = (x1 + x2) * 0.5;
      const my = (y1 + y2) * 0.5;
      if (tex === "spark_bolt") {
        // spark_bolt 原图横向，宽 192
        const sx = (dist / 168) * (opts.lenMul || 1);
        const sy = thick / 68;
        spawn({
          tex, x: mx, y: my, rot: ang,
          sx0: sx, sx1: sx * 1.04,
          sy0: sy * 1.15, sy1: sy * 0.35,
          tint: opts.tint ?? COL.cyan,
          alpha: opts.alpha ?? 0.92,
          fadeIn: 0.08, fadeOut: 0.35,
          delay, life, rate,
        });
      } else {
        // trace 原图竖向，旋转 ang + PI/2 令 Y 轴沿弹道方向
        const sy = (dist / 154) * (opts.lenMul || 1.08);
        const sx = thick / 42;
        spawn({
          tex, x: mx, y: my, rot: ang + PI * 0.5,
          sx0: sx * 1.15, sx1: sx * 0.16,
          sy0: sy, sy1: sy * 1.03,
          tint: opts.tint ?? COL.cyan,
          alpha: opts.alpha ?? 0.9,
          fadeIn: 0.07, fadeOut: 0.4,
          delay, life, rate,
        });
      }
    }

    // 炮口火球（muzzle_a / muzzle_b 原图向上，旋转 ang + PI/2 即向前喷射）
    function spawnMuzzle(x, y, ang, tint, scale, delay, rate, heavy = false) {
      const ox = x + Math.cos(ang) * (heavy ? 24 : 18);
      const oy = y + Math.sin(ang) * (heavy ? 24 : 18);
      spawn({
        tex: heavy ? "muzzle_b" : "muzzle_a",
        x: ox, y: oy, rot: ang + PI * 0.5,
        anchorX: 0.5, anchorY: 0.82,
        sx0: scale * 0.55, sx1: scale * 1.15,
        sy0: scale * 0.45, sy1: scale * 1.35,
        tint, alpha: 0.92, fadeIn: 0.08, fadeOut: 0.35,
        delay, life: heavy ? 0.24 : 0.18, rate,
      });
      spawn({
        tex: "glow", x: ox, y: oy,
        s0: scale * 0.35, s1: scale * 0.95,
        tint: COL.ivory, alpha: 0.72, fadeIn: 0.06, fadeOut: 0.3,
        delay, life: 0.16, rate,
      });
      spawn({
        tex: "flare", x: ox, y: oy, rot: ang,
        sx0: scale * 0.5, sx1: scale * 1.25,
        sy0: scale * 0.25, sy1: scale * 0.45,
        tint: COL.gold, alpha: 0.78, fadeIn: 0.08, fadeOut: 0.35,
        delay, life: 0.18, rate,
      });
    }

    // 多层次体积爆破（暗烟衬底 + 冲击烟环 + 翻滚湍流火云 + 放射焦痕 + 冲击波环 + 镜头耀斑 + 飞溅装甲碎屑）
    function spawnExplosion(x, y, opts = {}) {
      const power = opts.power || 1;
      const delay = opts.delay || 0;
      const rate = opts.rate || 1;
      const mainCol = opts.mainCol ?? COL.amber;
      const subCol = opts.subCol ?? COL.crimson;
      const ringCol = opts.ringCol ?? COL.gold;
      const smokeCnt = Math.round((opts.smokeCnt ?? 4) * power);
      const fireCnt = Math.round((opts.fireCnt ?? 5) * power);

      // 1) 暗烟体积衬底（Normal 混合，压住加色火光的层次感）
      for (let i = 0; i < smokeCnt; i++) {
        const a = rand(0, TAU);
        const sp = rand(18, 86) * power;
        spawn({
          tex: "smoke_a", layer: "smoke",
          x: x + rand(-14, 14) * power, y: y + rand(-14, 14) * power,
          vx: Math.cos(a) * sp, vy: Math.sin(a) * sp - 14, drag: 0.92,
          s0: rand(0.28, 0.48) * power, s1: rand(0.75, 1.28) * power,
          rot: rand(0, TAU), vrot: rand(-1.3, 1.3),
          tint: i % 2 ? COL.smokeDark : COL.smokeWarm,
          alpha: 0.52, fadeIn: 0.12, fadeOut: 0.48,
          delay: delay + rand(0, 0.06), life: rand(0.55, 0.95), rate,
        });
      }

      // 2) 环形扩散冲击烟圈
      if (power >= 0.9) {
        spawn({
          tex: "smoke_ring", layer: "smoke",
          x, y,
          s0: 0.25 * power, s1: 1.48 * power,
          rot: rand(0, TAU), vrot: rand(-0.6, 0.6),
          tint: COL.smokeWarm, alpha: 0.42,
          fadeIn: 0.08, fadeOut: 0.36,
          delay: delay + 0.02, life: 0.54, rate,
        });
      }

      // 3) 多团翻滚加色湍流火焰
      for (let i = 0; i < fireCnt; i++) {
        const a = rand(0, TAU);
        const sp = rand(24, 128) * power;
        spawn({
          tex: i % 2 ? "fire_a" : "fire_b",
          x: x + rand(-12, 12) * power, y: y + rand(-12, 12) * power,
          vx: Math.cos(a) * sp, vy: Math.sin(a) * sp, drag: 0.9,
          s0: rand(0.24, 0.42) * power, s1: rand(0.68, 1.18) * power,
          rot: rand(0, TAU), vrot: rand(-2.2, 2.2),
          tint: i % 3 === 0 ? COL.gold : i % 2 ? mainCol : subCol,
          alpha: 0.85, fadeIn: 0.08, fadeOut: 0.36,
          delay: delay + rand(0, 0.05), life: rand(0.32, 0.58), rate,
        });
      }

      // 4) 爆炸放射焦痕爆芯
      spawn({
        tex: "scorch", x, y,
        s0: 0.25 * power, s1: 1.15 * power,
        rot: rand(0, TAU), vrot: rand(-0.5, 0.5),
        tint: mainCol, alpha: 0.92, fadeIn: 0.06, fadeOut: 0.34,
        delay, life: 0.36, rate,
      });

      // 5) 暖象牙中心闪核 + 光学镜头炫光
      spawn({
        tex: "glow", x, y,
        s0: 0.32 * power, s1: 0.95 * power,
        tint: COL.ivory, alpha: 0.88, fadeIn: 0.05, fadeOut: 0.28,
        delay, life: 0.24, rate,
      });
      spawn({
        tex: "flare", x, y, rot: rand(-0.22, 0.22),
        sx0: 0.45 * power, sx1: 1.75 * power,
        sy0: 0.25 * power, sy1: 0.55 * power,
        tint: COL.ivory, alpha: 0.85, fadeIn: 0.05, fadeOut: 0.3,
        delay, life: 0.28, rate,
      });

      // 6) 冲击波环（主环 + 延迟副环）
      spawn({
        tex: "circle_ring", x, y,
        s0: 0.16 * power, s1: 1.42 * power,
        tint: ringCol, alpha: 0.88, fadeIn: 0.05, fadeOut: 0.34,
        delay, life: 0.38, rate,
      });
      if (power >= 1.15) {
        spawn({
          tex: "circle_halo", x, y,
          s0: 0.2 * power, s1: 1.85 * power,
          tint: mainCol, alpha: 0.65, fadeIn: 0.08, fadeOut: 0.42,
          delay: delay + 0.05, life: 0.48, rate,
        });
      }

      // 7) 飞溅装甲碎屑群
      const debCnt = power >= 1.15 ? 3 : 2;
      for (let i = 0; i < debCnt; i++) {
        const a = opts.dir != null ? opts.dir + rand(-0.95, 0.95) : rand(0, TAU);
        const sp = rand(75, 190) * power;
        spawn({
          tex: "debris", layer: i === 0 ? "smoke" : "add",
          x, y, vx: Math.cos(a) * sp, vy: Math.sin(a) * sp, ay: 220, drag: 0.94,
          s0: 0.32 * power, s1: 0.72 * power,
          rot: rand(0, TAU), vrot: rand(-3.5, 3.5),
          tint: i === 0 ? COL.slate : COL.gold,
          alpha: i === 0 ? 0.68 : 0.82, fadeIn: 0.06, fadeOut: 0.45,
          delay, life: rand(0.45, 0.72), rate,
        });
      }
    }

    // 触发与 22 类招式完全对齐的 WebGL 特效
    function trigger(ev, h) {
      if (!ready || !ev || !h) return;
      const k = ev.type;
      const rate = h.fast ? 1.65 : 1;
      const mid = [width * 0.5, height * 0.43];
      const center = (i) => (i >= 0 ? h.scenter(i) : mid);
      let a = center(ev.from);
      let b = ev.to >= 0 ? center(ev.to) : (k === "TETHER" || k === "FLY" ? mid : a);
      const ex = ev.extra || {};
      const label = String(ev.label || "");

      if (k === "DODGE" || k === "SHIELD") {
        if (ev.from === ev.to) a = incoming.get(ev.to) || mid;
        if (ex.attacker >= 0) a = center(ex.attacker);
      }

      const [x, y] = a;
      const [u, v] = b;
      const ang = Math.atan2(v - y, u - x);
      const dx = Math.cos(ang);
      const dy = Math.sin(ang);
      const dist = Math.hypot(u - x, v - y);
      const tint = parseColor(ev.col, COL.gold);

      if (k === "LASER" || k === "HEAVY_BEAM" || k === "OVERLOAD_BEAM" || k === "MISSILE" || k === "FIRE") {
        incoming.set(ev.to, a);
      }

      switch (k) {
        case "FLY": {
          // 轻盈金色星光拖尾
          spawn({
            tex: "star", x, y, vx: (u - x) * 2.1, vy: (v - y) * 2.1 - 60,
            s0: 0.22, s1: 0.42, vrot: 4, tint: COL.gold, alpha: 0.65,
            life: 0.28, rate,
          });
          break;
        }

        case "LASER": {
          // 主炮：准星缩紧 -> 炮口爆燃 -> 钴青高能光束 -> 受击焦痕爆花
          spawn({
            tex: "magic_lock", x, y, s0: 0.58, s1: 0.2, rot: ang, vrot: 4.5,
            tint: COL.cyan, alpha: 0.72, life: 0.18, rate,
          });
          spawnMuzzle(x, y, ang, COL.cyan, 0.55, 0.14, rate, false);
          spawnBeam(x + dx * 22, y + dy * 22, u, v, {
            tex: "trace", thick: 34, tint: COL.cyan, alpha: 0.85, delay: 0.15, life: 0.22, rate,
          });
          spawnBeam(x + dx * 22, y + dy * 22, u, v, {
            tex: "trace", thick: 13, tint: COL.ivory, alpha: 0.95, delay: 0.15, life: 0.18, rate,
          });
          spawnExplosion(u, v, {
            power: 0.78, delay: 0.21, rate, dir: ang,
            mainCol: COL.cyan, subCol: COL.amber, ringCol: COL.cyan,
            smokeCnt: 3, fireCnt: 3,
          });
          break;
        }

        case "HEAVY_BEAM": {
          // 铁岳双联重炮：双炮口蓄能火舌 + 双道重光束 + 缠绕电弧 + 重型破甲爆破
          const px = -dy * 12;
          const py = dx * 12;
          spawn({
            tex: "magic_lock", x, y, s0: 0.72, s1: 0.26, vrot: -4,
            tint: COL.gold, alpha: 0.78, life: 0.26, rate,
          });
          for (const s of [-1, 1]) {
            spawnMuzzle(x + px * s, y + py * s, ang, COL.amber, 0.68, 0.22, rate, true);
            spawnBeam(x + px * s + dx * 24, y + py * s + dy * 24, u + px * s * 0.4, v + py * s * 0.4, {
              tex: "trace", thick: 32, tint: COL.amber, alpha: 0.88, delay: 0.24, life: 0.28, rate,
            });
            spawnBeam(x + px * s + dx * 24, y + py * s + dy * 24, u + px * s * 0.4, v + py * s * 0.4, {
              tex: "trace", thick: 12, tint: COL.ivory, alpha: 0.94, delay: 0.24, life: 0.22, rate,
            });
          }
          spawnBeam(x + dx * 20, y + dy * 20, u, v, {
            tex: "spark_bolt", thick: 46, tint: COL.gold, alpha: 0.85, delay: 0.25, life: 0.24, rate,
          });
          spawnExplosion(u, v, {
            power: 1.18, delay: 0.31, rate, dir: ang,
            mainCol: COL.amber, subCol: COL.crimson, ringCol: COL.gold,
            smokeCnt: 5, fireCnt: 6,
          });
          break;
        }

        case "OVERLOAD_BEAM": {
          // 蓄能重炮：旋涡聚能 + 高压电弧 -> 巨型三层光柱 -> 毁灭级火云烟环大爆破
          spawn({
            tex: "twirl", x, y, s0: 0.88, s1: 0.22, vrot: 7.5,
            tint: COL.gold, alpha: 0.85, life: 0.34, rate,
          });
          spawn({
            tex: "spark_arc", x, y, s0: 0.45, s1: 0.78, rot: rand(0, TAU), vrot: 3,
            tint: COL.amber, alpha: 0.78, delay: 0.1, life: 0.26, rate,
          });
          spawnMuzzle(x, y, ang, COL.amber, 0.95, 0.34, rate, true);
          spawnBeam(x + dx * 24, y + dy * 24, u, v, {
            tex: "trace", thick: 72, tint: COL.vermilion, alpha: 0.75, delay: 0.36, life: 0.36, rate,
          });
          spawnBeam(x + dx * 24, y + dy * 24, u, v, {
            tex: "trace", thick: 40, tint: COL.gold, alpha: 0.92, delay: 0.36, life: 0.32, rate,
          });
          spawnBeam(x + dx * 24, y + dy * 24, u, v, {
            tex: "trace", thick: 16, tint: COL.ivory, alpha: 0.98, delay: 0.36, life: 0.26, rate,
          });
          spawnBeam(x + dx * 20, y + dy * 20, u, v, {
            tex: "spark_bolt", thick: 64, tint: COL.gold, alpha: 0.92, delay: 0.37, life: 0.26, rate,
          });
          spawnBeam(x + dx * 20, y + dy * 20, u, v, {
            tex: "spark_bolt", thick: 52, tint: COL.ivory, alpha: 0.85, delay: 0.43, life: 0.22, rate,
          });
          spawnExplosion(u, v, {
            power: 1.48, delay: 0.44, rate, dir: ang,
            mainCol: COL.amber, subCol: COL.crimson, ringCol: COL.gold,
            smokeCnt: 7, fireCnt: 8,
          });
          break;
        }

        case "MISSILE": {
          // 追踪弹：侧舷喷烟点火 -> 沿导弹弧线连续喷吐体积烟团与推进火舌 -> 命中大爆破
          const side = (dy * (x - mid[0]) - dx * (y - mid[1])) >= 0 ? 1 : -1;
          const dur = 1.15;
          const sx0 = x - dy * 42 * side;
          const sy0 = y + dx * 42 * side;
          spawn({
            tex: "smoke_a", layer: "smoke", x: sx0, y: sy0,
            s0: 0.22, s1: 0.65, tint: COL.ivory, alpha: 0.45, delay: 0.2 * dur, life: 0.45, rate,
          });
          spawnMuzzle(sx0, sy0, ang, COL.amber, 0.48, 0.2 * dur, rate, false);

          // 动态曲线尾焰发射器（与 CardSpecialFx 的 curve 公式完全一致）
          emitters.push({
            t: 0, dur, rate, emitAcc: 0,
            step(nt, dt) {
              if (nt < 0.2 || nt > 0.66) return;
              this.emitAcc += dt * rate;
              if (this.emitAcc < 0.022) return;
              this.emitAcc = 0;
              const q = clamp01((nt - 0.2) / 0.46);
              const lx = dist * q * q;
              const ly = side * (42 * (1 - q) + Math.min(156, dist * 0.38) * Math.sin(PI * q));
              const wx = x + dx * lx - dy * ly;
              const wy = y + dy * lx + dx * ly;
              const tang = ang + Math.atan2(
                side * (-42 + Math.min(156, dist * 0.38) * PI * Math.cos(PI * q)),
                Math.max(1, 2 * dist * q)
              );
              // 尾烟云团
              spawn({
                tex: "smoke_a", layer: "smoke", x: wx, y: wy,
                vx: -Math.cos(tang) * 26 + rand(-12, 12),
                vy: -Math.sin(tang) * 26 + rand(-12, 12),
                s0: 0.16, s1: 0.56, rot: rand(0, TAU), vrot: rand(-1.5, 1.5),
                tint: COL.smokeWarm, alpha: 0.44, fadeIn: 0.1, fadeOut: 0.45,
                life: 0.52, rate,
              });
              // 推进火焰
              spawn({
                tex: "flame_jet", x: wx - Math.cos(tang) * 14, y: wy - Math.sin(tang) * 14,
                rot: tang - PI * 0.5,
                sx0: 0.22, sx1: 0.08, sy0: 0.34, sy1: 0.14,
                tint: COL.amber, alpha: 0.88, fadeIn: 0.05, fadeOut: 0.4,
                life: 0.14, rate,
              });
            },
          });

          spawnExplosion(u, v, {
            power: 1.28, delay: 0.66 * dur, rate, dir: ang,
            mainCol: COL.amber, subCol: COL.crimson, ringCol: COL.crimson,
            smokeCnt: 6, fireCnt: 7,
          });
          break;
        }

        case "FIRE": {
          // 烈焰灼烧：发射端烈焰旋涡 + 沿弹道翻滚热浪 + 目标持续燃烧爆破
          const dur = 1.03;
          spawn({
            tex: "twirl", x, y, s0: 0.28, s1: 0.78, vrot: 6,
            tint: COL.amber, alpha: 0.82, life: 0.45, rate,
          });
          spawn({
            tex: "fire_a", x, y, s0: 0.26, s1: 0.68, vrot: 2.5,
            tint: COL.crimson, alpha: 0.82, life: 0.42, rate,
          });
          emitters.push({
            t: 0, dur, rate, emitAcc: 0,
            step(nt, dt) {
              if (nt < 0.26 || nt > 0.62) return;
              this.emitAcc += dt * rate;
              if (this.emitAcc < 0.024) return;
              this.emitAcc = 0;
              const q = clamp01((nt - 0.26) / 0.32);
              const px = mix(x, u, q) + rand(-10, 10);
              const py = mix(y, v, q) + rand(-10, 10);
              spawn({
                tex: Math.random() > 0.4 ? "flame_wisp" : "fire_b",
                x: px, y: py, vx: dx * 55, vy: dy * 55 - 18,
                s0: 0.26, s1: 0.64, rot: rand(0, TAU), vrot: rand(-2, 2),
                tint: Math.random() > 0.45 ? COL.amber : COL.crimson,
                alpha: 0.78, life: 0.34, rate,
              });
            },
          });
          spawnExplosion(u, v, {
            power: 1.15, delay: 0.56 * dur, rate, dir: ang,
            mainCol: COL.amber, subCol: COL.crimson, ringCol: COL.amber,
            smokeCnt: 4, fireCnt: 7,
          });
          // 附加滞留热浪
          for (let i = 0; i < 4; i++) {
            spawn({
              tex: "flame_wisp",
              x: u + rand(-34, 34), y: v + rand(-18, 26),
              vy: rand(-62, -32), s0: 0.26, s1: 0.68,
              rot: rand(-0.4, 0.4), vrot: rand(-1.2, 1.2),
              tint: i % 2 ? COL.amber : COL.crimson,
              alpha: 0.72, delay: 0.58 * dur + i * 0.06, life: 0.48, rate,
            });
          }
          break;
        }

        case "DODGE": {
          // 护盾闪避：偏转穹顶光环 + 锐利弹反新月弧 + 偏射闪星
          const fx = u - dx * 38;
          const fy = v - dy * 38;
          spawn({
            tex: "circle_halo", x: u, y: v, s0: 0.35, s1: 0.96,
            tint: COL.cyan, alpha: 0.85, life: 0.44, rate,
          });
          spawn({
            tex: "slash_arc", x: fx, y: fy, rot: ang + PI * 0.5,
            sx0: 0.45, sx1: 0.88, sy0: 0.42, sy1: 0.78,
            tint: COL.cyan, alpha: 0.95, delay: 0.08, life: 0.32, rate,
          });
          spawn({
            tex: "flare", x: fx, y: fy, rot: ang + PI * 0.4,
            sx0: 0.3, sx1: 0.95, sy0: 0.2, sy1: 0.35,
            tint: COL.ivory, alpha: 0.85, delay: 0.14, life: 0.24, rate,
          });
          break;
        }

        case "SHIELD": {
          // 光镜甲 / 玄钢甲：旋转八星法阵 + 涟漪脉冲 + 弹反刀弧与电弧
          const iron = ev.card?.def?.id === "renwang" || label.includes("玄钢");
          const cMain = iron ? COL.gold : COL.cyan;
          spawn({
            tex: "magic_orb", x: u, y: v, s0: 0.45, s1: 1.05, vrot: 2.2,
            tint: cMain, alpha: 0.82, life: 0.62, rate,
          });
          spawn({
            tex: "light_ring", x: u, y: v, s0: 0.32, s1: 1.15, vrot: -1.8,
            tint: cMain, alpha: 0.62, life: 0.56, rate,
          });
          spawn({
            tex: "slash_arc", x: u - dx * 42, y: v - dy * 42, rot: ang + PI * 0.5,
            s0: 0.5, s1: 0.98, tint: COL.ivory, alpha: 0.9, delay: 0.22, life: 0.32, rate,
          });
          if (!iron) {
            spawn({
              tex: "spark_arc", x: u, y: v, s0: 0.52, s1: 0.95, rot: rand(0, TAU), vrot: 2.5,
              tint: COL.cyan, alpha: 0.78, delay: 0.2, life: 0.34, rate,
            });
          } else {
            spawn({
              tex: "circle_ring", x: u, y: v, s0: 0.35, s1: 1.12,
              tint: COL.brass, alpha: 0.88, delay: 0.22, life: 0.36, rate,
            });
          }
          break;
        }

        case "NULLIFY": {
          // 反制截断：施放舰星阵亮起 + 中央双层月刃垂直劈裂 + 电弧碎星
          spawn({
            tex: "magic_orb", x, y, s0: 0.35, s1: 0.85, vrot: 3.5,
            tint: COL.cyan, alpha: 0.82, life: 0.52, rate,
          });
          spawnBeam(x, y, mid[0], mid[1] - 78, {
            tex: "trace", thick: 20, tint: COL.cyan, alpha: 0.78, delay: 0.16, life: 0.28, rate,
          });
          spawn({
            tex: "slash_crescent", x: mid[0], y: mid[1], rot: -0.18,
            sx0: 0.65, sx1: 1.15, sy0: 0.45, sy1: 1.65,
            tint: COL.cyan, alpha: 0.95, delay: 0.24, life: 0.32, rate,
          });
          spawn({
            tex: "slash_crescent", x: mid[0], y: mid[1], rot: -0.18,
            sx0: 0.32, sx1: 0.6, sy0: 0.45, sy1: 1.55,
            tint: COL.ivory, alpha: 0.95, delay: 0.25, life: 0.24, rate,
          });
          spawn({
            tex: "flare", x: mid[0], y: mid[1], rot: PI * 0.5,
            sx0: 0.4, sx1: 1.65, sy0: 0.22, sy1: 0.45,
            tint: COL.ivory, alpha: 0.92, delay: 0.3, life: 0.28, rate,
          });
          spawn({
            tex: "spark_arc", x: mid[0], y: mid[1], s0: 0.4, s1: 1.08, rot: rand(0, TAU),
            tint: COL.cyan, alpha: 0.82, delay: 0.3, life: 0.36, rate,
          });
          for (let i = 0; i < 6; i++) {
            const a = rand(0, TAU);
            spawn({
              tex: "star", x: mid[0], y: mid[1],
              vx: Math.cos(a) * rand(80, 210), vy: Math.sin(a) * rand(80, 210), drag: 0.92,
              s0: 0.24, s1: 0.06, vrot: rand(-5, 5),
              tint: i % 2 ? COL.cyan : COL.gold, alpha: 0.9, delay: 0.31, life: 0.42, rate,
            });
          }
          break;
        }

        case "METEOR": {
          // 流星雨：多颗错落斜掠的炽热火流与陨击爆破烟环
          const dur = 1.68;
          for (let i = 0; i < 12; i++) {
            const dly = 0.22 + (i * 0.095);
            const tx = width * (0.1 + 0.8 * ((i * 23 + 7) % 13) / 13);
            const ty = height * (0.28 + 0.52 * ((i * 11 + 3) % 11) / 11);
            const sx = tx + 240;
            const sy = ty - 300;
            const mang = Math.atan2(ty - sy, tx - sx);
            // 陨石高速拖尾
            spawn({
              tex: "trace", x: sx, y: sy,
              vx: (tx - sx) / 0.28, vy: (ty - sy) / 0.28,
              rot: mang + PI * 0.5,
              sx0: 0.35, sx1: 0.14, sy0: 1.05, sy1: 1.35,
              tint: COL.amber, alpha: 0.82, fadeIn: 0.08, fadeOut: 0.3,
              delay: dly, life: 0.28, rate,
            });
            spawn({
              tex: "fire_a", x: sx, y: sy,
              vx: (tx - sx) / 0.28, vy: (ty - sy) / 0.28,
              s0: 0.22, s1: 0.38, vrot: 4,
              tint: COL.gold, alpha: 0.88, delay: dly, life: 0.28, rate,
            });
            // 每 2 颗触发一次完整陨击小爆破，保证炫目但帧率稳如磐石
            if (i % 2 === 0) {
              spawnExplosion(tx, ty, {
                power: 0.78, delay: dly + 0.27, rate,
                mainCol: COL.amber, subCol: COL.crimson, ringCol: COL.gold,
                smokeCnt: 3, fireCnt: 4,
              });
            } else {
              spawn({
                tex: "scorch", x: tx, y: ty, s0: 0.2, s1: 0.72,
                tint: COL.amber, alpha: 0.82, delay: dly + 0.27, life: 0.3, rate,
              });
            }
          }
          break;
        }

        case "WAVE": {
          // 敌群突袭：赤红雷达跃迁波 + 编队掠过喷流尾焰
          const dur = 1.32;
          spawn({
            tex: "light_ring", x: mid[0], y: mid[1],
            sx0: 0.4, sx1: 3.1, sy0: 0.28, sy1: 2.0, vrot: 1.8,
            tint: COL.crimson, alpha: 0.62, life: 0.95, rate,
          });
          spawn({
            tex: "circle_ring", x: mid[0], y: mid[1],
            sx0: 0.3, sx1: 3.4, sy0: 0.2, sy1: 2.2,
            tint: COL.vermilion, alpha: 0.72, delay: 0.14, life: 0.75, rate,
          });
          for (const d of [-1, 0, 1]) {
            const sy = mid[1] + d * 94 - 55;
            const dly = 0.26 * dur + Math.abs(d) * 0.08;
            spawn({
              tex: "trace", x: -80, y: sy,
              vx: 1950, vy: 165, rot: 0.08 + PI * 0.5,
              sx0: 0.55, sx1: 0.25, sy0: 1.8, sy1: 2.1,
              tint: COL.crimson, alpha: 0.78, delay: dly, life: 0.68, rate,
            });
            spawn({
              tex: "flare", x: width * 0.5, y: mid[1] + d * 80,
              sx0: 0.3, sx1: 2.2, sy0: 0.18, sy1: 0.38,
              tint: COL.amber, alpha: 0.68, delay: dly + 0.28, life: 0.3, rate,
            });
          }
          break;
        }

        case "DUEL": {
          // 单挑对波：双炮对轰 + 中点持续电弧炫光剧烈角力 + 终结金环爆裂
          const dur = 1.02;
          const mx = (x + u) * 0.5;
          const my = (y + v) * 0.5;
          spawnMuzzle(x, y, ang, COL.crimson, 0.7, 0.14, rate, true);
          spawnMuzzle(u, v, ang + PI, COL.cyan, 0.7, 0.14, rate, true);
          spawnBeam(x + dx * 20, y + dy * 20, mx, my, {
            tex: "trace", thick: 34, tint: COL.crimson, alpha: 0.9, delay: 0.16, life: 0.52, rate,
          });
          spawnBeam(u - dx * 20, v - dy * 20, mx, my, {
            tex: "trace", thick: 34, tint: COL.cyan, alpha: 0.9, delay: 0.16, life: 0.52, rate,
          });
          // 角力火花电弧
          for (let i = 0; i < 4; i++) {
            const dly = 0.22 + i * 0.11;
            spawn({
              tex: "spark_arc", x: mx + rand(-14, 14), y: my + rand(-14, 14),
              s0: 0.42, s1: 0.95, rot: rand(0, TAU), vrot: rand(-4, 4),
              tint: i % 2 ? COL.cyan : COL.crimson, alpha: 0.85, delay: dly, life: 0.18, rate,
            });
            spawn({
              tex: "flare", x: mx, y: my, rot: rand(-0.5, 0.5),
              sx0: 0.5, sx1: 1.45, sy0: 0.25, sy1: 0.45,
              tint: COL.gold, alpha: 0.88, delay: dly, life: 0.16, rate,
            });
          }
          spawnExplosion(mx, my, {
            power: 1.25, delay: 0.67 * dur, rate,
            mainCol: COL.gold, subCol: COL.amber, ringCol: COL.gold,
            smokeCnt: 4, fireCnt: 5,
          });
          break;
        }

        case "LOCK": {
          // 禁航锁定：黄铜四向星芒准星旋紧 + 八星锁环 + 锚定冲击波
          const dur = 0.94;
          spawn({
            tex: "magic_lock", x: u, y: v, s0: 1.6, s1: 0.85, vrot: 2.6,
            tint: COL.gold, alpha: 0.9, life: 0.82, rate,
          });
          spawn({
            tex: "magic_orb", x: u, y: v, s0: 1.4, s1: 0.92, vrot: -1.8,
            tint: COL.brass, alpha: 0.72, delay: 0.1, life: 0.75, rate,
          });
          spawn({
            tex: "circle_ring", x: u, y: v, s0: 0.2, s1: 1.32,
            tint: COL.gold, alpha: 0.9, delay: 0.38 * dur, life: 0.42, rate,
          });
          spawn({
            tex: "flare", x: u, y: v, sx0: 0.3, sx1: 1.3, sy0: 0.2, sy1: 0.42,
            tint: COL.ivory, alpha: 0.88, delay: 0.38 * dur, life: 0.28, rate,
          });
          break;
        }

        case "SWAP": {
          // 调换：双星门旋涡对旋 + 星尘流光交换
          const dur = 0.95;
          for (const [px, py, sgn] of [[x, y, 1], [u, v, -1]]) {
            spawn({
              tex: "twirl", x: px, y: py, s0: 0.32, s1: 0.92, vrot: sgn * 5.2,
              tint: COL.gold, alpha: 0.84, life: 0.78, rate,
            });
            spawn({
              tex: "magic_orb", x: px, y: py, s0: 0.3, s1: 0.82, vrot: -sgn * 2.5,
              tint: COL.brass, alpha: 0.65, life: 0.76, rate,
            });
          }
          for (let i = 0; i < 6; i++) {
            const dly = 0.18 + i * 0.06;
            const rev = i % 2 === 1;
            const sx = rev ? u : x;
            const sy = rev ? v : y;
            const tx = rev ? x : u;
            const ty = rev ? y : v;
            spawn({
              tex: "star", x: sx, y: sy,
              vx: (tx - sx) / 0.45, vy: (ty - sy) / 0.45 + (rev ? 75 : -75),
              ay: rev ? -320 : 320,
              s0: 0.28, s1: 0.1, vrot: 6, tint: COL.gold, alpha: 0.88,
              delay: dly, life: 0.45, rate,
            });
          }
          break;
        }

        case "GARDEN": {
          // 全舰休整：中央巨大松石绿星阵 + 逐舰柔和维修暖雾与光环
          const dur = 1.38;
          spawn({
            tex: "magic_orb", x: mid[0], y: mid[1], s0: 0.5, s1: 2.35, vrot: 1.1,
            tint: COL.jade, alpha: 0.78, life: 1.2, rate,
          });
          spawn({
            tex: "light_ring", x: mid[0], y: mid[1], s0: 0.4, s1: 2.6, vrot: -0.9,
            tint: COL.deepJade, alpha: 0.52, life: 1.15, rate,
          });
          const ships = (h.players || []).filter((p) => p && p.alive !== false);
          ships.forEach((p, idx) => {
            const [sx, sy] = center(p.seat ?? idx);
            const dly = (0.28 + idx * 0.11) * dur;
            spawnBeam(mid[0], mid[1], sx, sy, {
              tex: "trace", thick: 18, tint: COL.jade, alpha: 0.72, delay: dly - 0.14, life: 0.3, rate,
            });
            spawn({
              tex: "circle_halo", x: sx, y: sy, s0: 0.28, s1: 1.02,
              tint: COL.jade, alpha: 0.85, delay: dly, life: 0.52, rate,
            });
            for (let j = 0; j < 3; j++) {
              spawn({
                tex: "flame_wisp", x: sx + rand(-26, 26), y: sy + 18,
                vy: rand(-78, -42), s0: 0.2, s1: 0.52, rot: rand(-0.4, 0.4),
                tint: j === 0 ? COL.gold : COL.jade, alpha: 0.7,
                delay: dly + j * 0.05, life: 0.55, rate,
              });
            }
          });
          break;
        }

        case "SCAN": {
          // 探测补给 / 调仓：双次星象扫描锁环 + 钴青/金耀斑
          spawn({
            tex: "light_ring", x: u, y: v, s0: 0.28, s1: 1.15, vrot: 3.4,
            tint: COL.cyan, alpha: 0.75, life: 0.58, rate,
          });
          spawn({
            tex: "magic_lock", x: u, y: v, s0: 0.95, s1: 0.38, vrot: -4.2,
            tint: COL.gold, alpha: 0.85, delay: 0.12, life: 0.44, rate,
          });
          spawn({
            tex: "star", x: u, y: v, s0: 0.18, s1: 0.65, vrot: 2.5,
            tint: COL.ivory, alpha: 0.85, delay: 0.24, life: 0.32, rate,
          });
          break;
        }

        case "TETHER": {
          // 拆毁 / 掠夺 / 电磁拆甲：牵引电弧索 + 中点光刃劈断
          const dur = 0.88;
          const elec = /电磁/.test(label) || ex.mode === "iceblade";
          const breaks = elec || ev.to < 0 || /拆毁/.test(label) || ex.mode === "dismantle";
          const cCol = elec ? COL.cyan : COL.gold;
          spawnBeam(x, y, u, v, {
            tex: "spark_bolt", thick: elec ? 52 : 34, tint: cCol, alpha: 0.88, delay: 0.16, life: 0.45, rate,
          });
          if (breaks) {
            const mx = (x + u) * 0.5;
            const my = (y + v) * 0.5;
            spawn({
              tex: "slash_crescent", x: mx, y: my, rot: ang + 0.6,
              s0: 0.45, s1: 1.05, tint: cCol, alpha: 0.92, delay: 0.58 * dur, life: 0.28, rate,
            });
            spawn({
              tex: "spark_arc", x: mx, y: my, s0: 0.4, s1: 1.02, rot: rand(0, TAU),
              tint: cCol, alpha: 0.85, delay: 0.58 * dur, life: 0.34, rate,
            });
            spawn({
              tex: "debris", x: mx, y: my, s0: 0.3, s1: 0.82, vrot: 3,
              tint: COL.gold, alpha: 0.8, delay: 0.58 * dur, life: 0.42, rate,
            });
          } else {
            spawn({
              tex: "twirl", x: u, y: v, s0: 0.25, s1: 0.72, vrot: 5,
              tint: COL.cyan, alpha: 0.78, delay: 0.2, life: 0.52, rate,
            });
          }
          break;
        }

        case "OVERLOAD": {
          // 蓄能：金色能量旋涡内吸 + 高压电弧 + 蓄满震波
          const dur = 0.8;
          spawn({
            tex: "twirl", x: u, y: v, s0: 1.15, s1: 0.28, vrot: 7.2,
            tint: COL.gold, alpha: 0.86, life: 0.58, rate,
          });
          spawn({
            tex: "spark_arc", x: u, y: v, s0: 0.45, s1: 0.92, rot: rand(0, TAU), vrot: 3,
            tint: COL.amber, alpha: 0.82, delay: 0.15, life: 0.45, rate,
          });
          spawn({
            tex: "circle_ring", x: u, y: v, s0: 0.2, s1: 1.15,
            tint: COL.gold, alpha: 0.92, delay: 0.64 * dur, life: 0.34, rate,
          });
          spawn({
            tex: "flare", x: u, y: v, sx0: 0.35, sx1: 1.45, sy0: 0.2, sy1: 0.45,
            tint: COL.ivory, alpha: 0.92, delay: 0.64 * dur, life: 0.26, rate,
          });
          break;
        }

        case "HEAL": {
          // 维修：松石绿八星法阵 + 柔和上升暖光与星芒
          spawn({
            tex: "magic_orb", x: u, y: v, s0: 0.35, s1: 1.05, vrot: 1.8,
            tint: COL.jade, alpha: 0.84, life: 0.78, rate,
          });
          spawn({
            tex: "circle_halo", x: u, y: v, s0: 0.22, s1: 1.12,
            tint: COL.jade, alpha: 0.78, delay: 0.08, life: 0.62, rate,
          });
          for (let i = 0; i < 5; i++) {
            spawn({
              tex: i % 2 ? "flame_wisp" : "star",
              x: u + rand(-34, 34), y: v + rand(-6, 28),
              vy: rand(-85, -45), s0: 0.22, s1: 0.46, vrot: rand(-2, 2),
              tint: i === 0 ? COL.gold : COL.jade, alpha: 0.82,
              delay: i * 0.06, life: 0.62, rate,
            });
          }
          break;
        }

        case "HURT": {
          // 独立受击补强（如直伤/反伤）
          spawnExplosion(u, v, {
            power: 0.72, delay: 0, rate, dir: ang,
            mainCol: COL.amber, subCol: COL.crimson, ringCol: COL.amber,
            smokeCnt: 2, fireCnt: 3,
          });
          break;
        }

        case "STAMP": {
          // 装配/招牌技发动印记
          spawn({
            tex: "magic_orb", x: u, y: v, s0: 0.42, s1: 0.92, vrot: 2.4,
            tint, alpha: 0.76, life: 0.56, rate,
          });
          spawn({
            tex: "circle_ring", x: u, y: v, s0: 0.22, s1: 1.0,
            tint, alpha: 0.82, life: 0.42, rate,
          });
          break;
        }

        case "DEATH": {
          // 战舰分阶段连环殉爆 + 主堆体积大爆破
          const dur = 1.85;
          const pts = [[-42, -12, 0.06], [35, 17, 0.17], [-7, 23, 0.28]];
          for (const [ox, oy, nt] of pts) {
            spawnExplosion(u + ox, v + oy, {
              power: 0.72, delay: nt * dur, rate,
              mainCol: COL.amber, subCol: COL.crimson, ringCol: COL.gold,
              smokeCnt: 3, fireCnt: 4,
            });
            spawn({
              tex: "spark_arc", x: u + ox, y: v + oy, s0: 0.35, s1: 0.82, rot: rand(0, TAU),
              tint: COL.cyan, alpha: 0.75, delay: nt * dur, life: 0.26, rate,
            });
          }
          // 0.41s 主核爆破
          spawnExplosion(u, v, {
            power: 1.75, delay: 0.41 * dur, rate,
            mainCol: COL.amber, subCol: COL.crimson, ringCol: COL.gold,
            smokeCnt: 8, fireCnt: 10,
          });
          // 额外扩散大烟圈与二段冲击波
          spawn({
            tex: "smoke_ring", layer: "smoke", x: u, y: v,
            s0: 0.35, s1: 2.35, rot: rand(0, TAU), vrot: 0.4,
            tint: COL.smokeDark, alpha: 0.48, delay: 0.44 * dur, life: 0.88, rate,
          });
          spawn({
            tex: "circle_ring", x: u, y: v, s0: 0.25, s1: 2.45,
            tint: COL.crimson, alpha: 0.82, delay: 0.45 * dur, life: 0.62, rate,
          });
          break;
        }
      }
    }

    function update(dt, state) {
      if (!ready || !app) return;
      const hidden = Boolean(state?.overlayOpen);
      if (viewCanvas) {
        viewCanvas.style.opacity = hidden ? "0" : "1";
      }
      if (hidden) return;

      const sdx = state?.shakeX || 0;
      const sdy = state?.shakeY || 0;
      root.position.set(sdx, sdy);

      const time = state?.time || 0;

      // 1) 更新 4 艘战舰常驻微光氛围（严格克制，保留复古星图静谧底色）
      const ships = state?.ships;
      if (ships && shipAmbient.length === 4) {
        for (let i = 0; i < 4; i++) {
          const info = ships[i];
          const amb = shipAmbient[i];
          if (!info || !info.alive) {
            amb.turnRing.visible = false;
            amb.chargeTwirl.visible = false;
            amb.engineGlow.visible = false;
            amb.shieldHalo.visible = false;
            continue;
          }
          const { x, y, ang, size, isTurn, charged, hasShield, hp, maxHp } = info;
          const sc = (size || 128) / 192;

          // 当前行动舰：柔和旋转黄铜八星轨道环
          if (isTurn) {
            amb.turnRing.visible = true;
            amb.turnRing.position.set(x, y);
            amb.turnRing.rotation = time * 0.42;
            const pulse = 1 + Math.sin(time * 3.1) * 0.04;
            amb.turnRing.scale.set(sc * 1.18 * pulse);
            amb.turnRing.alpha = 0.24 + Math.sin(time * 3.1) * 0.06;
          } else {
            amb.turnRing.visible = false;
          }

          // 蓄能状态：缓慢旋转暖琥珀星环
          if (charged) {
            amb.chargeTwirl.visible = true;
            amb.chargeTwirl.position.set(x, y);
            amb.chargeTwirl.rotation = -time * 2.2;
            amb.chargeTwirl.scale.set(sc * (0.98 + Math.sin(time * 5.2) * 0.06));
            amb.chargeTwirl.alpha = 0.46 + Math.sin(time * 5.2) * 0.1;
          } else {
            amb.chargeTwirl.visible = false;
          }

          // 舰尾引擎呼吸微光
          const tx = x - Math.cos(ang || 0) * (size || 128) * 0.43;
          const ty = y - Math.sin(ang || 0) * (size || 128) * 0.43;
          amb.engineGlow.visible = true;
          amb.engineGlow.position.set(tx, ty);
          const ep = 0.85 + Math.sin(time * 12 + i * 2.1) * 0.15;
          amb.engineGlow.scale.set(sc * 0.36 * ep);
          amb.engineGlow.tint = hp <= 1 ? COL.amber : COL.cyan;
          amb.engineGlow.alpha = 0.34;

          // 护甲微弱反光护罩
          if (hasShield) {
            amb.shieldHalo.visible = true;
            amb.shieldHalo.position.set(x, y);
            amb.shieldHalo.scale.set(sc * 1.06);
            amb.shieldHalo.alpha = 0.13 + Math.sin(time * 2.5 + i) * 0.04;
          } else {
            amb.shieldHalo.visible = false;
          }

          // 低血战损：间歇冒出一缕真实体积黑烟与零星火点
          if (hp <= 1 || (maxHp >= 4 && hp <= 2 && Math.random() < 0.35)) {
            amb.damageTimer -= dt;
            if (amb.damageTimer <= 0) {
              amb.damageTimer = hp <= 1 ? rand(0.18, 0.34) : rand(0.42, 0.72);
              spawn({
                tex: "smoke_a", layer: "smoke",
                x: x + rand(-18, 18), y: y + rand(-12, 12),
                vx: rand(-14, 14), vy: rand(-34, -18), drag: 0.96,
                s0: 0.14, s1: 0.42, rot: rand(0, TAU), vrot: rand(-1.2, 1.2),
                tint: COL.smokeDark, alpha: 0.36, fadeIn: 0.15, fadeOut: 0.5,
                life: 0.78, rate: 1,
              });
              if (hp <= 1 && Math.random() < 0.55) {
                spawn({
                  tex: "fire_a",
                  x: x + rand(-16, 16), y: y + rand(-10, 10),
                  vx: rand(-18, 18), vy: rand(-40, -16),
                  s0: 0.12, s1: 0.24, rot: rand(0, TAU),
                  tint: COL.amber, alpha: 0.62, life: 0.28, rate: 1,
                });
              }
            }
          }
        }
      }

      // 2) 推进动态发射器（导弹尾焰 / 烈焰流）
      for (let i = emitters.length - 1; i >= 0; i--) {
        const em = emitters[i];
        em.t += dt * em.rate;
        const nt = em.t / em.dur;
        em.step(nt, dt);
        if (nt >= 1) emitters.splice(i, 1);
      }

      // 3) 推进所有活跃精灵粒子
      for (let i = active.length - 1; i >= 0; i--) {
        const p = active[i];
        if (p.delay > 0) {
          p.delay -= dt * p.rate;
          if (p.delay <= 0) {
            p.sp = borrowSprite(p.tex, p.layer);
            if (!p.sp) {
              active.splice(i, 1);
              continue;
            }
            p.sp.anchor.set(p.anchorX, p.anchorY);
            p.sp.tint = p.tint;
          } else {
            continue;
          }
        }

        const stepDt = dt * p.rate;
        p.t += stepDt;
        const q = p.t / p.life;
        if (q >= 1) {
          releaseItem(p);
          active.splice(i, 1);
          continue;
        }

        const damp = p.drag < 1 ? Math.pow(p.drag, stepDt * 60) : 1;
        p.vx = (p.vx + p.ax * stepDt) * damp;
        p.vy = (p.vy + p.ay * stepDt) * damp;
        p.x += p.vx * stepDt;
        p.y += p.vy * stepDt;
        p.rot += p.vrot * stepDt;

        const eq = p.ease === "linear" ? q : p.ease === "out2" ? easeOut2(q) : easeOut3(q);
        const sx = mix(p.sx0, p.sx1, eq);
        const sy = mix(p.sy0, p.sy1, eq);

        let aMul = 1;
        if (p.fadeIn > 0 && q < p.fadeIn) aMul = q / p.fadeIn;
        else if (q > p.fadeOut) aMul = clamp01((1 - q) / Math.max(0.01, 1 - p.fadeOut));

        const sp = p.sp;
        sp.position.set(p.x, p.y);
        sp.rotation = p.rot;
        sp.scale.set(sx, sy);
        sp.alpha = p.alpha * aMul;
      }

      app.render();
    }

    function clear() {
      emitters.length = 0;
      incoming.clear();
      for (let i = active.length - 1; i >= 0; i--) {
        releaseItem(active[i]);
      }
      active.length = 0;
      for (const amb of shipAmbient) {
        amb.turnRing.visible = false;
        amb.chargeTwirl.visible = false;
        amb.engineGlow.visible = false;
        amb.shieldHalo.visible = false;
      }
      if (ready && app) app.render();
    }

    init();

    return {
      trigger,
      update,
      clear,
      isReady: () => ready && !failed,
      hasActive: () => active.length > 0 || emitters.length > 0,
    };
  }

  return { create };
})();
