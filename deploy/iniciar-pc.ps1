# Levanta Shift Manager en esta PC y lo publica en internet con Tailscale Funnel (HTTPS, dirección fija).
# Uso (PowerShell, desde la carpeta del repositorio):  powershell -ExecutionPolicy Bypass -File deploy\iniciar-pc.ps1
# Se puede volver a ejecutar: conserva las contraseñas de deploy\.env.
# -SinCopia: arrancar aunque no se pueda hacer la copia previa de la base.
param([switch]$SinCopia)
$ErrorActionPreference = 'Stop'
$deploy = $PSScriptRoot
$envFile = Join-Path $deploy '.env'
$compose = Join-Path $deploy 'docker-compose.prod.yml'

function Write-Step($msg) { Write-Host "==> $msg" -ForegroundColor Cyan }

function New-Secret([int]$bytes) {
    $buf = New-Object byte[] $bytes
    [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($buf)
    -join ($buf | ForEach-Object { $_.ToString('x2') })
}

function Set-EnvValue([string[]]$lines, [string]$key, [string]$value) {
    $found = $false
    $out = foreach ($l in $lines) {
        if ($l -match "^$key=") { $found = $true; "$key=$value" } else { $l }
    }
    if (-not $found) { $out = @($out) + "$key=$value" }
    , $out
}

Write-Step '1/4 Docker'
docker info --format '{{.ServerVersion}}' *> $null
if ($LASTEXITCODE -ne 0) { throw 'Docker Desktop no está corriendo: abrilo, esperá a que diga "Engine running" y volvé a ejecutar.' }

Write-Step '2/4 Tailscale'
$ts = (Get-Command tailscale -ErrorAction SilentlyContinue).Source
if (-not $ts) { $ts = Join-Path $env:ProgramFiles 'Tailscale\tailscale.exe' }
if (-not (Test-Path $ts)) { throw 'Tailscale no está instalado. Seguí el paso 1 de deploy\PC-LOCAL.md.' }
$status = & $ts status --json | ConvertFrom-Json
if ($status.BackendState -ne 'Running') { throw 'Tailscale no tiene la sesión iniciada: abrilo desde la bandeja del sistema e iniciá sesión.' }
$publicUrl = 'https://' + $status.Self.DNSName.TrimEnd('.')
Write-Host "    dirección pública: $publicUrl"

Write-Step '3/4 Configuración y contenedores'
if (Test-Path $envFile) {
    $lines = Get-Content $envFile -Encoding UTF8
} else {
    $lines = Get-Content (Join-Path $deploy '.env.example') -Encoding UTF8
    $lines = Set-EnvValue $lines 'POSTGRES_PASSWORD' (New-Secret 24)
    $lines = Set-EnvValue $lines 'JWT_SECRET' (New-Secret 32)
    Write-Host '    deploy\.env creado con contraseñas generadas'
}
$lines = Set-EnvValue $lines 'DOMAIN' ':80'
$lines = Set-EnvValue $lines 'ACME_EMAIL' 'no-usado@localhost'
$lines = Set-EnvValue $lines 'PUBLIC_URL' $publicUrl
# Solo el túnel llega a la app: desde la red local se entraría sin cifrar
$lines = Set-EnvValue $lines 'PUBLISH_ON' '127.0.0.1:'
# Segunda copia de la base en la carpeta del usuario: suele estar en otro disco que el repositorio y los datos de Docker
if (-not ($lines -match '^BACKUP_EXTRA_DIR=.')) {
    $extra = Join-Path $env:USERPROFILE 'ShiftManager-copias'
    $lines = Set-EnvValue $lines 'BACKUP_EXTRA_DIR' ($extra -replace '\\', '/')
}
$extraDir = ($lines -match '^BACKUP_EXTRA_DIR=.')[0] -replace '^BACKUP_EXTRA_DIR=', ''
New-Item -ItemType Directory -Force -Path $extraDir | Out-Null
[IO.File]::WriteAllLines($envFile, [string[]]$lines, (New-Object Text.UTF8Encoding $false))

# Copia antes de actualizar: las migraciones se aplican solas al arrancar el backend
docker compose -f $compose up -d --wait db
if ($LASTEXITCODE -ne 0) { throw 'La base no arrancó: revisá el mensaje de arriba.' }
docker compose -f $compose run --rm --no-deps backup una-vez
if ($LASTEXITCODE -ne 0) {
    if (-not $SinCopia) { throw 'No se pudo hacer la copia previa de la base, así que no se actualizó nada. Para arrancar igual: agregá -SinCopia.' }
    Write-Host '    sin copia previa (pedido con -SinCopia)' -ForegroundColor Yellow
}
docker compose -f $compose up -d --build
if ($LASTEXITCODE -ne 0) { throw 'docker compose falló: revisá el mensaje de arriba.' }

Write-Step '4/4 Publicar con Tailscale Funnel'
& $ts funnel --bg 80
if ($LASTEXITCODE -ne 0) { throw 'Tailscale Funnel no se pudo activar: si mostró un enlace, abrilo para habilitar Funnel y volvé a ejecutar.' }

Write-Host ''
Write-Host "Listo: $publicUrl" -ForegroundColor Green
Write-Host 'La primera vez el backend tarda uno o dos minutos en arrancar. Mientras la PC y Docker estén prendidos, la app queda publicada.'
