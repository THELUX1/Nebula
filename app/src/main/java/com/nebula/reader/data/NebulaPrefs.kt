package com.nebula.reader.data

import android.content.Context
import com.nebula.reader.night.NebulaNightSettings
import org.json.JSONArray
import org.json.JSONObject

class NebulaPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("nebula_prefs", Context.MODE_PRIVATE)

    var isDarkTheme: Boolean
        get() = prefs.getString("nebula-theme", "dark") != "light"
        set(value) {
            prefs.edit().putString("nebula-theme", if (value) "dark" else "light").apply()
        }

    fun getNebulaNightSettings(): NebulaNightSettings = NebulaNightSettings(
        enabled = prefs.getBoolean("nebula_night_enabled", false),
        intensity = prefs.getFloat("nebula_night_intensity", 0.86f).coerceIn(0.45f, 1.0f),
        preserveColorIllustrations = prefs.getBoolean("nebula_night_preserve_color", true),
        betaAccepted = prefs.getBoolean("nebula_night_beta_accepted", false)
    )

    fun saveNebulaNightSettings(settings: NebulaNightSettings) {
        prefs.edit()
            .putBoolean("nebula_night_enabled", settings.enabled)
            .putFloat("nebula_night_intensity", settings.clampedIntensity)
            .putBoolean("nebula_night_preserve_color", settings.preserveColorIllustrations)
            .putBoolean("nebula_night_beta_accepted", settings.betaAccepted)
            .apply()
    }

    fun getStringList(key: String): List<String> {
        val raw = prefs.getString(key, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i -> arr.optString(i) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    fun saveStringList(key: String, list: List<String>) {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        prefs.edit().putString(key, arr.toString()).apply()
    }

    fun getReadChapters(): Map<String, Int> {
        val raw = prefs.getString("nebula-read", "{}") ?: "{}"
        return runCatching {
            val obj = JSONObject(raw)
            val map = mutableMapOf<String, Int>()
            obj.keys().forEach { k -> map[k] = obj.optInt(k, 0) }
            map
        }.getOrDefault(emptyMap())
    }

    fun saveReadChapters(map: Map<String, Int>) {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString("nebula-read", obj.toString()).apply()
    }

    fun getReadProgress(): Map<String, ReadProgress> {
        val raw = prefs.getString("nebula-read-progress", "{}") ?: "{}"
        return runCatching {
            val obj = JSONObject(raw)
            val map = mutableMapOf<String, ReadProgress>()
            obj.keys().forEach { k ->
                val item = obj.optJSONObject(k)
                if (item != null) {
                    map[k] = ReadProgress(
                        chapterId = item.optString("chapterId", ""),
                        chapterNumber = item.optInt("chapterNumber", 1),
                        pageIndex = item.optInt("pageIndex", 0),
                        scrollRatio = item.optDouble("scrollRatio", 0.0),
                        updatedAt = item.optLong("updatedAt", 0L)
                    )
                }
            }
            map
        }.getOrDefault(emptyMap())
    }

    fun saveReadProgress(map: Map<String, ReadProgress>) {
        val obj = JSONObject()
        map.forEach { (k, v) ->
            obj.put(
                k,
                JSONObject().apply {
                    put("chapterId", v.chapterId)
                    put("chapterNumber", v.chapterNumber)
                    put("pageIndex", v.pageIndex)
                    put("scrollRatio", v.scrollRatio)
                    put("updatedAt", v.updatedAt)
                }
            )
        }
        prefs.edit().putString("nebula-read-progress", obj.toString()).apply()
    }

    fun getClaimedChapterRewards(): List<String> =
        getStringList("nebula-claimed-chapter-rewards")

    fun saveClaimedChapterRewards(list: List<String>) {
        saveStringList("nebula-claimed-chapter-rewards", list.distinct())
    }

    fun isChapterRewardClaimed(chapterKey: String): Boolean =
        prefs.getBoolean("claimed_$chapterKey", false) ||
            getClaimedChapterRewards().contains(chapterKey)

    fun markChapterRewardClaimed(chapterKey: String) {
        val current = getClaimedChapterRewards().toMutableSet()
        current.add(chapterKey)
        saveStringList("nebula-claimed-chapter-rewards", current.toList())
        prefs.edit().putBoolean("claimed_$chapterKey", true).apply()
    }

    fun getPendingCompletedChapters(): List<String> =
        getStringList("nebula-pending-completed-chapters")

    fun addPendingCompletedChapters(keys: Collection<String>) {
        if (keys.isEmpty()) return
        val current = getPendingCompletedChapters().toMutableSet()
        var changed = false
        keys.forEach { k ->
            if (k.isNotBlank() && current.add(k)) {
                changed = true
            }
        }
        if (changed) {
            saveStringList("nebula-pending-completed-chapters", current.toList())
        }
    }

    fun removePendingCompletedChapters(keys: Collection<String>) {
        if (keys.isEmpty()) return
        val removeSet = keys.toSet()
        val remaining = getPendingCompletedChapters().filterNot { it in removeSet }
        saveStringList("nebula-pending-completed-chapters", remaining)
    }

    fun removePendingCompletedChaptersForWork(workId: String, explicitKeys: Set<String> = emptySet()) {
        if (workId.isBlank()) return
        val prefix = "${workId}_"
        val remaining = getPendingCompletedChapters().filterNot { key ->
            key.startsWith(prefix) || key in explicitKeys
        }
        saveStringList("nebula-pending-completed-chapters", remaining)
    }

    var notificationsEnabled: Boolean
        get() = prefs.getBoolean("nebula_notifications_enabled", true)
        set(value) {
            prefs.edit().putBoolean("nebula_notifications_enabled", value).apply()
        }

    var lastSyncedFcmToken: String
        get() = prefs.getString("nebula_last_fcm_token", "").orEmpty()
        set(value) {
            prefs.edit().putString("nebula_last_fcm_token", value).apply()
        }

    var notificationPermissionRequestedOnce: Boolean
        get() = prefs.getBoolean("nebula_notif_permission_requested_once", false)
        set(value) {
            prefs.edit().putBoolean("nebula_notif_permission_requested_once", value).apply()
        }

    fun getReadingTimeSeconds(): Long =
        prefs.getLong("nebula-reading-time-sec", 0L).coerceAtLeast(0L)

    fun saveReadingTimeSeconds(seconds: Long) {
        prefs.edit().putLong("nebula-reading-time-sec", seconds.coerceAtLeast(0L)).apply()
    }

    var lastInterstitialShownAtMillis: Long
        get() = prefs.getLong("nebula_last_interstitial_shown_at", 0L).coerceAtLeast(0L)
        set(value) {
            prefs.edit().putLong("nebula_last_interstitial_shown_at", value.coerceAtLeast(0L)).apply()
        }

    var appOpenCount: Int
        get() = prefs.getInt("nebula_app_open_count", 0).coerceAtLeast(0)
        set(value) {
            prefs.edit().putInt("nebula_app_open_count", value.coerceAtLeast(0)).apply()
        }

    var sectionInteractionCount: Int
        get() = prefs.getInt("nebula_section_interaction_count", 0).coerceAtLeast(0)
        set(value) {
            prefs.edit().putInt("nebula_section_interaction_count", value.coerceAtLeast(0)).apply()
        }

    var lastAdBlockNoticeShownAtMillis: Long
        get() = prefs.getLong("nebula_last_adblock_notice_shown_at", 0L).coerceAtLeast(0L)
        set(value) {
            prefs.edit().putLong("nebula_last_adblock_notice_shown_at", value.coerceAtLeast(0L)).apply()
        }

    fun canShowAdBlockNoticeNow(cooldownMs: Long = DEFAULT_ADBLOCK_NOTICE_COOLDOWN_MS): Boolean {
        val lastShown = lastAdBlockNoticeShownAtMillis
        if (lastShown <= 0L) return true
        val elapsed = System.currentTimeMillis() - lastShown
        if (elapsed < 0L) return true
        return elapsed >= cooldownMs
    }

    var dismissedUpdateVersionCode: Int
        get() = prefs.getInt("nebula_dismissed_update_version_code", 0).coerceAtLeast(0)
        set(value) {
            prefs.edit().putInt("nebula_dismissed_update_version_code", value.coerceAtLeast(0)).apply()
        }

    var dismissedUpdateAtMillis: Long
        get() = prefs.getLong("nebula_dismissed_update_at", 0L).coerceAtLeast(0L)
        set(value) {
            prefs.edit().putLong("nebula_dismissed_update_at", value.coerceAtLeast(0L)).apply()
        }

    fun markUpdateDismissed(versionCode: Int) {
        prefs.edit()
            .putInt("nebula_dismissed_update_version_code", versionCode.coerceAtLeast(0))
            .putLong("nebula_dismissed_update_at", System.currentTimeMillis())
            .apply()
    }

    fun isUpdateDismissedRecently(versionCode: Int, cooldownMs: Long): Boolean {
        if (versionCode <= 0 || dismissedUpdateVersionCode != versionCode) return false
        val last = dismissedUpdateAtMillis
        if (last <= 0L) return false
        val elapsed = System.currentTimeMillis() - last
        if (elapsed < 0L) return false
        return elapsed < cooldownMs
    }

    companion object {
        const val DEFAULT_ADBLOCK_NOTICE_COOLDOWN_MS = 12L * 60L * 60L * 1000L
    }

    fun getSeenWorkUpdates(): Map<String, SeenWorkUpdate> {
        val raw = prefs.getString("nebula-seen-work-updates", "{}") ?: "{}"
        return runCatching {
            val obj = JSONObject(raw)
            val map = mutableMapOf<String, SeenWorkUpdate>()
            obj.keys().forEach { k ->
                val item = obj.optJSONObject(k)
                if (item != null) {
                    map[k] = SeenWorkUpdate(
                        chaptersCount = item.optInt("chaptersCount", 0),
                        lastUpdateMillis = item.optLong("lastUpdateMillis", 0L)
                    )
                }
            }
            map
        }.getOrDefault(emptyMap())
    }

    fun saveSeenWorkUpdates(map: Map<String, SeenWorkUpdate>) {
        val obj = JSONObject()
        map.forEach { (k, v) ->
            obj.put(
                k,
                JSONObject().apply {
                    put("chaptersCount", v.chaptersCount)
                    put("lastUpdateMillis", v.lastUpdateMillis)
                }
            )
        }
        prefs.edit().putString("nebula-seen-work-updates", obj.toString()).apply()
    }

    fun getCommentRewardCount(uid: String, comicId: String, chapter: Int): Int =
        prefs.getInt("comment_rewards_${uid}_${comicId}_$chapter", 0)

    fun setCommentRewardCount(uid: String, comicId: String, chapter: Int, count: Int) {
        prefs.edit().putInt("comment_rewards_${uid}_${comicId}_$chapter", count.coerceAtLeast(0)).apply()
    }

    fun incrementCommentRewardCount(uid: String, comicId: String, chapter: Int): Int {
        val next = getCommentRewardCount(uid, comicId, chapter) + 1
        prefs.edit().putInt("comment_rewards_${uid}_${comicId}_$chapter", next).apply()
        return next
    }

    fun isMaintenanceNoticeSeen(uid: String, comicId: String, version: Int): Boolean =
        prefs.getBoolean("notice_seen_${uid}_${comicId}_v$version", false)

    fun markMaintenanceNoticeSeen(uid: String, comicId: String, version: Int) {
        prefs.edit().putBoolean("notice_seen_${uid}_${comicId}_v$version", true).apply()
    }

    fun getWorksCacheVersion(): String? {
        if (prefs.getInt("nebula-cache-works-schema", 0) != 2) return null
        return prefs.getString("nebula-cache-works-ver", null)
    }

    fun saveWorksCache(works: List<Work>, version: String?) {
        val arr = JSONArray()
        works.forEach { w ->
            arr.put(
                JSONObject().apply {
                    put("id", w.id)
                    put("title", w.title)
                    put("author", w.author)
                    put("artist", w.artist)
                    put("translator", w.translator)
                    put("team", w.team)
                    put("type", w.type)
                    put("status", w.status)
                    put("cover", w.cover)
                    put("synopsis", w.synopsis)
                    put("genres", JSONArray(w.genres))
                    put("altTitles", JSONArray(w.altTitles))
                    put("chaptersCount", w.chaptersCount)
                    put("rating", w.rating)
                    put("featured", w.featured)
                    put("featuredAtMillis", w.featuredAtMillis)
                    put("lastChapterUpdateMillis", w.lastChapterUpdateMillis)
                    put("publicationYear", w.publicationYear)
                    put("createdAtMillis", w.createdAtMillis)
                    put("maintenanceNotice", w.maintenanceNotice)
                    put("maintenanceNoticeVersion", w.maintenanceNoticeVersion)
                }
            )
        }
        prefs.edit()
            .putString("nebula-cache-works", arr.toString())
            .putString("nebula-cache-works-ver", version ?: "")
            .putInt("nebula-cache-works-schema", 2)
            .apply()
    }

    fun getCachedWorks(): List<Work> {
        val raw = prefs.getString("nebula-cache-works", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                Work(
                    id = o.optString("id"),
                    title = o.optString("title"),
                    author = o.optString("author", ""),
                    artist = o.optString("artist", ""),
                    translator = o.optString("translator", ""),
                    team = o.optString("team", ""),
                    type = o.optString("type", "Manga"),
                    status = o.optString("status", "En emisión"),
                    cover = o.optString("cover", ""),
                    synopsis = o.optString("synopsis", ""),
                    genres = jsonArrayToList(o.optJSONArray("genres")),
                    altTitles = jsonArrayToList(o.optJSONArray("altTitles")),
                    chaptersCount = o.optInt("chaptersCount", 0),
                    rating = o.optDouble("rating", 0.0),
                    featured = o.optBoolean("featured", false),
                    featuredAtMillis = o.optLong("featuredAtMillis", 0L),
                    lastChapterUpdateMillis = o.optLong("lastChapterUpdateMillis", 0L),
                    publicationYear = o.optInt("publicationYear", 0),
                    createdAtMillis = o.optLong("createdAtMillis", 0L),
                    maintenanceNotice = o.optString("maintenanceNotice", ""),
                    maintenanceNoticeVersion = o.optInt("maintenanceNoticeVersion", 1)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun getCachedChaptersVersion(workId: String): Long =
        prefs.getLong("nebula-cache-chaptersver-$workId", 0L)

    fun saveChaptersCache(workId: String, chapters: List<Chapter>, version: Long) {
        val arr = JSONArray()
        chapters.forEach { c ->
            arr.put(
                JSONObject().apply {
                    put("id", c.id)
                    put("number", c.number)
                    put("title", c.title)
                    put("pages", JSONArray(c.pages))
                    put("createdAtMillis", c.createdAtMillis)
                }
            )
        }
        prefs.edit()
            .putString("nebula-cache-chapters-$workId", arr.toString())
            .putLong("nebula-cache-chaptersver-$workId", version)
            .apply()
    }

    fun getCachedChapters(workId: String): List<Chapter> {
        val raw = prefs.getString("nebula-cache-chapters-$workId", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                Chapter(
                    id = o.optString("id"),
                    number = o.optInt("number", 0),
                    title = o.optString("title", ""),
                    pages = jsonArrayToList(o.optJSONArray("pages")),
                    createdAtMillis = o.optLong("createdAtMillis", 0L)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun clearUserSessionData() {
        val editor = prefs.edit()
        prefs.all.keys.forEach { key ->
            if (key == "nebula-favs" ||
                key == "nebula-saved" ||
                key == "nebula-following" ||
                key == "nebula-completed" ||
                key == "nebula-history" ||
                key == "nebula-recent-visits" ||
                key == "nebula-completed-chapters" ||
                key == "nebula-pending-completed-chapters" ||
                key == "nebula-claimed-chapter-rewards" ||
                key == "nebula-reading-time-sec" ||
                key == "nebula-seen-work-updates" ||
                key == "nebula-read" ||
                key == "nebula-read-progress" ||
                key == "nebula-cache-works" ||
                key == "nebula-cache-works-ver" ||
                key == "nebula_last_fcm_token" ||
                key.startsWith("nebula-cache-chapters-") ||
                key.startsWith("nebula-cache-chaptersver-") ||
                key.startsWith("claimed_")
            ) {
                editor.remove(key)
            }
        }
        editor.apply()
    }

    private fun jsonArrayToList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i -> arr.optString(i) }.filter { it.isNotBlank() }
    }
}
