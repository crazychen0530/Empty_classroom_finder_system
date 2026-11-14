. "$PSScriptRoot\env.ps1"
Push-Location $ProjectRoot
try {
    & mvn -s "$PSScriptRoot\maven-settings.xml" -f backend/pom.xml spring-boot:run
    if ($LASTEXITCODE -ne 0) { throw "Backend exited with code $LASTEXITCODE" }
} finally { Pop-Location }
