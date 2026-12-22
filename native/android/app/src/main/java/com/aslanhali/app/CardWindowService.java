package com.aslanhali.app;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;

// Yalnızca arama kartını kilit ekranının üstüne çizebilmek için vardır.
// Ekran içeriğini okumaz, hiçbir olayı işlemez.
public class CardWindowService extends AccessibilityService {

    static CardWindowService instance;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        super.onDestroy();
    }
}
