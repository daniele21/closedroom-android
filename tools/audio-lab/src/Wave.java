package app.closedroom.audiolab;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

final class Wave extends View {
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Signal signal;
    Wave(Context context, Signal stats) {
        super(context);
        signal = stats;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    @Override protected void onDraw(Canvas canvas) {
        float step = getWidth() / (float) signal.bins();
        float height = getHeight() / (float) signal.channels;
        brush.setStrokeWidth(Math.max(1f, step * 0.72f));
        for (int c = 0; c < signal.channels; c++) {
            float mid = height * (c + 0.5f);
            brush.setColor(0xffc7d7e8);
            canvas.drawLine(0, mid, getWidth(), mid, brush);
            brush.setColor(c == 0 ? Lab.BLUE : Lab.TEAL);
            for (int k = 0; k < signal.bins(); k++) {
                float x = step * (k + 0.5f);
                float y = height * 0.46f * signal.envelope[c][k] / 32768;
                if (y > 0) canvas.drawLine(x, mid - y, x, mid + y, brush);
            }
        }
    }
}
