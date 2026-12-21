package io.ymusic.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.ChildCare
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import kmpcommon.log.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import projectcommon.error.runSuspendCatching
import java.io.File

/**
 * Pictures for the car's folders, which have no cover of their own, so that every row of a car list carries a
 * picture of one size: a glyph on a grey tile (`car://tile/<name>`), or the covers of a list, four in a grid or
 * one alone (`car://grid/<videoId>/…`), with the playlist glyph when none of them loads. [ArtworkProvider] serves both.
 */
internal enum class CarTile(val icon: ImageVector) {
    Shuffle(Icons.Default.Shuffle),
    Liked(Icons.Default.Favorite),
    Kids(Icons.Outlined.ChildCare),
    Playlist(Icons.AutoMirrored.Filled.QueueMusic),
    Explore(Icons.Outlined.Explore),
    New(Icons.Outlined.NewReleases),
    Downloads(Icons.Outlined.FileDownload),
    History(Icons.Default.History),
    Files(Icons.Outlined.Folder),
    Songs(Icons.Default.MusicNote),
    ;

    val key: String get() = name.lowercase()
    val target: String get() = "$CAR_ART_SCHEME://$TILE/$key"
}

/** The picture of a list from its first covers: [CAR_GRID_CELLS] of them in a grid, or the first alone when it has fewer. */
internal fun carGridTarget(videoIds: List<String>): String =
    "$CAR_ART_SCHEME://$GRID/" + (if (videoIds.size >= CAR_GRID_CELLS) videoIds.take(CAR_GRID_CELLS) else videoIds.take(1)).joinToString("/")

internal fun isCarArtTarget(uri: Uri): Boolean = when (uri.authority) {
    TILE -> uri.pathSegments.size == 1 && CarTile.entries.any { it.key == uri.pathSegments[0] }
    GRID -> (uri.pathSegments.size == 1 || uri.pathSegments.size == CAR_GRID_CELLS) && uri.pathSegments.all(VIDEO_ID::matches)
    else -> false
}

/**
 * The image file behind a target [isCarArtTarget] accepted, drawn on first use and kept in the cache folder.
 * [cover] is the file of a video's thumbnail; a grid with a cover missing is drawn again the next time.
 */
internal suspend fun carArtFile(context: Context, uri: Uri, log: Logger, cover: suspend (videoId: String) -> File?): File {
    val dir = File(context.cacheDir, "car-art")
    if (uri.authority == TILE) {
        val tile = CarTile.entries.first { it.key == uri.pathSegments[0] }
        val file = File(dir, "tile-${tile.key}.png")
        return withContext(Dispatchers.IO) { if (file.length() > 0) file else store(drawTile(tile), file, Bitmap.CompressFormat.PNG) }
    }
    val ids = uri.pathSegments
    val file = File(dir, "grid-${ids.joinToString("-")}.jpg")
    if (withContext(Dispatchers.IO) { file.length() > 0 }) return file
    val covers = ids.map { id ->
        runSuspendCatching { cover(id) }
            .onFailure { log.fork("cover", mapOf("videoId" to id)).log(Logger.Level.WARN, "no cover for a car grid cell", it) }
            .getOrNull()
    }
    return withContext(Dispatchers.IO) {
        val (grid, complete) = drawGrid(covers)
        store(grid, if (complete) file else File(dir, "partial-${file.name}"), Bitmap.CompressFormat.JPEG)
    }
}

private fun drawTile(tile: CarTile): Bitmap {
    val bitmap = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
    drawTile(Canvas(bitmap), tile)
    return bitmap
}

private fun drawTile(canvas: Canvas, tile: CarTile) {
    canvas.drawColor(TILE_GREY)
    val glyph = SIDE * GLYPH_SHARE
    canvas.translate((SIDE - glyph) / 2, (SIDE - glyph) / 2)
    canvas.scale(glyph / tile.icon.viewportWidth, glyph / tile.icon.viewportHeight)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TILE_GLYPH }
    drawGroup(canvas, tile.icon.root, paint)
}

private fun drawGroup(canvas: Canvas, group: VectorGroup, paint: Paint) {
    for (node in group) {
        when (node) {
            is VectorGroup -> drawGroup(canvas, node, paint)
            is VectorPath -> {
                val path = PathParser().addPathNodes(node.pathData).toPath().asAndroidPath()
                path.fillType = if (node.pathFillType == PathFillType.EvenOdd) Path.FillType.EVEN_ODD else Path.FillType.WINDING
                canvas.drawPath(path, paint)
            }
        }
    }
}

/** The covers, each cut to a centered square, and whether every one of them loaded. */
private fun drawGrid(covers: List<File?>): Pair<Bitmap, Boolean> {
    val bitmap = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(TILE_GREY)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    val across = if (covers.size == 1) 1 else 2
    val cell = SIDE / across
    var drawn = 0
    covers.forEachIndexed { index, file ->
        val source = file?.let { BitmapFactory.decodeFile(it.path) } ?: return@forEachIndexed
        drawn++
        val square = minOf(source.width, source.height)
        val left = (source.width - square) / 2
        val top = (source.height - square) / 2
        val x = index % across * cell
        val y = index / across * cell
        canvas.drawBitmap(source, Rect(left, top, left + square, top + square), Rect(x, y, x + cell, y + cell), paint)
        source.recycle()
    }
    if (drawn == 0) drawTile(canvas, CarTile.Playlist)
    return bitmap to (drawn == covers.size)
}

/** Written beside [file] and moved over it, so a reader never opens half an image. */
private fun store(bitmap: Bitmap, file: File, format: Bitmap.CompressFormat): File {
    val dir = requireNotNull(file.parentFile)
    dir.mkdirs()
    val draft = File.createTempFile("draft", null, dir)
    draft.outputStream().use { bitmap.compress(format, JPEG_QUALITY, it) }
    bitmap.recycle()
    if (!draft.renameTo(file)) {
        draft.delete()
        throw java.io.IOException("could not store car art ${file.name}")
    }
    val kept = dir.listFiles().orEmpty().sortedByDescending { it.lastModified() }
    kept.drop(MAX_FILES).forEach { it.delete() }
    return file
}

internal const val CAR_ART_SCHEME = "car"
internal const val CAR_GRID_CELLS = 4
private const val TILE = "tile"
private const val GRID = "grid"
private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
private const val SIDE = 360
private const val GLYPH_SHARE = 0.5f
private const val TILE_GREY = 0xFF2E2E2E.toInt()
private const val TILE_GLYPH = 0xFFF2F2F2.toInt()
private const val JPEG_QUALITY = 88
private const val MAX_FILES = 300
