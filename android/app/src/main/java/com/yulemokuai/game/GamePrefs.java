package com.yulemokuai.game;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 本地轻量持久化：记录最高分、闯关进度、星级、卡牌战绩、手感偏好与一分钟挑战排行榜。
 */
public final class GamePrefs {
    private static final String PREF = "yule_mokuai_v2";
    private static final int MAX_RANK_ITEMS = 10;
    private final SharedPreferences sp;

    public static final class RankEntry {
        public final String name;
        public final int score;
        public final int maxCombo;
        public final int moves;
        public final String dateKey;
        public final String timeLabel;
        public final long timestamp;
        public final String seedId; // 预留联机排行榜同步标识

        public RankEntry(String name, int score, int maxCombo, int moves,
                         String dateKey, String timeLabel, long timestamp, String seedId) {
            this.name = name;
            this.score = score;
            this.maxCombo = maxCombo;
            this.moves = moves;
            this.dateKey = dateKey;
            this.timeLabel = timeLabel;
            this.timestamp = timestamp;
            this.seedId = seedId;
        }
    }

    public GamePrefs(Context ctx) {
        sp = ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    boolean ringHard() { return sp.getBoolean("ring_hard", false); }
    void ringHard(boolean hard) { sp.edit().putBoolean("ring_hard", hard).apply(); }
    boolean ringTrained() { return sp.getBoolean("ring_trained", false); }
    void markRingTrained() { sp.edit().putBoolean("ring_trained", true).apply(); }

    public int getGateStage() { return Math.max(1, sp.getInt("gate_stage", 1)); }
    public void unlockGateStage(int st) {
        if (st > getGateStage()) sp.edit().putInt("gate_stage", st).apply();
    }
    public int getGateCoins() { return Math.max(0, sp.getInt("gate_coins", 0)); }
    public void addGateCoins(int delta) {
        if (delta <= 0) return;
        sp.edit().putInt("gate_coins", getGateCoins() + delta).apply();
    }
    public boolean spendGateCoins(int cost) {
        int cur = getGateCoins();
        if (cost <= 0 || cur < cost) return false;
        sp.edit().putInt("gate_coins", cur - cost).apply();
        return true;
    }
    public int getGateUpgrade(String key) { return Math.max(0, sp.getInt("gate_up_" + key, 0)); }
    public void incGateUpgrade(String key) {
        sp.edit().putInt("gate_up_" + key, getGateUpgrade(key) + 1).apply();
    }

    // 《植灵庭院》两章 6 关渐进解锁、血条开关与无尽最高波存档
    public int getGardenCleared() { return Math.max(0, Math.min(6, sp.getInt("garden_cleared", 0))); }
    public void setGardenCleared(int stage) {
        if (stage > getGardenCleared()) sp.edit().putInt("garden_cleared", Math.min(6, stage)).apply();
    }
    public void resetGardenCleared() { sp.edit().putInt("garden_cleared", 0).apply(); }
    public boolean isGardenUnlockAll() { return sp.getBoolean("garden_unlock_all", false); }
    public void setGardenUnlockAll(boolean v) { sp.edit().putBoolean("garden_unlock_all", v).apply(); }
    public boolean isGardenHpBarOn() { return sp.getBoolean("garden_hpbar", false); }
    public void setGardenHpBarOn(boolean v) { sp.edit().putBoolean("garden_hpbar", v).apply(); }
    public int getGardenEndlessBest() { return Math.max(0, sp.getInt("garden_endless_best", 0)); }
    public void updateGardenEndlessBest(int wave) {
        if (wave > getGardenEndlessBest()) sp.edit().putInt("garden_endless_best", wave).apply();
    }

    public String getPlayerName() {
        String n = sp.getString("player_name", "星图旅人");
        if (n == null || n.trim().isEmpty()) return "星图旅人";
        return n.trim();
    }

    public void setPlayerName(String name) {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty()) clean = "星图旅人";
        if (clean.length() > 10) clean = clean.substring(0, 10);
        sp.edit().putString("player_name", clean).apply();
    }

    public static String todayDateKey() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date());
    }

    public static String todayShortLabel() {
        return new SimpleDateFormat("MM/dd", Locale.ROOT).format(new Date());
    }

    /** 每日一分钟挑战确定性种子：同一天同一玩法全员棋盘与掉落完全一致 */
    public static long dailySeed(String dateKey, boolean swapMode) {
        String raw = "xingtu-gems-daily-v1|" + dateKey + "|" + (swapMode ? "swap" : "tap");
        long h = 0x9E3779B97F4A7C15L;
        for (int i = 0; i < raw.length(); i++) {
            h ^= raw.charAt(i);
            h *= 0xBF58476D1CE4E5B9L;
            h ^= (h >>> 31);
        }
        return h;
    }

    public static String dailySeedId(String dateKey, boolean swapMode) {
        return "daily-" + dateKey.replace("-", "") + "-" + (swapMode ? "swap" : "tap");
    }

    public int getEndlessBest(boolean swapMode) {
        return getBest(swapMode ? "gems_endless_swap" : "gems_endless_tap");
    }

    public boolean updateEndlessBest(boolean swapMode, int score) {
        boolean a = updateBest(swapMode ? "gems_endless_swap" : "gems_endless_tap", score);
        updateBest(swapMode ? "gems_swap" : "gems_tap", score);
        return a;
    }

    public int getSprintBest(boolean swapMode) {
        return getBest(swapMode ? "gems_sprint_swap" : "gems_sprint_tap");
    }

    public int getDailyBest(boolean swapMode) {
        String key = "gems_daily_best_" + todayDateKey() + "_" + (swapMode ? "swap" : "tap");
        return sp.getInt(key, 0);
    }

    public int getAnyDailyBestToday() {
        return Math.max(getDailyBest(false), getDailyBest(true));
    }

    public static final class RecordResult {
        public final int rank;
        public final long timestamp;
        public RecordResult(int rank, long timestamp) {
            this.rank = rank;
            this.timestamp = timestamp;
        }
    }

    /**
     * 记录 1 分钟竞速 / 每日一分钟挑战成绩。
     * @return 进入本次主榜单（每日榜或历史榜）的名次 1..10（未入榜为 0）及该条记录时间戳。
     */
    public RecordResult recordTimedScore(boolean isDaily, boolean swapMode, int score, int maxCombo, int moves) {
        if (score <= 0) return new RecordResult(0, 0L);
        String dateKey = todayDateKey();
        long now = System.currentTimeMillis();
        String timeLabel = new SimpleDateFormat(isDaily ? "HH:mm" : "MM-dd", Locale.ROOT).format(new Date(now));
        String seedId = isDaily ? dailySeedId(dateKey, swapMode) : ("sprint-" + (swapMode ? "swap" : "tap"));
        RankEntry entry = new RankEntry(getPlayerName(), score, maxCombo, moves, dateKey, timeLabel, now, seedId);

        updateBest(swapMode ? "gems_sprint_swap" : "gems_sprint_tap", score);
        updateBest(swapMode ? "gems_swap" : "gems_tap", score);
        int allRank = insertIntoBoard(allTimeBoardKey(swapMode), entry);

        if (isDaily) {
            String dailyBestKey = "gems_daily_best_" + dateKey + "_" + (swapMode ? "swap" : "tap");
            if (score > sp.getInt(dailyBestKey, 0)) {
                sp.edit().putInt(dailyBestKey, score).apply();
            }
            pruneOldDailyBoards(dateKey);
            return new RecordResult(insertIntoBoard(dailyBoardKey(dateKey, swapMode), entry), now);
        }
        return new RecordResult(allRank, now);
    }

    /** 修改玩家默认昵称；若传入某条刚上榜的记录时间戳，同步把榜单上该条记录改为新名字 */
    public void renamePlayerAndEntry(String newName, long entryTimestamp, boolean swapMode) {
        setPlayerName(newName);
        String finalName = getPlayerName();
        if (entryTimestamp <= 0L) return;
        updateEntryNameInBoard(allTimeBoardKey(swapMode), entryTimestamp, finalName);
        updateEntryNameInBoard(dailyBoardKey(todayDateKey(), swapMode), entryTimestamp, finalName);
    }

    private void updateEntryNameInBoard(String key, long ts, String newName) {
        List<RankEntry> list = readBoard(key);
        boolean changed = false;
        for (int i = 0; i < list.size(); i++) {
            RankEntry e = list.get(i);
            if (e.timestamp == ts) {
                list.set(i, new RankEntry(newName, e.score, e.maxCombo, e.moves, e.dateKey, e.timeLabel, e.timestamp, e.seedId));
                changed = true;
            }
        }
        if (changed) writeBoard(key, list);
    }

    public List<RankEntry> getLeaderboard(boolean daily, boolean swapMode) {
        String key = daily ? dailyBoardKey(todayDateKey(), swapMode) : allTimeBoardKey(swapMode);
        return readBoard(key);
    }

    private String dailyBoardKey(String dateKey, boolean swapMode) {
        return "lb_daily_" + dateKey + "_" + (swapMode ? "swap" : "tap");
    }

    private String allTimeBoardKey(boolean swapMode) {
        return "lb_sprint_" + (swapMode ? "swap" : "tap");
    }

    private int insertIntoBoard(String key, RankEntry entry) {
        List<RankEntry> list = readBoard(key);
        list.add(entry);
        Collections.sort(list, (a, b) -> {
            if (b.score != a.score) return Integer.compare(b.score, a.score);
            if (b.maxCombo != a.maxCombo) return Integer.compare(b.maxCombo, a.maxCombo);
            return Long.compare(a.timestamp, b.timestamp);
        });
        if (list.size() > MAX_RANK_ITEMS) {
            list = new ArrayList<>(list.subList(0, MAX_RANK_ITEMS));
        }
        writeBoard(key, list);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).timestamp == entry.timestamp && list.get(i).score == entry.score) {
                return i + 1;
            }
        }
        return 0;
    }

    private List<RankEntry> readBoard(String key) {
        List<RankEntry> out = new ArrayList<>();
        String raw = sp.getString(key, "");
        if (raw == null || raw.isEmpty()) return out;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                out.add(new RankEntry(
                    o.optString("name", "星图旅人"),
                    o.optInt("score", 0),
                    o.optInt("maxCombo", 0),
                    o.optInt("moves", 0),
                    o.optString("dateKey", ""),
                    o.optString("timeLabel", ""),
                    o.optLong("ts", 0L),
                    o.optString("seedId", "")
                ));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private void writeBoard(String key, List<RankEntry> list) {
        JSONArray arr = new JSONArray();
        try {
            for (RankEntry e : list) {
                JSONObject o = new JSONObject();
                o.put("name", e.name);
                o.put("score", e.score);
                o.put("maxCombo", e.maxCombo);
                o.put("moves", e.moves);
                o.put("dateKey", e.dateKey);
                o.put("timeLabel", e.timeLabel);
                o.put("ts", e.timestamp);
                o.put("seedId", e.seedId);
                arr.put(o);
            }
            sp.edit().putString(key, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    private void pruneOldDailyBoards(String todayKey) {
        SharedPreferences.Editor ed = null;
        for (String k : sp.getAll().keySet()) {
            if ((k.startsWith("lb_daily_") || k.startsWith("gems_daily_best_")) && !k.contains(todayKey)) {
                if (ed == null) ed = sp.edit();
                ed.remove(k);
            }
        }
        if (ed != null) ed.apply();
    }

    public boolean isSoundOn() {
        return sp.getBoolean("sound_on", true);
    }

    public void setSoundOn(boolean v) {
        sp.edit().putBoolean("sound_on", v).apply();
    }

    public boolean isHapticOn() {
        return sp.getBoolean("haptic_on", true);
    }

    public void setHapticOn(boolean v) {
        sp.edit().putBoolean("haptic_on", v).apply();
    }

    public boolean isColorAssist() {
        return sp.getBoolean("color_assist", false);
    }

    public void setColorAssist(boolean v) {
        sp.edit().putBoolean("color_assist", v).apply();
    }

    public boolean isGemSingleTap() {
        return sp.getBoolean("gem_single_tap", false);
    }

    public void setGemSingleTap(boolean v) {
        sp.edit().putBoolean("gem_single_tap", v).apply();
    }

    public int getBest(String key) {
        return sp.getInt("best_" + key, 0);
    }

    public boolean updateBest(String key, int score) {
        if (score > getBest(key)) {
            sp.edit().putInt("best_" + key, score).apply();
            return true;
        }
        return false;
    }

    public int getGemStage() {
        return sp.getInt("gem_stage", 1);
    }

    public void unlockGemStage(int stage) {
        if (stage > getGemStage()) {
            sp.edit().putInt("gem_stage", stage).apply();
        }
    }

    public int getStageStars(int stage) {
        return sp.getInt("gem_star_" + stage, 0);
    }

    public void setStageStars(int stage, int stars) {
        if (stars > getStageStars(stage)) {
            sp.edit().putInt("gem_star_" + stage, stars).apply();
        }
    }

    public int getCardGames() {
        return sp.getInt("card_games", 0);
    }

    public int getCardWins() {
        return sp.getInt("card_wins", 0);
    }

    public void recordCardResult(boolean win, String role) {
        SharedPreferences.Editor ed = sp.edit();
        ed.putInt("card_games", getCardGames() + 1);
        if (win) {
            ed.putInt("card_wins", getCardWins() + 1);
            ed.putInt("card_win_" + role, sp.getInt("card_win_" + role, 0) + 1);
        }
        ed.apply();
    }
}
