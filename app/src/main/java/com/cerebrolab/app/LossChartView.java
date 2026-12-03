package com.cerebrolab.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Gráfica simple de cómo aprende la IA: el error debería ir bajando. */
public class LossChartView extends View {
    private List<Float> data = new ArrayList<>();
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint();
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    public LossChartView(Context c) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        line.setColor(0xFF7FD1B9);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(2.5f * d);
        line.setStrokeJoin(Paint.Join.ROUND);
        grid.setColor(0x33FFFFFF);
        grid.setStrokeWidth(1f * d);
        text.setColor(0xFFE8CDB8);
        text.setTextSize(11f * d);
    }

    public void setData(List<Float> d) {
        data = d == null ? new ArrayList<Float>() : d;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float d = getResources().getDisplayMetrics().density;
        float w = getWidth(), h = getHeight();
        float left = 40 * d, right = 8 * d, top = 18 * d, bottom = 8 * d;
        for (int i = 0; i <= 3; i++) {
            float y = top + (h - top - bottom) * i / 3f;
            canvas.drawLine(left, y, w - right, y, grid);
        }
        if (data.size() < 2) {
            canvas.drawText("Aquí verás el error bajar cuando entrenes", left + 4 * d, h / 2f, text);
            return;
        }
        float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
        for (float v : data) {
            if (v < min) min = v;
            if (v > max) max = v;
        }
        if (max - min < 0.01f) max = min + 0.01f;
        path.reset();
        int n = data.size();
        for (int i = 0; i < n; i++) {
            float x = left + (w - left - right) * i / (n - 1f);
            float y = top + (h - top - bottom) * (1f - (data.get(i) - min) / (max - min));
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        canvas.drawPath(path, line);
        canvas.drawText(String.format(Locale.US, "%.2f", max), 2 * d, top + 4 * d, text);
        canvas.drawText(String.format(Locale.US, "%.2f", min), 2 * d, h - bottom, text);
        canvas.drawText("error (menos es mejor)", left, 12 * d, text);
    }
}
