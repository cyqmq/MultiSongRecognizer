@echo off
REM 一键构建 debug APK（自动检测 JDK / Gradle / SDK 路径）
setlocal enabledelayedexpansion

set "SDK_DIR=C:\Android\sdk"
set "GRADLE_DIR=C:\Android\gradle\gradle-8.10.2"

REM 自动查找 JDK 目录
set "JAVA_HOME="
for /d %%d in ("C:\Android\jdk\*") do if not defined JAVA_HOME set "JAVA_HOME=%%d"
if not defined JAVA_HOME (
    echo [错误] 未找到 JDK，请先解压 JDK 到 C:\Android\jdk
    exit /b 1
)

set "PATH=%JAVA_HOME%\bin;%SDK_DIR%\platform-tools;%GRADLE_DIR%\bin;%PATH%"

echo JDK   : %JAVA_HOME%
echo SDK   : %SDK_DIR%
echo Gradle: %GRADLE_DIR%
echo ----------------------------------------

cd /d "%~dp0"
call "%GRADLE_DIR%\bin\gradle.bat" assembleDebug %*
endlocal
