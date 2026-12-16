---
title: "Downloads & Offline Reading"
wiki_page_id: "page-downloads-offline"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [app/src/main/kotlin/org/koitharu/kotatsu/download/ui/worker/DownloadWorker.kt](app/src/main/kotlin/org/koitharu/kotatsu/download/ui/worker/DownloadWorker.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/download/domain/DownloadState.kt](app/src/main/kotlin/org/koitharu/kotatsu/download/domain/DownloadState.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/download/domain/DiskSpaceGuard.kt](app/src/main/kotlin/org/koitharu/kotatsu/download/domain/DiskSpaceGuard.kt)
- [README.md](README.md)
- [CHANGES.md](CHANGES.md)
- [app/src/main/kotlin/org/koitharu/kotatsu/local/data/MangaIndex.kt](app/src/main/kotlin/org/koitharu/kotatsu/local/data/MangaIndex.kt)
</details>

# Downloads & Offline Reading

The Downloads and Offline Reading system enables users to save manga chapters from remote sources for local consumption. It manages a complex pipeline that includes network fetching, adaptive rate limiting, image optimization, and local storage organization within CBZ archives.

Sources: [README.md](README.md), [CHANGES.md](CHANGES.md)

## Download Architecture

The system uses `DownloadWorker` as the primary actor for executing background downloads. It enforces a process-wide limit of two concurrent downloads to prevent resource exhaustion. Each download follows a three-stage pipeline: a network stage for fetching data, a processing stage for splitting and storage, and a bounded buffer of pages in flight.

### Adaptive Rate Limiting
To prevent IP bans from remote providers, the system implements an `AdaptiveGate`. This component dynamically adjusts network concurrency starting at four threads. It drops concurrency by one upon receiving an HTTP 429 error and regains one after twenty successful requests.

Sources: [CHANGES.md:204-209](CHANGES.md#L204-L209), [CHANGES.md:214-222](CHANGES.md#L214-L222)

### Download Lifecycle Flow
This diagram illustrates how a download request transitions from a queued state through the adaptive network gate to final local storage.

```mermaid
flowchart TD
    Start[Download Triggered] --> CheckPermit{Active Downloads < 2?}
    CheckPermit -- No --> Wait[Queued]
    Wait --> CheckPermit
    CheckPermit -- Yes --> FetchPages[Request Page List]
    FetchPages --> AdaptiveGate[Adaptive Concurrency Gate]
    AdaptiveGate --> NetworkFetch[Fetch Image Data]
    NetworkFetch -- HTTP 429 --> Backoff[Backoff & Reduce Threads]
    Backoff --> AdaptiveGate
    NetworkFetch -- Success --> Process[Split & Convert Stage]
    Process --> ZIP[Save to CBZ Archive]
    ZIP --> Index[Update MangaIndex]
    Index --> Complete[Download Finished]
```

Brief explanation: The flow ensures that only two manga download processes run at once, while the `AdaptiveGate` manages internal thread counts based on server responses.

Sources: [CHANGES.md:204-222](CHANGES.md#L204-L222)

## Data Management & Indexing

Kotatsu-Next uses a dedicated indexing system to manage offline content. The `MangaIndex` class stores metadata about downloaded manga and their corresponding local files.

### MangaIndex Schema
The index is stored as a JSON object containing the following primary keys:

| Key | Description |
| :--- | :--- |
| `id` | Unique identifier for the manga. |
| `chapters` | A map of chapter IDs to their metadata (number, volume, file path). |
| `entries` | Regex pattern matching the page files inside a ZIP/CBZ. |
| `optimized` | Flags indicating if the archive has been split or converted to WebP. |
| `app_version` | The version of the app that created the index. |

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/local/data/MangaIndex.kt:156-189](app/src/main/kotlin/org/koitharu/kotatsu/local/data/MangaIndex.kt#L156-L189)

### Disk Space Guard
The `DiskSpaceGuard` ensures that downloads do not consume all available storage. It monitors the device's free space and halts the download pipeline if the remaining capacity drops below a critical threshold.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/download/domain/DiskSpaceGuard.kt](app/src/main/kotlin/org/koitharu/kotatsu/download/domain/DiskSpaceGuard.kt)

## Image Optimization Pipeline

During the download process, the application can transform images to improve the offline reading experience or save space.

*  **Tall Image Splitting**: Cuts strips where height is over 3x the width into separate WebP pages.
*  **Double-page Spreads**: Splits landscape images (width over 1.2x height) into two separate pages.
*  **WebP Conversion**: Optional setting to re-encode JPEG, PNG, AVIF, and JXL pages into WebP during download to reduce file size.
*  **CBZ Re-packing**: Background tasks periodically rewrite compressed CBZ files as "STORED" (uncompressed) to enable faster reading.

Sources: [CHANGES.md:46-51](CHANGES.md#L46-L51), [CHANGES.md:144-149](CHANGES.md#L144-L149), [app/src/main/res/values/strings.xml:277-302](app/src/main/res/values/strings.xml#L277-L302)

## Download States

The system tracks individual download tasks through a set of defined states within the `DownloadState` sealed class.

```mermaid
stateDiagram-v2
    [*] --> Queued
    Queued --> Downloading: Worker starts
    Downloading --> Paused: User Action
    Paused --> Downloading: User Action
    Downloading --> Completed: All pages saved
    Downloading --> Failed: Error/No Space
    Failed --> Queued: User Retry
    Completed --> [*]
```

Brief explanation: This state machine shows the transitions of a chapter download from initial queuing to final completion or failure.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/download/domain/DownloadState.kt](app/src/main/kotlin/org/koitharu/kotatsu/download/domain/DownloadState.kt), [app/src/main/res/values/strings.xml:451-456](app/src/main/res/values/strings.xml#L451-L456)

## Summary

The Downloads and Offline Reading module prioritizes stability and server-friendliness. By utilizing an adaptive concurrency gate and a multi-stage pipeline, it protects the user's IP from blocks while ensuring local storage is optimized through image conversion and uncompressed CBZ archiving. Content integrity is maintained via the `MangaIndex`, which tracks chapters even through re-numbering or source updates.

Sources: [CHANGES.md:214-222](CHANGES.md#L214-L222), [app/src/main/kotlin/org/koitharu/kotatsu/local/data/MangaIndex.kt](app/src/main/kotlin/org/koitharu/kotatsu/local/data/MangaIndex.kt)
