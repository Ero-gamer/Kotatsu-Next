---
title: "Trackers & Scrobbling"
wiki_page_id: "page-trackers-scrobbling"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/common/domain/Scrobbler.kt](app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/common/domain/Scrobbler.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/shikimori/data/ShikimoriRepository.kt](app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/shikimori/data/ShikimoriRepository.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/mal/data/MALRepository.kt](app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/mal/data/MALRepository.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/details/ui/scrobbling/ScrobblingInfoSheet.kt](app/src/main/kotlin/org/koitharu/kotatsu/details/ui/scrobbling/ScrobblingInfoSheet.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/common/domain/model/ScrobblingInfo.kt](app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/common/domain/model/ScrobblingInfo.kt)
- [app/src/main/res/values/strings.xml](app/src/main/res/values/strings.xml)
- [README.md](README.md)
</details>

# Trackers & Scrobbling

The scrobbling system synchronizes manga reading progress between Kotatsu Next and external tracking services. It currently supports Shikimori, AniList, MyAnimeList, and Kitsu. This system enables users to maintain reading lists, update chapter progress, and assign ratings across multiple platforms automatically or manually.

Sources: [README.md:92-92](README.md#L92), [app/src/main/res/values/strings.xml:219-220](app/src/main/res/values/strings.xml#L219-L220)

## System Architecture

The architecture relies on a domain-driven design with an abstract base class managing common logic. Service-specific repositories handle network communication and API protocols.

### Scrobbler Core Logic
The `Scrobbler` abstract class defines the contract for all tracking integrations. It manages user authorization states, provides flows for user data, and implements the logic to match manga chapters to external records.

```mermaid
classDiagram
    class Scrobbler {
        <<abstract>>
        +Flow user
        +Boolean isEnabled
        +authorize(authCode)
        +scrobble(manga, chapterId)
        +linkManga(mangaId, targetId)
        #getMangaInfo(id)
    }
    class ScrobblerRepository {
        <<interface>>
        +authorize(code)
        +loadUser()
        +findManga(query, offset)
        +updateRate(rateId, mangaId, chapter)
    }
    class ShikimoriRepository {
        +createRate()
        +saveRate()
    }
    class MALRepository {
        +generateCodeVerifier()
        +saveRate()
    }
    Scrobbler --> ScrobblerRepository : uses
    ShikimoriRepository ..|> ScrobblerRepository
    MALRepository ..|> ScrobblerRepository
```

The diagram shows the relationship between the domain scrobbler and the data repositories.
Sources: [app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/common/domain/Scrobbler.kt:31-48](app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/common/domain/Scrobbler.kt#L31-L48), [app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/shikimori/data/ShikimoriRepository.kt:33-40](app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/shikimori/data/ShikimoriRepository.kt#L33-L40), [app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/mal/data/MALRepository.kt:31-38](app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/mal/data/MALRepository.kt#L31-L38)

## Scrobbling Process

Scrobbling occurs when a user reads a chapter. The system identifies the chapter number and sends an update request to the linked service.

### Chapter Number Resolution
The system determines the chapter number by checking the `chapter.number` field. If the number is zero or negative, it calculates the index of the chapter within its translation branch plus one.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/common/domain/Scrobbler.kt:94-101](app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/common/domain/Scrobbler.kt#L94-L101)

### Progress Update Flow

```mermaid
sequenceDiagram
    participant UI as User Interface
    participant S as Scrobbler
    participant DB as MangaDatabase
    participant R as Repository
    participant API as External Service
    
    UI->>S: scrobble(manga, chapterId)
    alt Chapters not in memory
        S->>R: Fetch Details
    end
    S->>S: Resolve Chapter Number
    S->>DB: Find linked entity
    DB-->>S: return entity
    S->>R: updateRate(entity.id, chapterNum)
    R->>API: PATCH/PUT Request
    API-->>R: Response 200 OK
    R->>DB: upsert(ScrobblingEntity)
```

The sequence diagram outlines the steps for updating a user's progress on a remote tracker.
Sources: [app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/common/domain/Scrobbler.kt:85-104](app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/common/domain/Scrobbler.kt#L85-L104), [app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/shikimori/data/ShikimoriRepository.kt:130-142](app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/shikimori/data/ShikimoriRepository.kt#L130-L142)

## Service Integrations

Each service requires specific authentication and communication methods.

### Supported Tracking Services
| Service | API Base URL | Auth Method | Features |
| :--- | :--- | :--- | :--- |
| Shikimori | `https://shikimori.one/` | OAuth2 | Chapters, Status, Rating, Comment |
| MyAnimeList | `https://api.myanimelist.net/v2` | OAuth2 + PKCE | Chapters, Status, Rating, Comment |
| AniList | - | OAuth2 | Syncing status and progress |
| Kitsu | - | OAuth2 | Syncing status and progress |

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/shikimori/data/ShikimoriRepository.kt:28-30](app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/shikimori/data/ShikimoriRepository.kt#L28-L30), [app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/mal/data/MALRepository.kt:29-30](app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/mal/data/MALRepository.kt#L29-L30), [app/src/main/res/values/strings.xml:511-512](app/src/main/res/values/strings.xml#L511-L512)

### Service Specific Limitations
- **MyAnimeList**: The API throws a 400 error if the search query exceeds 64 characters. The repository truncates queries automatically.
- **Shikimori**: Uses a `user_rates` v2 API for updating progress.
- **Caching**: The domain layer caches title info and failure timestamps. If a title fetch fails, the system waits 5 minutes before retrying.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/mal/data/MALRepository.kt:101-102](app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/mal/data/MALRepository.kt#L101-L102), [app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/common/domain/Scrobbler.kt:29-115](app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/common/domain/Scrobbler.kt#L29-L115)

## Data Models

The system uses specific models to bridge local database entities and UI requirements.

### ScrobblingInfo
This data class represents the state of a linked manga for the UI.

| Field | Type | Description |
| :--- | :--- | :--- |
| `scrobbler` | `ScrobblerService` | The specific service (MAL, Shikimori, etc.) |
| `status` | `ScrobblingStatus?` | Current reading status (Planned, Reading, etc.) |
| `rating` | `Float` | Normalized rating from 0.0 to 1.0 |
| `chapter` | `Int` | Last read chapter number |
| `targetId` | `Long` | The unique ID of the manga on the tracker's service |

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/common/domain/model/ScrobblingInfo.kt:6-21](app/src/main/kotlin/org/koitharu/kotatsu/scrobbling/common/domain/model/ScrobblingInfo.kt#L6-L21)

## User Interface: Scrobbling Info Sheet

The `ScrobblingInfoSheet` provides the interaction layer for managing individual trackers.

- **Status Selection**: Users select statuses like "Reading" or "Completed." If a tracker does not support a specific status (e.g., re-reading on MAL), the UI reverts to the previous selection.
- **Rating**: The sheet uses a `RatingBar`. It normalizes values before sending them to the repository.
- **Actions**: Users can open the manga in an external browser, unregister the tracking, or edit the linked source.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/details/ui/scrobbling/ScrobblingInfoSheet.kt:91-100](app/src/main/kotlin/org/koitharu/kotatsu/details/ui/scrobbling/ScrobblingInfoSheet.kt#L91-L100), [app/src/main/kotlin/org/koitharu/kotatsu/details/ui/scrobbling/ScrobblingInfoSheet.kt:137-160](app/src/main/kotlin/org/koitharu/kotatsu/details/ui/scrobbling/ScrobblingInfoSheet.kt#L137-L160)

## Conclusion
The Tracking and Scrobbling system provides a robust abstraction for syncing manga progress. By centralizing logic in the `Scrobbler` domain and delegating service-specific API calls to repositories, Kotatsu Next maintains compatibility with multiple platforms while ensuring efficient local performance through caching and database persistence.
