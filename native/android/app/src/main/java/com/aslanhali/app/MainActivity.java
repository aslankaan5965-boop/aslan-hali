package com.aslanhali.app;

import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.content.Intent;
import android.content.ComponentName;
import android.net.Uri;
import android.provider.Settings;
import android.os.Build;
import android.Manifest;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.app.role.RoleManager;
import android.os.PowerManager;
import android.app.NotificationManager;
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
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private boolean isScreeningServiceRegistered() {
        try {
            ComponentName component = new ComponentName(
                this,
                com.aslanhali.app.CallScreeningService.class
            );

            ServiceInfo info = getPackageManager().getServiceInfo(
                component,
                0
            );

            return info != null
                && info.enabled
                && info.exported
                && "android.permission.BIND_SCREENING_SERVICE"
                    .equals(info.permission);

        } catch (Exception e) {
            android.util.Log.e(
                "AslanHali",
                "Servis kontrol hatası",
                e
            );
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
                showMessage("Gerekli telefon izinleri verilmedi.");
            }
        }
    }

    private void openCallerIdRole() {

        if (Build.VERSION.SDK_INT < 29) {
            showMessage("Call Screening için Android 10 veya üzeri gerekiyor.");
            return;
        }

        try {
            RoleManager rm = getSystemService(RoleManager.class);

            if (rm == null) {
                showMessage("Android rol yöneticisi bulunamadı.");
                return;
            }

            if (!rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                showMessage("Bu cihaz Call Screening rolünü desteklemiyor.");
                return;
            }

            if (rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
                showMessage("Aslan Halı arayan kimliği zaten etkin.");
                return;
            }

            if (!isScreeningServiceRegistered()) {
                showMessage("As
