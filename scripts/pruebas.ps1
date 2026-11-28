<#
.SYNOPSIS
  Ejecuta la suite de pruebas del backend contra PostgreSQL real.
.DESCRIPTION
  No usa base de datos en memoria: las garantias que se comprueban (RLS,
  FORCE, privilegios append-only, FK compuestas) solo existen en PostgreSQL.
#>
[CmdletBinding()]
param([switch]$SoloDominio)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$raiz = Split-Path -Parent $PSScriptRoot
Push-Location (Join-Path $raiz 'backend')
try {
  if ($SoloDominio) {
    .\mvnw.cmd -B test "-Dtest=AttendanceStateMachineTest,WorkTimeCalculatorTest,AuthorizationServiceTest"
  }
  else {
    .\mvnw.cmd -B verify
  }
  if ($LASTEXITCODE -ne 0) { throw "las pruebas fallaron con codigo $LASTEXITCODE" }
}
finally {
  Pop-Location
}
Write-Host 'pruebas completadas; anota el resultado en docs/EVIDENCIAS.md'
