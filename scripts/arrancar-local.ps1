<#
.SYNOPSIS
  Arranca el entorno local de Jornada Local en Windows.
.DESCRIPTION
  Idempotente. Enlaza todo a loopback y no expone nada a Internet.
  NO VERIFICADO: escrito para la maquina Windows de la propietaria; en el
  contenedor Linux de desarrollo no hay PowerShell y no se instala nada global.
.PARAMETER Perfil
  dev (por defecto), test o demo. prod-local se arranca con -Perfil prod-local y
  solo valida configuracion: NO es produccion autorizada.
#>
[CmdletBinding()]
param(
  [ValidateSet('dev', 'test', 'demo', 'prod-local')]
  [string]$Perfil = 'dev'
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$raiz = Split-Path -Parent $PSScriptRoot
$secretos = Join-Path $raiz 'infra\secrets'

function New-SecretoAleatorio {
  $bytes = [byte[]]::new(32)
  [System.Security.Cryptography.RandomNumberGenerator]::Fill($bytes)
  return [Convert]::ToBase64String($bytes).TrimEnd('=').Replace('/', '').Replace('+', '')
}

function Initialize-Secretos {
  if (-not (Test-Path $secretos)) {
    New-Item -ItemType Directory -Path $secretos -Force | Out-Null
  }
  foreach ($nombre in @('pg_superuser_password', 'kc_admin_password')) {
    $ruta = Join-Path $secretos $nombre
    if (-not (Test-Path $ruta)) {
      New-SecretoAleatorio | Set-Content -Path $ruta -NoNewline -Encoding ascii
      Write-Host "secreto generado: infra\secrets\$nombre (ignorado por Git)"
    }
  }
}

function Test-Requisito($comando, $ayuda) {
  if (-not (Get-Command $comando -ErrorAction SilentlyContinue)) {
    throw "Falta '$comando'. $ayuda"
  }
}

Test-Requisito 'docker' 'Instala un runtime de contenedores con licencia valida para tu empresa (ver docs/PRODUCCION.md).'
Test-Requisito 'java'   'Instala un JDK 21 LTS.'

Initialize-Secretos

$proyecto = "jornada-$Perfil"
Write-Host "arrancando perfil '$Perfil' como proyecto '$proyecto'..."
Push-Location (Join-Path $raiz 'infra\compose')
try {
  docker compose --profile $Perfil -p $proyecto up -d
  if ($LASTEXITCODE -ne 0) { throw "docker compose devolvio $LASTEXITCODE" }
}
finally {
  Pop-Location
}

Write-Host ''
Write-Host 'URLs locales:'
Write-Host '  API        http://127.0.0.1:8080'
Write-Host '  OpenAPI    http://127.0.0.1:8080/q/openapi'
Write-Host '  Keycloak   http://127.0.0.1:8180  (requiere aprobacion: ver D-003)'
Write-Host '  Mailpit    http://127.0.0.1:8025'
Write-Host ''
Write-Host "Siguiente paso: .\scripts\pruebas.ps1"
