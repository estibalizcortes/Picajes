package local.jornada.common;

import jakarta.enterprise.context.RequestScoped;
import jakarta.annotation.Priority;
import jakarta.inject.Inject;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.ext.Provider;

import java.util.UUID;

/** Identificador de correlacion por peticion, usado en logs y auditoria. */
@Provider
@Priority(Priorities.AUTHENTICATION - 100)
public class CorrelationIdFilter implements ContainerRequestFilter, ContainerResponseFilter {

    public static final String HEADER = "X-Correlation-Id";

    @RequestScoped
    public static class Holder {
        private String value;

        public String value() {
            return value;
        }

        void set(String value) {
            this.value = value;
        }
    }

    @Inject
    Holder holder;

    @Override
    public void filter(ContainerRequestContext request) {
        holder.set(UUID.randomUUID().toString());
    }

    @Override
    public void filter(ContainerRequestContext request, ContainerResponseContext response) {
        if (holder.value() != null) {
            response.getHeaders().putSingle(HEADER, holder.value());
        }
        // Datos privados: nunca cacheados por el navegador ni por el service worker.
        response.getHeaders().putSingle("Cache-Control", "no-store");
    }
}
