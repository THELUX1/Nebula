package com.nebula.reader.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nebula.reader.ui.theme.LocalNebulaColors
import java.util.Locale

enum class WorkPublicationStatus {
    ONGOING,
    PAUSED,
    FINISHED
}

fun resolveWorkPublicationStatus(status: String): WorkPublicationStatus {
    val s = status.trim().lowercase(Locale.ROOT)
    return when {
        s.contains("final") ||
            s.contains("comple") ||
            s.contains("terminad") ||
            s.contains("finished") ||
            s.contains("conclu") -> WorkPublicationStatus.FINISHED

        s.contains("paus") ||
            s.contains("hiat") ||
            s.contains("detenid") ||
            s.contains("suspend") ||
            s.contains("espera") -> WorkPublicationStatus.PAUSED

        else -> WorkPublicationStatus.ONGOING
    }
}

fun workStatusColor(status: String, isDark: Boolean): Color {
    return when (resolveWorkPublicationStatus(status)) {
        WorkPublicationStatus.ONGOING -> if (isDark) Color(0xFF81C784) else Color(0xFF2E7D32)
        WorkPublicationStatus.PAUSED -> if (isDark) Color(0xFF64B5F6) else Color(0xFF1565C0)
        WorkPublicationStatus.FINISHED -> if (isDark) Color(0xFFE57373) else Color(0xFFC62828)
    }
}

@Composable
fun WorkStatusBadge(
    status: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onDarkSurface: Boolean = false
) {
    val clean = status.trim()
    if (clean.isEmpty()) return

    val colors = LocalNebulaColors.current
    val useDarkPalette = colors.isDark || onDarkSurface
    val accent = workStatusColor(clean, isDark = useDarkPalette)
    val bgColor = if (onDarkSurface) {
        Color(0xCC12100E)
    } else {
        accent.copy(alpha = if (colors.isDark) 0.14f else 0.11f)
    }
    val borderColor = accent.copy(alpha = if (onDarkSurface) 0.68f else 0.45f)

    Surface(
        shape = RoundedCornerShape(if (compact) 8.dp else 14.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
    ) {
        Text(
            text = "● $clean",
            color = accent,
            fontSize = if (compact) 8.sp else 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = if (compact) 0.3.sp else 0.6.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(
                horizontal = if (compact) 6.dp else 11.dp,
                vertical = if (compact) 2.5.dp else 5.dp
            )
        )
    }
}
