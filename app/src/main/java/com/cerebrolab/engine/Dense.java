package com.cerebrolab.engine;

import java.util.List;
import java.util.Random;

/** Capa de aprendizaje (totalmente conectada). */
final class Dense extends Layer {
    final int act;
    final Tensor W;
    final Tensor b;

    Dense(int in, int out, int act, Random r) {
        super(in, out);
        this.act = act;
        W = new Tensor(in * out);
        b = new Tensor(out);
        double std = Math.sqrt(act == NetConfig.ACT_RELU ? 2.0 / in : 2.0 / (in + out));
        for (int i = 0; i < W.w.length; i++) W.w[i] = (float) (r.nextGaussian() * std);
    }

    @Override
    boolean isDense() {
        return true;
    }

    @Override
    void tensors(List<Tensor> list) {
        list.add(W);
        list.add(b);
    }

    @Override
    void forward(float[] x, float[] y, int B, boolean train, Random r) {
        final float[] w = W.w;
        final float[] bias = b.w;
        for (int bi = 0; bi < B; bi++) {
            final int xo = bi * in;
            final int yo = bi * out;
            for (int o = 0; o < out; o++) {
                final int wo = o * in;
                float s = bias[o];
                for (int i = 0; i < in; i++) s += x[xo + i] * w[wo + i];
                y[yo + o] = s;
            }
        }
        final int n = B * out;
        if (act == NetConfig.ACT_RELU) {
            for (int k = 0; k < n; k++) if (y[k] < 0f) y[k] = 0f;
        } else if (act == NetConfig.ACT_TANH) {
            for (int k = 0; k < n; k++) y[k] = (float) Math.tanh(y[k]);
        }
    }

    @Override
    void backward(float[] x, float[] y, float[] dy, float[] dx, int B) {
        final int n = B * out;
        if (act == NetConfig.ACT_RELU) {
            for (int k = 0; k < n; k++) if (y[k] <= 0f) dy[k] = 0f;
        } else if (act == NetConfig.ACT_TANH) {
            for (int k = 0; k < n; k++) dy[k] *= (1f - y[k] * y[k]);
        }
        final float[] w = W.w;
        final float[] gw = W.g;
        final float[] gb = b.g;
        for (int bi = 0; bi < B; bi++) {
            final int xo = bi * in;
            final int yo = bi * out;
            for (int o = 0; o < out; o++) {
                final float d = dy[yo + o];
                if (d == 0f) continue;
                gb[o] += d;
                final int wo = o * in;
                for (int i = 0; i < in; i++) gw[wo + i] += d * x[xo + i];
                if (dx != null) {
                    for (int i = 0; i < in; i++) dx[xo + i] += d * w[wo + i];
                }
            }
        }
    }
}
