$ErrorActionPreference = 'Stop'

$projectRoot = Split-Path -Parent $PSScriptRoot
$sdkRoot = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }

$androidJar = Get-ChildItem "$sdkRoot\platforms\android-*\android.jar" | Sort-Object FullName -Descending | Select-Object -First 1 -ExpandProperty FullName
$d8Bat = Get-ChildItem "$sdkRoot\build-tools\*\d8.bat" | Sort-Object FullName -Descending | Select-Object -First 1 -ExpandProperty FullName

if (-not $androidJar -or -not $d8Bat) {
    throw "Could not locate android.jar or d8.bat under SDK: $sdkRoot"
}

$buildClassesDir = Join-Path $PSScriptRoot "build\classes"
$outResourceDir = Join-Path $projectRoot "shared\resources\mirror"
$outJar = Join-Path $outResourceDir "akit-mirror-agent.jar"

if (Test-Path $buildClassesDir) { Remove-Item $buildClassesDir -Recurse -Force }
New-Item $buildClassesDir -ItemType Directory -Force | Out-Null
New-Item $outResourceDir -ItemType Directory -Force | Out-Null

$javaSrc = Join-Path $PSScriptRoot "src\com\yszln\android\androidkit\agent\MirrorAgent.java"

Write-Host "Compiling MirrorAgent.java with javac --release 8..."
& javac -encoding UTF-8 --release 8 -cp $androidJar -d $buildClassesDir $javaSrc
if ($LASTEXITCODE -ne 0) { throw "javac failed with exit code $LASTEXITCODE" }

$classFiles = Get-ChildItem -Path $buildClassesDir -Filter "*.class" -Recurse | Select-Object -ExpandProperty FullName
Write-Host "Packaging DEX jar to $outJar using $d8Bat..."
& $d8Bat --min-api 24 --lib $androidJar --output $outJar $classFiles
if ($LASTEXITCODE -ne 0) { throw "d8 failed with exit code $LASTEXITCODE" }

Remove-Item (Join-Path $PSScriptRoot "build") -Recurse -Force
Write-Host "Successfully built $outJar ($((Get-Item $outJar).Length) bytes)"
