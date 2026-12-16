---
title: "Native Image Pipeline"
wiki_page_id: "page-native-image-pipeline"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [app/src/main/rust/ssivcodecs/src/lib.rs](app/src/main/rust/ssivcodecs/src/lib.rs)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/image/codecs/NativeCodecs.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/image/codecs/NativeCodecs.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/local/data/optimize/ImageOptimizer.kt](app/src/main/kotlin/org/koitharu/kotatsu/local/data/optimize/ImageOptimizer.kt)
- [README.md](README.md)
- [CHANGES.md](CHANGES.md)
- [CREDITS.md](CREDITS.md)
- [MEMORY.md](MEMORY.md)
</details>

# Native Image Pipeline

The Native Image Pipeline provides high-performance image decoding and optimization using native C++ and Rust libraries. It replaces standard Android decoders with optimized alternatives like `libjpeg-turbo` for JPEG files and specialized Rust crates for modern formats like JPEG XL and animated PNG (APNG).

This system improves decoding speed, reduces memory consumption on low-end devices, and enables advanced features such as on-the-fly image splitting and WebP conversion. Sources: [README.md](README.md), [CHANGES.md](CHANGES.md)

## Core Architecture

The pipeline consists of a Kotlin JNI surface that communicates with a native library named `libssivcodecs.so`. This library encapsulates various decoders written in Rust and vendored C/C++ dependencies.

```mermaid
flowchart TD
    A[Image Loader] --> B{Format Check}
    B -- JPEG --> C[libjpeg-turbo]
    B -- JPEG XL --> D[jxl-oxide Rust]
    B -- APNG/PNG --> E[png Rust]
    B -- GIF --> F[gif Rust]
    B -- AVIF --> G[libavif]
    C & D & E & F & G --> H[Native Surface / JNI]
    H --> I[Android Bitmap]
```

The diagram above shows the routing of different image formats through specialized native decoders to produce Android Bitmaps. Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/image/codecs/NativeCodecs.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/image/codecs/NativeCodecs.kt), [app/src/main/rust/ssivcodecs/src/lib.rs](app/src/main/rust/ssivcodecs/src/lib.rs)

### Native Codecs Interface
The `NativeCodecs` object serves as the JNI entry point. It manages the loading of native shared libraries, selecting between `ssivcodecs_neon` (for ARM NEON-capable CPUs) and `ssivcodecs` (baseline). Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/image/codecs/NativeCodecs.kt:33-40](app/src/main/kotlin/org/koitharu/kotatsu/core/image/codecs/NativeCodecs.kt#L33-L40)

| Function | Purpose |
| :--- | :--- |
| `nativeOpen` | Opens a file descriptor at a specific offset/length and returns a native handle. |
| `nativeInfo` | Retrieves format, dimensions, frame count, and alpha information. |
| `nativeDecode` | Decodes a specific region and frame into a provided Android `Bitmap`. |
| `nativeClose` | Releases native resources associated with the handle. |
Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/image/codecs/NativeCodecs.kt:56-83](app/src/main/kotlin/org/koitharu/kotatsu/core/image/codecs/NativeCodecs.kt#L56-L83)

## Native Decoders

The pipeline leverages several high-performance libraries to handle specific image formats.

### JPEG and libjpeg-turbo
The pipeline replaces the default JPEG decoder with `libjpeg-turbo 3.2.1`. This decoder is 2x to 6x faster than standard decoders and supports error-free decoding of large "long strip" images exceeding 10,000x5,000 resolution. It also supports tiled JPEG decoding to save RAM. Sources: [README.md](README.md), [CHANGES.md](CHANGES.md), [CREDITS.md](CREDITS.md)

### Rust-based Decoders (`ssivcodecs`)
The `ssivcodecs` Rust crate provides modern format support:
*  **JPEG XL (JXL):** Handled by `jxl-oxide`. It includes support for wide-gamut JXL (e.g., Display P3) with automatic conversion to sRGB. Sources: [CHANGES.md](CHANGES.md), [CREDITS.md](CREDITS.md)
*  **Animated PNG (APNG):** Handled by the `png` crate. Sources: [app/src/main/rust/ssivcodecs/src/lib.rs:11](app/src/main/rust/ssivcodecs/src/lib.rs#L11), [CREDITS.md](CREDITS.md)
*  **GIF:** Handled by the `gif` crate. Sources: [app/src/main/rust/ssivcodecs/src/lib.rs:14](app/src/main/rust/ssivcodecs/src/lib.rs#L14)

### Native Logic and Safety
The native layer implements several guards to maintain system stability:
*  **Decode Limits:** Bitmaps for JPEG XL are downsampled to never exceed 16 MP (64 MB). Sources: [CHANGES.md](CHANGES.md)
*  **Animation Guards:** Animations from files larger than 48 MB are not played; only the static first frame is shown. Sources: [CHANGES.md](CHANGES.md)
*  **Thread Clamp:** Native decoding is restricted to 1-2 threads to avoid exhausting system resources. Sources: [CHANGES.md](CHANGES.md)

## Image Optimization Pipeline

The `ImageOptimizer` module performs background maintenance on downloaded CBZ files to improve reading performance and save storage space. Sources: [app/src/main/kotlin/org/koitharu/kotatsu/local/data/optimize/ImageOptimizer.kt](app/src/main/kotlin/org/koitharu/kotatsu/local/data/optimize/ImageOptimizer.kt)

### Optimization Procedures
1.  **Tall Image Splitting:** Detects "long strip" images (height > 3x width) and cuts them into multiple WebP pages to ensure smooth scrolling and stable memory usage. Sources: [README.md](README.md), [CHANGES.md](CHANGES.md)
2.  **WebP Conversion:** Converts JPEG, PNG, AVIF, and JXL pages to WebP. It uses an "auto quality" policy where re-encoded pages attempt to match the source quality detected in the file header. Sources: [CHANGES.md](CHANGES.md), [app/src/main/kotlin/org/koitharu/kotatsu/local/data/optimize/ImageOptimizer.kt:145-170](app/src/main/kotlin/org/koitharu/kotatsu/local/data/optimize/ImageOptimizer.kt#L145-L170)

```mermaid
sequenceDiagram
    participant IO as ImageOptimizer
    participant ZF as ZipFile
    participant WC as WebpEncoding
    participant ZO as ZipOutput

    IO->>ZF: Open original CBZ
    IO->>IO: Plan optimization (Split/Convert)
    loop Every Entry
        IO->>WC: Estimate source quality
        IO->>IO: Process image (Native WebP Encoder)
        IO->>ZO: Write new entry to .opt.tmp
    end
    IO->>ZF: Verify entry count
    IO->>IO: Rename .opt.tmp over original
```

The sequence above illustrates the atomic rewrite process used to optimize CBZ archives without risk of data loss. Sources: [app/src/main/kotlin/org/koitharu/kotatsu/local/data/optimize/ImageOptimizer.kt:100-200](app/src/main/kotlin/org/koitharu/kotatsu/local/data/optimize/ImageOptimizer.kt#L100-L200)

## Performance and Memory Management

The pipeline is optimized for devices with limited resources (2 GB RAM or less).

*  **Cheap Region Decoding:** The system identifies formats that lack "cheap" region decoding (WebP, PNG, AVIF, GIF). For these formats, tile prefetch is skipped to save RAM. Sources: [README.md](README.md), [CHANGES.md](CHANGES.md)
*  **Memory Saver Mode:** Limits prefetch and decoding sizes and disables animation autoplay when active. Sources: [app/src/main/res/values/strings.xml](app/src/main/res/values/strings.xml)
*  **ABI Filtering:** Only `armeabi-v7a` and `arm64-v8a` are built and packaged to reduce APK size. Sources: [CHANGES.md](CHANGES.md), [MEMORY.md](MEMORY.md)

## Summary

The Native Image Pipeline is a critical component of Kotatsu Next that ensures high-performance rendering of manga and webtoons. By combining optimized C++ decoders with modern Rust libraries, it provides a stable and efficient way to handle diverse image formats while providing unique features like automated long-strip splitting and intelligent WebP re-encoding. Sources: [README.md](README.md), [CHANGES.md](CHANGES.md)
