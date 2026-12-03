package com.cerebrolab.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Random;

/**
 * Fuentes de datos para entrenar. Todas bajan el texto en lotes pequeños (nunca archivos enteros
 * en la RAM). Para conectar otro celular o una base de datos de una empresa basta con
 * «URL de texto»: cualquier dirección que devuelva texto o JSON.
 */
public final class DataSources {
    private DataSources() {}

    public interface Progress {
        void update(String text);

        boolean cancelled();
    }

    public static final String[] NAMES = {
            "Wikipedia en español",
            "Libro de Project Gutenberg",
            "Hugging Face (datasets)",
            "URL de texto / otro celular / servidor",
            "Charlas de ejemplo (ya incluidas)"
    };

    public static final String[] DESCRIPTIONS = {
            "Resúmenes de artículos al azar. Gratis y sin cuenta. Bueno para IA general.",
            "Libros libres en texto. Escribe el número del libro (ej. 2000 = Don Quijote).",
            "Datasets públicos de Hugging Face. Por defecto, Wikipedia en español.",
            "Cualquier dirección que devuelva texto o JSON. Sirve para GitHub «raw» (código), un celular viejo "
                    + "usado como base de datos (ej. http://192.168.1.50:8000/datos.txt) o la API de una empresa.",
            "Las charlas de ejemplo ya vienen con la IA. Aquí no hay nada que descargar."
    };

    private static final String UA = "CerebroLab/1.0 (app Android educativa)";

    // ------------------------------------------------------------------ Wikipedia

    public static String wikipedia(int maxChars, Progress p) throws Exception {
        StringBuilder sb = new StringBuilder();
        String url = "https://es.wikipedia.org/w/api.php?action=query&format=json&generator=random"
                + "&grnnamespace=0&grnlimit=20&prop=extracts&exintro=1&explaintext=1&exlimit=max";
        int rounds = 0;
        while (sb.length() < maxChars && rounds < 300) {
            if (p.cancelled()) break;
            rounds++;
            String body = http(url, null, 2_000_000);
            JSONObject pages = new JSONObject(body).getJSONObject("query").getJSONObject("pages");
            Iterator<String> it = pages.keys();
            while (it.hasNext()) {
                JSONObject page = pages.getJSONObject(it.next());
                String ex = page.optString("extract", "").trim();
                if (ex.length() < 80) continue;
                sb.append(ex).append("\n\n");
            }
            p.update("Wikipedia: " + (sb.length() / 1024) + " KB descargados");
        }
        return cut(sb, maxChars);
    }

    // ------------------------------------------------------------------ Project Gutenberg

    public static String gutenberg(String bookId, int maxChars, Progress p) throws Exception {
        String id = bookId.trim();
        if (!id.matches("\\d{1,6}")) throw new IOException("El número del libro debe ser solo dígitos.");
        String text;
        try {
            p.update("Descargando libro " + id + "...");
            text = http("https://www.gutenberg.org/cache/epub/" + id + "/pg" + id + ".txt", null, 8_000_000);
        } catch (IOException e) {
            text = http("https://www.gutenberg.org/files/" + id + "/" + id + "-0.txt", null, 8_000_000);
        }
        int s = text.indexOf("*** START OF");
        if (s >= 0) {
            int nl = text.indexOf('\n', s);
            if (nl > 0) text = text.substring(nl + 1);
        }
        int e = text.indexOf("*** END OF");
        if (e > 0) text = text.substring(0, e);
        text = text.replace("\r", "");
        if (text.length() > maxChars) {
            int start = new Random().nextInt(text.length() - maxChars);
            int nl = text.indexOf('\n', start);
            if (nl > 0 && nl < start + 2000) start = nl + 1;
            text = text.substring(start, Math.min(text.length(), start + maxChars));
        }
        return text;
    }

    // ------------------------------------------------------------------ Hugging Face

    public static String huggingFace(String dataset, String config, String split, String column, int maxChars,
                                     Progress p) throws Exception {
        StringBuilder sb = new StringBuilder();
        Random rnd = new Random();
        int offset = rnd.nextInt(20000);
        int rounds = 0;
        boolean retriedZero = false;
        while (sb.length() < maxChars && rounds < 400) {
            if (p.cancelled()) break;
            rounds++;
            String url = "https://datasets-server.huggingface.co/rows?dataset=" + enc(dataset)
                    + "&config=" + enc(config) + "&split=" + enc(split)
                    + "&offset=" + offset + "&length=20";
            String body;
            try {
                body = http(url, null, 4_000_000);
            } catch (IOException ex) {
                if (!retriedZero && offset > 0) {
                    offset = 0;
                    retriedZero = true;
                    continue;
                }
                throw ex;
            }
            JSONArray rows = new JSONObject(body).getJSONArray("rows");
            if (rows.length() == 0) {
                if (!retriedZero && offset > 0) {
                    offset = 0;
                    retriedZero = true;
                    continue;
                }
                break;
            }
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.getJSONObject(i).getJSONObject("row");
                String t = row.optString(column, "").trim();
                if (t.length() < 40) continue;
                if (t.length() > 3000) t = t.substring(0, 3000);
                sb.append(t).append("\n\n");
            }
            offset += 20;
            p.update("Hugging Face: " + (sb.length() / 1024) + " KB descargados");
        }
        if (sb.length() == 0) throw new IOException("No llegaron datos. Revisa el nombre del dataset, config, split y columna.");
        return cut(sb, maxChars);
    }

    // ------------------------------------------------------------------ URL de texto

    public static String url(String address, String token, int maxChars, Progress p) throws Exception {
        String a = address.trim();
        if (!a.startsWith("http://") && !a.startsWith("https://")) a = "https://" + a;
        p.update("Conectando con " + a + " ...");
        String body = http(a, token, maxChars * 4 + 4096);
        String t = body.trim();
        StringBuilder sb = new StringBuilder();
        try {
            if (t.startsWith("[")) {
                JSONArray arr = new JSONArray(t);
                for (int i = 0; i < arr.length() && sb.length() < maxChars; i++) {
                    Object o = arr.get(i);
                    if (o instanceof JSONObject) sb.append(pickText((JSONObject) o)).append("\n\n");
                    else sb.append(String.valueOf(o)).append("\n\n");
                }
                return cut(sb, maxChars);
            }
            if (t.startsWith("{")) {
                JSONObject obj = new JSONObject(t);
                for (String key : new String[]{"data", "rows", "items", "texts"}) {
                    JSONArray arr = obj.optJSONArray(key);
                    if (arr != null) {
                        for (int i = 0; i < arr.length() && sb.length() < maxChars; i++) {
                            Object o = arr.get(i);
                            if (o instanceof JSONObject) sb.append(pickText((JSONObject) o)).append("\n\n");
                            else sb.append(String.valueOf(o)).append("\n\n");
                        }
                        return cut(sb, maxChars);
                    }
                }
                String one = pickText(obj);
                if (!one.isEmpty()) return cut(new StringBuilder(one), maxChars);
            }
        } catch (org.json.JSONException ignored) {
            // no era JSON: se usa como texto normal
        }
        return cut(new StringBuilder(body), maxChars);
    }

    private static String pickText(JSONObject o) {
        for (String k : new String[]{"text", "texto", "content", "contenido", "body", "answer"}) {
            String v = o.optString(k, "");
            if (!v.isEmpty()) return v;
        }
        String q = o.optString("question", o.optString("pregunta", ""));
        String r = o.optString("response", o.optString("respuesta", ""));
        if (!q.isEmpty() && !r.isEmpty()) return "P: " + q.replace('\n', ' ') + "\nR: " + r.replace('\n', ' ');
        return "";
    }

    // ------------------------------------------------------------------ utilidades

    private static String cut(StringBuilder sb, int maxChars) {
        if (sb.length() > maxChars) sb.setLength(maxChars);
        return sb.toString();
    }

    private static String enc(String s) throws IOException {
        return URLEncoder.encode(s.trim(), "UTF-8");
    }

    /** Descarga texto leyendo como máximo maxBytes (para no llenar la RAM). */
    static String http(String address, String token, int maxBytes) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept-Encoding", "identity");
        if (token != null && !token.trim().isEmpty()) {
            c.setRequestProperty("Authorization", "Bearer " + token.trim());
        }
        int code = c.getResponseCode();
        if (code < 200 || code >= 300) {
            c.disconnect();
            throw new IOException("El servidor respondió " + code);
        }
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[1 << 15];
            int n;
            int total = 0;
            while (total < maxBytes && (n = in.read(buf, 0, Math.min(buf.length, maxBytes - total))) > 0) {
                bos.write(buf, 0, n);
                total += n;
            }
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
    }
}
