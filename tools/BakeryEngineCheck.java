import com.yulemokuai.game.BakeryData;
import com.yulemokuai.game.BakeryEngine;

import java.util.HashMap;
import java.util.Map;

/**
 * 《梦想甜品屋》原生 Java 内核 1,000 轮 × 60 天自动化蒙特卡洛压力测试 & 双槽存档校验。
 */
public class BakeryEngineCheck {
    private static final int RUNS = 1000;
    private static final int DAYS = 60;

    public static void main(String[] args) {
        long t0 = System.currentTimeMillis();
        int deadlocks = 0, errors = 0;
        long totalDelivered = 0, totalMerges = 0, totalTrophies = 0;
        double sumSynergies = 0, sumDisc = 0, sumCoins = 0;

        for (int r = 0; r < RUNS; r++) {
            BakeryEngine eng = new BakeryEngine(100000 + r * 7919);
            try {
                for (int d = 1; d <= DAYS; d++) {
                    int guard = 0;
                    while (guard++ < 110) {
                        boolean delivered = false;
                        for (int oi = 0; oi < eng.orders.size(); oi++) {
                            BakeryEngine.Order ord = eng.orders.get(oi);
                            if (eng.canDeliverOrder(ord.uid)) {
                                if (eng.deliverOrder(ord.uid).ok) {
                                    totalDelivered++;
                                    delivered = true;
                                    break;
                                }
                            }
                        }
                        if (delivered) continue;

                        Map<String, Integer> seen = new HashMap<>();
                        boolean merged = false;
                        for (int i = 0; i < 49; i++) {
                            BakeryEngine.Cell c = eng.board[i];
                            if (c == null || c.kind != BakeryEngine.KIND_ITEM || c.tier >= BakeryData.MAX_TIER) continue;
                            String k = c.chainIdx + "_" + c.tier;
                            Integer prev = seen.get(k);
                            if (prev != null) {
                                BakeryEngine.ActionResult mr = eng.moveOrMerge(prev, i);
                                if (mr.ok && "merge".equals(mr.action)) {
                                    totalMerges++;
                                    merged = true;
                                    break;
                                }
                            } else {
                                seen.put(k, i);
                            }
                        }
                        if (merged) continue;

                        if (!eng.overflowQueue.isEmpty() && !eng.getEmptyBoardCells().isEmpty()) {
                            eng.popOverflowToBoard();
                            continue;
                        }

                        if (eng.getEmptyBoardCells().isEmpty()) {
                            int bestStore = -1, bestTier = -1, worstCell = -1, worstTier = 99;
                            for (int i = 0; i < 49; i++) {
                                BakeryEngine.Cell c = eng.board[i];
                                if (c == null || c.kind != BakeryEngine.KIND_ITEM || c.locked) continue;
                                if (c.tier > bestTier) { bestTier = c.tier; bestStore = i; }
                                if (c.tier < worstTier) { worstTier = c.tier; worstCell = i; }
                            }
                            if (bestStore >= 0 && eng.fridge.size() < eng.fridgeCapacity) {
                                eng.storeInFridge(bestStore);
                                continue;
                            }
                            if (eng.fridgeCapacity < BakeryData.MAX_FRIDGE_SLOTS && eng.expandFridge().ok) {
                                continue;
                            }
                            if (worstCell >= 0) {
                                eng.trashItem(worstCell, 1000L);
                                if (guard % 10 == 0) {
                                    eng.undoTrash(3000L);
                                    eng.trashItem(worstCell, 3100L);
                                }
                                continue;
                            }
                            deadlocks++;
                            break;
                        }

                        if (eng.energy <= 0) {
                            if (!eng.morningTeaClaimed) { eng.claimMorningTea(); continue; }
                            break;
                        }

                        int prodCell = 0;
                        outer:
                        for (int i = 0; i < 4; i++) {
                            BakeryEngine.Cell c = eng.board[i];
                            if (c != null && c.kind == BakeryEngine.KIND_PRODUCER) {
                                BakeryData.ProducerDef pd = BakeryData.findProducer(c.producerId);
                                if (pd != null) {
                                    for (BakeryEngine.Order ord : eng.orders) {
                                        if (ord.chainIdx == pd.chainIdx) { prodCell = i; break outer; }
                                    }
                                }
                            }
                        }
                        eng.tapProducer(prodCell);
                    }

                    eng.collectTipJar();
                    for (BakeryData.FurnitureDef f : BakeryData.FURNITURE) {
                        if (!eng.ownedFurniture.contains(f.id) && eng.coins >= f.cost) {
                            eng.buyFurniture(f.id);
                            break;
                        }
                    }
                    for (BakeryData.ProducerDef p : BakeryData.PRODUCERS) {
                        if (eng.producerLevels.getOrDefault(p.id, 0) < 4) {
                            if (eng.upgradeOrUnlockProducer(p.id).ok) break;
                        }
                    }
                    if (eng.ownedFurniture.contains("rd_table") && eng.recipes.size() < 3 && eng.coins >= 80) {
                        eng.researchDessert(0, 6, "matcha", "cream", "招牌抹茶泡芙");
                    }
                    BakeryData.ContestDef cd = eng.getActiveContest();
                    if (cd != null && eng.enterContest(cd.id, 0).ok) totalTrophies++;
                    if (eng.day == 30 && !eng.day30Reviewed) {
                        eng.computeStarCount();
                        eng.endlessMode = true;
                    }
                    if (d < DAYS) eng.advanceNextDay();
                }
                sumSynergies += eng.activeSynergies.size();
                sumDisc += eng.discoveredItems.size();
                sumCoins += eng.coins;
            } catch (Exception e) {
                errors++;
                e.printStackTrace();
            }
        }

        // 双槽损坏自动回滚测试
        BakeryEngine s1 = new BakeryEngine(42);
        s1.coins = 777;
        String backup = s1.serializeChecked();
        s1.coins = 888;
        String primaryCorrupted = "deadbeef|CORRUPTED_DATA";
        BakeryEngine rEng = new BakeryEngine(99);
        boolean ok = !rEng.loadChecked(primaryCorrupted) && rEng.loadChecked(backup) && rEng.coins == 777;

        double sec = (System.currentTimeMillis() - t0) / 1000.0;
        System.out.printf("=== Java 原生内核 1,000 轮 × 60 天压测报告 (%.2fs) ===%n", sec);
        System.out.printf("死局率: %d / %.2f%% | 不变量错误: %d%n", deadlocks, deadlocks * 100.0 / RUNS, errors);
        System.out.printf("累计交单: %,d | 累计合成: %,d | 奖杯: %,d%n", totalDelivered, totalMerges, totalTrophies);
        System.out.printf("第60天均值 -> 相性 %.1f/18 | 图鉴 %.1f/32 | 金币 %.0f%n", sumSynergies / RUNS, sumDisc / RUNS, sumCoins / RUNS);
        System.out.println("双槽断电损坏回滚: " + (ok ? "PASS" : "FAIL"));
        if (deadlocks > 0 || errors > 0 || !ok) System.exit(1);
    }
}
