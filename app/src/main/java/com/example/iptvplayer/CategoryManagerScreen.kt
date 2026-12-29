package com.example.iptvplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text

@Composable
internal fun CategoryManagerScreen(
    playlistName: String,
    groups: List<ChannelGroup>,
    hiddenCategories: Set<String>,
    onToggle: (String) -> Unit,
    onBack: () -> Unit,
) {
    val firstToggleFocusRequester = remember { FocusRequester() }

    LaunchedEffect(groups.size) {
        withFrameNanos { }
        firstToggleFocusRequester.requestFocusSafely()
    }

    ScaledTvCanvas(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = TvDimens.MainPaddingH, vertical = TvDimens.MainPaddingV),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Kelola Kategori",
                        fontSize = TvDimens.HeaderTitleFontSize,
                        fontWeight = FontWeight.Bold,
                        color = IptvColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(TvDimens.HeaderSubtitleGap))
                    Text(
                        text = "$playlistName • ${groups.size} kategori",
                        fontSize = TvDimens.HeaderSubtitleFontSize,
                        color = IptvColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(TvDimens.HeaderGap))
                TvButton(
                    text = "Kembali",
                    onClick = onBack,
                )
            }
            Spacer(Modifier.height(TvDimens.HeaderGap))
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(TvDimens.CategoryGap),
            ) {
                items(
                    items = groups,
                    key = { group -> group.name },
                ) { group ->
                    val hidden = group.name in hiddenCategories
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                IptvColors.SurfaceHigh,
                                RoundedCornerShape(TvDimens.TileRadius),
                            )
                            .padding(TvDimens.TilePadding),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = group.name,
                                fontSize = TvDimens.TileNameFontSize,
                                fontWeight = FontWeight.Bold,
                                color = if (hidden) IptvColors.TextMuted else IptvColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(1.5.dp))
                            Text(
                                text = if (hidden) {
                                    "${group.channels.size} channel • Disembunyikan"
                                } else {
                                    "${group.channels.size} channel"
                                },
                                fontSize = TvDimens.TileSourceFontSize,
                                color = IptvColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(9.dp))
                        Box {
                            TvButton(
                                text = if (hidden) "Tampilkan" else "Sembunyikan",
                                onClick = { onToggle(group.name) },
                                primary = hidden,
                                modifier = if (group === groups.first()) {
                                    Modifier.focusRequester(firstToggleFocusRequester)
                                } else {
                                    Modifier
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
