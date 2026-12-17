---
title: "Introduction"
wiki_page_id: "page-introduction"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [README.md](README.md)
- [CHANGES.md](CHANGES.md)
- [CHANGELOG.md](CHANGELOG.md)
- [CREDITS.md](CREDITS.md)
- [CONTRIBUTING.md](CONTRIBUTING.md)
</details>

# Introduction

Kotatsu Next is a free and open-source manga, webtoon, and manhua reader for Android. It is a fork of Kotatsu Redo and provides access to over 800 built-in manga sources. The project aims to maintain the core functionality of its upstream predecessors while introducing advanced image processing, performance optimizations, and exclusive features for a superior reading experience.
Sources: [README.md:27-31](README.md#L27-L31), [CHANGES.md:3](CHANGES.md#L3)

The application features a Material You interface and supports Android 7.0 and above. It provides a comprehensive suite of tools for content discovery, offline reading, cross-device synchronization, and tracker integration. Kotatsu Next distinguishes itself through a custom native image pipeline, sophisticated image filters, and hardened backup systems.
Sources: [README.md:37-52](README.md#L37-L52), [CHANGELOG.md:144-145](CHANGELOG.md#L144-L145)

## Core Features and Capabilities

Kotatsu Next organizes its functionality into three primary categories: content management, user experience, and utility.

| Category | Key Features |
| :--- | :--- |
| **Content** | 800+ sources, search by name/genre, favorites, categories, and history. |
| **Experience** | Material You UI, Standard/Webtoon readers, gesture controls, and notifications. |
| **Utility** | Cross-device sync, offline downloads (CBZ), privacy locks, and tracker integration. |

Sources: [README.md:37-52](README.md#L37-L52)

### Exclusive Features
The "Next" fork introduces several specific enhancements not found in upstream versions:
*  **Image Filters:** Includes Vibrance and Sharpening (RCAS/Adaptive-Sharpen) filters for improved visual clarity.
*  **Enhanced Zoom:** Optimized max zoom increased by 100% (2x) with a 3-tap zoom cycle.
*  **Native JPEG Decoding:** Utilizes the `libjpeg-turbo` library for faster, error-free decoding of large long-strip images.
*  **Smart Suggestions:** Employs MMR diversification and TF-IDF tagging for more relevant manga recommendations.
*  **PDF to CBZ Import:** Converts local PDF files into CBZ archives using WebP encoding.

Sources: [README.md:58-96](README.md#L58-L96), [CHANGES.md:51-53](CHANGES.md#L51-L53), [CHANGES.md:139-141](CHANGES.md#L139-L141)

## System Architecture

Kotatsu Next relies on a multi-layered architecture involving Kotlin for application logic and Rust/C++ for performance-critical native image processing.

### Image Pipeline Logic
The application utilizes a custom fork of `SubsamplingScaleImageView` (SSIV) to handle high-resolution images efficiently without exceeding memory limits.

```mermaid
flowchart TD
    A[Page Request] --> B{Cache Exists?}
    B -- Yes --> C[Load from Disk]
    B -- No --> D[Download Stage]
    D --> E[Image Processing Stage]
    E --> F[WebP Conversion/Split]
    F --> C
    C --> G[Native Decoder Selector]
    G --> H[libjpeg-turbo]
    G --> I[Rust ssivcodecs]
    G --> J[Skia Fallback]
    H & I & J --> K[SSIV Tiled Rendering]
```

The diagram shows the flow from a page request to the final tiled rendering using native decoders.
Sources: [CHANGES.md:27-41](CHANGES.md#L27-L41), [CHANGES.md:213-220](CHANGES.md#L213-L220)

### Native Components
The project integrates several native libraries to optimize performance and support modern image formats:
*  **libjpeg-turbo:** Handles tiled JPEG decoding.
*  **jxl-oxide:** Provides Rust-based support for JPEG XL.
*  **libavif:** Enables AVIF decoding through AOMedia bindings.
*  **Rust (ssivcodecs):** Manages APNG and advanced JPEG XL operations.

Sources: [CHANGES.md:31-41](CHANGES.md#L31-L41), [CREDITS.md:21-31](CREDITS.md#L21-L31)

## Data Management and Sync

Kotatsu Next implements a robust data handling system for user preferences, reading history, and local content.

### Backup and Restore System
The backup system in Kotatsu Next is hardened to prevent total failure if one section is corrupted. It stores several distinct sections:
1.  Favorites and Categories.
2.  Reading History.
3.  Per-manga reader settings (e.g., specific crop or zoom settings).
4.  Per-source settings.
5.  Updates feed and track logs.

Sources: [README.md:73-77](README.md#L73-L77), [CHANGES.md:103-108](CHANGES.md#L103-L108)

### Synchronization Flow
The application supports cross-device synchronization via a central account.

```mermaid
sequenceDiagram
    participant App as "Kotatsu App"
    participant Sync as "Sync Server"
    participant Tracker as "Trackers (AniList/MAL)"
    
    App->>Sync: Push local history/favorites
    Sync-->>App: Sync remote data
    App->>Tracker: Update reading status (Scrobbling)
    Tracker-->>App: Confirm update
```

The diagram illustrates the data flow between the app, the synchronization server, and external trackers.
Sources: [README.md:112-114](README.md#L112-L114), [CHANGELOG.md:87-89](CHANGELOG.md#L87-L89)

## Development and Contribution

The project is licensed under **GPL-3.0** and maintains strict contribution guidelines. Developers are encouraged to prioritize performance over "source code beauty" and to avoid adding unnecessary dependencies to keep APK size low.
Sources: [CONTRIBUTING.md:16-19](CONTRIBUTING.md#L16-L19), [CREDITS.md:7](CREDITS.md#L7)

### Versioning and Tooling
The project uses modern Android development tools:
*  **Build System:** AGP 9.5.2, Gradle 9.9.2.
*  **Language:** Kotlin 2.4.21.
*  **Dependency Injection:** Dagger/Hilt 2.60.1.
*  **Quality Tools:** Detekt, Spotless, and Ktlint.

Sources: [CHANGES.md:120-128](CHANGES.md#L120-L128), [MEMORY.md:16-20](MEMORY.md#L16-L20)

## Conclusion
Kotatsu Next serves as a high-performance alternative to standard manga readers by leveraging native image codecs and sophisticated local data processing. Its focus on memory efficiency through features like "Memory Saver" and advanced prefetch logic makes it suitable for both high-end and low-end Android devices.
Sources: [README.md:104-120](README.md#L104-L120), [CHANGES.md:179-183](CHANGES.md#L179-L183)
