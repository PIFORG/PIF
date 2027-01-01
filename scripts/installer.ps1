<#
  Installe Market Trading Room sur un nouveau poste, avec la base partagée.

    powershell -ExecutionPolicy Bypass -File .\scripts\installer.ps1
    powershell -ExecutionPolicy Bypass -File .\scripts\installer.ps1 -Port 5433

  1. vérifie Java 25, Node et PostgreSQL 17 ;
  2. crée la base et y charge database\pif.dump (une base déjà remplie n'est jamais touchée) ;
  3. écrit backend\.env avec des secrets tirés au hasard sur ce poste ;
  4. installe les paquets du front.
  Le mot de passe PostgreSQL est demandé sans s'afficher ; il n'est écrit que dans backend\.env.
#>
param(
  [int]$Port = 5432,
  [string]$User = 'postgres',
  [string]$DbHost = 'localhost',
  [string]$Database = 'pif',
  [string]$PgRoot = 'C:\Program Files\PostgreSQL\17'
)

$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$dump = Join-Path $root 'database\pif.dump'
$demoKeys = Join-Path $root 'database\cles-demo.env'
$envFile = Join-Path $root 'backend\.env'

function Write-Step([string]$text) { Write-Host "`n== $text" -ForegroundColor Cyan }

Write-Step 'Outils'
$psql = Join-Path $PgRoot 'bin\psql.exe'
$pgRestore = Join-Path $PgRoot 'bin\pg_restore.exe'
if (-not (Test-Path $psql)) { throw "PostgreSQL 17 introuvable dans $PgRoot. Installez-le, ou donnez son dossier avec -PgRoot." }
if (-not (Get-Command java -ErrorAction SilentlyContinue)) { throw 'Java introuvable. Installez le JDK 25, puis rouvrez PowerShell.' }
$javaVersion = (cmd /c 'java -version 2>&1' | Select-Object -First 1)
if ($javaVersion -notmatch '"25') { throw "Il faut Java 25. Trouvé : $javaVersion" }
if (-not (Get-Command node -ErrorAction SilentlyContinue)) { throw 'Node.js introuvable. Installez Node 24, puis rouvrez PowerShell.' }
$nodeVersion = [version]((node -v).TrimStart('v'))
if ($nodeVersion -lt [version]'24.15.0') { throw "Il faut Node 24.15 ou plus. Trouvé : $nodeVersion" }
if (-not (Test-Path $dump)) { throw "Base partagée introuvable : $dump" }
Write-Host 'Java 25, Node et PostgreSQL 17 : présents.'

Write-Step "Base « $Database » sur ${DbHost}:$Port"
if ($env:PGPASSWORD) { $password = $env:PGPASSWORD }
else {
  $secure = Read-Host "Mot de passe PostgreSQL de « $User »" -AsSecureString
  $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
  try { $password = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr) }
  finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr) }
}
$previous = $env:PGPASSWORD
$env:PGPASSWORD = $password
$restored = $false
try {
  $exists = & $psql -h $DbHost -p $Port -U $User -d postgres -w -tAc "SELECT count(*) FROM pg_database WHERE datname = '$Database'"
  if ($LASTEXITCODE -ne 0) { throw "Connexion refusée sur le port $Port. Vérifiez le mot de passe, ou le port avec -Port." }
  if ("$exists".Trim() -eq '0') {
    & $psql -h $DbHost -p $Port -U $User -d postgres -w -qc "CREATE DATABASE $Database TEMPLATE template0 ENCODING 'UTF8'"
    if ($LASTEXITCODE -ne 0) { throw 'La base n''a pas pu être créée.' }
  }
  $filled = & $psql -h $DbHost -p $Port -U $User -d $Database -w -tAc "SELECT count(*) FROM information_schema.schemata WHERE schema_name IN ('platform','market','bank')"
  if ($LASTEXITCODE -ne 0) { throw 'Lecture de la base impossible.' }
  if ("$filled".Trim() -ne '0') {
    Write-Host "La base « $Database » contient déjà des données : elle n'est pas modifiée." -ForegroundColor Yellow
  } else {
    Write-Host 'Chargement des données (une à deux minutes)...'
    & $pgRestore -h $DbHost -p $Port -U $User -d $Database -w --no-owner --no-privileges --exit-on-error $dump
    if ($LASTEXITCODE -ne 0) { throw "Chargement interrompu. Supprimez la base « $Database » dans pgAdmin, puis relancez." }
    $bars = & $psql -h $DbHost -p $Port -U $User -d $Database -w -tAc 'SELECT count(*) FROM market.market_price_bars'
    Write-Host "Base chargée : $("$bars".Trim()) cours."
    $restored = $true
  }
}
finally { $env:PGPASSWORD = $previous }

Write-Step 'Configuration (backend\.env)'
function New-Hex([int]$bytes) {
  $buffer = New-Object byte[] $bytes
  $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
  try { $rng.GetBytes($buffer) } finally { $rng.Dispose() }
  return -join ($buffer | ForEach-Object { $_.ToString('x2') })
}
$isNew = -not (Test-Path $envFile)
$source = if ($isNew) { "$envFile.example" } else { $envFile }
$lines = [Collections.Generic.List[string]]([IO.File]::ReadAllLines($source, [Text.Encoding]::UTF8))
function Set-Setting([string]$name, [string]$value, [bool]$replace) {
  for ($i = 0; $i -lt $lines.Count; $i++) {
    if ($lines[$i] -match "^\s*$name\s*=(.*)$") {
      if ($replace -or $Matches[1].Trim() -eq '') { $lines[$i] = "$name=$value" }
      return
    }
  }
  $lines.Add("$name=$value")
}
$url = 'postgresql://{0}:{1}@{2}:{3}/{4}?schema=platform,market' -f `
  [Uri]::EscapeDataString($User), [Uri]::EscapeDataString($password), $DbHost, $Port, $Database
Set-Setting 'DATABASE_URL' $url $true
foreach ($name in 'JWT_ACCESS_SECRET', 'AUTH_TOKEN_PEPPER', 'AUTH_IP_HASH_PEPPER', 'MFA_ENCRYPTION_KEY', 'AUDIT_CHAIN_KEY') {
  Set-Setting $name (New-Hex 32) $false
}
# Le relevé bancaire de la base partagée est scellé avec des clés de démonstration : il faut les mêmes pour le vérifier.
foreach ($line in [IO.File]::ReadAllLines($demoKeys)) {
  if ($line -match '^(BANK_[A-Z_]+)=(.+)$') { Set-Setting $Matches[1] $Matches[2] $restored }
}
if ($isNew) { Set-Setting 'APP_FRONTEND_URL' 'http://localhost:4201' $true }
[IO.File]::WriteAllLines($envFile, $lines, (New-Object Text.UTF8Encoding $false))
Write-Host 'Écrite, avec des secrets propres à ce poste.'

Write-Step 'Paquets du front (quelques minutes)'
Push-Location $root
try {
  cmd /c 'npm ci --no-audit --no-fund'
  if ($LASTEXITCODE -ne 0) { throw 'npm ci a échoué. Fermez les serveurs lancés, puis relancez.' }
} finally { Pop-Location }

Write-Host "`nInstallation terminée." -ForegroundColor Green
Write-Host 'Dans un premier terminal : npm run dev:api'
Write-Host 'Dans un second terminal  : npm run dev:web'
Write-Host 'Puis ouvrez http://localhost:4201'
