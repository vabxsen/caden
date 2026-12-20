package com.vabxsen.caden.data.thumbs

/**
 * Finds an EPUB's cover image: `META-INF/container.xml` names the package (OPF) file, and that names the cover.
 * A small tag scanner rather than an XML parser: it needs only a few attributes, works the same in unit tests,
 * and never fetches anything a document refers to.
 */
object EpubCover {
    const val CONTAINER_PATH = "META-INF/container.xml"

    /** The package file's path inside the zip, from container.xml; null if it names none. */
    fun packagePath(containerXml: String): String? {
        val roots = tags(containerXml, "rootfile")
        val root = roots.firstOrNull { it["media-type"] == PACKAGE_MEDIA_TYPE } ?: roots.firstOrNull()
        return root?.get("full-path")?.trim()?.trimStart('/')?.takeIf { it.isNotEmpty() }
    }

    /**
     * The cover image's path inside the zip, from the package file at [packagePath] whose text is [opf]:
     * the item marked `cover-image` (EPUB 3), else the one `<meta name="cover">` points to (EPUB 2), else an
     * image whose id or file name says "cover". Null if there is none, or it isn't an image.
     */
    fun coverPath(opf: String, packagePath: String): String? {
        val items = tags(opf, "item")
        val marked = items.firstOrNull { item ->
            item["properties"]?.split(WHITESPACE)?.any { it == "cover-image" } == true
        }
        val chosen = marked ?: namedInMeta(opf, items) ?: items.firstOrNull { item ->
            item.isImage() && (item["id"].hasCover() || item["href"].hasCover())
        }
        val href = chosen?.get("href") ?: return null
        if (chosen !== marked && !chosen.isImage()) return null
        return resolve(packagePath, href)
    }

    /** EPUB 2: `<meta name="cover" content="ID"/>`, the ID of the cover's item (or, in some books, its path). */
    private fun namedInMeta(opf: String, items: List<Map<String, String>>): Map<String, String>? {
        val content = tags(opf, "meta").firstOrNull { it["name"].equals("cover", ignoreCase = true) }
            ?.get("content")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return items.firstOrNull { it["id"] == content }
            ?: items.firstOrNull { it["href"] == content }
            ?: mapOf("href" to content).takeIf { IMAGE_FILE.containsMatchIn(content) }?.plus("media-type" to "image/*")
    }

    /**
     * [href] (relative to [base], the file it was found in) as a path inside the zip: URL escapes decoded,
     * "." and ".." folded. Null if it leaves the archive or points elsewhere.
     */
    internal fun resolve(base: String, href: String): String? {
        val path = percentDecode(href.substringBefore('#').substringBefore('?')) ?: return null
        if (path.isEmpty() || SCHEME.containsMatchIn(path)) return null
        val folder = base.substringBeforeLast('/', "")
        val joined = when {
            path.startsWith("/") -> path.drop(1)
            folder.isEmpty() -> path
            else -> "$folder/$path"
        }
        val parts = ArrayList<String>()
        for (segment in joined.split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> if (parts.isEmpty()) return null else parts.removeAt(parts.lastIndex)
                else -> parts += segment
            }
        }
        return parts.joinToString("/").takeIf { it.isNotEmpty() }
    }

    /** Each `<name …>` tag's attributes (with or without a namespace prefix), comments skipped. */
    internal fun tags(xml: String, name: String): List<Map<String, String>> {
        val text = COMMENT.replace(xml, "")
        val tag = Regex("<(?:[A-Za-z_][\\w.-]*:)?" + Regex.escape(name) + "(?=[\\s/>])([^>]*)>")
        return tag.findAll(text).map { match ->
            val attributes = LinkedHashMap<String, String>()
            ATTRIBUTE.findAll(match.groupValues[1]).forEach { attribute ->
                val key = attribute.groupValues[1].substringAfter(':')
                val value = attribute.groups[2]?.value ?: attribute.groups[3]?.value.orEmpty()
                attributes.putIfAbsent(key, unescape(value))
            }
            attributes
        }.toList()
    }

    private fun Map<String, String>.isImage(): Boolean = this["media-type"]?.startsWith("image/") == true

    private fun String?.hasCover(): Boolean = this?.contains("cover", ignoreCase = true) == true

    private fun unescape(value: String): String = ENTITY.replace(value) { match ->
        when (val entity = match.groupValues[1]) {
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos" -> "'"
            else -> {
                val code = if (entity.startsWith("#x") || entity.startsWith("#X")) {
                    entity.drop(2).toIntOrNull(HEX)
                } else {
                    entity.drop(1).toIntOrNull()
                }
                code?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) } ?: match.value
            }
        }
    }

    /** Decodes %XX escapes as UTF-8; null if they are malformed. */
    private fun percentDecode(value: String): String? {
        if ('%' !in value) return value
        val bytes = java.io.ByteArrayOutputStream(value.length)
        var i = 0
        while (i < value.length) {
            if (value[i] == '%') {
                if (i + 2 > value.lastIndex) return null
                val high = value[i + 1].digitToIntOrNull(HEX) ?: return null
                val low = value[i + 2].digitToIntOrNull(HEX) ?: return null
                bytes.write(high * HEX + low)
                i += 3
            } else {
                val next = value.indexOf('%', i).let { if (it < 0) value.length else it }
                bytes.write(value.substring(i, next).toByteArray(Charsets.UTF_8))
                i = next
            }
        }
        return bytes.toString(Charsets.UTF_8.name())
    }

    private const val PACKAGE_MEDIA_TYPE = "application/oebps-package+xml"
    private const val HEX = 16
    private val WHITESPACE = Regex("\\s+")
    private val COMMENT = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
    private val ATTRIBUTE = Regex("([A-Za-z_][\\w:.-]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')")
    private val ENTITY = Regex("&(amp|lt|gt|quot|apos|#[0-9]+|#[xX][0-9A-Fa-f]+);")
    private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")
    private val IMAGE_FILE = Regex("\\.(jpe?g|png|gif|webp)$", RegexOption.IGNORE_CASE)
}
