package com.yulemokuai.game;

import java.util.ArrayList;
import java.util.List;

/**
 * 四人身份策略卡牌基础数据结构（供引擎、AI、渲染与平衡模拟共用）。
 */
public final class CardTypes {
    private CardTypes() {}

    public enum Suit {
        SPADE("♠", 0xFF201B18, true),
        CLUB("♣", 0xFF201B18, true),
        HEART("♥", 0xFFC1352B, false),
        DIAMOND("♦", 0xFFC1352B, false);

        public final String glyph;
        public final int color;
        public final boolean isBlack;
        Suit(String glyph, int color, boolean isBlack) {
            this.glyph = glyph;
            this.color = color;
            this.isBlack = isBlack;
        }
    }

    public enum Role {
        LORD("主公", "主", 0xFFB83227),
        LOYAL("忠臣", "忠", 0xFFD18F2A),
        REBEL("反贼", "反", 0xFF3E7057),
        SPY("内奸", "内", 0xFF274C5E);

        public final String label;
        public final String seal;
        public final int color;
        Role(String label, String seal, int color) {
            this.label = label;
            this.seal = seal;
            this.color = color;
        }
    }

    public enum CardKind { BASIC, TRICK, EQUIP }

    public enum SubType {
        NONE, WEAPON, ARMOR, HORSE_PLUS, HORSE_MINUS, DELAY, AOE, SINGLE_TRICK
    }

    public static final class CardDef {
        public final String id;
        public final String name;
        public final CardKind kind;
        public final SubType sub;
        public final String shortRule;
        public final int aiValue;
        public final String seal;
        public final int color;
        public final int range; // 仅武器有效

        public CardDef(String id, String name, CardKind kind, SubType sub,
                       String shortRule, int aiValue, String seal, int color, int range) {
            this.id = id; this.name = name; this.kind = kind; this.sub = sub;
            this.shortRule = shortRule; this.aiValue = aiValue; this.seal = seal;
            this.color = color; this.range = range;
        }
    }

    public static final class CardInst {
        public final int uid;
        public final CardDef def;
        public final Suit suit;
        public final int rank;

        public CardInst(int uid, CardDef def, Suit suit, int rank) {
            this.uid = uid; this.def = def; this.suit = suit; this.rank = rank;
        }

        public String rankLabel() {
            switch (rank) {
                case 1: return "A";
                case 11: return "J";
                case 12: return "Q";
                case 13: return "K";
                default: return String.valueOf(rank);
            }
        }
    }

    public static final class SkillDef {
        public final String id;
        public final String name;
        public final String shortText;
        public final boolean active;
        public final boolean isLord;

        public SkillDef(String id, String name, String shortText, boolean active, boolean isLord) {
            this.id = id; this.name = name; this.shortText = shortText;
            this.active = active; this.isLord = isLord;
        }
    }

    public static final class GeneralDef {
        public final String id;
        public final String name;
        public final String courtesy;
        public final String faction;
        public final int hp;
        public final String seal;
        public final int accentColor;
        public final SkillDef[] skills;
        public final String quotePlay;
        public final String quoteHurt;
        public final float aiAggro;
        public final float aiDef;
        public final float aiPeach;
        public final float aiNullify;
        public final float aiEquip;

        public GeneralDef(String id, String name, String courtesy, String faction, int hp,
                          String seal, int accentColor, SkillDef[] skills,
                          String quotePlay, String quoteHurt,
                          float aiAggro, float aiDef, float aiPeach, float aiNullify, float aiEquip) {
            this.id = id; this.name = name; this.courtesy = courtesy; this.faction = faction;
            this.hp = hp; this.seal = seal; this.accentColor = accentColor; this.skills = skills;
            this.quotePlay = quotePlay; this.quoteHurt = quoteHurt;
            this.aiAggro = aiAggro; this.aiDef = aiDef; this.aiPeach = aiPeach;
            this.aiNullify = aiNullify; this.aiEquip = aiEquip;
        }
    }

    public static final class PlayerState {
        public final int seat;
        public final boolean isHuman;
        public final Role role;
        public final GeneralDef general;
        public int hp;
        public int maxHp;
        public boolean alive = true;
        public final List<CardInst> hand = new ArrayList<>();
        public CardInst weapon;
        public CardInst armor;
        public CardInst horsePlus;
        public CardInst horseMinus;
        public final List<CardInst> judges = new ArrayList<>();

        public int shaUsed = 0;
        public boolean drunk = false;
        public boolean skillUsed = false;
        public boolean revealedRole = false;
        public float[] loyaltyGuess = new float[4]; // >0 像忠臣, <0 像反贼（从全局视角估计）

        // 视觉反馈态
        public String bubbleText = "";
        public float bubbleTimer = 0f;
        public float shakeT = 0f;
        public float flashT = 0f;
        public float healGlow = 0f;
        public float dodgeShift = 0f;
        public float deathStamp = 0f;

        public PlayerState(int seat, boolean isHuman, Role role, GeneralDef general) {
            this.seat = seat;
            this.isHuman = isHuman;
            this.role = role;
            this.general = general;
            this.maxHp = general.hp + (role == Role.LORD ? 1 : 0);
            this.hp = this.maxHp;
            this.revealedRole = (role == Role.LORD);
        }

        public int attackRange() {
            return weapon != null ? Math.max(1, weapon.def.range) : 1;
        }

        public int equipCount() {
            return (weapon != null ? 1 : 0) + (armor != null ? 1 : 0)
                + (horsePlus != null ? 1 : 0) + (horseMinus != null ? 1 : 0);
        }

        public boolean hasAnyCard() {
            return !hand.isEmpty() || equipCount() > 0;
        }

        public List<CardInst> allDiscardable() {
            List<CardInst> all = new ArrayList<>(hand);
            if (weapon != null) all.add(weapon);
            if (armor != null) all.add(armor);
            if (horsePlus != null) all.add(horsePlus);
            if (horseMinus != null) all.add(horseMinus);
            return all;
        }

        public boolean removeEquip(CardInst ci) {
            if (weapon == ci) { weapon = null; return true; }
            if (armor == ci) { armor = null; return true; }
            if (horsePlus == ci) { horsePlus = null; return true; }
            if (horseMinus == ci) { horseMinus = null; return true; }
            return false;
        }

        public void speak(String text) {
            if (text == null || text.isEmpty()) return;
            bubbleText = text;
            bubbleTimer = 1.9f;
        }
    }

    /** 跨层视觉/音效/触觉事件，由引擎发出，由渲染层按时间轴播放 */
    public static final class FxEvent {
        public enum Type {
            FLY_CARD, SLASH_ARC, DODGE_BLUR, STAMP_SLAM, HEAL_BLOOM, HURT_FLASH,
            LINK_ARROW, DEATH_STAMP, LOG_ONLY, SHUFFLE
        }
        public final Type type;
        public final int fromSeat;
        public final int toSeat;
        public final CardInst card;
        public final String label;
        public final int color;

        public FxEvent(Type type, int fromSeat, int toSeat, CardInst card, String label, int color) {
            this.type = type; this.fromSeat = fromSeat; this.toSeat = toSeat;
            this.card = card; this.label = label; this.color = color;
        }
    }
}
