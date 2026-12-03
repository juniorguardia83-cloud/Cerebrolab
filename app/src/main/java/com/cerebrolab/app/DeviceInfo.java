package com.cerebrolab.app;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.StatFs;

/** Analiza el celular: RAM, almacenamiento, procesador, batería y temperatura. */
public final class DeviceInfo {
    public static final long MB = 1024L * 1024L;

    public static final class Snapshot {
        public long totalRamMb, availRamMb, heapMaxMb, freeStorageMb;
        public int cores;
        public int batteryPct = -1;
        public float tempC = -1;
        public boolean charging;
    }

    private DeviceInfo() {}

    public static Snapshot read(Context c) {
        Snapshot s = new Snapshot();
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        if (am != null) {
            am.getMemoryInfo(mi);
            s.totalRamMb = mi.totalMem / MB;
            s.availRamMb = mi.availMem / MB;
        }
        s.heapMaxMb = Runtime.getRuntime().maxMemory() / MB;
        s.cores = Runtime.getRuntime().availableProcessors();
        try {
            StatFs fs = new StatFs(c.getFilesDir().getAbsolutePath());
            s.freeStorageMb = fs.getAvailableBytes() / MB;
        } catch (Exception e) {
            s.freeStorageMb = -1;
        }
        Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b != null) {
            int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            if (level >= 0 && scale > 0) s.batteryPct = Math.round(level * 100f / scale);
            int t = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
            if (t > 0) s.tempC = t / 10f;
            int plugged = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
            s.charging = plugged != 0;
        }
        return s;
    }

    /**
     * Límite de RAM (en bytes) que la app usará para entrenar.
     * Nunca pasa del máximo elegido (1-2 GB), de lo que permite la memoria de la app (heap)
     * ni, en modo automático, del 40% de la RAM libre del celular.
     */
    public static long ramLimitBytes(Context c) {
        Snapshot s = read(c);
        long cap = Settings.ramCapMb(c) * MB;
        long byHeap = (long) (s.heapMaxMb * 0.7) * MB;
        long limit = Math.min(cap, byHeap);
        if (Settings.autoRam(c)) {
            long byAvail = (long) (s.availRamMb * 0.4) * MB;
            limit = Math.min(limit, byAvail);
        }
        return Math.max(limit, 48 * MB);
    }

    /** Qué es lo que está limitando la RAM ahora mismo (para explicarlo en pantalla). */
    public static String limitReason(Context c) {
        Snapshot s = read(c);
        long cap = Settings.ramCapMb(c);
        long byHeap = (long) (s.heapMaxMb * 0.7);
        long byAvail = (long) (s.availRamMb * 0.4);
        long limit = Math.min(cap, byHeap);
        String why = limit == cap ? "tu máximo elegido" : "la memoria que Android da a la app";
        if (Settings.autoRam(c) && byAvail < limit) why = "la RAM libre del celular ahora";
        return why;
    }

    /** Si hay que pausar el entrenamiento, devuelve el motivo; si no, null. */
    public static String blockedReason(Context c) {
        Snapshot s = read(c);
        if (Settings.pauseHeat(c) && s.tempC >= 43f) {
            return "el celular está caliente (" + Math.round(s.tempC) + " °C)";
        }
        if (Settings.pauseBattery(c) && s.batteryPct >= 0 && s.batteryPct <= 15 && !s.charging) {
            return "batería baja (" + s.batteryPct + "%)";
        }
        return null;
    }
}
