<div align="center">
  <a href="https://github.com/Ero-gamer/support-palestine-banner/blob/master/Markdown-pages/Support.md">
    <img src="https://raw.githubusercontent.com/Ero-gamer/support-palestine-banner/master/banner-project.svg" alt="Support Palestine" width="100%" />
  </a>
</div>

<br>

<div align="center">
  <img src="./design/app-icons/readme-icon.svg" alt="Kotatsu Next icon: a green cat reading an open book" width="240" height="240" />
</div>

<div align="center">
  <img src="https://readme-typing-svg.demolab.com?font=Fira+Code&weight=600&size=28&pause=1000&color=C792EA&center=true&vCenter=true&width=640&lines=Kotatsu+Next;Your+manga+universe%2C+FOSS+%26+adfree;About+1%2C000+sources+%7C+Material+You" alt="Typing SVG" />
</div>

<br>

<div align="center">

[![Android](https://img.shields.io/badge/Android-7.0+-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/Ero-gamer/Kotatsu-Next)
[![License](https://img.shields.io/github/license/Ero-gamer/Kotatsu-Next?style=for-the-badge&color=blue)](LICENSE)
[![FOSS](https://img.shields.io/badge/FOSS-100%25-success?style=for-the-badge)](https://github.com/Ero-gamer/Kotatsu-Next)
[![Stars](https://img.shields.io/github/stars/Ero-gamer/Kotatsu-Next?style=for-the-badge&color=yellow)](https://github.com/Ero-gamer/Kotatsu-Next/stargazers)
[![Forks](https://img.shields.io/github/forks/Ero-gamer/Kotatsu-Next?style=for-the-badge&color=orange)](https://github.com/Ero-gamer/Kotatsu-Next/network)
[![Total Downloads](https://img.shields.io/github/downloads/Ero-gamer/Kotatsu-Next/total?style=for-the-badge&color=blue&label=Downloads)](https://github.com/Ero-gamer/Kotatsu-Next/releases)
[![Latest Release](https://img.shields.io/github/v/release/Ero-gamer/Kotatsu-Next?style=for-the-badge&color=green&label=Latest)](https://github.com/Ero-gamer/Kotatsu-Next/releases/latest)

</div>

<br>

<div align="center">

> **Kotatsu Next** is a free, open-source manga · webtoon · manhua reader for Android,
> forked from [Kotatsu Redo](https://github.com/Kotatsu-Redo/Kotatsu-redo) with about 1,000 working built-in sources.
> The goal: preserve everything upstream does well, then make it better: a faster image pipeline,
> GPU page filters, trackers that link themselves, and a Compose UI.

</div>

---

## ✨ Features at a Glance

<div align="center">

| 📚 Content | 🎨 Experience | 🔧 Utility |
|:---:|:---:|:---:|
| About 1,000 manga sources | Material You + Expressive theme | Cross-device sync |
| Search by name, genre & status | Standard + Webtoon reader | Password / fingerprint lock |
| Favorites & categories | GPU page filters | Offline downloads + CBZ |
| History, incognito mode | 12 selectable app icons | Trackers + library import |
| Local CBZ, PDF, EPUB, OPDS | Reading stats ("Wrap") | Android 7.0+ support |

</div>

<details>
<summary>📋 Kotatsu Next exclusive features</summary>
<br>

**Image quality and filters (GPU, per manga)**
- **Vibrance, Sharpen (RCAS or Adaptive-Sharpen), Deband and Denoise** run on the GPU per tile: Vibrance restores washed-out colors while keeping natural ones (manhua, webtoons, colored manga); Sharpen makes blurry scans crisp (experimental, resource intensive).
- **Thicken art lines** and **Thin art lines** (opposites) for bold or fine line art, **auto contrast / brightness / saturation**, and a **color overlay with blend modes** (normal, multiply, screen, overlay, lighten, darken). Every filter has an (i) info button, and every value is saved per manga or globally.
- **Native image pipeline**: libjpeg-turbo tiled JPEG decoding (2x to 6x faster, correct on 10000x5000 strips), optional Rust JPEG XL and animated PNG decoders with automatic Skia fallback, AVIF, wide-gamut JXL converted to sRGB, and smart tile prefetch that skips formats without cheap region decoding to save RAM on low-end phones.
- **Animated images** (APNG, WebP, GIF, AVIF, JXL) play in paged readers, including pages inside local CBZ archives.

**Reader**
- **Max zoom doubled (2x)** with a 3 double-tap zoom cycle, a **vertical slider** option, **tap inversion** (left-right / top-bottom / both) and **crop borders per manga** (global / on / off; JPEG XL and AVIF pages are measured too).
- **Reader presets** (Default, Performance, Custom sliders) for the page window and loads, plus webtoon seam fixes and **Hide forever** (rub a page with your thumb to never see an image again).
- **Disable the automatic Cloudflare captcha solver** for all sources in one setting.

**Library, trackers and sources**
- **Trackers**: Shikimori, AniList, MyAnimeList, Kitsu and **MangaBaka** (OAuth2 PKCE). **Auto-track** links a manga on a confident title match while you read, **Link existing library** and **Import from tracker** screens fill your library from your lists.
- **OPDS catalogues** with downloads into the library, and **comic EPUB** import next to **PDF to CBZ** import (pages stored as WebP, quality taken from the JPEGs embedded in the PDF).
- **Find similar** across the sources you pick, a search **status filter** (ongoing / finished / paused / dropped / upcoming), range and select-all selection on more list screens.
- **Smarter suggestions, related rows and history** (diversified suggestions, local related fallback, history survives a source renumbering its chapters, source scope choice when looking for alternatives).
- **Downloads**: 3-stage page pipeline, adaptive rate-limit gate, truncated or short pages rejected and retried, WebP conversion with automatic quality, a Compose **manage downloads** screen.

**App**
- **New app icon** (a cat reading a manga book) with **12 designs x 6 variants** (auto day/night, black, white, transparent, monochrome for themed icons, full color) selectable in Settings > Appearance > App icon. All launcher icons are lossless vectors.
- **Compose screens**: reading stats bento ("Wrap"), manage downloads, OPDS, tracker import and linking, Privacy and content settings. The Expressive theme is the default on fresh installs; settings are grouped into collapsible categories.
- **Optimized Backup & Restore**: per-manga reader settings, per-source settings and the updates feed are saved; this device's storage paths, app lock and proxy are kept on restore; every section restores independently.
- **In-app logger** (Settings > Debug > Logger; debug and nightly builds): off until you start it, secrets masked, searchable viewer, share as zip, so bug reports need no adb.
- **Open source licenses screen** (Settings > About), generated at build time with AboutLibraries.

Release notes: [CHANGELOG.md](CHANGELOG.md). All other differences from upstream: [CHANGES.md](CHANGES.md). Docs: [docs/](docs/DOCUMENTATION.md) · Third-party licenses: [CREDITS.md](CREDITS.md)

</details>

<details>
<summary>📋 Full feature list</summary>
<br>

- 📚 **About 1,000 manga sources** — online catalogues with search by name, genre, status and more
- ⭐ **Favorites & history** — user-defined categories, bookmarks and incognito mode
- 📥 **Offline reading** — download manga; CBZ, PDF and EPUB import, OPDS catalogues
- 🎨 **Material You UI** — optimized for phones, tablets and desktop, Expressive theme by default
- 📖 **Customizable reader** — standard & webtoon modes, full gesture support, GPU color and sharpness filters
- 🔔 **Notifications** — new chapter alerts, updates feed and filtered recommendations
- 🔗 **Tracker integration** — Shikimori, AniList, MyAnimeList, Kitsu, MangaBaka
- 🔒 **Privacy** — password / fingerprint protection
- 🔄 **Cross-device sync** — automatic sync across devices on the same account
- 📱 **Legacy support** — Android 7.0+

</details>

---

## 📸 Screenshots

<details>
<summary>Click to show/hide screenshots</summary>

<div align="center">

### 📱 Phone

<img src="./metadata/en-US/images/phoneScreenshots/1.png" alt="Phone 1" width="240"/>
<img src="./metadata/en-US/images/phoneScreenshots/2.png" alt="Phone 2" width="240"/>

### 🖥️ Tablet

<img src="./metadata/en-US/images/tenInchScreenshots/1.png" alt="Tablet 1" width="380"/>
<img src="./metadata/en-US/images/tenInchScreenshots/2.png" alt="Tablet 2" width="380"/>

</div>

</details>

---

## ☕ Support the Project

<div align="center">

*Kotatsu Next is and always will be 100% free.*
*If you'd like to fuel development, any donation is deeply appreciated* 🙏

</div>

<br>

![Bitcoin](https://img.shields.io/badge/Bitcoin-EAB300?style=for-the-badge&logo=Bitcoin%20SV&logoColor=white)
```
19Zks5VmhPtPPiZNHQUv71vfLyEeCtec2T
```

![Tether](https://img.shields.io/badge/USDT%20(TRC20)-168363?style=for-the-badge&logo=tether&logoColor=white)
```
TAxmtUbhiWEgY9bDQbgaaTPcmoS8EfJkKR
```

![Ethereum](https://img.shields.io/badge/Ethereum-3C3C3D?style=for-the-badge&logo=ethereum&logoColor=white)
```
0x7f92c4a838286a48f007419c9707f9096dc6675d
```

![Solana](https://img.shields.io/badge/Solana-9945FF?style=for-the-badge&logo=solana&logoColor=white)
```
5KCKZtKtYd9J5UB4VW3HJny4cBWKAJktmGUkfxsdsh9S
```

![TON](https://img.shields.io/badge/TON-0098EA?style=for-the-badge&logo=telegram&logoColor=white)
```
UQAN5OUU7YjxFPEPP0-LC62lWL_CF_LqgVhz9qjbvzLhb74F
```

![Binance](https://img.shields.io/badge/Binance%20ID%20(UID)-F0B90B?style=for-the-badge&logo=binance&logoColor=white)
```
583622748
```

---

> [!CAUTION]
> **Free and Open-Source Android is under threat.** Google will turn Android into a locked-down platform, restricting your freedom to install apps of your choice.
> Make your voice heard → [keepandroidopen.org](https://keepandroidopen.org/)

---

## 🤝 Contributing

<div align="center">

[![PRs Welcome](https://img.shields.io/badge/PRs-welcome-brightgreen?style=for-the-badge&logo=github)](CONTRIBUTING.md)

</div>

Have an idea or a fix? Pull requests are welcome!
Please read [CONTRIBUTING.md](CONTRIBUTING.md) before submitting.

---

## 📄 License

<div align="center">

[![GNU GPLv3](https://www.gnu.org/graphics/gplv3-127x51.png)](http://www.gnu.org/licenses/gpl-3.0.en.html)

</div>

You may copy, distribute and modify this software as long as you track changes/dates in source files. Any modifications to or software including (via compiler) GPL-licensed code must also be made available under the GPL along with build & install instructions.

---

<details>
<summary>⚠️ DMCA Disclaimer</summary>
<br>

The developers of this application have no affiliation with the content available in the app and do not store or distribute any content. This application should be considered a web browser — all content accessible through it is freely available on the Internet. All DMCA takedown requests should be sent to the owners of the website where the content is hosted.

</details>

---

## 🙏 Acknowledgments

Full list of open-source libraries (app and SSIV) with sources and licenses: [CREDITS.md](CREDITS.md).

<div align="center">

*Kotatsu Next stands on the shoulders of giants.*

</div>

Kotatsu Next is built upon the exceptional work of the [Kotatsu](https://github.com/KotatsuApp/Kotatsu) project — this fork wouldn't exist without it. Huge thanks to:

| Who | Why |
|---|---|
| [Kotatsu developers](https://github.com/KotatsuApp/Kotatsu) | For the outstanding open-source manga reader foundation |
| Kotatsu community | Contributions, testing and ongoing support |
| [Weblate translators](https://hosted.weblate.org/engage/kotatsu/) | Localizing Kotatsu for the world |
| [Kotatsu-Redo](https://github.com/Kotatsu-Redo/kotatsu-parsers-redo) | Continued parser development and maintenance; suggestions, history and alternatives logic ported from Kotatsu Redo (GPL-3.0) |
| [DropSauce](https://github.com/HuzaifaKhalid1311/DropSauce) (GPL-3.0) | Backup/restore hardening ideas, per-manga/source/feed backup sections, PDF import idea |
| [TachiyomiSY](https://github.com/jobobby04/TachiyomiSY) (Apache-2.0), [Mihon](https://github.com/mihonapp/mihon) (Apache-2.0) | Reader design ideas |
| [AboutLibraries](https://github.com/mikepenz/AboutLibraries) (Apache-2.0) | Open source licenses screen |
| [Telephoto](https://github.com/saket/telephoto) (Apache-2.0) | Zoomable-image design ideas |
| [APNG4Android](https://github.com/penfeizhou/APNG4Android) (Apache-2.0) | Animated WebP frame-by-frame decoding pattern |
| [Mangayomi](https://github.com/kodjodevf/mangayomi) | Reader behaviour studied (prefetch behind, black-border crop vote) |
| [AMD FidelityFX](https://github.com/GPUOpen-Effects/FidelityFX-FSR) (MIT), [Adaptive-Sharpen](https://github.com/bacondither/Adaptive-sharpen) (BSD-2-Clause), [SweetFX](https://github.com/CeeJayDK/SweetFX) (MIT), [Anime4K](https://github.com/bloc97/Anime4K) (MIT) | GPU filters: RCAS sharpening, Adaptive-Sharpen, Vibrance, and the idea behind Thin art lines |
| [Kermit](https://github.com/touchlab/Kermit) (Apache-2.0) | In-app logger |
| [Shikimori](https://shikimori.one), [AniList](https://anilist.co), [MyAnimeList](https://myanimelist.net), [Kitsu](https://kitsu.app), [MangaBaka](https://mangabaka.org) | Tracker services (their APIs, no code) |
| [libjpeg-turbo](https://github.com/libjpeg-turbo/libjpeg-turbo), [libwebp](https://github.com/webmproject/libwebp), [jxl-oxide](https://github.com/tirr-c/jxl-oxide), [libavif](https://github.com/AOMediaCodec/libavif) | Native image codecs (licenses in [CREDITS.md](CREDITS.md)) |

<br>

<div align="center">

<img src="https://raw.githubusercontent.com/catppuccin/catppuccin/main/assets/footers/gray0_ctp_on_line.svg?sanitize=true" width="100%" alt="footer"/>

</div>
