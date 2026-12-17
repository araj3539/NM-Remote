# Windows build tools for webOS 4.x

Requires Windows x64, PowerShell 7, Python 3.10 or newer, tar.exe and curl.exe. Extract this directory to a short path with enough space for the SDK and compiler. Run the commands from the extracted directory.

~~~powershell
.\bootstrap.ps1
.\build.ps1 -Source .\render.c -OutFile .\render.elf
~~~

The first command downloads the pinned build inputs into this directory and checks SHA-256 digests. Zig 0.13.0 for Windows compiles for ARM Linux soft float. The webOSbrew archive contains Linux tools. Only the target headers and libraries from that archive are used. No Linux executable runs on Windows.

Replace render.c with the application's C source or supply a PowerShell array of source paths. Run the build from the directory containing the application when working with relative paths. Only package the output executable and your application assets. The SDL2 and curl libraries come from the TV. Never copy curl-import.so into a package. It is a link-time import table for the older firmware's libcurl.so.5 and contains no curl implementation.

The optional -Curl, -TTF, -Image and -NDL switches request those libraries at link time. Only standard SDL2 and basic curl imports were checked with the included minimal builds. Prefer SDL_Renderer acceleration. The optional -GLES link flag uses an SDK graphics library whose exported symbols are absent in the reference firmware lists, so direct GLES calls will fail this build's conservative symbol check.

verify.py checks the ARM soft-float ELF, its interpreter, shared-library names and required dynamic symbols against two webOSbrew sample firmware profiles, W18R 05.50.15 and W19P 05.40.20. A pass does not prove compatibility with a particular TV, remote button mapping, GPU use or actual frame rate. Optional imports resolved through dlsym are outside this check. The renderer smoke test creates a single frame, then exits. No TV connection is made.

Sources
* https://ziglang.org/download/
* https://github.com/webosbrew/native-toolchain/releases/tag/webos-d7ed7ee.6
* https://github.com/webosbrew/dev-toolbox-cli/tree/2d5a7b6881850d825aa7fdc6c0b5e53c91dc40d3/common/data
* https://pypi.org/project/pyelftools/0.33/
