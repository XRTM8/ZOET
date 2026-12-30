package com.otium.zoet.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.otium.zoet.data.CatalogueItem
import com.otium.zoet.ui.theme.ZoetBorderStrong
import com.otium.zoet.ui.theme.ZoetHairline
import com.otium.zoet.ui.theme.ZoetSurface
import com.otium.zoet.ui.theme.ZoetSurfaceRaised
import com.otium.zoet.ui.theme.ZoetTextSecondary
import com.otium.zoet.ui.util.ZoetBidi

@Composable
fun QuickActionSheet(
    item: CatalogueItem,
    isFavourite: Boolean,
    showRemoveHistory: Boolean,
    onToggleFavourite: () -> Unit,
    onRemoveHistory: () -> Unit,
    onDismiss: () -> Unit
) {
    val primaryFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { primaryFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = ZoetSurface,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, ZoetBorderStrong),
            modifier = Modifier
                .widthIn(min = 320.dp, max = 460.dp)
                .fillMaxWidth(0.76f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (item.poster.isNotBlank()) {
                        val context = LocalContext.current
                        val posterReq = remember(item.poster) {
                            ImageRequest.Builder(context)
                                .data(item.poster)
                                .memoryCacheKey("poster:${item.poster}:${POSTER_TV_DECODE_WIDTH}x$POSTER_TV_DECODE_HEIGHT")
                                .diskCacheKey(item.poster)
                                .size(POSTER_TV_DECODE_WIDTH, POSTER_TV_DECODE_HEIGHT)
                                .precision(Precision.INEXACT)
                                .crossfade(false)
                                .build()
                        }
                        AsyncImage(
                            model = posterReq,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(52.dp)
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(ZoetSurfaceRaised)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                textDirection = if (ZoetBidi.containsArabic(item.title)) TextDirection.Rtl else TextDirection.Ltr
                            ),
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = buildList {
                            add(if (item.kind == "movies") "فيلم" else "مسلسل")
                            if (item.year.isNotBlank()) add(item.year)
                            if (item.rating.isNotBlank() && item.rating != "0") add("★ ${item.rating}")
                        }.joinToString("  ·  ")
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            color = ZoetTextSecondary
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .height(1.dp)
                        .background(ZoetHairline)
                )

                QuickActionRow(
                    icon = if (isFavourite) Icons.Default.BookmarkRemove else Icons.Default.BookmarkAdd,
                    label = if (isFavourite) "إزالة من المفضلة" else "إضافة إلى المفضلة",
                    isPrimary = true,
                    modifier = Modifier.focusRequester(primaryFocus),
                    onClick = {
                        onToggleFavourite()
                        onDismiss()
                    }
                )
                if (showRemoveHistory) {
                    QuickActionRow(
                        icon = Icons.Default.DeleteOutline,
                        label = "إزالة من سجل المشاهدة",
                        isPrimary = false,
                        onClick = {
                            onRemoveHistory()
                            onDismiss()
                        }
                    )
                }
                QuickActionRow(
                    icon = Icons.Default.Close,
                    label = "إغلاق",
                    isPrimary = false,
                    onClick = onDismiss
                )
            }
        }
    }
}

@Composable
private fun QuickActionRow(
    icon: ImageVector,
    label: String,
    isPrimary: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        color = if (isPrimary) Color.White else ZoetSurfaceRaised,
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .tvFocusableItem(
                shape = shape,
                focusedScale = 1.02f,
                focusedBorderColor = if (isPrimary) Color.White else Color.White,
                unfocusedBorderColor = if (isPrimary) Color.Transparent else ZoetHairline,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isPrimary) Color.Black else Color.White,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    textDirection = TextDirection.Rtl
                ),
                fontWeight = FontWeight.SemiBold,
                color = if (isPrimary) Color.Black else Color.White
            )
        }
    }
}
