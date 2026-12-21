package ai.portal.heymuse;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioRecordingConfiguration;
import android.media.MediaRecorder;

import org.vosk.Recognizer;

import java.io.IOException;
import java.util.function.Consumer;

final class WakeMicrophone implements AutoCloseable {
    static final int SAMPLE_RATE = 16_000;
    private final AudioRecord record;
    private final Thread reader;
    private volatile boolean closed;

    WakeMicrophone(Recognizer recognizer, Consumer<String> result, Consumer<Exception> failure)
            throws IOException {
        int bufferBytes = AudioRecord.getMinBufferSize(SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (bufferBytes <= 0) throw new IOException("Unsupported microphone format");
        record = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                Math.max(bufferBytes, SAMPLE_RATE / 2));
        try {
            if (record.getState() != AudioRecord.STATE_INITIALIZED) {
                throw new IOException("Microphone did not initialize");
            }
            record.startRecording();
            if (record.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                throw new IOException("Microphone did not start");
            }
        } catch (IOException | RuntimeException error) {
            record.release();
            throw error;
        }
        reader = new Thread(() -> read(recognizer, result, failure), "Hey Muse audio");
        reader.start();
    }

    private void read(Recognizer recognizer, Consumer<String> result, Consumer<Exception> failure) {
        short[] samples = new short[SAMPLE_RATE / 10];
        try {
            while (!closed) {
                int count = record.read(samples, 0, samples.length);
                if (closed) break;
                if (count < 0) throw new IOException("Microphone read failed (" + count + ")");
                if (count > 0 && recognizer.acceptWaveForm(samples, count)) {
                    result.accept(recognizer.getResult());
                }
            }
        } catch (IOException | RuntimeException error) {
            if (!closed) failure.accept(error);
        }
    }

    boolean isSilenced() {
        AudioRecordingConfiguration config = record.getActiveRecordingConfiguration();
        return config != null && config.isClientSilenced();
    }

    @Override public void close() {
        closed = true;
        record.stop();
        boolean interrupted = false;
        while (reader.isAlive()) {
            try {
                reader.join();
            } catch (InterruptedException error) {
                interrupted = true;
            }
        }
        record.release();
        if (interrupted) Thread.currentThread().interrupt();
    }
}
