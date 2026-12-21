package com.yulemokuai.game;

import android.os.Bundle;
import android.view.WindowManager;
import androidx.appcompat.app.AppCompatActivity;

/**
 * 《梦想甜品屋》横屏全屏原生宿主 Activity（零 WebView、自动避开挖孔安全区、与《星海四舰》并列双横屏旗舰）。
 */
public class BakeryActivity extends AppCompatActivity {
    private GamePrefs prefs;
    private GameAudio audio;
    private GameHaptics haptics;
    private BakeryView bakeryView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = new GamePrefs(this);
        audio = new GameAudio(this, prefs);
        haptics = new GameHaptics(this, prefs);
        bakeryView = new BakeryView(this, prefs, audio, haptics, this::finish);
        setContentView(bakeryView);
        UiUtil.enableImmersive(this, false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        UiUtil.enableImmersive(this, false);
        if (bakeryView != null) bakeryView.resume();
    }

    @Override
    protected void onPause() {
        if (bakeryView != null) bakeryView.pause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (bakeryView != null) bakeryView.release();
        if (audio != null) audio.release();
        super.onDestroy();
    }
}
