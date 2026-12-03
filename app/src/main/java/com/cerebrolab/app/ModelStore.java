package com.cerebrolab.app;

import android.content.Context;

import com.cerebrolab.engine.Net;
import com.cerebrolab.engine.NetConfig;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Guarda las IAs en el almacenamiento de la app: pesos, arquitectura, datos y chats. */
public final class ModelStore {
    private ModelStore() {}

    public static final long MAX_CORPUS_BYTES = 6L * 1024 * 1024;

    public static final class Info {
        public String id;
        public String name;
        public String purpose = "general";
        public long created;
        public long steps;
        public float lastLoss = -1f;
        public ArchSpec arch;
        public List<Float> loss = new ArrayList<>();
    }

    private static File root(Context c) {
        File f = new File(c.getFilesDir(), "models");
        if (!f.exists()) f.mkdirs();
        return f;
    }

    public static File dir(Context c, String id) {
        return new File(root(c), id);
    }

    private static File meta(Context c, String id) {
        return new File(dir(c, id), "meta.json");
    }

    private static File weights(Context c, String id) {
        return new File(dir(c, id), "weights.bin");
    }

    private static File corpusFile(Context c, String id) {
        return new File(dir(c, id), "corpus.txt");
    }

    private static File chatFile(Context c, String id) {
        return new File(dir(c, id), "chat.txt");
    }

    // ------------------------------------------------------------------ lista / crear / borrar

    public static List<Info> list(Context c) {
        List<Info> out = new ArrayList<>();
        File[] dirs = root(c).listFiles();
        if (dirs != null) {
            for (File d : dirs) {
                if (!d.isDirectory()) continue;
                try {
                    Info i = load(c, d.getName());
                    if (i != null) out.add(i);
                } catch (Exception ignored) {
                    // modelo dañado: se ignora
                }
            }
        }
        Collections.sort(out, new Comparator<Info>() {
            @Override
            public int compare(Info a, Info b) {
                return Long.compare(b.created, a.created);
            }
        });
        return out;
    }

    public static Info create(Context c, String name, String purposeId, ArchSpec arch) throws Exception {
        arch.toNetConfig(); // valida
        Info i = new Info();
        i.id = "m" + System.currentTimeMillis();
        i.name = name;
        i.purpose = purposeId;
        i.created = System.currentTimeMillis();
        i.arch = arch;
        dir(c, i.id).mkdirs();
        saveMeta(c, i);
        return i;
    }

    public static Info load(Context c, String id) throws Exception {
        File f = meta(c, id);
        if (!f.exists()) return null;
        JSONObject o = new JSONObject(readText(f));
        Info i = new Info();
        i.id = id;
        i.name = o.optString("name", "IA");
        i.purpose = o.optString("purpose", "general");
        i.created = o.optLong("created", 0);
        i.steps = o.optLong("steps", 0);
        i.lastLoss = (float) o.optDouble("lastLoss", -1);
        i.arch = ArchSpec.fromJson(o.getJSONObject("arch"));
        JSONArray la = o.optJSONArray("loss");
        if (la != null) {
            for (int k = 0; k < la.length(); k++) i.loss.add((float) la.getDouble(k));
        }
        return i;
    }

    public static void saveMeta(Context c, Info i) throws Exception {
        JSONObject o = new JSONObject();
        o.put("name", i.name);
        o.put("purpose", i.purpose);
        o.put("created", i.created);
        o.put("steps", i.steps);
        o.put("lastLoss", i.lastLoss);
        o.put("arch", i.arch.toJson());
        JSONArray la = new JSONArray();
        for (Float f : i.loss) la.put((double) f);
        o.put("loss", la);
        File tmp = new File(dir(c, i.id), "meta.tmp");
        writeText(tmp, o.toString());
        File dst = meta(c, i.id);
        if (dst.exists()) dst.delete();
        if (!tmp.renameTo(dst)) throw new IOException("No se pudo guardar la IA");
    }

    public static void delete(Context c, String id) {
        deleteRec(dir(c, id));
    }

    private static void deleteRec(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteRec(k);
        f.delete();
    }

    // ------------------------------------------------------------------ pesos

    public static boolean hasWeights(Context c, String id) {
        return weights(c, id).exists();
    }

    public static long weightsFileBytes(Context c, String id) {
        File f = weights(c, id);
        return f.exists() ? f.length() : 0;
    }

    /** Crea la red. Si hay pesos guardados que encajan, los carga; si no, empieza de cero. */
    public static Net loadNet(Context c, Info info) throws Exception {
        NetConfig cfg = info.arch.toNetConfig();
        Net net = new Net(cfg, System.nanoTime());
        File w = weights(c, info.id);
        if (w.exists()) {
            try (InputStream in = new BufferedInputStream(new FileInputStream(w), 1 << 16)) {
                net.read(in);
            } catch (IOException e) {
                net = new Net(cfg, System.nanoTime()); // pesos incompatibles: empieza de cero
            }
        }
        return net;
    }

    public static void saveWeights(Context c, Info info, Net net) throws IOException {
        File tmp = new File(dir(c, info.id), "weights.tmp");
        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(tmp), 1 << 16)) {
            net.write(out);
        }
        File dst = weights(c, info.id);
        if (dst.exists()) dst.delete();
        if (!tmp.renameTo(dst)) throw new IOException("No se pudieron guardar los pesos");
    }

    public static void resetWeights(Context c, Info info) throws Exception {
        weights(c, info.id).delete();
        info.steps = 0;
        info.lastLoss = -1f;
        info.loss.clear();
        saveMeta(c, info);
    }

    // ------------------------------------------------------------------ datos y chats

    public static long corpusBytes(Context c, String id) {
        File f = corpusFile(c, id);
        return f.exists() ? f.length() : 0;
    }

    public static long chatBytes(Context c, String id) {
        File f = chatFile(c, id);
        return f.exists() ? f.length() : 0;
    }

    public static String readCorpus(Context c, String id) throws IOException {
        File f = corpusFile(c, id);
        return f.exists() ? readText(f) : "";
    }

    public static String readChat(Context c, String id) throws IOException {
        File f = chatFile(c, id);
        return f.exists() ? readText(f) : "";
    }

    /** Añade texto a los datos de la IA. Si pasa del tope, se quedan los datos más nuevos. */
    public static void appendCorpus(Context c, String id, String text) throws IOException {
        File f = corpusFile(c, id);
        try (FileOutputStream out = new FileOutputStream(f, true)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.write('\n');
        }
        if (f.length() > MAX_CORPUS_BYTES) {
            String all = readText(f);
            int cut = all.length() - (int) (MAX_CORPUS_BYTES * 3 / 4);
            if (cut > 0) all = all.substring(cut);
            writeText(f, all);
        }
    }

    public static void clearCorpus(Context c, String id) {
        corpusFile(c, id).delete();
    }

    public static void appendChat(Context c, String id, String question, String answer) throws IOException {
        File f = chatFile(c, id);
        String q = question.replace('\n', ' ').trim();
        String a = answer.replace('\n', ' ').trim();
        try (FileOutputStream out = new FileOutputStream(f, true)) {
            out.write(("P: " + q + "\nR: " + a + "\n\n").getBytes(StandardCharsets.UTF_8));
        }
    }

    public static void clearChat(Context c, String id) {
        chatFile(c, id).delete();
    }

    /** Texto con el que se entrena: datos descargados + ejemplos del propósito + charlas enseñadas. */
    public static String buildTrainingText(Context c, Info info) throws IOException {
        Purpose p = Purpose.byId(info.purpose);
        StringBuilder sb = new StringBuilder();
        sb.append(readCorpus(c, info.id)).append('\n');
        sb.append(p.seed).append(p.seed);
        String chat = readChat(c, info.id);
        for (int i = 0; i < 4; i++) sb.append(chat);
        return sb.toString();
    }

    // ------------------------------------------------------------------ utilidades

    static String readText(File f) throws IOException {
        try (InputStream in = new BufferedInputStream(new FileInputStream(f), 1 << 16)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream((int) Math.min(f.length() + 16, 1 << 26));
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    static void writeText(File f, String s) throws IOException {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(s.getBytes(StandardCharsets.UTF_8));
        }
    }
}
