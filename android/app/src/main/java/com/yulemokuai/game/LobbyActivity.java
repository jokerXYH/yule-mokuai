package com.yulemokuai.game;

import android.content.Intent;
import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;

/**
 * 墨弈游廊 —— 原生安卓精选小游戏大厅（竖屏）。
 */
public class LobbyActivity extends AppCompatActivity {
    private GamePrefs prefs;
    private GameAudio audio;
    private GameHaptics haptics;
    private LobbyView lobbyView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UiUtil.enableImmersive(this, false);
        prefs = new GamePrefs(this);
        audio = new GameAudio(this, prefs);
        haptics = new GameHaptics(this, prefs);
        lobbyView = new LobbyView(this, prefs, audio, haptics, target -> {
            Intent intent;
            if ("card".equals(target)) {
                intent = new Intent(this, CardGameActivity.class);
            } else if ("gems".equals(target)) {
                intent = new Intent(this, GemsActivity.class);
            } else {
                intent = new Intent(this, ColorBlocksActivity.class);
            }
            startActivity(intent);
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        });
        setContentView(lobbyView);
    }

    @Override
    protected void onResume() {
        super.onResume();
        UiUtil.enableImmersive(this, false);
        if (lobbyView != null) lobbyView.resume();
    }

    @Override
    protected void onPause() {
        if (lobbyView != null) lobbyView.pause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (audio != null) audio.release();
        super.onDestroy();
    }
}
