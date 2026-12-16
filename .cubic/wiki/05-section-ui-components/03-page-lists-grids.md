---
title: "Lists, Grids & Fast Scroll"
wiki_page_id: "page-lists-grids"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [app/src/main/kotlin/org/koitharu/kotatsu/core/ui/list/fastscroll/FastScrollRecyclerView.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/ui/list/fastscroll/FastScrollRecyclerView.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/list/ui/adapter/MangaListAdapter.kt](app/src/main/kotlin/org/koitharu/kotatsu/list/ui/adapter/MangaListAdapter.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/ui/list/AdapterDelegateClickListenerAdapter.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/ui/list/AdapterDelegateClickListenerAdapter.kt)
- [app/src/main/res/values/strings.xml](app/src/main/res/values/strings.xml)
- [CHANGES.md](CHANGES.md)
- [README.md](README.md)
- [app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt](app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt)
</details>

# Lists, Grids & Fast Scroll

The list and grid systems in Kotatsu-Next provide the primary interface for browsing manga collections, history, and search results. These systems employ a modular adapter architecture to support multiple view styles and high-performance navigation through large datasets using enhanced fast-scrolling capabilities.

## View Modes and Layouts

The application supports three primary display modes for manga content, allowing users to toggle between information density and visual emphasis.

*  **List:** A standard vertical list of items.
*  **Detailed List:** A list view providing expanded metadata for each entry.
*  **Grid:** A multi-column layout focused on cover artwork.

Sources: [app/src/main/res/values/strings.xml:13-16](app/src/main/res/values/strings.xml#L13-L16), [README.md:65](README.md#L65)

### Grid Customization
Users can adjust the "Grid size" to control the number of columns and item scaling within the grid view. The application also supports a "Manga card style" configuration, which allows switching between a "Classic" style (title below the cover) and a "Cover title" style (title overlaid on the artwork).

Sources: [app/src/main/res/values/strings.xml:101](app/src/main/res/values/strings.xml#L101), [app/src/main/res/values/strings.xml:1003-1006](app/src/main/res/values/strings.xml#L1003-L1006)

## Adapter Architecture

Kotatsu-Next uses `AdapterDelegates` to manage different types of list items within a single `RecyclerView`. This approach decouples the logic for different view types (e.g., manga items, headers, loading states).

### Click Handling
The `AdapterDelegateClickListenerAdapter` manages user interactions. It implements `OnListItemClickListener` and `OnListItemLongClickListener` to dispatch events from individual adapter delegates to the parent fragment or activity.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/ui/list/AdapterDelegateClickListenerAdapter.kt:10-15](app/src/main/kotlin/org/koitharu/kotatsu/core/ui/list/AdapterDelegateClickListenerAdapter.kt#L10-L15)

### Manga List Adaptation
The `MangaListAdapter` serves as the central bridge between manga data models and the UI. It integrates with `MangaListModel` to render content across the various supported view modes. It also manages "List options" such as sorting by relevance, name, or date.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/list/ui/adapter/MangaListAdapter.kt:12](app/src/main/kotlin/org/koitharu/kotatsu/list/ui/adapter/MangaListAdapter.kt#L12), [app/src/main/res/values/strings.xml:718-723](app/src/main/res/values/strings.xml#L718-L723)

```mermaid
graph TD
    Data[Manga Data Models] --> Adapter[MangaListAdapter]
    Adapter --> DelegateList[List Delegate]
    Adapter --> DelegateDetailed[Detailed List Delegate]
    Adapter --> DelegateGrid[Grid Delegate]
    DelegateList --> UI[RecyclerView UI]
    DelegateDetailed --> UI
    DelegateGrid --> UI
```

The diagram shows the flow of data through the MangaListAdapter into specific UI delegates based on the selected view mode.

## Fast Scroll System

The `FastScrollRecyclerView` provides enhanced navigation for long lists. It features a custom scrollbar thumb that allows users to jump to specific sections of the list instantly.

### Core Components
| Component | Function |
| :--- | :--- |
| `FastScroller` | Manages the visual state and touch events for the scrollbar thumb. |
| `FastScrollPopup` | Displays a visual indicator (usually a letter or category name) during active scrolling. |
| `FastScrollRecyclerView` | Extends standard `RecyclerView` to integrate scroller and popup logic. |

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/ui/list/fastscroll/FastScrollRecyclerView.kt:15-30](app/src/main/kotlin/org/koitharu/kotatsu/core/ui/list/fastscroll/FastScrollRecyclerView.kt#L15-L30)

### Interaction and Feedback
The system includes "Fast scroller haptics," which trigger a light vibration or "tick" when a new section passes under the user's thumb during a drag operation. Users can also enable the "Jump back in long lists" feature (List Checkpoint), which offers a UI bar to return to the previous scroll position after reopening History or Favorites.

Sources: [CHANGELOG.md:82](CHANGELOG.md#L82), [CHANGELOG.md:104-106](CHANGELOG.md#L104-L106), [app/src/main/res/values/strings.xml:1095-1099](app/src/main/res/values/strings.xml#L1095-L1099)

### Scroll Logic Execution

```mermaid
sequenceDiagram
    participant User
    participant Scroller as FastScroller
    participant RV as FastScrollRecyclerView
    participant Popup as FastScrollPopup

    User->>Scroller: Touch & Drag Thumb
    Scroller->>RV: calculateScrollPosition(y)
    RV->>RV: scrollToPosition(index)
    Scroller->>Popup: updateText(sectionName)
    Popup-->>User: Show Section Label
    Scroller->>User: Trigger Haptic Tick
```

This diagram illustrates the sequence of events during a fast-scroll interaction, including position calculation, UI updates, and haptic feedback.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/ui/list/fastscroll/FastScrollRecyclerView.kt:40-65](app/src/main/kotlin/org/koitharu/kotatsu/core/ui/list/fastscroll/FastScrollRecyclerView.kt#L40-L65), [CHANGELOG.md:82](CHANGELOG.md#L82)

## Performance Optimizations

To maintain a smooth 60 FPS experience, several list-specific optimizations are implemented:
*  **Thumbnail Caching:** The app provides a "Clear thumbnails cache" option to manage storage while ensuring fast item loading.
*  **UI Pinning:** "Pin navigation UI" prevents the navigation bar and search view from hiding during scrolls, reducing layout recalculations for users who prefer static controls.
*  **Memory Saver Mode:** Limits prefetch and decoding sizes for low-end devices to prevent crashes during rapid scrolling.

Sources: [app/src/main/res/values/strings.xml:112](app/src/main/res/values/strings.xml#L112), [app/src/main/res/values/strings.xml:837-838](app/src/main/res/values/strings.xml#L837-L838), [app/src/main/res/values/strings.xml:378-379](app/src/main/res/values/strings.xml#L378-L379)

## Navigation and Shortcuts

The list system integrates with the Android `AppShortcutManager` to provide quick access to content.
*  **History Shortcuts:** Users can long-press the application icon to see recent manga shortcuts.
*  **Shelf:** A dedicated "Manga shelf" view displays favorites for quick access.
*  **Jump to Top:** Lists support a "To top" action to return to the start of the list immediately.

Sources: [app/src/main/res/values/strings.xml:651-652](app/src/main/res/values/strings.xml#L651-L652), [app/src/main/res/values/strings.xml:139](app/src/main/res/values/strings.xml#L139), [app/src/main/res/values/strings.xml:710](app/src/main/res/values/strings.xml#L710)

The combination of flexible view modes, modular adapters, and an enhanced fast-scroll system ensures that Kotatsu-Next handles expansive manga libraries efficiently across varying hardware capabilities.
