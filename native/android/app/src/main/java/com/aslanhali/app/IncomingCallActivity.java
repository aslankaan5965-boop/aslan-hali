package com.aslanhali.app;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Button;
import org.json.JSONArray;
import org.json.JSONObject;

public class IncomingCallActivity extends Activity {
    private String phone="";
    private JSONObject customer;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED |
            WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Color.rgb(25,28,25));
        getWindow().setNavigationBarColor(Color.rgb(25,28,25));
        phone=getIntent().getStringExtra("caller_number"); if(phone==null)phone="";
        customer=findCustomer(phone); buildCard();
    }
    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i); setIntent(i); phone=i.getStringExtra("caller_number");
        if(phone==null)phone=""; customer=findCustomer(phone); buildCard();
    }
    private void buildCard() {
        boolean known=customer!=null;
        LinearLayout card=new LinearLayout(this); card.setOrientation(1);
        card.setPadding(dp(22),dp(22),dp(22),dp(18)); card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(shape(Color.WHITE,dp(20)));
        TextView brand=txt("ASLAN HALI",13,0xFF98752D,true); brand.setLetterSpacing(.12f); card.addView(brand);
        TextView name=txt(known?customer.optString("name","Kayıtlı Müşteri"):"YENİ MÜŞTERİ",23,0xFF202420,true);
        name.setGravity(Gravity.CENTER); LinearLayout.LayoutParams p=full(); p.topMargin=dp(12); card.addView(name,p);
        TextView num=txt(phone,18,Color.DKGRAY,false); num.setGravity(Gravity.CENTER); p=full(); p.topMargin=dp(7); card.addView(num,p);
        info(card,"DURUM",known?"Kayıtlı müşteri":"Bu numara kayıtlı değil");
        if(known) {
            info(card,"ADRES",customer.optString("addr","Adres kayıtlı değil"));
            info(card,"NOT",customer.optString("note","Not yok"));
        } else info(card,"SİPARİŞ","Müşteri kaydı bulunamadı");
        Button main=button(known?"MÜŞTERİYİ AÇ":"KAYIT OLUŞTUR");
        main.setOnClickListener(v->openMain(true)); card.addView(main,full());
        Button msg=button("MESAJ"); p=full(); p.topMargin=dp(7); msg.setOnClickListener(v->openMain(false)); card.addView(msg,p);
        Button close=new Button(this); close.setText("KAPAT"); close.setOnClickListener(v->finish()); card.addView(close,full());
        LinearLayout backdrop=new LinearLayout(this); backdrop.setGravity(Gravity.CENTER);
        backdrop.setPadding(dp(16),dp(16),dp(16),dp(16)); backdrop.setBackgroundColor(0x99000000);
        backdrop.addView(card,full()); setContentView(backdrop);
    }
    private void openMain(boolean form) {
        Intent i=getPackageManager().getLaunchIntentForPackage(getPackageName());
        if(i!=null){ i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
            i.putExtra("caller_number",phone); i.putExtra("open_customer_form",form); startActivity(i); }
        finish();
    }
    private JSONObject findCustomer(String s) {
        try {
            JSONArray a=new JSONArray(getSharedPreferences("AslanCallerId",MODE_PRIVATE).getString("customers","[]"));
            String k=key(s);
            for(int n=0;n<a.length();n++){ JSONObject c=a.optJSONObject(n); if(c!=null&&k.equals(key(c.optString("phone",""))))return c; }
        } catch(Exception e){android.util.Log.e("AslanHali","Customer lookup error",e);}
        return null;
    }
    private String key(String s){if(s==null)return "";String d=s.replaceAll("[^0-9]","");return d.length()>10?d.substring(d.length()-10):d;}
    private void info(LinearLayout root,String label,String value){
        TextView t=txt(label+"\n"+value,14,0xFF373B37,false); t.setPadding(dp(11),dp(9),dp(11),dp(9));
        t.setBackground(shape(0xFFF2F0EB,dp(9))); LinearLayout.LayoutParams p=full();p.topMargin=dp(8);root.addView(t,p);
    }
    private TextView txt(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    private Button button(String s){Button b=new Button(this);b.setText(s);b.setTextColor(Color.WHITE);b.setAllCaps(false);b.setBackground(shape(0xFF245D39,dp(10)));return b;}
    private GradientDrawable shape(int c,int r){GradientDrawable d=new GradientDrawable();d.setColor(c);d.setCornerRadius(r);return d;}
    private LinearLayout.LayoutParams full(){return new LinearLayout.LayoutParams(-1,-2);}
    private int dp(int v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
}