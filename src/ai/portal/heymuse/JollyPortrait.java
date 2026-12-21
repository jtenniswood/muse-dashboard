package ai.portal.heymuse;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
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
    private final float leftEye, rightEye, eyeY;
    private final boolean inCall;
    private static final float EYE_HALF_WIDTH = 18;
    private static final float EYE_HALF_HEIGHT = 19;
    private static final int IDLE_LOOP_MS = 12_000;
    private static final int BLINK_CLOSE_MS = 95;
    private static final int BLINK_OPEN_MS = 150;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path eyelid = new Path();
    private final Shader leftLid, rightLid;
    private final ValueAnimator idle = ValueAnimator.ofFloat(0f, 1f);
    private final boolean hasPortrait;
    private float blink;

    JollyPortrait(Context context) { this(context, false); }

    JollyPortrait(Context context, boolean inCall) {
        super(context);
        this.inCall = inCall;
        leftEye = inCall ? 188 : 192;
        rightEye = inCall ? 319 : 317;
        eyeY = inCall ? 226 : 215;
        leftLid = skin(leftEye, inCall ? 0xffffdcbf : 0xfff0cfaa, inCall ? 0xffffceb3 : 0xffe7b797);
        rightLid = skin(rightEye, inCall ? 0xffffe0c6 : 0xfff3d2ad, inCall ? 0xffffd1b7 : 0xffe9bb9b);
        Drawable portrait = loadPortrait(context);
        hasPortrait = portrait != null;
        setImageDrawable(hasPortrait ? portrait : context.getApplicationInfo().loadIcon(context.getPackageManager()));
        idle.setDuration(IDLE_LOOP_MS);
        idle.setRepeatCount(ValueAnimator.INFINITE);
        idle.setInterpolator(new LinearInterpolator());
        idle.addUpdateListener(frame -> updateIdle((float) frame.getAnimatedValue()));
    }

    private Shader skin(float x, int light, int dark) {
        return new LinearGradient(x, eyeY - EYE_HALF_HEIGHT, x, eyeY + EYE_HALF_HEIGHT,
                light, dark, Shader.TileMode.CLAMP);
    }

    private void updateIdle(float phase) {
        double swayPhase = 2 * Math.PI * phase;
        float breath = (float) Math.sin(2 * swayPhase);
        float sway = (float) Math.sin(swayPhase);
        // The headset and fur are a single portrait. Keep its scale fixed during a call.
        setTranslationY(-breath * (inCall ? 1.8f : 3f) * getResources().getDisplayMetrics().density);
        setRotation(sway * (inCall ? 1.5f : 0.9f));
        if (!inCall) {
            setScaleX(1f + breath * 0.006f);
            setScaleY(1f + breath * 0.012f);
        }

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
        String path = inCall ? "call-portrait.png" : "jolly-home-portrait.png";
        try (InputStream image = context.getAssets().open(path)) {
            if (!inCall) return Drawable.createFromStream(image, null);
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = 2;
            return new BitmapDrawable(getResources(), BitmapFactory.decodeStream(image, null, options));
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
        drawBlink(canvas, leftEye, leftLid);
        drawBlink(canvas, rightEye, rightLid);
        canvas.restoreToCount(save);
    }

    private void drawBlink(Canvas canvas, float x, Shader skin) {
        float top = eyeY - EYE_HALF_HEIGHT;
        float bottom = eyeY + EYE_HALF_HEIGHT;
        int save = canvas.save();
        canvas.clipRect(x - EYE_HALF_WIDTH, top, x + EYE_HALF_WIDTH, top + (bottom - top) * blink);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(skin);
        canvas.drawOval(x - EYE_HALF_WIDTH, top, x + EYE_HALF_WIDTH, bottom, paint);
        canvas.restoreToCount(save);
        paint.setShader(null);
        if (blink > .65f) {
            eyelid.reset();
            eyelid.moveTo(x - 12, eyeY);
            eyelid.quadTo(x, eyeY + 7, x + 12, eyeY);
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
