# run-local.ps1 — User Service local launcher.
#
# Purpose:
#   Loads six REQUIRED variables from the private root .env file and optionally
#   passes through five Redis variables into this process's environment, then
#   starts user-service with Maven.
#     Required: DB_HOST, DB_PORT, DB_NAME, USER_DB_USERNAME, USER_DB_PASSWORD, CIRCLEUP_JWT_SECRET
#     Optional: REDIS_HOST, REDIS_PORT, REDIS_DATABASE, REDIS_PASSWORD, AUTH_REFRESH_TOKEN_KEY_PREFIX
#
# Safety rules honoured by this script:
#   * The .env file and variable values are never printed, echoed, or logged.
#   * Only the eleven allowlisted variable names above are read; all other .env
#     entries (for example other agents' credentials) are ignored.
#   * The script itself contains no secrets, so it is safe to commit.
#   * The root .env and .env.example are never modified.
#
# Usage (from services/user-service):
#   .\run-local.ps1
#   or, if script execution is blocked:
#   powershell -ExecutionPolicy Bypass -File .\run-local.ps1

$ErrorActionPreference = 'Stop'

$serviceDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$repoRoot   = Split-Path -Parent (Split-Path -Parent $serviceDir)
$envFile    = Join-Path $repoRoot '.env'

if (-not (Test-Path $envFile)) {
    Write-Error ("No .env file found at '" + $envFile + "'. Create it from .env.example (repo root).")
    exit 1
}

$required = @('DB_HOST', 'DB_PORT', 'DB_NAME', 'USER_DB_USERNAME', 'USER_DB_PASSWORD', 'CIRCLEUP_JWT_SECRET')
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
    Write-Error ('Missing or empty required variables in .env: ' + ($missing -join ', '))
    exit 1
}

$jwtSecretBytes = [System.Text.Encoding]::UTF8.GetByteCount((Get-Item 'Env:CIRCLEUP_JWT_SECRET').Value)
if ($jwtSecretBytes -lt 32) {
    Write-Error 'CIRCLEUP_JWT_SECRET must be at least 32 UTF-8 bytes.'
    exit 1
}

Write-Host ('Loaded required variables from .env: ' + ($required -join ', '))
Write-Host 'Starting user-service (mvnw spring-boot:run)...'

& (Join-Path $serviceDir 'mvnw.cmd') spring-boot:run
