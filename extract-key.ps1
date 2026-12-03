param([string]$Apk)
Add-Type -AssemblyName System.IO.Compression.FileSystem
$z = [System.IO.Compression.ZipFile]::OpenRead($Apk)
$e = $z.GetEntry('assets/ai-app/manifest.json')
$r = New-Object System.IO.StreamReader($e.Open())
$t = $r.ReadToEnd()
$r.Close()
$z.Dispose()
$key = [regex]::Match($t, '"apiKey":\s*"([0-9a-f]+)"').Groups[1].Value
$pkg = [regex]::Match($t, '"applicationId":\s*"([^"]+)"').Groups[1].Value
Write-Output ("KEY=" + $key)
Write-Output ("PKG=" + $pkg)
