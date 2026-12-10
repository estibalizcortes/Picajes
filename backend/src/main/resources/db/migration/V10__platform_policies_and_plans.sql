-- Jornada Local · V10 · acceso de plataforma a licencias y catalogo inicial de planes.
--
-- Defecto corregido de V5: el bucle de RLS activo `tenant_isolation` en TODA tabla
-- con columna tenant_id, incluidas subscription y billing_entry, que son datos de
-- PLATAFORMA. Consecuencias: la propietaria del SaaS no podia verlas entre empresas,
-- y un contexto de empresa podia ESCRIBIR su propia suscripcion.
--
-- Correccion: la empresa solo LEE lo suyo; la escritura y la vista global exigen el
-- contexto de plataforma, que la aplicacion fija solo tras comprobar un rol de
-- plataforma (tabla platform_role). Los datos laborales no se ven afectados.

create or replace function app.is_platform() returns boolean
language plpgsql stable as $$
begin
  return coalesce(current_setting('app.platform', true), '') = 'on';
end;
$$;

grant execute on function app.is_platform() to jornada_app;

drop policy tenant_isolation on subscription;
drop policy tenant_isolation on billing_entry;

create policy tenant_read on subscription for select using (tenant_id = app.current_tenant());
create policy tenant_read on billing_entry for select using (tenant_id = app.current_tenant());

create policy platform_all on subscription
  using (app.is_platform()) with check (app.is_platform());
create policy platform_all on billing_entry
  using (app.is_platform()) with check (app.is_platform());

-- La empresa autoriza al soporte (insert/revoke); la plataforma ve las concesiones.
create policy platform_read on support_grant for select using (app.is_platform());

-- ----------------------------------------------------------------- planes (spec §7)
-- Precios orientativos sin IVA. El owner puede crear versiones futuras sin alterar
-- las contratadas: cada suscripcion apunta a una plan_version concreta (LIC-07).
insert into plan (id, code, name) values
  ('00000000-0000-4000-8000-0000000000a1', 'ESENCIAL',    'Esencial'),
  ('00000000-0000-4000-8000-0000000000a2', 'PROFESIONAL', 'Profesional'),
  ('00000000-0000-4000-8000-0000000000a3', 'EMPRESA',     'Empresa');

insert into plan_version (id, plan_id, version_no, price_cents, max_active_employees,
                          max_active_centers, max_terminals_per_center, modules, effective_from) values
  ('00000000-0000-4000-8000-0000000000b1', '00000000-0000-4000-8000-0000000000a1', 1, 2500, 15, 1, 1,
   '["FICHAJE","HISTORIAL","CORRECCIONES","EXPORT_LEGAL","QUIOSCO"]', date '2026-01-01'),
  ('00000000-0000-4000-8000-0000000000b2', '00000000-0000-4000-8000-0000000000a2', 1, 6000, 50, 3, 3,
   '["FICHAJE","HISTORIAL","CORRECCIONES","EXPORT_LEGAL","QUIOSCO","TURNOS","VACACIONES","BOLSA","INFORMES_AVANZADOS"]',
   date '2026-01-01'),
  ('00000000-0000-4000-8000-0000000000b3', '00000000-0000-4000-8000-0000000000a3', 1, 12000, 200, 10, 5,
   '["FICHAJE","HISTORIAL","CORRECCIONES","EXPORT_LEGAL","QUIOSCO","TURNOS","VACACIONES","BOLSA","INFORMES_AVANZADOS","ROLES_PERSONALIZADOS","MULTICENTRO_AVANZADO","INFORMES_AGREGADOS"]',
   date '2026-01-01');
