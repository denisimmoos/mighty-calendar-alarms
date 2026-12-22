# Third-party notices

Mighty Calendar Alarms contains parts of other projects. This page names them and their licenses.
The app itself is under the [GPL v3.0](LICENSE). The apps it is based on are in the [README](README.md#-credits).

## Clock font

`app/src/main/assets/fonts/clock.ttf`, from [Clock](https://github.com/BlackyHawky/Clock).

- Copyright (c) 2026, BlackyHawky. The Clock project is under the GPL v3.0.
- The "Alarm" and "Label" icons in the font come from Google Material Icons, under the [Apache License 2.0](LICENSE-Apache-2.0).

## Globe map

`app/src/main/assets/globe/land.bin` and `countries.bin`: land and country borders, simplified for this app.

- Map data: [Natural Earth](https://www.naturalearthdata.com), public domain. Made with Natural Earth.
- Taken from [world-atlas](https://github.com/topojson/world-atlas), under the ISC license:

> Copyright 2013-2019 Michael Bostock
>
> Permission to use, copy, modify, and/or distribute this software for any purpose with or without fee is hereby granted, provided that the above copyright notice and this permission notice appear in all copies.
>
> THE SOFTWARE IS PROVIDED "AS IS" AND THE AUTHOR DISCLAIMS ALL WARRANTIES WITH REGARD TO THIS SOFTWARE INCLUDING ALL IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS. IN NO EVENT SHALL THE AUTHOR BE LIABLE FOR ANY SPECIAL, DIRECT, INDIRECT, OR CONSEQUENTIAL DAMAGES OR ANY DAMAGES WHATSOEVER RESULTING FROM LOSS OF USE, DATA OR PROFITS, WHETHER IN AN ACTION OF CONTRACT, NEGLIGENCE OR OTHER TORTIOUS ACTION, ARISING OUT OF OR IN CONNECTION WITH THE USE OR PERFORMANCE OF THIS SOFTWARE.

## Libraries

All of them are under the [Apache License 2.0](LICENSE-Apache-2.0). The versions are in `app/build.gradle`.

| Library | Project |
|---|---|
| `androidx.core:core-remoteviews` | [AndroidX](https://github.com/androidx/androidx) |
| `androidx.documentfile:documentfile` | AndroidX |
| `androidx.preference:preference` | AndroidX |
| `androidx.recyclerview:recyclerview` | AndroidX |
| `androidx.work:work-runtime` | AndroidX |
| `androidx.media3:media3-common` | [AndroidX Media3](https://github.com/androidx/media) |
| `androidx.media3:media3-exoplayer` | AndroidX Media3 |
| `com.google.android.material:material` | [Material Components for Android](https://github.com/material-components/material-components-android) |
| `com.github.martin-stone:hsv-alpha-color-picker-android` | [HSV-Alpha Color Picker](https://github.com/martin-stone/hsv-alpha-color-picker-android) |

These libraries bring others with them, also under the Apache License 2.0: more AndroidX libraries, [Kotlin](https://github.com/JetBrains/kotlin) with its [coroutines](https://github.com/Kotlin/kotlinx.coroutines) and [JetBrains annotations](https://github.com/JetBrains/java-annotations), Guava (`com.google.guava:guava`, [project](https://github.com/google/guava)), [Error Prone annotations](https://github.com/google/error-prone) and [JSpecify](https://github.com/jspecify/jspecify).
