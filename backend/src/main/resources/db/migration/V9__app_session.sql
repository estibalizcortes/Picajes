-- Jornada Local · V9 · sesiones del BFF almacenadas en el servidor.
-- La cookie del navegador solo lleva un identificador opaco; los tokens OIDC
-- viven aqui, cifrados (AES-GCM, clave de infra/secrets). Asi el logout y la
-- caducidad invalidan de verdad la sesion y el navegador nunca ve un token.
-- Tabla global: no guarda ningun dato laboral y no lleva tenant.

create table app_session (
  id            text primary key,          -- 32 bytes aleatorios, base64url
  tokens_enc    bytea       not null,      -- iv(12) || AES-GCM(json de tokens)
  subject       text,                      -- claim sub, para auditoria y revocacion
  created_at    timestamptz not null default now(),
  last_seen_at  timestamptz not null default now()
);
create index app_session_subject_ix on app_session (subject);
create index app_session_seen_ix on app_session (last_seen_at);

comment on table app_session is
  'Sesion del BFF. Caduca por inactividad (30 min) y por antiguedad (12 h); '
  'valores configurables. Los tokens nunca se envian al navegador.';
