package com.aslanhali.app;

import android.Manifest;
import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.telecom.TelecomManager;
import android.telephony.TelephonyManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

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
        watchCall();
    }

    private void render() {
        if (card == null) {
            finish();
            return;
        }

        if (card.getParent() != null) {
            ((ViewGroup) card.getParent()).removeView(card);
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        addCallButtons(root);
        setContentView(root);
        fitToCard();
    }

    private Button answerButton;
    private Button endButton;

    // Kilit ekranında sistemin butonuna basılamadığı için kendi butonlarımız.
    private void addCallButtons(LinearLayout root) {
        answerButton = null;
        endButton = null;

        if (Build.VERSION.SDK_INT < 28) return;

        if (checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS)
                != PackageManager.PERMISSION_GRANTED) {
            TextView hint = new TextView(this);
            hint.setText("Cevaplama butonu için uygulamayı bir kez açıp izin verin.");
            hint.setTextColor(Color.WHITE);
            hint.setBackgroundColor(0xFF15549A);
            hint.setGravity(Gravity.CENTER);
            root.addView(hint);
            return;
        }

        LinearLayout row = new LinearLayout(this);
        endButton = callButton(row, "REDDET", 0xFFD93025);
        answerButton = callButton(row, "CEVAPLA", 0xFF1E8E3E);

        endButton.setOnClickListener(v -> {
            try {
                TelecomManager tm = (TelecomManager) getSystemService(TELECOM_SERVICE);
                if (tm != null && tm.endCall()) close();
            } catch (SecurityException e) {
                android.util.Log.e("AslanHali", "Arama kapatılamadı", e);
            }
        });

        answerButton.setOnClickListener(v -> {
            try {
                TelecomManager tm = (TelecomManager) getSystemService(TELECOM_SERVICE);
                if (tm != null) tm.acceptRingingCall();
            } catch (SecurityException e) {
                android.util.Log.e("AslanHali", "Arama cevaplanamadı", e);
            }
        });

        root.addView(row);
        showCallState();
    }

    private Button callButton(LinearLayout row, String label, int color) {
        float d = getResources().getDisplayMetrics().density;

        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(16);
        b.setTextColor(Color.WHITE);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(30 * d);
        b.setBackground(bg);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, (int) (58 * d), 1);
        lp.setMargins((int) (6 * d), (int) (10 * d), (int) (6 * d), 0);
        row.addView(b, lp);
        return b;
    }

    // Arama cevaplandıysa CEVAPLA gizlenir, REDDET "aramayı bitir" olur.
    private void showCallState() {
        if (answerButton == null || endButton == null) return;

        TelephonyManager t = (TelephonyManager) getSystemService(TELEPHONY_SERVICE);
        boolean talking;
        try {
            talking = t != null && t.getCallState() == TelephonyManager.CALL_STATE_OFFHOOK;
        } catch (SecurityException e) {
            return;
        }

        answerButton.setVisibility(talking ? View.GONE : View.VISIBLE);
        endButton.setText(talking ? "ARAMAYI BİTİR" : "REDDET");
    }

    // Pencere yalnızca kart kadar yer kaplar; kartın dışına dokunuşlar
    // alttaki arama ekranına gider.
    private void fitToCard() {
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        int gap = (int) (28 * getResources().getDisplayMetrics().density + 0.5f);
        w.setGravity(Gravity.CENTER);
        w.setLayout(getResources().getDisplayMetrics().widthPixels - gap,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static int windowX() {
        return current == null ? 0 : current.getWindow().getAttributes().x;
    }

    static int windowY() {
        return current == null ? 0 : current.getWindow().getAttributes().y;
    }

    // Kartı parmakla taşımak için (ekran ortasına göre konum).
    static void move(int x, int y) {
        if (current == null) return;
        WindowManager.LayoutParams lp = current.getWindow().getAttributes();
        lp.x = x;
        lp.y = y;
        current.getWindow().setAttributes(lp);
    }

    // Arama bittiyse kartı kapat ki kilit ekranı serbest kalsın.
    private void watchCall() {
        MAIN.postDelayed(new Runnable() {
            private boolean sawCall = false;

            @Override
            public void run() {
                if (current != CallerCardActivity.this) return;

                boolean inCall;
                try {
                    TelecomManager tm = (TelecomManager) getSystemService(TELECOM_SERVICE);
                    inCall = tm != null && tm.isInCall();
                } catch (SecurityException e) {
                    return;
                }

                showCallState();

                if (inCall) {
                    sawCall = true;
                } else if (sawCall) {
                    close();
                    return;
                }
                MAIN.postDelayed(this, 1000);
            }
        }, 500);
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
