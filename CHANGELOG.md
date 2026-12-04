# Changelog

Release-style log of what changed in Kotatsu Next, newest first. Differences from upstream are described
in [CHANGES.md](CHANGES.md); third-party credits in [CREDITS.md](CREDITS.md).
Everything below was written without an Android build on the author's side: CI is the verifier, and items
marked "device test" still need a run on a real phone.

## Unreleased (2026-11)

### Added (alternative layouts)
- Build fix for Kotlin 2.5: `SyncController.requestSyncImpl` declares its `Unit` return type.
- **Appearance > Alternative screen layouts** (off by default): one master switch for screens that have an alternative layout. First one: the color correction screen keeps both previews pinned at the top while the controls scroll under them (portrait; landscape is unchanged). Switching it off returns every screen to the default layout. Device test needed.
- With it on, sensitive tags (list in `res/raw/tags_warnlist`) get a warning-coloured chip in manga lists.

### Fixed (logger and reader review pass)
- **Logger**: redactor no longer masks words that merely contain "token"/"session"; the settings screen refreshes the
  Start/Stop state every second (auto-pause); logcat capture starts at "now" instead of replaying 300 old lines;
  the viewer re-reads files only when the log changed; low-contrast warning colour in light theme.
- **Reader**: page list slicing off-by-one at the last page; a converted page stays marked converted after a reload;
  layout wait uses the next draw pass; AVIF/JXL no longer skipped by the WebP size gate.
- **Database**: deleting a favourite no longer rewrites the deletion time of already-deleted rows.
- Details menu refreshes when reading history appears ("Not interested" hides at once).
- Logger redacts `user:password@` in URLs; filtered Updates and History lists refresh when favourites, tags, downloads or new-chapter counts change; checked ids are pruned while a context popup is open; log rows have a 24dp minimum height.
- Lists: leaving a list that only shows an error/empty placeholder no longer erases the saved jump target; the Updates/lists refresh when new-chapter counts move between titles; the warning tag tint has enough contrast on light chips.
- JPEG XL pages now fail with a clear error (instead of a blank page) when the native codecs are unavailable; the reader shows that message and the log records whether `libssivcodecs` loaded.
- CI and release builds (arm64-v8a and armeabi-v7a) now always build the Rust codecs and fail if the toolchain is missing (`-Pssiv.rust.required=true`); the baseline-profile workflow no longer disables them.
- Source request timing uses a monotonic clock. Removed the duplicate "Animated images" title in the reader sheet.
- SSIV bumped to 1d1e669223 (trim before logging on GPU out-of-memory; sink contract documented).

### Added
- **Logger** (Settings > Debug > Logger, debug and nightly builds), built on the Kermit logging library (dispatch,
  rolling file writer, logcat writer): an in-app log for bug reports that needs no root or adb. It is off until you tap "Start logging" and is off again after every app start; while stopped it
  records nothing and holds no thread or file. Normal mode keeps info, warning and error lines; Full mode keeps
  everything, adds this app's own system log (logcat), every HTTP call and activity lifecycle. Keeps running in
  the background after leaving the screen until you pause it or the app is closed. Rotating files (3 x 1-20 MB),
  passwords, tokens and cookies masked, crashes flushed to the file, why the previous run ended (ANR, killed for
  memory) noted on start. Log viewer with live tail, search (`-word` excludes), level and tag filters, earlier
  sessions, copy, share as zip, clear.
- **Logger extras**: auto-pause timer (15 min to 2 h, Debug > Logger), Add marker action in the viewer, muted tags
  setting, navigation log (`ui.nav`: screens and fragments), source calls with timings (`source`), reader page
  loads (`reader.page`), image loader messages (`img.load`, via Coil's logger), settings changes (`settings`, secret
  values hidden), database open/create (`db`), download cancel/stop, and in Full mode a main-thread watchdog
  (`watchdog`) that logs the stack when the UI freezes for over 2 s. File writes now go through a bounded queue so
  a slow disk never blocks the app; dropped lines are counted. Device test.
- **Image viewer logs** (tag `ssiv`): the image viewer library now has an optional log sink; while the logger runs,
  tile decodes (native or Skia, with timings), JPEG fallbacks, ready/loaded events, tile failures and GPU/scaler
  warnings land in the log. Needs the library build `f231cb0b56` (branch `logging-hook` of the library repo). Device test.
- **Fonts**: Google Sans and Noto Sans are subset to Latin, Greek, Cyrillic, punctuation, symbols and every character
  used in the app's translations (4.7 to 2.1 MB and 2.0 to 1.3 MB); other scripts fall back to the system font. Variable axes kept.
- **Baseline profile**: recorded on an emulator by a GitHub workflow (startup, main screens, settings: about 24,000
  methods and classes) and merged with the hand-written rules; the release build compiles them ahead of time.
- **Logs for the download and optimize pipeline**: why a page was split, converted or kept as downloaded (already
  small, WebP not smaller, too large, native WebP encoder unavailable), failed requests and retries, per-archive
  optimize results. Needed to tell a skipped page from a failed one. Device test.
- **Home button**: a Home action in the toolbar of screens opened over other screens returns to the main
  screen in one tap (Settings > Appearance > Home button, on by default).
- **Quick favourite**: with the option on, tapping the favourite button on a title adds it to a default
  category (asked once), long press opens the category picker. Off by default.
- **Tags**: long tag lists on the details screen show the first ten and a "More" chip; the chip expands them.
- **Description**: long press on the description copies it.
- **Jump back in lists**: History and Favourites remember where you were; after reopening them a "Back to where
  you were" bar scrolls there, paging in more items when needed (Settings > Appearance, on by default).
- **Fast scroller haptics**: a light tick when a new section passes under the thumb and when the drag starts.
- **Themes**: Shana, Erza, Remon, Amber and Sky (same palettes as DropSauce).
- **Scrobbling**: the status picker ignores statuses the tracker does not have (re-reading on MAL and Kitsu)
  instead of clearing the status.
- **Related titles**: the search of the source by the rarest tags now also runs when the other sources of
  related titles gave fewer than four.
- **Animated images options in the reader**: the reader settings sheet has an "Animated images" section
  (enable, autoplay, controls, advance on end, speed, loops); no need to dig into Settings.
- **Crop borders dialog**: clearer wording, shows what the global setting is now, "Follow global / Always / Never"
  per manga, and a shortcut to the global reader settings.
- **PDF to CBZ import**: pick a `.pdf` in the local import screen and it becomes `<name>.cbz`. Pages are
  rendered with the platform `PdfRenderer` (long side 2048 px, 1600 px on low-RAM phones) and encoded as WebP.
  The WebP quality follows the quality of the JPEG images embedded in the PDF (median of the first ones); when
  it cannot be read the quality is 90. Progress is shown in the import notification. Password-protected PDFs
  are refused with a clear error.
- **Backup / restore sections**: per-manga reader settings, per-source settings and the updates feed
  (tracks + track logs) are now part of a backup. Device-specific settings (storage paths, app lock, proxy
  credentials, periodic-backup and Telegram options, incognito, Discord token) are never overwritten by a
  restore. A damaged section no longer stops the other sections from being restored.
- **Crop borders per manga** (Use global / Enabled / Disabled) with a button in the reader bar; toggling the
  global crop setting re-crops open pages immediately. Database v45.
- CI: `build` job (cargo test + `assembleDebug`), `lint-ssiv` native lint job (clang-format, cppcheck,
  glslang, ruff, rust), glslang pinned by version and SHA-256.
- **Dependency versions report** workflow (`dep-versions.yml`, manual, read-only) + `scripts/dep_versions.py`:
  lists the latest stable version of every dependency, plugin and wrapper of the app and SSIV.

- **Open source licenses** screen (Settings > About), AboutLibraries 15.2.0: lists every resolved dependency with its license,
  plus native libraries (libjpeg-turbo, libwebp, jxl-oxide, ...) and upstream projects from `config/aboutlibraries/`.

- **auto-unzip workflow rewritten, strict**: validates zips (CRC, unsafe paths, symlinks, wrapper folder, zips outside the root), verifies every
  file on disk by SHA-256, force-stages gitignored files, fails when a file is not staged / the zip changes nothing / the push is rejected,
  audits origin against the zip afterwards, writes a summary table.

### Changed
- **Build migration to AGP 9.5.2, Gradle 9.9.2, Dagger/Hilt 2.60.1, built-in Kotlin** (app and SSIV). The
  held AndroidX bumps went in with it: Compose BOM 2026.11.01, core-ktx 1.19.1, lifecycle 2.11.1,
  webkit 1.18.0, work 2.12.0. SSIV now compiles against SDK 37 (minSdk stays 23).
- JUnit corrected to 4.13.2 (`6.1.2` does not exist), Spotless 8.12.0, kotlinx.serialization 1.13.0,
  SSIV annotation 1.11.0.
- Reader/renderer: less allocation and lock contention in the GPU tile renderer, safer renderer release,
  bounded prefetch on low-RAM phones (offscreen page limit, tile cap while a GPU filter is on),
  observed bytes-per-pixel for tile budgeting, preview debounce in the colour-filter screen.
- Native (Rust): fallible allocation for every large buffer, canvas caps for GIF/APNG/JXL animation,
  panic-safe JNI handles, overflow checks in release, 64 KiB format sniffing, EINTR-safe file reads.
- Webtoon reader: Ctrl + wheel zoom is multiplicative; seam/misalignment fixes between pages.

### Fixed
- Filter preview now shows the Cleanup filters (deband, denoise, line darkening, binarize): a CPU port of their GPU shaders runs in the same order as the reader chain.
- Restoring a backup no longer erases this device's list scroll checkpoints; dark Shana primary now passes WCAG contrast (4.9:1) with white labels. Logger SSIV hook keeps exception details and no longer swallows errors.
- Optimize images on selected chapters of a downloaded title always answered "No downloaded chapters found":
  a local chapter's address holds the archive name after the `#`, and only the folder was taken from it. The
  selected chapters' archives are now resolved correctly.
- Filters in History, Updates feed and Favourites no longer count favourites or history rows that were
  deleted (sync tombstones) when checking "favourite", categories or reading progress.
- History and Favourites lists refresh when a filter's data (tags, favourite categories) changes, and lists with
  new-chapter badges refresh when the tracker finds chapters.
- Suggestions: rows of titles no longer stored are skipped, top tags are counted per tag, and the relevance score
  stays within 0..1 for titles with more tags than the reader has.
- Reader: restoring a page waits for the jump to be laid out before reporting it, so a neighbouring chapter is no
  longer shown under the wrong title; taps and gesture edges are correct in split-screen / freeform windows.
- Selected titles that leave a list (removed or filtered out) are dropped from the selection.
- Infinite-scroll lists check again after the adapter update is laid out.
- Animated pages: the fade-in wrapped the animation in a Coil `CrossfadeDrawable`, so play/pause, seek bar, step
  buttons and speed could not reach the real drawable (and every frame was scaled twice). Fade is off for
  animated pages and the holder unwraps the drawable. Device test.
- Downloads settings: the quality slider was named "Split image quality" and tied to the split switch, but it is the
  WebP fallback quality for split, converted and optimized pages, and only used with "WebP quality: auto" off.
  Renamed, explained, and enabled only while auto is off.
- Reader settings slider rows: long summaries no longer squeeze the title (summary now under the slider).
- Streamed animated images (GIF/WebP) were drawn from the low-quality preview thumbnail; the reader now asks for
  the full page, so they animate and play/pause works. Device test.
- "Image info" in the reader opened nothing (child sheet died with its parent sheet); it uses the activity now.
- Tall image split on new downloads never finished: the WebP encoder used its slowest effort on huge images;
  effort now scales down with the pixel count.
- Download notification: pause/resume was swallowed by the update throttle and a late update could re-post a
  sticky notification after finish/error. State changes bypass the throttle, pause shows at once, and updates
  after the worker ends are ignored. Device test.
- Release R8 failed with "Optimized resource shrinking requires non-final IDs": `android.r8.optimizedResourceShrinking=false` (classic resource shrinking; `res/raw/keep.xml` still applies). Debug/nightly: LeakCanary's adaptive icon cannot link at minSdk 24, so both build types carry a plain replacement `leak_canary_icon`; `TestMangaRepository` opts in to `InternalParsersApi`.
- Parsers dependency is `1.9.9` (fork synced with upstream; the old 1.9.8 tag had no `src/contract`, so the app could not compile against it). SSIV stays `9.0.0`.
- First Kotlin compile errors after the Stage B bump: `PageHolder` used `R.integer.config_shortAnimTime` (now `android.R`), `MangaGridItemAD` lacked the `View` import, `SyncController.getLastSync` was never defined (reads the value `setLastSync` stores). Next round: `updateList` in `PagesViewModel`/`PagePickerViewModel` is `suspend` (`ChaptersLoader.snapshot()` is), `toCompactListModel` takes `options`, `ExploreViewModel` imports the 2-flow `combine`, the reader overlays use `?.` (they exist only in some layouts). LeakCanary manifest override now covers all its library packages.
- **minSdk raised 23 to 24** (Android 7.0+): Compose Material3 1.5 declares minSdk 24. `uses-sdk tools:overrideLibrary` only for LeakCanary 3.0-alpha-9 (minSdk 26, debug/nightly builds only).
- Restoring a backup on another device no longer imports that device's storage paths.
- Re-bookmarking the same page no longer crashes (upsert).
- A long-press on the tap grid no longer scrolls the page afterwards.
- Suggestions kept the least relevant results; now diversified and most relevant first.
- A chapter with zero pages opened a blank reader; now shows an error with retry.
- Reading history follows a chapter whose id changed after the source refreshed its list.

## Earlier work

See [CHANGES.md](CHANGES.md) for the earlier feature batches (image pipeline, libjpeg-turbo, Rust codecs,
WebP/AVIF/JPEG XL handling, colour correction, downloads, image info, suggestions, alternatives).
