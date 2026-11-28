-- Jornada Local · V4 · cuadrantes, ausencias, notificaciones, informes, auditoria.
-- Esquema completo para que el ER sea coherente; la logica de fases 5-6 llegara
-- despues. Ninguna tabla aqui tiene todavia endpoints de usuario.

-- ------------------------------------------------------------------ festivos
create table holiday_calendar (
  tenant_id  uuid not null references tenant (id),
  id         uuid not null,
  name       text not null,
  primary key (tenant_id, id),
  constraint holiday_calendar_uk unique (tenant_id, name)
);

create table holiday_date (
  tenant_id    uuid not null references tenant (id),
  id           uuid not null,
  calendar_id  uuid not null,
  day          date not null,
  label        text,
  primary key (tenant_id, id),
  foreign key (tenant_id, calendar_id) references holiday_calendar (tenant_id, id),
  constraint holiday_date_uk unique (tenant_id, calendar_id, day)
);

-- ----------------------------------------------------------------- cuadrantes
create table shift_template (
  tenant_id        uuid not null references tenant (id),
  id               uuid not null,
  center_id        uuid not null,
  label            text not null,
  start_local_time time not null,
  end_local_time   time not null,
  end_day_offset   smallint not null default 0 check (end_day_offset in (0,1)),
  breaks           jsonb not null default '[]'::jsonb,
  cycle_weeks      smallint not null default 1 check (cycle_weeks between 1 and 8),
  status           text not null default 'ACTIVA' check (status in ('ACTIVA','ARCHIVADA')),
  primary key (tenant_id, id),
  foreign key (tenant_id, center_id) references center (tenant_id, id),
  constraint shift_template_uk unique (tenant_id, center_id, label)
);

create table shift_assignment (
  tenant_id     uuid not null references tenant (id),
  id            uuid not null,
  employee_id   uuid not null,
  template_id   uuid,
  center_id     uuid not null,
  starts_at     timestamptz not null,     -- instante explicito: resuelve DST (spec §9.2)
  ends_at       timestamptz not null,
  local_date    date not null,
  status        text not null default 'BORRADOR'
                check (status in ('BORRADOR','PUBLICADO','SUSTITUIDO','CANCELADO')),
  version       integer not null default 1,
  published_at  timestamptz,
  published_by  uuid references identity (id),
  primary key (tenant_id, id),
  foreign key (tenant_id, employee_id) references employee (tenant_id, id),
  foreign key (tenant_id, template_id) references shift_template (tenant_id, id),
  foreign key (tenant_id, center_id) references center (tenant_id, id),
  constraint shift_assignment_duration check (ends_at > starts_at)
);
create index shift_assignment_employee_ix on shift_assignment (tenant_id, employee_id, starts_at);
-- Solape entre asignaciones vigentes del mismo empleado: rechazado por el motor.
alter table shift_assignment add constraint shift_assignment_no_overlap
  exclude using gist (
    tenant_id with =,
    employee_id with =,
    tstzrange(starts_at, ends_at, '[)') with &&
  ) where (status in ('BORRADOR','PUBLICADO'));

-- -------------------------------------------------------- ausencias y saldos
create table leave_type (
  tenant_id        uuid not null references tenant (id),
  id               uuid not null,
  code             text not null check (code in ('VACACIONES','PERMISO_RETRIBUIDO',
                   'PERMISO_NO_RETRIBUIDO','AUSENCIA_JUSTIFICADA','OTRA')),
  name             text not null,
  consumes_balance boolean not null default true,
  unit             text not null check (unit in ('DIAS_LABORABLES','DIAS_NATURALES','MINUTOS')),
  requires_approval boolean not null default true,
  allows_fraction  boolean not null default false,
  primary key (tenant_id, id),
  constraint leave_type_uk unique (tenant_id, code)
);

create table leave_policy_version (
  tenant_id        uuid not null references tenant (id),
  id               uuid not null,
  leave_type_id    uuid not null,
  effective_from   date not null,
  entitlement      numeric(10,4) not null check (entitlement >= 0),
  accrual_period   text not null check (accrual_period in ('ANUAL','MENSUAL')),
  prorate_on_hire  boolean not null default true,
  carryover_limit  numeric(10,4),
  carryover_expires_on text,              -- MM-DD
  primary key (tenant_id, id),
  foreign key (tenant_id, leave_type_id) references leave_type (tenant_id, id),
  constraint leave_policy_version_uk unique (tenant_id, leave_type_id, effective_from)
);

-- Libro mayor de saldo. Nunca se edita un saldo a mano: se asienta un movimiento.
create table leave_balance_entry (
  tenant_id      uuid not null references tenant (id),
  id             uuid not null,
  employee_id    uuid not null,
  leave_type_id  uuid not null,
  entry_kind     text not null check (entry_kind in ('DEVENGO','CONSUMO','AJUSTE','REVERSION','ARRASTRE')),
  amount         numeric(10,4) not null,     -- en la unidad del tipo; nunca float
  period_year    integer not null,
  idempotency_key text not null,
  reason         text,
  request_id     uuid,
  created_by     uuid references identity (id),
  created_at     timestamptz not null default now(),
  primary key (tenant_id, id),
  foreign key (tenant_id, employee_id) references employee (tenant_id, id),
  foreign key (tenant_id, leave_type_id) references leave_type (tenant_id, id),
  constraint leave_balance_entry_uk unique (tenant_id, idempotency_key),
  constraint leave_balance_adjust_reason check (
    entry_kind not in ('AJUSTE','REVERSION') or length(btrim(coalesce(reason,''))) >= 3)
);
create index leave_balance_lookup_ix on leave_balance_entry (tenant_id, employee_id, leave_type_id, period_year);

create table leave_request (
  tenant_id      uuid not null references tenant (id),
  id             uuid not null,
  employee_id    uuid not null,
  leave_type_id  uuid not null,
  start_date     date not null,
  end_date_excl  date not null,
  fraction       numeric(6,4),
  note           text,                       -- limitado; prohibido dato medico
  status         text not null default 'PENDIENTE'
                 check (status in ('PENDIENTE','APROBADA','RECHAZADA','CANCELADA')),
  decided_by     uuid references identity (id),
  decided_at     timestamptz,
  decision_note  text,
  created_at     timestamptz not null default now(),
  primary key (tenant_id, id),
  foreign key (tenant_id, employee_id) references employee (tenant_id, id),
  foreign key (tenant_id, leave_type_id) references leave_type (tenant_id, id),
  constraint leave_request_order check (end_date_excl > start_date)
);
alter table leave_request add constraint leave_request_no_overlap
  exclude using gist (
    tenant_id with =,
    employee_id with =,
    daterange(start_date, end_date_excl, '[)') with &&
  ) where (status in ('PENDIENTE','APROBADA'));

-- ----------------------------------------------- notificaciones y outbox
create table notification (
  tenant_id    uuid not null references tenant (id),
  id           uuid not null,
  identity_id  uuid not null references identity (id),
  kind         text not null,
  subject      text not null,               -- sin datos sensibles
  body         text,
  resource_ref text,
  created_at   timestamptz not null default now(),
  read_at      timestamptz,
  critical     boolean not null default false,
  primary key (tenant_id, id)
);
create index notification_inbox_ix on notification (tenant_id, identity_id, created_at desc);

create table outbox (
  tenant_id      uuid not null references tenant (id),
  id             uuid not null,
  topic          text not null,
  payload        jsonb not null,
  dedup_key      text not null,
  status         text not null default 'PENDIENTE'
                 check (status in ('PENDIENTE','ENVIADO','ERROR')),
  attempts       integer not null default 0,
  next_attempt_at timestamptz not null default now(),
  last_error     text,
  created_at     timestamptz not null default now(),
  sent_at        timestamptz,
  primary key (tenant_id, id),
  constraint outbox_dedup_uk unique (tenant_id, topic, dedup_key)
);
create index outbox_pending_ix on outbox (status, next_attempt_at) where status <> 'ENVIADO';

-- --------------------------------------------------------------- informes
create table report_job (
  tenant_id     uuid not null references tenant (id),
  id            uuid not null,
  requested_by  uuid not null references identity (id),
  report_code   text not null,
  format        text not null check (format in ('PDF','CSV','XLSX')),
  scope         jsonb not null,            -- ambito y filtros autorizados al crear
  status        text not null default 'QUEUED'
                check (status in ('QUEUED','RUNNING','READY','FAILED','EXPIRED')),
  file_path     text,
  file_sha256   text,
  row_count     bigint,
  created_at    timestamptz not null default now(),
  finished_at   timestamptz,
  expires_at    timestamptz,
  error_code    text,
  primary key (tenant_id, id),
  foreign key (tenant_id, requested_by) references membership (tenant_id, identity_id)
    deferrable initially deferred
);
create index report_job_status_ix on report_job (tenant_id, status, created_at);

-- -------------------------------------------- auditoria y retencion legal
-- Append-only (V6 retira UPDATE/DELETE). Separada de los logs tecnicos.
create table audit_event (
  tenant_id       uuid not null references tenant (id),
  id             bigserial,
  occurred_at     timestamptz not null default now(),
  actor_identity_id uuid references identity (id),
  actor_device_id uuid,
  action          text not null,
  resource_type   text,
  resource_id     text,
  before_state    jsonb,
  after_state     jsonb,
  reason          text,
  result          text not null check (result in ('OK','DENEGADO','ERROR')),
  correlation_id  text,
  primary key (tenant_id, id)
);
create index audit_event_lookup_ix on audit_event (tenant_id, occurred_at desc);

create table retention_hold (
  tenant_id    uuid not null references tenant (id),
  id           uuid not null,
  scope        jsonb not null,
  reason       text not null,
  created_by   uuid not null references identity (id),
  created_at   timestamptz not null default now(),
  released_at  timestamptz,
  released_by  uuid references identity (id),
  primary key (tenant_id, id)
);

-- Tickets de soporte. Texto sin datos sensibles (responsabilidad de UI + revision).
create table support_ticket (
  tenant_id    uuid not null references tenant (id),
  id           uuid not null,
  opened_by    uuid not null references identity (id),
  subject      text not null,
  category     text not null,
  status       text not null default 'ABIERTO'
               check (status in ('ABIERTO','EN_CURSO','RESUELTO','CERRADO')),
  created_at   timestamptz not null default now(),
  closed_at    timestamptz,
  primary key (tenant_id, id)
);

create table support_ticket_message (
  tenant_id   uuid not null references tenant (id),
  id          uuid not null,
  ticket_id   uuid not null,
  author_id   uuid not null references identity (id),
  body        text not null,
  created_at  timestamptz not null default now(),
  primary key (tenant_id, id),
  foreign key (tenant_id, ticket_id) references support_ticket (tenant_id, id)
);
