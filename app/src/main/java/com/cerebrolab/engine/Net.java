package com.cerebrolab.engine;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** Red neuronal pequeña que predice el siguiente carácter a partir de los anteriores. */
public final class Net {
    private static final int MAGIC = 0x434c4231; // "CLB1"

    public final NetConfig cfg;
    final int V;
    final Embedding emb;
    final List<Layer> hidden = new ArrayList<>();
    final Dense head;

    public Net(NetConfig cfg, long seed) {
        this.cfg = cfg;
        this.V = Vocab.SIZE;
        Random r = new Random(seed);
        emb = new Embedding(V, cfg.embDim, r);
        int size = cfg.ctx * cfg.embDim;
        for (NetConfig.Hidden h : cfg.hidden) {
            if (h.type == NetConfig.DENSE) {
                hidden.add(new Dense(size, h.units, h.act, r));
                size = h.units;
            } else {
                hidden.add(new Dropout(size, h.p));
            }
        }
        head = new Dense(size, V, NetConfig.ACT_LINEAR, r);
    }

    public long paramCount() {
        return cfg.paramCount(V);
    }

    // ---------------------------------------------------------------- guardar / cargar

    public void write(OutputStream os) throws IOException {
        DataOutputStream out = new DataOutputStream(os);
        out.writeInt(MAGIC);
        out.writeLong(paramCount());
        writeFloats(out, emb.t.w);
        for (Layer l : hidden) {
            if (l.isDense()) {
                Dense d = (Dense) l;
                writeFloats(out, d.W.w);
                writeFloats(out, d.b.w);
            }
        }
        writeFloats(out, head.W.w);
        writeFloats(out, head.b.w);
        out.flush();
    }

    public void read(InputStream is) throws IOException {
        DataInputStream in = new DataInputStream(is);
        if (in.readInt() != MAGIC) throw new IOException("Archivo de pesos no válido");
        long count = in.readLong();
        if (count != paramCount()) throw new IOException("Los pesos no coinciden con la arquitectura");
        readFloats(in, emb.t.w);
        for (Layer l : hidden) {
            if (l.isDense()) {
                Dense d = (Dense) l;
                readFloats(in, d.W.w);
                readFloats(in, d.b.w);
            }
        }
        readFloats(in, head.W.w);
        readFloats(in, head.b.w);
    }

    private static void writeFloats(DataOutputStream out, float[] a) throws IOException {
        byte[] buf = new byte[1 << 16];
        ByteBuffer bb = ByteBuffer.wrap(buf);
        int i = 0;
        while (i < a.length) {
            int n = Math.min(a.length - i, buf.length / 4);
            bb.clear();
            bb.asFloatBuffer().put(a, i, n);
            out.write(buf, 0, n * 4);
            i += n;
        }
    }

    private static void readFloats(DataInputStream in, float[] a) throws IOException {
        byte[] buf = new byte[1 << 16];
        ByteBuffer bb = ByteBuffer.wrap(buf);
        int i = 0;
        while (i < a.length) {
            int n = Math.min(a.length - i, buf.length / 4);
            in.readFully(buf, 0, n * 4);
            bb.clear();
            bb.asFloatBuffer().get(a, i, n);
            i += n;
        }
    }

    // ---------------------------------------------------------------- generar texto

    /**
     * Continúa el texto del prompt. Seguro de llamar mientras otra hebra entrena
     * (usa sus propios buffers y solo lee los pesos).
     */
    public String generate(String prompt, int maxNew, float temp, int topK, Random rnd, boolean stopAtNewline) {
        final int ctx = cfg.ctx;
        final int D = cfg.embDim;
        byte[] p = Vocab.encode(prompt);
        int n = p.length;
        int[] hist = new int[n + maxNew];
        for (int i = 0; i < n; i++) hist[i] = p[i];

        float[] x0 = new float[ctx * D];
        float[][] acts = new float[hidden.size()][];
        for (int i = 0; i < acts.length; i++) acts[i] = new float[hidden.get(i).out];
        float[] logits = new float[V];
        int[] ids = new int[ctx];
        StringBuilder sb = new StringBuilder();

        for (int s = 0; s < maxNew; s++) {
            int len = n + s;
            for (int k = 0; k < ctx; k++) {
                int pos = len - ctx + k;
                ids[k] = pos >= 0 ? hist[pos] : Vocab.NEWLINE;
            }
            emb.forward(ids, ctx, x0);
            float[] prev = x0;
            for (int i = 0; i < acts.length; i++) {
                hidden.get(i).forward(prev, acts[i], 1, false, null);
                prev = acts[i];
            }
            head.forward(prev, logits, 1, false, null);
            int tok = sample(logits, temp, topK, rnd);
            hist[len] = tok;
            char c = Vocab.dec(tok);
            if (stopAtNewline && c == '\n') break;
            sb.append(c);
        }
        return sb.toString();
    }

    private int sample(float[] logits, float temp, int topK, Random rnd) {
        logits[0] = Float.NEGATIVE_INFINITY; // nunca "desconocido"
        if (temp <= 0.01f) {
            int best = 1;
            for (int i = 1; i < logits.length; i++) if (logits[i] > logits[best]) best = i;
            return best;
        }
        int k = Math.max(1, Math.min(topK, logits.length - 1));
        float[] sorted = logits.clone();
        Arrays.sort(sorted);
        float thr = sorted[sorted.length - k];
        float max = sorted[sorted.length - 1];
        double sum = 0;
        double[] pr = new double[logits.length];
        for (int i = 1; i < logits.length; i++) {
            if (logits[i] >= thr) {
                pr[i] = Math.exp((logits[i] - max) / temp);
                sum += pr[i];
            }
        }
        double r = rnd.nextDouble() * sum;
        double acc = 0;
        for (int i = 1; i < logits.length; i++) {
            acc += pr[i];
            if (pr[i] > 0 && acc >= r) return i;
        }
        return 1;
    }

    // ---------------------------------------------------------------- entrenamiento

    /** Entrena un tramo de la red. Reserva solo la memoria de ese tramo. */
    public final class StageRunner {
        private final NetConfig.Stage st;
        private final int B;
        private final Dense outHead;
        private final List<Tensor> trainables = new ArrayList<>();
        private final float[] x0;
        private final float[][] acts;
        private final float[][] grads; // grads[i+1] = gradiente de la salida de la capa i; grads[0] = de la memoria
        private final float[] logits;
        private final float[] dlogits;
        private int t = 0;

        StageRunner(NetConfig.Stage st, int batch, Random r) {
            this.st = st;
            this.B = batch;
            int last = st.last;
            int size0 = cfg.ctx * cfg.embDim;
            x0 = new float[B * size0];
            acts = new float[last + 1][];
            grads = new float[last + 2][];
            grads[0] = st.emb ? new float[B * size0] : null;
            for (int i = 0; i <= last; i++) {
                acts[i] = new float[B * hidden.get(i).out];
                grads[i + 1] = new float[B * hidden.get(i).out];
            }
            int headIn = last >= 0 ? hidden.get(last).out : size0;
            if (st.real) {
                outHead = head;
            } else {
                outHead = new Dense(headIn, V, NetConfig.ACT_LINEAR, r);
            }
            if (grads[last + 1] == null) grads[last + 1] = new float[B * headIn];
            logits = new float[B * V];
            dlogits = new float[B * V];

            if (st.emb) trainables.add(emb.t);
            for (int i = st.first; i <= last; i++) hidden.get(i).tensors(trainables);
            outHead.tensors(trainables);
            for (Tensor tn : trainables) tn.alloc();
        }

        /** Un paso de entrenamiento. ids = B*ctx caracteres, targets = B siguientes caracteres. */
        public float step(int[] ids, int[] targets, float lr, Random rnd) {
            final int last = st.last;
            emb.forward(ids, B * cfg.ctx, x0);
            float[] prev = x0;
            for (int i = 0; i <= last; i++) {
                hidden.get(i).forward(prev, acts[i], B, i >= st.first, rnd);
                prev = acts[i];
            }
            outHead.forward(prev, logits, B, false, rnd);

            // softmax + entropía cruzada
            double loss = 0;
            final float invB = 1f / B;
            for (int b = 0; b < B; b++) {
                int o = b * V;
                float max = logits[o];
                for (int v = 1; v < V; v++) if (logits[o + v] > max) max = logits[o + v];
                double sum = 0;
                for (int v = 0; v < V; v++) {
                    float e = (float) Math.exp(logits[o + v] - max);
                    dlogits[o + v] = e;
                    sum += e;
                }
                float inv = (float) (1.0 / sum);
                int tg = targets[b];
                for (int v = 0; v < V; v++) dlogits[o + v] *= inv;
                loss -= Math.log(Math.max(dlogits[o + tg], 1e-12f));
                dlogits[o + tg] -= 1f;
                for (int v = 0; v < V; v++) dlogits[o + v] *= invB;
            }

            for (Tensor tn : trainables) tn.zeroGrad();

            float[] gHead = grads[last + 1];
            Arrays.fill(gHead, 0f);
            outHead.backward(prev, logits, dlogits, gHead, B);
            for (int i = last; i >= st.first; i--) {
                float[] x = i == 0 ? x0 : acts[i - 1];
                boolean needDx = i > st.first || st.emb;
                float[] dx = needDx ? grads[i] : null;
                if (dx != null) Arrays.fill(dx, 0f);
                hidden.get(i).backward(x, acts[i], grads[i + 1], dx, B);
            }
            if (st.emb) emb.backward(ids, B * cfg.ctx, grads[0]);

            // recorte de gradiente
            double sq = 0;
            for (Tensor tn : trainables) sq += tn.gradSq();
            double norm = Math.sqrt(sq);
            if (norm > 1.0) {
                float s = (float) (1.0 / norm);
                for (Tensor tn : trainables) tn.scaleGrad(s);
            }
            t++;
            for (Tensor tn : trainables) tn.adam(lr, t);
            return (float) (loss / B);
        }

        /** Libera la memoria de entrenamiento. */
        public void finish() {
            for (Tensor tn : trainables) tn.free();
        }
    }

    public StageRunner newStage(NetConfig.Stage st, int batch, Random r) {
        return new StageRunner(st, batch, r);
    }
}
