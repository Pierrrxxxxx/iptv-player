package com.example.iptvplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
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
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

/**
 * Tombol yang memakai Modifier.clickable biasa (bukan komponen klik khusus TV Material),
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
    val shape = RoundedCornerShape(12.dp)

    val containerColor = when {
        !enabled -> Color(0xFF111827)
        isPressed -> Color(0xFF1D4ED8)
        isFocused -> if (primary) Color(0xFF3B82F6) else Color(0xFF1E3A8A)
        primary -> Color(0xFF2563EB)
        else -> Color(0xFF0F1A2B)
    }
    val contentColor = when {
        !enabled -> Color(0xFF64748B)
        isFocused || primary -> Color.White
        else -> Color(0xFFE2E8F0)
    }
    val borderColor = when {
        !enabled -> Color(0xFF1E293B)
        isFocused -> Color(0xFFDBEAFE)
        primary -> Color(0xFF60A5FA)
        else -> Color(0xFF334155)
    }
    val borderWidth = if (isFocused) 3.dp else 1.dp

    Box(
        modifier = modifier
            .background(containerColor, shape)
            .border(borderWidth, borderColor, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(
                horizontal = if (compact) 10.dp else 20.dp,
                vertical = if (compact) 12.dp else 14.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
