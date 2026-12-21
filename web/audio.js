// 低延迟 Web Audio 音效引擎，与原生安卓 SoundPool 共用同一套合成 WAV 资源。
const GameAudio = (() => {
  const PENTATONIC = [1.0, 1.122, 1.26, 1.498, 1.682, 2.0, 2.245, 2.52];
  const NAMES = [
    "select", "invalid", "pop", "rocket", "bomb", "orb", "land", "tile_ok",
    "card", "slash", "dodge", "stamp", "heal", "hurt", "win", "laser", "shield",
    "g_shoot", "g_splat", "g_plastic", "g_metal", "g_ice", "g_chomp", "g_sun",
    "g_hybrid", "g_paper", "g_mower"
  ];
  let ctx = null;
  let loaded = false;
  const buffers = {};
  let soundOn = localStorage.getItem("ym_sound") !== "0";

  function ensure() {
    if (!ctx) {
      const AC = window.AudioContext || window.webkitAudioContext;
      if (AC) ctx = new AC();
    }
    if (ctx && ctx.state === "suspended") ctx.resume().catch(() => {});
    if (ctx && !loaded) {
      loaded = true;
      for (const n of NAMES) {
        fetch(`audio/sfx_${n}.wav`)
          .then((r) => r.arrayBuffer())
          .then((ab) => ctx.decodeAudioData(ab))
          .then((buf) => { buffers[n] = buf; })
          .catch(() => {});
      }
    }
  }

  function play(name, vol = 0.85, rate = 1.0) {
    if (!soundOn) return;
    ensure();
    if (!ctx || !buffers[name]) return;
    const src = ctx.createBufferSource();
    src.buffer = buffers[name];
    src.playbackRate.value = Math.max(0.5, Math.min(2.6, rate));
    const g = ctx.createGain();
    g.gain.value = vol;
    src.connect(g).connect(ctx.destination);
    src.start();
  }

  return {
    unlock: ensure,
    isOn: () => soundOn,
    toggle: () => {
      soundOn = !soundOn;
      localStorage.setItem("ym_sound", soundOn ? "1" : "0");
      if (soundOn) play("select", 0.7);
      return soundOn;
    },
    select: () => play("select", 0.7),
    invalid: () => play("invalid", 0.75),
    popCombo: (c) => play("pop", 0.85, PENTATONIC[Math.max(0, Math.min(PENTATONIC.length - 1, c))]),
    rocket: () => play("rocket", 0.85, 1),
    bomb: () => play("bomb", 0.92, 0.96),
    orb: () => play("orb", 0.88, 1),
    land: () => play("land", 0.25, 0.95 + Math.random() * 0.14),
    tileOk: (s) => play("tile_ok", 0.8, PENTATONIC[s % 8] * 0.9),
    card: () => play("card", 0.75, 0.95 + Math.random() * 0.12),
    slash: () => play("slash", 0.9, 1),
    dodge: () => play("dodge", 0.82, 1),
    stamp: () => play("stamp", 0.95, 0.96),
    heal: () => play("heal", 0.85, 1),
    hurt: () => play("hurt", 0.9, 1),
    win: () => play("win", 0.88, 1),
    laser: () => play("laser", 0.86, 0.95 + Math.random() * 0.12),
    shield: () => play("shield", 0.84, 1),
    // 《植灵庭院》专属材质音效（带 ±6% 随机音高防听觉疲劳）
    gShoot: () => play("g_shoot", 0.62, 0.94 + Math.random() * 0.12),
    gSplat: () => play("g_splat", 0.65, 0.92 + Math.random() * 0.16),
    gPlastic: () => play("g_plastic", 0.72, 0.93 + Math.random() * 0.14),
    gMetal: () => play("g_metal", 0.78, 0.92 + Math.random() * 0.16),
    gIce: () => play("g_ice", 0.72, 0.94 + Math.random() * 0.12),
    gChomp: () => play("g_chomp", 0.56, 0.90 + Math.random() * 0.20),
    gSun: () => play("g_sun", 0.76, 0.96 + Math.random() * 0.08),
    gHybrid: () => play("g_hybrid", 0.88, 1.0),
    gPaper: () => play("g_paper", 0.84, 0.96 + Math.random() * 0.08),
    gMower: () => play("g_mower", 0.86, 1.0),
  };
})();
