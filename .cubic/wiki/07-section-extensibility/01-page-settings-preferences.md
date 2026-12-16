---
title: "Settings & Preferences"
wiki_page_id: "page-settings-preferences"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [app/src/main/kotlin/org/koitharu/kotatsu/core/prefs/AppSettings.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/prefs/AppSettings.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/prefs/SourceSettings.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/prefs/SourceSettings.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/settings/RootSettingsFragment.kt](app/src/main/kotlin/org/koitharu/kotatsu/settings/RootSettingsFragment.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/settings/sources/SourceSettingsFragment.kt](app/src/main/kotlin/org/koitharu/kotatsu/settings/sources/SourceSettingsFragment.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/settings/about/AboutSettingsFragment.kt](app/src/main/kotlin/org/koitharu/kotatsu/settings/about/AboutSettingsFragment.kt)
- [app/src/main/res/xml/pref_appearance.xml](app/src/main/res/xml/pref_appearance.xml)
- [app/src/main/res/values/strings.xml](app/src/main/res/values/strings.xml)
</details>

# Settings & Preferences

The Settings and Preferences system manages the application's behavior, user interface appearance, and source-specific configurations. It uses a hybrid storage approach, primarily relying on MMKV for high-performance key-value storage while maintaining compatibility with the standard Android SharedPreferences API.

## Core Architecture

The system centers around the `AppSettings` class, which acts as a centralized facade for all global configuration keys. Per-source settings are isolated into individual storage files managed by the `SourceSettings` class.

### Component Relationship

The following diagram shows how preference storage is abstracted through the `AppSettings` facade to interact with the underlying MMKV storage.

```mermaid
flowchart TD
    User[User Interface] --> Fragments[Preference Fragments]
    Fragments --> DataStore[SharedPreferencesDataStore]
    DataStore --> AppSettings[AppSettings Class]
    AppSettings --> MMKV[MMKV Preferences]
    MMKV --> Disk[(Device Storage)]
    
    subgraph PerSource[Source Specific]
    SourceFrag[SourceSettingsFragment] --> SourceSettings[SourceSettings Class]
    SourceSettings --> SourceXML[Source XML/MMKV File]
    end
```

*Architecture showing the data flow from UI fragments through the AppSettings facade to persistence.*
Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/prefs/AppSettings.kt:47-53](app/src/main/kotlin/org/koitharu/kotatsu/core/prefs/AppSettings.kt#L47-L53), [app/src/main/kotlin/org/koitharu/kotatsu/core/prefs/SourceSettings.kt:19-22](app/src/main/kotlin/org/koitharu/kotatsu/core/prefs/SourceSettings.kt#L19-L22)

### Key Global Settings Summary

| Category | Key Configurations | Storage Type |
| :--- | :--- | :--- |
| **Appearance** | Theme (Dark/Light/AMOLED), Color Scheme, App Font, Grid Size | Global MMKV |
| **Reader** | Read Mode, Zoom Mode, Page Animation, Color Filters, Brightness | Global MMKV |
| **Network** | DNS over HTTPS, Proxy Settings, Image Proxy, SSL Bypass | Global MMKV |
| **Data** | Backup Frequency, Backup Directory, Sync Period | Global MMKV |
| **Security** | App Password, Biometric Protection | Device-Local |

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/prefs/AppSettings.kt:500-650](app/src/main/kotlin/org/koitharu/kotatsu/core/prefs/AppSettings.kt#L500-L650), [app/src/main/res/xml/pref_appearance.xml:4-20](app/src/main/res/xml/pref_appearance.xml#L4-L20)

## Preference Storage and Facades

### AppSettings Facade
`AppSettings` provides typed getters and setters for all application-wide preferences. It manages complex data types by converting them to primitives or enums for storage.

*  **Theme Management:** Supports system-following, light, and dark modes, with an additional "AMOLED" toggle for true black backgrounds. Sources: [AppSettings.kt:66-73](AppSettings.kt#L66-L73)
*  **Navigation Customization:** Users can reorder main navigation items and toggle the visibility of labels or floating navigation bars. Sources: [AppSettings.kt:88-115](AppSettings.kt#L88-L115)
*  **Safety Constraints:** Certain keys are marked as "Device-Local" (e.g., `KEY_LOCAL_STORAGE`, `KEY_APP_PASSWORD`) and are excluded from backups to ensure security and prevent path conflicts across devices. Sources: [AppSettings.kt:682-700](AppSettings.kt#L682-L700)

### SourceSettings Implementation
`SourceSettings` handles configurations unique to individual manga sources. Each source gets a dedicated preferences file where the filename is derived from the source name, replacing illegal characters like `/` with `$`.

```mermaid
sequenceDiagram
    participant P as Parser
    participant S as SourceSettings
    participant D as DomainValidator
    P->>S: get(ConfigKey.Domain)
    S->>D: isValidDomain(storedValue)
    D-->>S: Boolean
    S->>S: IDN.toASCII(storedValue)
    S-->>P: Punycode Domain String
```

*Sequence diagram for domain validation and retrieval in source-specific settings.*
Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/prefs/SourceSettings.kt:48-55](app/src/main/kotlin/org/koitharu/kotatsu/core/prefs/SourceSettings.kt#L48-L55)

## UI Implementation

Settings are organized into a hierarchical structure accessible through the `RootSettingsFragment`.

### Fragment Hierarchy

1.  **RootSettingsFragment:** Displays high-level categories (Appearance, Reader, Network, etc.) with summaries of current values. Sources: [app/src/main/kotlin/org/koitharu/kotatsu/settings/RootSettingsFragment.kt:22-30](app/src/main/kotlin/org/koitharu/kotatsu/settings/RootSettingsFragment.kt#L22-L30)
2.  **BasePreferenceFragment:** A base class that integrates with Dagger/Hilt for dependency injection and standardizes preference loading. Sources: [app/src/main/kotlin/org/koitharu/kotatsu/settings/sources/SourceSettingsFragment.kt:33](app/src/main/kotlin/org/koitharu/kotatsu/settings/sources/SourceSettingsFragment.kt#L33)
3.  **SourceSettingsFragment:** Provides per-source overrides, such as domain changes, login credentials, and CAPTCHA solving behavior. Sources: [app/src/main/kotlin/org/koitharu/kotatsu/settings/sources/SourceSettingsFragment.kt:48-60](app/src/main/kotlin/org/koitharu/kotatsu/settings/sources/SourceSettingsFragment.kt#L48-L60)

### Security and Privacy Settings
The application implements multiple layers of protection. `AppSettings` tracks whether biometric protection or a custom application password is active. The `screenshots_policy` allows users to block screenshots globally or specifically for NSFW content.
Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/prefs/AppSettings.kt:412-421](app/src/main/kotlin/org/koitharu/kotatsu/core/prefs/AppSettings.kt#L412-L421), [app/src/main/res/xml/pref_appearance.xml:173-181](app/src/main/res/xml/pref_appearance.xml#L173-L181)

## Source-Specific Logic

Sources often require custom headers or domain overrides to function.

*  **CloudFlare User-Agent:** The system stores a specific User-Agent that successfully solved a CloudFlare challenge to ensure subsequent requests remain consistent with the clearance cookie. Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/prefs/SourceSettings.kt:42-45](app/src/main/kotlin/org/koitharu/kotatsu/core/prefs/SourceSettings.kt#L42-L45)
*  **Domain Overrides:** Users can manually set a domain for a source. The system validates the input using `DomainValidator` and converts it to Punycode (ASCII) for network compatibility. Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/prefs/SourceSettings.kt:50-55](app/src/main/kotlin/org/koitharu/kotatsu/core/prefs/SourceSettings.kt#L50-L55)
*  **CAPTCHA Control:** Users can globally disable automatic CAPTCHA solving in `Network` settings. If the global kill-switch is on, per-source toggles are disabled in the UI. Sources: [app/src/main/kotlin/org/koitharu/kotatsu/settings/sources/SourceSettingsFragment.kt:182-194](app/src/main/kotlin/org/koitharu/kotatsu/settings/sources/SourceSettingsFragment.kt#L182-L194)

## Data Synchronization and Backups

The `AppSettings` class handles the normalization of imported preferences to ensure types (Float, Long, Int) remain consistent after JSON restoration.

```mermaid
flowchart TD
    Import[Imported Map] --> Filter{Is Key Local?}
    Filter -- Yes --> Skip[Ignore Key]
    Filter -- No --> TypeCheck{Current Type?}
    TypeCheck -- Float --> ConvF[Convert to Float]
    TypeCheck -- Long --> ConvL[Convert to Long]
    ConvF --> Upsert[Update Prefs]
    ConvL --> Upsert
```

*Logic flow for upserting preferences during a data restore operation.*
Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/prefs/AppSettings.kt:453-470](app/src/main/kotlin/org/koitharu/kotatsu/core/prefs/AppSettings.kt#L453-L470)

## Summary

The Settings & Preferences module provides a comprehensive configuration layer. By utilizing MMKV for persistence and `AppSettings` as a surgical facade, the system maintains high performance while offering granular control over the reader, user interface, and manga sources. The separation of global settings from source-specific overrides ensures that individual parser requirements do not conflict with application-wide user preferences.
