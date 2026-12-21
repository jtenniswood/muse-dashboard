package ai.portal.heymuse;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.Shape;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import com.portalmuse.gadget.AvatarStore;
import com.portalmuse.gadget.AvatarView;
import kotlin.Unit;

/** Home scrolls independently of the Apps grid. The portrait floats below the tabs. */
final class MuseDashboard extends FrameLayout {
    private static final int BUBBLE_SP = 30;
    private static final String GREETING = "Say 'Hey Muse' to get started";
    private String message;
    private String listeningDescription = "";
    private final HomeCards cards;
    private final Typeface font;
    private final DashboardFeed feed;
    private final FrameLayout portrait;
    private final AvatarView avatar;
    private final JollyPortrait fallback;
    private final Button bubble;
    private final int diameter, stage, inset, collapseDistance;
    private final kotlin.jvm.functions.Function0<Unit> avatarChanged = () -> {
        reloadAvatar();
        return Unit.INSTANCE;
    };
    private boolean active;
    private float downY;
    private boolean tracking;

    MuseDashboard(Context context, Typeface font, View pairingCard, Runnable call) {
        super(context);
        this.font = font;
        cards = new HomeCards(context);
        boolean shortScreen = getResources().getConfiguration().screenHeightDp < 900;
        diameter = dp(shortScreen ? 216 : 300);
        inset = dp(148);
        stage = diameter + dp(shortScreen ? 156 : 204);
        // Add space below the portrait independently of the greeting and avatar positions.
        int cardsTop = stage + dp(shortScreen ? 32 : 52);
        // Finish shrinking before the first card scrolls behind the portrait.
        collapseDistance = cardsTop - dp(174);
        feed = new DashboardFeed(context, font, cards, cardsTop, pairingCard);
        feed.setFadingEdgeLength(dp(208));
        LayoutParams bounds = new LayoutParams(-1, -1);
        bounds.topMargin = inset;
        addView(feed, bounds);

        portrait = new FrameLayout(context);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(0xff07090d);
        portrait.setBackground(circle);
        portrait.setClipToOutline(true);
        portrait.setContentDescription("Jolly, start a Muse voice call");
        portrait.setFocusable(true);
        portrait.setOnClickListener(v -> call.run());
        portrait.setForeground(new RippleDrawable(ColorStateList.valueOf(0x42ffffff), null, null));
        fallback = new JollyPortrait(context);
        fallback.setScaleType(ImageView.ScaleType.CENTER_CROP);
        portrait.addView(fallback, new LayoutParams(-1, -1));
        avatar = new AvatarView(context);
        portrait.addView(avatar, new LayoutParams(-1, -1));
        addView(portrait, new LayoutParams(diameter, diameter));
        bubble = new Button(context);
        bubble.setText(GREETING);
        bubble.setAllCaps(false);
        bubble.setSingleLine();
        bubble.setTypeface(Typeface.create(font, 700, false));
        bubble.setTextColor(0xff122337);
        bubble.setTextSize(BUBBLE_SP);
        bubble.setMaxWidth(getResources().getDisplayMetrics().widthPixels - dp(76));
        bubble.setHorizontallyScrolling(false);
        bubble.setAutoSizeTextTypeUniformWithConfiguration(17, BUBBLE_SP, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        bubble.setPadding(dp(30), 0, dp(30), dp(18));
        bubble.setStateListAnimator(null);
        ShapeDrawable shape = new ShapeDrawable(new Shape() {
            private final Path path = new Path();
            @Override protected void onResize(float w, float h) {
                float base = h - dp(18), x = w / 2;
                path.reset();
                path.addRoundRect(0, 0, w, base, base / 2, base / 2, Path.Direction.CW);
                path.moveTo(x + dp(21), base - 1);
                path.quadTo(x + dp(6), h, x - dp(12), h);
                path.quadTo(x - dp(4), h - dp(9), x - dp(5), base - 1);
                path.close();
            }
            @Override public void draw(Canvas c, Paint p) { c.drawPath(path, p); }
        });
        shape.getPaint().setColor(0xffe3f0ff);
        bubble.setBackground(new RippleDrawable(ColorStateList.valueOf(0x4481baff), shape, null));
        bubble.setOnClickListener(v -> {
            if (message != null) {
                cards.dismissBubble(message);
                refreshMessage();
            }
        });
        bubble.setClickable(false);
        bubble.setFocusable(false);
        addView(bubble, new LayoutParams(-2, dp(104)));
        feed.setOnScrollChangeListener((v, x, y, oldX, oldY) -> position());
    }

    void listening(boolean on, String description) {
        if (description.equals(listeningDescription)) return;
        listeningDescription = description;
        bubble.setTextColor(on ? 0xff122337 : 0xff53667b);
        describeBubble();
    }

    private void describeBubble() {
        bubble.setContentDescription(message == null ? GREETING + ". " + listeningDescription
                : message + ". Dismiss this message");
    }

    private void refreshMessage() {
        // Keep the text stable while a finger is resting on it, even across a rotation.
        if (bubble.isPressed()) return;
        String next = cards.bubble();
        if (android.text.TextUtils.equals(next, message)) return;
        message = next;
        boolean plain = next == null;
        bubble.setText(plain ? GREETING : next);
        bubble.setClickable(!plain);
        bubble.setFocusable(!plain);
        describeBubble();
        bubble.setSingleLine(plain);
        bubble.setMaxLines(plain ? 1 : 3);
        bubble.setHorizontallyScrolling(false);
        bubble.setGravity(Gravity.CENTER);
        LayoutParams box = (LayoutParams)bubble.getLayoutParams();
        box.width = plain ? -2 : Math.min(dp(700), getResources().getDisplayMetrics().widthPixels - dp(80));
        box.height = dp(plain ? 104 : 144);
        bubble.setLayoutParams(box);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        position();
    }

    private void position() {
        float t = Math.min(1, Math.max(0, feed.getScrollY() / (float) collapseDistance));
        float x = getWidth() * .5f;
        float dock = inset + dp(82);
        float center = inset + stage * .5f + dp(54);
        place(portrait, x, center + (dock - center) * t,
                1 - t + t * dp(148) / diameter);
        float bubbleY = center - diameter * .5f - dp(message == null ? 66 : 86);
        float fade = Math.min(1, t * 3.5f);
        bubble.setVisibility(fade >= 1 ? INVISIBLE : VISIBLE);
        bubble.setAlpha(1 - fade);
        place(bubble, x, bubbleY - dp(60) * fade, 1 - .2f * fade);
    }

    private void place(View v, float x, float y, float scale) {
        v.setScaleX(scale);
        v.setScaleY(scale);
        v.setTranslationX(x - v.getWidth() * .5f);
        v.setTranslationY(y - v.getHeight() * .5f);
    }

    // Allow a drag beginning on either floating control to scroll the cards without starting a call.
    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            tracking = event.getY() >= inset && (hit(portrait, event) || (bubble.isClickable() && hit(bubble, event)));
            downY = event.getY();
        }
        if (tracking) {
            MotionEvent copy = MotionEvent.obtain(event);
            copy.offsetLocation(0, -inset);
            boolean drag = Float.isNaN(downY) || (action == MotionEvent.ACTION_MOVE &&
                    Math.abs(event.getY() - downY) > ViewConfiguration.get(getContext()).getScaledTouchSlop());
            if (drag && !Float.isNaN(downY)) {
                MotionEvent cancel = MotionEvent.obtain(event);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                downY = Float.NaN;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                tracking = false;
                if (!drag) copy.setAction(MotionEvent.ACTION_CANCEL);
            }
            feed.onTouchEvent(copy);
            copy.recycle();
            if (drag) return true;
        }
        return super.dispatchTouchEvent(event);
    }

    private boolean hit(View v, MotionEvent e) {
        if (v.getVisibility() != VISIBLE) return false;
        Rect rect = new Rect();
        v.getHitRect(rect);
        return rect.contains((int)e.getX(), (int)e.getY());
    }

    void top() { feed.smoothScrollTo(0, 0); }

    void setActive(boolean show) {
        active = show;
        avatar.setActive(show && ValueAnimator.areAnimatorsEnabled());
        fallback.animateIdle(show && avatar.getVisibility() != VISIBLE);
        feed.setActive(show);
    }

    private void reloadAvatar() {
        avatar.reload();
        setActive(active);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        AvatarStore.INSTANCE.observe(avatarChanged);
    }

    @Override protected void onDetachedFromWindow() {
        AvatarStore.INSTANCE.remove(avatarChanged);
        setActive(false);
        super.onDetachedFromWindow();
    }

    void close() { feed.close(); }

    void refresh() {
        refreshMessage();
        feed.refresh();
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
}
