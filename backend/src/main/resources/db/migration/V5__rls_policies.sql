-- Jornada Local · V5 · Row Level Security en TODA tabla con tenant_id.
-- ENABLE + FORCE (afecta tambien al propietario), politica USING y WITH CHECK.
-- Sin app.current_tenant valido no se devuelve ni se acepta ninguna fila.

do $$
declare t record;
begin
  for t in
    select c.relname as tbl
      from pg_class c
      join pg_namespace n on n.oid = c.relnamespace
      join pg_attribute a on a.attrelid = c.oid and a.attname = 'tenant_id' and a.attnum > 0
     where n.nspname = 'public'
       and c.relkind = 'r'
     order by 1
  loop
    execute format('alter table public.%I enable row level security', t.tbl);
    execute format('alter table public.%I force row level security', t.tbl);
    execute format($p$
      create policy tenant_isolation on public.%I
        using (tenant_id = app.current_tenant())
        with check (tenant_id = app.current_tenant())
    $p$, t.tbl);
    raise notice 'RLS activado en %', t.tbl;
  end loop;
end;
$$;

-- Comprobacion de red de seguridad: ninguna tabla con tenant_id puede quedarse
-- sin RLS o sin politica. Si falla, la migracion aborta.
do $$
declare faltan text;
begin
  select string_agg(c.relname, ', ')
    into faltan
    from pg_class c
    join pg_namespace n on n.oid = c.relnamespace
    join pg_attribute a on a.attrelid = c.oid and a.attname = 'tenant_id' and a.attnum > 0
   where n.nspname = 'public' and c.relkind = 'r'
     and (c.relrowsecurity = false
          or c.relforcerowsecurity = false
          or not exists (select 1 from pg_policy p where p.polrelid = c.oid));
  if faltan is not null then
    raise exception 'Tablas con tenant_id sin RLS/FORCE/politica: %', faltan;
  end if;
end;
$$;
