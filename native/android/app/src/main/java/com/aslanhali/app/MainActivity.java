package com.aslanhali.app;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.ComponentName;
import android.net.Uri;
import android.provider.Settings;
import android.provider.CallLog;
import android.database.Cursor;
import android.os.Build;
import android.Manifest;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.app.role.RoleManager;
import android.os.PowerManager;
import android.app.NotificationManager;
import android.widget.Toast;

import org.json.JSONObject;
import org.json.JSONArray;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    private static final int PHONE_PERMISSION_REQUEST = 2001;
    private static final int CALL_SCREENING_REQUEST = 2002;

    private boolean openCallerIdAfterPermission = false;

    private static final String SMS_SENT = "com.aslanhali.app.SMS_SENT";

    private final android.content.BroadcastReceiver smsReceiver = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(android.content.Context context, Intent intent) {
            boolean ok = getResultCode() == RESULT_OK;
            // Uzun mesajda yalnızca son parça (ya da hata) bildirilir.
            if (ok && !intent.getBooleanExtra("last", true)) return;
            runJs("window.__smsResult&&window.__smsResult(" + ok + ","
                    + JSONObject.quote(String.valueOf(intent.getStringExtra("tag"))) + ")");
        }
    };

    /* ---------- Tüm izinler: sırayla ---------- */
    private static final int WIZARD_PERMISSIONS = 3100;
    private static final int WIZARD_SCREEN = 3101;
    private int wizardStep = -1;

    private void startPermissionWizard() {
        wizardStep = 0;
        nextPermissionStep();
    }

    private void nextPermissionStep() {
        if (wizardStep < 0 || isFinishing()) return;
        int step = wizardStep++;

        if (step == 0) {
            java.util.ArrayList<String> need = new java.util.ArrayList<>();
            String[] all = {
                    Manifest.permission.READ_PHONE_STATE,
                    Manifest.permission.READ_CALL_LOG,
                    Manifest.permission.READ_CONTACTS,
                    Manifest.permission.SEND_SMS,
                    Build.VERSION.SDK_INT >= 26 ? Manifest.permission.READ_PHONE_NUMBERS : null,
                    Build.VERSION.SDK_INT >= 33 ? Manifest.permission.POST_NOTIFICATIONS : null
            };
            for (String p : all) {
                if (p != null && !hasPermission(p)) need.add(p);
            }
            if (need.isEmpty()) nextPermissionStep();
            else requestPermissions(need.toArray(new String[0]), WIZARD_PERMISSIONS);
            return;
        }

        Uri me = Uri.parse("package:" + getPackageName());

        if (step == 1) {
            if (Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this)) { nextPermissionStep(); return; }
            askStep("Diğer uygulamaların üzerinde gösterme",
                    "Arama kartının görünmesi için açın, sonra geri dönün.",
                    new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, me));
            return;
        }

        if (step == 2) {
            if (Build.VERSION.SDK_INT >= 29) {
                RoleManager rm = getSystemService(RoleManager.class);
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)
                        && !rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
                    askStep("Arayan kimliği",
                            "Açılan pencerede Aslan Halı'yı seçin.",
                            rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING));
                    return;
                }
            }
            nextPermissionStep();
            return;
        }

        if (step == 3) {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (Build.VERSION.SDK_INT < 23 || pm.isIgnoringBatteryOptimizations(getPackageName())) { nextPermissionStep(); return; }
            askStep("Pil optimizasyonu",
                    "Uygulamanın arka planda kapatılmaması için izin verin.",
                    new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, me));
            return;
        }

        if (step == 4) {
            if (Build.VERSION.SDK_INT < 34
                    || getSystemService(NotificationManager.class).canUseFullScreenIntent()) { nextPermissionStep(); return; }
            askStep("Tam ekran bildirim",
                    "İzni açın, sonra geri dönün.",
                    new Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT", me));
            return;
        }

        if (step == 5) {
            if (isCardServiceEnabled()) { nextPermissionStep(); return; }
            askStep("Kilit ekranı müşteri kartı",
                    "Listeden 'Aslan Hali kilit ekrani karti'nı açın.\n\n"
                            + "'Kısıtlanmış ayar' uyarısı çıkarsa: Uygulama bilgisi > sağ üst ⋮ > "
                            + "Kısıtlanmış ayarlara izin ver. Sonra Ayarlar bölümünden tekrar deneyin.",
                    new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            return;
        }

        wizardStep = -1;
        runJs("window.__permDone&&window.__permDone()");
        showMessage("İzin adımları tamamlandı.");
    }

    private void askStep(String title, String text, Intent screen) {
        new android.app.AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(text)
                .setCancelable(false)
                .setPositiveButton("Aç", (d, w) -> {
                    try {
                        startActivityForResult(screen, WIZARD_SCREEN);
                    } catch (Exception e) {
                        showMessage("Ekran açılamadı: " + e.getMessage());
                        nextPermissionStep();
                    }
                })
                .setNegativeButton("Atla", (d, w) -> nextPermissionStep())
                .setNeutralButton("Uygulama bilgisi", (d, w) -> {
                    wizardStep--; // dönünce aynı adım yeniden sorulur
                    startActivityForResult(new Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + getPackageName())), WIZARD_SCREEN);
                })
                .show();
    }

    private boolean isCardServiceEnabled() {
        String on = Settings.Secure.getString(
                getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return on != null && on.contains("CardWindowService");
    }

    /* ---------- Bluetooth ---------- */
    private static final int BT_PERMISSION = 3200;
    private static final java.util.UUID SPP =
            java.util.UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private static final java.util.Map<String, android.bluetooth.BluetoothSocket> btSockets =
            new java.util.concurrent.ConcurrentHashMap<>();

    private boolean btAllowed() {
        return Build.VERSION.SDK_INT < 31
                || checkSelfPermission("android.permission.BLUETOOTH_CONNECT") == PackageManager.PERMISSION_GRANTED;
    }

    private void btClose(String addr) {
        android.bluetooth.BluetoothSocket s = btSockets.remove(addr);
        if (s != null) { try { s.close(); } catch (Exception ignored) {} }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        // İzin penceresi veya Bluetooth ayarından dönünce liste yenilenir.
        if (hasFocus) runJs("window.__btChanged&&window.__btChanged()");
    }

    private void runJs(String js) {
        if (getBridge() != null && getBridge().getWebView() != null) {
            getBridge().getWebView().post(() ->
                    getBridge().getWebView().evaluateJavascript(js, null));
        }
    }

    @Override
    public void onDestroy() {
        try { unregisterReceiver(smsReceiver); } catch (Exception ignored) {}
        super.onDestroy();
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getBridge().getWebView().addJavascriptInterface(
            new AndroidAslanBridge(),
            "AndroidAslan"
        );
        handleCallerIntent(getIntent());

        // SMS gönderim sonucunu uygulamaya bildir.
        android.content.IntentFilter smsFilter = new android.content.IntentFilter(SMS_SENT);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(smsReceiver, smsFilter, android.content.Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(smsReceiver, smsFilter);
        }

        // İlk açılışta bütün izinler sırayla istenir.
        SharedPreferences first = getSharedPreferences("AslanSetup", MODE_PRIVATE);
        if (!first.getBoolean("wizardShown", false)) {
            first.edit().putBoolean("wizardShown", true).apply();
            startPermissionWizard();
        }
    }

    // Android geri tuşunu önce uygulamanın kendi ekran geçmişine yönlendir.
    @Override
    public void onBackPressed() {
        if (getBridge() == null || getBridge().getWebView() == null) {
            super.onBackPressed();
            return;
        }

        getBridge().getWebView().evaluateJavascript(
            "(function(){try{return !!(window.__appBack && window.__appBack());}catch(e){return false;}})()",
            value -> {
                if (!"true".equals(value)) {
                    MainActivity.super.onBackPressed();
                }
            }
        );
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleCallerIntent(intent);
    }

    private void handleCallerIntent(Intent intent) {
        if (intent == null || !intent.hasExtra("caller_number")) return;
        final String phone = intent.getStringExtra("caller_number");
        if (phone == null || phone.trim().isEmpty()) return;
        intent.removeExtra("caller_number");
        intent.removeExtra("caller_registered");
        final String safePhone = JSONObject.quote(phone);
        final String action = intent.getStringExtra("aslan_action");
        final String customerId = intent.getStringExtra("customer_id");
        final String orderId = intent.getStringExtra("order_id");
        final String safeAction = JSONObject.quote(action == null ? "" : action);
        final String safeCustomerId = JSONObject.quote(customerId == null ? "" : customerId);
        final String safeOrderId = JSONObject.quote(orderId == null ? "" : orderId);
        Handler handler = new Handler(Looper.getMainLooper());
        final int[] attempts = {0};
        Runnable dispatch = new Runnable() {
            @Override public void run() {
                if (isFinishing() || isDestroyed()) return;
                if (getBridge() == null || getBridge().getWebView() == null) {
                    if (++attempts[0] < 60) handler.postDelayed(this, 100);
                    return;
                }
                getBridge().getWebView().evaluateJavascript(
                    "(function(){if(!window.__aslanCallerReady)return false;window.dispatchEvent(new CustomEvent('aslanIncomingCaller',{detail:{phone:" + safePhone + ",action:" + safeAction + ",customerId:" + safeCustomerId + ",orderId:" + safeOrderId + "}}));return true;})()",
                    value -> {
                        if (!"true".equals(value) && ++attempts[0] < 60) handler.postDelayed(this, 100);
                    }
                );
            }
        };
        handler.post(dispatch);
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
            android.util.Log.e("AslanHali", "Service check error", e);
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

        if (requestCode == WIZARD_PERMISSIONS) {
            nextPermissionStep();
        }

        if (requestCode == 3003) {
            runJs("window.__smsPermission&&window.__smsPermission()");
        }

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
                showMessage("Telefon izinleri verilmedi.");
            }
        } else if (requestCode == 3001) {
            showMessage(grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED
                ? "Çağrı geçmişi izni etkinleştirildi."
                : "Çağrı geçmişi izni verilmedi.");
        }
    }

    private void openCallerIdRole() {
        if (Build.VERSION.SDK_INT < 29) {
            showMessage("Android 10 veya üzeri gerekiyor.");
            return;
        }

        try {
            RoleManager rm = getSystemService(RoleManager.class);

            if (rm == null) {
                showMessage("RoleManager bulunamadi.");
                return;
            }

            if (!rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                showMessage("Call Screening bu cihazda kullanilamiyor.");
                return;
            }

            if (rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
                showMessage("Arayan kimligi zaten etkin.");
                return;
            }

            if (!isScreeningServiceRegistered()) {
                showMessage("Aslan Hali arama servisi APK icinde bulunamadi.");
                return;
            }

            Intent intent = rm.createRequestRoleIntent(
                RoleManager.ROLE_CALL_SCREENING
            );

            startActivityForResult(intent, CALL_SCREENING_REQUEST);

        } catch (Exception e) {
            showMessage("Rol hatasi: " + e.getMessage());
        }
    }

    @Override
    protected void onActivityResult(
        int requestCode,
        int resultCode,
        Intent data
    ) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == WIZARD_SCREEN) {
            nextPermissionStep();
            return;
        }

        if (requestCode == CALL_SCREENING_REQUEST) {
            if (Build.VERSION.SDK_INT >= 29) {
                RoleManager rm = getSystemService(RoleManager.class);

                if (rm != null &&
                    rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
                    showMessage("Arayan kimligi etkinlestirildi.");
                } else {
                    showMessage("Arayan kimligi rolu verilmedi.");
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

    // Arama kartı hızlı bulsun diye her müşteri ayrı satıra yazılır: numara<TAB>bilgi
    private void saveCallerIndex(JSONArray customers) throws java.io.IOException {
        java.io.File tmp = new java.io.File(getFilesDir(), "caller_index.tmp");

        try (java.io.Writer w = new java.io.BufferedWriter(
                new java.io.OutputStreamWriter(
                        new java.io.FileOutputStream(tmp), "UTF-8"))) {
            for (int i = 0; i < customers.length(); i++) {
                JSONObject c = customers.optJSONObject(i);
                if (c == null) continue;

                String d = c.optString("phone").replaceAll("[^0-9]", "");
                if (d.isEmpty()) continue;
                if (d.length() > 10) d = d.substring(d.length() - 10);

                w.write(d + "\t" + c.toString() + "\n");
            }
        }

        if (!tmp.renameTo(new java.io.File(getFilesDir(), "caller_index.txt"))) {
            throw new java.io.IOException("caller index rename failed");
        }

        // Eski büyük liste artık gerekmiyor; ayar dosyası küçük kalsın.
        getSharedPreferences("AslanCallerId", MODE_PRIVATE)
                .edit().remove("customers").apply();
    }

    public class AndroidAslanBridge {

        /* Mesajı WhatsApp Business'ta açar; yüklü değilse normal WhatsApp'ta. */
        @JavascriptInterface
        public boolean openWhatsApp(String phone, String text) {
            Uri uri = Uri.parse("whatsapp://send?phone=" + Uri.encode(phone) + "&text=" + Uri.encode(text));
            for (String pkg : new String[]{"com.whatsapp.w4b", "com.whatsapp"}) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri).setPackage(pkg));
                    return true;
                } catch (Exception ignored) {}
            }
            return false;
        }

        /* ---------- Bluetooth: telefonda eşleştirilmiş cihazlar ---------- */
        @JavascriptInterface
        public String btList() {
            JSONObject out = new JSONObject();
            JSONArray list = new JSONArray();
            try {
                android.bluetooth.BluetoothAdapter a = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
                boolean perm = btAllowed();
                out.put("supported", a != null);
                out.put("perm", perm);
                out.put("on", a != null && perm && a.isEnabled());
                if (a != null && perm) {
                    for (android.bluetooth.BluetoothDevice d : a.getBondedDevices()) {
                        JSONObject o = new JSONObject();
                        android.bluetooth.BluetoothSocket s = btSockets.get(d.getAddress());
                        o.put("name", d.getName() == null ? "Adsız cihaz" : d.getName());
                        o.put("addr", d.getAddress());
                        o.put("connected", s != null && s.isConnected());
                        list.put(o);
                    }
                }
                out.put("devices", list);
            } catch (Exception ignored) {}
            return out.toString();
        }

        @JavascriptInterface
        public void btPermission() {
            runOnUiThread(() -> {
                if (!btAllowed()) requestPermissions(
                        new String[]{"android.permission.BLUETOOTH_CONNECT"}, BT_PERMISSION);
            });
        }

        @JavascriptInterface
        public void btSettings() {
            runOnUiThread(() -> {
                try { startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); }
                catch (Exception e) { showMessage("Bluetooth ayarı açılamadı."); }
            });
        }

        @JavascriptInterface
        public void btConnect(final String addr) {
            new Thread(() -> {
                String error = "";
                android.bluetooth.BluetoothSocket s = null;
                try {
                    btClose(addr);
                    android.bluetooth.BluetoothDevice d = android.bluetooth.BluetoothAdapter
                            .getDefaultAdapter().getRemoteDevice(addr);
                    s = d.createRfcommSocketToServiceRecord(SPP);
                    try {
                        s.connect();
                    } catch (Exception first) {
                        try { s.close(); } catch (Exception ignored) {}
                        s = d.createInsecureRfcommSocketToServiceRecord(SPP);
                        s.connect();
                    }
                    btSockets.put(addr, s);
                } catch (Exception e) {
                    if (s != null) { try { s.close(); } catch (Exception ignored) {} }
                    error = String.valueOf(e.getMessage());
                }
                runJs("window.__btResult&&window.__btResult(" + JSONObject.quote(addr) + ","
                        + error.isEmpty() + "," + JSONObject.quote(error) + ")");
            }).start();
        }

        @JavascriptInterface
        public void btDisconnect(String addr) {
            btClose(addr);
        }

        @JavascriptInterface
        public void btSend(final String addr, final String base64) {
            new Thread(() -> {
                boolean ok = false;
                try {
                    android.bluetooth.BluetoothSocket s = btSockets.get(addr);
                    java.io.OutputStream os = s.getOutputStream();
                    os.write(android.util.Base64.decode(base64, android.util.Base64.DEFAULT));
                    os.flush();
                    ok = true;
                } catch (Exception e) {
                    btClose(addr);
                }
                runJs("window.__btSent&&window.__btSent(" + ok + ")");
            }).start();
        }

        // Otomatik SMS: izin durumu ve telefondaki hatlar
        @JavascriptInterface
        public String smsStatus() {
            JSONObject out = new JSONObject();
            JSONArray sims = new JSONArray();
            try {
                out.put("permission", hasPermission(Manifest.permission.SEND_SMS));
                if (Build.VERSION.SDK_INT >= 22 && hasPermission(Manifest.permission.READ_PHONE_STATE)) {
                    android.telephony.SubscriptionManager sm = (android.telephony.SubscriptionManager)
                            getSystemService(TELEPHONY_SUBSCRIPTION_SERVICE);
                    java.util.List<android.telephony.SubscriptionInfo> list = sm.getActiveSubscriptionInfoList();
                    if (list != null) {
                        for (android.telephony.SubscriptionInfo info : list) {
                            sims.put(new JSONObject()
                                    .put("id", info.getSubscriptionId())
                                    .put("name", "SIM " + (info.getSimSlotIndex() + 1) + " · " + info.getDisplayName()));
                        }
                    }
                }
                out.put("sims", sims);
            } catch (Exception e) {
                android.util.Log.e("AslanHali", "SIM bilgisi okunamadı", e);
                try { out.put("sims", sims); } catch (Exception ignored) {}
            }
            return out.toString();
        }

        @JavascriptInterface
        public void requestSmsPermission() {
            runOnUiThread(() -> requestPermissions(
                    new String[]{Manifest.permission.SEND_SMS}, 3003));
        }

        // Dönüş: "ok" (gönderime verildi), "izin" veya hata metni
        @JavascriptInterface
        public String sendSms(String phone, String message, String subId, String tag) {
            if (!hasPermission(Manifest.permission.SEND_SMS)) return "izin";
            try {
                android.telephony.SmsManager sms = (subId != null && !subId.isEmpty() && Build.VERSION.SDK_INT >= 22)
                        ? android.telephony.SmsManager.getSmsManagerForSubscriptionId(Integer.parseInt(subId))
                        : android.telephony.SmsManager.getDefault();

                java.util.ArrayList<String> parts = sms.divideMessage(message);
                java.util.ArrayList<android.app.PendingIntent> sent = new java.util.ArrayList<>();
                int code = (int) (System.currentTimeMillis() & 0xffffff);

                for (int i = 0; i < parts.size(); i++) {
                    Intent result = new Intent(SMS_SENT)
                            .setPackage(getPackageName())
                            .putExtra("tag", tag)
                            .putExtra("last", i == parts.size() - 1);
                    sent.add(android.app.PendingIntent.getBroadcast(
                            MainActivity.this, code + i, result,
                            android.app.PendingIntent.FLAG_ONE_SHOT
                                    | (Build.VERSION.SDK_INT >= 23 ? android.app.PendingIntent.FLAG_IMMUTABLE : 0)));
                }

                sms.sendMultipartTextMessage(phone, null, parts, sent, null);
                return "ok";
            } catch (Exception e) {
                android.util.Log.e("AslanHali", "SMS gönderilemedi", e);
                return String.valueOf(e.getMessage());
            }
        }

        @JavascriptInterface
        public void setCallerData(String dataJson) {
            try {
                JSONObject data = new JSONObject(dataJson);
                JSONArray customers = data.optJSONArray("customers");
                JSONArray orders = data.optJSONArray("orders");
                if (customers == null || orders == null) {
                    throw new IllegalArgumentException("customers/orders missing");
                }
                SharedPreferences prefs = getSharedPreferences("AslanCallerId", MODE_PRIVATE);
                prefs.edit()
                    .putString("orders", orders.toString())
                    .apply();
                saveCallerIndex(customers);
            } catch (Exception e) {
                android.util.Log.e("AslanHali", "Caller data sync error", e);
            }
        }

        @JavascriptInterface
        public void setCustomers(String customersJson) {
            try {
                // Only accept valid JSON arrays; don't overwrite saved data on bad input.
                JSONArray customers = new JSONArray(customersJson);
                saveCallerIndex(customers);
            } catch (Exception e) {
                android.util.Log.e(
                    "AslanHali",
                    "Customer sync error",
                    e
                );
            }
        }

        @JavascriptInterface
        public void requestCallLogPermission() {
            runOnUiThread(() -> {
                if (hasPermission(Manifest.permission.READ_CALL_LOG)) {
                    return;
                }
                requestPermissions(
                    new String[]{Manifest.permission.READ_CALL_LOG},
                    3001
                );
            });
        }

        @JavascriptInterface
        public String getCallLog() {
            JSONObject result = new JSONObject();
            JSONArray calls = new JSONArray();
            try {
                if (!hasPermission(Manifest.permission.READ_CALL_LOG)) {
                    result.put("permission", false);
                    result.put("calls", calls);
                    return result.toString();
                }

                long cutoff = System.currentTimeMillis() - (48L * 60L * 60L * 1000L);
                String[] projection = {
                    CallLog.Calls._ID,
                    CallLog.Calls.NUMBER,
                    CallLog.Calls.DATE,
                    CallLog.Calls.TYPE,
                    CallLog.Calls.CACHED_NAME,
                    CallLog.Calls.DURATION
                };
                String selection = CallLog.Calls.DATE + " >= ?";
                String[] selectionArgs = { String.valueOf(cutoff) };
                String sortOrder = CallLog.Calls.DATE + " DESC";

                try (Cursor cursor = getContentResolver().query(
                    CallLog.Calls.CONTENT_URI,
                    projection,
                    selection,
                    selectionArgs,
                    sortOrder
                )) {
                    if (cursor != null) {
                        int idCol = cursor.getColumnIndex(CallLog.Calls._ID);
                        int numberCol = cursor.getColumnIndex(CallLog.Calls.NUMBER);
                        int dateCol = cursor.getColumnIndex(CallLog.Calls.DATE);
                        int typeCol = cursor.getColumnIndex(CallLog.Calls.TYPE);
                        int nameCol = cursor.getColumnIndex(CallLog.Calls.CACHED_NAME);
                        int durationCol = cursor.getColumnIndex(CallLog.Calls.DURATION);
                        while (cursor.moveToNext()) {
                            int type = cursor.getInt(typeCol);
                            String direction;
                            if (type == CallLog.Calls.INCOMING_TYPE) direction = "gelen";
                            else if (type == CallLog.Calls.OUTGOING_TYPE) direction = "giden";
                            else if (type == CallLog.Calls.MISSED_TYPE ||
                                     type == CallLog.Calls.REJECTED_TYPE ||
                                     type == CallLog.Calls.BLOCKED_TYPE) direction = "cevapsiz";
                            else continue;

                            JSONObject item = new JSONObject();
                            item.put("id", cursor.getString(idCol));
                            item.put("phone", cursor.getString(numberCol) == null ? "" : cursor.getString(numberCol));
                            item.put("at", cursor.getLong(dateCol));
                            item.put("dir", direction);
                            item.put("name", nameCol >= 0 && !cursor.isNull(nameCol) ? cursor.getString(nameCol) : "");
                            item.put("duration", durationCol >= 0 ? cursor.getLong(durationCol) : 0);
                            calls.put(item);
                        }
                    }
                }
                result.put("permission", true);
                result.put("deviceId", Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID));
                result.put("calls", calls);
            } catch (Exception e) {
                android.util.Log.e("AslanHali", "Call log read error", e);
                try { result.put("error", e.getMessage() == null ? "read_error" : e.getMessage()); } catch (Exception ignored) {}
                try { result.put("permission", hasPermission(Manifest.permission.READ_CALL_LOG)); result.put("calls", calls); } catch (Exception ignored) {}
            }
            return result.toString();
        }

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
                    RoleManager rm = getSystemService(RoleManager.class);

                    if (rm != null) {
                        roleAvailable = rm.isRoleAvailable(
                            RoleManager.ROLE_CALL_SCREENING
                        );

                        callScreening = rm.isRoleHeld(
                            RoleManager.ROLE_CALL_SCREENING
                        );
                    }
                }

                boolean service = isScreeningServiceRegistered();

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
                result.put("sms", hasPermission(Manifest.permission.SEND_SMS));
                result.put("accessibility", isCardServiceEnabled());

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
                        case "all":
                            startPermissionWizard();
                            return;

                        case "sms":
                            if (hasPermission(Manifest.permission.SEND_SMS)) {
                                openAppSettings();
                            } else {
                                requestPermissions(new String[]{Manifest.permission.SEND_SMS}, 3003);
                            }
                            return;

                        case "accessibility":
                            intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
                            break;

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
                    showMessage("Ayar acilamadi: " + e.getMessage());
                    openAppSettings();
                }
            });
        }
    }
}
