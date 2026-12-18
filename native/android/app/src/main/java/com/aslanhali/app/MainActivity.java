package com.aslanhali.app;

import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.os.Build;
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

    private class AndroidAslanBridge {

        @JavascriptInterface
        public void openSetting(String key) {

            runOnUiThread(() -> {

                Intent intent = new Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())
                );

                try {

                    switch (key) {

                        case "notifications":
                            if (Build.VERSION.SDK_INT >= 26) {
                                intent = new Intent(
                                    Settings.ACTION_APP_NOTIFICATION_SETTINGS
                                ).putExtra(
                                    Settings.EXTRA_APP_PACKAGE,
                                    getPackageName()
                                );
                            }
                            break;

                        case "overlay":
                            if (Build.VERSION.SDK_INT >= 23) {
                                intent = new Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:" + getPackageName())
                                );
                            }
                            break;

                        case "battery":
                            if (Build.VERSION.SDK_INT >= 23) {
                                intent = new Intent(
                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:" + getPackageName())
                                );
                            }
                            break;

                        case "fullScreen":
                            if (Build.VERSION.SDK_INT >= 34) {
                                intent = new Intent(
                                    "android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT"
                                ).setData(
                                    Uri.parse("package:" + getPackageName())
                                );
                            } else if (Build.VERSION.SDK_INT >= 26) {
                                intent = new Intent(
                                    Settings.ACTION_APP_NOTIFICATION_SETTINGS
                                ).putExtra(
                                    Settings.EXTRA_APP_PACKAGE,
                                    getPackageName()
                                );
                            }
                            break;

                        case "callerId":
                            intent = new Intent(
                                Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS
                            );
                            break;

                        case "appPermissions":
                        default:
                            intent = new Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + getPackageName())
                            );
                            break;
                    }

                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(intent);

                } catch (Exception e) {

                    try {
                        Intent fallback = new Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + getPackageName())
                        );

                        fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(fallback);

                    } catch (Exception ignored) {
                    }
                }
            });
        }
    }
}
