package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Collections

/**
 * Process-wide thread-safe memory cache for decoded app icons.
 * Eliminates synchronous main-thread PackageManager + Canvas bitmap decoding during scrolling.
 */
object AppIconCache {

    private const val MAX_ENTRIES = 128

    private val cache = object : LruCache<String, ImageBitmap>(MAX_ENTRIES) {}
    private val missingPackages = Collections.synchronizedSet(mutableSetOf<String>())

    fun getCached(packageName: String): ImageBitmap? {
        if (packageName.isEmpty()) return null
        return synchronized(cache) { cache.get(packageName) }
    }

    fun isKnownMissing(packageName: String): Boolean = packageName in missingPackages

    suspend fun load(
        context: Context,
        packageName: String,
        sizePx: Int = 96
    ): ImageBitmap? {
        if (packageName.isEmpty()) return null
        getCached(packageName)?.let { return it }
        if (isKnownMissing(packageName)) return null

        return withContext(Dispatchers.IO) {
            getCached(packageName)?.let { return@withContext it }
            val appContext = context.applicationContext
            val decoded = runCatching {
                val drawable = appContext.packageManager.getApplicationIcon(packageName)
                drawableToImageBitmap(drawable, sizePx)
            }.getOrNull()

            if (decoded != null) {
                synchronized(cache) { cache.put(packageName, decoded) }
            } else {
                missingPackages.add(packageName)
            }
            decoded
        }
    }

    suspend fun prefetch(
        context: Context,
        packageNames: Collection<String>,
        sizePx: Int = 96
    ) {
        if (packageNames.isEmpty()) return
        withContext(Dispatchers.IO) {
            val appContext = context.applicationContext
            val pm = appContext.packageManager
            for (pkg in packageNames) {
                if (pkg.isEmpty() || getCached(pkg) != null || isKnownMissing(pkg)) continue
                val decoded = runCatching {
                    drawableToImageBitmap(pm.getApplicationIcon(pkg), sizePx)
                }.getOrNull()
                if (decoded != null) {
                    synchronized(cache) { cache.put(pkg, decoded) }
                } else {
                    missingPackages.add(pkg)
                }
            }
        }
    }

    private fun drawableToImageBitmap(drawable: Drawable, sizePx: Int): ImageBitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            val bmp = drawable.bitmap
            if (bmp.width <= sizePx * 2 && bmp.height <= sizePx * 2) {
                return bmp.asImageBitmap()
            }
            val scaled = Bitmap.createScaledBitmap(bmp, sizePx, sizePx, true)
            return scaled.asImageBitmap()
        }
        val width = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(sizePx) ?: sizePx
        val height = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(sizePx) ?: sizePx
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap.asImageBitmap()
    }
}
