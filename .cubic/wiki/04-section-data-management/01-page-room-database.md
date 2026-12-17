---
title: "Room Database Management"
wiki_page_id: "page-room-database"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/db/dao/MangaDao.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/db/dao/MangaDao.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/db/Tables.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/db/Tables.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/db/entity/MangaEntity.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/db/entity/MangaEntity.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/db/entity/EntityMapping.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/db/entity/EntityMapping.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/stats/data/StatsDao.kt](app/src/main/kotlin/org/koitharu/kotatsu/stats/data/StatsDao.kt)
</details>

# Room Database Management

Room Database Management provides the persistence layer for Kotatsu-Next. It handles the storage of manga metadata, reading history, favorites, and application statistics. The system utilizes the Android Room library to map Kotlin objects to SQLite tables and provides a type-safe API for database operations through Data Access Objects (DAOs).

The database implementation supports complex schema migrations, relational data mapping (such as manga with associated tags), and asynchronous query execution using Kotlin Coroutines and Flows.

## Architecture and Components

The database architecture centers around the `MangaDatabase` class, which serves as the primary access point for persisted data. It maintains the current version of the schema and coordinates multiple DAOs.

### Database Configuration
The system defines the database version as 45. It includes 19 distinct entities covering various features from bookmarks to scrobbling.

| Component | Role |
| :--- | :--- |
| `MangaDatabase` | Abstract class extending `RoomDatabase` that declares all DAOs. |
| `DATABASE_VERSION` | Constant defining the current schema version (45). |
| `Entities` | Data classes annotated with `@Entity` representing SQLite tables. |
| `DAOs` | Interfaces or abstract classes annotated with `@Dao` containing SQL queries. |

Sources: [MangaDatabase.kt:100-112](MangaDatabase.kt#L100-L112), [MangaDatabase.kt:114-138](MangaDatabase.kt#L114-L138)

### Schema Relationships
The database uses several tables to manage manga and their metadata. The following entity-relationship diagram illustrates the core structure.

```mermaid
erDiagram
    MANGA ||--o{ MANGA_TAGS : "has"
    TAGS ||--o{ MANGA_TAGS : "categorizes"
    MANGA ||--o{ CHAPTERS : "contains"
    MANGA ||--o{ HISTORY : "recorded in"
    MANGA ||--o{ FAVOURITES : "marked as"
    
    MANGA {
        long manga_id PK
        string title
        string source
        boolean nsfw
    }
    TAGS {
        long id PK
        string key
        string title
    }
    MANGA_TAGS {
        long manga_id FK
        long tag_id FK
    }
```

*Note: This diagram shows the relationship between core manga entities and metadata tables.*
Sources: [Tables.kt:3-12](Tables.kt#L3-L12), [MangaEntity.kt:8-23](MangaEntity.kt#L8-L23), [MangaDao.kt:83-84](MangaDao.kt#L83-L84)

## Data Access Objects (DAOs)

DAOs provide the methods used to interact with the data. They encapsulate SQL logic and provide higher-level functions for the application.

### MangaDao
`MangaDao` manages operations related to the `manga` table. It includes complex transactions like `upsert`, which ensures manga data and their associated tags are stored atomically.

*  **Cleanup Logic**: Deletes manga from the database if they are no longer referenced by history, favorites, bookmarks, suggestions, scrobbling, or local indexes.
*  **Source Preservation**: Prevents overwriting a known manga source with an "unknown" source during updates.

Sources: [MangaDao.kt:15-104](MangaDao.kt#L15-L104)

### StatsDao
`StatsDao` tracks reading behavior and provides analytical data. It uses `@RawQuery` to generate dynamic reports based on date ranges and categories.

```mermaid
flowchart TD
    A[Start Stats Query] --> B{Categories Filter?}
    B -- Yes --> C[Join Favourites Table]
    B -- No --> D[Use Stats Table Only]
    C --> E[Apply Date & NSFW filters]
    D --> E
    E --> F[Group by Manga ID]
    F --> G[Return Map: MangaEntity to Duration]
```

*Note: The flow shows how StatsDao aggregates reading duration statistics with optional filters.*
Sources: [StatsDao.kt:45-66](StatsDao.kt#L45-L66)

## Entity Mapping and Transitions

The project maintains a clear separation between database entities and domain models. `EntityMapping.kt` contains extension functions to convert between these layers.

### Mapping Examples
*  **Manga Mapping**: `MangaEntity.toManga()` combines the flat entity with sets of `MangaTag` and lists of `MangaChapter`.
*  **Collection Conversion**: Helper functions like `toMangaList()` and `toEntities()` simplify bulk operations.

Sources: [EntityMapping.kt:25-42](EntityMapping.kt#L25-L42), [EntityMapping.kt:66-80](EntityMapping.kt#L66-L80)

## Migration Management

The database provides a linear migration path from version 1 to 45. Each migration is implemented as a separate class to ensure data integrity when the schema changes.

```mermaid
sequenceDiagram
    participant App as "Kotatsu App"
    participant Room as "Room DatabaseBuilder"
    participant Mig as "Migration Sequence"
    
    App->>Room: build()
    Room->>Mig: getDatabaseMigrations()
    Note over Mig: Check current DB version
    Mig->>Mig: Execute MigrationNtoM()
    Mig-->>Room: Schema Updated
    Room-->>App: Database Instance Ready
```

*Note: The sequence shows how migrations are applied during database initialization.*
Sources: [MangaDatabase.kt:140-186](MangaDatabase.kt#L140-L186), [MangaDatabase.kt:190-194](MangaDatabase.kt#L190-L194)

## Table Constants
Table names are centralized in `Tables.kt` to prevent string duplication across the codebase.

| Constant Name | Table Name |
| :--- | :--- |
| `TABLE_MANGA` | "manga" |
| `TABLE_HISTORY` | "history" |
| `TABLE_FAVOURITES` | "favourites" |
| `TABLE_CHAPTERS` | "chapters" |
| `TABLE_SOURCES` | "sources" |

Sources: [Tables.kt:3-12](Tables.kt#L3-L12)

## Summary
Room Database Management in Kotatsu-Next ensures efficient data persistence through a structured layer of entities and DAOs. By utilizing Room's migration system and strictly mapping entities to domain models, the project maintains data consistency and schema flexibility as the application evolves.
