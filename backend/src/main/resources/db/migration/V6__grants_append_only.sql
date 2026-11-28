-- Jornada Local · V6 · privilegios del rol de aplicacion.
-- La inmutabilidad del evento original se impone con privilegios de tabla, no
-- confiando en el codigo: el rol de runtime no tiene UPDATE ni DELETE sobre los
-- registros legales. Ver docs/DECISIONES.md D-005.

do $$
begin
  if not exists (select 1 from pg_roles where rolname = 'jornada_app') then
    raise exception
      'Falta el rol jornada_app. Aprovisiona la BD con scripts/db-local.sh provision '
      '(o aprovisionar-bd.ps1) antes de migrar: la aplicacion nunca usa el rol propietario.';
  end if;
end;
$$;

grant usage on schema public, app to jornada_app;
grant execute on function app.current_tenant() to jornada_app;

-- Por defecto: lectura/escritura ordinaria en el resto del modelo.
grant select, insert, update, delete on all tables in schema public to jornada_app;
grant usage, select on all sequences in schema public to jornada_app;

-- APPEND-ONLY: se retira la capacidad de alterar o borrar registros legales.
revoke update, delete on punch_event          from jornada_app;
revoke update, delete on punch_attempt        from jornada_app;
revoke update, delete on correction_decision  from jornada_app;
revoke update, delete on correction_effect    from jornada_app;
revoke update, delete on audit_event          from jornada_app;
revoke update, delete on leave_balance_entry  from jornada_app;
revoke update, delete on platform_audit       from jornada_app;

-- La aplicacion no borra tablas de licencia ni de retencion; solo la plataforma
-- (rol propietario, operacion privilegiada y auditada) puede hacerlo.
revoke delete on plan, plan_version, tenant, retention_hold from jornada_app;

-- Objetos futuros heredan el patron por defecto (menos los append-only, que se
-- ajustan en su propia migracion cuando se creen).
alter default privileges in schema public
  grant select, insert, update, delete on tables to jornada_app;
alter default privileges in schema public
  grant usage, select on sequences to jornada_app;

comment on table punch_event is
  'Evento original de fichaje. APPEND-ONLY: el rol de aplicacion solo tiene INSERT/SELECT. '
  'No es inmutabilidad absoluta frente a un administrador de infraestructura.';
