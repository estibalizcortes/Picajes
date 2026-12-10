-- Jornada Local · V8 · el selector de empresa sin romper el aislamiento.
--
-- Problema: para elegir el tenant activo hay que saber en que empresas tiene
-- membresia la identidad, y `membership` tiene RLS por tenant. Un SECURITY
-- DEFINER no sirve porque FORCE ROW LEVEL SECURITY tambien afecta al propietario,
-- y dar BYPASSRLS al rol de aplicacion esta prohibido.
--
-- Solucion: una SEGUNDA politica, solo de SELECT, que deja a una identidad ver
-- sus PROPIAS filas de membresia. Las politicas del mismo comando se combinan
-- con OR, asi que no se amplia nada mas. La identidad se fija igual que el
-- tenant: desde la sesion verificada del servidor, nunca desde el navegador.

create or replace function app.current_identity() returns uuid
language plpgsql stable as $$
declare v text;
begin
  v := current_setting('app.current_identity', true);
  if v is null or v = '' then
    return null;
  end if;
  return v::uuid;
end;
$$;

comment on function app.current_identity() is
  'Identidad autenticada de la transaccion actual. NULL => sin acceso propio.';

grant execute on function app.current_identity() to jornada_app;

-- Alcance deliberadamente minimo: solo SELECT, solo filas de la propia identidad.
create policy membership_self on membership
  for select
  using (identity_id = app.current_identity());

comment on table membership is
  'Vinculo identidad-empresa. Dos politicas: aislamiento por tenant (todas las '
  'operaciones) y lectura de las filas propias por identidad (solo SELECT), '
  'necesaria para el selector de empresa.';
