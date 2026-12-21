package ai.portal.heymuse;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

/** Show Home cards below the official call controls without moving recording to another app. */
final class CallDashboard {
    private final Context context;
    private final WindowManager windows;
    private final Typeface font;
    private View window;
    private DashboardFeed feed;
    private TextView message;
    private HomeCards cards;
    private boolean unavailable;

    CallDashboard(MuseButtons service) {
        context = service;
        windows = context.getSystemService(WindowManager.class);
        font = Typeface.createFromAsset(context.getAssets(), "Inter.ttf");
    }

    void show(boolean expand) {
        if (unavailable) return;
        if (expand && feed == null) {
            hide();
            showCards();
        } else if (window == null) {
            showShortcut();
        }
        if (feed != null) {
            feed.refresh();
            String text = cards.bubbleAt(System.currentTimeMillis(), false);
            if (!android.text.TextUtils.equals(message.getText(), text == null ? "" : text)) {
                message.setText(text);
                message.setVisibility(text == null ? View.GONE : View.VISIBLE);
            }
        }
    }

    private void showShortcut() {
        Button home = pill("Home");
        home.setContentDescription("Show Home cards during this Muse call");
        home.setOnClickListener(v -> show(true));
        WindowManager.LayoutParams layout = params(dp(122), dp(56), Gravity.TOP | Gravity.START);
        layout.x = dp(88);
        layout.y = dp(70);
        attach(home, layout);
    }

    private void showCards() {
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable background = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff202b3b, 0xff161b22, 0xff121820});
        float r = dp(32);
        background.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        panel.setBackground(background);
        LinearLayout header = new DragHeader(panel);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.addView(header, new LinearLayout.LayoutParams(-1, -2));
        View handle = new View(context);
        GradientDrawable grip = new GradientDrawable();
        grip.setColor(0xff8192a7);
        grip.setCornerRadius(dp(4));
        handle.setBackground(grip);
        LinearLayout.LayoutParams gripSize = new LinearLayout.LayoutParams(dp(68), dp(6));
        gripSize.topMargin = dp(14);
        header.addView(handle, gripSize);

        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(38), 0, dp(38), 0);
        header.addView(row, new LinearLayout.LayoutParams(-1, dp(84)));
        LinearLayout left = new LinearLayout(context);
        left.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(left, new LinearLayout.LayoutParams(0, -2, 1));
        TextView close = new TextView(context);
        close.setText("×");
        close.setTextSize(27);
        close.setTextColor(0xfff2f4f7);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription("Close Home preview and stay on the call");
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(0xff36465b);
        close.setBackground(circle);
        close.setOnClickListener(v -> dismiss(panel));
        left.addView(close, new LinearLayout.LayoutParams(dp(52), dp(52)));
        TextView title = new TextView(context);
        title.setText("Home");
        title.setTextSize(26);
        title.setTypeface(Typeface.create(font, 600, false));
        title.setTextColor(0xfff2f4f7);
        title.setPadding(dp(16), 0, 0, 0);
        left.addView(title);
        Button back = pill("Live call  ·  Back to Muse");
        back.setOnClickListener(v -> dismiss(panel));
        row.addView(back, new LinearLayout.LayoutParams(-2, dp(58)));
        TextClock clock = new TextClock(context);
        clock.setFormat12Hour("h:mm a");
        clock.setFormat24Hour("HH:mm");
        clock.setTypeface(Typeface.create(font, 600, false));
        clock.setTextColor(0xfff2f4f7);
        clock.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        clock.setSingleLine();
        clock.setAutoSizeTextTypeUniformWithConfiguration(16, 23, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        row.addView(clock, new LinearLayout.LayoutParams(0, dp(60), 1));

        cards = new HomeCards(context);
        message = new TextView(context);
        message.setTextColor(0xffd1e6ff);
        message.setTextSize(19);
        message.setTypeface(font);
        message.setPadding(dp(10), dp(6), dp(10), dp(12));
        message.setVisibility(View.GONE);
        feed = new DashboardFeed(context, font, cards, 0, message);
        panel.addView(feed, new LinearLayout.LayoutParams(-1, 0, 1));
        // Keep Muse's avatar, hang-up and mute buttons accessible in the native window.
        int height = context.getResources().getDisplayMetrics().heightPixels;
        attach(panel, params(-1, height - dp(292), Gravity.BOTTOM));
        if (feed != null) feed.setActive(true);
    }

    private void dismiss(View panel) {
        panel.animate().translationY(panel.getHeight()).setDuration(190).withEndAction(() -> {
            if (window != panel) return;
            hide();
            showShortcut();
        }).start();
    }

    // Only the handle and toolbar own this gesture. List swipes still belong to the cards.
    private final class DragHeader extends LinearLayout {
        private final View panel;
        private final int slop;
        private float start;
        private boolean dragging;

        DragHeader(View panel) {
            super(CallDashboard.this.context);
            this.panel = panel;
            slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                start = event.getRawY();
                dragging = false;
                panel.animate().cancel();
            }
            return event.getActionMasked() == MotionEvent.ACTION_MOVE && event.getRawY() - start > slop;
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            float distance = Math.max(0, event.getRawY() - start);
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_MOVE:
                    dragging |= distance > slop;
                    if (dragging) panel.setTranslationY(distance);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (dragging && event.getActionMasked() == MotionEvent.ACTION_UP && distance >= dp(88)) {
                        dismiss(panel);
                    } else {
                        panel.animate().translationY(0).setDuration(150).start();
                    }
                    break;
            }
            return true;
        }
    }

    private Button pill(String label) {
        Button button = new Button(context);
        button.setBackgroundTintList(null);
        button.setForceDarkAllowed(false);
        button.setAllCaps(false);
        button.setText(label);
        button.setSingleLine();
        button.setTextSize(17);
        button.setTypeface(Typeface.create(font, 650, false));
        button.setPadding(dp(20), 0, dp(20), 0);
        button.setTextColor(0xff102237);
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(0xffbad5f0);
        pill.setCornerRadius(dp(30));
        button.setBackground(pill);
        return button;
    }

    private WindowManager.LayoutParams params(int width, int height, int gravity) {
        WindowManager.LayoutParams layout = new WindowManager.LayoutParams(width, height,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        layout.gravity = gravity;
        layout.setTitle("Hey Muse in-call Home");
        return layout;
    }

    private void attach(View view, WindowManager.LayoutParams layout) {
        try {
            windows.addView(view, layout);
            window = view;
        } catch (WindowManager.BadTokenException | SecurityException failure) {
            unavailable = true;
            hide();
            android.util.Log.w("HeyMuseHelper", "In-call dashboard unavailable", failure);
        }
    }

    void hide() {
        if (feed != null) feed.close();
        if (window != null) {
            window.animate().cancel();
            if (window.getParent() != null) windows.removeViewImmediate(window);
        }
        window = null;
        feed = null;
        message = null;
        cards = null;
    }

    private int dp(int n) { return Math.round(n * context.getResources().getDisplayMetrics().density); }
}
