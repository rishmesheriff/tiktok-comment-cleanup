param(
    [string] $SdkRoot = $(if ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { $env:ANDROID_HOME }),
    [string] $JdkHome = $env:JAVA_HOME,
    [string] $BuildToolsVersion = '36.0.0',
    [string] $AndroidJar = '',
    [string] $OutputApk = ''
)

$ErrorActionPreference = 'Stop'
$projectRoot = $PSScriptRoot
if (!$SdkRoot) { throw 'Set ANDROID_SDK_ROOT or pass -SdkRoot.' }
if (!$JdkHome) { throw 'Set JAVA_HOME or pass -JdkHome with a JDK installation.' }
$SdkRoot = (Resolve-Path -LiteralPath $SdkRoot).Path
$JdkHome = (Resolve-Path -LiteralPath $JdkHome).Path
$env:JAVA_HOME = $JdkHome

$tools = Join-Path $SdkRoot "build-tools/$BuildToolsVersion"
if (!$AndroidJar) { $AndroidJar = Join-Path $SdkRoot 'platforms/android-36/android.jar' }
$AndroidJar = (Resolve-Path -LiteralPath $AndroidJar).Path
$javaTools = Join-Path $JdkHome 'bin'
foreach ($tool in @('aapt2.exe', 'aapt.exe', 'd8.bat', 'zipalign.exe', 'apksigner.bat')) {
    if (!(Test-Path -LiteralPath (Join-Path $tools $tool))) { throw "Android Build Tools missing: $tool" }
}
foreach ($tool in @('javac.exe', 'keytool.exe')) {
    if (!(Test-Path -LiteralPath (Join-Path $javaTools $tool))) { throw "JDK tool missing: $tool" }
}

if (!$OutputApk) { $OutputApk = Join-Path $projectRoot 'dist/Comment-Cleanup.apk' }
$OutputApk = [System.IO.Path]::GetFullPath($OutputApk)
New-Item -ItemType Directory -Force -Path (Split-Path $OutputApk -Parent) | Out-Null
$build = Join-Path $projectRoot ('build/' + [Guid]::NewGuid().ToString('N'))
$classes = Join-Path $build 'classes'
$dex = Join-Path $build 'dex'
$source = Join-Path $projectRoot 'src/main'
New-Item -ItemType Directory -Force -Path $classes, $dex | Out-Null
$compiledResources = Join-Path $build 'resources.zip'
$unsigned = Join-Path $build 'unsigned.apk'
$aligned = Join-Path $build 'aligned.apk'

function Check-Command {
    if ($LASTEXITCODE -ne 0) { throw "Android build command failed (exit $LASTEXITCODE)." }
}

& (Join-Path $tools 'aapt2.exe') compile --dir (Join-Path $source 'res') -o $compiledResources
Check-Command
& (Join-Path $tools 'aapt2.exe') link -I $AndroidJar --manifest (Join-Path $source 'AndroidManifest.xml') -o $unsigned $compiledResources
Check-Command
$sources = Get-ChildItem -LiteralPath (Join-Path $source 'java') -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
& (Join-Path $javaTools 'javac.exe') --release 8 -Xlint:-options -encoding UTF-8 -classpath $AndroidJar -d $classes $sources
Check-Command
$classFiles = Get-ChildItem -LiteralPath $classes -Recurse -Filter '*.class' | Select-Object -ExpandProperty FullName
& (Join-Path $tools 'd8.bat') --lib $AndroidJar --min-api 24 --output $dex $classFiles
Check-Command
Push-Location $dex
try {
    & (Join-Path $tools 'aapt.exe') add $unsigned 'classes.dex'
    Check-Command
} finally {
    Pop-Location
}
& (Join-Path $tools 'zipalign.exe') -f 4 $unsigned $aligned
Check-Command

# Generate and retain a local signing key. Never commit this directory.
$signingDir = Join-Path $projectRoot '.signing'
New-Item -ItemType Directory -Force -Path $signingDir | Out-Null
$keyFile = Join-Path $signingDir 'local-signing.p12'
$passwordFile = Join-Path $signingDir 'local-signing-pass.txt'
if (!(Test-Path -LiteralPath $keyFile)) {
    $localPassword = [Guid]::NewGuid().ToString('N') + [Guid]::NewGuid().ToString('N')
    [System.IO.File]::WriteAllText($passwordFile, $localPassword)
    $env:CLEANUP_SIGNING_PASSWORD = $localPassword
    try {
        & (Join-Path $javaTools 'keytool.exe') -genkeypair -alias commentcleanup -keyalg RSA -keysize 2048 -validity 10000 -storetype PKCS12 -keystore $keyFile -storepass:env CLEANUP_SIGNING_PASSWORD -keypass:env CLEANUP_SIGNING_PASSWORD -dname 'CN=Comment Cleanup local build'
        Check-Command
    } finally {
        Remove-Item Env:CLEANUP_SIGNING_PASSWORD -ErrorAction SilentlyContinue
    }
}
$env:CLEANUP_SIGNING_PASSWORD = (Get-Content -LiteralPath $passwordFile -Raw).Trim()
try {
    & (Join-Path $tools 'apksigner.bat') sign --ks $keyFile --ks-key-alias commentcleanup --ks-pass env:CLEANUP_SIGNING_PASSWORD --key-pass env:CLEANUP_SIGNING_PASSWORD --out $OutputApk $aligned
    Check-Command
} finally {
    Remove-Item Env:CLEANUP_SIGNING_PASSWORD -ErrorAction SilentlyContinue
}
& (Join-Path $tools 'apksigner.bat') verify --verbose $OutputApk
Check-Command
& (Join-Path $tools 'zipalign.exe') -c 4 $OutputApk
Check-Command
Get-Item -LiteralPath $OutputApk | Select-Object FullName, Length
