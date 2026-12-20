package com.yulemokuai.game;

import android.os.Bundle;
import android.view.WindowManager;
import androidx.appcompat.app.AppCompatActivity;

/**
 * 横屏四人水墨策略卡牌宿主 Activity（沉浸全屏、自动避开挖孔安全区）。
 */
public class CardGameActivity extends AppCompatActivity {
    private GamePrefs prefs;
    private GameAudio audio;
    private GameHaptics haptics;
    private CardGameView gameView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        UiUtil.enableImmersive(this, true);
        prefs = new GamePrefs(this);
        audio = new GameAudio(this, prefs);
        haptics = new GameHaptics(this, prefs);
        gameView = new CardGameView(this, prefs, audio, haptics, this::finish);
        setContentView(gameView);
    }

    @Override
    protected void onResume() {
        super.onResume();
        UiUtil.enableImmersive(this, true);
        if (gameView != null) gameView.resume();
    }

    @Override
    protected void onPause() {
        if (gameView != null) gameView.pause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (audio != null) audio.release();
        super.onDestroy();
    }
}
