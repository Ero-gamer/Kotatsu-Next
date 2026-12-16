---
title: "App Architecture"
wiki_page_id: "page-app-architecture"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [app/src/main/AndroidManifest.xml](app/src/main/AndroidManifest.xml)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/nav/AppRouter.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/nav/AppRouter.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt](app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/main/ui/MainViewModel.kt](app/src/main/kotlin/org/koitharu/kotatsu/main/ui/MainViewModel.kt)
- [CHANGES.md](CHANGES.md)
</details>

# App Architecture

Kotatsu Next implements a modern Android architecture centered around the Model-View-ViewModel (MVVM) pattern, utilizing Dependency Injection with Hilt and reactive programming with Kotlin Coroutines and Flows. The application is structured to handle high-performance manga reading, offline storage, and cross-device synchronization through a robust data layer and a decoupled navigation system.

The architecture emphasizes performance, specifically prioritizing it over source code beauty in cases of conflict. It leverages a native image pipeline for efficient decoding of various image formats, including JPEG XL and AVIF, while maintaining a clean separation between UI components and business logic.

## Component Overview

The application architecture consists of four primary layers: the UI Layer (Activities/Fragments), the Presentation Layer (ViewModels), the Domain Layer (Use Cases/Repositories), and the Data Layer (Database/Network).

```mermaid
graph TD
    UI[UI Layer: Activities & Fragments] --> VM[Presentation: ViewModels]
    VM --> Domain[Domain: Repositories & Use Cases]
    Domain --> Data[Data: Room DB & Network Parsers]
    Data --> Native[Native Image Pipeline: libjpeg-turbo/Rust]
```

This diagram illustrates the high-level flow from user interaction to data retrieval and native processing. Sources: [CHANGES.md](CHANGES.md), [app/src/main/kotlin/org/koitharu/kotatsu/main/ui/MainViewModel.kt](app/src/main/kotlin/org/koitharu/kotatsu/main/ui/MainViewModel.kt)

### UI and Navigation
Navigation is managed by a centralized `AppRouter` class, which abstracts the creation and starting of Intents. This decoupling allows UI components to trigger navigation without direct knowledge of the target Activity's implementation details.

*  **AppRouter**: Coordinates navigation between major screens like `DetailsActivity`, `ReaderActivity`, and `MangaListActivity`. Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/nav/AppRouter.kt:37-110](app/src/main/kotlin/org/koitharu/kotatsu/core/nav/AppRouter.kt#L37-L110)
*  **Base Components**: Most UI components inherit from `BaseActivity` or `BaseViewModel` to standardize lifecycle management and common operations. Sources: [app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt:74](app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt#L74), [app/src/main/kotlin/org/koitharu/kotatsu/main/ui/MainViewModel.kt:18](app/src/main/kotlin/org/koitharu/kotatsu/main/ui/MainViewModel.kt#L18)

## Data Management

The application uses a Room-based SQLite database for persistence and a repository pattern for data access.

### Database Schema
The `MangaDatabase` manages several entities representing the core data structures of the application.

| Entity | Description |
| :--- | :--- |
| `MangaEntity` | Core metadata for manga titles. |
| `HistoryEntity` | Records of user reading progress and dates. |
| `FavouriteEntity` | Mapping of manga to user-defined categories. |
| `ChapterEntity` | Information about specific manga chapters. |
| `BookmarkEntity` | Specific page-level bookmarks within chapters. |
| `PageStatsEntity` | Statistics used for auto-contrast and brightness adjustments. |

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt:111-120](app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt#L111-L120)

### Data Flow for Manga Details
When a user opens the details of a manga, the data flows from the repository through the ViewModel to the Activity.

```mermaid
sequenceDiagram
    participant UI as DetailsActivity
    participant VM as DetailsViewModel
    participant Repo as MangaSourcesRepository
    participant DB as MangaDatabase
    
    UI->>VM: reload()
    VM->>Repo: fetchDetails(manga)
    Repo->>DB: updateCachedManga()
    DB-->>Repo: MangaDetails
    Repo-->>VM: Flow<MangaDetails>
    VM-->>UI: observe(mangaDetails)
```

This sequence diagram shows how manga details are retrieved and observed. Sources: [app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt:145-160](app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt#L145-L160), [app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt)

## Image Processing Pipeline

Kotatsu Next utilizes a native image pipeline to optimize memory usage and decoding speed. This is critical for high-resolution webtoons and long-strip images.

*  **libjpeg-turbo**: Replaces the default Android JPEG decoder for faster, error-free decoding of large images (up to 10000x5000 res). Sources: [CHANGES.md:14-17](CHANGES.md#L14-L17)
*  **Rust Codecs**: Optional native decoders for JPEG XL (via `jxl-oxide`) and Animated PNG (APNG) are utilized when available, falling back to Skia if necessary. Sources: [CHANGES.md:20-25](CHANGES.md#L20-L25)
*  **Adaptive Rate-Limiting**: The download pipeline uses an `AdaptiveGate` to manage network concurrency, reducing parallel requests when encountering HTTP 429 errors. Sources: [CHANGES.md:104-106](CHANGES.md#L104-L106)

### Image Optimization Process
The application can optimize downloaded images by splitting tall strips and converting pages to WebP.

```mermaid
flowchart TD
    Start[Download Chapter] --> Check[Split Tall Images?]
    Check -- Yes --> Split[Split into 3x width segments]
    Check -- No --> WebP[Convert to WebP?]
    Split --> WebP
    WebP -- Yes --> Encode[WebP Encoding q95/q98]
    WebP -- No --> Save[Save to CBZ]
    Encode --> Save
```

This flowchart defines the logic used during the manga download and optimization phase. Sources: [CHANGES.md:6-12](CHANGES.md#L6-L12), [app/src/main/res/values/strings.xml:230-245](app/src/main/res/values/strings.xml#L230-L245)

## Service and Background Tasks

The app utilizes Android Services and WorkManager for background operations, declared in the manifest.

*  **MangaPrefetchService**: Preloads chapter content to ensure a smooth reading experience. Sources: [app/src/main/AndroidManifest.xml:352-355](app/src/main/AndroidManifest.xml#L352-L355)
*  **Backup/Restore Services**: Handle data persistence operations in the background to avoid UI blocking. Sources: [app/src/main/AndroidManifest.xml:331-338](app/src/main/AndroidManifest.xml#L331-L338)
*  **SyncAdapter**: Facilitates synchronization of favorites and history using the Android Account Sync framework. Sources: [app/src/main/AndroidManifest.xml:341-351](app/src/main/AndroidManifest.xml#L341-L351)

## Conclusion

The architecture of Kotatsu Next is built for resilience and high performance. By utilizing native code for heavy image processing and a strictly decoupled MVVM structure for UI logic, the project maintains responsiveness even on low-end devices with limited RAM. The integration of Room for local data and standardized repositories ensures that user history and favorites are managed reliably across varying manga sources.
