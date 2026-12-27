# Run with pwsh -File. Exercise the real sample build up to the Maven invocation.
$ErrorActionPreference = 'Stop'
$build = (Resolve-Path "$PSScriptRoot/../../src/test/resources/mods/sample-character-src/build.ps1").Path
$base = New-TemporaryFile
Remove-Item -LiteralPath $base
$root = New-Item -ItemType Directory -Path $base.FullName
$original = [Environment]::CurrentDirectory
Push-Location
try {
    $other = New-Item -ItemType Directory -Path "$root/other"
    $destination = New-Item -ItemType Directory -Path "$root/selected folder"
    $unrelated = New-Item -ItemType Directory -Path "$other/out/src/main/mod" -Force
    $sentinel = Join-Path $unrelated 'runner.png'
    [IO.File]::WriteAllText($sentinel, 'original')
    [Environment]::CurrentDirectory = $other.FullName
    Set-Location -LiteralPath $destination
    function mvn { $global:LASTEXITCODE = 0 }
    & $build engine.jar sdk.jar out
    if ([IO.File]::ReadAllText($sentinel) -ne 'original') {
        throw 'Overwrote the runner in the process working directory'
    }
    $expected = Get-Content -Raw -LiteralPath "$PSScriptRoot/../../src/test/resources/mods/sample-character-src/project/src/main/mod/runner.png.base64"
    $actual = [IO.File]::ReadAllBytes("$destination/out/src/main/mod/runner.png")
    if ([Convert]::ToBase64String($actual) -ne $expected.Trim()) {
        throw 'The selected output did not receive the expected runner'
    }
    $runner = "$destination/out/src/main/mod/runner.png"
    [IO.File]::WriteAllText($runner, 'edited')
    $refused = $false
    try {
        & $build engine.jar sdk.jar out
    } catch {
        $refused = $true
    }
    if (-not $refused -or (Test-Path -LiteralPath "$destination/out/project") -or
            [IO.File]::ReadAllText($runner) -ne 'edited') {
        throw 'The sample build must refuse an existing output before copying anything'
    }
} finally {
    Pop-Location
    [Environment]::CurrentDirectory = $original
    Remove-Item -LiteralPath $root -Recurse -Force
}
