package com.cerebrolab.app;

import com.cerebrolab.engine.NetConfig;
import com.cerebrolab.engine.Vocab;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Arquitectura de la IA como un grafo de bloques (lo que se dibuja en el editor tipo n8n).
 * Cada tipo de bloque es una pieza que se puede mover y conectar.
 */
public final class ArchSpec {
    public static final String ENTRADA = "entrada";
    public static final String MEMORIA = "memoria";
    public static final String APRENDIZAJE = "aprendizaje";
    public static final String DESCARTE = "descarte";
    public static final String SALIDA = "salida";

    /** Tipos que se pueden añadir desde la paleta, en este orden. */
    public static final String[] PALETTE = {APRENDIZAJE, DESCARTE, ENTRADA, MEMORIA, SALIDA};

    public static final class Block {
        public String id;
        public String type;
        public float x, y;
        /** entrada: caracteres que mira. memoria: tamaño del vector. aprendizaje: neuronas. */
        public int n;
        /** aprendizaje: 0 = relu, 1 = tanh */
        public int act;
        /** descarte: probabilidad de apagar neuronas */
        public float p = 0.1f;

        public Block copy() {
            Block b = new Block();
            b.id = id;
            b.type = type;
            b.x = x;
            b.y = y;
            b.n = n;
            b.act = act;
            b.p = p;
            return b;
        }
    }

    public static final class Link {
        public String from, to;

        public Link(String from, String to) {
            this.from = from;
            this.to = to;
        }
    }

    public static final class ArchException extends Exception {
        public ArchException(String msg) {
            super(msg);
        }
    }

    public final List<Block> blocks = new ArrayList<>();
    public final List<Link> links = new ArrayList<>();

    // ------------------------------------------------------------------ textos para personas

    public static String title(String type) {
        switch (type) {
            case ENTRADA:
                return "Entrada de texto";
            case MEMORIA:
                return "Memoria de palabras";
            case APRENDIZAJE:
                return "Capa de aprendizaje";
            case DESCARTE:
                return "Descarte";
            case SALIDA:
                return "Salida";
            default:
                return type;
        }
    }

    public static String help(String type) {
        switch (type) {
            case ENTRADA:
                return "Por aquí entra el texto. El número es cuántas letras anteriores mira la IA para adivinar la siguiente. "
                        + "Más letras = entiende más contexto, pero pesa y tarda más.";
            case MEMORIA:
                return "Cada letra se convierte en una lista de números que la IA aprende (su \"significado\"). "
                        + "Un número más grande permite más detalle, pero ocupa más.";
            case APRENDIZAJE:
                return "Aquí está lo que realmente aprende. Las neuronas son como sus \"pensamientos\": más neuronas = "
                        + "más capacidad, pero más peso y más lento. Puedes poner varias capas una tras otra.";
            case DESCARTE:
                return "Apaga neuronas al azar mientras entrena para que la IA no se limite a memorizar. "
                        + "Ponlo después de una capa de aprendizaje. 0.1 = apaga el 10%.";
            case SALIDA:
                return "Aquí la IA decide cuál es la siguiente letra más probable. Una letra tras otra forma sus respuestas.";
            default:
                return "";
        }
    }

    public static String summary(Block b) {
        switch (b.type) {
            case ENTRADA:
                return "mira " + b.n + " letras";
            case MEMORIA:
                return "vector de " + b.n;
            case APRENDIZAJE:
                return b.n + " neuronas · " + (b.act == 1 ? "tanh" : "relu");
            case DESCARTE:
                return "apaga " + Math.round(b.p * 100) + "%";
            case SALIDA:
                return "elige la siguiente letra";
            default:
                return "";
        }
    }

    // ------------------------------------------------------------------ edición

    public Block find(String id) {
        for (Block b : blocks) if (b.id.equals(id)) return b;
        return null;
    }

    public String newId() {
        int i = 1;
        while (true) {
            String id = "b" + i;
            if (find(id) == null) return id;
            i++;
        }
    }

    public Block newBlock(String type, float x, float y) {
        Block b = new Block();
        b.id = newId();
        b.type = type;
        b.x = x;
        b.y = y;
        switch (type) {
            case ENTRADA:
                b.n = 24;
                break;
            case MEMORIA:
                b.n = 16;
                break;
            case APRENDIZAJE:
                b.n = 256;
                break;
            case DESCARTE:
                b.p = 0.1f;
                break;
            default:
                break;
        }
        blocks.add(b);
        return b;
    }

    public void removeBlock(String id) {
        Block b = find(id);
        if (b != null) blocks.remove(b);
        removeLinksOf(id);
    }

    public void removeLinksOf(String id) {
        for (int i = links.size() - 1; i >= 0; i--) {
            Link l = links.get(i);
            if (l.from.equals(id) || l.to.equals(id)) links.remove(i);
        }
    }

    /** Une dos bloques. Un bloque tiene una sola salida y una sola entrada. */
    public void connect(String from, String to) {
        if (from.equals(to)) return;
        for (int i = links.size() - 1; i >= 0; i--) {
            Link l = links.get(i);
            if (l.from.equals(from) || l.to.equals(to)) links.remove(i);
        }
        links.add(new Link(from, to));
    }

    public void disconnect(String from, String to) {
        for (int i = links.size() - 1; i >= 0; i--) {
            Link l = links.get(i);
            if (l.from.equals(from) && l.to.equals(to)) links.remove(i);
        }
    }

    public ArchSpec copy() {
        ArchSpec c = new ArchSpec();
        for (Block b : blocks) c.blocks.add(b.copy());
        for (Link l : links) c.links.add(new Link(l.from, l.to));
        return c;
    }

    // ------------------------------------------------------------------ validación

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** Recorre la cadena Entrada → ... → Salida. Devuelve los bloques en orden o lanza un error en español. */
    public List<Block> chain() throws ArchException {
        Block entrada = null, salida = null;
        int nEntrada = 0, nMemoria = 0, nSalida = 0;
        for (Block b : blocks) {
            switch (b.type) {
                case ENTRADA:
                    nEntrada++;
                    entrada = b;
                    break;
                case MEMORIA:
                    nMemoria++;
                    break;
                case SALIDA:
                    nSalida++;
                    salida = b;
                    break;
                default:
                    break;
            }
        }
        if (nEntrada == 0) throw new ArchException("Falta el bloque «Entrada de texto».");
        if (nEntrada > 1) throw new ArchException("Solo puede haber una «Entrada de texto».");
        if (nMemoria == 0) throw new ArchException("Falta el bloque «Memoria de palabras».");
        if (nMemoria > 1) throw new ArchException("Solo puede haber una «Memoria de palabras».");
        if (nSalida == 0) throw new ArchException("Falta el bloque «Salida».");
        if (nSalida > 1) throw new ArchException("Solo puede haber una «Salida».");

        Map<String, String> next = new HashMap<>();
        Set<String> hasIn = new HashSet<>();
        for (Link l : links) {
            Block a = find(l.from), b = find(l.to);
            if (a == null || b == null) continue;
            if (next.containsKey(l.from))
                throw new ArchException("«" + title(a.type) + "» tiene más de una salida conectada.");
            if (hasIn.contains(l.to))
                throw new ArchException("«" + title(b.type) + "» recibe más de una conexión.");
            next.put(l.from, l.to);
            hasIn.add(l.to);
        }
        if (hasIn.contains(entrada.id)) throw new ArchException("La «Entrada de texto» no puede recibir conexiones.");

        List<Block> order = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Block cur = entrada;
        while (cur != null) {
            if (!seen.add(cur.id)) throw new ArchException("Hay un círculo en las conexiones.");
            order.add(cur);
            String nid = next.get(cur.id);
            cur = nid == null ? null : find(nid);
        }
        Block last = order.get(order.size() - 1);
        if (!last.type.equals(SALIDA)) {
            throw new ArchException("La cadena se corta en «" + title(last.type)
                    + "». Conéctala hasta la «Salida».");
        }
        if (order.size() < 2 || !order.get(1).type.equals(MEMORIA)) {
            throw new ArchException("Después de la «Entrada de texto» va la «Memoria de palabras».");
        }
        for (int i = 2; i < order.size() - 1; i++) {
            String t = order.get(i).type;
            if (!t.equals(APRENDIZAJE) && !t.equals(DESCARTE)) {
                throw new ArchException("«" + title(t) + "» no puede ir en medio de la cadena.");
            }
        }
        if (seen.size() != blocks.size()) {
            throw new ArchException("Hay bloques sueltos sin conectar a la cadena.");
        }
        return order;
    }

    public NetConfig toNetConfig() throws ArchException {
        List<Block> order = chain();
        NetConfig cfg = new NetConfig();
        cfg.ctx = clamp(order.get(0).n, 4, 64);
        cfg.embDim = clamp(order.get(1).n, 4, 64);
        for (int i = 2; i < order.size() - 1; i++) {
            Block b = order.get(i);
            if (b.type.equals(APRENDIZAJE)) {
                cfg.hidden.add(NetConfig.Hidden.dense(clamp(b.n, 8, 2048),
                        b.act == 1 ? NetConfig.ACT_TANH : NetConfig.ACT_RELU));
            } else {
                cfg.hidden.add(NetConfig.Hidden.dropout(Math.max(0f, Math.min(0.6f, b.p))));
            }
        }
        return cfg;
    }

    /** Peso en bytes de cada bloque (id → bytes). Vacío si la cadena no es válida. */
    public Map<String, Long> blockBytes() {
        Map<String, Long> out = new HashMap<>();
        try {
            List<Block> order = chain();
            int V = Vocab.SIZE;
            int D = clamp(order.get(1).n, 4, 64);
            int size = clamp(order.get(0).n, 4, 64) * D;
            out.put(order.get(0).id, 0L);
            out.put(order.get(1).id, (long) V * D * 4L);
            for (int i = 2; i < order.size() - 1; i++) {
                Block b = order.get(i);
                if (b.type.equals(APRENDIZAJE)) {
                    int units = clamp(b.n, 8, 2048);
                    out.put(b.id, ((long) size * units + units) * 4L);
                    size = units;
                } else {
                    out.put(b.id, 0L);
                }
            }
            out.put(order.get(order.size() - 1).id, ((long) size * V + V) * 4L);
        } catch (ArchException e) {
            out.clear();
        }
        return out;
    }

    // ------------------------------------------------------------------ JSON

    public JSONObject toJson() throws JSONException {
        JSONArray bs = new JSONArray();
        for (Block b : blocks) {
            JSONObject o = new JSONObject();
            o.put("id", b.id);
            o.put("type", b.type);
            o.put("x", b.x);
            o.put("y", b.y);
            o.put("n", b.n);
            o.put("act", b.act);
            o.put("p", b.p);
            bs.put(o);
        }
        JSONArray ls = new JSONArray();
        for (Link l : links) {
            JSONObject o = new JSONObject();
            o.put("from", l.from);
            o.put("to", l.to);
            ls.put(o);
        }
        JSONObject root = new JSONObject();
        root.put("blocks", bs);
        root.put("links", ls);
        return root;
    }

    public static ArchSpec fromJson(JSONObject root) throws JSONException {
        ArchSpec a = new ArchSpec();
        JSONArray bs = root.getJSONArray("blocks");
        for (int i = 0; i < bs.length(); i++) {
            JSONObject o = bs.getJSONObject(i);
            Block b = new Block();
            b.id = o.getString("id");
            b.type = o.getString("type");
            b.x = (float) o.optDouble("x", 0);
            b.y = (float) o.optDouble("y", 0);
            b.n = o.optInt("n", 0);
            b.act = o.optInt("act", 0);
            b.p = (float) o.optDouble("p", 0.1);
            a.blocks.add(b);
        }
        JSONArray ls = root.optJSONArray("links");
        if (ls != null) {
            for (int i = 0; i < ls.length(); i++) {
                JSONObject o = ls.getJSONObject(i);
                a.links.add(new Link(o.getString("from"), o.getString("to")));
            }
        }
        return a;
    }

    // ------------------------------------------------------------------ plantillas

    public static final String[] TEMPLATE_KEYS = {"minima", "pequena", "mediana"};
    public static final String[] TEMPLATE_NAMES = {
            "Mínima (rápida, muy pequeña)", "Pequeña (recomendada)", "Mediana (más capacidad, más lenta)"};

    /** ctx = cuántas letras mira; 0 = el valor por defecto de la plantilla. */
    public static ArchSpec template(String key, int ctx) {
        int c, d;
        int[] layers;
        boolean drop = false;
        switch (key) {
            case "minima":
                c = 12;
                d = 12;
                layers = new int[]{128};
                break;
            case "mediana":
                c = 32;
                d = 24;
                layers = new int[]{512, 512};
                drop = true;
                break;
            default:
                c = 24;
                d = 16;
                layers = new int[]{256, 256};
                break;
        }
        if (ctx > 0) c = ctx;
        ArchSpec a = new ArchSpec();
        float y = 0;
        String prev = null;
        Block b = a.newBlock(ENTRADA, 0, y);
        b.n = c;
        prev = b.id;
        y += 150;
        b = a.newBlock(MEMORIA, 0, y);
        b.n = d;
        a.links.add(new Link(prev, b.id));
        prev = b.id;
        for (int i = 0; i < layers.length; i++) {
            y += 150;
            b = a.newBlock(APRENDIZAJE, 0, y);
            b.n = layers[i];
            a.links.add(new Link(prev, b.id));
            prev = b.id;
            if (drop && i < layers.length - 1) {
                y += 150;
                b = a.newBlock(DESCARTE, 0, y);
                b.p = 0.1f;
                a.links.add(new Link(prev, b.id));
                prev = b.id;
            }
        }
        y += 150;
        b = a.newBlock(SALIDA, 0, y);
        a.links.add(new Link(prev, b.id));
        return a;
    }
}
