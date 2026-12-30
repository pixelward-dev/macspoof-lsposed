package com.liibaan.macspoof;

import android.net.MacAddress;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.lang.reflect.Method;
import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Set;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * MacSpoof LSPosed v0.1.2-test.
 * Scope: android (system_server). Wi-Fi service lives in the Wifi APEX
 * classloader, so capture it via SystemServiceManager.loadClassFromLoader,
 * then hook WifiNative/WifiVendorHal.setStaMacAddress -- the call the
 * framework makes on every connect/rotation to program the STA MAC.
 * Substituting the MacAddress argument there survives reconnects, unlike
 * `ip link` which the framework overwrites.
 * Config: /data/system/macspoof.conf written by the app via root
 * (enabled=, auto=, mac=). Auto: fresh random MAC per reconnect
 * (calls within 5s reuse, guard against multi-call per connect).
 */
public class Hook extends XposedModule {
    static final String TAG = "MacSpoof";
    static final String CONF = "/data/system/macspoof.conf";
    private final Set<String> hooked = new HashSet<>();
    private String lastMac;
    private long lastAt;

    void xlog(String s) {
        try { log(Log.INFO, TAG, s); } catch (Throwable ignored) {}
        Log.i(TAG, s);
    }

    @Override
    public void onSystemServerStarting(SystemServerStartingParam param) {
        xlog("MacSpoof v0.1.2-test system_server starting");
        tryHookWifi(param.getClassLoader(), "system");
        // Capture Wifi APEX classloader when WifiService is loaded.
        try {
            Class<?> ssm = Class.forName(
                "com.android.server.SystemServiceManager", false, param.getClassLoader());
            for (Method m : ssm.getDeclaredMethods()) {
                if (!m.getName().equals("loadClassFromLoader")) continue;
                hook(m).intercept(chain -> {
                    Object r = chain.proceed();
                    try {
                        String name = String.valueOf(chain.getArg(0));
                        if (name.contains("wifi") || name.contains("Wifi")) {
                            xlog("loadClassFromLoader " + name);
                            if (r instanceof Class) {
                                tryHookWifi(((Class<?>) r).getClassLoader(), name);
                            }
                        }
                    } catch (Throwable t) { xlog("capture err " + t); }
                    return r;
                });
                xlog("hooked loadClassFromLoader " + m);
            }
        } catch (Throwable t) { xlog("SSM hook failed " + t); }
    }

    synchronized void tryHookWifi(ClassLoader cl, String why) {
        if (cl == null) return;
        String[] classes = {
            "com.android.server.wifi.WifiNative",
            "com.android.server.wifi.WifiVendorHal",
        };
        for (String cn : classes) {
            try {
                Class<?> c = Class.forName(cn, false, cl);
                for (Method m : c.getDeclaredMethods()) {
                    if (!m.getName().equals("setStaMacAddress")) continue;
                    String key = cn + m;
                    if (!hooked.add(key)) continue;
                    hook(m).intercept(this::onSetStaMac);
                    xlog("hooked " + key + " via " + why);
                }
            } catch (Throwable t) {
                xlog("no " + cn + " via " + why + ": " + t.getClass().getSimpleName());
            }
        }
    }

    Object onSetStaMac(XposedInterface.Chain chain) throws Throwable {
        Object[] args = chain.getArgs().toArray();
        try {
            String[] conf = readConf(); // enabled, auto, mac
            boolean enabled = !"0".equals(conf[0]);
            boolean auto = !"0".equals(conf[1]);
            if (!enabled) { xlog("setStaMacAddress disabled, pass"); return chain.proceed(); }
            String mac = conf[2];
            long now = System.currentTimeMillis();
            if (auto) {
                if (lastMac == null || now - lastAt > 5000) {
                    lastMac = randomMac();
                    xlog("auto rotate mac=" + lastMac);
                } else {
                    xlog("auto reuse mac=" + lastMac + " guard");
                }
                lastAt = now;
                mac = lastMac;
            }
            if (mac == null || mac.length() != 17) return chain.proceed();
            for (int i = 0; i < args.length; i++) {
                if (args[i] instanceof MacAddress) {
                    xlog("setStaMacAddress iface=" + args[0] + " orig=" + args[i] + " -> " + mac);
                    args[i] = MacAddress.fromString(mac);
                    return chain.proceed(args);
                }
                if (args[i] instanceof String && ((String) args[i]).matches(
                        "([0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}")) {
                    xlog("setStaMacAddress(string) -> " + mac);
                    args[i] = mac;
                    return chain.proceed(args);
                }
            }
            xlog("setStaMacAddress no MAC arg found, pass");
        } catch (Throwable t) { xlog("onSetStaMac err " + t); }
        return chain.proceed();
    }

    String[] readConf() {
        String[] out = {"1", "1", ""};
        try (BufferedReader br = new BufferedReader(new FileReader(new File(CONF)))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("enabled=")) out[0] = line.substring(8).trim();
                else if (line.startsWith("auto=")) out[1] = line.substring(5).trim();
                else if (line.startsWith("mac=")) out[2] = line.substring(4).trim();
            }
        } catch (Throwable ignored) {}
        return out;
    }

    static String randomMac() {
        byte[] b = new byte[6];
        new SecureRandom().nextBytes(b);
        b[0] = (byte) ((b[0] & 0xFC) | 0x02); // locally administered unicast
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            if (i > 0) sb.append(':');
            sb.append(String.format("%02x", b[i]));
        }
        return sb.toString();
    }
}
