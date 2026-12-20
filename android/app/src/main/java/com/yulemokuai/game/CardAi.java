package com.yulemokuai.game;

import com.yulemokuai.game.CardTypes.CardInst;
import com.yulemokuai.game.CardTypes.PlayerState;
import com.yulemokuai.game.CardTypes.Role;

import java.util.List;

/**
 * 四人身份局 AI 身份推理与出牌评分引擎（无瞎出牌、会留桃留闪、内奸控场、会算距离与集火）。
 */
public final class CardAi {
    private CardAi() {}

    /**
     * 更新公开行为导致的阵营推断分（>0 倾向忠臣，<0 倾向反贼）。
     * 主公视角与忠臣视角直接参照该值；反贼知晓主公为敌。
     */
    public static void observeAction(PlayerState[] players, int actorSeat, int targetSeat, int deltaLoyalty) {
        if (actorSeat < 0 || actorSeat >= 4 || targetSeat < 0 || targetSeat >= 4 || actorSeat == targetSeat) return;
        PlayerState actor = players[actorSeat];
        PlayerState target = players[targetSeat];
        if (actor.role == Role.LORD) return;

        // 对主公做敌对行为 -> 极大概率反贼；协助主公 -> 偏向忠臣
        float shift = 0f;
        if (target.role == Role.LORD) {
            shift = deltaLoyalty * 1.0f;
        } else {
            // 参照当前公众对 target 的倾向反向传播
            float tBias = averageLoyaltyOf(players, targetSeat);
            if (Math.abs(tBias) > 0.35f) {
                shift = deltaLoyalty * Math.signum(tBias) * 0.55f;
            }
        }
        if (shift != 0f) {
            for (int s = 0; s < 4; s++) {
                players[s].loyaltyGuess[actorSeat] = Math.max(-2.5f, Math.min(2.5f, players[s].loyaltyGuess[actorSeat] + shift));
            }
        }
    }

    private static int aliveCount(PlayerState[] players) {
        int count = 0;
        for (PlayerState p : players) if (p.alive) count++;
        return count;
    }

    public static float averageLoyaltyOf(PlayerState[] players, int seat) {
        float sum = 0f;
        for (int i = 0; i < 4; i++) sum += players[i].loyaltyGuess[seat];
        return sum / 4f;
    }

    /**
     * 估算 me 对 target 的敌意（>0 敌人，<0 盟友，越大越想打）。
     */
    public static float hostility(PlayerState[] players, PlayerState me, PlayerState target) {
        if (me.seat == target.seat || !target.alive) return -999f;
        float guess = me.loyaltyGuess[target.seat];
        float lowHpBonus = (target.hp <= 1 ? 0.9f : (target.hp == 2 ? 0.35f : 0f));

        if (me.role == Role.LORD) {
            if (aliveCount(players) == 2) return 4f;
            if (guess < -0.2f) return 2.0f + (-guess) + lowHpBonus;
            if (guess > 0.5f) return -0.1f;
            return 0.4f + (target.hand.size() > me.hand.size() ? 0.3f : 0f);
        }
        if (me.role == Role.LOYAL) {
            if (target.role == Role.LORD) return -10f;
            if (guess < -0.2f) return 2.1f + (-guess) + lowHpBonus;
            return 0.8f + lowHpBonus * 0.5f;
        }
        if (me.role == Role.REBEL) {
            if (target.role == Role.LORD) return 3.2f + lowHpBonus * 1.4f;
            if (guess > 0.4f) return 1.5f + guess + lowHpBonus;
            return guess < -0.4f ? -1.6f : -0.2f;
        }
        // 内奸：控场优先，人数>=3 时打强削弱并保主公不崩，只剩主公单挑时全力输出
        int aliveCount = 0;
        PlayerState lord = null;
        for (PlayerState ps : players) {
            if (ps.alive) aliveCount++;
            if (ps.role == Role.LORD) lord = ps;
        }
        if (aliveCount <= 2) return target.role == Role.LORD ? 4.0f + lowHpBonus : 2.0f;
        if (target.role == Role.LORD) {
            return lord != null && lord.hp >= 4 && lord.hp > me.hp + 1 && aliveCount == 3 ? 1.2f : -2.6f;
        }
        float threat = target.hp * 0.4f + target.hand.size() * 0.32f + target.equipCount() * 0.35f;
        return 1.0f + threat + lowHpBonus * 1.9f;
    }

    /** 是否值得为 target 出【无懈可击】抵消一次负面锦囊 */
    public static boolean shouldNullifyNegative(PlayerState[] players, PlayerState me, PlayerState target, CardInst trick) {
        if (me.seat == target.seat) {
            String id = trick.def.id;
            if (me.hp > 1 && ("arrows".equals(id) || "fire".equals(id)) && countById(me.hand, "dodge") > 0) return false;
            if (me.hp > 1 && "barbarian".equals(id) && countById(me.hand, "sha") > 0) return false;
            return true;
        }
        float h = hostility(players, me, target);
        return h < -1.0f && (target.hp <= 2 || target.role == Role.LORD);
    }

    /** 是否值得为 target 的【无中生有/桃园结义】等正面锦囊出【无懈可击】 */
    public static boolean shouldNullifyPositive(PlayerState[] players, PlayerState me, PlayerState target, java.util.Random rng) {
        float h = hostility(players, me, target);
        return h > 2.2f && rng.nextDouble() < me.general.aiNullify;
    }

    /** 是否愿意对 target 使用【桃】救命 */
    public static boolean shouldSaveWithPeach(PlayerState[] players, PlayerState me, PlayerState dying, java.util.Random rng) {
        if (me.seat == dying.seat) return true;
        if (me.role == Role.LOYAL && dying.role == Role.LORD) return true;
        if (me.role == Role.SPY) {
            int alive = aliveCount(players);
            return dying.role == Role.LORD && alive >= 3;
        }
        return hostility(players, me, dying) < -1.2f && rng.nextDouble() < me.general.aiPeach;
    }

    /** 弃牌阶段按保留价值从低到高排序（值越低越先弃） */
    public static CardInst chooseWorstDiscard(PlayerState me, List<CardInst> hand) {
        CardInst worst = hand.get(0);
        int worstScore = Integer.MAX_VALUE;
        for (CardInst ci : hand) {
            int v = ci.def.aiValue;
            if ("peach".equals(ci.def.id) && me.hp < me.maxHp) v += 50;
            if ("dodge".equals(ci.def.id) && me.hp <= 2) v += 35;
            if ("nullify".equals(ci.def.id)) v += 15;
            if (ci.def.id.equals("sha") && countById(hand, "sha") >= 3) v -= 18;
            if (v < worstScore) {
                worstScore = v;
                worst = ci;
            }
        }
        return worst;
    }

    private static int countById(List<CardInst> list, String id) {
        int c = 0;
        for (CardInst ci : list) if (id.equals(ci.def.id)) c++;
        return c;
    }
}
