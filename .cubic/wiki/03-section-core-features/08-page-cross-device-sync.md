---
title: "Cross-Device Sync"
wiki_page_id: "page-cross-device-sync"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [app/src/main/kotlin/org/koitharu/kotatsu/sync/domain/SyncController.kt](app/src/main/kotlin/org/koitharu/kotatsu/sync/domain/SyncController.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/sync/data/SyncAuthenticator.kt](app/src/main/kotlin/org/koitharu/kotatsu/sync/data/SyncAuthenticator.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/sync/ui/SyncProvider.kt](app/src/main/kotlin/org/koitharu/kotatsu/sync/ui/SyncProvider.kt)
- [app/src/main/res/values/constants.xml](app/src/main/res/values/constants.xml)
- [app/src/main/res/values/strings.xml](app/src/main/res/values/strings.xml)
- [app/src/main/AndroidManifest.xml](app/src/main/AndroidManifest.xml)
- [CHANGELOG.md](CHANGELOG.md)
</details>

# Cross-Device Sync

Cross-Device Sync provides automatic synchronization of user data across multiple Android devices using a single account. This system ensures that a user's library and reading progress remain consistent regardless of which device they use.

The feature covers two primary data domains: Favorites (library content) and History (reading progress). Synchronization occurs automatically in the background or can be triggered manually by the user within the application settings.
Sources: [README.md](README.md), [app/src/main/res/values/strings.xml:278-281](app/src/main/res/values/strings.xml#L278-L281), [app/src/main/res/values/constants.xml:13-14](app/src/main/res/values/constants.xml#L13-L14)

## Architecture and Components

The synchronization system utilizes the Android Account Manager and Sync Adapter framework. It defines a specific account type and authorities for different data streams.

### Core Components

| Component | Description |
| :--- | :--- |
| `SyncController` | Manages sync requests, tracks last sync timestamps, and interfaces with the Android `ContentResolver`. |
| `SyncAuthenticator` | Handles account authentication and credential management for the `org.kotatsu.sync` account type. |
| `SyncProvider` | Serves as the content provider stub required by the Android Sync Adapter framework. |
| `FavouritesSyncService` | Background service that executes the synchronization logic for favorite manga. |
| `HistorySyncService` | Background service that executes the synchronization logic for reading history. |

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/sync/domain/SyncController.kt](app/src/main/kotlin/org/koitharu/kotatsu/sync/domain/SyncController.kt), [app/src/main/kotlin/org/koitharu/kotatsu/sync/data/SyncAuthenticator.kt](app/src/main/kotlin/org/koitharu/kotatsu/sync/data/SyncAuthenticator.kt), [app/src/main/AndroidManifest.xml:444-475](app/src/main/AndroidManifest.xml#L444-L475)

### Sync Configuration Constants

The application uses specific identifiers to register with the Android system:
*  **Account Type:** `org.kotatsu.sync`
*  **Favorites Authority:** `io.github.kotatsu.next.favourites`
*  **History Authority:** `io.github.kotatsu.next.history`
*  **Default Servers:** `https://kotatsu.clq.dev/`, `https://kotatsu.cringe-studios.com/`

Sources: [app/src/main/res/values/constants.xml:5-32](app/src/main/res/values/constants.xml#L5-L32)

## Data Flow and Logic

Synchronization is managed through `SyncController`, which issues requests to the system `ContentResolver`. The system differentiates between "Favorites" and "History" as separate syncable entities.

```mermaid
flowchart TD
    User[User/System] -->|Trigger Sync| SC[SyncController]
    SC -->|requestSync| CR[ContentResolver]
    CR -->|Auth Check| AM[Account Manager]
    AM -->|Valid| SA[Sync Adapter]
    SA -->|Sync Favorites| FSS[FavouritesSyncService]
    SA -->|Sync History| HSS[HistorySyncService]
    FSS -->|Remote API| SRV[Sync Server]
    HSS -->|Remote API| SRV
```

The diagram shows the flow from a sync trigger through the Android framework to the specialized sync services and remote servers.
Sources: [app/src/main/kotlin/org/koitharu/kotatsu/sync/domain/SyncController.kt](app/src/main/kotlin/org/koitharu/kotatsu/sync/domain/SyncController.kt), [app/src/main/AndroidManifest.xml:444-475](app/src/main/AndroidManifest.xml#L444-L475)

### Conflict Resolution and Deletion
The system handles "sync tombstones" to ensure that deletions propagate correctly across devices. When a user removes a favorite, the system prunes checked IDs while a context popup is open and ensures that deleting a favorite does not overwrite the deletion time of rows that were already deleted.
Sources: [CHANGELOG.md:31-33](CHANGELOG.md#L31-L33), [CHANGELOG.md:143-145](CHANGELOG.md#L143-L145)

## Authentication and Security

Users must sign in to an existing account or create a new one to enable synchronization. The `SyncAuthenticator` manages the account lifecycle within the Android OS settings.

```mermaid
sequenceDiagram
    participant U as User
    participant UI as SyncAuthActivity
    participant SA as SyncAuthenticator
    participant AM as Android AccountManager

    U->>UI: Enter Email/Password
    UI->>SA: Authenticate
    SA->>AM: Add Account (org.kotatsu.sync)
    AM-->>U: Account visible in System Settings
    Note over SA, AM: Stores tokens and handles session expiry
```

The sequence shows how user credentials result in a persistent system account managed by the Android framework.
Sources: [app/src/main/kotlin/org/koitharu/kotatsu/sync/data/SyncAuthenticator.kt](app/src/main/kotlin/org/koitharu/kotatsu/sync/data/SyncAuthenticator.kt), [app/src/main/res/values/strings.xml:440-445](app/src/main/res/values/strings.xml#L440-L445)

### User-Managed Options
Users can configure several synchronization settings:
*  **Server Address:** Users can point the app to a self-hosted sync server.
*  **SSL Errors:** Option to ignore SSL errors for custom server configurations (requires app restart).
*  **Password Reset:** Functionality to reset account passwords via email tokens.

Sources: [app/src/main/res/values/strings.xml:519-523](app/src/main/res/values/strings.xml#L519-L523), [app/src/main/res/values/strings.xml:655-661](app/src/main/res/values/strings.xml#L655-L661), [app/src/main/AndroidManifest.xml:401-413](app/src/main/AndroidManifest.xml#L401-L413)

## Technical Implementation Details

`SyncController` provides the implementation for requesting sync operations. For compatibility with Kotlin 2.5 and higher, specific methods like `requestSyncImpl` explicitly declare `Unit` return types.

```kotlin
// Simplified representation of sync request logic
fun requestSync(account: Account, authority: String, extras: Bundle) {
    val bundle = Bundle(extras).apply {
        putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
        putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
    }
    ContentResolver.requestSync(account, authority, bundle)
}
```

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/sync/domain/SyncController.kt](app/src/main/kotlin/org/koitharu/kotatsu/sync/domain/SyncController.kt), [CHANGELOG.md:27-28](CHANGELOG.md#L27-L28)

The Cross-Device Sync system leverages standard Android frameworks to provide a robust, background-capable solution for maintaining user data consistency across the manga reading ecosystem.
