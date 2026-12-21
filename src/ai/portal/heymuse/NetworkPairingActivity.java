package ai.portal.heymuse;

import android.app.Activity;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.portalmuse.core.SdkToken;

import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

import java.io.DataInputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.Date;
import java.util.Locale;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;

public final class NetworkPairingActivity extends Activity {
    static final String USE_MAC_HELPER = "use_mac_helper";
    private static final int TRANSFER_PORT = 8765;
    private static final int TOKEN_LENGTH = 48;
    private static final int CONFIRMATION_LENGTH = 6;
    private static final long WINDOW_MILLIS = 180_000;
    private final android.os.Handler handler = new android.os.Handler();
    private final Runnable expire = this::expireTransfer;
    private volatile SSLServerSocket server;
    private volatile TokenWebServer webServer;
    private volatile SSLSocket connection;
    private volatile boolean closed;
    private String pendingToken;
    private TextView status;
    private Button confirm;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_SECURE);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(28), dp(28), dp(28), dp(28));
        content.setBackgroundColor(0xff141c27);
        status = new TextView(this);
        status.setTextSize(23);
        status.setTextColor(0xfff3f7ff);
        status.setText("Opening a private transfer window…");
        status.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(status, new LinearLayout.LayoutParams(-1, 0, 1f));
        confirm = new Button(this);
        confirm.setText("Use token and start Bluetooth pairing");
        confirm.setEnabled(false);
        confirm.setOnClickListener(view -> {
            if (pendingToken == null) return;
            setResult(RESULT_OK, new Intent().putExtra(PairingQrActivity.TOKEN, pendingToken));
            pendingToken = null;
            finish();
        });
        content.addView(confirm, new LinearLayout.LayoutParams(-1, -2));
        Button cancel = new Button(this);
        cancel.setText("Cancel");
        cancel.setOnClickListener(view -> finish());
        content.addView(cancel, new LinearLayout.LayoutParams(-1, -2));
        setContentView(content);

        InetAddress address = wifiAddress();
        if (address == null) {
            status.setText("Connect the Portal to Wi-Fi before opening token transfer.");
            return;
        }
        handler.postDelayed(expire, WINDOW_MILLIS);
        boolean macHelper = getIntent().getBooleanExtra(USE_MAC_HELPER, false);
        new Thread(() -> {
            if (macHelper) receive(address);
            else serveWebPage(address);
        }, "Muse token transfer").start();
    }

    private void serveWebPage(InetAddress address) {
        try {
            TokenWebServer site = new TokenWebServer(this, address, this::confirmToken);
            synchronized (this) {
                if (closed) return;
                site.start(5_000, true);
                webServer = site;
            }
            updateStatus("Paste in your browser\n\nOpen this address on a device connected to the same Wi-Fi:"
                    + "\n\nhttp://" + address.getHostAddress() + ":" + TokenWebServer.PORT
                    + "\n\nPaste your SDK token on that page, then check the confirmation code here."
                    + "\n\nThis transfer window closes after three minutes.");
        } catch (GeneralSecurityException | IOException unavailable) {
            if (!closed) updateStatus("Could not open Wi-Fi transfer. Go back and try again.");
        }
    }

    private InetAddress wifiAddress() {
        ConnectivityManager manager = getSystemService(ConnectivityManager.class);
        for (Network network : manager.getAllNetworks()) {
            NetworkCapabilities capabilities = manager.getNetworkCapabilities(network);
            LinkProperties links = manager.getLinkProperties(network);
            if (capabilities == null || links == null
                    || !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue;
            for (LinkAddress link : links.getLinkAddresses()) {
                InetAddress address = link.getAddress();
                if (address instanceof Inet4Address && !address.isLinkLocalAddress()) return address;
            }
        }
        return null;
    }

    private void receive(InetAddress address) {
        try {
            KeyPairGenerator keys = KeyPairGenerator.getInstance("RSA");
            keys.initialize(2048);
            KeyPair pair = keys.generateKeyPair();
            long now = System.currentTimeMillis();
            X500Name subject = new X500Name("CN=Portal Home local token transfer");
            X509Certificate cert = new JcaX509CertificateConverter().getCertificate(
                    new JcaX509v3CertificateBuilder(subject, new BigInteger(120, new SecureRandom()),
                            new Date(now - 60_000), new Date(now + WINDOW_MILLIS), subject, pair.getPublic())
                            .build(new JcaContentSignerBuilder("SHA256withRSA").build(pair.getPrivate())));
            KeyStore store = KeyStore.getInstance("PKCS12");
            store.load(null, null);
            char[] password = new char[0];
            store.setKeyEntry("transfer", pair.getPrivate(), password, new X509Certificate[]{cert});
            KeyManagerFactory keyManager = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            keyManager.init(store, password);
            SSLContext tls = SSLContext.getInstance("TLS");
            tls.init(keyManager.getKeyManagers(), null, null);
            try (SSLServerSocket listener = (SSLServerSocket) tls.getServerSocketFactory().createServerSocket()) {
                server = listener;
                if (closed) return;
                listener.setEnabledProtocols(new String[]{"TLSv1.2"});
                listener.setSoTimeout((int) WINDOW_MILLIS);
                listener.bind(new InetSocketAddress(address, TRANSFER_PORT));
                String identity = fingerprint(cert);
                updateStatus("Paste from your Mac\n\nOpen Paste-Muse-Token.command and enter this address in the helper."
                        + "\n\nAddress  " + address.getHostAddress()
                        + "\n\nVerify this fingerprint on your Mac\n" + identity
                        + "\n\nThis transfer window closes after three minutes.");
                while (!closed) {
                    try (SSLSocket socket = (SSLSocket) listener.accept()) {
                        connection = socket;
                        if (closed) return;
                        socket.setSoTimeout(90_000);
                        if (receiveToken(socket)) return;
                    } catch (SocketTimeoutException timedOut) {
                        if (listener.isClosed()) return;
                    } catch (IOException invalidConnection) {
                        if (listener.isClosed()) return;
                    } finally {
                        connection = null;
                    }
                }
            }
        } catch (Exception unavailable) {
            if (!closed) updateStatus("Could not open Wi-Fi transfer. Go back and try again.");
        }
    }

    private boolean receiveToken(SSLSocket socket) throws IOException {
        byte[] message = new byte[CONFIRMATION_LENGTH + TOKEN_LENGTH];
        new DataInputStream(socket.getInputStream()).readFully(message);
        String code = new String(message, 0, CONFIRMATION_LENGTH, StandardCharsets.US_ASCII);
        String token = new String(message, CONFIRMATION_LENGTH, TOKEN_LENGTH, StandardCharsets.US_ASCII);
        java.util.Arrays.fill(message, (byte) 0);
        if (!code.matches("[0-9]{6}") || !SdkToken.INSTANCE.isValid(token)) {
            socket.getOutputStream().write(0);
            return false;
        }
        socket.getOutputStream().write(1);
        confirmToken(token, code);
        return true;
    }

    private void confirmToken(String token, String code) {
        runOnUiThread(() -> {
            if (closed) return;
            pendingToken = token;
            status.setText("Token received. Check that the sending device shows this confirmation code:\n\n" + code
                    + "\n\nIf it matches, use the token to start Bluetooth pairing.");
            confirm.setEnabled(true);
        });
    }

    private static String fingerprint(X509Certificate cert) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(cert.getEncoded());
        StringBuilder value = new StringBuilder();
        for (int index = 0; index < 10; index++) {
            if (index > 0 && index % 2 == 0) value.append(' ');
            value.append(String.format(Locale.ROOT, "%02X", digest[index] & 0xff));
        }
        return value.toString();
    }

    private void updateStatus(String message) {
        runOnUiThread(() -> {
            if (!closed) status.setText(message);
        });
    }

    private void expireTransfer() {
        stopReceiver();
        pendingToken = null;
        confirm.setEnabled(false);
        status.setText("Transfer expired. Go back and open Paste over Wi-Fi again.");
    }

    private synchronized void stopReceiver() {
        closed = true;
        TokenWebServer site = webServer;
        if (site != null) site.stop();
        SSLSocket active = connection;
        if (active != null) {
            try { active.close(); } catch (IOException alreadyClosed) {}
        }
        SSLServerSocket listener = server;
        if (listener != null) {
            try { listener.close(); } catch (IOException alreadyClosed) {}
        }
    }

    @Override protected void onStop() {
        super.onStop();
        handler.removeCallbacks(expire);
        stopReceiver();
        pendingToken = null;
        if (!isFinishing()) finish();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
