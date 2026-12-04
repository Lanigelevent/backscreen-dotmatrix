param(
    [ValidateSet('all','hashes','key','docs','deploy')]
    [string]$Mode = 'all'
)

# Unified verification gates for backscreen-dotmatrix.
#   powershell -NoProfile -ExecutionPolicy Bypass -File tools\verify.ps1 -Mode all
# Every gate must be two-sided: current repo passes, injected defect fails.
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
$root = Split-Path -Parent $PSScriptRoot
$adbPath = if ($env:ADB_PATH) { $env:ADB_PATH } elseif ($env:ANDROID_HOME) { Join-Path $env:ANDROID_HOME "platform-tools\adb.exe" } else { "adb" }
$serial = if ($env:DEVICE_SERIAL) { $env:DEVICE_SERIAL } else { 'YOUR-DEVICE-SERIAL' }
$pkg = 'com.amoo.backscreen'
$script:fail = 0

function Report([string]$name, [bool]$ok, [string]$detail) {
    if ($ok) {
        Write-Host ('  [OK]   ' + $name.PadRight(38) + ' ' + $detail)
    } else {
        Write-Host ('  [FAIL] ' + $name.PadRight(38) + ' ' + $detail)
        $script:fail++
    }
}

function AdbShell([string]$cmdText) {
    $r = & $adbPath -s $serial shell $cmdText 2>$null
    if ($null -eq $r) { return '' }
    return ($r -join "`n")
}

function Get-KeyHostInfo {
    $out = & (Join-Path $root 'extract-key.ps1') (Join-Path $root 'app\assets\keyhost.apk')
    $k = ''; $p = ''
    foreach ($line in $out) {
        if ($line -match '^KEY=(.+)$') { $k = $Matches[1].Trim() }
        if ($line -match '^PKG=(.+)$') { $p = $Matches[1].Trim() }
    }
    return @($k, $p)
}

# ---------------------------------------------------------------- hashes
function Test-Hashes {
    Write-Host '== hashes =='
    $sumFile = Join-Path $root 'SHA256SUMS.txt'
    if (-not (Test-Path $sumFile)) { Report 'SHA256SUMS exists' $false 'missing'; return }
    $bytes = [System.IO.File]::ReadAllBytes($sumFile)
    $hasBom = ($bytes.Length -ge 3 -and $bytes[0] -eq 0xEF -and $bytes[1] -eq 0xBB -and $bytes[2] -eq 0xBF)
    Report 'SHA256SUMS has no UTF-8 BOM' (-not $hasBom) ("first3=" + ($bytes[0..2] -join ','))

    $lines = @(Get-Content $sumFile | Where-Object { $_.Trim() -ne '' })
    $missing = 0; $mismatch = 0; $absolute = 0
    foreach ($line in $lines) {
        $parts = ($line.Trim()) -split '\s+', 2
        if ($parts.Count -lt 2) { continue }
        $expected = $parts[0].ToLower()
        $rel = $parts[1]
        if ($rel.StartsWith('/') -or $rel -match '^[A-Za-z]:') { $absolute++; continue }
        $rel = $rel -replace '^\./', ''
        $fp = Join-Path $root ($rel.Replace('/', '\'))
        if (-not (Test-Path $fp)) { $missing++; continue }
        $actual = (Get-FileHash -Algorithm SHA256 $fp).Hash.ToLower()
        if ($actual -ne $expected) { $mismatch++ }
    }
    Report ('checksum entries (' + $lines.Count + ')') ($missing -eq 0 -and $mismatch -eq 0 -and $absolute -eq 0) `
        ("missing=$missing mismatch=$mismatch absolute=$absolute")
}

# ---------------------------------------------------------------- key
function Test-Key {
    Write-Host '== key consistency =='
    $info = Get-KeyHostInfo
    $apiKey = $info[0]; $khPkg = $info[1]
    $prefs = Get-Content (Join-Path $root 'app\src\com\amoo\backscreen\Prefs.java') -Encoding UTF8 -Raw
    $keyHost = Get-Content (Join-Path $root 'app\src\com\amoo\backscreen\KeyHost.java') -Encoding UTF8 -Raw
    Report 'keyhost apiKey extracted' ($apiKey.Length -eq 64) ("len=" + $apiKey.Length)
    Report 'keyhost apiKey == Prefs.DEF_KEY' ($apiKey -ne '' -and $prefs.Contains($apiKey)) 'Prefs.java'
    Report 'keyhost applicationId == KeyHost.PKG' ($khPkg -ne '' -and $keyHost.Contains($khPkg)) 'KeyHost.java'
    Report 'no legacy package in source' (-not (Select-String -Path (Join-Path $root 'app\src\com\amoo\backscreen\*.java') -Pattern 'com.amoo.dotmatrix' -SimpleMatch -Quiet)) 'app/src'

    # 客户端标识四同步：clientInfo.version 必须等于 manifest 的 versionName，
    # 协议版本必须与实测服务端一致。改版本时最容易漏改这两处，故设门禁。
    $mcpSrc = Get-Content (Join-Path $root 'app\src\com\amoo\backscreen\McpClient.java') -Encoding UTF8 -Raw
    $manRaw = Get-Content (Join-Path $root 'app\AndroidManifest.xml') -Encoding UTF8 -Raw
    $manVn = [regex]::Match($manRaw, 'versionName="([^"]+)"')
    $cliVn = [regex]::Match($mcpSrc, 'info\.put\("version",\s*"([^"]+)"\)')
    Report ('McpClient clientInfo.version == ' + $manVn.Groups[1].Value) `
        ($cliVn.Success -and $cliVn.Groups[1].Value -eq $manVn.Groups[1].Value) ('client=' + $cliVn.Groups[1].Value)
    Report 'MCP protocolVersion = 2025-06-18' ($mcpSrc.Contains('"protocolVersion", "2025-06-18"')) 'McpClient.java'
}

# ---------------------------------------------------------------- docs
function Test-Docs {
    Write-Host '== docs four-way sync =='
    $readme = Get-Content (Join-Path $root 'README.md') -Encoding UTF8 -Raw
    # 只匹配「版本号形态」（带 v 前缀）的过时引用；不加 v 会误判重力值 "+9.8 变 -9.8"
    Report 'README has no stale v9.8/v9.10' (-not ($readme -match 'v9\.8(?![0-9])|v9\.10(?![0-9])')) 'README.md'
    # 统一入口页按手册要求「会变的量只给取数方法」，不再写死源码文件数
    Report 'README does not hardcode source counts' (-not ($readme -match 'Java\s*\d+\s*个文件')) 'README.md'
    # 正文文档（docs 树，归档区豁免）不得出现旧包名路径
    $legacyHits = @(Get-ChildItem (Join-Path $root 'docs') -Recurse -Filter '*.md' -File |
        Where-Object { $_.FullName -notlike '*\archive\*' } |
        Select-String -Pattern 'com/amoo/dotmatrix/' -SimpleMatch)
    Report 'docs body has no legacy source path' ($legacyHits.Count -eq 0) ("hits=" + $legacyHits.Count)
    # UI 四同步：Str.t() 用到的标题键必须在 Str.java 字典登记，否则英文界面会回退成中文。
    # 组件命名是否更新属产品决策，单独确认，不在此门禁里静默改字符串。
    $strDict = Get-Content (Join-Path $root 'app\src\com\amoo\backscreen\Str.java') -Encoding UTF8 -Raw
    $dictHit = $strDict.Contains('d("背屏工坊"')
    $titleUses = @(Select-String -Path `
        (Join-Path $root 'app\src\com\amoo\backscreen\FrameService.java'), `
        (Join-Path $root 'app\src\com\amoo\backscreen\InstallStatus.java') `
        -Pattern 'Str.t("背屏工坊")' -SimpleMatch)
    Report 'UI title keys registered in Str dict' ($dictHit -and $titleUses.Count -ge 2) `
        ("dictHit=" + $dictHit + " uses=" + $titleUses.Count)
    # 灭屏唤醒通道（DEC-006）：分钟广播注册 + 推帧合流门必须同时在源码里，缺一即灭屏停推。
    $fs = Get-Content (Join-Path $root 'app\src\com\amoo\backscreen\FrameService.java') -Encoding UTF8 -Raw
    Report 'TIME_TICK minute broadcast registered' ($fs.Contains('f.addAction(Intent.ACTION_TIME_TICK)')) 'FrameService.java'
    Report 'push coalescing gate present' ($fs.Contains('pushGate') -and $fs.Contains('push coalesced')) 'FrameService.java'
    # 导出文件名必须避开旧包遗留同名文件：MediaStore 不允许跨应用复用同名，
    # 且 MIME=text/plain 会把 .log 改写成 .txt（按旧名查询就永远查不到 → 无限新建副本）。
    $logSink = Get-Content (Join-Path $root 'app\src\com\amoo\backscreen\LogSink.java') -Encoding UTF8 -Raw
    $bsSrc = Get-Content (Join-Path $root 'app\src\com\amoo\backscreen\BackScreen.java') -Encoding UTF8 -Raw
    Report 'export names avoid legacy collision' `
        ($logSink.Contains('"backscreen-push.txt"') -and $bsSrc.Contains('"backscreen-diag.json"') -and -not $bsSrc.Contains('"dotmatrix-diag.json"')) `
        'LogSink/BackScreen'
    # 文档结构判据（手册 7.1）：链接、层级、元信息、登记、表格形状
    $docCheck = Join-Path $root 'tools\docs-check.ps1'
    $docOut = & $docCheck -Quiet 2>&1
    $docExit = $LASTEXITCODE
    Report 'docs structure check' ($docExit -eq 0) ("exit=" + $docExit + " " + (($docOut | Select-Object -Last 1)))
}

# ---------------------------------------------------------------- deploy
function Test-Deploy {
    Write-Host '== device keepalive (read-only) =='
    if (-not (Test-Path $adbPath)) { Report 'adb available' $false $adbPath; return }
    $state = (& $adbPath -s $serial get-state 2>$null)
    if ($state -notmatch 'device') { Report 'device attached' $false ("state=" + $state); return }
    Report 'device attached' $true $serial

    $pkgDump = AdbShell ('dumpsys package ' + $pkg)
    $vm = [regex]::Match($pkgDump, 'versionName=([^\s]+)')
    Report 'app installed' $vm.Success ("version=" + $vm.Groups[1].Value)

    # 推送节奏决定「应该有哪些保活设施」：默认是 event（翻面即推），
    # 该模式**不应**有常驻心跳唤醒锁 / 整分闹钟；minute 模式才需要它们。
    # 判据不依赖启动日志（push.log 只保留最近 120 行，启动行会被推帧记录挤掉，
    # 依赖它会造成假阴性）。改为读系统当前状态：有 dotmatrix:awake 即 event，
    # 有 dotmatrix:keep 即 minute。
    $power = AdbShell 'dumpsys power'
    $awakeWl = [regex]::Match($power, "PARTIAL_WAKE_LOCK\s+'dotmatrix:awake'[^\r\n]*")
    $wl = [regex]::Match($power, "PARTIAL_WAKE_LOCK\s+'dotmatrix:keep'[^\r\n]*")
    $pushMode = if ($awakeWl.Success -and $awakeWl.Value -match 'ACQ') { 'event' }
                elseif ($wl.Success -and $wl.Value -match 'ACQ') { 'minute' }
                else { 'unknown' }
    Report 'push mode detected' ($pushMode -ne 'unknown') ($pushMode + " (from wakelock state)")

    $awake = ($power -match 'mWakefulness=Awake')
    $winDump = AdbShell 'dumpsys window windows'
    $ovOk = ($winDump -match 'ty=APPLICATION_OVERLAY') -and ($winDump -match 'appop=SYSTEM_ALERT_WINDOW')

    # 冻结开关在两种节奏下都必须为 disabled：系统冻结优先于唤醒锁（DEC-005 / DEC-006）。
    $fz = (AdbShell 'settings get global cached_apps_freezer').Trim()

    if ($pushMode -eq 'minute') {
        $ops = AdbShell ('cmd appops get ' + $pkg + ' SYSTEM_ALERT_WINDOW')
        Report 'overlay grant = allow' ($ops -match 'allow') ($ops.Trim())
        Report 'cached_apps_freezer = disabled' ($fz -eq 'disabled') $fz
        $frozen = ($wl.Success -and ($wl.Value -match 'DISABLED'))
        Report 'dotmatrix:keep registered' $wl.Success ($wl.Value)
        Report 'wakelock not frozen while Awake' (-not ($awake -and $frozen)) ("awake=" + $awake + " frozen=" + $frozen)
        Report 'overlay window currently present' $ovOk 'dumpsys window windows'
    } else {
        Report 'cached_apps_freezer = disabled (event mode)' ($fz -eq 'disabled') $fz
        # 事件模式：不跑每分钟心跳（推送+点屏），但**必须**持 dotmatrix:awake ——
        # 本机加速度计是 non-wakeUp，CPU 一 suspend 事件就不投递，翻面检测会失灵（DEC-006）。
        Report 'no minute heartbeat wakelock (event mode)' (-not ($wl.Success -and $wl.Value -match 'ACQ')) $wl.Value
        Report 'awake wakelock held (flip detection)' ($awakeWl.Success -and ($awakeWl.Value -match 'ACQ')) $awakeWl.Value
        # 闹钟：只查「待触发批次」段。dumpsys alarm 末尾还有 Alarms Stats 历史统计，
        # 里面会保留已取消记录（Reason=alarm_cancelled），直接用关键字匹配会假阳性。
        $alarmDump = AdbShell 'dumpsys alarm'
        $pendingDump = ''
        $pm = [regex]::Match($alarmDump, '(?s)Pending alarm batches.*?(?=Alarms Stats)')
        if ($pm.Success) { $pendingDump = $pm.Value }
        $tickScheduled = ($pendingDump -match 'backscreen\.TICK')
        Report 'no minute alarm scheduled (event mode)' (-not $tickScheduled) ("tickScheduled=" + $tickScheduled)
        # 传感器：查该进程是否真的注册了加速度计（系统状态，不依赖启动日志）
        $pid2 = (AdbShell ('pidof ' + $pkg)).Trim()
        $sensorOk = $false
        if ($pid2 -ne '') {
            $sensorDump = AdbShell 'dumpsys sensorservice'
            $sensorOk = ($sensorDump -match ('pid=' + $pid2))
        }
        Report 'orientation sensing registered' $sensorOk ("pid=" + $pid2)
    }

    $info = Get-KeyHostInfo
    $apiKey = $info[0]
    $code = 0
    try {
        & $adbPath -s $serial forward tcp:18765 tcp:8765 2>$null | Out-Null
        $body = '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}'
        $resp = Invoke-WebRequest -Uri 'http://127.0.0.1:18765/mcp' -Method Post `
            -Headers @{ Authorization = ('Bearer ' + $apiKey) } -ContentType 'application/json' `
            -Body $body -TimeoutSec 8 -UseBasicParsing
        $code = [int]$resp.StatusCode
    } catch { $code = 0 }
    Report 'MCP initialize = 200' ($code -eq 200) ("http=" + $code)

    $pushes = AdbShell ("grep 'push len=' /sdcard/Android/data/" + $pkg + "/files/push.log")
    $last = @(($pushes -split "`n") | Where-Object { $_ -match 'push len=' } | Select-Object -Last 1)
    $lastLine = if ($last.Count -gt 0) { $last[0] } else { '' }
    $m = [regex]::Match($lastLine, '(\d{2}):(\d{2}):(\d{2})')
    $nowText = (AdbShell 'date +%H:%M:%S').Trim()
    $mn = [regex]::Match($nowText, '(\d{2}):(\d{2}):(\d{2})')
    $pushDelta = 99999
    if ($m.Success -and $mn.Success) {
        $lastSec = [int]$m.Groups[1].Value * 3600 + [int]$m.Groups[2].Value * 60 + [int]$m.Groups[3].Value
        $nowSec = [int]$mn.Groups[1].Value * 3600 + [int]$mn.Groups[2].Value * 60 + [int]$mn.Groups[3].Value
        $delta = $nowSec - $lastSec
        if ($delta -lt 0) { $delta += 86400 }
        $pushDelta = $delta
    }
    if ($pushMode -eq 'minute') {
        Report 'recent push within 150s' ($pushDelta -le 150) ("delta=" + $pushDelta + "s last=" + $lastLine.Substring(0, [Math]::Min(40, $lastLine.Length)))
    } else {
        # 事件模式不按时间推帧（只在翻面/亮屏/通知时推），用「前台服务在跑」作健康判据
        $svc = AdbShell ('dumpsys activity services ' + $pkg)
        Report 'foreground service running (event mode)' ($svc -match 'isForeground=true') ('lastPushAgo=' + $pushDelta + 's')
    }

    if ($pushMode -eq 'minute') {
        # 灭屏唤醒通道是否真的在投递（ADR-003）。没有 tick 就没有灭屏刷新窗口。
        $ticks = AdbShell ("grep 'time tick' /sdcard/Android/data/" + $pkg + "/files/push.log")
        $tickLines = @(($ticks -split "`n") | Where-Object { $_ -match 'time tick' })
        $tickDelta = 99999
        if ($tickLines.Count -gt 0) {
            $tk = [regex]::Match($tickLines[-1], '(\d{2}):(\d{2}):(\d{2})')
            if ($tk.Success) {
                $tkSec = [int]$tk.Groups[1].Value * 3600 + [int]$tk.Groups[2].Value * 60 + [int]$tk.Groups[3].Value
                $nowSec2 = [int]$mn.Groups[1].Value * 3600 + [int]$mn.Groups[2].Value * 60 + [int]$mn.Groups[3].Value
                $tickDelta = $nowSec2 - $tkSec
                if ($tickDelta -lt 0) { $tickDelta += 86400 }
            }
        }
        Report 'wakeup channel alive (tick or push recent)' (($tickDelta -le 180) -or ($pushDelta -le 150)) ("tickDelta=" + $tickDelta + "s ticks=" + $tickLines.Count + " pushDelta=" + $pushDelta + "s")
    }
    # 事件模式的传感器判据已在上面「orientation sensing registered」中按系统状态检查，
    # 这里不再重复用日志判断（日志轮转会造成假阴性）。
}

Write-Host ('=== verify.ps1  Mode=' + $Mode + ' ===')
if ($Mode -eq 'all' -or $Mode -eq 'hashes') { Test-Hashes }
if ($Mode -eq 'all' -or $Mode -eq 'key')    { Test-Key }
if ($Mode -eq 'all' -or $Mode -eq 'docs')   { Test-Docs }
if ($Mode -eq 'all' -or $Mode -eq 'deploy') { Test-Deploy }
Write-Host ('=== RESULT: failures=' + $script:fail + ' ===')
if ($script:fail -gt 0) { exit 1 }
exit 0
