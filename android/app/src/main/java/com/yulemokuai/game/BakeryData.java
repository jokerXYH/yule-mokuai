package com.yulemokuai.game;

/**
 * 《梦想甜品屋》全量静态数据定义（与 Web 端 bakery_data.js 1:1 严格同构，纯 Java 17 无 Android 依赖）。
 */
public final class BakeryData {
    public static final int BOARD_ROWS = 7;
    public static final int BOARD_COLS = 7;
    public static final int BOARD_SIZE = 49;
    public static final int MAX_TIER = 8;
    public static final int MAX_FRIDGE_SLOTS = 18;

    public static final class ItemDef {
        public final int chainIdx;
        public final int tier;
        public final String key;
        public final String name;
        public final int price;

        public ItemDef(int chainIdx, int tier, String key, String name, int price) {
            this.chainIdx = chainIdx;
            this.tier = tier;
            this.key = key;
            this.name = name;
            this.price = price;
        }
    }

    public static final class ChainDef {
        public final String id, name, producerId, producerName;
        public final int color;
        public final ItemDef[] items;

        public ChainDef(String id, String name, String producerId, String producerName, int color, ItemDef[] items) {
            this.id = id;
            this.name = name;
            this.producerId = producerId;
            this.producerName = producerName;
            this.color = color;
            this.items = items;
        }
    }

    public static final class ProducerDef {
        public final String id, name, sprite;
        public final int chainIdx, unlockCost;
        public final int[] upgradeCosts;

        public ProducerDef(String id, int chainIdx, String name, String sprite, int unlockCost, int[] upgradeCosts) {
            this.id = id;
            this.chainIdx = chainIdx;
            this.name = name;
            this.sprite = sprite;
            this.unlockCost = unlockCost;
            this.upgradeCosts = upgradeCosts;
        }
    }

    public static final class StaffDef {
        public final String id, name, title, propKey;
        public final float homeU, homeV, workU, workV;
        public final String[] lines;

        public StaffDef(String id, String name, String title, String propKey,
                        float homeU, float homeV, float workU, float workV, String[] lines) {
            this.id = id;
            this.name = name;
            this.title = title;
            this.propKey = propKey;
            this.homeU = homeU;
            this.homeV = homeV;
            this.workU = workU;
            this.workV = workV;
            this.lines = lines;
        }
    }

    public static final class CustomerDef {
        public final String id, name, role, idleAct, propKey, quote;
        public final int favChain;
        public final String[] stories;

        public CustomerDef(String id, String name, String role, int favChain,
                           String idleAct, String propKey, String quote, String[] stories) {
            this.id = id;
            this.name = name;
            this.role = role;
            this.favChain = favChain;
            this.idleAct = idleAct;
            this.propKey = propKey;
            this.quote = quote;
            this.stories = stories;
        }

        public boolean isVip() {
            return "vip".equals(role);
        }
    }

    public static final class FurnitureDef {
        public final String id, name, zone, sprite, desc;
        public final float u, v, scale;
        public final int cost;
        public final boolean isSeat;

        public FurnitureDef(String id, String name, String zone, String sprite,
                            float u, float v, int cost, float scale, boolean isSeat, String desc) {
            this.id = id;
            this.name = name;
            this.zone = zone;
            this.sprite = sprite;
            this.u = u;
            this.v = v;
            this.cost = cost;
            this.scale = scale;
            this.isSeat = isSeat;
            this.desc = desc;
        }
    }

    public static final class SynergyDef {
        public final String id, name, a, b, bonusType, desc;
        public final float value;

        public SynergyDef(String id, String name, String a, String b, String bonusType, float value, String desc) {
            this.id = id;
            this.name = name;
            this.a = a;
            this.b = b;
            this.bonusType = bonusType;
            this.value = value;
            this.desc = desc;
        }
    }

    public static final class ToppingDef {
        public final String id, name;
        public final int color, taste, aroma, visual, bestChain;

        public ToppingDef(String id, String name, int color, int taste, int aroma, int visual, int bestChain) {
            this.id = id;
            this.name = name;
            this.color = color;
            this.taste = taste;
            this.aroma = aroma;
            this.visual = visual;
            this.bestChain = bestChain;
        }
    }

    public static final class ThemeDef {
        public final String id, name, bg, desc;
        public final int cost;

        public ThemeDef(String id, String name, String bg, int cost, String desc) {
            this.id = id;
            this.name = name;
            this.bg = bg;
            this.cost = cost;
            this.desc = desc;
        }
    }

    public static final class WeatherDef {
        public final String id, name, icon, desc;
        public final int hotChain;

        public WeatherDef(String id, String name, String icon, int hotChain, String desc) {
            this.id = id;
            this.name = name;
            this.icon = icon;
            this.hotChain = hotChain;
            this.desc = desc;
        }
    }

    public static final class ContestDef {
        public final String id, name, trophyName;
        public final int day, focusChain, targetScore, rewardCoins, rewardRep;

        public ContestDef(String id, int day, String name, int focusChain,
                          int targetScore, int rewardCoins, int rewardRep, String trophyName) {
            this.id = id;
            this.day = day;
            this.name = name;
            this.focusChain = focusChain;
            this.targetScore = targetScore;
            this.rewardCoins = rewardCoins;
            this.rewardRep = rewardRep;
            this.trophyName = trophyName;
        }
    }

    public static final ChainDef[] CHAINS = {
        new ChainDef("bake", "烘焙甜点", "oven", "石窑烘焙烤箱", 0xFFE8A262, new ItemDef[] {
            new ItemDef(0, 1, "bake_1", "金黄麦穗", 4),
            new ItemDef(0, 2, "bake_2", "石磨面粉", 9),
            new ItemDef(0, 3, "bake_3", "手作面团", 18),
            new ItemDef(0, 4, "bake_4", "法式牛角包", 36),
            new ItemDef(0, 5, "bake_5", "奶油泡芙", 72),
            new ItemDef(0, 6, "bake_6", "草莓慕斯", 145),
            new ItemDef(0, 7, "bake_7", "双层莓果蛋糕", 290),
            new ItemDef(0, 8, "bake_8", "皇冠典礼蛋糕", 580),
        }),
        new ChainDef("coffee", "现磨咖啡", "coffee", "意式咖啡机", 0xFF9A674A, new ItemDef[] {
            new ItemDef(1, 1, "coffee_1", "烘培咖啡豆", 4),
            new ItemDef(1, 2, "coffee_2", "现磨咖啡粉", 9),
            new ItemDef(1, 3, "coffee_3", "意式浓缩", 18),
            new ItemDef(1, 4, "coffee_4", "冰萃美式", 36),
            new ItemDef(1, 5, "coffee_5", "拉花拿铁", 72),
            new ItemDef(1, 6, "coffee_6", "焦糖玛奇朵", 145),
            new ItemDef(1, 7, "coffee_7", "海盐云朵咖", 290),
            new ItemDef(1, 8, "coffee_8", "虹吸壶套装", 580),
        }),
        new ChainDef("fruit", "鲜果特饮", "fruit", "鲜果饮品台", 0xFFE06A7E, new ItemDef[] {
            new ItemDef(2, 1, "fruit_1", "红颜草莓", 4),
            new ItemDef(2, 2, "fruit_2", "鲜切果盘", 9),
            new ItemDef(2, 3, "fruit_3", "手打柠檬茶", 18),
            new ItemDef(2, 4, "fruit_4", "多肉葡萄冰", 36),
            new ItemDef(2, 5, "fruit_5", "芝士莓莓奶盖", 72),
            new ItemDef(2, 6, "fruit_6", "杨枝甘露", 145),
            new ItemDef(2, 7, "fruit_7", "星空果饮", 290),
            new ItemDef(2, 8, "fruit_8", "水晶水果茶塔", 580),
        }),
        new ChainDef("gift", "伴手礼盒", "gift", "丝带礼盒工作台", 0xFFB47EC8, new ItemDef[] {
            new ItemDef(3, 1, "gift_1", "手绘包装纸", 5),
            new ItemDef(3, 2, "gift_2", "蜜桃缎丝带", 10),
            new ItemDef(3, 3, "gift_3", "曲奇复古铁盒", 22),
            new ItemDef(3, 4, "gift_4", "法式马卡龙盒", 44),
            new ItemDef(3, 5, "gift_5", "野餐甜点篮", 88),
            new ItemDef(3, 6, "gift_6", "双层下午茶盒", 175),
            new ItemDef(3, 7, "gift_7", "鎏金节日礼箱", 350),
            new ItemDef(3, 8, "gift_8", "镇店皇冠宝盒", 700),
        }),
    };

    public static final ProducerDef[] PRODUCERS = {
        new ProducerDef("oven", 0, "石窑烘焙烤箱", "mach_oven", 0, new int[] {0, 120, 320, 720}),
        new ProducerDef("coffee", 1, "意式咖啡机", "mach_coffee", 0, new int[] {0, 140, 360, 780}),
        new ProducerDef("fruit", 2, "鲜果饮品台", "mach_fruit", 180, new int[] {0, 180, 420, 860}),
        new ProducerDef("gift", 3, "丝带礼盒工作台", "mach_gift", 340, new int[] {0, 220, 480, 960}),
    };

    public static final StaffDef[] STAFF = {
        new StaffDef("mgr", "店长", "全能主理人", "notepad", 0.34f, 0.34f, 0.46f, 0.34f, new String[]{"今天也要烤出暖暖的香气！", "欢迎光临梦想甜品屋~"}),
        new StaffDef("baker", "阿朗", "首席烘焙师", "rolling_pin", 0.16f, 0.22f, 0.22f, 0.24f, new String[]{"面团醒发得恰到好处！", "石窑火候刚刚好~"}),
        new StaffDef("barista", "柚子", "拉花咖啡师", "milk_pitcher", 0.30f, 0.20f, 0.35f, 0.24f, new String[]{"刚萃好的油脂好绵密~", "来一杯暖手拉花拿铁吧"}),
        new StaffDef("waiter", "桃桃", "甜心店员", "wood_tray", 0.54f, 0.44f, 0.62f, 0.56f, new String[]{"请慢用，小心烫口哦~", "托盘稳稳当当！"}),
        new StaffDef("advisor", "沈老师", "创意研发顾问", "recipe_book", 0.22f, 0.46f, 0.24f, 0.48f, new String[]{"抹茶配草莓的酸甜很妙！", "这道配方有夺冠潜质！"}),
    };

    public static final CustomerDef[] CUSTOMERS = {
        new CustomerDef("painter", "林小画", "regular", 0, "sketch", "brush", "这里的奶油光影好适合写生！", new String[]{"初访被草莓慕斯吸引", "画册画满窗花", "绘制限定菜单", "筹备甜品画展", "赠予水彩原画"}),
        new CustomerDef("coder", "陈默", "regular", 1, "phone", "phone", "一杯冰美式，Bug 全部退散。", new String[]{"深夜路过闻香", "拉花撑过发版周", "优化点单小算盘", "午后慢品海盐咖", "最治愈的秘密基地"}),
        new CustomerDef("grandpa", "周大爷", "regular", 0, "shiba", "cane", "阿柴一闻到泡芙香就摇尾巴啦！", new String[]{"牵阿柴来买软包", "阿柴记住门边垫", "每天准点喝下午茶", "分享老城饼铺回忆", "整条街最暖心小店"}),
        new CustomerDef("student", "苏糖", "regular", 2, "phone", "phone", "放学后的芝士莓莓最幸福了！", new String[]{"考完买柠檬茶", "带同桌打卡葡萄冰", "窗边写完志愿表", "进步就吃泡芙", "放假第一个回店报到"}),
        new CustomerDef("florist", "花店顾姐", "regular", 2, "admire", "flower_basket", "窗台玫瑰配果茶，绝配！", new String[]{"送花顺道歇脚", "常赠窗台鲜玫瑰", "交流裱花配色", "合办鲜花下午茶", "街角双星好邻居"}),
        new CustomerDef("kid", "乐乐", "regular", 0, "admire", "lollipop", "哇！泡芙比我的拳头还大！", new String[]{"踮脚贴玻璃展示柜", "考满分换大泡芙", "折纸厨师帽", "立志当甜品师", "送来可爱全家福"}),
        new CustomerDef("photo", "陆远", "regular", 1, "camera", "camera", "咔嚓！这个光线和拉花太出片了！", new String[]{"被黄铜风铃吸引", "拍下四季光影", "拍摄招牌胶片写真", "收录城市治愈图鉴", "店内举办暖光影展"}),
        new CustomerDef("dancer", "白阿姨", "regular", 2, "admire", "silk_scarf", "清甜不腻，排练完喝一口太舒心。", new String[]{"排练后买果盘", "最爱杨枝甘露", "赞美风铃华尔兹", "舞团包场庆功", "编排风铃圆舞曲"}),
        new CustomerDef("courier", "阿飞", "regular", 1, "phone", "parcel", "趁送单间隙来口冰美式续命！", new String[]{"取伴手礼盒相识", "酷暑喝到冰美式", "全街最靠谱护送员", "寄来家乡鲜芒果", "跑单路上最亮暖灯"}),
        new CustomerDef("bookman", "老秦", "regular", 1, "book", "hardcover_book", "书香配咖啡香，一下午眨眼就过。", new String[]{"抱旧书推门而入", "整理慢享原木书架", "推荐百年烘焙图谱", "主持周末读书会", "写进书店年度随笔"}),
        new CustomerDef("twins", "小满与小圆", "regular", 3, "admire", "twin_doll", "姐姐吃草莓，妹妹吃奶油马卡龙~", new String[]{"手拉手数马卡龙", "丝带绑在手腕上", "最爱逗门口小柴犬", "生日订双层蛋糕", "全世界最甜的地方"}),
        new CustomerDef("nurse", "小敏", "regular", 0, "admire", "cup", "下夜班吃到温热可颂，瞬间满血。", new String[]{"清晨下班闻黄油香", "店长留刚出炉可颂", "云朵咖融化疲惫", "带同事享下午茶", "守护城市的温柔回响"}),
        new CustomerDef("critic", "莫先生", "vip", 0, "book", "star_book", "嗯…酥皮层次与果酸平衡堪称艺术！", new String[]{"微服私访品鉴", "画下第一枚金星", "称赞招牌三星潜质", "盛邀参加总评大赛", "授予城市三星殿堂认证"}),
        new CustomerDef("blogger", "橘子酱", "vip", 3, "camera", "selfie_ring", "家人们快看！这盒镇店宝盒美哭了！", new String[]{"举补光灯偶遇花窗", "视频带火甜品街", "合拍治愈备料日常", "评为治愈榜第一", "新品首发第一时间打卡"}),
        new CustomerDef("granny", "糖果奶奶", "vip", 3, "admire", "candy_tin", "这股温柔的黄油香，像极了五十年前。", new String[]{"捧铁盒寻老味道", "传授焦糖熬制秘诀", "佳节定走整箱礼盒", "分享欧洲甜点手札", "托付祖传鎏金糖果秘方"}),
    };

    public static final FurnitureDef[] FURNITURE = {
        new FurnitureDef("display_case", "曲面玻璃展示柜", "前厅展示", "prop_display_case", 0.44f, 0.42f, 0, 1.02f, false, "展示招牌甜品吸引客流"),
        new FurnitureDef("cashier", "黄铜复古收银台", "收银吧台", "prop_cashier", 0.56f, 0.28f, 0, 0.92f, false, "结账与小费玻璃罐核心工位"),
        new FurnitureDef("booth_1", "临窗法式双人座", "前厅卡座", "prop_booth_table", 0.66f, 0.54f, 0, 1.05f, true, "阳光洒落的招牌卡座"),
        new FurnitureDef("booth_2", "中央奶油双人座", "前厅卡座", "prop_booth_table", 0.46f, 0.68f, 160, 1.05f, true, "扩增客席接待更多常客"),
        new FurnitureDef("parasol", "露天条纹遮阳座", "外街露天", "prop_parasol_table", 0.80f, 0.72f, 280, 1.08f, true, "街角微风慢座提升口碑"),
        new FurnitureDef("flower_box", "鲜花窗台种植箱", "落地窗台", "prop_flower_box", 0.73f, 0.34f, 120, 0.76f, false, "激活浪漫打卡角相性"),
        new FurnitureDef("bookshelf", "慢享原木书架", "前厅卡座", "prop_bookshelf", 0.26f, 0.66f, 210, 0.96f, false, "咖啡香伴书香小费大涨"),
        new FurnitureDef("pendant", "暖光黄铜吊灯", "吊灯门头", "prop_pendant_lamp", 0.48f, 0.14f, 190, 0.74f, false, "黄昏夜晚自动亮起暖光"),
        new FurnitureDef("chalkboard", "门外手绘黑板牌", "外街露天", "prop_chalkboard", 0.86f, 0.54f, 110, 0.74f, false, "展示今日天气与热卖甜品"),
        new FurnitureDef("rd_table", "大理石创意研发台", "后厨研发", "prop_rd_table", 0.22f, 0.48f, 240, 0.98f, false, "陈列 6 种辅料研发招牌"),
        new FurnitureDef("trophy_wall", "冠军奖杯荣誉墙", "后厨研发", "prop_trophy_wall", 0.36f, 0.14f, 260, 0.88f, false, "摆放大赛夺冠立体奖杯"),
        new FurnitureDef("tea_platter", "瓷壶品茗试吃台", "前厅展示", "prop_tea_platter", 0.58f, 0.78f, 220, 0.78f, false, "免费试饮加速常客好感"),
    };

    public static final SynergyDef[] SYNERGIES = {
        new SynergyDef("syn_1", "浪漫打卡角", "flower_box", "booth_1", "price", 0.20f, "客单价 +20%"),
        new SynergyDef("syn_2", "香气橱窗", "display_case", "pendant", "flow", 0.25f, "进店客流 +25%"),
        new SynergyDef("syn_3", "慢享阅读区", "bookshelf", "booth_2", "tip", 0.40f, "小费 +40%"),
        new SynergyDef("syn_4", "法式街角风情", "parasol", "chalkboard", "rep", 0.25f, "口碑 +25%"),
        new SynergyDef("syn_5", "高效微笑结账", "display_case", "cashier", "price", 0.10f, "客单价 +10%"),
        new SynergyDef("syn_6", "名厨研发角落", "rd_table", "trophy_wall", "rd", 0.15f, "研发评分 +15%"),
        new SynergyDef("syn_7", "午后品茗沙龙", "tea_platter", "booth_2", "favor", 0.35f, "好感 +35%"),
        new SynergyDef("syn_8", "橱窗霓虹夜色", "flower_box", "pendant", "rep", 0.18f, "口碑 +18%"),
        new SynergyDef("syn_9", "静谧文学咖啡", "bookshelf", "cashier", "tip", 0.25f, "小费 +25%"),
        new SynergyDef("syn_10", "门庭若市导流", "chalkboard", "display_case", "flow", 0.20f, "客流 +20%"),
        new SynergyDef("syn_11", "露天花园下午茶", "parasol", "flower_box", "price", 0.18f, "客单价 +18%"),
        new SynergyDef("syn_12", "试吃种草动线", "tea_platter", "display_case", "price", 0.15f, "客单价 +15%"),
        new SynergyDef("syn_13", "冠军招牌陈列", "trophy_wall", "display_case", "rep", 0.22f, "口碑 +22%"),
        new SynergyDef("syn_14", "灵感手札工坊", "rd_table", "bookshelf", "rd", 0.12f, "研发 +12%"),
        new SynergyDef("syn_15", "星光茶话角", "tea_platter", "pendant", "tip", 0.22f, "小费 +22%"),
        new SynergyDef("syn_16", "街角招牌迎宾", "chalkboard", "booth_1", "favor", 0.20f, "好感 +20%"),
        new SynergyDef("syn_17", "风铃收银雅座", "cashier", "pendant", "tip", 0.18f, "小费 +18%"),
        new SynergyDef("syn_18", "殿堂甜品沙龙", "trophy_wall", "parasol", "price", 0.24f, "客单价 +24%"),
    };

    public static final ToppingDef[] TOPPINGS = {
        new ToppingDef("matcha", "宇治抹茶罐", 0xFF6F9B58, 22, 28, 20, 0),
        new ToppingDef("cream", "奶油裱花袋", 0xFFFFF3DC, 28, 18, 26, 0),
        new ToppingDef("jam", "草莓果酱瓶", 0xFFE55A6E, 26, 22, 28, 2),
        new ToppingDef("caramel", "焦糖淋酱壶", 0xFFC67B34, 25, 30, 20, 1),
        new ToppingDef("mint", "薄荷叶盆栽", 0xFF58AE8A, 18, 26, 27, 2),
        new ToppingDef("gold", "食用金箔小瓶", 0xFFF2C448, 20, 20, 36, 3),
    };

    public static final ThemeDef[] THEMES = {
        new ThemeDef("french", "奶油法式风", "bakery_bg_french.jpg", 0, "拱形薄荷绿橱窗 × 人字拼蜂蜜木地板"),
        new ThemeDef("wood", "日系原木风", "bakery_bg_wood.jpg", 320, "雪松格栅木窗 × 暖帘与胡桃木长板"),
        new ThemeDef("sunroom", "阳光玻璃花房", "bakery_bg_sunroom.jpg", 580, "奶油铁艺拱顶花窗 × 斑驳日光花砖"),
    };

    public static final WeatherDef[] WEATHERS = {
        new WeatherDef("sunny", "暖阳晨光", "☀", 0, "烘焙甜点热卖 +25%"),
        new WeatherDef("rainy", "细雨微风", "☂", 1, "现磨咖啡热卖 +25%"),
        new WeatherDef("breeze", "樱花微风", "✿", 2, "鲜果特饮热卖 +25%"),
        new WeatherDef("golden", "假日集市", "★", 3, "伴手礼盒热卖 +25%"),
    };

    public static final ContestDef[] CONTESTS = {
        new ContestDef("cup_1", 7, "迎新下午茶杯", 0, 180, 260, 60, "鎏金下午茶杯"),
        new ContestDef("cup_2", 14, "春日颜值创意赛", 2, 220, 420, 95, "草莓皇冠金杯"),
        new ContestDef("cup_3", 21, "精品手冲香气杯", 1, 255, 600, 130, "琥珀虹吸金爵"),
        new ContestDef("cup_4", 28, "城市三星总评大典", 3, 290, 900, 200, "三星殿堂徽章"),
        new ContestDef("cup_5", 35, "四季风物大师赛", 0, 320, 1100, 240, "金麦大师奖杯"),
        new ContestDef("cup_6", 42, "皇家甜品殿堂赛", 3, 350, 1500, 320, "梦想皇冠圣杯"),
    };

    public static ItemDef getItem(int chainIdx, int tier) {
        if (chainIdx < 0 || chainIdx >= CHAINS.length) return CHAINS[0].items[0];
        int idx = Math.max(0, Math.min(MAX_TIER - 1, tier - 1));
        return CHAINS[chainIdx].items[idx];
    }

    public static ProducerDef findProducer(String id) {
        for (ProducerDef p : PRODUCERS) if (p.id.equals(id)) return p;
        return null;
    }

    public static FurnitureDef findFurniture(String id) {
        for (FurnitureDef f : FURNITURE) if (f.id.equals(id)) return f;
        return null;
    }

    public static CustomerDef findCustomer(String id) {
        for (CustomerDef c : CUSTOMERS) if (c.id.equals(id)) return c;
        return CUSTOMERS[0];
    }

    public static ToppingDef findTopping(String id) {
        for (ToppingDef t : TOPPINGS) if (t.id.equals(id)) return t;
        return null;
    }

    public static ThemeDef findTheme(String id) {
        for (ThemeDef t : THEMES) if (t.id.equals(id)) return t;
        return THEMES[0];
    }

    public static ContestDef findContest(String id) {
        for (ContestDef c : CONTESTS) if (c.id.equals(id)) return c;
        return null;
    }
}
