package com.yulemokuai.game;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 《梦想甜品屋》纯 Java 17 原子事务内核（零 Android 依赖，与 Web bakery_engine.js 1:1 严格同构）。
 * 包含：不变量断言、洗牌袋伪随机保底、6~18 格保鲜冷柜、5 秒撤销脚踏回收桶、满盘安全溢出气泡、
 * 18 组开罗相性、创意研发评分、7 日大赛、30 天评星与二周目继承、FNV-1a 双槽校验序列化。
 */
public final class BakeryEngine {
    public static final int KIND_ITEM = 1;
    public static final int KIND_PRODUCER = 2;
    public static final int KIND_OBSTACLE = 3;

    public static final class Cell {
        public final int uid;
        public final int kind;
        public int chainIdx;
        public int tier;
        public String producerId;
        public int obstacleLevel;
        public int hp;
        public boolean locked;

        public static Cell item(int uid, int chainIdx, int tier, boolean locked) {
            Cell c = new Cell(uid, KIND_ITEM);
            c.chainIdx = chainIdx;
            c.tier = tier;
            c.locked = locked;
            return c;
        }

        public static Cell producer(int uid, String producerId) {
            Cell c = new Cell(uid, KIND_PRODUCER);
            c.producerId = producerId;
            c.locked = true;
            return c;
        }

        public static Cell obstacle(int uid, int level, int hp) {
            Cell c = new Cell(uid, KIND_OBSTACLE);
            c.obstacleLevel = level;
            c.hp = hp;
            c.locked = true;
            return c;
        }

        private Cell(int uid, int kind) {
            this.uid = uid;
            this.kind = kind;
        }
    }

    public static final class Order {
        public final int uid;
        public final String customerId;
        public final String customerName;
        public final boolean isVip;
        public final int chainIdx;
        public final int tier;
        public final String itemKey;
        public final String itemName;
        public final int rewardCoins;
        public final int rewardRep;
        public final int energyRefund;
        public final boolean isHot;

        public Order(int uid, String customerId, String customerName, boolean isVip,
                     int chainIdx, int tier, String itemKey, String itemName,
                     int rewardCoins, int rewardRep, int energyRefund, boolean isHot) {
            this.uid = uid;
            this.customerId = customerId;
            this.customerName = customerName;
            this.isVip = isVip;
            this.chainIdx = chainIdx;
            this.tier = tier;
            this.itemKey = itemKey;
            this.itemName = itemName;
            this.rewardCoins = rewardCoins;
            this.rewardRep = rewardRep;
            this.energyRefund = energyRefund;
            this.isHot = isHot;
        }
    }

    public static final class Recipe {
        public final int uid;
        public final String name;
        public final int chainIdx, baseTier, taste, aroma, visual, total, day;
        public final String baseKey, top1, top2;

        public Recipe(int uid, String name, int chainIdx, int baseTier, String baseKey,
                      String top1, String top2, int taste, int aroma, int visual, int day) {
            this.uid = uid;
            this.name = name;
            this.chainIdx = chainIdx;
            this.baseTier = baseTier;
            this.baseKey = baseKey;
            this.top1 = top1;
            this.top2 = top2;
            this.taste = taste;
            this.aroma = aroma;
            this.visual = visual;
            this.total = taste + aroma + visual;
            this.day = day;
        }
    }

    public static final class Trophy {
        public final String contestId, contestName, trophyName, rank, recipeName;
        public final int score, j1, j2, j3, day;

        public Trophy(String contestId, String contestName, String trophyName, String rank,
                      int score, int j1, int j2, int j3, String recipeName, int day) {
            this.contestId = contestId;
            this.contestName = contestName;
            this.trophyName = trophyName;
            this.rank = rank;
            this.score = score;
            this.j1 = j1;
            this.j2 = j2;
            this.j3 = j3;
            this.recipeName = recipeName;
            this.day = day;
        }
    }

    public static final class TrashUndo {
        public final Cell item;
        public final int prevCell;
        public final int sellCoins;
        public final long expireMs;

        public TrashUndo(Cell item, int prevCell, int sellCoins, long expireMs) {
            this.item = item;
            this.prevCell = prevCell;
            this.sellCoins = sellCoins;
            this.expireMs = expireMs;
        }
    }

    public static final class ActionResult {
        public final boolean ok;
        public final String action;
        public final String message;
        public int cellIdx = -1;
        public int value = 0;
        public Order order;
        public Trophy trophy;
        public Recipe recipe;

        public static ActionResult fail(String reason) { return new ActionResult(false, reason, reason); }
        public static ActionResult ok(String action, String msg) { return new ActionResult(true, action, msg); }

        private ActionResult(boolean ok, String action, String message) {
            this.ok = ok;
            this.action = action;
            this.message = message;
        }
    }

    // Mulberry32 deterministic PRNG
    private int rngState;
    public int nextUid = 1;

    public int day = 1;
    public float timeOfDay = 0.16f;
    public int weatherIdx = 0;
    public int coins = 120;
    public int reputation = 10;
    public int energy = 100;
    public int maxEnergy = 100;
    public boolean morningTeaClaimed = false;
    public int tipJarCoins = 12;
    public final int tipJarCapacity = 120;
    public int shopStage = 1;
    public String theme = "french";
    public final Set<String> unlockedThemes = new HashSet<>();
    public int ngPlusCount = 0;
    public boolean endlessMode = false;
    public boolean day30Reviewed = false;

    public final Map<String, Integer> producerLevels = new HashMap<>();
    private final Map<String, List<Integer>> shuffleBags = new HashMap<>();

    public final Cell[] board = new Cell[BakeryData.BOARD_SIZE];
    public int fridgeCapacity = 6;
    public final List<Cell> fridge = new ArrayList<>();
    public final List<Cell> overflowQueue = new ArrayList<>();
    public TrashUndo trashUndo = null;
    public final List<Order> orders = new ArrayList<>();

    public final Set<String> ownedFurniture = new HashSet<>();
    public final List<BakeryData.SynergyDef> activeSynergies = new ArrayList<>();
    public final Set<String> discoveredItems = new HashSet<>();
    public final Map<String, Integer> customerFavor = new HashMap<>();
    public final List<Recipe> recipes = new ArrayList<>();
    public int signatureRecipeIdx = -1;
    public final List<Trophy> trophies = new ArrayList<>();
    public final Set<String> contestDoneDays = new HashSet<>();
    public int deliveredToday = 0;
    public int totalDelivered = 0;

    public BakeryEngine(int seed) {
        this.rngState = (seed == 0) ? 0x9E3779B9 : seed;
        resetNewGame(false);
    }

    private double nextRand() {
        rngState += 0x6D2B79F5;
        int t = rngState;
        t = (t ^ (t >>> 15)) * (t | 1);
        t ^= t + (t ^ (t >>> 7)) * (t | 61);
        long u = (t ^ (t >>> 14)) & 0xFFFFFFFFL;
        return u / 4294967296.0;
    }

    private int randInt(int bound) {
        if (bound <= 1) return 0;
        return (int) Math.floor(nextRand() * bound);
    }

    public int allocUid() { return nextUid++; }

    public void resetNewGame(boolean isNgPlus) {
        Set<String> keepDisc = isNgPlus ? new HashSet<>(discoveredItems) : new HashSet<>();
        List<Recipe> keepRec = isNgPlus ? new ArrayList<>(recipes) : new ArrayList<>();
        Set<String> keepTh = isNgPlus ? new HashSet<>(unlockedThemes) : new HashSet<>();
        List<Trophy> keepTr = isNgPlus ? new ArrayList<>(trophies) : new ArrayList<>();
        int keepNg = isNgPlus ? ngPlusCount + 1 : 0;

        day = 1;
        timeOfDay = 0.16f;
        weatherIdx = 0;
        coins = isNgPlus ? 260 : 120;
        reputation = isNgPlus ? 40 : 10;
        energy = 100;
        maxEnergy = 100;
        morningTeaClaimed = false;
        tipJarCoins = 12;
        shopStage = 1;
        theme = "french";
        unlockedThemes.clear();
        unlockedThemes.addAll(keepTh);
        unlockedThemes.add("french");
        ngPlusCount = keepNg;
        endlessMode = false;
        day30Reviewed = false;

        producerLevels.clear();
        producerLevels.put("oven", 1);
        producerLevels.put("coffee", 1);
        producerLevels.put("fruit", 0);
        producerLevels.put("gift", 0);
        shuffleBags.clear();
        for (BakeryData.ProducerDef p : BakeryData.PRODUCERS) {
            shuffleBags.put(p.id, new ArrayList<>());
        }

        Arrays.fill(board, null);
        fridgeCapacity = 6;
        fridge.clear();
        overflowQueue.clear();
        trashUndo = null;
        orders.clear();

        ownedFurniture.clear();
        ownedFurniture.add("display_case");
        ownedFurniture.add("cashier");
        ownedFurniture.add("booth_1");

        discoveredItems.clear();
        discoveredItems.addAll(keepDisc);
        customerFavor.clear();
        for (BakeryData.CustomerDef c : BakeryData.CUSTOMERS) {
            customerFavor.put(c.id, isNgPlus ? 50 : 0);
        }
        recipes.clear();
        recipes.addAll(keepRec);
        signatureRecipeIdx = recipes.isEmpty() ? -1 : 0;
        trophies.clear();
        trophies.addAll(keepTr);
        contestDoneDays.clear();
        deliveredToday = 0;
        totalDelivered = 0;

        placeInitialBoard();
        recomputeSynergies();
        ensureOrders();
        assertInvariants();
    }

    private void placeInitialBoard() {
        board[0] = Cell.producer(allocUid(), "oven");
        board[1] = Cell.producer(allocUid(), "coffee");
        int[][] starter = {{8,0,1},{9,0,1},{10,0,2},{11,0,3},{15,1,1},{16,1,1},{17,1,2}};
        for (int[] s : starter) board[s[0]] = makeItem(s[1], s[2]);
        board[33] = Cell.obstacle(allocUid(), 1, 1);
        board[34] = Cell.obstacle(allocUid(), 1, 1);
        board[40] = Cell.obstacle(allocUid(), 2, 2);
        board[41] = Cell.obstacle(allocUid(), 2, 2);
        board[47] = Cell.obstacle(allocUid(), 3, 3);
        board[48] = Cell.obstacle(allocUid(), 3, 3);
    }

    private Cell makeItem(int chainIdx, int tier) {
        int clamped = Math.max(1, Math.min(BakeryData.MAX_TIER, tier));
        BakeryData.ItemDef def = BakeryData.getItem(chainIdx, clamped);
        discoveredItems.add(def.key);
        return Cell.item(allocUid(), chainIdx, clamped, false);
    }

    public List<Integer> getUnlockedChains() {
        List<Integer> list = new ArrayList<>();
        for (BakeryData.ProducerDef p : BakeryData.PRODUCERS) {
            Integer lv = producerLevels.get(p.id);
            if (lv != null && lv > 0) list.add(p.chainIdx);
        }
        return list;
    }

    public void recomputeSynergies() {
        activeSynergies.clear();
        for (BakeryData.SynergyDef syn : BakeryData.SYNERGIES) {
            if (ownedFurniture.contains(syn.a) && ownedFurniture.contains(syn.b)) {
                activeSynergies.add(syn);
            }
        }
        int fCount = ownedFurniture.size();
        shopStage = fCount >= 10 ? 4 : fCount >= 7 ? 3 : fCount >= 5 ? 2 : 1;
    }

    public float getBonus(String type) {
        float sum = 0f;
        for (BakeryData.SynergyDef s : activeSynergies) {
            if (s.bonusType.equals(type)) sum += s.value;
        }
        return sum;
    }

    public List<Integer> getEmptyBoardCells() {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < BakeryData.BOARD_SIZE; i++) {
            if (board[i] == null) out.add(i);
        }
        return out;
    }

    private int drawTierFromBag(String producerId, int chainIdx) {
        int lvl = producerLevels.getOrDefault(producerId, 1);
        List<Integer> bag = shuffleBags.get(producerId);
        if (bag == null) {
            bag = new ArrayList<>();
            shuffleBags.put(producerId, bag);
        }
        if (bag.isEmpty()) {
            int[] seedBag = lvl == 1 ? new int[]{1,1,1,1,1,1,1,2,2,2}
                    : lvl == 2 ? new int[]{1,1,1,1,1,2,2,2,2,3}
                    : lvl == 3 ? new int[]{1,1,1,2,2,2,2,3,3,3}
                    : new int[]{1,1,2,2,2,3,3,3,3,4};
            for (int v : seedBag) bag.add(v);
            for (int i = bag.size() - 1; i > 0; i--) {
                int j = randInt(i + 1);
                int tmp = bag.get(i);
                bag.set(i, bag.get(j));
                bag.set(j, tmp);
            }
        }
        int tier = bag.remove(bag.size() - 1);
        boolean hasNeed = false;
        for (Order o : orders) if (o.chainIdx == chainIdx && o.tier >= 4) { hasNeed = true; break; }
        if (hasNeed && tier == 1 && lvl >= 2 && nextRand() < 0.25) tier = 2;
        return Math.min(BakeryData.MAX_TIER, tier);
    }

    public ActionResult tapProducer(int cellIdx) {
        if (cellIdx < 0 || cellIdx >= BakeryData.BOARD_SIZE) return ActionResult.fail("bad_idx");
        Cell cell = board[cellIdx];
        if (cell == null || cell.kind != KIND_PRODUCER) return ActionResult.fail("not_producer");
        if (energy <= 0) return ActionResult.fail("no_energy");
        BakeryData.ProducerDef pDef = BakeryData.findProducer(cell.producerId);
        if (pDef == null) return ActionResult.fail("bad_producer");

        int tier = drawTierFromBag(pDef.id, pDef.chainIdx);
        Cell item = makeItem(pDef.chainIdx, tier);
        energy = Math.max(0, energy - 1);

        List<Integer> empties = getEmptyBoardCells();
        if (!empties.isEmpty()) {
            int pr = cellIdx / 7, pc = cellIdx % 7;
            int best = empties.get(0), bestD = 999;
            for (int e : empties) {
                int d = Math.abs(e / 7 - pr) + Math.abs(e % 7 - pc);
                if (d < bestD) { bestD = d; best = e; }
            }
            board[best] = item;
            assertInvariants();
            ActionResult res = ActionResult.ok("spawn", BakeryData.getItem(item.chainIdx, item.tier).name);
            res.cellIdx = best;
            return res;
        } else {
            overflowQueue.add(item);
            assertInvariants();
            return ActionResult.ok("overflow", "盘面已满，安全暂存溢出气泡");
        }
    }

    public ActionResult popOverflowToBoard() {
        if (overflowQueue.isEmpty()) return ActionResult.fail("empty");
        List<Integer> empties = getEmptyBoardCells();
        if (empties.isEmpty()) return ActionResult.fail("board_full");
        Cell item = overflowQueue.remove(0);
        int to = empties.get(0);
        board[to] = item;
        assertInvariants();
        ActionResult res = ActionResult.ok("overflow_pop", "已从气泡取出");
        res.cellIdx = to;
        return res;
    }

    public ActionResult moveOrMerge(int fromIdx, int toIdx) {
        if (fromIdx == toIdx || fromIdx < 0 || fromIdx >= 49 || toIdx < 0 || toIdx >= 49) return ActionResult.fail("invalid");
        Cell src = board[fromIdx];
        Cell dst = board[toIdx];
        if (src == null || src.kind != KIND_ITEM) return ActionResult.fail("not_item");
        if (dst != null && dst.kind != KIND_ITEM) return ActionResult.fail("blocked");

        if (dst == null) {
            board[toIdx] = src;
            board[fromIdx] = null;
            assertInvariants();
            ActionResult r = ActionResult.ok("move", "");
            r.cellIdx = toIdx;
            return r;
        }
        if (dst.chainIdx == src.chainIdx && dst.tier == src.tier && src.tier < BakeryData.MAX_TIER) {
            Cell merged = makeItem(src.chainIdx, src.tier + 1);
            merged.locked = src.locked || dst.locked;
            board[toIdx] = merged;
            board[fromIdx] = null;
            int unboxed = damageAdjacentObstacles(toIdx);
            if (merged.tier >= 5) coins += merged.tier;
            assertInvariants();
            ActionResult r = ActionResult.ok("merge", BakeryData.getItem(merged.chainIdx, merged.tier).name);
            r.cellIdx = toIdx;
            r.value = unboxed;
            return r;
        }
        // Smooth swap
        board[toIdx] = src;
        board[fromIdx] = dst;
        assertInvariants();
        ActionResult r = ActionResult.ok("swap", "");
        r.cellIdx = toIdx;
        return r;
    }

    private int damageAdjacentObstacles(int centerIdx) {
        int r = centerIdx / 7, c = centerIdx % 7;
        int[][] dirs = {{-1,0},{1,0},{0,-1},{0,1}};
        int opened = 0;
        List<Integer> chains = getUnlockedChains();
        for (int[] d : dirs) {
            int nr = r + d[0], nc = c + d[1];
            if (nr < 0 || nr >= 7 || nc < 0 || nc >= 7) continue;
            int ni = nr * 7 + nc;
            Cell cell = board[ni];
            if (cell != null && cell.kind == KIND_OBSTACLE) {
                cell.hp -= 1;
                if (cell.hp <= 0) {
                    int ch = chains.isEmpty() ? 0 : chains.get(randInt(chains.size()));
                    int tier = Math.min(4, cell.obstacleLevel + 1);
                    coins += cell.obstacleLevel * 18;
                    board[ni] = makeItem(ch, tier);
                    opened++;
                }
            }
        }
        return opened;
    }

    public ActionResult toggleLock(int cellIdx) {
        if (cellIdx < 0 || cellIdx >= 49) return ActionResult.fail("bad_idx");
        Cell c = board[cellIdx];
        if (c == null || c.kind != KIND_ITEM) return ActionResult.fail("not_item");
        c.locked = !c.locked;
        assertInvariants();
        ActionResult r = ActionResult.ok("lock", c.locked ? "已锁定" : "已解锁");
        r.value = c.locked ? 1 : 0;
        return r;
    }

    public ActionResult storeInFridge(int cellIdx) {
        if (cellIdx < 0 || cellIdx >= 49) return ActionResult.fail("bad_idx");
        Cell c = board[cellIdx];
        if (c == null || c.kind != KIND_ITEM) return ActionResult.fail("not_item");
        if (fridge.size() >= fridgeCapacity) return ActionResult.fail("fridge_full");
        fridge.add(c);
        board[cellIdx] = null;
        assertInvariants();
        return ActionResult.ok("fridge_in", "已存入双层保鲜冷柜");
    }

    public ActionResult takeFromFridge(int fridgeIdx) {
        if (fridgeIdx < 0 || fridgeIdx >= fridge.size()) return ActionResult.fail("bad_idx");
        List<Integer> empties = getEmptyBoardCells();
        if (empties.isEmpty()) return ActionResult.fail("board_full");
        Cell item = fridge.remove(fridgeIdx);
        int to = empties.get(0);
        board[to] = item;
        assertInvariants();
        ActionResult r = ActionResult.ok("fridge_out", "已从冷柜取出");
        r.cellIdx = to;
        return r;
    }

    public ActionResult expandFridge() {
        if (fridgeCapacity >= BakeryData.MAX_FRIDGE_SLOTS) return ActionResult.fail("max_cap");
        int cost = 60 + (fridgeCapacity - 6) * 35;
        if (coins < cost) {
            ActionResult f = ActionResult.fail("no_coins");
            f.value = cost;
            return f;
        }
        coins -= cost;
        fridgeCapacity = Math.min(BakeryData.MAX_FRIDGE_SLOTS, fridgeCapacity + 2);
        assertInvariants();
        ActionResult r = ActionResult.ok("fridge_expand", "冷柜扩容至 " + fridgeCapacity + " 格");
        r.value = fridgeCapacity;
        return r;
    }

    public ActionResult trashItem(int cellIdx, long nowMs) {
        if (cellIdx < 0 || cellIdx >= 49) return ActionResult.fail("bad_idx");
        Cell c = board[cellIdx];
        if (c == null || c.kind != KIND_ITEM) return ActionResult.fail("not_item");
        if (c.locked) return ActionResult.fail("locked");
        BakeryData.ItemDef def = BakeryData.getItem(c.chainIdx, c.tier);
        int sell = Math.max(2, (int) Math.floor(def.price * 0.35));
        coins += sell;
        board[cellIdx] = null;
        trashUndo = new TrashUndo(c, cellIdx, sell, nowMs + 5000L);
        assertInvariants();
        ActionResult r = ActionResult.ok("trash", "回收 +" + sell + " 金币");
        r.value = sell;
        return r;
    }

    public ActionResult undoTrash(long nowMs) {
        if (trashUndo == null) return ActionResult.fail("nothing");
        if (nowMs > trashUndo.expireMs) {
            trashUndo = null;
            return ActionResult.fail("expired");
        }
        int target = board[trashUndo.prevCell] == null ? trashUndo.prevCell : -1;
        if (target < 0) {
            List<Integer> empties = getEmptyBoardCells();
            target = empties.isEmpty() ? -1 : empties.get(0);
        }
        if (target < 0) return ActionResult.fail("board_full");
        coins = Math.max(0, coins - trashUndo.sellCoins);
        board[target] = trashUndo.item;
        trashUndo = null;
        assertInvariants();
        ActionResult r = ActionResult.ok("undo_trash", "已 5 秒内无损撤回");
        r.cellIdx = target;
        return r;
    }

    public void ensureOrders() {
        int targetCount = shopStage >= 3 ? 4 : 3;
        List<Integer> unlocked = getUnlockedChains();
        while (orders.size() < targetCount) {
            orders.add(generateOrder(unlocked));
        }
    }

    private Order generateOrder(List<Integer> unlocked) {
        int chainIdx = unlocked.isEmpty() ? 0 : unlocked.get(randInt(unlocked.size()));
        int prodLvl = 1;
        for (BakeryData.ProducerDef p : BakeryData.PRODUCERS) {
            if (p.chainIdx == chainIdx) { prodLvl = producerLevels.getOrDefault(p.id, 1); break; }
        }
        int tier;
        if (totalDelivered < 3) {
            tier = 2 + randInt(3);
        } else {
            double r = nextRand();
            if (r < 0.28) tier = 3;
            else if (r < 0.58) tier = 4;
            else if (r < 0.82) tier = Math.min(5, 3 + prodLvl);
            else if (r < 0.94) tier = Math.min(6, 4 + prodLvl);
            else tier = Math.min(7, 5 + prodLvl / 2);
        }
        tier = Math.max(2, Math.min(BakeryData.MAX_TIER, tier));

        Set<String> busy = new HashSet<>();
        for (Order o : orders) busy.add(o.customerId);
        boolean allowVip = nextRand() < (reputation >= 45 ? 0.22 : 0.08);
        List<BakeryData.CustomerDef> pool = new ArrayList<>();
        for (BakeryData.CustomerDef c : BakeryData.CUSTOMERS) {
            if (!busy.contains(c.id) && (allowVip || !c.isVip())) pool.add(c);
        }
        BakeryData.CustomerDef cust = pool.isEmpty()
                ? BakeryData.CUSTOMERS[randInt(BakeryData.CUSTOMERS.length)]
                : pool.get(randInt(pool.size()));

        BakeryData.ItemDef def = BakeryData.getItem(chainIdx, tier);
        BakeryData.WeatherDef w = BakeryData.WEATHERS[weatherIdx];
        double hotMult = (w.hotChain == chainIdx) ? 1.25 : 1.0;
        double sigMult = (signatureRecipeIdx >= 0 && signatureRecipeIdx < recipes.size()
                && recipes.get(signatureRecipeIdx).chainIdx == chainIdx) ? 1.18 : 1.0;
        double vipMult = cust.isVip() ? 1.35 : 1.0;
        double priceMult = 1.0 + getBonus("price");

        int rewardCoins = (int) Math.round(def.price * 1.45 * hotMult * sigMult * vipMult * priceMult);
        int rewardRep = Math.max(2, (int) Math.round((tier * 1.6 + (cust.isVip() ? 4 : 0)) * (1.0 + getBonus("rep"))));
        int refund = Math.min(38, (int) Math.round(6 + tier * 4.5));

        return new Order(allocUid(), cust.id, cust.name, cust.isVip(),
                chainIdx, tier, def.key, def.name, rewardCoins, rewardRep, refund, w.hotChain == chainIdx);
    }

    public int findMatchingBoardCell(int chainIdx, int tier) {
        for (int i = 0; i < 49; i++) {
            Cell c = board[i];
            if (c != null && c.kind == KIND_ITEM && c.chainIdx == chainIdx && c.tier == tier) return i;
        }
        return -1;
    }

    public int findMatchingFridgeIdx(int chainIdx, int tier) {
        for (int i = 0; i < fridge.size(); i++) {
            Cell c = fridge.get(i);
            if (c != null && c.chainIdx == chainIdx && c.tier == tier) return i;
        }
        return -1;
    }

    public boolean canDeliverOrder(int orderUid) {
        for (Order o : orders) {
            if (o.uid == orderUid) {
                return findMatchingBoardCell(o.chainIdx, o.tier) >= 0 || findMatchingFridgeIdx(o.chainIdx, o.tier) >= 0;
            }
        }
        return false;
    }

    public ActionResult deliverOrder(int orderUid) {
        int idx = -1;
        for (int i = 0; i < orders.size(); i++) if (orders.get(i).uid == orderUid) { idx = i; break; }
        if (idx < 0) return ActionResult.fail("no_order");
        Order ord = orders.get(idx);

        int fromCell = findMatchingBoardCell(ord.chainIdx, ord.tier);
        if (fromCell >= 0) {
            board[fromCell] = null;
        } else {
            int fi = findMatchingFridgeIdx(ord.chainIdx, ord.tier);
            if (fi >= 0) fridge.remove(fi);
            else return ActionResult.fail("missing_item");
        }

        orders.remove(idx);
        coins += ord.rewardCoins;
        reputation += ord.rewardRep;
        energy = Math.min(maxEnergy, energy + ord.energyRefund);
        deliveredToday++;
        totalDelivered++;

        int tipGain = Math.max(3, Math.round(ord.rewardCoins * 0.14f * (1f + getBonus("tip"))));
        tipJarCoins = Math.min(tipJarCapacity, tipJarCoins + tipGain);

        int favGain = Math.round((16 + ord.tier * 4) * (1f + getBonus("favor")));
        int curFav = customerFavor.getOrDefault(ord.customerId, 0);
        customerFavor.put(ord.customerId, Math.min(500, curFav + favGain));

        timeOfDay = Math.min(0.95f, timeOfDay + 0.085f);
        ensureOrders();
        assertInvariants();
        ActionResult res = ActionResult.ok("deliver", "已送达 " + ord.itemName);
        res.order = ord;
        res.value = tipGain;
        return res;
    }

    public ActionResult claimMorningTea() {
        if (morningTeaClaimed) return ActionResult.fail("claimed");
        morningTeaClaimed = true;
        energy = Math.min(maxEnergy, energy + 40);
        assertInvariants();
        return ActionResult.ok("morning_tea", "享用免费早茶 +40 精力");
    }

    public ActionResult collectTipJar() {
        if (tipJarCoins <= 0) return ActionResult.fail("empty");
        int amount = tipJarCoins;
        coins += amount;
        tipJarCoins = 0;
        assertInvariants();
        ActionResult r = ActionResult.ok("tip_collect", "收取小费 +" + amount + " 金币");
        r.value = amount;
        return r;
    }

    public ActionResult advanceNextDay() {
        day++;
        timeOfDay = 0.14f;
        weatherIdx = (day - 1) % BakeryData.WEATHERS.length;
        energy = maxEnergy;
        morningTeaClaimed = false;
        deliveredToday = 0;
        if (!orders.isEmpty()) orders.remove(orders.size() - 1);
        ensureOrders();
        assertInvariants();
        ActionResult r = ActionResult.ok("next_day", "第 " + day + " 天开启");
        r.value = day;
        return r;
    }

    public ActionResult upgradeOrUnlockProducer(String producerId) {
        BakeryData.ProducerDef p = BakeryData.findProducer(producerId);
        if (p == null) return ActionResult.fail("bad_id");
        int cur = producerLevels.getOrDefault(producerId, 0);
        if (cur >= 4) return ActionResult.fail("max_lvl");
        int cost = cur == 0 ? p.unlockCost : p.upgradeCosts[cur];
        if (coins < cost) {
            ActionResult f = ActionResult.fail("no_coins");
            f.value = cost;
            return f;
        }
        if (cur == 0) {
            int slot = p.chainIdx;
            Cell existing = board[slot];
            if (existing != null && existing.kind == KIND_ITEM) {
                List<Integer> empties = getEmptyBoardCells();
                if (!empties.isEmpty()) board[empties.get(0)] = existing;
                else overflowQueue.add(existing);
            }
            board[slot] = Cell.producer(allocUid(), p.id);
        }
        coins -= cost;
        producerLevels.put(producerId, cur + 1);
        shuffleBags.put(producerId, new ArrayList<>());
        assertInvariants();
        ActionResult r = ActionResult.ok("producer_upgrade", p.name + " Lv." + (cur + 1));
        r.value = cur + 1;
        return r;
    }

    public ActionResult buyFurniture(String furnId) {
        BakeryData.FurnitureDef f = BakeryData.findFurniture(furnId);
        if (f == null) return ActionResult.fail("bad_id");
        if (ownedFurniture.contains(furnId)) return ActionResult.fail("owned");
        if (coins < f.cost) {
            ActionResult fail = ActionResult.fail("no_coins");
            fail.value = f.cost;
            return fail;
        }
        int prevSyn = activeSynergies.size();
        coins -= f.cost;
        ownedFurniture.add(furnId);
        recomputeSynergies();
        int newSyn = Math.max(0, activeSynergies.size() - prevSyn);
        reputation += 12 + newSyn * 10;
        ensureOrders();
        assertInvariants();
        ActionResult r = ActionResult.ok("furniture_buy", f.name);
        r.value = newSyn;
        return r;
    }

    public ActionResult selectOrUnlockTheme(String themeId) {
        BakeryData.ThemeDef t = BakeryData.findTheme(themeId);
        if (!unlockedThemes.contains(t.id)) {
            if (coins < t.cost) {
                ActionResult fail = ActionResult.fail("no_coins");
                fail.value = t.cost;
                return fail;
            }
            coins -= t.cost;
            unlockedThemes.add(t.id);
            reputation += 25;
        }
        theme = t.id;
        assertInvariants();
        return ActionResult.ok("theme_change", t.name);
    }

    public ActionResult researchDessert(int chainIdx, int baseTier, String top1Id, String top2Id, String customName) {
        if (baseTier < 5 || baseTier > BakeryData.MAX_TIER) return ActionResult.fail("need_tier5");
        BakeryData.ToppingDef t1 = BakeryData.findTopping(top1Id);
        BakeryData.ToppingDef t2 = BakeryData.findTopping(top2Id);
        if (t1 == null || t2 == null) return ActionResult.fail("bad_topping");
        int cost = 45;
        if (coins < cost) {
            ActionResult fail = ActionResult.fail("no_coins");
            fail.value = cost;
            return fail;
        }
        coins -= cost;
        float rdBonus = 1f + getBonus("rd");
        int baseScore = 24 + (baseTier - 4) * 11;
        int syn1 = t1.bestChain == chainIdx ? 12 : 4;
        int syn2 = t2.bestChain == chainIdx ? 12 : 4;
        int pairBonus = !top1Id.equals(top2Id) ? 10 : 2;

        int taste = Math.min(100, Math.round((baseScore + t1.taste + t2.taste * 0.7f + syn1) * rdBonus));
        int aroma = Math.min(100, Math.round((baseScore + t1.aroma * 0.7f + t2.aroma + syn2) * rdBonus));
        int visual = Math.min(100, Math.round((baseScore + t1.visual * 0.8f + t2.visual * 0.8f + pairBonus) * rdBonus));

        BakeryData.ItemDef baseDef = BakeryData.getItem(chainIdx, baseTier);
        String name = (customName != null && !customName.trim().isEmpty())
                ? customName.trim()
                : (t1.name.substring(0, 2) + t2.name.substring(0, 2) + "·" + baseDef.name);
        if (name.length() > 14) name = name.substring(0, 14);

        Recipe rec = new Recipe(allocUid(), name, chainIdx, baseTier, baseDef.key, t1.id, t2.id, taste, aroma, visual, day);
        recipes.add(0, rec);
        if (recipes.size() > 24) recipes.remove(recipes.size() - 1);
        if (signatureRecipeIdx < 0 || rec.total >= recipes.get(Math.min(signatureRecipeIdx, recipes.size() - 1)).total) {
            signatureRecipeIdx = 0;
        }
        reputation += Math.round(rec.total / 20f);
        assertInvariants();
        ActionResult r = ActionResult.ok("research", rec.name);
        r.recipe = rec;
        r.value = rec.total;
        return r;
    }

    public BakeryData.ContestDef getActiveContest() {
        for (BakeryData.ContestDef c : BakeryData.CONTESTS) {
            if (day >= c.day && !contestDoneDays.contains(c.id)) return c;
        }
        return null;
    }

    public ActionResult enterContest(String contestId, int recipeIdx) {
        BakeryData.ContestDef c = BakeryData.findContest(contestId);
        if (c == null) return ActionResult.fail("bad_contest");
        if (contestDoneDays.contains(c.id)) return ActionResult.fail("done");

        Recipe rec = (recipeIdx >= 0 && recipeIdx < recipes.size()) ? recipes.get(recipeIdx) : null;
        int baseTaste = rec != null ? rec.taste : (48 + Math.min(35, (int) Math.round(discoveredItems.size() * 1.4)));
        int baseAroma = rec != null ? rec.aroma : (46 + activeSynergies.size() * 4);
        int baseVisual = rec != null ? rec.visual : (45 + ownedFurniture.size() * 4);
        int themeMatch = (rec != null && rec.chainIdx == c.focusChain) ? 28 : 10;
        int shopAura = Math.min(45, activeSynergies.size() * 5 + shopStage * 6);

        int j1 = Math.min(120, Math.round(baseTaste + themeMatch * 0.5f));
        int j2 = Math.min(120, Math.round(baseAroma + themeMatch * 0.5f));
        int j3 = Math.min(120, Math.round(baseVisual + shopAura * 0.6f));
        int total = j1 + j2 + j3;
        String rank = total >= c.targetScore ? "gold" : total >= c.targetScore * 0.8 ? "silver" : "bronze";

        contestDoneDays.add(c.id);
        int coinAward = "gold".equals(rank) ? c.rewardCoins : "silver".equals(rank) ? Math.round(c.rewardCoins * 0.65f) : Math.round(c.rewardCoins * 0.4f);
        int repAward = "gold".equals(rank) ? c.rewardRep : Math.round(c.rewardRep * 0.6f);
        coins += coinAward;
        reputation += repAward;

        Trophy tr = new Trophy(c.id, c.name, c.trophyName, rank, total, j1, j2, j3,
                rec != null ? rec.name : "经典手作拼盘", day);
        trophies.add(tr);
        assertInvariants();
        ActionResult r = ActionResult.ok("contest", tr.trophyName);
        r.trophy = tr;
        r.value = coinAward;
        return r;
    }

    public int computeStarCount() {
        int score = reputation * 2 + discoveredItems.size() * 18 + activeSynergies.size() * 25
                + trophies.size() * 60 + recipes.size() * 20;
        day30Reviewed = true;
        return score >= 950 ? 5 : score >= 700 ? 4 : score >= 480 ? 3 : score >= 280 ? 2 : 1;
    }

    public void assertInvariants() {
        if (coins < 0) throw new IllegalStateException("Invariant: negative coins");
        if (reputation < 0) throw new IllegalStateException("Invariant: negative rep");
        if (energy < 0 || energy > maxEnergy) throw new IllegalStateException("Invariant: energy bounds");
        if (fridge.size() > fridgeCapacity) throw new IllegalStateException("Invariant: fridge overflow");
        if (fridgeCapacity < 6 || fridgeCapacity > BakeryData.MAX_FRIDGE_SLOTS) throw new IllegalStateException("Invariant: fridge cap");

        Set<Integer> seen = new HashSet<>();
        for (Cell c : board) checkCell(c, seen);
        for (Cell c : fridge) checkCell(c, seen);
        for (Cell c : overflowQueue) checkCell(c, seen);
    }

    private void checkCell(Cell c, Set<Integer> seen) {
        if (c == null) return;
        if (!seen.add(c.uid)) throw new IllegalStateException("Invariant: duplicate uid " + c.uid);
        if (c.kind == KIND_ITEM) {
            if (c.chainIdx < 0 || c.chainIdx >= BakeryData.CHAINS.length) throw new IllegalStateException("Invariant: chainIdx");
            if (c.tier < 1 || c.tier > BakeryData.MAX_TIER) throw new IllegalStateException("Invariant: tier");
        }
    }

    public static String fnv1a(String s) {
        int h = 0x811C9DC5;
        for (int i = 0; i < s.length(); i++) {
            h ^= s.charAt(i);
            h *= 0x01000193;
        }
        return String.format(Locale.ROOT, "%08x", h);
    }

    // 轻量可靠 KV 行格式序列化（含 FNV-1a 校验和，零第三方 JSON 依赖，纯 JDK 17 & Android 原生通用）
    public String serializeChecked() {
        StringBuilder sb = new StringBuilder(1024);
        sb.append("v=1\n");
        sb.append("core=").append(nextUid).append(',').append(day).append(',').append(timeOfDay).append(',')
          .append(weatherIdx).append(',').append(coins).append(',').append(reputation).append(',')
          .append(energy).append(',').append(maxEnergy).append(',').append(morningTeaClaimed ? 1 : 0).append(',')
          .append(tipJarCoins).append(',').append(theme).append(',').append(fridgeCapacity).append(',')
          .append(ngPlusCount).append(',').append(endlessMode ? 1 : 0).append(',').append(day30Reviewed ? 1 : 0).append(',')
          .append(deliveredToday).append(',').append(totalDelivered).append(',').append(signatureRecipeIdx).append('\n');

        sb.append("prod=");
        for (int i = 0; i < BakeryData.PRODUCERS.length; i++) {
            if (i > 0) sb.append(';');
            String pid = BakeryData.PRODUCERS[i].id;
            sb.append(pid).append(':').append(producerLevels.getOrDefault(pid, 0));
        }
        sb.append('\n');

        sb.append("board=");
        for (int i = 0; i < 49; i++) {
            if (i > 0) sb.append(';');
            sb.append(encodeCell(board[i]));
        }
        sb.append('\n');

        sb.append("fridge=");
        for (int i = 0; i < fridge.size(); i++) {
            if (i > 0) sb.append(';');
            sb.append(encodeCell(fridge.get(i)));
        }
        sb.append('\n');

        sb.append("overflow=");
        for (int i = 0; i < overflowQueue.size(); i++) {
            if (i > 0) sb.append(';');
            sb.append(encodeCell(overflowQueue.get(i)));
        }
        sb.append('\n');

        sb.append("furn=").append(String.join(",", ownedFurniture)).append('\n');
        sb.append("themes=").append(String.join(",", unlockedThemes)).append('\n');
        sb.append("disc=").append(String.join(",", discoveredItems)).append('\n');
        sb.append("cdone=").append(String.join(",", contestDoneDays)).append('\n');

        sb.append("favor=");
        boolean first = true;
        for (Map.Entry<String, Integer> e : customerFavor.entrySet()) {
            if (!first) sb.append(';');
            first = false;
            sb.append(e.getKey()).append(':').append(e.getValue());
        }
        sb.append('\n');

        String payload = sb.toString();
        return fnv1a(payload) + "|" + payload;
    }

    private String encodeCell(Cell c) {
        if (c == null) return "-";
        if (c.kind == KIND_ITEM) return "I:" + c.uid + ":" + c.chainIdx + ":" + c.tier + ":" + (c.locked ? 1 : 0);
        if (c.kind == KIND_PRODUCER) return "P:" + c.uid + ":" + c.producerId;
        return "O:" + c.uid + ":" + c.obstacleLevel + ":" + c.hp;
    }

    private Cell decodeCell(String tok) {
        if (tok == null || tok.isEmpty() || "-".equals(tok)) return null;
        String[] p = tok.split(":");
        if ("I".equals(p[0]) && p.length >= 5) {
            return Cell.item(Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]), "1".equals(p[4]));
        }
        if ("P".equals(p[0]) && p.length >= 3) {
            return Cell.producer(Integer.parseInt(p[1]), p[2]);
        }
        if ("O".equals(p[0]) && p.length >= 4) {
            return Cell.obstacle(Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]));
        }
        return null;
    }

    public boolean loadChecked(String envelope) {
        if (envelope == null || envelope.length() < 12) return false;
        int sep = envelope.indexOf('|');
        if (sep != 8) return false;
        String crc = envelope.substring(0, 8);
        String payload = envelope.substring(9);
        if (!fnv1a(payload).equals(crc)) return false;

        try {
            Map<String, String> kv = new HashMap<>();
            for (String line : payload.split("\n")) {
                int eq = line.indexOf('=');
                if (eq > 0) kv.put(line.substring(0, eq), line.substring(eq + 1));
            }
            String[] core = kv.get("core").split(",");
            nextUid = Math.max(1, Integer.parseInt(core[0]));
            day = Math.max(1, Integer.parseInt(core[1]));
            timeOfDay = Math.max(0f, Math.min(1f, Float.parseFloat(core[2])));
            weatherIdx = Math.max(0, Math.min(BakeryData.WEATHERS.length - 1, Integer.parseInt(core[3])));
            coins = Math.max(0, Integer.parseInt(core[4]));
            reputation = Math.max(0, Integer.parseInt(core[5]));
            energy = Math.max(0, Integer.parseInt(core[6]));
            maxEnergy = Math.max(100, Integer.parseInt(core[7]));
            energy = Math.min(energy, maxEnergy);
            morningTeaClaimed = "1".equals(core[8]);
            tipJarCoins = Math.max(0, Math.min(tipJarCapacity, Integer.parseInt(core[9])));
            theme = BakeryData.findTheme(core[10]).id;
            fridgeCapacity = Math.max(6, Math.min(BakeryData.MAX_FRIDGE_SLOTS, Integer.parseInt(core[11])));
            ngPlusCount = Math.max(0, Integer.parseInt(core[12]));
            endlessMode = "1".equals(core[13]);
            day30Reviewed = "1".equals(core[14]);
            deliveredToday = Math.max(0, Integer.parseInt(core[15]));
            totalDelivered = Math.max(0, Integer.parseInt(core[16]));
            signatureRecipeIdx = Integer.parseInt(core[17]);

            producerLevels.clear();
            for (String tok : kv.getOrDefault("prod", "").split(";")) {
                if (tok.contains(":")) {
                    String[] p = tok.split(":");
                    producerLevels.put(p[0], Integer.parseInt(p[1]));
                }
            }
            Arrays.fill(board, null);
            String[] bToks = kv.getOrDefault("board", "").split(";", -1);
            if (bToks.length != 49) return false;
            for (int i = 0; i < 49; i++) board[i] = decodeCell(bToks[i]);

            fridge.clear();
            String fRaw = kv.getOrDefault("fridge", "");
            if (!fRaw.isEmpty()) {
                for (String t : fRaw.split(";")) {
                    Cell c = decodeCell(t);
                    if (c != null && fridge.size() < fridgeCapacity) fridge.add(c);
                }
            }
            overflowQueue.clear();
            String oRaw = kv.getOrDefault("overflow", "");
            if (!oRaw.isEmpty()) {
                for (String t : oRaw.split(";")) {
                    Cell c = decodeCell(t);
                    if (c != null) overflowQueue.add(c);
                }
            }

            ownedFurniture.clear();
            for (String s : kv.getOrDefault("furn", "").split(",")) if (!s.isEmpty()) ownedFurniture.add(s);
            if (ownedFurniture.isEmpty()) { ownedFurniture.add("display_case"); ownedFurniture.add("cashier"); ownedFurniture.add("booth_1"); }

            unlockedThemes.clear();
            for (String s : kv.getOrDefault("themes", "").split(",")) if (!s.isEmpty()) unlockedThemes.add(s);
            unlockedThemes.add("french");

            discoveredItems.clear();
            for (String s : kv.getOrDefault("disc", "").split(",")) if (!s.isEmpty()) discoveredItems.add(s);

            contestDoneDays.clear();
            for (String s : kv.getOrDefault("cdone", "").split(",")) if (!s.isEmpty()) contestDoneDays.add(s);

            for (String tok : kv.getOrDefault("favor", "").split(";")) {
                if (tok.contains(":")) {
                    String[] p = tok.split(":");
                    customerFavor.put(p[0], Integer.parseInt(p[1]));
                }
            }

            trashUndo = null;
            orders.clear();
            recomputeSynergies();
            ensureOrders();
            assertInvariants();
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
