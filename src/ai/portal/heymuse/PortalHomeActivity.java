package ai.portal.heymuse;

import android.app.Activity;
import android.content.Context;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.text.TextUtils;
import android.widget.FrameLayout;
import android.transition.ChangeBounds;
import android.transition.TransitionManager;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.TextClock;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class PortalHomeActivity extends Activity {
    private static final int BACKGROUND = 0xff161b22;
    private static final int SURFACE = 0xff232c38;
    private static final int BORDER = 0xff344456;
    private static final int TEXT = 0xfff2f4f7;
    private static final int MUTED = 0xffbac6d4;
    private static final int ACTIVE = 0xff9de5bb;
    private static final String SDK_TOKEN_PAGE = "https://gadgets.muse.ai/settings/sdk-tokens";
    private static final int IDLE_TIMEOUT_MS = 30_000;
    private static final String DIM_STANDBY = "dim_standby";
    static final String SHOW_CARD_HOME = "show_card_home";
    static final String SHOW_APPS = "show_apps";

    static final String EDIT_APPS = "edit_apps";

    private boolean visible;
    private final Handler handler = new Handler();
    private final Runnable update = this::updateListeningStatus;
    private final Runnable dimDisplay = () -> setDimmed(true);
    private final Map<ComponentName, String> displayed = new LinkedHashMap<>();
    private Typeface font;
    private GridLayout grid;
    private int tileWidth;
    private int iconSize;
    private ScrollView scroll;
    private LinearLayout header;
    private LinearLayout editBar;
    private LinearLayout editorPanel;
    private LauncherApps apps;
    private boolean editing;
    private float swipeX;
    private float swipeY;
    private boolean canSwipe;
    private boolean handlingSwipe;
    private ComponentName draggedApp;
    private List<ComponentName> dragOrder;
    private final Map<ComponentName, View> tiles = new LinkedHashMap<>();
    private boolean dropAccepted;
    private int columns;
    private LinearLayout pairingCard;
    private TextView pairingStatus;
    private String lastPairingStatus;
    private Button homeTab;
    private Button appsTab;
    private Button callStatus;
    private MuseDashboard homeScene;
    private boolean homeSelected;
    private boolean dimmed;
    private boolean wakingByTouch;

    static boolean dimStandbyEnabled(Context context) {
        return context.getSharedPreferences("muse_helper", MODE_PRIVATE)
                .getBoolean(DIM_STANDBY, false);
    }

    static void setDimStandby(Context context, boolean enabled) {
        context.getSharedPreferences("muse_helper", MODE_PRIVATE).edit()
                .putBoolean(DIM_STANDBY, enabled).apply();
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BACKGROUND);
        getWindow().setNavigationBarColor(BACKGROUND);
        font = Typeface.createFromAsset(getAssets(), "Inter.ttf");
        apps = new LauncherApps(this);
        FrameLayout root = new FrameLayout(this);
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff202b3b, BACKGROUND, 0xff121820}));

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        page.setPadding(dp(34), 0, dp(34), dp(30));
        scroll.addView(page);

        header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout.LayoutParams top = new FrameLayout.LayoutParams(-1, -2);
        top.setMargins(dp(34), dp(64), dp(34), 0);
        root.addView(header, top);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(tabs, new LinearLayout.LayoutParams(0, -2, 1f));
        homeTab = tab("Home", () -> selectHome(true));
        appsTab = tab("Apps", () -> selectHome(false));
        tabs.addView(homeTab);
        LinearLayout.LayoutParams appsBounds = new LinearLayout.LayoutParams(-2, -2);
        appsBounds.leftMargin = dp(16);
        tabs.addView(appsTab, appsBounds);

        callStatus = editorButton("Live call", this::resumeMuseCall);
        callStatus.setVisibility(View.GONE);
        callStatus.setBackground(shape(CardColors.SURFACE, CardColors.BORDER, 28));
        header.addView(callStatus);
        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("h:mm a");
        clock.setFormat24Hour("HH:mm");
        clock.setTextSize(23);
        clock.setTypeface(Typeface.create(font, 600, false));
        clock.setTextColor(TEXT);
        clock.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        clock.setSingleLine();
        clock.setAutoSizeTextTypeUniformWithConfiguration(16, 23, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        header.addView(clock, new LinearLayout.LayoutParams(dp(146), dp(60)));

        pairingCard = createPairingCard();
        homeScene = new MuseDashboard(this, font, pairingCard, this::startMuseCall);
        root.addView(homeScene, new FrameLayout.LayoutParams(-1, -1));

        editBar = new LinearLayout(this);
        editBar.setGravity(Gravity.CENTER_VERTICAL);
        editBar.setVisibility(View.GONE);
        TextView editTitle = text("Edit apps", 20, 700, TEXT);
        editBar.addView(editTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        editBar.addView(editorButton("Hidden apps", this::showHiddenApps));
        editBar.addView(editorButton("Done", () -> setEditing(false)));
        LinearLayout.LayoutParams editorBounds = new LinearLayout.LayoutParams(-1, -2);
        editorBounds.topMargin = dp(18);
        page.addView(editBar, editorBounds);

        editorPanel = new LinearLayout(this);
        editorPanel.setOrientation(LinearLayout.VERTICAL);
        editorPanel.setPadding(dp(28), dp(24), dp(28), dp(24));
        editorPanel.setBackground(shape(SURFACE, BORDER, 24));
        editorPanel.setVisibility(View.GONE);
        LinearLayout.LayoutParams panelBounds = new LinearLayout.LayoutParams(-1, -2);
        panelBounds.topMargin = dp(22);
        page.addView(editorPanel, panelBounds);

        grid = new GridLayout(this);
        int contentWidth = getResources().getDisplayMetrics().widthPixels - dp(68);
        columns = Math.max(2, Math.min(5, contentWidth / dp(202)));
        tileWidth = (contentWidth - dp(12) * columns) / columns;
        iconSize = Math.min(dp(138), tileWidth - dp(24));
        grid.setColumnCount(columns);
        grid.setOnDragListener((view, event) -> onGridDrag(event));
        LinearLayout.LayoutParams appsGrid = new LinearLayout.LayoutParams(-1, -2);
        appsGrid.topMargin = dp(29);
        page.addView(grid, appsGrid);

        setContentView(root);
        selectHome(isCallHome(getIntent()) || getIntent().getBooleanExtra(SHOW_CARD_HOME, false)
                || (state != null && state.getBoolean("home_tab")));
        setEditing(getIntent().getBooleanExtra(EDIT_APPS, false)
                || (state != null && state.getBoolean(EDIT_APPS)));
    }

    private void openSettings() {
        startActivity(new Intent(this, MainActivity.class).putExtra(MainActivity.FROM_LAUNCHER, true));
    }

    private void resumeMuseCall() {
        if (MuseButtons.connected != null) MuseButtons.connected.resumeCall();
    }

    private void startMuseCall() {
        if (MuseButtons.connected != null && MuseButtons.connected.currentCallLabel() != null) {
            MuseButtons.connected.resumeCall();
            return;
        }
        WakeService listener = WakeService.running;
        if (WakeService.enabled(this) && listener != null) {
            listener.openCall();
        } else if (MuseButtons.connected != null) {
            MuseButtons.connected.openCall(returnToHome -> {
                if (returnToHome && MuseButtons.connected != null) {
                    MuseButtons.connected.returnToDashboard();
                }
            });
        } else {
            openSettings();
        }
    }

    private Button editorButton(String label, Runnable select) {
        Button view = tab(label, select);
        view.setMinWidth(0);
        view.setMinimumWidth(0);
        view.setMinHeight(dp(56));
        view.setTextSize(16);
        view.setPadding(dp(16), 0, dp(16), 0);
        view.setTextColor(TEXT);
        view.setBackground(buttonBackground(28));
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-2, -2);
        layout.leftMargin = dp(10);
        view.setLayoutParams(layout);
        return view;
    }

    private Button tab(String label, Runnable select) {
        Button view = new Button(this);
        view.setAllCaps(false);
        view.setText(label);
        view.setTextSize(26);
        view.setTypeface(Typeface.create(font, 600, false));
        view.setMinWidth(dp(136));
        view.setMinHeight(dp(66));
        view.setPadding(dp(28), 0, dp(28), 0);
        view.setStateListAnimator(null);
        view.setOnClickListener(tab -> select.run());
        return view;
    }

    private LinearLayout createPairingCard() {
        LinearLayout card = homeCard("Muse display");
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(row);

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        row.addView(details, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView title = text("Pair for visual updates", 24, 700, TEXT);
        title.setAccessibilityHeading(true);
        details.addView(title);
        TextView instructions = text("Scan the QR code with your phone to get your SDK token.", 17, 400, MUTED);
        instructions.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams description = new LinearLayout.LayoutParams(-1, -2);
        description.topMargin = dp(6);
        details.addView(instructions, description);
        pairingStatus = text("", 16, 600, ACTIVE);
        pairingStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        pairingStatus.setVisibility(View.GONE);
        details.addView(pairingStatus);

        int size = dp(getResources().getConfiguration().screenWidthDp >= 600 ? 144 : 112);
        ImageView qr = new ImageView(this);
        Bitmap qrBitmap = setupQr(size);
        if (qrBitmap == null) {
            instructions.setText("Get your SDK token at gadgets.muse.ai, then open pairing setup.");
        } else {
            qr.setImageBitmap(qrBitmap);
            qr.setScaleType(ImageView.ScaleType.CENTER);
            qr.setContentDescription("QR code for the Muse SDK token page");
            LinearLayout.LayoutParams qrBounds = new LinearLayout.LayoutParams(size, size);
            qrBounds.setMarginStart(dp(16));
            row.addView(qr, qrBounds);
        }

        Button setup = new Button(this);
        setup.setText("Open pairing setup");
        setup.setAllCaps(false);
        setup.setTextSize(17);
        setup.setTypeface(Typeface.create(font, 600, false));
        setup.setTextColor(TEXT);
        setup.setMinHeight(dp(52));
        setup.setBackground(buttonBackground(26));
        setup.setOnClickListener(view -> startActivity(new Intent(this, MainActivity.class)
                .putExtra(MainActivity.OPEN_PAIRING, true)));
        LinearLayout.LayoutParams setupBounds = new LinearLayout.LayoutParams(-1, -2);
        setupBounds.topMargin = dp(16);
        card.addView(setup, setupBounds);
        return card;
    }

    private Bitmap setupQr(int size) {
        // The QR contains only the public token-page URL.
        BitMatrix code;
        try {
            code = new QRCodeWriter().encode(SDK_TOKEN_PAGE, BarcodeFormat.QR_CODE, size, size);
        } catch (WriterException failure) {
            return null;
        }
        int[] pixels = new int[size * size];
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                pixels[y * size + x] = code.get(x, y) ? Color.BLACK : Color.WHITE;
            }
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888);
    }

    private LinearLayout homeCard(String label) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(shape(CardColors.SURFACE, Color.TRANSPARENT, 30));
        card.setPadding(dp(36), dp(28), dp(36), dp(34));
        TextView source = text(label, 16, 700, 0xffbad5f0);
        LinearLayout.LayoutParams sourceBounds = new LinearLayout.LayoutParams(-1, -2);
        sourceBounds.bottomMargin = dp(10);
        card.addView(source, sourceBounds);
        return card;
    }

    private void selectHome(boolean selected) {
        if (selected && homeSelected) homeScene.top();
        homeSelected = selected;
        scroll.setVisibility(selected ? View.GONE : View.VISIBLE);
        scroll.setPadding(0, editing ? dp(64) : dp(130), 0, 0);
        styleTab(homeTab, selected);
        styleTab(appsTab, !selected);
        homeScene.setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
        grid.setVisibility(selected || editorPanel.getVisibility() == View.VISIBLE
                ? View.GONE : View.VISIBLE);
        editBar.setVisibility(!selected && editing ? View.VISIBLE : View.GONE);
        updateJollyAnimation();
    }

    private void styleTab(Button view, boolean selected) {
        view.setSelected(selected);
        view.setTextColor(selected ? 0xff101d2b : TEXT);
        view.setBackground(selected ? shape(0xffbad5f0, 0xffbad5f0, 34) : null);
    }

    private void updateJollyAnimation() {
        homeScene.setActive(visible && homeSelected);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("home_tab", homeSelected);
        state.putBoolean(EDIT_APPS, editing);
        super.onSaveInstanceState(state);
    }

    private boolean isCallHome(Intent intent) {
        return intent.hasCategory(Intent.CATEGORY_HOME) && MuseButtons.connected != null
                && MuseButtons.connected.currentCallLabel() != null;
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent.getBooleanExtra(SHOW_APPS, false)) {
            setEditing(false);
            selectHome(false);
        }
        if (intent.getBooleanExtra(EDIT_APPS, false)) setEditing(true);
        if (isCallHome(intent) || intent.getBooleanExtra(SHOW_CARD_HOME, false)) {
            setEditing(false);
            selectHome(true);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        apps.refreshInstalled();
        refreshApps();
        WakeService.startIfEnabled(this);
        PortalGadget.startIfPaired(this);
        lastPairingStatus = null;
        updateListeningStatus();
        updateJollyAnimation();
        scheduleStandby();
    }

    @Override protected void onPause() {
        visible = false;
        updateJollyAnimation();
        wakingByTouch = false;
        handler.removeCallbacks(update);
        handler.removeCallbacks(dimDisplay);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setDimmed(false);
        super.onPause();
    }

    @Override protected void onDestroy() {
        homeScene.close();
        super.onDestroy();
    }

    @Override public void onUserInteraction() {
        super.onUserInteraction();
        setDimmed(false);
        scheduleStandby();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            wakingByTouch = dimmed;
            if (wakingByTouch) onUserInteraction();
        }
        if (wakingByTouch) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) wakingByTouch = false;
            return true;
        }
        if (action == MotionEvent.ACTION_DOWN) {
            swipeX = event.getX();
            swipeY = event.getY();
            canSwipe = !editing;
            handlingSwipe = false;
        } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
            canSwipe = false;
        }
        if (canSwipe && !handlingSwipe && action == MotionEvent.ACTION_MOVE) {
            float horizontal = event.getX() - swipeX;
            float vertical = event.getY() - swipeY;
            if (Math.abs(horizontal) >= dp(64) && Math.abs(horizontal) > Math.abs(vertical) * 1.5f) {
                canSwipe = false;
                boolean toHome = horizontal > 0;
                if (toHome != homeSelected) {
                    MotionEvent cancel = MotionEvent.obtain(event);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                    handlingSwipe = true;
                    selectHome(toHome);
                }
            }
        }
        if (handlingSwipe) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) handlingSwipe = false;
            return true;
        }
        return super.dispatchTouchEvent(event) || action == MotionEvent.ACTION_DOWN;
    }

    @Override public void onBackPressed() {
        if (editorPanel.getVisibility() == View.VISIBLE) {
            closeEditorPanel();
        } else if (editing) {
            setEditing(false);
        } else if (homeSelected) {
            selectHome(false);
        } else {
            super.onBackPressed();
        }
    }

    private void scheduleStandby() {
        handler.removeCallbacks(dimDisplay);
        if (visible && dimStandbyEnabled(this)) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            handler.postDelayed(dimDisplay, IDLE_TIMEOUT_MS);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private void setDimmed(boolean value) {
        if (dimmed == value) return;
        dimmed = value;
        WindowManager.LayoutParams window = getWindow().getAttributes();
        window.screenBrightness = value ? 0.04f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(window);
    }

    private void updateListeningStatus() {
        WakeService listener = WakeService.running;
        boolean listening = listener != null && listener.isListening();
        boolean enabled = WakeService.enabled(this);
        String status = listening ? "Listening" : enabled ? "Paused" : "Off";
        String label = MuseButtons.connected == null ? null : MuseButtons.connected.currentCallLabel();
        callStatus.setVisibility(label == null ? View.GONE : View.VISIBLE);
        if (label != null && !TextUtils.equals(label, callStatus.getText())) callStatus.setText(label);
        callStatus.setContentDescription(label == null ? null : label + ". Return to Muse");
        homeScene.callState(label == null ? null : this::resumeMuseCall);
        homeScene.listening(listening, status);
        homeScene.refresh();
        refreshPairingCard();
        handler.postDelayed(update, 700);
    }

    private void refreshPairingCard() {
        String status = PortalGadget.statusText();
        if (TextUtils.equals(lastPairingStatus, status)) return;
        lastPairingStatus = status;
        boolean paired = PortalGadget.isPaired(this);
        pairingCard.setVisibility(paired ? View.GONE : View.VISIBLE);
        pairingStatus.setText(status);
        pairingStatus.setVisibility(!paired && !"Not connected".equals(status)
                && !"Disconnected".equals(status) ? View.VISIBLE : View.GONE);
    }

    private void refreshApps() {
        Map<ComponentName, String> next = apps.filtered(false);
        if (displayed.equals(next) && new ArrayList<>(displayed.keySet()).equals(
                new ArrayList<>(next.keySet()))) return;
        displayed.clear();
        displayed.putAll(next);
        grid.removeAllViews();
        tiles.clear();
        displayed.forEach(this::addTile);
    }

    private void setEditing(boolean value) {
        editing = value;
        header.setVisibility(value ? View.GONE : View.VISIBLE);
        scroll.setPadding(0, value ? dp(64) : dp(130), 0, 0);
        if (value) selectHome(false);
        else closeEditorPanel();
        editBar.setVisibility(value && !homeSelected ? View.VISIBLE : View.GONE);
    }

    private void showHiddenApps() {
        Map<ComponentName, String> hidden = apps.filtered(true);
        Map<String, Runnable> options = new LinkedHashMap<>();
        hidden.forEach((component, label) -> options.put(label, () -> {
            Map<String, Runnable> restore = new LinkedHashMap<>();
            restore.put("Show in Apps", () -> {
                apps.setHidden(component, false);
                refreshApps();
                closeEditorPanel();
            });
            showEditorPanel(label, "", restore);
        }));
        showEditorPanel("Hidden apps", hidden.isEmpty() ? "No apps are hidden." : "", options);
    }

    private void editApp(ComponentName component, String label) {
        List<ComponentName> order = new ArrayList<>(displayed.keySet());
        int position = order.indexOf(component);
        Map<String, Runnable> options = new LinkedHashMap<>();
        if (position > 0) options.put("Move earlier", () -> moveApp(component, order.get(position - 1)));
        if (position + 1 < order.size()) {
            options.put("Move later", () -> moveApp(component, order.get(position + 1)));
        }
        options.put("Hide from Apps", () -> {
            apps.setHidden(component, true);
            refreshApps();
        });
        if (apps.canUninstall(component)) options.put("Uninstall…", () -> uninstall(component, label));
        Map<String, Runnable> actions = new LinkedHashMap<>();
        options.forEach((name, action) -> actions.put(name, () -> {
            action.run();
            closeEditorPanel();
        }));
        showEditorPanel(label, "", actions);
    }

    private void showEditorPanel(String title, String description, Map<String, Runnable> actions) {
        editorPanel.removeAllViews();
        TextView heading = text(title, 28, 700, TEXT);
        heading.setAccessibilityHeading(true);
        editorPanel.addView(heading);
        if (!description.isEmpty()) editorPanel.addView(text(description, 18, 400, MUTED));
        actions.forEach(this::addPanelButton);
        addPanelButton("Cancel", this::closeEditorPanel);
        grid.setVisibility(View.GONE);
        editorPanel.setVisibility(View.VISIBLE);
        scroll.smoothScrollTo(0, 0);
    }

    private void addPanelButton(String label, Runnable action) {
        Button button = editorButton(label, action);
        LinearLayout.LayoutParams bounds = new LinearLayout.LayoutParams(-1, -2);
        bounds.topMargin = dp(14);
        editorPanel.addView(button, bounds);
    }

    private void closeEditorPanel() {
        editorPanel.setVisibility(View.GONE);
        grid.setVisibility(homeSelected ? View.GONE : View.VISIBLE);
    }

    private void moveApp(ComponentName from, ComponentName to) {
        apps.move(from, to);
        refreshApps();
    }

    private void uninstall(ComponentName app, String label) {
        try {
            startActivity(new Intent(Intent.ACTION_UNINSTALL_PACKAGE,
                    Uri.fromParts("package", app.getPackageName(), null)));
        } catch (ActivityNotFoundException | SecurityException error) {
            Toast.makeText(this, "Portal could not open uninstall for " + label, Toast.LENGTH_SHORT).show();
        }
    }

    private void addTile(ComponentName component, String label) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(dp(10), dp(12), dp(10), dp(12));
        tile.setBackground(new RippleDrawable(ColorStateList.valueOf(0x2689b9f0), null,
                shape(0xfff2f4f7, 0xfff2f4f7, 22)));
        tile.setFocusable(true);
        tile.setContentDescription(label);
        tile.setOnClickListener(view -> {
            if (editing) editApp(component, label);
            else launch(component, label);
        });
        tile.setOnLongClickListener(view -> {
            if (!editing) setEditing(true);
            else startAppDrag(view, component, label);
            return true;
        });
        int position = tiles.size();
        GridLayout.LayoutParams bounds = new GridLayout.LayoutParams(
                GridLayout.spec(position / columns), GridLayout.spec(position % columns));
        bounds.width = tileWidth;
        bounds.height = iconSize + dp(68);
        bounds.setMargins(0, 0, dp(12), dp(12));
        grid.addView(tile, bounds);
        tiles.put(component, tile);

        ImageView icon = new ImageView(this);
        Drawable artwork = apps.icon(component);
        icon.setImageDrawable(artwork);
        icon.setImportantForAccessibility(ImageView.IMPORTANT_FOR_ACCESSIBILITY_NO);
        icon.setBackground(shape(SURFACE, SURFACE, 25));
        icon.setClipToOutline(true);
        icon.setScaleType(artwork instanceof BitmapDrawable
                ? ImageView.ScaleType.CENTER_INSIDE : ImageView.ScaleType.FIT_CENTER);
        tile.addView(icon, new LinearLayout.LayoutParams(iconSize, iconSize));

        TextView name = text(label, 20, 600, TEXT);
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setImportantForAccessibility(TextView.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(-1, -2);
        textParams.topMargin = dp(9);
        tile.addView(name, textParams);
    }

    private void startAppDrag(View tile, ComponentName component, String label) {
        draggedApp = component;
        dragOrder = new ArrayList<>(displayed.keySet());
        dropAccepted = false;
        if (tile.startDragAndDrop(ClipData.newPlainText("App", label),
                new View.DragShadowBuilder(tile), component, 0)) {
            tile.setAlpha(0f);
        } else {
            draggedApp = null;
            dragOrder = null;
        }
    }

    private boolean onGridDrag(DragEvent event) {
        if (draggedApp == null || !draggedApp.equals(event.getLocalState())) return false;
        switch (event.getAction()) {
            case DragEvent.ACTION_DRAG_LOCATION:
                int width = tileWidth + dp(12);
                int height = iconSize + dp(80);
                int column = Math.max(0, Math.min(columns - 1, (int) (event.getX() / width)));
                int row = Math.max(0, (int) (event.getY() / height));
                int position = Math.min(dragOrder.size() - 1, row * columns + column);
                if (dragOrder.indexOf(draggedApp) != position) {
                    dragOrder.remove(draggedApp);
                    dragOrder.add(position, draggedApp);
                    applyPositions(dragOrder);
                }
                break;
            case DragEvent.ACTION_DROP:
                dropAccepted = true;
                break;
            case DragEvent.ACTION_DRAG_ENDED:
                List<ComponentName> previous = new ArrayList<>(displayed.keySet());
                int destination = dragOrder.indexOf(draggedApp);
                tiles.get(draggedApp).setAlpha(1f);
                if (dropAccepted && event.getResult() && destination != previous.indexOf(draggedApp)) {
                    apps.move(draggedApp, previous.get(destination));
                    refreshApps();
                } else {
                    applyPositions(previous);
                }
                draggedApp = null;
                dragOrder = null;
                dropAccepted = false;
                break;
            default:
                break;
        }
        return true;
    }

    private void applyPositions(List<ComponentName> order) {
        TransitionManager.beginDelayedTransition(grid, new ChangeBounds().setDuration(160));
        for (int position = 0; position < order.size(); position++) {
            View tile = tiles.get(order.get(position));
            GridLayout.LayoutParams bounds = (GridLayout.LayoutParams) tile.getLayoutParams();
            bounds.rowSpec = GridLayout.spec(position / columns);
            bounds.columnSpec = GridLayout.spec(position % columns);
            tile.setLayoutParams(bounds);
        }
    }

    private void launch(ComponentName component, String label) {
        if (component.getPackageName().equals(getPackageName())) {
            openSettings();
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
        } catch (ActivityNotFoundException | SecurityException error) {
            Toast.makeText(this, "Could not open " + label, Toast.LENGTH_SHORT).show();
        }
    }

    private TextView text(String value, int size, int weight, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(Typeface.create(font, weight, false));
        return view;
    }

    private Drawable buttonBackground(int radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x3289b9f0), shape(SURFACE, BORDER, radius), null);
    }

    private GradientDrawable shape(int fill, int stroke, int radius) {
        GradientDrawable result = new GradientDrawable();
        result.setColor(fill);
        result.setCornerRadius(dp(radius));
        result.setStroke(dp(1), stroke);
        return result;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
