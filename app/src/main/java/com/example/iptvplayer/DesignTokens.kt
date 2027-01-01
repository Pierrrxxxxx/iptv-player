package com.example.iptvplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Token warna utama bernuansa modern Google Blue (dark tonal) selaras dengan icon aplikasi. */
internal object IptvColors {
    val Background = Color(0xFF0B1018)
    val BackgroundGlow = Color(0x221A73E8)
    val Surface = Color(0xFF111827)
    val SurfaceHigh = Color(0xFF182235)
    val SurfaceHighest = Color(0xFF212F47)
    val TextPrimary = Color(0xFFEFF4FC)
    val TextMuted = Color(0xFF93A6C4)
    val TextCategory = Color(0xFFC5D2E6)
    val NavActiveBg = Color(0xFF1A3A6E)
    val NavActiveText = Color(0xFFDCEBFF)
    val Accent = Color(0xFF7CB4FF)
    val AccentStrong = Color(0xFF1A73E8)
    val AccentMid = Color(0xFF4285F4)
    val AccentIce = Color(0xFFDCEBFF)
    val AccentOn = Color(0xFF062A63)
    val FocusBg = Color(0xFFF4F8FF)
    val FocusText = Color(0xFF0B192E)
    val FocusMuted = Color(0xFF445978)
    val Outline = Color(0xFF334766)
    val OutlineVariant = Color(0xFF1F2B40)
    val FavoriteGold = Color(0xFFFBBF24)
    val Error = Color(0xFFF87171)
    val ErrorSoft = Color(0xFFFCA5A5)
}

/**
 * Ukuran desain untuk kanvas TV 960x540dp. Nilai px pada HTML (kanvas 1280x720)
 * dikonversi dengan faktor 0.75 (1280x720 px -> 960x540 dp).
 */
internal object TvDimens {
    // Sidebar & kategori
    val SidebarWidth = 216.dp
    val SidebarPaddingH = 14.dp
    val SidebarPaddingV = 22.dp
    val CategoryGap = 4.dp
    val CategoryHeight = 36.dp
    val CategoryRadius = 18.dp
    val CategoryPaddingH = 13.dp
    val MetaPaddingBottom = 12.dp
    val MetaFontSize = 10.sp
    val CategoryFontSize = 12.25.sp

    // Main & header
    val MainPaddingH = 26.dp
    val MainPaddingV = 22.dp
    val HeaderGap = 18.dp
    val HeaderSubtitleGap = 4.dp
    val HeaderTitleFontSize = 25.sp
    val HeaderSubtitleFontSize = 11.sp
    val HintFontSize = 9.5.sp
    val LoadingFontSize = 14.sp

    // Grid & tile
    val GridGap = 13.dp
    val TileHeight = 116.dp
    val TileRadius = 18.dp
    val TilePadding = 13.dp
    val TileFocusElevation = 10.dp
    val BadgeSize = 44.dp
    val BadgeRadius = 13.dp
    val BadgeFontSize = 13.5.sp
    val TileNameFontSize = 13.5.sp
    val TileSourceFontSize = 10.sp
    val FavoriteStarFontSize = 13.5.sp

    // Tombol & kartu
    val ButtonHeight = 36.dp
    val ButtonRadius = 18.dp
    val ButtonPaddingH = 13.5.dp
    val ButtonFontSize = 12.sp
    val BorderWidth = 1.5.dp
    val HairlineBorderWidth = 1.dp
    val FocusBorderWidth = 2.dp
    val SetupMaxWidth = 570.dp
    val StatusMaxWidth = 450.dp
    val CardRadius = 20.dp
    val CardPadding = 20.dp
    val FieldRadius = 14.dp
    val FieldPadding = 13.5.dp
    val BodyFontSize = 12.sp
    val LabelFontSize = 12.75.sp
    val InputFontSize = 13.5.sp
    val ErrorTitleFontSize = 21.sp
    val PlayerTitleFontSize = 21.sp
    val PlayerHintFontSize = 10.5.sp
}

internal const val FAVORITES_CATEGORY = "★ Favorit"

/**
 * Root kanvas desain TV 960x540dp.
 *
 * LocalDensity di-override dengan density = min(lebarPx / 960, tinggiPx / 540),
 * sedangkan fontScale tetap mengikuti sistem. Layout di dalamnya memakai fillMaxSize,
 * sidebar lebar tetap, dan sisa lebar dipakai grid 4 kolom.
 */
@Composable
internal fun ScaledTvCanvas(
    modifier: Modifier = Modifier,
    backgroundColor: Color? = IptvColors.Background,
    content: @Composable BoxScope.() -> Unit,
) {
    val systemDensity = LocalDensity.current
    val baseModifier = if (backgroundColor != null) {
        modifier.fillMaxSize().background(backgroundColor)
    } else {
        modifier.fillMaxSize()
    }

    BoxWithConstraints(modifier = baseModifier) {
        val targetDensity = minOf(
            constraints.maxWidth / TV_CANVAS_WIDTH_DP,
            constraints.maxHeight / TV_CANVAS_HEIGHT_DP,
        )
        val tvDensity = Density(
            density = targetDensity,
            fontScale = systemDensity.fontScale,
        )
        CompositionLocalProvider(LocalDensity provides tvDensity) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding(),
                content = content,
            )
        }
    }
}

private const val TV_CANVAS_WIDTH_DP = 960f
private const val TV_CANVAS_HEIGHT_DP = 540f
