# Minecraft World Manager — Android companion + WebView

A native Android companion that uses Android's Storage Access Framework (SAF) to request user-granted access to a folder, find Bedrock world directories, package one selected world as a temporary `.mcworld`, and pass it to a browser-side Bedrock LevelDB reader.

## Implemented in this source
- Android folder picker via `ACTION_OPEN_DOCUMENT_TREE`.
- Persisted read permission for the selected folder tree.
- Recursive world discovery for directories containing `level.dat` and `db/`.
- Read-only access; no root, ADB, hidden APIs, or permission bypass.
- Temporary `.mcworld` archive creation for the selected world (96 MB compressed archive cap in this initial bridge).
- Browser integration with `mcbe-leveldb-reader` using its documented `readMcworld()` API.
- Iteration of the returned LevelDb `keys` Map.
- Bedrock chunk-key parsing for 9/10/13/14-byte key forms and dimensions.
- Subchunk v8/v9 parsing, packed block indices, and little-endian NBT palette parsing.
- Chunk selection capped at 50,000 and JSON manifest export.

## Not yet implemented / not claimed
- No complete 3D terrain renderer or vanilla texture renderer yet.
- No mesh optimizer or modified-world export yet. The current export is a selected-chunk metadata manifest.
- No support guarantee for every Bedrock legacy chunk format, every database variant, or every Minecraft release.
- The project has not been tested against your specific Minecraft world or phone yet. A real `.mcworld` sample is required to validate the runtime result.

## Android storage limitation
Android's SAF lets the user grant access only to a chosen folder tree. On Android 11+, the system generally blocks choosing `Android/data` and its descendants. If Minecraft stores worlds in its private `Android/data/com.mojang.minecraftpe` area, this app cannot bypass that restriction. Use Minecraft's built-in **Export World** option to a normal accessible folder, or change Minecraft's storage location if the game offers that option.

Official Android docs:
- https://developer.android.com/training/data-storage/shared/documents-files
- https://developer.android.com/reference/android/content/Intent#ACTION_OPEN_DOCUMENT_TREE

## Decoder references
- `mcbe-leveldb-reader`: https://github.com/HoloPrint-MC/MCBE-LevelDB-reader (MIT; browser and Node support; `readMcworld()` returns the LevelDB reader object)
- Bedrock chunk key format: https://minecraft.wiki/w/Bedrock_Edition_level_format
- Subchunk v8/v9 layout and palette NBT: https://team-lodestone.github.io/Documentation/Bedrock/LevelDB_Output_Array_Formats/Subchunk_Format

The decoder uses the upstream library for LevelDB table/log parsing and this project's code for Bedrock chunk-key and subchunk interpretation. Third-party library is loaded from `esm.sh` at runtime, so the first decode needs internet access.

## Build
Open the folder in Android Studio or AndroidIDE and build `:app:assembleDebug`.
The project uses Android Gradle Plugin 8.7.3, Kotlin 2.0.21, compileSdk 35, minSdk 26, and Java 17.

GitHub Actions build:
1. Push this project to a GitHub repository.
2. Run the workflow **Android Debug APK**.
3. Download the generated `app-debug.apk` artifact.

## Use
1. Install the companion APK.
2. Tap **Beri izin folder Minecraft**.
3. In Android's folder picker, select the parent `minecraftWorlds` folder if accessible.
4. Select a world and tap **Decode world terpilih**.
5. Tap chunk cells to select; export selected coordinates as JSON.

## Memory note
50,000 is a maximum selection/result cap, not a promise that every phone can decode 50,000 complex chunks at once. This first bridge temporarily assembles a `.mcworld` in memory and caps compressed size at 96 MB to avoid unbounded memory use. Large-world streaming is a required next upgrade for bigger worlds.
