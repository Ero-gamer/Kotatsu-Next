---
title: "Backup & Restore System"
wiki_page_id: "page-backup-restore"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [app/src/main/kotlin/org/koitharu/kotatsu/backups/domain/AppBackupAgent.kt](app/src/main/kotlin/org/koitharu/kotatsu/backups/domain/AppBackupAgent.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/backups/data/BackupRepository.kt](app/src/main/kotlin/org/koitharu/kotatsu/backups/data/BackupRepository.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/backups/ui/restore/RestoreViewModel.kt](app/src/main/kotlin/org/koitharu/kotatsu/backups/ui/restore/RestoreViewModel.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/backups/ui/restore/RestoreService.kt](app/src/main/kotlin/org/koitharu/kotatsu/backups/ui/restore/RestoreService.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/backups/ui/backup/BackupViewModel.kt](app/src/main/kotlin/org/koitharu/kotatsu/backups/ui/backup/BackupViewModel.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/backups/domain/BackupUtils.kt](app/src/main/kotlin/org/koitharu/kotatsu/backups/domain/BackupUtils.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/backups/ui/periodical/PeriodicalBackupSettingsViewModel.kt](app/src/main/kotlin/org/koitharu/kotatsu/backups/ui/periodical/PeriodicalBackupSettingsViewModel.kt)
</details>

# Backup & Restore System

The Backup & Restore System manages the preservation and recovery of user data, including reading history, favorites, app settings, and manga source configurations. It uses a compressed ZIP format containing JSON-serialized data to store different sections of the application state. The system supports manual backups, scheduled periodical backups, and integration with external platforms like Telegram for off-device storage.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/backups/data/BackupRepository.kt](app/src/main/kotlin/org/koitharu/kotatsu/backups/data/BackupRepository.kt), [README.md:52-54](README.md#L52-L54)

## System Architecture

The architecture follows a repository-based pattern where `BackupRepository` serves as the central logic engine. It interacts with the `MangaDatabase`, `AppSettings`, and other specialized repositories to aggregate data into a unified backup file.

### Data Flow Overview

The following diagram illustrates the flow of data from internal storage to a backup archive and back to the system during a restore operation.

```mermaid
graph TD
    subgraph Kotatsu_App
        A[Manga Database]
        B[App Settings]
        C[Source Settings]
        D[Saved Filters]
    end
    
    subgraph Backup_Engine
        E[BackupRepository]
        F[AppBackupAgent]
    end
    
    subgraph Storage
        G[ZIP Backup File]
    end
    
    A --> E
    B --> E
    C --> E
    D --> E
    E -- "Serialize to JSON/ZIP" --> G
    G -- "Deserialize" --> E
    E --> A
    E --> B
    E --> C
    E --> D
    F -- "System-level Backup" --> G
```

The diagram shows how `BackupRepository` aggregates various data sources into a single storage format.
Sources: [app/src/main/kotlin/org/koitharu/kotatsu/backups/data/BackupRepository.kt:56-150](app/src/main/kotlin/org/koitharu/kotatsu/backups/data/BackupRepository.kt#L56-L150), [app/src/main/kotlin/org/koitharu/kotatsu/backups/domain/AppBackupAgent.kt:55-66](app/src/main/kotlin/org/koitharu/kotatsu/backups/domain/AppBackupAgent.kt#L55-L66)

## Data Components & Sections

The backup system is modular, organized into `BackupSection` entries. This modularity allows users to selectively restore specific data types, such as favorites without overriding local history.

| Section | Description | Data Type |
| :--- | :--- | :--- |
| `INDEX` | Metadata about the backup (e.g., creation date) | JSON Object |
| `HISTORY` | User reading progress and last read chapters | JSON Array |
| `CATEGORIES` | Custom user-defined folders for manga | JSON Array |
| `FAVOURITES` | Manga titles marked as favorites | JSON Array |
| `SETTINGS` | Global application preferences | JSON Map |
| `SOURCE_SETTINGS` | Per-source configurations (excluding Cloudflare UA) | JSON Array |
| `MANGA_PREFS` | Per-manga reader configurations | JSON Array |
| `FEED` | Updates feed and track logs | JSON Array |

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/backups/data/BackupRepository.kt:66-152](app/src/main/kotlin/org/koitharu/kotatsu/backups/data/BackupRepository.kt#L66-L152), [app/src/main/kotlin/org/koitharu/kotatsu/backups/ui/restore/RestoreViewModel.kt:105-117](app/src/main/kotlin/org/koitharu/kotatsu/backups/ui/restore/RestoreViewModel.kt#L105-L117)

## Backup Process

The backup process uses a `ZipOutputStream` to create an encrypted or compressed archive.

1.  **Initialization**: `BackupViewModel` creates a `ZipOutputStream` using the `BEST_COMPRESSION` level.
2.  **Serialization**: `BackupRepository` iterates through `BackupSection` entries.
3.  **Writing**: Data is fetched from Room DAOs or Shared Preferences, serialized via `kotlinx.serialization`, and written as separate JSON files within the ZIP.
4.  **Progress Tracking**: The system emits `Progress` updates to the UI, tracking the completion of each section.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/backups/ui/backup/BackupViewModel.kt:33-41](app/src/main/kotlin/org/koitharu/kotatsu/backups/ui/backup/BackupViewModel.kt#L33-L41), [app/src/main/kotlin/org/koitharu/kotatsu/backups/data/BackupRepository.kt:156-177](app/src/main/kotlin/org/koitharu/kotatsu/backups/data/BackupRepository.kt#L156-L177)

```mermaid
sequenceDiagram
    participant UI as Backup UI
    participant VM as BackupViewModel
    participant Repo as BackupRepository
    participant DB as MangaDatabase
    
    UI->>VM: Start Backup
    VM->>Repo: createBackup(output, progress)
    activate Repo
    Repo->>Repo: Write INDEX
    Repo->>DB: Dump History
    DB-->>Repo: List<History>
    Repo->>Repo: Write HISTORY.json to ZIP
    Repo-->>VM: Emit Progress
    deactivate Repo
    VM-->>UI: Update Progress Bar
```

The sequence diagram details the interaction between the UI and data layers during backup generation.
Sources: [app/src/main/kotlin/org/koitharu/kotatsu/backups/ui/backup/BackupViewModel.kt:33-41](app/src/main/kotlin/org/koitharu/kotatsu/backups/ui/backup/BackupViewModel.kt#L33-L41), [app/src/main/kotlin/org/koitharu/kotatsu/backups/data/BackupRepository.kt:66-80](app/src/main/kotlin/org/koitharu/kotatsu/backups/data/BackupRepository.kt#L66-L80)

## Restore Process

Restoration is handled by `RestoreService` to ensure background completion even if the UI is closed.

1.  **Validation**: `RestoreViewModel` opens the URI and reads the `INDEX` to display the backup date and available sections.
2.  **Selection**: The user selects specific sections (e.g., only Favorites). The system validates selection; for example, Favorites cannot be restored without Categories.
3.  **Execution**: `RestoreService` starts a foreground task, acquires a partial wake lock, and invokes `repository.restoreBackup`.
4.  **Database Integration**: The repository uses `upsert` operations within Room transactions to merge backup data with existing local data.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/backups/ui/restore/RestoreViewModel.kt:50-74](app/src/main/kotlin/org/koitharu/kotatsu/backups/ui/restore/RestoreViewModel.kt#L50-L74), [app/src/main/kotlin/org/koitharu/kotatsu/backups/ui/restore/RestoreService.kt:47-75](app/src/main/kotlin/org/koitharu/kotatsu/backups/ui/restore/RestoreService.kt#L47-L75), [app/src/main/kotlin/org/koitharu/kotatsu/backups/data/BackupRepository.kt:182-273](app/src/main/kotlin/org/koitharu/kotatsu/backups/data/BackupRepository.kt#L182-L273)

## Periodical & Automated Backups

The system includes a `PeriodicalBackupService` for automated data safety.

-  **Output Directory**: Users can select a custom directory via `OpenDocumentTreeHelper` which grants persistable URI permissions.
-  **Frequency**: Configurable via `AppSettings`, supporting intervals such as every 6 hours or once per month.
-  **Telegram Integration**: The `TelegramBackupUploader` allows sending backup files to a specific Telegram chat ID. It validates API connectivity via `sendTestMessage`.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/backups/ui/periodical/PeriodicalBackupSettingsViewModel.kt:36-47](app/src/main/kotlin/org/koitharu/kotatsu/backups/ui/periodical/PeriodicalBackupSettingsViewModel.kt#L36-L47), [app/src/main/kotlin/org/koitharu/kotatsu/backups/ui/periodical/PeriodicalBackupSettingsFragment.kt:70-76](app/src/main/kotlin/org/koitharu/kotatsu/backups/ui/periodical/PeriodicalBackupSettingsFragment.kt#L70-L76), [app/src/main/res/values/strings.xml:655-665](app/src/main/res/values/strings.xml#L655-L665)

## File Management & Utilities

`BackupUtils` provides standardized file naming and path resolution.

-  **File Naming**: Generated filenames follow the pattern `kotatsu_yyyyMMdd-HHmm.bk.zip`.
-  **Temp Storage**: Backups are initially created in a temporary file within the app's internal backup directory before being moved to the final destination.
-  **Old Backup Cleanup**: The system supports automatic deletion of old backups based on a user-defined maximum count to save storage space.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/backups/domain/BackupUtils.kt:16-43](app/src/main/kotlin/org/koitharu/kotatsu/backups/domain/BackupUtils.kt#L16-L43), [app/src/main/res/values/strings.xml:710-713](app/src/main/res/values/strings.xml#L710-L713)

## Summary

The Kotatsu Next Backup & Restore system provides a comprehensive safety net for user data. By utilizing independent JSON sections within a compressed archive, it ensures flexible restoration. The inclusion of periodical backups and Telegram integration extends data security beyond the local device hardware.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/backups/data/BackupRepository.kt:29-54](app/src/main/kotlin/org/koitharu/kotatsu/backups/data/BackupRepository.kt#L29-L54), [README.md:52-54](README.md#L52-L54)
