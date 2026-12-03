package com.cerebrolab.app;

import java.util.ArrayList;
import java.util.List;

/** Para qué se quiere la IA. Decide la plantilla, el formato del chat y los datos de ejemplo. */
public final class Purpose {
    public final String id;
    public final String title;
    public final String desc;
    public final boolean supported;
    public final String templateKey;
    public final int ctx;
    public final boolean chat;
    public final String seed;
    public final String dataHint;

    private Purpose(String id, String title, String desc, boolean supported, String templateKey, int ctx,
                    boolean chat, String seed, String dataHint) {
        this.id = id;
        this.title = title;
        this.desc = desc;
        this.supported = supported;
        this.templateKey = templateKey;
        this.ctx = ctx;
        this.chat = chat;
        this.seed = seed;
        this.dataHint = dataHint;
    }

    public static final List<Purpose> ALL = new ArrayList<>();

    static {
        ALL.add(new Purpose("chat", "Chat de respuestas y conversación natural",
                "Conversa contigo: le escribes una pregunta y responde.",
                true, "pequena", 32, true, Seeds.CHAT,
                "Para chatear le sirven diálogos con el formato «P: pregunta» y «R: respuesta». "
                        + "Usa «Charlas de ejemplo», pega tus propias charlas o corrige sus respuestas en el chat."));
        ALL.add(new Purpose("codigo", "Código",
                "Aprende a escribir código parecido al que lee.",
                true, "mediana", 40, false, Seeds.CODE,
                "Dale mucho código del lenguaje que quieras: usa «URL de texto» con archivos «raw» de GitHub "
                        + "o pega tu propio código."));
        ALL.add(new Purpose("general", "General",
                "Aprende un idioma y completa textos. Sirve para probar y experimentar.",
                true, "pequena", 24, false, Seeds.GENERAL,
                "Wikipedia en español y los libros de Project Gutenberg son un buen comienzo."));
        ALL.add(new Purpose("imagenes", "Generar imágenes",
                "Todavía no disponible: entrenar esto desde cero en un celular no da buenos resultados.",
                false, "pequena", 24, false, Seeds.GENERAL, ""));
        ALL.add(new Purpose("videos", "Hacer vídeos",
                "Todavía no disponible: necesita mucha más memoria y tiempo que un celular.",
                false, "pequena", 24, false, Seeds.GENERAL, ""));
    }

    public static Purpose byId(String id) {
        for (Purpose p : ALL) if (p.id.equals(id)) return p;
        return ALL.get(2);
    }
}
