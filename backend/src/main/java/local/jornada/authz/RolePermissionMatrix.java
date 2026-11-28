package local.jornada.authz;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

import static local.jornada.authz.Permission.*;
import static local.jornada.authz.RoleCode.*;

/**
 * Transcripcion literal de la matriz de autorizacion operativa (spec §5).
 * Es la semantica minima del producto, no una sugerencia visual: todo endpoint
 * consulta esta matriz y DENIEGA por defecto lo que no figure aqui.
 *
 * <p>Convenciones:
 * <ul>
 *   <li>{@code ScopeType.ASSIGNED} = "T/C" o "C/E" de la tabla: el ambito que
 *       conste asignado al usuario. Sin asignacion, denegado.</li>
 *   <li>{@code requiresDelegation} = el asterisco de la tabla: permiso sensible
 *       que exige delegacion explicita registrada.</li>
 *   <li>Lo que la tabla marca con "—" simplemente no esta en el mapa.</li>
 * </ul>
 */
public final class RolePermissionMatrix {

    private static final Map<RoleCode, Map<Permission, Grant>> MATRIX = build();

    private RolePermissionMatrix() {
    }

    public static Optional<Grant> grantFor(RoleCode role, Permission permission) {
        if (permission.reserved()) {
            return Optional.empty();   // reservado: jamas concedido
        }
        return Optional.ofNullable(MATRIX.getOrDefault(role, Map.of()).get(permission));
    }

    public static Map<Permission, Grant> permissionsOf(RoleCode role) {
        return Map.copyOf(MATRIX.getOrDefault(role, Map.of()));
    }

    private static Map<RoleCode, Map<Permission, Grant>> build() {
        Map<RoleCode, Map<Permission, Grant>> m = new EnumMap<>(RoleCode.class);

        // ----------------------------------------------------- EMPRESA_ADMIN
        Map<Permission, Grant> admin = new EnumMap<>(Permission.class);
        admin.put(DIRECTORY_READ, Grant.of(ScopeType.T));
        admin.put(EMPLOYEE_MANAGE, Grant.of(ScopeType.T));
        admin.put(EMPLOYEE_CONTRACT_EDIT, Grant.of(ScopeType.T));
        admin.put(EMPLOYEE_ASSIGN, Grant.of(ScopeType.T));
        admin.put(EMPLOYEE_IMPORT, Grant.of(ScopeType.T));
        admin.put(CENTER_CONFIGURE, Grant.of(ScopeType.T));
        admin.put(ROLE_GRANT, Grant.of(ScopeType.T));
        admin.put(DEVICE_MANAGE, Grant.of(ScopeType.T));
        admin.put(PIN_RESET, Grant.of(ScopeType.T));
        admin.put(ATTENDANCE_PUNCH, Grant.own());
        admin.put(ATTENDANCE_READ, Grant.of(ScopeType.T));
        admin.put(CORRECTION_REQUEST, Grant.of(ScopeType.T));
        admin.put(CORRECTION_APPROVE, Grant.of(ScopeType.T));
        admin.put(INCIDENT_RESOLVE, Grant.of(ScopeType.T));
        admin.put(SHIFT_TEMPLATE_MANAGE, Grant.of(ScopeType.T));
        admin.put(SHIFT_PUBLISH, Grant.of(ScopeType.T));
        admin.put(SHIFT_READ, Grant.of(ScopeType.T));
        admin.put(LEAVE_POLICY_CONFIGURE, Grant.of(ScopeType.T));
        admin.put(LEAVE_REQUEST_OWN, Grant.own());
        admin.put(LEAVE_APPROVE, Grant.of(ScopeType.T));
        admin.put(LEAVE_BALANCE_READ, Grant.of(ScopeType.T));
        admin.put(LEAVE_BALANCE_ADJUST, Grant.of(ScopeType.T));
        admin.put(REPORT_EXPORT_LEGAL, Grant.of(ScopeType.T));
        admin.put(REPORT_DOWNLOAD_OWN, Grant.own());
        admin.put(STATS_READ, Grant.of(ScopeType.T));
        admin.put(POLICY_SCHEDULE_CONFIGURE, Grant.of(ScopeType.T));
        admin.put(AUDIT_READ, Grant.of(ScopeType.T));
        admin.put(SUBSCRIPTION_READ, Grant.of(ScopeType.T));
        admin.put(SUBSCRIPTION_CANCEL_REQUEST, Grant.of(ScopeType.T));
        admin.put(SUPPORT_AUTHORIZE, Grant.of(ScopeType.T));
        m.put(EMPRESA_ADMIN, admin);

        // -------------------------------------------------------------- RRHH
        Map<Permission, Grant> rrhh = new EnumMap<>(Permission.class);
        rrhh.put(DIRECTORY_READ, Grant.of(ScopeType.ASSIGNED));
        rrhh.put(EMPLOYEE_MANAGE, Grant.of(ScopeType.ASSIGNED));
        rrhh.put(EMPLOYEE_CONTRACT_EDIT, Grant.of(ScopeType.ASSIGNED));
        rrhh.put(EMPLOYEE_ASSIGN, Grant.of(ScopeType.ASSIGNED));
        rrhh.put(EMPLOYEE_IMPORT, Grant.of(ScopeType.ASSIGNED));
        // RRHH invita trabajadores o resetea credenciales, no roles administrativos.
        rrhh.put(ROLE_GRANT, new Grant(ScopeType.ASSIGNED, false, false, false));
        rrhh.put(PIN_RESET, Grant.of(ScopeType.ASSIGNED));
        rrhh.put(ATTENDANCE_PUNCH, Grant.own());
        rrhh.put(ATTENDANCE_READ, Grant.of(ScopeType.ASSIGNED));
        rrhh.put(CORRECTION_REQUEST, Grant.of(ScopeType.ASSIGNED));
        rrhh.put(CORRECTION_APPROVE, Grant.of(ScopeType.ASSIGNED));   // RRHH si, por defecto
        rrhh.put(INCIDENT_RESOLVE, Grant.of(ScopeType.ASSIGNED));
        rrhh.put(SHIFT_TEMPLATE_MANAGE, Grant.of(ScopeType.ASSIGNED));
        rrhh.put(SHIFT_PUBLISH, Grant.of(ScopeType.ASSIGNED));
        rrhh.put(SHIFT_READ, Grant.of(ScopeType.ASSIGNED));
        rrhh.put(LEAVE_POLICY_CONFIGURE, Grant.delegated(ScopeType.ASSIGNED));
        rrhh.put(LEAVE_REQUEST_OWN, Grant.own());
        rrhh.put(LEAVE_APPROVE, Grant.of(ScopeType.ASSIGNED));        // RRHH si, por defecto
        rrhh.put(LEAVE_BALANCE_READ, Grant.of(ScopeType.ASSIGNED));
        rrhh.put(LEAVE_BALANCE_ADJUST, Grant.of(ScopeType.ASSIGNED));
        rrhh.put(REPORT_EXPORT_LEGAL, Grant.of(ScopeType.ASSIGNED));
        rrhh.put(REPORT_DOWNLOAD_OWN, Grant.own());
        rrhh.put(STATS_READ, Grant.of(ScopeType.ASSIGNED));
        rrhh.put(POLICY_SCHEDULE_CONFIGURE, Grant.delegated(ScopeType.ASSIGNED));
        rrhh.put(AUDIT_READ, Grant.delegated(ScopeType.ASSIGNED));
        m.put(RRHH, rrhh);

        // ------------------------------------------------ RESPONSABLE_CENTRO
        Map<Permission, Grant> resp = new EnumMap<>(Permission.class);
        resp.put(DIRECTORY_READ, Grant.of(ScopeType.C));
        resp.put(EMPLOYEE_ASSIGN, Grant.delegated(ScopeType.C));
        resp.put(PIN_RESET, Grant.delegated(ScopeType.C));
        resp.put(ATTENDANCE_PUNCH, Grant.own());
        resp.put(ATTENDANCE_READ, Grant.of(ScopeType.C));
        resp.put(CORRECTION_REQUEST, Grant.of(ScopeType.C));
        resp.put(CORRECTION_APPROVE, Grant.delegated(ScopeType.C));
        resp.put(INCIDENT_RESOLVE, Grant.of(ScopeType.C));
        resp.put(SHIFT_TEMPLATE_MANAGE, Grant.delegated(ScopeType.C));
        resp.put(SHIFT_PUBLISH, Grant.delegated(ScopeType.C));
        resp.put(SHIFT_READ, Grant.of(ScopeType.C));
        resp.put(LEAVE_REQUEST_OWN, Grant.own());
        resp.put(LEAVE_APPROVE, Grant.delegated(ScopeType.C));
        resp.put(LEAVE_BALANCE_READ, Grant.of(ScopeType.C));
        resp.put(REPORT_EXPORT_LEGAL, Grant.delegated(ScopeType.C));
        resp.put(REPORT_DOWNLOAD_OWN, Grant.own());
        resp.put(STATS_READ, Grant.of(ScopeType.C));
        m.put(RESPONSABLE_CENTRO, resp);

        // -------------------------------------------------------- SUPERVISOR
        Map<Permission, Grant> sup = new EnumMap<>(Permission.class);
        sup.put(DIRECTORY_READ, Grant.of(ScopeType.E));
        sup.put(ATTENDANCE_PUNCH, Grant.own());
        sup.put(ATTENDANCE_READ, Grant.of(ScopeType.E));
        sup.put(CORRECTION_REQUEST, Grant.of(ScopeType.E));
        sup.put(CORRECTION_APPROVE, Grant.delegated(ScopeType.E));
        sup.put(INCIDENT_RESOLVE, Grant.delegated(ScopeType.E));
        sup.put(SHIFT_READ, Grant.of(ScopeType.E));
        sup.put(LEAVE_REQUEST_OWN, Grant.own());
        sup.put(LEAVE_APPROVE, Grant.delegated(ScopeType.E));
        sup.put(LEAVE_BALANCE_READ, Grant.of(ScopeType.E));
        sup.put(REPORT_EXPORT_LEGAL, Grant.delegated(ScopeType.E));
        sup.put(REPORT_DOWNLOAD_OWN, Grant.own());
        sup.put(STATS_READ, Grant.of(ScopeType.E));
        m.put(SUPERVISOR, sup);

        // ------------------------------------------------------ PLANIFICADOR
        Map<Permission, Grant> plan = new EnumMap<>(Permission.class);
        plan.put(DIRECTORY_READ, Grant.of(ScopeType.ASSIGNED));
        plan.put(ATTENDANCE_PUNCH, Grant.own());
        plan.put(SHIFT_TEMPLATE_MANAGE, Grant.of(ScopeType.ASSIGNED));
        plan.put(SHIFT_PUBLISH, Grant.of(ScopeType.ASSIGNED));
        plan.put(SHIFT_READ, Grant.of(ScopeType.ASSIGNED));
        plan.put(LEAVE_REQUEST_OWN, Grant.own());
        // Ve disponibilidad, nunca el motivo de la ausencia (spec §5).
        plan.put(LEAVE_BALANCE_READ, Grant.delegated(ScopeType.ASSIGNED));
        plan.put(REPORT_DOWNLOAD_OWN, Grant.own());
        plan.put(STATS_READ, Grant.delegated(ScopeType.ASSIGNED));
        m.put(PLANIFICADOR, plan);

        // --------------------------------------------------------- TRABAJADOR
        Map<Permission, Grant> trab = new EnumMap<>(Permission.class);
        trab.put(DIRECTORY_READ, Grant.of(ScopeType.P));
        trab.put(PIN_RESET, new Grant(ScopeType.P, false, true, true));  // auth reforzada
        trab.put(ATTENDANCE_PUNCH, Grant.own());
        trab.put(ATTENDANCE_READ, Grant.of(ScopeType.P));
        trab.put(CORRECTION_REQUEST, Grant.of(ScopeType.P));
        trab.put(SHIFT_READ, Grant.of(ScopeType.P));
        trab.put(LEAVE_REQUEST_OWN, Grant.own());
        trab.put(LEAVE_BALANCE_READ, Grant.of(ScopeType.P));
        trab.put(REPORT_EXPORT_LEGAL, Grant.of(ScopeType.P));
        trab.put(REPORT_DOWNLOAD_OWN, Grant.own());
        trab.put(STATS_READ, Grant.of(ScopeType.P));
        m.put(TRABAJADOR, trab);

        // ------------------------------------- ASESORIA / RLT / AUDITOR (A)
        Map<Permission, Grant> tercero = new EnumMap<>(Permission.class);
        tercero.put(ATTENDANCE_READ, Grant.of(ScopeType.A));
        tercero.put(REPORT_EXPORT_LEGAL, Grant.of(ScopeType.A));
        m.put(ASESORIA_EXTERNA, tercero);
        m.put(RLT, tercero);
        m.put(AUDITOR_INSPECCION, tercero);

        // --------------------------------------------------- DIRECCION_LECTURA
        Map<Permission, Grant> dir = new EnumMap<>(Permission.class);
        dir.put(STATS_READ, Grant.of(ScopeType.ASSIGNED));   // solo agregados
        m.put(DIRECCION_LECTURA, dir);

        // PERSONALIZADO: sin permisos implicitos. Los suyos vienen de custom_role
        // y nunca pueden incluir permisos reservados.
        m.put(PERSONALIZADO, Map.of());

        return m;
    }
}
