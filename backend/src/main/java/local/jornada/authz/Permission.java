package local.jornada.authz;

/**
 * Catalogo de permisos con codigo estable. Cada fila de la matriz operativa
 * (spec §5) es un permiso; la UI no participa en la decision.
 */
public enum Permission {
    DIRECTORY_READ("directory.read"),
    EMPLOYEE_MANAGE("employee.manage"),
    EMPLOYEE_CONTRACT_EDIT("employee.contract.edit"),
    EMPLOYEE_ASSIGN("employee.assign"),
    EMPLOYEE_IMPORT("employee.import"),
    CENTER_CONFIGURE("center.configure"),
    ROLE_GRANT("role.grant"),
    DEVICE_MANAGE("device.manage"),
    PIN_RESET("pin.reset"),
    ATTENDANCE_PUNCH("attendance.punch"),
    ATTENDANCE_READ("attendance.read"),
    CORRECTION_REQUEST("correction.request"),
    CORRECTION_APPROVE("correction.approve"),
    INCIDENT_RESOLVE("incident.resolve"),
    /** Reservado: siempre denegado, para cualquier rol y plan. */
    PUNCH_EDIT_ORIGINAL("punch.edit_original"),
    SHIFT_TEMPLATE_MANAGE("shift.template.manage"),
    SHIFT_PUBLISH("shift.publish"),
    SHIFT_READ("shift.read"),
    LEAVE_POLICY_CONFIGURE("leave.policy.configure"),
    LEAVE_REQUEST_OWN("leave.request_own"),
    LEAVE_APPROVE("leave.approve"),
    LEAVE_BALANCE_READ("leave.balance.read"),
    LEAVE_BALANCE_ADJUST("leave.balance.adjust"),
    REPORT_EXPORT_LEGAL("report.export_legal"),
    REPORT_DOWNLOAD_OWN("report.download_own"),
    STATS_READ("stats.read"),
    POLICY_SCHEDULE_CONFIGURE("policy.schedule.configure"),
    AUDIT_READ("audit.read"),
    SUBSCRIPTION_READ("subscription.read"),
    SUBSCRIPTION_CANCEL_REQUEST("subscription.cancel_request"),
    SUPPORT_AUTHORIZE("support.authorize");

    private final String code;

    Permission(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }

    /** Permisos que ningun rol ni rol personalizado puede obtener nunca. */
    public boolean reserved() {
        return this == PUNCH_EDIT_ORIGINAL;
    }
}
