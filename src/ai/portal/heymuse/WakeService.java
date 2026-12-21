package ai.portal.heymuse;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.AudioRecordingConfiguration;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.IBinder;
import android.os.PowerManager;
import android.widget.Toast;

import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public final class WakeService extends Service {
    private static final String CHANNEL = "wake_word";
    private static final String STOP = "stop";
    private static final String ENABLED = "wake_enabled";
    private static final String MODEL = "vosk-model-small-en-us-0.15";
    private final Handler handler = new Handler();
    private Model model;
    private Recognizer recognizer;
    private WakeMicrophone microphone;
    private final Runnable monitor = this::monitorMicrophone;
    private int recordingGeneration;
    private String currentMessage = "";
    private AudioManager audio;
    private PowerManager power;
    private boolean loading;
    private boolean handoff;
    private long resumeAfter;
    private boolean destroyed;
    static WakeService running;

    static void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences("muse_helper", MODE_PRIVATE).edit()
                .putBoolean(ENABLED, enabled).apply();
        if (enabled) {
            startIfEnabled(context);
        } else {
            context.stopService(new Intent(context, WakeService.class));
        }
    }

    static boolean enabled(Context context) {
        return context.getSharedPreferences("muse_helper", MODE_PRIVATE).getBoolean(ENABLED, false);
    }

    static void startIfEnabled(Context context) {
        if (running != null || !enabled(context) || MuseButtons.connected == null
                || context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) return;
        context.startForegroundService(new Intent(context, WakeService.class));
    }

    boolean isListening() {
        return microphone != null && !microphone.isSilenced();
    }

    @Override public void onCreate() {
        super.onCreate();
        running = this;
        audio = getSystemService(AudioManager.class);
        power = getSystemService(PowerManager.class);
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "Wake-word microphone",
                        NotificationManager.IMPORTANCE_LOW));
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP.equals(intent.getAction())) {
            setEnabled(this, false);
            return START_NOT_STICKY;
        }
        if (!enabled(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (model == null && !loading) {
            startForeground(1, notification("Preparing offline voice detection…"));
            loading = true;
            new Thread(this::loadModel, "Muse wake-word model").start();
        }
        return START_STICKY;
    }

    private void loadModel() {
        try {
            File directory = unpackModel();
            // The Android package manager extracts both Vosk and JNA here.
            String nativeLibraries = getApplicationInfo().nativeLibraryDir;
            System.setProperty("jna.boot.library.path", nativeLibraries);
            System.setProperty("jna.library.path", nativeLibraries);
            Model loaded = new Model(directory.getAbsolutePath());
            handler.post(() -> {
                loading = false;
                if (destroyed) {
                    loaded.close();
                    return;
                }
                model = loaded;
                monitorMicrophone();
            });
        } catch (IOException | RuntimeException | LinkageError error) {
            handler.post(() -> fail("Could not load the offline wake-word model.", error));
        }
    }

    private File unpackModel() throws IOException {
        File directory = new File(getFilesDir(), MODEL);
        File ready = new File(directory, ".ready");
        if (ready.isFile()) return directory;
        Path base = getFilesDir().toPath();
        Path modelPath = directory.toPath();
        try (ZipInputStream stream = new ZipInputStream(getAssets().open("vosk-model.zip"))) {
            ZipEntry entry;
            while ((entry = stream.getNextEntry()) != null) {
                Path path = base.resolve(entry.getName()).normalize();
                if (!path.startsWith(modelPath)) throw new IOException("Unexpected model file");
                if (entry.isDirectory()) {
                    Files.createDirectories(path);
                } else {
                    Files.createDirectories(path.getParent());
                    Files.copy(stream, path, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        if (!ready.createNewFile() && !ready.isFile()) throw new IOException("Model cache unavailable");
        return directory;
    }

    static boolean callUsingMicrophone(AudioManager audio) {
        for (AudioRecordingConfiguration recording : audio.getActiveRecordingConfigurations()) {
            if (recording.getClientAudioSource() == MediaRecorder.AudioSource.VOICE_COMMUNICATION) {
                return true;
            }
        }
        return false;
    }

    private void monitorMicrophone() {
        handler.removeCallbacks(monitor);
        if (destroyed || model == null) return;
        if (!power.isInteractive()) {
            stopListening();
            show("Wake-word microphone paused while the Portal sleeps");
        } else if (handoff || android.os.SystemClock.elapsedRealtime() < resumeAfter || callUsingMicrophone(audio)) {
            stopListening();
            show("Wake-word microphone paused for a call");
        } else if (microphone == null) {
            startListening();
        } else if (microphone.isSilenced()) {
            show("Open Hey Muse to restore listening on this Portal.");
        } else {
            show("Listening for “Hey Muse”");
        }
        handler.postDelayed(monitor, 400);
    }

    private void startListening() {
        if (MuseButtons.connected == null) return;
        try {
            recognizer = new Recognizer(model, WakeMicrophone.SAMPLE_RATE,
                    "[\"hey muse\", \"[unk]\"]");
            recognizer.setWords(true);
            int generation = ++recordingGeneration;
            microphone = new WakeMicrophone(recognizer, result -> handler.post(() -> {
                if (generation != recordingGeneration || !isListening()) return;
                JSONObject phrase = parse(result);
                if ("hey muse".equals(phrase.optString("text")) && confident(phrase)) openCall();
            }), error -> handler.post(() -> {
                if (generation == recordingGeneration) fail("The Portal microphone was unavailable.", error);
            }));
            show("Listening for “Hey Muse”");
        } catch (IOException | RuntimeException | LinkageError error) {
            fail("Could not start listening on the Portal microphone.", error);
        }
    }

    private static JSONObject parse(String result) {
        try {
            return new JSONObject(result);
        } catch (org.json.JSONException error) {
            return new JSONObject();
        }
    }

    private static boolean confident(JSONObject phrase) {
        org.json.JSONArray words = phrase.optJSONArray("result");
        if (words == null || words.length() != 2) return false;
        for (int index = 0; index < words.length(); index++) {
            JSONObject word = words.optJSONObject(index);
            if (word == null || word.optDouble("conf", 0) < 0.65) return false;
        }
        return true;
    }

    void openCall() {
        if (destroyed || handoff || MuseButtons.connected == null) return;
        handoff = true;
        stopListening();
        show("Wake-word microphone paused for Muse");
        MuseButtons.connected.openCall(returnToHelper -> {
            // Give the official app time to release call audio and finish its end tone.
            resumeAfter = android.os.SystemClock.elapsedRealtime() + 1800;
            handoff = false;
            if (returnToHelper && !destroyed && enabled(this) && MuseButtons.connected != null) {
                MuseButtons.connected.returnToDashboard();
            }
            monitorMicrophone();
        });
    }

    private void stopListening() {
        recordingGeneration++;
        if (microphone != null) {
            microphone.close();
            microphone = null;
        }
        if (recognizer != null) {
            recognizer.close();
            recognizer = null;
        }
    }

    private Notification notification(String message) {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, WakeService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("Hey Muse Helper")
                .setContentText(message)
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Stop listening", stop).build())
                .build();
    }

    private void show(String message) {
        if (currentMessage.equals(message)) return;
        currentMessage = message;
        MuseButtons.status = message;
        getSystemService(NotificationManager.class).notify(1, notification(message));
    }

    private void fail(String message, Throwable error) {
        if (destroyed) return;
        if (error != null) android.util.Log.w("HeyMuseHelper", message, error);
        MuseButtons.status = message;
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        stopSelf();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    @Override public void onDestroy() {
        destroyed = true;
        handler.removeCallbacks(monitor);
        running = null;
        stopListening();
        if (model != null) model.close();
        super.onDestroy();
    }
}
