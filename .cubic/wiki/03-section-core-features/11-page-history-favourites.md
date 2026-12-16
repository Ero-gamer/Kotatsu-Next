---
title: "History & Favourites Management"
wiki_page_id: "page-history-favourites"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [app/src/main/kotlin/org/koitharu/kotatsu/history/data/HistoryRepository.kt](app/src/main/kotlin/org/koitharu/kotatsu/history/data/HistoryRepository.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/favourites/data/FavouritesRepository.kt](app/src/main/kotlin/org/koitharu/kotatsu/favourites/data/FavouritesRepository.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/bookmarks/data/BookmarksRepository.kt](app/src/main/kotlin/org/koitharu/kotatsu/bookmarks/data/BookmarksRepository.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsViewModel.kt](app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsViewModel.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/db/Tables.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/db/Tables.kt)
</details>

# History & Favourites Management

History & Favourites Management handles the persistence, organization, and retrieval of user reading progress and preferred manga content. This system allows you to track which chapters you have read, save specific pages via bookmarks, and categorize manga into custom favorite folders.

The module relies on a Room-based architecture where specialized repositories interface with Data Access Objects (DAOs) to perform CRUD operations on the local SQLite database. It also integrates with a synchronization layer to maintain data consistency across multiple devices.
Sources: [README.md](README.md), [app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt)

## Architecture Overview

The system uses a repository pattern to decouple the UI layer from the data source. The `MangaDatabase` serves as the central authority for all persistent entities including `HistoryEntity`, `FavouriteEntity`, and `BookmarkEntity`.

```mermaid
graph TD
    UI[User Interface / ViewModels] --> Repos[Repositories]
    subgraph Data Layer
        Repos --> HistoryRepo[HistoryRepository]
        Repos --> FavourRepo[FavouritesRepository]
        Repos --> BookRepo[BookmarksRepository]
    end
    HistoryRepo --> DB[(MangaDatabase)]
    FavourRepo --> DB
    BookRepo --> DB
```

The diagram shows the flow from the UI through specialized repositories into the core database.
Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt:100-119](app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt#L100-L119), [app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsViewModel.kt:70-85](app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsViewModel.kt#L70-L85)

## History Management

The History system tracks the reading state of every manga you open. It records the specific chapter, the last page viewed, and the timestamp of the last activity.

### Core Functionality
*  **Progress Tracking:** The system updates reading progress whenever you open or navigate through a chapter.
*  **Chapter ID Recovery:** If a manga source changes its internal IDs, the system attempts to recover your history by matching chapter numbers or URLs.
*  **Sync Integration:** History records are marked with synchronization tombstones to handle deletions across devices.

### Data Model
| Field | Type | Description |
| :--- | :--- | :--- |
| `mangaId` | Long | Primary key linking to the manga. |
| `chapterId` | Long | ID of the last read chapter. |
| `page` | Int | Last page reached by the user. |
| `createdAt` | Long | Timestamp of the first read. |
| `updatedAt` | Long | Timestamp of the most recent activity. |

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/history/data/HistoryRepository.kt:15-30](app/src/main/kotlin/org/koitharu/kotatsu/history/data/HistoryRepository.kt#L15-L30), [CHANGES.md:195-205](CHANGES.md#L195-L205)

## Favourites and Categories

The Favourites system allows you to save manga to a "Shelf" and organize them into user-defined categories.

### Category Organization
You can create multiple categories to sort your library. The `FavouritesRepository` manages the assignment of manga to these categories. A "Quick Favourite" feature allows adding titles to a default category with a single tap.

```mermaid
flowchart TD
    Start[User Taps Favourite] --> Check[Default Category Exists?]
    Check -- Yes --> Add[Add to Default Category]
    Check -- No --> Block[Prompt Category Selection]
    Add --> Sync[Trigger Sync Update]
```

The flow describes the logic for the Quick Favourite feature used in the details screen.
Sources: [app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsViewModel.kt:144-155](app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsViewModel.kt#L144-L155), [app/src/main/kotlin/org/koitharu/kotatsu/favourites/data/FavouritesRepository.kt](app/src/main/kotlin/org/koitharu/kotatsu/favourites/data/FavouritesRepository.kt)

### Operations Table
| Action | Method | Description |
| :--- | :--- | :--- |
| Add to Category | `addToCategory` | Links a list of manga to a specific category ID. |
| Remove Favourite | `delete` | Removes manga from favourites and creates sync tombstones. |
| Observe Favourites | `observeAll` | Returns a Flow of all favorited manga for UI updates. |

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/favourites/data/FavouritesRepository.kt](app/src/main/kotlin/org/koitharu/kotatsu/favourites/data/FavouritesRepository.kt), [app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsViewModel.kt:148](app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsViewModel.kt#L148)

## Bookmarks System

Bookmarks provide a way to save specific pages within a chapter for quick access later. Unlike History, which tracks the *last* read page, Bookmarks allow for multiple saved points of interest per manga.

### Implementation Details
The `BookmarksRepository` handles the creation and removal of bookmarks. When you add a bookmark while reading, it captures the manga ID, chapter ID, and current page number.

```mermaid
sequenceDiagram
    participant U as User
    participant R as BookmarksRepository
    participant D as BookmarksDao
    U->>R: addBookmark(mangaId, chapterId, page)
    R->>D: insert(BookmarkEntity)
    D-->>R: Success
    R-->>U: Notify "Bookmark added"
```

The sequence diagram illustrates the process of persisting a new page bookmark.
Sources: [app/src/main/kotlin/org/koitharu/kotatsu/bookmarks/data/BookmarksRepository.kt](app/src/main/kotlin/org/koitharu/kotatsu/bookmarks/data/BookmarksRepository.kt), [app/src/main/res/values/strings.xml:510-515](app/src/main/res/values/strings.xml#L510-L515)

## Database Structure

The project uses a Room database with a strictly defined schema. The database version is currently 45, following various migrations for features like page statistics and source presets.

### Relevant Tables
*  `TABLE_HISTORY` ("history"): Stores reading progress.
*  `TABLE_FAVOURITES` ("favourites"): Maps manga to favorited status.
*  `TABLE_FAVOURITE_CATEGORIES` ("favourite_categories"): Stores user-created labels.
*  `TABLE_MANGA` ("manga"): Core metadata for all interacted manga titles.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt:85-98](app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt#L85-L98), [app/src/main/kotlin/org/koitharu/kotatsu/core/db/Tables.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/db/Tables.kt)

## Summary

History & Favourites Management is a central pillar of the Kotatsu Next experience, ensuring user progress is never lost. By utilizing a repository-based architecture and Room database, the system provides reactive UI updates and robust data persistence. It supports advanced features like automatic chapter recovery and cross-device synchronization to maintain a seamless reading experience across different manga sources.
Sources: [README.md](README.md), [CHANGES.md](CHANGES.md)
