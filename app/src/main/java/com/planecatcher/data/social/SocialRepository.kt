package com.planecatcher.data.social

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.planecatcher.core.catalog.AircraftCatalog
import com.planecatcher.data.backup.BackupRepository
import com.planecatcher.data.backup.ImportResult
import com.planecatcher.data.local.CaughtPlaneDao
import com.planecatcher.domain.ProgressRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/** R12: a player as others see them (leaderboard row, friend). */
data class PlayerProfile(
    val uid: String,
    val name: String,
    val friendCode: String,
    val totalPoints: Int,
    val level: Int,
    val catches: Int,
    val types: Int,
    val streak: Int,
    val lastCatch: String?,
    val lastCatchAt: Long?,
    val friends: List<String>,
)

data class Cheer(val fromName: String, val at: Long)

sealed interface Account {
    /** Firebase isn't set up in this build (no google-services.json). */
    data object NotConfigured : Account
    data object SignedOut : Account
    data class SignedIn(val uid: String, val email: String?) : Account
}

/**
 * R12: accounts (email + password), cloud backup, friends, leaderboards and cheers on Firebase
 * Auth + Firestore. Data model (rules in firestore.rules):
 *  - users/{uid}: public profile (name, friend code, points, level, last catch, friends list)
 *  - users/{uid}/private/backup: the backup JSON from R20
 *  - users/{uid}/cheers/{fromUid}: cheers from friends
 * Points are reported by the phone, so the leaderboard trusts its players; fine for a class project.
 */
@Singleton
class SocialRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val backup: BackupRepository,
    private val progress: ProgressRepository,
    private val caughtDao: CaughtPlaneDao,
) {
    val configured: Boolean get() = FirebaseApp.getApps(context).isNotEmpty()

    private val auth get() = FirebaseAuth.getInstance()
    private val db get() = FirebaseFirestore.getInstance()
    private fun users() = db.collection("users")

    private val _account = MutableStateFlow(currentAccount())
    val account: StateFlow<Account> = _account

    private fun currentAccount(): Account {
        if (!configured) return Account.NotConfigured
        val u = auth.currentUser ?: return Account.SignedOut
        return Account.SignedIn(u.uid, u.email)
    }

    private fun uid(): String = auth.currentUser?.uid ?: error("Sign in first")

    suspend fun signUp(email: String, password: String, name: String) {
        auth.createUserWithEmailAndPassword(email.trim(), password).await()
        _account.value = currentAccount()
        syncProfile(name = name.trim().ifEmpty { "Plane catcher" })
    }

    suspend fun signIn(email: String, password: String) {
        auth.signInWithEmailAndPassword(email.trim(), password).await()
        _account.value = currentAccount()
        syncProfile()
    }

    fun signOut() {
        auth.signOut()
        _account.value = currentAccount()
    }

    /** Publishes points, level and last catch to the profile (creates it with a friend code the first time). */
    suspend fun syncProfile(name: String? = null) {
        val me = users().document(uid())
        val existing = me.get().await()
        val p = progress.current()
        val catches = caughtDao.observeAll().first()
        val last = catches.maxByOrNull { it.caughtAt }
        val data = mutableMapOf<String, Any?>(
            "totalPoints" to p.totalPoints,
            "level" to p.level.level,
            "catches" to catches.size,
            "types" to p.typesCaught,
            "streak" to p.streakDays,
            "lastCatch" to last?.let { (it.typeName ?: AircraftCatalog.lookup(it.typeCode)?.fullName ?: it.typeCode ?: "plane") + " · " + it.tier.displayName },
            "lastCatchAt" to last?.caughtAt,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (name != null) data["name"] = name
        if (!existing.exists()) {
            data["name"] = name ?: "Plane catcher"
            data["friendCode"] = newFriendCode()
            data["friends"] = emptyList<String>()
        }
        me.set(data, com.google.firebase.firestore.SetOptions.merge()).await()
    }

    suspend fun myProfile(): PlayerProfile? = users().document(uid()).get().await().toProfile()

    suspend fun rename(name: String) = syncProfile(name.trim().ifEmpty { "Plane catcher" })

    /** R12.3: top players by total points. */
    suspend fun leaderboard(limit: Long = 50): List<PlayerProfile> =
        users().orderBy("totalPoints", Query.Direction.DESCENDING).limit(limit).get().await()
            .documents.mapNotNull { it.toProfile() }

    /** R12.2 */
    suspend fun friends(): List<PlayerProfile> {
        val ids = myProfile()?.friends.orEmpty()
        return ids.chunked(10).flatMap { chunk ->
            users().whereIn(com.google.firebase.firestore.FieldPath.documentId(), chunk).get().await()
                .documents.mapNotNull { it.toProfile() }
        }.sortedByDescending { it.totalPoints }
    }

    /** R12.2: adds a friend by their 6-character code. Returns their name. */
    suspend fun addFriend(code: String): String {
        val clean = code.trim().uppercase()
        val match = users().whereEqualTo("friendCode", clean).limit(1).get().await().documents.firstOrNull()
            ?: error("No player has the code $clean")
        if (match.id == uid()) error("That's your own code")
        users().document(uid()).update("friends", FieldValue.arrayUnion(match.id)).await()
        return match.getString("name") ?: "your friend"
    }

    suspend fun removeFriend(friendUid: String) {
        users().document(uid()).update("friends", FieldValue.arrayRemove(friendUid)).await()
    }

    /** R12.4: send a friend a cheer (one per friend; sending again refreshes it). */
    suspend fun cheer(friendUid: String) {
        val myName = myProfile()?.name ?: "A friend"
        users().document(friendUid).collection("cheers").document(uid())
            .set(mapOf("name" to myName, "at" to System.currentTimeMillis())).await()
    }

    suspend fun cheersForMe(): List<Cheer> =
        users().document(uid()).collection("cheers").orderBy("at", Query.Direction.DESCENDING).limit(20).get().await()
            .documents.map { Cheer(it.getString("name") ?: "A friend", it.getLong("at") ?: 0L) }

    /** R12.1: cloud backup of the whole collection. */
    suspend fun backupToCloud(): Int {
        val (json, n) = backup.exportJson()
        users().document(uid()).collection("private").document("backup")
            .set(mapOf("json" to json, "catches" to n, "at" to System.currentTimeMillis())).await()
        syncProfile()
        return n
    }

    suspend fun restoreFromCloud(): ImportResult {
        val doc = users().document(uid()).collection("private").document("backup").get().await()
        val json = doc.getString("json") ?: error("No cloud backup yet")
        return backup.importJson(json).also { syncProfile() }
    }

    private fun newFriendCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (1..6).map { alphabet.random() }.joinToString("")
    }

    @Suppress("UNCHECKED_CAST")
    private fun com.google.firebase.firestore.DocumentSnapshot.toProfile(): PlayerProfile? {
        if (!exists()) return null
        return PlayerProfile(
            uid = id,
            name = getString("name") ?: "Plane catcher",
            friendCode = getString("friendCode") ?: "",
            totalPoints = getLong("totalPoints")?.toInt() ?: 0,
            level = getLong("level")?.toInt() ?: 1,
            catches = getLong("catches")?.toInt() ?: 0,
            types = getLong("types")?.toInt() ?: 0,
            streak = getLong("streak")?.toInt() ?: 0,
            lastCatch = getString("lastCatch"),
            lastCatchAt = getLong("lastCatchAt"),
            friends = (get("friends") as? List<String>).orEmpty(),
        )
    }
}
