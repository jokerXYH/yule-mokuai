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
 * 星海四舰 —— 70 张精简高互动牌堆与 10 位简约飞船舰长（简单好懂、招式丰富）。
 */
public final class CardData {
    public static final String GAME_TITLE = "星海四舰";
    private CardData() {}

    public static final Map<String, CardDef> DEFS = new LinkedHashMap<>();

    static {
        add("sha", "脉冲", CardKind.BASIC, SubType.NONE, "射击射程内一艘飞船，造成 1 伤", 42, "击", 0xFFC74636, 0);
        add("dodge", "护盾", CardKind.BASIC, SubType.NONE, "抵消针对你的【脉冲】或【流星雨】", 56, "盾", 0xFF3E7FA0, 0);
        add("peach", "修复", CardKind.BASIC, SubType.NONE, "恢复 1 点护体，或救濒毁飞船", 90, "修", 0xFF3F8E6F, 0);
        add("wine", "超载", CardKind.BASIC, SubType.NONE, "下发【脉冲】伤 +1，或濒毁自救", 68, "载", 0xFF9C693B, 0);

        add("dismantle", "拆解", CardKind.TRICK, SubType.SINGLE_TRICK, "弃置任意飞船 1 张手牌或舰装", 58, "拆", 0xFF5A6B82, 0);
        add("snatch", "牵引", CardKind.TRICK, SubType.SINGLE_TRICK, "夺取距 1 内飞船 1 张牌", 66, "引", 0xFF478C9E, 0);
        add("draw2", "补给", CardKind.TRICK, SubType.SINGLE_TRICK, "打开星仓，立即摸 2 张牌", 82, "补", 0xFF3E7FA0, 0);
        add("duel", "对轰", CardKind.TRICK, SubType.SINGLE_TRICK, "双方轮流出【脉冲】，先断者掉 1 血", 62, "斗", 0xFFC74636, 0);
        add("barbarian", "引力震", CardKind.TRICK, SubType.AOE, "其他舰依次出【脉冲】，否则掉 1 血", 64, "震", 0xFF9E3A2C, 0);
        add("arrows", "流星雨", CardKind.TRICK, SubType.AOE, "其他舰依次出【护盾】，否则掉 1 血", 72, "雨", 0xFFB04A2E, 0);
        add("nullify", "干扰", CardKind.TRICK, SubType.SINGLE_TRICK, "截断一张战术牌对某目标的效果", 74, "断", 0xFF3E7FA0, 0);
        add("indulge", "锚定", CardKind.TRICK, SubType.DELAY, "判定非红桃则跳过出牌阶段", 70, "锁", 0xFF9C7B32, 0);
        add("garden", "共鸣", CardKind.TRICK, SubType.AOE, "所有存活飞船各回复 1 点护体", 52, "谐", 0xFF3F8E6F, 0);
        add("fire", "日冕弹", CardKind.TRICK, SubType.SINGLE_TRICK, "弃与目标亮牌同花色的牌造 1 伤", 55, "焰", 0xFFD96A34, 0);
        add("swap_hand", "相位换", CardKind.TRICK, SubType.SINGLE_TRICK, "与目标随机互换 1 张手牌", 54, "换", 0xFF55798A, 0);
        add("scan", "星图扫", CardKind.TRICK, SubType.SINGLE_TRICK, "摸 1 张牌，本回合额外 +1 发脉冲", 76, "扫", 0xFFD19335, 0);

        add("crossbow", "连射炮", CardKind.EQUIP, SubType.WEAPON, "距 1 · 出【脉冲】不限次数", 76, "连", 0xFF4A5A70, 1);
        add("qingfeng", "破盾枪", CardKind.EQUIP, SubType.WEAPON, "距 2 · 【脉冲】无视目标护甲", 62, "破", 0xFF4A5A70, 2);
        add("iceblade", "震荡刃", CardKind.EQUIP, SubType.WEAPON, "距 2 · 命中可改弃目标 2 张牌", 60, "刃", 0xFF3E7FA0, 2);
        add("bagua", "折射阵", CardKind.EQUIP, SubType.ARMOR, "需【护盾】时判红视为抵消", 78, "折", 0xFF3E6B7A, 0);
        add("renwang", "偏导甲", CardKind.EQUIP, SubType.ARMOR, "黑色的【脉冲】对你无效", 74, "甲", 0xFF3E6B7A, 0);
        add("horse_plus", "深空隐(+1)", CardKind.EQUIP, SubType.HORSE_PLUS, "他人计算与你的距离 +1", 69, "隐", 0xFF6B5D4A, 0);
        add("horse_minus", "跃迁翼(-1)", CardKind.EQUIP, SubType.HORSE_MINUS, "你计算与他人的距离 -1", 66, "跃", 0xFF6B5D4A, 0);
    }

    private static void add(String id, String name, CardKind k, SubType s, String rule, int ai, String seal, int col, int range) {
        DEFS.put(id, new CardDef(id, name, k, s, rule, ai, seal, col, range));
    }

    private static void put(List<CardInst> deck, int[] uid, String id, Suit suit, int rank) {
        deck.add(new CardInst(uid[0]++, DEFS.get(id), suit, rank));
    }

    /** 生成 70 张星海平衡牌堆 */
    public static List<CardInst> buildShuffledDeck(Random rng) {
        List<CardInst> d = new ArrayList<>(70);
        int[] u = {1};

        // 脉冲 18
        for (int r : new int[]{5, 7, 8, 9, 10}) put(d, u, "sha", Suit.SPADE, r);
        for (int r : new int[]{2, 4, 6, 8, 10, 11}) put(d, u, "sha", Suit.CLUB, r);
        for (int r : new int[]{10, 10, 11}) put(d, u, "sha", Suit.HEART, r);
        for (int r : new int[]{6, 7, 9, 13}) put(d, u, "sha", Suit.DIAMOND, r);

        // 护盾 10
        for (int r : new int[]{2, 2, 11, 13}) put(d, u, "dodge", Suit.HEART, r);
        for (int r : new int[]{2, 3, 5, 8, 10, 11}) put(d, u, "dodge", Suit.DIAMOND, r);

        // 修复 6 + 超载 2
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

        // 舰装 10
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

    /** 10 位简约舰船模型 + 丰富联动招式（全员 4 血基准，避免脆皮失衡） */
    public static final GeneralDef[] GENERALS = {
        new GeneralDef("linzhou", "林舟", "巡洋舰", "cruiser", "航盟", 4, "舟", 0xFF3E7FA0,
            new SkillDef[]{
                new SkillDef("xingcang", "星仓", "每受 1 伤摸 1 牌（为船长摸 2）。", false, false),
                new SkillDef("hujia", "护航", "为船长遇袭时护卫可代弹护盾。", false, true)
            }, "稳住航道。", "护盾吃紧。", 0.66f, 0.78f, 0.85f, 0.72f, 0.80f),

        new GeneralDef("luyuan", "陆远", "突击舰", "striker", "航盟", 4, "远", 0xFF2D6C8F,
            new SkillDef[]{
                new SkillDef("jielue", "劫掠", "摸牌改为夺 1 艘敌舰 1 牌并摸 1。", false, false)
            }, "截下补给。", "推进受阻。", 0.76f, 0.64f, 0.75f, 0.70f, 0.72f),

        new GeneralDef("shenmo", "沈默", "侦察艇", "recon", "暗潮", 4, "默", 0xFF5D6B7E,
            new SkillDef[]{
                new SkillDef("jiehuo", "截获", "每受 1 伤夺取来源 1 张牌。", false, false),
                new SkillDef("heichai", "破译", "黑判定后可再摸 1 张。", false, false)
            }, "信号已捕获。", "这点损失划算。", 0.58f, 0.85f, 0.88f, 0.90f, 0.82f),

        new GeneralDef("zhouning", "周宁", "领航舰", "carrier", "星港", 4, "宁", 0xFF3F8E6F,
            new SkillDef[]{
                new SkillDef("gonggei", "补给线", "限1次：交 1 牌予他人回 1 血（牌≤2摸1）。", true, false),
                new SkillDef("qixin", "齐心", "为船长首击被挡时摸 1 牌。", false, true)
            }, "同航共济。", "船体受损。", 0.64f, 0.76f, 0.94f, 0.76f, 0.74f),

        new GeneralDef("chifeng", "赤锋", "重刃舰", "blade", "赤火", 4, "锋", 0xFFC74636,
            new SkillDef[]{
                new SkillDef("chiren", "炽刃", "红牌皆作【脉冲】，每回合可出 2 发。", false, false),
                new SkillDef("zhui", "追射", "【脉冲】命中后摸 1 张。", false, false)
            }, "主炮开火！", "擦过装甲。", 0.90f, 0.62f, 0.78f, 0.65f, 0.82f),

        new GeneralDef("baisun", "白隼", "拦截机", "interceptor", "星港", 4, "隼", 0xFF4D8680,
            new SkillDef[]{
                new SkillDef("huixuan", "回旋", "【脉冲】【护盾】可互换打出。", false, false),
                new SkillDef("shunshi", "顺势", "挡击摸 1；回合末手牌≤1 摸 1。", false, false)
            }, "侧翼切入。", "差点蹭到。", 0.74f, 0.88f, 0.80f, 0.72f, 0.78f),

        new GeneralDef("jiangheng", "江衡", "母舰", "tender", "商团", 4, "衡", 0xFFC98A2E,
            new SkillDef[]{
                new SkillDef("zhengbei", "整备", "限1次：弃至多 2 牌摸等量（剩≤1多摸1）。", true, false)
            }, "重排舱位。", "航速略降。", 0.68f, 0.76f, 0.84f, 0.80f, 0.86f),

        new GeneralDef("xingzhuo", "星灼", "日冕舰", "corona", "赤火", 4, "灼", 0xFFD96A34,
            new SkillDef[]{
                new SkillDef("zhuoxin", "灼心", "限1次：弃 1 红牌直伤距 2 内 1 舰。", true, false)
            }, "热量拉满。", "散热过载。", 0.84f, 0.66f, 0.84f, 0.82f, 0.72f),

        new GeneralDef("suwen", "苏温", "医疗舰", "medic", "商团", 4, "温", 0xFF5D8F59,
            new SkillDef[]{
                new SkillDef("jijiu", "急救", "限1次：弃 1 红牌回 1 血（救友或牌≤2摸1）。", true, false),
                new SkillDef("yingji", "应急", "濒毁救援时红牌皆作【修复】。", false, false)
            }, "回路已接通。", "别碰药舱。", 0.56f, 0.82f, 0.96f, 0.78f, 0.70f),

        new GeneralDef("tieyue", "铁岳", "无畏舰", "dread", "暗潮", 4, "岳", 0xFF7D4B3B,
            new SkillDef[]{
                new SkillDef("zhongpao", "重炮", "首击无视护甲且需双盾，手牌≤2命中摸1。", false, false),
                new SkillDef("houjia", "厚甲", "手牌上限额外 +1。", false, false)
            }, "硬吃一发试试！", "够劲！", 0.94f, 0.58f, 0.72f, 0.62f, 0.86f)
    };
}
