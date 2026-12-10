package local.jornada.session;

import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;

/**
 * Cifrado de los tokens guardados y derivacion de la clave CSRF. Una sola clave
 * maestra de 32 bytes (variable de entorno, generada en infra/secrets); las
 * subclaves se derivan con HMAC y etiqueta de dominio para no reutilizar la
 * misma clave en dos usos distintos.
 */
@ApplicationScoped
public class SessionCrypto {

    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private final SecureRandom random = new SecureRandom();

    @ConfigProperty(name = "jornada.session.key")
    Optional<String> masterKeyB64;

    private byte[] master() {
        String value = masterKeyB64.filter(v -> !v.isBlank()).orElseThrow(() ->
                new IllegalStateException("falta jornada.session.key (JORNADA_SESSION_KEY)"));
        byte[] key = Base64.getDecoder().decode(value);
        if (key.length < 32) {
            throw new IllegalStateException("jornada.session.key debe tener al menos 32 bytes");
        }
        return key;
    }

    private byte[] derive(String label) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(master(), "HmacSHA256"));
            return mac.doFinal(label.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC no disponible", e);
        }
    }

    public byte[] encrypt(byte[] plain) {
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(derive("jornada-session-enc-v1"), "AES"),
                    new GCMParameterSpec(TAG_BITS, iv));
            byte[] body = cipher.doFinal(plain);
            byte[] out = new byte[IV_BYTES + body.length];
            System.arraycopy(iv, 0, out, 0, IV_BYTES);
            System.arraycopy(body, 0, out, IV_BYTES, body.length);
            return out;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("fallo al cifrar la sesion", e);
        }
    }

    public byte[] decrypt(byte[] blob) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(derive("jornada-session-enc-v1"), "AES"),
                    new GCMParameterSpec(TAG_BITS, blob, 0, IV_BYTES));
            return cipher.doFinal(blob, IV_BYTES, blob.length - IV_BYTES);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("sesion corrupta o manipulada", e);
        }
    }

    /** Token CSRF ligado a la sesion: un atacante sin la clave no puede forjarlo. */
    public String csrfToken(String sessionCookieValue) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(derive("jornada-csrf-v1"), "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(sessionCookieValue.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC no disponible", e);
        }
    }
}
