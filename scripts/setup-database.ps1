<#
  Local database setup for the PIF platform.

  - Prompts for the PostgreSQL password (hidden input); it is never printed or stored in this file.
  - Creates the `pif` database if it does not exist yet (nothing is ever dropped).
  - Writes DATABASE_URL into backend/.env. The search path `platform,market` lets the backend
    reach both schemas; Flyway creates them and every table on the first backend start.

  Usage: powershell -ExecutionPolicy Bypass -File .\scripts\setup-database.ps1
#>
param(
  [string]$Database = 'pif',
  [string]$User = 'postgres',
  [string]$DbHost = 'localhost',
  [int]$Port = 5433,
  [string]$PgRoot = 'C:\Program Files\PostgreSQL\17'
)

$ErrorActionPreference = 'Stop'
$psql = Join-Path $PgRoot 'bin\psql.exe'
if (-not (Test-Path $psql)) { throw "Not found: $psql" }

$secure = Read-Host "Password for PostgreSQL role '$User'" -AsSecureString
$bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
try { $password = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr) }
finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr) }

$env:PGPASSWORD = $password
try {
  $exists = & $psql -h $DbHost -p $Port -U $User -d postgres -w -t -A -c "SELECT 1 FROM pg_database WHERE datname = '$Database'"
  if ($LASTEXITCODE -ne 0) { throw "Could not connect as '$User' on ${DbHost}:$Port." }
  if ($exists.Trim() -ne '1') {
    & $psql -h $DbHost -p $Port -U $User -d postgres -w -q -c "CREATE DATABASE $Database"
    if ($LASTEXITCODE -ne 0) { throw "Could not create database '$Database'." }
    Write-Host "Database '$Database' created."
  } else {
    Write-Host "Database '$Database' already exists; left unchanged."
  }
}
finally {
  Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
}

$url = 'postgresql://{0}:{1}@{2}:{3}/{4}?schema=platform,market' -f `
  [Uri]::EscapeDataString($User), [Uri]::EscapeDataString($password), $DbHost, $Port, $Database
$envFile = Join-Path (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..')) 'backend\.env'
$lines = if (Test-Path $envFile) { [Collections.Generic.List[string]](Get-Content $envFile) } else { [Collections.Generic.List[string]]::new() }
$index = -1
for ($i = 0; $i -lt $lines.Count; $i++) {
  if ($lines[$i] -match '^\s*DATABASE_URL\s*=') { $index = $i; break }
}
if ($index -ge 0) { $lines[$index] = "DATABASE_URL=$url" } else { $lines.Add("DATABASE_URL=$url") }
[IO.File]::WriteAllLines($envFile, $lines, [Text.UTF8Encoding]::new($false))
Write-Host "DATABASE_URL updated in backend/.env"
