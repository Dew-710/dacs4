$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
function Test-RestaurantEndpoint([string]$Url) {
    try { $null = Invoke-RestMethod -Uri $Url -TimeoutSec 2; return $true } catch { return $false }
}
if (!(Test-RestaurantEndpoint 'http://127.0.0.1:8000/health')) {
    Start-Process -FilePath python -ArgumentList @('-B','ai-service/server.py') -WindowStyle Hidden -RedirectStandardError ai-errors.log
}
if (Test-RestaurantEndpoint 'http://127.0.0.1:8080/api/menu') {
    Write-Output 'http://localhost:8080/'
    return
}
$local = '.\.tools\apache-maven-3.9.11\bin\mvn.cmd'
if (Test-Path -LiteralPath $local) {
    & $local "-Dmaven.repo.local=$PWD/.tools/repository" -B -ntp -f backend/pom.xml package
} else {
    & mvn -B -ntp -f backend/pom.xml package
}
if ($LASTEXITCODE) {throw 'Maven build failed'}
& java -jar backend/target/restaurant-1.0.0.jar
