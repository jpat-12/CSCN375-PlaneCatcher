package com.planecatcher.data

import android.content.Context
import com.planecatcher.BuildConfig
import com.planecatcher.core.tier.TierTable
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Supplies the tier lookup table. Starts from `assets/tiers.json`, then (R25) uses a newer
 * version downloaded from [BuildConfig.TIERS_URL] if there is one, so tiers change without a release.
 * A download is kept on the phone and only replaces the table when its `version` is higher.
 */
@Singleton
class TierProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: OkHttpClient,
) {
    private val cacheFile get() = File(context.filesDir, "tiers-remote.json")
    private val prefs get() = context.getSharedPreferences("tier_updates", Context.MODE_PRIVATE)

    @Volatile
    private var current: TierTable? = null

    val table: TierTable
        get() = current ?: load().also { current = it }

    private fun load(): TierTable {
        val bundled = runCatching {
            context.assets.open("tiers.json").bufferedReader().use { TierTable.fromJson(it.readText()) }
        }.getOrDefault(TierTable.categoryOnly)
        val cached = runCatching { TierTable.fromJson(cacheFile.readText()) }.getOrNull()
        return if (cached != null && cached.version > bundled.version) cached else bundled
    }

    /** R25: checks for a newer table at most every [CHECK_EVERY_MS]. Failures are silent; the current table stays. */
    suspend fun refresh(nowMs: Long = System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        if (nowMs - prefs.getLong("last_check", 0L) < CHECK_EVERY_MS) return@withContext
        try {
            val text = client.newCall(Request.Builder().url(BuildConfig.TIERS_URL).build()).execute().use { r ->
                if (!r.isSuccessful) return@withContext
                r.body?.string() ?: return@withContext
            }
            prefs.edit().putLong("last_check", nowMs).apply()
            val remote = TierTable.fromJson(text)
            if (remote.version > table.version) {
                cacheFile.writeText(text)
                current = remote
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Offline or a bad file: keep what we have.
        }
    }

    private companion object {
        const val CHECK_EVERY_MS = 12 * 60 * 60 * 1000L
    }
}
