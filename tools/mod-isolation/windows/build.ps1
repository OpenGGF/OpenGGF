<#
.SYNOPSIS
Build the OpenGGF Windows isolation launcher with MSVC.

.DESCRIPTION
Purpose: compile src\openggf_isolation_launcher.c into
openggf-isolate.exe with CFG, CET shadow-stack compatibility,
ASLR and DEP. With -StrictClangCheck it first compiles the same source with
clang against the MSVC SDK headers at -Wall -Wextra -Werror (CI gate).
Inputs: -Out <directory> (default .\build next to this script).
Origin: seven-phase mod isolation programme, phases 3-5.
#>
param(
    [string]$Out = (Join-Path $PSScriptRoot 'build'),
    [switch]$StrictClangCheck
)
$ErrorActionPreference = 'Stop'

$vswhere = Join-Path ${env:ProgramFiles(x86)} 'Microsoft Visual Studio\Installer\vswhere.exe'
if (-not (Test-Path $vswhere)) { throw 'vswhere.exe not found: install Visual Studio Build Tools with the C++ workload' }
$vs = & $vswhere -latest -products * -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath
if (-not $vs) { throw 'No Visual Studio installation with the x64 C++ tools found' }
$vcvars = Join-Path $vs 'VC\Auxiliary\Build\vcvars64.bat'

New-Item -ItemType Directory -Force -Path $Out | Out-Null
$Out = (Resolve-Path $Out).Path
$src = Join-Path $PSScriptRoot 'src\openggf_isolation_launcher.c'
$exe = Join-Path $Out 'openggf-isolate.exe'
$libs = 'advapi32.lib userenv.lib bcrypt.lib shell32.lib ole32.lib user32.lib'

$lines = @('@echo off', "call `"$vcvars`" >nul || exit /b 1")
if ($StrictClangCheck) {
    $lines += "clang --target=x86_64-pc-windows-msvc -fsyntax-only -Wall -Wextra -Werror -Wno-cast-function-type -D_CRT_SECURE_NO_WARNINGS `"$src`" || exit /b 1"
}
$lines += "cl /nologo /std:c17 /W4 /O2 /GS /sdl /guard:cf /D_CRT_SECURE_NO_WARNINGS `"$src`" /Fe:`"$exe`" /Fo:`"$Out\\`" /link /DYNAMICBASE /NXCOMPAT /HIGHENTROPYVA /guard:cf /CETCOMPAT $libs || exit /b 1"
$script = Join-Path $Out 'build-launcher.cmd'
Set-Content -Path $script -Value $lines -Encoding Ascii
& cmd.exe /d /c "`"$script`""
if ($LASTEXITCODE -ne 0) { throw "launcher build failed ($LASTEXITCODE)" }
Write-Output $exe
