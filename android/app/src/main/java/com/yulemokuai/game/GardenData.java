package com.yulemokuai.game;

import java.util.HashMap;
import java.util.Map;

/**
 * 《植灵庭院 · 奇植合演》原生安卓 v3.1 数据配置：
 * 四大流派反超模定位互补（古风 / 自然 / 魔法 / 科技）、两章 6 关渐进解锁、专属关卡事件与无尽三选一赐福。
 */
public final class GardenData {
    public static final int ROWS = 5;
    public static final int COLS = 9;
    public static final float WORLD_W = 1280f;
    public static final float WORLD_H = 720f;
    public static final float GRID_X0 = 218f;
    public static final float GRID_Y0 = 150f;
    public static final float CELL_W = 100f;
    public static final float CELL_H = 106f;
    public static final float MOWER_X = 168f;
    public static final float SPAWN_X = 1236f;
    public static final float LOSE_X = 106f;

    public static float cellCenterX(int col) {
        return GRID_X0 + col * CELL_W + CELL_W * 0.5f;
    }

    public static float cellCenterY(int row) {
        return GRID_Y0 + row * CELL_H + CELL_H * 0.80f;
    }

    public static final class PlantDef {
        public final String id, name, shortName, style, role, proj, desc;
        public final int cost, hp, sunVal, badgeColor;
        public final float cd, dmg, fireInterval, slowDur, rangePx, swayFreq;
        public final float sunInterval, firstSun, auraInterval, auraRadius, auraSlow;
        public final float fuse, bombRadius, breathDmg, breathInterval, breathRange, reflectDps;
        public final float deathBombDmg, deathBombRadius;
        public final int chainCount, pierceCount, bounce, healAmt;
        public final boolean hybrid;

        public PlantDef(String id, String name, String shortName, String style, String role,
                        int cost, float cd, int hp, boolean hybrid, int badgeColor,
                        float dmg, float fireInterval, String proj, float slowDur, float rangePx,
                        int chainCount, int pierceCount, int bounce,
                        int sunVal, float sunInterval, float firstSun,
                        float auraInterval, float auraRadius, float auraSlow, int healAmt,
                        float fuse, float bombRadius,
                        float breathDmg, float breathInterval, float breathRange, float reflectDps,
                        float deathBombDmg, float deathBombRadius,
                        float swayFreq, String desc) {
            this.id = id; this.name = name; this.shortName = shortName; this.style = style;
            this.role = role; this.cost = cost; this.cd = cd; this.hp = hp;
            this.hybrid = hybrid; this.badgeColor = badgeColor;
            this.dmg = dmg; this.fireInterval = fireInterval; this.proj = proj;
            this.slowDur = slowDur; this.rangePx = rangePx;
            this.chainCount = chainCount; this.pierceCount = pierceCount; this.bounce = bounce;
            this.sunVal = sunVal; this.sunInterval = sunInterval; this.firstSun = firstSun;
            this.auraInterval = auraInterval; this.auraRadius = auraRadius;
            this.auraSlow = auraSlow; this.healAmt = healAmt;
            this.fuse = fuse; this.bombRadius = bombRadius;
            this.breathDmg = breathDmg; this.breathInterval = breathInterval;
            this.breathRange = breathRange; this.reflectDps = reflectDps;
            this.deathBombDmg = deathBombDmg; this.deathBombRadius = deathBombRadius;
            this.swayFreq = swayFreq; this.desc = desc;
        }
    }

    public static final class HybridRecipe {
        public final String a, b, result;
        public final int extraCost;
        public HybridRecipe(String a, String b, String result, int extraCost) {
            this.a = a; this.b = b; this.result = result; this.extraCost = extraCost;
        }
    }

    public static final class GaitDef {
        public final float freq, limp, hunch, headTilt, strideAmp;
        public final String mode; // shamble | sprint | march
        public GaitDef(float freq, float limp, float hunch, float headTilt, float strideAmp, String mode) {
            this.freq = freq; this.limp = limp; this.hunch = hunch;
            this.headTilt = headTilt; this.strideAmp = strideAmp; this.mode = mode;
        }
    }

    public static final class ZombieDef {
        public final String id, name, armorType, armorMat, hat, rigVariant;
        public final int hp, armorHp, score;
        public final float speed, enragedSpeed, eatDps, enragedEatDps, scale;
        public final float topOffset, topOffsetBare;
        public final float iceVulnerable, shockVulnerable, shieldBlock;
        public final boolean clockwork;
        public final GaitDef gait, enragedGait;

        public ZombieDef(String id, String name, int hp, int armorHp, String armorType, String armorMat,
                         String hat, String rigVariant, float speed, float enragedSpeed,
                         float eatDps, float enragedEatDps, float scale,
                         float topOffset, float topOffsetBare,
                         float iceVulnerable, float shockVulnerable, float shieldBlock, boolean clockwork,
                         GaitDef gait, GaitDef enragedGait, int score) {
            this.id = id; this.name = name; this.hp = hp; this.armorHp = armorHp;
            this.armorType = armorType; this.armorMat = armorMat; this.hat = hat;
            this.rigVariant = rigVariant; this.speed = speed; this.enragedSpeed = enragedSpeed;
            this.eatDps = eatDps; this.enragedEatDps = enragedEatDps; this.scale = scale;
            this.topOffset = topOffset; this.topOffsetBare = topOffsetBare;
            this.iceVulnerable = iceVulnerable; this.shockVulnerable = shockVulnerable;
            this.shieldBlock = shieldBlock; this.clockwork = clockwork;
            this.gait = gait; this.enragedGait = enragedGait; this.score = score;
        }
    }

    public static final class WaveDef {
        public final float t;
        public final boolean flag;
        public final String event; // null | sun_shower | ambush | thunder_strike
        public final int ambushCount;
        public final String banner;
        public final String[] list;

        public WaveDef(float t, boolean flag, String event, int ambushCount, String banner, String... list) {
            this.t = t; this.flag = flag; this.event = event;
            this.ambushCount = ambushCount; this.banner = banner; this.list = list;
        }
    }

    public static final class LevelDef {
        public final int id, startSun;
        public final String chapter, name, unlockReward, tip;
        public final boolean endless;
        public final String[] availableCards;
        public final WaveDef[] waves;

        public LevelDef(int id, String chapter, String name, int startSun, boolean endless,
                        String[] availableCards, String unlockReward, String tip, WaveDef... waves) {
            this.id = id; this.chapter = chapter; this.name = name; this.startSun = startSun;
            this.endless = endless; this.availableCards = availableCards;
            this.unlockReward = unlockReward; this.tip = tip; this.waves = waves;
        }
    }

    public static final class BlessingDef {
        public final String id, name, desc;
        public BlessingDef(String id, String name, String desc) {
            this.id = id; this.name = name; this.desc = desc;
        }
    }

    public static final String[] CARD_ORDER = {
        "sunflower", "peashooter", "wallnut", "snowpea", "repeater", "cherry"
    };

    public static final Map<String, PlantDef> PLANTS = new HashMap<>();
    public static final Map<String, ZombieDef> ZOMBIES = new HashMap<>();
    public static final HybridRecipe[] HYBRIDS = {
        new HybridRecipe("sunflower", "peashooter", "hybrid_sunpea", 75),
        new HybridRecipe("wallnut", "peashooter", "hybrid_thornwall", 75),
        new HybridRecipe("sunflower", "snowpea", "hybrid_icesun", 100),
        new HybridRecipe("snowpea", "repeater", "hybrid_frostrep", 125),
        new HybridRecipe("peashooter", "repeater", "hybrid_magpulse", 125),
        new HybridRecipe("wallnut", "cherry", "hybrid_lavawall", 115),
    };

    public static final BlessingDef[] BLESSINGS = {
        new BlessingDef("haste", "疾风花序", "全体植物攻击与产露速度 +14%"),
        new BlessingDef("power", "星辉淬锋", "全体植物技能与子弹伤害 +15%"),
        new BlessingDef("discount", "奇植共鸣", "同格杂交融合补价永久减免 25 星露"),
        new BlessingDef("dew_gift", "星露丰收", "立刻获得 +200 星露并清空全部冷却"),
        new BlessingDef("heal_all", "春雨回生", "全员回满血量并修复已耗尽割草机"),
        new BlessingDef("frost_ext", "寒霜延绵", "所有冰霜减速效果持续时间 +35%"),
    };

    public static final LevelDef[] LEVELS;

    static {
        // 6 基础奇植 + 6 杂交进化（与 Web v3.1 1:1 数值一致）
        putP(new PlantDef("sunflower", "司晨灯笼莲", "灯笼莲", "古风", "sun", 50, 6.5f, 300, false, 0xFFE8A825,
            0, 0, null, 0, 0, 0, 0, 0, 25, 11.0f, 4.0f, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1.9f,
            "【古风·经济】弯枝悬灯产 25 星露；可与弹丸芽/水母兰杂交"));
        putP(new PlantDef("peashooter", "翡翠弹丸芽", "弹丸芽", "自然", "shooter", 100, 5.5f, 300, false, 0xFF48A652,
            24, 1.38f, "pea", 0, 1200, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 2.35f,
            "【自然·主射】全屏最稳单体输出；可与灯笼莲/镇岳石/电弧苇杂交"));
        putP(new PlantDef("wallnut", "青苔镇岳石", "镇岳石", "古风", "wall", 50, 14.0f, 3600, false, 0xFF6A7D72,
            0, 0, null, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1.35f,
            "【古风·盾墙】高耐久古庭石灵；可与红莲炮/弹丸芽叠种进化"));
        putP(new PlantDef("snowpea", "霜铃水母兰", "水母兰", "魔法", "shooter", 175, 7.5f, 300, false, 0xFF3A94C8,
            20, 1.48f, "ice", 4.5f, 1200, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 2.0f,
            "【魔法·控场】全屏减速冰星；脆化铜壶护甲并令发条卡顿"));
        putP(new PlantDef("repeater", "青铜电弧苇", "电弧苇", "科技", "lightning", 175, 7.5f, 300, false, 0xFF28989C,
            18, 1.72f, null, 0, 390, 3, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 2.2f,
            "【科技·绕盾】中程连锁闪电跳跃 3 敌、无视雨伞，但射程较短"));
        putP(new PlantDef("cherry", "星爆红莲炮", "红莲炮", "古风", "bomb", 150, 26.0f, 9999, false, 0xFFD63038,
            1450, 0, null, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0.68f, 165f, 0, 0, 0, 0, 0, 0, 6.2f,
            "【古风·救场】3×3 绯红莲爆解围；叠种镇岳石进化「赤炎龙首壁」"));

        putP(new PlantDef("hybrid_sunpea", "曜阳浮灯炮", "浮灯炮", "古风×自然", "hybrid_sun_shooter", 0, 0, 420, true, 0xFFE6A41C,
            25, 1.44f, "sun", 0, 1200, 0, 0, 1, 25, 12.2f, 4.5f, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 2.4f,
            "【古风×自然】省格全能：温和产露 + 晨光丸命中弹射 1 次（65%伤）"));
        putP(new PlantDef("hybrid_frostrep", "极光雷霜塔", "雷霜塔", "魔法×科技", "lightning_frost", 0, 0, 460, true, 0xFF36A6E6,
            22, 1.78f, null, 3.4f, 430, 3, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 2.1f,
            "【魔法×科技】中程冰雷控场：冻结连锁 3 敌并过载破甲，需配输出收割"));
        putP(new PlantDef("hybrid_lavawall", "赤炎龙首壁", "龙首壁", "古风×魔法", "wall_dragon", 0, 0, 4200, true, 0xFFD63B22,
            0, 0, null, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 34, 2.85f, 195f, 22f, 680f, 135f, 1.65f,
            "【古风×魔法】短手前排堡垒：近距 1.9 格龙息（融冰暴击但解冻）+ 小破壳爆"));
        putP(new PlantDef("hybrid_icesun", "月华甘露莲", "甘露莲", "古风×魔法", "sun_frost", 0, 0, 420, true, 0xFF50B4E4,
            0, 0, null, 0, 0, 0, 0, 0, 35, 11.4f, 3.8f, 4.8f, 170f, 3.2f, 90, 0, 0, 0, 0, 0, 0, 0, 0, 1.85f,
            "【古风×魔法】后勤核心：产 35 霜露 + 寒雾减速并修复邻格 3×3 植物"));
        putP(new PlantDef("hybrid_magpulse", "星轨电磁弩", "电磁弩", "自然×科技", "shooter", 0, 0, 440, true, 0xFF8A52D4,
            28, 1.65f, "mag", 0, 1200, 0, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 2.3f,
            "【自然×科技】精准破盾狙击：贯穿 2 敌（次伤65%）并 1.65× 重创金属伞盾"));
        putP(new PlantDef("hybrid_thornwall", "重甲棘刺堡", "棘刺堡", "古风×自然", "wall_shooter", 0, 0, 3900, true, 0xFF3E8C58,
            18, 1.62f, "pea", 0, 300, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1.6f,
            "【古风×自然】抗线反打：高耐久前排兼顾中近程 3 格单发刺弹压制"));

        // 6 种原创机制丧尸（含精确头顶净空）
        putZ(new ZombieDef("basic", "草帽园丁僵", 200, 0, null, null, "gardener", "suit",
            22.5f, 0, 58f, 0, 1.0f, 148f, 138f, 1f, 1f, 1f, false,
            new GaitDef(0.62f, 0.72f, -0.18f, 0.16f, 0.56f, "shamble"), null, 100));
        putZ(new ZombieDef("conehead", "长草陶盆僵", 205, 320, "pot", "ceramic", null, "suit",
            21.5f, 0, 62f, 0, 1.02f, 178f, 138f, 1f, 1f, 1f, false,
            new GaitDef(0.58f, 0.68f, -0.15f, 0.20f, 0.52f, "shamble"), null, 160));
        putZ(new ZombieDef("buckethead", "铜壶蒸汽僵", 220, 720, "kettle", "metal", null, "suit",
            20.5f, 0, 64f, 0, 1.04f, 170f, 138f, 1.45f, 1.35f, 1f, false,
            new GaitDef(0.54f, 0.52f, -0.13f, 0.14f, 0.48f, "shamble"), null, 260));
        putZ(new ZombieDef("newspaper", "快报狂奔僵", 220, 165, "paper", "paper", null, "paper",
            20.5f, 52.0f, 64f, 132f, 1.0f, 144f, 144f, 1f, 1f, 1f, false,
            new GaitDef(0.60f, 0.36f, 0.05f, 0.08f, 0.44f, "shamble"),
            new GaitDef(1.92f, 0.10f, -0.34f, -0.12f, 0.72f, "sprint"), 220));
        putZ(new ZombieDef("screendoor", "铁骨伞盾僵", 230, 680, "umbrella", "metal", null, "suit",
            20.0f, 0, 64f, 0, 1.03f, 148f, 138f, 1f, 1f, 0.80f, false,
            new GaitDef(0.56f, 0.58f, -0.20f, 0.12f, 0.46f, "shamble"), null, 280));
        putZ(new ZombieDef("football", "发条重锤精英", 310, 900, "helm", "metal", null, "clockwork",
            35.5f, 0, 88f, 0, 1.12f, 170f, 142f, 1f, 1.32f, 1f, true,
            new GaitDef(1.24f, 0.12f, -0.26f, -0.05f, 0.64f, "march"), null, 420));

        // 两章 6 关 + 无尽赐福模式
        LEVELS = new LevelDef[] {
            new LevelDef(1, "第一章·晨露初园", "1-1 晨露初醒", 150, false,
                new String[]{"sunflower", "peashooter"}, "wallnut",
                "先种灯笼莲攒星露；把弹丸芽叠种在灯笼莲上即可融合「曜阳浮灯炮」！",
                new WaveDef(5, false, null, 0, null, "basic"),
                new WaveDef(17, false, null, 0, null, "basic"),
                new WaveDef(28, false, null, 0, null, "basic", "basic"),
                new WaveDef(40, false, null, 0, null, "conehead", "basic"),
                new WaveDef(53, false, "sun_shower", 0, "✦ 晨风坠露！快收集星露准备迎击！", "basic", "basic"),
                new WaveDef(65, true, null, 0, "1-1 终波来袭！守住晨露庭院！", "conehead", "basic", "basic", "conehead", "basic")
            ),
            new LevelDef(2, "第一章·晨露初园", "1-2 陶盆伏兵", 150, false,
                new String[]{"sunflower", "peashooter", "wallnut"}, "snowpea",
                "新解锁「青苔镇岳石」！与弹丸芽叠种融「重甲棘刺堡」，小心裂地伏兵！",
                new WaveDef(5, false, null, 0, null, "basic"),
                new WaveDef(16, false, null, 0, null, "conehead"),
                new WaveDef(28, false, null, 0, null, "basic", "conehead"),
                new WaveDef(40, false, null, 0, null, "newspaper", "basic"),
                new WaveDef(54, true, "ambush", 2, "✦ 警报！草坪泥土松动，裂地伏兵钻出！", "conehead", "basic", "newspaper", "basic"),
                new WaveDef(72, false, null, 0, null, "conehead", "conehead", "basic"),
                new WaveDef(88, true, null, 0, "1-2 终波！陶盆与快报僵合围！", "conehead", "newspaper", "conehead", "basic", "basic", "newspaper")
            ),
            new LevelDef(3, "第一章·晨露初园", "1-3 蒸汽压境", 175, false,
                new String[]{"sunflower", "peashooter", "wallnut", "snowpea"}, "repeater",
                "新解锁「霜铃水母兰」！冰霜可脆化铜壶蒸汽僵，与灯笼莲叠种得「月华甘露莲」！",
                new WaveDef(4, false, null, 0, null, "basic"),
                new WaveDef(15, false, null, 0, null, "conehead", "basic"),
                new WaveDef(27, false, null, 0, null, "buckethead", "basic"),
                new WaveDef(40, false, null, 0, null, "newspaper", "conehead"),
                new WaveDef(54, true, "sun_shower", 0, "✦ 蒸汽先锋逼近，风铃草准备脆化！", "buckethead", "conehead", "newspaper", "basic", "conehead"),
                new WaveDef(74, false, null, 0, null, "buckethead", "newspaper", "basic"),
                new WaveDef(90, false, "ambush", 2, "✦ 后排泥土松动！护住后方灯笼莲！", "conehead", "buckethead"),
                new WaveDef(105, true, null, 0, "第一章终局！双铜壶蒸汽队总攻！", "buckethead", "buckethead", "newspaper", "conehead", "conehead", "basic", "basic")
            ),
            new LevelDef(4, "第二章·星轨雷庭", "2-1 雷雨铁伞", 175, false,
                new String[]{"sunflower", "peashooter", "wallnut", "snowpea", "repeater"}, "cherry",
                "新解锁「青铜电弧苇」！闪电绕过铁骨雨伞，可融「极光雷霜塔」与「星轨电磁弩」！",
                new WaveDef(4, false, null, 0, null, "basic"),
                new WaveDef(15, false, null, 0, null, "screendoor", "basic"),
                new WaveDef(27, false, null, 0, null, "conehead", "newspaper"),
                new WaveDef(40, false, "thunder_strike", 0, "✦ 雷云骤至！天雷劈落协助破伞！", "screendoor", "conehead", "basic"),
                new WaveDef(56, true, null, 0, "第一波铁骨伞盾方阵压境！", "screendoor", "screendoor", "buckethead", "newspaper", "conehead", "basic"),
                new WaveDef(76, false, null, 0, null, "screendoor", "buckethead", "newspaper"),
                new WaveDef(94, false, "thunder_strike", 0, "✦ 雷暴再临！科技防线全开！", "buckethead", "screendoor", "conehead", "newspaper"),
                new WaveDef(110, true, null, 0, "2-1 终波！铁伞与铜壶联合冲阵！", "screendoor", "buckethead", "screendoor", "newspaper", "conehead", "buckethead", "basic")
            ),
            new LevelDef(5, "第二章·星轨雷庭", "2-2 发条攻城", 200, false,
                new String[]{"sunflower", "peashooter", "wallnut", "snowpea", "repeater", "cherry"}, null,
                "全 6 奇植集结！用「星爆红莲炮」与「赤炎龙首壁」迎战发条重锤精英！",
                new WaveDef(4, false, null, 0, null, "conehead"),
                new WaveDef(15, false, null, 0, null, "newspaper", "conehead"),
                new WaveDef(27, false, null, 0, null, "football", "basic"),
                new WaveDef(42, false, null, 0, null, "screendoor", "buckethead", "newspaper"),
                new WaveDef(56, true, "ambush", 3, "✦ 发条攻城军压境 + 三路伏兵突袭！", "football", "screendoor", "buckethead", "newspaper", "conehead"),
                new WaveDef(76, false, null, 0, null, "football", "screendoor", "conehead"),
                new WaveDef(94, false, "sun_shower", 0, "✦ 决战前夕星露补给，准备迎击双发条！", "buckethead", "newspaper", "screendoor", "conehead"),
                new WaveDef(110, true, null, 0, "2-2 终波！发条重锤双骑压阵！", "football", "football", "screendoor", "buckethead", "newspaper", "conehead", "basic")
            ),
            new LevelDef(6, "第二章·星轨雷庭", "2-3 奇园总决战", 225, false,
                new String[]{"sunflower", "peashooter", "wallnut", "snowpea", "repeater", "cherry"}, "endless",
                "第二章终战！四大流派协同布阵，守住三旗总攻即可开启无尽赐福试炼！",
                new WaveDef(4, false, null, 0, null, "conehead", "basic"),
                new WaveDef(16, false, null, 0, null, "newspaper", "screendoor"),
                new WaveDef(29, false, null, 0, null, "football", "conehead"),
                new WaveDef(44, true, "thunder_strike", 0, "第一旗 · 雷雨先遣重甲军团！", "football", "buckethead", "screendoor", "newspaper", "conehead", "conehead"),
                new WaveDef(66, false, null, 0, null, "football", "screendoor", "buckethead", "newspaper"),
                new WaveDef(84, true, "ambush", 3, "第二旗 · 裂地伏兵夹击蒸汽重阵！", "buckethead", "buckethead", "screendoor", "football", "newspaper", "conehead"),
                new WaveDef(106, false, "sun_shower", 0, "✦ 最终补给！整备防线迎战终幕总攻！", "screendoor", "football", "newspaper"),
                new WaveDef(122, true, null, 0, "第三旗 · 奇园终极总决战！", "football", "football", "buckethead", "screendoor", "screendoor", "newspaper", "newspaper", "buckethead", "conehead", "football")
            ),
            new LevelDef(7, "无尽模式", "无尽奇园 · 赐福试炼", 225, true,
                new String[]{"sunflower", "peashooter", "wallnut", "snowpea", "repeater", "cherry"}, null,
                "波次无限递进，每守住 3 波触发「奇园赐福三选一」肉鸽构筑！"
            ),
        };
    }

    private static void putP(PlantDef d) { PLANTS.put(d.id, d); }
    private static void putZ(ZombieDef d) { ZOMBIES.put(d.id, d); }

    public static HybridRecipe findHybrid(String existingId, String cardId) {
        if (existingId == null || cardId == null) return null;
        for (HybridRecipe h : HYBRIDS) {
            if ((h.a.equals(existingId) && h.b.equals(cardId))
                || (h.b.equals(existingId) && h.a.equals(cardId))) {
                return h;
            }
        }
        return null;
    }

    public static LevelDef getLevel(int id) {
        for (LevelDef lv : LEVELS) {
            if (lv.id == id) return lv;
        }
        return LEVELS[0];
    }
}
