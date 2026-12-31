package com.nebula.reader.data

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.nebula.reader.NebulaConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import kotlin.random.Random

data class WorksLoadResult(
    val works: List<Work>,
    val fromServer: Boolean
)

data class UserSessionData(
    val user: FirebaseUser,
    val publicProfile: UserProfile,
    val favorites: List<String>,
    val saved: List<String>,
    val following: List<String>,
    val completed: List<String>,
    val history: List<String>,
    val recentVisits: List<String>,
    val completedChapters: List<String>,
    val claimedChapterRewards: List<String>,
    val commentRewardCounts: Map<String, Int>,
    val notificationsEnabled: Boolean,
    val readingTimeSeconds: Long,
    val readChapters: Map<String, Int>,
    val readProgress: Map<String, ReadProgress>,
    val coins: Int,
    val inventory: List<InventoryItem>,
    val activeFrame: String,
    val dailyRewardGranted: Boolean
)

class NebulaRepository(private val prefs: NebulaPrefs) {

    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    private val db: FirebaseFirestore by lazy { FirebaseFirestore.getInstance() }

    val currentUser: FirebaseUser?
        get() = auth.currentUser

    private fun toMillis(raw: Any?): Long = when (raw) {
        is Timestamp -> raw.toDate().time
        is Number -> raw.toLong()
        else -> 0L
    }

    private fun parseInventoryItem(raw: Any?): InventoryItem? {
        val map = raw as? Map<*, *> ?: return null
        return InventoryItem(
            type = (map["type"] ?: map["tipo"] ?: "").toString(),
            name = (map["name"] ?: map["nombre"] ?: "").toString(),
            asset = (map["asset"] ?: "").toString(),
            telegramFileId = (map["telegramFileId"] ?: "").toString(),
            fileId = (map["file_id"] ?: "").toString(),
            rarity = (map["rarity"] ?: "").toString(),
            chance = (map["chance"] as? Number)?.toDouble() ?: 0.0,
            price = (map["price"] as? Number)?.toInt() ?: 0
        )
    }

    private fun readOptionalMeta(data: Map<String, Any>, vararg keys: String): String {
        for (key in keys) {
            val raw = data[key]?.toString()?.trim().orEmpty()
            if (raw.isNotEmpty() &&
                !raw.equals("null", ignoreCase = true) &&
                !raw.equals("undefined", ignoreCase = true) &&
                !raw.equals("desconocido", ignoreCase = true) &&
                !raw.equals("unknown", ignoreCase = true)
            ) {
                return raw
            }
        }
        return ""
    }

    private fun readPublicationYear(data: Map<String, Any>, createdAtMillis: Long): Int {
        val keys = listOf(
            "releaseYear",
            "publicationYear",
            "publishedYear",
            "year",
            "anio",
            "año",
            "publishedAt",
            "releaseDate",
            "fechaPublicacion"
        )
        for (key in keys) {
            val raw = data[key] ?: continue
            when (raw) {
                is Number -> {
                    val v = raw.toInt()
                    if (v in 1900..2100) return v
                    val ms = raw.toLong()
                    if (ms > 100_000_000L) {
                        val cal = java.util.Calendar.getInstance().apply { timeInMillis = ms }
                        val y = cal.get(java.util.Calendar.YEAR)
                        if (y in 1900..2100) return y
                    }
                }
                is Timestamp -> {
                    val cal = java.util.Calendar.getInstance().apply { time = raw.toDate() }
                    val y = cal.get(java.util.Calendar.YEAR)
                    if (y in 1900..2100) return y
                }
                else -> {
                    val text = raw.toString().trim()
                    val match = Regex("""\b(19\d{2}|20\d{2}|2100)\b""").find(text)
                    val y = match?.value?.toIntOrNull()
                    if (y != null && y in 1900..2100) return y
                }
            }
        }
        if (createdAtMillis > 0L) {
            val cal = java.util.Calendar.getInstance().apply { timeInMillis = createdAtMillis }
            val y = cal.get(java.util.Calendar.YEAR)
            if (y in 1900..2100) return y
        }
        return 0
    }

    private fun docToWork(doc: DocumentSnapshot): Work {
        val data = doc.data ?: emptyMap()
        val createdAtMillis = toMillis(data["createdAt"])
        return Work(
            id = doc.id,
            title = (data["title"] ?: "").toString(),
            author = readOptionalMeta(data, "author", "autor"),
            artist = readOptionalMeta(data, "artist", "artista", "illustrator"),
            translator = readOptionalMeta(data, "translator", "traductor"),
            team = readOptionalMeta(
                data,
                "team",
                "publisher",
                "responsible",
                "responsable",
                "scan",
                "group",
                "uploader",
                "uploadedBy"
            ),
            type = (data["type"] ?: "Manga").toString(),
            status = (data["status"] ?: "En emisión").toString(),
            cover = (data["cover"] ?: "").toString(),
            synopsis = (data["synopsis"] ?: "").toString(),
            genres = (data["genres"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList(),
            altTitles = (data["altTitles"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList(),
            chaptersCount = (data["chaptersCount"] as? Number)?.toInt() ?: 0,
            rating = (data["rating"] as? Number)?.toDouble() ?: 0.0,
            featured = data["featured"] as? Boolean ?: false,
            featuredAtMillis = toMillis(data["featuredAt"]),
            lastChapterUpdateMillis = toMillis(data["chaptersUpdatedAt"]),
            publicationYear = readPublicationYear(data, createdAtMillis),
            createdAtMillis = createdAtMillis,
            maintenanceNotice = (data["maintenanceNotice"] ?: "").toString(),
            maintenanceNoticeVersion = (data["maintenanceNoticeVersion"] as? Number)?.toInt() ?: 1
        )
    }

    suspend fun fetchWorks(forceRefresh: Boolean = false): List<Work> {
        return fetchWorksWithStatus(forceRefresh).works
    }

    suspend fun fetchWorksWithStatus(forceRefresh: Boolean = false): WorksLoadResult {
        val cached = prefs.getCachedWorks()
        val localVersion = prefs.getWorksCacheVersion()
        var remoteVersion = localVersion
        var needsDownload = cached.isEmpty() || forceRefresh

        val configSnap = try {
            db.collection("config").document("app").get(Source.SERVER).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (configSnap == null) {
            if (cached.isNotEmpty() && !forceRefresh) {
                return WorksLoadResult(works = cached, fromServer = false)
            }
        } else if (configSnap.exists()) {
            remoteVersion = configSnap.get("version")?.toString()
            if (remoteVersion != localVersion) {
                needsDownload = true
            }
        }

        if (!needsDownload && cached.isNotEmpty() && configSnap != null) {
            return WorksLoadResult(works = cached, fromServer = true)
        }

        return try {
            val snap = db.collection("works")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .get(Source.SERVER)
                .await()
            val works = snap.documents.map { docToWork(it) }
            if (works.isNotEmpty() || cached.isEmpty()) {
                prefs.saveWorksCache(works, remoteVersion)
            }
            WorksLoadResult(works = works, fromServer = true)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            WorksLoadResult(works = cached, fromServer = false)
        }
    }

    suspend fun fetchWorkById(workId: String): Work? {
        val snap = db.collection("works").document(workId).get().await()
        return if (snap.exists()) docToWork(snap) else null
    }

    suspend fun fetchChapters(workId: String, forceRefresh: Boolean = false): List<Chapter> {
        var remoteVersion = 0L
        runCatching {
            val workSnap = db.collection("works").document(workId).get().await()
            if (workSnap.exists()) {
                val ts = toMillis(workSnap.get("chaptersUpdatedAt"))
                remoteVersion = if (ts > 0L) ts else toMillis(workSnap.get("updatedAt"))
            }
        }

        val localVersion = prefs.getCachedChaptersVersion(workId)
        val cached = prefs.getCachedChapters(workId)

        if (!forceRefresh && cached.isNotEmpty() && remoteVersion > 0L && remoteVersion == localVersion) {
            return cached
        }

        return runCatching {
            val snap = db.collection("works").document(workId)
                .collection("chapters")
                .orderBy("number", Query.Direction.DESCENDING)
                .get()
                .await()
            val chapters = snap.documents.map { d ->
                val chTs = maxOf(
                    toMillis(d.get("updatedAt")),
                    toMillis(d.get("createdAt"))
                )
                Chapter(
                    id = d.id,
                    number = (d.get("number") as? Number)?.toInt() ?: 0,
                    title = (d.getString("title") ?: ""),
                    pages = (d.get("pages") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList(),
                    createdAtMillis = chTs
                )
            }
            prefs.saveChaptersCache(
                workId,
                chapters,
                if (remoteVersion > 0L) remoteVersion else System.currentTimeMillis()
            )
            chapters
        }.getOrElse {
            cached
        }
    }

    suspend fun signIn(email: String, password: String): FirebaseUser {
        try {
            val res = auth.signInWithEmailAndPassword(email, password).await()
            return res.user ?: error("No se pudo iniciar sesión.")
        } catch (e: FirebaseAuthException) {
            throw Exception(mapAuthError(e.errorCode))
        }
    }

    suspend fun register(email: String, password: String): FirebaseUser {
        try {
            val res = auth.createUserWithEmailAndPassword(email, password).await()
            val user = res.user ?: error("No se pudo crear la cuenta.")
            val displayName = email.substringBefore("@")
            runCatching {
                user.updateProfile(
                    UserProfileChangeRequest.Builder().setDisplayName(displayName).build()
                ).await()
            }
            val profile = ensurePublicProfile(user)
            val emptyPayload = mapOf(
                "email" to (user.email ?: ""),
                "displayName" to displayName,
                "favorites" to emptyList<String>(),
                "saved" to emptyList<String>(),
                "following" to emptyList<String>(),
                "completed" to emptyList<String>(),
                "history" to emptyList<String>(),
                "recentVisits" to emptyList<String>(),
                "completedChapters" to emptyList<String>(),
                "claimedChapterRewards" to emptyList<String>(),
                "commentRewardCounts" to emptyMap<String, Int>(),
                "notificationsEnabled" to true,
                "fcmTokens" to emptyList<String>(),
                "readingTimeSeconds" to 0L,
                "readChapters" to emptyMap<String, Int>(),
                "readProgress" to emptyMap<String, Any>(),
                "coins" to 0,
                "inventory" to emptyList<Any>(),
                "activeFrame" to "default",
                "avatarId" to profile.avatarId,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(user.uid).set(emptyPayload).await()
            return user
        } catch (e: FirebaseAuthException) {
            throw Exception(mapAuthError(e.errorCode))
        }
    }

    fun signOut() {
        prefs.clearUserSessionData()
        auth.signOut()
    }

    private fun mapAuthError(code: String): String = when (code) {
        "ERROR_EMAIL_ALREADY_IN_USE" -> "Ese correo ya tiene una cuenta."
        "ERROR_INVALID_EMAIL" -> "El correo no es válido."
        "ERROR_WEAK_PASSWORD" -> "La contraseña debe tener al menos 6 caracteres."
        "ERROR_INVALID_CREDENTIAL", "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND" ->
            "Correo o contraseña incorrectos."
        "ERROR_TOO_MANY_REQUESTS" -> "Demasiados intentos. Prueba más tarde."
        "ERROR_NETWORK_REQUEST_FAILED" -> "Revisa tu conexión a internet."
        else -> "No se pudo completar. Revisa tus datos."
    }

    suspend fun ensurePublicProfile(user: FirebaseUser): UserProfile {
        val profileRef = db.collection("profiles").document(user.uid)
        val snap = profileRef.get(Source.SERVER).await()
        if (snap.exists()) {
            val inv = (snap.get("inventory") as? List<*>)?.mapNotNull { parseInventoryItem(it) } ?: emptyList()
            return UserProfile(
                uid = user.uid,
                username = snap.getString("username") ?: "lector",
                avatarId = snap.getString("avatarId") ?: "avatar_01",
                activeFrame = snap.getString("activeFrame") ?: "default",
                inventory = inv
            )
        }

        val base = (user.displayName ?: user.email?.substringBefore("@") ?: "lector")
            .lowercase()
            .replace(Regex("[^a-z0-9_]"), "")
            .take(20)
            .ifBlank { "lector" }

        db.runTransaction { tx ->
            val baseClaimRef = db.collection("usernameClaims").document(base)
            val baseClaim = tx.get(baseClaimRef)
            val finalUsername = if (baseClaim.exists() && baseClaim.getString("uid") != user.uid) {
                "${base}_${user.uid.take(5)}"
            } else {
                base
            }
            val finalClaimRef = db.collection("usernameClaims").document(finalUsername)
            val finalClaim = if (finalUsername == base) baseClaim else tx.get(finalClaimRef)
            if (finalClaim.exists() && finalClaim.getString("uid") != user.uid) {
                throw IllegalStateException("USERNAME_TAKEN")
            }

            tx.set(
                finalClaimRef,
                mapOf("uid" to user.uid, "createdAt" to FieldValue.serverTimestamp())
            )
            tx.set(
                profileRef,
                mapOf(
                    "uid" to user.uid,
                    "username" to finalUsername,
                    "avatarId" to "avatar_01",
                    "activeFrame" to "default",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        }.await()

        val created = profileRef.get().await()
        return UserProfile(
            uid = user.uid,
            username = created.getString("username") ?: base,
            avatarId = created.getString("avatarId") ?: "avatar_01",
            activeFrame = created.getString("activeFrame") ?: "default"
        )
    }

    suspend fun loadUserSession(user: FirebaseUser): UserSessionData {
        val profile = ensurePublicProfile(user)
        val userRef = db.collection("users").document(user.uid)
        val snap = userRef.get(Source.SERVER).await()

        if (!snap.exists()) {
            val payload = mapOf(
                "email" to (user.email ?: ""),
                "displayName" to (user.displayName ?: ""),
                "favorites" to emptyList<String>(),
                "saved" to emptyList<String>(),
                "following" to emptyList<String>(),
                "completed" to emptyList<String>(),
                "history" to emptyList<String>(),
                "recentVisits" to emptyList<String>(),
                "completedChapters" to emptyList<String>(),
                "claimedChapterRewards" to emptyList<String>(),
                "commentRewardCounts" to emptyMap<String, Int>(),
                "notificationsEnabled" to true,
                "fcmTokens" to emptyList<String>(),
                "readingTimeSeconds" to 0L,
                "readChapters" to emptyMap<String, Int>(),
                "readProgress" to emptyMap<String, Any>(),
                "coins" to 0,
                "inventory" to emptyList<Any>(),
                "activeFrame" to "default",
                "avatarId" to profile.avatarId,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            userRef.set(payload).await()
            return UserSessionData(
                user = user,
                publicProfile = profile,
                favorites = emptyList(),
                saved = emptyList(),
                following = emptyList(),
                completed = emptyList(),
                history = emptyList(),
                recentVisits = emptyList(),
                completedChapters = emptyList(),
                claimedChapterRewards = emptyList(),
                commentRewardCounts = emptyMap(),
                notificationsEnabled = true,
                readingTimeSeconds = 0L,
                readChapters = emptyMap(),
                readProgress = emptyMap(),
                coins = 0,
                inventory = emptyList(),
                activeFrame = "default",
                dailyRewardGranted = false
            )
        }

        val data = snap.data ?: emptyMap()
        val favorites = (data["favorites"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
        val saved = (data["saved"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
        val following = (data["following"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
        val completed = (data["completed"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
        val history = (data["history"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
        val recentVisits = (data["recentVisits"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
        val completedChapters = (data["completedChapters"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
        val claimedChapterRewards = (data["claimedChapterRewards"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
        val commentRewardCounts = mutableMapOf<String, Int>()
        (data["commentRewardCounts"] as? Map<*, *>)?.forEach { (k, v) ->
            val key = k?.toString() ?: return@forEach
            val count = (v as? Number)?.toInt() ?: return@forEach
            commentRewardCounts[key] = count
        }
        val notificationsEnabled = data["notificationsEnabled"] as? Boolean ?: true
        val readingTimeSeconds = (data["readingTimeSeconds"] as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L

        val readChapters = mutableMapOf<String, Int>()
        (data["readChapters"] as? Map<*, *>)?.forEach { (k, v) ->
            val key = k?.toString() ?: return@forEach
            val num = (v as? Number)?.toInt() ?: return@forEach
            readChapters[key] = num
        }

        val readProgress = mutableMapOf<String, ReadProgress>()
        (data["readProgress"] as? Map<*, *>)?.forEach { (k, v) ->
            val key = k?.toString() ?: return@forEach
            val map = v as? Map<*, *> ?: return@forEach
            readProgress[key] = ReadProgress(
                chapterId = (map["chapterId"] ?: "").toString(),
                chapterNumber = (map["chapterNumber"] as? Number)?.toInt() ?: 1,
                pageIndex = (map["pageIndex"] as? Number)?.toInt() ?: 0,
                scrollRatio = (map["scrollRatio"] as? Number)?.toDouble() ?: 0.0,
                updatedAt = (map["updatedAt"] as? Number)?.toLong() ?: 0L
            )
        }

        readChapters.forEach { (comicId, chapNum) ->
            if (!readProgress.containsKey(comicId) && chapNum > 0) {
                readProgress[comicId] = ReadProgress(
                    chapterId = "",
                    chapterNumber = chapNum,
                    pageIndex = 0,
                    scrollRatio = 0.0,
                    updatedAt = System.currentTimeMillis()
                )
            }
        }

        var coins = (data["coins"] as? Number)?.toInt() ?: 0
        val inventory = (data["inventory"] as? List<*>)?.mapNotNull { parseInventoryItem(it) } ?: emptyList()
        val activeFrame = (data["activeFrame"] as? String)?.ifBlank { "default" } ?: "default"
        val avatarId = (data["avatarId"] as? String)?.ifBlank { profile.avatarId } ?: profile.avatarId

        if (data["activeFrame"] == null || data["avatarId"] == null) {
            runCatching {
                userRef.update(mapOf("activeFrame" to activeFrame, "avatarId" to avatarId)).await()
            }
        }

        var dailyGranted = false
        val lastLoginMillis = toMillis(data["lastLoginReward"])
        val diffHours = (System.currentTimeMillis() - lastLoginMillis) / (1000.0 * 60.0 * 60.0)
        if (diffHours >= 24.0) {
            runCatching {
                userRef.update(
                    mapOf(
                        "lastLoginReward" to FieldValue.serverTimestamp(),
                        "coins" to FieldValue.increment(50)
                    )
                ).await()
                coins += 50
                dailyGranted = true
            }
        }

        val updatedProfile = profile.copy(avatarId = avatarId, activeFrame = activeFrame, inventory = inventory)
        return UserSessionData(
            user = user,
            publicProfile = updatedProfile,
            favorites = favorites,
            saved = saved,
            following = following,
            completed = completed,
            history = history,
            recentVisits = recentVisits,
            completedChapters = completedChapters,
            claimedChapterRewards = claimedChapterRewards,
            commentRewardCounts = commentRewardCounts,
            notificationsEnabled = notificationsEnabled,
            readingTimeSeconds = readingTimeSeconds,
            readChapters = readChapters,
            readProgress = readProgress,
            coins = coins,
            inventory = inventory,
            activeFrame = activeFrame,
            dailyRewardGranted = dailyGranted
        )
    }

    suspend fun syncLibrary(
        user: FirebaseUser,
        favorites: List<String>,
        saved: List<String>,
        following: List<String>,
        completed: List<String>,
        history: List<String>,
        recentVisits: List<String>,
        completedChapters: List<String>,
        readingTimeSeconds: Long,
        readChapters: Map<String, Int>,
        readProgress: Map<String, ReadProgress>,
        coins: Int,
        inventory: List<InventoryItem>,
        activeFrame: String,
        avatarId: String
    ) {
        val progressMap = readProgress.mapValues { (_, p) ->
            mapOf(
                "chapterId" to p.chapterId,
                "chapterNumber" to p.chapterNumber,
                "pageIndex" to p.pageIndex,
                "scrollRatio" to p.scrollRatio,
                "updatedAt" to p.updatedAt
            )
        }
        val invPayload = inventory.map { item ->
            mapOf(
                "type" to item.type,
                "name" to item.name,
                "asset" to item.asset,
                "telegramFileId" to item.telegramFileId,
                "file_id" to item.fileId,
                "rarity" to item.rarity,
                "chance" to item.chance,
                "price" to item.price
            )
        }
        val payload = mapOf(
            "email" to (user.email ?: ""),
            "displayName" to (user.displayName ?: ""),
            "favorites" to favorites,
            "saved" to saved,
            "following" to following,
            "completed" to completed,
            "history" to history,
            "recentVisits" to recentVisits,
            "completedChapters" to completedChapters,
            "readingTimeSeconds" to readingTimeSeconds,
            "readChapters" to readChapters,
            "readProgress" to progressMap,
            "coins" to coins,
            "inventory" to invPayload,
            "activeFrame" to activeFrame,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        db.collection("users").document(user.uid).set(payload, SetOptions.merge()).await()
        db.collection("profiles").document(user.uid).set(
            mapOf(
                "inventory" to invPayload,
                "activeFrame" to activeFrame,
                "avatarId" to avatarId
            ),
            SetOptions.merge()
        ).await()
    }

    suspend fun grantCoins(uid: String, amount: Int) {
        db.collection("users").document(uid)
            .update("coins", FieldValue.increment(amount.toLong()))
            .await()
    }

    /**
     * Registra uno o más capítulos como leídos de forma aditiva y atómica,
     * sin sobrescribir monedas ni el resto del documento del usuario.
     */
    suspend fun markChaptersCompleted(uid: String, chapterKeys: Collection<String>) {
        val clean = chapterKeys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (clean.isEmpty()) return
        db.collection("users").document(uid)
            .set(
                mapOf(
                    "completedChapters" to FieldValue.arrayUnion(*clean.toTypedArray()),
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            )
            .await()
    }

    suspend fun markChapterCompleted(uid: String, chapterKey: String) {
        markChaptersCompleted(uid, listOf(chapterKey))
    }

    /**
     * Otorga recompensa de lectura de capítulo de forma atómica.
     * Devuelve true solo la primera vez que se reclama ese capítulo para este usuario.
     * Nunca se ve afectado por "Marcar todo como leído" ni "Marcar todo como no leído".
     */
    suspend fun claimChapterRewardTransaction(
        uid: String,
        chapterKey: String,
        amount: Int = 20
    ): Boolean {
        val userRef = db.collection("users").document(uid)
        return db.runTransaction { tx ->
            val snap = tx.get(userRef)
            val claimed = (snap.get("claimedChapterRewards") as? List<*>)
                ?.mapNotNull { it?.toString() }
                .orEmpty()
            if (claimed.contains(chapterKey)) {
                return@runTransaction false
            }
            val updatedClaimed = claimed + chapterKey
            val currentCoins = (snap.get("coins") as? Number)?.toLong() ?: 0L
            tx.set(
                userRef,
                mapOf(
                    "claimedChapterRewards" to updatedClaimed,
                    "coins" to (currentCoins + amount.toLong()),
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            )
            true
        }.await()
    }

    suspend fun updateNotificationsEnabled(uid: String, enabled: Boolean) {
        db.collection("users").document(uid)
            .set(
                mapOf(
                    "notificationsEnabled" to enabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            )
            .await()
    }

    suspend fun registerFcmToken(uid: String, token: String) {
        val clean = token.trim()
        if (clean.isEmpty()) return
        db.collection("users").document(uid)
            .set(
                mapOf(
                    "fcmTokens" to FieldValue.arrayUnion(clean),
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            )
            .await()
    }

    suspend fun unregisterFcmToken(uid: String, token: String) {
        val clean = token.trim()
        if (clean.isEmpty()) return
        db.collection("users").document(uid)
            .update(
                mapOf(
                    "fcmTokens" to FieldValue.arrayRemove(clean),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            .await()
    }

    suspend fun isUsernameAvailable(username: String, currentUid: String): Boolean {
        val claimSnap = db.collection("usernameClaims").document(username).get().await()
        return !claimSnap.exists() || claimSnap.getString("uid") == currentUid
    }

    suspend fun savePublicProfile(
        uid: String,
        username: String,
        oldUsername: String,
        avatarId: String,
        activeFrame: String,
        inventory: List<InventoryItem>
    ): UserProfile {
        val claimRef = db.collection("usernameClaims").document(username)
        val newClaim = claimRef.get().await()
        if (newClaim.exists() && newClaim.getString("uid") != uid) {
            throw IllegalStateException("USERNAME_TAKEN")
        }

        val invPayload = inventory.map { item ->
            mapOf(
                "type" to item.type,
                "name" to item.name,
                "asset" to item.asset,
                "telegramFileId" to item.telegramFileId,
                "file_id" to item.fileId,
                "rarity" to item.rarity,
                "chance" to item.chance,
                "price" to item.price
            )
        }

        db.collection("profiles").document(uid).set(
            mapOf(
                "uid" to uid,
                "username" to username,
                "avatarId" to avatarId,
                "activeFrame" to activeFrame,
                "inventory" to invPayload,
                "updatedAt" to FieldValue.serverTimestamp()
            ),
            SetOptions.merge()
        ).await()

        db.collection("users").document(uid).update(
            mapOf("avatarId" to avatarId, "activeFrame" to activeFrame)
        ).await()

        if (oldUsername.isNotBlank() && oldUsername != username) {
            runCatching {
                val oldClaim = db.collection("usernameClaims").document(oldUsername).get().await()
                if (oldClaim.exists() && oldClaim.getString("uid") == uid) {
                    db.collection("usernameClaims").document(oldUsername).delete().await()
                }
            }
        }

        claimRef.set(
            mapOf("uid" to uid, "createdAt" to FieldValue.serverTimestamp()),
            SetOptions.merge()
        ).await()

        return UserProfile(
            uid = uid,
            username = username,
            avatarId = avatarId,
            activeFrame = activeFrame,
            inventory = inventory
        )
    }

    suspend fun loadPublicProfile(uid: String): UserProfile? {
        val profileSnap = db.collection("profiles").document(uid).get().await()
        if (profileSnap.exists()) {
            val data = profileSnap.data ?: emptyMap()
            val inv = (data["inventory"] as? List<*>)?.mapNotNull { parseInventoryItem(it) } ?: emptyList()
            val activeFrame = (data["activeFrame"] as? String)?.ifBlank { "default" } ?: "default"
            var avatarId = (data["avatarId"] as? String)?.takeIf {
                it.isNotBlank() && it != "undefined" && it != "null"
            }
            if (avatarId == null) {
                avatarId = inv.firstOrNull { it.type.equals("avatar", ignoreCase = true) }?.effectiveId
            }
            if (avatarId.isNullOrBlank()) avatarId = "avatar_01"
            val username = profileSnap.getString("username")?.takeIf { it.isNotBlank() } ?: "Lector"
            return UserProfile(
                uid = uid,
                username = username,
                avatarId = avatarId,
                activeFrame = activeFrame,
                inventory = inv
            )
        }
        return null
    }

    suspend fun loadRatingSummary(workId: String, baseRating: Double, uid: String?): RatingSummary {
        val snap = db.collection("works").document(workId).collection("ratings").get().await()
        val votes = snap.documents.mapNotNull { (it.get("value") as? Number)?.toInt() }
        val total = votes.size
        val average = when {
            total > 0 -> votes.sum().toDouble() / total
            baseRating > 0 -> baseRating
            else -> 0.0
        }
        val userVote = if (uid != null) {
            runCatching {
                val doc = db.collection("works").document(workId)
                    .collection("ratings").document(uid).get().await()
                (doc.get("value") as? Number)?.toInt()
            }.getOrNull()
        } else null

        return RatingSummary(average = average, totalVotes = total, userVote = userVote)
    }

    suspend fun submitRating(workId: String, uid: String, value: Int): Double {
        db.collection("works").document(workId)
            .collection("ratings").document(uid)
            .set(mapOf("value" to value, "updatedAt" to FieldValue.serverTimestamp()))
            .await()

        val snap = db.collection("works").document(workId).collection("ratings").get().await()
        val votes = snap.documents.mapNotNull { (it.get("value") as? Number)?.toInt() }
        val newAvg = if (votes.isNotEmpty()) {
            val avg = votes.sum().toDouble() / votes.size
            String.format(java.util.Locale.US, "%.1f", avg).toDouble()
        } else value.toDouble()

        db.collection("works").document(workId).update("rating", newAvg).await()
        return newAvg
    }

    suspend fun loadComments(comicId: String, chapter: Int, currentUid: String?): List<CommentThread> =
        coroutineScope {
            val snap = db.collection("comments")
                .whereEqualTo("comicId", comicId)
                .whereEqualTo("chapter", chapter)
                .limit(100)
                .get()
                .await()

            val rawRows = snap.documents.map { d ->
                val data = d.data ?: emptyMap()
                CommentItem(
                    id = d.id,
                    uid = (data["uid"] ?: "").toString(),
                    username = (data["username"] ?: "Lector").toString(),
                    avatarId = (data["avatarId"] ?: "avatar_01").toString(),
                    activeFrame = (data["activeFrame"] ?: "default").toString(),
                    comicId = (data["comicId"] ?: "").toString(),
                    comicTitle = (data["comicTitle"] ?: "").toString(),
                    chapter = (data["chapter"] as? Number)?.toInt() ?: 0,
                    text = (data["text"] ?: "").toString(),
                    replyTo = data["replyTo"] as? String,
                    replyToName = data["replyToName"] as? String,
                    createdAtMillis = toMillis(data["createdAt"])
                )
            }.sortedBy { it.createdAtMillis }

            if (rawRows.isEmpty()) return@coroutineScope emptyList()

            val uniqueUids = rawRows.map { it.uid }.filter { it.isNotBlank() }.distinct()
            val profilesMap = uniqueUids.map { uid ->
                async {
                    uid to runCatching {
                        val p = db.collection("profiles").document(uid).get().await()
                        if (p.exists()) {
                            Triple(
                                p.getString("username"),
                                p.getString("avatarId"),
                                p.getString("activeFrame")
                            )
                        } else null
                    }.getOrNull()
                }
            }.awaitAll().toMap()

            val likesMap = rawRows.map { row ->
                async {
                    row.id to runCatching {
                        val likesSnap = db.collection("comments").document(row.id)
                            .collection("likes").get().await()
                        val liked = currentUid != null && likesSnap.documents.any { it.id == currentUid }
                        likesSnap.size() to liked
                    }.getOrDefault(0 to false)
                }
            }.awaitAll().toMap()

            val enriched = rawRows.map { row ->
                val prof = profilesMap[row.uid]
                val likePair = likesMap[row.id] ?: (0 to false)
                row.copy(
                    username = prof?.first?.takeIf { it.isNotBlank() } ?: row.username,
                    avatarId = prof?.second?.takeIf { it.isNotBlank() } ?: row.avatarId,
                    activeFrame = prof?.third?.takeIf { it.isNotBlank() } ?: row.activeFrame,
                    likeCount = likePair.first,
                    likedByMe = likePair.second
                )
            }

            val rowById = enriched.associateBy { it.id }
            fun findRootParent(comment: CommentItem): String {
                var curr = comment
                val visited = mutableSetOf<String>()
                while (curr.replyTo != null && rowById.containsKey(curr.replyTo) && visited.add(curr.id)) {
                    curr = rowById.getValue(curr.replyTo!!)
                }
                return curr.id
            }

            val mains = mutableListOf<CommentItem>()
            val repliesMap = mutableMapOf<String, MutableList<CommentItem>>()
            enriched.forEach { item ->
                if (item.replyTo.isNullOrBlank()) {
                    mains.add(item)
                    repliesMap.putIfAbsent(item.id, mutableListOf())
                } else {
                    val rootId = findRootParent(item)
                    repliesMap.getOrPut(rootId) { mutableListOf() }.add(item)
                }
            }

            mains.map { main ->
                CommentThread(root = main, replies = repliesMap[main.id].orEmpty())
            }
        }

    suspend fun publishComment(
        user: FirebaseUser,
        profile: UserProfile,
        comic: Work,
        chapter: Int,
        text: String,
        replyToId: String?,
        replyToName: String?,
        grantReward: Boolean = true
    ): Int? {
        val finalText = if (!replyToId.isNullOrBlank() && !replyToName.isNullOrBlank()) {
            "@$replyToName $text"
        } else text

        val payload = hashMapOf<String, Any>(
            "uid" to user.uid,
            "username" to profile.username,
            "avatarId" to profile.avatarId,
            "activeFrame" to profile.activeFrame,
            "comicId" to comic.id,
            "comicTitle" to comic.title,
            "chapter" to chapter,
            "text" to finalText,
            "createdAt" to FieldValue.serverTimestamp()
        )
        if (!replyToId.isNullOrBlank()) {
            payload["replyTo"] = replyToId
            if (!replyToName.isNullOrBlank()) payload["replyToName"] = replyToName
        }

        db.collection("comments").add(payload).await()
        if (!grantReward) return null

        val rewardKey = "${comic.id}_$chapter"
        val userRef = db.collection("users").document(user.uid)
        return db.runTransaction { tx ->
            val snap = tx.get(userRef)
            val counts = (snap.get("commentRewardCounts") as? Map<*, *>)
                ?.entries
                ?.mapNotNull { (k, v) ->
                    val key = k?.toString() ?: return@mapNotNull null
                    val num = (v as? Number)?.toInt() ?: return@mapNotNull null
                    key to num
                }
                ?.toMap()
                ?.toMutableMap()
                ?: mutableMapOf()
            val prevCount = counts[rewardKey] ?: 0
            if (prevCount >= 3) {
                return@runTransaction null
            }
            val nextCount = prevCount + 1
            counts[rewardKey] = nextCount
            val currentCoins = (snap.get("coins") as? Number)?.toLong() ?: 0L
            tx.set(
                userRef,
                mapOf(
                    "commentRewardCounts" to counts,
                    "coins" to (currentCoins + 15L),
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            )
            nextCount
        }.await()
    }

    suspend fun deleteComment(commentId: String) {
        db.collection("comments").document(commentId).delete().await()
    }

    suspend fun toggleCommentLike(commentId: String, uid: String) {
        val likeRef = db.collection("comments").document(commentId).collection("likes").document(uid)
        val snap = likeRef.get().await()
        if (snap.exists()) {
            likeRef.delete().await()
        } else {
            likeRef.set(mapOf("uid" to uid, "createdAt" to FieldValue.serverTimestamp())).await()
        }
    }

    suspend fun openMysteryChest(uid: String, cost: Int = 500): ChestResult {
        val userRef = db.collection("users").document(uid)
        userRef.update("coins", FieldValue.increment(-cost.toLong())).await()

        val shopSnap = db.collection("shop_items").get().await()
        val items = shopSnap.documents.mapNotNull { d ->
            val map = d.data ?: return@mapNotNull null
            parseInventoryItem(map)
        }
        if (items.isEmpty()) {
            userRef.update("coins", FieldValue.increment(cost.toLong())).await()
            error("La tienda está vacía.")
        }

        val totalChance = items.sumOf { it.chance.coerceAtLeast(0.01) }
        var r = Random.nextDouble() * totalChance
        var reward = items.last()
        for (item in items) {
            val c = item.chance.coerceAtLeast(0.01)
            if (r < c) {
                reward = item
                break
            }
            r -= c
        }

        val userSnap = userRef.get().await()
        val existing = (userSnap.get("inventory") as? List<*>)?.mapNotNull { parseInventoryItem(it) } ?: emptyList()
        val isDuplicate = existing.any { it.name == reward.name }

        return if (isDuplicate) {
            val refund = (cost * 0.15).toInt()
            userRef.update("coins", FieldValue.increment(refund.toLong())).await()
            ChestResult.Duplicate(reward, refund)
        } else {
            val itemMap = mapOf(
                "type" to reward.type,
                "name" to reward.name,
                "asset" to reward.asset,
                "telegramFileId" to reward.telegramFileId,
                "file_id" to reward.fileId,
                "rarity" to reward.rarity,
                "chance" to reward.chance,
                "price" to reward.price
            )
            userRef.update("inventory", FieldValue.arrayUnion(itemMap)).await()
            ChestResult.NewReward(reward)
        }
    }

    suspend fun buyFrame(uid: String, frame: FrameCatalogItem): InventoryItem {
        val asset = "frame-${frame.id}"
        val newFrameMap = mapOf(
            "type" to "frame",
            "asset" to asset,
            "name" to frame.name,
            "price" to frame.price
        )
        val userRef = db.collection("users").document(uid)
        db.runTransaction { tx ->
            val snap = tx.get(userRef)
            if (!snap.exists()) throw IllegalStateException("USER_NOT_FOUND")
            val balance = (snap.get("coins") as? Number)?.toInt() ?: 0
            val currentInv = (snap.get("inventory") as? List<*>)?.mapNotNull { parseInventoryItem(it) } ?: emptyList()
            if (balance < frame.price) throw IllegalStateException("INSUFFICIENT_COINS")
            if (currentInv.any { it.type == "frame" && it.asset == asset }) {
                throw IllegalStateException("ALREADY_OWNED")
            }
            val updatedList = (snap.get("inventory") as? List<*>).orEmpty() + newFrameMap
            tx.update(
                userRef,
                mapOf(
                    "coins" to (balance - frame.price),
                    "inventory" to updatedList
                )
            )
        }.await()

        return InventoryItem(type = "frame", asset = asset, name = frame.name, price = frame.price)
    }

    suspend fun equipFrame(uid: String, frameValue: String) {
        val clean = if (frameValue.startsWith("frame-")) frameValue.removePrefix("frame-") else frameValue
        db.collection("users").document(uid).update("activeFrame", clean).await()
        db.collection("profiles").document(uid)
            .set(mapOf("activeFrame" to clean), SetOptions.merge()).await()
    }

    suspend fun sendErrorReport(title: String, chapterNumber: Int, message: String): Boolean =
        withContext(Dispatchers.IO) {
            val url = URL(NebulaConfig.REPORT_SCRIPT_URL)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Content-Type", "text/plain; charset=UTF-8")
            }
            val body = JSONObject().apply {
                put("titulo", title)
                put("capitulo", chapterNumber)
                put("mensaje", message)
            }.toString()

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(body)
                writer.flush()
            }
            val code = conn.responseCode
            conn.disconnect()
            code in 200..399
        }
}
