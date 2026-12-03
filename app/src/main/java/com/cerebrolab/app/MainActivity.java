package com.cerebrolab.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.cerebrolab.engine.Net;
import com.cerebrolab.engine.NetConfig;
import com.cerebrolab.engine.Vocab;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Random;

public class MainActivity extends Activity {
    private static final int REQ_FILE = 11;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private FrameLayout content;
    private final Deque<Runnable> stack = new ArrayDeque<>();
    private Runnable current;
    private Runnable backGuard;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Runnable poll;
    private String importModelId;
    private volatile boolean dlCancel;

    private interface StringCb {
        void on(String s);
    }

    private abstract static class Sel implements AdapterView.OnItemSelectedListener {
        abstract void on(int pos);

        @Override
        public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
            on(position);
        }

        @Override
        public void onNothingSelected(AdapterView<?> parent) {
        }
    }

    // ================================================================== ciclo de vida

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        content = new FrameLayout(this);
        content.setBackgroundColor(Ui.BG);
        setContentView(content);
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        go(new Runnable() {
            @Override
            public void run() {
                showHome();
            }
        });
    }

    @Override
    protected void onDestroy() {
        stopPoll();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (backGuard != null) {
            backGuard.run();
            return;
        }
        popBack();
    }

    private void popBack() {
        if (!stack.isEmpty()) {
            current = stack.pop();
            current.run();
        } else {
            finish();
        }
    }

    private void go(Runnable r) {
        if (current != null) stack.push(current);
        current = r;
        r.run();
    }

    private void replaceTop(Runnable r) {
        current = r;
        r.run();
    }

    private void refresh() {
        if (current != null) current.run();
    }

    // ================================================================== utilidades de pantalla

    private void stopPoll() {
        if (poll != null) ui.removeCallbacks(poll);
        poll = null;
    }

    private void startPoll(Runnable r) {
        stopPoll();
        poll = r;
        ui.post(r);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private LinearLayout page(String title, boolean back) {
        stopPoll();
        backGuard = null;
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 16);
        col.setPadding(p, p, p, p);
        sv.addView(col, new ScrollView.LayoutParams(MATCH, WRAP));
        content.removeAllViews();
        content.addView(sv, new FrameLayout.LayoutParams(MATCH, MATCH));
        if (title != null) col.addView(header(title, back));
        return col;
    }

    private LinearLayout pageFixed(String title) {
        stopPoll();
        backGuard = null;
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 12);
        col.setPadding(p, p, p, p);
        content.removeAllViews();
        content.addView(col, new FrameLayout.LayoutParams(MATCH, MATCH));
        col.addView(header(title, true));
        return col;
    }

    private View header(String title, boolean back) {
        LinearLayout r = Ui.row(this);
        if (back) {
            Button b = Ui.secondary(this, "←", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onBackPressed();
                }
            });
            r.addView(b, new LinearLayout.LayoutParams(Ui.dp(this, 56), WRAP));
        }
        TextView t = Ui.text(this, title, 20, Ui.TEXT, true);
        t.setPadding(Ui.dp(this, back ? 12 : 0), 0, 0, 0);
        r.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1f));
        r.setPadding(0, 0, 0, Ui.dp(this, 10));
        return r;
    }

    private Spinner spinner(String[] items, int sel, AdapterView.OnItemSelectedListener l) {
        Spinner s = new Spinner(this);
        s.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, items));
        s.setSelection(sel);
        if (l != null) s.setOnItemSelectedListener(l);
        return s;
    }

    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert);
    }

    private void confirm(String title, String msg, String yes, final Runnable onYes) {
        dialog().setTitle(title).setMessage(msg)
                .setPositiveButton(yes, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        onYes.run();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void inputDialog(String title, String hint, String initial, boolean multiline, final StringCb ok) {
        final EditText e = Ui.edit(this, hint, initial, false);
        if (multiline) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            e.setMinLines(5);
            e.setGravity(Gravity.TOP);
        }
        LinearLayout box = new LinearLayout(this);
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), 0);
        box.addView(e, new LinearLayout.LayoutParams(MATCH, WRAP));
        dialog().setTitle(title).setView(box)
                .setPositiveButton("Aceptar", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        ok.on(e.getText().toString());
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private ModelStore.Info loadInfo(String id) {
        try {
            ModelStore.Info i = ModelStore.load(this, id);
            if (i != null) return i;
        } catch (Exception ignored) {
            // se muestra el aviso de abajo
        }
        toast("No encuentro esa IA.");
        return null;
    }

    private long weightBytes(ModelStore.Info info) {
        try {
            return info.arch.toNetConfig().paramCount(Vocab.SIZE) * 4L;
        } catch (Exception e) {
            return 0;
        }
    }

    private boolean trainingMine(String id) {
        return TrainingState.running && id.equals(TrainingState.modelId);
    }

    // ================================================================== inicio

    private void showHome() {
        LinearLayout col = page(null, false);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.portada);
        logo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable oval = new GradientDrawable();
        oval.setShape(GradientDrawable.OVAL);
        oval.setColor(Ui.CARD);
        logo.setBackground(oval);
        logo.setClipToOutline(true);
        int sz = Ui.dp(this, 150);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(sz, sz);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = Ui.dp(this, 8);
        col.addView(logo, lp);

        TextView t = Ui.text(this, "CerebroLab", 30, Ui.TEXT, true);
        t.setGravity(Gravity.CENTER);
        col.addView(t, Ui.wrapMatch(this, 10, 0));
        TextView s = Ui.text(this, "Crea y entrena tus propias IAs en tu celular", 14, Ui.MUTED, false);
        s.setGravity(Gravity.CENTER);
        col.addView(s, Ui.wrapMatch(this, 2, 16));

        col.addView(Ui.primary(this, "＋  Crear una IA nueva", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                go(new Runnable() {
                    @Override
                    public void run() {
                        showNew();
                    }
                });
            }
        }), Ui.wrapMatch(this, 0, 8));
        col.addView(Ui.secondary(this, "Mi celular · RAM y ajustes", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                go(new Runnable() {
                    @Override
                    public void run() {
                        showDevice();
                    }
                });
            }
        }), Ui.wrapMatch(this, 0, 0));

        col.addView(Ui.section(this, "Mis IAs"));
        List<ModelStore.Info> list = ModelStore.list(this);
        if (list.isEmpty()) {
            col.addView(Ui.text(this, "Todavía no tienes ninguna. Toca «Crear una IA nueva».", 14, Ui.MUTED, false));
        }
        for (final ModelStore.Info info : list) {
            LinearLayout card = Ui.card(this);
            card.addView(Ui.text(this, info.name, 18, Ui.TEXT, true));
            String running = trainingMine(info.id) ? " · entrenando ahora" : "";
            card.addView(Ui.text(this, Purpose.byId(info.purpose).title + running, 13, Ui.GREEN, false));
            card.addView(Ui.text(this, "Pesa " + Fmt.mb(weightBytes(info)) + " · " + info.steps
                    + " pasos · error " + Fmt.loss(info.lastLoss), 13, Ui.MUTED, false));
            final String id = info.id;
            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    go(new Runnable() {
                        @Override
                        public void run() {
                            showModel(id);
                        }
                    });
                }
            });
            col.addView(card, Ui.wrapMatch(this, 0, 10));
        }
    }

    // ================================================================== crear IA

    private void showNew() {
        LinearLayout col = page("¿Para qué quieres tu IA?", true);
        col.addView(Ui.text(this, "Elige para qué la vas a usar. Con eso la app prepara su forma y sus datos de ejemplo.",
                14, Ui.MUTED, false), Ui.wrapMatch(this, 0, 12));
        for (final Purpose p : Purpose.ALL) {
            LinearLayout card = Ui.card(this);
            card.addView(Ui.text(this, p.title + (p.supported ? "" : "  (próximamente)"), 17,
                    p.supported ? Ui.TEXT : Ui.MUTED, true));
            card.addView(Ui.text(this, p.desc, 13, Ui.MUTED, false));
            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (p.supported) {
                        go(new Runnable() {
                            @Override
                            public void run() {
                                showNew2(p);
                            }
                        });
                    } else {
                        dialog().setTitle(p.title)
                                .setMessage(p.desc + "\n\nPor ahora CerebroLab entrena IAs de texto. "
                                        + "¿Quieres crear una IA de texto general?")
                                .setPositiveButton("Sí, general", new android.content.DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(android.content.DialogInterface d, int w) {
                                        go(new Runnable() {
                                            @Override
                                            public void run() {
                                                showNew2(Purpose.byId("general"));
                                            }
                                        });
                                    }
                                })
                                .setNegativeButton("No", null)
                                .show();
                    }
                }
            });
            col.addView(card, Ui.wrapMatch(this, 0, 10));
        }
    }

    private void showNew2(final Purpose p) {
        LinearLayout col = page("Nueva IA", true);
        col.addView(Ui.text(this, p.title, 17, Ui.GREEN, true));
        if (!p.dataHint.isEmpty()) col.addView(Ui.text(this, p.dataHint, 13, Ui.MUTED, false), Ui.wrapMatch(this, 4, 8));
        col.addView(Ui.section(this, "Nombre"));
        final EditText name = Ui.edit(this, "Ponle un nombre a tu IA", "", false);
        col.addView(name, Ui.wrapMatch(this, 0, 0));
        col.addView(Ui.section(this, "Tamaño"));
        int def = 1;
        for (int i = 0; i < ArchSpec.TEMPLATE_KEYS.length; i++) if (ArchSpec.TEMPLATE_KEYS[i].equals(p.templateKey)) def = i;
        final TextView est = Ui.text(this, "", 13, Ui.MUTED, false);
        final Spinner tpl = spinner(ArchSpec.TEMPLATE_NAMES, def, new Sel() {
            @Override
            void on(int pos) {
                try {
                    NetConfig cfg = ArchSpec.template(ArchSpec.TEMPLATE_KEYS[pos], p.ctx).toNetConfig();
                    long ram = cfg.trainingBytes(Vocab.SIZE, 32, true);
                    est.setText("Pesará " + Fmt.mb(cfg.paramCount(Vocab.SIZE) * 4L) + " · RAM al entrenar ≈ "
                            + Fmt.mb(ram) + " (tu límite: " + Fmt.mb(DeviceInfo.ramLimitBytes(MainActivity.this)) + ")");
                } catch (Exception e) {
                    est.setText("");
                }
            }
        });
        col.addView(tpl, Ui.wrapMatch(this, 0, 4));
        col.addView(est, Ui.wrapMatch(this, 0, 8));
        col.addView(Ui.text(this, "Después podrás cambiar todo en el editor de bloques.", 13, Ui.MUTED, false),
                Ui.wrapMatch(this, 0, 14));
        col.addView(Ui.primary(this, "Crear IA", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String n = name.getText().toString().trim();
                if (n.isEmpty()) {
                    toast("Escribe un nombre para tu IA.");
                    return;
                }
                try {
                    ArchSpec spec = ArchSpec.template(ArchSpec.TEMPLATE_KEYS[tpl.getSelectedItemPosition()], p.ctx);
                    final ModelStore.Info info = ModelStore.create(MainActivity.this, n, p.id, spec);
                    if (!stack.isEmpty()) stack.pop();
                    replaceTop(new Runnable() {
                        @Override
                        public void run() {
                            showModel(info.id);
                        }
                    });
                } catch (Exception e) {
                    toast("No pude crearla: " + e.getMessage());
                }
            }
        }), Ui.wrapMatch(this, 0, 0));
    }

    // ================================================================== pantalla de una IA

    private void showModel(final String id) {
        final ModelStore.Info info = loadInfo(id);
        if (info == null) {
            popBack();
            return;
        }
        LinearLayout col = page(info.name, true);
        Purpose pu = Purpose.byId(info.purpose);
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, pu.title, 15, Ui.GREEN, true));
        card.addView(Ui.text(this, "Peso: " + Fmt.mb(weightBytes(info)) + "  ·  Pasos aprendidos: " + info.steps,
                14, Ui.TEXT, false));
        card.addView(Ui.text(this, "Error actual: " + Fmt.loss(info.lastLoss) + "  (menos es mejor)", 14, Ui.TEXT, false));
        card.addView(Ui.text(this, "Datos: " + Fmt.kb(ModelStore.corpusBytes(this, id)) + " descargados · "
                + Fmt.kb(ModelStore.chatBytes(this, id)) + " de charlas enseñadas", 13, Ui.MUTED, false));
        if (trainingMine(id)) card.addView(Ui.text(this, "Entrenando ahora mismo…", 13, Ui.GREEN, true));
        col.addView(card, Ui.wrapMatch(this, 0, 12));

        col.addView(Ui.primary(this, "Entrenar", nav(new Runnable() {
            @Override
            public void run() {
                showTrain(id);
            }
        })), Ui.wrapMatch(this, 0, 8));
        col.addView(Ui.primary(this, "Hablar con la IA (chat)", nav(new Runnable() {
            @Override
            public void run() {
                showChat(id);
            }
        })), Ui.wrapMatch(this, 0, 8));
        col.addView(Ui.secondary(this, "Arquitectura (editor de bloques)", nav(new Runnable() {
            @Override
            public void run() {
                showArch(id);
            }
        })), Ui.wrapMatch(this, 0, 8));
        col.addView(Ui.secondary(this, "Datos para entrenar", nav(new Runnable() {
            @Override
            public void run() {
                showData(id);
            }
        })), Ui.wrapMatch(this, 0, 8));

        col.addView(Ui.section(this, "Administrar"));
        col.addView(Ui.secondary(this, "Cambiar nombre", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                inputDialog("Nuevo nombre", "Nombre", info.name, false, new StringCb() {
                    @Override
                    public void on(String s) {
                        if (s.trim().isEmpty()) return;
                        info.name = s.trim();
                        try {
                            ModelStore.saveMeta(MainActivity.this, info);
                        } catch (Exception e) {
                            toast("No pude guardar: " + e.getMessage());
                        }
                        refresh();
                    }
                });
            }
        }), Ui.wrapMatch(this, 0, 8));
        col.addView(Ui.secondary(this, "Reiniciar lo aprendido", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (trainingMine(id)) {
                    toast("Detén el entrenamiento primero.");
                    return;
                }
                confirm("Reiniciar", "La IA olvidará todo lo aprendido y empezará de cero. Sus datos se conservan.",
                        "Reiniciar", new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    ModelStore.resetWeights(MainActivity.this, info);
                                } catch (Exception e) {
                                    toast("No pude reiniciar: " + e.getMessage());
                                }
                                refresh();
                            }
                        });
            }
        }), Ui.wrapMatch(this, 0, 8));
        col.addView(Ui.button(this, "Borrar esta IA", Ui.withAlpha(Ui.RED, 90), Ui.TEXT, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (trainingMine(id)) {
                    toast("Detén el entrenamiento primero.");
                    return;
                }
                confirm("Borrar IA", "Se borrará «" + info.name + "» con todo lo que aprendió. No se puede deshacer.",
                        "Borrar", new Runnable() {
                            @Override
                            public void run() {
                                ModelStore.delete(MainActivity.this, id);
                                popBack();
                            }
                        });
            }
        }), Ui.wrapMatch(this, 0, 0));
    }

    private View.OnClickListener nav(final Runnable screen) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                go(screen);
            }
        };
    }

    // ================================================================== editor de arquitectura

    private void showArch(final String id) {
        final ModelStore.Info info = loadInfo(id);
        if (info == null) {
            popBack();
            return;
        }
        LinearLayout col = pageFixed("Arquitectura: " + info.name);
        final GraphEditorView editor = new GraphEditorView(this);
        final TextView status = Ui.text(this, "", 13, Ui.GREEN, true);
        final boolean[] dirty = {false};

        col.addView(Ui.text(this, "Arrastra los bloques. Une el círculo de abajo de uno con el de arriba de otro. "
                + "Toca un bloque para editarlo y la ✕ de una línea para quitarla.", 12, Ui.MUTED, false));

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout pal = Ui.row(this);
        for (final String type : ArchSpec.PALETTE) {
            Button b = Ui.secondary(this, "+ " + ArchSpec.title(type), new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    editor.addBlock(type);
                }
            });
            pal.addView(b, Ui.lp(this, WRAP, WRAP, 0, 6, 6, 6));
        }
        hs.addView(pal);
        col.addView(hs, new LinearLayout.LayoutParams(MATCH, WRAP));

        editor.setSpec(info.arch.copy());
        editor.setListener(new GraphEditorView.Listener() {
            @Override
            public void onBlockTap(String bid) {
                editBlock(editor, bid);
            }

            @Override
            public void onChanged() {
                dirty[0] = true;
                updateArchStatus(editor, status);
            }
        });
        col.addView(editor, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        col.addView(status, Ui.wrapMatch(this, 6, 6));
        updateArchStatus(editor, status);
        dirty[0] = false;

        LinearLayout row = Ui.row(this);
        row.addView(Ui.secondary(this, "Deshacer", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!editor.undo()) toast("No hay nada que deshacer.");
            }
        }), new LinearLayout.LayoutParams(0, WRAP, 1f));
        row.addView(Ui.secondary(this, "Ajustar vista", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                editor.fit();
            }
        }), Ui.lp(this, 0, WRAP, 8, 0, 8, 0));
        ((LinearLayout.LayoutParams) row.getChildAt(1).getLayoutParams()).weight = 1f;
        row.addView(Ui.primary(this, "Guardar", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveArch(info, editor, dirty);
            }
        }), new LinearLayout.LayoutParams(0, WRAP, 1f));
        col.addView(row, Ui.wrapMatch(this, 0, 0));

        backGuard = new Runnable() {
            @Override
            public void run() {
                if (dirty[0]) {
                    confirm("Salir sin guardar", "Tienes cambios sin guardar en la arquitectura.", "Salir", new Runnable() {
                        @Override
                        public void run() {
                            backGuard = null;
                            popBack();
                        }
                    });
                } else {
                    backGuard = null;
                    popBack();
                }
            }
        };
    }

    private void updateArchStatus(GraphEditorView ed, TextView status) {
        ArchSpec s = ed.getSpec();
        try {
            NetConfig cfg = s.toNetConfig();
            long params = cfg.paramCount(Vocab.SIZE);
            long ram = cfg.trainingBytes(Vocab.SIZE, 32, true);
            long limit = DeviceInfo.ramLimitBytes(this);
            String t = "✔ Válida · peso " + Fmt.mb(params * 4L) + " · RAM al entrenar ≈ "
                    + Fmt.mb(ram) + " (límite " + Fmt.mb(limit) + ")";
            if (ram > limit) t += " · NO CABE";
            status.setTextColor(ram > limit ? Ui.RED : Ui.GREEN);
            status.setText(t);
        } catch (ArchSpec.ArchException e) {
            status.setTextColor(Ui.RED);
            status.setText("⚠ " + e.getMessage());
        }
        ed.setBytes(s.blockBytes());
    }

    private void saveArch(final ModelStore.Info info, GraphEditorView editor, final boolean[] dirty) {
        final ArchSpec s = editor.getSpec().copy();
        NetConfig newCfg;
        try {
            newCfg = s.toNetConfig();
        } catch (ArchSpec.ArchException e) {
            toast(e.getMessage());
            return;
        }
        if (trainingMine(info.id)) {
            toast("Detén el entrenamiento antes de guardar cambios.");
            return;
        }
        boolean trained = ModelStore.hasWeights(this, info.id);
        String oldSig = null;
        try {
            oldSig = info.arch.toNetConfig().signature();
        } catch (Exception ignored) {
            // arquitectura anterior inválida
        }
        final boolean shapeChanged = trained && (oldSig == null || !oldSig.equals(newCfg.signature()));
        Runnable doSave = new Runnable() {
            @Override
            public void run() {
                try {
                    info.arch = s;
                    if (shapeChanged) ModelStore.resetWeights(MainActivity.this, info);
                    else ModelStore.saveMeta(MainActivity.this, info);
                    dirty[0] = false;
                    toast("Arquitectura guardada.");
                } catch (Exception e) {
                    toast("No pude guardar: " + e.getMessage());
                }
            }
        };
        if (shapeChanged) {
            confirm("Cambiar la forma de la IA", "Esto borra lo que ya aprendió (empezará de cero, los datos se conservan). "
                    + "¿Continuar?", "Sí, cambiar", doSave);
        } else {
            doSave.run();
        }
    }

    private void editBlock(final GraphEditorView ed, final String bid) {
        final ArchSpec.Block b = ed.getSpec().find(bid);
        if (b == null) return;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), 0);
        box.addView(Ui.text(this, ArchSpec.help(b.type), 13, Ui.MUTED, false), Ui.wrapMatch(this, 0, 10));

        final EditText num;
        final Spinner act;
        switch (b.type) {
            case ArchSpec.ENTRADA:
                box.addView(Ui.text(this, "Letras que mira (4 a 64)", 13, Ui.GREEN, true));
                num = Ui.edit(this, "", String.valueOf(b.n), true);
                act = null;
                break;
            case ArchSpec.MEMORIA:
                box.addView(Ui.text(this, "Tamaño del vector (4 a 64)", 13, Ui.GREEN, true));
                num = Ui.edit(this, "", String.valueOf(b.n), true);
                act = null;
                break;
            case ArchSpec.APRENDIZAJE:
                box.addView(Ui.text(this, "Neuronas (8 a 2048)", 13, Ui.GREEN, true));
                num = Ui.edit(this, "", String.valueOf(b.n), true);
                act = spinner(new String[]{"ReLU (rápida)", "Tanh (suave)"}, b.act == 1 ? 1 : 0, null);
                break;
            case ArchSpec.DESCARTE:
                box.addView(Ui.text(this, "Cuánto apagar, en % (0 a 60)", 13, Ui.GREEN, true));
                num = Ui.edit(this, "", String.valueOf(Math.round(b.p * 100)), true);
                act = null;
                break;
            default:
                num = null;
                act = null;
                break;
        }
        if (num != null) box.addView(num, Ui.wrapMatch(this, 2, 6));
        if (act != null) {
            box.addView(Ui.text(this, "Forma de pensar", 13, Ui.GREEN, true));
            box.addView(act, Ui.wrapMatch(this, 2, 6));
        }
        dialog().setTitle(ArchSpec.title(b.type)).setView(box)
                .setPositiveButton("Guardar", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        ed.snapshot();
                        if (num != null) {
                            int v = Ui.parseInt(num.getText().toString(), b.n);
                            switch (b.type) {
                                case ArchSpec.ENTRADA:
                                case ArchSpec.MEMORIA:
                                    b.n = Math.max(4, Math.min(64, v));
                                    break;
                                case ArchSpec.APRENDIZAJE:
                                    b.n = Math.max(8, Math.min(2048, v));
                                    break;
                                case ArchSpec.DESCARTE:
                                    b.p = Math.max(0, Math.min(60, v)) / 100f;
                                    break;
                                default:
                                    break;
                            }
                        }
                        if (act != null) b.act = act.getSelectedItemPosition();
                        ed.notifyChangedExternally();
                    }
                })
                .setNeutralButton("Quitar conexiones", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        ed.disconnectBlock(bid);
                    }
                })
                .setNegativeButton("Borrar bloque", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        ed.deleteBlock(bid);
                    }
                })
                .show();
    }

    // ================================================================== entrenar

    private void showTrain(final String id) {
        final ModelStore.Info[] ref = {loadInfo(id)};
        if (ref[0] == null) {
            popBack();
            return;
        }
        LinearLayout col = page("Entrenar: " + ref[0].name, true);

        final TextView statusTv = Ui.text(this, "", 17, Ui.TEXT, true);
        col.addView(statusTv);
        final ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        col.addView(bar, Ui.wrapMatch(this, 6, 4));
        final TextView detail = Ui.text(this, "", 13, Ui.MUTED, false);
        col.addView(detail);
        final TextView errTv = Ui.text(this, "", 13, Ui.RED, true);
        col.addView(errTv, Ui.wrapMatch(this, 4, 0));

        final LossChartView chart = new LossChartView(this);
        col.addView(chart, Ui.lp(this, MATCH, Ui.dp(this, 200), 0, 10, 0, 6));
        final TextView memTv = Ui.text(this, "", 13, Ui.MUTED, false);
        col.addView(memTv, Ui.wrapMatch(this, 0, 8));

        col.addView(Ui.section(this, "Cómo aprende"));
        LinearLayout opts = Ui.card(this);
        opts.addView(Ui.text(this, "Repasos: cuántas veces lee los mismos datos", 13, Ui.GREEN, true));
        final Spinner spRep = spinner(new String[]{"1 vez (rápido)", "2 veces", "3 veces", "4 veces",
                "5 veces (aprende mejor)"}, 1, null);
        opts.addView(spRep, Ui.wrapMatch(this, 0, 8));
        opts.addView(Ui.text(this, "Modo", 13, Ui.GREEN, true));
        final Spinner spMode = spinner(new String[]{"Por capas (usa menos RAM)", "Todo junto (más rápido)"}, 0, null);
        opts.addView(spMode, Ui.wrapMatch(this, 0, 8));
        opts.addView(Ui.text(this, "Velocidad de aprendizaje", 13, Ui.GREEN, true));
        final Spinner spLr = spinner(new String[]{"Lenta (más segura)", "Normal", "Rápida (puede fallar)"}, 1, null);
        opts.addView(spLr, Ui.wrapMatch(this, 0, 0));
        col.addView(opts, Ui.wrapMatch(this, 0, 12));

        final float[] lrs = {0.001f, 0.003f, 0.008f};
        final Button startBtn = Ui.primary(this, "Entrenar", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (TrainingState.running) {
                    toast("Ya hay una IA entrenando. Espera a que termine o detenla.");
                    return;
                }
                Intent i = new Intent(MainActivity.this, TrainingService.class)
                        .setAction(TrainingService.ACTION_START)
                        .putExtra(TrainingService.EXTRA_MODEL, id)
                        .putExtra(TrainingService.EXTRA_REPASOS, spRep.getSelectedItemPosition() + 1)
                        .putExtra(TrainingService.EXTRA_BY_LAYERS, spMode.getSelectedItemPosition() == 0)
                        .putExtra(TrainingService.EXTRA_LR, lrs[spLr.getSelectedItemPosition()]);
                startForegroundService(i);
            }
        });
        col.addView(startBtn, Ui.wrapMatch(this, 0, 8));
        LinearLayout row = Ui.row(this);
        final Button pauseBtn = Ui.secondary(this, "⏸ Pausa", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (trainingMine(id)) TrainingState.paused = !TrainingState.paused;
            }
        });
        final Button stopBtn = Ui.secondary(this, "⏹ Detener y guardar", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (trainingMine(id)) TrainingState.stopRequested = true;
            }
        });
        row.addView(pauseBtn, new LinearLayout.LayoutParams(0, WRAP, 1f));
        row.addView(stopBtn, Ui.lp(this, 0, WRAP, 8, 0, 0, 0));
        ((LinearLayout.LayoutParams) stopBtn.getLayoutParams()).weight = 1f;
        col.addView(row, Ui.wrapMatch(this, 0, 8));
        col.addView(Ui.text(this, "Puedes salir de la app: sigue entrenando en segundo plano con una notificación. "
                + "Se guarda sola cada rato y al pausar o detener.", 12, Ui.MUTED, false));

        final boolean[] was = {false};
        startPoll(new Runnable() {
            @Override
            public void run() {
                boolean mine = trainingMine(id);
                boolean other = TrainingState.running && !mine;
                if (was[0] && !mine) {
                    ModelStore.Info fresh = loadInfo(id);
                    if (fresh != null) ref[0] = fresh;
                }
                was[0] = mine;
                ModelStore.Info inf = ref[0];
                boolean byLayers = spMode.getSelectedItemPosition() == 0;
                if (mine) {
                    statusTv.setText(TrainingState.paused ? "En pausa" : TrainingState.status);
                    long total = Math.max(1, TrainingState.totalSteps);
                    bar.setProgress((int) Math.min(1000, TrainingState.step * 1000 / total));
                    detail.setText("Capa " + TrainingState.stage + " de " + TrainingState.stages + " · Repaso "
                            + TrainingState.repaso + " de " + TrainingState.repasos + " · Paso "
                            + TrainingState.step + " de " + TrainingState.totalSteps + " · Error "
                            + Fmt.loss(TrainingState.loss));
                    chart.setData(TrainingState.lossCopy());
                    memTv.setText("Peso de la IA: " + Fmt.mb(TrainingState.weightBytes) + " · RAM que usa ≈ "
                            + Fmt.mb(TrainingState.ramBytes) + " de " + Fmt.mb(TrainingState.ramLimit)
                            + " permitidos (lote " + TrainingState.batch + ")");
                    errTv.setText(TrainingState.error);
                } else {
                    bar.setProgress(0);
                    statusTv.setText(other ? "Otra IA está entrenando ahora" : "Lista para entrenar");
                    detail.setText(inf.steps + " pasos aprendidos · error " + Fmt.loss(inf.lastLoss));
                    chart.setData(inf.loss);
                    try {
                        NetConfig cfg = inf.arch.toNetConfig();
                        memTv.setText("Peso de la IA: " + Fmt.mb(cfg.paramCount(Vocab.SIZE) * 4L)
                                + " · RAM al entrenar ≈ " + Fmt.mb(cfg.trainingBytes(Vocab.SIZE, 32, byLayers))
                                + " de " + Fmt.mb(DeviceInfo.ramLimitBytes(MainActivity.this)) + " permitidos");
                    } catch (Exception e) {
                        memTv.setText("La arquitectura no es válida: arréglala en el editor.");
                    }
                    boolean showErr = id.equals(TrainingState.modelId) && !TrainingState.error.isEmpty();
                    errTv.setText(showErr ? TrainingState.error : "");
                    if (id.equals(TrainingState.modelId) && TrainingState.status.startsWith("Termin")) {
                        statusTv.setText(TrainingState.status);
                    }
                }
                startBtn.setEnabled(!TrainingState.running);
                startBtn.setText(inf.steps > 0 ? "Seguir entrenando" : "Entrenar");
                pauseBtn.setEnabled(mine);
                pauseBtn.setText(TrainingState.paused && mine ? "▶ Seguir" : "⏸ Pausa");
                stopBtn.setEnabled(mine);
                ui.postDelayed(this, 600);
            }
        });
    }

    // ================================================================== datos

    private static final String[] AMOUNT_LABELS = {"50 KB", "200 KB", "500 KB", "1 MB", "2 MB"};
    private static final int[] AMOUNT_CHARS = {50_000, 200_000, 500_000, 1_000_000, 2_000_000};

    private void showData(final String id) {
        final ModelStore.Info info = loadInfo(id);
        if (info == null) {
            popBack();
            return;
        }
        final Purpose pu = Purpose.byId(info.purpose);
        LinearLayout col = page("Datos: " + info.name, true);

        final TextView sizes = Ui.text(this, "", 14, Ui.TEXT, false);
        LinearLayout card = Ui.card(this);
        card.addView(sizes);
        card.addView(Ui.text(this, pu.dataHint, 12, Ui.MUTED, false), Ui.wrapMatch(this, 6, 0));
        col.addView(card, Ui.wrapMatch(this, 0, 6));
        final Runnable refreshSizes = new Runnable() {
            @Override
            public void run() {
                sizes.setText("Datos descargados: " + Fmt.kb(ModelStore.corpusBytes(MainActivity.this, id))
                        + "\nCharlas enseñadas: " + Fmt.kb(ModelStore.chatBytes(MainActivity.this, id))
                        + "\nLos ejemplos de «" + pu.title + "» ya vienen incluidos.");
            }
        };
        refreshSizes.run();

        col.addView(Ui.section(this, "Añadir datos de internet"));
        final TextView desc = Ui.text(this, "", 12, Ui.MUTED, false);
        final LinearLayout params = new LinearLayout(this);
        params.setOrientation(LinearLayout.VERTICAL);
        final EditText[] f = new EditText[4];
        final Spinner src = spinner(DataSources.NAMES, 0, new Sel() {
            @Override
            void on(int pos) {
                desc.setText(DataSources.DESCRIPTIONS[pos]);
                params.removeAllViews();
                for (int i = 0; i < f.length; i++) f[i] = null;
                if (pos == 1) {
                    f[0] = Ui.edit(MainActivity.this, "Número del libro", "2000", true);
                    params.addView(f[0], Ui.wrapMatch(MainActivity.this, 4, 0));
                } else if (pos == 2) {
                    f[0] = Ui.edit(MainActivity.this, "Dataset", "wikimedia/wikipedia", false);
                    f[1] = Ui.edit(MainActivity.this, "Config", "20231101.es", false);
                    f[2] = Ui.edit(MainActivity.this, "Split", "train", false);
                    f[3] = Ui.edit(MainActivity.this, "Columna de texto", "text", false);
                    for (EditText e : f) params.addView(e, Ui.wrapMatch(MainActivity.this, 4, 0));
                } else if (pos == 3) {
                    f[0] = Ui.edit(MainActivity.this, "https://... o http://192.168.1.50:8000/datos.txt", "", false);
                    f[0].setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
                    f[1] = Ui.edit(MainActivity.this, "Clave o token (opcional)", "", false);
                    params.addView(f[0], Ui.wrapMatch(MainActivity.this, 4, 0));
                    params.addView(f[1], Ui.wrapMatch(MainActivity.this, 4, 0));
                }
            }
        });
        col.addView(src, Ui.wrapMatch(this, 0, 0));
        col.addView(desc, Ui.wrapMatch(this, 0, 0));
        col.addView(params, Ui.wrapMatch(this, 0, 0));
        col.addView(Ui.text(this, "Cuánto descargar", 13, Ui.GREEN, true), Ui.wrapMatch(this, 8, 0));
        final Spinner amount = spinner(AMOUNT_LABELS, 1, null);
        col.addView(amount, Ui.wrapMatch(this, 0, 6));

        final TextView dlStatus = Ui.text(this, "", 13, Ui.GREEN, false);
        final Button go = Ui.primary(this, "Descargar y añadir", null);
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final int pos = src.getSelectedItemPosition();
                final int max = AMOUNT_CHARS[amount.getSelectedItemPosition()];
                final String a0 = f[0] != null ? f[0].getText().toString() : "";
                final String a1 = f[1] != null ? f[1].getText().toString() : "";
                final String a2 = f[2] != null ? f[2].getText().toString() : "";
                final String a3 = f[3] != null ? f[3].getText().toString() : "";
                if (pos == 4) {
                    dlStatus.setText("Esas charlas ya vienen incluidas. No hay nada que descargar.");
                    return;
                }
                if (pos == 3 && a0.trim().isEmpty()) {
                    toast("Escribe la dirección (URL).");
                    return;
                }
                dlCancel = false;
                go.setEnabled(false);
                dlStatus.setTextColor(Ui.GREEN);
                dlStatus.setText("Conectando…");
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        String err = null;
                        String text = null;
                        try {
                            DataSources.Progress pr = new DataSources.Progress() {
                                @Override
                                public void update(final String s) {
                                    runOnUiThread(new Runnable() {
                                        @Override
                                        public void run() {
                                            dlStatus.setText(s);
                                        }
                                    });
                                }

                                @Override
                                public boolean cancelled() {
                                    return dlCancel;
                                }
                            };
                            switch (pos) {
                                case 0:
                                    text = DataSources.wikipedia(max, pr);
                                    break;
                                case 1:
                                    text = DataSources.gutenberg(a0, max, pr);
                                    break;
                                case 2:
                                    text = DataSources.huggingFace(a0, a1, a2, a3, max, pr);
                                    break;
                                default:
                                    text = DataSources.url(a0, a1, max, pr);
                                    break;
                            }
                            if (text != null && !text.isEmpty()) ModelStore.appendCorpus(MainActivity.this, id, text);
                        } catch (Throwable t) {
                            err = t.getMessage() == null ? t.toString() : t.getMessage();
                        }
                        final String fe = err;
                        final int got = text == null ? 0 : text.length();
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                go.setEnabled(true);
                                if (fe != null) {
                                    dlStatus.setTextColor(Ui.RED);
                                    dlStatus.setText("⚠ " + fe);
                                } else {
                                    dlStatus.setTextColor(Ui.GREEN);
                                    dlStatus.setText("✔ Añadidos " + (got / 1024) + " KB a los datos.");
                                }
                                refreshSizes.run();
                            }
                        });
                    }
                }).start();
            }
        });
        col.addView(go, Ui.wrapMatch(this, 0, 6));
        col.addView(Ui.secondary(this, "Cancelar descarga", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlCancel = true;
            }
        }), Ui.wrapMatch(this, 0, 6));
        col.addView(dlStatus, Ui.wrapMatch(this, 0, 0));

        col.addView(Ui.section(this, "Otras formas"));
        col.addView(Ui.secondary(this, "Pegar texto o código", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                inputDialog("Pega aquí el texto", "Texto", "", true, new StringCb() {
                    @Override
                    public void on(String s) {
                        if (s.trim().isEmpty()) return;
                        try {
                            ModelStore.appendCorpus(MainActivity.this, id, s);
                            toast("Añadido.");
                        } catch (Exception e) {
                            toast("No pude guardar: " + e.getMessage());
                        }
                        refreshSizes.run();
                    }
                });
            }
        }), Ui.wrapMatch(this, 0, 8));
        col.addView(Ui.secondary(this, "Importar un archivo de texto o código", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                importModelId = id;
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                startActivityForResult(i, REQ_FILE);
            }
        }), Ui.wrapMatch(this, 0, 8));
        col.addView(Ui.secondary(this, "Vaciar datos descargados", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirm("Vaciar datos", "Se borran los datos descargados de esta IA (lo aprendido se conserva).", "Vaciar",
                        new Runnable() {
                            @Override
                            public void run() {
                                ModelStore.clearCorpus(MainActivity.this, id);
                                refreshSizes.run();
                            }
                        });
            }
        }), Ui.wrapMatch(this, 0, 8));
        col.addView(Ui.secondary(this, "Vaciar charlas enseñadas", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirm("Vaciar charlas", "Se borran las respuestas que le enseñaste a esta IA.", "Vaciar", new Runnable() {
                    @Override
                    public void run() {
                        ModelStore.clearChat(MainActivity.this, id);
                        refreshSizes.run();
                    }
                });
            }
        }), Ui.wrapMatch(this, 0, 0));

        col.addView(Ui.section(this, "Dónde conseguir datos gratis"));
        LinearLayout web = Ui.card(this);
        web.addView(Ui.text(this, "• Wikipedia en español: ya integrada arriba.\n"
                + "• Project Gutenberg (gutenberg.org): libros libres. Ej. 2000 = Don Quijote.\n"
                + "• Hugging Face Datasets (huggingface.co/datasets): miles de conjuntos de datos.\n"
                + "• Tatoeba (tatoeba.org) y OpenSubtitles: frases y diálogos; sirven para chat.\n"
                + "• GitHub: abre un archivo, toca «Raw» y usa esa dirección en «URL de texto» para código.\n"
                + "• Otro celular o la base de datos de una empresa: ponle un servidor que devuelva texto o JSON "
                + "y usa su dirección en «URL de texto».", 12, Ui.MUTED, false));
        col.addView(web, Ui.wrapMatch(this, 0, 0));
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_FILE || resultCode != RESULT_OK || data == null || data.getData() == null
                || importModelId == null) {
            return;
        }
        final Uri uri = data.getData();
        final String id = importModelId;
        new Thread(new Runnable() {
            @Override
            public void run() {
                String msg;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new java.io.IOException("No pude abrir el archivo");
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[1 << 15];
                    int n, total = 0;
                    while (total < 4_000_000 && (n = in.read(buf, 0, Math.min(buf.length, 4_000_000 - total))) > 0) {
                        bos.write(buf, 0, n);
                        total += n;
                    }
                    String text = new String(bos.toByteArray(), StandardCharsets.UTF_8);
                    ModelStore.appendCorpus(MainActivity.this, id, text);
                    msg = "Importados " + (text.length() / 1024) + " KB.";
                } catch (Throwable t) {
                    msg = "No pude importar: " + t.getMessage();
                }
                final String fm = msg;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        toast(fm);
                        refresh();
                    }
                });
            }
        }).start();
    }

    // ================================================================== chat

    private void showChat(final String id) {
        final ModelStore.Info info = loadInfo(id);
        if (info == null) {
            popBack();
            return;
        }
        final Purpose pu = Purpose.byId(info.purpose);
        LinearLayout col = pageFixed("Chat: " + info.name);

        if (info.steps == 0 && !trainingMine(id)) {
            col.addView(Ui.text(this, "Esta IA todavía no ha aprendido nada: responderá letras al azar. Entrénala primero.",
                    12, Ui.RED, false), Ui.wrapMatch(this, 0, 6));
        }
        if (!pu.chat) {
            col.addView(Ui.text(this, "Modo completar texto: escribe el comienzo y la IA lo continuará.", 12, Ui.MUTED, false),
                    Ui.wrapMatch(this, 0, 6));
        }

        final ScrollView sv = new ScrollView(this);
        final LinearLayout msgs = new LinearLayout(this);
        msgs.setOrientation(LinearLayout.VERTICAL);
        sv.addView(msgs, new ScrollView.LayoutParams(MATCH, WRAP));
        sv.setBackground(Ui.round(this, Ui.DARK, 12));
        sv.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        col.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        final float[] temps = {0.3f, 0.6f, 1.0f};
        float cur = Settings.creativity(this);
        int sel = cur < 0.45f ? 0 : (cur < 0.8f ? 1 : 2);
        col.addView(spinner(new String[]{"Creatividad baja (más seguro)", "Creatividad media", "Creatividad alta (más variado)"},
                sel, new Sel() {
                    @Override
                    void on(int pos) {
                        Settings.setCreativity(MainActivity.this, temps[pos]);
                    }
                }), Ui.wrapMatch(this, 6, 0));

        LinearLayout inputRow = Ui.row(this);
        final EditText input = Ui.edit(this, pu.chat ? "Escribe un mensaje" : "Escribe el comienzo del texto", "", false);
        final Button send = Ui.primary(this, "Enviar", null);
        inputRow.addView(input, new LinearLayout.LayoutParams(0, WRAP, 1f));
        inputRow.addView(send, Ui.lp(this, WRAP, WRAP, 8, 0, 0, 0));
        col.addView(inputRow, Ui.wrapMatch(this, 4, 0));

        final Net[] netRef = {null};
        send.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final String q = input.getText().toString().trim();
                if (q.isEmpty()) return;
                input.setText("");
                addBubble(msgs, sv, q, true, null);
                send.setEnabled(false);
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        String out;
                        try {
                            Net net;
                            if (trainingMine(id) && TrainingState.liveNet != null) {
                                net = TrainingState.liveNet;
                            } else {
                                if (netRef[0] == null) netRef[0] = ModelStore.loadNet(MainActivity.this, info);
                                net = netRef[0];
                            }
                            String prompt = pu.chat ? "P: " + q.replace('\n', ' ') + "\nR:" : q;
                            out = net.generate(prompt, pu.chat ? 160 : 240, Settings.creativity(MainActivity.this), 8,
                                    new Random(), pu.chat);
                            if (pu.chat) out = out.trim();
                        } catch (Throwable t) {
                            out = "(error: " + t.getMessage() + ")";
                        }
                        final String fo = out;
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                String shown = fo.isEmpty() ? "(sin respuesta)" : fo;
                                View.OnClickListener fix = null;
                                if (pu.chat) {
                                    fix = new View.OnClickListener() {
                                        @Override
                                        public void onClick(View v) {
                                            inputDialog("Escribe la respuesta correcta", "Respuesta", "", false, new StringCb() {
                                                @Override
                                                public void on(String s) {
                                                    if (s.trim().isEmpty()) return;
                                                    try {
                                                        ModelStore.appendChat(MainActivity.this, id, q, s);
                                                        toast("Anotado. Entrena otra vez para que lo aprenda.");
                                                    } catch (Exception e) {
                                                        toast("No pude guardar: " + e.getMessage());
                                                    }
                                                }
                                            });
                                        }
                                    };
                                }
                                addBubble(msgs, sv, shown, false, fix);
                                send.setEnabled(true);
                            }
                        });
                    }
                }).start();
            }
        });
    }

    private void addBubble(LinearLayout msgs, final ScrollView sv, String text, boolean mine, View.OnClickListener fix) {
        TextView t = Ui.text(this, text, 15, mine ? Ui.DARK : Ui.TEXT, false);
        t.setBackground(Ui.round(this, mine ? Ui.ACCENT : Ui.CARD, 14));
        t.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        t.setTextIsSelectable(true);
        LinearLayout.LayoutParams lp = Ui.lp(this, WRAP, WRAP, mine ? 48 : 0, 4, mine ? 0 : 48, 2);
        lp.gravity = mine ? Gravity.END : Gravity.START;
        msgs.addView(t, lp);
        if (fix != null) {
            TextView c = Ui.text(this, "✏ Corregir esta respuesta", 12, Ui.GREEN, false);
            c.setOnClickListener(fix);
            c.setPadding(Ui.dp(this, 6), Ui.dp(this, 2), 0, Ui.dp(this, 6));
            msgs.addView(c, Ui.wrapMatch(this, 0, 4));
        }
        sv.post(new Runnable() {
            @Override
            public void run() {
                sv.fullScroll(View.FOCUS_DOWN);
            }
        });
    }

    // ================================================================== mi celular

    private void showDevice() {
        LinearLayout col = page("Mi celular", true);
        DeviceInfo.Snapshot s = DeviceInfo.read(this);
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "RAM total: " + s.totalRamMb + " MB · libre ahora: " + s.availRamMb + " MB", 14, Ui.TEXT, false));
        card.addView(Ui.text(this, "Memoria que Android le da a CerebroLab: " + s.heapMaxMb + " MB", 14, Ui.TEXT, false));
        card.addView(Ui.text(this, "Procesador: " + s.cores + " núcleos", 14, Ui.TEXT, false));
        card.addView(Ui.text(this, "Almacenamiento libre: " + s.freeStorageMb + " MB", 14, Ui.TEXT, false));
        card.addView(Ui.text(this, "Batería: " + (s.batteryPct < 0 ? "?" : s.batteryPct + "%") + (s.charging ? " (cargando)" : "")
                + " · Temperatura: " + (s.tempC < 0 ? "?" : Math.round(s.tempC) + " °C"), 14, Ui.TEXT, false));
        col.addView(card, Ui.wrapMatch(this, 0, 8));

        LinearLayout lim = Ui.card(this);
        lim.addView(Ui.text(this, "Límite de RAM para entrenar: " + Fmt.mb(DeviceInfo.ramLimitBytes(this)), 16, Ui.GREEN, true));
        lim.addView(Ui.text(this, "Lo limita: " + DeviceInfo.limitReason(this) + ". Se recalcula cada vez que empieza a entrenar.",
                12, Ui.MUTED, false));
        col.addView(lim, Ui.wrapMatch(this, 0, 8));
        col.addView(Ui.secondary(this, "Volver a medir", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                refresh();
            }
        }), Ui.wrapMatch(this, 0, 0));

        col.addView(Ui.section(this, "Ajustes"));
        col.addView(Ui.text(this, "Máximo de RAM que puede usar", 13, Ui.GREEN, true));
        final int[] caps = {512, 1024, 1536, 2048};
        int cur = Settings.ramCapMb(this);
        int sel = 2;
        for (int i = 0; i < caps.length; i++) if (caps[i] == cur) sel = i;
        col.addView(spinner(new String[]{"512 MB", "1 GB", "1,5 GB", "2 GB"}, sel, new Sel() {
            @Override
            void on(int pos) {
                Settings.setRamCapMb(MainActivity.this, caps[pos]);
            }
        }), Ui.wrapMatch(this, 0, 8));
        col.addView(toggle("Ajustarse sola a la RAM libre del celular", Settings.autoRam(this),
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean on) {
                        Settings.setAutoRam(MainActivity.this, on);
                    }
                }), Ui.wrapMatch(this, 0, 4));
        col.addView(toggle("Pausar si el celular se calienta (43 °C)", Settings.pauseHeat(this),
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean on) {
                        Settings.setPauseHeat(MainActivity.this, on);
                    }
                }), Ui.wrapMatch(this, 0, 4));
        col.addView(toggle("Pausar si la batería baja de 15 %", Settings.pauseBattery(this),
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean on) {
                        Settings.setPauseBattery(MainActivity.this, on);
                    }
                }), Ui.wrapMatch(this, 0, 4));
    }

    private Switch toggle(String label, boolean on, CompoundButton.OnCheckedChangeListener l) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextColor(Ui.TEXT);
        s.setChecked(on);
        s.setOnCheckedChangeListener(l);
        s.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        return s;
    }
}
