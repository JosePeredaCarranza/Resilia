# Receptor Bluetooth y Centro de Comando para pruebas locales con Windows.
[CmdletBinding()]
param(
    [string]$Entorno = (Join-Path $PSScriptRoot '..\.env'),
    [string]$Proyecto = 'resilia',
    [switch]$PrepararTelefono
)

$ErrorActionPreference = 'Stop'
$Entorno = (Resolve-Path -LiteralPath $Entorno).Path
$repo = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..\..')).Path
$web = Join-Path $repo 'centro-comando-web'
$puerto = 8000
foreach ($linea in Get-Content -LiteralPath $Entorno) {
    if ($linea -match '^RESILIA_HTTP_PORT=(\d+)$') { $puerto = [int]$Matches[1] }
}
$env:RESILIA_CORS_ORIGINS = 'http://127.0.0.1:5173,http://localhost:5173'
$env:VITE_API_URL = "http://127.0.0.1:$puerto"
$compose = Join-Path $repo 'nodo-unmsm\compose.yaml'
docker compose --project-name $Proyecto --env-file $Entorno -f $compose up -d --wait api
if ($LASTEXITCODE -ne 0) { throw 'No se pudo iniciar el Nodo. Revisa Docker Desktop.' }

if ($PrepararTelefono) {
    $adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
    $apk = Join-Path $repo 'android\app\build\outputs\apk\debug\resilia.apk'
    if (!(Test-Path -LiteralPath $apk)) { throw 'Compila el APK antes de instalarlo.' }
    & $adb reverse "tcp:$puerto" "tcp:$puerto"
    if ($LASTEXITCODE -ne 0) { throw 'Conecta un solo Android y autoriza la depuracion USB.' }
    & $adb install -r $apk
    if ($LASTEXITCODE -ne 0) { throw 'La instalacion fallo. Conserva los datos del telefono.' }
    Write-Output 'Inicia sesion antes de desconectar el cable.'
    return
}

$vite = Join-Path $web 'node_modules\vite\bin\vite.js'
if (!(Test-Path -LiteralPath $vite)) { throw 'Primero ejecuta npm ci en centro-comando-web.' }
$servicio = Start-Process -FilePath 'node.exe' -ArgumentList 'node_modules/vite/bin/vite.js --host 127.0.0.1 --port 5173 --strictPort' -WorkingDirectory $web -WindowStyle Hidden -PassThru
try {
    Start-Sleep -Seconds 2
    if ($servicio.HasExited) { throw 'No se pudo abrir la web. Verifica si el puerto 5173 esta ocupado.' }
    Write-Output 'Centro de Comando: http://127.0.0.1:5173/  Para salir pulsa Ctrl+C.'
    python -B (Join-Path $PSScriptRoot 'receptor.py') --puerto $puerto
    if ($LASTEXITCODE -ne 0) { throw 'Verifica que Bluetooth este encendido y que tengas Python 3.14.' }
} finally {
    if (!$servicio.HasExited) { Stop-Process -InputObject $servicio }
}
