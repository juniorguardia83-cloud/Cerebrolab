package com.cerebrolab.engine;

/**
 * Vocabulario fijo de caracteres (español + símbolos comunes).
 * Es fijo a propósito: así cualquier modelo puede seguir entrenándose
 * con datos nuevos sin cambiar su forma.
 * Índice 0 = carácter desconocido.
 */
public final class Vocab {
    public static final String CHARS =
            "\n abcdefghijklmnopqrstuvwxyzáéíóúüñ"
            + "ABCDEFGHIJKLMNOPQRSTUVWXYZÁÉÍÓÚÜÑ"
            + "0123456789.,;:!?¿¡'\"()[]{}<>-_/\\|+*=%#&@$~^`";

    public static final int SIZE = CHARS.length() + 1;
    public static final int NEWLINE = 1;

    private static final int[] MAP = new int[65536];

    static {
        for (int i = 0; i < CHARS.length(); i++) {
            MAP[CHARS.charAt(i)] = i + 1;
        }
    }

    private Vocab() {}

    public static char norm(char c) {
        switch (c) {
            case '‘':
            case '’':
                return '\'';
            case '“':
            case '”':
            case '«':
            case '»':
                return '"';
            case '–':
            case '—':
                return '-';
            case '\t':
            case ' ':
                return ' ';
            default:
                return c;
        }
    }

    public static int enc(char c) {
        return MAP[norm(c)];
    }

    public static char dec(int i) {
        if (i <= 0 || i > CHARS.length()) return '?';
        return CHARS.charAt(i - 1);
    }

    /** Convierte texto en ids (ignora \r). */
    public static byte[] encode(CharSequence s) {
        byte[] tmp = new byte[s.length()];
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\r') continue;
            tmp[n++] = (byte) enc(c);
        }
        if (n == tmp.length) return tmp;
        byte[] out = new byte[n];
        System.arraycopy(tmp, 0, out, 0, n);
        return out;
    }
}
