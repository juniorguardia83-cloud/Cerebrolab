package com.cerebrolab.engine;

import java.util.List;
import java.util.Random;

/** Capa genérica. Las entradas/salidas son lotes: B filas de tamaño in/out. */
abstract class Layer {
    final int in, out;

    Layer(int in, int out) {
        this.in = in;
        this.out = out;
    }

    abstract void forward(float[] x, float[] y, int B, boolean train, Random r);

    /** dy puede modificarse. dx puede ser null (no hace falta propagar). dx llega en cero. */
    abstract void backward(float[] x, float[] y, float[] dy, float[] dx, int B);

    abstract boolean isDense();

    void tensors(List<Tensor> out) {}
}
