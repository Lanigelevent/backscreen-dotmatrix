# 文档结构判据（通用说明文档编写手册 §7.1 的落地实现）
# 只验文本属性：链接、结构、字段、期限。不验句子是否为真。
param([switch]$Quiet)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$docsRoot = Join-Path $root 'docs'
$archiveRoot = Join-Path $docsRoot 'archive'

$script:checks = 0
$script:fails = 0
function Report([string]$name, [bool]$ok, [string]$detail) {
    $script:checks++
    if ($ok) {
        if (-not $Quiet) { Write-Host ("  [OK]   " + $name + "  " + $detail) }
    } else {
        $script:fails++
        Write-Host ("  [FAIL] " + $name + "  " + $detail)
    }
}

function Read-Utf8([string]$path) {
    return [System.IO.File]::ReadAllText($path, [System.Text.Encoding]::UTF8)
}

# 剥掉代码围栏内的行，避免文档里的反面示例被自身判据命中
function Get-ProseLines([string[]]$lines) {
    $out = New-Object System.Collections.Generic.List[string]
    $inFence = $false
    foreach ($l in $lines) {
        if ($l.TrimStart().StartsWith('```')) { $inFence = -not $inFence; continue }
        if (-not $inFence) { $out.Add($l) }
    }
    return $out
}

# 去掉行内代码，再做文本匹配
function Remove-InlineCode([string]$s) {
    return [regex]::Replace($s, '`[^`]*`', ' ')
}

$files = @(Get-ChildItem -Path $docsRoot -Recurse -Filter *.md -File |
    Where-Object { $_.FullName -notlike ($archiveRoot + '*') })

# 门面层（仓根统一入口）不要求正文元信息块，但参与链接与结构检查
# 中英双写逐节对齐：英文入口与中文入口同等接受链接与结构判据
$rootReadme = Join-Path $root 'README.md'
$rootReadmeEn = Join-Path $root 'README.en.md'
$linkFiles = $files
if (Test-Path -LiteralPath $rootReadme) { $linkFiles = @($linkFiles) + @(Get-Item -LiteralPath $rootReadme) }
if (Test-Path -LiteralPath $rootReadmeEn) { $linkFiles = @($linkFiles) + @(Get-Item -LiteralPath $rootReadmeEn) }

Report 'scan scope has enough documents' ($files.Count -ge 8) ("documents=" + $files.Count)

# ---------- 1. 元信息字段 ----------
$requiredFields = @('创建日期', '当前状态', '权威范围', '所有者', '复核期限', '主导模式', '上次复核')
$fieldBad = New-Object System.Collections.Generic.List[string]
# 合并版文档（每类一份）允许精简元信息：由 docs/INDEX.md 统一登记权威范围与复核规则；
# MIGRATION 属合并记录，不要求正文元信息。其余文档仍逐份校验。
$indexPath = Join-Path $docsRoot 'INDEX.md'
$indexText = if (Test-Path -LiteralPath $indexPath) { Read-Utf8 $indexPath } else { '' }
foreach ($f in $files) {
    $text = Read-Utf8 $f.FullName
    $head = ($text -split "`n" | Select-Object -First 20) -join "`n"
    $missing = @()
    foreach ($k in $requiredFields) {
        if ($head -notmatch [regex]::Escape($k)) { $missing += $k }
    }
    # 日期格式校验（YYYY-MM-DD）
    $dateBad = $false
    foreach ($m in [regex]::Matches($head, '(复核期限|上次复核|创建日期)\*\*[：:]\s*([^\r\n]*)')) {
        $fieldName = $m.Groups[1].Value
        $val = $m.Groups[2].Value.Trim()
        if ($fieldName -eq '复核期限' -and $val -match '^不适用') { continue }
        if ($val -notmatch '^\d{4}-\d{2}-\d{2}') { $dateBad = $true }
    }
    if ($missing.Count -gt 0 -or $dateBad) {
        $leaf = $f.Name
        $coveredByIndex = ($indexText -ne '') -and ($indexText -match [regex]::Escape($leaf)) -and ($indexText -match '权威范围')
        if ($leaf -like 'MIGRATION*' -or $coveredByIndex) { continue }
        $fieldBad.Add($f.Name + " missing=" + ($missing -join ',') + " dateBad=" + $dateBad)
    }
}
Report 'meta fields present and dated' ($fieldBad.Count -eq 0) (($fieldBad -join ' | '))

# ---------- 2. 标题层级不跳级 + 围栏成对 ----------
$headBad = New-Object System.Collections.Generic.List[string]
$fenceBad = New-Object System.Collections.Generic.List[string]
foreach ($f in $files) {
    $text = Read-Utf8 $f.FullName
    $lines = $text -split "`n"
    $fenceCount = 0
    foreach ($l in $lines) { if ($l.TrimStart().StartsWith('```')) { $fenceCount++ } }
    if (($fenceCount % 2) -ne 0) { $fenceBad.Add($f.Name) }

    $prevLevel = 1
    $inFence = $false
    foreach ($l in $lines) {
        if ($l.TrimStart().StartsWith('```')) { $inFence = -not $inFence; continue }
        if ($inFence) { continue }
        $m = [regex]::Match($l, '^(#{2,6})\s')
        if ($m.Success) {
            $level = $m.Groups[1].Value.Length
            if ($level -gt $prevLevel + 1) {
                $headBad.Add($f.Name + " L" + $prevLevel + "->L" + $level)
                break
            }
            $prevLevel = $level
        }
    }
}
Report 'heading levels do not skip' ($headBad.Count -eq 0) (($headBad -join ' | '))
Report 'code fences are paired' ($fenceBad.Count -eq 0) (($fenceBad -join ' | '))

# ---------- 3. 剩余占位符 / TODO ----------
$placeholderBad = New-Object System.Collections.Generic.List[string]
foreach ($f in $files) {
    $text = Read-Utf8 $f.FullName
    $prose = (Get-ProseLines ($text -split "`n")) -join "`n"
    if ($prose -match '<YYYY-MM-DD>|<文档标题|<相对路径>|<批次>') { $placeholderBad.Add($f.Name + " placeholder") }
    if ($prose -match '(?m)^\s*TODO') { $placeholderBad.Add($f.Name + " TODO") }
}
Report 'no unreplaced placeholders' ($placeholderBad.Count -eq 0) (($placeholderBad -join ' | '))

# ---------- 4. 链接文字不得是泛化词 ----------
# 统一入口页是最大的导航面，链接文字质量必须与正文同等对待，故用 $linkFiles（含 README.md）。
$linkWordBad = New-Object System.Collections.Generic.List[string]
$vague = @('这里', '点击', '详见', '链接', '此处')
foreach ($f in $linkFiles) {
    $text = Read-Utf8 $f.FullName
    $prose = (Get-ProseLines ($text -split "`n")) -join "`n"
    foreach ($m in [regex]::Matches($prose, '\[([^\]]{1,12})\]\(([^)]+)\)')) {
        $label = $m.Groups[1].Value.Trim()
        foreach ($v in $vague) {
            if ($label -eq $v -or $label -eq ($v + '查看')) { $linkWordBad.Add($f.Name + " '" + $label + "'") }
        }
    }
}
Report 'link labels name their target' ($linkWordBad.Count -eq 0) (($linkWordBad -join ' | '))

# ---------- 5. 仓内相对链接存在 ----------
$linkTotal = 0
$linkBad = New-Object System.Collections.Generic.List[string]
foreach ($f in $linkFiles) {
    $text = Read-Utf8 $f.FullName
    $prose = (Get-ProseLines ($text -split "`n")) -join "`n"
    foreach ($m in [regex]::Matches($prose, '\]\(([^)#]+)(#[^)]*)?\)')) {
        $target = $m.Groups[1].Value.Trim()
        if ($target -match '^(https?:|mailto:)') { continue }
        if ($target.StartsWith('#')) { continue }
        $linkTotal++
        $targetPath = $target
        if ($targetPath.StartsWith('./')) { $targetPath = $targetPath.Substring(2) }
        $full = Join-Path $f.DirectoryName $targetPath
        if (-not (Test-Path -LiteralPath $full)) {
            $linkBad.Add($f.Name + " -> " + $target)
        }
    }
}
Report 'relative links resolve' ($linkBad.Count -eq 0) (("links=" + $linkTotal + " broken=" + $linkBad.Count + " " + ($linkBad -join ' | ')))
Report 'link scan has enough entries' ($linkTotal -ge 10) ("links=" + $linkTotal)

# ---------- 6. 表格列数与表头一致 ----------
$tableBad = New-Object System.Collections.Generic.List[string]
foreach ($f in $files) {
    $lines = Get-ProseLines ((Read-Utf8 $f.FullName) -split "`n")
    $i = 0
    while ($i -lt $lines.Count - 1) {
        $cur = $lines[$i]
        $nxt = $lines[$i + 1]
        if ($cur.TrimStart().StartsWith('|') -and $nxt -match '^\s*\|[\s:\-|]+\|\s*$') {
            $hdrCols = ([regex]::Matches($cur, '(?<!\\)\|')).Count
            $j = $i + 2
            while ($j -lt $lines.Count -and $lines[$j].TrimStart().StartsWith('|')) {
                $rowCols = ([regex]::Matches($lines[$j], '(?<!\\)\|')).Count
                if ($rowCols -ne $hdrCols) {
                    $tableBad.Add($f.Name + " row" + ($j + 1) + " cols=" + $rowCols + " hdr=" + $hdrCols)
                    break
                }
                $j++
            }
            $i = $j
        } else {
            $i++
        }
    }
}
Report 'table rows match header columns' ($tableBad.Count -eq 0) (($tableBad -join ' | '))

# ---------- 7. 类目录文档已在树内索引登记 ----------
$indexPath = Join-Path $docsRoot 'INDEX.md'
$indexText = ''
if (Test-Path -LiteralPath $indexPath) { $indexText = Read-Utf8 $indexPath }
$unregistered = New-Object System.Collections.Generic.List[string]
$classDocs = @($files | Where-Object { $_.DirectoryName -ne $docsRoot })
foreach ($f in $classDocs) {
    if ($indexText -notmatch [regex]::Escape($f.Name)) { $unregistered.Add($f.Name) }
}
Report 'class documents registered in INDEX' ($unregistered.Count -eq 0) (($unregistered -join ' | '))

# ---------- 8. 每类目录都有入口文档 ----------
$classDirs = @(Get-ChildItem -Path $docsRoot -Directory |
    Where-Object { $_.Name -match '^\d{2}-' })
$noEntry = New-Object System.Collections.Generic.List[string]
foreach ($d in $classDirs) {
    $hasEntry = (Test-Path -LiteralPath (Join-Path $d.FullName 'README.md')) -or
                (Test-Path -LiteralPath (Join-Path $d.FullName 'INDEX.md'))
    if (-not $hasEntry) { $noEntry.Add($d.Name) }
}
Report 'every class dir has an entry doc' ($noEntry.Count -eq 0) ("dirs=" + $classDirs.Count + " missing=" + ($noEntry -join ','))

# ---------- 9. 归档区有说明文件（归档区存在时才要求） ----------
# 内部仓保留归档区；公开镜像按白名单不含归档区，此时该判据不适用（不是失败）。
if (Test-Path -LiteralPath $archiveRoot) {
    $archiveReadme = Join-Path (Join-Path $archiveRoot '2026-11-06-doc-restructure') 'README.md'
    Report 'archive folder has a README' (Test-Path -LiteralPath $archiveReadme) 'docs/archive/2026-11-06-doc-restructure/README.md'
} else {
    Write-Host '  [SKIP] archive folder absent (mirror without archive)'
}

Write-Host ("=== docs-check: checks=" + $script:checks + " failures=" + $script:fails + " ===")
if ($script:fails -gt 0) { exit 1 } else { exit 0 }
