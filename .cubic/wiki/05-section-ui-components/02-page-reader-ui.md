---
title: "Reader UI & Controls"
wiki_page_id: "page-reader-ui"
---

<details>
<summary>Relevant source files</summary>
The following files were used as context for generating this wiki page:

- [CHANGES.md](CHANGES.md)
- [README.md](README.md)
- [app/src/main/res/values/strings.xml](app/src/main/res/values/strings.xml)
- [app/src/main/kotlin/org/koitharu/kotatsu/reader/ui/info/ImageInfoSheet.kt](app/src/main/kotlin/org/koitharu/kotatsu/reader/ui/info/ImageInfoSheet.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt](app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/model/Manga.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/model/Manga.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/model/MangaSource.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/model/MangaSource.kt)
</details>

# Reader UI & Controls

The **Reader UI & Controls** system provides the primary interface for consuming manga, webtoons, and other digital comics within Kotatsu-Next. It encompasses multiple reading modes, sophisticated image processing filters, and a highly customizable gesture and input control scheme. The system supports various content formats, including JPEG, PNG, WebP, AVIF, and JPEG XL, while maintaining performance through adaptive memory management and hardware-accelerated rendering.

Sources: [README.md:12-16](README.md#L12-L16), [CHANGES.md:2-10](CHANGES.md#L2-L10)

## Reading Modes and Paging Architecture

The reader supports two primary layout engines: a standard paged viewer for traditional manga and a vertical strip viewer for webtoons.

### Available Reading Modes
*  **Standard:** A traditional horizontal pager.
*  **Webtoon:** A vertical continuous scroll mode optimized for long strips.
*  **Bottom to top:** A vertical pager where the first page starts at the bottom.
*  **Right-to-left:** Traditional manga orientation support for paged modes.

Sources: [CHANGES.md:23-24](CHANGES.md#L23-L24), [app/src/main/res/values/strings.xml:65-67](app/src/main/res/values/strings.xml#L65-L67)

```mermaid
flowchart TD
    Start[User Opens Chapter] --> ModeCheck{Read Mode?}
    ModeCheck -->|Standard| Pager[Horizontal ViewPager2]
    ModeCheck -->|Webtoon| Recycler[Vertical RecyclerView]
    ModeCheck -->|Bottom to top| VPager[Vertical Pager Inverse]
    
    Pager --> Gestures[Gesture Control Delegate]
    Recycler --> Gestures
    VPager --> Gestures
```

*This diagram shows the initial layout routing based on the selected reading mode.*

## Control Systems and Input Handling

User interaction is handled via a flexible tap grid and hardware input mapping.

### Gesture and Tap Controls
The reader implements a tap grid system where the screen is divided into zones. Users can configure specific actions for single and long taps in these zones.

*  **Tap to Pan:** When zoomed, taps pan the image by one screen length before turning the page.
*  **Tap Inversion:** Users can mirror the tap zones horizontally, vertically, or both.
*  **3-Tap Zoom Cycle:** A specific double-tap sequence that cycles through custom zoom levels (e.g., fit to screen, 2x zoom).
*  **Erase Gesture:** A specialized rub gesture allows users to permanently hide specific areas of an image (e.g., logos or ads).

Sources: [CHANGES.md:21-22](CHANGES.md#L21-L22), [CHANGES.md:144-147](CHANGES.md#L144-L147), [app/src/main/res/values/strings.xml:135-140](app/src/main/res/values/strings.xml#L135-L140)

### Hardware Controls
*  **Volume Buttons:** Can be mapped to switch pages.
*  **Navigation Inversion:** Swaps the direction of hardware keys (left/up/down/right) and volume buttons.
*  **Ergonomic Control:** Optionally ensures hardware keys always switch to the "next" page regardless of reading direction.

Sources: [app/src/main/res/values/strings.xml:436-444](app/src/main/res/values/strings.xml#L436-L444)

## Visual Adjustments and Image Processing

Kotatsu-Next includes a complex image pipeline that applies real-time color correction and clarity filters.

### Color and Tone Correction
The application calculates page statistics (contrast, brightness, saturation) in the background to apply automated corrections.

| Filter | Description | Behavior |
| :--- | :--- | :--- |
| **Auto Contrast** | Measures page and stretches tones to full black/white. | Disables manual contrast slider when active. |
| **Auto Brightness** | Adjusts pages toward a target (Paper: 248, Color: 128). | Lightens dark pages; darkens overly bright ones. |
| **Auto Saturation** | Measures and boosts dull color pages. | Only boosts; never lowers saturation. |
| **Color Overlay** | Mixes a flat color (Amber, Sepia, etc.) over the page. | Controlled via RGB/Opacity sliders. |

Sources: [CHANGES.md:4-10](CHANGES.md#L4-L10), [app/src/main/res/values/strings.xml:614-645](app/src/main/res/values/strings.xml#L614-L645)

### Sharpness and Clarity
*  **RCAS (Robust Contrast Adaptive Sharpening):** AMD FidelityFX-based sharpening that limits overshoot and halos.
*  **Adaptive-Sharpen:** Edge-aware sharpening for upscaled or blurry scans.
*  **Smart Sharpening:** Automatically reduces sharpening on screentone (dot-pattern) pages to prevent moiré patterns.

Sources: [CHANGES.md:20-22](CHANGES.md#L20-L22), [app/src/main/res/values/strings.xml:511-520](app/src/main/res/values/strings.xml#L511-L520), [app/src/main/res/values/strings.xml:653-662](app/src/main/res/values/strings.xml#L653-L662)

```mermaid
flowchart TD
    Image[Raw Image Data] --> Stats[Page Stats Pass]
    Stats --> Matrix[Color Matrix Calculation]
    Matrix --> GPU[GPU Filter Chain]
    
    subgraph GPU Filters
    F1[Grayscale/Invert] --> F2[RCAS/Adaptive Sharpen]
    F2 --> F3[Deband/Denoise]
    F3 --> F4[Color Overlay]
    end
    
    GPU --> Display[Tiled UI Renderer]
```

*This diagram illustrates the image processing pipeline from raw data to the final display.*

## Image Information and Pixel Analysis

Users can access detailed metadata for any page via the `ImageInfoSheet`.

### Metadata Inspection
The `ImageInspector` class extracts data without fully decoding the image.
*  **Basic Info:** Resolution (MP), file size, MIME type, and bit depth.
*  **ICC Profiles:** Detects if a profile is embedded.
*  **Compression Quality:** Estimates quality (0-100) for lossy formats (JPEG, WebP, AVIF) by analyzing headers and quantization tables.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/reader/ui/info/ImageInfoSheet.kt:70-125](app/src/main/kotlin/org/koitharu/kotatsu/reader/ui/info/ImageInfoSheet.kt#L70-L125), [CHANGES.md:46-51](CHANGES.md#L46-L51)

### Pixel Analysis Tool
For images with missing or unreliable headers, the reader provides a pixel analysis tool. It recompresses a 384x384 sample at multiple quality levels to find the "dip" in luma error, identifying the original compression level.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/reader/ui/info/ImageInfoSheet.kt:208-230](app/src/main/kotlin/org/koitharu/kotatsu/reader/ui/info/ImageInfoSheet.kt#L208-L230), [CHANGES.md:52-57](CHANGES.md#L52-L57)

## Performance Presets

The reader settings include adaptive performance profiles to balance memory usage and loading speed.

| Preset | Pages Ahead | Pages Behind | Description |
| :--- | :--- | :--- | :--- |
| **Default** | 2-3 | 1 | Standard behavior for most devices. |
| **Performance** | Adaptive | 2 | Higher prefetch limits for fast scrolling. |
| **Memory Saver** | 0-1 | 0 | For devices with <2GB RAM; releases pages immediately. |

Sources: [CHANGES.md:129-135](CHANGES.md#L129-L135), [app/src/main/res/values/strings.xml:275-280](app/src/main/res/values/strings.xml#L275-L280), [app/src/main/res/values/strings.xml:354-365](app/src/main/res/values/strings.xml#L354-L365)

The Reader UI & Controls system integrates high-performance image rendering with user-centric navigation, allowing for a tailored reading experience across diverse Android hardware.
