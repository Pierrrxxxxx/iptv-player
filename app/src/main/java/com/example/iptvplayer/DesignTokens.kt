package com.example.iptvplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Token warna utama yang diambil dari desain HTML "Daftar Channel (TV)". */
internal object IptvColors {
    val Background = Color(0xFF0B0E14)
    val Surface = Color(0xFF131823)
    val SurfaceHigh = Color(0xFF1A2130)
    val TextPrimary = Color(0xFFE3E7F0)
    val TextMuted = Color(0xFF9AA5B8)
    val TextCategory = Color(0xFFB9C2D3)
    val NavActiveBg = Color(0xFF2F4570)
    val NavActiveText = Color(0xFFD7E3FF)
    val Accent = Color(0xFFA8C7FA)
    val AccentOn = Color(0xFF062E6F)
    val FocusBg = Color(0xFFF4F6FB)
    val FocusText = Color(0xFF10141D)
    val Outline = Color(0xFF343D50)
    val Error = Color(0xFFF87171)
    val ErrorSoft = Color(0xFFFCA5A5)
}

/**
 * Ukuran desain untuk kanvas TV 960x540dp. Nilai px pada HTML (kanvas 1280x720)
 * dikonversi dengan faktor 0.75 (1280x720 px -> 960x540 dp).
 */
internal object TvDimens {
    // Sidebar & kategori
    val SidebarWidth = 210.dp
    val SidebarPaddingH = 15.dp
    val SidebarPaddingV = 27.dp
    val CategoryGap = 4.5.dp
    val CategoryHeight = 36.dp
    val CategoryRadius = 18.dp
    val CategoryPaddingH = 13.5.dp
    val MetaPaddingBottom = 10.5.dp
    val MetaFontSize = 10.5.sp
    val CategoryFontSize = 12.75.sp

    // Main & header
    val MainPaddingH = 30.dp
    val MainPaddingV = 27.dp
    val HeaderGap = 21.dp
    val HeaderSubtitleGap = 4.5.dp
    val HeaderTitleFontSize = 27.sp
    val HeaderSubtitleFontSize = 12.sp
    val HintFontSize = 10.5.sp
    val LoadingFontSize = 15.sp

    // Grid & tile
    val GridGap = 16.5.dp
    val TileHeight = 115.5.dp
    val TileRadius = 15.dp
    val TilePadding = 13.5.dp
    val TileFocusElevation = 13.5.dp
    val BadgeSize = 42.dp
    val BadgeRadius = 12.dp
    val BadgeFontSize = 13.5.sp
    val TileNameFontSize = 14.25.sp
    val TileSourceFontSize = 10.5.sp
    val FavoriteStarFontSize = 15.sp

    // Tombol & kartu
    val ButtonHeight = 36.dp
    val ButtonRadius = 18.dp
    val ButtonPaddingH = 13.5.dp
    val ButtonFontSize = 12.sp
    val BorderWidth = 1.5.dp
    val SetupMaxWidth = 570.dp
    val StatusMaxWidth = 450.dp
    val CardRadius = 15.dp
    val CardPadding = 18.dp
    val FieldRadius = 12.dp
    val FieldPadding = 13.5.dp
    val BodyFontSize = 12.sp
    val LabelFontSize = 12.75.sp
    val InputFontSize = 13.5.sp
    val ErrorTitleFontSize = 21.sp
    val PlayerTitleFontSize = 21.sp
    val PlayerHintFontSize = 10.5.sp
}

internal const val FAVORITES_CATEGORY = "★ Favorit"
private const val TV_CANVAS_WIDTH_DP = 960f
private const val TV_CANVAS_HEIGHT_DP = 540f

/**
 * Kanvas desain TV 960x540dp. Di layar yang lebih pendek (atau rasio berbeda),
 * seluruh isi kanvas diskalakan proporsional dan diletakkan di tengah layar.
 */
@Composable
internal fun ScaledTvCanvas(
    modifier: Modifier = Modifier,
    backgroundColor: Color? = IptvColors.Background,
    content: @Composable BoxScope.() -> Unit,
) {
    val baseModifier = if (backgroundColor != null) {
        modifier.fillMaxSize().background(backgroundColor)
    } else {
        modifier.fillMaxSize()
    }

    BoxWithConstraints(
        modifier = baseModifier,
        contentAlignment = Alignment.Center,
    ) {
        val scale = minOf(
            maxWidth.value / TV_CANVAS_WIDTH_DP,
            maxHeight.value / TV_CANVAS_HEIGHT_DP,
        )
        Box(
            modifier = Modifier.requiredSize(
                (TV_CANVAS_WIDTH_DP * scale).dp,
                (TV_CANVAS_HEIGHT_DP * scale).dp,
            ),
        ) {
            Box(
                modifier = Modifier
                    .requiredSize(TV_CANVAS_WIDTH_DP.dp, TV_CANVAS_HEIGHT_DP.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0f)
                    },
                content = content,
            )
        }
    }
}
