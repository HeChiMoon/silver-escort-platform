# Docs: https://github.com/HeChiMoon/silver-escort-platform/wiki/Code-Notes#start-demo
[CmdletBinding()]
param(
    [ValidateRange(1,65535)][int]$BackendPort = 18080,
    [ValidateRange(1,65535)][int]$AdminPort = 5173,
    [ValidateRange(1,65535)][int]$ClientPort = 5174,
    [switch]$SkipBuild,
    [switch]$Stop,
    [switch]$BindLan
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$target = Join-Path $root 'backend/target'
$pidFile = Join-Path $target 'demo-pids.json'
$entries = New-Object 'System.Collections.Generic.List[object]'

function Get-TrackedProcess($Entry) {
    $process = Get-Process -Id ([int]$Entry.id) -ErrorAction SilentlyContinue
    if ($null -ne $process) {
        try {
            if ($process.StartTime.ToUniversalTime().Ticks.ToString() -eq $Entry.startedUtcTicks -and
                $process.ProcessName -eq $Entry.processName) { return $process }
        } catch [System.InvalidOperationException] {}
        catch [System.ComponentModel.Win32Exception] {}
    }
}

function Stop-TrackedProcesses($EntriesToStop) {
    $failures = New-Object 'System.Collections.Generic.List[string]'
    for ($index = $EntriesToStop.Count - 1; $index -ge 0; $index--) {
        $process = Get-TrackedProcess $EntriesToStop[$index]
        if ($null -eq $process) { continue }
        try {
            if ($process.HasExited) { continue }
            if ($process.CloseMainWindow() -and $process.WaitForExit(3000)) { continue }
            if (-not $process.HasExited) { Stop-Process -InputObject $process -ErrorAction SilentlyContinue }
            if (-not $process.WaitForExit(10000)) { $failures.Add("Could not stop demo process $($process.Id).") }
        } catch [System.InvalidOperationException] {}
        catch { $failures.Add("Failed stopping demo process $($process.Id): $($_.Exception.Message)") }
    }
    if ($failures.Count -gt 0) { throw ($failures -join ' ') }
}

function Invoke-Checked([string]$Program, [string[]]$Arguments) {
    & $Program @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Program exited with code $LASTEXITCODE." }
}

function Wait-Http([string]$Url, [Diagnostics.Process]$Process, [int]$Seconds) {
    $clock = [Diagnostics.Stopwatch]::StartNew()
    while ($clock.Elapsed.TotalSeconds -lt $Seconds) {
        if ($Process.HasExited) { throw "Process $($Process.Id) exited before $Url was ready; check backend/target/demo-*.log." }
        try {
            $response = Invoke-WebRequest -Uri $Url -UseBasicParsing -TimeoutSec 2 -MaximumRedirection 0
            if ($response.StatusCode -eq 200) { return }
        } catch {}
        Start-Sleep -Milliseconds 500
    }
    throw "Timed out waiting for $Url; check backend/target/demo-*.log."
}

function Get-PrivateLanIp {
    $candidates = foreach ($adapter in [Net.NetworkInformation.NetworkInterface]::GetAllNetworkInterfaces()) {
        if ($adapter.OperationalStatus -ne 'Up' -or $adapter.NetworkInterfaceType -in @('Loopback', 'Tunnel') -or
            "$($adapter.Name) $($adapter.Description)" -match 'vEthernet|WSL|Hyper-V|VirtualBox|VMware|Docker|Loopback|Tailscale|ZeroTier') { continue }
        $properties = $adapter.GetIPProperties()
        $hasGateway = @($properties.GatewayAddresses | Where-Object {
            $_.Address.AddressFamily -eq 'InterNetwork' -and -not $_.Address.Equals([Net.IPAddress]::Any)
        }).Count -gt 0
        foreach ($unicast in $properties.UnicastAddresses) {
            if ($unicast.Address.AddressFamily -ne 'InterNetwork') { continue }
            $ip = $unicast.Address.ToString()
            $rank = switch -Regex ($ip) {
                '^192\.168\.' { 0; break }
                '^10\.' { 1; break }
                '^172\.(1[6-9]|2[0-9]|3[01])\.' { 2; break }
            }
            if ($null -eq $rank) { continue }
            if (-not $hasGateway) { $rank += 3 }
            [pscustomobject]@{ Address = $ip; Rank = $rank }
        }
    }
    if (-not $candidates) { return $null }
    $candidates | Sort-Object Rank, Address | Select-Object -First 1 -ExpandProperty Address
}

function Start-DemoProcess([string]$Name, [string]$Program, [string[]]$Arguments, [string]$Directory) {
    $process = Start-Process -FilePath $Program -ArgumentList $Arguments -WorkingDirectory $Directory `
        -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $target "demo-$Name.out.log") `
        -RedirectStandardError (Join-Path $target "demo-$Name.err.log")
    try {
        $entries.Add([pscustomobject]@{ name = $Name; id = $process.Id; processName = $process.ProcessName
            startedUtcTicks = $process.StartTime.ToUniversalTime().Ticks.ToString() })
    } catch {
        if (-not $process.HasExited) { Stop-Process -InputObject $process }
        throw
    }
    ConvertTo-Json -InputObject $entries.ToArray() | Set-Content -LiteralPath $pidFile -Encoding UTF8
    return $process
}

$savedEnv = @{}
$lock = $null
Push-Location -LiteralPath $root
try {
    if ($Stop -and -not (Test-Path -LiteralPath $target)) { Write-Host 'No tracked demo processes.'; return }
    [void][IO.Directory]::CreateDirectory($target)
    $lock = [IO.File]::Open((Join-Path $target 'demo-launch.lock'), 'OpenOrCreate', 'ReadWrite', 'None')
    if (Test-Path -LiteralPath $pidFile) {
        $previous = @(Get-Content -LiteralPath $pidFile -Raw | ConvertFrom-Json | ForEach-Object { $_ })
        if ($Stop) {
            Stop-TrackedProcesses $previous
            Remove-Item -LiteralPath $pidFile
            Write-Host 'Stopped tracked demo processes. MySQL was left running.'
            return
        }
        foreach ($entry in $previous) {
            if ($null -ne (Get-TrackedProcess $entry)) { throw 'Demo already running. Run scripts/start-demo.ps1 -Stop first.' }
        }
        Remove-Item -LiteralPath $pidFile
    }
    if ($Stop) { Write-Host 'No tracked demo processes.'; return }

    if (@(@($BackendPort, $AdminPort, $ClientPort) | Select-Object -Unique).Count -ne 3) { throw 'Choose three distinct ports.' }
    foreach ($port in @($BackendPort, $AdminPort, $ClientPort)) {
        $listener = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, $port)
        try { $listener.Start() } catch { throw "Port $port is unavailable; choose an unused port." } finally { $listener.Stop() }
    }

    $envFile = Join-Path $root '.env'
    if (-not (Test-Path -LiteralPath $envFile)) { Copy-Item -LiteralPath (Join-Path $root '.env.example') -Destination $envFile }
    $envValues = @{}
    foreach ($line in Get-Content -LiteralPath $envFile -Encoding UTF8) {
        if ($line -match '^\s*(?:export\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*?)\s*$') {
            $key = $Matches[1]
            $value = $Matches[2]
            if ($value -match '^(["''])(.*?)\1(?:\s+\x23.*)?$') { $value = $Matches[2] }
            else { $value = $value -replace '\s+\x23.*$', '' }
            $envValues[$key] = $value
        } elseif ($line -notmatch '^\s*(?:\x23.*)?$') { throw 'Unsupported .env line; expected KEY=value.' }
    }
    $backendUrl = "http://127.0.0.1:$BackendPort"
    $adminUrl = "http://127.0.0.1:$AdminPort"
    $clientUrl = "http://127.0.0.1:$ClientPort"
    $envValues['VITE_PROXY_TARGET'] = $backendUrl
    foreach ($key in $envValues.Keys) {
        $savedEnv[$key] = [Environment]::GetEnvironmentVariable($key, 'Process')
        [Environment]::SetEnvironmentVariable($key, $envValues[$key], 'Process')
    }

    Invoke-Checked 'docker' @('compose', 'up', '-d', 'mysql')
    $clock = [Diagnostics.Stopwatch]::StartNew()
    do {
        $health = & docker inspect --format '{{.State.Health.Status}}' sep-mysql
        if ($LASTEXITCODE -ne 0) { throw 'Could not inspect sep-mysql.' }
        if ($health -eq 'healthy') { break }
        Start-Sleep -Seconds 1
    } while ($clock.Elapsed.TotalSeconds -lt 90)
    if ($health -ne 'healthy') { throw 'sep-mysql did not become healthy within 90 seconds.' }

    $jar = 'backend/target/silver-escort-backend-0.1.0-SNAPSHOT.jar'
    if (-not $SkipBuild -or -not (Test-Path -LiteralPath $jar -PathType Leaf)) {
        Invoke-Checked 'mvn.cmd' @('-f', 'backend/pom.xml', 'package', '-DskipTests')
    }
    foreach ($directory in @('admin-web', 'client-uniapp')) {
        if (-not (Test-Path -LiteralPath "$directory/node_modules" -PathType Container)) {
            Push-Location -LiteralPath $directory
            try { Invoke-Checked 'npm.cmd' @('ci') } finally { Pop-Location }
        }
    }

    $backendAddress = if ($BindLan) { '0.0.0.0' } else { '127.0.0.1' }
    try {
        $java = Start-DemoProcess 'backend' 'java.exe' @('-jar', $jar, "--server.port=$BackendPort", "--server.address=$backendAddress", '--app.upload.dir=./backend/uploads') $root
        Wait-Http "$backendUrl/actuator/health" $java 90
        $admin = Start-DemoProcess 'admin' 'node.exe' @('node_modules/vite/bin/vite.js', '--host', '127.0.0.1', '--port', "$AdminPort", '--strictPort') (Join-Path $root 'admin-web')
        $client = Start-DemoProcess 'client' 'node.exe' @('node_modules/@dcloudio/vite-plugin-uni/bin/uni.js', '--host', '127.0.0.1', '--port', "$ClientPort", '--strictPort') (Join-Path $root 'client-uniapp')
        Wait-Http "$adminUrl/" $admin 90
        Wait-Http "$clientUrl/" $client 90
    } catch {
        Stop-TrackedProcesses $entries
        if (Test-Path -LiteralPath $pidFile) { Remove-Item -LiteralPath $pidFile }
        throw
    }

    @(
        [pscustomobject]@{ Service = 'admin-web'; URL = $adminUrl }
        [pscustomobject]@{ Service = 'client-uniapp H5'; URL = $clientUrl }
        [pscustomobject]@{ Service = 'Swagger UI'; URL = "$backendUrl/swagger-ui/index.html" }
    ) | Format-Table -AutoSize
    if ($BindLan) {
        $lanIp = Get-PrivateLanIp
        if ($lanIp) { Write-Host "LAN API (for phone mp-weixin): http://${lanIp}:$BackendPort" }
        $domainCheckSetting = -join [char[]]@(0x4E0D, 0x6821, 0x9A8C, 0x5408, 0x6CD5, 0x57DF, 0x540D)
        Write-Host "Tip: Enable '$domainCheckSetting' in WeChat DevTools and allow inbound TCP $BackendPort on the Windows Firewall Private profile."
        $realLogin = $envValues.ContainsKey('WECHAT_APPID') -and -not [string]::IsNullOrWhiteSpace($envValues['WECHAT_APPID']) -and
            $envValues.ContainsKey('WECHAT_APPSECRET') -and -not [string]::IsNullOrWhiteSpace($envValues['WECHAT_APPSECRET'])
        $loginMode = if ($realLogin) { 'REAL code2Session' } else { 'MOCK' }
        Write-Host "WeChat Login Mode: $loginMode"
    }
    Write-Host 'Local Hangzhou demo: admin / family_hangzhou / escort_zhang / escort_pending'
    Write-Host 'Seeded demo password for all four accounts: Silver@2026'
} finally {
    foreach ($key in $savedEnv.Keys) { [Environment]::SetEnvironmentVariable($key, $savedEnv[$key], 'Process') }
    if ($null -ne $lock) { $lock.Dispose() }
    Pop-Location
}
