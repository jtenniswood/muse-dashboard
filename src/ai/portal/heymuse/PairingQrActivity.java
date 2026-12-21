package ai.portal.heymuse;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.hardware.Camera;
import android.os.Bundle;
import android.view.Gravity;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import com.portalmuse.core.SdkToken;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@SuppressWarnings("deprecation")
public final class PairingQrActivity extends Activity implements SurfaceHolder.Callback {
    static final String TOKEN = "pairing_token";
    private static final String PREFIX = "muse-portal:setup:v1:";
    private final ExecutorService decoder = Executors.newSingleThreadExecutor();
    private SurfaceView preview;
    private TextView status;
    private Camera camera;
    private boolean resumed;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setBackgroundColor(0xff141c27);
        page.setPadding(dp(24), dp(24), dp(24), dp(24));
        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTextSize(22);
        status.setGravity(Gravity.CENTER);
        status.setText("Hold the setup QR code in front of the Portal camera.");
        page.addView(status, new LinearLayout.LayoutParams(-1, -2));

        preview = new SurfaceView(this);
        preview.getHolder().addCallback(this);
        LinearLayout.LayoutParams previewBounds = new LinearLayout.LayoutParams(-1, 0, 1);
        previewBounds.topMargin = dp(18);
        previewBounds.bottomMargin = dp(18);
        page.addView(preview, previewBounds);

        Button back = new Button(this);
        back.setText("Cancel");
        back.setAllCaps(false);
        back.setMinHeight(dp(56));
        back.setOnClickListener(view -> finish());
        page.addView(back, new LinearLayout.LayoutParams(-1, -2));
        setContentView(page);
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        startCamera(preview.getHolder());
    }

    @Override protected void onPause() {
        resumed = false;
        releaseCamera();
        super.onPause();
    }

    @Override protected void onDestroy() {
        decoder.shutdownNow();
        super.onDestroy();
    }

    @Override public void surfaceCreated(SurfaceHolder holder) { startCamera(holder); }
    @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {}
    @Override public void surfaceDestroyed(SurfaceHolder holder) { releaseCamera(); }

    private void startCamera(SurfaceHolder holder) {
        if (!resumed || camera != null || !holder.getSurface().isValid()) return;
        try {
            Camera.CameraInfo info = new Camera.CameraInfo();
            int id = frontCamera(info);
            if (id < 0) {
                status.setText("The front camera is unavailable. Enter the token manually.");
                return;
            }
            camera = Camera.open(id);
            Camera.Parameters parameters = camera.getParameters();
            if (parameters.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                parameters.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
                camera.setParameters(parameters);
            }
            camera.setPreviewDisplay(holder);
            camera.setDisplayOrientation(displayOrientation(info));
            camera.startPreview();
            requestFrame(camera);
        } catch (IOException | RuntimeException failure) {
            releaseCamera();
            status.setText("Could not open the camera. Check the privacy switch or enter the token manually.");
        }
    }

    private int frontCamera(Camera.CameraInfo info) {
        for (int id = 0; id < Camera.getNumberOfCameras(); id++) {
            Camera.getCameraInfo(id, info);
            if (info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT) return id;
        }
        return -1;
    }

    private int displayOrientation(Camera.CameraInfo info) {
        int rotation = getWindowManager().getDefaultDisplay().getRotation();
        int degrees = rotation == Surface.ROTATION_90 ? 90 : rotation == Surface.ROTATION_180 ? 180
                : rotation == Surface.ROTATION_270 ? 270 : 0;
        return (360 - ((info.orientation + degrees) % 360)) % 360;
    }

    private void requestFrame(Camera active) {
        Camera.Size size = active.getParameters().getPreviewSize();
        active.setOneShotPreviewCallback((frame, source) -> {
            if (camera != source || !resumed || frame == null) return;
            decoder.execute(() -> {
                String text = decodeFrame(frame, size.width, size.height);
                runOnUiThread(() -> {
                    if (camera != source || !resumed) return;
                    String token = tokenFrom(text);
                    if (token != null) {
                        setResult(RESULT_OK, new Intent().putExtra(TOKEN, token));
                        finish();
                    } else {
                        if (text != null) status.setText("Use the QR code from the Muse pairing setup page.");
                        requestFrame(source);
                    }
                });
            });
        });
    }

    static String tokenFrom(String text) {
        if (text == null || !text.startsWith(PREFIX)) return null;
        String token = text.substring(PREFIX.length());
        return SdkToken.INSTANCE.isValid(token) ? token : null;
    }

    static String decodeFrame(byte[] frame, int width, int height) {
        if (width <= 0 || height <= 0 || frame.length < (long) width * height) return null;
        PlanarYUVLuminanceSource image = new PlanarYUVLuminanceSource(
                frame, width, height, 0, 0, width, height, false);
        try {
            return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(image))).getText();
        } catch (ReaderException unreadable) {
            return null;
        }
    }

    private void releaseCamera() {
        Camera active = camera;
        camera = null;
        if (active == null) return;
        active.release();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
