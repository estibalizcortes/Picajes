-- Jornada Local · V2 · plantilla, centros, equipos, membresias y roles.
-- Toda tabla de empresa: tenant_id obligatorio, PK compuesta (tenant_id, id) y
-- FK compuestas, para que una referencia cruzada entre empresas sea imposible
-- en el motor, no solo improbable en el codigo. Ver D-006.

create table center (
  tenant_id   uuid not null references tenant (id),
  id          uuid not null,
  code        text not null,
  name        text not null,
  tz          text not null default 'Europe/Madrid',
  status      text not null default 'ACTIVO' check (status in ('ACTIVO','ARCHIVADO')),
  created_at  timestamptz not null default now(),
  primary key (tenant_id, id),
  constraint center_code_uk unique (tenant_id, code)
);
create index center_tenant_ix on center (tenant_id) where status = 'ACTIVO';

create table team (
  tenant_id   uuid not null,
  id          uuid not null,
  center_id   uuid not null,
  name        text not null,
  status      text not null default 'ACTIVO' check (status in ('ACTIVO','ARCHIVADO')),
  created_at  timestamptz not null default now(),
  primary key (tenant_id, id),
  foreign key (tenant_id, center_id) references center (tenant_id, id),
  constraint team_name_uk unique (tenant_id, center_id, name)
);
create index team_center_ix on team (tenant_id, center_id);

create table employee (
  tenant_id      uuid not null references tenant (id),
  id             uuid not null,
  employee_code  text not null,
  display_name   text not null,
  status         text not null default 'ACTIVO' check (status in ('ACTIVO','BAJA')),
  created_at     timestamptz not null default now(),
  updated_at     timestamptz not null default now(),
  primary key (tenant_id, id),
  constraint employee_code_uk unique (tenant_id, employee_code)
);
-- El cupo de plan cuenta empleados ACTIVO una sola vez (spec §7).
create index employee_active_ix on employee (tenant_id) where status = 'ACTIVO';

-- Periodos de empleo: inicio inclusivo, fin exclusivo. Sin solapes por empleado.
create table employment_period (
  tenant_id      uuid not null,
  id             uuid not null,
  employee_id    uuid not null,
  start_date     date not null,
  end_date_excl  date,
  end_reason     text,
  created_at     timestamptz not null default now(),
  primary key (tenant_id, id),
  foreign key (tenant_id, employee_id) references employee (tenant_id, id),
  constraint employment_period_order check (end_date_excl is null or end_date_excl > start_date)
);
-- Invariante "sin solapes" delegada al motor con un indice de exclusion.
create extension if not exists btree_gist;
alter table employment_period add constraint employment_period_no_overlap
  exclude using gist (
    tenant_id with =,
    employee_id with =,
    daterange(start_date, end_date_excl, '[)') with &&
  );

create table contract_schedule_version (
  tenant_id            uuid not null,
  id                   uuid not null,
  employee_id          uuid not null,
  effective_from       date not null,
  weekly_minutes       integer,          -- NULL = sin horario fijo (previstas del cuadrante)
  modality             text not null default 'PRESENCIAL'
                       check (modality in ('PRESENCIAL','TELETRABAJO','MIXTA')),
  weekly_distribution  jsonb,
  break_paid_default   boolean not null default false,
  tz                   text not null default 'Europe/Madrid',
  center_id            uuid,
  created_at           timestamptz not null default now(),
  created_by           uuid,
  primary key (tenant_id, id),
  foreign key (tenant_id, employee_id) references employee (tenant_id, id),
  foreign key (tenant_id, center_id) references center (tenant_id, id),
  constraint csv_weekly_minutes check (weekly_minutes is null or weekly_minutes between 0 and 10080),
  constraint csv_effective_uk unique (tenant_id, employee_id, effective_from)
);

create table center_assignment (
  tenant_id      uuid not null,
  id             uuid not null,
  employee_id    uuid not null,
  center_id      uuid not null,
  from_date      date not null,
  to_date_excl   date,
  primary key (tenant_id, id),
  foreign key (tenant_id, employee_id) references employee (tenant_id, id),
  foreign key (tenant_id, center_id) references center (tenant_id, id),
  constraint center_assignment_order check (to_date_excl is null or to_date_excl > from_date)
);
create index center_assignment_lookup_ix on center_assignment (tenant_id, center_id, from_date);

create table team_assignment (
  tenant_id     uuid not null,
  id            uuid not null,
  employee_id   uuid not null,
  team_id       uuid not null,
  from_date     date not null,
  to_date_excl  date,
  primary key (tenant_id, id),
  foreign key (tenant_id, employee_id) references employee (tenant_id, id),
  foreign key (tenant_id, team_id) references team (tenant_id, id),
  constraint team_assignment_order check (to_date_excl is null or to_date_excl > from_date)
);
create index team_assignment_lookup_ix on team_assignment (tenant_id, team_id, from_date);

-- Una identidad humana puede tener membresia en varias empresas. La membresia
-- puede, o no, vincularse a un empleado del mismo tenant (spec §3).
create table membership (
  tenant_id     uuid not null references tenant (id),
  id            uuid not null,
  identity_id   uuid not null references identity (id),
  employee_id   uuid,
  status        text not null default 'ACTIVA' check (status in ('ACTIVA','REVOCADA')),
  created_at    timestamptz not null default now(),
  revoked_at    timestamptz,
  primary key (tenant_id, id),
  foreign key (tenant_id, employee_id) references employee (tenant_id, id),
  constraint membership_identity_uk unique (tenant_id, identity_id)
);
create unique index membership_employee_uk on membership (tenant_id, employee_id)
  where employee_id is not null and status = 'ACTIVA';

create table custom_role (
  tenant_id    uuid not null references tenant (id),
  id           uuid not null,
  name         text not null,
  permissions  jsonb not null default '[]'::jsonb,
  created_at   timestamptz not null default now(),
  primary key (tenant_id, id),
  constraint custom_role_name_uk unique (tenant_id, name)
);

-- Rol + ambito. scope_type: T empresa, C centro, E equipo, P propio, A autorizado.
create table role_assignment (
  tenant_id       uuid not null references tenant (id),
  id              uuid not null,
  membership_id   uuid not null,
  role_code       text not null,
  custom_role_id  uuid,
  scope_type      text not null check (scope_type in ('T','C','E','P','A')),
  scope_id        uuid,
  valid_from      date not null default current_date,
  valid_to_excl   date,
  granted_by      uuid references identity (id),
  granted_at      timestamptz not null default now(),
  revoked_at      timestamptz,
  primary key (tenant_id, id),
  foreign key (tenant_id, membership_id) references membership (tenant_id, id),
  foreign key (tenant_id, custom_role_id) references custom_role (tenant_id, id),
  constraint role_assignment_scope check (
    (scope_type in ('T','P') and scope_id is null) or
    (scope_type in ('C','E','A') and scope_id is not null)),
  constraint role_assignment_role check (
    role_code in ('EMPRESA_ADMIN','RRHH','RESPONSABLE_CENTRO','SUPERVISOR','PLANIFICADOR',
                  'TRABAJADOR','ASESORIA_EXTERNA','RLT','AUDITOR_INSPECCION',
                  'DIRECCION_LECTURA','PERSONALIZADO'))
);
create index role_assignment_membership_ix on role_assignment (tenant_id, membership_id)
  where revoked_at is null;

-- Delegacion explicita de permisos sensibles (aprobar, exportar, publicar). Spec §5.
create table approval_delegation (
  tenant_id        uuid not null references tenant (id),
  id               uuid not null,
  membership_id    uuid not null,
  permission_code  text not null,
  scope_type       text not null check (scope_type in ('T','C','E')),
  scope_id         uuid,
  granted_by       uuid not null references identity (id),
  granted_at       timestamptz not null default now(),
  revoked_at       timestamptz,
  primary key (tenant_id, id),
  foreign key (tenant_id, membership_id) references membership (tenant_id, id)
);
