param(
 [Parameter(Mandatory=$true,Position=0)][string[]]$Source,
 [Parameter(Mandatory=$true,Position=1)][string]$OutFile,
 [switch]$Curl,
 [switch]$GLES,
 [switch]$TTF,
 [switch]$Image,
 [switch]$NDL,
 [string[]]$ExtraFlags=@()
)
$ErrorActionPreference='Stop'
. "$PSScriptRoot\env.ps1"
$inc="$PSScriptRoot/sdk/usr/include"
$lib="$PSScriptRoot/sdk/usr/lib"
$flags=@('cc','-target','arm-linux-gnueabi.2.12','-mcpu=cortex_a9','-std=c11','-D_GNU_SOURCE','-O2','-Wall','-Wextra','-fPIE','-pie','-s',"-I$inc","-I$inc/SDL2")+$ExtraFlags
$libs=@("$lib/libSDL2-2.0.so.0.2400.1",'-lm','-ldl','-lpthread')
if($Curl){$libs+="$PSScriptRoot/curl-import.so"}
if($GLES){$libs+="$lib/libGLESv2.so.2.1.0"}
if($TTF){$libs+="$lib/libSDL2_ttf-2.0.so.0.18.0"}
if($Image){$libs+="$lib/libSDL2_image-2.0.so.0.600.2"}
if($NDL){$libs+="$lib/libNDL_directmedia.so.1.0.0"}
& "$PSScriptRoot\zig\zig.exe" @flags @Source @libs -o $OutFile
if($LASTEXITCODE -ne 0){throw 'Compile failed'}
python "$PSScriptRoot\verify.py" $OutFile
if($LASTEXITCODE -ne 0){throw 'Firmware symbol validation failed'}
