. "$PSScriptRoot/download.ps1"
Push-Location $PSScriptRoot
try {
    . "$PSScriptRoot/env.ps1"
    Receive-PinnedFile 'https://ziglang.org/download/0.13.0/zig-windows-x86_64-0.13.0.zip' 'zig.zip' 'd859994725ef9402381e557c60bb57497215682e355204d754ee3df75ee3c158'
    if (!(Test-Path -LiteralPath 'zig/zig.exe')) {
        & tar.exe -xf zig.zip
        if ($LASTEXITCODE -ne 0) {throw 'Could not unpack Zig'}
        Rename-Item -LiteralPath 'zig-windows-x86_64-0.13.0' -NewName 'zig'
    }
    Receive-PinnedFile 'https://github.com/webosbrew/native-toolchain/releases/download/webos-d7ed7ee.6/arm-webos-linux-gnueabi_sdk-buildroot_linux-aarch64.tar.bz2' 'sdk.tar.bz2' '45a2d12ff557457d92cde4fddaa77a6f1090fca03adc43bb74397e5e0c379501'
    if (!(Test-Path -LiteralPath 'sdk/usr/lib/libSDL2-2.0.so.0.2400.1')) {
        & python resdk.py
        if ($LASTEXITCODE -ne 0) {throw 'Could not extract webOS SDK'}
    }
    Receive-PinnedFile 'https://files.pythonhosted.org/packages/46/2a/f9697576603dae937727827505a6126a066affb227034e77e6f9068910da/pyelftools-0.33-py3-none-any.whl' 'pyelftools.whl' 'f215ad5f47d3f1373a21496a6c9e0707c622840d0622f23ff7ce08678b020036'
    if (!(Test-Path -LiteralPath 'deps/elftools/__init__.py')) {
        & python -m zipfile -e pyelftools.whl deps
        if ($LASTEXITCODE -ne 0) {throw 'Could not extract pyelftools'}
    }
    New-Item -ItemType Directory -Force fw | Out-Null
    $repo='https://raw.githubusercontent.com/webosbrew/dev-toolbox-cli/2d5a7b6881850d825aa7fdc6c0b5e53c91dc40d3/common/data/'
    foreach ($file in (Get-Content -Raw fwfiles.json | ConvertFrom-Json)) {
        $rel=$file.name.Replace('__','/')
        Receive-PinnedFile ($repo+$rel) ("fw/"+$file.name) $file.hash
    }
    & python curl-import.py
    if ($LASTEXITCODE -ne 0) {throw 'Could not generate curl import list'}
    & .\zig\zig.exe cc -target arm-linux-gnueabi.2.12 -mcpu=cortex_a9 -nostdlib -shared -fPIC '-Wl,-soname,libcurl.so.5' curl-import.s -o curl-import.so
    if ($LASTEXITCODE -ne 0) {throw 'Could not generate link-only curl library'}
    Write-Output 'Ready to cross-compile ARM webOS applications.'
} finally {
    Pop-Location
}
