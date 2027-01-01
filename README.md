<p align="center">
  <img src="icon.png" width="96" alt="FileZ icon">
</p>

# FileZ

A file manager for internal storage inside an Xed-Editor tab.

## Features

- Browse folders and open files in the editor
- Create folders and files, rename, copy, move, delete
- Select multiple items (long press)
- Compress to ZIP or 7z, extract ZIP, 7z and RAR

## Requirements

- Xed-Editor version code 115 or newer.

## Installation

Download the `.xed` file from the Releases page, then import it in **Settings → Extensions**.

## Usage

Tap the FileZ (folder) icon on the top toolbar. No file needs to be open.
Xed-Editor needs storage access ("All files access").

## Limitations

- RAR can only be extracted, and only the RAR4 format
- Encrypted archives are not supported
- No progress bar; do not close Xed-Editor while an operation is running
- Folders containing symbolic links cannot be copied or compressed

## Building

`sh ./compileDebug` (JDK 21 and Android SDK), or use GitHub Actions.

## Changes

See [CHANGELOG.md](CHANGELOG.md).

## License

Apache License 2.0. See [LICENSE](LICENSE).
