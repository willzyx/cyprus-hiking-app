# Cyprus Hiking

An Android app that combines the two maps
[cyprus-trails](https://willzyx.github.io/cyprus-trails/) and
[cyprus-geozones](https://willzyx.github.io/cyprus-geozones/) into one:

- every trail is drawn as a ±50 m band, purple when done and orange when not;
- from zoom 13 the bands show elevation colours instead; done or not done stays in the colour of the centre line;
- the panel shows your progress, the nearest trail ("On trail …" or the distance to it) and the nearest drone geozone;
- inside a geozone the panel shows a red warning.

It is a native app (Kotlin, Jetpack Compose and MapLibre Native) for Android 16 (API 36) only. It is for personal use: install it with adb and do not publish it. The Wikiloc tracks are not covered by the cyprus-trails licence (see that repository's README).

## Building and installing

You need:

- JDK 21;
- the Android SDK with platforms `android-36` and `android-37.2`;
- the two data repositories next to this one, at `../cyprus-trails` and `../cyprus-geozones`. To use other paths, change `cyprusTrailsDir` and `cyprusGeozonesDir` in `gradle.properties`.

```sh
./gradlew assembleRelease       # builds dist/cyprus-hiking-<version>.apk
./gradlew testReleaseUnitTest   # JVM tests against the real data
```

Copy `dist/cyprus-hiking-<version>.apk` to the phone and open it there. Android asks once to allow installing apps from the app you opened it with.

There is only a release build, for 64-bit ARM phones (`arm64-v8a`); the debug variant is switched off in `app/build.gradle.kts`. The APK is signed with this machine's debug key (`~/.android/debug.keystore`). A new version installs over the old one only if it is signed with the same key, so keep a copy of that file: with a different key the app has to be uninstalled first, which drops its cached data and tiles.

For checks on the x86_64 emulator, `./gradlew -Pemulator=true installRelease` builds with the x86_64 libraries as well. That build does not go to `dist/`.

## Where the data comes from

The trails and geozones are downloaded from GitHub Pages on every start, and with **Refresh data** in the layers menu:

- `trails/index.json` and `trails/<id>.geojson`;
- `CYPRUS_GEO_ZONES_MAP_ver09.kml` and `zones-en.json`.

So `trails.py mark <id> done` and a push reach the app without a rebuild. Each file is kept in an HTTP cache. Without a network the app uses that cache, and if a file was never downloaded it uses the copy built into the APK (the sibling repositories at build time). While it shows cached or built-in data, the panel says "Offline · trails and zones from <date>".

The bands are computed on the phone: JTS buffers, then the shapes are cut so that they never overlap, as on the website. This takes a few seconds, so the result is saved in the app's files and reused until the data changes. Until it is ready the map shows the centre lines.

## Map tiles

The base maps are OpenStreetMap, OpenTopoMap and Esri imagery. They are cached as you view them, up to 1 GB, so an area you looked at at home is still there in the mountains without a network. The app never downloads tiles in bulk, because the OSM tile policy forbids it. Requests carry the User-Agent `CyprusHiking/<version> (Android)`.

## Layout of the code

| Path | What |
|---|---|
| `data/` | download, cache and bundled fallback; parsers for trails, KML and translations |
| `geo/` | distances and point-in-polygon, elevation smoothing and levels, bands, GeoJSON |
| `map/` | the MapLibre style, layers and tap handling |
| `location/` | fused location updates |
| `ui/` | the map screen, panel, sheets and icons |
| `MainViewModel.kt` | state, settings and the nearest trail and zone |

MapLibre's zoom is Leaflet's minus one (512-px tiles), so the websites' thresholds are one lower here. Waypoints appear from zoom 15, one above the zoom the locate button follows at (14).
