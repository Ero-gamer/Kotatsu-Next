package org.koitharu.kotatsu.local.data.input.epub

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.io.ByteArrayInputStream
import java.net.URLDecoder

/**
 * What the app needs to know about an EPUB that is a comic: its metadata and the pictures of its pages in reading
 * order, read from its package file (OPF). Real books are often incomplete, so everything is optional or empty when
 * the book does not say: [parse] never throws and returns what it could make out.
 */
class EpubPackage(
    val title: String?,
    val authors: List<String>,
    val description: String?,
    val tags: List<String>,
    /** Entry path of the cover image, if the book names one. */
    val coverPath: String?,
    /** Entry paths of the pictures of the pages, in reading order. */
    val pageImages: List<String>,
) {

    companion object {

        private const val CONTAINER_PATH = "META-INF/container.xml"

        /** Null only if there is no package file to read at all. */
        fun parse(entries: EpubEntries): EpubPackage? = try {
            parseImpl(entries)
        } catch (e: Exception) {
            null
        }

        private fun parseImpl(entries: EpubEntries): EpubPackage? {
            val allPaths = entries.paths().toHashSet()
            val opfPath = findOpfPath(entries, allPaths) ?: return null
            val opf = entries.readXml(opfPath) ?: return null
            val baseDir = opfPath.substringBeforeLast('/', "")

            val manifest = readManifest(opf, baseDir)
            val metaElements = opf.allElements.firstOrNull { it.localName() == "metadata" }
                ?.allElements.orEmpty()

            fun texts(name: String) = metaElements.filter { it.localName() == name }
                .map { it.text().trim() }
                .filter { it.isNotEmpty() }

            val coverPath = findCover(metaElements, manifest, allPaths)
            val spine = readSpine(opf, manifest, allPaths)
            var images = spine.mapNotNull { findPageImage(entries, it, allPaths) }.distinct()
            if (images.isEmpty()) {
                // No page document names a picture: a book that is a bare list of images
                images = manifest.values
                    .filter { it.mediaType.startsWith("image/") && it.path in allPaths && it.path != coverPath }
                    .map { it.path }
            }
            return EpubPackage(
                title = texts("title").firstOrNull(),
                authors = texts("creator").distinct(),
                description = metaElements.firstOrNull { it.localName() == "description" }
                    ?.let { Jsoup.parse(it.text()).text().trim() }?.takeIf { it.isNotEmpty() },
                tags = texts("subject").distinct(),
                coverPath = coverPath ?: manifest.values.firstOrNull {
                    it.mediaType.startsWith("image/") && it.path in allPaths
                }?.path,
                pageImages = images,
            )
        }

        /** From container.xml; a missing or broken one falls back to the shallowest `.opf` in the book. */
        private fun findOpfPath(entries: EpubEntries, allPaths: Set<String>): String? {
            val fromContainer = entries.readXml(CONTAINER_PATH)?.allElements
                ?.filter { it.localName() == "rootfile" }
                ?.sortedBy { if (it.attr("media-type").contains("oebps-package")) 0 else 1 }
                ?.map { resolveEntryPath("", it.attr("full-path")) }
                ?.firstOrNull { it != null && it in allPaths }
            return fromContainer ?: allPaths.filter { it.endsWith(".opf", ignoreCase = true) }
                .minWithOrNull(compareBy({ it.count { c -> c == '/' } }, { it }))
        }

        private class ManifestItem(
            val path: String,
            val mediaType: String,
            val properties: Set<String>,
        )

        /** In document order, by id. */
        private fun readManifest(opf: Document, baseDir: String): Map<String, ManifestItem> {
            val manifest = opf.allElements.firstOrNull { it.localName() == "manifest" } ?: return emptyMap()
            val result = LinkedHashMap<String, ManifestItem>()
            for (item in manifest.children()) {
                val id = item.attr("id")
                if (item.localName() != "item" || id.isEmpty()) continue
                val path = resolveEntryPath(baseDir, item.attr("href")) ?: continue
                result.putIfAbsent(
                    id,
                    ManifestItem(
                        path = path,
                        mediaType = item.attr("media-type").lowercase(),
                        properties = item.attr("properties").lowercase().split(' ').filter { it.isNotEmpty() }.toSet(),
                    ),
                )
            }
            return result
        }

        private fun findCover(
            metaElements: List<Element>,
            manifest: Map<String, ManifestItem>,
            allPaths: Set<String>,
        ): String? {
            val epub3 = manifest.values.firstOrNull { "cover-image" in it.properties }
            val epub2 = metaElements.firstOrNull { it.localName() == "meta" && it.attr("name") == "cover" }
                ?.attr("content")?.let { manifest[it] }
            // Some EPUB 2 books point the cover meta at a page that shows the image; only an image is a cover
            return listOfNotNull(epub3, epub2)
                .firstOrNull { it.mediaType.startsWith("image/") && it.path in allPaths }
                ?.path
        }

        /** The reading order, without the items the book marks as not part of it. */
        private fun readSpine(opf: Document, manifest: Map<String, ManifestItem>, allPaths: Set<String>): List<String> {
            val spine = opf.allElements.firstOrNull { it.localName() == "spine" } ?: return emptyList()
            val result = LinkedHashSet<String>()
            for (ref in spine.children()) {
                if (ref.localName() != "itemref" || ref.attr("linear").equals("no", ignoreCase = true)) continue
                val item = manifest[ref.attr("idref")] ?: continue
                if (item.path in allPaths) {
                    result.add(item.path)
                }
            }
            return result.toList()
        }

        /**
         * The picture a spine item shows. The item is itself a picture, or a page document whose first `img` or SVG
         * `image` is the page of a fixed-layout comic.
         */
        private fun findPageImage(entries: EpubEntries, itemPath: String, allPaths: Set<String>): String? {
            val ext = itemPath.substringAfterLast('.', "").lowercase()
            if (ext in IMAGE_EXTENSIONS) return itemPath
            val doc = entries.readXml(itemPath) ?: return null
            val baseDir = itemPath.substringBeforeLast('/', "")
            for (el in doc.allElements) {
                val ref = when (el.localName()) {
                    "img" -> el.attr("src")
                    "image" -> el.attr("xlink:href").ifEmpty { el.attr("href") }
                    else -> continue
                }
                val path = resolveEntryPath(baseDir, ref) ?: continue
                if (path in allPaths) return path
            }
            return null
        }

        private fun EpubEntries.readXml(path: String): Document? = try {
            read(path)?.let { Jsoup.parse(ByteArrayInputStream(it), null, "", Parser.xmlParser()) }
        } catch (e: Exception) {
            null
        }

        /** Name without any namespace prefix, lower case, since books are loose with both. */
        private fun Element.localName(): String = tagName().substringAfter(':').lowercase()

        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "avif", "jxl", "bmp")

        /**
         * An href from a document in [baseDir] as a zip entry path: without fragment or query, percent-decoded, dot
         * segments folded away. Null for an address outside the book (including one climbing above the archive
         * root) or an empty one.
         */
        internal fun resolveEntryPath(baseDir: String, href: String): String? {
            val clean = href.trim().substringBefore('#').substringBefore('?')
            if (clean.isEmpty() || "://" in clean || clean.startsWith("data:") || clean.startsWith("mailto:")) {
                return null
            }
            val decoded = try {
                // A '+' in a path is a plus, not a space
                URLDecoder.decode(clean.replace("+", "%2B"), "UTF-8")
            } catch (e: IllegalArgumentException) {
                clean
            }
            val joined = if (decoded.startsWith("/") || baseDir.isEmpty()) decoded else "$baseDir/$decoded"
            val parts = ArrayList<String>()
            for (part in joined.split('/')) {
                when (part) {
                    "", "." -> Unit
                    ".." -> if (parts.isEmpty()) return null else parts.removeAt(parts.lastIndex)
                    else -> parts.add(part)
                }
            }
            return parts.joinToString("/").takeIf { it.isNotEmpty() }
        }
    }
}
