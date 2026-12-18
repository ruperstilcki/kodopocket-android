package app.kodopocket.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import app.kodopocket.scan.PictureSize
import java.io.File
import java.util.UUID

/** A picture stored for a card, in `files/images/`. */
data class StoredImage(val fileName: String, val width: Int, val height: Int)

/**
 * Card pictures on disk (SPEC §7.5, §15). A picture waits in `tmp/` (outside backups) until its
 * card is saved, then moves to `images/` (in Auto Backup). The pictures are JPEGs written by the
 * app, so they carry no EXIF data, location included. All of it is blocking: call off the main thread.
 */
class ImageStore(filesDir: File) {
    private val images = File(filesDir, "images")
    private val temp = File(filesDir, "tmp")

    /** Pictures read from a backup file; they live only as long as the process that read them. */
    private val imports = File(temp, "import")

    fun file(fileName: String): File = File(images, checked(fileName))

    /** A waiting picture, or null when it is gone (left a day ago, or the name is not ours). */
    fun waiting(name: String): File? {
        val checked = runCatching { checked(name) }.getOrNull() ?: return null
        return File(temp, checked).takeIf { it.isFile } ?: File(imports, checked).takeIf { it.isFile }
    }

    /** Writes [picture] as a card picture waiting for its card to be saved; returns its name. */
    fun writeWaiting(picture: Bitmap): String {
        val (width, height) = PictureSize.fit(picture.width, picture.height, PictureSize.KEEP_MAX_SIDE)
        val scaled = if (width == picture.width && height == picture.height) {
            picture
        } else {
            picture.scale(width, height)
        }
        temp.mkdirs()
        val name = newName()
        try {
            File(temp, name).outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, PictureSize.KEEP_QUALITY, it) }
        } finally {
            if (scaled !== picture) scaled.recycle()
        }
        return name
    }

    /** A new, empty waiting file and its name, for a picture read from a backup file. */
    fun newImportFile(): Pair<String, File> {
        imports.mkdirs()
        val name = newName()
        return name to File(imports, name)
    }

    /**
     * Pictures of an import that a process before this one read and never used. An import lives
     * in memory, so after a restart nothing needs them; they are pictures of documents, too.
     */
    fun dropImports() {
        imports.listFiles()?.forEach { it.delete() }
    }

    /** Moves a waiting picture to `images/`, under a new name. */
    fun adopt(waitingName: String): StoredImage {
        val from = waiting(waitingName) ?: error("No waiting picture $waitingName")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(from.path, bounds)
        images.mkdirs()
        val name = newName()
        val to = File(images, name)
        if (!from.renameTo(to)) {
            from.copyTo(to)
            from.delete()
        }
        // A form may have waited for hours; the picture is new to images/ now (see sweep).
        to.setLastModified(System.currentTimeMillis())
        return StoredImage(name, bounds.outWidth, bounds.outHeight)
    }

    /** A waiting picture whose form was left without saving. */
    fun dropWaiting(name: String) {
        waiting(name)?.delete()
    }

    fun delete(fileNames: Collection<String>) {
        fileNames.forEach { name -> runCatching { file(name).delete() } }
    }

    /**
     * Removes what nothing needs any more: waiting pictures older than a day (a form left open for
     * longer still keeps its code) and pictures of cards that are gone, older than an hour so a card
     * being saved right now keeps its own.
     */
    fun sweep(kept: Set<String>, now: Long = System.currentTimeMillis()) {
        (temp.listFiles().orEmpty().toList() + imports.listFiles().orEmpty())
            .filter { it.isFile && now - it.lastModified() > DAY_MILLIS }
            .forEach { it.delete() }
        images.listFiles()?.filter { it.name !in kept && now - it.lastModified() > HOUR_MILLIS }?.forEach { it.delete() }
    }

    private fun newName() = UUID.randomUUID().toString() + ".jpg"

    /** Only names the app gives out: no folders, nothing outside its own two. */
    private fun checked(name: String): String {
        require(NAME.matches(name)) { "Not a picture name: $name" }
        return name
    }

    private companion object {
        val NAME = Regex("[0-9a-f-]{36}\\.jpg")
        const val HOUR_MILLIS = 60 * 60 * 1000L
        const val DAY_MILLIS = 24 * HOUR_MILLIS
    }
}
