---
title: "Contributing Guidelines"
wiki_page_id: "page-contributing"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [CONTRIBUTING.md](CONTRIBUTING.md)
- [README.md](README.md)
- [CREDITS.md](CREDITS.md)
- [CHANGES.md](CHANGES.md)
- [config/aboutlibraries/libraries/com_github_ero_gamer_kotatsu_next_parsers.json](config/aboutlibraries/libraries/com_github_ero_gamer_kotatsu_next_parsers.json)
</details>

# Contributing Guidelines

Kotatsu Next is a free and open-source manga reader for Android. It is a fork of Kotatsu Redo that aims to preserve upstream functionality while introducing performance optimizations and new features. Contributions are welcome for bug fixes, feature implementations, and performance-oriented refactoring.

Sources: [README.md:27-29](README.md#L27-L29), [CONTRIBUTING.md:1-12](CONTRIBUTING.md#L1-L12)

## General Principles

Contributors must follow specific principles to ensure the project maintains its goals of performance and efficiency.

*  **Performance Priority:** Performance is a higher priority than source code aesthetics. If you must choose between "beautiful" code and faster execution, choose performance.
*  **Dependency Management:** Avoid adding new dependencies unless absolutely necessary. Keep the APK size small.
*  **Documentation:** Do not modify information files like `README.md` or `CREDITS.md` unless you are fixing typos.
*  **Tracking Changes:** You must track changes and dates within source files as required by the GPLv3 license.

Sources: [CONTRIBUTING.md:12-19](CONTRIBUTING.md#L12-L19), [README.md:128-131](README.md#L128-L131)

## Contribution Workflow

The project uses GitHub Issues to manage tasks. You must coordinate with the maintainers before starting significant work.

### Issue Assignment
If you want to fix a bug or implement a feature that is already listed on an issue card, assign the issue to yourself or leave a comment stating your intent.

### New Features
If you want to implement a feature that does not have an issue card, you must open a new issue or discussion first. This ensures the maintainers will accept the feature before you invest time in development.

### Manga Sources
Do not add manga sources directly to this repository. Refer to the [kotatsu-next-parsers](https://github.com/Ero-gamer/kotatsu-next-parsers) repository for adding or updating parsers.

Sources: [CONTRIBUTING.md:3-10](CONTRIBUTING.md#L3-L10), [config/aboutlibraries/libraries/com_github_ero_gamer_kotatsu_next_parsers.json:1-18](config/aboutlibraries/libraries/com_github_ero_gamer_kotatsu_next_parsers.json#L1-L18)

### Development Flow
The following flowchart illustrates the standard process for contributing to the repository:

```mermaid
flowchart TD
    Start[Identify Task] --> Type{Task Type?}
    Type -- Bug/Existing Feature --> IssueCard{Has Issue Card?}
    Type -- New Feature Idea --> Discussion[Open Discussion/Issue]
    Type -- New Manga Source --> ParsersRepo[Go to Parsers Repo]
    
    IssueCard -- Yes --> Assign[Assign to Yourself/Comment]
    IssueCard -- No --> Discussion
    
    Discussion --> Approval{Approved?}
    Approval -- Yes --> Code[Develop Code]
    Approval -- No --> End[Stop]
    
    Assign --> Code
    Code --> PR[Submit Pull Request]
    PR --> Review[Code Review]
    Review --> Merge[Merge to devel Branch]
```

This diagram shows the decision path for starting a contribution based on the task type.
Sources: [CONTRIBUTING.md:3-10](CONTRIBUTING.md#L3-L10)

## Technical Standards

### Tooling and Quality
The project utilizes specific tools for code quality and build automation that are not shipped with the final APK.

| Tool | Purpose | License |
| :--- | :--- | :--- |
| **ktlint** | Kotlin linting and formatting | MIT |
| **Spotless** | Code formatting enforcement | Apache-2.0 |
| **detekt** | Static code analysis for Kotlin | Apache-2.0 |
| **KSP** | Kotlin Symbol Processing | Apache-2.0 |

Sources: [CREDITS.md:60-66](CREDITS.md#L60-L66), [CHANGES.md:46-50](CHANGES.md#L46-L50)

### Build Configuration
The project is built using Kotlin 2.4.21 and Gradle 9.9.2. It targets Android 7.0+ (API level 24). Native components are built for `armeabi-v7a` and `arm64-v8a` architectures only.

Sources: [CHANGES.md:42-45](CHANGES.md#L42-L45), [CHANGES.md:104-106](CHANGES.md#L104-L106), [README.md:112](README.md#L112)

### Implementation Requirements
*  **Native Code:** Native link flags must include 16 KB page size, `--gc-sections`, and `--exclude-libs,ALL`.
*  **Database:** Database migrations must be handled correctly (e.g., updates to `page_stats` in v41 or `crop_borders` in v45).
*  **Image Pipeline:** Use the project's SSIV (Subsampling Scale Image View) fork for image decoding, which prioritizes `libjpeg-turbo` for JPEG files.

Sources: [CHANGES.md:15-18](CHANGES.md#L15-L18), [CHANGES.md:34-40](CHANGES.md#L34-L40), [CHANGES.md:79-80](CHANGES.md#L79-L80), [CHANGES.md:21-25](CHANGES.md#L21-L25)

## Licensing and Credits

Kotatsu Next is licensed under the **GNU GPLv3**. 

1.  **GPL Compliance:** Any modifications or software including GPL-licensed code must also be made available under the GPL.
2.  **Attribution:** You must maintain copyright and license notices for permissive licenses (Apache-2.0, MIT, BSD) used by dependencies.
3.  **Third-Party Credits:** The project maintains an "Open source licenses" screen (Settings > About) generated at build time using `AboutLibraries`. If you add a new dependency, you must keep the `config/aboutlibraries/` folder in sync.

Sources: [README.md:128-131](README.md#L128-L131), [CREDITS.md:3-10](CREDITS.md#L3-L10), [CHANGES.md:70-74](CHANGES.md#L70-L74)

## Summary

Contributing to Kotatsu Next requires a focus on performance and APK size optimization. Developers should coordinate through GitHub Issues, adhere to Kotlin coding standards enforced by ktlint and detekt, and ensure all work remains compliant with the GPLv3 license. Significant changes to the image pipeline or reader logic should be tested against the project's specific native codec implementations.
