// 《植灵庭院 · 奇植合演》v3.1 平衡精调版：
// 四大流派反超模定位互补 + 两章 6 关渐进解锁 + 专属关卡事件 + 无尽三选一赐福
window.GardenData = (() => {
  const GRID = {
    rows: 5,
    cols: 9,
    x0: 218,
    y0: 150,
    cellW: 100,
    cellH: 106,
    width: 1280,
    height: 720,
    mowerX: 168,
    spawnX: 1236,
    loseX: 106,
  };

  function cellCenter(row, col) {
    return {
      x: GRID.x0 + col * GRID.cellW + GRID.cellW * 0.5,
      y: GRID.y0 + row * GRID.cellH + GRID.cellH * 0.80,
    };
  }

  // =========================================================================
  // 1. 四大流派严格平衡奇植表（单格性价比、射程、弱点与分工互补，绝无一家独大！）
  // - 古风：经济、前排承伤与危机救场爆发
  // - 自然：全屏最稳的单体/持续性价比 DPS
  // - 魔法：减速控场、邻格续航与短手扇形控线
  // - 科技：中程绕盾连锁与精准破甲，单挑持续 DPS 偏低
  // =========================================================================
  const PLANTS = {
    sunflower: {
      id: "sunflower", name: "司晨灯笼莲", short: "灯笼莲", cost: 50, cd: 6.5, hp: 300,
      style: "古风", role: "sun", sunVal: 25, sunInterval: 11.0, firstSun: 4.0,
      swayFreq: 1.9, desc: "【古风·经济】弯枝悬灯产 25 星露；可与弹丸芽/水母兰杂交",
      badgeColor: "#e8a825",
    },
    peashooter: {
      id: "peashooter", name: "翡翠弹丸芽", short: "弹丸芽", cost: 100, cd: 5.5, hp: 300,
      style: "自然", role: "shooter", dmg: 24, fireInterval: 1.38, burst: 1, proj: "pea",
      swayFreq: 2.35, desc: "【自然·主射】全屏最稳单体输出；可与灯笼莲/镇岳石/电弧苇杂交",
      badgeColor: "#48a652",
    },
    wallnut: {
      id: "wallnut", name: "青苔镇岳石", short: "镇岳石", cost: 50, cd: 14.0, hp: 3600,
      style: "古风", role: "wall", swayFreq: 1.35,
      desc: "【古风·盾墙】高耐久古庭石灵；可与红莲炮/弹丸芽叠种进化",
      badgeColor: "#6a7d72",
    },
    snowpea: {
      id: "snowpea", name: "霜铃水母兰", short: "水母兰", cost: 175, cd: 7.5, hp: 300,
      style: "魔法", role: "shooter", dmg: 20, fireInterval: 1.48, burst: 1, proj: "ice", slowDur: 4.5,
      swayFreq: 2.0, desc: "【魔法·控场】全屏减速冰星；脆化铜壶护甲并令发条卡顿",
      badgeColor: "#3a94c8",
    },
    repeater: {
      id: "repeater", name: "青铜电弧苇", short: "电弧苇", cost: 175, cd: 7.5, hp: 300,
      style: "科技", role: "lightning", dmg: 18, fireInterval: 1.72, chainCount: 3, rangePx: 390,
      swayFreq: 2.2, desc: "【科技·绕盾】中程连锁闪电跳跃 3 敌、无视雨伞，但射程较短且单体偏弱",
      badgeColor: "#28989c",
    },
    cherry: {
      id: "cherry", name: "星爆红莲炮", short: "红莲炮", cost: 150, cd: 26.0, hp: 9999,
      style: "古风", role: "bomb", fuse: 0.68, dmg: 1450, radius: 165,
      swayFreq: 6.2, desc: "【古风·救场】3×3 绯红莲爆解围；叠种镇岳石进化「赤炎龙首壁」",
      badgeColor: "#d63038",
    },

    // --- 6 组跨流派平衡杂交体（有强项必有代价/局限，避免无脑通解！） ---
    hybrid_sunpea: {
      id: "hybrid_sunpea", name: "曜阳浮灯炮", short: "浮灯炮", cost: 0, cd: 0, hp: 420,
      hybrid: true, style: "古风×自然", role: "hybrid_sun_shooter",
      dmg: 25, fireInterval: 1.44, burst: 1, proj: "sun", bounce: 1,
      sunVal: 25, sunInterval: 12.2, firstSun: 4.5,
      swayFreq: 2.4, desc: "【古风×自然】省格全能：温和产露 + 晨光丸命中弹射 1 次（65%伤）",
      badgeColor: "#e6a41c",
    },
    hybrid_frostrep: {
      id: "hybrid_frostrep", name: "极光雷霜塔", short: "雷霜塔", cost: 0, cd: 0, hp: 460,
      hybrid: true, style: "魔法×科技", role: "lightning_frost",
      dmg: 22, fireInterval: 1.78, chainCount: 3, slowDur: 3.4, rangePx: 430,
      swayFreq: 2.1, desc: "【魔法×科技】中程冰雷控场：冻结连锁 3 敌并过载破甲，需配输出位收割",
      badgeColor: "#36a6e6",
    },
    hybrid_lavawall: {
      id: "hybrid_lavawall", name: "赤炎龙首壁", short: "龙首壁", cost: 0, cd: 0, hp: 4200,
      hybrid: true, style: "古风×魔法", role: "wall_dragon",
      breathDmg: 34, breathInterval: 2.85, breathRange: 195, reflectDps: 22,
      deathBombDmg: 680, deathBombRadius: 135,
      swayFreq: 1.65, desc: "【古风×魔法】短手前排堡垒：近距 1.9 格扇形龙息（融冰暴击但解冻）+ 小型破壳爆",
      badgeColor: "#d63b22",
    },
    hybrid_icesun: {
      id: "hybrid_icesun", name: "月华甘露莲", short: "甘露莲", cost: 0, cd: 0, hp: 420,
      hybrid: true, style: "古风×魔法", role: "sun_frost", sunVal: 35, sunInterval: 11.4, firstSun: 3.8,
      auraInterval: 4.8, auraRadius: 170, auraSlow: 3.2, healAmt: 90,
      swayFreq: 1.85, desc: "【古风×魔法】后勤核心：产 35 霜露 + 周期寒雾减速并修复邻格 3×3 植物",
      badgeColor: "#50b4e4",
    },
    hybrid_magpulse: {
      id: "hybrid_magpulse", name: "星轨电磁弩", short: "电磁弩", cost: 0, cd: 0, hp: 440,
      hybrid: true, style: "自然×科技", role: "shooter",
      dmg: 28, fireInterval: 1.65, burst: 1, proj: "mag", pierceCount: 2,
      swayFreq: 2.3, desc: "【自然×科技】精准破盾狙击：贯穿 2 敌（次伤65%）并 1.65× 重创金属伞盾，射速较慢",
      badgeColor: "#8a52d4",
    },
    hybrid_thornwall: {
      id: "hybrid_thornwall", name: "重甲棘刺堡", short: "棘刺堡", cost: 0, cd: 0, hp: 3900,
      hybrid: true, style: "古风×自然", role: "wall_shooter",
      dmg: 18, fireInterval: 1.62, burst: 1, proj: "pea", rangePx: 300,
      swayFreq: 1.6, desc: "【古风×自然】抗线反打：高耐久前排兼顾中近程 3 格单发刺弹压制",
      badgeColor: "#3e8c58",
    },
  };

  const CARD_ORDER = ["sunflower", "peashooter", "wallnut", "snowpea", "repeater", "cherry"];

  const HYBRIDS = [
    { a: "sunflower", b: "peashooter", result: "hybrid_sunpea", extraCost: 75, hint: "叠种融合 → 曜阳浮灯炮" },
    { a: "wallnut", b: "peashooter", result: "hybrid_thornwall", extraCost: 75, hint: "叠种融合 → 重甲棘刺堡" },
    { a: "sunflower", b: "snowpea", result: "hybrid_icesun", extraCost: 100, hint: "叠种融合 → 月华甘露莲" },
    { a: "snowpea", b: "repeater", result: "hybrid_frostrep", extraCost: 125, hint: "叠种融合 → 极光雷霜塔" },
    { a: "peashooter", b: "repeater", result: "hybrid_magpulse", extraCost: 125, hint: "叠种融合 → 星轨电磁弩" },
    { a: "wallnut", b: "cherry", result: "hybrid_lavawall", extraCost: 115, hint: "叠种融合 → 赤炎龙首壁" },
  ];

  function findHybrid(existingId, cardId) {
    for (const h of HYBRIDS) {
      if ((h.a === existingId && h.b === cardId) || (h.b === existingId && h.a === cardId)) return h;
    }
    return null;
  }

  // =========================================================================
  // 2. 6 种原创机制丧尸（含精确头顶净空 topOffset，保证血条绝不挡脸！）
  // =========================================================================
  const ZOMBIES = {
    basic: {
      id: "basic", name: "草帽园丁僵", hp: 200, armorHp: 0, armorType: null, hat: "gardener",
      speed: 22.5, eatDps: 58, scale: 1.0, rigVariant: "suit",
      topOffset: 148, topOffsetBare: 138,
      gait: { freq: 0.62, limp: 0.72, hunch: -0.18, headTilt: 0.16, strideAmp: 0.56, mode: "shamble" },
      score: 100,
    },
    conehead: {
      id: "conehead", name: "长草陶盆僵", hp: 205, armorHp: 320, armorType: "pot", armorMat: "ceramic",
      speed: 21.5, eatDps: 62, scale: 1.02, rigVariant: "suit",
      topOffset: 178, topOffsetBare: 138,
      gait: { freq: 0.58, limp: 0.68, hunch: -0.15, headTilt: 0.20, strideAmp: 0.52, mode: "shamble" },
      score: 160,
    },
    buckethead: {
      id: "buckethead", name: "铜壶蒸汽僵", hp: 220, armorHp: 720, armorType: "kettle", armorMat: "metal",
      iceVulnerable: 1.45, shockVulnerable: 1.35,
      speed: 20.5, eatDps: 64, scale: 1.04, rigVariant: "suit",
      topOffset: 170, topOffsetBare: 138,
      gait: { freq: 0.54, limp: 0.52, hunch: -0.13, headTilt: 0.14, strideAmp: 0.48, mode: "shamble" },
      score: 260,
    },
    newspaper: {
      id: "newspaper", name: "快报狂奔僵", hp: 220, armorHp: 165, armorType: "paper", armorMat: "paper",
      speed: 20.5, enragedSpeed: 52.0, eatDps: 64, enragedEatDps: 132, scale: 1.0, rigVariant: "paper",
      topOffset: 144, topOffsetBare: 144,
      gait: { freq: 0.60, limp: 0.36, hunch: 0.05, headTilt: 0.08, strideAmp: 0.44, mode: "shamble" },
      enragedGait: { freq: 1.92, limp: 0.10, hunch: -0.34, headTilt: -0.12, strideAmp: 0.72, mode: "sprint" },
      score: 220,
    },
    screendoor: {
      id: "screendoor", name: "铁骨伞盾僵", hp: 230, armorHp: 680, armorType: "umbrella", armorMat: "metal",
      shieldBlock: 0.80,
      speed: 20.0, eatDps: 64, scale: 1.03, rigVariant: "suit",
      topOffset: 148, topOffsetBare: 138,
      gait: { freq: 0.56, limp: 0.58, hunch: -0.20, headTilt: 0.12, strideAmp: 0.46, mode: "shamble" },
      score: 280,
    },
    football: {
      id: "football", name: "发条重锤精英", hp: 310, armorHp: 900, armorType: "helm", armorMat: "metal",
      clockwork: true, shockVulnerable: 1.32,
      speed: 35.5, eatDps: 88, scale: 1.12, rigVariant: "clockwork",
      topOffset: 170, topOffsetBare: 142,
      gait: { freq: 1.24, limp: 0.12, hunch: -0.26, headTilt: -0.05, strideAmp: 0.64, mode: "march" },
      score: 420,
    },
  };

  // =========================================================================
  // 3. 两章 6 关渐进解锁战役（每关含专属玩法事件，绝不枯燥！）+ 无尽模式
  // =========================================================================
  const LEVELS = [
    {
      id: 1, chapter: "第一章 · 晨露初园", name: "1-1 晨露初醒", startSun: 150,
      availableCards: ["sunflower", "peashooter"],
      unlockReward: "wallnut",
      tip: "教学启程：先种 2 株灯笼莲攒星露；把弹丸芽叠种在灯笼莲上即可融合「曜阳浮灯炮」！",
      waves: [
        { t: 5, list: ["basic"] },
        { t: 17, list: ["basic"] },
        { t: 28, list: ["basic", "basic"] },
        { t: 40, list: ["conehead", "basic"] },
        { t: 53, event: "sun_shower", banner: "✦ 晨风坠露！快收集星露准备迎击第一波！", list: ["basic", "basic"] },
        { t: 65, flag: true, banner: "1-1 终波来袭！守住晨露庭院！", list: ["conehead", "basic", "basic", "conehead", "basic"] },
      ],
    },
    {
      id: 2, chapter: "第一章 · 晨露初园", name: "1-2 陶盆伏兵", startSun: 150,
      availableCards: ["sunflower", "peashooter", "wallnut"],
      unlockReward: "snowpea",
      tip: "新解锁「青苔镇岳石」！把它与弹丸芽叠种可融「重甲棘刺堡」，小心中期的裂地伏兵！",
      waves: [
        { t: 5, list: ["basic"] },
        { t: 16, list: ["conehead"] },
        { t: 28, list: ["basic", "conehead"] },
        { t: 40, list: ["newspaper", "basic"] },
        { t: 54, flag: true, event: "ambush", ambushCount: 2, banner: "✦ 警报！草坪泥土松动，裂地伏兵钻出！", list: ["conehead", "basic", "newspaper", "basic"] },
        { t: 72, list: ["conehead", "conehead", "basic"] },
        { t: 88, flag: true, banner: "1-2 终波！陶盆与快报僵合围！", list: ["conehead", "newspaper", "conehead", "basic", "basic", "newspaper"] },
      ],
    },
    {
      id: 3, chapter: "第一章 · 晨露初园", name: "1-3 蒸汽压境", startSun: 175,
      availableCards: ["sunflower", "peashooter", "wallnut", "snowpea"],
      unlockReward: "repeater",
      tip: "新解锁「霜铃水母兰」！冰霜可大幅脆化铜壶蒸汽僵，与灯笼莲叠种得「月华甘露莲」群体回血！",
      waves: [
        { t: 4, list: ["basic"] },
        { t: 15, list: ["conehead", "basic"] },
        { t: 27, list: ["buckethead", "basic"] },
        { t: 40, list: ["newspaper", "conehead"] },
        { t: 54, flag: true, event: "sun_shower", banner: "✦ 第一波蒸汽先锋逼近，风铃草准备脆化！", list: ["buckethead", "conehead", "newspaper", "basic", "conehead"] },
        { t: 74, list: ["buckethead", "newspaper", "basic"] },
        { t: 90, event: "ambush", ambushCount: 2, banner: "✦ 后排泥土松动！快护住后方灯笼莲！", list: ["conehead", "buckethead"] },
        { t: 105, flag: true, banner: "第一章终局！双铜壶蒸汽队总攻！", list: ["buckethead", "buckethead", "newspaper", "conehead", "conehead", "basic", "basic"] },
      ],
    },
    {
      id: 4, chapter: "第二章 · 星轨雷庭", name: "2-1 雷雨铁伞", startSun: 175,
      availableCards: ["sunflower", "peashooter", "wallnut", "snowpea", "repeater"],
      unlockReward: "cherry",
      tip: "新解锁「青铜电弧苇」！闪电直接绕过铁骨雨伞，还可融出「极光雷霜塔」与「星轨电磁弩」！",
      waves: [
        { t: 4, list: ["basic"] },
        { t: 15, list: ["screendoor", "basic"] },
        { t: 27, list: ["conehead", "newspaper"] },
        { t: 40, event: "thunder_strike", banner: "✦ 雷云骤至！天雷劈落协助破伞！", list: ["screendoor", "conehead", "basic"] },
        { t: 56, flag: true, banner: "第一波铁骨伞盾方阵压境！", list: ["screendoor", "screendoor", "buckethead", "newspaper", "conehead", "basic"] },
        { t: 76, list: ["screendoor", "buckethead", "newspaper"] },
        { t: 94, event: "thunder_strike", banner: "✦ 雷暴再临！科技防线全开！", list: ["buckethead", "screendoor", "conehead", "newspaper"] },
        { t: 110, flag: true, banner: "2-1 终波！铁伞与铜壶联合冲阵！", list: ["screendoor", "buckethead", "screendoor", "newspaper", "conehead", "buckethead", "basic"] },
      ],
    },
    {
      id: 5, chapter: "第二章 · 星轨雷庭", name: "2-2 发条攻城", startSun: 200,
      availableCards: ["sunflower", "peashooter", "wallnut", "snowpea", "repeater", "cherry"],
      unlockReward: null,
      tip: "全 6 奇植集结！用「星爆红莲炮」与「赤炎龙首壁」迎战高速突进的发条重锤精英！",
      waves: [
        { t: 4, list: ["conehead"] },
        { t: 15, list: ["newspaper", "conehead"] },
        { t: 27, list: ["football", "basic"] },
        { t: 42, list: ["screendoor", "buckethead", "newspaper"] },
        { t: 56, flag: true, event: "ambush", ambushCount: 3, banner: "✦ 发条攻城军压境 + 三路伏兵突袭！", list: ["football", "screendoor", "buckethead", "newspaper", "conehead"] },
        { t: 76, list: ["football", "screendoor", "conehead"] },
        { t: 94, event: "sun_shower", banner: "✦ 决战前夕星露补给，准备迎击双发条！", list: ["buckethead", "newspaper", "screendoor", "conehead"] },
        { t: 110, flag: true, banner: "2-2 终波！发条重锤双骑压阵！", list: ["football", "football", "screendoor", "buckethead", "newspaper", "conehead", "basic"] },
      ],
    },
    {
      id: 6, chapter: "第二章 · 星轨雷庭", name: "2-3 奇园总决战", startSun: 225,
      availableCards: ["sunflower", "peashooter", "wallnut", "snowpea", "repeater", "cherry"],
      unlockReward: "endless",
      tip: "第二章终战！四大流派协同布阵，守住三轮大波总攻即可开启「无尽奇园」赐福挑战！",
      waves: [
        { t: 4, list: ["conehead", "basic"] },
        { t: 16, list: ["newspaper", "screendoor"] },
        { t: 29, list: ["football", "conehead"] },
        { t: 44, flag: true, event: "thunder_strike", banner: "第一旗 · 雷雨先遣重甲军团！", list: ["football", "buckethead", "screendoor", "newspaper", "conehead", "conehead"] },
        { t: 66, list: ["football", "screendoor", "buckethead", "newspaper"] },
        { t: 84, flag: true, event: "ambush", ambushCount: 3, banner: "第二旗 · 裂地伏兵夹击蒸汽重阵！", list: ["buckethead", "buckethead", "screendoor", "football", "newspaper", "conehead"] },
        { t: 106, event: "sun_shower", banner: "✦ 最终补给！整备防线迎战终幕总攻！", list: ["screendoor", "football", "newspaper"] },
        { t: 122, flag: true, banner: "第三旗 · 奇园终极总决战！", list: ["football", "football", "buckethead", "screendoor", "screendoor", "newspaper", "newspaper", "buckethead", "conehead", "football"] },
      ],
    },
    {
      id: 7, chapter: "无尽模式", name: "无尽奇园 · 赐福试炼", startSun: 225, endless: true,
      availableCards: ["sunflower", "peashooter", "wallnut", "snowpea", "repeater", "cherry"],
      tip: "波次无限递进，每守住 3 波触发「奇园赐福三选一」肉鸽构筑，冲击最高波数！",
      waves: [],
    },
  ];

  // 无尽模式每 3 波弹出「奇园赐福 · 三选一」肉鸽增益池
  const BLESSINGS = [
    { id: "haste", name: "疾风花序", desc: "全体植物攻击与产露速度 +14%（可叠加）", apply: (b) => { b.hasteMul *= 1.14; } },
    { id: "power", name: "星辉淬锋", desc: "全体植物技能与子弹伤害 +15%（可叠加）", apply: (b) => { b.dmgMul *= 1.15; } },
    { id: "discount", name: "奇植共鸣", desc: "同格杂交融合补价永久减免 25 星露", apply: (b) => { b.hybridDiscount += 25; } },
    { id: "dew_gift", name: "星露丰收", desc: "立刻获得 +200 星露并清空全部卡片冷却", apply: (b, st) => { st.sun += 200; for (const k in st.cooldowns) st.cooldowns[k] = 0; } },
    { id: "heal_all", name: "春雨回生", desc: "全体在场植物回满血量，并修复已耗尽的黄铜割草机", apply: (b, st, helpers) => { helpers.healAllAndMowers(); } },
    { id: "frost_ext", name: "寒霜延绵", desc: "所有冰霜减速效果持续时间 +35%", apply: (b) => { b.slowMul *= 1.35; } },
  ];

  return { GRID, cellCenter, PLANTS, CARD_ORDER, HYBRIDS, findHybrid, ZOMBIES, LEVELS, BLESSINGS };
})();
