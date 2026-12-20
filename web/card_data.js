// 烽火四局 —— 与原生安卓 CardData.java 1:1 对应的 68 张精简平衡牌堆与 10 位原创重构武将
window.CardData = (() => {
  const SUITS = {
    S: { g: "♠", c: "#201b18", black: true },
    C: { g: "♣", c: "#201b18", black: true },
    H: { g: "♥", c: "#c1352b", black: false },
    D: { g: "♦", c: "#c1352b", black: false },
  };
  const ROLES = {
    LORD: { label: "主公", seal: "主", color: "#b83227" },
    LOYAL: { label: "忠臣", seal: "忠", color: "#d18f2a" },
    REBEL: { label: "反贼", seal: "反", color: "#3e7057" },
    SPY: { label: "内奸", seal: "内", color: "#274c5e" },
  };
  const DEFS = {
    sha: { id: "sha", name: "杀", kind: "BASIC", sub: "NONE", rule: "攻打攻击范围内一名角色，造 1 伤", ai: 42, seal: "伐", color: "#b83227", range: 0 },
    dodge: { id: "dodge", name: "闪", kind: "BASIC", sub: "NONE", rule: "抵消针对你的【杀】或【万箭】", ai: 56, seal: "避", color: "#274c5e", range: 0 },
    peach: { id: "peach", name: "桃", kind: "BASIC", sub: "NONE", rule: "回复 1 点体力，或救濒死角色", ai: 90, seal: "济", color: "#3e7057", range: 0 },
    wine: { id: "wine", name: "酒", kind: "BASIC", sub: "NONE", rule: "本回合下张【杀】伤 +1，或濒死自救", ai: 68, seal: "酣", color: "#7b4b85", range: 0 },
    dismantle: { id: "dismantle", name: "过河拆桥", kind: "TRICK", sub: "SINGLE", rule: "弃置任意角色 1 张手牌或装备", ai: 58, seal: "拆", color: "#5c4b3b", range: 0 },
    snatch: { id: "snatch", name: "顺手牵羊", kind: "TRICK", sub: "SINGLE", rule: "获得距 1 以内角色 1 张牌", ai: 66, seal: "牵", color: "#5c4b3b", range: 0 },
    draw2: { id: "draw2", name: "无中生有", kind: "TRICK", sub: "SINGLE", rule: "自己摸 2 张牌", ai: 82, seal: "谋", color: "#274c5e", range: 0 },
    duel: { id: "duel", name: "决斗", kind: "TRICK", sub: "SINGLE", rule: "与目标轮流出【杀】，先断者掉 1 血", ai: 62, seal: "决", color: "#b83227", range: 0 },
    barbarian: { id: "barbarian", name: "南蛮入侵", kind: "TRICK", sub: "AOE", rule: "其他角色依次出【杀】，否则掉 1 血", ai: 64, seal: "蛮", color: "#8c2119", range: 0 },
    arrows: { id: "arrows", name: "万箭齐发", kind: "TRICK", sub: "AOE", rule: "其他角色依次出【闪】，否则掉 1 血", ai: 72, seal: "箭", color: "#8c2119", range: 0 },
    nullify: { id: "nullify", name: "无懈可击", kind: "TRICK", sub: "SINGLE", rule: "抵消一张锦囊对某目标的效果", ai: 74, seal: "破", color: "#274c5e", range: 0 },
    indulge: { id: "indulge", name: "乐不思蜀", kind: "TRICK", sub: "DELAY", rule: "判定非红桃则跳过出牌阶段", ai: 70, seal: "羁", color: "#6b532b", range: 0 },
    garden: { id: "garden", name: "桃园结义", kind: "TRICK", sub: "AOE", rule: "所有存活角色各回复 1 点体力", ai: 52, seal: "宴", color: "#3e7057", range: 0 },
    fire: { id: "fire", name: "火攻", kind: "TRICK", sub: "SINGLE", rule: "弃与目标亮出牌同花色的手牌造 1 伤", ai: 55, seal: "炎", color: "#c95b3c", range: 0 },
    crossbow: { id: "crossbow", name: "连弩", kind: "EQUIP", sub: "WEAPON", rule: "距 1 · 出牌阶段出【杀】不限次数", ai: 76, seal: "弩", color: "#4a4038", range: 1 },
    qingfeng: { id: "qingfeng", name: "青锋剑", kind: "EQUIP", sub: "WEAPON", rule: "距 2 · 出【杀】无视目标防具", ai: 62, seal: "剑", color: "#4a4038", range: 2 },
    iceblade: { id: "iceblade", name: "寒冰刃", kind: "EQUIP", sub: "WEAPON", rule: "距 2 · 【杀】命中可改为弃敌 2 张牌", ai: 60, seal: "刃", color: "#274c5e", range: 2 },
    bagua: { id: "bagua", name: "八卦阵", kind: "EQUIP", sub: "ARMOR", rule: "需出【闪】时判定为红则视为闪避", ai: 78, seal: "阵", color: "#3a4f5a", range: 0 },
    renwang: { id: "renwang", name: "仁王盾", kind: "EQUIP", sub: "ARMOR", rule: "黑色的【杀】对你无效", ai: 74, seal: "盾", color: "#3a4f5a", range: 0 },
    horse_plus: { id: "horse_plus", name: "绝影(+1)", kind: "EQUIP", sub: "HORSE_PLUS", rule: "他人计算与你的距离 +1", ai: 69, seal: "守", color: "#7d5a36", range: 0 },
    horse_minus: { id: "horse_minus", name: "踏雪(-1)", kind: "EQUIP", sub: "HORSE_MINUS", rule: "你计算与他人的距离 -1", ai: 66, seal: "疾", color: "#7d5a36", range: 0 },
  };
  const GENERALS = [
    { id: "caocao", name: "曹操", faction: "魏", hp: 4, seal: "魏", color: "#274c5e", active: null, qPlay: "且看此局如何。", qHurt: "失策，记下了。" },
    { id: "zhangliao", name: "张辽", faction: "魏", hp: 4, seal: "辽", color: "#355c72", active: null, qPlay: "破阵先夺其锋。", qHurt: "好快的反击。" },
    { id: "simayi", name: "司马懿", faction: "魏", hp: 3, seal: "宣", color: "#4a4e57", active: null, qPlay: "急什么，看后手。", qHurt: "这笔账留着。" },
    { id: "liubei", name: "刘备", faction: "蜀", hp: 4, seal: "汉", color: "#3e7057", active: { name: "分甘", text: "交 1 张牌给他人，受伤则回 1 血" }, qPlay: "同舟共济。", qHurt: "护不住弟兄吗。" },
    { id: "guanyu", name: "关羽", faction: "蜀", hp: 4, seal: "武", color: "#b83227", active: null, qPlay: "看刀。", qHurt: "皮肉之伤。" },
    { id: "zhaoyun", name: "赵云", faction: "蜀", hp: 4, seal: "龙", color: "#46736a", active: null, qPlay: "进退有度。", qHurt: "差之毫厘。" },
    { id: "sunquan", name: "孙权", faction: "吴", hp: 4, seal: "吴", color: "#c48324", active: { name: "理牌", text: "弃至多 2 张牌，摸等量+1 张" }, qPlay: "重理一番手牌。", qHurt: "稳住江东。" },
    { id: "zhouyu", name: "周瑜", faction: "吴", hp: 3, seal: "周", color: "#c95b3c", active: { name: "攻心", text: "弃 1 红牌，直伤距 2 内 1 人" }, qPlay: "火候恰好。", qHurt: "竟被你看破。" },
    { id: "huatuo", name: "华佗", faction: "群", hp: 3, seal: "医", color: "#5a7c4a", active: { name: "青囊", text: "弃 1 红牌，令 1 人回 1 血" }, qPlay: "气脉已稳。", qHurt: "药石难医急心。" },
    { id: "lvbu", name: "吕布", faction: "群", hp: 4, seal: "猛", color: "#6e322c", active: null, qPlay: "谁敢接我一戟？", qHurt: "有点意思！" },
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

  return { title: "烽火四局", SUITS, ROLES, DEFS, GENERALS, buildDeck };
})();
