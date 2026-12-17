---
title: "Background Workers & Scheduling"
wiki_page_id: "page-background-workers"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [app/src/main/kotlin/org/koitharu/kotatsu/suggestions/ui/SuggestionsWorker.kt](app/src/main/kotlin/org/koitharu/kotatsu/suggestions/ui/SuggestionsWorker.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/local/ui/OptimizeScheduler.kt](app/src/main/kotlin/org/koitharu/kotatsu/local/ui/OptimizeScheduler.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/settings/work/WorkScheduleManager.kt](app/src/main/kotlin/org/koitharu/kotatsu/settings/work/WorkScheduleManager.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/db/MangaDatabase.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/local/ui/OptimizeFlow.kt](app/src/main/kotlin/org/koitharu/kotatsu/local/ui/OptimizeFlow.kt)
- [app/src/main/AndroidManifest.xml](app/src/main/AndroidManifest.xml)
</details>

# Background Workers & Scheduling

Background workers in Kotatsu Next manage long-running tasks such as content suggestions, update tracking, and image optimization. The system leverages the Android WorkManager library to handle deferred and periodic tasks while respecting system constraints like battery level and network connectivity.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/settings/work/WorkScheduleManager.kt](app/src/main/kotlin/org/koitharu/kotatsu/settings/work/WorkScheduleManager.kt), [app/src/main/AndroidManifest.xml:444-453](app/src/main/AndroidManifest.xml#L444-L453)

## Architecture Overview

The background processing system consists of specialized `CoroutineWorker` implementations and scheduler classes. The `WorkScheduleManager` acts as the central coordinator, subscribing to preference changes and updating task schedules accordingly.

### Core Components

| Component | Responsibility |
| :--- | :--- |
| `WorkScheduleManager` | Orchestrates the scheduling and unscheduling of periodic workers based on app settings. |
| `SuggestionsWorker` | Generates personalized manga recommendations in the background. |
| `OptimizeScheduler` | Manages the queue and execution of image optimization tasks (splitting and WebP conversion). |
| `MangaDatabase` | Provides DAOs for tracking task states and results. |

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/settings/work/WorkScheduleManager.kt:13-20](app/src/main/kotlin/org/koitharu/kotatsu/settings/work/WorkScheduleManager.kt#L13-L20), [app/src/main/kotlin/org/koitharu/kotatsu/suggestions/ui/SuggestionsWorker.kt:76-90](app/src/main/kotlin/org/koitharu/kotatsu/suggestions/ui/SuggestionsWorker.kt#L76-L90), [app/src/main/kotlin/org/koitharu/kotatsu/local/ui/OptimizeScheduler.kt:28-32](app/src/main/kotlin/org/koitharu/kotatsu/local/ui/OptimizeScheduler.kt#L28-L32)

### Scheduling Logic Flow

The following diagram illustrates how the system reacts to setting changes to update background work.

```mermaid
flowchart TD
    A[SharedPreferences Change] --> B{Key Check}
    B -- Tracker Settings --> C[Update Tracker Worker]
    B -- Suggestion Settings --> D[Update Suggestion Worker]
    B -- Sync Settings --> E[Update Sync Schedule]
    C --> F{IsEnabled?}
    D --> F
    F -- Yes --> G[Scheduler.schedule]
    F -- No --> H[Scheduler.unschedule]
    G --> I[WorkManager Enqueue]
    H --> J[WorkManager Cancel]
```

This flow ensures that background tasks only consume resources when enabled by the user.
Sources: [app/src/main/kotlin/org/koitharu/kotatsu/settings/work/WorkScheduleManager.kt:22-42](app/src/main/kotlin/org/koitharu/kotatsu/settings/work/WorkScheduleManager.kt#L22-L42)

## Periodic Content Suggestions

The `SuggestionsWorker` runs periodically to analyze user reading history and favorites to generate local recommendations. It is configured to run every 6 hours by default.

### Worker Constraints and Execution

The worker enforces several constraints before execution:
- **Network Type**: Can be restricted to Wi-Fi only via `settings.isSuggestionsWiFiOnly`.
- **Battery**: Requires the battery level to be not low.
- **Backoff**: Uses a linear backoff policy of 1 hour in case of failure.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/suggestions/ui/SuggestionsWorker.kt:394-406](app/src/main/kotlin/org/koitharu/kotatsu/suggestions/ui/SuggestionsWorker.kt#L394-L406)

### Suggestion Generation Process

The worker follows a multi-step pipeline to provide relevant suggestions without sending data to external servers:

1.  **Seed Selection**: Aggregates history and favorites, filtering out "dropped" series or NSFW content based on user settings.
2.  **Tag Analysis**: Computes distinctive tags using rarity statistics.
3.  **Source Retrieval**: Fetches content from enabled manga sources matching the computed tags.
4.  **Ranking & Diversification**: Re-ranks results based on personalized relevance scores and ensures variety in the final list.
5.  **Notification**: If new high-relevance suggestions are found, it triggers a system notification.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/suggestions/ui/SuggestionsWorker.kt:151-224](app/src/main/kotlin/org/koitharu/kotatsu/suggestions/ui/SuggestionsWorker.kt#L151-L224)

## Image Optimization Scheduling

Unlike periodic workers, image optimization tasks are typically user-initiated and managed via `OptimizeScheduler`. These tasks process downloaded manga archives to save space or improve reader performance.

### Task Management

The scheduler manages a state machine for optimization tasks stored in the `OptimizeTaskEntity`.

```mermaid
stateDiagram-v2
    [*] --> QUEUED: User Enqueues
    QUEUED --> RUNNING: WorkManager Starts
    RUNNING --> DONE: Task Success
    RUNNING --> FAILED: Error Occurred
    RUNNING --> CANCELLED: User Cancels
    FAILED --> QUEUED: User Retries
    CANCELLED --> QUEUED: User Retries
    DONE --> [*]
```

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/local/ui/OptimizeScheduler.kt:121-135](app/src/main/kotlin/org/koitharu/kotatsu/local/ui/OptimizeScheduler.kt#L121-L135), [app/src/main/kotlin/org/koitharu/kotatsu/local/ui/OptimizeFlow.kt:111-125](app/src/main/kotlin/org/koitharu/kotatsu/local/ui/OptimizeFlow.kt#L111-L125)

### Implementation Details

- **Optimization Options**: Users can choose to split tall images and/or convert pages to WebP.
- **Deduplication**: The scheduler prevents stacking identical runs by checking for active tasks with the same `mangaId` and options.
- **Job Persistence**: Job metadata is written to a JSON file in the app's internal storage (`optimize_jobs` directory) to allow for resumptions.
- **Work Constraints**: Requires that storage space is not low.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/local/ui/OptimizeScheduler.kt:80-110](app/src/main/kotlin/org/koitharu/kotatsu/local/ui/OptimizeScheduler.kt#L80-L110), [app/src/main/kotlin/org/koitharu/kotatsu/local/ui/OptimizeFlow.kt:47-60](app/src/main/kotlin/org/koitharu/kotatsu/local/ui/OptimizeFlow.kt#L47-L60)

## Task Configuration Summary

The following table summarizes the scheduling parameters for primary background tasks.

| Task | Type | Default Frequency | Constraints |
| :--- | :--- | :--- | :--- |
| **Suggestions** | Periodic | 6 Hours | Connected (or Unmetered), Battery Not Low |
| **Updates Tracking** | Periodic | Variable | Network, Policy-based backoff |
| **Optimization** | One-Time | On Demand | Storage Not Low |
| **Local Cleanup** | One-Time | App Start | System Default |

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/suggestions/ui/SuggestionsWorker.kt:394-398](app/src/main/kotlin/org/koitharu/kotatsu/suggestions/ui/SuggestionsWorker.kt#L394-L398), [app/src/main/kotlin/org/koitharu/kotatsu/local/ui/OptimizeScheduler.kt:143-149](app/src/main/kotlin/org/koitharu/kotatsu/local/ui/OptimizeScheduler.kt#L143-L149), [app/src/main/kotlin/org/koitharu/kotatsu/settings/work/WorkScheduleManager.kt:45-55](app/src/main/kotlin/org/koitharu/kotatsu/settings/work/WorkScheduleManager.kt#L45-L55)

## Conclusion

Kotatsu Next utilizes a robust background scheduling system that balances feature functionality with device performance. By isolating task logic into discrete workers and managing their lifecycles through a central manager, the project ensures reliable content updates and maintenance while adhering to Android's power management guidelines.
