---
title: "Debugging & Logging Tools"
wiki_page_id: "page-debugging-logging"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [app/src/main/kotlin/org/koitharu/kotatsu/core/util/AcraScreenLogger.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/util/AcraScreenLogger.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/settings/LoggerSettingsFragment.kt](app/src/main/kotlin/org/koitharu/kotatsu/settings/LoggerSettingsFragment.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/util/AcraCoroutineErrorHandler.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/util/AcraCoroutineErrorHandler.kt)
- [CHANGELOG.md](CHANGELOG.md)
- [CHANGES.md](CHANGES.md)
- [app/src/main/res/values/strings.xml](app/src/main/res/values/strings.xml)
- [CREDITS.md](CREDITS.md)
</details>

# Debugging & Logging Tools

Debugging and logging tools in Kotatsu Next provide a multi-layered infrastructure for capturing, viewing, and reporting application behavior. The system centers on an in-app logger built on the Kermit library, complemented by ACRA (Application Crash Reports for Android) for error handling and specialized diagnostic tools for image decoding and background tasks. Sources: [CHANGELOG.md](CHANGELOG.md), [CREDITS.md](CREDITS.md)

These tools allow developers and users to diagnose issues without requiring root access or ADB. The system captures HTTP calls, activity lifecycles, database operations, and native image pipeline events while maintaining privacy through automatic redaction of sensitive data like tokens and cookies. Sources: [CHANGELOG.md](CHANGELOG.md), [app/src/main/res/values/strings.xml](app/src/main/res/values/strings.xml)

## Architecture and Core Logging

The logging system utilizes the Kermit library to manage log dispatching to various sinks, including a rolling file writer and a logcat writer. It remains inactive by default to conserve resources, only recording data when explicitly started by the user. Sources: [CHANGELOG.md](CHANGELOG.md), [CREDITS.md](CREDITS.md)

### Log Capture Modes
The logger supports two primary capture modes that define the depth of information gathered:

| Mode | Description |
| :--- | :--- |
| **Normal** | Records information, warning, and error lines. |
| **Full** | Records all events, including system log (logcat), HTTP calls, and activity lifecycles. |

Sources: [CHANGELOG.md](CHANGELOG.md), [app/src/main/res/values/strings.xml:972-975](app/src/main/res/values/strings.xml#L972-L975)

### Data Flow and Management
Logs are managed through rotating files (typically 3 files of 1-20 MB each) to prevent excessive storage use. The system employs a bounded queue for file writes, ensuring that slow disk I/O does not block the main application thread. Sources: [CHANGELOG.md](CHANGELOG.md)

```mermaid
flowchart TD
    A[App Events] --> B{Logger Active?}
    B -- No --> C[Ignore]
    B -- Yes --> D[Redactor]
    D --> E[Kermit Dispatcher]
    E --> F[Logcat Writer]
    E --> G[Bounded Queue]
    G --> H[Rolling File Writer]
    H --> I[Log Files 1-3]
```

The diagram shows the flow of log data from application events through redaction and dispatching to final storage in rotating log files. Sources: [CHANGELOG.md](CHANGELOG.md)

## In-App Log Viewer and UI Tools

Kotatsu Next includes an integrated viewer (Settings > Debug > Logger) that provides a live tail of current log sessions. Sources: [CHANGELOG.md](CHANGELOG.md)

### Viewer Features
* **Live Tail & Search**: View log entries in real-time with search capabilities, including exclusion filters (e.g., `-word`).
* **Filtering**: Filter entries by log level (Info, Warning, Error) or specific tags.
* **Session Management**: Review earlier sessions or clear current logs.
* **Markers**: Users can add manual markers to the log to highlight specific events during a debug session.
* **Export**: Share logs as a ZIP archive or copy specific lines to the clipboard.

Sources: [CHANGELOG.md](CHANGELOG.md), [app/src/main/res/values/strings.xml:978-1002](app/src/main/res/values/strings.xml#L978-L1002)

### Diagnostic Overlays
For real-time monitoring, the system provides optional UI overlays:
* **Logging Bubble**: A transparent floating circle that appears on all screens while the logger is active, providing one-tap access to the log viewer.
* **Runtime Stats**: An overlay showing Java/Native heap usage, PSS (App Memory), system memory, and image decoding performance.

Sources: [CHANGELOG.md](CHANGELOG.md), [CHANGES.md](CHANGES.md), [app/src/main/res/values/strings.xml:963-966](app/src/main/res/values/strings.xml#L963-L966)

## Specialized Logging Tags

The system categorizes events using specific tags to simplify filtering and analysis within the diagnostic tools.

| Tag | Component Monitored | Details Captured |
| :--- | :--- | :--- |
| `ui.nav` | Navigation | Screens and fragment transitions. |
| `source` | Manga Sources | Source calls and timing information. |
| `reader.page` | Reader | Page load events. |
| `img.load` | Image Loader | Messages from the Coil image loading library. |
| `settings` | Configuration | Changes to app settings (secret values are hidden). |
| `db` | Database | Open and create operations. |
| `ssiv` | Image Viewer | Native/Skia tile decodes, GPU warnings, and tile failures. |
| `watchdog` | UI Thread | Stack logs when the UI freezes for more than 2 seconds. |

Sources: [CHANGELOG.md](CHANGELOG.md), [CHANGES.md](CHANGES.md)

## Error Handling and Crash Reporting

The application handles critical failures using ACRA and custom Coroutine error handlers to ensure stability and gather crash data. Sources: [CREDITS.md](CREDITS.md), [app/src/main/kotlin/org/koitharu/kotatsu/core/util/AcraCoroutineErrorHandler.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/util/AcraCoroutineErrorHandler.kt)

### Crash Reporting Workflow
When an unhandled exception occurs, the system executes the following:
1. **Redaction**: URL credentials (e.g., `user:password@`) and sensitive tokens are masked.
2. **State Capture**: The system notes why the previous run ended (e.g., ANR, killed for memory).
3. **Flushing**: Current logs are flushed to the file system to ensure the trailing events of the crash are captured.
4. **User Notification**: A customized error report screen (AcraScreenLogger) prompts the user to send the report to developers.

Sources: [CHANGELOG.md](CHANGELOG.md), [app/src/main/kotlin/org/koitharu/kotatsu/core/util/AcraScreenLogger.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/util/AcraScreenLogger.kt)

```mermaid
sequenceDiagram
    participant App as App Lifecycle
    participant Handler as AcraCoroutineErrorHandler
    participant Redactor as Logger Redactor
    participant File as Log File
    participant UI as Error Screen

    App->>Handler: Uncaught Exception
    Handler->>Redactor: Process Exception Data
    Redactor-->>Handler: Redacted Trace
    Handler->>File: Flush Logs to Disk
    Handler->>UI: Launch Error Reporter
    UI->>File: Attach Logs
    UI->>App: Request Report Submission
```

The sequence diagram illustrates the process from an uncaught exception to the display of the error reporter UI, highlighting the redaction and flushing steps. Sources: [CHANGELOG.md](CHANGELOG.md), [app/src/main/kotlin/org/koitharu/kotatsu/core/util/AcraCoroutineErrorHandler.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/util/AcraCoroutineErrorHandler.kt)

## Privacy and Data Redaction

Security is integrated into the logging pipeline to prevent accidental exposure of user credentials in bug reports. Sources: [CHANGELOG.md](CHANGELOG.md)

* **URL Redaction**:URL strings that contain `user:password@` patterns are automatically masked.
* **Header Redaction**: Sensitive HTTP headers such as tokens, cookies, and session identifiers are masked.
* **Settings Masking**: When logging changes to application configurations, "secret" values are hidden.
* **Selective Redaction**: The redactor avoids masking words that merely contain "token" or "session" as substrings to maintain log legibility while protecting actual data.

Sources: [CHANGELOG.md](CHANGELOG.md), [app/src/main/res/values/strings.xml:956-960](app/src/main/res/values/strings.xml#L956-L960)

## Conclusion

The debugging and logging tools in Kotatsu Next provide a robust framework for identifying issues ranging from UI freezes to native image decoding errors. By leveraging Kermit for rolling logs and ACRA for crash reporting, the project enables efficient remote troubleshooting while strictly enforcing user privacy through automated data redaction. Sources: [CHANGELOG.md](CHANGELOG.md), [CREDITS.md](CREDITS.md)
