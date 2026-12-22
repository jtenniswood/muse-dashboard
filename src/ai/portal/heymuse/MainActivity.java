package ai.portal.heymuse;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.Toast;

import java.util.EnumMap;

public final class MainActivity extends Activity {
    static final String OPEN_PAIRING = "open_pairing";
    static final String FROM_LAUNCHER = "from_launcher";
    private static final int BACKGROUND = 0xff141c27;
    private static final int SURFACE = 0xff253446;
    private static final int TEXT = 0xfff3f7ff;
    private static final int MUTED = 0xffbbcce0;
    private static final int BLUE = 0xffa8d5ff;
    private static final int BORDER = 0xff41536a;
    private static final int DANGER = 0xffffc7c4;
    private static final int CARD_INSET = 28;
    private static final int SECTION_GAP = 24;
    private static final int CONTROL_GAP = 16;
    private static final int CAMERA_PERMISSION = 2;
    private static final int SCAN_PAIRING_QR = 3;
    private static final int TRANSFER_PAIRING_TOKEN = 4;

    private enum Page {
        OVERVIEW("Launcher settings"), WAKE("Hey Muse"), HOME("Home screen"),
        DISPLAY("Muse display"), PAIRING("Bluetooth pairing"), CALL("Call setup");

        final String title;
        Page(String title) { this.title = title; }
    }

    private final EnumMap<Page, LinearLayout> pages = new EnumMap<>(Page.class);
    private Page currentPage = Page.OVERVIEW;
    private LinearLayout content;
    private ScrollView scroll;
    private TextView pageTitle;
    private Button back;
    private TextView wakeSummary;
    private TextView homeSummary;
    private TextView displaySummary;
    private TextView callSummary;
    private LinearLayout disconnectConfirmation;
    private final Handler handler = new Handler();
    private EditText callButton;
    private TextView status;
    private TextView gadgetStatus;
    private TextView pairingStatus;
    private Button retryPairing;
    private LinearLayout pairingGuide;
    private LinearLayout tokenOptions;
    private TextView statusTitle;
    private Button listeningButton;
    private Typeface typeface;
    private final Runnable watchStatus = this::watchStatus;

    @Override public void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        getWindow().setStatusBarColor(BACKGROUND);
        getWindow().setNavigationBarColor(BACKGROUND);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        typeface = Typeface.createFromAsset(getAssets(), "Inter.ttf");

        LinearLayout root = column();
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff223147, BACKGROUND, 0xff101720}));

        int screenWidth = getResources().getConfiguration().screenWidthDp;
        boolean backInGutter = screenWidth >= 520;
        int panelWidth = Math.min(704, screenWidth - (backInGutter ? 128 : 32));
        FrameLayout header = new FrameLayout(this);
        FrameLayout heading = new FrameLayout(this);
        header.addView(heading, new FrameLayout.LayoutParams(dp(panelWidth), -1, Gravity.CENTER));

        back = button("‹", false, this::onBackPressed);
        back.setTextSize(32);
        back.setPadding(0, 0, 0, 0);
        back.setMinimumHeight(0);
        if (backInGutter) {
            FrameLayout.LayoutParams backBounds = new FrameLayout.LayoutParams(dp(48), dp(48),
                    Gravity.START | Gravity.CENTER_VERTICAL);
            backBounds.setMarginStart(dp((screenWidth - panelWidth) / 2 - 60));
            header.addView(back, backBounds);
        } else {
            heading.addView(back, new FrameLayout.LayoutParams(dp(48), dp(48),
                    Gravity.START | Gravity.CENTER_VERTICAL));
        }

        pageTitle = text("", 32, 700, TEXT);
        pageTitle.setAccessibilityHeading(true);
        FrameLayout.LayoutParams titleBounds = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL);
        titleBounds.setMarginStart(dp(backInGutter ? CARD_INSET : 60));
        heading.addView(pageTitle, titleBounds);
        root.addView(header, new LinearLayout.LayoutParams(-1, dp(96)));

        scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, dp(12), 0, dp(36));
        FrameLayout body = new FrameLayout(this);
        content = column();
        content.setFocusableInTouchMode(true);
        body.addView(content, new FrameLayout.LayoutParams(dp(panelWidth), -2,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);

        pages.put(Page.OVERVIEW, createOverview());
        pages.put(Page.WAKE, createWakePage());
        pages.put(Page.HOME, createHomePage());
        pages.put(Page.DISPLAY, createDisplayPage());
        pages.put(Page.PAIRING, createPairingPage());
        pages.put(Page.CALL, createCallPage());
        Page initialPage = getIntent().getBooleanExtra(OPEN_PAIRING, false) ? Page.PAIRING : Page.OVERVIEW;
        // USB setup can navigate here. Listening still requires an explicit tap.
        if (getIntent().getBooleanExtra("open_wake", false)) initialPage = Page.WAKE;
        openPage(savedState == null ? initialPage : Page.valueOf(savedState.getString("page", initialPage.name())));
    }

    private LinearLayout createOverview() {
        LinearLayout overview = column();
        wakeSummary = overviewTile(overview, Page.WAKE, 0);
        homeSummary = overviewTile(overview, Page.HOME, CONTROL_GAP);
        displaySummary = overviewTile(overview, Page.DISPLAY, CONTROL_GAP);
        callSummary = overviewTile(overview, Page.CALL, CONTROL_GAP);
        return overview;
    }

    private TextView overviewTile(LinearLayout overview, Page page, int gap) {
        LinearLayout tile = card();
        tile.setPadding(dp(CARD_INSET), dp(8), dp(CARD_INSET), dp(8));
        TextView summary = row(tile, page.title, () -> openPage(page));
        add(overview, tile, gap);
        return summary;
    }

    private LinearLayout createWakePage() {
        LinearLayout page = column();
        LinearLayout listener = card();
        statusTitle = text("", 24, 700, TEXT);
        statusTitle.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        listener.addView(statusTitle);
        status = text("", 17, 400, MUTED);
        add(listener, status, 6);
        listeningButton = button("Start listening", true, this::toggleListening);
        add(listener, listeningButton, SECTION_GAP);
        page.addView(listener);
        return page;
    }

    private LinearLayout createHomePage() {
        LinearLayout page = column();
        LinearLayout standbyCard = card();
        Switch standby = new Switch(this);
        standby.setText("Dim standby");
        standby.setTextColor(TEXT);
        standby.setTextSize(20);
        standby.setIncludeFontPadding(false);
        standby.setTypeface(Typeface.create(typeface, 600, false));
        standby.setMinHeight(dp(56));
        standby.setChecked(PortalHomeActivity.dimStandbyEnabled(this));
        standby.setOnCheckedChangeListener((view, checked) -> {
            PortalHomeActivity.setDimStandby(this, checked);
            refreshStatus();
        });
        standbyCard.addView(standby);
        add(standbyCard, text("Dim the current launcher screen after 30 seconds. Tap once to brighten it. Hey Muse can still listen if enabled.", 16, 400, MUTED), 6);
        page.addView(standbyCard);
        LinearLayout apps = card();
        row(apps, "Manage app grid", () -> {
            startActivity(new Intent(this, PortalHomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(PortalHomeActivity.EDIT_APPS, true));
            finish();
        }).setText("Reorder, hide, or restore apps");
        add(page, apps, SECTION_GAP);
        return page;
    }

    private LinearLayout createCallPage() {
        LinearLayout page = column();
        LinearLayout controls = card();
        row(controls, "Test call", this::testCall).setText("Open a voice call in the Muse app");
        row(controls, "Accessibility settings", this::openAccessibility)
                .setText("Allow the launcher to press Muse’s call button");
        page.addView(controls);

        LinearLayout advanced = card();
        LinearLayout customButton = column();
        customButton.setVisibility(View.GONE);
        row(advanced, "Advanced setup", () -> {
            boolean open = customButton.getVisibility() == View.VISIBLE;
            customButton.setVisibility(open ? View.GONE : View.VISIBLE);
        }).setText("Override the Muse call button");
        TextView label = text("Muse call button label or ID", 16, 600, TEXT);
        callButton = input("Use the default", false);
        callButton.setId(View.generateViewId());
        label.setLabelFor(callButton.getId());
        customButton.addView(label);
        callButton.setText(getSharedPreferences("muse_helper", MODE_PRIVATE).getString("call_button", ""));
        callButton.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_DONE) return false;
            saveButton();
            hideKeyboard(callButton);
            return true;
        });
        add(customButton, callButton, 8);
        add(customButton, button("Save call button", false, () -> {
            saveButton();
            hideKeyboard(callButton);
            Toast.makeText(this, "Call button saved", Toast.LENGTH_SHORT).show();
        }), 12);
        add(advanced, customButton, CONTROL_GAP);
        add(page, advanced, SECTION_GAP);
        return page;
    }

    private LinearLayout createDisplayPage() {
        LinearLayout page = column();
        LinearLayout connection = card();
        gadgetStatus = row(connection, "Bluetooth pairing", () -> openPage(Page.PAIRING));
        gadgetStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(connection);

        LinearLayout cards = card();
        sectionTitle(cards, "Home card");
        row(cards, "View dashboard", this::viewDashboard).setText("Open your Muse cards on Home");
        row(cards, "Clear all Home cards", () -> {
            if (new HomeCards(this).clear()) Toast.makeText(this, "Home cards cleared", Toast.LENGTH_SHORT).show();
        }).setText("Remove every topic from Home");
        add(page, cards, SECTION_GAP);

        LinearLayout device = card();
        row(device, "Disconnect Muse display", () -> disconnectConfirmation.setVisibility(View.VISIBLE))
                .setText("Remove this Portal’s pairing and clear its Home card");
        disconnectConfirmation = column();
        disconnectConfirmation.setVisibility(View.GONE);
        add(disconnectConfirmation, text("Disconnect Portal Home?", 19, 700, DANGER), 8);
        Button disconnect = button("Disconnect", false, () -> {
            PortalGadget.disconnect(this);
            disconnectConfirmation.setVisibility(View.GONE);
        });
        addActions(disconnectConfirmation, disconnect,
                button("Cancel", false, () -> disconnectConfirmation.setVisibility(View.GONE)));
        device.addView(disconnectConfirmation);
        add(page, device, SECTION_GAP);
        return page;
    }

    private LinearLayout createPairingPage() {
        LinearLayout page = column();
        LinearLayout pairing = card();
        pairingStatus = text("", 21, 600, BLUE);
        pairingStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        pairing.addView(pairingStatus);
        pairingGuide = column();
        add(pairing, pairingGuide, 12);
        add(pairingGuide, text("On your phone, open Muse → Settings → Devices. Allow community devices in Developer mode, then tap Add Device. Pairing as a speaker alone won’t connect Muse.", 17, 400, TEXT), 0);
        add(pairingGuide, text("If approval prompts are missing, open Bluetooth below and leave it open while you retry in Muse. The Portal will be visible to nearby devices. Only approve your phone and check any codes match.", 17, 400, MUTED), SECTION_GAP);
        add(pairingGuide, button("Open Portal Bluetooth", true, this::openPortalBluetooth), CONTROL_GAP);
        add(pairingGuide, button("Close pairing window", false, () -> PortalGadget.cancel(this)), CONTROL_GAP);

        tokenOptions = column();
        add(pairing, tokenOptions, 12);
        add(tokenOptions, text("Connect as Portal Home so Muse can send cards and animations to the Home tab.", 17, 400, MUTED), 0);
        retryPairing = button("Retry Bluetooth pairing", true, () -> {
            if (!PortalGadget.retryPairing(this)) refreshRetryPairing();
        });
        add(tokenOptions, retryPairing, CONTROL_GAP);

        add(tokenOptions, button("Paste over Wi-Fi", true, () -> startActivityForResult(
                new Intent(this, NetworkPairingActivity.class), TRANSFER_PAIRING_TOKEN)), SECTION_GAP);
        add(tokenOptions, button("Use Mac transfer helper", false, () -> startActivityForResult(
                new Intent(this, NetworkPairingActivity.class)
                        .putExtra(NetworkPairingActivity.USE_MAC_HELPER, true),
                TRANSFER_PAIRING_TOKEN)), CONTROL_GAP);
        add(tokenOptions, button("Scan setup QR", false, this::scanPairingQr), CONTROL_GAP);
        add(tokenOptions, text("Or enter the SDK token manually", 17, 600, MUTED), SECTION_GAP);
        EditText token = input("Muse Gadget SDK token", true);
        add(tokenOptions, token, CONTROL_GAP);
        add(tokenOptions, button("Start Bluetooth pairing", false, () -> {
            if (startPairing(token.getText().toString())) {
                token.setText("");
                hideKeyboard(token);
            }
        }), CONTROL_GAP);
        page.addView(pairing);
        return page;
    }

    private void openPortalBluetooth() {
        try {
            // The generic Android connected-device dashboard crashes on the Portal Mini.
            startActivity(new Intent("android.settings.fb.BLUETOOTH_SETTINGS").setPackage("com.android.settings"));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            Toast.makeText(this, "Open Bluetooth in Portal Settings, then retry from the Muse app.", Toast.LENGTH_LONG).show();
        }
    }

    private void scanPairingQr() {
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startActivityForResult(new Intent(this, PairingQrActivity.class), SCAN_PAIRING_QR);
        } else {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA_PERMISSION);
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if ((requestCode == SCAN_PAIRING_QR || requestCode == TRANSFER_PAIRING_TOKEN)
                && resultCode == RESULT_OK && data != null) {
            String token = data.getStringExtra(PairingQrActivity.TOKEN);
            if (token != null) startPairing(token);
        }
    }

    private boolean startPairing(String token) {
        if (PortalGadget.pair(this, token)) {
            refreshRetryPairing();
            return true;
        }
        Toast.makeText(this, "Use a valid SDK token. Disconnect an existing pairing before pairing again.",
                Toast.LENGTH_LONG).show();
        return false;
    }

    private void viewDashboard() {
        startActivity(new Intent(this, PortalHomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(PortalHomeActivity.SHOW_CARD_HOME, true));
    }

    private void openPage(Page page) {
        View focused = getCurrentFocus();
        if (focused instanceof EditText) hideKeyboard(focused);
        disconnectConfirmation.setVisibility(View.GONE);
        currentPage = page;
        pageTitle.setText(page.title);
        switch (page) {
            case OVERVIEW: back.setContentDescription("Back to launcher"); break;
            case PAIRING: back.setContentDescription("Back to Muse display"); break;
            default: back.setContentDescription("Back to launcher settings"); break;
        }
        content.removeAllViews();
        content.addView(pages.get(page));
        content.requestFocus();
        scroll.scrollTo(0, 0);
        refreshStatus();
    }

    @Override public void onBackPressed() {
        if (currentPage == Page.OVERVIEW) finish();
        else openPage(currentPage == Page.PAIRING ? Page.DISPLAY : Page.OVERVIEW);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("page", currentPage.name());
        super.onSaveInstanceState(state);
    }

    private void hideKeyboard(View field) {
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(field.getWindowToken(), 0);
        field.clearFocus();
    }

    private EditText input(String hint, boolean password) {
        EditText field = new EditText(this);
        field.setHint(hint);
        field.setSingleLine();
        field.setTextSize(18);
        field.setIncludeFontPadding(false);
        field.setTextColor(TEXT);
        field.setHintTextColor(MUTED);
        field.setMinHeight(dp(64));
        field.setPadding(dp(16), 0, dp(16), 0);
        field.setBackground(surface(BACKGROUND, BORDER, 14));
        field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        if (password) {
            field.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
            field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            field.setSaveEnabled(false);
        }
        field.setTypeface(typeface);
        return field;
    }

    private void sectionTitle(LinearLayout parent, String label) {
        TextView heading = text(label, 22, 700, TEXT);
        heading.setAccessibilityHeading(true);
        parent.addView(heading);
    }

    private TextView row(LinearLayout parent, String label, Runnable action) {
        View previous = parent.getChildAt(parent.getChildCount() - 1);
        if (previous instanceof LinearLayout) {
            View divider = new View(this);
            divider.setBackgroundColor(BORDER);
            parent.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
        }
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(18), 0, dp(18));
        row.setMinimumHeight(dp(88));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x30ffffff), null,
                surface(TEXT, TEXT, 14)));
        row.setFocusable(true);
        row.setScreenReaderFocusable(true);
        row.setOnClickListener(view -> action.run());
        LinearLayout details = column();
        details.addView(text(label, 20, 600, TEXT));
        TextView summary = text("", 16, 400, MUTED);
        add(details, summary, 8);
        row.addView(details, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView arrow = text("›", 28, 500, BLUE);
        arrow.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams arrowBounds = new LinearLayout.LayoutParams(dp(24), -2);
        arrowBounds.setMarginStart(dp(CONTROL_GAP));
        row.addView(arrow, arrowBounds);
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return summary;
    }

    private void toggleListening() {
        if (WakeService.enabled(this)) {
            WakeService.setEnabled(this, false);
            refreshStatus();
            return;
        }
        saveButton();
        if (MuseButtons.connected == null) {
            openAccessibility();
        } else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
        } else {
            WakeService.setEnabled(this, true);
        }
        refreshStatus();
    }

    private void testCall() {
        saveButton();
        if (WakeService.running != null) {
            WakeService.running.openCall();
        } else if (MuseButtons.connected != null) {
            MuseButtons.connected.openCall(null);
        } else {
            openAccessibility();
        }
    }

    private void openAccessibility() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (ActivityNotFoundException error) {
            android.widget.Toast.makeText(this, "Accessibility settings are unavailable on this Portal.",
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private LinearLayout card() {
        LinearLayout view = column();
        view.setPadding(dp(CARD_INSET), dp(22), dp(CARD_INSET), dp(22));
        view.setBackground(surface(SURFACE, BORDER, 24));
        return view;
    }

    private TextView text(String value, int size, int weight, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setIncludeFontPadding(false);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(Typeface.create(typeface, weight, false));
        return view;
    }

    private Button button(String label, boolean primary, Runnable action) {
        Button view = new Button(this);
        view.setText(label);
        view.setAllCaps(false);
        view.setIncludeFontPadding(false);
        view.setGravity(Gravity.CENTER);
        view.setTextSize(17);
        view.setTextColor(primary ? BACKGROUND : TEXT);
        view.setTypeface(Typeface.create(typeface, 600, false));
        view.setMinHeight(dp(60));
        view.setPadding(dp(14), dp(10), dp(14), dp(10));
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(0x32ffffff),
                surface(primary ? BLUE : 0xff304258, primary ? BLUE : BORDER, 28), null));
        view.setStateListAnimator(null);
        view.setOnClickListener(control -> action.run());
        return view;
    }

    private void addActions(LinearLayout parent, Button first, Button second) {
        if (getResources().getConfiguration().screenWidthDp < 600) {
            add(parent, first, CONTROL_GAP);
            add(parent, second, CONTROL_GAP);
            return;
        }
        LinearLayout actions = new LinearLayout(this);
        actions.setBaselineAligned(false);
        actions.addView(first, new LinearLayout.LayoutParams(0, -1, 1f));
        LinearLayout.LayoutParams secondBounds = new LinearLayout.LayoutParams(0, -1, 1f);
        secondBounds.setMarginStart(dp(CONTROL_GAP));
        actions.addView(second, secondBounds);
        add(parent, actions, CONTROL_GAP);
    }

    private GradientDrawable surface(int color, int border, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        drawable.setStroke(dp(1), border);
        return drawable;
    }

    private void add(LinearLayout parent, View child, int topMargin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(topMargin);
        parent.addView(child, params);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void saveButton() {
        getSharedPreferences("muse_helper", MODE_PRIVATE).edit()
                .putString("call_button", callButton.getText().toString().trim()).apply();
    }

    @Override protected void onResume() {
        super.onResume();
        WakeService.startIfEnabled(this);
        refreshRetryPairing();
        watchStatus();
    }

    @Override protected void onPause() {
        handler.removeCallbacks(watchStatus);
        super.onPause();
    }

    private void refreshRetryPairing() {
        if (retryPairing == null) return;
        boolean open = PortalGadget.isPairingOpen();
        pairingGuide.setVisibility(open ? View.VISIBLE : View.GONE);
        tokenOptions.setVisibility(open || PortalGadget.isPaired(this) ? View.GONE : View.VISIBLE);
        retryPairing.setVisibility(!open && PortalGadget.canRetryPairing(this) ? View.VISIBLE : View.GONE);
    }

    private void watchStatus() {
        refreshStatus();
        handler.postDelayed(watchStatus, 500);
    }

    private void refreshStatus() {
        boolean enabled = WakeService.enabled(this);
        WakeService service = WakeService.running;
        String title;
        String description;
        if (MuseButtons.connected == null) {
            title = "Set up accessibility";
            description = "Allow Hey Muse to press the call button in the Muse app.";
        } else if (!enabled) {
            title = "Listening is off";
            description = "Start listening to use “Hey Muse” from this Portal.";
        } else if (service != null && service.isListening()) {
            title = "Listening";
            description = "Say “Hey Muse” to start a live call.";
        } else {
            title = "Listening paused";
            description = MuseButtons.status;
        }
        if (!title.contentEquals(statusTitle.getText())) statusTitle.setText(title);
        if (!description.contentEquals(status.getText())) status.setText(description);
        String action = enabled ? "Stop listening" : "Start listening";
        updateText(listeningButton, action);
        updateText(wakeSummary, title);
        updateText(homeSummary, PortalHomeActivity.dimStandbyEnabled(this)
                ? "Dim standby on · Manage apps" : "Dim standby off · Manage apps");
        String connection = PortalGadget.statusText();
        if (!connection.contentEquals(pairingStatus.getText())) refreshRetryPairing();
        updateText(gadgetStatus, connection);
        updateText(pairingStatus, connection);
        updateText(displaySummary, connection);
        updateText(callSummary, MuseButtons.connected == null ? "Accessibility setup needed" : "Test a call or adjust accessibility");
    }

    private void updateText(TextView view, String value) {
        if (!value.contentEquals(view.getText())) view.setText(value);
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (results.length != 1) return;
        if (code == 1 && results[0] == PackageManager.PERMISSION_GRANTED) {
            WakeService.setEnabled(this, true);
        } else if (code == CAMERA_PERMISSION) {
            if (results[0] == PackageManager.PERMISSION_GRANTED) scanPairingQr();
            else Toast.makeText(this, "Allow camera access to scan, or enter the token manually.", Toast.LENGTH_LONG).show();
        }
    }
}
