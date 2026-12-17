package com.otium.zoet.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.otium.zoet.data.EpisodeItem
import com.otium.zoet.ui.theme.ZoetSurface
import com.otium.zoet.ui.theme.ZoetSurfaceVariant

@Composable
fun EpisodeRow(
    episode: EpisodeItem,
    progress: Float,
    isCurrent: Boolean = false,
    onClick: () -> Unit
) {
    val isDone = progress >= 0.9f
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (isCurrent) ZoetSurfaceVariant else ZoetSurface,
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusableItem(
                shape = RoundedCornerShape(10.dp),
                focusedScale = 1.02f,
                unfocusedBorderColor = if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else androidx.compose.ui.graphics.Color.Transparent,
                onClick = onClick
            )
    ) {
        Column {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = episode.title.ifEmpty { "الحلقة ${episode.number}" },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (isDone && !isCurrent) Icons.Default.Check else Icons.Default.PlayArrow,
                    contentDescription = "تشغيل",
                    tint = if (isDone && !isCurrent) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                )
            }
            if (progress > 0.02f && !isDone) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = ZoetSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                )
            }
        }
    }
}
