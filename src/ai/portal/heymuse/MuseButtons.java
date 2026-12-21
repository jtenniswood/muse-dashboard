package ai.portal.heymuse;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Handler;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.Set;

public final class MuseButtons extends AccessibilityService {
    private static final String MUSE = "com.facebook.aura";
    private static final Set<String> CALL = new HashSet<>(Arrays.asList("call", "voice call",
            "start call", "start voice call", "start a voice call", "call muse", "call your muse"));
    private static final Set<String> END = new HashSet<>(Arrays.asList("end call", "hang up",
            "leave call", "end voice call"));
    private final Handler handler = new Handler();
    private enum Phase { IDLE, OPENING, WATCHING }
    private AudioManager audio;
    private Phase phase = Phase.IDLE;
    private Consumer<Boolean> onFinished;
    private long deadline;
    private long absentSince;
    private boolean sawCall;
    static MuseButtons connected;
    static String status = "Accessibility service ready.";

    @Override protected void onServiceConnected() {
        connected = this;
        audio = getSystemService(AudioManager.class);
        status = "Accessibility service ready.";
        // Android can reconnect us before it finishes destroying the old listener.
        handler.postDelayed(() -> {
            if (connected == this) WakeService.startIfEnabled(this);
        }, 800);
    }

    void openCall(Consumer<Boolean> finished) {
        if (phase != Phase.IDLE) {
            if (finished != null) finished.accept(false);
            return;
        }
        onFinished = finished;
        Intent launch = getPackageManager().getLaunchIntentForPackage(MUSE);
        if (launch == null) {
            finishAttempt("The official Muse app could not be opened.", false);
            return;
        }
        try {
            startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException error) {
            finishAttempt("Android did not let the helper open Muse.", false);
            return;
        }
        phase = Phase.OPENING;
        deadline = SystemClock.elapsedRealtime() + 8_000;
        poll();
    }

    // Only report an observed call with a current recording session. Audio mode can linger
    // after Muse disconnects. Never press the Call button when returning to an existing call.
    String currentCallLabel() {
        if (phase != Phase.WATCHING || !sawCall) return null;
        for (android.media.AudioRecordingConfiguration recording : audio.getActiveRecordingConfigurations()) {
            if (recording.getClientAudioSource() == android.media.MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                return recording.isClientSilenced() ? "Mic paused" : "Live call";
        }
        return null;
    }

    void resumeCall() {
        if (currentCallLabel() == null) return;
        Intent launch = getPackageManager().getLaunchIntentForPackage(MUSE);
        if (launch == null) return;
        try {
            startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException error) {
            Toast.makeText(this, "Could not return to Muse", Toast.LENGTH_SHORT).show();
        }
    }

    private void poll() {
        handler.removeCallbacks(tick);
        if (phase == Phase.IDLE) return;
        long now = SystemClock.elapsedRealtime();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        try {
            boolean inMuse = root != null && TextUtils.equals(MUSE, root.getPackageName());
            boolean inCall = inMuse && findButton(root, END, "", false);
            boolean recording = WakeService.callUsingMicrophone(audio);
            if (phase == Phase.OPENING) {
                if (inCall || (inMuse && findButton(root, CALL, configuredButton(), true))) {
                    phase = Phase.WATCHING;
                    sawCall = inCall;
                    absentSince = 0;
                    deadline = now + 10_000;
                    status = inCall ? "Muse call detected." : "Pressed the Muse call button.";
                } else if (now >= deadline) {
                    finishAttempt("Muse opened, but the helper could not identify its call button.", false);
                }
            } else if (inCall || recording) {
                sawCall |= inMuse;
                absentSince = 0;
                status = "Muse call active";
            } else {
                if (absentSince == 0) absentSince = now;
                if (sawCall && now - absentSince >= 1_500) {
                    finishAttempt("Muse call ended.", inMuse);
                } else if (!sawCall && now >= deadline) {
                    finishAttempt("Muse did not enter call mode.", false);
                }
            }
        } finally {
            if (root != null) root.recycle();
        }
        if (phase != Phase.IDLE) handler.postDelayed(tick, 500);
    }

    private final Runnable tick = this::poll;

    private String configuredButton() {
        return getSharedPreferences("muse_helper", MODE_PRIVATE)
                .getString("call_button", "").trim().toLowerCase(Locale.ROOT);
    }

    private boolean findButton(AccessibilityNodeInfo node, Set<String> labels, String custom,
                               boolean click) {
        if (node.isVisibleToUser() && node.isEnabled() && matches(node, labels, custom)) {
            AccessibilityNodeInfo target = AccessibilityNodeInfo.obtain(node);
            while (target != null) {
                AccessibilityNodeInfo parent = null;
                try {
                    if (!TextUtils.equals(MUSE, target.getPackageName())) break;
                    if (target.isClickable()) {
                        if (!click || target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                            return true;
                        }
                        break;
                    }
                    parent = target.getParent();
                } finally {
                    target.recycle();
                }
                target = parent;
            }
        }
        for (int index = 0; index < node.getChildCount(); index++) {
            AccessibilityNodeInfo child = node.getChild(index);
            if (child == null) continue;
            try {
                if (findButton(child, labels, custom, click)) return true;
            } finally {
                child.recycle();
            }
        }
        return false;
    }

    private static boolean matches(AccessibilityNodeInfo node, Set<String> labels, String custom) {
        if (labels == END && "hatch-voice-end-call-button".equals(node.getViewIdResourceName())) return true;
        String label = normalize(node.getContentDescription());
        String text = normalize(node.getText());
        if (custom.isEmpty()) return labels.contains(label) || labels.contains(text);
        return custom.equals(label) || custom.equals(text)
                || custom.equals(normalize(node.getViewIdResourceName()));
    }

    private static String normalize(CharSequence text) {
        return text == null ? "" : text.toString().trim().toLowerCase(Locale.ROOT);
    }

    private void finishAttempt(String message, boolean returnToHelper) {
        phase = Phase.IDLE;
        sawCall = false;
        handler.removeCallbacks(tick);
        status = message;
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        Consumer<Boolean> callback = onFinished;
        onFinished = null;
        if (callback != null) callback.accept(returnToHelper);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (phase == Phase.IDLE) {
            // A call can also be started from the official app. Observe it without pressing anything.
            if (audio == null || !WakeService.callUsingMicrophone(audio)) return;
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return;
            try {
                if (!TextUtils.equals(MUSE, root.getPackageName()) || !findButton(root, END, "", false)) return;
            } finally {
                root.recycle();
            }
            phase = Phase.WATCHING;
            sawCall = true;
            absentSince = 0;
        }
        poll();
    }

    void returnToDashboard() {
        try {
            Intent intent = new Intent(this, PortalHomeActivity.class).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            intent.putExtra(PortalHomeActivity.SHOW_CARD_HOME, true);
            startActivity(intent);
        } catch (RuntimeException error) {
            android.util.Log.w("HeyMuseHelper", "Could not return to the listener after the call.", error);
        }
    }

    @Override public void onInterrupt() {}

    @Override public boolean onUnbind(Intent intent) {
        phase = Phase.IDLE;
        handler.removeCallbacksAndMessages(null);
        onFinished = null;
        if (connected == this) {
            connected = null;
            if (WakeService.running != null) WakeService.running.stopSelf();
        }
        return super.onUnbind(intent);
    }
}
