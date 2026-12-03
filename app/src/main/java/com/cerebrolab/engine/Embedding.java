package com.cerebrolab.engine;

import java.util.Random;

/** Memoria de palabras: cada carácter tiene un vector de números que se aprende. */
final class Embedding {
    final int V, D;
    final Tensor t;

    Embedding(int V, int D, Random r) {
        this.V = V;
        this.D = D;
        t = new Tensor(V * D);
        for (int i = 0; i < t.w.length; i++) t.w[i] = (float) (r.nextGaussian() * 0.1);
    }

    void forward(int[] ids, int n, float[] out) {
        for (int k = 0; k < n; k++) System.arraycopy(t.w, ids[k] * D, out, k * D, D);
    }

    void backward(int[] ids, int n, float[] dout) {
        final float[] g = t.g;
        for (int k = 0; k < n; k++) {
            final int base = ids[k] * D;
            final int o = k * D;
            for (int d = 0; d < D; d++) g[base + d] += dout[o + d];
        }
    }
}
