package com.planecatcher.ui.common

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import androidx.core.content.FileProvider
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.planecatcher.core.catalog.AircraftCatalog
import com.planecatcher.core.model.Tier
import com.planecatcher.data.local.CaughtPlaneEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * R19: share a catch as an image card (photo, type, tier, points) through the Android share sheet.
 * Needs no backend: the card is drawn on the phone and handed to whichever app the player picks.
 */
object ShareCard {
    private const val W = 1080
    private const val H = 1350

    suspend fun share(context: Context, plane: CaughtPlaneEntity, points: Int) {
        val photo = plane.photoUrl?.let { loadPhoto(context, it) }
        val uri = withContext(Dispatchers.IO) {
            val bitmap = draw(plane, points, photo)
            val dir = File(context.cacheDir, "share").apply { mkdirs() }
            val file = File(dir, "catch-${plane.hex}.png")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, caption(plane, points))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(send, "Share your catch").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    fun caption(plane: CaughtPlaneEntity, points: Int): String =
        "I caught a ${tierName(plane.tier)} ${typeName(plane)} for $points points in Plane Catcher!"

    private fun typeName(p: CaughtPlaneEntity) =
        p.typeName ?: AircraftCatalog.lookup(p.typeCode)?.fullName ?: p.typeCode ?: "plane"

    private fun tierName(t: Tier) = t.displayName.lowercase()

    private suspend fun loadPhoto(context: Context, url: String): Bitmap? = try {
        val result = context.imageLoader.execute(
            ImageRequest.Builder(context).data(url).allowHardware(false).build(),
        )
        ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /** Same colours as the dark Radar Night theme. */
    private fun tierColor(t: Tier): Int = when (t) {
        Tier.COMMON -> 0xFFE0E0E0.toInt()
        Tier.UNCOMMON -> 0xFF81C784.toInt()
        Tier.RARE -> 0xFF4FC3F7.toInt()
        Tier.EPIC -> 0xFFD59CFF.toInt()
        Tier.LEGENDARY -> 0xFFFFD54F.toInt()
    }

    private fun draw(p: CaughtPlaneEntity, points: Int, photo: Bitmap?): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val accent = tierColor(p.tier)
        c.drawColor(0xFF0B1220.toInt())

        // Tier-coloured frame.
        val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = if (p.tier == Tier.LEGENDARY) 18f else 10f
            color = accent
        }
        c.drawRoundRect(RectF(24f, 24f, W - 24f, H - 24f), 48f, 48f, frame)

        // Photo, centre-cropped to the top area, or a radar-style placeholder.
        val photoRect = Rect(60, 60, W - 60, 60 + 640)
        if (photo != null) {
            val scale = maxOf(photoRect.width().toFloat() / photo.width, photoRect.height().toFloat() / photo.height)
            val sw = (photoRect.width() / scale).toInt()
            val sh = (photoRect.height() / scale).toInt()
            val sx = (photo.width - sw) / 2
            val sy = (photo.height - sh) / 2
            c.save()
            val clip = android.graphics.Path().apply { addRoundRect(RectF(photoRect), 32f, 32f, android.graphics.Path.Direction.CW) }
            c.clipPath(clip)
            c.drawBitmap(photo, Rect(sx, sy, sx + sw, sy + sh), photoRect, Paint(Paint.FILTER_BITMAP_FLAG))
            c.restore()
        } else {
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF14213A.toInt() }
            c.drawRoundRect(RectF(photoRect), 32f, 32f, bg)
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4f; color = accent; alpha = 120 }
            val cx = photoRect.exactCenterX(); val cy = photoRect.exactCenterY()
            for (r in listOf(90f, 180f, 270f)) c.drawCircle(cx, cy, r, ring)
            c.drawCircle(cx, cy, 16f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent })
        }

        fun text(size: Float, color: Int, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
        val left = 80f
        var y = 790f
        c.drawText("CAUGHT!", left, y, text(56f, 0xFF3DDC84.toInt(), bold = true))
        // Tier badge.
        val tierLabel = p.tier.displayName.uppercase()
        val badgeText = text(40f, 0xFF0B1220.toInt(), bold = true)
        val bw = badgeText.measureText(tierLabel) + 56f
        val badge = RectF(W - 80f - bw, y - 50f, W - 80f, y + 14f)
        c.drawRoundRect(badge, 32f, 32f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent })
        c.drawText(tierLabel, badge.left + 28f, y, badgeText)

        y += 100f
        val name = typeName(p)
        val namePaint = text(if (name.length > 26) 54f else 68f, Color.WHITE, bold = true)
        c.drawText(ellipsize(name, namePaint, W - 2 * left), left, y, namePaint)
        y += 70f
        val ident = listOfNotNull(p.callsign, p.registration).joinToString("  ·  ").ifEmpty { p.hex.uppercase() }
        c.drawText(ident, left, y, text(44f, 0xFFB0BEC5.toInt()))
        y += 120f
        c.drawText("+$points", left, y, text(110f, accent, bold = true))
        c.drawText("points", left + text(110f, accent, bold = true).measureText("+$points") + 24f, y, text(48f, 0xFFB0BEC5.toInt()))
        y += 80f
        c.drawText(formatDate(p.caughtAt) + (p.jumpCode?.let { "  ·  via Location Jump to $it" } ?: ""), left, y, text(38f, 0xFFB0BEC5.toInt()))

        // Footer.
        c.drawText("PLANE CATCHER", left, H - 80f, text(40f, 0xFF3DDC84.toInt(), bold = true))
        if (photo != null) {
            val credit = "Photo © ${p.photographer ?: "unknown"} · planespotters.net"
            val cp = text(28f, 0xFF78909C.toInt())
            c.drawText(credit, W - 80f - cp.measureText(credit), H - 84f, cp)
        }
        return bmp
    }

    private fun ellipsize(s: String, paint: Paint, max: Float): String {
        if (paint.measureText(s) <= max) return s
        var end = s.length
        while (end > 1 && paint.measureText(s.substring(0, end) + "…") > max) end--
        return s.substring(0, end) + "…"
    }
}
