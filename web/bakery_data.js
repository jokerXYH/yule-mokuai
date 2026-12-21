// 《梦想甜品屋》全量静态数据定义（与 Android 端 BakeryData.java 1:1 严格同构）
(function (root) {
  const CHAINS = [
    {
      id: "bake", name: "烘焙甜点", producer: "oven", producerName: "石窑烘焙烤箱",
      color: "#E8A262",
      items: [
        { tier: 1, key: "bake_1", name: "金黄麦穗", price: 4 },
        { tier: 2, key: "bake_2", name: "石磨面粉", price: 9 },
        { tier: 3, key: "bake_3", name: "手作面团", price: 18 },
        { tier: 4, key: "bake_4", name: "法式牛角包", price: 36 },
        { tier: 5, key: "bake_5", name: "奶油泡芙", price: 72 },
        { tier: 6, key: "bake_6", name: "草莓慕斯", price: 145 },
        { tier: 7, key: "bake_7", name: "双层莓果蛋糕", price: 290 },
        { tier: 8, key: "bake_8", name: "皇冠典礼蛋糕", price: 580 },
      ],
    },
    {
      id: "coffee", name: "现磨咖啡", producer: "coffee", producerName: "意式咖啡机",
      color: "#9A674A",
      items: [
        { tier: 1, key: "coffee_1", name: "烘培咖啡豆", price: 4 },
        { tier: 2, key: "coffee_2", name: "现磨咖啡粉", price: 9 },
        { tier: 3, key: "coffee_3", name: "意式浓缩", price: 18 },
        { tier: 4, key: "coffee_4", name: "冰萃美式", price: 36 },
        { tier: 5, key: "coffee_5", name: "拉花拿铁", price: 72 },
        { tier: 6, key: "coffee_6", name: "焦糖玛奇朵", price: 145 },
        { tier: 7, key: "coffee_7", name: "海盐云朵咖", price: 290 },
        { tier: 8, key: "coffee_8", name: "虹吸壶套装", price: 580 },
      ],
    },
    {
      id: "fruit", name: "鲜果特饮", producer: "fruit", producerName: "鲜果饮品台",
      color: "#E06A7E",
      items: [
        { tier: 1, key: "fruit_1", name: "红颜草莓", price: 4 },
        { tier: 2, key: "fruit_2", name: "鲜切果盘", price: 9 },
        { tier: 3, key: "fruit_3", name: "手打柠檬茶", price: 18 },
        { tier: 4, key: "fruit_4", name: "多肉葡萄冰", price: 36 },
        { tier: 5, key: "fruit_5", name: "芝士莓莓奶盖", price: 72 },
        { tier: 6, key: "fruit_6", name: "杨枝甘露", price: 145 },
        { tier: 7, key: "fruit_7", name: "星空果饮", price: 290 },
        { tier: 8, key: "fruit_8", name: "水晶水果茶塔", price: 580 },
      ],
    },
    {
      id: "gift", name: "伴手礼盒", producer: "gift", producerName: "丝带礼盒台",
      color: "#B47EC8",
      items: [
        { tier: 1, key: "gift_1", name: "手绘包装纸", price: 5 },
        { tier: 2, key: "gift_2", name: "蜜桃缎丝带", price: 10 },
        { tier: 3, key: "gift_3", name: "曲奇复古铁盒", price: 22 },
        { tier: 4, key: "gift_4", name: "法式马卡龙盒", price: 44 },
        { tier: 5, key: "gift_5", name: "野餐甜点篮", price: 88 },
        { tier: 6, key: "gift_6", name: "双层下午茶盒", price: 175 },
        { tier: 7, key: "gift_7", name: "鎏金节日礼箱", price: 350 },
        { tier: 8, key: "gift_8", name: "镇店皇冠宝盒", price: 700 },
      ],
    },
  ];

  const PRODUCERS = [
    { id: "oven", chainIdx: 0, name: "石窑烘焙烤箱", sprite: "mach_oven", unlockCost: 0, upgradeCosts: [0, 120, 320, 720] },
    { id: "coffee", chainIdx: 1, name: "意式咖啡机", sprite: "mach_coffee", unlockCost: 0, upgradeCosts: [0, 140, 360, 780] },
    { id: "fruit", chainIdx: 2, name: "鲜果饮品台", sprite: "mach_fruit", unlockCost: 180, upgradeCosts: [0, 180, 420, 860] },
    { id: "gift", chainIdx: 3, name: "丝带礼盒工作台", sprite: "mach_gift", unlockCost: 340, upgradeCosts: [0, 220, 480, 960] },
  ];

  const STAFF = [
    { id: "mgr", name: "店长", title: "全能主理人", home: [0.34, 0.34], work: [0.46, 0.34], lines: ["今天也要烤出暖暖的香气！", "欢迎光临梦想甜品屋~", "招牌蛋糕快出炉啦！"] },
    { id: "baker", name: "阿朗", title: "首席烘焙师", home: [0.16, 0.22], work: [0.22, 0.24], lines: ["面团醒发得恰到好处！", "石窑火候刚刚好~", "这批牛角包酥到掉渣！"] },
    { id: "barista", name: "柚子", title: "拉花咖啡师", home: [0.30, 0.20], work: [0.35, 0.24], lines: ["刚萃好的油脂好绵密~", "来一杯暖手拉花拿铁吧", "豆子的坚果香出来了！"] },
    { id: "waiter", name: "桃桃", title: "甜心店员", home: [0.54, 0.44], work: [0.62, 0.56], lines: ["请慢用，小心烫口哦~", "托盘稳稳当当！", "擦干净桌子迎下一位客人~"] },
    { id: "advisor", name: "沈老师", title: "创意研发顾问", home: [0.22, 0.46], work: [0.24, 0.48], lines: ["抹茶配草莓的酸甜很妙！", "试试金箔与海盐的层次感？", "这道配方有夺冠潜质！"] },
  ];

  const CUSTOMERS = [
    { id: "painter", name: "林小画", role: "regular", favChain: 0, idleAct: "sketch", quote: "这里的奶油光影好适合写生！", stories: ["初访：路过橱窗被草莓慕斯吸引。", "熟客：画册里画满了店里的窗花。", "挚友：为甜品屋画了限定菜单插画。", "知己：梦想开一场甜品主题画展。", "满心：把人生第一张水彩原画赠给了店铺。"] },
    { id: "coder", name: "陈默", role: "regular", favChain: 1, idleAct: "phone", quote: "一杯冰美式，Bug 全部退散。", stories: ["初访：加班深夜路过闻到咖啡香。", "熟客：靠拉花拿铁撑过发版周。", "挚友：帮店里优化了点单小算盘。", "知己：学会在午后慢下来品海盐咖。", "满心：把这里当成最治愈的秘密基地。"] },
    { id: "grandpa", name: "周大爷", role: "regular", favChain: 0, idleAct: "shiba", quote: "阿柴一闻到泡芙香就摇尾巴啦！", stories: ["初访：牵着小柴犬阿柴来买软面包。", "熟客：阿柴记住门边圆垫的位置了。", "挚友：每天准点来喝下午茶逗狗。", "知己：分享了年轻时老城饼铺的回忆。", "满心：称赞这是整条街最暖心的小店。"] },
    { id: "student", name: "苏糖", role: "regular", favChain: 2, idleAct: "phone", quote: "放学后的芝士莓莓最幸福了！", stories: ["初访：考完试犒劳自己一杯柠檬茶。", "熟客：带同桌来打卡多肉葡萄冰。", "挚友：在窗边角落悄悄写完志愿表。", "知己：每次进步都来买泡芙庆祝。", "满心：约定大学放假第一个回店里报到。"] },
    { id: "florist", name: "花店顾姐", role: "regular", favChain: 2, idleAct: "admire", quote: "窗台玫瑰配果茶，绝配！", stories: ["初访：送完鲜花顺道歇脚。", "熟客：常把当天最鲜的玫瑰插在窗台。", "挚友：与店长交流花艺与裱花配色。", "知己：合办了春日鲜花下午茶沙龙。", "满心：花店与甜品屋成了街角双星。"] },
    { id: "kid", name: "乐乐", role: "regular", favChain: 0, idleAct: "admire", quote: "哇！泡芙比我的拳头还大！", stories: ["初访：踮着脚贴在玻璃展示柜前。", "熟客：每次考满分都能换一个泡芙。", "挚友：学着阿朗把纸帽子折成厨师帽。", "知己：立志长大要当厉害的甜品师。", "满心：给全店画了一张歪歪扭扭的全家福。"] },
    { id: "photo", name: "陆远", role: "regular", favChain: 1, idleAct: "camera", quote: "咔嚓！这个光线和拉花太出片了！", stories: ["初访：被门口复古黄铜风铃声吸引。", "熟客：拍下了四季阳光落在花砖上的瞬间。", "挚友：给招牌甜品拍了一组胶片写真。", "知己：把甜品屋放进了城市治愈图鉴。", "满心：在店里办起了暖光胶片小展。"] },
    { id: "dancer", name: "白阿姨", role: "regular", favChain: 2, idleAct: "admire", quote: "清甜不腻，排练完喝一口太舒心。", stories: ["初访：舞蹈教室下课后来买鲜果盘。", "熟客：最爱轻盈低糖的杨枝甘露。", "挚友：夸奖店里的音乐节奏像华尔兹。", "知己：带舞团姐妹包场庆祝演出成功。", "满心：为店铺编了一段可爱的风铃圆舞。"] },
    { id: "courier", name: "阿飞", role: "regular", favChain: 1, idleAct: "phone", quote: "趁送单间隙来口冰美式续命！", stories: ["初访：帮邻店取伴手礼盒认识小店。", "熟客：总能在最晒的中午喝到冰饮。", "挚友：成了全街最靠谱的礼盒护送员。", "知己：偷偷给店里寄来家乡鲜芒果。", "满心：说这里是他跑单路上最亮的暖灯。"] },
    { id: "bookman", name: "老秦", role: "regular", favChain: 1, idleAct: "book", quote: "书香配咖啡香，一下午眨眼就过。", stories: ["初访：抱着绝版旧书推开木门。", "熟客：把慢享书架上的摆书理得井井有条。", "挚友：推荐了珍藏的百年法式烘焙图谱。", "知己：在店里主持周末安静读书会。", "满心：把这里写进了书店年度随笔首页。"] },
    { id: "twins", name: "小满与小圆", role: "regular", favChain: 3, idleAct: "admire", quote: "姐姐吃草莓，妹妹吃奶油马卡龙~", stories: ["初访：手拉手数着马卡龙的六种颜色。", "熟客：每次都要把礼盒丝带绑在手腕上。", "挚友：最爱在门口逗周大爷的小柴犬。", "知己：生日那天订了人生第一座双层蛋糕。", "满心：宣称梦想甜品屋是全世界最甜的地方。"] },
    { id: "nurse", name: "小敏", role: "regular", favChain: 0, idleAct: "admire", quote: "下夜班吃到温热可颂，瞬间满血。", stories: ["初访：清晨刚下夜班推门闻到黄油香。", "熟客：店长总替她留着刚出炉的牛角包。", "挚友：一口海盐云朵咖融化所有疲惫。", "知己：带科室同事一起来分享下午茶礼盒。", "满心：说这口甜是她守护城市的小小回响。"] },
    { id: "critic", name: "莫先生", role: "vip", favChain: 0, idleAct: "book", quote: "嗯…酥皮层次与果酸平衡堪称艺术！", stories: ["初访：微服私访暗中记录酥皮脆度。", "熟客：在评星本上画下第一枚金星。", "挚友：称赞招牌研发甜品具备三星潜质。", "知己：盛邀参加城市甜品大赛总评。", "满心：亲手授予城市三星殿堂甜品屋认证！"] },
    { id: "blogger", name: "橘子酱", role: "vip", favChain: 3, idleAct: "camera", quote: "家人们快看！这盒镇店宝盒美哭了！", stories: ["初访：举着补光灯偶然路过玻璃花窗。", "熟客：一条探店视频带火了整条甜品街。", "挚友：和桃桃合拍了超治愈备料日常。", "知己：把甜品屋评为年度必去治愈榜第一。", "满心：每次上新招牌都会第一时间来打卡！"] },
    { id: "granny", name: "糖果奶奶", role: "vip", favChain: 3, idleAct: "admire", quote: "这股温柔的黄油香，像极了五十年前。", stories: ["初访：捧着雕花铁盒来寻找老味道。", "熟客：教给沈老师失传的焦糖熬制小诀窍。", "挚友：每逢佳节都会定走一整箱伴手礼。", "知己：分享了年轻时周游欧洲的甜点手札。", "满心：将祖传鎏金糖果秘方托付给甜品屋。"] },
  ];

  // 12 种实景家具/功能物件（分布在 6 大区域，带 3D 精灵图与等距坐标）
  const FURNITURE = [
    { id: "display_case", name: "曲面玻璃展示柜", zone: "前厅展示", sprite: "prop_display_case", u: 0.44, v: 0.42, cost: 0, owned: true, scale: 1.02, desc: "展示招牌甜品，吸引街边路人推门进店" },
    { id: "cashier", name: "黄铜复古收银台", zone: "收银吧台", sprite: "prop_cashier", u: 0.56, v: 0.28, cost: 0, owned: true, scale: 0.92, desc: "结账与小费玻璃罐核心工位" },
    { id: "booth_1", name: "临窗法式双人座", zone: "前厅卡座", sprite: "prop_booth_table", u: 0.66, v: 0.54, cost: 0, owned: true, scale: 1.05, isSeat: true, desc: "紧邻落地窗，阳光洒落的招牌卡座" },
    { id: "booth_2", name: "中央奶油双人座", zone: "前厅卡座", sprite: "prop_booth_table", u: 0.46, v: 0.68, cost: 160, owned: false, scale: 1.05, isSeat: true, desc: "扩增客席，同时接待更多邻里常客" },
    { id: "parasol", name: "露天条纹遮阳座", zone: "外街露天", sprite: "prop_parasol_table", u: 0.80, v: 0.72, cost: 280, owned: false, scale: 1.08, isSeat: true, desc: "街角微风慢座，提升整体口碑与打卡率" },
    { id: "flower_box", name: "鲜花窗台种植箱", zone: "落地窗台", sprite: "prop_flower_box", u: 0.73, v: 0.34, cost: 120, owned: false, scale: 0.76, desc: "玫瑰与雏菊相映，激活浪漫打卡角" },
    { id: "bookshelf", name: "慢享原木书架", zone: "前厅卡座", sprite: "prop_bookshelf", u: 0.26, v: 0.66, cost: 210, owned: false, scale: 0.96, desc: "咖啡香伴书香，小费收益显著提高" },
    { id: "pendant", name: "暖光黄铜吊灯", zone: "吊灯门头", sprite: "prop_pendant_lamp", u: 0.48, v: 0.14, cost: 190, owned: false, scale: 0.74, desc: "黄昏与夜晚自动亮起暖金光晕" },
    { id: "chalkboard", name: "门外手绘黑板牌", zone: "外街露天", sprite: "prop_chalkboard", u: 0.86, v: 0.54, cost: 110, owned: false, scale: 0.74, desc: "每日展示天气与高溢价热卖甜品" },
    { id: "rd_table", name: "大理石创意研发台", zone: "后厨研发", sprite: "prop_rd_table", u: 0.22, v: 0.48, cost: 240, owned: false, scale: 0.98, desc: "陈列 6 种独立辅料，研发高分招牌甜品" },
    { id: "trophy_wall", name: "冠军奖杯荣誉墙", zone: "后厨研发", sprite: "prop_trophy_wall", u: 0.36, v: 0.14, cost: 260, owned: false, scale: 0.88, desc: "摆放大赛夺冠奖杯，彰显三星名店底蕴" },
    { id: "tea_platter", name: "瓷壶品茗试吃台", zone: "前厅展示", sprite: "prop_tea_platter", u: 0.58, v: 0.78, cost: 220, owned: false, scale: 0.78, desc: "提供免费花果茶试饮，大幅加速好感增长" },
  ];

  // 18 组开罗式店铺“相性搭配”（全部实装生效并带金色相性连线）
  const SYNERGIES = [
    { id: "syn_1", name: "浪漫打卡角", pair: ["flower_box", "booth_1"], bonusType: "price", value: 0.20, desc: "鲜花窗台 + 临窗双人座：客单价 +20%" },
    { id: "syn_2", name: "香气橱窗", pair: ["display_case", "pendant"], bonusType: "flow", value: 0.25, desc: "玻璃展示柜 + 暖光吊灯：进店客流 +25%" },
    { id: "syn_3", name: "慢享阅读区", pair: ["bookshelf", "booth_2"], bonusType: "tip", value: 0.40, desc: "原木书架 + 中央卡座：小费 +40%" },
    { id: "syn_4", name: "法式街角风情", pair: ["parasol", "chalkboard"], bonusType: "rep", value: 0.25, desc: "露天遮阳座 + 黑板立牌：口碑 +25%" },
    { id: "syn_5", name: "高效微笑结账", pair: ["display_case", "cashier"], bonusType: "price", value: 0.10, desc: "展示柜 + 复古收银台：客单价 +10%" },
    { id: "syn_6", name: "名厨研发角落", pair: ["rd_table", "trophy_wall"], bonusType: "rd", value: 0.15, desc: "创意研发台 + 奖杯墙：研发评分 +15%" },
    { id: "syn_7", name: "午后品茗沙龙", pair: ["tea_platter", "booth_2"], bonusType: "favor", value: 0.35, desc: "试吃茶台 + 中央卡座：好感获取 +35%" },
    { id: "syn_8", name: "橱窗霓虹夜色", pair: ["flower_box", "pendant"], bonusType: "rep", value: 0.18, desc: "鲜花窗台 + 暖光吊灯：黄昏/夜晚口碑 +18%" },
    { id: "syn_9", name: "静谧文学咖啡", pair: ["bookshelf", "cashier"], bonusType: "tip", value: 0.25, desc: "原木书架 + 收银吧台：小费 +25%" },
    { id: "syn_10", name: "门庭若市导流", pair: ["chalkboard", "display_case"], bonusType: "flow", value: 0.20, desc: "黑板立牌 + 展示柜：进店客流 +20%" },
    { id: "syn_11", name: "露天花园下午茶", pair: ["parasol", "flower_box"], bonusType: "price", value: 0.18, desc: "露天遮阳座 + 鲜花窗台：客单价 +18%" },
    { id: "syn_12", name: "试吃种草动线", pair: ["tea_platter", "display_case"], bonusType: "price", value: 0.15, desc: "试吃茶台 + 展示柜：客单价 +15%" },
    { id: "syn_13", name: "冠军招牌陈列", pair: ["trophy_wall", "display_case"], bonusType: "rep", value: 0.22, desc: "奖杯墙 + 展示柜：口碑 +22%" },
    { id: "syn_14", name: "灵感手札工坊", pair: ["rd_table", "bookshelf"], bonusType: "rd", value: 0.12, desc: "创意研发台 + 原木书架：研发评分 +12%" },
    { id: "syn_15", name: "星光茶话角", pair: ["tea_platter", "pendant"], bonusType: "tip", value: 0.22, desc: "试吃茶台 + 暖光吊灯：小费 +22%" },
    { id: "syn_16", name: "街角招牌迎宾", pair: ["chalkboard", "booth_1"], bonusType: "favor", value: 0.20, desc: "黑板立牌 + 临窗卡座：好感 +20%" },
    { id: "syn_17", name: "风铃收银雅座", pair: ["cashier", "pendant"], bonusType: "tip", value: 0.18, desc: "收银台 + 暖光吊灯：小费 +18%" },
    { id: "syn_18", name: "殿堂甜品沙龙", pair: ["trophy_wall", "parasol"], bonusType: "price", value: 0.24, desc: "奖杯荣誉墙 + 露天遮阳座：客单价 +24%" },
  ];

  // 6 种独立建模研发辅料
  const TOPPINGS = [
    { id: "matcha", name: "宇治抹茶罐", color: "#6F9B58", taste: 22, aroma: 28, visual: 20, bestChain: 0 },
    { id: "cream", name: "奶油裱花袋", color: "#FFF3DC", taste: 28, aroma: 18, visual: 26, bestChain: 0 },
    { id: "jam", name: "草莓果酱瓶", color: "#E55A6E", taste: 26, aroma: 22, visual: 28, bestChain: 2 },
    { id: "caramel", name: "焦糖淋酱壶", color: "#C67B34", taste: 25, aroma: 30, visual: 20, bestChain: 1 },
    { id: "mint", name: "薄荷叶盆栽", color: "#58AE8A", taste: 18, aroma: 26, visual: 27, bestChain: 2 },
    { id: "gold", name: "食用金箔小瓶", color: "#F2C448", taste: 20, aroma: 20, visual: 36, bestChain: 3 },
  ];

  // 3 套实景店铺主题
  const THEMES = [
    { id: "french", name: "奶油法式风", bg: "bakery_bg_french.jpg", cost: 0, desc: "拱形薄荷绿橱窗 × 人字拼蜂蜜木地板" },
    { id: "wood", name: "日系原木风", bg: "bakery_bg_wood.jpg", cost: 320, desc: "雪松格栅木窗 × 暖帘与胡桃木长板" },
    { id: "sunroom", name: "阳光玻璃花房", bg: "bakery_bg_sunroom.jpg", cost: 580, desc: "奶油铁艺拱顶花窗 × 斑驳日光花砖" },
  ];

  // 4 种每日天气（每日自动切换门外黑板主题与热卖加成）
  const WEATHERS = [
    { id: "sunny", name: "暖阳晨光", icon: "☀", hotChain: 0, desc: "烘焙甜点热卖 +25%" },
    { id: "rainy", name: "细雨微风", icon: "☂", hotChain: 1, desc: "现磨咖啡热卖 +25%" },
    { id: "breeze", name: "樱花微风", icon: "✿", hotChain: 2, desc: "鲜果特饮热卖 +25%" },
    { id: "golden", name: "假日集市", icon: "★", hotChain: 3, desc: "伴手礼盒热卖 +25%" },
  ];

  // 6 场 7 日周期城市甜品大赛（每 7 天轮转举办，夺冠陈列到奖杯荣誉墙）
  const CONTESTS = [
    { id: "cup_1", day: 7, name: "迎新下午茶杯", focusChain: 0, targetScore: 180, rewardCoins: 260, rewardRep: 60, trophyName: "鎏金下午茶杯" },
    { id: "cup_2", day: 14, name: "春日颜值创意赛", focusChain: 2, targetScore: 220, rewardCoins: 420, rewardRep: 95, trophyName: "草莓皇冠金杯" },
    { id: "cup_3", day: 21, name: "精品手冲香气杯", focusChain: 1, targetScore: 255, rewardCoins: 600, rewardRep: 130, trophyName: "琥珀虹吸金爵" },
    { id: "cup_4", day: 28, name: "城市三星总评大典", focusChain: 3, targetScore: 290, rewardCoins: 900, rewardRep: 200, trophyName: "三星殿堂徽章" },
    { id: "cup_5", day: 35, name: "四季风物大师赛", focusChain: 0, targetScore: 320, rewardCoins: 1100, rewardRep: 240, trophyName: "金麦大师奖杯" },
    { id: "cup_6", day: 42, name: "皇家甜品殿堂赛", focusChain: 3, targetScore: 350, rewardCoins: 1500, rewardRep: 320, trophyName: "梦想皇冠圣杯" },
  ];

  function getItemDef(chainIdx, tier) {
    const ch = CHAINS[chainIdx];
    if (!ch) return null;
    return ch.items[Math.max(0, Math.min(ch.items.length - 1, tier - 1))];
  }

  const BakeryData = {
    BOARD_ROWS: 7,
    BOARD_COLS: 7,
    MAX_TIER: 8,
    MAX_FRIDGE_SLOTS: 18,
    CHAINS,
    PRODUCERS,
    STAFF,
    CUSTOMERS,
    FURNITURE,
    SYNERGIES,
    TOPPINGS,
    THEMES,
    WEATHERS,
    CONTESTS,
    getItemDef,
  };

  if (typeof module !== "undefined" && module.exports) {
    module.exports = BakeryData;
  } else {
    root.BakeryData = BakeryData;
  }
})(typeof window !== "undefined" ? window : globalThis);
