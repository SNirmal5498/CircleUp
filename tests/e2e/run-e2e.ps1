$ErrorActionPreference = "Stop"

$ComposeFile = Join-Path $PSScriptRoot "compose.e2e.yml"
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
        [string]$Cookie = $null,
        [bool]$IncludeOrigin = $true
    )
    $headers = @{}
    if ($Token) { $headers["Authorization"] = "Bearer $Token" }
    if ($IncludeOrigin) { $headers["Origin"] = $Origin }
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
        if ($resp.Content -and $resp.Content.Trim().StartsWith("{") -or ($resp.Content -and $resp.Content.Trim().StartsWith("["))) {
            try { $json = $resp.Content | ConvertFrom-Json } catch { $json = $null }
        }
        $setCookie = $null
        if ($resp.Headers["Set-Cookie"]) {
            $setCookie = ($resp.Headers["Set-Cookie"] -split ';', 2)[0].Trim()
        }
        return [pscustomobject]@{
            Status = [int]$resp.StatusCode
            Json = $json
            SetCookie = $setCookie
        }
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
        return [pscustomobject]@{
            Status = $status
            Json = $json
            SetCookie = $null
        }
    }
}

$script:Passed = 0
$script:Failed = 0
function Assert-Status {
    param([string]$Name, [int]$Actual, [int]$Expected)
    if ($Actual -eq $Expected) {
        $script:Passed++
        Write-Output "PASS | $Name | expected=$Expected actual=$Actual"
    } else {
        $script:Failed++
        Write-Output "FAIL | $Name | expected=$Expected actual=$Actual"
    }
}

function Assert-True {
    param([string]$Name, [bool]$Condition, [string]$Detail = "")
    if ($Condition) {
        $script:Passed++
        Write-Output "PASS | $Name"
    } else {
        $script:Failed++
        Write-Output "FAIL | $Name | $Detail"
    }
}

# Ephemeral in-memory secrets only (never printed or persisted)
$env:E2E_DB_PASSWORD = New-RandomHex 24
$env:E2E_JWT_SECRET = New-RandomHex 32
$env:E2E_OUTBOX_KEY = New-RandomHex 32

$ownerEmail = "e2e-owner-$(New-RandomHex 4)@example.test"
$inviteeEmail = "e2e-invitee-$(New-RandomHex 4)@example.test"
$outsiderEmail = "e2e-outsider-$(New-RandomHex 4)@example.test"
$pw = "E2ePass!$(New-RandomHex 6)"
$newPw = "E2eNewP!$(New-RandomHex 6)"

try {
    Write-Output "=== Starting isolated stack (circleup-e2e) ==="
    docker compose -p circleup-e2e -f $ComposeFile up -d --wait
    if ($LASTEXITCODE -ne 0) {
        throw "Failed to start isolated E2E stack"
    }

    Write-Output "=== 1. Gateway & Unauthenticated Checks ==="
    Assert-Status "Gateway /health" (Invoke-Api GET "/health").Status 200
    Assert-Status "Block /actuator/health" (Invoke-Api GET "/actuator/health").Status 404
    Assert-Status "Unauth GET /api/groups" (Invoke-Api GET "/api/groups").Status 401
    Assert-Status "Unauth GET /api/invitations" (Invoke-Api GET "/api/invitations").Status 401
    Assert-Status "Malformed JWT GET /api/groups" (Invoke-Api GET "/api/groups" -Token "invalid.jwt.token").Status 401

    Write-Output "=== 2. Register & Login Test Accounts ==="
    $rOwner = Invoke-Api POST "/api/auth/register" @{ email = $ownerEmail; password = $pw }
    $rInvitee = Invoke-Api POST "/api/auth/register" @{ email = $inviteeEmail; password = $pw }
    $rOutsider = Invoke-Api POST "/api/auth/register" @{ email = $outsiderEmail; password = $pw }
    Assert-Status "Register owner" $rOwner.Status 201
    Assert-Status "Register invitee" $rInvitee.Status 201
    Assert-Status "Register outsider" $rOutsider.Status 201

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

    Write-Output "=== 3. Group CRUD & Authorization ==="
    $gCreate = Invoke-Api POST "/api/groups" @{ name = "E2E Isolated Group"; description = "Initial" } -Token $ownerToken
    Assert-Status "Create group (owner)" $gCreate.Status 201
    $groupId = $gCreate.Json.groupId
    Assert-True "Owner identity derived from JWT" ($gCreate.Json.createdByUserId -eq $ownerId)
    Assert-True "Creator has OWNER role" ($gCreate.Json.members[0].role -eq "OWNER" -and $gCreate.Json.members[0].userId -eq $ownerId)

    $gGet = Invoke-Api GET "/api/groups/$groupId" -Token $ownerToken
    Assert-Status "Get group (owner)" $gGet.Status 200
    Assert-Status "Get group (outsider forbidden)" (Invoke-Api GET "/api/groups/$groupId" -Token $outsiderToken).Status 403
    Assert-Status "Get missing group" (Invoke-Api GET "/api/groups/00000000-0000-0000-0000-000000000999" -Token $ownerToken).Status 404

    $gUpd = Invoke-Api PUT "/api/groups/$groupId" @{ name = "E2E Updated Group"; description = "Updated" } -Token $ownerToken
    Assert-Status "Update group (owner)" $gUpd.Status 200
    Assert-True "Updated name persisted" ($gUpd.Json.name -eq "E2E Updated Group")
    Assert-Status "Update group (outsider forbidden)" (Invoke-Api PUT "/api/groups/$groupId" @{ name = "Hack" } -Token $outsiderToken).Status 403
    Assert-Status "Invalid blank group name" (Invoke-Api POST "/api/groups" @{ name = "   " } -Token $ownerToken).Status 400
    Assert-Status "List members (owner)" (Invoke-Api GET "/api/groups/$groupId/members" -Token $ownerToken).Status 200
    Assert-Status "List members (outsider forbidden)" (Invoke-Api GET "/api/groups/$groupId/members" -Token $outsiderToken).Status 403

    Write-Output "=== 4. Invitation & Membership Lifecycle ==="
    $iBadUuid = Invoke-Api POST "/api/groups/$groupId/invitations" @{ inviteeUserId = "not-a-uuid" } -Token $ownerToken
    Assert-Status "Create invite invalid UUID" $iBadUuid.Status 400

    $iCreate = Invoke-Api POST "/api/groups/$groupId/invitations" @{ inviteeUserId = $inviteeId } -Token $ownerToken
    Assert-Status "Create invitation (owner)" $iCreate.Status 201
    $invId = $iCreate.Json.invitationId
    Assert-True "Invitation status PENDING" ($iCreate.Json.status -eq "PENDING")
    Assert-True "Invitation expiresAt set" ($null -ne $iCreate.Json.expiresAt)

    Assert-Status "Duplicate pending invitation rejected" (Invoke-Api POST "/api/groups/$groupId/invitations" @{ inviteeUserId = $inviteeId } -Token $ownerToken).Status 409
    Assert-Status "Get invitation (invitee)" (Invoke-Api GET "/api/invitations/$invId" -Token $inviteeToken).Status 200
    Assert-Status "Get invitation (owner)" (Invoke-Api GET "/api/invitations/$invId" -Token $ownerToken).Status 200
    Assert-Status "Get invitation (outsider forbidden)" (Invoke-Api GET "/api/invitations/$invId" -Token $outsiderToken).Status 403
    Assert-Status "Cancel invitation (outsider forbidden)" (Invoke-Api POST "/api/invitations/$invId/cancel" -Token $outsiderToken).Status 403
    Assert-Status "Accept invitation (outsider forbidden)" (Invoke-Api POST "/api/invitations/$invId/accept" @{} -Token $outsiderToken).Status 403

    $iAccept = Invoke-Api POST "/api/invitations/$invId/accept" @{} -Token $inviteeToken
    Assert-Status "Accept invitation (invitee)" $iAccept.Status 200
    Assert-True "Invitation status ACCEPTED" ($iAccept.Json.status -eq "ACCEPTED")
    Assert-Status "Double accept rejected" (Invoke-Api POST "/api/invitations/$invId/accept" @{} -Token $inviteeToken).Status 409

    $members = Invoke-Api GET "/api/groups/$groupId/members" -Token $inviteeToken
    Assert-Status "List members (new member)" $members.Status 200
    Assert-True "Group now has 2 members" ($members.Json.Count -eq 2)
    Assert-Status "Last owner cannot leave" (Invoke-Api POST "/api/groups/$groupId/leave" -Token $ownerToken).Status 409

    # Reject scenario (separate group)
    $gRej = Invoke-Api POST "/api/groups" @{ name = "E2E Reject Group"; description = "d" } -Token $ownerToken
    $gRejId = $gRej.Json.groupId
    $iRej = Invoke-Api POST "/api/groups/$gRejId/invitations" @{ inviteeUserId = $inviteeId } -Token $ownerToken
    $iRejId = $iRej.Json.invitationId
    $rejRes = Invoke-Api POST "/api/invitations/$iRejId/reject" @{} -Token $inviteeToken
    Assert-Status "Reject invitation (invitee)" $rejRes.Status 200
    Assert-True "Invitation status DECLINED" ($rejRes.Json.status -eq "DECLINED")
    Assert-Status "Rejected invitee still forbidden from group" (Invoke-Api GET "/api/groups/$gRejId" -Token $inviteeToken).Status 403

    # Archive cancels pending invitations
    $iArc = Invoke-Api POST "/api/groups/$gRejId/invitations" @{ inviteeUserId = $outsiderId } -Token $ownerToken
    $iArcId = $iArc.Json.invitationId
    $arcRes = Invoke-Api POST "/api/groups/$gRejId/archive" -Token $ownerToken
    Assert-Status "Archive group (owner)" $arcRes.Status 200
    Assert-True "Group status ARCHIVED" ($arcRes.Json.status -eq "ARCHIVED")
    $iArcAfter = Invoke-Api GET "/api/invitations/$iArcId" -Token $ownerToken
    Assert-True "Pending invite auto-CANCELLED on archive" ($iArcAfter.Json.status -eq "CANCELLED")
    Assert-Status "Update archived group rejected" (Invoke-Api PUT "/api/groups/$gRejId" @{ name = "Nope" } -Token $ownerToken).Status 409

    Write-Output "=== 5. Auth Logout & Refresh Token Revocation ==="
    Assert-Status "Access JWT works before logout" (Invoke-Api GET "/api/groups" -Token $ownerToken).Status 200
    $logoutRes = Invoke-Api POST "/api/auth/logout" -Cookie $ownerCookie
    Assert-Status "Logout (owner)" $logoutRes.Status 204
    Assert-Status "Refresh fails after logout" (Invoke-Api POST "/api/auth/refresh" -Cookie $ownerCookie).Status 401
    Assert-Status "Access JWT after logout (actual token-version contract: still valid until TTL)" (Invoke-Api GET "/api/groups" -Token $ownerToken).Status 200

    Write-Output "=== 6. Immediate Access JWT Revocation (change-password) ==="
    $lFresh = Invoke-Api POST "/api/auth/login" @{ email = $ownerEmail; password = $pw }
    Assert-Status "Re-login owner" $lFresh.Status 200
    $freshToken = $lFresh.Json.accessToken
    Assert-Status "Fresh JWT works before password change" (Invoke-Api GET "/api/groups" -Token $freshToken).Status 200

    $cpRes = Invoke-Api POST "/api/auth/change-password" @{ currentPassword = $pw; newPassword = $newPw } -Token $freshToken
    Assert-Status "Change password (owner)" $cpRes.Status 200
    $revokedRes = Invoke-Api GET "/api/groups" -Token $freshToken
    Assert-Status "Old JWT immediately revoked by Group Service" $revokedRes.Status 401
    Assert-True "Revocation error code is TOKEN_REVOKED" ($revokedRes.Json.code -eq "TOKEN_REVOKED")

    $lNew = Invoke-Api POST "/api/auth/login" @{ email = $ownerEmail; password = $newPw }
    Assert-Status "Login with new password succeeds" $lNew.Status 200
    Assert-Status "New JWT works against Group Service" (Invoke-Api GET "/api/groups" -Token $lNew.Json.accessToken).Status 200

    Write-Output "=== SUMMARY: Passed=$script:Passed Failed=$script:Failed ==="
    if ($script:Failed -gt 0) {
        exit 1
    }
} finally {
    Write-Output "=== Cleaning up isolated stack (circleup-e2e) ==="
    docker compose -p circleup-e2e -f $ComposeFile down -v --remove-orphans | Out-Null
    Remove-Item Env:E2E_DB_PASSWORD -ErrorAction SilentlyContinue
    Remove-Item Env:E2E_JWT_SECRET -ErrorAction SilentlyContinue
    Remove-Item Env:E2E_OUTBOX_KEY -ErrorAction SilentlyContinue
}
