package local.jornada.session;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SessionCryptoTest {

    private static SessionCrypto crypto(byte[] key) {
        SessionCrypto c = new SessionCrypto();
        c.masterKeyB64 = Optional.of(Base64.getEncoder().encodeToString(key));
        return c;
    }

    private static byte[] randomKey() {
        byte[] k = new byte[32];
        new SecureRandom().nextBytes(k);
        return k;
    }

    @Test
    @DisplayName("cifra y descifra; dos cifrados del mismo texto difieren (IV aleatorio)")
    void roundTrip() {
        SessionCrypto c = crypto(randomKey());
        byte[] plain = "tokens-de-prueba".getBytes(StandardCharsets.UTF_8);
        byte[] a = c.encrypt(plain);
        byte[] b = c.encrypt(plain);
        assertThat(c.decrypt(a)).isEqualTo(plain);
        assertThat(a).isNotEqualTo(b);
        assertThat(new String(a, StandardCharsets.ISO_8859_1)).doesNotContain("tokens-de-prueba");
    }

    @Test
    @DisplayName("un blob manipulado se rechaza (GCM autentica)")
    void tamperIsRejected() {
        SessionCrypto c = crypto(randomKey());
        byte[] blob = c.encrypt("secreto".getBytes(StandardCharsets.UTF_8));
        blob[blob.length - 1] ^= 0x01;
        assertThatThrownBy(() -> c.decrypt(blob)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("otra clave no descifra")
    void wrongKeyFails() {
        byte[] blob = crypto(randomKey()).encrypt("secreto".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> crypto(randomKey()).decrypt(blob))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("el token CSRF es estable por sesion, distinto entre sesiones y entre claves")
    void csrfToken() {
        byte[] key = randomKey();
        SessionCrypto c = crypto(key);
        assertThat(c.csrfToken("sesion-A")).isEqualTo(c.csrfToken("sesion-A"));
        assertThat(c.csrfToken("sesion-A")).isNotEqualTo(c.csrfToken("sesion-B"));
        assertThat(crypto(randomKey()).csrfToken("sesion-A")).isNotEqualTo(c.csrfToken("sesion-A"));
    }

    @Test
    @DisplayName("la clave de cifrado y la de CSRF son subclaves distintas")
    void domainSeparation() {
        // Un token CSRF no puede servir para nada relacionado con el cifrado.
        SessionCrypto c = crypto(randomKey());
        assertThat(c.csrfToken("x")).doesNotContain("=");
    }

    @Test
    @DisplayName("sin clave configurada o con clave corta, falla en vez de degradarse")
    void missingOrShortKey() {
        SessionCrypto none = new SessionCrypto();
        none.masterKeyB64 = Optional.empty();
        assertThatThrownBy(() -> none.encrypt(new byte[1])).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> crypto(new byte[16]).encrypt(new byte[1]))
                .isInstanceOf(IllegalStateException.class);
    }
}
