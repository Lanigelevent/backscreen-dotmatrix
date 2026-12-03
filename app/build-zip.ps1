param([string]$Apk, [string]$Dex, [string]$Mode)
# Same as the python zipfile steps in build.sh: append classes.dex (and assets/ in full mode) into the APK.
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open($Apk, 'Update')
try {
    $e = $zip.CreateEntry('classes.dex', [System.IO.Compression.CompressionLevel]::Optimal)
    $es = $e.Open()
    $data = [System.IO.File]::ReadAllBytes($Dex)
    $es.Write($data, 0, $data.Length)
    $es.Close()
    Write-Host 'classes.dex injected'
    if ((Test-Path (Join-Path $PSScriptRoot 'assets'))) {
        $assetsRoot = (Resolve-Path (Join-Path $PSScriptRoot 'assets')).Path
        Get-ChildItem (Join-Path $PSScriptRoot 'assets') -Recurse -File | ForEach-Object {
            $rel = 'assets/' + $_.FullName.Substring($assetsRoot.Length + 1).Replace('\', '/')
            # light 模式跳过钥匙组件（其余预制资源照常打包）
            if ($Mode -ine 'full' -and $rel -eq 'assets/keyhost.apk') { return }
            $e2 = $zip.CreateEntry($rel, [System.IO.Compression.CompressionLevel]::Optimal)
            $s2 = $e2.Open()
            $d2 = [System.IO.File]::ReadAllBytes($_.FullName)
            $s2.Write($d2, 0, $d2.Length)
            $s2.Close()
        }
        Write-Host "assets injected (mode=$Mode)"
    }
} finally { $zip.Dispose() }
