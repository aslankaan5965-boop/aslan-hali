package com.aslanhali.app;

import android.telecom.Call;
import android.telecom.CallScreeningService;
import android.content.SharedPreferences;
import android.content.Context;
import android.net.Uri;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

public class CallScreeningService extends android.telecom.CallScreeningService {

    @Override
    public void onScreenCall(Call.Details details) {

        try {
            String phone = "";

            Uri handle = details.getHandle();

            if (handle != null) {
                phone = handle.getSchemeSpecificPart();
            }

            long callTime = System.currentTimeMillis();

            SharedPreferences prefs = getSharedPreferences(
                "AslanCallHistory",
                Context.MODE_PRIVATE
            );

            String oldData = prefs.getString("calls", "[]");

            JSONArray calls = new JSONArray(oldData);

            JSONObject call = new JSONObject();
            call.put("phone", phone);
            call.put("direction", "incoming");
            call.put("time", callTime);

            calls.put(call);

            prefs.edit()
                .putString("calls", calls.toString())
                .apply();

        } catch (Exception e) {
            e.printStackTrace();
        }

        CallResponse response = new CallResponse.Builder()
            .setDisallowCall(false)
            .setRejectCall(false)
            .setSkipCallLog(false)
            .setSkipNotification(false)
            .build();

        respondToCall(details, response);
    }
}
