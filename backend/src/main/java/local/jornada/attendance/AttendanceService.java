package local.jornada.attendance;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import local.jornada.licensing.LicenseService;
import local.jornada.tenancy.TenantTx;
import org.postgresql.util.PGobject;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Comando de fichaje. Todo ocurre en UNA transaccion por tenant: idempotencia,
 * bloqueo de la fila de estado, validacion, insercion del evento original,
 * estado, outbox y auditoria. Spec §8 y docs/DECISIONES.md D-009.
 */
@ApplicationScoped
public class AttendanceService {

    @Inject
    TenantTx tx;

    @Inject
    Clock clock;

    @Inject
    LicenseService licenses;

    @Inject
    ObjectMapper json;

    public PunchResponse punch(UUID tenantId, UUID actorIdentityId, UUID actorDeviceId,
                               PunchRequest request) {
        String actorKey = actorIdentityId != null
                ? "identity:" + actorIdentityId
                : "device:" + actorDeviceId;
        String requestHash = hash(request);

        return tx.inTenant(tenantId, connection -> {
            PunchResponse replay = replayIfKnown(connection, actorKey, request.idempotencyKey(), requestHash);
            if (replay != null) {
                return replay;
            }

            StateRow state = lockState(connection, tenantId, request.employeeId());

            LocalDate today = LocalDate.now(clock);
            // Solo un cierre acordado Y entregado impide fichar (LIC-05, LIC-06).
            licenses.assertCanPunch(connection, tenantId, today);
            requireActiveEmployment(connection, request.employeeId(), today);
            String centerTz = requireAllowedCenter(connection, request.employeeId(),
                    request.centerId(), today);

            if (request.action() == PunchAction.ENTRADA && state.state() != AttendanceState.FUERA) {
                throw new AttendanceConflictException("ESTADO_INVALIDO",
                        "ya existe una jornada abierta", state.state());
            }
            if (state.openCenterId() != null
                    && !state.openCenterId().equals(request.centerId())) {
                throw new AttendanceConflictException("CENTRO_DISTINTO",
                        "la jornada abierta pertenece a otro centro", state.state());
            }

            AttendanceStateMachine.Transition transition;
            try {
                transition = AttendanceStateMachine.apply(state.state(), request.action());
            } catch (InvalidTransitionException e) {
                throw new AttendanceConflictException("ESTADO_INVALIDO", e.getMessage(), state.state());
            }

            Instant occurredAt = clock.instant();
            UUID eventId = UUID.randomUUID();
            insertEvent(connection, tenantId, eventId, request, occurredAt, centerTz,
                    actorIdentityId, actorDeviceId);

            long version = state.version() + 1;
            UUID openCenter = transition.newState() == AttendanceState.FUERA ? null : request.centerId();
            updateState(connection, request.employeeId(), transition.newState(), eventId,
                    occurredAt, openCenter, version);

            PunchResponse response = new PunchResponse(eventId, transition.newState(), occurredAt,
                    centerTz, reference(eventId), eventId, version);

            enqueueOutbox(connection, tenantId, eventId, request);
            audit(connection, tenantId, actorIdentityId, actorDeviceId, eventId, request);
            rememberIdempotency(connection, tenantId, actorKey, request.idempotencyKey(),
                    requestHash, response);
            return response;
        });
    }

    private PunchResponse replayIfKnown(Connection c, String actorKey, UUID key, String hash)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "select request_hash, response_body from idempotency_record"
                        + " where actor_key = ? and idempotency_key = ?")) {
            ps.setString(1, actorKey);
            ps.setObject(2, key);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                if (!hash.equals(rs.getString("request_hash"))) {
                    throw new AttendanceConflictException("IDEMPOTENCIA_DISTINTA",
                            "la clave de idempotencia ya se uso con otra carga", null);
                }
                try {
                    return json.readValue(rs.getString("response_body"), PunchResponse.class);
                } catch (Exception e) {
                    throw new SQLException("respuesta idempotente ilegible", e);
                }
            }
        }
    }

    private void rememberIdempotency(Connection c, UUID tenantId, String actorKey, UUID key,
                                     String hash, PunchResponse response) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "insert into idempotency_record (tenant_id, id, actor_key, idempotency_key,"
                        + " request_hash, response_body) values (?, ?, ?, ?, ?, ?)")) {
            ps.setObject(1, tenantId);
            ps.setObject(2, UUID.randomUUID());
            ps.setString(3, actorKey);
            ps.setObject(4, key);
            ps.setString(5, hash);
            ps.setObject(6, jsonb(response));
            ps.executeUpdate();
        }
    }

    private record StateRow(AttendanceState state, UUID openCenterId, long version) {
    }

    /**
     * Bloquea la fila de estado del empleado. El empleado tiene que ser visible
     * en el tenant activo: si RLS no lo devuelve, la respuesta es 404 generico,
     * sin confirmar si existe en otra empresa (TEN-01).
     */
    private StateRow lockState(Connection c, UUID tenantId, UUID employeeId) throws SQLException {
        StateRow existing = selectStateForUpdate(c, employeeId);
        if (existing != null) {
            return existing;
        }
        try (PreparedStatement ps = c.prepareStatement(
                "select 1 from employee where id = ? and status = 'ACTIVO'")) {
            ps.setObject(1, employeeId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new PunchRejectedException("NO_ENCONTRADO", "empleado no disponible");
                }
            }
        }
        try (PreparedStatement ps = c.prepareStatement(
                "insert into employee_attendance_state (tenant_id, employee_id)"
                        + " values (?, ?) on conflict do nothing")) {
            ps.setObject(1, tenantId);
            ps.setObject(2, employeeId);
            ps.executeUpdate();
        }
        StateRow created = selectStateForUpdate(c, employeeId);
        if (created == null) {
            throw new PunchRejectedException("NO_ENCONTRADO", "empleado no disponible");
        }
        return created;
    }

    private StateRow selectStateForUpdate(Connection c, UUID employeeId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "select state, open_center_id, version from employee_attendance_state"
                        + " where employee_id = ? for update")) {
            ps.setObject(1, employeeId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new StateRow(AttendanceState.valueOf(rs.getString("state")),
                        rs.getObject("open_center_id", UUID.class),
                        rs.getLong("version"));
            }
        }
    }

    private void updateState(Connection c, UUID employeeId, AttendanceState state, UUID eventId,
                             Instant at, UUID openCenterId, long version) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "update employee_attendance_state set state = ?, last_event_id = ?,"
                        + " last_event_at = ?, open_center_id = ?, version = ?, updated_at = now()"
                        + " where employee_id = ?")) {
            ps.setString(1, state.name());
            ps.setObject(2, eventId);
            ps.setTimestamp(3, Timestamp.from(at));
            ps.setObject(4, openCenterId);
            ps.setLong(5, version);
            ps.setObject(6, employeeId);
            ps.executeUpdate();
        }
    }

    private void requireActiveEmployment(Connection c, UUID employeeId, LocalDate day)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "select 1 from employment_period p"
                        + " join employee e on e.tenant_id = p.tenant_id and e.id = p.employee_id"
                        + " where p.employee_id = ? and e.status = 'ACTIVO'"
                        + " and p.start_date <= ?"
                        + " and (p.end_date_excl is null or p.end_date_excl > ?)")) {
            ps.setObject(1, employeeId);
            ps.setObject(2, day);
            ps.setObject(3, day);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new PunchRejectedException("EMPLEO_NO_VIGENTE",
                            "sin periodo de empleo vigente");
                }
            }
        }
    }

    private String requireAllowedCenter(Connection c, UUID employeeId, UUID centerId, LocalDate day)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "select ct.tz from center_assignment a"
                        + " join center ct on ct.tenant_id = a.tenant_id and ct.id = a.center_id"
                        + " where a.employee_id = ? and a.center_id = ? and ct.status = 'ACTIVO'"
                        + " and a.from_date <= ?"
                        + " and (a.to_date_excl is null or a.to_date_excl > ?)")) {
            ps.setObject(1, employeeId);
            ps.setObject(2, centerId);
            ps.setObject(3, day);
            ps.setObject(4, day);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new PunchRejectedException("CENTRO_NO_PERMITIDO",
                            "el empleado no esta adscrito a ese centro");
                }
                return rs.getString("tz");
            }
        }
    }

    private void insertEvent(Connection c, UUID tenantId, UUID eventId, PunchRequest request,
                             Instant occurredAt, String centerTz, UUID actorIdentityId,
                             UUID actorDeviceId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "insert into punch_event (tenant_id, id, employee_id, center_id, action,"
                        + " occurred_at, center_tz, source, actor_identity_id, actor_device_id)"
                        + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            ps.setObject(1, tenantId);
            ps.setObject(2, eventId);
            ps.setObject(3, request.employeeId());
            ps.setObject(4, request.centerId());
            ps.setString(5, request.action().name());
            ps.setTimestamp(6, Timestamp.from(occurredAt));
            ps.setString(7, centerTz);
            ps.setString(8, request.source().name());
            ps.setObject(9, actorIdentityId);
            ps.setObject(10, actorDeviceId);
            ps.executeUpdate();
        }
    }

    private void enqueueOutbox(Connection c, UUID tenantId, UUID eventId, PunchRequest request)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "insert into outbox (tenant_id, id, topic, payload, dedup_key)"
                        + " values (?, ?, 'attendance.event.recorded', ?, ?)"
                        + " on conflict (tenant_id, topic, dedup_key) do nothing")) {
            ps.setObject(1, tenantId);
            ps.setObject(2, UUID.randomUUID());
            ps.setObject(3, jsonb(new OutboxPayload(eventId, request.action())));
            ps.setString(4, eventId.toString());
            ps.executeUpdate();
        }
    }

    private record OutboxPayload(UUID eventId, PunchAction action) {
    }

    private void audit(Connection c, UUID tenantId, UUID actorIdentityId, UUID actorDeviceId,
                       UUID eventId, PunchRequest request) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "insert into audit_event (tenant_id, actor_identity_id, actor_device_id, action,"
                        + " resource_type, resource_id, result)"
                        + " values (?, ?, ?, ?, 'punch_event', ?, 'OK')")) {
            ps.setObject(1, tenantId);
            ps.setObject(2, actorIdentityId);
            ps.setObject(3, actorDeviceId);
            ps.setString(4, "attendance.punch." + request.action().name());
            ps.setString(5, eventId.toString());
            ps.executeUpdate();
        }
    }

    private PGobject jsonb(Object value) throws SQLException {
        PGobject o = new PGobject();
        o.setType("jsonb");
        try {
            o.setValue(json.writeValueAsString(value));
        } catch (Exception e) {
            throw new SQLException("serializacion jsonb", e);
        }
        return o;
    }

    private String hash(PunchRequest request) {
        String canonical = request.employeeId() + "|" + request.centerId() + "|"
                + request.action() + "|" + request.source();
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(canonical.getBytes()));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible", e);
        }
    }

    private String reference(UUID eventId) {
        return "JL-" + eventId.toString().substring(0, 8).toUpperCase();
    }
}
