@echo off
REM Compare the setting as data, then disable delayed expansion for paths containing !.
setlocal EnableDelayedExpansion
set "OPENGGF_GC_OPTIONS=-XX:+UseG1GC -XX:MaxGCPauseMillis=5"
if not "!OPENGGF_GC!"=="" (
    if "!OPENGGF_GC!"=="zgc" (
        set "OPENGGF_GC_OPTIONS=-XX:+UseZGC"
    ) else if not "!OPENGGF_GC!"=="default" (
        echo OPENGGF_GC must be default or zgc. 1>&2
        exit /b 2
    )
)
setlocal DisableDelayedExpansion

REM This is a normal, non-certifying local launcher. Keep the distributable in
REM target\ so each worktree keeps its own Maven output.
pushd "%~dp0"
if errorlevel 1 goto :directory_failed

echo Preparing OpenGGF: building the engine and bundled mods...
call mvn -Dmse=off -Dmaven.test.skip=true package -q
if errorlevel 1 goto :package_failed

set "MANIFEST=%CD%\target\openggf-artifact.properties"
if not exist "%MANIFEST%" goto :metadata_missing

set "FINAL_NAME="
for /f "usebackq tokens=1,* delims==" %%A in ("%MANIFEST%") do if "%%A"=="finalName" set "FINAL_NAME=%%B"
if not defined FINAL_NAME goto :metadata_missing

set "JAR=%CD%\target\%FINAL_NAME%-jar-with-dependencies.jar"
if not exist "%JAR%" goto :jar_missing

set "OPENGGF_JAVA=java"
if defined JAVA_HOME set "OPENGGF_JAVA=%JAVA_HOME%\bin\java.exe"
echo Starting OpenGGF...
"%OPENGGF_JAVA%" --enable-native-access=ALL-UNNAMED --add-exports java.base/java.lang=ALL-UNNAMED --add-exports java.desktop/sun.awt=ALL-UNNAMED --add-exports java.desktop/sun.java2d=ALL-UNNAMED %OPENGGF_GC_OPTIONS% -jar "%JAR%"
set "STATUS=%ERRORLEVEL%"
popd
exit /b %STATUS%

:directory_failed
echo Unable to enter launcher directory: %~dp0 1>&2
exit /b 1

:package_failed
set "STATUS=%ERRORLEVEL%"
echo Maven package failed. 1>&2
popd
exit /b %STATUS%

:metadata_missing
echo Maven packaging did not produce a valid artifact manifest: %MANIFEST% 1>&2
popd
exit /b 1

:jar_missing
echo Expected packaged jar not found: %JAR% 1>&2
popd
exit /b 1
