<#
.SYNOPSIS
    Logs in to recettes-back and (re)registers its MCP server in Claude Code with a fresh token, valid 12 hours.

.DESCRIPTION
    For the owner of the site only: the account needs the ADMIN and EXPLOITATION roles and a second factor (see
    docs/mcp-server.md). Asks for the password, then for a code of the authenticator application, then runs
    `claude mcp remove` followed by `claude mcp add` so the same command both adds a new entry and updates an existing
    one. Run it again when the token expires, and after every restart of an app without JWT_PRIVATE_KEY.

    This is the Windows counterpart of register-mcp.sh, which does the same from WSL.

.PARAMETER Username
    Account to log in with.

.PARAMETER Password
    Account password. Omit it to be prompted without echo, which keeps it out of the shell history.

.PARAMETER BaseUrl
    Where the API listens. Defaults to http://localhost:8080.

.PARAMETER Name
    Name of the MCP server entry in Claude Code. Defaults to "recettes".

.PARAMETER Scope
    Claude Code config scope: local, project or user. Defaults to local.

.EXAMPLE
    .\scripts\register-mcp.ps1 -Username amaury
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)] [string] $Username,
    [string] $Password,
    [string] $BaseUrl = 'http://localhost:8080',
    [string] $Name = 'recettes',
    [ValidateSet('local', 'project', 'user')] [string] $Scope = 'local'
)

$ErrorActionPreference = 'Stop'

# The Claude desktop app bundles the CLI in a versioned folder instead of putting it on PATH, so fall back to
# the newest bundled copy. The Microsoft Store build redirects the app's %APPDATA% into its package folder, so
# from an ordinary terminal the copy is under LocalCache, not under the real %APPDATA%; look in both.
$claude = (Get-Command claude -ErrorAction SilentlyContinue).Source
if (-not $claude) {
    $bundleRoots = @("$env:APPDATA\Claude\claude-code") +
        @(Get-ChildItem "$env:LOCALAPPDATA\Packages" -Filter 'Claude_*' -Directory -ErrorAction SilentlyContinue |
            ForEach-Object { "$($_.FullName)\LocalCache\Roaming\Claude\claude-code" })
    $claude = $bundleRoots | Where-Object { Test-Path $_ } |
        ForEach-Object { Get-ChildItem $_ -Recurse -Filter claude.exe -ErrorAction SilentlyContinue } |
        Sort-Object { [version]($_.FullName -replace '.*\\claude-code\\([\d.]+)\\.*', '$1') } -Descending |
        Select-Object -First 1 -ExpandProperty FullName
}
if (-not $claude) {
    throw "The 'claude' CLI is neither on PATH nor bundled with the Claude desktop app."
}
Write-Host "Using $claude"

if (-not $Password) {
    $secure = Read-Host -Prompt "Password for $Username" -AsSecureString
    $Password = [System.Net.NetworkCredential]::new('', $secure).Password
}

$baseUrl = $BaseUrl.TrimEnd('/')

# Posts JSON and gives back the status and the body, refusals included: Invoke-WebRequest throws on those, and leaves the
# body in a different place in Windows PowerShell 5.1 (the response stream) and in PowerShell 7 (ErrorDetails).
function Send-Json([string] $Path, [hashtable] $Content) {
    try {
        $answer = Invoke-WebRequest -Uri "$baseUrl$Path" -Method Post -ContentType 'application/json; charset=utf-8' `
            -Body ([System.Text.Encoding]::UTF8.GetBytes(($Content | ConvertTo-Json))) -UseBasicParsing
        return @{ Status = [int] $answer.StatusCode; Body = [string] $answer.Content }
    } catch {
        $failure = $_
        if (-not $failure.Exception.Response) {
            throw "$baseUrl does not answer: $($failure.Exception.Message)"
        }
        $body = $failure.ErrorDetails.Message
        if (-not $body -and $failure.Exception.Response.PSObject.Methods['GetResponseStream']) {
            $stream = $failure.Exception.Response.GetResponseStream()
            $stream.Position = 0
            $body = [System.IO.StreamReader]::new($stream).ReadToEnd()
        }
        return @{ Status = [int] $failure.Exception.Response.StatusCode; Body = $body }
    }
}

Write-Host "Logging in to $baseUrl/auth/login as $Username..."
$login = Send-Json '/auth/login' @{ username = $Username; password = $Password }
if ($login.Status -eq 200) {
    throw 'This account has no second factor: set one up on the site first.'
}
# The right password answers 403 with a token to send with the code; anything else has no such token.
$problem = try { $login.Body | ConvertFrom-Json } catch { $null }
if ($login.Status -ne 403 -or $problem.type -ne 'urn:recettes:problem:two-factor-required') {
    throw "Login failed (HTTP $($login.Status))."
}

$code = Read-Host -Prompt 'Code of your authenticator application'
$response = Send-Json '/auth/login/mcp' @{ twoFactorToken = $problem.twoFactorToken; code = $code }
switch ($response.Status) {
    200 { }
    401 { throw 'This code does not work, or was already used: wait for the next one.' }
    403 { throw "The MCP server is for the owner of the site: $Username lacks a role (docs/admin-role.md)." }
    default { throw "The code could not be checked (HTTP $($response.Status))." }
}

$token = $response.Body.Trim().Trim('"')
if (-not $token) {
    throw 'Login succeeded but the response held no token.'
}

# Windows PowerShell 5.1 turns any stderr line from a native command into a terminating error while
# $ErrorActionPreference is 'Stop', and `mcp remove` writes one when the entry does not exist yet, which is the
# normal first-run case. So judge these calls by exit code alone.
$ErrorActionPreference = 'Continue'

& $claude mcp remove $Name --scope $Scope 2>&1 | Out-Null

& $claude mcp add --transport http --scope $Scope $Name "$baseUrl/mcp" --header "Authorization: Bearer $token"
if ($LASTEXITCODE -ne 0) {
    throw "'claude mcp add' failed with exit code $LASTEXITCODE."
}

Write-Host "MCP server '$Name' registered ($Scope scope), for 12 hours. Restart the Claude Code session to pick it up."
