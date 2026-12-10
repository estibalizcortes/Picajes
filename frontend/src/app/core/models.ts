/** Tipos que reflejan los DTO del backend. */
export type Role =
  | 'EMPRESA_ADMIN' | 'RRHH' | 'RESPONSABLE_CENTRO' | 'SUPERVISOR' | 'PLANIFICADOR' | 'TRABAJADOR'
  | 'ASESORIA_EXTERNA' | 'RLT' | 'AUDITOR_INSPECCION' | 'DIRECCION_LECTURA' | 'PERSONALIZADO';

export interface Membership { tenantId: string; name: string; roles: Role[]; employeeLinked: boolean; }
export interface SessionDto {
  authenticated: boolean; username: string | null; mfa: boolean; csrfToken: string | null; memberships: Membership[];
}

export interface Page<T> { items: T[]; page: number; size: number; total: number; }
export interface ApiError { code: string; message: string; correlationId?: string; details?: Record<string, unknown>;
  fieldErrors?: { field: string; code: string }[]; }

export interface Center { id: string; code: string; name: string; tz: string; status: string; }
export interface Team { id: string; centerId: string; centerName: string; name: string; status: string; }
export interface EmployeeSummary { id: string; code: string; displayName: string; status: string; centerId: string | null;
  centerName: string | null; teamId: string | null; teamName: string | null; hasAccount: boolean; }
export interface EmploymentPeriod { id: string; startDate: string; endDateExcl: string | null; endReason: string | null; }
export interface EmployeeDetail { summary: EmployeeSummary; weeklyMinutes: number | null; modality: string | null;
  periods: EmploymentPeriod[]; }

export interface EventView { id: string; employeeId: string; employeeName: string; action: Action; at: string; tz: string;
  source: string; centerId: string; centerName: string; }
export type Action = 'ENTRADA' | 'INICIO_PAUSA' | 'FIN_PAUSA' | 'SALIDA';
export type AttendanceState = 'FUERA' | 'TRABAJANDO' | 'PAUSA';
export interface CenterRef { id: string; name: string; tz: string; }
export interface MeView { employeeId: string; employeeName: string; state: AttendanceState; lastEvent: EventView | null;
  openCenterId: string | null; centers: CenterRef[]; workedSecondsToday: number; nextActions: Action[]; serverTime: string; }
export interface PunchResponse { eventId: string; state: AttendanceState; occurredAt: string; centerTz: string;
  reference: string; lastEventId: string; version: number; }
export interface SessionView { start: string; end: string | null; open: boolean; workedSeconds: number;
  unpaidBreakSeconds: number; paidBreakSeconds: number; centerId: string; centerName: string; tz: string; }
export interface DayView { date: string; sessions: SessionView[]; workedSeconds: number; events: EventView[]; }
export interface HistoryView { employeeId: string; employeeName: string; from: string; to: string; days: DayView[];
  totalSeconds: number; provisional: boolean; warnings: string[]; }

export interface Dashboard { computedAt: string; activeEmployees: number; working: number; onBreak: number;
  anomalousOpen: number; openThresholdHours: number; pendingRequests: number; licenseStatus: string | null;
  licenseWarning: string | null; }
export interface Subscription { planCode: string; status: string; storedStatus: string; validUntil: string | null;
  graceUntil: string | null; maxEmployees: number; activeEmployees: number; maxCenters: number; activeCenters: number;
  maxTerminalsPerCenter: number; features: string[]; message: string | null; }

export interface RoleView { id: string; role: Role; scopeType: string; scopeId: string | null; validFrom: string;
  validToExcl: string | null; }
export interface UserView { membershipId: string; username: string; employeeId: string | null; employeeName: string | null;
  status: string; roles: RoleView[]; }
export interface AccountCreated { membershipId: string; username: string; temporaryPassword: string; }
export interface ImportPreview { valid: boolean; rows: number; errors: { row: number; field: string; code: string }[];
  activeEmployees: number; maxActiveEmployees: number; exceedsQuota: boolean; }
export interface PlanView { code: string; name: string; priceCents: number; maxEmployees: number; maxCenters: number;
  maxTerminalsPerCenter: number; features: string[]; }
