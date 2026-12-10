-- Jornada Local · V7 · enlace entre la identidad de aplicacion y el sujeto OIDC.
-- Los roles y el tenant viven en esta base de datos, NUNCA en el token: el
-- proveedor de identidad solo responde "quien eres", no "que puedes hacer".

alter table identity add column oidc_subject text;
create unique index identity_oidc_subject_uk on identity (oidc_subject)
  where oidc_subject is not null;

comment on column identity.oidc_subject is
  'Sujeto (claim sub) del proveedor OIDC. Se enlaza en el primer inicio de sesion '
  'cotejando el username del realm, que es unico, y despues se exige coincidencia exacta.';
