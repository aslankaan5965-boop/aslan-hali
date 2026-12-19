package com.aslanhali.app;

import android.telecom.Call;
import android.content.SharedPreferences;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import androidx.core.app.NotificationCompat;
import org.json.JSONArray;
import org.json.JSONObject;

public class CallScreeningService extends android.telecom.CallScreeningService {
    private static final String CHANNEL_ID = "aslan_incoming_calls";
    private WindowManager windowManager;
    private View callerView;
    private WindowManager.LayoutParams cardParams;
    private float downX, downY;
    private int startX, startY;

    @Override
    public void onScreenCall(Call.Details details) {
        String phone = "";
        try {
            Uri handle = details
