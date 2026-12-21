package ai.portal.heymuse;

import android.content.Context;
import android.util.Base64;

import com.portalmuse.core.SdkToken;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.spec.MGF1ParameterSpec;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.crypto.Cipher;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;

import fi.iki.elonen.NanoHTTPD;

final class TokenWebServer extends NanoHTTPD {
    interface Receiver {
        void received(String token, String code);
    }

    static final int PORT = 8766;
    private static final int ENCODED_LENGTH = 344;
    private final Context context;
    private final KeyPair keys;
    private final String host;
    private final Receiver receiver;
    private final AtomicBoolean accepted = new AtomicBoolean();

    TokenWebServer(Context context, InetAddress address, Receiver receiver)
            throws GeneralSecurityException {
        super(address.getHostAddress(), PORT);
        this.context = context.getApplicationContext();
        this.host = address.getHostAddress() + ":" + PORT;
        this.receiver = receiver;
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        keys = generator.generateKeyPair();
    }

    @Override public Response serve(IHTTPSession session) {
        if (!host.equals(session.getHeaders().get("host"))) {
            return response(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Open the address shown on the Portal.");
        }
        switch (session.getUri()) {
            case "/":
                return get(session, "index.html", "text/html; charset=utf-8");
            case "/setup.css":
                return get(session, "setup.css", "text/css; charset=utf-8");
            case "/setup.js":
                return get(session, "setup.js", "application/javascript");
            case "/forge.js":
                return get(session, "forge.min.js", "application/javascript");
            case "/key":
                if (session.getMethod() != Method.GET || accepted.get()) return unavailable();
                String publicKey = Base64.encodeToString(keys.getPublic().getEncoded(), Base64.NO_WRAP);
                return response(Response.Status.OK, MIME_PLAINTEXT,
                        "-----BEGIN PUBLIC KEY-----\n" + publicKey + "\n-----END PUBLIC KEY-----");
            case "/token":
                return receive(session);
            default:
                return response(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Page not found.");
        }
    }

    private Response get(IHTTPSession session, String name, String mime) {
        if (session.getMethod() != Method.GET) return unavailable();
        try {
            InputStream file = context.getAssets().open("token-transfer/" + name);
            return secure(newChunkedResponse(Response.Status.OK, mime, file));
        } catch (IOException unavailable) {
            return response(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Setup page not available.");
        }
    }

    private Response receive(IHTTPSession session) {
        if (session.getMethod() != Method.POST || accepted.get()) return unavailable();
        if (!("http://" + host).equals(session.getHeaders().get("origin"))) {
            return response(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Open the page on your Portal.");
        }
        if (!Integer.toString(ENCODED_LENGTH).equals(session.getHeaders().get("content-length"))) {
            return response(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Invalid transfer.");
        }
        try {
            byte[] encoded = new byte[ENCODED_LENGTH];
            new DataInputStream(session.getInputStream()).readFully(encoded);
            Cipher cipher = Cipher.getInstance("RSA/ECB/OAEPPadding");
            cipher.init(Cipher.DECRYPT_MODE, keys.getPrivate(), new OAEPParameterSpec(
                    "SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT));
            byte[] plaintext = cipher.doFinal(Base64.decode(encoded, Base64.DEFAULT));
            String token = new String(plaintext, java.nio.charset.StandardCharsets.US_ASCII);
            java.util.Arrays.fill(plaintext, (byte) 0);
            if (!SdkToken.INSTANCE.isValid(token)) {
                return response(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Invalid transfer.");
            }
            if (!accepted.compareAndSet(false, true)) return unavailable();
            String code = String.format(Locale.ROOT, "%06d", new SecureRandom().nextInt(1_000_000));
            receiver.received(token, code);
            return response(Response.Status.OK, "application/json", "{\"code\":\"" + code + "\"}");
        } catch (GeneralSecurityException | IOException | IllegalArgumentException invalid) {
            return response(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Invalid transfer.");
        }
    }

    private Response unavailable() {
        return response(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Reopen Paste over Wi-Fi on the Portal.");
    }

    private Response response(Response.Status status, String mime, String message) {
        return secure(newFixedLengthResponse(status, mime, message));
    }

    private Response secure(Response response) {
        response.addHeader("Cache-Control", "no-store");
        response.addHeader("Referrer-Policy", "same-origin");
        response.addHeader("X-Content-Type-Options", "nosniff");
        response.addHeader("Content-Security-Policy",
                "default-src 'none'; script-src 'self'; style-src 'self'; connect-src 'self'; "
                        + "form-action 'none'; base-uri 'none'; frame-ancestors 'none'");
        response.closeConnection(true);
        return response;
    }
}
