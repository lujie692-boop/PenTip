param([switch]$Online)
$ErrorActionPreference='Stop'
$projectRoot=$PSScriptRoot
$toolRoot='D:\软件\LiveTranslator\tools'
$jdkPath=Join-Path $toolRoot 'zulu17.54.21-ca-jdk17.0.13-win_x64'
$gradlePath=Join-Path $toolRoot 'gradle-8.11.1\bin\gradle.bat'
if (!(Test-Path -LiteralPath $jdkPath) -or !(Test-Path -LiteralPath $gradlePath)) {
    throw '请安装 JDK 17 和 Gradle 8.11.1，或使用 Android Studio 打开本目录。'
}
$env:JAVA_HOME=$jdkPath
$env:Path=(Join-Path $jdkPath 'bin')+';'+$env:Path
$buildRoot=$projectRoot
$mappedDrive=$null
$testLibFolder=Join-Path ([System.IO.Path]::GetTempPath()) 'pentip-local-test-libs'
[System.IO.Directory]::CreateDirectory($testLibFolder) | Out-Null
Copy-Item -LiteralPath (Join-Path $toolRoot 'gradle-8.11.1\lib\junit-4.13.2.jar') -Destination $testLibFolder -Force
Copy-Item -LiteralPath (Join-Path $toolRoot 'gradle-8.11.1\lib\hamcrest-core-1.3.jar') -Destination $testLibFolder -Force
try {
    if ($projectRoot -match '[^\x00-\x7F]') {
        foreach ($driveCandidate in @('P:','Q:','R:','T:','U:','V:','W:','X:','Y:','Z:')) {
            if (!(Test-Path -LiteralPath ($driveCandidate+'\'))) {
                & subst.exe $driveCandidate $projectRoot
                if ($LASTEXITCODE -ne 0) {throw '创建临时构建盘符失败。'}
                $mappedDrive=$driveCandidate
                $buildRoot=$driveCandidate+'\'
                break
            }
        }
        if (!$mappedDrive) {throw '没有可用于中文路径构建的空闲盘符。'}
    }
    $gradleArgs=@('--no-daemon','--console=plain','--project-dir',$buildRoot)
    if (!$Online) {$gradleArgs+='--offline'}
    $gradleArgs+=('-Pandroid.aapt2FromMavenOverride='+(Join-Path $toolRoot 'android-sdk\build-tools\35.0.0\aapt2.exe').Replace('\','/'))
    $gradleArgs+=('-PlocalTestLibs='+$testLibFolder.Replace('\','/'))
    & $gradlePath @gradleArgs 'assembleDebug' 'testDebugUnitTest' 'lintDebug'
    if ($LASTEXITCODE -ne 0) {throw 'Android 构建或检查失败。'}
    $releaseFolder=Join-Path $projectRoot 'releases'
    [System.IO.Directory]::CreateDirectory($releaseFolder) | Out-Null
    Copy-Item -LiteralPath (Join-Path $projectRoot 'app\build\outputs\apk\debug\app-debug.apk') -Destination (Join-Path $releaseFolder 'PenTip-0.3.0-debug.apk') -Force
    Write-Output (Join-Path $releaseFolder 'PenTip-0.3.0-debug.apk')
} finally {
    if ($mappedDrive) {& subst.exe $mappedDrive /d}
}