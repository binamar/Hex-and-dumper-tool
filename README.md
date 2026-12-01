# BinLab

**BinLab** is an offline Android binary inspection utility built in pure Java (no AndroidX, programmatic UI, `minSdk 24`, `targetSdk 34`) for studying large binaries (`libil2cpp.so`), IL2CPP `global-metadata.dat`, and Unity `UnityFS` asset bundles directly on a phone.

## Features

- **Paged Hex Viewer & Editor (70MB+ safe)**
  - Uses Storage Access Framework (`ACTION_OPEN_DOCUMENT`), copies once to app cache, and streams 4 KB pages via `RandomAccessFile` (never loads full files into memory).
  - Tap any byte to edit, undo step-by-step, search by hex bytes or UTF-8 text, jump to hex offsets, and save as a new file with automatic rotating `.bak` backups.
- **ELF64 + ARM64 Patch Helper**
  - Parses ELF64 `PT_LOAD` segments (`libil2cpp.so`), converts `RVA <-> VA <-> File Offset`, and applies verified ARM64 instruction patches (`return true`, `return false`, `return integer N`, `NOP`).
  - Parses ELF64 `.dynsym` / `.symtab` function symbols and lets you tap any symbol to jump straight to its file offset in the hex editor.
- **IL2CPP `global-metadata.dat` Reader v1**
  - Validates `0xFAB11BAF` magic and metadata versions `v24`, `v27`, `v29` (failing cleanly on unsupported versions).
  - Dumps class, method, and field names with search filtering, `.txt` export, and tap-to-jump to each entry's metadata offset in the hex editor.
  - *Note on `libil2cpp.so` method addresses:* Automatic `CodeRegistration` / `MetadataRegistration` recovery for stripped binaries is intentionally omitted because struct layouts differ per Unity sub-version and require `.rela.dyn` relocation + prologue heuristics; instead, ELF64 symbol tables and metadata record offsets are linked directly.
- **UnityFS Asset Bundle Inspector**
  - Parses UnityFS headers, block tables, and directory entries, decompresses `None`, `LZ4`/`LZ4HC` (`lz4-java`), and `LZMA` (`org.tukaani:xz`), filters internal files, and extracts any entry to a new file.
- **Dedicated Error Screens**
  - Clear modal error details with recovery hints and one-tap clipboard copy on file I/O, ELF, metadata, or UnityFS failures.

## Build & Release

- **Gradle:** `8.9` | **AGP:** `8.5.2` | **Java:** `17`
- **CI:** `.github/workflows/build.yml` runs `gradle assembleDebug --no-daemon`, outputs `BinLab.apk`, and publishes the APK to GitHub Releases.
