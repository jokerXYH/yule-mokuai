package com.yulemokuai.game;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 本地轻量持久化：记录最高分、闯关进度、星级、卡牌战绩与手感偏好。
 */
public final class GamePrefs {
    private static final String PREF = "yule_mokuai_v2";
    private final SharedPreferences sp;

    public GamePrefs(Context ctx) {
        sp = ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    boolean ringHard() { return sp.getBoolean("ring_hard", false); }
    void ringHard(boolean hard) { sp.edit().putBoolean("ring_hard", hard).apply(); }
    boolean ringTrained() { return sp.getBoolean("ring_trained", false); }
    void markRingTrained() { sp.edit().putBoolean("ring_trained", true).apply(); }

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
