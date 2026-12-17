---
title: "Manga Sources & Parsers"
wiki_page_id: "page-manga-sources"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [app/src/main/kotlin/org/koitharu/kotatsu/core/parser/MangaRepository.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/parser/MangaRepository.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/model/MangaSource.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/model/MangaSource.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/explore/data/MangaSourcesRepository.kt](app/src/main/kotlin/org/koitharu/kotatsu/explore/data/MangaSourcesRepository.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/parser/external/ExternalPluginContentSource.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/parser/external/ExternalPluginContentSource.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/parser/MangaLinkResolver.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/parser/MangaLinkResolver.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/local/data/input/LocalMangaParser.kt](app/src/main/kotlin/org/koitharu/kotatsu/local/data/input/LocalMangaParser.kt)
</details>

# Manga Sources & Parsers

Manga Sources and Parsers constitute the core data acquisition layer of the Kotatsu Next application. This system manages over 800 built-in online catalogs, local storage indexing, and external third-party plugins to provide a unified interface for searching, fetching details, and retrieving manga pages.

The architecture separates the physical source (represented by `MangaSource`) from the logic required to interact with it (encapsulated in `MangaRepository`). This allows the application to handle diverse content types—ranging from standard manga and webtoons to local CBZ archives—through a standardized API.

Sources: [README.md](README.md), [app/src/main/kotlin/org/koitharu/kotatsu/core/parser/MangaRepository.kt:33-54](app/src/main/kotlin/org/koitharu/kotatsu/core/parser/MangaRepository.kt#L33-L54)

## Source Types and Classification

The system classifies manga sources into distinct categories based on their implementation and origin.

### Primary Source Identifiers
The `MangaSource` interface serves as the base identifier for all content providers. Specific implementations include:

| Source Type | Identifier | Description |
| :--- | :--- | :--- |
| **Local** | `LocalMangaSource` | Represents manga stored physically on the device storage. |
| **Parser** | `ParserMangaSource` | Built-in or downloaded internal parsers (forked from Kotatsu/Redo). |
| **External** | `ExternalMangaSource` | Third-party apps or plugins providing content via Android Content Providers. |
| **Test** | `TestMangaSource` | Internal source used for debugging and development. |
| **Unknown** | `UnknownMangaSource` | Fallback for unsupported or missing sources. |

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/model/MangaSource.kt:25-45](app/src/main/kotlin/org/koitharu/kotatsu/core/model/MangaSource.kt#L25-L45)

### Content Metadata
Sources provide metadata through `ParserMangaSource`, including the `ContentType` (e.g., MANGA, MANHWA, COMICS) and the `Locale` of the content. This metadata enables filtered searching and localized UI summaries.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/model/MangaSource.kt:56-82](app/src/main/kotlin/org/koitharu/kotatsu/core/model/MangaSource.kt#L56-L82)

## Repository Architecture

The `MangaRepository` interface defines the standard operations for any manga source. It abstracts the underlying networking or file system logic.

```mermaid
classDiagram
    class MangaRepository {
        <<interface>>
        +MangaSource source
        +getList(offset, order, filter) List~Manga~
        +getDetails(manga) Manga
        +getPages(chapter) List~MangaPage~
        +getFilterOptions() MangaListFilterOptions
    }
    class ParserMangaRepository {
        -LiveMangaParser parser
        -MemoryContentCache cache
    }
    class ExternalMangaRepository {
        -ContentResolver contentResolver
    }
    class LocalMangaRepository {
        -FileSystem fileSystem
    }
    MangaRepository <|.. ParserMangaRepository
    MangaRepository <|.. ExternalMangaRepository
    MangaRepository <|.. LocalMangaRepository
```

*The diagram shows the hierarchy of repository implementations that handle different data sources.*

### Repository Factory
The `MangaRepository.Factory` manages the lifecycle of repositories. It implements a caching mechanism using a `WeakReference` map and a `LinkedHashMap` to keep the 8 most recently used repositories strongly referenced, preventing garbage collection of parsers currently in use.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/parser/MangaRepository.kt:70-110](app/src/main/kotlin/org/koitharu/kotatsu/core/parser/MangaRepository.kt#L70-L110)

## Local Manga Parsing

`LocalMangaParser` handles content from the device's file system, supporting directory structures and compressed archives (ZIP/CBZ).

### Indexing Logic
1.  **Index Discovery**: The parser looks for an `index.json` file within the manga root.
2.  **Manga Discovery**: If no index exists, it derives the title from the folder/file name and calculates a hash for the ID.
3.  **Chapter Detection**: It recursively lists files, identifying images or nested ZIP files as chapters.
4.  **Optimization Check**: It verifies if the archive has been optimized (e.g., tall-image splitting or WebP conversion) by reading the `MangaIndex`.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/local/data/input/LocalMangaParser.kt:47-90](app/src/main/kotlin/org/koitharu/kotatsu/local/data/input/LocalMangaParser.kt#L47-L90), [app/src/main/kotlin/org/koitharu/kotatsu/local/data/MangaIndex.kt:88-100](app/src/main/kotlin/org/koitharu/kotatsu/local/data/MangaIndex.kt#L88-L100)

## External Plugin System

External sources interact with Kotatsu Next via the `ExternalPluginContentSource` and the Android `ContentResolver`. These plugins are discovered using an Intent filter for `app.kotatsu.parser.PROVIDE_MANGA`.

### Data Flow for External Plugins
Plugins provide data through specific URI paths under their unique authority:

*  **Listings**: `content://{authority}/manga?offset=...`
*  **Chapters**: `content://{authority}/manga/chapters/{manga_url}`
*  **Pages**: `content://{authority}/chapters/{chapter_url}`
*  **Filters**: `content://{authority}/filter/tags`, `/filter/locales`, etc.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/parser/external/ExternalPluginContentSource.kt:47-110](app/src/main/kotlin/org/koitharu/kotatsu/core/parser/external/ExternalPluginContentSource.kt#L47-L110), [app/src/main/kotlin/org/koitharu/kotatsu/explore/data/MangaSourcesRepository.kt:348-356](app/src/main/kotlin/org/koitharu/kotatsu/explore/data/MangaSourcesRepository.kt#L348-L356)

## Link Resolution and Matching

`MangaLinkResolver` handles the translation of URLs into `Manga` objects. It supports internal `kotatsu://` app links and external HTTP URLs.

### Resolution Sequence

```mermaid
sequenceDiagram
    participant App as App/UI
    participant Resolver as MangaLinkResolver
    participant Repo as MangaRepository
    participant Context as MangaLoaderContext

    App->>Resolver: resolve(Uri)
    alt is kotatsu:// link
        Resolver->>Resolver: resolveAppLink(Uri)
    else is external HTTP link
        Resolver->>Context: resolveLink(url)
    end
    Resolver->>Repo: findExact(url, title)
    Note over Repo: Matches by URL or <br/>Levenshtein distance
    Repo-->>Resolver: Manga Object
    Resolver-->>App: Resolved Manga
```

*The sequence illustrates how the system resolves various link types to find the correct manga entity.*

When resolving by title, the system uses the `levenshteinDistance` algorithm to find the closest match in the source's list, applying a threshold (default 0.2f) to ensure accuracy.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/parser/MangaLinkResolver.kt:25-70](app/src/main/kotlin/org/koitharu/kotatsu/core/parser/MangaLinkResolver.kt#L25-L70)

## Source Management and Persistence

`MangaSourcesRepository` manages the state of sources (enabled, disabled, pinned) within the local Room database (`MangaSourcesDao`).

*  **Source Assimilation**: On startup, the repository compares the built-in `ActiveParsers` with the database. New sources are inserted into the `manga_sources` table.
*  **NSFW Filtering**: Global settings can disable NSFW sources. The repository filters these out during queries if `isNsfwContentDisabled` is true.
*  **Usage Tracking**: The repository updates `lastUsedAt` for sources to power "Recent Sources" UI sections, unless Incognito mode is active.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/explore/data/MangaSourcesRepository.kt:45-80](app/src/main/kotlin/org/koitharu/kotatsu/explore/data/MangaSourcesRepository.kt#L45-L80), [app/src/main/kotlin/org/koitharu/kotatsu/explore/data/MangaSourcesRepository.kt:233-255](app/src/main/kotlin/org/koitharu/kotatsu/explore/data/MangaSourcesRepository.kt#L233-L255)

The Manga Sources & Parsers system provides a robust, extensible framework that abstracts the complexity of 800+ different websites and local files into a single, performant API for the Android interface.
