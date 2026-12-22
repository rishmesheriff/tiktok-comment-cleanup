param([string] $JdkHome = $env:JAVA_HOME)

$ErrorActionPreference = 'Stop'
if (!$JdkHome) { throw 'Set JAVA_HOME or pass -JdkHome.' }
$javaTools = Join-Path (Resolve-Path -LiteralPath $JdkHome).Path 'bin'
$projectRoot = Split-Path $PSScriptRoot -Parent
$classes = Join-Path $projectRoot ('build/test-' + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Force -Path $classes | Out-Null
$rules = Join-Path $projectRoot 'src/main/java/com/commentcleaner/android/UiRules.java'
$test = Join-Path $PSScriptRoot 'UiRulesTest.java'

& (Join-Path $javaTools 'javac.exe') -encoding UTF-8 -d $classes $rules $test
if ($LASTEXITCODE -ne 0) { throw 'Compilation failed.' }
& (Join-Path $javaTools 'java.exe') -cp $classes com.commentcleaner.android.UiRulesTest
if ($LASTEXITCODE -ne 0) { throw 'UI rule tests failed.' }
