package com.cerebrolab.app;

import java.util.Locale;

/** Formatos de texto para pesos, tamaños y errores. */
final class Fmt {
    private Fmt() {}

    static String mb(long bytes) {
        double m = bytes / (1024.0 * 1024.0);
        if (m < 0.1) return String.format(Locale.US, "%.0f KB", bytes / 1024.0);
        if (m < 10) return String.format(Locale.US, "%.2f MB", m);
        return String.format(Locale.US, "%.1f MB", m);
    }

    static String kb(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.0f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    static String loss(float v) {
        return v < 0 ? "—" : String.format(Locale.US, "%.3f", v);
    }
}
