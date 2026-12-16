---
title: "Caching & Storage Management"
wiki_page_id: "page-caching-storage"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [app/src/main/kotlin/org/koitharu/kotatsu/local/data/LocalStorageManager.kt](app/src/main/kotlin/org/koitharu/kotatsu/local/data/LocalStorageManager.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/cache/MemoryContentCache.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/cache/MemoryContentCache.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/parser/CachingMangaRepository.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/parser/CachingMangaRepository.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/discover/data/DiscoverCache.kt](app/src/main/kotlin/org/koitharu/kotatsu/discover/data/DiscoverCache.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/reader/domain/PageStats.kt](app/src/main/kotlin/org/koitharu/kotatsu/reader/domain/PageStats.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/settings/userdata/storage/DataCleanupSettingsViewModel.kt](app/src/main/kotlin/org/koitharu/kotatsu/settings/userdata/storage/DataCleanupSettingsViewModel.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/local/data/MangaIndex.kt](app/src/main/kotlin/org/koitharu/kotatsu/local/data/MangaIndex.kt)
</details>

# Caching & Storage Management

Caching and Storage Management in Kotatsu Next encompasses a multi-layered architecture for handling manga data, network responses, and local file organization. The system balances performance through in-memory LRU (Least Recently Used) caches with persistence using disk-based storage and databases.

The system ensures that frequently accessed content, such as manga details and pages, remains available with minimal latency while managing the device's storage footprint through automated cleanup and size calculation routines.

## Memory Caching Architecture

The application employs specialized memory caches to store ephemeral data such as manga metadata, page lists, and discovery charts.

### MemoryContentCache
The `MemoryContentCache` class manages three distinct expiring LRU caches for manga details, pages, and related manga. It implements `ComponentCallbacks2` to respond to system memory pressure signals by trimming or clearing cache entries.

*  **Details Cache:** Stores `Manga` objects for 5 minutes.
*  **Pages Cache:** Stores lists of `MangaPage` for 10 minutes.
*  **Related Manga Cache:** Stores lists of suggested manga for 10 minutes.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/cache/MemoryContentCache.kt:18-29](app/src/main/kotlin/org/koitharu/kotatsu/core/cache/MemoryContentCache.kt#L18-L29)

### Cache Trimming Logic
The system adjusts cache sizes based on the memory level reported by the Android OS.

| Memory Level | Action |
| :--- | :--- |
| TRIM_MEMORY_RUNNING_CRITICAL / COMPLETE / MODERATE | Clear the entire cache |
| TRIM_MEMORY_UI_HIDDEN / RUNNING_LOW / BACKGROUND | Trim cache to a size of 1 |
| Default | Trim cache to 50% of its max capacity |

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/cache/MemoryContentCache.kt:56-72](app/src/main/kotlin/org/koitharu/kotatsu/core/cache/MemoryContentCache.kt#L56-L72)

```mermaid
graph TD
    A[Manga Repository] --> B{Cache Hit?}
    B -- Yes --> C[Return Cached Data]
    B -- No --> D[Network/Disk Fetch]
    D --> E[Update MemoryContentCache]
    E --> C
    
    subgraph Memory Management
    F[System Memory Pressure] --> G{Level?}
    G -- Critical --> H[Clear All Caches]
    G -- Low/Background --> I[Trim to Size 1]
    G -- Other --> J[Trim to 50%]
    end
```

This diagram illustrates the data flow for content retrieval and how the system manages memory during pressure.

## Disk Storage and Local Management

The `LocalStorageManager` handles all physical file interactions, including directory resolution, permission checks, and size computations.

### Storage Directories
The application categorizes storage into multiple types:
*  **Application Storage:** Located in the private `files/manga` directory or external files directories.
*  **HTTP Cache:** Dedicated directory for network response caching.
*  **User Specified:** Custom directories defined by the user in settings.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/local/data/LocalStorageManager.kt:119-140](app/src/main/kotlin/org/koitharu/kotatsu/local/data/LocalStorageManager.kt#L119-L140)

### Disk Cache Configuration
The HTTP disk cache size is dynamically calculated based on the available space on the partition, constrained between 10MB and 250MB.

```kotlin
private const val CACHE_DISK_PERCENTAGE = 0.02
private const val CACHE_SIZE_MIN: Long = 10 * 1024 * 1024 // 10MB
private const val CACHE_SIZE_MAX: Long = 250 * 1024 * 1024 // 250MB

private fun calculateDiskCacheSize(cacheDirectory: File): Long {
    val cacheDir = StatFs(cacheDirectory.absolutePath)
    val size = CACHE_DISK_PERCENTAGE * cacheDir.blockCountLong * cacheDir.blockSizeLong
    return size.toLong().coerceIn(CACHE_SIZE_MIN, CACHE_SIZE_MAX)
}
```

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/local/data/LocalStorageManager.kt:33-35](app/src/main/kotlin/org/koitharu/kotatsu/local/data/LocalStorageManager.kt#L33-L35), [app/src/main/kotlin/org/koitharu/kotatsu/local/data/LocalStorageManager.kt:156-163](app/src/main/kotlin/org/koitharu/kotatsu/local/data/LocalStorageManager.kt#L156-L163)

## Persistent Specialized Caches

### Discover Cache
The `DiscoverCache` persists manga charts on disk to ensure the discovery tab loads immediately without waiting for network requests. It uses JSON serialization and includes a `trim()` function to maintain a maximum of 200 files.
Sources: [app/src/main/kotlin/org/koitharu/kotatsu/discover/data/DiscoverCache.kt:29-76](app/src/main/kotlin/org/koitharu/kotatsu/discover/data/DiscoverCache.kt#L29-L76)

### Page Stats Engine
The `PageStatsEngine` measures visual characteristics of manga pages (luma, chroma, colored pixels) for auto-color filters. It uses a tiered approach:
1.  **Memory LRU:** 64 entries.
2.  **Database:** `page_stats` table in Room.
3.  **Owner-based Tracking:** Stats are associated with a file path hash to manage cleanup when archives are deleted.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/reader/domain/PageStats.kt:53-76](app/src/main/kotlin/org/koitharu/kotatsu/reader/domain/PageStats.kt#L53-L76)

```mermaid
sequenceDiagram
    participant Reader as Page Loader
    participant PSE as PageStatsEngine
    participant DB as Room Database
    participant Disk as Image File

    Reader->>PSE: get(uri)
    PSE->>PSE: Check Memory LRU
    alt Cache Hit
        PSE-->>Reader: Return PageStats
    else Cache Miss
        PSE->>DB: Query by pageKey
        alt DB Hit
            DB-->>PSE: PageStats
            PSE-->>Reader: Return PageStats
        else DB Miss
            PSE->>Disk: Decode/Measure Image
            PSE->>DB: Async Upsert Stats
            PSE-->>Reader: Return PageStats
        end
    end
```

This sequence diagram shows the retrieval flow for page statistics.

## Data Cleanup and Maintenance

The `DataCleanupSettingsViewModel` provides the interface and logic for manual and automated storage maintenance.

| Cleanup Action | Targeted Data |
| :--- | :--- |
| `clearCache` | Thumbnail and page caches on disk |
| `clearHttpCache` | OkHttp disk cache |
| `clearCookies` | `MutableCookieJar` session data |
| `clearBrowserData` | WebView cache and storage |
| `clearMangaData` | Unused database entries and orphan files |
| `cleanupChapters` | Read chapters in local storage |

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/settings/userdata/storage/DataCleanupSettingsViewModel.kt:76-155](app/src/main/kotlin/org/koitharu/kotatsu/settings/userdata/storage/DataCleanupSettingsViewModel.kt#L76-L155)

### Local Indexing
The `MangaIndex` class manages the `index.json` found within local manga folders. It tracks:
*  Manga metadata (ID, Title, Source).
*  Chapter mapping (ID to filename).
*  Optimization status (if the archive was processed for WebP conversion or splitting).

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/local/data/MangaIndex.kt:39-77](app/src/main/kotlin/org/koitharu/kotatsu/local/data/MangaIndex.kt#L39-L77)

## Conclusion
Caching & Storage Management in Kotatsu Next uses a robust combination of expiring in-memory caches and persistent disk storage. By leveraging Android system callbacks and dynamic disk calculations, the system maintains high performance while preventing excessive resource consumption. The integration of specialized engines like `PageStatsEngine` and `DiscoverCache` further enhances the user experience by providing instant access to metadata and visual optimizations.
