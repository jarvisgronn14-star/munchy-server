$ErrorActionPreference = 'Stop'
$Version = '1.21.11'
$Api = "https://fill.papermc.io/v3/projects/paper/versions/$Version/builds?channel=STABLE"
$Headers = @{ "User-Agent" = "MunchySMP-Setup/1.0 (https://example.invalid/munchysmp)" }
Write-Host "Setting up MunchySMP for Minecraft $Version..." -ForegroundColor Cyan
$Builds = Invoke-RestMethod -Uri $Api -Headers $Headers
$Build = $Builds | Select-Object -First 1
if (-not $Build -or -not $Build.downloads.'server:default'.url) { throw "No stable Paper build found for Minecraft $Version. Check https://papermc.io/downloads/paper" }
$JarUrl = $Build.downloads.'server:default'.url
Invoke-WebRequest -Uri $JarUrl -Headers $Headers -OutFile (Join-Path $PSScriptRoot 'paper.jar')
Write-Host "Downloaded Paper build $($Build.id)." -ForegroundColor Green
Write-Host 'Checking Java 21...'
$Java = Get-Command java -ErrorAction SilentlyContinue
if (-not $Java) { Write-Warning 'Java was not found. Install a Java 21 JDK/JRE, then run this script again.' }
else { java -version }
if (Get-Command mvn -ErrorAction SilentlyContinue) {
  Write-Host 'Building MunchySMP plugin...'
  Push-Location $PSScriptRoot
  try { mvn -B clean package; if ($LASTEXITCODE -ne 0) { throw 'Maven build failed.' } }
  finally { Pop-Location }
  New-Item -ItemType Directory -Force -Path (Join-Path $PSScriptRoot 'plugins') | Out-Null
  Copy-Item (Join-Path $PSScriptRoot 'target/munchysmp-core-2.0.0.jar') (Join-Path $PSScriptRoot 'plugins/') -Force
  Write-Host 'MunchySMP plugin installed.' -ForegroundColor Green
} else {
  Write-Warning 'Maven is not installed, so the plugin was not built. Build it with GitHub Actions or install Maven 3.9+ and run: mvn clean package. Then copy target/munchysmp-core-2.0.0.jar into plugins/.'
}
Write-Host 'Setup download complete. Read README-FIRST.txt before starting.' -ForegroundColor Green
