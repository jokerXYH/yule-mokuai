package com.yulemokuai.game;

import com.yulemokuai.game.CardTypes.CardInst;
import com.yulemokuai.game.CardTypes.CardKind;
import com.yulemokuai.game.CardTypes.FxEvent;
import com.yulemokuai.game.CardTypes.GeneralDef;
import com.yulemokuai.game.CardTypes.PlayerState;
import com.yulemokuai.game.CardTypes.Role;
import com.yulemokuai.game.CardTypes.SubType;
import com.yulemokuai.game.CardTypes.Suit;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Random;

/**
 * 星海四舰 —— 无头确定性 4 人身份策略卡牌引擎（一旗舰 · 两叛军 · 一独行客）。
 */
public class CardEngine {
    public enum Phase {
        TURN_START, DRAW, PLAY, RESOLVING, DISCARD, AI_WAIT, NEED_DODGE, NEED_SHA, NEED_PEACH, NEED_NULLIFY, GAME_OVER
    }

    public final Random rng;
    public final PlayerState[] players = new PlayerState[4];
    public final List<CardInst> drawPile = new ArrayList<>();
    public final List<CardInst> discardPile = new ArrayList<>();
    public final List<String> logs = new ArrayList<>();
    public final Deque<FxEvent> fxQueue = new ArrayDeque<>();

    public int turnSeat = 0;
    public int roundCount = 1;
    public Phase phase = Phase.TURN_START;
    public String winnerText = "";
    public Role winningTeam = null;
    public boolean gameOver = false;

    public int respSeat = -1;
    public int respSource = -1;
    private int respDying = -1;
    public int respNeedCount = 0;
    public CardInst respCard = null;
    public String respPrompt = "";
    public Runnable onRespSuccess = null;
    public Runnable onRespFail = null;

    private final Deque<Runnable> pendingSteps = new ArrayDeque<>();
    private final boolean instantHeadless;
    public final List<CardInst> discards = new ArrayList<>();
    public final Deque<String> trace = new ArrayDeque<>();
    private int safetyTicks = 0;

    public CardEngine(long seed, boolean instantHeadless) {
        this.rng = new Random(seed);
        this.instantHeadless = instantHeadless;
        reset();
    }

    public boolean isWaitingHumanResponse() {
        return phase == Phase.NEED_DODGE || phase == Phase.NEED_SHA
            || phase == Phase.NEED_PEACH || phase == Phase.NEED_NULLIFY;
    }

    public void reset() {
        drawPile.clear();
        discardPile.clear();
        logs.clear();
        fxQueue.clear();
        pendingSteps.clear();
        trace.clear(); discards.clear();
        gameOver = false;
        winnerText = "";
        winningTeam = null;
        roundCount = 1;
        safetyTicks = 0;
        clearResponse();

        drawPile.addAll(CardData.buildShuffledDeck(rng));

        List<Role> roles = new ArrayList<>(Arrays.asList(Role.LORD, Role.REBEL, Role.REBEL, Role.SPY));
        Collections.shuffle(roles, rng);

        List<GeneralDef> pool = new ArrayList<>(Arrays.asList(CardData.GENERALS));
        Collections.shuffle(pool, rng);

        int lordSeat = 0;
        for (int i = 0; i < 4; i++) {
            players[i] = new PlayerState(i, !instantHeadless && i == 0, roles.get(i), pool.get(i));
            if (roles.get(i) == Role.LORD) lordSeat = i;
        }
        for (int i = 0; i < 4; i++) drawCards(i, 4, false);

        turnSeat = lordSeat;
        log("开航！旗舰为 " + seatTag(lordSeat) + "，星门争夺开始。");
        beginTurn(turnSeat);
    }

    private void clearResponse() {
        respSeat = -1; respDying = -1; respSource = -1; respNeedCount = 0; respCard = null;
        respPrompt = ""; onRespSuccess = null; onRespFail = null;
    }

    public String seatTag(int s) {
        PlayerState p = players[s];
        return (p.isHuman ? "你·" : "") + p.general.name;
    }

    private void record(String action) {
        if (trace.size() >= 48) trace.removeFirst();
        trace.addLast(roundCount + "/" + turnSeat + " " + phase + " q=" + pendingSteps.size() + " " + action);
    }

    public void log(String msg) {
        record(msg);
        logs.add(msg);
        if (logs.size() > 28) logs.remove(0);
    }

    private void emit(FxEvent.Type t, int from, int to, CardInst c, String label, int col) {
        if (!instantHeadless) fxQueue.add(new FxEvent(t, from, to, c, label, col));
    }

    public int distance(int from, int to) {
        if (from == to) return 0;
        int aliveCount = 0;
        List<Integer> ring = new ArrayList<>();
        for (int i = 0; i < 4; i++) if (players[i].alive) { aliveCount++; ring.add(i); }
        int fi = ring.indexOf(from), ti = ring.indexOf(to);
        if (fi < 0 || ti < 0) return 9;
        int diff = Math.abs(fi - ti);
        int base = Math.min(diff, aliveCount - diff);
        if (players[to].horsePlus != null) base += 1;
        if (players[from].horseMinus != null) base -= 1;
        return Math.max(1, base);
    }

    public boolean canSha(PlayerState me, int targetSeat) {
        PlayerState t = players[targetSeat];
        if (!t.alive || targetSeat == me.seat) return false;
        int baseLim = (me.weapon != null && "crossbow".equals(me.weapon.def.id)) ? 99
            : ("chifeng".equals(me.general.id) ? 2 : 1);
        if (me.shaUsed >= baseLim + me.extraShaLimit) return false;
        return distance(me.seat, targetSeat) <= me.attackRange();
    }

    public boolean canUseCardAsSha(PlayerState me, CardInst c) {
        if ("sha".equals(c.def.id)) return true;
        if ("chifeng".equals(me.general.id) && !c.suit.isBlack) return true;
        if ("baisun".equals(me.general.id) && "dodge".equals(c.def.id)) return true;
        return false;
    }

    public boolean canUseCardAsDodge(PlayerState me, CardInst c) {
        if ("dodge".equals(c.def.id)) return true;
        if ("baisun".equals(me.general.id) && "sha".equals(c.def.id)) return true;
        return false;
    }

    public boolean canUseCardAsPeach(PlayerState me, CardInst c, boolean dyingSave) {
        if ("peach".equals(c.def.id)) return true;
        if (dyingSave && "wine".equals(c.def.id) && me.seat == respDying) return true;
        if (dyingSave && "suwen".equals(me.general.id) && !c.suit.isBlack) return true;
        return false;
    }

    public boolean canUseCardAsNullify(CardInst c) {
        return "nullify".equals(c.def.id);
    }

    public boolean needsTarget(CardInst c) {
        String id = c.def.id;
        if ("sha".equals(id) || "dismantle".equals(id) || "snatch".equals(id)
            || "duel".equals(id) || "indulge".equals(id) || "fire".equals(id)
            || "swap_hand".equals(id)) return true;
        PlayerState cur = players[turnSeat];
        if (cur != null && cur.isHuman && !"peach".equals(id) && !"wine".equals(id)
            && !"draw2".equals(id) && !"garden".equals(id) && !"barbarian".equals(id)
            && !"arrows".equals(id) && !"nullify".equals(id) && !"scan".equals(id)
            && c.def.kind != CardKind.EQUIP) {
            return canUseCardAsSha(cur, c);
        }
        return false;
    }

    public boolean isValidTarget(PlayerState me, CardInst c, int targetSeat) {
        if (targetSeat < 0 || targetSeat >= 4 || targetSeat == me.seat) return false;
        PlayerState t = players[targetSeat];
        if (!t.alive) return false;
        String id = c.def.id;
        if (canUseCardAsSha(me, c) && !"peach".equals(id) && !needsTargetNonSha(id)) {
            return canSha(me, targetSeat);
        }
        switch (id) {
            case "sha": return canSha(me, targetSeat);
            case "dismantle": return t.hasAnyCard() || !t.judges.isEmpty();
            case "snatch": return distance(me.seat, targetSeat) <= 1 && t.hasAnyCard();
            case "duel": return true;
            case "indulge":
                for (CardInst j : t.judges) if ("indulge".equals(j.def.id)) return false;
                return true;
            case "fire": return true;
            case "swap_hand": return !t.hand.isEmpty() && me.hand.size() >= 2;
            default: return false;
        }
    }

    private boolean needsTargetNonSha(String id) {
        return "dismantle".equals(id) || "snatch".equals(id) || "duel".equals(id)
            || "indulge".equals(id) || "fire".equals(id) || "swap_hand".equals(id);
    }

    private CardInst drawOne() {
        if (drawPile.isEmpty()) {
            if (discardPile.isEmpty()) return null;
            drawPile.addAll(discardPile);
            discardPile.clear();
            Collections.shuffle(drawPile, rng);
            emit(FxEvent.Type.SHUFFLE, -1, -1, null, "牌堆重洗", 0xFFD49A38);
            log("牌堆已空，重洗弃牌（" + drawPile.size() + " 张）。");
        }
        return drawPile.remove(drawPile.size() - 1);
    }

    public void drawCards(int seat, int count, boolean withFx) {
        PlayerState p = players[seat];
        if (!p.alive) return;
        for (int i = 0; i < count; i++) {
            CardInst c = drawOne();
            if (c == null) break;
            p.hand.add(c);
            if (withFx) emit(FxEvent.Type.FLY_CARD, -1, seat, c, "", 0xFFF4EEE1);
        }
    }

    private void discardCard(PlayerState p, CardInst c) {
        if (c == null) return;
        p.hand.remove(c);
        p.removeEquip(c);
        discardPile.add(c);
    }

    public void beginTurn(int seat) {
        if (checkGameOver()) return;
        while (!players[seat].alive) {
            seat = (seat + 1) % 4;
            if (players[seat].role == Role.LORD) roundCount++;
            if (++safetyTicks > 3000) { forceFinishDraw(); return; }
        }
        turnSeat = seat;
        PlayerState me = players[seat];
        me.shaUsed = 0;
        me.extraShaLimit = 0;
        me.drunk = false;
        me.skillUsed = false;

        boolean skipPlay = false;
        while (!me.judges.isEmpty()) {
            CardInst j = me.judges.remove(0);
            CardInst flip = drawOne();
            if (flip != null) {
                discardPile.add(flip);
                boolean escaped = flip.suit == Suit.HEART;
                emit(FxEvent.Type.STAMP_SLAM, seat, seat, flip, escaped ? "禁航解除" : "禁航锁定",
                    escaped ? 0xFF3A8A68 : 0xFFC24436);
                log(seatTag(seat) + " 判定【禁航】翻出 " + flip.suit.glyph + flip.rankLabel() + (escaped ? "，解除封锁" : "，跳过出牌。"));
                if (!escaped) skipPlay = true;
            }
            discardPile.add(j);
        }

        int drawN = 2 + me.extraDrawNext + (roundCount >= 9 ? 1 : 0);
        me.extraDrawNext = 0;
        if ("luyuan".equals(me.general.id)) {
            int stole = 0;
            int preferred = bestEnemy(me, 99);
            for (int i = 0; i < 4 && stole < 1; i++) {
                int s = (preferred + i) % 4;
                if (s != seat && players[s].alive && players[s].hasAnyCard()
                    && (me.isHuman || CardAi.hostility(players, me, players[s]) > 0.1f)) {
                    stealRandom(me, players[s], false);
                    stole++;
                }
            }
            if (me.hp > 1) drawN -= stole;
            drawCards(seat, drawN, true);
            if (stole > 0) {
                me.speak("截走补给");
                log(seatTag(seat) + " 【突袭夺牌】夺 1 牌并摸 " + drawN + " 牌。");
            }
        } else {
            drawCards(seat, drawN, true);
        }

        if (skipPlay) {
            requestEnd(me);
            return;
        }
        phase = me.isHuman ? Phase.PLAY : Phase.AI_WAIT;
    }

    private void stealRandom(PlayerState actor, PlayerState victim, boolean onlyHand) {
        List<CardInst> pool = onlyHand ? new ArrayList<>(victim.hand) : victim.allDiscardable();
        if (pool.isEmpty()) return;
        CardInst c = pool.get(rng.nextInt(pool.size()));
        victim.hand.remove(c);
        victim.removeEquip(c);
        actor.hand.add(c);
        emit(FxEvent.Type.TETHER_PULL, victim.seat, actor.seat, c, "掠夺", 0xFF3D8299);
        CardAi.observeAction(players, actor.seat, victim.seat, -1);
    }

    public boolean step() {
        if (gameOver || isWaitingHumanResponse() || phase == Phase.DISCARD) return false;
        if (pendingSteps.isEmpty() && players[turnSeat].isHuman && phase == Phase.PLAY) return false;
        record("step");
        if (++safetyTicks > 3500) { forceFinishDraw(); return false; }

        if (!pendingSteps.isEmpty() && !isWaitingHumanResponse()) {
            Runnable r = pendingSteps.poll();
            if (r != null) r.run();
            checkGameOver();
            return true;
        }
        restorePhaseAfterAction(players[turnSeat]);
        if (phase == Phase.AI_WAIT && !gameOver) {
            runAiOneAction(players[turnSeat]);
            checkGameOver();
            return true;
        }
        return false;
    }

    public void humanEndPlay() {
        if (phase != Phase.PLAY || !players[turnSeat].isHuman) return;
        requestEnd(players[turnSeat]);
    }

    private void requestEnd(PlayerState p) {
        if (p.isHuman && p.hand.size() > p.handLimit()) {
            phase = Phase.DISCARD;
            discards.clear();
            record("discard");
            return;
        }
        autoDiscardExcess(p);
        finishTurn();
    }

    public int discardCount() {
        return Math.max(0, players[turnSeat].hand.size() - players[turnSeat].handLimit());
    }

    public void chooseDiscard(CardInst c) {
        if (phase != Phase.DISCARD) return;
        List<CardInst> hand = players[turnSeat].hand;
        if (c == null) {
            discards.clear();
            List<CardInst> pool = new ArrayList<>(hand);
            while (discards.size() < discardCount()) {
                CardInst worst = CardAi.chooseWorstDiscard(players[turnSeat], pool);
                pool.remove(worst);
                discards.add(worst);
            }
        } else if (hand.contains(c) && !discards.remove(c) && discards.size() < discardCount()) discards.add(c);
    }

    public void confirmDiscard() {
        if (phase != Phase.DISCARD || discards.size() != discardCount()) return;
        for (CardInst c : discards) discardCard(players[turnSeat], c);
        discards.clear();
        finishTurn();
    }

    public int remainingSteps() { return pendingSteps.size(); }

    public void recover() {
        if (gameOver || isWaitingHumanResponse() || phase == Phase.DISCARD) return;
        record("recover");
        restorePhaseAfterAction(players[turnSeat]);
    }

    public boolean tryHumanSkill(int targetSeat, CardInst handCard) {
        PlayerState me = players[turnSeat];
        if (!me.isHuman || phase != Phase.PLAY || me.skillUsed) return false;
        String gid = me.general.id;
        if ("jiangheng".equals(gid)) {
            int n = me.hand.size() > 2 ? 2 : Math.min(1, me.hand.size());
            if (n <= 0) return false;
            for (int i = 0; i < n; i++) discardCard(me, CardAi.chooseWorstDiscard(me, me.hand));
            int draw = n + (me.hp < me.maxHp ? 1 : 0);
            drawCards(me.seat, draw, true);
            me.skillUsed = true;
            me.speak("重整货舱");
            emit(FxEvent.Type.STAMP_SLAM, me.seat, me.seat, null, "调仓换牌", 0xFFC98C2E);
            log(seatTag(me.seat) + " 【调仓换牌】弃 " + n + " 摸 " + draw + "。");
            return true;
        }
        if ("zhouning".equals(gid) && handCard != null && targetSeat >= 0 && targetSeat != me.seat && players[targetSeat].alive) {
            me.hand.remove(handCard);
            players[targetSeat].hand.add(handCard);
            emit(FxEvent.Type.FLY_CARD, me.seat, targetSeat, handCard, "补给", 0xFF3A8A68);
            if (me.hp < me.maxHp) {
                me.hp++;
                emit(FxEvent.Type.HEAL_BLOOM, me.seat, me.seat, null, "+1 耐久", 0xFF3A8A68);
            }
            int draw = me.hp <= 3 ? 2 : 1;
            drawCards(me.seat, draw, true);
            me.skillUsed = true;
            me.speak("同航共济");
            CardAi.observeAction(players, me.seat, targetSeat, 1);
            log(seatTag(me.seat) + " 【运送补给】予 " + seatTag(targetSeat) + " 并摸 " + draw + "。");
            return true;
        }
        if ("xingzhuo".equals(gid) && handCard != null && targetSeat >= 0 && targetSeat != me.seat && players[targetSeat].alive && distance(me.seat, targetSeat) <= 2) {
            discardCard(me, handCard);
            me.skillUsed = true;
            me.speak("炉芯升温");
            emit(FxEvent.Type.FIRE_CORONA, me.seat, targetSeat, handCard, "烈焰灼烧", 0xFFCF6230);
            log(seatTag(me.seat) + " 【烈焰灼烧】直伤 " + seatTag(targetSeat) + "。");
            applyDamage(me.seat, targetSeat, 1, null);
            return true;
        }
        if ("suwen".equals(gid) && handCard != null && !handCard.suit.isBlack && targetSeat >= 0 && players[targetSeat].alive) {
            PlayerState t = players[targetSeat];
            if (t.hp >= t.maxHp) return false;
            discardCard(me, handCard);
            t.hp++;
            drawCards(me.seat, 1, true);
            me.skillUsed = true;
            me.speak("修复接通");
            emit(FxEvent.Type.HEAL_BLOOM, me.seat, targetSeat, null, "救护 +1", 0xFF528C56);
            CardAi.observeAction(players, me.seat, targetSeat, 1);
            log(seatTag(me.seat) + " 【紧急救护】修复 " + seatTag(targetSeat) + " 并摸 1。");
            return true;
        }
        return false;
    }

    public boolean humanConvert(CardInst c, int seat) {
        PlayerState me = players[turnSeat];
        if (phase != Phase.PLAY || !me.isHuman || !me.hand.contains(c) || !canUseCardAsSha(me, c)
                || seat < 0 || seat >= players.length || !canSha(me, seat)) return false;
        useSha(me, seat, c);
        return true;
    }

    public boolean humanPlayCard(CardInst c, int targetSeat) {
        PlayerState me = players[turnSeat];
        if (!me.isHuman || phase != Phase.PLAY || !me.hand.contains(c)) return false;

        return playCard(me, c, targetSeat);
    }

    private boolean playCard(PlayerState me, CardInst c, int targetSeat) {
        if (c.def.kind == CardKind.EQUIP) { equipCard(me, c); return true; }
        if (!"sha".equals(c.def.id) && !"peach".equals(c.def.id) && !"wine".equals(c.def.id)
            && c.def.kind == CardKind.BASIC && canUseCardAsSha(me, c)) {
            if (targetSeat < 0 || !canSha(me, targetSeat)) return false;
            useSha(me, targetSeat, c);
            return true;
        }
        String id = c.def.id;
        if ("peach".equals(id)) {
            if (me.hp >= me.maxHp) return false;
            discardCard(me, c);
            me.hp++;
            emit(FxEvent.Type.HEAL_BLOOM, me.seat, me.seat, c, "+1 耐久", 0xFF3A8A68);
            log(seatTag(me.seat) + " 【修复】回复 1 耐久。");
            return true;
        }
        if ("wine".equals(id)) {
            if (me.drunk) return false;
            discardCard(me, c);
            me.drunk = true;
            emit(FxEvent.Type.OVERLOAD_AURA, me.seat, me.seat, c, "蓄能就绪", 0xFFD49A38);
            log(seatTag(me.seat) + " 开启【蓄能】，下发【主炮】伤害 +1。");
            return true;
        }
        if ("sha".equals(id)) {
            if (targetSeat < 0 || !canSha(me, targetSeat)) return false;
            useSha(me, targetSeat, c);
            return true;
        }
        if ("draw2".equals(id)) {
            discardCard(me, c);
            emit(FxEvent.Type.STAMP_SLAM, me.seat, me.seat, c, "补给 +2", 0xFF367696);
            if (!checkAiNullifyPositive(me, c)) {
                drawCards(me.seat, 2, true);
                log(seatTag(me.seat) + " 【补给】摸 2 张牌。");
            }
            return true;
        }
        if ("scan".equals(id)) {
            discardCard(me, c);
            me.extraShaLimit++;
            drawCards(me.seat, 1, true);
            emit(FxEvent.Type.SCAN_RING, me.seat, me.seat, c, "速射令", 0xFFC98C2E);
            log(seatTag(me.seat) + " 【速射令】摸 1 牌，本回合额外 +1 发主炮。");
            return true;
        }
        if ("garden".equals(id)) {
            discardCard(me, c);
            emit(FxEvent.Type.GARDEN_ARRAY, me.seat, -1, c, "全舰休整", 0xFF3A8A68);
            log(seatTag(me.seat) + " 触发【全舰休整】，全员回复 1 耐久。");
            for (int k = 0; k < 4; k++) {
                PlayerState t = players[(me.seat + k) % 4];
                if (t.alive && t.hp < t.maxHp) {
                    t.hp++;
                    emit(FxEvent.Type.HEAL_BLOOM, me.seat, t.seat, null, "+1 耐久", 0xFF3A8A68);
                }
            }
            return true;
        }
        if ("barbarian".equals(id) || "arrows".equals(id)) { useAoe(me, c); return true; }
        if (needsTarget(c)) {
            if (!isValidTarget(me, c, targetSeat)) return false;
            useSingleTrick(me, targetSeat, c);
            return true;
        }
        return false;
    }

    public void humanRespond(CardInst chosen) {
        if (gameOver || !isWaitingHumanResponse() || respSeat < 0 || !players[respSeat].isHuman) return;
        if (chosen != null && !players[respSeat].hand.contains(chosen)) return;
        record(chosen == null ? "pass" : chosen.def.name);
        PlayerState me = players[respSeat];
        Phase p = phase;
        if (chosen == null) {
            Runnable fail = onRespFail;
            clearResponse();
            phase = Phase.RESOLVING;
            if (fail != null) fail.run();
            if (!checkGameOver() && phase == Phase.RESOLVING) restorePhaseAfterAction(players[turnSeat]);
            return;
        }
        if (p == Phase.NEED_DODGE && canUseCardAsDodge(me, chosen)) {
            discardCard(me, chosen);
            emit(FxEvent.Type.DODGE_WARP, me.seat, me.seat, chosen, "护盾抵消", 0xFF367696);
            if ("baisun".equals(me.general.id)) {
                drawCards(me.seat, 1, true);
                log(seatTag(me.seat) + " 【攻防切换】挡击摸 1 牌。");
            }
            respNeedCount--;
            if (respNeedCount <= 0) {
                Runnable ok = onRespSuccess;
                clearResponse();
                phase = Phase.RESOLVING;
                if (ok != null) ok.run();
            } else respPrompt = "铁岳重炮：需再出 1 张【护盾】";
        } else if (p == Phase.NEED_SHA && canUseCardAsSha(me, chosen)) {
            discardCard(me, chosen);
            emit(FxEvent.Type.LASER_BEAM, me.seat, respSource, chosen, "主炮反击", 0xFFC24436);
            respNeedCount--;
            if (respNeedCount <= 0) {
                Runnable ok = onRespSuccess;
                clearResponse();
                phase = Phase.RESOLVING;
                if (ok != null) ok.run();
            } else respPrompt = "需再出 1 张【主炮】响应";
        } else if (p == Phase.NEED_PEACH && canUseCardAsPeach(me, chosen, true)) {
            discardCard(me, chosen);
            Runnable ok = onRespSuccess;
            clearResponse();
            phase = Phase.RESOLVING;
            if (ok != null) ok.run();
        } else if (p == Phase.NEED_NULLIFY && canUseCardAsNullify(chosen)) {
            discardCard(me, chosen);
            emit(FxEvent.Type.NULLIFY_BREAK, me.seat, respSource, chosen, "反制截断", 0xFF367696);
            log(seatTag(me.seat) + " 打出【反制】截断了【" + (respCard != null ? respCard.def.name : "战术") + "】。");
            Runnable ok = onRespSuccess;
            clearResponse();
            phase = Phase.RESOLVING;
            if (ok != null) ok.run();
        }
        if (!checkGameOver() && phase == Phase.RESOLVING) restorePhaseAfterAction(players[turnSeat]);
    }

    private void equipCard(PlayerState me, CardInst c) {
        me.hand.remove(c);
        CardInst old = null;
        if (c.def.sub == SubType.WEAPON) { old = me.weapon; me.weapon = c; }
        else if (c.def.sub == SubType.ARMOR) { old = me.armor; me.armor = c; }
        else if (c.def.sub == SubType.HORSE_PLUS) { old = me.horsePlus; me.horsePlus = c; }
        else if (c.def.sub == SubType.HORSE_MINUS) { old = me.horseMinus; me.horseMinus = c; }
        if (old != null) discardPile.add(old);
        emit(FxEvent.Type.STAMP_SLAM, me.seat, me.seat, c, "装配·" + c.def.name, 0xFFD49A38);
        log(seatTag(me.seat) + " 装配【" + c.def.name + "】。");
    }

    private void useSha(PlayerState me, int targetSeat, CardInst card) {
        PlayerState target = players[targetSeat];
        discardCard(me, card);
        me.shaUsed++;
        int dmg = me.drunk ? 2 : 1;
        me.drunk = false;
        CardAi.observeAction(players, me.seat, targetSeat, -1);
        me.speak(me.general.quotePlay);
        boolean heavyTie = "tieyue".equals(me.general.id) && me.shaUsed == 1;
        FxEvent.Type beamT = dmg > 1 ? FxEvent.Type.OVERLOAD_BEAM : (heavyTie ? FxEvent.Type.HEAVY_BEAM : FxEvent.Type.LASER_BEAM);
        emit(beamT, me.seat, targetSeat, card,
            dmg > 1 ? "蓄能主炮" : (heavyTie ? "重炮破甲" : "主炮"),
            dmg > 1 ? 0xFFD49A38 : (heavyTie ? 0xFFE0873B : 0xFFC24436));
        log(seatTag(me.seat) + " 向 " + seatTag(targetSeat) + " 发射【" + card.def.name + "】" + (dmg > 1 ? "（蓄能）" : "") + "。");

        boolean ignoreArmor = (me.weapon != null && "qingfeng".equals(me.weapon.def.id))
            || ("tieyue".equals(me.general.id) && me.shaUsed == 1);
        if (!ignoreArmor && target.armor != null && "renwang".equals(target.armor.def.id) && card.suit.isBlack) {
            emit(FxEvent.Type.SHIELD_HEX, targetSeat, targetSeat, target.armor, "玄钢抵消", 0xFF367696);
            log(seatTag(targetSeat) + " 【玄钢甲】挡下了黑色【主炮】。");
            restorePhaseAfterAction(me);
            return;
        }

        int needDodge = ("tieyue".equals(me.general.id) && me.shaUsed == 1) ? 2 : 1;
        if (!ignoreArmor && target.armor != null && "bagua".equals(target.armor.def.id)) {
            CardInst j = drawOne();
            if (j != null) {
                discardPile.add(j);
                if (!j.suit.isBlack) {
                    needDodge--;
                    emit(FxEvent.Type.SHIELD_HEX, targetSeat, targetSeat, j, "光镜反弹", 0xFF367696);
                    log(seatTag(targetSeat) + " 【光镜甲】翻红，自动抵消 1 次攻击。");
                }
            }
        }
        if (needDodge <= 0) {
            restorePhaseAfterAction(me);
            return;
        }

        askForDodge(target, me.seat, needDodge, card,
            () -> restorePhaseAfterAction(me),
            () -> {
                if ("chifeng".equals(me.general.id)) {
                    drawCards(me.seat, 1, true);
                    log(seatTag(me.seat) + " 【赤火双射】命中摸 1 牌。");
                } else if ("tieyue".equals(me.general.id) && me.shaUsed == 1) {
                    drawCards(me.seat, 1, true);
                    log(seatTag(me.seat) + " 【重炮破甲】命中摸 1 牌。");
                }
                applyDamage(me.seat, targetSeat, dmg, card);
                if (!gameOver && target.alive && me.weapon != null && "iceblade".equals(me.weapon.def.id)) {
                    if (phase == Phase.NEED_PEACH) pendingSteps.addFirst(() -> {
                        disarm(me, target);
                        restorePhaseAfterAction(me);
                    });
                    else disarm(me, target);
                }
                restorePhaseAfterAction(me);
            });
    }

    private void disarm(PlayerState me, PlayerState target) {
        if (!target.alive || target.hand.isEmpty()) return;
        CardInst drop = target.hand.get(rng.nextInt(target.hand.size()));
        discardCard(target, drop);
        emit(FxEvent.Type.TETHER_PULL, target.seat, -1, drop, "电磁震落", 0xFF367696);
        log(seatTag(me.seat) + " 【电磁炮】额外震落 " + seatTag(target.seat) + " 1 张牌。");
    }

    private void resolveNegNullify(PlayerState actor, PlayerState target, CardInst trick, Runnable onProceed, Runnable onBlocked) {
        if (checkAiNullifyNegative(target, trick)) {
            if (onBlocked != null) onBlocked.run();
            return;
        }
        if (players[0].isHuman && players[0].alive && !actor.isHuman && findNullify(players[0]) != null) {
            phase = Phase.NEED_NULLIFY;
            respSeat = 0;
            respSource = actor.seat;
            respNeedCount = 1;
            respCard = trick;
            respPrompt = seatTag(actor.seat) + " → " + seatTag(target.seat) + "【" + trick.def.name + "】是否反制？";
            onRespSuccess = () -> {
                CardAi.observeAction(players, 0, target.seat, 1);
                onBlocked.run();
            };
            onRespFail = onProceed;
            return;
        }
        onProceed.run();
    }

    private void useSingleTrick(PlayerState me, int targetSeat, CardInst card) {
        PlayerState target = players[targetSeat];
        discardCard(me, card);
        String id = card.def.id;
        CardAi.observeAction(players, me.seat, targetSeat, -1);

        resolveNegNullify(me, target, card, () -> {
            if (!target.alive || gameOver) { restorePhaseAfterAction(me); return; }
            if ("dismantle".equals(id)) {
                if (!target.judges.isEmpty()) {
                    discardPile.add(target.judges.remove(0));
                    emit(FxEvent.Type.TETHER_PULL, targetSeat, -1, card, "解除禁航", 0xFF52657C);
                    log(seatTag(me.seat) + " 拆除了 " + seatTag(targetSeat) + " 的禁航锁。");
                } else if (target.hasAnyCard()) {
                    List<CardInst> all = target.allDiscardable();
                    CardInst rm = all.get(rng.nextInt(all.size()));
                    discardCard(target, rm);
                    emit(FxEvent.Type.TETHER_PULL, targetSeat, -1, rm, "拆毁", 0xFF52657C);
                    log(seatTag(me.seat) + " 【拆毁】弃置 " + seatTag(targetSeat) + " 的【" + rm.def.name + "】。");
                }
                restorePhaseAfterAction(me);
            } else if ("snatch".equals(id)) {
                stealRandom(me, target, false);
                log(seatTag(me.seat) + " 【掠夺】夺走 " + seatTag(targetSeat) + " 1 张牌。");
                restorePhaseAfterAction(me);
            } else if ("indulge".equals(id)) {
                discardPile.remove(card);
                target.judges.add(card);
                emit(FxEvent.Type.LOCK_RING, me.seat, targetSeat, card, "禁航锁定", 0xFF9C7B30);
                log(seatTag(me.seat) + " 用【禁航】封锁 " + seatTag(targetSeat) + "。");
                restorePhaseAfterAction(me);
            } else if ("swap_hand".equals(id)) {
                if (!me.hand.isEmpty() && !target.hand.isEmpty()) {
                    CardInst a = me.hand.remove(rng.nextInt(me.hand.size()));
                    CardInst b = target.hand.remove(rng.nextInt(target.hand.size()));
                    me.hand.add(b);
                    target.hand.add(a);
                    emit(FxEvent.Type.SWAP_PORTAL, me.seat, targetSeat, card, "互换手牌", 0xFF4E768A);
                    log(seatTag(me.seat) + " 与 " + seatTag(targetSeat) + " 随机互换 1 张手牌。");
                }
                restorePhaseAfterAction(me);
            } else if ("duel".equals(id)) {
                emit(FxEvent.Type.DUEL_CLASH, me.seat, targetSeat, card, "对射交火", 0xFFC24436);
                log(seatTag(me.seat) + " 向 " + seatTag(targetSeat) + " 发起【对射】。");
                duel(me, me, target, card);
            } else if ("fire".equals(id)) {
                // 追踪弹：无视距离发射制导导弹，目标需出【护盾】（光镜甲仍有效）否则受 1 伤
                emit(FxEvent.Type.MISSILE_ARC, me.seat, targetSeat, card, "追踪导弹", 0xFFCF6230);
                log(seatTag(me.seat) + " 向 " + seatTag(targetSeat) + " 发射【追踪弹】。");
                if (target.armor != null && "bagua".equals(target.armor.def.id)) {
                    CardInst j = drawOne();
                    if (j != null) {
                        discardPile.add(j);
                        if (!j.suit.isBlack) {
                            emit(FxEvent.Type.SHIELD_HEX, targetSeat, targetSeat, j, "光镜反弹", 0xFF367696);
                            log(seatTag(targetSeat) + " 【光镜甲】翻红，偏转了【追踪弹】。");
                            restorePhaseAfterAction(me);
                            return;
                        }
                    }
                }
                askForDodge(target, me.seat, 1, card,
                    () -> restorePhaseAfterAction(me),
                    () -> { applyDamage(me.seat, targetSeat, 1, card); restorePhaseAfterAction(me); });
            } else {
                restorePhaseAfterAction(me);
            }
        }, () -> restorePhaseAfterAction(me));
    }

    private void duel(PlayerState actor, PlayerState source, PlayerState target, CardInst card) {
        askForSha(target, source.seat, 1, card, () -> duel(actor, target, source, card), () -> {
            applyDamage(source.seat, target.seat, 1, card);
            restorePhaseAfterAction(actor);
        });
    }

    private void useAoe(PlayerState me, CardInst card) {
        phase = Phase.RESOLVING;
        boolean isArrows = "arrows".equals(card.def.id);
        discardCard(me, card);
        emit(isArrows ? FxEvent.Type.METEOR_RAIN : FxEvent.Type.GRAVITY_WAVE, me.seat, -1, card,
            isArrows ? "流星雨来袭" : "敌群突袭", isArrows ? 0xFFCF6230 : 0xFFC24436);
        log(seatTag(me.seat) + " 触发【" + card.def.name + "】。");
        for (int k = 1; k < 4; k++) {
            final int tSeat = (me.seat + k) % 4;
            pendingSteps.add(() -> {
                if (gameOver || !players[tSeat].alive) return;
                PlayerState t = players[tSeat];
                resolveNegNullify(me, t, card, () -> {
                    if (gameOver || !t.alive) return;
                    if (isArrows) askForDodge(t, me.seat, 1, card, () -> {}, () -> applyDamage(me.seat, tSeat, 1, card));
                    else askForSha(t, me.seat, 1, card, () -> {}, () -> applyDamage(me.seat, tSeat, 1, card));
                }, () -> {});
            });
        }
        pendingSteps.add(() -> restorePhaseAfterAction(me));
    }

    private void askForDodge(PlayerState target, int src, int count, CardInst card, Runnable ok, Runnable fail) {
        if (target.isHuman) {
            int available = 0;
            for (CardInst c : target.hand) if (canUseCardAsDodge(target, c)) available++;
            if (available < count) {
                log("护盾不足（" + available + "/" + count + "），未消耗护盾");
                fail.run();
                return;
            }
            phase = Phase.NEED_DODGE; respSeat = target.seat; respSource = src; respNeedCount = count; respCard = card;
            respPrompt = count > 1 ? "铁岳重炮：需 " + count + " 张护盾 · 可用 " + available : "来袭警报：请打出【护盾】抵消";
            onRespSuccess = ok; onRespFail = fail;
            return;
        }
        List<CardInst> used = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            CardInst d = findCardForDodge(target);
            if (d == null) break;
            target.hand.remove(d);
            used.add(d);
        }
        if (used.size() == count) {
            for (CardInst d : used) discardPile.add(d);
            emit(FxEvent.Type.DODGE_WARP, target.seat, target.seat, used.get(0), "护盾抵消", 0xFF367696);
            if ("baisun".equals(target.general.id)) {
                drawCards(target.seat, 1, true);
                log(seatTag(target.seat) + " 【攻防切换】挡击摸 1 牌。");
            } else {
                log(seatTag(target.seat) + " 开启【护盾】抵消。");
            }
            if (ok != null) ok.run();
        } else {
            target.hand.addAll(used);
            if (fail != null) fail.run();
        }
    }

    private void askForSha(PlayerState target, int src, int count, CardInst card, Runnable ok, Runnable fail) {
        if (target.isHuman && findCardForSha(target) != null) {
            phase = Phase.NEED_SHA; respSeat = target.seat; respSource = src; respNeedCount = count; respCard = card;
            respPrompt = count > 1 ? "请出 " + count + " 张【主炮】抵消" : "请打出【主炮】响应";
            onRespSuccess = ok; onRespFail = fail;
            return;
        }
        List<CardInst> used = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            CardInst s = findCardForSha(target);
            if (s == null) break;
            target.hand.remove(s);
            used.add(s);
        }
        if (used.size() == count) {
            for (CardInst s : used) discardPile.add(s);
            emit(FxEvent.Type.LASER_BEAM, target.seat, src, used.get(0), "主炮反击", 0xFFC24436);
            log(seatTag(target.seat) + " 打出【主炮】响应。");
            if (ok != null) ok.run();
        } else {
            target.hand.addAll(used);
            if (fail != null) fail.run();
        }
    }

    private boolean canHumanPeachAny(PlayerState p, boolean self) {
        for (CardInst c : p.hand) {
            if ("peach".equals(c.def.id)) return true;
            if (self && "wine".equals(c.def.id)) return true;
            if ("suwen".equals(p.general.id) && !c.suit.isBlack) return true;
        }
        return false;
    }

    private CardInst findCardForDodge(PlayerState p) {
        for (CardInst c : p.hand) if ("dodge".equals(c.def.id)) return c;
        if ("baisun".equals(p.general.id)) for (CardInst c : p.hand) if ("sha".equals(c.def.id)) return c;
        return null;
    }

    private CardInst findCardForSha(PlayerState p) {
        for (CardInst c : p.hand) if ("sha".equals(c.def.id)) return c;
        if ("chifeng".equals(p.general.id)) for (CardInst c : p.hand) if (!c.suit.isBlack) return c;
        if ("baisun".equals(p.general.id)) for (CardInst c : p.hand) if ("dodge".equals(c.def.id)) return c;
        return null;
    }

    private CardInst findNullify(PlayerState p) {
        for (CardInst c : p.hand) if ("nullify".equals(c.def.id)) return c;
        return null;
    }

    private boolean checkAiNullifyNegative(PlayerState target, CardInst trick) {
        for (PlayerState ps : players) {
            if (!ps.alive || ps.isHuman) continue;
            CardInst nu = findNullify(ps);
            if (nu != null && CardAi.shouldNullifyNegative(players, ps, target, trick)) {
                discardCard(ps, nu);
                emit(FxEvent.Type.NULLIFY_BREAK, ps.seat, target.seat, nu, "反制截断", 0xFF367696);
                log(seatTag(ps.seat) + " 打出【反制】截断【" + trick.def.name + "】。");
                CardAi.observeAction(players, ps.seat, target.seat, 1);
                return true;
            }
        }
        return false;
    }

    private boolean checkAiNullifyPositive(PlayerState actor, CardInst trick) {
        for (PlayerState ps : players) {
            if (!ps.alive || ps.isHuman || ps.seat == actor.seat) continue;
            CardInst nu = findNullify(ps);
            if (nu != null && CardAi.shouldNullifyPositive(players, ps, actor, rng)) {
                discardCard(ps, nu);
                emit(FxEvent.Type.NULLIFY_BREAK, ps.seat, actor.seat, nu, "反制截断", 0xFF367696);
                log(seatTag(ps.seat) + " 打出【反制】打断【" + trick.def.name + "】。");
                CardAi.observeAction(players, ps.seat, actor.seat, -1);
                return true;
            }
        }
        return false;
    }

    public void applyDamage(int srcSeat, int targetSeat, int dmg, CardInst cause) {
        PlayerState target = players[targetSeat];
        if (!target.alive) return;
        if (roundCount >= 11) dmg++;
        target.hp -= dmg;
        target.speak(target.general.quoteHurt);
        emit(FxEvent.Type.HURT_FLASH, srcSeat, targetSeat, cause, "-" + dmg, 0xFFC24436);
        log(seatTag(targetSeat) + " 受到 " + dmg + " 伤（余 " + Math.max(0, target.hp) + " 耐久）。");

        if (target.hp > 0) {
            if ("linzhou".equals(target.general.id)) {
                int drawCnt = target.hp <= 2 ? 2 : 1;
                drawCards(targetSeat, drawCnt, true);
                log(seatTag(targetSeat) + " 【受创补给】摸 " + drawCnt + " 张。");
            } else if ("shenmo".equals(target.general.id) && srcSeat >= 0 && players[srcSeat].alive && players[srcSeat].hasAnyCard()) {
                stealRandom(target, players[srcSeat], false);
                log(seatTag(targetSeat) + " 【反手夺牌】夺取 " + seatTag(srcSeat) + " 1 张牌。");
            }
        }

        resolveDying(srcSeat, targetSeat);
    }

    private void resolveDying(int srcSeat, int targetSeat) {
        PlayerState target = players[targetSeat];
        while (target.hp <= 0 && target.alive) {
            boolean saved = tryAutoSave(target);
            if (!saved) {
                PlayerState human = players[0];
                if (human.isHuman && human.alive && canHumanPeachAny(human, human.seat == targetSeat) && phase != Phase.NEED_PEACH) {
                    phase = Phase.NEED_PEACH;
                    respSeat = human.seat;
                    respDying = targetSeat;
                    respSource = srcSeat;
                    respPrompt = seatTag(targetSeat) + " 濒毁，是否出【修复】相救？";
                    onRespSuccess = () -> {
                        target.hp++;
                        emit(FxEvent.Type.HEAL_BLOOM, human.seat, targetSeat, null, "抢修成功", 0xFF3A8A68);
                        CardAi.observeAction(players, human.seat, targetSeat, 2);
                        resolveDying(srcSeat, targetSeat);
                    };
                    onRespFail = () -> killPlayer(srcSeat, targetSeat);
                    return;
                }
                killPlayer(srcSeat, targetSeat);
                return;
            }
        }
    }

    private boolean tryAutoSave(PlayerState dying) {
        if (!dying.isHuman) {
            for (CardInst c : new ArrayList<>(dying.hand)) {
                if ("peach".equals(c.def.id) || "wine".equals(c.def.id) || ("suwen".equals(dying.general.id) && !c.suit.isBlack)) {
                    discardCard(dying, c);
                    dying.hp++;
                    emit(FxEvent.Type.HEAL_BLOOM, dying.seat, dying.seat, c, "紧急修复", 0xFF3A8A68);
                    log(seatTag(dying.seat) + " 用【" + c.def.name + "】自救。");
                    return true;
                }
            }
        }
        for (int k = 0; k < 4; k++) {
            PlayerState ps = players[(dying.seat + k) % 4];
            if (!ps.alive || ps.isHuman || ps.seat == dying.seat) continue;
            if (!CardAi.shouldSaveWithPeach(players, ps, dying, rng)) continue;
            for (CardInst c : new ArrayList<>(ps.hand)) {
                if ("peach".equals(c.def.id) || ("suwen".equals(ps.general.id) && !c.suit.isBlack)) {
                    discardCard(ps, c);
                    dying.hp++;
                    emit(FxEvent.Type.HEAL_BLOOM, ps.seat, dying.seat, c, "抢修成功", 0xFF3A8A68);
                    CardAi.observeAction(players, ps.seat, dying.seat, 2);
                    log(seatTag(ps.seat) + " 救下 " + seatTag(dying.seat) + "。");
                    return true;
                }
            }
        }
        return false;
    }

    private void killPlayer(int killerSeat, int victimSeat) {
        PlayerState v = players[victimSeat];
        if (!v.alive) return;
        v.alive = false;
        v.revealedRole = true;
        emit(FxEvent.Type.DEATH_STAMP, killerSeat, victimSeat, null, "坠毁 · " + v.role.label, 0xFFC24436);
        log(seatTag(victimSeat) + " 坠毁，身份【" + v.role.label + "】。");
        for (CardInst c : new ArrayList<>(v.allDiscardable())) discardCard(v, c);
        while (!v.judges.isEmpty()) discardPile.add(v.judges.remove(0));

        if (checkGameOver()) return;

        if (killerSeat >= 0 && players[killerSeat].alive) {
            PlayerState k = players[killerSeat];
            if (v.role == Role.REBEL) {
                drawCards(killerSeat, 3, true);
                log(seatTag(killerSeat) + " 击沉叛军，获得 3 张补给牌。");
            } else if (v.role == Role.LOYAL && k.role == Role.LORD) {
                for (CardInst c : new ArrayList<>(k.allDiscardable())) discardCard(k, c);
                log("旗舰误击护卫，弃光全部手牌与装备。");
            }
        }
    }

    public boolean checkGameOver() {
        if (gameOver) return true;
        PlayerState lord = null;
        int rebels = 0, spies = 0;
        for (PlayerState p : players) {
            if (p.role == Role.LORD) lord = p;
            if (p.alive && p.role == Role.REBEL) rebels++;
            if (p.alive && p.role == Role.SPY) spies++;
        }
        if (lord == null || !lord.alive) {
            gameOver = true;
            phase = Phase.GAME_OVER;
            if (rebels == 0 && spies == 1) {
                winningTeam = Role.SPY;
                winnerText = "独行客胜 · 独揽星门";
            } else {
                winningTeam = Role.REBEL;
                winnerText = "叛军胜 · 夺舰改航";
            }
            revealAllRoles();
            log(winnerText);
            return true;
        }
        if (rebels == 0 && spies == 0) {
            gameOver = true;
            phase = Phase.GAME_OVER;
            winningTeam = Role.LORD;
            winnerText = "旗舰胜 · 航道平定";
            revealAllRoles();
            log(winnerText);
            return true;
        }
        return false;
    }

    private void forceFinishDraw() {
        gameOver = true; phase = Phase.GAME_OVER; winningTeam = null;
        winnerText = "能源耗尽 · 和局返航";
        revealAllRoles();
    }

    private void revealAllRoles() {
        for (PlayerState p : players) p.revealedRole = true;
    }

    private void restorePhaseAfterAction(PlayerState actor) {
        if (gameOver || isWaitingHumanResponse() || phase == Phase.DISCARD) return;
        if (!pendingSteps.isEmpty()) { phase = Phase.RESOLVING; return; }
        if (actor.seat != turnSeat) actor = players[turnSeat];
        if (!actor.alive) { finishTurn(); return; }
        phase = actor.isHuman ? Phase.PLAY : Phase.AI_WAIT;
    }

    private void autoDiscardExcess(PlayerState p) {
        int limit = p.handLimit();
        while (p.hand.size() > limit) {
            CardInst worst = CardAi.chooseWorstDiscard(p, p.hand);
            discardCard(p, worst);
            emit(FxEvent.Type.FLY_CARD, p.seat, -1, worst, "弃", 0xFF70655B);
        }
    }

    private void finishTurn() {
        if (checkGameOver()) return;
        PlayerState cur = players[turnSeat];
        if (cur.alive && "baisun".equals(cur.general.id) && cur.hand.size() <= 1 && cur.hp <= 3) {
            drawCards(cur.seat, 1, true);
        }
        int next = (turnSeat + 1) % 4;
        if (players[next].role == Role.LORD) roundCount++;
        beginTurn(next);
    }

    public int difficulty = 1;

    private final class Move {
        float score;
        CardInst card;
        int seat;
        boolean cannon;

        void offer(float value, CardInst c, int target, boolean shot) {
            if (difficulty == 0) value += rng.nextInt(55) - 27;
            if (value <= score) return;
            score = value; card = c; seat = target; cannon = shot;
        }
    }

    private Move chooseMove(PlayerState me) {
        Move best = new Move();
        int shots = 0, shields = 0;
        CardInst wine = null;
        for (CardInst c : me.hand) {
            if (canUseCardAsSha(me, c)) shots++;
            if (canUseCardAsDodge(me, c)) shields++;
            if ("wine".equals(c.def.id)) wine = c;
        }
        int bonus = roundCount >= 11 ? 1 : 0;
        float blast = 0, healing = 0;
        for (PlayerState t : players) {
            if (!t.alive) continue;
            float h = CardAi.hostility(players, me, t);
            int side = t == me || h < -1 ? -1 : h > 0.2f ? 1 : 0;
            if (t.hp < t.maxHp) healing -= side * (t.hp <= 1 ? 64 : 30);
            if (t == me) continue;
            boolean fatal = t.hp <= 1 + bonus;
            if (me.role == Role.SPY && t.role == Role.LORD && h < 0 && fatal) blast -= 300;
            else blast += side * (fatal ? 70 : 28) - (side == 0 ? 12 : 0);
            if (h <= 0.2f) continue;
            float priority = Math.min(45, h * 9);
            if (difficulty >= 2) priority += t.hand.isEmpty() ? 14 : Math.min(10, t.equipCount() * 4);
            boolean pierce = (me.weapon != null && "qingfeng".equals(me.weapon.def.id))
                    || ("tieyue".equals(me.general.id) && me.shaUsed == 0);
            for (CardInst c : me.hand) {
                String id = c.def.id;
                if (canUseCardAsSha(me, c) && canSha(me, t.seat)) {
                    boolean blocked = !pierce && t.armor != null && "renwang".equals(t.armor.def.id) && c.suit.isBlack;
                    if (!blocked) {
                        boolean boost = wine != null && wine != c && !me.drunk && !fatal && (me.hp > 1 || t.hp <= 2 + bonus);
                        int damage = 1 + bonus + (me.drunk || boost ? 1 : 0);
                        float v = 32 + priority + (t.hp <= damage ? 80 : 0);
                        if (!"sha".equals(id)) v -= 12;
                        if ("peach".equals(id) || (canUseCardAsDodge(me, c) && shields == 1)) v -= me.hp <= 2 ? 80 : 36;
                        if (difficulty >= 2 && t.armor != null && !pierce) v -= 14;
                        if (difficulty == 3 && t.hp > damage && shots >= 2 && t.hp <= damage + 1 + bonus
                                && ("chifeng".equals(me.general.id) || me.extraShaLimit > 0 || (me.weapon != null && "crossbow".equals(me.weapon.def.id)))) v += 24;
                        best.offer(v, boost ? wine : c, t.seat, !boost);
                    }
                }
                if (!needsTargetNonSha(id) || !isValidTarget(me, c, t.seat)) continue;
                float v = priority + 25;
                switch (id) {
                    case "fire": v += fatal ? 85 : 10; break;
                    case "duel": v += (fatal ? 59 : 0) + (shots == 0 && !t.hand.isEmpty() ? -68 : 5);
                        if (difficulty == 3) v += Math.min(22, shots * 8 - t.hand.size() * 3); break;
                    case "dismantle": case "snatch":
                        if ("dismantle".equals(id) && !t.judges.isEmpty()) continue;
                        v += t.armor != null && shots > 0 && canSha(me, t.seat) ? 60 : 10;
                        if ("snatch".equals(id)) v += 7;
                        break;
                    case "indulge": v += Math.min(22, t.hand.size() * 5); break;
                    case "swap_hand": v -= me.hand.size() <= 2 ? 36 : 15; break;
                }
                best.offer(v, c, t.seat, false);
            }
        }
        for (CardInst c : me.hand) {
            switch (c.def.id) {
                case "peach": if (me.hp < me.maxHp) best.offer(me.hp <= 1 ? 144 : 57, c, -1, false); break;
                case "draw2": best.offer(78, c, -1, false); break;
                case "scan": best.offer(shots > 1 ? 82 : 46, c, -1, false); break;
                case "garden": if (healing > 0) best.offer(healing, c, -1, false); break;
                case "barbarian": case "arrows": if (blast > 0) best.offer(blast, c, -1, false); break;
            }
            if (c.def.kind == CardKind.EQUIP && ((c.def.sub == SubType.WEAPON && me.weapon == null)
                    || (c.def.sub == SubType.ARMOR && me.armor == null)
                    || (c.def.sub == SubType.HORSE_PLUS && me.horsePlus == null)
                    || (c.def.sub == SubType.HORSE_MINUS && me.horseMinus == null))) {
                best.offer(c.def.sub == SubType.WEAPON && shots > 0 ? 87 : 62, c, -1, false);
            }
        }
        return best;
    }

    private void runAiOneAction(PlayerState me) {
        if (!me.alive) { finishTurn(); return; }
        Move move = chooseMove(me);
        if (move.score < 70 && !me.skillUsed) {
            String gid = me.general.id;
            if ("jiangheng".equals(gid) && !me.hand.isEmpty()) {
                int n = me.hand.size() > 2 ? 2 : Math.min(1, me.hand.size());
                for (int i = 0; i < n; i++) discardCard(me, CardAi.chooseWorstDiscard(me, me.hand));
                int draw = n + (me.hp < me.maxHp ? 1 : 0);
                drawCards(me.seat, draw, true);
                me.skillUsed = true;
                me.speak("重整货舱");
                emit(FxEvent.Type.STAMP_SLAM, me.seat, me.seat, null, "调仓换牌", 0xFFC98C2E);
                log(seatTag(me.seat) + " 【调仓换牌】弃 " + n + " 摸 " + draw + "。");
                return;
            }
            if ("zhouning".equals(gid) && !me.hand.isEmpty() && me.hp < me.maxHp) {
                int ally = findSupportTarget(me);
                if (ally >= 0) {
                    CardInst give = CardAi.chooseWorstDiscard(me, me.hand);
                    me.hand.remove(give);
                    players[ally].hand.add(give);
                    me.hp++;
                    drawCards(me.seat, me.hp <= 3 ? 2 : 1, true);
                    me.skillUsed = true;
                    me.speak("同航共济");
                    emit(FxEvent.Type.FLY_CARD, me.seat, ally, give, "补给", 0xFF3A8A68);
                    emit(FxEvent.Type.HEAL_BLOOM, me.seat, me.seat, null, "+1 耐久", 0xFF3A8A68);
                    log(seatTag(me.seat) + " 【运送补给】予 " + seatTag(ally) + " 并回 1 耐久。");
                    return;
                }
            }
            if ("suwen".equals(gid)) {
                int heal = findHealAlly(me);
                CardInst red = findRedCard(me);
                if (heal >= 0 && red != null) {
                    discardCard(me, red);
                    players[heal].hp++;
                    drawCards(me.seat, 1, true);
                    me.skillUsed = true;
                    me.speak("修复接通");
                    emit(FxEvent.Type.HEAL_BLOOM, me.seat, heal, red, "救护 +1", 0xFF528C56);
                    log(seatTag(me.seat) + " 【紧急救护】修复 " + seatTag(heal) + "。");
                    return;
                }
            }
            if ("xingzhuo".equals(gid) && me.hand.size() >= 2) {
                int tgt = bestEnemy(me, 2);
                CardInst fuel = CardAi.chooseWorstDiscard(me, me.hand);
                if (tgt >= 0 && fuel != null && !"peach".equals(fuel.def.id) && CardAi.hostility(players, me, players[tgt]) > 0.35f) {
                    discardCard(me, fuel);
                    me.skillUsed = true;
                    me.speak("炉芯升温");
                    emit(FxEvent.Type.FIRE_CORONA, me.seat, tgt, fuel, "烈焰灼烧", 0xFFCF6230);
                    log(seatTag(me.seat) + " 【烈焰灼烧】直伤 " + seatTag(tgt) + "。");
                    applyDamage(me.seat, tgt, 1, null);
                    return;
                }
            }
        }
        if (move.card != null) {
            if (move.cannon) { useSha(me, move.seat, move.card); return; }
            if (playCard(me, move.card, move.seat)) return;
        }
        autoDiscardExcess(me);
        finishTurn();
    }

    private int bestEnemy(PlayerState me, int maxDist) {
        int best = -1;
        float bestH = -999f;
        for (PlayerState t : players) {
            if (!t.alive || t.seat == me.seat || distance(me.seat, t.seat) > maxDist) continue;
            float h = CardAi.hostility(players, me, t);
            if (h > bestH) { bestH = h; best = t.seat; }
        }
        return best;
    }

    private int findSupportTarget(PlayerState me) {
        int best = -1;
        float lowestH = 0f;
        for (PlayerState t : players) {
            if (!t.alive || t.seat == me.seat) continue;
            float h = CardAi.hostility(players, me, t);
            if (h < lowestH) { lowestH = h; best = t.seat; }
        }
        return best;
    }

    private int findHealAlly(PlayerState me) {
        if (me.hp < me.maxHp) return me.seat;
        int best = -1;
        float lowestH = 0f;
        for (PlayerState t : players) {
            if (!t.alive || t.hp >= t.maxHp || t.seat == me.seat) continue;
            float h = CardAi.hostility(players, me, t);
            if (h < lowestH) { lowestH = h; best = t.seat; }
        }
        return best;
    }

    private CardInst findRedCard(PlayerState me) {
        for (CardInst c : me.hand) if (!c.suit.isBlack && !"peach".equals(c.def.id)) return c;
        return null;
    }

    public void runHeadlessToEnd() {
        int guard = 0;
        while (!gameOver && guard++ < 4000) step();
    }
}
