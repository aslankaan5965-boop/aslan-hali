package com.aslanhali.app;

import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.os.Build;
import android.Manifest;
import android.content.pm.PackageManager;
import android.app.role.RoleManager;
import android.os.PowerManager;
import android.app.NotificationManager;

import org.json.JSONObject;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getBridge().getWebView().addJavascriptInterface(
            new AndroidAslanBridge(),
            "AndroidAslan"
        );
    }

    public class AndroidAslanBridge {

        @JavascriptInterface
        public String getStatus() {
            try {
                JSONObject result = new JSONObject();

                boolean phone = checkSelfPermission(
                    Manifest.permission.READ_PHONE_STATE
                ) == PackageManager.PERMISSION_GRANTED;

                boolean callLog = checkSelfPermission(
                    Manifest.permission.READ_CALL_LOG
                ) == PackageManager.PERMISSION_GRANTED;

                boolean notifications = Build.VERSION.SDK_INT < 33 ||
                    checkSelfPermission(
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED;

                boolean overlay = Settings.canDrawOverlays(MainActivity.this);

                PowerManager pm =
                    (PowerManager) getSystemService(POWER_SERVICE);

                boolean battery = Build.VERSION.SDK_INT < 23 ||
                    pm.isIgnoringBatteryOptimizations(getPackageName());

                boolean fullScreen = Build.VERSION.SDK_INT < 34 ||
                    getSystemService(NotificationManager.class)
                    .canUseFullScreenIntent();

                boolean callScreening = false;

                if (Build.VERSION.SDK_INT >= 29) {
                    RoleManager rm = getSystemService(RoleManager.class);

                    if (rm != null) {
                        callScreening =
                            rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING);
                    }
                }

                result.put("phone", phone);
                result.put("callLog", callLog);
                result.put("notifications", notifications);
                result.put("overlay", overlay);
                result.put("battery", battery);
                result.put("fullScreen", fullScreen);
                result.put("callScreening", callScreening);
                result.put("service", callScreening);

                return result.toString();

            } catch (Exception e) {
                return "{}";
            }
        }

        @JavascriptInterface
        public void openSetting(String key) {
            runOnUiThread(() -> {
                try {
                    Intent intent;

                    switch (key) {

                        case "notifications":
                            if (Build.VERSION.SDK_INT >= 33 &&
                                checkSelfPermission(
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) != PackageManager.PERMISSION_GRANTED) {

                                requestPermissions(
                                    new String[]{
                                        Manifest.permission.POST_NOTIFICATIONS
                                    }, 1001
                                );
                                return;
                            }

                            intent = new Intent(
                                Settings.ACTION_APP_NOTIFICATION_SETTINGS
                            );
                            intent.putExtra(
                                Settings.EXTRA_APP_PACKAGE,
                                getPackageName()
                            );
                            break;

                        case "overlay":
                            intent = new Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:" + getPackageName())
                            );
                            break;

                        case "battery":
                            intent = new Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:" + getPackageName())
                            );
                            break;

                        case "fullScreen":
                            if (Build.VERSION.SDK_INT >= 34) {
                                intent = new Intent(
                                    "android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT"
                                );
                                intent.setData(
                                    Uri.parse("package:" + getPackageName())
                                );
                            } else {
                                intent = new Intent(
                                    Settings.ACTION_APP_NOTIFICATION_SETTINGS
                                );
                                intent.putExtra(
                                    Settings.EXTRA_APP_PACKAGE,
                                    getPackageName()
                                );
                            }
                            break;

                        case "callerId":
                            if (Build.VERSION.SDK_INT >= 29) {
                                RoleManager rm =
                                    getSystemService(RoleManager.class);

                                if (rm != null &&
                                    rm.isRoleAvailable(
                                        RoleManager.ROLE_CALL_SCREENING
                                    )) {
                                    startActivity(
                                        rm.createRequestRoleIntent(
                                            RoleManager.ROLE_CALL_SCREENING
                                        )
                                    );
                                } else {
                                    openAppSettings();
                                }
                            } else {
                                openAppSettings();
                            }
                            return;

                        default:
                            openAppSettings();
                            return;
                    }

                    startActivity(intent);

                } catch (Exception e) {
                    openAppSettings();
                }
            });
        }

        private void openAppSettings() {
            Intent intent = new Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName())
            );
            startActivity(intent);
        }
    }
}
