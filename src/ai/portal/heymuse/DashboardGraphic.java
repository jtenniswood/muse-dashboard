package ai.portal.heymuse;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;
import android.view.animation.LinearInterpolator;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.DecimalFormat;

/** Native dashboard artwork. The phone supplies data and a preset, never executable content. */
final class DashboardGraphic extends View {
    private final CardColors colors;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final ValueAnimator animator = ValueAnimator.ofFloat(0, 1);
    private final LinearGradient sky = new LinearGradient(0, 42, 0, 190,
            0xffb1e9ff, 0xff6499f7, Shader.TileMode.CLAMP);
    private final LinearGradient sunshine = new LinearGradient(0, 50, 0, 170,
            CardColors.DEFAULT.text, CardColors.ACCENT, Shader.TileMode.CLAMP);
    private String kind;
    private boolean looping;
    private float phase;
    private float peak;
    private float[] values;
    private String[] labels;

    DashboardGraphic(Context context, Typeface font, CardColors colors) {
        super(context);
        this.colors = colors;
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setTypeface(Typeface.create(font, 600, false));
        ink.setTextAlign(Paint.Align.CENTER);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(frame -> {
            phase = (float) frame.getAnimatedValue();
            invalidate();
        });
        setVisibility(GONE);
    }

    void bind(JSONObject card) {
        animator.cancel();
        kind = card == null ? "" : card.optString("graphic");
        setVisibility(kind.isEmpty() ? GONE : VISIBLE);
        if (kind.isEmpty()) return;
        JSONArray data = card.optJSONArray("values");
        values = new float[data == null ? 0 : data.length()];
        labels = new String[values.length];
        DecimalFormat format = new DecimalFormat("0.##");
        DecimalFormat compact = new DecimalFormat("0.#E0");
        peak = 0;
        for (int i = 0; i < values.length; i++) {
            values[i] = (float) data.optDouble(i, 0);
            peak = Math.max(peak, values[i]);
            labels[i] = format.format(values[i]);
            if (labels[i].length() > 6 || (values[i] > 0 && values[i] < .01f))
                labels[i] = compact.format(values[i]);
        }
        setContentDescription(kind + " " + (data == null ? "" : data.toString()));
        looping = values.length == 0;
        animator.setDuration(looping ? 6000 : 750);
        animator.setRepeatCount(looping ? ValueAnimator.INFINITE : 0);
        phase = looping ? 0 : 1;
        invalidate();
    }

    void setActive(boolean active) {
        if (!active || getVisibility() != VISIBLE || !ValueAnimator.areAnimatorsEnabled()) {
            animator.cancel();
            phase = looping ? 0 : 1;
            invalidate();
        } else if (!animator.isStarted()) animator.start();
    }

    @Override protected void onDetachedFromWindow() {
        animator.cancel();
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float scale = Math.min(getWidth() / (looping ? 284f : 620f), getHeight() / 220f);
        c.translate((getWidth() - 620 * scale) / 2, (getHeight() - 220 * scale) / 2);
        c.scale(scale, scale);
        float progress = 1 - (1 - phase) * (1 - phase) * (1 - phase);
        if (looping) weather(c);
        else if ("progress".equals(kind)) {
            ink.setStyle(Paint.Style.STROKE);
            ink.setColor(CardColors.BADGE);
            ink.setStrokeWidth(18);
            c.drawCircle(310, 110, 90, ink);
            ink.setColor(CardColors.ACCENT);
            c.drawArc(220, 20, 400, 200, -90, 3.6f * values[0] * progress, false, ink);
            ink.setStyle(Paint.Style.FILL);
            ink.setTextSize(44);
            ink.setColor(colors.text);
            c.drawText(labels[0] + "%", 310, 124, ink);
        } else chart(c, progress);
    }

    private void chart(Canvas c, float progress) {
        float step = 600f / values.length;
        ink.setColor(CardColors.BORDER);
        ink.setStrokeWidth(1.5f);
        for (int y = 52; y <= 196; y += 48) c.drawLine(10, y, 610, y, ink);
        boolean line = "line".equals(kind);
        path.reset();
        for (int i = 0; i < values.length; i++) {
            float x = 10 + step * (i + .5f);
            float y = 196 - (peak > 0 ? values[i] / peak : 0) * 144 * progress;
            float width = Math.min(44, step * .33f);
            ink.setStyle(Paint.Style.FILL);
            if (line) {
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
                ink.setColor(CardColors.ACCENT);
                c.drawCircle(x, y, 6, ink);
            } else {
                ink.setShader(sky);
                c.drawRoundRect(x - width, y, x + width, 196, 8, 8, ink);
                ink.setShader(null);
            }
            ink.setColor(colors.text);
            ink.setTextSize(Math.min(28, (step - 4) / (labels[i].length() * .7f)));
            c.drawText(labels[i], x, y - 15, ink);
        }
        if (line) {
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeWidth(4);
            ink.setColor(CardColors.ACCENT);
            c.drawPath(path, ink);
        }
    }

    private void weather(Canvas c) {
        float angle = phase * 360;
        boolean clear = "sun".equals(kind);
        boolean snow = "snow".equals(kind);
        boolean rain = "rain".equals(kind) || snow;
        ink.setStyle(Paint.Style.FILL);
        if ("moon".equals(kind)) {
            c.translate(310, 110 + 5 * (float)Math.sin(Math.toRadians(angle)));
            path.reset();
            path.moveTo(15, -89);
            path.cubicTo(-125, -70, -82, 129, 83, 54);
            path.cubicTo(-5, 49, -28, -40, 15, -89);
            ink.setColor(colors.detail);
            c.drawPath(path, ink);
            ink.setColor(0xffcddeff);
            c.drawCircle(62, -48, 6, ink);
            c.drawCircle(87, -14, 3, ink);
            return;
        }
        if (!rain) {
            c.save();
            c.translate(clear ? 310 : 266, clear ? 110 : 92);
            c.rotate(angle / 12);
            ink.setColor(colors.detail);
            ink.setStrokeWidth(9);
            for (int ray = 0; ray < 12; ray++) {
                c.drawLine(0, 74, 0, 94, ink);
                c.rotate(30);
            }
            ink.setShader(sunshine);
            c.drawCircle(0, 0, 56, ink);
            ink.setShader(null);
            c.restore();
        }
        if (clear) return;
        c.translate(310 + 14 * (float) Math.sin(Math.toRadians(angle)), rain ? 0 : 37);
        if (rain) {
            ink.setStrokeWidth(7);
            for (int i = -2; i <= 2; i++) {
                float t = (phase * 5 + (i + 2) * .37f) % 1;
                float x = i * 29 - 15 * t;
                ink.setColor(0xff7bcfff);
                ink.setAlpha((int) (255 * Math.sin(t * Math.PI)));
                if (snow) {
                    ink.setColor(0xfff1f9ff);
                    ink.setAlpha((int) (255 * Math.sin(t * Math.PI)));
                    c.drawCircle(x, 144 + 65 * t, 6, ink);
                } else c.drawLine(x, 135 + 60 * t, x - 4, 150 + 60 * t, ink);
            }
        }
        ink.setAlpha(255);
        ink.setShader(sky);
        c.drawCircle(0, 80, 58, ink);
        c.drawCircle(-57, 100, 40, ink);
        c.drawCircle(57, 95, 45, ink);
        c.drawRect(-57, 86, 57, 140, ink);
        ink.setShader(null);
    }
}
