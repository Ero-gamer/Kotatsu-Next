---
title: "Database Schema & Migrations"
wiki_page_id: "page-database-schema"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/db/entity/MangaEntity.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/db/entity/MangaEntity.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/db/Tables.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/db/Tables.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/db/dao/MangaDao.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/db/dao/MangaDao.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/db/entity/EntityMapping.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/db/entity/EntityMapping.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/parser/MangaDataRepository.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/parser/MangaDataRepository.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/stats/data/StatsDao.kt](app/src/main/kotlin/org/koitharu/kotatsu/stats/data/StatsDao.kt)
- [app/src/androidTest/kotlin/org/koitharu/kotatsu/core/db/MangaDatabaseTest.kt](app/src/androidTest/kotlin/org/koitharu/kotatsu/core/db/MangaDatabaseTest.kt)
</details>

# Database Schema & Migrations

The `MangaDatabase` serves as the primary persistence layer for Kotatsu Next, utilizing the Room persistence library. It stores metadata for manga titles, reading history, favorites, bookmarks, and application-specific settings. The database maintains a complex schema of 19 interconnected entities to support offline functionality and user data tracking.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt:66-74](app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt#L66-L74), [app/src/main/kotlin/org/koitharu/kotatsu/core/db/Tables.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/db/Tables.kt)

## Database Architecture

The system uses an abstract `MangaDatabase` class to define the database configuration and provide access to Data Access Objects (DAOs). The current database version is **45**.

```mermaid
classDiagram
    class MangaDatabase {
        <<Database>>
        +getHistoryDao() HistoryDao
        +getTagsDao() TagsDao
        +getMangaDao() MangaDao
        +getFavouritesDao() FavouritesDao
        +getPreferencesDao() PreferencesDao
        +getChaptersDao() ChaptersDao
    }
    class MangaEntity {
        <<Table: manga>>
        +Long manga_id
        +String title
        +String source
    }
    class MangaDao {
        <<Interface>>
        +upsert(manga)
        +find(id)
        +cleanup(idsToKeep)
    }
    MangaDatabase --> MangaDao
    MangaDao ..> MangaEntity
```

The database implementation handles entity mapping between raw database rows and Kotlin domain models. 

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt:66-107](app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt#L66-L107), [app/src/main/kotlin/org/koitharu/kotatsu/core/db/entity/EntityMapping.kt:25-39](app/src/main/kotlin/org/koitharu/kotatsu/core/db/entity/EntityMapping.kt#L25-L39)

## Entity Definitions

The schema consists of several core tables that manage manga metadata and user interactions.

### Manga Table
The `manga` table stores basic information about each title.

| Field | Type | Description |
| :--- | :--- | :--- |
| `manga_id` | Long | Primary Key. Unique identifier for the manga. |
| `title` | String | The name of the manga. |
| `alt_title` | String? | Alternative names, stored as newline-separated strings. |
| `source` | String | The identifier of the manga parser source. |
| `rating` | Float | Normalized rating value [0..1] or -1. |
| `nsfw` | Boolean | Flag indicating adult content. |
| `state` | String? | Publication status (Ongoing, Finished, etc.). |
| `author` | String? | Newline-separated list of authors. |

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/db/entity/MangaEntity.kt:9-25](app/src/main/kotlin/org/koitharu/kotatsu/core/db/entity/MangaEntity.kt#L9-L25), [app/src/main/kotlin/org/koitharu/kotatsu/core/db/entity/EntityMapping.kt:25-39](app/src/main/kotlin/org/koitharu/kotatsu/core/db/entity/EntityMapping.kt#L25-L39)

### Relationship Schema
The following ER diagram illustrates how manga titles relate to tags, chapters, and history.

```mermaid
erDiagram
    MANGA ||--o{ MANGA_TAGS : "linked via"
    TAGS ||--o{ MANGA_TAGS : "belongs to"
    MANGA ||--o{ CHAPTERS : "contains"
    MANGA ||--o| HISTORY : "tracks"
    MANGA ||--o| PREFERENCES : "settings"
    MANGA ||--o| TRACKS : "external sync"
```

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt:66-74](app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt#L66-L74), [app/src/main/kotlin/org/koitharu/kotatsu/core/db/dao/MangaDao.kt:68-69](app/src/main/kotlin/org/koitharu/kotatsu/core/db/dao/MangaDao.kt#L68-L69)

## Data Access and Maintenance

### MangaDao Operations
`MangaDao` provides methods for querying the library and managing data lifecycle.

- **Library Queries**: Filters manga based on their presence in favorites or history.
- **Cleanup**: Removes manga records that are no longer referenced by history, favorites, bookmarks, suggestions, scrobblings, or local indices.
- **Tag Management**: Handles the many-to-many relationship between manga and tags using the `manga_tags` cross-reference table.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/db/dao/MangaDao.kt:29-30](app/src/main/kotlin/org/koitharu/kotatsu/core/db/dao/MangaDao.kt#L29-L30), [app/src/main/kotlin/org/koitharu/kotatsu/core/db/dao/MangaDao.kt:85-94](app/src/main/kotlin/org/koitharu/kotatsu/core/db/dao/MangaDao.kt#L85-L94)

### Stats Tracking
The `StatsDao` records reading activity, storing page counts and duration metrics.

```mermaid
flowchart TD
    A[Reader Page Change] --> B[Record Stat Entry]
    B --> C{StatsDao}
    C --> D[Insert StatsEntity]
    E[Manga Migration] --> F[Move Stats to New ID]
    F --> C
```

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/stats/data/StatsDao.kt:20-33](app/src/main/kotlin/org/koitharu/kotatsu/stats/data/StatsDao.kt#L20-L33)

## Migrations System

Kotatsu Next implements a sequential migration strategy to update the database schema without data loss.

### Migration Management
All migrations are defined in `MangaDatabase.kt` and provided to the Room database builder. The `getDatabaseMigrations` function returns an array of migrations from version 1 up to the current version.

- **Standard Migrations**: Most migrations follow the `MigrationXtoY` naming pattern.
- **Verification**: The `MangaDatabaseTest` verifies that the migration array is continuous and that the database can successfully migrate from version 1 to the latest version.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt:111-157](app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt#L111-L157), [app/src/androidTest/kotlin/org/koitharu/kotatsu/core/db/MangaDatabaseTest.kt:25-33](app/src/androidTest/kotlin/org/koitharu/kotatsu/core/db/MangaDatabaseTest.kt#L25-L33)

### Migration List (Partial)
| Version Step | Class | Context |
| :--- | :--- | :--- |
| 1 -> 2 | `Migration1To2` | Initial schema updates. |
| 16 -> 17 | `Migration16To17` | Requires Android `Context` for file system interactions. |
| 24 -> 23 | `Migration24To23` | Rollback or adjustment migration. |
| 44 -> 45 | `Migration44To45` | Latest schema changes for version 45. |

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt:111-157](app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt#L111-L157)

## Data Consistency during Migration
When a manga title is migrated between sources (e.g., from a broken source to a working one), the system updates the database to preserve user data:

1. The `MigrateUseCase` starts a database transaction.
2. It deletes the old favorite entry and creates a new one with the target manga ID.
3. It replaces history records and moves reading statistics using `StatsDao.moveAll`.
4. It updates tracking and scrobbling information to point to the new ID.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/alternatives/domain/MigrateUseCase.kt:66-135](app/src/main/kotlin/org/koitharu/kotatsu/alternatives/domain/MigrateUseCase.kt#L66-L135)

## Conclusion

Kotatsu Next employs a robust SQLite-based schema managed by Room to track complex manga relationships and user progress. The architecture emphasizes data integrity through enforced transactions during source migrations and automated cleanup routines to prevent database bloat. The strictly versioned migration path ensures that updates remain stable across the project's development lifecycle.
