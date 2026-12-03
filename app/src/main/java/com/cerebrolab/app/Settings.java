package com.cerebrolab.app;

import android.content.Context;
import android.content.SharedPreferences;

/** Ajustes de la app (se guardan en el celular). */
public final class Settings {
    private Settings() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("cerebrolab_settings", Context.MODE_PRIVATE);
    }

    /** Máximo de RAM que la app puede usar entrenando, en MB (1 a 2 GB). */
    public static int ramCapMb(Context c) {
        return sp(c).getInt("ramCapMb", 1536);
    }

    public static void setRamCapMb(Context c, int mb) {
        sp(c).edit().putInt("ramCapMb", mb).apply();
    }

    /** Si es true, la app además se ajusta sola a la RAM libre del celular. */
    public static boolean autoRam(Context c) {
        return sp(c).getBoolean("autoRam", true);
    }

    public static void setAutoRam(Context c, boolean v) {
        sp(c).edit().putBoolean("autoRam", v).apply();
    }

    public static boolean pauseHeat(Context c) {
        return sp(c).getBoolean("pauseHeat", true);
    }

    public static void setPauseHeat(Context c, boolean v) {
        sp(c).edit().putBoolean("pauseHeat", v).apply();
    }

    public static boolean pauseBattery(Context c) {
        return sp(c).getBoolean("pauseBattery", true);
    }

    public static void setPauseBattery(Context c, boolean v) {
        sp(c).edit().putBoolean("pauseBattery", v).apply();
    }

    public static float creativity(Context c) {
        return sp(c).getFloat("creativity", 0.6f);
    }

    public static void setCreativity(Context c, float v) {
        sp(c).edit().putFloat("creativity", v).apply();
    }
}
