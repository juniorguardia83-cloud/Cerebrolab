package com.cerebrolab.engine;

import java.util.ArrayList;
import java.util.List;

/** Descripción de la arquitectura de una IA (lo que dibuja el editor de bloques). */
public final class NetConfig {
    public static final int DENSE = 0, DROPOUT = 1;
    public static final int ACT_LINEAR = 0, ACT_RELU = 1, ACT_TANH = 2;

    /** Cuántos caracteres anteriores mira la IA para predecir el siguiente. */
    public int ctx = 24;
    /** Tamaño del vector de cada carácter. */
    public int embDim = 16;
    public final List<Hidden> hidden = new ArrayList<>();

    public static final class Hidden {
        public final int type;
        public final int units;
        public final int act;
        public final float p;

        private Hidden(int type, int units, int act, float p) {
            this.type = type;
            this.units = units;
            this.act = act;
            this.p = p;
        }

        public static Hidden dense(int units, int act) {
            return new Hidden(DENSE, units, act, 0f);
        }

        public static Hidden dropout(float p) {
            return new Hidden(DROPOUT, 0, 0, p);
        }
    }

    /** Un tramo de entrenamiento: qué capas se entrenan juntas. */
    public static final class Stage {
        public final boolean emb;
        public final int first;
        public final int last;
        public final boolean real;

        Stage(boolean emb, int first, int last, boolean real) {
            this.emb = emb;
            this.first = first;
            this.last = last;
            this.real = real;
        }
    }

    /** Tamaño de la salida después de la capa oculta idx (idx = -1: después de la memoria de palabras). */
    public int sizeAfter(int idx) {
        int size = ctx * embDim;
        for (int i = 0; i <= idx && i < hidden.size(); i++) {
            Hidden h = hidden.get(i);
            if (h.type == DENSE) size = h.units;
        }
        return size;
    }

    /**
     * Entrenamiento por capas: cada capa de aprendizaje se entrena sola (con una salida temporal)
     * mientras las anteriores quedan congeladas. Así solo hay una capa en memoria de entrenamiento.
     */
    public List<Stage> stages(boolean byLayers) {
        List<Stage> out = new ArrayList<>();
        int n = hidden.size();
        List<Integer> dense = new ArrayList<>();
        for (int i = 0; i < n; i++) if (hidden.get(i).type == DENSE) dense.add(i);
        if (!byLayers || dense.isEmpty()) {
            out.add(new Stage(true, 0, n - 1, true));
            return out;
        }
        int g = dense.size();
        for (int k = 0; k < g; k++) {
            int first = k == 0 ? 0 : dense.get(k - 1) + 1;
            int last = k == g - 1 ? n - 1 : dense.get(k);
            out.add(new Stage(k == 0, first, last, k == g - 1));
        }
        return out;
    }

    public long paramCount(int vocab) {
        long total = (long) vocab * embDim;
        int size = ctx * embDim;
        for (Hidden h : hidden) {
            if (h.type == DENSE) {
                total += (long) size * h.units + h.units;
                size = h.units;
            }
        }
        total += (long) size * vocab + vocab;
        return total;
    }

    /** Parámetros que se entrenan a la vez en un tramo (incluye la salida usada en ese tramo). */
    public long stageParamCount(Stage s, int vocab) {
        long total = s.emb ? (long) vocab * embDim : 0;
        for (int i = s.first; i <= s.last; i++) {
            Hidden h = hidden.get(i);
            if (h.type == DENSE) total += (long) sizeAfter(i - 1) * h.units + h.units;
        }
        total += (long) sizeAfter(s.last) * vocab + vocab;
        return total;
    }

    /** RAM aproximada en bytes para entrenar (pesos + gradientes + Adam + activaciones). */
    public long trainingBytes(int vocab, int batch, boolean byLayers) {
        long weights = paramCount(vocab) * 4L;
        long maxStage = 0;
        for (Stage s : stages(byLayers)) maxStage = Math.max(maxStage, stageParamCount(s, vocab));
        long acts = (long) ctx * embDim;
        int size = ctx * embDim;
        for (Hidden h : hidden) {
            if (h.type == DENSE) size = h.units;
            acts += size;
        }
        acts += 2L * vocab;
        long activations = (long) batch * acts * 4L * 2L;
        return weights + maxStage * 4L * 3L + activations + 2_000_000L;
    }

    /** Dos arquitecturas con la misma firma tienen la misma forma de pesos. */
    public String signature() {
        StringBuilder sb = new StringBuilder();
        sb.append(ctx).append('x').append(embDim);
        for (Hidden h : hidden) {
            if (h.type == DENSE) sb.append("|d").append(h.units).append('a').append(h.act);
            else sb.append("|o").append(h.p);
        }
        return sb.toString();
    }
}
