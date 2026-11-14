$ErrorActionPreference = 'Stop'
$ProjectRoot = Split-Path $PSScriptRoot -Parent
# Optional local password file; runtime/ is excluded from Git and Docker.
$databasePasswordFile = Join-Path $ProjectRoot 'runtime\mysql-password'
if (!$env:DB_PASSWORD -and (Test-Path -LiteralPath $databasePasswordFile)) {
    $env:DB_PASSWORD = (Get-Content -LiteralPath $databasePasswordFile -Raw).Trim()
}
$jdk17 = 'C:\Program Files\Java\jdk-17'
if (Test-Path -LiteralPath "$jdk17\bin\java.exe") { $env:JAVA_HOME = $jdk17 }
$env:OpenCV_DIR = Join-Path $ProjectRoot 'third_party\opencv\build\x64\vc15\lib'
$env:CURL_HOME = Join-Path $ProjectRoot 'third_party\curl'
$env:Path = "$env:JAVA_HOME\bin;$ProjectRoot\third_party\opencv\build\x64\vc15\bin;$env:CURL_HOME\bin;$env:Path"
# A persistent, local signing key; excluded from version control with runtime/.
if (!$env:CAMERA_SECRET_KEY) {
    $cameraKeyFile = Join-Path $ProjectRoot 'runtime\camera.key'
    if (!(Test-Path -LiteralPath $cameraKeyFile)) {
        New-Item -ItemType Directory -Force (Split-Path $cameraKeyFile) | Out-Null
        $cameraKeyBytes = New-Object byte[] 32
        $cameraRng = [Security.Cryptography.RandomNumberGenerator]::Create()
        try { $cameraRng.GetBytes($cameraKeyBytes) } finally { $cameraRng.Dispose() }
        [Convert]::ToBase64String($cameraKeyBytes) | Set-Content -LiteralPath $cameraKeyFile
    }
    $env:CAMERA_SECRET_KEY = (Get-Content -LiteralPath $cameraKeyFile -Raw).Trim()
}
if (!$env:JWT_SECRET) {
    $keyFile = Join-Path $ProjectRoot 'runtime\jwt.key'
    if (!(Test-Path -LiteralPath $keyFile)) {
        New-Item -ItemType Directory -Force (Split-Path $keyFile) | Out-Null
        $keyBytes = New-Object byte[] 48
        $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
        try { $rng.GetBytes($keyBytes) } finally { $rng.Dispose() }
        [Convert]::ToBase64String($keyBytes) | Set-Content -LiteralPath $keyFile
    }
    $env:JWT_SECRET = (Get-Content -LiteralPath $keyFile -Raw).Trim()
}
