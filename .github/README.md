[![](https://shields.kaki87.net/github/stars/iakdis/librecamera?label=upstream)](https://github.com/iakdis/librecamera)

[![](https://shields.kaki87.net/badge/github.com-main-blue?style=flat&logo=github)](https://github.com/VibedByKaKi/librecamera)
[![](https://shields.kaki87.net/github/stars/VibedByKaKi/librecamera)](https://github.com/VibedByKaKi/librecamera)

# VibedByKaKi/librecamera

Fork of [Libre Camera](https://github.com/iakdis/librecamera), the Android camera app, that saves photos without re-encoding them in Dart.

The upstream project README stays in [README.md](../README.md) at the repository root, and `master` follows upstream.

| [![](assets/get-it-on-github.png)](https://github.com/VibedByKaKi/librecamera/releases/tag/latest) | [![](assets/badge_obtainium.png)](https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fapp%2F%257B%2522id%2522%253A%2522com.vibedbykaki.librecamera%2522%252C%2522url%2522%253A%2522https%253A%252F%252Fgithub.com%252FVibedByKaKi%252Flibrecamera%2522%252C%2522author%2522%253A%2522VibedByKaKi%2522%252C%2522name%2522%253A%2522Libre%2520Camera%2520%2528VibedByKaKi%2520fork%2529%2522%252C%2522preferredApkIndex%2522%253A0%252C%2522additionalSettings%2522%253A%2522%257B%255C%2522includePrereleases%255C%2522%253A%2520true%252C%2520%255C%2522fallbackToOlderReleases%255C%2522%253A%2520true%252C%2520%255C%2522releaseDateAsVersion%255C%2522%253A%2520true%257D%2522%257D) |
| --- | --- |

The APK is a rolling GitHub prerelease on the [`latest`](https://github.com/VibedByKaKi/librecamera/releases/tag/latest) tag. Direct download: [LibreCamera.apk](https://github.com/VibedByKaKi/librecamera/releases/download/latest/LibreCamera.apk). In Obtainium, keep **Include pre-releases** and **Use release date as version** on if you add the repository by hand, because the tag never changes.

The fork's application ID is `com.vibedbykaki.librecamera`, so it installs beside the original app.

## Fixed upstream issues

| Fix | Upstream issue | Commit |
| --- | --- | --- |
| Saving a photo no longer takes many seconds. At most one native encode, and none with compression and flipping off | [iakdis/librecamera#124](https://github.com/iakdis/librecamera/issues/124) | [`0ee8998`](https://github.com/VibedByKaKi/librecamera/commit/0ee8998c881e4a431584fc533a75f6dbbda67d17) |
