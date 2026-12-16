---
title: "Reader Modes & Gestures"
wiki_page_id: "page-reader-modes"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [README.md](README.md)
- [CHANGES.md](CHANGES.md)
- [CHANGELOG.md](CHANGELOG.md)
- [app/src/main/res/values/strings.xml](app/src/main/res/values/strings.xml)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/model/Manga.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/model/Manga.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/reader/ui/info/ImageInfoSheet.kt](app/src/main/kotlin/org/koitharu/kotatsu/reader/ui/info/ImageInfoSheet.kt)

</details>

# Reader Modes & Gestures

Kotatsu Next provides a highly customizable reading environment designed to handle various manga, manhwa, and comic formats. The system supports multiple layout modes and a comprehensive gesture engine to facilitate seamless navigation and interaction with high-resolution image content.

## Reading Modes

The application categorizes content into specific reading modes to optimize the viewing experience based on the source material's orientation and structure. Users can manually select these modes or rely on autodetection.

### Available Modes

| Mode | Description | Key Interaction |
| :--- | :--- | :--- |
| **Standard** | Displays pages one by one or in spreads. | Horizontal or vertical swiping/tapping. |
| **Webtoon** | Provides a continuous vertical scroll for long-strip content. | Smooth vertical scrolling. |
| **Bottom to Top** | A vertical pager where the first page starts at the bottom. | Swiping down to move to the next page. |

Sources: [app/src/main/res/values/strings.xml:65-67](app/src/main/res/values/strings.xml#L65-L67), [CHANGES.md:19-20](CHANGES.md#L19-L20)

### Logic and Selection
*  **Autodetection**: The system automatically identifies if a manga is a webtoon based on metadata or page dimensions. Sources: [app/src/main/res/values/strings.xml:433-435](app/src/main/res/values/strings.xml#L433-L435)
*  **Persistence**: The chosen configuration is saved per-manga, ensuring the reader opens with the user's preferred settings for each series. Sources: [app/src/main/res/values/strings.xml:219](app/src/main/res/values/strings.xml#L219)
*  **Two-Page Layout**: In landscape orientation, the reader can display two pages simultaneously. This includes logic for solo cover pages and adjustable scroll sensitivity. Sources: [app/src/main/res/values/strings.xml:626-629](app/src/main/res/values/strings.xml#L626-L629)

## Gestures and Navigation

The gesture system maps physical touch interactions to reader commands. It includes standard page turning, advanced zooming, and specialized utility gestures.

### Tap Navigation
The application uses a "Tap Grid" to define interactive zones on the screen.

*  **Tap Zones**: Users configure specific actions for different screen areas, such as moving to the next/previous page or toggling the UI.
*  **Tap Inversion**: A feature that mirrors the tap grid horizontally (Left-Right), vertically (Top-Bottom), or both. This accommodates different reading directions and hand preferences.
*  **Tap-to-Pan**: When a page is zoomed, a tap moves the view by one screen height/width before turning the page. This is particularly useful for reading high-resolution content without manual dragging.

Sources: [CHANGELOG.md:129-130](CHANGELOG.md#L129-L130), [app/src/main/res/values/strings.xml:611-620](app/src/main/res/values/strings.xml#L611-L620), [CHANGES.md:88-90](CHANGES.md#L88-L90)

### Advanced Gestures

```mermaid
flowchart TD
    Touch[User Touch Input] --> DoubleTap{Double Tap?}
    DoubleTap -- Yes --> ZoomCycle[3-Step Zoom Cycle]
    DoubleTap -- No --> LongPress{Long Press?}
    LongPress -- Yes --> OpenMenu[Reader Menu/Category Picker]
    LongPress -- No --> Rubbing{Rubbing Gesture?}
    Rubbing -- Yes --> EraseImage[Erase/Hide Image]
    Rubbing -- No --> Swipe{Vertical Swipe?}
    Swipe -- Yes --> ChapterSwitch[Pull-to-Switch Chapter]
```

The diagram above illustrates the decision logic for processing advanced gestures within the reader interface.

*  **Double-Tap Zoom**: Kotatsu Next implements a 3-tap cycle for zooming (Fit -> Zoomed -> Original). The maximum zoom level is increased by 100% (2x) to handle high-resolution scans. Sources: [README.md:54-57](README.md#L54-L57), [CHANGELOG.md:1037-1040](CHANGELOG.md#L1037-L1040)
*  **Erase Gesture**: Users can hide specific images (e.g., ads or watermarks) by rubbing their thumb back and forth over the image. The application then allows the user to adjust borders and hide the image permanently. Sources: [CHANGELOG.md:1082-1093](CHANGELOG.md#L1082-L1093)
*  **Pull Gestures**: In Webtoon mode, pulling beyond the top or bottom boundaries triggers a switch to the previous or next chapter. Sources: [app/src/main/res/values/strings.xml:571-574](app/src/main/res/values/strings.xml#L571-L574)

## Image Rendering and Optimization

The reader utilizes an optimized image pipeline based on a specialized fork of the `SubsamplingScaleImageView` (SSIV) library.

### SSIV Features
*  **Tiled Decoding**: The view decodes images in tiles to save memory when viewing extremely large images. Sources: [CHANGES.md:27-30](CHANGES.md#L27-L30)
*  **Native Codecs**: Utilizes `libjpeg-turbo` for high-speed JPEG decoding and Rust-based `ssivcodecs` for JPEG XL and APNG support. Sources: [CHANGES.md:31-35](CHANGES.md#L31-L35), [CHANGELOG.md:43-45](CHANGELOG.md#L43-L45)
*  **Memory Guards**: Downsamples images that exceed 16 MP (64 MB) and stops animation for files larger than 48 MB to prevent crashes on low-RAM devices. Sources: [CHANGES.md:84-86](CHANGES.md#L84-L86)

### Automatic Adjustments
Kotatsu Next includes several "Auto" features that analyze page content in real-time:
*  **Auto Contrast/Brightness/Saturation**: Measures pages on background threads and applies a color matrix to stretch faded scans or dim overly bright pages. Sources: [CHANGES.md:8-12](CHANGES.md#L8-L12)
*  **Auto-Crop Borders**: Analyzes 8 sample points around page edges to detect and remove white or black margins. Sources: [README.md:80](README.md#L80), [CHANGES.md:107-111](CHANGES.md#L107-L111)

## Prefetching Logic

To ensure zero-latency navigation, the reader implements a sophisticated prefetching engine.

| Strategy | Behavior | Condition |
| :--- | :--- | :--- |
| **Ahead Prefetch** | Loads upcoming pages based on user speed. | Standard navigation. |
| **Behind Prefetch** | Queues 2 pages behind the visible one. | Instant back-swipe support. |
| **Chapter Prefetch** | Downloads next 1-5 chapters silently. | Favorite series only. |
| **Failure Memo** | Skips failed pages for 2 minutes. | Prevents hammering dead hosts. |

Sources: [CHANGES.md:92-95](CHANGES.md#L92-L95), [CHANGES.md:102-105](CHANGES.md#L102-L105)

## Summary

The Reader Modes & Gestures system in Kotatsu Next combines high-performance native image processing with a flexible user interface. By supporting diverse layout modes (Standard, Webtoon, Bottom-to-Top) and sophisticated gestures (Erase, Tap-to-Pan, Chapter Pulls), the application maintains performance and usability even when handling high-resolution, long-strip images on resource-constrained Android devices.
