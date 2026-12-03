package com.cerebrolab.engine;

import java.util.Random;

/** Descarte: apaga neuronas al azar al entrenar para que la IA no memorice. */
final class Dropout extends Layer {
    final float p;
    private float[] mask;

    Dropout(int size, float p) {
        super(size, size);
        this.p = p;
    }

    @Override
    boolean isDense() {
        return false;
    }

    @Override
    void forward(float[] x, float[] y, int B, boolean train, Random r) {
        final int n = B * in;
        if (!train || p <= 0f) {
            System.arraycopy(x, 0, y, 0, n);
            mask = null;
            return;
        }
        if (mask == null || mask.length != n) mask = new float[n];
        final float scale = 1f / (1f - p);
        for (int k = 0; k < n; k++) {
            float m = r.nextFloat() >= p ? scale : 0f;
            mask[k] = m;
            y[k] = x[k] * m;
        }
    }

    @Override
    void backward(float[] x, float[] y, float[] dy, float[] dx, int B) {
        if (dx == null) return;
        final int n = B * in;
        if (mask == null) {
            for (int k = 0; k < n; k++) dx[k] += dy[k];
        } else {
            for (int k = 0; k < n; k++) dx[k] += dy[k] * mask[k];
        }
    }
}
