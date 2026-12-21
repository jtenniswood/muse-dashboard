package ai.portal.heymuse;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.animation.LinearInterpolator;
import android.widget.ImageView;

import java.io.IOException;
import java.io.InputStream;

final class JollyPortrait extends ImageView {
    // Eye positions on the square portrait scaled to a 512 × 512 canvas.
    private static final float LEFT_EYE = 192;
    private static final float RIGHT_EYE = 317;
    private static final float EYE_Y = 215;
    private static final float EYE_HALF_WIDTH = 18;
    private static final float EYE_HALF_HEIGHT = 19;
    private static final int IDLE_LOOP_MS = 12_000;
    private static final int BLINK_CLOSE_MS = 95;
    private static final int BLINK_OPEN_MS = 150;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path eyelid = new Path();
    private final Shader leftLid = new LinearGradient(LEFT_EYE, EYE_Y - EYE_HALF_HEIGHT,
            LEFT_EYE, EYE_Y + EYE_HALF_HEIGHT, 0xfff0cfaa, 0xffe7b797, Shader.TileMode.CLAMP);
    private final Shader rightLid = new LinearGradient(RIGHT_EYE, EYE_Y - EYE_HALF_HEIGHT,
            RIGHT_EYE, EYE_Y + EYE_HALF_HEIGHT, 0xfff3d2ad, 0xffe9bb9b, Shader.TileMode.CLAMP);
    private final ValueAnimator idle = ValueAnimator.ofFloat(0f, 1f);
    private final boolean hasPortrait;
    private float blink;

    JollyPortrait(Context context) {
        super(context);
        Drawable portrait = loadPortrait(context);
        hasPortrait = portrait != null;
        setImageDrawable(hasPortrait ? portrait : context.getApplicationInfo().loadIcon(context.getPackageManager()));
        idle.setDuration(IDLE_LOOP_MS);
        idle.setRepeatCount(ValueAnimator.INFINITE);
        idle.setInterpolator(new LinearInterpolator());
        idle.addUpdateListener(frame -> updateIdle((float) frame.getAnimatedValue()));
    }

    private void updateIdle(float phase) {
        double swayPhase = 2 * Math.PI * phase;
        float breath = (float) Math.sin(2 * swayPhase);
        float sway = (float) Math.sin(swayPhase);
        setTranslationY(-breath * 3f * getResources().getDisplayMetrics().density);
        setRotation(sway * 0.9f);
        setScaleX(1f + breath * 0.006f);
        setScaleY(1f + breath * 0.012f);

        float elapsed = phase * IDLE_LOOP_MS;
        float nextBlink = Math.max(blinkAt(elapsed - 2100), blinkAt(elapsed - 8050));
        if (nextBlink != blink) {
            blink = nextBlink;
            invalidate();
        }
    }

    private static float blinkAt(float elapsed) {
        float closure = Math.max(0f, Math.min(elapsed / BLINK_CLOSE_MS,
                (BLINK_CLOSE_MS + BLINK_OPEN_MS - elapsed) / BLINK_OPEN_MS));
        return closure * closure * (3f - 2f * closure);
    }

    private Drawable loadPortrait(Context context) {
        try (InputStream image = context.getAssets().open("jolly-home-portrait.png")) {
            return Drawable.createFromStream(image, null);
        } catch (IOException unavailable) {
            return null;
        }
    }

    void animateIdle(boolean enabled) {
        if (enabled && ValueAnimator.areAnimatorsEnabled()) {
            if (!idle.isStarted()) idle.start();
        } else if (idle.isStarted()) {
            idle.cancel();
            blink = 0f;
            setTranslationY(0f);
            setRotation(0f);
            setScaleX(1f);
            setScaleY(1f);
            invalidate();
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!hasPortrait || blink <= 0f) return;
        int save = canvas.save();
        canvas.scale(getWidth() / 512f, getHeight() / 512f);
        drawBlink(canvas, LEFT_EYE, leftLid);
        drawBlink(canvas, RIGHT_EYE, rightLid);
        canvas.restoreToCount(save);
    }

    private void drawBlink(Canvas canvas, float x, Shader skin) {
        float top = EYE_Y - EYE_HALF_HEIGHT;
        float bottom = EYE_Y + EYE_HALF_HEIGHT;
        int save = canvas.save();
        canvas.clipRect(x - EYE_HALF_WIDTH, top, x + EYE_HALF_WIDTH, top + (bottom - top) * blink);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(skin);
        canvas.drawOval(x - EYE_HALF_WIDTH, top, x + EYE_HALF_WIDTH, bottom, paint);
        canvas.restoreToCount(save);
        paint.setShader(null);
        if (blink > .65f) {
            eyelid.reset();
            eyelid.moveTo(x - 12, EYE_Y);
            eyelid.quadTo(x, EYE_Y + 7, x + 12, EYE_Y);
            paint.setColor(0xff442f33);
            paint.setAlpha(Math.round(255 * (blink - .65f) / .35f));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.5f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawPath(eyelid, paint);
            paint.setAlpha(255);
        }
    }
}
