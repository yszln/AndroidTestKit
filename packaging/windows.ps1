param(
    [string]$Version = $(if ($env:ANDROIDKIT_VERSION) { $env:ANDROIDKIT_VERSION } else { '0.1.0' }),
    [string]$GitHubRepository = $(if ($env:ANDROIDKIT_GITHUB_REPOSITORY) { $env:ANDROIDKIT_GITHUB_REPOSITORY } else { 'yszln/AndroidTestKit' })
)

$ErrorActionPreference = 'Stop'
if ($Version -notmatch '^(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]{0,4})$' -or
    [int]$Matches[1] -gt 255 -or [int]$Matches[2] -gt 255 -or [int]$Matches[3] -gt 65535) {
    throw 'Version must be MAJOR.MINOR.PATCH within Windows Installer limits (255.255.65535).'
}
$updateOptions = @()
if ($GitHubRepository) {
    if ($GitHubRepository -notmatch '^[a-zA-Z0-9-]+/[a-zA-Z0-9_.-]+$' -or $GitHubRepository -match '/\.{1,2}$') {
        throw 'GitHubRepository must use owner/repository format.'
    }
    $updateOptions = @('--java-options', "-Dandroidkit.github.repository=$GitHubRepository")
}
# Runtime image contains only the JDK modules the app needs (far smaller than java.se).
# base/desktop/instrument/net.http/sql/jdk.unsupported come from jdeps; management+naming are used by logging and mDNS;
# jdk.charsets decodes GBK adb output; zipfs and crypto.ec are used by archives and HTTPS.
$runtimeModules = 'java.base,java.desktop,java.instrument,java.net.http,java.sql,java.management,java.naming,jdk.unsupported,jdk.crypto.ec,jdk.zipfs,jdk.charsets'
# jlink: strip debug info, headers and man pages, compress the image.
$jlinkOptions = '--strip-debug --no-header-files --no-man-pages --compress zip-9'
# Low-memory JVM options: serial GC (no concurrent GC threads), eager heap shrinking, capped heap and code cache,
# compact object headers (JDK 25) and C1-only compilation (no C2 compiler thread memory).
$memoryOptions = @(
    '-XX:+UseSerialGC', '-Xms32m', '-Xmx768m',
    '-XX:MinHeapFreeRatio=10', '-XX:MaxHeapFreeRatio=30',
    '-XX:ReservedCodeCacheSize=64m', '-XX:TieredStopAtLevel=1',
    '-XX:+UseCompactObjectHeaders', '-Xss512k'
)
$memoryJavaOptions = @()
foreach ($option in $memoryOptions) { $memoryJavaOptions += @('--java-options', $option) }

# Get-FileHash can be missing when the module path is altered in CI; use .NET directly.
function Get-Sha256([string]$Path) {
    $stream = [System.IO.File]::OpenRead($Path)
    try {
        $sha = [System.Security.Cryptography.SHA256]::Create()
        try { return ([System.BitConverter]::ToString($sha.ComputeHash($stream)) -replace '-', '') } finally { $sha.Dispose() }
    } finally { $stream.Dispose() }
}
$projectRoot = Split-Path -Parent $PSScriptRoot
$appIcon = Join-Path $PSScriptRoot 'androidkit.ico'
$buildDir = Join-Path $projectRoot 'build'
$outputDir = Join-Path $buildDir 'distributions\windows'
$jpackage = if ($env:JAVA_HOME) {
    Join-Path $env:JAVA_HOME 'bin\jpackage.exe'
} else {
    (Get-Command jpackage.exe -ErrorAction Stop).Source
}
if (-not (Test-Path -LiteralPath $jpackage -PathType Leaf)) {
    throw 'Set JAVA_HOME to a Windows JDK 25 installation with jpackage.'
}
$jdkVersion = & $jpackage --version
if ($LASTEXITCODE -ne 0 -or $jdkVersion -notmatch '^([0-9]+)' -or [int]$Matches[1] -lt 25) {
    throw 'Windows packaging needs JDK 25 or later. Set JAVA_HOME before running the build.'
}

New-Item -ItemType Directory -Path $buildDir -Force | Out-Null
$workDir = New-Item -ItemType Directory -Path (Join-Path $buildDir ('windows-package-' + [guid]::NewGuid()))
$originalPath = $env:Path
try {
    $inputDir = New-Item -ItemType Directory -Path (Join-Path $workDir.FullName 'input')
    # Collect the Fluent icons actually imported by the code; only these are packaged (the icon library has ~5800 classes, ~40 MB).
    $usedIcons = Get-ChildItem -Path (Join-Path $projectRoot 'shared\src'), (Join-Path $projectRoot 'desktopApp\src') -Recurse -Filter *.kt |
        Select-String -Pattern 'import\s+fluent\.ui\.system\.icons\.regular\.(\w+)' |
        ForEach-Object { $_.Matches[0].Groups[1].Value } | Sort-Object -Unique
    $iconList = Join-Path $workDir.FullName 'used-icons.txt'
    Set-Content -LiteralPath $iconList -Value $usedIcons -Encoding ASCII
    # Use Amper's JVM runtime classpath so dependencies with identical jar names are preserved.
    # The staging step also drops native libraries of other OSes and unused icons.
    & (Join-Path $projectRoot 'kotlin.bat') run --project-dir $projectRoot -m desktopApp `
        --no-compose-hot-reload --main-class com.yszln.android.androidkit.PackagingClasspath -- $inputDir.FullName $iconList
    if ($LASTEXITCODE -ne 0) { throw 'Amper failed to stage the JVM runtime classpath.' }

    & $jpackage --type app-image --name AndroidKit --app-version $Version `
        --icon $appIcon `
        --dest $workDir.FullName --input $inputDir.FullName --main-jar AndroidKit.jar `
        --add-modules $runtimeModules --jlink-options $jlinkOptions @memoryJavaOptions @updateOptions
    if ($LASTEXITCODE -ne 0) { throw 'jpackage failed to create the Windows app image.' }

    $appImage = Join-Path $workDir.FullName 'AndroidKit'
    $archiveName = "AndroidKit-$Version-windows-portable.zip"
    Compress-Archive -LiteralPath $appImage -DestinationPath (Join-Path $workDir.FullName $archiveName)

    $wixArchive = Join-Path $buildDir 'wix314-binaries.zip'
    $wixHash = '6AC824E1642D6F7277D0ED7EA09411A508F6116BA6FAE0AA5F2C7DAA2FF43D31'
    if (!(Test-Path -LiteralPath $wixArchive -PathType Leaf) -or
        (Get-Sha256 $wixArchive) -ne $wixHash) {
        $download = Join-Path $workDir.FullName 'wix314-binaries.zip'
        Invoke-WebRequest -UseBasicParsing -Uri 'https://github.com/wixtoolset/wix3/releases/download/wix3141rtm/wix314-binaries.zip' -OutFile $download
        if ((Get-Sha256 $download) -ne $wixHash) {
            throw 'WiX archive SHA-256 mismatch.'
        }
        Move-Item -LiteralPath $download -Destination $wixArchive -Force
    }

    $wixDir = Join-Path $workDir.FullName 'wix'
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    [System.IO.Compression.ZipFile]::ExtractToDirectory($wixArchive, $wixDir)
    $env:Path = "$wixDir;$originalPath"
    & $jpackage --type exe --name AndroidKit --app-version $Version --app-image $appImage `
        --icon $appIcon `
        --dest $workDir.FullName --win-menu --win-per-user-install --win-dir-chooser `
        --win-upgrade-uuid 'c641f5ee-5ff8-429f-a5cf-e851c66c03d3'
    if ($LASTEXITCODE -ne 0) { throw 'jpackage failed to create the Windows installer.' }

    New-Item -ItemType Directory -Path $outputDir -Force | Out-Null
    $installerName = "AndroidKit-$Version-windows-setup.exe"
    Move-Item -LiteralPath (Join-Path $workDir.FullName "AndroidKit-$Version.exe") `
        -Destination (Join-Path $outputDir $installerName) -Force
    Move-Item -LiteralPath (Join-Path $workDir.FullName $archiveName) `
        -Destination (Join-Path $outputDir $archiveName) -Force
    Write-Host "Windows packages: $outputDir"
} finally {
    $env:Path = $originalPath
    if ((Resolve-Path -LiteralPath $workDir.FullName).ProviderPath -eq $workDir.FullName -and
        $workDir.Parent.FullName -eq $buildDir -and !$workDir.LinkType) {
        Remove-Item -LiteralPath $workDir.FullName -Recurse -Force
    }
}
