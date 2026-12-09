# Ejecutar desde PowerShell en Windows, dentro del proyecto. Requiere conexión y JDK 17.
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$version = '8.9'
$cache = Join-Path $env:TEMP 'aevyra-gradle-8.9'
$archive = Join-Path $env:TEMP 'gradle-8.9-bin.zip'
$gradle = Join-Path $cache 'gradle-8.9\bin\gradle.bat'
if (!(Test-Path $gradle)) {
    Invoke-WebRequest -Uri "https://services.gradle.org/distributions/gradle-$version-bin.zip" -OutFile $archive
    $expected = (Invoke-RestMethod -Uri "https://services.gradle.org/distributions/gradle-$version-bin.zip.sha256").Trim().ToLower()
    $actual = (Get-FileHash $archive -Algorithm SHA256).Hash.ToLower()
    if ($actual -ne $expected) { throw 'La suma SHA-256 de Gradle no coincide.' }
    Expand-Archive -Path $archive -DestinationPath $cache -Force
}
# Generate wrapper in a tiny independent project to avoid needing the SDK at this step.
$tempProject = Join-Path $cache 'wrapper-project'
New-Item -ItemType Directory -Force -Path $tempProject | Out-Null
Set-Content -Path (Join-Path $tempProject 'settings.gradle') -Value "rootProject.name = 'wrapper-bootstrap'"
& $gradle -p $tempProject wrapper --gradle-version $version --distribution-type bin
if ($LASTEXITCODE -ne 0) { throw 'No se pudo generar el wrapper.' }
Copy-Item (Join-Path $tempProject 'gradlew') . -Force
Copy-Item (Join-Path $tempProject 'gradlew.bat') . -Force
Copy-Item (Join-Path $tempProject 'gradle\wrapper\*') 'gradle\wrapper' -Force
Write-Host 'Listo: abre esta carpeta en Android Studio.'
