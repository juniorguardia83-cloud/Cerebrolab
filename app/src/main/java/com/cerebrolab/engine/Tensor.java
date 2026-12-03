package com.cerebrolab.engine;

import java.util.Arrays;

/** Un arreglo de pesos con (opcionalmente) gradiente y estado de Adam. */
final class Tensor {
    final float[] w;
    float[] g, m, v;

    Tensor(int n) {
        w = new float[n];
    }

    /** Reserva memoria de entrenamiento (solo cuando esta capa se entrena). */
    void alloc() {
        if (g == null) {
            g = new float[w.length];
            m = new float[w.length];
            v = new float[w.length];
        }
    }

    /** Libera la memoria de entrenamiento. */
    void free() {
        g = null;
        m = null;
        v = null;
    }

    void zeroGrad() {
        Arrays.fill(g, 0f);
    }

    double gradSq() {
        double s = 0;
        for (float x : g) s += (double) x * x;
        return s;
    }

    void scaleGrad(float s) {
        for (int i = 0; i < g.length; i++) g[i] *= s;
    }

    void adam(float lr, int t) {
        final float b1 = 0.9f, b2 = 0.999f;
        final float c1 = 1f - (float) Math.pow(b1, t);
        final float c2 = 1f - (float) Math.pow(b2, t);
        for (int i = 0; i < w.length; i++) {
            float gi = g[i];
            float mi = b1 * m[i] + (1f - b1) * gi;
            float vi = b2 * v[i] + (1f - b2) * gi * gi;
            m[i] = mi;
            v[i] = vi;
            w[i] -= lr * (mi / c1) / ((float) Math.sqrt(vi / c2) + 1e-8f);
        }
    }
}
