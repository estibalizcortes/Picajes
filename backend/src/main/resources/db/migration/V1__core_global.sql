-- Jornada Local · V1 · esquema de aplicación y tablas globales de plataforma.
-- Los ROLES de base de datos NO se crean aquí: requieren superusuario y los
-- aprovisiona scripts/db-local.sh (o el equivalente .ps1). Ver docs/DECISIONES.md D-002.

create schema if not exists app;

-- Tenant activo de la petición. Devuelve NULL si no está fijado (=> RLS deniega)
-- y falla con error controlado si el formato no es un UUID. Ver D-004.
create or replace function app.current_tenant() returns uuid
language plpgsql stable as $$
declare v text;
begin
  v := current_setting('app.current_tenant', true);
  if v is null or v = '' then
    return null;
  end if;
  return v::uuid;
end;
$$;

comment on function app.current_tenant() is
  'Tenant de la transaccion actual. NULL => las politicas RLS no devuelven filas.';

-- ---------------------------------------------------------------- identidades
create table identity (
  id              uuid primary key,
  username        text        not null,
  email           text,
  email_verified  boolean     not null default false,
  mfa_enrolled    boolean     not null default false,
  status          text        not null default 'ACTIVA'
                  check (status in ('ACTIVA','SUSPENDIDA','BAJA')),
  created_at      timestamptz not null default now(),
  updated_at      timestamptz not null default now(),
  constraint identity_username_uk unique (username),
  constraint identity_username_fmt check (username = lower(username) and length(username) between 3 and 64)
);
create unique index identity_email_uk on identity (lower(email)) where email is not null;

-- ------------------------------------------------------------------- empresas
create table tenant (
  id               uuid primary key,
  legal_name       text        not null,
  commercial_name  text        not null,
  contact_email    text,
  contact_phone    text,
  default_tz       text        not null default 'Europe/Madrid',
  status           text        not null default 'ACTIVA'
                   check (status in ('ACTIVA','SUSPENDIDA','FINALIZADA')),
  created_at       timestamptz not null default now(),
  closed_at        timestamptz
);

-- --------------------------------------------------------- planes y licencias
create table plan (
  id          uuid primary key,
  code        text not null unique check (code in ('ESENCIAL','PROFESIONAL','EMPRESA')),
  name        text not null,
  created_at  timestamptz not null default now()
);

create table plan_version (
  id                        uuid primary key,
  plan_id                   uuid not null references plan (id),
  version_no                integer not null check (version_no > 0),
  price_cents               bigint  not null check (price_cents >= 0),  -- sin IVA, EUR
  max_active_employees      integer not null check (max_active_employees > 0),
  max_active_centers        integer not null check (max_active_centers > 0),
  max_terminals_per_center  integer not null check (max_terminals_per_center > 0),
  modules                   jsonb   not null default '[]'::jsonb,
  effective_from            date    not null,
  created_at                timestamptz not null default now(),
  constraint plan_version_uk unique (plan_id, version_no)
);

create table subscription (
  id                  uuid primary key,
  tenant_id           uuid not null references tenant (id),
  plan_version_id     uuid not null references plan_version (id),
  status              text not null
                      check (status in ('TRIAL','ACTIVE','GRACE','RESTRICTED','CANCELLED')),
  trial_start_on      date,
  trial_end_on        date,
  period_end_on       date,
  grace_end_on        date,
  cancelled_on        date,
  handover_confirmed  boolean not null default false,
  created_at          timestamptz not null default now(),
  updated_at          timestamptz not null default now(),
  constraint subscription_tenant_uk unique (tenant_id)
);

create table billing_entry (
  id            uuid primary key,
  tenant_id     uuid not null references tenant (id),
  period_start  date not null,
  period_end    date not null,
  amount_cents  bigint not null check (amount_cents >= 0),
  vat_rate_bp   integer not null check (vat_rate_bp between 0 and 10000), -- puntos base
  reference     text not null,
  status        text not null check (status in ('PENDIENTE','COBRADO','ANULADO')),
  created_at    timestamptz not null default now(),
  constraint billing_entry_period check (period_end >= period_start)
);

-- --------------------------------------------------------- roles de plataforma
create table platform_role (
  identity_id  uuid not null references identity (id),
  role_code    text not null
               check (role_code in ('PLATAFORMA_OWNER','PLATAFORMA_BILLING','PLATAFORMA_SUPPORT')),
  granted_at   timestamptz not null default now(),
  revoked_at   timestamptz,
  primary key (identity_id, role_code)
);

create table platform_audit (
  id                 bigserial primary key,
  occurred_at        timestamptz not null default now(),
  actor_identity_id  uuid references identity (id),
  action             text not null,
  resource_type      text,
  resource_id        text,
  tenant_id          uuid references tenant (id),
  before_state       jsonb,
  after_state        jsonb,
  reason             text,
  result             text not null check (result in ('OK','DENEGADO','ERROR')),
  correlation_id     text
);

-- Acceso técnico temporal de soporte, consentido por la empresa. Spec §6.6.
create table support_grant (
  id                   uuid primary key,
  tenant_id            uuid not null references tenant (id),
  support_identity_id  uuid not null references identity (id),
  scope                jsonb not null,
  reason               text not null,
  authorized_by        uuid not null references identity (id),
  granted_at           timestamptz not null default now(),
  expires_at           timestamptz not null,
  revoked_at           timestamptz,
  constraint support_grant_max_60min check (expires_at <= granted_at + interval '60 minutes')
);

-- Lead comercial de la landing privada. No es dato laboral.
create table commercial_lead (
  id             uuid primary key,
  company_name   text not null,
  contact_name   text not null,
  contact_email  text not null,
  notes          text,
  status         text not null default 'NUEVO'
                 check (status in ('NUEVO','CONTACTADO','DESCARTADO','CONVERTIDO')),
  created_at     timestamptz not null default now()
);
