param([switch]$Build)
. "$PSScriptRoot\env.ps1"
New-Item -ItemType Directory -Force "$ProjectRoot\runtime" | Out-Null
if ($Build -or !(Test-Path "$ProjectRoot\backend\target\classroom-system-1.0.0.jar")) {
    & mvn -q -s "$PSScriptRoot\maven-settings.xml" -f "$ProjectRoot\backend\pom.xml" package
    if ($LASTEXITCODE -ne 0) { throw 'Backend build failed' }
}
if (Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue) {
    throw 'Port 8080 is already in use. Stop the existing application before restarting.'
}
Copy-Item "$ProjectRoot\backend\target\classroom-system-1.0.0.jar" "$ProjectRoot\runtime\campus-app.jar" -Force
$p = Start-Process -FilePath "$env:JAVA_HOME\bin\java.exe" -ArgumentList '-jar','runtime/campus-app.jar' -WorkingDirectory $ProjectRoot -RedirectStandardOutput "$ProjectRoot\runtime\backend.log" -RedirectStandardError "$ProjectRoot\runtime\backend-error.log" -WindowStyle Hidden -PassThru
$p.Id | Set-Content "$ProjectRoot\runtime\backend.pid"
for ($i=0;$i -lt 30;$i++) {
    Start-Sleep -Seconds 1
    if ($p.HasExited) { Get-Content "$ProjectRoot\runtime\backend.log" -Tail 25; throw 'Backend startup failed' }
    try {
        $status=Invoke-RestMethod 'http://127.0.0.1:8080/api/system/status' -TimeoutSec 3
        if ($status.code -eq 200) { $status.data | ConvertTo-Json -Depth 5; Write-Output 'Open http://localhost:8080'; exit 0 }
    } catch {}
}
throw 'Startup timed out; see runtime/backend.log'
