package net.hyprcore.gtksync

import android.webkit.MimeTypeMap

object FileIcons {
    fun forPath(path: String): Int {
        val name = path.substringAfterLast('/')
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext.isEmpty() || ext == name.lowercase()) return R.drawable.ic_file
        if (ext in IMAGES) return R.drawable.ic_file_image
        if (ext in VIDEOS) return R.drawable.ic_file_video
        if (ext in AUDIO) return R.drawable.ic_file_audio
        if (ext == "pdf") return R.drawable.ic_file_pdf
        if (ext in ARCHIVES) return R.drawable.ic_file_archive
        if (ext in CODE) return R.drawable.ic_file_code
        if (ext in SHEETS) return R.drawable.ic_file_sheet
        if (ext in SLIDES) return R.drawable.ic_file_slides
        if (ext == "apk") return R.drawable.ic_file_apk
        if (ext in FONTS) return R.drawable.ic_file_font
        if (ext in TEXT) return R.drawable.ic_file_text
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext).orEmpty()
        return when {
            mime.startsWith("image/") -> R.drawable.ic_file_image
            mime.startsWith("video/") -> R.drawable.ic_file_video
            mime.startsWith("audio/") -> R.drawable.ic_file_audio
            mime.startsWith("text/") -> R.drawable.ic_file_text
            else -> R.drawable.ic_file
        }
    }

    private val IMAGES = setOf(
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "svg", "tif", "tiff", "ico", "avif",
    )
    private val VIDEOS = setOf(
        "mp4", "mkv", "webm", "mov", "avi", "m4v", "mpg", "mpeg", "3gp", "wmv",
    )
    private val AUDIO = setOf(
        "mp3", "wav", "flac", "ogg", "m4a", "aac", "opus", "wma", "aiff",
    )
    private val ARCHIVES = setOf(
        "zip", "tar", "gz", "tgz", "bz2", "xz", "7z", "rar",
    )
    private val CODE = setOf(
        "kt", "kts", "java", "py", "js", "ts", "jsx", "tsx", "html", "css", "xml", "json",
        "c", "h", "cpp", "hpp", "cs", "go", "rs", "rb", "php", "sh", "bash", "sql", "gradle",
        "yml", "yaml", "toml",
    )
    private val TEXT = setOf(
        "txt", "md", "markdown", "rtf", "log", "doc", "docx", "odt",
    )
    private val SHEETS = setOf("xls", "xlsx", "ods", "csv", "tsv")
    private val SLIDES = setOf("ppt", "pptx", "odp", "key")
    private val FONTS = setOf("ttf", "otf", "woff", "woff2")
}
