package com.nebula.reader

import java.net.URLEncoder

object NebulaConfig {
    const val WORKER_URL = "https://nebula-upload.cristiandeniz669.workers.dev"
    const val REPORT_SCRIPT_URL =
        "https://script.google.com/macros/s/AKfycbyu8iI8vjRcB9ggY1qOvK0om9x9I-wB-VoX4hRSG-DWi4CNnE3Utxa7-Ys5T8KWuRufzg/exec"

    // Configuración Firebase del proyecto Nébula (stream-hs)
    const val FIREBASE_API_KEY = "AIzaSyBBb2gnOqhAvWnzKBLo-m6bUC_UOYcs2XU"
    const val FIREBASE_PROJECT_ID = "stream-hs"
    const val FIREBASE_STORAGE_BUCKET = "stream-hs.firebasestorage.app"
    const val FIREBASE_MESSAGING_SENDER_ID = "875656637210"
    const val FIREBASE_APP_ID = "1:875656637210:web:2f8978871a7be4bcd31aa3"

    // Configuración Unity LevelPlay 9.8.0 (exclusivamente Interstitial)
    const val LEVELPLAY_APP_KEY = "2b1efdbed"
    const val LEVELPLAY_INTERSTITIAL_AD_UNIT_ID = "a2l1oqoin56sqxgx"
    const val INTERSTITIAL_MIN_INTERVAL_MS = 5L * 60L * 1000L
    const val INTERSTITIAL_MIN_SECTION_INTERACTIONS = 10
    const val INTERSTITIAL_APP_OPEN_EVERY = 2
    const val STARTUP_INTERSTITIAL_WINDOW_MS = 15_000L

    // Feature flag para Unity LevelPlay
    const val ENABLE_LEVELPLAY_INTERSTITIAL = true

    // Actualizaciones automáticas mediante API pública de GitHub Releases (sin tokens privados).
    // GitHub Actions inyecta automáticamente BuildConfig.GITHUB_REPOSITORY ("usuario/repositorio").
    // Para compilaciones locales, puedes indicar tu usuario u organización aquí.
    const val GITHUB_RELEASES_OWNER = ""
    const val GITHUB_RELEASES_REPO = "Nebula"
    const val UPDATE_DISMISS_COOLDOWN_MS = 24L * 60L * 60L * 1000L

    fun githubRepositorySlug(): String {
        val fromBuild = BuildConfig.GITHUB_REPOSITORY.trim()
        if (fromBuild.contains("/")) return fromBuild
        val owner = GITHUB_RELEASES_OWNER.trim()
        val repo = GITHUB_RELEASES_REPO.trim()
        return if (owner.isNotEmpty() && repo.isNotEmpty()) "$owner/$repo" else ""
    }

    val DEFAULT_AVATARS = (1..8).map { i -> "avatar_${i.toString().padStart(2, '0')}" }

    val GENRE_ORDER = listOf(
        "Acción",
        "Fantasía",
        "Romance",
        "Aventura",
        "Drama",
        "Misterio",
        "Ciencia ficción",
        "Terror"
    )

    val GENRE_ICONS = mapOf(
        "Acción" to "⚔",
        "Fantasía" to "✧",
        "Romance" to "❤",
        "Drama" to "◈",
        "Aventura" to "➶",
        "Terror" to "☾",
        "Ciencia ficción" to "⚡︎",
        "Misterio" to "⌕",
        "Comedia" to "☺",
        "Psicológico" to "◐",
        "Sobrenatural" to "✦"
    )

    val CATALOG_TYPES = listOf("Todos", "Manga", "Manhwa", "Manhua", "Webtoon", "Cómic", "Novela")

    fun workerImageUrl(fileId: String): String {
        val trimmed = fileId.trim()
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        return "$WORKER_URL/?file_id=$encoded"
    }

    fun avatarModel(avatarId: String?): String {
        val raw = (avatarId ?: "avatar_01").trim().ifEmpty { "avatar_01" }
        return if (raw.startsWith("avatar_") || raw.all { it.isDigit() }) {
            val num = raw.removePrefix("avatar_").toIntOrNull()?.coerceIn(1, 9) ?: 1
            "file:///android_asset/avatars/avatar_${num.toString().padStart(2, '0')}.png"
        } else {
            workerImageUrl(raw)
        }
    }
}
