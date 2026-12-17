#Requires -Version 7.0
[CmdletBinding()]
param([switch]$Test)
$ErrorActionPreference='Stop'
$originalTemp=$env:TEMP
$originalTmp=$env:TMP
$oldGlobal=$env:ZIG_GLOBAL_CACHE_DIR
$oldLocal=$env:ZIG_LOCAL_CACHE_DIR
Push-Location $PSScriptRoot
try {
    $meta=Get-Content -Raw package/appinfo.json | ConvertFrom-Json
    if ($meta.id -ne 'local.tv.nmremote' -or $meta.version -notmatch '^\d+\.\d+\.\d+$') { throw 'Invalid application metadata' }
    $file="dist/$($meta.id)_$($meta.version)_arm.ipk"
    New-Item -ItemType Directory -Force dist | Out-Null
    & .\toolchain\bootstrap.ps1
    if ($Test) { & .\test.ps1 }
    $flags=@('-DCJSON_NESTING_LIMIT=56',('-DNM_VERSION="'+$meta.version+'"'))
    & .\toolchain\build.ps1 -Source @('native/main.c','native/cJSON.c') -OutFile 'package/nmremote' -Image -TTF -Curl -ExtraFlags $flags
    python package_ipk.py $file
    if ($LASTEXITCODE) { throw 'Package assembly failed' }
    python validate_ipk.py $file
    if ($LASTEXITCODE) { throw 'Content validation failed' }
    if ($Test) {
        python test_ipk.py
        if ($LASTEXITCODE) { throw 'Package regression tests failed' }
    }
    $sha=(Get-FileHash -LiteralPath $file).Hash.ToLowerInvariant()
    "$sha  $(Split-Path -Leaf $file)" | Set-Content "$file.sha256" -Encoding ascii
    Write-Output "Verified $file (SHA-256 $sha)"
} finally {
    Pop-Location
    $env:TEMP=$originalTemp
    $env:TMP=$originalTmp
    $env:ZIG_GLOBAL_CACHE_DIR=$oldGlobal
    $env:ZIG_LOCAL_CACHE_DIR=$oldLocal
}
