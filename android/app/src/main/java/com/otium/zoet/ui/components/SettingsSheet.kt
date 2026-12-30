package com.otium.zoet.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.imageLoader
import com.krmzi.app.RustApi
import com.otium.zoet.BuildConfig
import com.otium.zoet.data.AppUpdateInfo
import com.otium.zoet.data.CrashLog
import com.otium.zoet.data.UpdateChecker
import com.otium.zoet.ui.theme.ZoetBorder
import com.otium.zoet.ui.theme.ZoetBorderStrong
import com.otium.zoet.ui.theme.ZoetError
import com.otium.zoet.ui.theme.ZoetHairline
import com.otium.zoet.ui.theme.ZoetSurface
import com.otium.zoet.ui.theme.ZoetSurfaceRaised
import com.otium.zoet.ui.theme.ZoetTextSecondary
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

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
    onDismiss: () -> Unit,
    preferredResizeMode: Int = 0,
    subtitleSizePreset: Int = 1,
    subtitlePositionPreset: Int = 0,
    onSelectResizeMode: ((Int) -> Unit)? = null,
    onSelectSubtitleSize: ((Int) -> Unit)? = null,
    onSelectSubtitlePosition: ((Int) -> Unit)? = null
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val primaryFocus = remember { FocusRequester() }
    var lastCrash by remember { mutableStateOf(CrashLog.read(context)) }

    var isChecking by remember { mutableStateOf(false) }
    val downloadState by UpdateChecker.downloadState.collectAsState()
    val isDownloading = downloadState.isDownloading
    val downloadProgress = downloadState.progress
    val animatedDownloadProgress by animateFloatAsState(
        targetValue = downloadProgress.coerceIn(0f, 1f),
        animationSpec = tween(220),
        label = "updateDownloadProgress"
    )
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var confirmClearHistory by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { primaryFocus.requestFocus() }
    }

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
            color = Color(0xFF0A0A0A),
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, Color(0xFF242424)),
            modifier = Modifier
                .widthIn(max = 1040.dp)
                .fillMaxWidth(0.92f)
                .heightIn(max = 640.dp)
                .padding(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "الإعدادات",
                            style = MaterialTheme.typography.titleLarge.copy(textDirection = TextDirection.Rtl),
                            color = Color(0xFFF2F2F0)
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF1A1A1A))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "v${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = Color(0xFF9A9A9A)
                            )
                        }
                    }
                    Surface(
                        color = Color(0xFF161616),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.tvFocusableItem(
                            shape = RoundedCornerShape(18.dp),
                            focusedScale = 1.05f,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
                            onClick = onDismiss
                        )
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "إغلاق",
                                tint = ZoetTextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "إغلاق",
                                style = MaterialTheme.typography.labelMedium,
                                color = ZoetTextSecondary
                            )
                        }
                    }
                }

                // Balanced 2-column TV layout (Storage/Backup on left, Updates/Playback on right)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    // Left column: Storage & backup rows
                    Column(
                        modifier = Modifier.weight(0.92f),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            color = Color(0xFF121212),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                SettingsRow(
                                    icon = Icons.Default.Upload,
                                    title = "تصدير نسخة احتياطية",
                                    subtitle = "حفظ المفضلة والسجل في ملف JSON",
                                    onClick = {
                                        runCatching { exportLauncher.launch("zoet-backup.json") }
                                            .onFailure { statusMessage = "مدير الملفات غير متوفر على هذا التلفاز" }
                                    }
                                )
                                HorizontalDivider(color = Color(0xFF1E1E1E))
                                SettingsRow(
                                    icon = Icons.Default.Download,
                                    title = "استعادة نسخة احتياطية",
                                    subtitle = "استيراد المفضلة والسجل من ملف",
                                    onClick = {
                                        runCatching { importLauncher.launch(arrayOf("application/json", "*/*")) }
                                            .onFailure { statusMessage = "مدير الملفات غير متوفر على هذا التلفاز" }
                                    }
                                )
                                HorizontalDivider(color = Color(0xFF1E1E1E))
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
                                    HorizontalDivider(color = Color(0xFF1E1E1E))
                                    SettingsRow(
                                        icon = Icons.Default.DeleteOutline,
                                        title = if (confirmClearHistory) "اضغط مجدداً لتأكيد المسح" else "مسح سجل المشاهدة",
                                        subtitle = if (confirmClearHistory) "سيتم حذف جميع عناصر السجل نهائياً" else "حذف جميع العناصر من متابعة المشاهدة والسجل",
                                        titleColor = if (confirmClearHistory) ZoetError else Color.White,
                                        trailing = if (confirmClearHistory) {
                                            {
                                                TextButton(
                                                    onClick = { confirmClearHistory = false },
                                                    modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(14.dp))
                                                ) {
                                                    Text("إلغاء", color = ZoetTextSecondary)
                                                }
                                            }
                                        } else null,
                                        onClick = {
                                            if (!confirmClearHistory) {
                                                confirmClearHistory = true
                                            } else {
                                                confirmClearHistory = false
                                                onClearHistory()
                                                statusMessage = "تم مسح سجل المشاهدة"
                                            }
                                        }
                                    )
                                }
                                val crash = lastCrash
                                if (crash != null) {
                                    var showDiagnostics by remember { mutableStateOf(false) }
                                    HorizontalDivider(color = Color(0xFF1E1E1E))
                                    SettingsRow(
                                        icon = Icons.Default.BugReport,
                                        title = "تشخيص المشاكل",
                                        subtitle = if (showDiagnostics) crash.lines().firstOrNull().orEmpty().take(72) else "يتوفر تقرير تقني للمساعدة في الإصلاح",
                                        trailing = {
                                            TextButton(
                                                onClick = {
                                                    clipboard.setText(AnnotatedString(crash))
                                                    statusMessage = "تم نسخ تقرير الخطأ"
                                                },
                                                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(14.dp))
                                            ) {
                                                Text("نسخ", color = Color(0xFFF2F2F0))
                                            }
                                        },
                                        onClick = { showDiagnostics = !showDiagnostics }
                                    )
                                    if (showDiagnostics) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 4.dp),
                                            horizontalArrangement = Arrangement.End
                                        ) {
                                            TextButton(
                                                onClick = {
                                                    CrashLog.clear(context)
                                                    lastCrash = null
                                                    statusMessage = "تم مسح التقرير"
                                                },
                                                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(14.dp))
                                            ) {
                                                Text("مسح التقرير", color = ZoetError)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Right column: Updates & Playback preferences
                    Column(
                        modifier = Modifier.weight(1.15f),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Update card — calm tonal panel (no nested wireframe border)
                        Surface(
                            color = Color(0xFF121212),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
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
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        "تحديثات التطبيق",
                                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Rtl),
                                        color = Color.White
                                    )
                                    Text(
                                        text = "الإصدار الحالي: ${BuildConfig.VERSION_NAME}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            textDirection = TextDirection.Rtl,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = ZoetTextSecondary
                                    )
                                }
                            }
                            if (availableUpdate != null && !isDownloading) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White)
                                        .padding(horizontal = 9.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "v${availableUpdate.versionName}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFeatureSettings = "tnum"
                                        ),
                                        fontWeight = FontWeight.Bold,
                                        color = Color.Black
                                    )
                                }
                            }
                        }

                        if (availableUpdate != null) {
                            if (availableUpdate.releaseNotes.isNotEmpty()) {
                                Text(
                                    text = availableUpdate.releaseNotes,
                                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Rtl),
                                    color = ZoetTextSecondary,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isDownloading) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    val pct = (downloadProgress * 100).toInt()
                                    Text(
                                        text = if (downloadProgress > 0f) "جاري التحميل $pct%" else "جاري بدء التحميل...",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = Color.White
                                    )
                                    if (downloadProgress > 0f) {
                                        LinearProgressIndicator(
                                            progress = { animatedDownloadProgress },
                                            color = Color.White,
                                            trackColor = Color.White.copy(alpha = 0.16f),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                        )
                                    } else {
                                        LinearProgressIndicator(
                                            color = Color.White,
                                            trackColor = Color.White.copy(alpha = 0.16f),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                        )
                                    }
                                }
                            } else {
                                val sizeLabel = if (availableUpdate.sizeBytes > 0L) {
                                    val mb = availableUpdate.sizeBytes / (1024.0 * 1024.0)
                                    " (${String.format(Locale.US, "%.1f", mb)} MB)"
                                } else ""
                                var installFocused by remember { mutableStateOf(false) }
                                Button(
                                    onClick = {
                                        statusMessage = null
                                        UpdateChecker.startDownload(
                                            context,
                                            availableUpdate.downloadUrl,
                                            availableUpdate.sha256
                                        )
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (installFocused) Color(0xFFF2F2F0) else Color(0xFF262626),
                                        contentColor = if (installFocused) Color(0xFF050505) else Color(0xFFF2F2F0)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(primaryFocus)
                                        .tvFocusRing(
                                            shape = RoundedCornerShape(14.dp),
                                            focusedBorderColor = Color(0xFFF2F2F0),
                                            onFocusedChanged = { installFocused = it }
                                        )
                                ) {
                                    Text("تنزيل وتثبيت$sizeLabel", fontWeight = FontWeight.Bold)
                                }
                                downloadState.statusMessage?.let { msg ->
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ZoetError
                                    )
                                }
                            }
                        } else {
                            var checkFocused by remember { mutableStateOf(false) }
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
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (checkFocused) Color(0xFFF2F2F0) else Color(0xFF202020),
                                    contentColor = if (checkFocused) Color(0xFF050505) else Color(0xFFF2F2F0),
                                    disabledContainerColor = Color(0xFF1A1A1A),
                                    disabledContentColor = Color(0xFF9A9A9A)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(primaryFocus)
                                    .tvFocusRing(
                                        shape = RoundedCornerShape(14.dp),
                                        focusedScale = 1.025f,
                                        focusedBorderColor = Color(0xFFF2F2F0),
                                        onFocusedChanged = { checkFocused = it }
                                    )
                            ) {
                                if (isChecking) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = if (checkFocused) Color(0xFF050505) else Color(0xFFF2F2F0)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("جاري الفحص...", fontWeight = FontWeight.SemiBold)
                                } else {
                                    Text("التحقق من التحديثات", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                // Playback preferences with animated sliding capsule selectors (calm tonal surface)
                Surface(
                    color = Color(0xFF121212),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        val qualityOptions = listOf(null, "4K", "1080p", "720p", "480p", "360p")
                        val qualityIdx = qualityOptions.indexOfFirst { opt ->
                            if (opt == null) preferredQuality == null
                            else opt.equals(preferredQuality, ignoreCase = true)
                        }.coerceAtLeast(0)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Default.HighQuality,
                                    contentDescription = null,
                                    tint = ZoetTextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "الجودة المفضلة",
                                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Rtl),
                                    color = Color.White
                                )
                            }
                            TvSlidingSegmentedCapsule(
                                options = qualityOptions,
                                selectedIndex = qualityIdx,
                                label = { it ?: "تلقائي" },
                                onSelect = { _, opt ->
                                    if (opt == null) {
                                        onResetQuality()
                                        statusMessage = "الجودة: تلقائي"
                                    } else {
                                        onSelectQuality(opt)
                                        statusMessage = "الجودة المفضلة: $opt"
                                    }
                                },
                                fillWidth = true,
                                horizontalPadding = 10.dp,
                                verticalPadding = 7.dp,
                                cornerRadius = 14.dp
                            )
                        }

                        if (onSelectResizeMode != null) {
                            val resizeLabels = listOf("ملاءمة", "ملء", "تمديد")
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Default.AspectRatio,
                                        contentDescription = null,
                                        tint = ZoetTextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "نسبة العرض الافتراضية",
                                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Rtl),
                                        color = Color.White
                                    )
                                }
                                TvSlidingSegmentedCapsule(
                                    options = listOf(0, 1, 2),
                                    selectedIndex = preferredResizeMode.coerceIn(0, 2),
                                    label = { resizeLabels[it] },
                                    onSelect = { _, mode -> onSelectResizeMode(mode) },
                                    style = CapsuleStyle.RAISED_DARK,
                                    fillWidth = true,
                                    horizontalPadding = 12.dp,
                                    verticalPadding = 7.dp,
                                    cornerRadius = 14.dp
                                )
                            }
                        }

                        if (onSelectSubtitleSize != null || onSelectSubtitlePosition != null) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Subtitles,
                                        contentDescription = null,
                                        tint = ZoetTextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "الترجمة",
                                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Rtl),
                                        color = Color.White
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (onSelectSubtitleSize != null) {
                                        val sizeLabels = listOf("صغير", "متوسط", "كبير")
                                        Column(modifier = Modifier.weight(1.25f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(
                                                text = "الحجم",
                                                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Rtl),
                                                color = ZoetTextSecondary
                                            )
                                            TvSlidingSegmentedCapsule(
                                                options = listOf(0, 1, 2),
                                                selectedIndex = subtitleSizePreset.coerceIn(0, 2),
                                                label = { sizeLabels[it] },
                                                onSelect = { _, p -> onSelectSubtitleSize(p) },
                                                style = CapsuleStyle.RAISED_DARK,
                                                fillWidth = true,
                                                horizontalPadding = 8.dp,
                                                verticalPadding = 7.dp,
                                                cornerRadius = 14.dp
                                            )
                                        }
                                    }
                                    if (onSelectSubtitlePosition != null) {
                                        val posLabels = listOf("عادي", "مرتفع")
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(
                                                text = "الموقع",
                                                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Rtl),
                                                color = ZoetTextSecondary
                                            )
                                            TvSlidingSegmentedCapsule(
                                                options = listOf(0, 1),
                                                selectedIndex = subtitlePositionPreset.coerceIn(0, 1),
                                                label = { posLabels[it] },
                                                onSelect = { _, p -> onSelectSubtitlePosition(p) },
                                                style = CapsuleStyle.RAISED_DARK,
                                                fillWidth = true,
                                                horizontalPadding = 8.dp,
                                                verticalPadding = 7.dp,
                                                cornerRadius = 14.dp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } // end Playback Surface
                } // end right column
                } // end 2-column Row

                AnimatedVisibility(
                    visible = statusMessage != null,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    statusMessage?.let { msg ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Rtl),
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    titleColor: Color = Color.White,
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
            .padding(horizontal = 14.dp, vertical = 11.dp),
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
                tint = if (titleColor == ZoetError) ZoetError else ZoetTextSecondary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Rtl),
                    color = titleColor
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Rtl),
                    color = ZoetTextSecondary
                )
            }
        }
        trailing?.invoke()
    }
}
