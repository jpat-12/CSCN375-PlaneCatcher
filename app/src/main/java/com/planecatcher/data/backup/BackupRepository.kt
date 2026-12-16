package com.planecatcher.data.backup

import android.content.Context
import android.net.Uri
import com.planecatcher.core.model.Tier
import com.planecatcher.data.local.CaughtPlaneDao
import com.planecatcher.data.local.CaughtPlaneEntity
import com.planecatcher.data.prefs.UserPrefs
import com.planecatcher.data.time.TrustedClock
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/** R20: the backup file. Bump [version] if the format changes; readers skip fields they don't know. */
@Serializable
data class BackupFile(
    val app: String = "Blip",
    val version: Int = 1,
    val exportedAt: Long,
    val pointsSpent: Int = 0,
    val catches: List<BackupCatch>,
)

@Serializable
data class BackupCatch(
    val hex: String,
    val callsign: String? = null,
    val registration: String? = null,
    val typeCode: String? = null,
    val typeName: String? = null,
    val tier: String,
    val points: Int,
    val caughtAt: Long,
    val lat: Double,
    val lon: Double,
    val altitudeFt: Int? = null,
    val distanceMiles: Double = 0.0,
    val isMilitary: Boolean = false,
    val jumpCode: String? = null,
    val photoUrl: String? = null,
    val photographer: String? = null,
    val photoLink: String? = null,
)

data class ImportResult(val added: Int, val skipped: Int)

/** R20: export and import the collection as a JSON file, so catches survive a phone change or reinstall. */
@Singleton
class BackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val caughtDao: CaughtPlaneDao,
    private val prefs: UserPrefs,
    private val clock: TrustedClock,
) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    /** The whole collection as backup JSON, and how many catches it holds. Also used for cloud backup (R12.1). */
    suspend fun exportJson(): Pair<String, Int> {
        val catches = caughtDao.observeAll().first()
        val file = BackupFile(
            exportedAt = clock.now(),
            pointsSpent = prefs.pointsSpent.first(),
            catches = catches.map { it.toBackup() },
        )
        return json.encodeToString(file) to catches.size
    }

    suspend fun export(uri: Uri): Int = withContext(Dispatchers.IO) {
        val (text, n) = exportJson()
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("Couldn't open the file for writing")
        out.use { it.write(text.toByteArray()) }
        n
    }

    /** Adds catches that aren't already in the collection; the points-spent total becomes the larger of the two. */
    suspend fun import(uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
            ?: error("Couldn't open the file")
        importJson(text)
    }

    suspend fun importJson(text: String): ImportResult {
        val file = try {
            json.decodeFromString<BackupFile>(text)
        } catch (e: Exception) {
            error("That isn't a Blip backup file")
        }
        var added = 0
        var skipped = 0
        file.catches.forEach { c ->
            val entity = c.toEntity()
            if (entity != null && caughtDao.insert(entity) != -1L) added++ else skipped++
        }
        val spent = prefs.pointsSpent.first()
        if (file.pointsSpent > spent) prefs.addPointsSpent(file.pointsSpent - spent)
        return ImportResult(added, skipped)
    }

    fun suggestedName(): String = "blip-backup-${java.time.LocalDate.now()}.json"
}

private fun CaughtPlaneEntity.toBackup() = BackupCatch(
    hex, callsign, registration, typeCode, typeName, tier.name, points, caughtAt, lat, lon,
    altitudeFt, distanceMiles, isMilitary, jumpCode, photoUrl, photographer, photoLink,
)

private fun BackupCatch.toEntity(): CaughtPlaneEntity? {
    val t = Tier.entries.firstOrNull { it.name.equals(tier, ignoreCase = true) } ?: return null
    if (hex.isBlank()) return null
    return CaughtPlaneEntity(
        hex = hex, callsign = callsign, registration = registration, typeCode = typeCode,
        typeName = typeName, tier = t, points = points, caughtAt = caughtAt, lat = lat, lon = lon,
        altitudeFt = altitudeFt, distanceMiles = distanceMiles, isMilitary = isMilitary, jumpCode = jumpCode,
        photoUrl = photoUrl, photographer = photographer, photoLink = photoLink,
    )
}
