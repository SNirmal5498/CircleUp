param(
    [string]$OutDir = (Join-Path $PSScriptRoot "generated"),
    [int]$Days = 365
)

$ErrorActionPreference = "Stop"

$opensslCmd = Get-Command openssl -ErrorAction SilentlyContinue
if ($opensslCmd) {
    $openssl = $opensslCmd.Source
} elseif (Test-Path "C:\Program Files\Git\mingw64\bin\openssl.exe") {
    $openssl = "C:\Program Files\Git\mingw64\bin\openssl.exe"
} elseif (Test-Path "C:\Program Files\Git\usr\bin\openssl.exe") {
    $openssl = "C:\Program Files\Git\usr\bin\openssl.exe"
} else {
    throw "OpenSSL is required to generate development mTLS certificates."
}

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
Write-Host "Generating CircleUp development mTLS certificates in: $OutDir"
Write-Host "Using OpenSSL: $openssl"

# 1. Local development CA
& $openssl genrsa -out (Join-Path $OutDir "ca.key") 4096
& $openssl req -x509 -new -nodes -key (Join-Path $OutDir "ca.key") -sha256 -days $Days `
    -subj "/CN=CircleUp-Dev-Root-CA/O=CircleUp" `
    -out (Join-Path $OutDir "ca.crt")

# 2. Group Service certificate (serverAuth for :9093 + clientAuth for calling User Service :9091)
$groupExt = Join-Path $OutDir "group-server.ext"
@"
basicConstraints=CA:FALSE
keyUsage=critical,digitalSignature,keyEncipherment
extendedKeyUsage=serverAuth,clientAuth
subjectAltName=DNS:circleup-group,DNS:localhost
"@ | Set-Content -Path $groupExt -Encoding ascii

& $openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out (Join-Path $OutDir "group-server.key")
& $openssl req -new -key (Join-Path $OutDir "group-server.key") `
    -subj "/CN=circleup-group/O=CircleUp" `
    -out (Join-Path $OutDir "group-server.csr")
& $openssl x509 -req -in (Join-Path $OutDir "group-server.csr") `
    -CA (Join-Path $OutDir "ca.crt") -CAkey (Join-Path $OutDir "ca.key") -CAcreateserial `
    -out (Join-Path $OutDir "group-server.crt") -days $Days -sha256 `
    -extfile $groupExt

# 3. Expense Service client certificate (PKCS#8 key for Netty gRPC mTLS)
$expenseExt = Join-Path $OutDir "expense-client.ext"
@"
basicConstraints=CA:FALSE
keyUsage=critical,digitalSignature,keyEncipherment
extendedKeyUsage=clientAuth
subjectAltName=DNS:circleup-expense
"@ | Set-Content -Path $expenseExt -Encoding ascii

& $openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out (Join-Path $OutDir "expense-client.key")
& $openssl req -new -key (Join-Path $OutDir "expense-client.key") `
    -subj "/CN=circleup-expense/O=CircleUp" `
    -out (Join-Path $OutDir "expense-client.csr")
& $openssl x509 -req -in (Join-Path $OutDir "expense-client.csr") `
    -CA (Join-Path $OutDir "ca.crt") -CAkey (Join-Path $OutDir "ca.key") -CAcreateserial `
    -out (Join-Path $OutDir "expense-client.crt") -days $Days -sha256 `
    -extfile $expenseExt

# 4. Media Service client certificate (PKCS#8 key for Netty gRPC mTLS)
$mediaExt = Join-Path $OutDir "media-client.ext"
@"
basicConstraints=CA:FALSE
keyUsage=critical,digitalSignature,keyEncipherment
extendedKeyUsage=clientAuth
subjectAltName=DNS:circleup-media
"@ | Set-Content -Path $mediaExt -Encoding ascii

& $openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out (Join-Path $OutDir "media-client.key")
& $openssl req -new -key (Join-Path $OutDir "media-client.key") `
    -subj "/CN=circleup-media/O=CircleUp" `
    -out (Join-Path $OutDir "media-client.csr")
& $openssl x509 -req -in (Join-Path $OutDir "media-client.csr") `
    -CA (Join-Path $OutDir "ca.crt") -CAkey (Join-Path $OutDir "ca.key") -CAcreateserial `
    -out (Join-Path $OutDir "media-client.crt") -days $Days -sha256 `
    -extfile $mediaExt

# 5. User Service server certificate (PKCS#8 key for Netty gRPC TLS on :9091)
$userExt = Join-Path $OutDir "user-server.ext"
@"
basicConstraints=CA:FALSE
keyUsage=critical,digitalSignature,keyEncipherment
extendedKeyUsage=serverAuth
subjectAltName=DNS:circleup-user,DNS:localhost
"@ | Set-Content -Path $userExt -Encoding ascii

& $openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out (Join-Path $OutDir "user-server.key")
& $openssl req -new -key (Join-Path $OutDir "user-server.key") `
    -subj "/CN=circleup-user/O=CircleUp" `
    -out (Join-Path $OutDir "user-server.csr")
& $openssl x509 -req -in (Join-Path $OutDir "user-server.csr") `
    -CA (Join-Path $OutDir "ca.crt") -CAkey (Join-Path $OutDir "ca.key") -CAcreateserial `
    -out (Join-Path $OutDir "user-server.crt") -days $Days -sha256 `
    -extfile $userExt

# 6. Auth Service client certificate (PKCS#8 key for calling User Service SyncUserProfile)
$authExt = Join-Path $OutDir "auth-client.ext"
@"
basicConstraints=CA:FALSE
keyUsage=critical,digitalSignature,keyEncipherment
extendedKeyUsage=clientAuth
subjectAltName=DNS:circleup-auth
"@ | Set-Content -Path $authExt -Encoding ascii

& $openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out (Join-Path $OutDir "auth-client.key")
& $openssl req -new -key (Join-Path $OutDir "auth-client.key") `
    -subj "/CN=circleup-auth/O=CircleUp" `
    -out (Join-Path $OutDir "auth-client.csr")
& $openssl x509 -req -in (Join-Path $OutDir "auth-client.csr") `
    -CA (Join-Path $OutDir "ca.crt") -CAkey (Join-Path $OutDir "ca.key") -CAcreateserial `
    -out (Join-Path $OutDir "auth-client.crt") -days $Days -sha256 `
    -extfile $authExt

# 7. Call Service client certificate (PKCS#8 key for Netty gRPC mTLS)
$callExt = Join-Path $OutDir "call-client.ext"
@"
basicConstraints=CA:FALSE
keyUsage=critical,digitalSignature,keyEncipherment
extendedKeyUsage=clientAuth
subjectAltName=DNS:circleup-call
"@ | Set-Content -Path $callExt -Encoding ascii

& $openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out (Join-Path $OutDir "call-client.key")
& $openssl req -new -key (Join-Path $OutDir "call-client.key") `
    -subj "/CN=circleup-call/O=CircleUp" `
    -out (Join-Path $OutDir "call-client.csr")
& $openssl x509 -req -in (Join-Path $OutDir "call-client.csr") `
    -CA (Join-Path $OutDir "ca.crt") -CAkey (Join-Path $OutDir "ca.key") -CAcreateserial `
    -out (Join-Path $OutDir "call-client.crt") -days $Days -sha256 `
    -extfile $callExt

Remove-Item -Force -ErrorAction SilentlyContinue (Join-Path $OutDir "*.csr"), (Join-Path $OutDir "*.ext"), (Join-Path $OutDir "*.srl")

Write-Host "Done. Generated CA, group-server, user-server, expense-client, media-client, auth-client, and call-client certs in $OutDir"
