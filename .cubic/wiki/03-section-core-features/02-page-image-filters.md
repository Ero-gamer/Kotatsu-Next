---
title: "Image Filters & Color Correction"
wiki_page_id: "page-image-filters"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [app/src/main/kotlin/org/koitharu/kotatsu/reader/domain/ReaderColorFilter.kt](app/src/main/kotlin/org/koitharu/kotatsu/reader/domain/ReaderColorFilter.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/reader/ui/colorfilter/FilterInfo.kt](app/src/main/kotlin/org/koitharu/kotatsu/reader/ui/colorfilter/FilterInfo.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/reader/ui/colorfilter/ColorFilterConfigActivity.kt](app/src/main/kotlin/org/koitharu/kotatsu/reader/ui/colorfilter/ColorFilterConfigActivity.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/reader/ui/colorfilter/ColorFilterConfigViewModel.kt](app/src/main/kotlin/org/koitharu/kotatsu/reader/ui/colorfilter/ColorFilterConfigViewModel.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/reader/ui/colorfilter/FilterInfoDialog.kt](app/src/main/kotlin/org/koitharu/kotatsu/reader/ui/colorfilter/FilterInfoDialog.kt)
- [CHANGES.md](CHANGES.md)
- [app/src/main/res/values/strings.xml](app/src/main/res/values/strings.xml)
</details>

# Image Filters & Color Correction

The Image Filters & Color Correction system provides a multi-stage pipeline for enhancing manga and webtoon visuals. It allows users to adjust page aesthetics through manual sliders and automated measurements that compensate for scan quality issues. The system handles processing across both CPU and GPU levels to balance performance and visual fidelity.

Sources: [CHANGES.md:5-15](CHANGES.md#L5-L15), [ReaderColorFilter.kt:15-38](ReaderColorFilter.kt#L15-L38)

## System Architecture

The image processing pipeline is divided into two primary execution environments: the CPU/Canvas layer for global color transforms and the GPU layer for complex per-pixel filtering. 

### Data Flow for Image Enhancement

```mermaid
flowchart TD
    A[Source Bitmap] --> B{Auto Filters On?}
    B -- Yes --> C[PageStatsEngine Measures Page]
    C --> D[Fold Stats into ColorMatrix]
    B -- No --> E[Use Manual Sliders]
    D --> F[CPU ColorMatrix Filter]
    E --> F
    F --> G[GPU GLSL Shaders]
    G --> H[Color Overlay Layer]
    H --> I[Final Rendered View]
```

The diagram shows the sequence of operations from initial bitmap measurement to the final visual output in the reader.
Sources: [ReaderColorFilter.kt:15-40](ReaderColorFilter.kt#L15-L40), [CHANGES.md:5-15](CHANGES.md#L5-L15)

## Core Components

### ReaderColorFilter
This immutable data class acts as the central state for all correction parameters. It manages logic for generating `ColorMatrixColorFilter` objects and determining which processing path (CPU vs GPU) a specific filter should follow.

Key features include:
*  **CPU Folding:** Combines brightness, contrast, saturation, and auto-stats into a single matrix pass.
*  **Overlay Logic:** Manages a flat ARGB color layer mixed over the finished page at a specific opacity.
*  **Filter Registry:** Maintains hardcoded metadata about every filter, including descriptions, use cases, and performance ratings.

Sources: [ReaderColorFilter.kt:12-40](ReaderColorFilter.kt#L12-L40), [FilterInfo.kt:33-145](FilterInfo.kt#L33-L145)

### Automation Engines
*  **Auto Contrast:** Stretches the darkest and brightest tones to full black and white.
*  **Auto Brightness:** Lightens dark pages and darkens bright pages toward targets (Paper: 248, Color: 128, Grey: 140).
*  **Auto Saturation:** Boosts dull colors without lowering existing saturation levels.

Sources: [CHANGES.md:5-10](CHANGES.md#L5-L10), [ReaderColorFilter.kt:80-85](ReaderColorFilter.kt#L80-L85)

## Processing Tiers

### GPU-Accelerated Filters
These filters are executed as GLSL shaders during the tile decoding process. They handle tasks that require looking at neighboring pixels or complex per-pixel math.

| Filter Name | Implementation Details | Best Use Case |
| :--- | :--- | :--- |
| **RCAS** | AMD FidelityFX Robust Contrast Adaptive Sharpening | Safe sharpening for soft pages; rarely halos. |
| **Adaptive-Sharpen** | Bacondither algorithm (two-pass) | Clearly soft/upscaled pages needing strong line lift. |
| **Vibrance** | Boosts muted colors while preserving skin tones | Restoring washed-out colors in webtoons. |
| **Denoise** | 3x3 luma-weighted bilateral filter | Removing JPEG artifacts and mosquito noise. |
| **Deband** | Smooths visible steps in gradients (f3kdb) | Heavily compressed scans with contour lines in skies. |
| **Binarize** | Local-threshold black and white mix | Yellowed paper or bleed-through in old scans. |

Sources: [ReaderColorFilter.kt:25-35](ReaderColorFilter.kt#L25-L35), [FilterInfo.kt:100-145](FilterInfo.kt#L100-L145), [CHANGES.md:10-15](CHANGES.md#L10-L15)

### CPU/Canvas Transformations
These adjustments are applied via a `ColorMatrix` and represent global shifts in color space.

*  **Positive Brightness/Contrast:** Scaled via matrix transforms.
*  **Invert Colors:** Swaps light and dark tones for night reading.
*  **Grayscale:** Removes all color saturation.
*  **Book Background:** Adds a warm tint by reducing blue levels (factor: 0.92f).

Sources: [ReaderColorFilter.kt:120-175](ReaderColorFilter.kt#L120-L175), [FilterInfo.kt:85-98](FilterInfo.kt#L85-L98)

## Configuration and UI

The `ColorFilterConfigActivity` provides a live preview where users can toggle filters. It uses a 384x384 sample for "Analyze pixels" operations and debounces preview updates to prevent UI stuttering.

### User Configuration Options

| Option | Type | Description |
| :--- | :--- | :--- |
| `isAutoContrast` | Boolean | Measures page and stretches tones automatically. |
| `overlayAlpha` | Float | Sets the opacity of the color wash (0.0 to 1.0). |
| `rcas` | Float | Sharpen intensity for AMD RCAS filter. |
| `denoise` | Float | Strength of the bilateral denoise filter. |
| `isLineDarkenEnabled` | Boolean | Darkens thin dark lines for bolder line art. |

Sources: [ReaderColorFilter.kt:50-75](ReaderColorFilter.kt#L50-L75), [ColorFilterConfigActivity.kt:700-720](ColorFilterConfigActivity.kt#L700-L720)

### Logic Flow for View Updates

```mermaid
sequenceDiagram
    participant UI as ColorFilterConfigActivity
    participant VM as ColorFilterConfigViewModel
    participant Repo as MangaDataRepository
    UI->>VM: setBrightness(value)
    VM->>VM: updateColorFilter()
    VM-->>UI: observe(colorFilter)
    UI->>UI: applyAfterFilter()
    Note over UI: Runs CPU-based preview transformation
    UI->>UI: showAfterBitmap()
```

The sequence ensures that the user receives immediate visual feedback during adjustment before saving changes to the repository.
Sources: [ColorFilterConfigActivity.kt:580-620](ColorFilterConfigActivity.kt#L580-L620), [ColorFilterConfigViewModel.kt:40-65](ColorFilterConfigViewModel.kt#L40-L65)

## Conclusion
The Image Filters & Color Correction module ensures high-quality reading across various scan sources by combining real-time GPU shaders with intelligent CPU-based automation. By segregating global transforms from per-pixel filtering, the system maintains high performance even on low-end devices while providing professional-grade tools like RCAS and Adaptive-Sharpening.
