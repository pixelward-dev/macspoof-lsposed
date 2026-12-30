package com.liibaan.macspoof;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.NetworkInterface;
import java.util.Collections;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.Executors;

/** Mac-only UI: enable, auto, manual random, LOG copy. */
public class MainActivity extends Activity {
    TextView status;
    Switch enabledSw, autoSw;
    String manualMac = "";
    volatile boolean enabledVal = true, autoVal = true;
    final java.util.concurrent.ExecutorService bg = Executors.newSingleThreadExecutor();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 64, 48, 48);
        root.setBackgroundColor(Color.parseColor("#101014"));

        TextView title = tv("MacSpoof", 28, Color.WHITE);
        root.addView(title);
        root.addView(tv("LSPosed v0.1.3-test · scope: System Framework (android), reboot after enabling", 13, Color.GRAY));

        enabledSw = sw("Tweak Enabled", true);
        autoSw = sw("Auto New MAC on Reconnect", true);
        root.addView(enabledSw);
        root.addView(autoSw);
        enabledSw.setOnCheckedChangeListener((v, c) -> { enabledVal = c; bg.execute(this::save); });
        autoSw.setOnCheckedChangeListener((v, c) -> { autoVal = c; bg.execute(this::save); });

        status = tv("", 15, Color.LTGRAY);
        root.addView(status);

        Button random = btn("Random MAC now");
        random.setOnClickListener(v -> {
            manualMac = randomMac();
            Toast.makeText(this, "Random MAC " + manualMac, Toast.LENGTH_SHORT).show();
            bg.execute(() -> {
                save();
                String out = su("ip link set dev wlan0 down; ip link set dev wlan0 address "
                    + manualMac + "; ip link set dev wlan0 up; sleep 2; ip link show wlan0 | grep -i ether");
                log("manual random " + manualMac + " ip-link: " + out.trim());
                runOnUiThread(this::refresh);
            });
        });
        root.addView(random);

        Button refresh = btn("Refresh");
        refresh.setOnClickListener(v -> { Toast.makeText(this, "Refreshing...", Toast.LENGTH_SHORT).show(); refresh(); });
        root.addView(refresh);

        Button logBtn = btn("LOG (copy)");
        logBtn.setOnClickListener(v -> bg.execute(() -> {
            String log = "MacSpoof v0.1.3-test\n" + status.getText()
                + "\nenabled=" + enabledSw.isChecked() + " auto=" + autoSw.isChecked()
                + " manualMac=" + manualMac
                + "\nconf:\n" + su("cat /data/system/macspoof.conf 2>&1")
                + "\nwlan0:\n" + su("ip link show wlan0 2>&1")
                + "\nlogcat:\n" + su("logcat -d -s MacSpoof 2>/dev/null | tail -60");
            runOnUiThread(() -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("MacSpoof LOG", log));
                Toast.makeText(this, "LOG copied", Toast.LENGTH_SHORT).show();
            });
        }));
        root.addView(logBtn);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
        bg.execute(() -> { load(); save(); runOnUiThread(this::refresh); });
    }

    TextView tv(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        t.setPadding(0, 12, 0, 12);
        return t;
    }
    Switch sw(String s, boolean def) {
        Switch w = new Switch(this);
        w.setText(s); w.setTextColor(Color.WHITE); w.setTextSize(17);
        w.setChecked(def); w.setPadding(0, 20, 0, 20);
        return w;
    }
    Button btn(String s) {
        Button b = new Button(this);
        b.setText(s);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 16, 0, 0);
        b.setLayoutParams(lp);
        return b;
    }

    void refresh() {
        bg.execute(() -> {
        String ssid = "?", mac = "?";
        try {
            WifiManager wm = (WifiManager) getApplicationContext()
                .getSystemService(Context.WIFI_SERVICE);
            WifiInfo info = wm.getConnectionInfo();
            if (info != null) { ssid = info.getSSID(); mac = info.getMacAddress(); }
        } catch (Throwable ignored) {}
        String ifaceMac = "";
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (ni.getName().startsWith("wlan") && ni.getHardwareAddress() != null) {
                    StringBuilder sb = new StringBuilder();
                    for (byte x : ni.getHardwareAddress()) {
                        if (sb.length() > 0) sb.append(':');
                        sb.append(String.format("%02x", x));
                    }
                    ifaceMac = ni.getName() + "=" + sb;
                }
            }
        } catch (Throwable ignored) {}
        String wlan = su("ip link show wlan0 2>/dev/null | grep -i ether").trim();
        String time = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        String text = "Updated: " + time + "\nSSID: " + ssid + "\nWifiInfo MAC: " + mac
            + "\nwlan0: " + wlan + "\nInterface: " + ifaceMac + "\nManual MAC: " + manualMac;
        runOnUiThread(() -> status.setText(text));
        });
    }

    // Local copy: must NOT reference Hook (its XposedModule superclass is
    // compileOnly / absent in the app process -> NoClassDefFoundError crash).
    static String randomMac() {
        byte[] b = new byte[6];
        new SecureRandom().nextBytes(b);
        b[0] = (byte) ((b[0] & 0xFC) | 0x02);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            if (i > 0) sb.append(':');
            sb.append(String.format("%02x", b[i]));
        }
        return sb.toString();
    }

    void load() {
        String conf = su("cat /data/system/macspoof.conf 2>/dev/null");
        for (String line : conf.split("\n")) {
            if (line.startsWith("enabled=")) { enabledVal = !line.contains("=0"); boolean v = enabledVal; runOnUiThread(() -> enabledSw.setChecked(v)); }
            if (line.startsWith("auto=")) { autoVal = !line.contains("=0"); boolean v = autoVal; runOnUiThread(() -> autoSw.setChecked(v)); }
            if (line.startsWith("mac=")) manualMac = line.substring(4).trim();
        }
    }

    void save() {
        String conf = "enabled=" + (enabledVal ? 1 : 0)
            + "\\nauto=" + (autoVal ? 1 : 0)
            + "\\nmac=" + manualMac + "\\n";
        String out = su("printf '" + conf + "' > /data/system/macspoof.conf"
            + " && chmod 644 /data/system/macspoof.conf"
            + " && chown system:system /data/system/macspoof.conf; echo rc=$?");
        log("save " + out.trim());
    }

    void log(String s) { android.util.Log.i("MacSpoof", s); }

    static String su(String cmd) {
        StringBuilder sb = new StringBuilder();
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", cmd});
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line).append('\n');
            }
            p.waitFor();
        } catch (Throwable t) { sb.append("su err ").append(t); }
        return sb.toString();
    }
}
