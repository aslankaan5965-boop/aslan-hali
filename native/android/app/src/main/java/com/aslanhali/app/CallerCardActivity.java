package com.aslanhali.app;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;

// Telefon kilitliyken arama kartını kilit ekranının üstünde gösterir.
public class CallerCardActivity extends Activity {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static CallerCardActivity current;
    private static View card;          // gösterilmek istenen kart; null = kart yok
    private static boolean onTop;

    // Kartı kilit ekranında aç ya da açık pencerenin içeriğini yenile.
    static void show(android.content.Context context, View view) {
        card = view;

        if (current != null) current.render();

        if (!onTop) {
            final android.content.Context app = context.getApplicationContext();
            open(app);
            // Telefonun arama ekranı üste binerse kartı tekrar öne al.
            Runnable again = () -> {
                if (card != null && !onTop) open(app);
            };
            MAIN.postDelayed(again, 700);
            MAIN.postDelayed(again, 1600);
        }
    }

    static void close() {
        card = null;
        if (current != null) current.finish();
    }

    // Kilit ekranındaki butonlar: önce kilidi açtır, sonra hedefi başlat.
    static boolean openAfterUnlock(Intent target) {
        final CallerCardActivity a = current;
        if (a == null || card == null || Build.VERSION.SDK_INT < 26) return false;

        KeyguardManager km = (KeyguardManager) a.getSystemService(KEYGUARD_SERVICE);
        if (km == null) return false;

        km.requestDismissKeyguard(a, new KeyguardManager.KeyguardDismissCallback() {
            @Override
            public void onDismissSucceeded() {
                a.startActivity(target);
                close();
            }

            @Override
            public void onDismissError() {
                a.startActivity(target);
                close();
            }
        });
        return true;
    }

    private static void open(android.content.Context app) {
        try {
            Intent i = new Intent(app, CallerCardActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                    | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            app.startActivity(i);
        } catch (Exception e) {
            android.util.Log.e("AslanHali", "Kilit ekranı kartı açılamadı", e);
        }
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }

        current = this;
        render();
    }

    private void render() {
        if (card == null) {
            finish();
            return;
        }

        if (card.getParent() != null) {
            ((ViewGroup) card.getParent()).removeView(card);
        }

        int margin = (int) (14 * getResources().getDisplayMetrics().density + 0.5f);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        lp.setMargins(margin, 0, margin, 0);

        FrameLayout root = new FrameLayout(this);
        root.addView(card, lp);
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        onTop = true;
    }

    @Override
    protected void onPause() {
        onTop = false;
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        close();
    }

    @Override
    protected void onDestroy() {
        if (current == this) {
            current = null;
            onTop = false;
            if (isFinishing()) card = null;
        }
        super.onDestroy();
    }
}
