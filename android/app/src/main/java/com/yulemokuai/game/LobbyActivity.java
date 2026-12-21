package com.yulemokuai.game;

import android.content.Intent;
import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;

/**
 * 星图游廊 —— 原生安卓精选小游戏大厅（竖屏），集成宝塔服务器应用内更新检查。
 */
public class LobbyActivity extends AppCompatActivity {
    private GamePrefs prefs;
    private GameAudio audio;
    private GameHaptics haptics;
    private LobbyView lobbyView;
    private UpdateProvider.Checker updateChecker;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new GamePrefs(this);
        audio = new GameAudio(this, prefs);
        haptics = new GameHaptics(this, prefs);
        lobbyView = new LobbyView(this, prefs, audio, haptics, target -> {
            if ("update".equals(target)) {
                if (updateChecker != null) updateChecker.checkManual();
                return;
            }
            Intent intent;
            if ("garden".equals(target)) {
                intent = new Intent(this, GardenActivity.class);
            } else if ("bakery".equals(target)) {
                intent = new Intent(this, BakeryActivity.class);
            } else if ("card".equals(target)) {
                intent = new Intent(this, CardGameActivity.class);
            } else if ("ring".equals(target)) {
                intent = new Intent(this, RingActivity.class);
            } else if ("runner".equals(target)) {
                intent = new Intent(this, GateActivity.class);
            } else if ("gems".equals(target)) {
                intent = new Intent(this, GemsActivity.class);
            } else {
                intent = new Intent(this, ColorBlocksActivity.class);
            }
            startActivity(intent);
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        });
        setContentView(lobbyView);
        UiUtil.enableImmersive(this, false);

        updateChecker = new UpdateProvider.Checker(this, (available, latestVer) -> {
            if (lobbyView != null) lobbyView.setUpdateBadge(available, latestVer);
        });
        updateChecker.checkSilent();
    }

    @Override
    protected void onResume() {
        super.onResume();
        UiUtil.enableImmersive(this, false);
        if (lobbyView != null) lobbyView.resume();
        if (updateChecker != null) updateChecker.onResume();
    }

    @Override
    protected void onPause() {
        if (lobbyView != null) lobbyView.pause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (updateChecker != null) updateChecker.destroy();
        if (audio != null) audio.release();
        super.onDestroy();
    }
}
