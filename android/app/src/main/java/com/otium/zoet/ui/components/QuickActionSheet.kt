package com.otium.zoet.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.otium.zoet.data.CatalogueItem
import com.otium.zoet.ui.theme.ZoetSurface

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

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = ZoetSurface,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .widthIn(min = 280.dp, max = 440.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(item.title, style = MaterialTheme.typography.titleMedium)
                Button(
                    onClick = {
                        onToggleFavourite()
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(primaryFocus)
                        .tvFocusRing(shape = RoundedCornerShape(24.dp))
                ) {
                    Text(if (isFavourite) "إزالة من المفضلة" else "إضافة إلى المفضلة")
                }
                if (showRemoveHistory) {
                    OutlinedButton(
                        onClick = {
                            onRemoveHistory()
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusRing(shape = RoundedCornerShape(24.dp))
                    ) {
                        Text("إزالة من متابعة المشاهدة")
                    }
                }
            }
        }
    }
}
