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
import android.telecom.CallScreeningService;
import android.widget.Toast;

import org.json.JSONObject;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    private static final int PHONE_PERMISSION_REQUEST = 2001;
    private static final int CALL_SCREENING_REQUEST = 2002;

    private boolean openCallerIdAfterPermission = false;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getBridge().getWebView().addJavascriptInterface(
            new AndroidAslanBridge(),
            "AndroidAslan"
        );
    }

    private boolean hasPermission(String permission) {
        return checkSelfPermission(permission)
            == PackageManager.PERMISSION_GRANTED;
    }

    private void showMessage(String message) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_LONG
        ).show();
    }

    private boolean isScreeningServiceRegistered() {
        try {
            Intent intent = new Intent(
                CallScreeningService.SERVICE_INTERFACE
            );

            intent.setPackage(getPackageName());

            android.content.pm.ResolveInfo info =
                getPackageManager().resolveService(
                    intent,
                    PackageManager.MATCH_DEFAULT_ONLY
                );

            return info != null &&
                info.serviceInfo != null &&
                "android.permission.BIND_SCREENING_SERVICE".equals(
                    info.serviceInfo.permission
                );

        } catch (Exception e) {
            return false;
        }
    }

    private void requestPhonePermissions() {

        java.util.ArrayList<String> permissions =
            new java.util.ArrayList<>();

        if (!hasPermission(Manifest.permission.READ_PHONE_STATE)) {
            permissions.add(Manifest.permission.READ_PHONE_STATE);
        }

        if (!hasPermission(Manifest.permission.READ_CALL_LOG)) {
            permissions.add(Manifest.permission.READ_CALL_LOG);
        }

        if (!hasPermission(Manifest.permission.READ_CONTACTS)) {
            permissions.add(Manifest.permission.READ_CONTACTS);
        }

        if (Build.VERSION.SDK_INT >= 26 &&
            !hasPermission(Manifest.permission.READ_PHONE_NUMBERS)) {
            permissions.add(Manifest.permission.READ_PHONE_NUMBERS);
        }

        if (!permissions.isEmpty()) {
            requestPermissions(
                permissions.toArray(new String[0]),
                PHONE_PERMISSION_REQUEST
            );
        } else {
            openCallerIdRole();
        }
    }

    @Override
    public void onRequestPermissionsResult(
        int requestCode,
        String[] permissions,
        int[] grantResults
    ) {
        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        );

        if (requestCode == PHONE_PERMISSION_REQUEST) {

            boolean allGranted = grantResults.length > 0;

            for (int result : grantResults) {
                if (result != PackageManager.PERMISSION_GRANTED) {
                    allGranted = false;
                    break;
                }
            }

            if (allGranted && openCallerIdAfterPermission) {
                openCallerIdAfterPermission = false;
                openCallerIdRole();
            } else {
                openCallerIdAfterPermission = false;

                showMessage(
                    "Gerekli telefon izinleri verilmedi."
                );
            }
        }
    }

    private void openCallerIdRole() {

        if (Build.VERSION.SDK_INT < 29) {
            showMessage(
                "Call Screening için Android 10 veya üzeri gerekiyor."
            );
            return;
        }

        try {

            RoleManager rm = getSystemService(RoleManager.class);

            if (rm == null) {
                showMessage("Android RoleManager bulunamadı.");
                return;
            }

            boolean available =
                rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING);

            if (!available) {
                showMessage(
                    "Bu telefonda Call Screening rolü kullanılamıyor."
                );
                return;
            }

            boolean held =
                rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING);

            if (held) {
                showMessage(
                    "Aslan Halı arayan kimliği rolü zaten etkin."
                );
                return;
            }

            boolean serviceRegistered =
                isScreeningServiceRegistered();

            if (!serviceRegistered) {
                showMessage(
                    "HATA: Android Aslan Halı arama servisini bulamıyor. Manifest kaydı kontrol edilmeli."
                );
                return;
            }

            Intent intent = rm.createRequestRoleIntent(
                RoleManager.ROLE_CALL_SCREENING
            );

            startActivityForResult(
                intent,
                CALL_SCREENING_REQUEST
            );

        } catch (Exception e) {

            showMessage(
                "Rol açma hatası: " + e.getClass().getSimpleName()
                + " - " + e.getMessage()
            );
        }
    }

    @Override
    protected void onActivityResult(
        int requestCode,
        int resultCode,
        Intent data
    ) {
        super.onActivityResult(
            requestCode,
            resultCode,
            data
        );

        if (requestCode == CALL_SCREENING_REQUEST) {

            if (Build.VERSION.SDK_INT >= 29) {

                RoleManager rm =
                    getSystemService(RoleManager.class);

                if (rm != null &&
                    rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {

                    showMessage(
                        "Aslan Halı arayan kimliği başarıyla etkinleştirildi."
                    );

                } else {

                    showMessage(
                        "Arayan kimliği rolü henüz verilmedi."
                    );
                }
            }
        }
    }

    private void openAppSettings() {
        Intent intent = new Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:" + getPackageName())
        );

        startActivity(intent);
    }

    public class AndroidAslanBridge {

        @JavascriptInterface
        public String getStatus() {

            try {

                JSONObject result = new JSONObject();

                boolean phone = hasPermission(
                    Manifest.permission.READ_PHONE_STATE
                );

                boolean callLog = hasPermission(
                    Manifest.permission.READ_CALL_LOG
                );

                boolean contacts = hasPermission(
                    Manifest.permission.READ_CONTACTS
                );

                boolean phoneNumbers = Build.VERSION.SDK_INT < 26 ||
                    hasPermission(Manifest.permission.READ_PHONE_NUMBERS);

                boolean notifications = Build.VERSION.SDK_INT < 33 ||
                    hasPermission(Manifest.permission.POST_NOTIFICATIONS);

                boolean overlay =
                    Settings.canDrawOverlays(MainActivity.this);

                PowerManager pm =
                    (PowerManager) getSystemService(POWER_SERVICE);

                boolean battery = Build.VERSION.SDK_INT < 23 ||
                    pm.isIgnoringBatteryOptimizations(getPackageName());

                boolean fullScreen = Build.VERSION.SDK_INT < 34 ||
                    getSystemService(NotificationManager.class)
                    .canUseFullScreenIntent();

                boolean callScreening = false;
                boolean roleAvailable = false;

                if (Build.VERSION.SDK_INT >= 29) {

                    RoleManager rm =
                        getSystemService(RoleManager.class);

                    if (rm != null) {

                        roleAvailable =
                            rm.isRoleAvailable(
                                RoleManager.ROLE_CALL_SCREENING
                            );

                        callScreening =
                            rm.isRoleHeld(
                                RoleManager.ROLE_CALL_SCREENING
                            );
                    }
                }

                boolean service =
                    isScreeningServiceRegistered();

                result.put("phone", phone);
                result.put("callLog", callLog);
                result.put("contacts", contacts);
                result.put("phoneNumbers", phoneNumbers);
                result.put("notifications", notifications);
                result.put("overlay", overlay);
                result.put("battery", battery);
                result.put("fullScreen", fullScreen);
                result.put("callScreening", callScreening);
                result.put("roleAvailable", roleAvailable);
                result.put("service", service);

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

                        case "callerId":

                            openCallerIdAfterPermission = true;
                            requestPhonePermissions();
                            return;

                        case "notifications":

                            if (Build.VERSION.SDK_INT >= 33 &&
                                !hasPermission(
                                    Manifest.permission.POST_NOTIFICATIONS
                                )) {

                                requestPermissions(
                                    new String[]{
                                        Manifest.permission.POST_NOTIFICATIONS
                                    },
                                    1001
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

                        default:

                            openAppSettings();
                            return;
                    }

                    startActivity(intent);

                } catch (Exception e) {

                    showMessage(
                        "Ayar açılamadı: " + e.getMessage()
                    );

                    openAppSettings();
                }
            });
        }
    }
}
