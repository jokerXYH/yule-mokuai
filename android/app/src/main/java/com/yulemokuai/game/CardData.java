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
 * 烽火四局 精简平衡 68 张牌堆与 10 位原创重构武将数据表。
 */
public final class CardData {
    public static final String GAME_TITLE = "烽火四局";
    private CardData() {}

    public static final Map<String, CardDef> DEFS = new LinkedHashMap<>();

    static {
        add("sha", "杀", CardKind.BASIC, SubType.NONE, "攻打攻击范围内一名角色，造 1 伤", 42, "伐", 0xFFB83227, 0);
        add("dodge", "闪", CardKind.BASIC, SubType.NONE, "抵消针对你的【杀】或【万箭】", 56, "避", 0xFF274C5E, 0);
        add("peach", "桃", CardKind.BASIC, SubType.NONE, "回复 1 点体力，或救濒死角色", 90, "济", 0xFF3E7057, 0);
        add("wine", "酒", CardKind.BASIC, SubType.NONE, "本回合下张【杀】伤 +1，或濒死自救", 68, "酣", 0xFF7B4B85, 0);

        add("dismantle", "过河拆桥", CardKind.TRICK, SubType.SINGLE_TRICK, "弃置任意角色 1 张手牌或装备", 58, "拆", 0xFF5C4B3B, 0);
        add("snatch", "顺手牵羊", CardKind.TRICK, SubType.SINGLE_TRICK, "获得距 1 以内角色 1 张牌", 66, "牵", 0xFF5C4B3B, 0);
        add("draw2", "无中生有", CardKind.TRICK, SubType.SINGLE_TRICK, "自己摸 2 张牌", 82, "谋", 0xFF274C5E, 0);
        add("duel", "决斗", CardKind.TRICK, SubType.SINGLE_TRICK, "与目标轮流出【杀】，先断者掉 1 血", 62, "决", 0xFFB83227, 0);
        add("barbarian", "南蛮入侵", CardKind.TRICK, SubType.AOE, "其他角色依次出【杀】，否则掉 1 血", 64, "蛮", 0xFF8C2119, 0);
        add("arrows", "万箭齐发", CardKind.TRICK, SubType.AOE, "其他角色依次出【闪】，否则掉 1 血", 72, "箭", 0xFF8C2119, 0);
        add("nullify", "无懈可击", CardKind.TRICK, SubType.SINGLE_TRICK, "抵消一张锦囊对某目标的效果", 74, "破", 0xFF274C5E, 0);
        add("indulge", "乐不思蜀", CardKind.TRICK, SubType.DELAY, "判定非红桃则跳过出牌阶段", 70, "羁", 0xFF6B532B, 0);
        add("garden", "桃园结义", CardKind.TRICK, SubType.AOE, "所有存活角色各回复 1 点体力", 52, "宴", 0xFF3E7057, 0);
        add("fire", "火攻", CardKind.TRICK, SubType.SINGLE_TRICK, "弃与目标亮出牌同花色的手牌造 1 伤", 55, "炎", 0xFFC95B3C, 0);

        add("crossbow", "连弩", CardKind.EQUIP, SubType.WEAPON, "距 1 · 出牌阶段出【杀】不限次数", 76, "弩", 0xFF4A4038, 1);
        add("qingfeng", "青锋剑", CardKind.EQUIP, SubType.WEAPON, "距 2 · 出【杀】无视目标防具", 62, "剑", 0xFF4A4038, 2);
        add("iceblade", "寒冰刃", CardKind.EQUIP, SubType.WEAPON, "距 2 · 【杀】命中可改为弃敌 2 张牌", 60, "刃", 0xFF274C5E, 2);
        add("bagua", "八卦阵", CardKind.EQUIP, SubType.ARMOR, "需出【闪】时判定为红则视为闪避", 78, "阵", 0xFF3A4F5A, 0);
        add("renwang", "仁王盾", CardKind.EQUIP, SubType.ARMOR, "黑色的【杀】对你无效", 74, "盾", 0xFF3A4F5A, 0);
        add("horse_plus", "绝影(+1)", CardKind.EQUIP, SubType.HORSE_PLUS, "他人计算与你的距离 +1", 69, "守", 0xFF7D5A36, 0);
        add("horse_minus", "踏雪(-1)", CardKind.EQUIP, SubType.HORSE_MINUS, "你计算与他人的距离 -1", 66, "疾", 0xFF7D5A36, 0);
    }

    private static void add(String id, String name, CardKind k, SubType s, String rule, int ai, String seal, int col, int range) {
        DEFS.put(id, new CardDef(id, name, k, s, rule, ai, seal, col, range));
    }

    private static void put(List<CardInst> deck, int[] uid, String id, Suit suit, int rank) {
        deck.add(new CardInst(uid[0]++, DEFS.get(id), suit, rank));
    }

    /** 生成标准 68 张牌堆并洗牌 */
    public static List<CardInst> buildShuffledDeck(Random rng) {
        List<CardInst> d = new ArrayList<>(68);
        int[] u = {1};

        // 杀 18张
        for (int r : new int[]{5, 7, 8, 9, 10}) put(d, u, "sha", Suit.SPADE, r);
        for (int r : new int[]{2, 4, 6, 8, 10, 11}) put(d, u, "sha", Suit.CLUB, r);
        for (int r : new int[]{10, 10, 11}) put(d, u, "sha", Suit.HEART, r);
        for (int r : new int[]{6, 7, 9, 13}) put(d, u, "sha", Suit.DIAMOND, r);

        // 闪 10张
        for (int r : new int[]{2, 2, 11, 13}) put(d, u, "dodge", Suit.HEART, r);
        for (int r : new int[]{2, 3, 5, 8, 10, 11}) put(d, u, "dodge", Suit.DIAMOND, r);

        // 桃 6张
        for (int r : new int[]{3, 4, 7, 9}) put(d, u, "peach", Suit.HEART, r);
        for (int r : new int[]{12, 12}) put(d, u, "peach", Suit.DIAMOND, r);

        // 酒 2张
        put(d, u, "wine", Suit.SPADE, 3);
        put(d, u, "wine", Suit.CLUB, 9);

        // 锦囊 22张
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

        // 装备 10张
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

    public static final GeneralDef[] GENERALS = {
        new GeneralDef("caocao", "曹操", "孟德", "魏", 4, "魏", 0xFF274C5E,
            new SkillDef[]{
                new SkillDef("lianfeng", "敛锋", "每受 1 伤立即摸 2 张牌。", false, false),
                new SkillDef("hujia", "护驾", "为主公被杀时忠臣可代闪。", false, true)
            }, "且看此局如何。", "失策，记下了。", 0.65f, 0.78f, 0.85f, 0.72f, 0.80f),

        new GeneralDef("zhangliao", "张辽", "文远", "魏", 4, "辽", 0xFF355C72,
            new SkillDef[]{
                new SkillDef("xiying", "袭营", "摸牌少摸 1 张，改为夺最多 2 人各 1 牌。", false, false)
            }, "破阵先夺其锋。", "好快的反击。", 0.78f, 0.62f, 0.75f, 0.68f, 0.70f),

        new GeneralDef("simayi", "司马懿", "仲达", "魏", 3, "宣", 0xFF4A4E57,
            new SkillDef[]{
                new SkillDef("fanzhi", "反制", "每受 1 伤夺取来源 1 张牌。", false, false),
                new SkillDef("guimou", "鬼谋", "黑判定后可再摸 1 张。", false, false)
            }, "急什么，看后手。", "这笔账留着。", 0.52f, 0.88f, 0.90f, 0.92f, 0.85f),

        new GeneralDef("liubei", "刘备", "玄德", "蜀", 4, "汉", 0xFF3E7057,
            new SkillDef[]{
                new SkillDef("fengan", "分甘", "限1次：交 1 张牌给他人，受伤则回 1 血。", true, false),
                new SkillDef("jijiang", "激将", "为主公首杀被闪时摸 1 张。", false, true)
            }, "同舟共济，莫失分寸。", "护不住弟兄吗。", 0.55f, 0.74f, 0.95f, 0.75f, 0.72f),

        new GeneralDef("guanyu", "关羽", "云长", "蜀", 4, "武", 0xFFB83227,
            new SkillDef[]{
                new SkillDef("daoshi", "刀势", "红牌可作【杀】，每回合可出 2 张杀。", false, false)
            }, "看刀。", "皮肉之伤，无碍。", 0.90f, 0.60f, 0.78f, 0.65f, 0.82f),

        new GeneralDef("zhaoyun", "赵云", "子龙", "蜀", 4, "龙", 0xFF46736A,
            new SkillDef[]{
                new SkillDef("huima", "回马", "【杀】【闪】可互相替代打出。", false, false)
            }, "进退有度。", "差之毫厘。", 0.72f, 0.90f, 0.80f, 0.70f, 0.76f),

        new GeneralDef("sunquan", "孙权", "仲谋", "吴", 4, "吴", 0xFFC48324,
            new SkillDef[]{
                new SkillDef("lipai", "理牌", "限1次：弃至多 2 张牌，摸等量+1 张。", true, false)
            }, "重理一番手牌。", "稳住江东。", 0.68f, 0.76f, 0.84f, 0.82f, 0.88f),

        new GeneralDef("zhouyu", "周瑜", "公瑾", "吴", 3, "周", 0xFFC95B3C,
            new SkillDef[]{
                new SkillDef("bowen", "博闻", "摸牌阶段多摸 1 张。", false, false),
                new SkillDef("gongxin", "攻心", "限1次：弃 1 红牌，直伤距 2 内 1 人。", true, false)
            }, "火候恰到好处。", "竟被你看破。", 0.84f, 0.66f, 0.86f, 0.84f, 0.70f),

        new GeneralDef("huatuo", "华佗", "元化", "群", 3, "医", 0xFF5A7C4A,
            new SkillDef[]{
                new SkillDef("qingnang", "青囊", "限1次：弃 1 红牌，令 1 人回 1 血。", true, false),
                new SkillDef("xuanhu", "悬壶", "濒死救援时红牌皆可作【桃】。", false, false)
            }, "气脉已稳。", "药石难医急心。", 0.40f, 0.82f, 0.98f, 0.78f, 0.68f),

        new GeneralDef("lvbu", "吕布", "奉先", "群", 4, "猛", 0xFF6E322C,
            new SkillDef[]{
                new SkillDef("xiaoyong", "骁勇", "出【杀】需对方双闪，决斗需双杀。", false, false)
            }, "谁敢接我一戟？", "有点意思！", 0.96f, 0.56f, 0.70f, 0.60f, 0.88f)
    };
}
