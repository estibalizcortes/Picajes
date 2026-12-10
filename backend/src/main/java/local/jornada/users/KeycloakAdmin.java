package local.jornada.users;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import local.jornada.common.ApiException;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Cliente de la API de administracion de Keycloak con una CUENTA DE SERVICIO de
 * permisos minimos (manage/query/view-users). No usa el administrador del IdP. El
 * token se cachea hasta poco antes de caducar. Nunca registra contrasenas.
 */
@ApplicationScoped
public class KeycloakAdmin implements IdentityProviderAdmin {

    @Inject
    ObjectMapper json;

    @ConfigProperty(name = "jornada.keycloak.admin.url", defaultValue = "http://127.0.0.1:8081")
    String baseUrl;

    @ConfigProperty(name = "jornada.keycloak.admin.realm", defaultValue = "jornada")
    String realm;

    @ConfigProperty(name = "jornada.keycloak.admin.client-id", defaultValue = "jornada-admin")
    String clientId;

    @ConfigProperty(name = "jornada.keycloak.admin.client-secret", defaultValue = "")
    String clientSecret;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private volatile String token;
    private volatile Instant tokenExpires = Instant.EPOCH;

    @Override
    public void createUser(String username, String displayName, String email, String temporaryPassword,
                           boolean requireTotp) {
        String[] parts = displayName.trim().split("\\s+", 2);
        Map<String, Object> user = new java.util.LinkedHashMap<>();
        user.put("username", username);
        user.put("enabled", true);
        user.put("emailVerified", false);
        user.put("firstName", parts[0]);
        user.put("lastName", parts.length > 1 ? parts[1] : "-");
        if (email != null && !email.isBlank()) {
            user.put("email", email.trim());
        }
        user.put("requiredActions", requireTotp ? List.of("UPDATE_PASSWORD", "CONFIGURE_TOTP")
                : List.of("UPDATE_PASSWORD"));
        user.put("credentials", List.of(Map.of("type", "password", "value", temporaryPassword,
                "temporary", true)));
        HttpResponse<String> res = send("POST", "/users", user);
        if (res.statusCode() == 409) {
            throw new ApiException(409, "USUARIO_EXISTE_EN_IDP", "ya existe un usuario con ese nombre de acceso");
        }
        expect(res, 201);
    }

    @Override
    public void resetPassword(String username, String temporaryPassword) {
        String id = userId(username).orElseThrow(() ->
                new ApiException(404, "NO_ENCONTRADO", "usuario no encontrado en el proveedor de identidad"));
        expect(send("PUT", "/users/" + id + "/reset-password",
                Map.of("type", "password", "value", temporaryPassword, "temporary", true)), 204);
        expect(send("PUT", "/users/" + id, Map.of("requiredActions", List.of("UPDATE_PASSWORD"))), 204);
    }

    @Override
    public Optional<String> findSubject(String username) {
        return userId(username);
    }

    @Override
    public void logoutUser(String username) {
        userId(username).ifPresent(id -> send("POST", "/users/" + id + "/logout", null));
    }

    // ----------------------------------------------------------------- interno

    private Optional<String> userId(String username) {
        HttpResponse<String> res = send("GET", "/users?exact=true&username="
                + URLEncoder.encode(username, StandardCharsets.UTF_8), null);
        expect(res, 200);
        try {
            JsonNode arr = json.readTree(res.body());
            return arr.isArray() && !arr.isEmpty() ? Optional.of(arr.get(0).get("id").asText()) : Optional.empty();
        } catch (Exception e) {
            throw new ApiException(502, "IDP_RESPUESTA_INVALIDA", "respuesta ilegible del proveedor de identidad");
        }
    }

    private HttpResponse<String> send(String method, String path, Object body) {
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(baseUrl + "/admin/realms/" + realm + path))
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Bearer " + accessToken())
                    .header("Content-Type", "application/json");
            HttpRequest.BodyPublisher pub = body == null ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body));
            return http.send(b.method(method, pub).build(), HttpResponse.BodyHandlers.ofString());
        } catch (ApiException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (Exception e) {
            throw unavailable();
        }
    }

    private synchronized String accessToken() throws Exception {
        if (token != null && Instant.now().isBefore(tokenExpires.minusSeconds(20))) {
            return token;
        }
        String form = "grant_type=client_credentials&client_id=" + URLEncoder.encode(clientId, StandardCharsets.UTF_8)
                + "&client_secret=" + URLEncoder.encode(clientSecret, StandardCharsets.UTF_8);
        HttpResponse<String> res = http.send(HttpRequest.newBuilder(
                        URI.create(baseUrl + "/realms/" + realm + "/protocol/openid-connect/token"))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build(), HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200) {
            throw unavailable();
        }
        JsonNode node = json.readTree(res.body());
        token = node.get("access_token").asText();
        tokenExpires = Instant.now().plusSeconds(node.get("expires_in").asLong());
        return token;
    }

    private static void expect(HttpResponse<String> res, int status) {
        if (res.statusCode() != status) {
            // No se reenvia el cuerpo: podria contener datos del usuario.
            throw new ApiException(502, "IDP_ERROR", "el proveedor de identidad rechazo la operacion ("
                    + res.statusCode() + ")");
        }
    }

    private static ApiException unavailable() {
        return new ApiException(503, "IDP_NO_DISPONIBLE", "el proveedor de identidad no esta disponible");
    }
}
