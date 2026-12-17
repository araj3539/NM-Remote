#Requires -Version 7.0
$ErrorActionPreference='Stop'
Push-Location $PSScriptRoot
$originalPath=$env:PATH
try {
    . .\toolchain\download.ps1
    if (!(Test-Path toolchain/zig/zig.exe)) { throw 'Run .\build.ps1 -Test to bootstrap the compiler first.' }
    New-Item -ItemType Directory -Force .test | Out-Null
    Receive-PinnedFile 'https://github.com/libsdl-org/SDL/releases/download/release-2.30.11/SDL2-devel-2.30.11-VC.zip' '.test/sdl.zip' '6E524B5F0E3ECD9FE3B439336B5E7C3FE597E8823E8E62C8E3074D335E9CA7D9'
    Receive-PinnedFile 'https://files.pythonhosted.org/packages/c0/1b/da9186e5b88714c16fdb23bc4ba0bca4a75c21e3a5cf9607765773f68d22/pygame_ce-2.5.8-cp313-cp313-win_amd64.whl' '.test/libs.whl' 'f495b0eb7a5c54c59da58e964bc7f68073c3f43cf307729fd48309104a04c190'
    python -m zipfile -e .test/sdl.zip .test
    if ($LASTEXITCODE) {throw 'SDL header extraction failed'}
    python -m zipfile -e .test/libs.whl .test
    if ($LASTEXITCODE) {throw 'SDL library extraction failed'}
    Copy-Item toolchain/sdk/usr/include/SDL2/SDL_image.h,toolchain/sdk/usr/include/SDL2/SDL_ttf.h .test/SDL2-2.30.11/include/
    $env:PATH="$PSScriptRoot\.test\pygame;$originalPath"
    python check_transition.py after
    if ($LASTEXITCODE) {throw 'Transition harness generation failed'}
    $libs=@('.test/pygame/SDL2.dll','.test/pygame/SDL2_image.dll','.test/pygame/SDL2_ttf.dll')
    foreach ($src in 'native/test.c','native/cache_test.c','buffercheck.c','transition_compare.c') {
        $exe="$PSScriptRoot/.test/$([IO.Path]::GetFileNameWithoutExtension($src)).exe"
        & .\toolchain\zig\zig.exe cc -target x86_64-windows-gnu '-I.test/SDL2-2.30.11/include' -std=c11 -O1 -DCJSON_NESTING_LIMIT=56 $src native/cJSON.c @libs -o $exe
        if ($LASTEXITCODE) { throw "Compile failed for $src" }
        Push-Location package
        try {
            & $exe
            if ($LASTEXITCODE) { throw "Test failed for $src" }
        } finally { Pop-Location }
    }
} finally { $env:PATH=$originalPath; Pop-Location }
