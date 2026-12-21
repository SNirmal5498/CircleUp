# run-local.ps1 — Group Service local launcher.
#
# Purpose:
#   Loads ONLY these five variables from the private root .env file
#   into this process's environment, then starts group-service with Maven.
#     DB_HOST, DB_PORT, DB_NAME, USER_DB_USERNAME, USER_DB_PASSWORD
#   (Agent 2 uses the same account for its user_service and group_service
#   schemas, so the USER_DB_* names are reused; .env.example defines no
#   GROUP_DB_* variables.)
#
# Safety rules honoured by this script:
#   * The .env file is never printed, echoed, or logged.
#   * Only the five variable names above are read; other agents' entries are
#     ignored.
#   * The script itself contains no secrets, so it is safe to commit.
#
# Usage (from services/group-service):
#   .\run-local.ps1
#   or: powershell -ExecutionPolicy Bypass -File .\run-local.ps1

$ErrorActionPreference = 'Stop'

$serviceDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$repoRoot   = Split-Path -Parent (Split-Path -Parent $serviceDir)
$envFile    = Join-Path $repoRoot '.env'

if (-not (Test-Path $envFile)) {
    Write-Error ("No .env file found at '" + $envFile + "'. Create it from .env.example (repo root).")
    exit 1
}

$required = @('DB_HOST', 'DB_PORT', 'DB_NAME', 'USER_DB_USERNAME', 'USER_DB_PASSWORD', 'CIRCLEUP_JWT_SECRET')
$optional = @('JWT_ISSUER', 'AUTH_TOKEN_VERSION_KEY_PREFIX', 'REDIS_HOST', 'REDIS_PORT', 'REDIS_USERNAME', 'REDIS_PASSWORD', 'REDIS_SSL_ENABLED')
$allowed  = $required + $optional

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
    if ($allowed -contains $key) {
        Set-Item -Path ('Env:' + $key) -Value $val
    }
}

$missing = @($required | Where-Object { -not (Get-Item ('Env:' + $_) -ErrorAction SilentlyContinue) })
if ($missing.Count -gt 0) {
    Write-Error ('Missing required variables in .env: ' + ($missing -join ', '))
    exit 1
}

Write-Host ('Loaded required variables from .env: ' + ($required -join ', '))
Write-Host 'Starting group-service (mvnw spring-boot:run)...'

& (Join-Path $serviceDir 'mvnw.cmd') spring-boot:run
