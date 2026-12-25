$ErrorActionPreference = "Stop"

$ComposeFile = Join-Path $PSScriptRoot "compose.full.yml"
$BaseUrl = "http://localhost:18085"
$Origin = "http://localhost:18085"

function New-RandomHex([int]$ByteCount) {
    $bytes = New-Object byte[] $ByteCount
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    return ([System.BitConverter]::ToString($bytes) -replace '-', '').ToLowerInvariant()
}

function Invoke-Api {
    param(
        [string]$Method,
        [string]$Path,
        [object]$Body = $null,
        [string]$Token = $null,
        [string]$Cookie = $null
    )
    $headers = @{ Origin = $Origin }
    if ($Token) { $headers["Authorization"] = "Bearer $Token" }
    if ($Cookie) { $headers["Cookie"] = $Cookie }

    $params = @{
        Method = $Method
        Uri = "$BaseUrl$Path"
        Headers = $headers
        UseBasicParsing = $true
        TimeoutSec = 10
    }
    if ($null -ne $Body) {
        $params["ContentType"] = "application/json"
        $params["Body"] = ($Body | ConvertTo-Json -Depth 10 -Compress)
    }

    try {
        $resp = Invoke-WebRequest @params
        $json = $null
        if ($resp.Content -and ($resp.Content.Trim().StartsWith("{") -or $resp.Content.Trim().StartsWith("["))) {
            try { $json = $resp.Content | ConvertFrom-Json } catch { $json = $null }
        }
        $setCookie = $null
        if ($resp.Headers["Set-Cookie"]) {
            $setCookie = ($resp.Headers["Set-Cookie"] -split ';', 2)[0].Trim()
        }
        return [pscustomobject]@{ Status = [int]$resp.StatusCode; Json = $json; SetCookie = $setCookie }
    } catch {
        $status = -1
        $json = $null
        if ($_.Exception.Response) {
            $status = [int]$_.Exception.Response.StatusCode.value__
            try {
                $content = $null
                if ($_.ErrorDetails -and $_.ErrorDetails.Message) {
                    $content = $_.ErrorDetails.Message
                } else {
                    $stream = $_.Exception.Response.GetResponseStream()
                    if ($stream) {
                        $reader = New-Object System.IO.StreamReader($stream)
                        $content = $reader.ReadToEnd()
                        $reader.Dispose()
                    }
                }
                if ($content) { $json = $content | ConvertFrom-Json }
            } catch { $json = $null }
        }
        return [pscustomobject]@{ Status = $status; Json = $json; SetCookie = $null }
    }
}

$script:Passed = 0
$script:Failed = 0
function Assert-Status([string]$Name, [int]$Actual, [int]$Expected) {
    if ($Actual -eq $Expected) {
        $script:Passed++
        Write-Output "PASS | $Name | expected=$Expected actual=$Actual"
    } else {
        $script:Failed++
        Write-Output "FAIL | $Name | expected=$Expected actual=$Actual"
    }
}
function Assert-True([string]$Name, [bool]$Condition, [string]$Detail = "") {
    if ($Condition) {
        $script:Passed++
        Write-Output "PASS | $Name"
    } else {
        $script:Failed++
        Write-Output "FAIL | $Name | $Detail"
    }
}

$env:E2E_DB_PASSWORD = New-RandomHex 24
$env:E2E_JWT_SECRET = New-RandomHex 32
$env:E2E_OUTBOX_KEY = New-RandomHex 32
$env:E2E_MINIO_KEY = "e2eminio$(New-RandomHex 4)"
$env:E2E_MINIO_SECRET = New-RandomHex 20

$ownerEmail = "full-owner-$(New-RandomHex 4)@example.test"
$inviteeEmail = "full-invitee-$(New-RandomHex 4)@example.test"
$outsiderEmail = "full-outsider-$(New-RandomHex 4)@example.test"
$pw = "FullE2e!$(New-RandomHex 6)"
$newPw = "FullNew!$(New-RandomHex 6)"

try {
    Write-Output "=== Starting isolated 5-service stack (circleup-e2e-full) ==="
    docker compose -p circleup-e2e-full -f $ComposeFile up -d --wait
    if ($LASTEXITCODE -ne 0) { throw "Failed to start isolated 5-service E2E stack" }

    # Create disposable MinIO bucket
    docker exec circleup-full-minio mc alias set local http://127.0.0.1:9000 $env:E2E_MINIO_KEY $env:E2E_MINIO_SECRET | Out-Null
    docker exec circleup-full-minio mc mb --ignore-existing local/circleup-media | Out-Null

    Write-Output "=== 1. Gateway & Security Baseline ==="
    Assert-Status "Gateway /health" (Invoke-Api GET "/health").Status 200
    Assert-Status "Block /actuator/health" (Invoke-Api GET "/actuator/health").Status 404
    Assert-Status "Unauth /api/auth/me" (Invoke-Api GET "/api/auth/me").Status 401
    Assert-Status "Unauth /api/users/me" (Invoke-Api GET "/api/users/me").Status 401
    Assert-Status "Unauth /api/groups" (Invoke-Api GET "/api/groups").Status 401
    Assert-Status "Unauth /api/expenses/group/00000000-0000-0000-0000-000000000001" (Invoke-Api GET "/api/expenses/group/00000000-0000-0000-0000-000000000001").Status 401
    Assert-Status "Unauth /api/media/groups/00000000-0000-0000-0000-000000000001/albums" (Invoke-Api GET "/api/media/groups/00000000-0000-0000-0000-000000000001/albums").Status 401
    Assert-Status "Invalid JWT /api/users/me" (Invoke-Api GET "/api/users/me" -Token "bad.jwt.token").Status 401

    Write-Output "=== 2. Auth Service (Register & Login) ==="
    Assert-Status "Register owner" (Invoke-Api POST "/api/auth/register" @{ email = $ownerEmail; password = $pw }).Status 201
    Assert-Status "Register invitee" (Invoke-Api POST "/api/auth/register" @{ email = $inviteeEmail; password = $pw }).Status 201
    Assert-Status "Register outsider" (Invoke-Api POST "/api/auth/register" @{ email = $outsiderEmail; password = $pw }).Status 201

    $lOwner = Invoke-Api POST "/api/auth/login" @{ email = $ownerEmail; password = $pw }
    $lInvitee = Invoke-Api POST "/api/auth/login" @{ email = $inviteeEmail; password = $pw }
    $lOutsider = Invoke-Api POST "/api/auth/login" @{ email = $outsiderEmail; password = $pw }
    Assert-Status "Login owner" $lOwner.Status 200
    Assert-Status "Login invitee" $lInvitee.Status 200
    Assert-Status "Login outsider" $lOutsider.Status 200

    $ownerToken = $lOwner.Json.accessToken
    $ownerId = $lOwner.Json.user.id
    $ownerCookie = $lOwner.SetCookie
    $inviteeToken = $lInvitee.Json.accessToken
    $inviteeId = $lInvitee.Json.user.id
    $outsiderToken = $lOutsider.Json.accessToken
    $outsiderId = $lOutsider.Json.user.id

    Write-Output "=== 3. User Service (Profile CRUD & Authz) ==="
    $uOwnerCreate = Invoke-Api POST "/api/users" @{ fullName = "Owner E2E"; email = $ownerEmail; bio = "Initial bio" } -Token $ownerToken
    Assert-Status "Create owner profile" $uOwnerCreate.Status 201
    Assert-True "Profile userId equals JWT sub" ($uOwnerCreate.Json.userId -eq $ownerId)
    Assert-Status "Create invitee profile" (Invoke-Api POST "/api/users" @{ fullName = "Invitee E2E"; email = $inviteeEmail } -Token $inviteeToken).Status 201
    Assert-Status "Create outsider profile" (Invoke-Api POST "/api/users" @{ fullName = "Outsider E2E"; email = $outsiderEmail } -Token $outsiderToken).Status 201

    $uMe = Invoke-Api GET "/api/users/me" -Token $ownerToken
    Assert-Status "GET /api/users/me" $uMe.Status 200
    Assert-True "GET /api/users/me returns owner" ($uMe.Json.userId -eq $ownerId)
    Assert-Status "GET other user public profile" (Invoke-Api GET "/api/users/$inviteeId" -Token $ownerToken).Status 200
    $uUpd = Invoke-Api PUT "/api/users/$ownerId" @{ fullName = "Owner Updated"; bio = "Updated bio" } -Token $ownerToken
    Assert-Status "Update own profile" $uUpd.Status 200
    Assert-True "Updated fullName persisted" ($uUpd.Json.fullName -eq "Owner Updated")
    Assert-Status "Outsider cannot modify owner profile" (Invoke-Api PUT "/api/users/$ownerId" @{ fullName = "Hijacked" } -Token $outsiderToken).Status 403

    Write-Output "=== 4. Group Service + LIVE User Directory Integration ==="
    $gCreate = Invoke-Api POST "/api/groups" @{ name = "Full E2E Group"; description = "5-service journey" } -Token $ownerToken
    Assert-Status "Create group" $gCreate.Status 201
    $groupId = $gCreate.Json.groupId
    Assert-Status "Get group (owner)" (Invoke-Api GET "/api/groups/$groupId" -Token $ownerToken).Status 200
    Assert-Status "Get group (outsider forbidden)" (Invoke-Api GET "/api/groups/$groupId" -Token $outsiderToken).Status 403
    Assert-Status "Update group (owner)" (Invoke-Api PUT "/api/groups/$groupId" @{ name = "Full E2E Group Updated" } -Token $ownerToken).Status 200
    Assert-Status "Update group (outsider forbidden)" (Invoke-Api PUT "/api/groups/$groupId" @{ name = "Hack" } -Token $outsiderToken).Status 403

    # LIVE GROUP_VERIFY_INVITEE_EXISTS=true against full-user:8081!
    $iUnknown = Invoke-Api POST "/api/groups/$groupId/invitations" @{ inviteeUserId = "00000000-0000-0000-0000-000000000888" } -Token $ownerToken
    Assert-Status "Live User check rejects nonexistent invitee" $iUnknown.Status 400
    $iCreate = Invoke-Api POST "/api/groups/$groupId/invitations" @{ inviteeUserId = $inviteeId } -Token $ownerToken
    Assert-Status "Live User check allows real invitee" $iCreate.Status 201
    $invId = $iCreate.Json.invitationId
    Assert-Status "Outsider cannot accept invite" (Invoke-Api POST "/api/invitations/$invId/accept" @{} -Token $outsiderToken).Status 403
    Assert-Status "Invitee accepts invite" (Invoke-Api POST "/api/invitations/$invId/accept" @{} -Token $inviteeToken).Status 200
    $members = Invoke-Api GET "/api/groups/$groupId/members" -Token $inviteeToken
    Assert-Status "Member lists group members" $members.Status 200
    Assert-True "Group has 2 members" ($members.Json.Count -eq 2)

    Write-Output "=== 5. Expense Service + LIVE Group Membership Authz ==="
    $expPayload = @{
        groupId = $groupId
        description = "E2E Dinner"
        totalAmount = 100.00
        splitType = "EQUAL"
        paidByUserId = $ownerId
        expenseDate = (Get-Date -Format "yyyy-MM-dd")
        participants = @(
            @{ userId = $ownerId },
            @{ userId = $inviteeId }
        )
    }
    $eCreate = Invoke-Api POST "/api/expenses" $expPayload -Token $ownerToken
    Assert-Status "Create group expense (owner)" $eCreate.Status 201
    $expenseId = $eCreate.Json.id
    Assert-Status "Get expense (member)" (Invoke-Api GET "/api/expenses/$expenseId" -Token $inviteeToken).Status 200
    Assert-Status "Get expense (outsider forbidden - INT-001)" (Invoke-Api GET "/api/expenses/$expenseId" -Token $outsiderToken).Status 403
    Assert-Status "List group expenses (member)" (Invoke-Api GET "/api/expenses/group/$groupId" -Token $inviteeToken).Status 200
    Assert-Status "List group expenses (outsider forbidden)" (Invoke-Api GET "/api/expenses/group/$groupId" -Token $outsiderToken).Status 403
    $expPayload.description = "E2E Dinner Updated"
    $expPayload.totalAmount = 120.00
    Assert-Status "Update expense (owner)" (Invoke-Api PUT "/api/expenses/$expenseId" $expPayload -Token $ownerToken).Status 200
    Assert-Status "Update expense (outsider forbidden)" (Invoke-Api PUT "/api/expenses/$expenseId" $expPayload -Token $outsiderToken).Status 403

    Write-Output "=== 6. Media Service + MinIO + LIVE Group Membership Authz ==="
    $aCreate = Invoke-Api POST "/api/media/albums" @{ groupId = $groupId; title = "E2E Album"; description = "Test" } -Token $ownerToken
    Assert-Status "Create album (owner)" $aCreate.Status 201
    $albumId = $aCreate.Json.id
    Assert-Status "List group albums (member)" (Invoke-Api GET "/api/media/groups/$groupId/albums" -Token $inviteeToken).Status 200
    Assert-Status "List group albums (outsider forbidden - INT-002)" (Invoke-Api GET "/api/media/groups/$groupId/albums" -Token $outsiderToken).Status 403

    # Tiny valid 1x1 PNG (67 bytes)
    $pngBytes = [Convert]::FromBase64String("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==")
    $uInit = Invoke-Api POST "/api/media/upload-url" @{
        groupId = $groupId
        albumId = $albumId
        originalFilename = "tiny.png"
        contentType = "image/png"
        fileSizeBytes = $pngBytes.Length
        mediaType = "IMAGE"
        caption = "E2E PNG"
    } -Token $ownerToken
    Assert-Status "Initiate presigned upload URL" $uInit.Status 201
    $mediaId = $uInit.Json.mediaId
    $putUrl = $uInit.Json.uploadUrl

    $putResp = Invoke-WebRequest -Method PUT -Uri $putUrl -Body $pngBytes -ContentType "image/png" -UseBasicParsing -TimeoutSec 10
    Assert-Status "PUT PNG to MinIO presigned URL" ([int]$putResp.StatusCode) 200

    $uComp = Invoke-Api POST "/api/media/complete" @{ mediaId = $mediaId } -Token $ownerToken
    Assert-Status "Complete media upload" $uComp.Status 200
    Assert-Status "Get media metadata (member)" (Invoke-Api GET "/api/media/$mediaId" -Token $inviteeToken).Status 200
    Assert-Status "Get media metadata (outsider forbidden)" (Invoke-Api GET "/api/media/$mediaId" -Token $outsiderToken).Status 403

    $dl = Invoke-Api GET "/api/media/$mediaId/download-url" -Token $inviteeToken
    Assert-Status "Generate download URL (member)" $dl.Status 200
    Assert-Status "Generate download URL (outsider forbidden)" (Invoke-Api GET "/api/media/$mediaId/download-url" -Token $outsiderToken).Status 403
    $getResp = Invoke-WebRequest -Method GET -Uri $dl.Json.downloadUrl -UseBasicParsing -TimeoutSec 10
    Assert-Status "GET PNG from MinIO presigned URL" ([int]$getResp.StatusCode) 200

    Write-Output "=== 7. Auth Logout, Refresh & Immediate Revocation Across ALL 4 Resource Servers ==="
    Assert-Status "Logout (owner)" (Invoke-Api POST "/api/auth/logout" -Cookie $ownerCookie).Status 204
    Assert-Status "Refresh fails after logout" (Invoke-Api POST "/api/auth/refresh" -Cookie $ownerCookie).Status 401

    $lFresh = Invoke-Api POST "/api/auth/login" @{ email = $ownerEmail; password = $pw }
    $freshToken = $lFresh.Json.accessToken
    Assert-Status "Change password (triggers ver increment)" (Invoke-Api POST "/api/auth/change-password" @{ currentPassword = $pw; newPassword = $newPw } -Token $freshToken).Status 200

    $rUser = Invoke-Api GET "/api/users/me" -Token $freshToken
    $rGroup = Invoke-Api GET "/api/groups" -Token $freshToken
    $rExp = Invoke-Api GET "/api/expenses/group/$groupId" -Token $freshToken
    $rMedia = Invoke-Api GET "/api/media/groups/$groupId/albums" -Token $freshToken
    Assert-Status "Revoked JWT rejected by User Service" $rUser.Status 401
    Assert-Status "Revoked JWT rejected by Group Service" $rGroup.Status 401
    Assert-Status "Revoked JWT rejected by Expense Service" $rExp.Status 401
    Assert-Status "Revoked JWT rejected by Media Service" $rMedia.Status 401

    Write-Output "=== SUMMARY: Passed=$script:Passed Failed=$script:Failed ==="
    if ($script:Failed -gt 0) { exit 1 }
} finally {
    if ($env:E2E_LOG_DIR) {
        try {
            New-Item -ItemType Directory -Force -Path $env:E2E_LOG_DIR | Out-Null
            docker compose -p circleup-e2e-full -f $ComposeFile ps -a *> (Join-Path $env:E2E_LOG_DIR "compose-ps.txt")
            docker compose -p circleup-e2e-full -f $ComposeFile logs --no-color *> (Join-Path $env:E2E_LOG_DIR "compose-logs.txt")
        } catch {
            Write-Output "WARN | Failed to collect E2E container logs: $($_.Exception.Message)"
        }
    }
    Write-Output "=== Cleaning up isolated 5-service stack (circleup-e2e-full) ==="
    docker compose -p circleup-e2e-full -f $ComposeFile down -v --remove-orphans | Out-Null
    Remove-Item Env:E2E_DB_PASSWORD -ErrorAction SilentlyContinue
    Remove-Item Env:E2E_JWT_SECRET -ErrorAction SilentlyContinue
    Remove-Item Env:E2E_OUTBOX_KEY -ErrorAction SilentlyContinue
    Remove-Item Env:E2E_MINIO_KEY -ErrorAction SilentlyContinue
    Remove-Item Env:E2E_MINIO_SECRET -ErrorAction SilentlyContinue
}
