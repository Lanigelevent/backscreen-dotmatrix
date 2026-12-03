# Regenerate SHA256SUMS.txt for RELEASE ARTIFACTS ONLY.
# Release-engineering practice applied here:
#   - relative filenames generated from the artifact directory
#   - no source / docs / keystore / build intermediates mixed in
#   - no UTF-8 BOM (PowerShell 5.1 Set-Content -Encoding UTF8 writes one)
#   - regenerate on every artifact change; a stale list is worse than none
# Verify entries with any SHA-256 tool (for example Get-FileHash).
$root = Split-Path -Parent $PSScriptRoot
$files = @(Get-ChildItem $root -File | Where-Object {
    $_.Name -like 'dotmatrix-native-*-full.apk'
} | Sort-Object Name)
$lines = foreach ($f in $files) {
    $h = (Get-FileHash -Algorithm SHA256 $f.FullName).Hash.ToLower()
    "$h  ./$($f.Name)"
}
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllText(
    (Join-Path $root 'SHA256SUMS.txt'),
    (($lines -join "`r`n") + "`r`n"),
    $utf8NoBom)
Write-Host ("entries=" + $lines.Count)
