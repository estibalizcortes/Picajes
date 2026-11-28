<#
.SYNOPSIS
  Recrea desde cero el entorno demo o test. DESTRUCTIVO.
.DESCRIPTION
  Guardas deliberadas:
   · solo acepta los perfiles 'demo' y 'test'; nunca dev ni prod-local;
   · exige escribir el nombre del perfil para confirmar;
   · opera unicamente sobre el proyecto Compose "jornada-<perfil>".
  Nunca ejecutar contra una base de datos con informacion real.
#>
[CmdletBinding()]
param(
  [Parameter(Mandatory = $true)]
  [ValidateSet('demo', 'test')]
  [string]$Perfil
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$proyecto = "jornada-$Perfil"
Write-Warning "Se eliminaran los contenedores Y LOS VOLUMENES del proyecto '$proyecto'."
$confirmacion = Read-Host "Escribe '$Perfil' para confirmar"
if ($confirmacion -ne $Perfil) {
  Write-Host 'cancelado: no se ha modificado nada'
  return
}

$raiz = Split-Path -Parent $PSScriptRoot
Push-Location (Join-Path $raiz 'infra\compose')
try {
  docker compose --profile $Perfil -p $proyecto down --volumes
  docker compose --profile $Perfil -p $proyecto up -d
}
finally {
  Pop-Location
}
Write-Host "'$proyecto' recreado. Ejecuta .\scripts\seed-demo.ps1 para repoblarlo."
