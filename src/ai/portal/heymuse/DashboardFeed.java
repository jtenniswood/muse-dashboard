package ai.portal.heymuse;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The same live cards and scroll behavior on Home and in the in-call panel. */
final class DashboardFeed extends ScrollView {
    private final HomeCards cards;
    private final Typeface font;
    private final LinearLayout stack;
    private final List<Tile> tiles = new ArrayList<>();
    private final ExecutorService images = Executors.newSingleThreadExecutor();
    private boolean active;
    private String previous;
    private long lastMinute = -1;
    private final List<Runnable> reminderUpdates = new ArrayList<>();

    DashboardFeed(Context context, Typeface font, HomeCards cards, int topPadding, View pairingCard) {
        super(context);
        this.font = font;
        this.cards = cards;
        setVerticalFadingEdgeEnabled(true);
        setFadingEdgeLength(dp(86));
        setVerticalScrollBarEnabled(false);
        LinearLayout page = new LinearLayout(context);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setPadding(dp(38), topPadding, dp(38), dp(38));
        addView(page);
        int width = Math.min(dp(760), getResources().getDisplayMetrics().widthPixels - dp(76));
        if (pairingCard != null) page.addView(pairingCard, new LinearLayout.LayoutParams(width, -2));
        stack = new LinearLayout(context);
        stack.setOrientation(LinearLayout.VERTICAL);
        page.addView(stack, new LinearLayout.LayoutParams(width, -2));

    }

    @Override protected float getBottomFadingEdgeStrength() { return 0f; }

    @Override protected void onScrollChanged(int x, int y, int oldX, int oldY) {
        super.onScrollChanged(x, y, oldX, oldY);
        updateVisibleTiles();
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        updateVisibleTiles();
    }

    void setActive(boolean show) {
        active = show;
        updateVisibleTiles();
    }

    private void updateVisibleTiles() {
        for (Tile tile : tiles) tile.updateActive();
    }

    void close() {
        setActive(false);
        images.shutdownNow();
    }

    void refresh() {
        String current = cards.current();
        long minute = System.currentTimeMillis() / 60000;
        if (current.equals(previous)) {
            if (minute != lastMinute) {
                lastMinute = minute;
                for (Runnable update : reminderUpdates) update.run();
            }
            return;
        }
        lastMinute = minute;
        reminderUpdates.clear();
        previous = current;
        for (Tile tile : tiles) tile.stop();
        tiles.clear();
        stack.removeAllViews();
        try {
            JSONArray list = new JSONArray(current);
            for (int i = 0; i < list.length(); i++) {
                JSONObject card = list.getJSONObject(i);
                // Older email cards contain raw previews. Wait for Muse to send a summary.
                if ("emails".equals(card.optString("type"))) {
                    JSONArray messages = card.optJSONArray("emails");
                    if (messages == null || messages.length() == 0 || !messages.getJSONObject(0).has("summary")) continue;
                }
                Tile tile = new Tile(card);
                tiles.add(tile);
                LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
                layout.topMargin = dp(tiles.size() == 1 ? 18 : 24);
                stack.addView(tile, layout);
            }
        } catch (JSONException ignored) { /* Leave the avatar usable if an old card is unreadable. */ }
    }

    private final class Tile extends LinearLayout {
        private final DashboardGraphic graphic;
        private ImageView picture;
        private String imageId;
        private int request;
        private boolean playing;
        private final Rect visibleArea = new Rect();

        Tile(JSONObject card) {
            super(DashboardFeed.this.getContext());
            setOrientation(VERTICAL);
            GradientDrawable surface = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{0xff293749, 0xff1e2835});
            surface.setCornerRadius(dp(30));
            surface.setStroke(dp(1), 0xff3c5066);
            setBackground(surface);
            setPadding(dp(26), dp(18), dp(22), dp(26));
            String title = card.optString("title");
            String topic = card.optString("topic");
            String id = topic.isEmpty() ? (title.isEmpty() ? "Muse" : title) : topic;
            LinearLayout row = new LinearLayout(getContext());
            row.setGravity(Gravity.CENTER_VERTICAL);
            addView(row, new LinearLayout.LayoutParams(-1, dp(60)));
            int accent = 0xffaed5ff;
            switch (card.optString("type")) {
                case "emails": accent = 0xffd3c0ff; break;
                case "reminders": accent = 0xffffcf93; break;
                case "todos": accent = 0xff96e2d2; break;
                case "weather": accent = 0xffb0deff; break;
            }
            TextView source = label(topic.isEmpty() ? "Muse update" : topic, 24, 650, accent);
            source.setSingleLine();
            source.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(source, new LinearLayout.LayoutParams(0, -2, 1f));
            if ("emails".equals(card.optString("type"))) {
                TextView count = label(String.valueOf(card.optJSONArray("emails").length()), 21, 700, accent);
                count.setPadding(dp(12), dp(3), dp(12), dp(3));
                GradientDrawable badge = new GradientDrawable();
                badge.setColor(0xff463f64);
                badge.setCornerRadius(dp(18));
                count.setBackground(badge);
                row.addView(count);
            }
            TextView dismiss = label("×", 32, 400, 0xffbbccdf);
            dismiss.setContentDescription("Dismiss " + id);
            dismiss.setGravity(Gravity.CENTER);
            dismiss.setBackground(new RippleDrawable(ColorStateList.valueOf(0x4088bbff), null, null));
            dismiss.setOnClickListener(v -> { cards.dismiss(id); refresh(); });
            row.addView(dismiss, new LinearLayout.LayoutParams(dp(56), dp(56)));
            if (!title.isEmpty() && !title.equalsIgnoreCase(topic)) {
                TextView heading = label(title, 31, 650, 0xfff4f8ff);
                heading.setAccessibilityHeading(true);
                addView(heading);
            }
            graphic = new DashboardGraphic(getContext(), font);
            graphic.bind(card);
            switch (card.optString("type")) {
                case "emails": emails(card.optJSONArray("emails")); break;
                case "calendar": agenda(card.optJSONArray("events")); break;
                case "reminders":
                case "todos": checklist(card, id); break;
                case "weather": weather(card); break;
                default: addView(graphic, new LinearLayout.LayoutParams(-1, dp(228)));
            }
            if (card.has("image")) {
                picture = new ImageView(getContext());
                picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
                picture.setContentDescription(title.isEmpty() ? id : title);
                addView(picture, new LinearLayout.LayoutParams(-1, dp(300)));
                imageId = card.optString("image");
            }
            String body = card.optString("body");
            if (!body.isEmpty()) {
                TextView caption = label(body, 25, 500, 0xffe4ebf4);
                caption.setLineSpacing(dp(4), 1);
                caption.setPadding(0, dp(8), 0, 0);
                addView(caption);
            }
        }

        private LinearLayout row() {
            LinearLayout row = new LinearLayout(getContext());
            row.setGravity(Gravity.CENTER_VERTICAL);
            return row;
        }

        private void divider() {
            View rule = new View(getContext());
            rule.setBackgroundColor(0x304e7398);
            addView(rule, new LinearLayout.LayoutParams(-1, dp(1)));
        }

        private void emails(JSONArray messages) {
            for (int i = 0; i < messages.length(); i++) {
                if (i > 0) divider();
                JSONObject email = messages.optJSONObject(i);
                LinearLayout line = row();
                line.setGravity(Gravity.TOP);
                line.setPadding(0, dp(16), 0, dp(16));
                String sender = email.optString("sender");
                TextView initial = label(sender.substring(0, sender.offsetByCodePoints(0, 1))
                        .toUpperCase(java.util.Locale.ROOT), 20, 650, 0xffecdeff);
                initial.setGravity(Gravity.CENTER);
                initial.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                GradientDrawable circle = new GradientDrawable();
                circle.setShape(GradientDrawable.OVAL);
                circle.setColor(0xff463f64);
                initial.setBackground(circle);
                line.addView(initial, new LinearLayout.LayoutParams(dp(52), dp(52)));
                LinearLayout details = new LinearLayout(getContext());
                details.setOrientation(VERTICAL);
                details.setPadding(dp(16), 0, 0, 0);
                LinearLayout from = row();
                TextView name = label(sender, 25, 650, 0xfff4f8ff);
                name.setSingleLine();
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                from.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
                if (email.has("time")) {
                    TextView time = label(email.optString("time"), 21, 550, 0xffd7ceff);
                    time.setPadding(dp(12), 0, 0, 0);
                    time.setMaxWidth(dp(205));
                    from.addView(time);
                }
                details.addView(from);
                TextView summary = label(email.optString("summary"), 24, 500, 0xffedf4ff);
                summary.setPadding(0, dp(5), 0, 0);
                summary.setLineSpacing(dp(3), 1);
                details.addView(summary);
                line.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
                addView(line);
            }
        }

        private void agenda(JSONArray events) {
            String lastDay = "";
            for (int i = 0; i < events.length(); i++) {
                JSONObject event = events.optJSONObject(i);
                String day = event.optString("day");
                if (!lastDay.equals(day)) {
                    TextView date = label(day, 22, 650, 0xffabd4ff);
                    date.setPadding(0, dp(16), 0, dp(6));
                    addView(date);
                    lastDay = day;
                }
                LinearLayout line = row();
                line.setPadding(0, dp(8), 0, dp(8));
                line.addView(label(event.optString("time"), 22, 600, 0xffd8e7f9),
                        new LinearLayout.LayoutParams(dp(202), -2));
                View bar = new View(getContext());
                GradientDrawable stripe = new GradientDrawable();
                stripe.setColor(0xff89bdff);
                stripe.setCornerRadius(dp(3));
                bar.setBackground(stripe);
                line.addView(bar, new LinearLayout.LayoutParams(dp(4), -1));
                LinearLayout details = new LinearLayout(getContext());
                details.setOrientation(VERTICAL);
                details.setPadding(dp(18), dp(4), 0, dp(4));
                details.addView(label(event.optString("text"), 25, 600, 0xfff4f8ff));
                if (event.has("location")) details.addView(label(event.optString("location"), 21, 500, 0xffd0deed));
                line.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
                addView(line);
            }
        }

        private void checklist(JSONObject card, String id) {
            JSONArray items = card.optJSONArray("items");
            boolean tasks = "todos".equals(card.optString("type"));
            TextView progress = label("", 22, 600, 0xff96e2d2);
            if (tasks) {
                progress.setPadding(0, dp(4), 0, dp(8));
                addView(progress);
            }
            for (int i = 0; i < items.length(); i++) {
                if (i != 0) divider();
                JSONObject item = items.optJSONObject(i);
                int index = i;
                LinearLayout line = row();
                line.setPadding(0, dp(15), 0, dp(15));
                line.setMinimumHeight(dp(84));
                android.widget.CheckBox check = new android.widget.CheckBox(getContext());
                check.setButtonTintList(ColorStateList.valueOf(tasks ? 0xff96e2d2 : 0xffffcf93));
                check.setFocusable(false);
                check.setClickable(false);
                check.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                check.setScaleX(1.3f);
                check.setScaleY(1.3f);
                line.addView(check, new LinearLayout.LayoutParams(dp(54), -2));
                LinearLayout details = new LinearLayout(getContext());
                details.setOrientation(VERTICAL);
                TextView name = label(item.optString("text"), 26, 550, 0xfff4f8ff);
                details.addView(name);
                TextView due = label("", 22, 600, 0xffffcf93);
                if (item.has("due")) details.addView(due);
                line.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
                line.setBackground(new RippleDrawable(ColorStateList.valueOf(0x3088bbff), null, null));
                Runnable render = () -> {
                    boolean done = item.optBoolean("done");
                    check.setChecked(done);
                    name.setPaintFlags(done ? name.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG
                            : name.getPaintFlags() & ~Paint.STRIKE_THRU_TEXT_FLAG);
                    name.setTextColor(done ? 0xffa3b7ca : 0xfff4f8ff);
                    String value = item.optString("due");
                    if (!value.isEmpty()) due.setText(tasks ? value : ReminderTime.label(value, java.time.ZonedDateTime.now()));
                    line.setContentDescription((done ? "Completed, " : "Incomplete, ") + name.getText()
                            + " " + due.getText());
                    int complete = 0;
                    for (int j = 0; j < items.length(); j++) if (items.optJSONObject(j).optBoolean("done")) complete++;
                    progress.setText(complete + " of " + items.length() + " done");
                };
                render.run();
                if (!tasks && item.has("due")) reminderUpdates.add(render);
                line.setOnClickListener(v -> {
                    cards.toggle(id, index, item);
                    refresh();
                });
                addView(line);
            }
        }

        private void weather(JSONObject card) {
            LinearLayout now = row();
            LinearLayout info = new LinearLayout(getContext());
            info.setOrientation(VERTICAL);
            TextView temp = label(card.optString("temperature"), 55, 600, 0xfff4f8ff);
            temp.setSingleLine();
            temp.setAutoSizeTextTypeUniformWithConfiguration(26, 55, 2, android.util.TypedValue.COMPLEX_UNIT_SP);
            info.addView(temp, new LinearLayout.LayoutParams(-1, dp(98)));
            info.addView(label(card.optString("condition"), 25, 550, 0xffe9f2ff));
            now.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
            now.addView(graphic, new LinearLayout.LayoutParams(dp(218), dp(164)));
            addView(now);
            JSONArray days = card.optJSONArray("forecast");
            if (days == null) return;
            divider();
            LinearLayout forecast = row();
            forecast.setPadding(0, dp(16), 0, 0);
            for (int i = 0; i < days.length(); i++) {
                JSONObject day = days.optJSONObject(i);
                LinearLayout column = new LinearLayout(getContext());
                column.setOrientation(VERTICAL);
                column.setGravity(Gravity.CENTER_HORIZONTAL);
                column.addView(label(day.optString("day"), 20, 550, 0xffc2deff));
                column.addView(label(day.optString("temperature"), 23, 650, 0xfff4f8ff));
                forecast.addView(column, new LinearLayout.LayoutParams(0, -2, 1));
            }
            addView(forecast);
        }

        private TextView label(String value, int size, int weight, int color) {
            TextView text = new TextView(getContext());
            text.setText(value);
            text.setTextSize(size);
            text.setTextColor(color);
            text.setTypeface(Typeface.create(font, weight, false));
            return text;
        }

        void updateActive() {
            boolean play = active && getLocalVisibleRect(visibleArea);
            if (playing == play) return;
            if (!play) { stop(); return; }
            playing = true;
            graphic.setActive(true);
            if (imageId == null || images.isShutdown()) return;
            final int ticket = ++request;
            final String fileId = imageId;
            images.execute(() -> {
                Drawable image = cards.loadImage(fileId);
                DashboardFeed.this.post(() -> {
                    if (ticket != request || getParent() != stack || !playing) return;
                    if (image == null) {
                        imageId = null;
                        picture.setVisibility(GONE);
                        addView(label("Image unavailable", 22, 500, 0xffd0deed));
                        return;
                    }
                    picture.setImageDrawable(image);
                    if (ValueAnimator.areAnimatorsEnabled() && image instanceof AnimatedImageDrawable)
                        ((AnimatedImageDrawable)image).start();
                });
            });
        }

        void stop() {
            playing = false;
            request++;
            graphic.setActive(false);
            if (picture != null && picture.getDrawable() instanceof AnimatedImageDrawable)
                ((AnimatedImageDrawable)picture.getDrawable()).stop();
            if (picture != null) picture.setImageDrawable(null);
        }
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
}
