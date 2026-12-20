package com.yulemokuai.game;

import java.util.ArrayList;
import java.util.List;

/**
 * 星海四舰 —— 基础数据结构（复古星图策略卡牌，供引擎、AI、渲染与平衡压测共用）。
 */
public final class CardTypes {
    private CardTypes() {}

    public enum Suit {
        SPADE("♠", 0xFF1D2A3D, true),
        CLUB("♣", 0xFF1D2A3D, true),
        HEART("♥", 0xFFB83B2E, false),
        DIAMOND("♦", 0xFFB83B2E, false);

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
        LORD("旗舰", "旗", 0xFFD49A38),
        LOYAL("护卫", "护", 0xFF4D8EA3),
        REBEL("叛军", "叛", 0xFFC94B3B),
        SPY("独行客", "客", 0xFF58A684);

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
        public final String tag; // 卡面精简功能副标（如：攻击 1 伤、受击距+1）
        public final CardKind kind;
        public final SubType sub;
        public final String shortRule;
        public final int aiValue;
        public final String seal;
        public final int color;
        public final int range;

        public CardDef(String id, String name, String tag, CardKind kind, SubType sub,
                       String shortRule, int aiValue, String seal, int color, int range) {
            this.id = id; this.name = name; this.tag = tag; this.kind = kind; this.sub = sub;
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
        public final String badgeText; // 铭牌上的一句话速览
        public final boolean active;
        public final boolean isLord;

        public SkillDef(String id, String name, String shortText, String badgeText, boolean active, boolean isLord) {
            this.id = id; this.name = name; this.shortText = shortText;
            this.badgeText = badgeText; this.active = active; this.isLord = isLord;
        }
    }

    public static final class GeneralDef {
        public final String id;
        public final String name;
        public final String shipClass;
        public final String shipShape;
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

        public GeneralDef(String id, String name, String shipClass, String shipShape, String faction, int hp,
                          String seal, int accentColor, SkillDef[] skills,
                          String quotePlay, String quoteHurt,
                          float aiAggro, float aiDef, float aiPeach, float aiNullify, float aiEquip) {
            this.id = id; this.name = name; this.shipClass = shipClass; this.shipShape = shipShape;
            this.faction = faction; this.hp = hp; this.seal = seal; this.accentColor = accentColor;
            this.skills = skills; this.quotePlay = quotePlay; this.quoteHurt = quoteHurt;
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
        public int extraShaLimit = 0;
        public int extraDrawNext = 0;
        public boolean drunk = false;
        public boolean skillUsed = false;
        public boolean revealedRole = false;
        public float[] loyaltyGuess = new float[4];

        // 视觉反馈态
        public String bubbleText = "";
        public float bubbleTimer = 0f;
        public float shakeT = 0f;
        public float flashT = 0f;
        public float healGlow = 0f;
        public float shieldGlow = 0f;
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

        public int handLimit() {
            return Math.max(0, hp);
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

    /** 编排式视觉/音效事件 */
    public static final class FxEvent {
        public enum Type {
            FLY_CARD, LASER_BEAM, OVERLOAD_BEAM, HEAVY_BEAM, DODGE_WARP, SHIELD_HEX, NULLIFY_BREAK,
            STAMP_SLAM, HEAL_BLOOM, GARDEN_ARRAY, SCAN_RING, HURT_FLASH, METEOR_RAIN, GRAVITY_WAVE,
            MISSILE_ARC, FIRE_CORONA, TETHER_PULL, DUEL_CLASH, OVERLOAD_AURA,
            SWAP_PORTAL, LOCK_RING, DEATH_STAMP, SHUFFLE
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
