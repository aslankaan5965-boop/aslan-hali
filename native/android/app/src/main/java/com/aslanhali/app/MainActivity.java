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
        public void openSetting(String key) {

            runOnUiThread(new Runnable() {
                @Override
                public void run() {

                    try {

                        Intent intent;

                        if ("notifications".equals(key)) {
                            if (Build.VERSION.SDK_INT >= 33 &&
                                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                                != PackageManager.PERMISSION_GRANTED) {

                                requestPermissions(
                                    new String[]{Manifest.permission.POST_NOTIFICATIONS},
                                    1001
                                );
                                return;
                            }

                            intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                            intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                            startActivity(intent);
                            return;
                        }

                        switch (key) {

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
                                    intent.setData(Uri.parse("package:" + getPackageName()));
                                } else {
                                    intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                                    intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                                }
                                break;

                            case "callerId":
                                if (Build.VERSION.SDK_INT >= 29) {
                                    RoleManager roleManager = getSystemService(RoleManager.class);

                                    if (roleManager != null &&
                                        roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                                        startActivity(
                                            roleManager.createRequestRoleIntent(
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
                                intent = new Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + getPackageName())
                                );
                                break;
                        }

                        startActivity(intent);

                    } catch (Exception e) {
                        e.printStackTrace();
                        openAppSettings();
                    }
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
