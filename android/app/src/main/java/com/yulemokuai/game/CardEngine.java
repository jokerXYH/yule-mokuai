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
 * 烽火四局 —— 无头确定性 4 人身份局规则引擎。
 * 可同时驱动原生 Android 画面与命令行 2000 局平衡压测。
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

    // 交互响应上下文（供人类玩家响应【杀/万箭/南蛮/决斗/濒死】）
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
        // 发初始 4 张牌
        for (int i = 0; i < 4; i++) drawCards(i, 4, false);

        turnSeat = lordSeat;
        log("开局！主公为 " + seatTag(lordSeat) + "，各位各凭手段。");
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
        if (logs.size() > 26) logs.remove(0);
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
        int limit = (me.weapon != null && "crossbow".equals(me.weapon.def.id)) ? 99
            : ("guanyu".equals(me.general.id) ? 2 : 1);
        if (me.shaUsed >= limit) return false;
        return distance(me.seat, targetSeat) <= me.attackRange();
    }

    public boolean canUseCardAsSha(PlayerState me, CardInst c) {
        if ("sha".equals(c.def.id)) return true;
        if ("guanyu".equals(me.general.id) && !c.suit.isBlack) return true;
        if ("zhaoyun".equals(me.general.id) && "dodge".equals(c.def.id)) return true;
        return false;
    }

    public boolean canUseCardAsDodge(PlayerState me, CardInst c) {
        if ("dodge".equals(c.def.id)) return true;
        if ("zhaoyun".equals(me.general.id) && "sha".equals(c.def.id)) return true;
        return false;
    }

    public boolean canUseCardAsPeach(PlayerState me, CardInst c, boolean dyingSave) {
        if ("peach".equals(c.def.id)) return true;
        if (dyingSave && "wine".equals(c.def.id) && me.seat == respSeat) return true;
        if (dyingSave && "huatuo".equals(me.general.id) && !c.suit.isBlack) return true;
        return false;
    }

    public boolean needsTarget(CardInst c) {
        String id = c.def.id;
        if ("sha".equals(id) || "dismantle".equals(id) || "snatch".equals(id)
            || "duel".equals(id) || "indulge".equals(id) || "fire".equals(id)) return true;
        PlayerState cur = players[turnSeat];
        if (cur != null && cur.isHuman && !"peach".equals(id) && !"wine".equals(id)
            && !"draw2".equals(id) && !"garden".equals(id) && !"barbarian".equals(id)
            && !"arrows".equals(id) && !"nullify".equals(id) && c.def.kind != CardKind.EQUIP) {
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
            default: return false;
        }
    }

    private boolean needsTargetNonSha(String id) {
        return "dismantle".equals(id) || "snatch".equals(id) || "duel".equals(id)
            || "indulge".equals(id) || "fire".equals(id);
    }

    private CardInst drawOne() {
        if (drawPile.isEmpty()) {
            if (discardPile.isEmpty()) return null;
            drawPile.addAll(discardPile);
            discardPile.clear();
            Collections.shuffle(drawPile, rng);
            emit(FxEvent.Type.SHUFFLE, -1, -1, null, "洗牌重整", UiUtil.OCHRE);
            log("牌堆已空，重洗弃牌堆（" + drawPile.size() + " 张）。");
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
            if (withFx) emit(FxEvent.Type.FLY_CARD, -1, seat, c, "", UiUtil.PAPER_CARD);
        }
    }

    private void discardCard(PlayerState p, CardInst c) {
        if (c == null) return;
        p.hand.remove(c);
        p.removeEquip(c);
        discardPile.add(c);
    }

    /** 开始某座次新回合 */
    public void beginTurn(int seat) {
        if (checkGameOver()) return;
        while (!players[seat].alive) {
            seat = (seat + 1) % 4;
            if (++safetyTicks > 3000) { forceFinishDraw(); return; }
        }
        turnSeat = seat;
        PlayerState me = players[seat];
        me.shaUsed = 0;
        me.drunk = false;
        me.skillUsed = false;

        // 判定阶段（乐不思蜀）
        boolean skipPlay = false;
        while (!me.judges.isEmpty()) {
            CardInst j = me.judges.remove(0);
            CardInst flip = drawOne();
            if (flip != null) {
                discardPile.add(flip);
                if ("simayi".equals(me.general.id) && flip.suit.isBlack) {
                    drawCards(seat, 1, true);
                    me.speak("黑判正合我意。");
                }
                boolean escaped = flip.suit == Suit.HEART;
                emit(FxEvent.Type.STAMP_SLAM, seat, seat, flip, escaped ? "乐·无事" : "乐·中招",
                    escaped ? UiUtil.BAMBOO : UiUtil.CINNABAR);
                log(seatTag(seat) + " 判定【乐不思蜀】翻出 " + flip.suit.glyph + flip.rankLabel() + (escaped ? "，照常出牌" : "，跳过出牌！"));
                if (!escaped) skipPlay = true;
            }
            discardPile.add(j);
        }

        // 摸牌阶段
        int drawN = "zhouyu".equals(me.general.id) ? 3 : 2;
        if ("zhangliao".equals(me.general.id)) {
            int stole = 0;
            for (int s = 0; s < 4 && stole < 2; s++) {
                if (s != seat && players[s].alive && !players[s].hand.isEmpty()
                    && (me.isHuman || CardAi.hostility(players, me, players[s]) > 0.2f)) {
                    stealRandom(me, players[s], true);
                    stole++;
                }
            }
            drawCards(seat, Math.max(1, drawN - stole), true);
            if (stole > 0) {
                me.speak("破阵先夺其锋。");
                log(seatTag(seat) + " 【袭营】夺取 " + stole + " 人手牌！");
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
        emit(FxEvent.Type.FLY_CARD, victim.seat, actor.seat, c, "夺", UiUtil.OCHRE);
        CardAi.observeAction(players, actor.seat, victim.seat, -1);
    }

    /** 玩家/AI 自动推进一次（供渲染层按节拍调用） */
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

    /** 人类结束出牌阶段 */
    public void humanEndPlay() {
        if (phase != Phase.PLAY || !players[turnSeat].isHuman) return;
        autoDiscardExcess(players[turnSeat]);
        finishTurn();
    }

    /** 人类触发主动技能（刘备分甘、孙权理牌、周瑜攻心、华佗青囊） */
    public boolean tryHumanSkill(int targetSeat, CardInst handCard) {
        PlayerState me = players[turnSeat];
        if (!me.isHuman || phase != Phase.PLAY || me.skillUsed) return false;
        String gid = me.general.id;
        if ("sunquan".equals(gid)) {
            int n = Math.min(2, me.hand.size());
            if (n <= 0) return false;
            for (int i = 0; i < n; i++) discardCard(me, CardAi.chooseWorstDiscard(me, me.hand));
            drawCards(me.seat, n + 1, true);
            me.skillUsed = true;
            me.speak("重理一番手牌。");
            emit(FxEvent.Type.STAMP_SLAM, me.seat, me.seat, null, "理牌", UiUtil.OCHRE);
            log(seatTag(me.seat) + " 发动【理牌】，弃 " + n + " 摸 " + (n + 1) + "。");
            return true;
        }
        if ("liubei".equals(gid) && handCard != null && targetSeat >= 0 && targetSeat != me.seat && players[targetSeat].alive) {
            me.hand.remove(handCard);
            players[targetSeat].hand.add(handCard);
            emit(FxEvent.Type.FLY_CARD, me.seat, targetSeat, handCard, "赠", UiUtil.BAMBOO);
            if (me.hp < me.maxHp) { me.hp++; emit(FxEvent.Type.HEAL_BLOOM, me.seat, me.seat, null, "+1", UiUtil.BAMBOO); }
            me.skillUsed = true;
            me.speak("同舟共济。");
            CardAi.observeAction(players, me.seat, targetSeat, 1);
            log(seatTag(me.seat) + " 发动【分甘】予 " + seatTag(targetSeat) + "。");
            return true;
        }
        if ("zhouyu".equals(gid) && handCard != null && !handCard.suit.isBlack && targetSeat >= 0 && targetSeat != me.seat && players[targetSeat].alive && distance(me.seat, targetSeat) <= 2) {
            discardCard(me, handCard);
            me.skillUsed = true;
            me.speak("火候恰到好处。");
            emit(FxEvent.Type.STAMP_SLAM, me.seat, targetSeat, handCard, "攻心", UiUtil.CINNABAR);
            log(seatTag(me.seat) + " 发动【攻心】灼伤 " + seatTag(targetSeat) + "！");
            applyDamage(me.seat, targetSeat, 1, null);
            return true;
        }
        if ("huatuo".equals(gid) && handCard != null && !handCard.suit.isBlack && targetSeat >= 0 && players[targetSeat].alive) {
            PlayerState t = players[targetSeat];
            if (t.hp >= t.maxHp) return false;
            discardCard(me, handCard);
            t.hp++;
            me.skillUsed = true;
            me.speak("气脉已稳。");
            emit(FxEvent.Type.HEAL_BLOOM, me.seat, targetSeat, null, "青囊+1", UiUtil.BAMBOO);
            CardAi.observeAction(players, me.seat, targetSeat, 1);
            log(seatTag(me.seat) + " 发动【青囊】，" + seatTag(targetSeat) + " 回复 1 体力。");
            return true;
        }
        return false;
    }

    /** 人类打出一张手牌 */
    public boolean humanPlayCard(CardInst c, int targetSeat) {
        PlayerState me = players[turnSeat];
        if (!me.isHuman || phase != Phase.PLAY || !me.hand.contains(c)) return false;

        // 装备
        if (c.def.kind == CardKind.EQUIP) {
            equipCard(me, c);
            return true;
        }
        // 关羽红牌 / 赵云闪当杀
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
            emit(FxEvent.Type.HEAL_BLOOM, me.seat, me.seat, c, "+1", UiUtil.BAMBOO);
            log(seatTag(me.seat) + " 使用【桃】回复 1 点体力。");
            return true;
        }
        if ("wine".equals(id)) {
            if (me.drunk) return false;
            discardCard(me, c);
            me.drunk = true;
            emit(FxEvent.Type.STAMP_SLAM, me.seat, me.seat, c, "醉饮", 0xFF7B4B85);
            log(seatTag(me.seat) + " 饮【酒】，下一张【杀】伤害 +1！");
            return true;
        }
        if ("sha".equals(id)) {
            if (targetSeat < 0 || !canSha(me, targetSeat)) return false;
            useSha(me, targetSeat, c);
            return true;
        }
        if ("draw2".equals(id)) {
            discardCard(me, c);
            emit(FxEvent.Type.FLY_CARD, me.seat, me.seat, c, "无中", UiUtil.INDIGO);
            if (!checkAiNullifyPositive(me, c)) {
                drawCards(me.seat, 2, true);
                log(seatTag(me.seat) + " 使用【无中生有】，摸 2 张牌。");
            }
            return true;
        }
        if ("garden".equals(id)) {
            discardCard(me, c);
            emit(FxEvent.Type.HEAL_BLOOM, me.seat, -1, c, "桃园", UiUtil.BAMBOO);
            log(seatTag(me.seat) + " 开启【桃园结义】！");
            for (int k = 0; k < 4; k++) {
                PlayerState t = players[(me.seat + k) % 4];
                if (t.alive && t.hp < t.maxHp) {
                    t.hp++;
                    emit(FxEvent.Type.HEAL_BLOOM, me.seat, t.seat, null, "+1", UiUtil.BAMBOO);
                }
            }
            return true;
        }
        if ("barbarian".equals(id) || "arrows".equals(id)) {
            useAoe(me, c);
            return true;
        }
        if (needsTarget(c)) {
            if (!isValidTarget(me, c, targetSeat)) return false;
            useSingleTrick(me, targetSeat, c);
            return true;
        }
        return false;
    }

    /** 人类提交响应（出牌或放弃） */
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
        if (p == Phase.NEED_DODGE && canUseCardAsDodge(me, chosen)) {
            discardCard(me, chosen);
            emit(FxEvent.Type.DODGE_BLUR, me.seat, me.seat, chosen, "闪", UiUtil.INDIGO);
            respNeedCount--;
            if (respNeedCount <= 0) {
                Runnable ok = onRespSuccess;
                clearResponse();
                phase = Phase.AI_WAIT;
                if (ok != null) ok.run();
            } else {
                respPrompt = "吕布骁勇：再出 1 张【闪】";
            }
        } else if (p == Phase.NEED_SHA && canUseCardAsSha(me, chosen)) {
            discardCard(me, chosen);
            emit(FxEvent.Type.SLASH_ARC, me.seat, respSource, chosen, "杀", UiUtil.CINNABAR);
            respNeedCount--;
            if (respNeedCount <= 0) {
                Runnable ok = onRespSuccess;
                clearResponse();
                phase = Phase.AI_WAIT;
                if (ok != null) ok.run();
            } else {
                respPrompt = "再出 1 张【杀】抵消";
            }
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
        emit(FxEvent.Type.FLY_CARD, me.seat, me.seat, c, "装·" + c.def.name, UiUtil.OCHRE);
        log(seatTag(me.seat) + " 装备【" + c.def.name + "】。");
    }

    private void useSha(PlayerState me, int targetSeat, CardInst card) {
        PlayerState target = players[targetSeat];
        discardCard(me, card);
        me.shaUsed++;
        int dmg = me.drunk ? 2 : 1;
        me.drunk = false;
        CardAi.observeAction(players, me.seat, targetSeat, -1);
        me.speak(me.general.quotePlay);
        emit(FxEvent.Type.SLASH_ARC, me.seat, targetSeat, card, dmg > 1 ? "酒杀!" : "杀", UiUtil.CINNABAR);
        log(seatTag(me.seat) + " 对 " + seatTag(targetSeat) + " 出【" + card.def.name + "】" + (dmg > 1 ? "（酒加持）" : "") + "。");

        // 仁王盾挡黑杀（青锋剑无视防具）
        boolean ignoreArmor = me.weapon != null && "qingfeng".equals(me.weapon.def.id);
        if (!ignoreArmor && target.armor != null && "renwang".equals(target.armor.def.id) && card.suit.isBlack) {
            emit(FxEvent.Type.STAMP_SLAM, targetSeat, targetSeat, target.armor, "盾挡", UiUtil.INDIGO);
            log(seatTag(targetSeat) + " 【仁王盾】挡下了黑色【杀】！");
            restorePhaseAfterAction(me);
            return;
        }

        int needDodge = "lvbu".equals(me.general.id) ? 2 : 1;
        // 八卦阵判定
        if (!ignoreArmor && target.armor != null && "bagua".equals(target.armor.def.id)) {
            CardInst j = drawOne();
            if (j != null) {
                discardPile.add(j);
                boolean hit = !j.suit.isBlack;
                if ("simayi".equals(target.general.id) && j.suit.isBlack) drawCards(targetSeat, 1, true);
                if (hit) {
                    needDodge--;
                    emit(FxEvent.Type.DODGE_BLUR, targetSeat, targetSeat, j, "阵闪", UiUtil.INDIGO);
                    log(seatTag(targetSeat) + " 【八卦阵】判红 " + j.suit.glyph + "，抵消 1 闪！");
                }
            }
        }
        // 曹操主公技：护驾
        if (needDodge > 0 && target.role == Role.LORD && "caocao".equals(target.general.id)) {
            for (PlayerState ps : players) {
                if (ps.alive && ps.role == Role.LOYAL && ps.seat != targetSeat) {
                    CardInst ld = findCardForDodge(ps);
                    if (ld != null) {
                        discardCard(ps, ld);
                        needDodge--;
                        emit(FxEvent.Type.DODGE_BLUR, ps.seat, targetSeat, ld, "护驾", UiUtil.OCHRE);
                        log(seatTag(ps.seat) + " 【护驾】代主出【闪】！");
                        break;
                    }
                }
            }
        }
        if (needDodge <= 0) {
            if (me.role == Role.LORD && "liubei".equals(me.general.id) && me.shaUsed == 1) drawCards(me.seat, 1, true);
            restorePhaseAfterAction(me);
            return;
        }

        askForDodge(target, me.seat, needDodge, card,
            () -> {
                if (me.role == Role.LORD && "liubei".equals(me.general.id) && me.shaUsed == 1) {
                    drawCards(me.seat, 1, true);
                    log("【激将】生效，主公摸 1 张。");
                }
                restorePhaseAfterAction(me);
            },
            () -> {
                // 寒冰刃可改为弃目标 2 张牌
                if (me.weapon != null && "iceblade".equals(me.weapon.def.id) && !me.isHuman && target.allDiscardable().size() >= 2) {
                    for (int i = 0; i < 2 && target.hasAnyCard(); i++) {
                        List<CardInst> all = target.allDiscardable();
                        discardCard(target, all.get(rng.nextInt(all.size())));
                    }
                    emit(FxEvent.Type.STAMP_SLAM, me.seat, targetSeat, null, "寒冰弃2", UiUtil.INDIGO);
                    log(seatTag(me.seat) + " 【寒冰刃】免伤改为弃 " + seatTag(targetSeat) + " 两张牌。");
                } else {
                    applyDamage(me.seat, targetSeat, dmg, card);
                }
                restorePhaseAfterAction(me);
            });
    }

    private void useSingleTrick(PlayerState me, int targetSeat, CardInst card) {
        PlayerState target = players[targetSeat];
        discardCard(me, card);
        String id = card.def.id;
        emit(FxEvent.Type.LINK_ARROW, me.seat, targetSeat, card, card.def.name, card.def.color);

        if ("dismantle".equals(id)) {
            CardAi.observeAction(players, me.seat, targetSeat, -1);
            if (checkAiNullifyNegative(target, card)) { restorePhaseAfterAction(me); return; }
            if (!target.judges.isEmpty()) {
                discardPile.add(target.judges.remove(0));
                log(seatTag(me.seat) + " 拆除了 " + seatTag(targetSeat) + " 的延时锦囊。");
            } else if (target.hasAnyCard()) {
                List<CardInst> all = target.allDiscardable();
                CardInst rm = all.get(rng.nextInt(all.size()));
                discardCard(target, rm);
                emit(FxEvent.Type.FLY_CARD, targetSeat, -1, rm, "弃", UiUtil.INK_MUTED);
                log(seatTag(me.seat) + " 【过河拆桥】弃置了 " + seatTag(targetSeat) + " 的【" + rm.def.name + "】。");
            }
            restorePhaseAfterAction(me);
        } else if ("snatch".equals(id)) {
            CardAi.observeAction(players, me.seat, targetSeat, -1);
            if (checkAiNullifyNegative(target, card)) { restorePhaseAfterAction(me); return; }
            stealRandom(me, target, false);
            log(seatTag(me.seat) + " 【顺手牵羊】取走 " + seatTag(targetSeat) + " 1 张牌。");
            restorePhaseAfterAction(me);
        } else if ("indulge".equals(id)) {
            CardAi.observeAction(players, me.seat, targetSeat, -1);
            if (checkAiNullifyNegative(target, card)) { restorePhaseAfterAction(me); return; }
            target.judges.add(card);
            emit(FxEvent.Type.STAMP_SLAM, me.seat, targetSeat, card, "乐", UiUtil.OCHRE);
            log(seatTag(me.seat) + " 对 " + seatTag(targetSeat) + " 贴上【乐不思蜀】。");
            restorePhaseAfterAction(me);
        } else if ("duel".equals(id)) {
            CardAi.observeAction(players, me.seat, targetSeat, -1);
            if (checkAiNullifyNegative(target, card)) { restorePhaseAfterAction(me); return; }
            log(seatTag(me.seat) + " 向 " + seatTag(targetSeat) + " 发起【决斗】！");
            int need = "lvbu".equals(me.general.id) ? 2 : 1;
            askForSha(target, me.seat, need, card,
                () -> {
                    CardInst back = findCardForSha(me);
                    if (back != null) {
                        discardCard(me, back);
                        emit(FxEvent.Type.SLASH_ARC, me.seat, targetSeat, back, "再杀!", UiUtil.CINNABAR);
                        applyDamage(me.seat, targetSeat, 1, card);
                    } else {
                        applyDamage(targetSeat, me.seat, 1, card);
                    }
                    restorePhaseAfterAction(me);
                },
                () -> {
                    applyDamage(me.seat, targetSeat, 1, card);
                    restorePhaseAfterAction(me);
                });
        } else if ("fire".equals(id)) {
            CardAi.observeAction(players, me.seat, targetSeat, -1);
            if (checkAiNullifyNegative(target, card)) { restorePhaseAfterAction(me); return; }
            if (!target.hand.isEmpty()) {
                CardInst show = target.hand.get(rng.nextInt(target.hand.size()));
                CardInst match = null;
                for (CardInst hc : me.hand) if (hc.suit == show.suit) { match = hc; break; }
                if (match != null) {
                    discardCard(me, match);
                    emit(FxEvent.Type.STAMP_SLAM, me.seat, targetSeat, match, "火攻!", UiUtil.CINNABAR);
                    log(seatTag(me.seat) + " 【火攻】命中 " + show.suit.glyph + "，对 " + seatTag(targetSeat) + " 造 1 伤！");
                    applyDamage(me.seat, targetSeat, 1, card);
                } else {
                    log(seatTag(me.seat) + " 【火攻】未中（目标亮出 " + show.suit.glyph + "）。");
                }
            }
            restorePhaseAfterAction(me);
        }
    }

    private void useAoe(PlayerState me, CardInst card) {
        boolean isArrows = "arrows".equals(card.def.id);
        discardCard(me, card);
        emit(FxEvent.Type.STAMP_SLAM, me.seat, -1, card, isArrows ? "万箭!" : "南蛮!", UiUtil.CINNABAR_DARK);
        log(seatTag(me.seat) + " 打出【" + card.def.name + "】！");
        for (int k = 1; k < 4; k++) {
            final int tSeat = (me.seat + k) % 4;
            pendingSteps.add(() -> {
                if (gameOver || !players[tSeat].alive) return;
                PlayerState t = players[tSeat];
                if (checkAiNullifyNegative(t, card)) return;
                if (isArrows) {
                    askForDodge(t, me.seat, 1, card,
                        () -> {},
                        () -> applyDamage(me.seat, tSeat, 1, card));
                } else {
                    askForSha(t, me.seat, 1, card,
                        () -> {},
                        () -> applyDamage(me.seat, tSeat, 1, card));
                }
            });
        }
        pendingSteps.add(() -> restorePhaseAfterAction(me));
        if (instantHeadless) {
            while (!pendingSteps.isEmpty() && !gameOver) pendingSteps.poll().run();
        }
    }

    private void askForDodge(PlayerState target, int src, int count, CardInst card, Runnable ok, Runnable fail) {
        if (target.isHuman && canHumanDodgeAny(target)) {
            phase = Phase.NEED_DODGE;
            respSeat = target.seat;
            respSource = src;
            respNeedCount = count;
            respCard = card;
            respPrompt = count > 1 ? "吕布骁勇：请出 " + count + " 张【闪】" : "请打出【闪】抵消";
            onRespSuccess = ok;
            onRespFail = fail;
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
            emit(FxEvent.Type.DODGE_BLUR, target.seat, target.seat, used.get(0), "闪", UiUtil.INDIGO);
            log(seatTag(target.seat) + " 打出【闪】抵消。");
            if (ok != null) ok.run();
        } else {
            // 数量不够（吕布双闪），退回已取出的闪
            target.hand.addAll(used);
            if (fail != null) fail.run();
        }
    }

    private void askForSha(PlayerState target, int src, int count, CardInst card, Runnable ok, Runnable fail) {
        if (target.isHuman && canHumanShaAny(target)) {
            phase = Phase.NEED_SHA;
            respSeat = target.seat;
            respSource = src;
            respNeedCount = count;
            respCard = card;
            respPrompt = count > 1 ? "请出 " + count + " 张【杀】抵消" : "请打出【杀】抵消";
            onRespSuccess = ok;
            onRespFail = fail;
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
            emit(FxEvent.Type.SLASH_ARC, target.seat, src, used.get(0), "出杀", UiUtil.CINNABAR);
            log(seatTag(target.seat) + " 打出【杀】响应。");
            if (ok != null) ok.run();
        } else {
            target.hand.addAll(used);
            if (fail != null) fail.run();
        }
    }

    private boolean canHumanDodgeAny(PlayerState p) { return findCardForDodge(p) != null; }
    private boolean canHumanShaAny(PlayerState p) { return findCardForSha(p) != null; }
    private boolean canHumanPeachAny(PlayerState p, boolean self) {
        for (CardInst c : p.hand) {
            if ("peach".equals(c.def.id)) return true;
            if (self && "wine".equals(c.def.id)) return true;
            if ("huatuo".equals(p.general.id) && !c.suit.isBlack) return true;
        }
        return false;
    }

    private CardInst findCardForDodge(PlayerState p) {
        for (CardInst c : p.hand) if ("dodge".equals(c.def.id)) return c;
        if ("zhaoyun".equals(p.general.id)) for (CardInst c : p.hand) if ("sha".equals(c.def.id)) return c;
        return null;
    }

    private CardInst findCardForSha(PlayerState p) {
        for (CardInst c : p.hand) if ("sha".equals(c.def.id)) return c;
        if ("guanyu".equals(p.general.id)) for (CardInst c : p.hand) if (!c.suit.isBlack) return c;
        if ("zhaoyun".equals(p.general.id)) for (CardInst c : p.hand) if ("dodge".equals(c.def.id)) return c;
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
                emit(FxEvent.Type.STAMP_SLAM, ps.seat, target.seat, nu, "无懈!", UiUtil.INDIGO);
                log(seatTag(ps.seat) + " 打出【无懈可击】抵消了【" + trick.def.name + "】！");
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
                emit(FxEvent.Type.STAMP_SLAM, ps.seat, actor.seat, nu, "无懈!", UiUtil.INDIGO);
                log(seatTag(ps.seat) + " 打出【无懈可击】打断了 " + seatTag(actor.seat) + " 的【" + trick.def.name + "】！");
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
        emit(FxEvent.Type.HURT_FLASH, srcSeat, targetSeat, cause, "-" + dmg, UiUtil.CINNABAR);
        log(seatTag(targetSeat) + " 受到 " + dmg + " 点伤害（余 " + Math.max(0, target.hp) + " 血）。");

        // 卖血/反制技能
        if (target.hp > 0) {
            if ("caocao".equals(target.general.id)) {
                drawCards(targetSeat, 2 * dmg, true);
                log(seatTag(targetSeat) + " 【敛锋】摸 " + (2 * dmg) + " 张牌。");
            } else if ("simayi".equals(target.general.id) && srcSeat >= 0 && players[srcSeat].alive && players[srcSeat].hasAnyCard()) {
                stealRandom(target, players[srcSeat], false);
                log(seatTag(targetSeat) + " 【反制】夺取 " + seatTag(srcSeat) + " 1 张牌。");
            }
        }

        // 濒死救援
        while (target.hp <= 0 && target.alive) {
            boolean saved = tryAutoSave(target);
            if (!saved) {
                // 检查人类玩家能否自救或救友
                PlayerState human = players[0];
                if (human.isHuman && human.alive && canHumanPeachAny(human, human.seat == targetSeat) && phase != Phase.NEED_PEACH) {
                    phase = Phase.NEED_PEACH;
                    respSeat = human.seat;
                    respSource = srcSeat;
                    respPrompt = seatTag(targetSeat) + " 濒死，是否出【桃】相救？";
                    onRespSuccess = () -> {
                        target.hp++;
                        emit(FxEvent.Type.HEAL_BLOOM, human.seat, targetSeat, null, "救起!", UiUtil.BAMBOO);
                        CardAi.observeAction(players, human.seat, targetSeat, 2);
                        log(seatTag(human.seat) + " 出【桃】救起 " + seatTag(targetSeat) + "！");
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
        // 先自救，再由 AI 救援
        if (!dying.isHuman) {
            for (CardInst c : new ArrayList<>(dying.hand)) {
                if ("peach".equals(c.def.id) || "wine".equals(c.def.id) || ("huatuo".equals(dying.general.id) && !c.suit.isBlack)) {
                    discardCard(dying, c);
                    dying.hp++;
                    emit(FxEvent.Type.HEAL_BLOOM, dying.seat, dying.seat, c, "自救+1", UiUtil.BAMBOO);
                    log(seatTag(dying.seat) + " 使用【" + c.def.name + "】自救！");
                    return true;
                }
            }
        }
        for (int k = 0; k < 4; k++) {
            PlayerState ps = players[(dying.seat + k) % 4];
            if (!ps.alive || ps.isHuman || ps.seat == dying.seat) continue;
            if (!CardAi.shouldSaveWithPeach(players, ps, dying)) continue;
            for (CardInst c : new ArrayList<>(ps.hand)) {
                if ("peach".equals(c.def.id) || ("huatuo".equals(ps.general.id) && !c.suit.isBlack)) {
                    discardCard(ps, c);
                    dying.hp++;
                    emit(FxEvent.Type.HEAL_BLOOM, ps.seat, dying.seat, c, "救起!", UiUtil.BAMBOO);
                    CardAi.observeAction(players, ps.seat, dying.seat, 2);
                    log(seatTag(ps.seat) + " 出【" + c.def.name + "】救下 " + seatTag(dying.seat) + "！");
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
        emit(FxEvent.Type.DEATH_STAMP, killerSeat, victimSeat, null, "阵亡·" + v.role.label, UiUtil.CINNABAR);
        log(seatTag(victimSeat) + " 阵亡，身份为【" + v.role.label + "】！");
        for (CardInst c : new ArrayList<>(v.allDiscardable())) discardCard(v, c);
        while (!v.judges.isEmpty()) discardPile.add(v.judges.remove(0));

        if (checkGameOver()) return;

        // 奖惩规则
        if (killerSeat >= 0 && players[killerSeat].alive) {
            PlayerState k = players[killerSeat];
            if (v.role == Role.REBEL) {
                drawCards(killerSeat, 3, true);
                log(seatTag(killerSeat) + " 击破反贼，摸 3 张奖励牌！");
            } else if (v.role == Role.LOYAL && k.role == Role.LORD) {
                for (CardInst c : new ArrayList<>(k.allDiscardable())) discardCard(k, c);
                log("主公误杀忠臣，弃置全部手牌与装备！");
            }
        }
    }

    /** 精确 4 人局胜负判定 */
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
                winnerText = "内奸独胜 · 笑到最后";
            } else {
                winningTeam = Role.REBEL;
                winnerText = "反贼胜 · 倾覆王权";
            }
            revealAllRoles();
            log(winnerText);
            return true;
        }
        if (rebels == 0 && spies == 0) {
            gameOver = true;
            phase = Phase.GAME_OVER;
            winningTeam = Role.LORD;
            winnerText = "主忠胜 · 烽火平息";
            revealAllRoles();
            log(winnerText);
            return true;
        }
        return false;
    }

    private void forceFinishDraw() {
        gameOver = true;
        phase = Phase.GAME_OVER;
        winningTeam = Role.LORD;
        winnerText = "久战未决 · 和局收兵";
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
        int limit = Math.max(0, p.hp);
        while (p.hand.size() > limit) {
            CardInst worst = CardAi.chooseWorstDiscard(p, p.hand);
            discardCard(p, worst);
            emit(FxEvent.Type.FLY_CARD, p.seat, -1, worst, "弃", UiUtil.INK_MUTED);
        }
    }

    private void finishTurn() {
        if (checkGameOver()) return;
        int next = (turnSeat + 1) % 4;
        if (next == 0) roundCount++;
        beginTurn(next);
    }

    /** AI 单步决策（每次只打 1 张牌，让画面节拍舒适清晰！） */
    private void runAiOneAction(PlayerState me) {
        if (!me.alive) { finishTurn(); return; }

        // 1. 残血先吃桃
        if (me.hp < me.maxHp) {
            for (CardInst c : new ArrayList<>(me.hand)) {
                if ("peach".equals(c.def.id)) {
                    discardCard(me, c);
                    me.hp++;
                    emit(FxEvent.Type.HEAL_BLOOM, me.seat, me.seat, c, "+1", UiUtil.BAMBOO);
                    log(seatTag(me.seat) + " 用【桃】回复 1 血。");
                    return;
                }
            }
        }
        // 2. 主动技能：孙权理牌 / 华佗青囊 / 周瑜攻心 / 刘备分甘
        if (!me.skillUsed) {
            String gid = me.general.id;
            if ("sunquan".equals(gid) && me.hand.size() >= 2) {
                int n = Math.min(2, me.hand.size());
                for (int i = 0; i < n; i++) discardCard(me, CardAi.chooseWorstDiscard(me, me.hand));
                drawCards(me.seat, n + 1, true);
                me.skillUsed = true;
                me.speak("重理一番手牌。");
                emit(FxEvent.Type.STAMP_SLAM, me.seat, me.seat, null, "理牌", UiUtil.OCHRE);
                log(seatTag(me.seat) + " 【理牌】弃 " + n + " 摸 " + (n + 1) + "。");
                return;
            }
            if ("huatuo".equals(gid)) {
                int bestAlly = findHealAlly(me);
                CardInst red = findRedCard(me);
                if (bestAlly >= 0 && red != null) {
                    discardCard(me, red);
                    players[bestAlly].hp++;
                    me.skillUsed = true;
                    me.speak("气脉已稳。");
                    emit(FxEvent.Type.HEAL_BLOOM, me.seat, bestAlly, red, "青囊+1", UiUtil.BAMBOO);
                    CardAi.observeAction(players, me.seat, bestAlly, 1);
                    log(seatTag(me.seat) + " 【青囊】救治 " + seatTag(bestAlly) + "。");
                    return;
                }
            }
            if ("zhouyu".equals(gid)) {
                int tgt = bestEnemy(me, 2);
                CardInst red = findRedCard(me);
                if (tgt >= 0 && red != null && CardAi.hostility(players, me, players[tgt]) > 0.6f) {
                    discardCard(me, red);
                    me.skillUsed = true;
                    me.speak("火候恰到好处。");
                    emit(FxEvent.Type.STAMP_SLAM, me.seat, tgt, red, "攻心", UiUtil.CINNABAR);
                    log(seatTag(me.seat) + " 【攻心】灼伤 " + seatTag(tgt) + "。");
                    applyDamage(me.seat, tgt, 1, null);
                    return;
                }
            }
        }
        // 3. 装装备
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
        // 4. 无中生有 / 桃园结义（多人受伤且己方受伤才开）
        for (CardInst c : new ArrayList<>(me.hand)) {
            if ("draw2".equals(c.def.id)) {
                discardCard(me, c);
                emit(FxEvent.Type.FLY_CARD, me.seat, me.seat, c, "无中", UiUtil.INDIGO);
                if (!checkAiNullifyPositive(me, c)) {
                    drawCards(me.seat, 2, true);
                    log(seatTag(me.seat) + " 【无中生有】摸 2 张。");
                }
                return;
            }
            if ("garden".equals(c.def.id) && me.hp < me.maxHp) {
                discardCard(me, c);
                emit(FxEvent.Type.HEAL_BLOOM, me.seat, -1, c, "桃园", UiUtil.BAMBOO);
                log(seatTag(me.seat) + " 开启【桃园结义】。");
                for (PlayerState t : players) if (t.alive && t.hp < t.maxHp) t.hp++;
                return;
            }
        }
        // 5. 顺手牵羊 / 过河拆桥 / 乐不思蜀 / 决斗 / 南蛮 / 万箭 / 火攻
        int bestTarget = bestEnemy(me, 99);
        if (bestTarget >= 0 && CardAi.hostility(players, me, players[bestTarget]) > 0.3f) {
            for (CardInst c : new ArrayList<>(me.hand)) {
                String id = c.def.id;
                if (("snatch".equals(id) || "dismantle".equals(id) || "indulge".equals(id) || "duel".equals(id) || "fire".equals(id))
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
        // 6. 酒杀 / 普通杀（含关羽红牌、赵云闪）
        int shaTarget = bestEnemyInRange(me);
        if (shaTarget >= 0 && CardAi.hostility(players, me, players[shaTarget]) > 0.2f) {
            if (!me.drunk) {
                for (CardInst c : new ArrayList<>(me.hand)) {
                    if ("wine".equals(c.def.id) && findCardForSha(me) != null) {
                        discardCard(me, c);
                        me.drunk = true;
                        emit(FxEvent.Type.STAMP_SLAM, me.seat, me.seat, c, "醉饮", 0xFF7B4B85);
                        log(seatTag(me.seat) + " 饮【酒】蓄势！");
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
            if ("guanyu".equals(me.general.id)) {
                for (CardInst c : new ArrayList<>(me.hand)) {
                    if (!c.suit.isBlack && !"peach".equals(c.def.id) && !"dodge".equals(c.def.id) && canSha(me, shaTarget)) {
                        useSha(me, shaTarget, c);
                        return;
                    }
                }
            }
            if ("zhaoyun".equals(me.general.id)) {
                int dodgeCount = 0;
                for (CardInst c : me.hand) if ("dodge".equals(c.def.id)) dodgeCount++;
                if (dodgeCount >= 2 || me.hp >= 3) {
                    for (CardInst c : new ArrayList<>(me.hand)) {
                        if ("dodge".equals(c.def.id) && canSha(me, shaTarget)) {
                            useSha(me, shaTarget, c);
                            return;
                        }
                    }
                }
            }
        }

        // 无事可做 -> 弃牌结束回合
        autoDiscardExcess(me);
        finishTurn();
    }

    private int bestEnemy(PlayerState me, int maxDist) {
        int best = -1;
        float bestH = -999f;
        for (PlayerState t : players) {
            if (!t.alive || t.seat == me.seat) continue;
            if (distance(me.seat, t.seat) > maxDist) continue;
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

    /** 无头压测入口：运行一局到底 */
    public void runHeadlessToEnd() {
        int guard = 0;
        while (!gameOver && guard++ < 4000) {
            step();
        }
    }
}
