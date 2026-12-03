package com.cerebrolab.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * Lienzo para armar la arquitectura de la IA conectando bloques, como en n8n:
 * arrastra los bloques, une el círculo de abajo de uno con el círculo de arriba de otro,
 * toca la ✕ de una línea para quitarla y usa dos dedos para acercar o alejar.
 */
public class GraphEditorView extends View {
    public interface Listener {
        void onBlockTap(String id);

        void onChanged();
    }

    private static final float BW = 300f, BH = 110f, PR = 17f;

    private ArchSpec spec = new ArchSpec();
    private Map<String, Long> bytes = new HashMap<>();
    private Listener listener;
    private String selected;

    private float offX = 20f, offY = 20f, scale = 1f;
    private boolean fitPending = true;
    private final Deque<String> undo = new ArrayDeque<>();

    private static final int NONE = 0, PAN = 1, DRAG = 2, LINK = 3;
    private int mode = NONE;
    private ArchSpec.Block dragBlock;
    private float dragDX, dragDY, downX, downY, lastX, lastY;
    private boolean moved, snapped, scaling;
    private String linkFrom;
    private float linkX, linkY;

    private final ScaleGestureDetector scaler;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint title = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sub = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint port = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint xPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final float density;

    public GraphEditorView(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        setBackgroundColor(Ui.DARK);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(4f);
        linkPaint.setStyle(Paint.Style.STROKE);
        linkPaint.setStrokeWidth(5f);
        linkPaint.setColor(0xFFB8C9C3);
        title.setColor(0xFFFFFFFF);
        title.setTextSize(28f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        sub.setColor(0xDDFFFFFF);
        sub.setTextSize(22f);
        port.setColor(0xFFE8CDB8);
        xPaint.setColor(0xFFFFFFFF);
        xPaint.setTextSize(24f);
        xPaint.setTextAlign(Paint.Align.CENTER);
        scaler = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                float ns = Math.max(0.25f, Math.min(2.5f, scale * d.getScaleFactor()));
                float fx = d.getFocusX(), fy = d.getFocusY();
                float wx = (fx - offX) / scale, wy = (fy - offY) / scale;
                scale = ns;
                offX = fx - wx * scale;
                offY = fy - wy * scale;
                invalidate();
                return true;
            }
        });
    }

    // ------------------------------------------------------------------ API

    public void setSpec(ArchSpec s) {
        spec = s;
        selected = null;
        undo.clear();
        fitPending = true;
        if (getWidth() > 0) fit();
        invalidate();
    }

    public ArchSpec getSpec() {
        return spec;
    }

    public void setBytes(Map<String, Long> b) {
        bytes = b == null ? new HashMap<String, Long>() : b;
        invalidate();
    }

    public void setListener(Listener l) {
        listener = l;
    }

    /** Guarda el estado actual para poder deshacer. */
    public void snapshot() {
        try {
            undo.push(spec.toJson().toString());
            while (undo.size() > 30) undo.removeLast();
        } catch (Exception ignored) {
            // sin deshacer
        }
    }

    public boolean undo() {
        if (undo.isEmpty()) return false;
        try {
            spec = ArchSpec.fromJson(new JSONObject(undo.pop()));
            selected = null;
            invalidate();
            changed();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public void addBlock(String type) {
        snapshot();
        float cx = (getWidth() / 2f - offX) / scale - BW / 2f;
        float cy = (getHeight() / 2f - offY) / scale - BH / 2f;
        float jitter = (spec.blocks.size() % 4) * 20f;
        ArchSpec.Block b = spec.newBlock(type, cx + jitter, cy + jitter);
        selected = b.id;
        invalidate();
        changed();
    }

    public void deleteBlock(String id) {
        snapshot();
        spec.removeBlock(id);
        if (id.equals(selected)) selected = null;
        invalidate();
        changed();
    }

    public void disconnectBlock(String id) {
        snapshot();
        spec.removeLinksOf(id);
        invalidate();
        changed();
    }

    public void fit() {
        fitPending = false;
        if (spec.blocks.isEmpty() || getWidth() == 0 || getHeight() == 0) return;
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (ArchSpec.Block b : spec.blocks) {
            minX = Math.min(minX, b.x);
            minY = Math.min(minY, b.y);
            maxX = Math.max(maxX, b.x + BW);
            maxY = Math.max(maxY, b.y + BH);
        }
        float bw = maxX - minX, bh = maxY - minY;
        float pad = 24f * density;
        float s = Math.min((getWidth() - 2 * pad) / bw, (getHeight() - 2 * pad) / bh);
        scale = Math.max(0.25f, Math.min(1f, s));
        offX = (getWidth() - bw * scale) / 2f - minX * scale;
        offY = (getHeight() - bh * scale) / 2f - minY * scale;
        invalidate();
    }

    /** Se llama después de editar un bloque desde fuera (diálogo de ajustes). */
    public void notifyChangedExternally() {
        invalidate();
        changed();
    }

    private void changed() {
        if (listener != null) listener.onChanged();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (fitPending) fit();
    }

    // ------------------------------------------------------------------ dibujo

    private static int colorOf(String type) {
        switch (type) {
            case ArchSpec.ENTRADA:
                return 0xFF3E7C6F;
            case ArchSpec.MEMORIA:
                return 0xFF3F6E9A;
            case ArchSpec.APRENDIZAJE:
                return 0xFFB5733A;
            case ArchSpec.DESCARTE:
                return 0xFF7B5EA7;
            case ArchSpec.SALIDA:
                return 0xFF2F8F5B;
            default:
                return 0xFF555555;
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        c.save();
        c.translate(offX, offY);
        c.scale(scale, scale);

        for (ArchSpec.Link l : spec.links) {
            ArchSpec.Block a = spec.find(l.from), b = spec.find(l.to);
            if (a == null || b == null) continue;
            float x1 = a.x + BW / 2f, y1 = a.y + BH;
            float x2 = b.x + BW / 2f, y2 = b.y;
            path.reset();
            path.moveTo(x1, y1);
            path.cubicTo(x1, y1 + 70f, x2, y2 - 70f, x2, y2);
            c.drawPath(path, linkPaint);
            float mx = (x1 + x2) / 2f, my = (y1 + y2) / 2f;
            fill.setColor(0xFF8A3B3B);
            c.drawCircle(mx, my, 18f, fill);
            c.drawText("✕", mx, my + 8f, xPaint);
        }
        if (mode == LINK && linkFrom != null) {
            ArchSpec.Block a = spec.find(linkFrom);
            if (a != null) {
                path.reset();
                float x1 = a.x + BW / 2f, y1 = a.y + BH;
                path.moveTo(x1, y1);
                path.cubicTo(x1, y1 + 70f, linkX, linkY - 70f, linkX, linkY);
                c.drawPath(path, linkPaint);
            }
        }

        for (ArchSpec.Block b : spec.blocks) {
            rect.set(b.x, b.y, b.x + BW, b.y + BH);
            fill.setColor(colorOf(b.type));
            c.drawRoundRect(rect, 22f, 22f, fill);
            if (b.id.equals(selected)) {
                stroke.setColor(0xFFE8CDB8);
                c.drawRoundRect(rect, 22f, 22f, stroke);
            }
            c.drawText(ArchSpec.title(b.type), b.x + 20f, b.y + 38f, title);
            c.drawText(ArchSpec.summary(b), b.x + 20f, b.y + 68f, sub);
            Long by = bytes.get(b.id);
            String w = by == null ? "" : Fmt.mb(by);
            if (!w.isEmpty() && by > 0) c.drawText("pesa " + w, b.x + 20f, b.y + 96f, sub);
            if (!b.type.equals(ArchSpec.ENTRADA)) c.drawCircle(b.x + BW / 2f, b.y, PR, port);
            if (!b.type.equals(ArchSpec.SALIDA)) c.drawCircle(b.x + BW / 2f, b.y + BH, PR, port);
        }
        c.restore();
    }

    // ------------------------------------------------------------------ toques

    private ArchSpec.Block blockAt(float wx, float wy) {
        for (int i = spec.blocks.size() - 1; i >= 0; i--) {
            ArchSpec.Block b = spec.blocks.get(i);
            if (wx >= b.x && wx <= b.x + BW && wy >= b.y && wy <= b.y + BH) return b;
        }
        return null;
    }

    private ArchSpec.Block outPortAt(float wx, float wy) {
        float slop = 22f * density / scale;
        for (int i = spec.blocks.size() - 1; i >= 0; i--) {
            ArchSpec.Block b = spec.blocks.get(i);
            if (b.type.equals(ArchSpec.SALIDA)) continue;
            float dx = wx - (b.x + BW / 2f), dy = wy - (b.y + BH);
            if (Math.sqrt(dx * dx + dy * dy) <= slop) return b;
        }
        return null;
    }

    private ArchSpec.Link linkMidAt(float wx, float wy) {
        float slop = 20f * density / scale;
        for (ArchSpec.Link l : spec.links) {
            ArchSpec.Block a = spec.find(l.from), b = spec.find(l.to);
            if (a == null || b == null) continue;
            float mx = (a.x + b.x + BW) / 2f, my = (a.y + BH + b.y) / 2f;
            float dx = wx - mx, dy = wy - my;
            if (Math.sqrt(dx * dx + dy * dy) <= slop) return l;
        }
        return null;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        scaler.onTouchEvent(e);
        int a = e.getActionMasked();
        if (e.getPointerCount() > 1) {
            scaling = true;
            mode = NONE;
            linkFrom = null;
            return true;
        }
        if (scaling) {
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) scaling = false;
            return true;
        }
        float wx = (e.getX() - offX) / scale, wy = (e.getY() - offY) / scale;
        switch (a) {
            case MotionEvent.ACTION_DOWN: {
                downX = lastX = e.getX();
                downY = lastY = e.getY();
                moved = false;
                snapped = false;
                ArchSpec.Link lk = linkMidAt(wx, wy);
                if (lk != null) {
                    snapshot();
                    spec.disconnect(lk.from, lk.to);
                    mode = NONE;
                    invalidate();
                    changed();
                    return true;
                }
                ArchSpec.Block ob = outPortAt(wx, wy);
                if (ob != null) {
                    mode = LINK;
                    linkFrom = ob.id;
                    linkX = wx;
                    linkY = wy;
                    selected = ob.id;
                } else {
                    ArchSpec.Block bb = blockAt(wx, wy);
                    if (bb != null) {
                        mode = DRAG;
                        dragBlock = bb;
                        dragDX = wx - bb.x;
                        dragDY = wy - bb.y;
                        selected = bb.id;
                        spec.blocks.remove(bb);
                        spec.blocks.add(bb); // al frente
                    } else {
                        mode = PAN;
                        selected = null;
                    }
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                float dist = (float) Math.hypot(e.getX() - downX, e.getY() - downY);
                if (dist > 8f * density) moved = true;
                if (mode == DRAG && moved && dragBlock != null) {
                    if (!snapped) {
                        // el estado anterior al arrastre ya se perdió; guardamos la posición original
                        snapped = true;
                    }
                    dragBlock.x = wx - dragDX;
                    dragBlock.y = wy - dragDY;
                } else if (mode == LINK) {
                    linkX = wx;
                    linkY = wy;
                } else if (mode == PAN) {
                    offX += e.getX() - lastX;
                    offY += e.getY() - lastY;
                }
                lastX = e.getX();
                lastY = e.getY();
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (mode == LINK && linkFrom != null) {
                    ArchSpec.Block t = blockAt(linkX, linkY);
                    if (t != null && !t.id.equals(linkFrom) && !t.type.equals(ArchSpec.ENTRADA)) {
                        snapshot();
                        spec.connect(linkFrom, t.id);
                        changed();
                    }
                } else if (mode == DRAG && dragBlock != null) {
                    if (!moved) {
                        if (listener != null) listener.onBlockTap(dragBlock.id);
                    } else {
                        changed();
                    }
                }
                mode = NONE;
                linkFrom = null;
                dragBlock = null;
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                mode = NONE;
                linkFrom = null;
                dragBlock = null;
                invalidate();
                return true;
            default:
                return true;
        }
    }
}
