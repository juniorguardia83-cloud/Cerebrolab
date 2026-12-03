package com.cerebrolab.app;

import com.cerebrolab.engine.Net;

import java.util.ArrayList;
import java.util.List;

/** Estado compartido entre el servicio de entrenamiento y las pantallas. */
public final class TrainingState {
    private TrainingState() {}

    public static volatile boolean running;
    public static volatile boolean paused;
    public static volatile boolean stopRequested;
    public static volatile String modelId = "";
    public static volatile String status = "";
    public static volatile String error = "";
    public static volatile int stage, stages, repaso, repasos;
    public static volatile long step, totalSteps;
    public static volatile float loss = -1f;
    public static volatile long weightBytes, ramBytes, ramLimit;
    public static volatile int batch;
    /** Red que se está entrenando (el chat puede usarla en vivo). */
    public static volatile Net liveNet;

    private static final List<Float> lossPoints = new ArrayList<>();

    public static synchronized void resetLoss(List<Float> initial) {
        lossPoints.clear();
        lossPoints.addAll(initial);
    }

    public static synchronized void addLoss(float v) {
        lossPoints.add(v);
        if (lossPoints.size() > 800) {
            List<Float> half = new ArrayList<>();
            for (int i = 0; i < lossPoints.size(); i += 2) half.add(lossPoints.get(i));
            lossPoints.clear();
            lossPoints.addAll(half);
        }
    }

    public static synchronized List<Float> lossCopy() {
        return new ArrayList<>(lossPoints);
    }
}
