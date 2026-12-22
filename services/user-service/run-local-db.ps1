# run-local-db.ps1 — User Service LOCAL-database launcher.
#
# Purpose:
#   Loads six REQUIRED variables from services/user-service/.env.local
#   (a Git-ignored file you create from local-db.env.example) and optionally
#   passes through five Redis variables, then starts the application with the
#   'local' profile (application-local.properties). This launcher NEVER touches
#   the shared Render environment and never reads the root .env.
#     Required: LOCAL_DB_HOST, LOCAL_DB_PORT, LOCAL_DB_NAME, LOCAL_DB_USERNAME, LOCAL_DB_PASSWORD, CIRCLEUP_JWT_SECRET
#     Optional: REDIS_HOST, REDIS_PORT, REDIS_DATABASE, REDIS_PASSWORD, AUTH_REFRESH_TOKEN_KEY_PREFIX
#
# Safety rules honoured by this script:
#   * Values are never printed, echoed, or logged.
#   * Only the eleven allowlisted keys above are read; other entries are ignored.
#   * The script itself contains no secrets, so it is safe to commit.
#
# Usage (from services/user-service):
#   .\run-local-db.ps1
#   or: powershell -ExecutionPolicy Bypass -File .\run-local-db.ps1

$ErrorActionPreference = 'Stop'

$serviceDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$envFile    = Join-Path $serviceDir '.env.local'

if (-not (Test-Path $envFile)) {
    Write-Error ("No .env.local found at '" + $envFile + "'. Copy local-db.env.example to .env.local and fill in your LOCAL database values.")
    exit 1
}

$required = @('LOCAL_DB_HOST', 'LOCAL_DB_PORT', 'LOCAL_DB_NAME', 'LOCAL_DB_USERNAME', 'LOCAL_DB_PASSWORD', 'CIRCLEUP_JWT_SECRET')
$optional = @('REDIS_HOST', 'REDIS_PORT', 'REDIS_DATABASE', 'REDIS_PASSWORD', 'AUTH_REFRESH_TOKEN_KEY_PREFIX')

Get-Content -LiteralPath $envFile | ForEach-Object {
    $line = $_.Trim()
    if ($line.Length -eq 0 -or $line.StartsWith('#')) { return }
    $eq = $line.IndexOf('=')
    if ($eq -lt 1) { return }
    $key = $line.Substring(0, $eq).Trim()
    $val = $line.Substring($eq + 1).Trim()
    if ($val.StartsWith('"') -and $val.EndsWith('"')) {
        $val = $val.Substring(1, $val.Length - 2)
    } elseif ($val.StartsWith("'") -and $val.EndsWith("'")) {
        $val = $val.Substring(1, $val.Length - 2)
    }
    if (($required -contains $key) -or ($optional -contains $key)) {
        Set-Item -Path ('Env:' + $key) -Value $val
    }
}

$missing = @($required | Where-Object {
    $item = Get-Item ('Env:' + $_) -ErrorAction SilentlyContinue
    (-not $item) -or [string]::IsNullOrWhiteSpace($item.Value)
})
if ($missing.Count -gt 0) {
    Write-Error ('Missing or empty required variables in .env.local: ' + ($missing -join ', '))
    exit 1
}

$jwtSecretBytes = [System.Text.Encoding]::UTF8.GetByteCount((Get-Item 'Env:CIRCLEUP_JWT_SECRET').Value)
if ($jwtSecretBytes -lt 32) {
    Write-Error 'CIRCLEUP_JWT_SECRET must be at least 32 UTF-8 bytes.'
    exit 1
}

Write-Host ('Loaded required variables from .env.local: ' + ($required -join ', '))
Write-Host 'Starting user-service with profile local (mvnw spring-boot:run)...'

& (Join-Path $serviceDir 'mvnw.cmd') spring-boot:run '-Dspring-boot.run.profiles=local'
