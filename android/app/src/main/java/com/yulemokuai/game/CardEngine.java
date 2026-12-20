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
 * 星海四舰 —— 无头确定性 4 人身份策略卡牌引擎（一船长 · 双叛军 · 一独行客）。
 */
public class CardEngine {
    public enum Phase {
        TURN_START, DRAW, PLAY, DISCARD, AI_WAIT, NEED_DODGE, NEED_SHA, NEED_PEACH, GAME_OVER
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
    public int respNeedCount = 0;
    public CardInst respCard = null;
    public String respPrompt = "";
    public Runnable onRespSuccess = null;
    public Runnable onRespFail = null;

    private final Deque<Runnable> pendingSteps = new ArrayDeque<>();
    private final boolean instantHeadless;
    private int safetyTicks = 0;

    public CardEngine(long seed, boolean instantHeadless) {
        this.rng = new Random(seed);
        this.instantHeadless = instantHeadless;
        reset();
    }

    public void reset() {
        drawPile.clear();
        discardPile.clear();
        logs.clear();
        fxQueue.clear();
        pendingSteps.clear();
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
        log("开航！船长为 " + seatTag(lordSeat) + "，星门争夺开始。");
        beginTurn(turnSeat);
    }

    private void clearResponse() {
        respSeat = -1; respSource = -1; respNeedCount = 0; respCard = null;
        respPrompt = ""; onRespSuccess = null; onRespFail = null;
    }

    public String seatTag(int s) {
        PlayerState p = players[s];
        return (p.isHuman ? "你·" : "") + p.general.name;
    }

    public void log(String msg) {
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
        if (dyingSave && "wine".equals(c.def.id) && me.seat == respSeat) return true;
        if (dyingSave && "suwen".equals(me.general.id) && !c.suit.isBlack) return true;
        return false;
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
        if (canUseCardAsSha(me, c) && !"peach".equals(id) && !"dodge".equals(id) && !needsTargetNonSha(id)) {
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
            case "fire": return !t.hand.isEmpty();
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
            emit(FxEvent.Type.SHUFFLE, -1, -1, null, "星仓重洗", 0xFFD99335);
            log("牌库已空，重洗弃牌堆（" + drawPile.size() + " 张）。");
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
                if ("shenmo".equals(me.general.id) && flip.suit.isBlack) {
                    drawCards(seat, 1, true);
                    me.speak("信号已破译。");
                }
                boolean escaped = flip.suit == Suit.HEART;
                emit(FxEvent.Type.STAMP_SLAM, seat, seat, flip, escaped ? "锚定·解除" : "锚定·锁定",
                    escaped ? 0xFF3F8E6F : 0xFFC74636);
                log(seatTag(seat) + " 判定【锚定】翻出 " + flip.suit.glyph + flip.rankLabel() + (escaped ? "，解除锁定" : "，跳过出牌！"));
                if (!escaped) skipPlay = true;
            }
            discardPile.add(j);
        }

        int drawN = 2 + me.extraDrawNext + (roundCount >= 14 ? 1 : 0);
        me.extraDrawNext = 0;
        if ("luyuan".equals(me.general.id)) {
            int stole = 0;
            for (int s = 0; s < 4 && stole < 1; s++) {
                if (s != seat && players[s].alive && players[s].hasAnyCard()
                    && (me.isHuman || CardAi.hostility(players, me, players[s]) > 0.1f)) {
                    stealRandom(me, players[s], false);
                    stole++;
                }
            }
            drawCards(seat, Math.max(1, drawN - stole), true);
            if (stole > 0) {
                me.speak("截下补给。");
                log(seatTag(seat) + " 【劫掠】夺取 1 牌并摸 " + Math.max(1, drawN - stole) + " 牌。");
            }
        } else {
            drawCards(seat, drawN, true);
        }

        if (skipPlay) {
            phase = Phase.DISCARD;
            autoDiscardExcess(me);
            finishTurn();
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
        emit(FxEvent.Type.TETHER_PULL, victim.seat, actor.seat, c, "牵引", 0xFF478C9E);
        CardAi.observeAction(players, actor.seat, victim.seat, -1);
    }

    public boolean step() {
        if (gameOver) return false;
        if (++safetyTicks > 3500) { forceFinishDraw(); return false; }

        if (!pendingSteps.isEmpty() && phase != Phase.NEED_DODGE && phase != Phase.NEED_SHA && phase != Phase.NEED_PEACH) {
            Runnable r = pendingSteps.poll();
            if (r != null) r.run();
            checkGameOver();
            return true;
        }
        if (phase == Phase.AI_WAIT) {
            runAiOneAction(players[turnSeat]);
            checkGameOver();
            return true;
        }
        return false;
    }

    public void humanEndPlay() {
        if (phase != Phase.PLAY || !players[turnSeat].isHuman) return;
        autoDiscardExcess(players[turnSeat]);
        finishTurn();
    }

    public boolean tryHumanSkill(int targetSeat, CardInst handCard) {
        PlayerState me = players[turnSeat];
        if (!me.isHuman || phase != Phase.PLAY || me.skillUsed) return false;
        String gid = me.general.id;
        if ("jiangheng".equals(gid)) {
            int n = Math.min(2, me.hand.size());
            if (n <= 0) return false;
            for (int i = 0; i < n; i++) discardCard(me, CardAi.chooseWorstDiscard(me, me.hand));
            int draw = n >= 2 ? n + 1 : n;
            drawCards(me.seat, draw, true);
            me.skillUsed = true;
            me.speak("重排舱位。");
            emit(FxEvent.Type.STAMP_SLAM, me.seat, me.seat, null, "整备", 0xFFC98A2E);
            log(seatTag(me.seat) + " 【整备】弃 " + n + " 摸 " + draw + "。");
            return true;
        }
        // 舰长技：周宁 补给线（交1牌给他人，受伤则回1血；不额外无限摸牌防拖局）
        if ("zhouning".equals(gid) && handCard != null && targetSeat >= 0 && targetSeat != me.seat && players[targetSeat].alive) {
            me.hand.remove(handCard);
            players[targetSeat].hand.add(handCard);
            emit(FxEvent.Type.FLY_CARD, me.seat, targetSeat, handCard, "补给", 0xFF3F8E6F);
            if (me.hp < me.maxHp) { me.hp++; emit(FxEvent.Type.HEAL_BLOOM, me.seat, me.seat, null, "+1", 0xFF3F8E6F); }
            me.skillUsed = true;
            me.speak("同航共济。");
            CardAi.observeAction(players, me.seat, targetSeat, 1);
            log(seatTag(me.seat) + " 【补给线】予 " + seatTag(targetSeat) + "。");
            return true;
        }
        if ("xingzhuo".equals(gid) && handCard != null && !handCard.suit.isBlack && targetSeat >= 0 && targetSeat != me.seat && players[targetSeat].alive && distance(me.seat, targetSeat) <= 2) {
            discardCard(me, handCard);
            me.skillUsed = true;
            me.speak("热量拉满。");
            emit(FxEvent.Type.FIRE_CORONA, me.seat, targetSeat, handCard, "灼心", 0xFFD96A34);
            log(seatTag(me.seat) + " 【灼心】轰击 " + seatTag(targetSeat) + "！");
            applyDamage(me.seat, targetSeat, 1, null);
            return true;
        }
        if ("suwen".equals(gid) && handCard != null && !handCard.suit.isBlack && targetSeat >= 0 && players[targetSeat].alive) {
            PlayerState t = players[targetSeat];
            if (t.hp >= t.maxHp) return false;
            discardCard(me, handCard);
            t.hp++;
            if (targetSeat != me.seat) drawCards(me.seat, 1, true);
            me.skillUsed = true;
            me.speak("回路已接通。");
            emit(FxEvent.Type.HEAL_BLOOM, me.seat, targetSeat, null, "急救+1", 0xFF5D8F59);
            CardAi.observeAction(players, me.seat, targetSeat, 1);
            log(seatTag(me.seat) + " 【急救】修复 " + seatTag(targetSeat) + (targetSeat != me.seat ? " 并摸 1。" : "。"));
            return true;
        }
        return false;
    }

    public boolean humanPlayCard(CardInst c, int targetSeat) {
        PlayerState me = players[turnSeat];
        if (!me.isHuman || phase != Phase.PLAY || !me.hand.contains(c)) return false;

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
            emit(FxEvent.Type.HEAL_BLOOM, me.seat, me.seat, c, "+1", 0xFF3F8E6F);
            log(seatTag(me.seat) + " 【修复】恢复 1 护体。");
            return true;
        }
        if ("wine".equals(id)) {
            if (me.drunk) return false;
            discardCard(me, c);
            me.drunk = true;
            emit(FxEvent.Type.OVERLOAD_AURA, me.seat, me.seat, c, "超载+1", 0xFFD99335);
            log(seatTag(me.seat) + " 开启【超载】，下发【脉冲】伤 +1！");
            return true;
        }
        if ("sha".equals(id)) {
            if (targetSeat < 0 || !canSha(me, targetSeat)) return false;
            useSha(me, targetSeat, c);
            return true;
        }
        if ("draw2".equals(id)) {
            discardCard(me, c);
            emit(FxEvent.Type.STAMP_SLAM, me.seat, me.seat, c, "补给 +2", 0xFF3E7FA0);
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
            emit(FxEvent.Type.STAMP_SLAM, me.seat, me.seat, c, "星图扫描", 0xFFD19335);
            log(seatTag(me.seat) + " 【星图扫】摸 1 并获额外 1 发脉冲。");
            return true;
        }
        if ("garden".equals(id)) {
            discardCard(me, c);
            emit(FxEvent.Type.HEAL_BLOOM, me.seat, -1, c, "共鸣 +1", 0xFF3F8E6F);
            log(seatTag(me.seat) + " 开启【共鸣】，全舰各回 1 血！");
            for (int k = 0; k < 4; k++) {
                PlayerState t = players[(me.seat + k) % 4];
                if (t.alive && t.hp < t.maxHp) {
                    t.hp++;
                    emit(FxEvent.Type.HEAL_BLOOM, me.seat, t.seat, null, "+1", 0xFF3F8E6F);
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
        if (respSeat < 0 || !players[respSeat].isHuman) return;
        PlayerState me = players[respSeat];
        Phase p = phase;
        if (chosen == null) {
            Runnable fail = onRespFail;
            clearResponse();
            phase = Phase.AI_WAIT;
            if (fail != null) fail.run();
            checkGameOver();
            return;
        }
        // 顺势：白隼出护盾挡击摸 1；且对阵时每回合首张脉冲若无视? 给白隼回合结束手牌<2摸1（稳固闪避流！）
        if (p == Phase.NEED_DODGE && canUseCardAsDodge(me, chosen)) {
            discardCard(me, chosen);
            emit(FxEvent.Type.DODGE_WARP, me.seat, me.seat, chosen, "护盾", 0xFF3E7FA0);
            if ("baisun".equals(me.general.id)) {
                drawCards(me.seat, 1, true);
                log(seatTag(me.seat) + " 【顺势】摸 1 张！");
            }
            respNeedCount--;
            if (respNeedCount <= 0) {
                Runnable ok = onRespSuccess;
                clearResponse();
                phase = Phase.AI_WAIT;
                if (ok != null) ok.run();
            } else respPrompt = "铁岳重炮：再出 1 张【护盾】";
        } else if (p == Phase.NEED_SHA && canUseCardAsSha(me, chosen)) {
            discardCard(me, chosen);
            emit(FxEvent.Type.LASER_BEAM, me.seat, respSource, chosen, "反击", 0xFFC74636);
            respNeedCount--;
            if (respNeedCount <= 0) {
                Runnable ok = onRespSuccess;
                clearResponse();
                phase = Phase.AI_WAIT;
                if (ok != null) ok.run();
            } else respPrompt = "再出 1 张【脉冲】抵消";
        } else if (p == Phase.NEED_PEACH && canUseCardAsPeach(me, chosen, true)) {
            discardCard(me, chosen);
            Runnable ok = onRespSuccess;
            clearResponse();
            phase = Phase.AI_WAIT;
            if (ok != null) ok.run();
        }
        checkGameOver();
    }

    private void equipCard(PlayerState me, CardInst c) {
        me.hand.remove(c);
        CardInst old = null;
        if (c.def.sub == SubType.WEAPON) { old = me.weapon; me.weapon = c; }
        else if (c.def.sub == SubType.ARMOR) { old = me.armor; me.armor = c; }
        else if (c.def.sub == SubType.HORSE_PLUS) { old = me.horsePlus; me.horsePlus = c; }
        else if (c.def.sub == SubType.HORSE_MINUS) { old = me.horseMinus; me.horseMinus = c; }
        if (old != null) discardPile.add(old);
        emit(FxEvent.Type.STAMP_SLAM, me.seat, me.seat, c, "装配·" + c.def.name, 0xFFD19335);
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
        emit(FxEvent.Type.LASER_BEAM, me.seat, targetSeat, card, dmg > 1 ? "超载脉冲!" : "脉冲", 0xFFC74636);
        log(seatTag(me.seat) + " 向 " + seatTag(targetSeat) + " 发射【" + card.def.name + "】" + (dmg > 1 ? "（超载）" : "") + "。");

        boolean ignoreArmor = (me.weapon != null && "qingfeng".equals(me.weapon.def.id))
            || ("tieyue".equals(me.general.id) && me.shaUsed == 1);
        if (!ignoreArmor && target.armor != null && "renwang".equals(target.armor.def.id) && card.suit.isBlack) {
            emit(FxEvent.Type.SHIELD_HEX, targetSeat, targetSeat, target.armor, "偏导抵消", 0xFF3E7FA0);
            log(seatTag(targetSeat) + " 【偏导甲】挡下了黑色【脉冲】！");
            restorePhaseAfterAction(me);
            return;
        }

        int needDodge = "tieyue".equals(me.general.id) ? 2 : 1;
        if (!ignoreArmor && target.armor != null && "bagua".equals(target.armor.def.id)) {
            CardInst j = drawOne();
            if (j != null) {
                discardPile.add(j);
                boolean hit = !j.suit.isBlack;
                if ("shenmo".equals(target.general.id) && j.suit.isBlack) drawCards(targetSeat, 1, true);
                if (hit) {
                    needDodge--;
                    emit(FxEvent.Type.SHIELD_HEX, targetSeat, targetSeat, j, "折射抵消", 0xFF3E7FA0);
                    log(seatTag(targetSeat) + " 【折射阵】判红，抵消 1 护盾！");
                }
            }
        }
        if (needDodge > 0 && target.role == Role.LORD && "linzhou".equals(target.general.id)) {
            for (PlayerState ps : players) {
                if (ps.alive && ps.role == Role.LOYAL && ps.seat != targetSeat) {
                    CardInst ld = findCardForDodge(ps);
                    if (ld != null) {
                        discardCard(ps, ld);
                        needDodge--;
                        emit(FxEvent.Type.SHIELD_HEX, ps.seat, targetSeat, ld, "护航", 0xFFD99335);
                        break;
                    }
                }
            }
        }
        if (needDodge <= 0) {
            if (me.role == Role.LORD && "zhouning".equals(me.general.id) && me.shaUsed == 1) drawCards(me.seat, 1, true);
            restorePhaseAfterAction(me);
            return;
        }

        askForDodge(target, me.seat, needDodge, card,
            () -> {
                if (me.role == Role.LORD && "zhouning".equals(me.general.id) && me.shaUsed == 1) {
                    drawCards(me.seat, 1, true);
                    log("【齐心】生效，船长摸 1 张。");
                }
                restorePhaseAfterAction(me);
            },
            () -> {
                if (me.weapon != null && "iceblade".equals(me.weapon.def.id) && !me.isHuman && target.allDiscardable().size() >= 2) {
                    for (int i = 0; i < 2 && target.hasAnyCard(); i++) {
                        List<CardInst> all = target.allDiscardable();
                        discardCard(target, all.get(rng.nextInt(all.size())));
                    }
                    emit(FxEvent.Type.STAMP_SLAM, me.seat, targetSeat, null, "震荡弃2", 0xFF3E7FA0);
                    log(seatTag(me.seat) + " 【震荡刃】改弃 " + seatTag(targetSeat) + " 两张牌。");
                } else {
                    if ("chifeng".equals(me.general.id)) {
                        drawCards(me.seat, 1, true);
                        log(seatTag(me.seat) + " 【追射】命中摸 1 张！");
                    }
                    if ("tieyue".equals(me.general.id) && me.shaUsed == 1 && me.hand.size() <= 2) {
                        drawCards(me.seat, 1, true);
                        log(seatTag(me.seat) + " 【重炮】破防摸 1 张！");
                    }
                    applyDamage(me.seat, targetSeat, dmg, card);
                }
                restorePhaseAfterAction(me);
            });
    }

    private void useSingleTrick(PlayerState me, int targetSeat, CardInst card) {
        PlayerState target = players[targetSeat];
        discardCard(me, card);
        String id = card.def.id;

        if ("dismantle".equals(id)) {
            CardAi.observeAction(players, me.seat, targetSeat, -1);
            if (checkAiNullifyNegative(target, card)) { restorePhaseAfterAction(me); return; }
            if (!target.judges.isEmpty()) {
                discardPile.add(target.judges.remove(0));
                emit(FxEvent.Type.TETHER_PULL, targetSeat, -1, card, "拆锁", 0xFF5A6B82);
                log(seatTag(me.seat) + " 拆除了 " + seatTag(targetSeat) + " 的锚定。");
            } else if (target.hasAnyCard()) {
                List<CardInst> all = target.allDiscardable();
                CardInst rm = all.get(rng.nextInt(all.size()));
                discardCard(target, rm);
                emit(FxEvent.Type.TETHER_PULL, targetSeat, -1, rm, "拆解", 0xFF5A6B82);
                log(seatTag(me.seat) + " 【拆解】弃置 " + seatTag(targetSeat) + " 的【" + rm.def.name + "】。");
            }
            restorePhaseAfterAction(me);
        } else if ("snatch".equals(id)) {
            CardAi.observeAction(players, me.seat, targetSeat, -1);
            if (checkAiNullifyNegative(target, card)) { restorePhaseAfterAction(me); return; }
            stealRandom(me, target, false);
            log(seatTag(me.seat) + " 【牵引】夺走 " + seatTag(targetSeat) + " 1 张牌。");
            restorePhaseAfterAction(me);
        } else if ("indulge".equals(id)) {
            CardAi.observeAction(players, me.seat, targetSeat, -1);
            if (checkAiNullifyNegative(target, card)) { restorePhaseAfterAction(me); return; }
            target.judges.add(card);
            emit(FxEvent.Type.STAMP_SLAM, me.seat, targetSeat, card, "锚定锁定", 0xFF9C7B32);
            log(seatTag(me.seat) + " 用【锚定】锁住 " + seatTag(targetSeat) + "。");
            restorePhaseAfterAction(me);
        } else if ("swap_hand".equals(id)) {
            CardAi.observeAction(players, me.seat, targetSeat, -1);
            if (checkAiNullifyNegative(target, card)) { restorePhaseAfterAction(me); return; }
            if (!me.hand.isEmpty() && !target.hand.isEmpty()) {
                CardInst a = me.hand.remove(rng.nextInt(me.hand.size()));
                CardInst b = target.hand.remove(rng.nextInt(target.hand.size()));
                me.hand.add(b);
                target.hand.add(a);
                emit(FxEvent.Type.SWAP_PORTAL, me.seat, targetSeat, card, "相位互换", 0xFF55798A);
                log(seatTag(me.seat) + " 与 " + seatTag(targetSeat) + " 随机互换 1 张手牌！");
            }
            restorePhaseAfterAction(me);
        } else if ("duel".equals(id)) {
            CardAi.observeAction(players, me.seat, targetSeat, -1);
            if (checkAiNullifyNegative(target, card)) { restorePhaseAfterAction(me); return; }
            emit(FxEvent.Type.DUEL_CLASH, me.seat, targetSeat, card, "对轰!", 0xFFC74636);
            log(seatTag(me.seat) + " 向 " + seatTag(targetSeat) + " 发起【对轰】！");
            int need = "tieyue".equals(me.general.id) ? 2 : 1;
            askForSha(target, me.seat, need, card,
                () -> {
                    CardInst back = findCardForSha(me);
                    if (back != null) {
                        discardCard(me, back);
                        emit(FxEvent.Type.LASER_BEAM, me.seat, targetSeat, back, "再击!", 0xFFC74636);
                        applyDamage(me.seat, targetSeat, 1, card);
                    } else applyDamage(targetSeat, me.seat, 1, card);
                    restorePhaseAfterAction(me);
                },
                () -> { applyDamage(me.seat, targetSeat, 1, card); restorePhaseAfterAction(me); });
        } else if ("fire".equals(id)) {
            CardAi.observeAction(players, me.seat, targetSeat, -1);
            if (checkAiNullifyNegative(target, card)) { restorePhaseAfterAction(me); return; }
            if (!target.hand.isEmpty()) {
                CardInst show = target.hand.get(rng.nextInt(target.hand.size()));
                CardInst match = null;
                for (CardInst hc : me.hand) if (hc.suit == show.suit) { match = hc; break; }
                if (match != null) {
                    discardCard(me, match);
                    emit(FxEvent.Type.FIRE_CORONA, me.seat, targetSeat, match, "日冕命中!", 0xFFD96A34);
                    log(seatTag(me.seat) + " 【日冕弹】同色命中，造 1 伤！");
                    applyDamage(me.seat, targetSeat, 1, card);
                } else {
                    emit(FxEvent.Type.STAMP_SLAM, me.seat, targetSeat, show, "未匹配", 0xFF5D6B7E);
                    log(seatTag(me.seat) + " 【日冕弹】未中（亮出 " + show.suit.glyph + "）。");
                }
            }
            restorePhaseAfterAction(me);
        }
    }

    private void useAoe(PlayerState me, CardInst card) {
        boolean isArrows = "arrows".equals(card.def.id);
        discardCard(me, card);
        emit(isArrows ? FxEvent.Type.METEOR_RAIN : FxEvent.Type.GRAVITY_WAVE, me.seat, -1, card,
            isArrows ? "流星雨!" : "引力震!", isArrows ? 0xFFD96A34 : 0xFFC74636);
        log(seatTag(me.seat) + " 触发【" + card.def.name + "】！");
        for (int k = 1; k < 4; k++) {
            final int tSeat = (me.seat + k) % 4;
            pendingSteps.add(() -> {
                if (gameOver || !players[tSeat].alive) return;
                PlayerState t = players[tSeat];
                if (checkAiNullifyNegative(t, card)) return;
                if (isArrows) askForDodge(t, me.seat, 1, card, () -> {}, () -> applyDamage(me.seat, tSeat, 1, card));
                else askForSha(t, me.seat, 1, card, () -> {}, () -> applyDamage(me.seat, tSeat, 1, card));
            });
        }
        pendingSteps.add(() -> restorePhaseAfterAction(me));
        if (instantHeadless) {
            while (!pendingSteps.isEmpty() && !gameOver) pendingSteps.poll().run();
        }
    }

    private void askForDodge(PlayerState target, int src, int count, CardInst card, Runnable ok, Runnable fail) {
        if (target.isHuman && findCardForDodge(target) != null) {
            phase = Phase.NEED_DODGE; respSeat = target.seat; respSource = src; respNeedCount = count; respCard = card;
            respPrompt = count > 1 ? "铁岳重炮：请出 " + count + " 张【护盾】" : "请打出【护盾】抵消";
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
            emit(FxEvent.Type.DODGE_WARP, target.seat, target.seat, used.get(0), "护盾", 0xFF3E7FA0);
            if ("baisun".equals(target.general.id)) {
                drawCards(target.seat, 1, true);
                log(seatTag(target.seat) + " 【顺势】挡击摸 1 张！");
            } else {
                log(seatTag(target.seat) + " 开启【护盾】闪避。");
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
            respPrompt = count > 1 ? "请出 " + count + " 张【脉冲】抵消" : "请打出【脉冲】响应";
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
            emit(FxEvent.Type.LASER_BEAM, target.seat, src, used.get(0), "反击", 0xFFC74636);
            log(seatTag(target.seat) + " 打出【脉冲】响应。");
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
            if (nu != null && CardAi.shouldNullifyNegative(players, ps, target)) {
                discardCard(ps, nu);
                emit(FxEvent.Type.SHIELD_HEX, ps.seat, target.seat, nu, "干扰截断!", 0xFF3E7FA0);
                log(seatTag(ps.seat) + " 打出【干扰】截断【" + trick.def.name + "】！");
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
            if (nu != null && CardAi.shouldNullifyPositive(players, ps, actor)) {
                discardCard(ps, nu);
                emit(FxEvent.Type.SHIELD_HEX, ps.seat, actor.seat, nu, "干扰截断!", 0xFF3E7FA0);
                log(seatTag(ps.seat) + " 打出【干扰】打断【" + trick.def.name + "】！");
                CardAi.observeAction(players, ps.seat, actor.seat, -1);
                return true;
            }
        }
        return false;
    }

    public void applyDamage(int srcSeat, int targetSeat, int dmg, CardInst cause) {
        PlayerState target = players[targetSeat];
        if (!target.alive) return;
        target.hp -= dmg;
        target.speak(target.general.quoteHurt);
        emit(FxEvent.Type.HURT_FLASH, srcSeat, targetSeat, cause, "-" + dmg, 0xFFC74636);
        log(seatTag(targetSeat) + " 受到 " + dmg + " 伤（余 " + Math.max(0, target.hp) + "）。");

        if (target.hp > 0) {
            if ("linzhou".equals(target.general.id)) {
                int drawCnt = target.role == Role.LORD ? 2 : 1;
                drawCards(targetSeat, drawCnt, true);
                log(seatTag(targetSeat) + " 【星仓】摸 " + drawCnt + " 张。");
            } else if ("shenmo".equals(target.general.id) && srcSeat >= 0 && players[srcSeat].alive && players[srcSeat].hasAnyCard()) {
                stealRandom(target, players[srcSeat], false);
                log(seatTag(targetSeat) + " 【截获】夺取 " + seatTag(srcSeat) + " 1 张牌。");
            }
        }

        while (target.hp <= 0 && target.alive) {
            boolean saved = tryAutoSave(target);
            if (!saved) {
                PlayerState human = players[0];
                if (human.isHuman && human.alive && canHumanPeachAny(human, human.seat == targetSeat) && phase != Phase.NEED_PEACH) {
                    phase = Phase.NEED_PEACH;
                    respSeat = human.seat;
                    respSource = srcSeat;
                    respPrompt = seatTag(targetSeat) + " 濒毁，是否出【修复】相救？";
                    onRespSuccess = () -> {
                        target.hp++;
                        emit(FxEvent.Type.HEAL_BLOOM, human.seat, targetSeat, null, "救回!", 0xFF3F8E6F);
                        CardAi.observeAction(players, human.seat, targetSeat, 2);
                        log(seatTag(human.seat) + " 出【修复】救下 " + seatTag(targetSeat) + "！");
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
                    emit(FxEvent.Type.HEAL_BLOOM, dying.seat, dying.seat, c, "紧急修复+1", 0xFF3F8E6F);
                    log(seatTag(dying.seat) + " 用【" + c.def.name + "】自救！");
                    return true;
                }
            }
        }
        for (int k = 0; k < 4; k++) {
            PlayerState ps = players[(dying.seat + k) % 4];
            if (!ps.alive || ps.isHuman || ps.seat == dying.seat) continue;
            if (!CardAi.shouldSaveWithPeach(players, ps, dying)) continue;
            for (CardInst c : new ArrayList<>(ps.hand)) {
                if ("peach".equals(c.def.id) || ("suwen".equals(ps.general.id) && !c.suit.isBlack)) {
                    discardCard(ps, c);
                    dying.hp++;
                    emit(FxEvent.Type.HEAL_BLOOM, ps.seat, dying.seat, c, "救回!", 0xFF3F8E6F);
                    CardAi.observeAction(players, ps.seat, dying.seat, 2);
                    log(seatTag(ps.seat) + " 救下 " + seatTag(dying.seat) + "！");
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
        emit(FxEvent.Type.DEATH_STAMP, killerSeat, victimSeat, null, "坠毁·" + v.role.label, 0xFFC74636);
        log(seatTag(victimSeat) + " 坠毁，身份【" + v.role.label + "】！");
        for (CardInst c : new ArrayList<>(v.allDiscardable())) discardCard(v, c);
        while (!v.judges.isEmpty()) discardPile.add(v.judges.remove(0));

        if (checkGameOver()) return;

        if (killerSeat >= 0 && players[killerSeat].alive) {
            PlayerState k = players[killerSeat];
            if (v.role == Role.REBEL) {
                drawCards(killerSeat, 3, true);
                log(seatTag(killerSeat) + " 击破叛军，补给 3 张！");
            } else if (v.role == Role.LOYAL && k.role == Role.LORD) {
                for (CardInst c : new ArrayList<>(k.allDiscardable())) discardCard(k, c);
                log("船长误击护卫，弃光全部手牌与舰装！");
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
            winnerText = "船长胜 · 航道平定";
            revealAllRoles();
            log(winnerText);
            return true;
        }
        return false;
    }

    private void forceFinishDraw() {
        gameOver = true; phase = Phase.GAME_OVER; winningTeam = Role.LORD;
        winnerText = "能源耗尽 · 和局返航";
        revealAllRoles();
    }

    private void revealAllRoles() {
        for (PlayerState p : players) p.revealedRole = true;
    }

    private void restorePhaseAfterAction(PlayerState actor) {
        if (gameOver) return;
        if (!actor.alive) { finishTurn(); return; }
        if (phase != Phase.NEED_DODGE && phase != Phase.NEED_SHA && phase != Phase.NEED_PEACH) {
            phase = actor.isHuman ? Phase.PLAY : Phase.AI_WAIT;
        }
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
        if (cur.alive && "baisun".equals(cur.general.id) && cur.hand.size() <= 1) {
            drawCards(cur.seat, 1, true);
        }
        int next = (turnSeat + 1) % 4;
        if (next == 0) roundCount++;
        beginTurn(next);
    }

    private void runAiOneAction(PlayerState me) {
        if (!me.alive) { finishTurn(); return; }

        if (me.hp < me.maxHp) {
            for (CardInst c : new ArrayList<>(me.hand)) {
                if ("peach".equals(c.def.id)) {
                    discardCard(me, c);
                    me.hp++;
                    emit(FxEvent.Type.HEAL_BLOOM, me.seat, me.seat, c, "+1", 0xFF3F8E6F);
                    log(seatTag(me.seat) + " 用【修复】回 1 血。");
                    return;
                }
            }
        }
        if (!me.skillUsed) {
            String gid = me.general.id;
            if ("jiangheng".equals(gid) && me.hand.size() >= 2) {
                int n = Math.min(2, me.hand.size());
                int remain = me.hand.size() - n;
                for (int i = 0; i < n; i++) discardCard(me, CardAi.chooseWorstDiscard(me, me.hand));
                int draw = (n >= 2 && remain <= 1) ? n + 1 : n;
                drawCards(me.seat, draw, true);
                me.skillUsed = true;
                me.speak("重排舱位。");
                emit(FxEvent.Type.STAMP_SLAM, me.seat, me.seat, null, "整备", 0xFFC98A2E);
                log(seatTag(me.seat) + " 【整备】弃 " + n + " 摸 " + draw + "。");
                return;
            }
            if ("zhouning".equals(gid) && me.hand.size() >= 2 && me.hp < me.maxHp) {
                int ally = findSupportTarget(me);
                if (ally >= 0) {
                    CardInst give = CardAi.chooseWorstDiscard(me, me.hand);
                    me.hand.remove(give);
                    players[ally].hand.add(give);
                    me.hp++;
                    if (me.hand.size() <= 2) drawCards(me.seat, 1, true);
                    me.skillUsed = true;
                    me.speak("同航共济。");
                    emit(FxEvent.Type.FLY_CARD, me.seat, ally, give, "补给", 0xFF3F8E6F);
                    log(seatTag(me.seat) + " 【补给线】予 " + seatTag(ally) + " 并回 1 血。");
                    return;
                }
            }
            if ("suwen".equals(gid)) {
                int heal = findHealAlly(me);
                CardInst red = findRedCard(me);
                if (heal >= 0 && red != null) {
                    discardCard(me, red);
                    players[heal].hp++;
                    if (heal != me.seat || me.hand.size() <= 2) drawCards(me.seat, 1, true);
                    me.skillUsed = true;
                    me.speak("回路已接通。");
                    emit(FxEvent.Type.HEAL_BLOOM, me.seat, heal, red, "急救+1", 0xFF5D8F59);
                    log(seatTag(me.seat) + " 【急救】修复 " + seatTag(heal) + "。");
                    return;
                }
            }
            if ("xingzhuo".equals(gid)) {
                int tgt = bestEnemy(me, 2);
                CardInst red = findRedCard(me);
                if (tgt >= 0 && red != null && CardAi.hostility(players, me, players[tgt]) > 0.5f) {
                    discardCard(me, red);
                    me.skillUsed = true;
                    me.speak("热量拉满。");
                    emit(FxEvent.Type.FIRE_CORONA, me.seat, tgt, red, "灼心", 0xFFD96A34);
                    log(seatTag(me.seat) + " 【灼心】直伤 " + seatTag(tgt) + "！");
                    applyDamage(me.seat, tgt, 1, null);
                    return;
                }
            }
        }
        for (CardInst c : new ArrayList<>(me.hand)) {
            if (c.def.kind == CardKind.EQUIP) {
                if ((c.def.sub == SubType.WEAPON && me.weapon == null)
                    || (c.def.sub == SubType.ARMOR && me.armor == null)
                    || (c.def.sub == SubType.HORSE_PLUS && me.horsePlus == null)
                    || (c.def.sub == SubType.HORSE_MINUS && me.horseMinus == null)) {
                    equipCard(me, c);
                    return;
                }
            }
        }
        for (CardInst c : new ArrayList<>(me.hand)) {
            if ("draw2".equals(c.def.id)) {
                discardCard(me, c);
                emit(FxEvent.Type.STAMP_SLAM, me.seat, me.seat, c, "补给 +2", 0xFF3E7FA0);
                if (!checkAiNullifyPositive(me, c)) {
                    drawCards(me.seat, 2, true);
                    log(seatTag(me.seat) + " 【补给】摸 2 张。");
                }
                return;
            }
            if ("scan".equals(c.def.id)) {
                discardCard(me, c);
                me.extraShaLimit++;
                drawCards(me.seat, 1, true);
                emit(FxEvent.Type.STAMP_SLAM, me.seat, me.seat, c, "星图扫", 0xFFD19335);
                log(seatTag(me.seat) + " 【星图扫】摸 1 并增 1 发脉冲。");
                return;
            }
            if ("garden".equals(c.def.id) && me.hp < me.maxHp) {
                discardCard(me, c);
                emit(FxEvent.Type.HEAL_BLOOM, me.seat, -1, c, "共鸣 +1", 0xFF3F8E6F);
                log(seatTag(me.seat) + " 开启【共鸣】。");
                for (PlayerState t : players) if (t.alive && t.hp < t.maxHp) t.hp++;
                return;
            }
        }
        int bestTarget = bestEnemy(me, 99);
        if (bestTarget >= 0 && CardAi.hostility(players, me, players[bestTarget]) > 0.3f) {
            for (CardInst c : new ArrayList<>(me.hand)) {
                String id = c.def.id;
                if (("snatch".equals(id) || "dismantle".equals(id) || "indulge".equals(id) || "duel".equals(id) || "fire".equals(id) || "swap_hand".equals(id))
                    && isValidTarget(me, c, bestTarget)) {
                    useSingleTrick(me, bestTarget, c);
                    return;
                }
                if (("barbarian".equals(id) || "arrows".equals(id)) && me.hand.size() >= 2) {
                    useAoe(me, c);
                    return;
                }
            }
        }
        int shaTarget = bestEnemyInRange(me);
        if (shaTarget >= 0 && CardAi.hostility(players, me, players[shaTarget]) > 0.2f) {
            if (!me.drunk) {
                for (CardInst c : new ArrayList<>(me.hand)) {
                    if ("wine".equals(c.def.id) && findCardForSha(me) != null) {
                        discardCard(me, c);
                        me.drunk = true;
                        emit(FxEvent.Type.OVERLOAD_AURA, me.seat, me.seat, c, "超载+1", 0xFFD99335);
                        log(seatTag(me.seat) + " 开启【超载】！");
                        return;
                    }
                }
            }
            for (CardInst c : new ArrayList<>(me.hand)) {
                if ("sha".equals(c.def.id) && canSha(me, shaTarget)) {
                    useSha(me, shaTarget, c);
                    return;
                }
            }
            if ("chifeng".equals(me.general.id)) {
                for (CardInst c : new ArrayList<>(me.hand)) {
                    if (!c.suit.isBlack && !"peach".equals(c.def.id) && !"dodge".equals(c.def.id) && canSha(me, shaTarget)) {
                        useSha(me, shaTarget, c);
                        return;
                    }
                }
            }
            if ("baisun".equals(me.general.id)) {
                int dc = 0;
                for (CardInst c : me.hand) if ("dodge".equals(c.def.id)) dc++;
                if (dc >= 2) {
                    for (CardInst c : new ArrayList<>(me.hand)) {
                        if ("dodge".equals(c.def.id) && canSha(me, shaTarget)) {
                            useSha(me, shaTarget, c);
                            return;
                        }
                    }
                }
            }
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

    private int bestEnemyInRange(PlayerState me) {
        int best = -1;
        float bestH = -999f;
        for (PlayerState t : players) {
            if (!t.alive || t.seat == me.seat || !canSha(me, t.seat)) continue;
            float h = CardAi.hostility(players, me, t);
            if (h > bestH) { bestH = h; best = t.seat; }
        }
        return best;
    }

    private int findSupportTarget(PlayerState me) {
        int best = -1;
        float lowestH = 999f;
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
