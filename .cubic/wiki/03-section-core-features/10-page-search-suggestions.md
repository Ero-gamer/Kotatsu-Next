---
title: "Search, Suggestions & Alternatives"
wiki_page_id: "page-search-suggestions"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [app/src/main/kotlin/org/koitharu/kotatsu/search/domain/MangaSearchRepository.kt](app/src/main/kotlin/org/koitharu/kotatsu/search/domain/MangaSearchRepository.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/alternatives/domain/AlternativesUseCase.kt](app/src/main/kotlin/org/koitharu/kotatsu/alternatives/domain/AlternativesUseCase.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/search/ui/suggestion/model/SearchSuggestionItem.kt](app/src/main/kotlin/org/koitharu/kotatsu/search/ui/suggestion/model/SearchSuggestionItem.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/model/Manga.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/model/Manga.kt)
- [CHANGES.md](CHANGES.md)
- [README.md](README.md)
</details>

# Search, Suggestions & Alternatives

The Kotatsu Next discovery system provides tools to find, track, and migrate content across 800+ built-in sources. The system includes a multi-scoped search engine, personalized recommendations based on local analysis, and an alternatives framework to find identical content on different platforms.

## Multi-Scoped Search System

The `MangaSearchRepository` manages content discovery across different scopes, including history, favorites, and global source catalogs. It utilizes Levenshtein distance to rank title suggestions and handles search history through a specialized provider.

### Search Scopes and Suggestions

The system categorizes suggestions into different items to improve navigation. Users can filter results based on their current context (e.g., searching only within their history).

| Item Type | Description | Source File |
| :--- | :--- | :--- |
| `MangaList` | A collection of manga objects matching the query. | `SearchSuggestionItem.kt:12` |
| `RecentQuery` | Previously entered search terms from the local history. | `SearchSuggestionItem.kt:19` |
| `Author` | Creator names matching the partial search string. | `SearchSuggestionItem.kt:31` |
| `Source` | Specific manga catalogs (e.g., MangaDex) matching the query. | `SearchSuggestionItem.kt:37` |
| `FavouriteTip` | Specific user-created categories offered as filters. | `SearchSuggestionItem.kt:82` |

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/search/ui/suggestion/model/SearchSuggestionItem.kt:12-85](app/src/main/kotlin/org/koitharu/kotatsu/search/ui/suggestion/model/SearchSuggestionItem.kt#L12-L85), [app/src/main/kotlin/org/koitharu/kotatsu/search/domain/MangaSearchRepository.kt:47-83](app/src/main/kotlin/org/koitharu/kotatsu/search/domain/MangaSearchRepository.kt#L47-L83)

### Suggestion Ranking Logic

Suggestions use the Levenshtein distance algorithm to sort results by relevance to the user's input. The repository also enforces NSFW filtering if the user has enabled the `isNsfwContentDisabled` setting in their preferences.

```mermaid
graph TD
    Query[User Input String] --> Repo[MangaSearchRepository]
    Repo --> DAO[Manga Database Query]
    DAO --> Filter{NSFW Disabled?}
    Filter -- Yes --> RemoveAdult[Filter out NSFW Entities]
    Filter -- No --> KeepAll[Keep All Matches]
    RemoveAdult --> Sort[Sort by Levenshtein Distance]
    KeepAll --> Sort
    Sort --> Result[Return List of Manga]
```

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/search/domain/MangaSearchRepository.kt:47-60](app/src/main/kotlin/org/koitharu/kotatsu/search/domain/MangaSearchRepository.kt#L47-L60), [CHANGES.md:57](CHANGES.md#L57)

## Alternatives and Migration

The `AlternativesUseCase` finds the same manga title on other sources to facilitate migration or bypass source-specific errors. This is crucial for maintaining reading progress when a source becomes restricted or broken.

### Candidate Selection Process

When searching for alternatives, the system filters potential sources based on several criteria to ensure the results are compatible with the original entry.

1.  **Source Scope**: Filters by enabled sources, disabled sources, or a specific user-defined preset.
2.  **Language Match**: Prioritizes sources that offer content in the same language as the original.
3.  **Content Type**: Matches specific formats such as Manga, Manhwa, or Manhua.
4.  **NSFW Status**: Respects global privacy settings regarding adult content.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/alternatives/domain/AlternativesUseCase.kt:111-125](app/src/main/kotlin/org/koitharu/kotatsu/alternatives/domain/AlternativesUseCase.kt#L111-L125), [CHANGES.md:63](CHANGES.md#L63)

### Alternative Search Flow

The system uses a semaphore-based parallelism model to search multiple sources simultaneously without overwhelming network resources or triggering rate limits.

```mermaid
sequenceDiagram
    participant User as Alternatives UI
    participant AUC as AlternativesUseCase
    participant SREP as MangaRepository
    participant WEB as WebView Semaphore

    User->>AUC: Request Alternatives (Manga, Scope)
    AUC->>AUC: Identify Candidate Sources
    AUC->>WEB: Acquire WebView Permit (if needed)
    loop For Each Candidate Source
        AUC->>SREP: Search by Title
        SREP-->>AUC: Return Candidate Manga
        AUC->>SREP: Load Details (Chapter Counts)
        SREP-->>AUC: Return Detailed Manga
        AUC-->>User: Emit AlternativeSearchEvent.Result
    end
    AUC-->>User: Emit Progress Updates
```

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/alternatives/domain/AlternativesUseCase.kt:61-103](app/src/main/kotlin/org/koitharu/kotatsu/alternatives/domain/AlternativesUseCase.kt#L61-L103), [app/src/main/kotlin/org/koitharu/kotatsu/alternatives/domain/AlternativesUseCase.kt:205-213](app/src/main/kotlin/org/koitharu/kotatsu/alternatives/domain/AlternativesUseCase.kt#L205-L213)

## Personalized Suggestions

Kotatsu Next implements a "For You" feature that analyzes reading habits locally to suggest new content. This system avoids cloud tracking by performing all ranking on the device.

### Ranking Criteria

The ranking engine uses diversified suggestions to prevent the list from being dominated by a single genre or source.

*  **MMR Diversification**: Ensures variety in the suggested results.
*  **Dropped-Series Filter**: Excludes titles the user has abandoned (defined as ≤10% read and idle >21 days).
*  **TF-IDF Tags**: Identifies distinctive tags from the user's library to find similar content.
*  **NSFW Filtering**: Excludes adult content if configured in settings.

Sources: [CHANGES.md:57-61](CHANGES.md#L57-L61), [README.md:144-148](README.md#L144-L148)

## Technical Implementation Details

### Parallelism and Rate Limiting

The alternatives system limits network impact using constants that control concurrent requests.

| Parameter | Value | Description |
| :--- | :--- | :--- |
| `MAX_PARALLELISM` | 8 | Maximum simultaneous source searches across the app. |
| `MAX_DETAILS_PER_SOURCE` | 5 | Maximum detail pages fetched per source to save data. |
| `MAX_PER_SOURCE_PARALLELISM` | 2 | Concurrent requests allowed per individual source. |

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/alternatives/domain/AlternativesUseCase.kt:25-28](app/src/main/kotlin/org/koitharu/kotatsu/alternatives/domain/AlternativesUseCase.kt#L25-L28)

### Chapter Identity Recovery

When migrating between sources or when a source renumbers chapters, the system attempts to find the matching chapter using `findSameChapter`. It prioritizes matches by:
1.  **URL and Branch**: Exact link match.
2.  **Volume and Number**: Matching the metadata within the same translation branch.
3.  **URL Only**: Fallback for changed metadata.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/model/Manga.kt:108-116](app/src/main/kotlin/org/koitharu/kotatsu/core/model/Manga.kt#L108-L116), [CHANGES.md:113-120](CHANGES.md#L113-L120)

## Summary

The Search, Suggestions, and Alternatives module provides a robust discovery and maintenance layer for Kotatsu Next. By utilizing local-first analysis for suggestions, concurrent search for alternatives, and metadata-aware migration, the system ensures that users can discover new content and maintain their libraries across hundreds of volatile online sources.
