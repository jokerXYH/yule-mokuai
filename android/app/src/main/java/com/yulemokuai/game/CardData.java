package com.yulemokuai.game;

import com.yulemokuai.game.CardTypes.CardDef;
import com.yulemokuai.game.CardTypes.CardInst;
import com.yulemokuai.game.CardTypes.CardKind;
import com.yulemokuai.game.CardTypes.GeneralDef;
import com.yulemokuai.game.CardTypes.SkillDef;
import com.yulemokuai.game.CardTypes.SubType;
import com.yulemokuai.game.CardTypes.Suit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 星海四舰 —— 70 张星海平衡牌堆与 10 艘特性战舰（命名直观、一舰一技、简单耐玩）。
 */
public final class CardData {
    public static final String GAME_TITLE = "星海四舰";
    private CardData() {}

    public static final Map<String, CardDef> DEFS = new LinkedHashMap<>();

    static {
        // 基础指令牌 (36)
        add("sha", "主炮", "攻击 1 伤", CardKind.BASIC, SubType.NONE, "射击射程内一艘战舰，造成 1 点伤害", 44, "炮", 0xFFC24436, 0);
        add("dodge", "护盾", "抵挡攻击", CardKind.BASIC, SubType.NONE, "抵消针对你的【主炮】【追踪弹】或【流星雨】", 58, "盾", 0xFF367696, 0);
        add("peach", "修复", "回复 1 耐久", CardKind.BASIC, SubType.NONE, "回复 1 点耐久，或抢救濒毁战舰", 90, "修", 0xFF3A8A68, 0);
        add("wine", "蓄能", "下炮 +1 伤", CardKind.BASIC, SubType.NONE, "下一发【主炮】伤害 +1；濒毁时也可自救", 66, "蓄", 0xFFA66C33, 0);

        // 战术指令牌 (24)
        add("dismantle", "拆毁", "弃敌 1 牌", CardKind.TRICK, SubType.SINGLE_TRICK, "弃置任意战舰 1 张手牌、装备或禁航锁", 60, "拆", 0xFF52657C, 0);
        add("snatch", "掠夺", "夺邻 1 牌", CardKind.TRICK, SubType.SINGLE_TRICK, "夺取相邻战舰（距 1 内）的 1 张牌", 68, "掠", 0xFF3D8299, 0);
        add("draw2", "补给", "摸 2 张牌", CardKind.TRICK, SubType.SINGLE_TRICK, "立即从牌堆摸 2 张牌", 84, "补", 0xFF367696, 0);
        add("duel", "对射", "轮流出炮", CardKind.TRICK, SubType.SINGLE_TRICK, "与目标轮流出【主炮】，先断火者受 1 伤", 62, "斗", 0xFFC24436, 0);
        add("barbarian", "敌群突袭", "全员出炮", CardKind.TRICK, SubType.AOE, "其余战舰依次出【主炮】击退，否则受 1 伤", 64, "袭", 0xFF9E382B, 0);
        add("arrows", "流星雨", "全员出盾", CardKind.TRICK, SubType.AOE, "其余战舰依次出【护盾】抵挡，否则受 1 伤", 72, "雨", 0xFFB34B2E, 0);
        add("nullify", "反制", "抵消战术", CardKind.TRICK, SubType.SINGLE_TRICK, "抵消一张战术牌对某目标的效果", 74, "反", 0xFF367696, 0);
        add("indulge", "禁航", "跳过出牌", CardKind.TRICK, SubType.DELAY, "锁定目标：其下回合翻牌非红桃则跳过出牌", 70, "禁", 0xFF9C7B30, 0);
        add("garden", "全舰休整", "全员回 1", CardKind.TRICK, SubType.AOE, "所有未满耐久的战舰各回复 1 点耐久", 52, "休", 0xFF3A8A68, 0);
        add("fire", "追踪弹", "远程导弹", CardKind.TRICK, SubType.SINGLE_TRICK, "无视距离发射导弹，目标需出【护盾】否则受 1 伤", 65, "导", 0xFFCF6230, 0);
        add("swap_hand", "调换", "互换 1 牌", CardKind.TRICK, SubType.SINGLE_TRICK, "与目标随机互换 1 张手牌", 54, "换", 0xFF4E768A, 0);
        add("scan", "速射令", "摸 1 加 1 炮", CardKind.TRICK, SubType.SINGLE_TRICK, "摸 1 张牌，本回合额外多出 1 次【主炮】", 76, "速", 0xFFC98C2E, 0);

        // 舰船装备牌 (10)
        add("crossbow", "连射炮", "武器·无限炮", CardKind.EQUIP, SubType.WEAPON, "武器 · 距 1 · 每回合出【主炮】不限次数", 76, "连", 0xFF48596E, 1);
        add("qingfeng", "穿甲炮", "武器·破装甲", CardKind.EQUIP, SubType.WEAPON, "武器 · 距 2 · 【主炮】无视目标装甲", 62, "穿", 0xFF48596E, 2);
        add("iceblade", "电磁炮", "武器·震落牌", CardKind.EQUIP, SubType.WEAPON, "武器 · 距 2 · 【主炮】命中额外震落目标 1 牌", 64, "磁", 0xFF367696, 2);
        add("bagua", "光镜甲", "装甲·判红免盾", CardKind.EQUIP, SubType.ARMOR, "装甲 · 需【护盾】时翻牌为红自动抵消", 78, "镜", 0xFF366578, 0);
        add("renwang", "玄钢甲", "装甲·防黑炮", CardKind.EQUIP, SubType.ARMOR, "装甲 · 黑色（♠♣）【主炮】对你无效", 74, "甲", 0xFF366578, 0);
        add("horse_plus", "远距翼", "引擎·受击距+1", CardKind.EQUIP, SubType.HORSE_PLUS, "引擎 · 他人计算与你的距离 +1", 69, "远", 0xFF6E5C45, 0);
        add("horse_minus", "追击翼", "引擎·攻击距-1", CardKind.EQUIP, SubType.HORSE_MINUS, "引擎 · 你计算与他人的距离 -1", 66, "追", 0xFF6E5C45, 0);
    }

    private static void add(String id, String name, String tag, CardKind k, SubType s, String rule, int ai, String seal, int col, int range) {
        DEFS.put(id, new CardDef(id, name, tag, k, s, rule, ai, seal, col, range));
    }

    private static void put(List<CardInst> deck, int[] uid, String id, Suit suit, int rank) {
        deck.add(new CardInst(uid[0]++, DEFS.get(id), suit, rank));
    }

    /** 生成 70 张星海平衡牌堆 */
    public static List<CardInst> buildShuffledDeck(Random rng) {
        List<CardInst> d = new ArrayList<>(70);
        int[] u = {1};

        // 主炮 18
        for (int r : new int[]{5, 7, 8, 9, 10}) put(d, u, "sha", Suit.SPADE, r);
        for (int r : new int[]{2, 4, 6, 8, 10, 11}) put(d, u, "sha", Suit.CLUB, r);
        for (int r : new int[]{10, 10, 11}) put(d, u, "sha", Suit.HEART, r);
        for (int r : new int[]{6, 7, 9, 13}) put(d, u, "sha", Suit.DIAMOND, r);

        // 护盾 10
        for (int r : new int[]{2, 2, 11, 13}) put(d, u, "dodge", Suit.HEART, r);
        for (int r : new int[]{2, 3, 5, 8, 10, 11}) put(d, u, "dodge", Suit.DIAMOND, r);

        // 修复 6 + 蓄能 2
        for (int r : new int[]{3, 4, 7, 9}) put(d, u, "peach", Suit.HEART, r);
        for (int r : new int[]{12, 12}) put(d, u, "peach", Suit.DIAMOND, r);
        put(d, u, "wine", Suit.SPADE, 3);
        put(d, u, "wine", Suit.CLUB, 9);

        // 战术 24
        put(d, u, "dismantle", Suit.SPADE, 3);
        put(d, u, "dismantle", Suit.SPADE, 12);
        put(d, u, "dismantle", Suit.CLUB, 4);
        put(d, u, "snatch", Suit.SPADE, 4);
        put(d, u, "snatch", Suit.SPADE, 11);
        put(d, u, "snatch", Suit.DIAMOND, 4);
        put(d, u, "draw2", Suit.HEART, 7);
        put(d, u, "draw2", Suit.HEART, 8);
        put(d, u, "draw2", Suit.HEART, 9);
        put(d, u, "duel", Suit.SPADE, 1);
        put(d, u, "duel", Suit.CLUB, 1);
        put(d, u, "barbarian", Suit.SPADE, 7);
        put(d, u, "barbarian", Suit.CLUB, 7);
        put(d, u, "arrows", Suit.HEART, 1);
        put(d, u, "nullify", Suit.SPADE, 11);
        put(d, u, "nullify", Suit.HEART, 12);
        put(d, u, "nullify", Suit.CLUB, 12);
        put(d, u, "indulge", Suit.HEART, 6);
        put(d, u, "indulge", Suit.CLUB, 6);
        put(d, u, "garden", Suit.HEART, 1);
        put(d, u, "fire", Suit.HEART, 3);
        put(d, u, "fire", Suit.DIAMOND, 12);
        put(d, u, "swap_hand", Suit.CLUB, 5);
        put(d, u, "scan", Suit.DIAMOND, 8);

        // 装备 10
        put(d, u, "crossbow", Suit.CLUB, 1);
        put(d, u, "crossbow", Suit.DIAMOND, 1);
        put(d, u, "qingfeng", Suit.SPADE, 6);
        put(d, u, "iceblade", Suit.SPADE, 2);
        put(d, u, "bagua", Suit.SPADE, 2);
        put(d, u, "bagua", Suit.CLUB, 2);
        put(d, u, "renwang", Suit.CLUB, 2);
        put(d, u, "horse_plus", Suit.SPADE, 5);
        put(d, u, "horse_minus", Suit.HEART, 5);
        put(d, u, "horse_minus", Suit.DIAMOND, 13);

        Collections.shuffle(d, rng);
        return d;
    }

    /** 10 艘特性战舰：听名知意、一舰一技（全员 4 耐久基准，旗舰 +1 耐久） */
    public static final GeneralDef[] GENERALS = {
        new GeneralDef("linzhou", "磐石号", "重盾巡洋", "cruiser", "航盟", 4, "磐", 0xFF3E7FA0,
            new SkillDef[]{
                new SkillDef("xingcang", "受创补给", "受伤后摸1牌，剩余耐久≤2改摸2牌", "受伤摸1或2牌", false, false)
            }, "稳住阵线", "装甲吃紧", 0.66f, 0.78f, 0.85f, 0.72f, 0.80f),

        new GeneralDef("luyuan", "掠影号", "突袭快艇", "striker", "航盟", 4, "掠", 0xFF2D6C8F,
            new SkillDef[]{
                new SkillDef("jielue", "突袭夺牌", "用1次摸牌夺敌1牌，耐久为1时免费夺", "摸牌夺敌 1 牌", false, false)
            }, "截走补给", "航线受阻", 0.76f, 0.64f, 0.75f, 0.70f, 0.72f),

        new GeneralDef("shenmo", "荆棘号", "反刺护卫", "recon", "暗潮", 4, "棘", 0xFF64748A,
            new SkillDef[]{
                new SkillDef("jiehuo", "反手夺牌", "受伤后夺攻击者1牌", "受击反夺 1 牌", false, false)
            }, "还你一招", "顺手带走", 0.58f, 0.85f, 0.88f, 0.90f, 0.82f),

        new GeneralDef("zhouning", "领航号", "指挥母舰", "carrier", "星港", 4, "领", 0xFF3A8A68,
            new SkillDef[]{
                new SkillDef("gonggei", "运送补给", "每回合交1牌，回1耐久后摸1牌，耐久≤3摸2牌", "交牌回血摸1", true, false)
            }, "同航共济", "船体受损", 0.64f, 0.76f, 0.94f, 0.76f, 0.74f),

        new GeneralDef("chifeng", "赤锋号", "双刃战舰", "blade", "赤火", 4, "锋", 0xFFC24436,
            new SkillDef[]{
                new SkillDef("chiren", "赤火双射", "红牌当【主炮】、每回合 2 炮，命中摸 1 牌", "红牌2炮·中摸1", false, false)
            }, "主炮齐发", "擦过外甲", 0.90f, 0.62f, 0.78f, 0.65f, 0.82f),

        new GeneralDef("baisun", "白隼号", "机动截击", "interceptor", "星港", 4, "隼", 0xFF44827D,
            new SkillDef[]{
                new SkillDef("huixuan", "攻防切换", "炮盾互换，挡击摸1牌，回合末耐久≤3且手牌≤1再摸1牌", "炮盾互换·续航", false, false)
            }, "侧翼切入", "惊险擦过", 0.74f, 0.88f, 0.80f, 0.72f, 0.78f),

        new GeneralDef("jiangheng", "星库号", "补给货舰", "tender", "商团", 4, "库", 0xFFC98C2E,
            new SkillDef[]{
                new SkillDef("zhengbei", "调仓换牌", "每回合换1牌，手牌≥3换2牌，受伤多摸1牌", "弃旧牌换新牌", true, false)
            }, "重整货舱", "航速略降", 0.68f, 0.76f, 0.84f, 0.80f, 0.86f),

        new GeneralDef("xingzhuo", "烈焰号", "灼热炮舰", "corona", "赤火", 4, "焰", 0xFFCF6230,
            new SkillDef[]{
                new SkillDef("zhuoxin", "烈焰灼烧", "限1次：弃任意 1 张牌，直伤距 2 内 1 艘敌舰", "弃 1 牌直伤敌舰", true, false)
            }, "炉芯升温", "散热过载", 0.84f, 0.66f, 0.84f, 0.82f, 0.72f),

        new GeneralDef("suwen", "星愈号", "医疗救护", "medic", "商团", 4, "愈", 0xFF528C56,
            new SkillDef[]{
                new SkillDef("jijiu", "紧急救护", "限1次：弃 1 红牌回 1 耐久并摸 1；濒毁红牌救命", "弃红回血摸1", true, false)
            }, "修复接通", "护住药舱", 0.56f, 0.82f, 0.96f, 0.78f, 0.70f),

        new GeneralDef("tieyue", "铁岳号", "重装无畏", "dread", "暗潮", 4, "岳", 0xFF804E3D,
            new SkillDef[]{
                new SkillDef("zhongpao", "重炮破甲", "首炮无视装甲，需双盾抵挡，命中摸1牌", "首炮双盾·中摸1", false, false)
            }, "硬吃一炮", "力道不小", 0.94f, 0.58f, 0.72f, 0.62f, 0.86f)
    };
}
