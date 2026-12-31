# BlinkPlay Podcast source (isolated copy)

This folder contains the original BlinkPlay Podcast screen source copied without modifying its contents.

## Source
- Repository: https://github.com/Akshaynakhale358/BlinkPlay
- Branch/commit: `backup/pre-metrolist-replacement` / `de8306b6e568566846a863d0190a22118cb02fdd`
- Original file: `app/src/main/kotlin/it/vfsfitvnm/vimusic/ui/screens/home/PodcastScreen.kt`
- Copied file: `app/src/main/kotlin/it/vfsfitvnm/vimusic/ui/screens/home/PodcastScreen.kt`

## Scope
Only the Podcast screen source is copied here. The MetroList app source, navigation, player, playlists, and other pages are not changed.

## Existing BlinkPlay dependencies used by this screen
The source imports existing BlinkPlay app components and APIs:
- `LocalPlayerServiceBinder`
- `AlbumItem`, `Header`, `LocalAppearance`, `px`, `semiBold`
- Jetpack Compose UI/Foundation/Material3 and Activity Compose
- Media3 common
- Coil Compose 2.x
- OkHttp
- Kotlin coroutines
- Android JSON/XML APIs

This is a source-preservation copy, not yet a compiled MetroList integration. MetroList uses different package names and some different APIs (including Coil 3 and its own playback connection), so the legacy file must be adapted before it can be built into the MetroList app.
