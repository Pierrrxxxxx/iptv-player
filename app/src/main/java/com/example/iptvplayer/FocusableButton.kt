package com.example.iptvplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

/**
 * Tombol pil yang memakai Modifier.clickable biasa (bukan komponen klik khusus TV Material),
 * sehingga menerima sentuhan di HP sekaligus tombol OK / Enter dari remote.
 * Indikator fokus digambar sendiri lewat border dan perubahan warna latar.
 */
@Composable
internal fun TvButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    compact: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val shape = RoundedCornerShape(24.dp)

    val containerColor = when {
        !enabled -> Color.Transparent
        isPressed -> if (primary) IptvColors.FocusBg else Color(0xFF253858)
        isFocused -> if (primary) IptvColors.FocusBg else IptvColors.NavActiveBg
        primary -> IptvColors.Accent
        else -> Color.Transparent
    }
    val contentColor = when {
        !enabled -> IptvColors.TextMuted.copy(alpha = 0.45f)
        isFocused || isPressed -> if (primary) IptvColors.FocusText else IptvColors.TextPrimary
        primary -> IptvColors.AccentOn
        else -> IptvColors.TextPrimary
    }
    val borderColor = when {
        !enabled -> IptvColors.Outline.copy(alpha = 0.45f)
        isFocused || isPressed -> IptvColors.Accent
        primary -> IptvColors.Accent
        else -> IptvColors.Outline
    }

    Box(
        modifier = modifier
            .height(if (compact) 44.dp else 48.dp)
            .background(containerColor, shape)
            .border(2.dp, borderColor, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = if (compact) 10.dp else 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            fontSize = if (compact) 14.sp else 16.sp,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
