package com.otium.zoet.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.imageLoader
import com.krmzi.app.RustApi
import com.otium.zoet.BuildConfig
import com.otium.zoet.data.AppUpdateInfo
import com.otium.zoet.data.CrashLog
import com.otium.zoet.data.UpdateChecker
import com.otium.zoet.ui.theme.ZoetBorder
import com.otium.zoet.ui.theme.ZoetSurface
import com.otium.zoet.ui.theme.ZoetSurfaceVariant

@Composable
fun SettingsSheet(
    availableUpdate: AppUpdateInfo?,
    preferredQuality: String?,
    hasHistory: Boolean,
    onUpdateFound: (AppUpdateInfo?) -> Unit,
    onSelectQuality: (String?) -> Unit = {},
    onResetQuality: () -> Unit,
    onClearHistory: () -> Unit,
    onExportBackup: suspend () -> String = { "" },
    onImportBackup: suspend (String) -> Boolean = { false },
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var lastCrash by remember { mutableStateOf(CrashLog.read(context)) }

    var isChecking by remember { mutableStateOf(false) }
    val downloadState by UpdateChecker.downloadState.collectAsState()
    val isDownloading = downloadState.isDownloading
    val downloadProgress = downloadState.progress
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(NonCancellable) {
                    runCatching {
                        val data = onExportBackup()
                        val stream = context.contentResolver.openOutputStream(uri)
                            ?: error("تعذر فتح ملف التصدير")
                        stream.use { it.write(data.toByteArray()) }
                    }.isSuccess
                }
                statusMessage = if (ok) "تم حفظ النسخة الاحتياطية" else "تعذر حفظ النسخة الاحتياطية"
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(NonCancellable) {
                    val raw = runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                    if (raw != null) onImportBackup(raw) else false
                }
                statusMessage = if (ok) "تمت استعادة المكتبة بنجاح" else "ملف النسخة الاحتياطية غير صالح"
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = Color(0xFF0B0B0B),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, Color(0xFF262626)),
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth(0.90f)
                .heightIn(max = 580.dp)
                .padding(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
            Text("الإعدادات", style = MaterialTheme.typography.titleMedium, color = Color.White)

            // Update card
            Surface(
                color = ZoetSurfaceVariant,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.SystemUpdate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text("تحديثات التطبيق", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "الإصدار الحالي: ${BuildConfig.VERSION_NAME}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (availableUpdate != null && !isDownloading) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = "v${availableUpdate.versionName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    if (availableUpdate != null) {
                        if (availableUpdate.releaseNotes.isNotEmpty()) {
                            Text(
                                text = availableUpdate.releaseNotes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isDownloading) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val pct = (downloadProgress * 100).toInt()
                                Text(
                                    text = if (downloadProgress > 0f) "جاري التحميل $pct%" else "جاري بدء التحميل...",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (downloadProgress > 0f) {
                                    LinearProgressIndicator(
                                        progress = { downloadProgress },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                            }
                        } else {
                            val sizeLabel = if (availableUpdate.sizeBytes > 0L) {
                                val mb = availableUpdate.sizeBytes / (1024.0 * 1024.0)
                                " (${String.format(Locale.US, "%.1f", mb)} MB)"
                            } else ""
                            Button(
                                onClick = {
                                    statusMessage = null
                                    UpdateChecker.startDownload(
                                        context,
                                        availableUpdate.downloadUrl,
                                        availableUpdate.sha256
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("تنزيل وتثبيت$sizeLabel")
                            }
                            downloadState.statusMessage?.let { msg ->
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    } else {
                        Button(
                            onClick = {
                                isChecking = true
                                statusMessage = null
                                scope.launch {
                                    val result = UpdateChecker.checkForUpdateResult()
                                    isChecking = false
                                    result
                                        .onSuccess { info ->
                                            onUpdateFound(info)
                                            if (info == null) {
                                                statusMessage = "أنت تستخدم أحدث إصدار"
                                            }
                                        }
                                        .onFailure { err ->
                                            statusMessage = "تعذر الفحص: ${err.message ?: "تحقق من الإنترنت"}"
                                        }
                                }
                            },
                            enabled = !isChecking,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isChecking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("جاري الفحص...")
                            } else {
                                Text("التحقق من التحديثات")
                            }
                        }
                    }

                    statusMessage?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Preferences & Storage rows
            Surface(
                color = ZoetSurfaceVariant,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    val qualityOptions = listOf(null, "1080p", "720p", "480p", "360p")
                    SettingsRow(
                        icon = Icons.Default.HighQuality,
                        title = "الجودة المفضلة",
                        subtitle = preferredQuality ?: "تلقائي (أعلى جودة)",
                        trailing = if (preferredQuality != null) {
                            {
                                TextButton(onClick = {
                                    onResetQuality()
                                    statusMessage = "تمت إعادة تعيين الجودة"
                                }) {
                                    Text("إعادة ضبط")
                                }
                            }
                        } else null,
                        onClick = {
                            val curIdx = qualityOptions.indexOf(preferredQuality).coerceAtLeast(0)
                            val next = qualityOptions[(curIdx + 1) % qualityOptions.size]
                            onSelectQuality(next)
                        }
                    )
                    HorizontalDivider(color = ZoetBorder)
                    SettingsRow(
                        icon = Icons.Default.Upload,
                        title = "تصدير نسخة احتياطية",
                        subtitle = "حفظ المفضلة والسجل في ملف JSON",
                        onClick = {
                            runCatching { exportLauncher.launch("zoet-backup.json") }
                                .onFailure { statusMessage = "مدير الملفات غير متوفر على هذا التلفاز" }
                        }
                    )
                    HorizontalDivider(color = ZoetBorder)
                    SettingsRow(
                        icon = Icons.Default.Download,
                        title = "استعادة نسخة احتياطية",
                        subtitle = "استيراد المفضلة والسجل من ملف",
                        onClick = {
                            runCatching { importLauncher.launch(arrayOf("application/json", "*/*")) }
                                .onFailure { statusMessage = "مدير الملفات غير متوفر على هذا التلفاز" }
                        }
                    )
                    HorizontalDivider(color = ZoetBorder)
                    SettingsRow(
                        icon = Icons.Default.CleaningServices,
                        title = "تنظيف الكاش",
                        subtitle = "تحرير الذاكرة المؤقتة للصور والبيانات",
                        onClick = {
                            runCatching { RustApi.clearMemoryCache() }
                            context.imageLoader.memoryCache?.clear()
                            statusMessage = "تم تنظيف الذاكرة المؤقتة"
                        }
                    )
                    if (hasHistory) {
                        HorizontalDivider(color = ZoetBorder)
                        SettingsRow(
                            icon = Icons.Default.DeleteOutline,
                            title = "مسح سجل المشاهدة",
                            subtitle = "حذف جميع العناصر من متابعة المشاهدة والسجل",
                            onClick = {
                                onClearHistory()
                                statusMessage = "تم مسح سجل المشاهدة"
                            }
                        )
                    }
                    if (lastCrash != null) {
                        HorizontalDivider(color = ZoetBorder)
                        SettingsRow(
                            icon = Icons.Default.BugReport,
                            title = "نسخ تقرير آخر خطأ",
                            subtitle = lastCrash!!.lines().firstOrNull().orEmpty().take(60),
                            trailing = {
                                TextButton(onClick = {
                                    CrashLog.clear(context)
                                    lastCrash = null
                                    statusMessage = "تم مسح التقرير"
                                }) {
                                    Text("مسح")
                                }
                            },
                            onClick = {
                                clipboard.setText(AnnotatedString(lastCrash!!))
                                statusMessage = "تم نسخ تقرير الخطأ"
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
        }
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusableItem(
                shape = RoundedCornerShape(10.dp),
                focusedScale = 1.01f,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        textDirection = androidx.compose.ui.text.style.TextDirection.Rtl
                    )
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall.copy(
                        textDirection = androidx.compose.ui.text.style.TextDirection.Rtl
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        trailing?.invoke()
    }
}
