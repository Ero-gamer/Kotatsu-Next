---
title: "Material You UI & Theming"
wiki_page_id: "page-material-you-theming"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [README.md](README.md)
- [CHANGES.md](CHANGES.md)
- [app/src/main/res/values/themes.xml](app/src/main/res/values/themes.xml)
- [app/src/main/res/values/colors_kotatsu.xml](app/src/main/res/values/colors_kotatsu.xml)
- [app/src/main/res/values-night/colors_kotatsu.xml](app/src/main/res/values-night/colors_kotatsu.xml)
- [app/src/main/res/values/strings.xml](app/src/main/res/values/strings.xml)
- [app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt](app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt)
</details>

# Material You UI & Theming

Material You UI & Theming provides a modern, adaptive interface for Kotatsu Next, following Material Design 3 (M3) specifications. This system allows the application to adapt its color schemes dynamically based on user preferences or system settings, supporting dynamic color extraction on Android 12+ (API 31). Sources: [README.md](README.md), [CHANGELOG.md](CHANGELOG.md)

The architecture separates core UI logic from visual representation through extensive use of XML-based themes and color resources, supplemented by Kotlin-based UI controllers that handle dynamic elements like animated covers and blurred background effects. Sources: [app/src/main/res/values/themes.xml](app/src/main/res/values/themes.xml), [app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt:476-508](app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt#L476-L508)

## Theme Architecture

The application uses a hierarchical theme structure. The `Base.Theme.Kotatsu` serves as the foundation, inheriting from `Theme.Material3.DayNight.NoActionBar`. This base theme defines core color attributes, component styles, and custom view attributes. Sources: [app/src/main/res/values/themes.xml:5-103](app/src/main/res/values/themes.xml#L5-L103)

### Theme Hierarchy

```mermaid
graph TD
    M3[Theme.Material3.DayNight.NoActionBar] --> Base[Base.Theme.Kotatsu]
    Base --> Main[Theme.Kotatsu]
    Base --> CF[Theme.Kotatsu.CloudFlareHidden]
    Main --> Monet[ThemeOverlay.Kotatsu.Monet]
    Main --> Expressive[ThemeOverlay.Kotatsu.Expressive]
    Main --> Amoled[ThemeOverlay.Kotatsu.Amoled]
```

The diagram shows the inheritance relationship between the base Material 3 theme and Kotatsu-specific theme overrides. Sources: [app/src/main/res/values/themes.xml:5-139](app/src/main/res/values/themes.xml#L5-L139)

### Key Theme Components
The theme defines specific styles for internal components to ensure visual consistency:
*  **Manga Cards**: Custom styles for grid titles and covers (`mangaGridTitleStyle`, `mangaCoverTitleStyle`). Sources: [app/src/main/res/values/themes.xml:83-88](app/src/main/res/values/themes.xml#L83-L88)
*  **Dialogs**: Overrides for Alert, Bottom Sheet, and Side Sheet dialog themes. Sources: [app/src/main/res/values/themes.xml:67-70](app/src/main/res/values/themes.xml#L67-L70)
*  **Navigation**: Styles for floating navigation bars and progress indicators. Sources: [app/src/main/res/values/themes.xml:76-80](app/src/main/res/values/themes.xml#L76-L80), [CHANGES.md](CHANGES.md)

## Color Schemes & Dynamic Theming

Kotatsu Next supports multiple color schemes, including curated character-based themes and dynamic Material You colors.

### Predefined Color Schemes
The application includes several named themes inspired by various aesthetics:
| Theme Name | Description |
| :--- | :--- |
| Dynamic | Uses Android 12+ system-generated colors. |
| Expressive | High-contrast variant of the dynamic theme. |
| Monochrome | Grayscale-focused interface. |
| Character Themes | Specialized palettes such as Miku, Asuka, Mion, Rikka, Sakura, and Shana. |
| Tadami Themes | Includes Tokyo Night, Nord, Midnight Dusk, and others. |

Sources: [app/src/main/res/values/strings.xml:511-523](app/src/main/res/values/strings.xml#L511-L523), [app/src/main/res/values/strings.xml:960-985](app/src/main/res/values/strings.xml#L960-L985), [CHANGES.md](CHANGES.md)

### Dynamic Color Implementation
Dynamic colors are applied using `ThemeOverlay.Kotatsu.Monet`, which leverages `ThemeOverlay.Material3.DynamicColors`. This allows the UI to extract primary, secondary, and tertiary tones from the user's wallpaper. Sources: [app/src/main/res/values/themes.xml:112-115](app/src/main/res/values/themes.xml#L112-L115)

For users on older Android versions or those preferring static themes, the default `kotatsu_primary` color is set to `#0059C8` (Blue) in light mode and `#ABC7FF` in dark mode. Sources: [app/src/main/res/values/colors_kotatsu.xml:7](app/src/main/res/values/colors_kotatsu.xml#L7), [app/src/main/res/values-night/colors_kotatsu.xml:7](app/src/main/res/values-night/colors_kotatsu.xml#L7)

## Advanced UI Features

### Details Screen Visuals
The `DetailsActivity` implements complex visual effects to enhance the user experience:
1.  **Blurred Backgrounds**: The manga cover is used as a background element with a `RenderEffect` blur (API 31+) and a `GradientDrawable` overlay to ensure text readability. Sources: [app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt:476-508](app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt#L476-L508)
2.  **Animated Covers**: Support for animated manga covers on the details screen, which can be toggled in settings. Sources: [CHANGES.md](CHANGES.md), [app/src/main/res/values/strings.xml:432-435](app/src/main/res/values/strings.xml#L432-L435)
3.  **Transparent App Bar**: The activity uses a transparent status bar and toolbar to allow content to flow behind system UI elements. Sources: [app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt:510-514](app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt#L510-L514)

```mermaid
sequenceDiagram
    participant UI as "DetailsActivity"
    participant Coil as "Coil Image Loader"
    participant View as "ImageViewCoverBg"
    
    UI->>Coil: Request Cover Image
    Coil-->>UI: Return Bitmap
    UI->>View: Set Image
    Note over View: Apply RenderEffect.createBlurEffect (API 31+)
    Note over View: Apply GradientDrawable Foreground
```

This diagram illustrates the process of generating the adaptive blurred background for the details screen. Sources: [app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt:476-508](app/src/main/kotlin/org/koitharu/kotatsu/details/ui/DetailsActivity.kt#L476-L508)

### Reader Customization
The reader interface provides specific theming options to improve comfort:
*  **Color Overlays**: Amber (night), Sepia (paper), Red, Green, and Blue overlays with adjustable strength. Sources: [app/src/main/res/values/strings.xml:214-222](app/src/main/res/values/strings.xml#L214-L222)
*  **Color Correction**: Auto-contrast, auto-brightness, and auto-saturation filters that analyze page pixels to normalize reading conditions. Sources: [CHANGES.md](CHANGES.md)
*  **AMOLED Support**: A "Black" dark theme option that uses `#000000` for backgrounds to reduce power consumption on AMOLED screens. Sources: [app/src/main/res/values/strings.xml:234-235](app/src/main/res/values/strings.xml#L234-L235), [app/src/main/res/values/colors.xml:11](app/src/main/res/values/colors.xml#L11)

## User Configuration Options

Users can modify the UI appearance through various settings located in `Settings > Appearance`.

| Setting | Type | Description |
| :--- | :--- | :--- |
| `theme` | List | Choose between Light, Dark, or Follow system. |
| `black_dark_theme` | Toggle | Enables pure black backgrounds for AMOLED screens. |
| `color_theme` | List | Selects the specific color palette/scheme. |
| `manga_card_style` | List | Choice between Classic (title below) or Cover (title over artwork). |
| `font` | List | Selects the application-wide typeface (e.g., Google Sans, Inter, Fira Sans). |

Sources: [app/src/main/res/values/strings.xml:48-52](app/src/main/res/values/strings.xml#L48-L52), [app/src/main/res/values/strings.xml:511-514](app/src/main/res/values/strings.xml#L511-L514), [app/src/main/res/values/strings.xml:940-958](app/src/main/res/values/strings.xml#L940-L958)

Material You UI & Theming provides a highly customizable and adaptive visual framework. By integrating Material 3 principles with specialized features like character-based themes and real-time color correction for reader content, the project ensures a consistent yet personalizable experience across all supported Android versions.
