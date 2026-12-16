---
title: "Setup & Build Instructions"
wiki_page_id: "page-setup-build"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [README.md](README.md)
- [CONTRIBUTING.md](CONTRIBUTING.md)
- [CHANGES.md](CHANGES.md)
- [CHANGELOG.md](CHANGELOG.md)
- [MEMORY.md](MEMORY.md)
- [CREDITS.md](CREDITS.md)
- [app/src/main/AndroidManifest.xml](app/src/main/AndroidManifest.xml)
</details>

# Setup & Build Instructions

This page describes the technical environment, requirements, and procedures for setting up and building the Kotatsu Next project. Individual developers must adhere to specific core principles and toolchain versions to ensure binary compatibility and performance optimizations.

Kotatsu Next is an Android application built using a multi-language stack involving Kotlin for the JVM/Android layer and Rust for high-performance native image codecs. The build system relies on Gradle with specialized plugins for dependency management, code quality enforcement, and native code integration.

Sources: [README.md:16-19](README.md#L16-L19), [CHANGES.md:55-60](CHANGES.md#L55-L60), [MEMORY.md:14-16](MEMORY.md#L14-L16)

## Environment Requirements

The following table lists the mandatory software versions and targets for the Kotatsu Next build environment.

| Component | Required Version / Target |
| :--- | :--- |
| Android Gradle Plugin (AGP) | 9.5.2 |
| Gradle | 9.9.2 |
| Kotlin | 2.4.21 |
| KSP | 2.3.13 |
| Hilt | 2.60.1 |
| Room | 2.8.5 (Modernization in progress) |
| Min SDK | 24 (Android 7.0+) |
| Target Architectures | `armeabi-v7a`, `arm64-v8a` |

Sources: [MEMORY.md:14-16](MEMORY.md#L14-L16), [CHANGES.md:55-58](CHANGES.md#L55-L58), [CHANGELOG.md:111-114](CHANGELOG.md#L111-L114), [CHANGELOG.md:169-170](CHANGELOG.md#L169-L170)

### Native Toolchain Requirements
To compile the high-performance image pipeline, your environment must include a functional Rust toolchain and the Android NDK.
*  **Rust Codecs**: The `ssivcodecs` (supporting JPEG XL, APNG) require `cargo` and the NDK.
*  **Mandatory Flag**: CI and release builds require `-Pssiv.rust.required=true` to ensure native codecs are included.
*  **Exclusions**: The project explicitly removes support for `x86` and `x86_64` ABIs to optimize APK size.

Sources: [CHANGES.md:46-48](CHANGES.md#L46-L48), [CHANGES.md:144-147](CHANGES.md#L144-L147), [CHANGELOG.md:49-51](CHANGELOG.md#L49-L51)

## Build Pipeline Architecture

The Kotatsu Next build process integrates standard Android compilation with a native Rust pipeline and automated code quality checks.

```mermaid
flowchart TD
    Start[Source Code] --> Quality[Code Quality Checks]
    subgraph Quality[Quality Control]
        direction TB
        QC1[Spotless / ktlint]
        QC2[detekt]
        QC3[cargo test]
    end
    Quality --> Build[Gradle Build Process]
    subgraph Build[Build Implementation]
        direction TB
        B1[Kotlin/JVM Compilation]
        B2[KSP / Hilt Processing]
        B3[Rust/Cargo Native Compilation]
    end
    B3 -->|libssivcodecs.so| B1
    Build --> Package[APK Packaging]
    Package --> Optimization[R8 / ProGuard]
    Optimization --> Output[Finished APK]
```

The diagram shows the sequence from source code through quality gates to the final optimized APK.

Sources: [CHANGES.md:61-63](CHANGES.md#L61-L63), [CHANGELOG.md:49-51](CHANGELOG.md#L49-L51), [MEMORY.md:10-12](MEMORY.md#L10-L12)

## Setup Procedures

### 1. Repository Initialization
Clone the repository and its necessary components. If you intend to add new manga sources, you must refer to the external [parsers repository](https://github.com/Ero-gamer/kotatsu-next-parsers).

Sources: [CONTRIBUTING.md:4-4](CONTRIBUTING.md#L4)

### 2. Code Quality Enforcement
Before submitting any changes, you must run the following Gradle tasks to ensure compliance with project standards:
*  `./gradlew spotlessCheck`: Validates code formatting via ktlint.
*  `./gradlew detekt`: Performs static analysis for Kotlin code.
*  `cargo test`: Validates native Rust logic within the `ssivcodecs` module.

Sources: [CHANGES.md:61-63](CHANGES.md#L61-L63), [MEMORY.md:10-12](MEMORY.md#L10-L12)

### 3. Compilation
Execute the standard Gradle assemble task. Note that the project utilizes a built-in Kotlin configuration where the `kotlin-android` plugin is not explicitly applied in the traditional manner.

```bash
./gradlew assembleDebug
```

For release builds, the process automatically incorporates baseline profiles recorded via GitHub workflows to improve startup performance.

Sources: [CHANGES.md:56-58](CHANGES.md#L56-L58), [CHANGELOG.md:57-59](CHANGELOG.md#L57-L59)

## Build Configuration Options

Developers can pass specific flags to the Gradle build to modify output behavior.

| Flag | Purpose | Default |
| :--- | :--- | :--- |
| `-Pssiv.legacyJni` | Determines if native libraries are stored compressed or uncompressed. | `true` (compressed) |
| `-Pssiv.rust.required` | Forces the build to fail if Rust toolchain/compilation fails. | `false` (in debug) |

Sources: [CHANGES.md:148-148](CHANGES.md#L148), [CHANGELOG.md:49-51](CHANGELOG.md#L49-L51)

## Key Constraints & Optimization Principles

When building and modifying Kotatsu Next, follow these architectural constraints:

1.  **Performance Priority**: Performance takes priority over source code aesthetics.
2.  **Dependency Control**: Avoid adding new dependencies to minimize APK size.
3.  **Memory Guards**: The build includes memory limits, such as a 16 MP (64 MB) cap for JPEG XL decoding and a 48 MB limit for animation files.
4.  **Native Link Flags**: The build applies specific link flags for security and size:
  *  16 KB page size support.
  *  `--gc-sections` and `--exclude-libs,ALL`.
  *  `--icf=safe` (Identical Code Folding).

Sources: [CONTRIBUTING.md:13-16](CONTRIBUTING.md#L13-L16), [CHANGES.md:151-153](CHANGES.md#L151-L153), [CHANGES.md:52-53](CHANGES.md#L52-L53)

## Troubleshooting the Build

If the build fails or produces an unexpected output, verify the following:
*  **Manifest Overrides**: The project uses `tools:overrideLibrary` for LeakCanary in debug builds to resolve `minSdk` mismatches. Ensure this is not modified for release builds.
*  **Codecs Availability**: If JPEG XL pages fail to render (showing a blank page or error), verify if `libssivcodecs` successfully loaded in the application logs.
*  **Resource Shrinking**: If release builds fail during R8 optimization, verify that `android.r8.optimizedResourceShrinking=false` is set in the build configuration to handle non-final IDs.

Sources: [app/src/main/AndroidManifest.xml:6-6](app/src/main/AndroidManifest.xml#L6), [CHANGELOG.md:45-47](CHANGELOG.md#L45-L47), [CHANGELOG.md:106-108](CHANGELOG.md#L106-L108)

Comprehensive setup and build of Kotatsu Next require careful synchronization between the Android Gradle environment and the Rust native toolchain. By following these instructions and maintaining the specified versions, you ensure the application utilizes its high-performance image pipeline and optimized memory management.
