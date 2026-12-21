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
    private static final int DOCK_CENTER_DP = 82;
    private static final int DOCK_RADIUS_DP = 74;
    private static final String RETURN_TO_CALL = "Switch back to Muse";
    private final JollyPortrait headset;
    private Runnable resumeCall;
    private String message;
    private String listeningDescription = "";
    private final HomeCards cards;
    private final Typeface font;
    private final DashboardFeed feed;
    private final FrameLayout portrait;
    private final AvatarView avatar;
    private final JollyPortrait fallback;
    private final Button bubble;
    private final int diameter, portraitTop, inset, collapseDistance;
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
        // Reserve room for the tallest speech bubble below the tabs. Keep the
        // scrolled portrait anchored to the header independently of this gap.
        portraitTop = dp(shortScreen ? 164 : 188);
        int cardsTop = portraitTop + diameter + dp(shortScreen ? 56 : 100);
        // Finish shrinking before the first card scrolls behind the portrait.
        collapseDistance = cardsTop - dp(174);
        // Fade across the whole docked portrait and ease into the card below it.
        int fadeTop = dp(DOCK_CENTER_DP - DOCK_RADIUS_DP);
        feed = new DashboardFeed(context, font, cards, cardsTop - fadeTop, pairingCard);
        feed.setFadingEdgeLength(dp(2 * DOCK_RADIUS_DP + 108));
        LayoutParams bounds = new LayoutParams(-1, -1);
        bounds.topMargin = inset + fadeTop;
        addView(feed, bounds);

        portrait = new FrameLayout(context);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(0xff07090d);
        portrait.setBackground(circle);
        portrait.setClipToOutline(true);
        portrait.setContentDescription("Jolly, start a Muse voice call");
        portrait.setFocusable(true);
        portrait.setOnClickListener(v -> { if (resumeCall != null) resumeCall.run(); else call.run(); });
        portrait.setForeground(new RippleDrawable(ColorStateList.valueOf(0x42ffffff), null, null));
        fallback = new JollyPortrait(context);
        fallback.setScaleType(ImageView.ScaleType.CENTER_CROP);
        portrait.addView(fallback, new LayoutParams(-1, -1));
        avatar = new AvatarView(context);
        portrait.addView(avatar, new LayoutParams(-1, -1));
        headset = new JollyPortrait(context, true);
        headset.setScaleType(ImageView.ScaleType.CENTER_CROP);
        headset.setVisibility(GONE);
        portrait.addView(headset, new LayoutParams(-1, -1));
        addView(portrait, new LayoutParams(diameter, diameter));
        bubble = new Button(context);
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
            if (resumeCall != null) {
                resumeCall.run();
            } else if (message != null) {
                cards.dismissBubble(message);
                refreshMessage();
            }
        });
        bubble.setClickable(false);
        bubble.setFocusable(false);
        addView(bubble, new LayoutParams(-2, dp(104)));
        refreshMessage(true);
        feed.setOnScrollChangeListener((v, x, y, oldX, oldY) -> position());
    }

    void callState(Runnable resume) {
        if ((resume == null) == (resumeCall == null)) return;
        resumeCall = resume;
        boolean activeCall = resume != null;
        headset.setVisibility(activeCall ? VISIBLE : GONE);
        setActive(active);
        portrait.setContentDescription(activeCall ? RETURN_TO_CALL : "Jolly, start a Muse voice call");
        bubble.setPressed(false);
        refreshMessage(true);
    }

    void listening(boolean on, String description) {
        int textColor = on || resumeCall != null ? 0xff122337 : 0xff53667b;
        if (description.equals(listeningDescription) && bubble.getCurrentTextColor() == textColor) return;
        listeningDescription = description;
        bubble.setTextColor(textColor);
        describeBubble();
    }

    private void describeBubble() {
        bubble.setContentDescription(resumeCall != null ? RETURN_TO_CALL : message == null ? bubble.getText() + ". " + listeningDescription
                : message + ". Dismiss this message");
    }

    private void refreshMessage() { refreshMessage(false); }

    private void refreshMessage(boolean force) {
        // Keep the text stable while a finger is resting on it, even across a rotation.
        if (bubble.isPressed()) return;
        HomeCards.Bubble slot = resumeCall == null ? cards.bubbleAt(System.currentTimeMillis()) : null;
        String next = slot == null ? RETURN_TO_CALL : slot.getText();
        boolean plain = slot == null || !slot.getDismissible();
        if (!force && plain == (message == null) && next.contentEquals(bubble.getText())) return;
        message = plain ? null : next;
        bubble.setText(next);
        bubble.setClickable(!plain || resumeCall != null);
        bubble.setFocusable(!plain || resumeCall != null);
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
        float dock = inset + dp(DOCK_CENTER_DP);
        float center = inset + portraitTop + diameter * .5f;
        place(portrait, x, center + (dock - center) * t,
                1 - t + t * dp(2 * DOCK_RADIUS_DP) / diameter);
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
            tracking = event.getY() >= inset && (event.getY() < feed.getTop()
                    || hit(portrait, event) || (bubble.isClickable() && hit(bubble, event)));
            downY = event.getY();
        }
        if (tracking) {
            MotionEvent copy = MotionEvent.obtain(event);
            copy.offsetLocation(0, -feed.getTop());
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
        // Keep receiving drags that start in the empty space beside the docked portrait.
        return super.dispatchTouchEvent(event) || tracking;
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
        boolean normal = show && resumeCall == null;
        avatar.setActive(normal && ValueAnimator.areAnimatorsEnabled());
        fallback.animateIdle(normal && avatar.getVisibility() != VISIBLE);
        headset.animateIdle(show && resumeCall != null);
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
