package com.ciater.netmeter;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private static final int REQ_NOTIF = 1;
    private SharedPreferences prefs;
    private Switch toggle;
    private float density;

    private final CompoundButton.OnCheckedChangeListener listener = (b, on) -> {
        if (on) enable(); else disable();
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences(NetMeterService.PREFS, MODE_PRIVATE);
        density = getResources().getDisplayMetrics().density;
        int text = getColor(R.color.text);
        int sub = getColor(R.color.subtext);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(56), dp(24), dp(24));
        root.setBackgroundColor(getColor(R.color.bg));

        TextView title = label("Cebong Netmeter", 28, text);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title, lp(0));
        root.addView(label("Kecepatan unduh (baris atas) dan unggah (baris bawah) tampil real-time di statusbar.", 15, sub), lp(8));

        toggle = new Switch(this);
        toggle.setText("Aktifkan meter");
        toggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        toggle.setTextColor(text);
        root.addView(toggle, lp(32));

        root.addView(button("Pengaturan notifikasi", v -> startActivity(
                new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()))), lp(32));
        root.addView(button("Pengaturan baterai (pilih Tidak dibatasi)", v -> startActivity(
                new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))), lp(8));

        root.addView(label("Versi " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")", 13, sub), lp(32));
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        toggle.setOnCheckedChangeListener(null);
        toggle.setChecked(NetMeterService.running);
        toggle.setOnCheckedChangeListener(listener);
    }

    private void enable() {
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
            return;
        }
        startMeter();
    }

    private void startMeter() {
        prefs.edit().putBoolean(NetMeterService.KEY_ENABLED, true).apply();
        startForegroundService(new Intent(this, NetMeterService.class));
    }

    private void disable() {
        prefs.edit().putBoolean(NetMeterService.KEY_ENABLED, false).apply();
        stopService(new Intent(this, NetMeterService.class));
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code != REQ_NOTIF) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            startMeter();
        } else {
            Toast.makeText(this, "Izin notifikasi diperlukan agar ikon tampil di statusbar", Toast.LENGTH_LONG).show();
            toggle.setOnCheckedChangeListener(null);
            toggle.setChecked(false);
            toggle.setOnCheckedChangeListener(listener);
        }
    }

    private int dp(int v) {
        return (int) (v * density);
    }

    private LinearLayout.LayoutParams lp(int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(topDp);
        return p;
    }

    private TextView label(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        return t;
    }

    private Button button(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }
}
