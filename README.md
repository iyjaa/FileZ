# FileZ

A file manager for internal storage inside an Xed-Editor tab.

## Features

- Browse folders and open files in the editor
- Create folders and files, rename, copy, move, delete
- Select multiple items (long press)
- Compress to ZIP or 7z, extract ZIP, 7z and RAR

## Usage

Tap the FileZ (menu lines) icon on the top toolbar. No file needs to be open.

> **Note:** the FileZ icon looks the same as the Xed-Editor menu button (☰). The menu button is at the far left; FileZ is among the toolbar buttons on the right.
Xed-Editor needs storage access ("All files access").

## Limitations

- RAR can only be extracted, and only the RAR4 format
- Encrypted archives are not supported
- No progress bar; do not close Xed-Editor while an operation is running
- Folders containing symbolic links cannot be copied or compressed

## Building

`sh ./compileDebug` (JDK 21 and Android SDK), or use GitHub Actions.
