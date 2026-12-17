# Release notes

## 0.7.2

- Moving the pointer across gaps on Home or Search no longer flashes the last button selection.
- Adjacent keyboard keys share the space between them. The selected key stays highlighted while you type with the pointer.
- As a row slides, the highlight follows the current position of the pointer and respects clipped cards.

## 0.7.1

- Remote buttons and the scroll wheel hide the cursor immediately across Home, Search, sign-in, details and playback.
- The highlighted card or key stays selected when you switch to the arrows. Repeated key presses keep pointer movement from stealing focus.
- The player preserves button navigation when you return to the library. Moving the remote deliberately brings the pointer back.
- The release includes a Homebrew Channel feed, an installation guide and the MIT license for the original code.

## 0.7.0

### Playback

- A seek checks the H.264 sequence header as well as resolution, quality, audio format and track before reusing the LG decoder.
- The quality picker skips variants explicitly marked as HEVC, AV1 or VP9. A single source can be refreshed with Red and OK.
- If a replacement audio or quality playlist fails, the previous selection stays active and a message explains what happened.
- With controls hidden, the player redraws a subtitle when it changes or ends. It skips frames that would paint identical text.
- Pressing Left at the first toolbar button keeps focus there. Further presses no longer skip the movie by accident.

### Browsing

- Superseded requests can stop during transfer. Search returns to the keyboard when a platform filter has no matches.
- Search cards keep the provider badge clear of the title. Long playback menus show where you are in the list.
- The artwork loader checks JPEG and PNG dimensions before decoding to reduce memory spikes.

### Building

- The build uses PowerShell, Python and a pinned ARM toolchain. Packaging requires no Node installation.
- The IPK checker verifies every expected asset, its bytes, mode and path, and the package metadata.
- Desktop tests include playback transitions, focus, search, login recovery, artwork caching and subtitle redraws.

## 0.6.2

Fixed a race where a seek could reuse a decoder configured for the previous resolution. Added manual picture refresh.

## 0.6.1

Unified pointer and directional focus across the library, keyboard and player.

## 0.6.0

Added playback cursor timeout, a timeline preview and a decoder hold for slow segment downloads.
