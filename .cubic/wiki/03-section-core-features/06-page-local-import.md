---
title: "Local Import & PDF to CBZ"
wiki_page_id: "page-local-import"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [app/src/main/kotlin/org/koitharu/kotatsu/local/data/importer/SingleMangaImporter.kt](app/src/main/kotlin/org/koitharu/kotatsu/local/data/importer/SingleMangaImporter.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/local/data/input/LocalMangaParser.kt](app/src/main/kotlin/org/koitharu/kotatsu/local/data/input/LocalMangaParser.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/local/data/MangaIndex.kt](app/src/main/kotlin/org/koitharu/kotatsu/local/data/MangaIndex.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/local/data/LocalMangaRepository.kt](app/src/main/kotlin/org/koitharu/kotatsu/local/data/LocalMangaRepository.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/local/data/output/LocalMangaZipOutput.kt](app/src/main/kotlin/org/koitharu/kotatsu/local/data/output/LocalMangaZipOutput.kt)
- [README.md](README.md)
- [CHANGES.md](CHANGES.md)
</details>

# Local Import & PDF to CBZ

The Local Import system handles the ingestion of external manga content into the application's local library. It supports single files (archives), directories containing image sequences or sub-archives, and PDF documents. PDF documents undergo a conversion process where pages are rendered and stored in a Comic Book Zip (CBZ) format.

Sources: [README.md:58-60](README.md#L58-L60), [SingleMangaImporter.kt:37-44](SingleMangaImporter.kt#L37-L44)

## Manga Import Architecture

The `SingleMangaImporter` class coordinates the import logic. It determines the source type based on the provided `Uri` and delegates to specific import methods for files, directories, or PDF-specific logic.

### Import Process Flow

The following diagram illustrates the decision logic when a user initiates an import:

```mermaid
flowchart TD
    Start[User selects Uri] --> IsDir{Is Directory?}
    IsDir -- Yes --> ImportDir[importDirectory]
    IsDir -- No --> GetExt[Resolve File Extension]
    GetExt --> IsPdf{Is .pdf?}
    IsPdf -- Yes --> ImportPdf[importPdf]
    IsPdf -- No --> IsZip{Is .zip/.cbz?}
    IsZip -- Yes --> ImportFile[importFile]
    IsZip -- No --> Error[Throw UnsupportedFileException]
    
    ImportDir --> Notify[Emit LocalStorageChanges]
    ImportPdf --> Notify
    ImportFile --> Notify
    Notify --> End[Return LocalManga]
```

The system distinguishes between tree Uris (directories) and single file Uris to apply the appropriate copy or conversion strategy. 
Sources: [SingleMangaImporter.kt:37-44](SingleMangaImporter.kt#L37-L44), [SingleMangaImporter.kt:48-52](SingleMangaImporter.kt#L48-L52)

## PDF to CBZ Conversion

PDF import is a specialized feature of Kotatsu Next. When you select a PDF, the system converts it into a `.cbz` archive.

*  **Rendering:** PDF pages are rendered and stored as WebP images.
*  **Quality:** The WebP quality is derived from JPEGs embedded within the PDF; it defaults to quality 90 if the source quality is unknown.
*  **Safety:** The system writes to a `.tmp` file first. If the import is cancelled or fails, the partial file is deleted, ensuring no truncated archives remain in the library.

Sources: [README.md:58-60](README.md#L58-L60), [CHANGES.md:51-51](CHANGES.md#L51), [SingleMangaImporter.kt:76-88](SingleMangaImporter.kt#L76-L88)

### PDF Import Sequence

The sequence below describes the interaction between the importer and the converter:

```mermaid
sequenceDiagram
    participant U as User/UI
    participant I as SingleMangaImporter
    participant C as PdfToCbzConverter
    participant P as LocalMangaParser

    U->>I: import(pdf_uri)
    I->>I: Generate safe title and .tmp path
    I->>C: convert(uri, tmp_file, onProgress)
    Note over C: Renders PDF pages to WebP
    C-->>I: Conversion Complete
    I->>I: renameReplacing(.tmp to .cbz)
    I->>P: getManga(withDetails=false)
    P-->>I: LocalManga object
    I-->>U: Return result
```

Sources: [SingleMangaImporter.kt:76-88](SingleMangaImporter.kt#L76-L88)

## Archive and Directory Handling

The importer treats standard archives (`.zip`, `.cbz`) and directories differently based on their structure.

| Format | Action | Target Location |
| :--- | :--- | :--- |
| **ZIP / CBZ** | Direct copy of the archive file. | `getDefaultWriteableDir()` |
| **Directory** | Recursive copy of all files and subdirectories. | New subfolder in `getDefaultWriteableDir()` |
| **PDF** | Conversion to CBZ containing WebP images. | `getDefaultWriteableDir()` |

Sources: [SingleMangaImporter.kt:53-73](SingleMangaImporter.kt#L53-L73), [SingleMangaImporter.kt:90-112](SingleMangaImporter.kt#L90-L112)

### Security and Integrity
*  **File Naming:** The system uses `File(name).name` to sanitize names and prevents directory traversal by rejecting names like `.` or `..`. 
*  **Atomic Operations:** Files are copied to a `.tmp` extension first and then renamed using `renameReplacing` once the operation succeeds. This prevents the library from containing corrupted or incomplete files due to crashes or cancellations.

Sources: [SingleMangaImporter.kt:58-71](SingleMangaImporter.kt#L58-L71), [SingleMangaImporter.kt:81-86](SingleMangaImporter.kt#L81-L86)

## Local Manga Parsing

Once imported, the `LocalMangaParser` analyzes the file or directory to generate a `LocalManga` object. It looks for an optional `index.json` file to retrieve metadata.

*  **Metadata:** If `index.json` exists, the parser loads the `Manga` model, including title, author, and chapter mappings.
*  **Fallback:** If no index exists, the parser generates a title from the file/folder name and treats the images or sub-folders as chapters.
*  **Sorting:** Files are sorted using an `AlphanumComparator` to ensure pages and chapters appear in the correct numerical order.

Sources: [LocalMangaParser.kt:47-65](LocalMangaParser.kt#L47-L65), [LocalMangaParser.kt:90-104](LocalMangaParser.kt#L90-L104), [MangaIndex.kt:66-100](MangaIndex.kt#L66-L100)

### The MangaIndex Structure

The `MangaIndex` (stored as `index.json`) allows for rich metadata in local imports that standard file systems do not provide.

| Key | Description |
| :--- | :--- |
| `id` | Long integer unique identifier. |
| `title` | The display title of the manga. |
| `chapters` | A JSON object mapping chapter IDs to file names and entry patterns. |
| `cover_entry` | The relative path to the image file used as the cover. |
| `optimized` | Bitflags indicating if the archive has been processed (e.g., split tall images or WebP conversion). |

Sources: [MangaIndex.kt:151-175](MangaIndex.kt#L151-L175), [MangaIndex.kt:105-115](MangaIndex.kt#L105-L115)

## Conclusion

The Local Import system provides a robust mechanism for adding external content to Kotatsu Next. By utilizing temporary files and atomic renames, it ensures library integrity. The specialized PDF to CBZ pipeline allows users to read document-based manga with the same performance and feature set (such as page splitting and WebP optimization) as standard image-based archives.

Summary based on: [SingleMangaImporter.kt](SingleMangaImporter.kt), [LocalMangaParser.kt](LocalMangaParser.kt), [CHANGES.md](CHANGES.md)
