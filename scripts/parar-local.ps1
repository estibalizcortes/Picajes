<#
.SYNOPSIS
  Para el entorno local sin borrar datos.
.DESCRIPTION
  No elimina volumenes: para eso existe reset-demo.ps1, que solo actua sobre
  demo y test y exige confirmacion escrita.
#>
[CmdletBinding()]
param(
  [ValidateSet('dev', 'test', 'demo', 'prod-local')]
  [string]$Perfil = 'dev'
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$raiz = Split-Path -Parent $PSScriptRoot
Push-Location (Join-Path $raiz 'infra\compose')
try {
  docker compose --profile $Perfil -p "jornada-$Perfil" stop
}
finally {
  Pop-Location
}
Write-Host "perfil '$Perfil' detenido; los datos se conservan"
