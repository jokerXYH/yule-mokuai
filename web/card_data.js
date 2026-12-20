// 星海四舰 —— 70 张星海平衡牌堆与 10 艘特性战舰（命名直观、一舰一技，与原生安卓 CardData.java 1:1 同步）
window.CardData = (() => {
  const SUITS = {
    S: { g: "♠", c: "#1d2a3d", black: true },
    C: { g: "♣", c: "#1d2a3d", black: true },
    H: { g: "♥", c: "#b83b2e", black: false },
    D: { g: "♦", c: "#b83b2e", black: false },
  };
  const ROLES = {
    LORD: { label: "旗舰", seal: "旗", color: "#d49a38" },
    LOYAL: { label: "护卫", seal: "护", color: "#4d8ea3" },
    REBEL: { label: "叛军", seal: "叛", color: "#c94b3b" },
    SPY: { label: "独行客", seal: "客", color: "#58a684" },
  };
  const DEFS = {
    // 基础指令牌 (36)
    sha: { id: "sha", name: "主炮", tag: "攻击 1 伤", kind: "BASIC", sub: "NONE", rule: "射击射程内一艘战舰，造成 1 点伤害", ai: 44, seal: "炮", color: "#c24436", range: 0 },
    dodge: { id: "dodge", name: "护盾", tag: "抵挡攻击", kind: "BASIC", sub: "NONE", rule: "抵消针对你的【主炮】【追踪弹】或【流星雨】", ai: 58, seal: "盾", color: "#367696", range: 0 },
    peach: { id: "peach", name: "修复", tag: "回复 1 耐久", kind: "BASIC", sub: "NONE", rule: "回复 1 点耐久，或抢救濒毁战舰", ai: 90, seal: "修", color: "#3a8a68", range: 0 },
    wine: { id: "wine", name: "蓄能", tag: "下炮 +1 伤", kind: "BASIC", sub: "NONE", rule: "下一发【主炮】伤害 +1；濒毁时也可自救", ai: 66, seal: "蓄", color: "#a66c33", range: 0 },

    // 战术指令牌 (24)
    dismantle: { id: "dismantle", name: "拆毁", tag: "弃敌 1 牌", kind: "TRICK", sub: "SINGLE", rule: "弃置任意战舰 1 张手牌、装备或禁航锁", ai: 60, seal: "拆", color: "#52657c", range: 0 },
    snatch: { id: "snatch", name: "掠夺", tag: "夺邻 1 牌", kind: "TRICK", sub: "SINGLE", rule: "夺取相邻战舰（距 1 内）的 1 张牌", ai: 68, seal: "掠", color: "#3d8299", range: 0 },
    draw2: { id: "draw2", name: "补给", tag: "摸 2 张牌", kind: "TRICK", sub: "SINGLE", rule: "立即从牌堆摸 2 张牌", ai: 84, seal: "补", color: "#367696", range: 0 },
    duel: { id: "duel", name: "对射", tag: "轮流出炮", kind: "TRICK", sub: "SINGLE", rule: "与目标轮流出【主炮】，先断火者受 1 伤", ai: 62, seal: "斗", color: "#c24436", range: 0 },
    barbarian: { id: "barbarian", name: "敌群突袭", tag: "全员出炮", kind: "TRICK", sub: "AOE", rule: "其余战舰依次出【主炮】击退，否则受 1 伤", ai: 64, seal: "袭", color: "#9e382b", range: 0 },
    arrows: { id: "arrows", name: "流星雨", tag: "全员出盾", kind: "TRICK", sub: "AOE", rule: "其余战舰依次出【护盾】抵挡，否则受 1 伤", ai: 72, seal: "雨", color: "#b34b2e", range: 0 },
    nullify: { id: "nullify", name: "反制", tag: "抵消战术", kind: "TRICK", sub: "SINGLE", rule: "抵消一张战术牌对某目标的效果", ai: 74, seal: "反", color: "#367696", range: 0 },
    indulge: { id: "indulge", name: "禁航", tag: "跳过出牌", kind: "TRICK", sub: "DELAY", rule: "锁定目标：其下回合翻牌非红桃则跳过出牌", ai: 70, seal: "禁", color: "#9c7b30", range: 0 },
    garden: { id: "garden", name: "全舰休整", tag: "全员回 1", kind: "TRICK", sub: "AOE", rule: "所有未满耐久的战舰各回复 1 点耐久", ai: 52, seal: "休", color: "#3a8a68", range: 0 },
    fire: { id: "fire", name: "追踪弹", tag: "远程导弹", kind: "TRICK", sub: "SINGLE", rule: "无视距离发射导弹，目标需出【护盾】否则受 1 伤", ai: 65, seal: "导", color: "#cf6230", range: 0 },
    swap_hand: { id: "swap_hand", name: "调换", tag: "互换 1 牌", kind: "TRICK", sub: "SINGLE", rule: "与目标随机互换 1 张手牌", ai: 54, seal: "换", color: "#4e768a", range: 0 },
    scan: { id: "scan", name: "速射令", tag: "摸 1 加 1 炮", kind: "TRICK", sub: "SINGLE", rule: "摸 1 张牌，本回合额外多出 1 次【主炮】", ai: 76, seal: "速", color: "#c98c2e", range: 0 },

    // 舰船装备牌 (10)
    crossbow: { id: "crossbow", name: "连射炮", tag: "武器·无限炮", kind: "EQUIP", sub: "WEAPON", rule: "武器 · 距 1 · 每回合出【主炮】不限次数", ai: 76, seal: "连", color: "#48596e", range: 1 },
    qingfeng: { id: "qingfeng", name: "穿甲炮", tag: "武器·破装甲", kind: "EQUIP", sub: "WEAPON", rule: "武器 · 距 2 · 【主炮】无视目标装甲", ai: 62, seal: "穿", color: "#48596e", range: 2 },
    iceblade: { id: "iceblade", name: "电磁炮", tag: "武器·震落牌", kind: "EQUIP", sub: "WEAPON", rule: "武器 · 距 2 · 【主炮】命中额外震落目标 1 牌", ai: 64, seal: "磁", color: "#367696", range: 2 },
    bagua: { id: "bagua", name: "光镜甲", tag: "装甲·判红免盾", kind: "EQUIP", sub: "ARMOR", rule: "装甲 · 需【护盾】时翻牌为红自动抵消", ai: 78, seal: "镜", color: "#366578", range: 0 },
    renwang: { id: "renwang", name: "玄钢甲", tag: "装甲·防黑炮", kind: "EQUIP", sub: "ARMOR", rule: "装甲 · 黑色（♠♣）【主炮】对你无效", ai: 74, seal: "甲", color: "#366578", range: 0 },
    horse_plus: { id: "horse_plus", name: "远距翼", tag: "引擎·受击距+1", kind: "EQUIP", sub: "HORSE_PLUS", rule: "引擎 · 他人计算与你的距离 +1", ai: 69, seal: "远", color: "#6e5c45", range: 0 },
    horse_minus: { id: "horse_minus", name: "追击翼", tag: "引擎·攻击距-1", kind: "EQUIP", sub: "HORSE_MINUS", rule: "引擎 · 你计算与他人的距离 -1", ai: 66, seal: "追", color: "#6e5c45", range: 0 },
  };

  // 10 艘特性战舰：听名知意，一舰一招牌技，全员 4 耐久基准（旗舰 +1 耐久）
  const GENERALS = [
    {
      id: "linzhou", aiPeach: 0.85, aiNullify: 0.72, name: "磐石号", ship: "重盾巡洋", shape: "cruiser", hp: 4, color: "#3e7fa0",
      skillName: "受创补给", skillBadge: "受伤摸1或2牌", skillShort: "受伤后摸1牌，剩余耐久≤2改摸2牌",
      active: null, qPlay: "稳住阵线", qHurt: "装甲吃紧"
    },
    {
      id: "luyuan", aiPeach: 0.75, aiNullify: 0.70, name: "掠影号", ship: "突袭快艇", shape: "striker", hp: 4, color: "#2d6c8f",
      skillName: "突袭夺牌", skillBadge: "摸牌夺敌 1 牌", skillShort: "用1次摸牌夺敌1牌，耐久为1时免费夺",
      active: null, qPlay: "截走补给", qHurt: "航线受阻"
    },
    {
      id: "shenmo", aiPeach: 0.88, aiNullify: 0.90, name: "荆棘号", ship: "反刺护卫", shape: "recon", hp: 4, color: "#64748a",
      skillName: "反手夺牌", skillBadge: "受击反夺 1 牌", skillShort: "受伤后夺攻击者1牌",
      active: null, qPlay: "还你一招", qHurt: "顺手带走"
    },
    {
      id: "zhouning", aiPeach: 0.94, aiNullify: 0.76, name: "领航号", ship: "指挥母舰", shape: "carrier", hp: 4, color: "#3a8a68",
      skillName: "运送补给", skillBadge: "交牌回血摸1", skillShort: "每回合交1牌，回1耐久后摸1牌，耐久≤3摸2牌",
      active: { name: "运送补给", text: "限1次：选 1 张牌交给他人，自己回 1 耐久并摸 1 牌" },
      qPlay: "同航共济", qHurt: "船体受损"
    },
    {
      id: "chifeng", aiPeach: 0.78, aiNullify: 0.65, name: "赤锋号", ship: "双刃战舰", shape: "blade", hp: 4, color: "#c24436",
      skillName: "赤火双射", skillBadge: "红牌2炮·中摸1", skillShort: "红牌当【主炮】、每回合 2 炮，命中摸 1 牌",
      active: null, qPlay: "主炮齐发", qHurt: "擦过外甲"
    },
    {
      id: "baisun", aiPeach: 0.80, aiNullify: 0.72, name: "白隼号", ship: "机动截击", shape: "interceptor", hp: 4, color: "#44827d",
      skillName: "攻防切换", skillBadge: "炮盾互换·续航", skillShort: "炮盾互换，挡击摸1牌，回合末耐久≤3且手牌≤1再摸1牌",
      active: null, qPlay: "侧翼切入", qHurt: "惊险擦过"
    },
    {
      id: "jiangheng", aiPeach: 0.84, aiNullify: 0.80, name: "星库号", ship: "补给货舰", shape: "tender", hp: 4, color: "#c98c2e",
      skillName: "调仓换牌", skillBadge: "弃旧牌换新牌", skillShort: "每回合换1牌，手牌≥3换2牌，受伤多摸1牌",
      active: { name: "调仓换牌", text: "限1次：自动弃至多 2 张旧牌换等量新牌（已受伤多摸 1 张）" },
      qPlay: "重整货舱", qHurt: "航速略降"
    },
    {
      id: "xingzhuo", aiPeach: 0.84, aiNullify: 0.82, name: "烈焰号", ship: "灼热炮舰", shape: "corona", hp: 4, color: "#cf6230",
      skillName: "烈焰灼烧", skillBadge: "弃 1 牌直伤敌舰", skillShort: "限1次：弃任意 1 张牌，直伤距 2 内 1 艘敌舰",
      active: { name: "烈焰灼烧", text: "限1次：选任意 1 张牌并点距 2 内敌舰，直接造成 1 伤" },
      qPlay: "炉芯升温", qHurt: "散热过载"
    },
    {
      id: "suwen", aiPeach: 0.96, aiNullify: 0.78, name: "星愈号", ship: "医疗救护", shape: "medic", hp: 4, color: "#528c56",
      skillName: "紧急救护", skillBadge: "弃红回血摸1", skillShort: "限1次：弃 1 红牌回 1 耐久并摸 1；濒毁红牌救命",
      active: { name: "紧急救护", text: "限1次：选 1 张红牌点己方或友舰回 1 耐久并摸 1 牌" },
      qPlay: "修复接通", qHurt: "护住药舱"
    },
    {
      id: "tieyue", aiPeach: 0.72, aiNullify: 0.62, name: "铁岳号", ship: "重装无畏", shape: "dread", hp: 4, color: "#804e3d",
      skillName: "重炮破甲", skillBadge: "首炮双盾·中摸1", skillShort: "首炮无视装甲，需双盾抵挡，命中摸1牌",
      active: null, qPlay: "硬吃一炮", qHurt: "力道不小"
    },
  ];

  function buildDeck() {
    const d = []; let uid = 1;
    const add = (id, s, r) => d.push({ uid: uid++, def: DEFS[id], suit: s, rank: r });
    // 主炮 18
    [5,7,8,9,10].forEach(r => add("sha","S",r));
    [2,4,6,8,10,11].forEach(r => add("sha","C",r));
    [10,10,11].forEach(r => add("sha","H",r));
    [6,7,9,13].forEach(r => add("sha","D",r));
    // 护盾 10
    [2,2,11,13].forEach(r => add("dodge","H",r));
    [2,3,5,8,10,11].forEach(r => add("dodge","D",r));
    // 修复 6 + 蓄能 2
    [3,4,7,9].forEach(r => add("peach","H",r));
    [12,12].forEach(r => add("peach","D",r));
    add("wine","S",3); add("wine","C",9);
    // 战术 24
    add("dismantle","S",3); add("dismantle","S",12); add("dismantle","C",4);
    add("snatch","S",4); add("snatch","S",11); add("snatch","D",4);
    add("draw2","H",7); add("draw2","H",8); add("draw2","H",9);
    add("duel","S",1); add("duel","C",1);
    add("barbarian","S",7); add("barbarian","C",7);
    add("arrows","H",1);
    add("nullify","S",11); add("nullify","H",12); add("nullify","C",12);
    add("indulge","H",6); add("indulge","C",6);
    add("garden","H",1);
    add("fire","H",3); add("fire","D",12);
    add("swap_hand","C",5);
    add("scan","D",8);
    // 装备 10
    add("crossbow","C",1); add("crossbow","D",1);
    add("qingfeng","S",6); add("iceblade","S",2);
    add("bagua","S",2); add("bagua","C",2);
    add("renwang","C",2);
    add("horse_plus","S",5); add("horse_minus","H",5); add("horse_minus","D",13);

    for (let i = d.length - 1; i > 0; i--) {
      const j = Math.floor(Math.random() * (i + 1));
      [d[i], d[j]] = [d[j], d[i]];
    }
    return d;
  }

  // 10 款飞船模型的精准引擎喷口与炮口归一化坐标（基于 256x256 朝右精灵）
  const SHIP_RIGS = {
    cruiser:     { thrusters: [[-0.42, -0.17, 1.0], [-0.42, 0.17, 1.0]], muzzle: [[0.38, 0]], flame: "#6cc8e8" },
    striker:     { thrusters: [[-0.41, -0.12, 0.9], [-0.41, 0.12, 0.9]], muzzle: [[0.41, 0]], flame: "#78c8f0" },
    recon:       { thrusters: [[-0.42, -0.14, 0.95], [-0.42, 0.14, 0.95]], muzzle: [[0.43, 0]], flame: "#f0b965" },
    carrier:     { thrusters: [[-0.41, -0.22, 0.8], [-0.41, -0.09, 0.85], [-0.41, 0.09, 0.85], [-0.41, 0.22, 0.8]], muzzle: [[0.36, 0]], flame: "#63d4aa" },
    blade:       { thrusters: [[-0.42, -0.14, 1.1], [-0.42, 0.14, 1.1]], muzzle: [[0.44, 0]], flame: "#ff9b54" },
    interceptor: { thrusters: [[-0.38, -0.07, 0.95], [-0.38, 0.07, 0.95]], muzzle: [[0.44, 0]], flame: "#7cd8eb" },
    tender:      { thrusters: [[-0.42, -0.22, 1.15], [-0.42, 0.22, 1.15]], muzzle: [[0.41, 0]], flame: "#f2c166" },
    corona:      { thrusters: [[-0.40, -0.13, 0.95], [-0.40, 0.13, 0.95]], muzzle: [[0.42, 0]], flame: "#ff9c4a" },
    medic:       { thrusters: [[-0.38, -0.15, 0.95], [-0.38, 0.15, 0.95]], muzzle: [[0.40, 0]], flame: "#6fe0b0" },
    dread:       { thrusters: [[-0.42, -0.18, 1.15], [-0.42, 0.18, 1.15]], muzzle: [[0.45, -0.09], [0.45, 0.09]], flame: "#f2aa55" },
  };

  return { title: "星海四舰", SUITS, ROLES, DEFS, GENERALS, SHIP_RIGS, buildDeck };
})();
