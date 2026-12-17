# Third-party components

The application is an independent client. Service names identify supported providers. No login session, catalogue, stream, Android APK or LG firmware library is included.

| Component | Use and attribution |
| --- | --- |
| [cJSON 1.7.19](https://github.com/DaveGamble/cJSON/tree/v1.7.19) | JSON processing. [MIT notice](native/cJSON-LICENSE.txt) also ships in the IPK. |
| [Manrope](https://github.com/google/fonts/tree/main/ofl/manrope) | Body.ttf and Display.ttf are static weights 550 and 800. [SIL Open Font License](package/Manrope-OFL.txt). |
| [Atkinson Hyperlegible](https://github.com/google/fonts/tree/main/ofl/atkinsonhyperlegible) | Fallback font.ttf. [SIL Open Font License](package/OFL.txt). |
| [Mozilla CA certificates via curl](https://curl.se/docs/caextract.html) | HTTPS trust store. The [bundle](package/cacert.pem) includes attribution. |
| [webOSbrew tools](https://github.com/webosbrew/native-toolchain) and [samples](https://github.com/webosbrew/samples) | Headers, link targets and reference implementations for webOS playback. |
| [Firmware profiles](https://github.com/webosbrew/dev-toolbox-cli/tree/2d5a7b6881850d825aa7fdc6c0b5e53c91dc40d3/common/data) | Reference symbol lists used by the build check. |
| [Zig](https://ziglang.org/), [pyelftools](https://github.com/eliben/pyelftools), [SDL](https://github.com/libsdl-org/SDL) and [pygame-ce](https://github.com/pygame-community/pygame-ce) | Downloaded for compiling, testing or checking binaries. The desktop test uses the SDL DLLs inside the Windows wheel. |

The TV supplies the runtime SDL, SDL_image, SDL_ttf, curl, Starfish and ACB libraries. The build downloads its own pinned dependencies. They are excluded from the repository and IPK.

The twilight artwork comes from [skygen.c](skygen.c) and [the card renderer](native/horizon.h). The three local playback fixtures contain generated color bars with silence or a quiet test tone. The README screenshots use fictional titles and local artwork.

Original application code is distributed under the [MIT License](LICENSE). The component notices above apply to their respective files.
