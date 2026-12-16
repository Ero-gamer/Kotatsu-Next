---
title: "App Protection & Security"
wiki_page_id: "page-app-protection"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [app/src/main/kotlin/org/koitharu/kotatsu/main/ui/protect/ScreenshotPolicyHelper.kt](app/src/main/kotlin/org/koitharu/kotatsu/main/ui/protect/ScreenshotPolicyHelper.kt)
- [app/src/main/AndroidManifest.xml](app/src/main/AndroidManifest.xml)
- [app/src/main/res/values/strings.xml](app/src/main/res/values/strings.xml)
- [README.md](README.md)
- [CHANGES.md](CHANGES.md)
</details>

# App Protection & Security

App Protection & Security encompasses the mechanisms used to restrict access to the application and safeguard sensitive content from unauthorized viewing or capture. This system includes user authentication via passwords or biometrics, incognito browsing modes, and dynamic screenshot prevention policies.

The security infrastructure ensures that user privacy is maintained both at the application entry point and during the consumption of specific content types, such as NSFW (Not Safe For Work) material.

Sources: [README.md](README.md), [app/src/main/res/values/strings.xml](app/src/main/res/values/strings.xml)

## Application Locking

The application implements a protection layer that requires user verification before granting access to the main interface.

### Password and Biometric Protection
You can enable application protection in the settings to require a password upon starting Kotatsu. The system supports:
*  **Alpha-numeric Passwords**: Requires a minimum of 4 characters.
*  **Biometric Authentication**: Utilizes fingerprint or other biometric sensors if available on the device.

Sources: [app/src/main/res/values/strings.xml:135-142](app/src/main/res/values/strings.xml#L135-L142), [README.md](README.md)

### Implementation Components
The security flow is managed by specific activities and services defined in the manifest:
*  `ProtectActivity`: Handles the lock screen interface and password entry.
*  `ProtectSetupActivity`: Manages the initial configuration of protection settings.

Sources: [app/src/main/AndroidManifest.xml:230-236](app/src/main/AndroidManifest.xml#L230-L236)

## Screenshot & Screen Capture Policy

The `ScreenshotPolicyHelper` manages the ability to take screenshots or record the screen based on global settings and the nature of the content currently displayed.

### Security Levels
The application defines multiple policies for screen security:

| Policy | Behavior |
| :--- | :--- |
| `ALLOW` | Screenshots and recordings are permitted everywhere. |
| `BLOCK_NSFW` | Blocks capture specifically when NSFW content is active. |
| `BLOCK_ALL` | Always prevents screen capture across the entire app. |
| `BLOCK_INCOGNITO` | Blocks capture whenever Incognito Mode is active. |

Sources: [ScreenshotPolicyHelper.kt:25-41](ScreenshotPolicyHelper.kt#L25-L41), [strings.xml:240-243](strings.xml#L240-L243)

### Content-Aware Protection
The system uses the `FLAG_SECURE` window flag to prevent screen capture. This is applied dynamically based on the state of the `ContentContainer`.

```mermaid
flowchart TD
    Start[Activity Created] --> Observe[Observe Screenshot Policy]
    Observe --> CheckPolicy{Policy Type}
    
    CheckPolicy -- BLOCK_ALL --> SetSecure[Add FLAG_SECURE]
    CheckPolicy -- ALLOW --> ClearSecure[Clear FLAG_SECURE]
    
    CheckPolicy -- BLOCK_NSFW --> NSFW{Is Content NSFW?}
    NSFW -- Yes --> SetSecure
    NSFW -- No --> ClearSecure
    
    CheckPolicy -- BLOCK_INCOGNITO --> Incognito{Is Incognito On?}
    Incognito -- Yes --> SetSecure
    Incognito -- No --> ClearSecure
```

The diagram shows how `ScreenshotPolicyHelper` evaluates the active policy and content state to toggle the Android `FLAG_SECURE` window attribute.

Sources: [ScreenshotPolicyHelper.kt:23-50](ScreenshotPolicyHelper.kt#L23-L50)

## Privacy Modes

Privacy features allow you to browse and read manga without leaving traces in the device's history or external integrations.

### Incognito Mode
Incognito mode prevents the application from saving reading progress or history entries.
*  **Manual Toggle**: Can be enabled at any time by the user.
*  **Automatic for NSFW**: A specific setting allows the app to prompt for or automatically engage Incognito mode when opening NSFW content.
*  **Visual Indicators**: The UI displays hints when reading progress is not being saved.

Sources: [strings.xml:378-380](strings.xml#L378-L380), [strings.xml:963-965](strings.xml#L963-L965)

### Data Exclusion
The security system allows for the exclusion of sensitive content from various app features:
*  **History Exclusion**: NSFW manga can be configured to never appear in the history list.
*  **Shortcut Exclusion**: Prevents adult manga from appearing in Android long-press app icon shortcuts.
*  **Suggestion Filtering**: Option to filter out NSFW titles from the personalized recommendation engine.

Sources: [strings.xml:238](strings.xml#L238), [strings.xml:939-940](strings.xml#L939-L940), [CHANGES.md](CHANGES.md)

## Network Security

The application provides configurations to manage the security of data transmitted over the network.

### SSL and DNS Security
*  **SSL Verification**: Users can choose to ignore SSL errors if they encounter certificate issues, though the application warns this affects security.
*  **DNS over HTTPS (DoH)**: Supports secure DNS queries to prevent tracking or spoofing of manga source requests.

Sources: [strings.xml:304](strings.xml#L304), [strings.xml:830-832](strings.xml#L830-L832)

### CAPTCHA and Bot Protection
To maintain access to sources and bypass automated blocking, the app includes:
*  **Automatic Cloudflare Solver**: Background service to resolve Cloudflare challenges.
*  **Global Kill-switch**: Users can disable automatic solving globally in the Network settings.

Sources: [strings.xml:207-211](strings.xml#L207-L211), [CHANGES.md](CHANGES.md)

## Summary
The "App Protection & Security" module in Kotatsu-Next provides a multi-layered defense for user privacy. It combines standard entry-point security (Passwords/Biometrics) with advanced on-device privacy controls like dynamic screen capture blocking and granular NSFW content handling. These systems ensure that sensitive reading habits and data remain protected from both physical unauthorized access and digital capture.
