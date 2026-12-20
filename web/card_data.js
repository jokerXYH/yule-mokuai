// 星海四舰 —— 70 张星海平衡牌堆与 10 位简约飞船舰长（与原生安卓 CardData.java 1:1 同步）
window.CardData = (() => {
  const SUITS = {
    S: { g: "♠", c: "#1f2b3e", black: true },
    C: { g: "♣", c: "#1f2b3e", black: true },
    H: { g: "♥", c: "#c74636", black: false },
    D: { g: "♦", c: "#c74636", black: false },
  };
  const ROLES = {
    LORD: { label: "船长", seal: "长", color: "#d99335" },
    LOYAL: { label: "护卫", seal: "护", color: "#478c9e" },
    REBEL: { label: "叛军", seal: "叛", color: "#c74636" },
    SPY: { label: "独行客", seal: "客", color: "#5fa387" },
  };
  const DEFS = {
    sha: { id: "sha", name: "脉冲", kind: "BASIC", sub: "NONE", rule: "射击射程内一艘飞船，造成 1 伤", ai: 42, seal: "击", color: "#c74636", range: 0 },
    dodge: { id: "dodge", name: "护盾", kind: "BASIC", sub: "NONE", rule: "抵消针对你的【脉冲】或【流星雨】", ai: 56, seal: "盾", color: "#3e7fa0", range: 0 },
    peach: { id: "peach", name: "修复", kind: "BASIC", sub: "NONE", rule: "恢复 1 点护体，或救濒毁飞船", ai: 90, seal: "修", color: "#3f8e6f", range: 0 },
    wine: { id: "wine", name: "超载", kind: "BASIC", sub: "NONE", rule: "下发【脉冲】伤 +1，或濒毁自救", ai: 68, seal: "载", color: "#9c693b", range: 0 },
    dismantle: { id: "dismantle", name: "拆解", kind: "TRICK", sub: "SINGLE", rule: "弃置任意飞船 1 张手牌或舰装", ai: 58, seal: "拆", color: "#5a6b82", range: 0 },
    snatch: { id: "snatch", name: "牵引", kind: "TRICK", sub: "SINGLE", rule: "夺取距 1 内飞船 1 张牌", ai: 66, seal: "引", color: "#478c9e", range: 0 },
    draw2: { id: "draw2", name: "补给", kind: "TRICK", sub: "SINGLE", rule: "打开星仓，立即摸 2 张牌", ai: 82, seal: "补", color: "#3e7fa0", range: 0 },
    duel: { id: "duel", name: "对轰", kind: "TRICK", sub: "SINGLE", rule: "双方轮流出【脉冲】，先断者掉 1 血", ai: 62, seal: "斗", color: "#c74636", range: 0 },
    barbarian: { id: "barbarian", name: "引力震", kind: "TRICK", sub: "AOE", rule: "其他舰依次出【脉冲】，否则掉 1 血", ai: 64, seal: "震", color: "#9e3a2c", range: 0 },
    arrows: { id: "arrows", name: "流星雨", kind: "TRICK", sub: "AOE", rule: "其他舰依次出【护盾】，否则掉 1 血", ai: 72, seal: "雨", color: "#b04a2e", range: 0 },
    nullify: { id: "nullify", name: "干扰", kind: "TRICK", sub: "SINGLE", rule: "截断一张战术牌对某目标的效果", ai: 74, seal: "断", color: "#3e7fa0", range: 0 },
    indulge: { id: "indulge", name: "锚定", kind: "TRICK", sub: "DELAY", rule: "判定非红桃则跳过出牌阶段", ai: 70, seal: "锁", color: "#9c7b32", range: 0 },
    garden: { id: "garden", name: "共鸣", kind: "TRICK", sub: "AOE", rule: "所有存活飞船各回复 1 点护体", ai: 52, seal: "谐", color: "#3f8e6f", range: 0 },
    fire: { id: "fire", name: "日冕弹", kind: "TRICK", sub: "SINGLE", rule: "弃与目标亮牌同花色的牌造 1 伤", ai: 55, seal: "焰", color: "#d96a34", range: 0 },
    swap_hand: { id: "swap_hand", name: "相位换", kind: "TRICK", sub: "SINGLE", rule: "与目标随机互换 1 张手牌", ai: 54, seal: "换", color: "#55798a", range: 0 },
    scan: { id: "scan", name: "星图扫", kind: "TRICK", sub: "SINGLE", rule: "摸 1 张牌，本回合额外 +1 发脉冲", ai: 76, seal: "扫", color: "#d19335", range: 0 },
    crossbow: { id: "crossbow", name: "连射炮", kind: "EQUIP", sub: "WEAPON", rule: "距 1 · 出【脉冲】不限次数", ai: 76, seal: "连", color: "#4a5a70", range: 1 },
    qingfeng: { id: "qingfeng", name: "破盾枪", kind: "EQUIP", sub: "WEAPON", rule: "距 2 · 【脉冲】无视目标护甲", ai: 62, seal: "破", color: "#4a5a70", range: 2 },
    iceblade: { id: "iceblade", name: "震荡刃", kind: "EQUIP", sub: "WEAPON", rule: "距 2 · 命中可改弃目标 2 张牌", ai: 60, seal: "刃", color: "#3e7fa0", range: 2 },
    bagua: { id: "bagua", name: "折射阵", kind: "EQUIP", sub: "ARMOR", rule: "需【护盾】时判红视为抵消", ai: 78, seal: "折", color: "#3e6b7a", range: 0 },
    renwang: { id: "renwang", name: "偏导甲", kind: "EQUIP", sub: "ARMOR", rule: "黑色的【脉冲】对你无效", ai: 74, seal: "甲", color: "#3e6b7a", range: 0 },
    horse_plus: { id: "horse_plus", name: "深空隐(+1)", kind: "EQUIP", sub: "HORSE_PLUS", rule: "他人计算与你的距离 +1", ai: 69, seal: "隐", color: "#6b5d4a", range: 0 },
    horse_minus: { id: "horse_minus", name: "跃迁翼(-1)", kind: "EQUIP", sub: "HORSE_MINUS", rule: "你计算与他人的距离 -1", ai: 66, seal: "跃", color: "#6b5d4a", range: 0 },
  };
  const GENERALS = [
    { id: "linzhou", name: "林舟", ship: "巡洋舰", shape: "cruiser", hp: 4, color: "#3e7fa0", active: null, qPlay: "稳住航道。", qHurt: "护盾吃紧。" },
    { id: "luyuan", name: "陆远", ship: "突击舰", shape: "striker", hp: 4, color: "#2d6c8f", active: null, qPlay: "截下补给。", qHurt: "推进受阻。" },
    { id: "shenmo", name: "沈默", ship: "侦察艇", shape: "recon", hp: 4, color: "#5d6b7e", active: null, qPlay: "信号已捕获。", qHurt: "这点损失划算。" },
    { id: "zhouning", name: "周宁", ship: "领航舰", shape: "carrier", hp: 4, color: "#3f8e6f", active: { name: "补给线", text: "交 1 牌予他人回 1 血（牌≤2摸1）" }, qPlay: "同航共济。", qHurt: "船体受损。" },
    { id: "chifeng", name: "赤锋", ship: "重刃舰", shape: "blade", hp: 4, color: "#c74636", active: null, qPlay: "主炮开火！", qHurt: "擦过装甲。" },
    { id: "baisun", name: "白隼", ship: "拦截机", shape: "interceptor", hp: 4, color: "#4d8680", active: null, qPlay: "侧翼切入。", qHurt: "差点蹭到。" },
    { id: "jiangheng", name: "江衡", ship: "母舰", shape: "tender", hp: 4, color: "#c98a2e", active: { name: "整备", text: "弃至多 2 牌摸等量（剩≤1多摸1）" }, qPlay: "重排舱位。", qHurt: "航速略降。" },
    { id: "xingzhuo", name: "星灼", ship: "日冕舰", shape: "corona", hp: 4, color: "#d96a34", active: { name: "灼心", text: "弃 1 红牌直伤距 2 内 1 舰" }, qPlay: "热量拉满。", qHurt: "散热过载。" },
    { id: "suwen", name: "苏温", ship: "医疗舰", shape: "medic", hp: 4, color: "#5d8f59", active: { name: "急救", text: "弃 1 红牌回 1 血（救友或牌≤2摸1）" }, qPlay: "回路已接通。", qHurt: "别碰药舱。" },
    { id: "tieyue", name: "铁岳", ship: "无畏舰", shape: "dread", hp: 4, color: "#7d4b3b", active: null, qPlay: "硬吃一发试试！", qHurt: "够劲！" },
  ];

  function buildDeck() {
    const d = []; let uid = 1;
    const add = (id, s, r) => d.push({ uid: uid++, def: DEFS[id], suit: s, rank: r });
    [5,7,8,9,10].forEach(r => add("sha","S",r));
    [2,4,6,8,10,11].forEach(r => add("sha","C",r));
    [10,10,11].forEach(r => add("sha","H",r));
    [6,7,9,13].forEach(r => add("sha","D",r));
    [2,2,11,13].forEach(r => add("dodge","H",r));
    [2,3,5,8,10,11].forEach(r => add("dodge","D",r));
    [3,4,7,9].forEach(r => add("peach","H",r));
    [12,12].forEach(r => add("peach","D",r));
    add("wine","S",3); add("wine","C",9);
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

  return { title: "星海四舰", SUITS, ROLES, DEFS, GENERALS, buildDeck };
})();
