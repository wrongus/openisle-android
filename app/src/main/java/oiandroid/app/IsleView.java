package oiandroid.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

/** The picture at the top of the start screen: an island under the moon. */
final class IsleView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    IsleView(Context c) { super(c); }

    @Override
    protected void onDraw(Canvas g) {
        float w = getWidth(), h = getHeight(), sea = h * 0.74f, mid = w / 2, r = h * 0.13f, mx = mid + h * 0.42f, my = h * 0.3f;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0, 0, 0, sea, Look.NIGHT, 0xFF24566A, Shader.TileMode.CLAMP));
        g.drawRect(0, 0, w, sea, paint);
        paint.setShader(new RadialGradient(mx, my, r * 4, 0x60FFE9B8, 0x00FFE9B8, Shader.TileMode.CLAMP));
        g.drawCircle(mx, my, r * 4, paint);
        paint.setShader(null);
        paint.setColor(0xFFFFF0CC);
        g.drawCircle(mx, my, r, paint);
        for (int i = 0; i < 40; i++) {
            paint.setColor((60 + i * 37 % 120) << 24 | 0xFFFFFF);
            g.drawCircle((i * 0.618034f % 1) * w, (i * 0.381966f % 1) * sea * 0.7f, h * 0.004f * (1 + i % 3), paint);
        }
        paint.setShader(new LinearGradient(0, sea, 0, h, 0xFF1B4A5C, Look.NIGHT, Shader.TileMode.CLAMP));
        g.drawRect(0, sea, w, h, paint);
        paint.setShader(null);
        for (int i = 0; i < 7; i++) {
            paint.setColor((110 - i * 14) << 24 | 0xFFE9B8);
            float half = r * (0.9f - i * 0.07f), y = sea + h * (0.02f + i * 0.032f);
            g.drawRect(mx - half + (i % 2) * r * 0.2f, y, mx + half, y + h * 0.007f, paint);
        }
        paint.setColor(0xFF08141B);
        path.reset();
        path.moveTo(mid - h * 0.95f, sea);
        path.cubicTo(mid - h * 0.6f, sea - h * 0.05f, mid - h * 0.45f, sea - h * 0.32f, mid - h * 0.2f, sea - h * 0.34f);
        path.cubicTo(mid, sea - h * 0.35f, mid + h * 0.1f, sea - h * 0.12f, mid + h * 0.35f, sea - h * 0.1f);
        path.cubicTo(mid + h * 0.55f, sea - h * 0.08f, mid + h * 0.7f, sea, mid + h * 0.9f, sea + h * 0.005f);
        path.close();
        g.drawPath(path, paint);
        paint.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(h * 0.17f);
        paint.setColor(Look.SAND);
        g.drawText("OpenIsle", mid, h * 0.955f, paint);
    }
}
