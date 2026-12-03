package com.cerebrolab.engine;

import java.util.List;
import java.util.Random;

/** Bucle de entrenamiento: tramos (capas) x repasos x pasos. Pausable y detenible. */
public final class Trainer {

    public static final class Config {
        /** Cuántas veces repasa los datos (1 a 5). */
        public int repasos = 1;
        /** true = entrena capa por capa (ahorra RAM). false = todo junto. */
        public boolean byLayers = true;
        public float lr = 0.003f;
        public int batch = 32;
        public int minStepsPerRepaso = 1500;
        public int maxStepsPerRepaso = 20000;
        public long seed = System.nanoTime();
    }

    public static final class Progress {
        public int stage, stages, repaso, repasos;
        public long step, stepsInRepaso, totalSteps;
        /** Pérdida (error) promedio reciente. */
        public float loss;
        public boolean newLossPoint;
        public String status = "";
    }

    public interface Callbacks {
        void onProgress(Progress p);

        boolean isStopRequested();

        boolean isPaused();

        /** Texto con el motivo si hay que esperar (calor, batería...), o null. */
        String blockedReason();

        /** Guardar pesos (se llama desde la hebra de entrenamiento). */
        void onCheckpoint();
    }

    private Trainer() {}

    public static void run(Net net, byte[] data, Config c, Callbacks cb) {
        final int ctx = net.cfg.ctx;
        if (data.length < ctx + 2) throw new IllegalArgumentException("Hay muy pocos datos para entrenar.");
        final Random rnd = new Random(c.seed);
        final int B = c.batch;
        final int[] ids = new int[B * ctx];
        final int[] targets = new int[B];
        final List<NetConfig.Stage> stages = net.cfg.stages(c.byLayers);
        final int span = data.length - ctx - 1;

        int stepsPerRepaso = (int) Math.min(c.maxStepsPerRepaso,
                Math.max(c.minStepsPerRepaso, (long) Math.ceil(data.length / (double) B)));

        Progress p = new Progress();
        p.stages = stages.size();
        p.repasos = c.repasos;
        p.stepsInRepaso = stepsPerRepaso;
        p.totalSteps = (long) stages.size() * c.repasos * stepsPerRepaso;

        long lastCheckpoint = System.currentTimeMillis();
        long globalStep = 0;
        double ema = -1;

        outer:
        for (int si = 0; si < stages.size(); si++) {
            NetConfig.Stage st = stages.get(si);
            Net.StageRunner runner = net.newStage(st, B, rnd);
            try {
                p.stage = si + 1;
                for (int rep = 1; rep <= c.repasos; rep++) {
                    p.repaso = rep;
                    double acc = 0;
                    int accN = 0;
                    for (int s = 0; s < stepsPerRepaso; s++) {
                        if (cb.isStopRequested()) break outer;

                        if ((s & 7) == 0) {
                            String reason = cb.blockedReason();
                            if (cb.isPaused() || reason != null) {
                                cb.onCheckpoint();
                                lastCheckpoint = System.currentTimeMillis();
                                while (!cb.isStopRequested()) {
                                    reason = cb.blockedReason();
                                    if (!cb.isPaused() && reason == null) break;
                                    p.status = cb.isPaused() ? "En pausa" : "Pausado: " + reason;
                                    p.newLossPoint = false;
                                    cb.onProgress(p);
                                    try {
                                        Thread.sleep(400);
                                    } catch (InterruptedException e) {
                                        Thread.currentThread().interrupt();
                                        break outer;
                                    }
                                }
                                if (cb.isStopRequested()) break outer;
                            }
                        }

                        for (int b = 0; b < B; b++) {
                            int start = rnd.nextInt(span);
                            int o = b * ctx;
                            for (int k = 0; k < ctx; k++) ids[o + k] = data[start + k];
                            targets[b] = data[start + ctx];
                        }
                        float loss = runner.step(ids, targets, c.lr, rnd);
                        if (Float.isNaN(loss) || Float.isInfinite(loss)) {
                            throw new IllegalStateException(
                                    "El error se volvió inválido. Prueba con una velocidad de aprendizaje más lenta.");
                        }
                        acc += loss;
                        accN++;
                        globalStep++;

                        if (accN == 25) {
                            float avg = (float) (acc / accN);
                            ema = ema < 0 ? avg : ema * 0.9 + avg * 0.1;
                            p.loss = (float) ema;
                            p.step = globalStep;
                            p.status = c.byLayers
                                    ? "Entrenando capa " + p.stage + " de " + p.stages
                                    : "Entrenando todo junto";
                            p.newLossPoint = true;
                            cb.onProgress(p);
                            acc = 0;
                            accN = 0;
                        }

                        long now = System.currentTimeMillis();
                        if (now - lastCheckpoint > 90_000) {
                            cb.onCheckpoint();
                            lastCheckpoint = now;
                        }
                    }
                }
            } finally {
                runner.finish();
            }
        }
        cb.onCheckpoint();
    }
}
