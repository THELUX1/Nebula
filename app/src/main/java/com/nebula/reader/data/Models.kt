package com.nebula.reader.data

data class Work(
    val id: String,
    val title: String,
    val author: String = "",
    val artist: String = "",
    val translator: String = "",
    val team: String = "",
    val type: String = "Manga",
    val status: String = "En emisión",
    val cover: String = "",
    val synopsis: String = "",
    val genres: List<String> = emptyList(),
    val altTitles: List<String> = emptyList(),
    val chaptersCount: Int = 0,
    val rating: Double = 0.0,
    val featured: Boolean = false,
    val featuredAtMillis: Long = 0L,
    val lastChapterUpdateMillis: Long = 0L,
    val publicationYear: Int = 0,
    val createdAtMillis: Long = 0L,
    val maintenanceNotice: String = "",
    val maintenanceNoticeVersion: Int = 1
) {
    val avgRatingLabel: String
        get() = if (rating > 0.0) String.format(java.util.Locale.US, "%.1f", rating) else "N/A"

    val isFinished: Boolean
        get() {
            val s = status.trim().lowercase(java.util.Locale.ROOT)
            return s.contains("final") ||
                s.contains("comple") ||
                s.contains("terminad") ||
                s.contains("finished")
        }

    val effectivePublicationYear: Int
        get() {
            if (publicationYear in 1900..2100) return publicationYear
            if (createdAtMillis > 0L) {
                val cal = java.util.Calendar.getInstance().apply { timeInMillis = createdAtMillis }
                val year = cal.get(java.util.Calendar.YEAR)
                if (year in 1900..2100) return year
            }
            return 0
        }
}

fun List<Work>.sortedForGenre(): List<Work> {
    val ongoing = filter { !it.isFinished }
    val finished = filter { it.isFinished }.sortedWith(
        compareByDescending<Work> { it.effectivePublicationYear }
            .thenByDescending { it.createdAtMillis }
    )
    return ongoing + finished
}

data class Chapter(
    val id: String,
    val number: Int,
    val title: String = "",
    val pages: List<String> = emptyList(),
    val createdAtMillis: Long = 0L
)

data class ReadProgress(
    val chapterId: String = "",
    val chapterNumber: Int = 1,
    val pageIndex: Int = 0,
    val scrollRatio: Double = 0.0,
    val updatedAt: Long = 0L
)

data class SeenWorkUpdate(
    val chaptersCount: Int = 0,
    val lastUpdateMillis: Long = 0L
)

data class InventoryItem(
    val type: String = "",
    val name: String = "",
    val asset: String = "",
    val telegramFileId: String = "",
    val fileId: String = "",
    val rarity: String = "",
    val chance: Double = 0.0,
    val price: Int = 0
) {
    val effectiveId: String
        get() = telegramFileId.ifBlank { asset.ifBlank { fileId } }
}

data class UserProfile(
    val uid: String = "",
    val username: String = "lector",
    val avatarId: String = "avatar_01",
    val activeFrame: String = "default",
    val inventory: List<InventoryItem> = emptyList()
)

data class RatingSummary(
    val average: Double = 0.0,
    val totalVotes: Int = 0,
    val userVote: Int? = null
)

data class CommentItem(
    val id: String,
    val uid: String,
    val username: String,
    val avatarId: String,
    val activeFrame: String,
    val comicId: String,
    val comicTitle: String,
    val chapter: Int,
    val text: String,
    val replyTo: String? = null,
    val replyToName: String? = null,
    val createdAtMillis: Long = 0L,
    val likeCount: Int = 0,
    val likedByMe: Boolean = false
)

data class CommentThread(
    val root: CommentItem,
    val replies: List<CommentItem>
)

data class FrameCatalogItem(
    val id: String,
    val name: String,
    val price: Int
)

object FrameCatalog {
    val ALL_FRAMES = listOf(
        FrameCatalogItem("common", "Común", 200),
        FrameCatalogItem("rare", "Raro", 450),
        FrameCatalogItem("epic", "Épico", 600),
        FrameCatalogItem("legendary", "Legendario", 1000),
        FrameCatalogItem("mythic", "Mítico", 1500),
        FrameCatalogItem("ondas", "Ondas de Energía", 2000),
        FrameCatalogItem("corona", "Corona Real", 2500),
        FrameCatalogItem("ciberpunk", "Ciberpunk", 3000),
        FrameCatalogItem("fuegohelado", "Fuego Helado", 3500),
        FrameCatalogItem("portal", "Portal Espacial", 5000),
        FrameCatalogItem("ondas2", "Ondas Expansivas", 2200),
        FrameCatalogItem("orbita", "Órbita", 2800),
        FrameCatalogItem("runas", "Runas Mágicas", 3200),
        FrameCatalogItem("plasma", "Plasma", 3800),
        FrameCatalogItem("naturaleza", "Naturaleza", 4000),
        FrameCatalogItem("cristal", "Cristal", 4500),
        FrameCatalogItem("materia", "Materia Oscura", 5500),
        FrameCatalogItem("holografico", "Holográfico", 6500),
        FrameCatalogItem("destellos", "Destellos Celestiales", 7500),
        FrameCatalogItem("alas", "Alas de Luz", 8500),
        FrameCatalogItem("liquido", "Energía Líquida", 9000),
        FrameCatalogItem("fragmentos", "Fragmentos Dimensionales", 9500),
        FrameCatalogItem("solar", "Dios Solar", 11000),
        FrameCatalogItem("espinas", "Corona de Espinas", 12000),
        FrameCatalogItem("electrico", "Tormenta Eléctrica", 13500),
        FrameCatalogItem("nova", "Nova Cósmica", 16000)
    )
}

enum class LibraryListType(val label: String) {
    FAVORITES("Favoritos"),
    SAVED("Guardados"),
    FOLLOWING("Siguiendo"),
    COMPLETED("Terminados"),
    HISTORY("Historial")
}

sealed class ChestResult {
    data class NewReward(val item: InventoryItem) : ChestResult()
    data class Duplicate(val item: InventoryItem, val refundCoins: Int) : ChestResult()
}

sealed class NavDestination {
    data class Tab(val tab: MainTab) : NavDestination()
    data class Genre(val genre: String) : NavDestination()
    data object History : NavDestination()
    data class Detail(val comicId: String) : NavDestination()
    data class Reader(
        val comic: Work,
        val chapter: Chapter,
        val initialPageIndex: Int = 0
    ) : NavDestination()
    data class PublicProfile(val uid: String) : NavDestination()
}

enum class MainTab(val label: String) {
    HOME("Inicio"),
    CATALOG("Series"),
    RANKING("Rankings"),
    CHAPTERS("Capítulos"),
    PROFILE("Perfil")
}
