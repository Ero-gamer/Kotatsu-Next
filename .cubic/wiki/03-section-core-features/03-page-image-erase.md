---
title: "Image Erase & Hidden Images"
wiki_page_id: "page-image-erase"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [app/src/main/kotlin/org/koitharu/kotatsu/reader/data/erase/HiddenImagesRepository.kt](app/src/main/kotlin/org/koitharu/kotatsu/reader/data/erase/HiddenImagesRepository.kt)
- [app/src/main/res/values/strings.xml](app/src/main/res/values/strings.xml)
- [CHANGES.md](CHANGES.md)
- [app/src/main/kotlin/org/koitharu/kotatsu/local/data/optimize/ImageOptimizer.kt](app/src/main/kotlin/org/koitharu/kotatsu/local/data/optimize/ImageOptimizer.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/local/data/MangaIndex.kt](app/src/main/kotlin/org/koitharu/kotatsu/local/data/MangaIndex.kt)
- [README.md](README.md)
</details>

# Image Erase & Hidden Images

The Image Erase system allows you to permanently hide specific visual elements, such as advertisements, logos, or recurring banners, from the reader. It uses image fingerprinting to identify and remove these elements across different chapters and series automatically.

This feature specifically targets Webtoon mode where long vertical strips often contain repetitive non-story content. Once you erase an image, the system remembers its visual characteristics and masks it in every future instance it encounters.

## User Interaction and Workflow

The system provides a gesture-based interface for identifying content to be removed. You activate the erase workflow by rubbing your thumb back and forth over the target image.

### Erase Procedure
1.  **Rub Gesture**: You perform a quick horizontal rubbing motion over the unwanted content.
2.  **Adjustment**: You drag the edges or corners of the selection box to fit the exact area to hide.
3.  **Confirmation**: You tap "Hide forever" to save the rule.
4.  **Result**: The image disappears and will not appear again in any chapter.

Sources: [app/src/main/res/values/strings.xml:1096-1108](app/src/main/res/values/strings.xml#L1096-L1108)

### Management
You manage your hidden images through the Reader settings. The "Hidden images" section lists every erased item and allows you to restore images if you change your mind.

Sources: [app/src/main/res/values/strings.xml:1111-1118](app/src/main/res/values/strings.xml#L1111-L1118)

## System Architecture

The feature relies on a repository pattern to manage rules, database entities, and in-memory caches for fast page processing during reading.

### HiddenImagesRepository
The `HiddenImagesRepository` serves as the primary coordinator. It observes database changes and provides a stream of active rules to the reader. It caches parsed rules in memory to prevent expensive re-decoding of keypoints every time a page opens.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/reader/data/erase/HiddenImagesRepository.kt:25-39](app/src/main/kotlin/org/koitharu/kotatsu/reader/data/erase/HiddenImagesRepository.kt#L25-L39)

### Rule Matching and Fingerprinting
The system identifies images using an `ImageFingerprint`, which consists of horizontal and vertical hashes along with mean color values. This allows the system to match content even if it appears in different contexts or resolutions.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/reader/data/erase/HiddenImagesRepository.kt:111-125](app/src/main/kotlin/org/koitharu/kotatsu/reader/data/erase/HiddenImagesRepository.kt#L111-L125)

### Data Flow Diagram
The following diagram illustrates how a user action results in a permanent hidden image rule that affects the page rendering pipeline.

```mermaid
flowchart TD
    User[User Gesture: Rub Thumb] --> Select[Adjust Selection Box]
    Select --> Confirm[Tap Hide Forever]
    Confirm --> Repo[HiddenImagesRepository]
    Repo --> DB[(HiddenImagesDatabase)]
    DB --> Entity[HiddenImageEntity]
    Entity --> Cache[Parsed Rules Cache]
    Cache --> Reader[Reader Page Processor]
    Reader --> Mask[Apply PageMask]
    Mask --> Final[Hidden Content in UI]
```

The diagram shows the transition from user gesture to database persistence and back to the reader UI.

## Data Structures

The system uses specific entities to track rules, scanned pages, and masked areas.

### Page Resolution Types
When the reader scans a page, it determines its resolution state based on existing rules:
*  **Visible**: No rules match this page.
*  **Hidden**: The entire page is marked for removal.
*  **Masked**: Specific coordinates (bands or patches) are hidden based on matched rules.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/reader/data/erase/HiddenImagesRepository.kt:94-106](app/src/main/kotlin/org/koitharu/kotatsu/reader/data/erase/HiddenImagesRepository.kt#L94-L106)

### Database Schema (PageScanEntity)
The repository stores metadata about scanned pages to avoid redundant processing.

| Field | Type | Description |
| :--- | :--- | :--- |
| `pageId` | Long | Unique identifier for the page. |
| `newestRuleId` | Long | ID of the most recent rule applied. |
| `ruleIds` | String | Comma-separated list of all rules affecting this page. |
| `isHidden` | Boolean | Flags if the whole page is hidden. |
| `bands` / `patches` | Encoded | Masking data defining hidden areas. |
| `scannedAt` | Long | Timestamp of the last scan. |

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/reader/data/erase/HiddenImagesRepository.kt:80-92](app/src/main/kotlin/org/koitharu/kotatsu/reader/data/erase/HiddenImagesRepository.kt#L80-L92)

## Relationship with Image Optimization

The Image Erase system interacts with the broader image pipeline, including the `ImageOptimizer`. When chapters are optimized (e.g., converted to WebP or split), the `MangaIndex` tracks these changes. 

### Optimization Tracking
The `MangaIndex` records if an archive has been optimized using bit flags. This ensures that hidden image rules remain valid even if the underlying file format or strip layout changes during optimization runs.

| Flag | Value | Description |
| :--- | :--- | :--- |
| `OPTIMIZED_SPLIT` | 1 | Tall images in the archive were split. |
| `OPTIMIZED_WEBP` | 2 | Pages were converted to WebP format. |

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/local/data/MangaIndex.kt:182-192](app/src/main/kotlin/org/koitharu/kotatsu/local/data/MangaIndex.kt#L182-L192)

```mermaid
classDiagram
    class HiddenImagesRepository {
        +rules: Flow
        +add(entity: HiddenImageEntity)
        +markPageHidden(pageId, imageId)
        +saveScan(pageId, scan)
    }
    class HiddenImageRule {
        +id: Long
        +fingerprint: ImageFingerprint
        +aspect: Float
        +removesRows: Boolean
    }
    class ImageFingerprint {
        +hashHorizontal: Long
        +hashVertical: Long
        +mean: Int
    }
    class PageScan {
        +newestRuleId: Long
        +resolution: PageResolution
    }
    HiddenImagesRepository ..> HiddenImageRule : generates
    HiddenImageRule --> ImageFingerprint : contains
    HiddenImagesRepository ..> PageScan : persists
```

The class diagram shows the core components used to manage and apply image removal rules.

## Summary

The Image Erase feature provides a powerful way to clean up manga content by learning from user interactions. By combining visual fingerprinting with a robust repository and database structure, Kotatsu-Next ensures that unwanted content remains hidden across different chapters. The system handles partial masking through bands and patches, full page removal, and maintains rule integrity even during archive optimization.
