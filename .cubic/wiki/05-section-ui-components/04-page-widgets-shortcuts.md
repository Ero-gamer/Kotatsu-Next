---
title: "Widgets & App Shortcuts"
wiki_page_id: "page-widgets-shortcuts"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [app/src/main/kotlin/org/koitharu/kotatsu/widget/recent/RecentWidgetProvider.kt](app/src/main/kotlin/org/koitharu/kotatsu/widget/recent/RecentWidgetProvider.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/widget/shelf/ShelfWidgetProvider.kt](app/src/main/kotlin/org/koitharu/kotatsu/widget/shelf/ShelfWidgetProvider.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/os/AppShortcutManager.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/os/AppShortcutManager.kt)
- [app/src/main/AndroidManifest.xml](app/src/main/AndroidManifest.xml)
- [app/src/main/res/values/strings.xml](app/src/main/res/values/strings.xml)
- [app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt](app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt)
</details>

# Widgets & App Shortcuts

Widgets and App Shortcuts provide entry points into Kotatsu Next directly from the Android home screen or app launcher. These components facilitate rapid access to a user's reading library, including favorite titles and recently read manga, without requiring the user to navigate through the main application interface.

The system consists of three primary external interfaces: the Shelf Widget for favorites, the Recent Widget for reading history, and App Shortcuts for contextual actions on the app icon. These interfaces interact with the core application logic to fetch updated manga metadata and launch specific activities like `DetailsActivity` and `ReaderActivity`.

Sources: [app/src/main/AndroidManifest.xml](app/src/main/AndroidManifest.xml), [app/src/main/res/values/strings.xml:429-430](app/src/main/res/values/strings.xml#L429-L430)

## App Widgets

Kotatsu Next implements two types of Android App Widgets: the **Shelf Widget** and the **Recent Widget**. Both widgets utilize the `AppWidgetProvider` architecture to handle update broadcasts and manage the lifecycle of home screen components.

### Shelf Widget
The Shelf Widget displays manga titles from the user's "Favorites" collection. It is defined by the `ShelfWidgetProvider` and utilizes a service-based approach to populate data.

*  **Provider**: `ShelfWidgetProvider`
*  **Configuration**: `ShelfWidgetConfigActivity`
*  **Service**: `ShelfWidgetService` (bound to `RemoteViews`)
*  **Description**: Displays manga from favorites.

Sources: [app/src/main/AndroidManifest.xml:466-473](app/src/main/AndroidManifest.xml#L466-L473), [app/src/main/AndroidManifest.xml:519-527](app/src/main/AndroidManifest.xml#L519-L527)

### Recent Widget
The Recent Widget shows the user's most recently read manga titles. This allows users to resume their reading sessions directly.

*  **Provider**: `RecentWidgetProvider`
*  **Configuration**: `RecentWidgetConfigActivity`
*  **Service**: `RecentWidgetService`
*  **Description**: Displays recently read manga.

Sources: [app/src/main/AndroidManifest.xml:474-481](app/src/main/AndroidManifest.xml#L474-L481), [app/src/main/AndroidManifest.xml:528-536](app/src/main/AndroidManifest.xml#L528-L536)

### Widget Architecture and Flow

The following diagram illustrates the interaction between the Android system, the widget providers, and the background services that supply data to the RemoteViews.

```mermaid
flowchart TD
    OS[Android OS] -- Broadcast Update --> Provider[Widget Provider]
    Provider -- Start Service --> Service[RemoteViews Service]
    Service -- Query DB --> Repository[Manga Repository]
    Repository -- Return List --> Service
    Service -- Fill RemoteViews --> OS
    OS -- Render on Home --> User[User Interface]
```

The Android OS triggers updates via broadcasts to the providers, which then utilize specialized services to fetch manga data and render it into the home screen layout.
Sources: [app/src/main/AndroidManifest.xml:519-536](app/src/main/AndroidManifest.xml#L519-L536), [app/src/main/kotlin/org/koitharu/kotatsu/widget/recent/RecentWidgetProvider.kt](app/src/main/kotlin/org/koitharu/kotatsu/widget/recent/RecentWidgetProvider.kt)

## App Shortcuts

App Shortcuts provide contextual actions when a user long-presses the Kotatsu Next application icon. These are managed by the `AppShortcutManager`.

### Shortcut Types and Management
The system handles both static and dynamic shortcuts. Shortcuts are primarily used to list "Recent" manga, allowing the user to jump straight into the details or reader for a specific title.

*  **History Shortcuts**: Displays recent manga titles. This behavior is configurable via the `history_shortcuts` setting.
*  **Privacy Controls**: The `exclude_nsfw_from_shortcuts` setting allows users to prevent adult-content manga from appearing in the shortcut menu for privacy.
*  **Manual Creation**: Users can manually create shortcuts for specific manga from the `DetailsActivity`.

Sources: [app/src/main/res/values/strings.xml:495-496](app/src/main/res/values/strings.xml#L495-L496), [app/src/main/res/values/strings.xml:618-619](app/src/main/res/values/strings.xml#L618-L619), [app/src/main/kotlin/org/koitharu/kotatsu/core/os/AppShortcutManager.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/os/AppShortcutManager.kt), [app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt:70](app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt#L70)

### Shortcut Implementation Flow

```mermaid
sequenceDiagram
    participant User as User Interaction
    participant Details as DetailsActivity
    participant ASM as AppShortcutManager
    participant OS as Android Launcher
    
    User->>Details: Click "Create Shortcut"
    Details->>ASM: Request shortcut creation
    ASM->>OS: Pin shortcut to home screen
    Note over OS: User sees specific manga icon
    OS->>Details: Launch with Manga Intent
```

When a user chooses to create a shortcut for a specific manga title, the `AppShortcutManager` interfaces with the OS to pin a unique launcher icon that triggers an intent back to the specific manga details.
Sources: [app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt:233-238](app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt#L233-L238), [app/src/main/kotlin/org/koitharu/kotatsu/core/os/AppShortcutManager.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/os/AppShortcutManager.kt)

## Configuration and Settings

Widgets and shortcuts are influenced by several application-wide settings found in `strings.xml`.

| String Name | Description | Related Component |
| :--- | :--- | :--- |
| `appwidget_shelf_description` | "Manga from your favorites" | Shelf Widget |
| `appwidget_recent_description` | "Your recently read manga" | Recent Widget |
| `history_shortcuts` | "Show recent manga shortcuts" | App Shortcuts |
| `exclude_nsfw_from_shortcuts` | "Hide NSFW from shortcuts" | App Shortcuts |
| `create_shortcut` | Action to pin a specific manga | Details Screen |

Sources: [app/src/main/res/values/strings.xml:33](app/src/main/res/values/strings.xml#L33), [app/src/main/res/values/strings.xml:429-430](app/src/main/res/values/strings.xml#L429-L430), [app/src/main/res/values/strings.xml:495](app/src/main/res/values/strings.xml#L495), [app/src/main/res/values/strings.xml:618](app/src/main/res/values/strings.xml#L618)

## Intent Handling

When a user interacts with a widget or shortcut, the system fires an `Intent` that must be handled by the application. The `AndroidManifest.xml` defines these entry points:

*  **View Manga**: Handled by `DetailsActivity` via `${applicationId}.action.VIEW_MANGA`.
*  **Read Manga**: Handled by `ReaderActivity` via `${applicationId}.action.READ_MANGA`.
*  **Explore**: Handled by `MangaListActivity` via `${applicationId}.action.EXPLORE_MANGA`.

Sources: [app/src/main/AndroidManifest.xml:76-80](app/src/main/AndroidManifest.xml#L76-L80), [app/src/main/AndroidManifest.xml:108-110](app/src/main/AndroidManifest.xml#L108-L110), [app/src/main/AndroidManifest.xml:122-124](app/src/main/AndroidManifest.xml#L122-L124)

Widgets and App Shortcuts serve as critical convenience features in Kotatsu Next, bridging the gap between the Android system and the user's manga library. By providing dynamic updates to favorites and history, the app ensures that reading materials are always accessible with minimal interaction.
