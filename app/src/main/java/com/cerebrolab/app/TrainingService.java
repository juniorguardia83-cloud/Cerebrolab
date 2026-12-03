package com.cerebrolab.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import com.cerebrolab.engine.Net;
import com.cerebrolab.engine.NetConfig;
import com.cerebrolab.engine.Trainer;
import com.cerebrolab.engine.Vocab;

/** Entrena en segundo plano con una notificación (con botones de pausa y detener). */
public class TrainingService extends Service {
    public static final String ACTION_START = "com.cerebrolab.START";
    public static final String ACTION_PAUSE = "com.cerebrolab.PAUSE";
    public static final String ACTION_RESUME = "com.cerebrolab.RESUME";
    public static final String ACTION_STOP = "com.cerebrolab.STOP";

    public static final String EXTRA_MODEL = "model";
    public static final String EXTRA_REPASOS = "repasos";
    public static final String EXTRA_BY_LAYERS = "byLayers";
    public static final String EXTRA_LR = "lr";

    private static final String CHANNEL = "entrenamiento";
    private static final int NOTIF_ID = 77;

    private Thread worker;
    private PowerManager.WakeLock wakeLock;
    private long lastNotif = 0;
    private String modelName = "";

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_PAUSE.equals(action)) {
            TrainingState.paused = true;
            refreshNotification(true);
            return START_NOT_STICKY;
        }
        if (ACTION_RESUME.equals(action)) {
            TrainingState.paused = false;
            refreshNotification(true);
            return START_NOT_STICKY;
        }
        if (ACTION_STOP.equals(action)) {
            TrainingState.stopRequested = true;
            if (worker == null) stopSelf();
            return START_NOT_STICKY;
        }
        if (!ACTION_START.equals(action) || intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (worker != null && worker.isAlive()) return START_NOT_STICKY;

        final String id = intent.getStringExtra(EXTRA_MODEL);
        final int repasos = Math.max(1, Math.min(5, intent.getIntExtra(EXTRA_REPASOS, 1)));
        final boolean byLayers = intent.getBooleanExtra(EXTRA_BY_LAYERS, true);
        final float lr = intent.getFloatExtra(EXTRA_LR, 0.003f);

        createChannel();
        modelName = "tu IA";
        startForegroundCompat(buildNotification("Preparando...", 0, false));

        TrainingState.running = true;
        TrainingState.paused = false;
        TrainingState.stopRequested = false;
        TrainingState.error = "";
        TrainingState.status = "Preparando...";
        TrainingState.modelId = id;
        TrainingState.loss = -1f;
        TrainingState.step = 0;

        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cerebrolab:entrenar");
            wakeLock.acquire(6L * 60 * 60 * 1000);
        }

        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                trainLoop(id, repasos, byLayers, lr);
            }
        }, "cerebrolab-train");
        worker.start();
        return START_NOT_STICKY;
    }

    private void trainLoop(final String id, int repasos, boolean byLayers, float lr) {
        final Context ctx = getApplicationContext();
        ModelStore.Info info = null;
        Net net = null;
        try {
            info = ModelStore.load(ctx, id);
            if (info == null) throw new IllegalStateException("No encuentro esa IA.");
            modelName = info.name;
            final ModelStore.Info fInfo = info;
            net = ModelStore.loadNet(ctx, info);
            final Net fNet = net;
            TrainingState.liveNet = net;
            TrainingState.resetLoss(info.loss);

            NetConfig cfg = info.arch.toNetConfig();
            long limit = DeviceInfo.ramLimitBytes(ctx);
            int batch = 32;
            while (batch > 4 && cfg.trainingBytes(Vocab.SIZE, batch, byLayers) > limit) batch /= 2;
            long need = cfg.trainingBytes(Vocab.SIZE, batch, byLayers);
            if (need > limit) {
                throw new IllegalStateException("Esta IA no cabe en la RAM permitida (necesita ~"
                        + (need / DeviceInfo.MB) + " MB y el límite es " + (limit / DeviceInfo.MB)
                        + " MB). Usa una arquitectura más pequeña o sube el límite en «Mi celular».");
            }
            TrainingState.weightBytes = net.paramCount() * 4L;
            TrainingState.ramBytes = need;
            TrainingState.ramLimit = limit;
            TrainingState.batch = batch;

            String text = ModelStore.buildTrainingText(ctx, info);
            byte[] data = Vocab.encode(text);
            text = null;

            Trainer.Config tc = new Trainer.Config();
            tc.repasos = repasos;
            tc.byLayers = byLayers;
            tc.lr = lr;
            tc.batch = batch;

            final long startSteps = info.steps;
            final long[] lastStep = {0};
            final float[] lastLoss = {-1f};
            final String[] blocked = {null};
            final long[] lastCheck = {0};

            Trainer.run(net, data, tc, new Trainer.Callbacks() {
                @Override
                public void onProgress(Trainer.Progress p) {
                    TrainingState.stage = p.stage;
                    TrainingState.stages = p.stages;
                    TrainingState.repaso = p.repaso;
                    TrainingState.repasos = p.repasos;
                    TrainingState.step = p.step;
                    TrainingState.totalSteps = p.totalSteps;
                    TrainingState.loss = p.loss;
                    TrainingState.status = p.status;
                    lastStep[0] = p.step;
                    lastLoss[0] = p.loss;
                    if (p.newLossPoint) TrainingState.addLoss(p.loss);
                    refreshNotification(false);
                }

                @Override
                public boolean isStopRequested() {
                    return TrainingState.stopRequested;
                }

                @Override
                public boolean isPaused() {
                    return TrainingState.paused;
                }

                @Override
                public String blockedReason() {
                    long now = System.currentTimeMillis();
                    if (now - lastCheck[0] > 5000) {
                        lastCheck[0] = now;
                        blocked[0] = DeviceInfo.blockedReason(ctx);
                    }
                    return blocked[0];
                }

                @Override
                public void onCheckpoint() {
                    try {
                        fInfo.steps = startSteps + lastStep[0];
                        if (lastLoss[0] >= 0) fInfo.lastLoss = lastLoss[0];
                        fInfo.loss.clear();
                        fInfo.loss.addAll(TrainingState.lossCopy());
                        ModelStore.saveWeights(ctx, fInfo, fNet);
                        ModelStore.saveMeta(ctx, fInfo);
                    } catch (Exception e) {
                        TrainingState.error = "No pude guardar: " + e.getMessage();
                    }
                }
            });
            TrainingState.status = TrainingState.stopRequested ? "Detenido (guardado)" : "Terminó el entrenamiento";
        } catch (OutOfMemoryError oom) {
            TrainingState.error = "Se acabó la memoria. Usa una IA más pequeña o entrena por capas.";
            TrainingState.status = "Error";
        } catch (Throwable t) {
            String m = t.getMessage();
            TrainingState.error = m == null ? t.toString() : m;
            TrainingState.status = "Error";
        } finally {
            TrainingState.running = false;
            TrainingState.paused = false;
            TrainingState.liveNet = null;
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
            finishNotification();
            stopForeground(true);
            stopSelf();
        }
    }

    // ------------------------------------------------------------------ notificación

    private void createChannel() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Entrenamiento",
                    NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Muestra el avance mientras tu IA aprende");
            nm.createNotificationChannel(ch);
        }
    }

    private void startForegroundCompat(Notification n) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private PendingIntent servicePi(String action, int code) {
        Intent i = new Intent(this, TrainingService.class).setAction(action);
        return PendingIntent.getService(this, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private Notification buildNotification(String text, int pct, boolean determinate) {
        Intent open = new Intent(this, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Icon icon = Icon.createWithResource(this, R.drawable.ic_stat);
        boolean paused = TrainingState.paused;
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("CerebroLab · " + modelName)
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openPi)
                .addAction(new Notification.Action.Builder(icon, paused ? "Seguir" : "Pausar",
                        servicePi(paused ? ACTION_RESUME : ACTION_PAUSE, 1)).build())
                .addAction(new Notification.Action.Builder(icon, "Detener", servicePi(ACTION_STOP, 2)).build());
        if (determinate) b.setProgress(100, pct, false);
        return b.build();
    }

    private void refreshNotification(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now - lastNotif < 1500) return;
        lastNotif = now;
        long total = Math.max(1, TrainingState.totalSteps);
        int pct = (int) Math.min(100, TrainingState.step * 100 / total);
        String err = TrainingState.loss >= 0 ? " · error " + String.format(java.util.Locale.US, "%.2f", TrainingState.loss) : "";
        String text = (TrainingState.paused ? "En pausa" : TrainingState.status) + " · " + pct + "%" + err;
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_ID, buildNotification(text, pct, true));
    }

    private void finishNotification() {
        // La notificación de avance se quita con stopForeground; no dejamos otra.
    }

    @Override
    public void onDestroy() {
        TrainingState.stopRequested = true;
        super.onDestroy();
    }
}
