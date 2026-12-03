param([string]$VN, [string]$VC)
# Write versionName/versionCode back into AndroidManifest.xml (same as sed step in build.sh)
# Keeps UTF-8 without BOM so aapt2 and Chinese labels stay intact.
$p = Join-Path $PSScriptRoot 'AndroidManifest.xml'
$c = [System.IO.File]::ReadAllText($p)
$c = [regex]::Replace($c, 'android:versionCode="[0-9]*"', 'android:versionCode="' + $VC + '"')
$c = [regex]::Replace($c, 'android:versionName="[0-9.]*"', 'android:versionName="' + $VN + '"')
[System.IO.File]::WriteAllText($p, $c, (New-Object System.Text.UTF8Encoding($false)))
Write-Host "manifest version -> $VN ($VC)"
