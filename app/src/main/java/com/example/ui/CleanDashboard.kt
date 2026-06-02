package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.data.model.CleanableFile
import com.example.data.model.FileCategory
import com.example.data.db.CleanHistoryEntity
import com.example.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CleanDashboard(
    viewModel: CleanViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val history by viewModel.cleaningHistory.collectAsState()
    val totalLifetimeCleaned by viewModel.totalLifetimeCleanedSpace.collectAsState()

    // Active dialog state for inspection
    var selectedCategoryForDetail by remember { mutableStateOf<FileCategory?>(null) }
    var showHistoryDialog by remember { mutableStateOf(false) }

    // Check storage permissions
    val requiredPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }

    var hasPermission by remember {
        mutableStateOf(
            requiredPermissions.all {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
        )
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasPermission = results.values.all { it }
    }

    // Trigger initial scan to demonstrate immediately
    LaunchedEffect(Unit) {
        viewModel.startScan()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoDelete,
                            contentDescription = "App Logo",
                            tint = CleanTeal,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = "منظم المساحة الذكي",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 20.sp
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                actions = {
                    IconButton(
                        onClick = { showHistoryDialog = true },
                        modifier = Modifier.testTag("action_history")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.History,
                            contentDescription = "صفحة السجل والأرشيف",
                            tint = ActiveBlue
                        )
                    }
                }
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Lifelong cleaned space header
                LifetimeStatHeader(
                    totalLifetimeCleaned = totalLifetimeCleaned ?: 0L,
                    onClearLogs = { viewModel.clearLogHistory() }
                )

                // Main Circular State Display
                when (val state = uiState) {
                    UiState.Idle -> {
                        IdleStateCard(
                            onStartScan = { viewModel.startScan() }
                        )
                    }
                    is UiState.Scanning -> {
                        ScanningProgressCard(
                            progress = state.progress,
                            currentPath = state.currentPath
                        )
                    }
                    is UiState.ScanResults -> {
                        ResultsVisualCard(
                            totalSize = state.totalSize,
                            onClean = { viewModel.startClean() }
                        )
                    }
                    is UiState.CleanSuccess -> {
                        CleanedSuccessCard(
                            freedBytes = state.freedBytes,
                            cleanedCount = state.cleanedFilesCount,
                            onScanAgain = { viewModel.startScan() }
                        )
                    }
                }

                // If permissions not granted, display customized explanation warning banner
                if (!hasPermission) {
                    PermissionWarningBanner(
                        onRequestPermission = {
                            launcher.launch(requiredPermissions)
                        }
                    )
                }

                // Categories detailed panel
                Text(
                    text = "فئات الفحص والتحليل",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = 8.dp)
                )

                if (uiState is UiState.ScanResults) {
                    val state = uiState as UiState.ScanResults
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CategoryProgressItem(
                            modifier = Modifier.weight(1f),
                            title = "الملفات المؤقتة",
                            subtitle = "${state.cacheFiles.filter { it.isChecked }.size} ملف",
                            sizeString = CleanableFile.formatSize(state.cacheFiles.filter { it.isChecked }.sumOf { it.size }),
                            icon = Icons.Default.FolderZip,
                            color = CleanTeal,
                            onClick = { selectedCategoryForDetail = FileCategory.CACHE }
                        )

                        CategoryProgressItem(
                            modifier = Modifier.weight(1f),
                            title = "الملفات المكررة",
                            subtitle = "${state.duplicateFiles.filter { it.isChecked }.size} ملف",
                            sizeString = CleanableFile.formatSize(state.duplicateFiles.filter { it.isChecked }.sumOf { it.size }),
                            icon = Icons.Default.CopyAll,
                            color = ActiveBlue,
                            onClick = { selectedCategoryForDetail = FileCategory.DUPLICATE }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CategoryProgressItem(
                            modifier = Modifier.weight(1f),
                            title = "المجلدات الفارغة",
                            subtitle = "${state.emptyFolders.filter { it.isChecked }.size} مجلد متبقي",
                            sizeString = "0 B",
                            icon = Icons.Default.FolderDelete,
                            color = AlertOrange,
                            onClick = { selectedCategoryForDetail = FileCategory.EMPTY_FOLDER }
                        )

                        // Placeholder stat card or quick tip info card
                        TipCard(modifier = Modifier.weight(1f))
                    }
                } else {
                    // Placeholder card layout during Scanning or Success
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SdStorage,
                            contentDescription = "Faded icon",
                            tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.15f),
                            modifier = Modifier.size(72.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = if (uiState is UiState.Scanning) "جاري تلخيص مجلدات الذاكرة حالياً..." else "البدء في فحص الهاتف لاكتشاف المخلفات",
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f),
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // Display customized Checklist Details bottom modal/dialog
            selectedCategoryForDetail?.let { category ->
                val results = uiState as? UiState.ScanResults
                if (results != null) {
                    val listToShow = when (category) {
                        FileCategory.CACHE -> results.cacheFiles
                        FileCategory.DUPLICATE -> results.duplicateFiles
                        FileCategory.EMPTY_FOLDER -> results.emptyFolders
                    }

                    InspectionDialog(
                        category = category,
                        files = listToShow,
                        onToggleCheck = { id -> viewModel.toggleItemChecked(id, category) },
                        onToggleAll = { check -> viewModel.toggleCategoryAll(category, check) },
                        onDismiss = { selectedCategoryForDetail = null }
                    )
                }
            }

            // Display historical stats dialog
            if (showHistoryDialog) {
                HistoryDialog(
                    history = history,
                    onDismiss = { showHistoryDialog = false },
                    onClearLogs = { viewModel.clearLogHistory() }
                )
            }
        }
    }
}

@Composable
fun LifetimeStatHeader(
    totalLifetimeCleaned: Long,
    onClearLogs: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = CardBackground
        ),
        modifier = Modifier.fillMaxWidth().border(1.dp, GlassWhite, RoundedCornerShape(16.dp))
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                     text = "إجمالي المساحة المستردة بكفاءة",
                     color = TextSecondary,
                     fontSize = 12.sp,
                     fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = CleanableFile.formatSize(totalLifetimeCleaned),
                        color = CleanTeal,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "منظف الذاكرة الذكي",
                        color = TextSecondary.copy(alpha = 0.7f),
                        fontSize = 11.sp,
                        modifier = Modifier.padding(bottom = 3.dp)
                    )
                }
            }
            Icon(
                imageVector = Icons.Default.Shield,
                contentDescription = "آمن كلياً",
                tint = CleanTeal.copy(alpha = 0.8f),
                modifier = Modifier.size(32.dp)
            )
        }
    }
}

@Composable
fun IdleStateCard(
    onStartScan: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = CardBackground),
        modifier = Modifier
            .fillMaxWidth()
            .height(230.dp)
            .border(1.dp, GlassWhite, RoundedCornerShape(24.dp))
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.Speed,
                contentDescription = "Speed up",
                tint = ActiveBlue,
                modifier = Modifier.size(64.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "جاهز لفحص وتوفير غيغابايت إضافية",
                fontSize = 16.sp,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onStartScan,
                colors = ButtonDefaults.buttonColors(containerColor = CleanTeal),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("scan_button_main").fillMaxWidth()
            ) {
                Text("إبدأ الفحص السريع الآن", color = Color.Black, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun ScanningProgressCard(
    progress: Float,
    currentPath: String
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy)
    )

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = CardBackground),
        modifier = Modifier
            .fillMaxWidth()
            .height(240.dp)
            .border(1.dp, GlassWhite, RoundedCornerShape(24.dp))
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(110.dp)
            ) {
                Canvas(modifier = Modifier.size(100.dp)) {
                    // Background Ring
                    drawCircle(
                        color = Color.White.copy(alpha = 0.08f),
                        style = Stroke(width = 8.dp.toPx())
                    )
                    // Active Progress Ring
                    drawArc(
                        color = ActiveBlue,
                        startAngle = -90f,
                        sweepAngle = animatedProgress * 360f,
                        useCenter = false,
                        style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                Text(
                    text = "${(animatedProgress * 100).toInt()}%",
                    color = ActiveBlue,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "جاري مسح المجلدات والملفات المكررة...",
                fontSize = 14.sp,
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = currentPath,
                fontSize = 11.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun ResultsVisualCard(
    totalSize: Long,
    onClean: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = CardBackground),
        modifier = Modifier
            .fillMaxWidth()
            .height(240.dp)
            .border(2.dp, CleanTeal.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Badge(
                containerColor = DangerRed.copy(alpha = 0.15f),
                contentColor = DangerRed,
                modifier = Modifier.padding(bottom = 6.dp)
            ) {
                Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, contentDescription = "تحذير المساحة", modifier = Modifier.size(12.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("تم اكتشاف ملفات ومخلفات مؤقتة مكررة!", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "مساحة قابلة للاسترداد فوراً",
                fontSize = 13.sp,
                color = TextSecondary
            )
            Text(
                text = CleanableFile.formatSize(totalSize),
                fontSize = 34.sp,
                color = CleanTeal,
                fontWeight = FontWeight.Black
            )

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onClean,
                colors = ButtonDefaults.buttonColors(containerColor = CleanTeal),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .testTag("clean_button_submit")
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(imageVector = Icons.Outlined.DeleteSweep, contentDescription = null, tint = Color.Black)
                    Text(
                        text = "تنظيف آمن بنقرة فريدة",
                        color = Color.Black,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        }
    }
}

@Composable
fun CleanedSuccessCard(
    freedBytes: Long,
    cleanedCount: Int,
    onScanAgain: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = CardBackground),
        modifier = Modifier
            .fillMaxWidth()
            .height(240.dp)
            .border(1.dp, CleanTeal, RoundedCornerShape(24.dp))
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .background(CleanTeal.copy(alpha = 0.15f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Success",
                    tint = CleanTeal,
                    modifier = Modifier.size(36.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "تم التنظيف بنجاح واسترداد الفضاء!",
                fontSize = 15.sp,
                color = CleanTeal,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = CleanableFile.formatSize(freedBytes),
                    fontSize = 26.sp,
                    color = TextPrimary,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = "مستردة",
                    fontSize = 12.sp,
                    color = TextSecondary,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onScanAgain,
                colors = ButtonDefaults.buttonColors(containerColor = GlassWhite),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(38.dp)
            ) {
                Text("تكرار الفحص الاحترافي", color = TextPrimary, fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun PermissionWarningBanner(
    onRequestPermission: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = DangerRed.copy(alpha = 0.1f)),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, DangerRed.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = "تنبيه",
                tint = DangerRed,
                modifier = Modifier.size(24.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "إذن الوصول للملفات مطلوب",
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "يتيح هذا الإذن للتطبيق التعرف على الملفات المكررة والمؤقتة في الذاكرة لتنظيفها.",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
            }
            Button(
                onClick = onRequestPermission,
                colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Text("منح الإذن", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun CategoryProgressItem(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: String,
    sizeString: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CardBackground),
        modifier = modifier
            .border(1.dp, GlassWhite, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(color.copy(alpha = 0.15f), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(imageVector = icon, contentDescription = title, tint = color, modifier = Modifier.size(20.dp))
                }
                Text(
                    text = sizeString,
                    color = color,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = TextSecondary
                )
                Icon(
                    imageVector = Icons.Default.ChevronLeft,
                    contentDescription = "التفاصيل",
                    tint = TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
fun TipCard(modifier: Modifier = Modifier) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CardBackground),
        modifier = modifier.border(1.dp, GlassWhite, RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(ActiveBlue.copy(alpha = 0.1f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = Icons.Default.Lightbulb, contentDescription = "نصيحة", tint = Pink80, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "نصيحة الحفظ الذكية",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Text(
                text = "تنظيف الملفات المؤقتة أسبوعياً يحمي بطارية هاتفك ويبقيه منتعشاً وسريعاً كلياً.",
                fontSize = 10.sp,
                color = TextSecondary,
                lineHeight = 13.sp
            )
        }
    }
}

@Composable
fun InspectionDialog(
    category: FileCategory,
    files: List<CleanableFile>,
    onToggleCheck: (String) -> Unit,
    onToggleAll: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val title = when (category) {
        FileCategory.CACHE -> "تفاصيل الملف فئة الملفات المؤقتة"
        FileCategory.DUPLICATE -> "تفاصيل ملف فئة الملفات المكررة"
        FileCategory.EMPTY_FOLDER -> "مخلفات من مجلدات فارغة غير مستعملة"
    }

    val description = when (category) {
        FileCategory.CACHE -> "ملفات تبقت من التطبيقات كملفات التخزين غير الضرورية."
        FileCategory.DUPLICATE -> "تم التعرف على نسخ مطابقة للملفات، ينصح بحفظ الأصل وحذف الباقي."
        FileCategory.EMPTY_FOLDER -> "مجلدات لم تبقّ في داخلها مستندات بعد حذف ألعاب أو تطبيقات."
    }

    val color = when (category) {
        FileCategory.CACHE -> CleanTeal
        FileCategory.DUPLICATE -> ActiveBlue
        FileCategory.EMPTY_FOLDER -> AlertOrange
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .padding(16.dp),
            shape = RoundedCornerShape(20.dp),
            color = CardBackground,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = TextPrimary
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "اغلاق", tint = TextSecondary)
                    }
                }

                Text(
                    text = description,
                    color = TextSecondary,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(bottom = 12.dp)
                )

                // Select all layout controls
                val allChecked = files.isNotEmpty() && files.all { it.isChecked }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onToggleAll(!allChecked) }
                        .padding(vertical = 4.dp, horizontal = 8.dp)
                ) {
                    Checkbox(
                        checked = allChecked,
                        onCheckedChange = { onToggleAll(it) },
                        colors = CheckboxDefaults.colors(checkedColor = color)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "تحديد جميع العناصر بقائمة التنظيف",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Divider(color = GlassWhite, modifier = Modifier.padding(vertical = 8.dp))

                // Files List
                if (files.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(imageVector = Icons.Default.CloudQueue, contentDescription = null, tint = GlassWhite, modifier = Modifier.size(56.dp))
                            Text("كل شيء فارغ ونظيف لم يعثر على ملفات مستهدفة حاليا", color = TextSecondary, fontSize = 12.sp)
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(files, key = { it.id }) { item ->
                            FileInspectionRow(
                                item = item,
                                actionColor = color,
                                onToggle = { onToggleCheck(item.id) }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = color),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("الموافقة والعودة لرئيسية التنظيف", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun FileInspectionRow(
    item: CleanableFile,
    actionColor: Color,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.03f))
            .clickable(onClick = onToggle)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = item.isChecked,
            onCheckedChange = { onToggle() },
            colors = CheckboxDefaults.colors(checkedColor = actionColor)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.name,
                color = TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = item.path,
                color = TextSecondary,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (item.duplicateReferencePath != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(imageVector = Icons.Default.Info, contentDescription = null, tint = actionColor.copy(alpha = 0.7f), modifier = Modifier.size(11.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "النسخة الأصل محفوظة بشكل آمن",
                        color = TextSecondary.copy(alpha = 0.8f),
                        fontSize = 9.sp
                    )
                }
            }
        }
        if (item.size > 0) {
            Text(
                text = item.sizeString,
                color = actionColor,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

@Composable
fun HistoryDialog(
    history: List<CleanHistoryEntity>,
    onDismiss: () -> Unit,
    onClearLogs: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.75f)
                .padding(8.dp),
            shape = RoundedCornerShape(20.dp),
            color = CardBackground,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "سجلات عمليات التنظيف السابقة",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = TextPrimary
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "اغلاق", tint = TextSecondary)
                    }
                }

                Text(
                    text = "سجل يثبت كميات المساحة التي تم توفيرها من خلال منظم المساحة الذكي.",
                    color = TextSecondary,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(bottom = 12.dp)
                )

                if (history.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(imageVector = Icons.Default.Storage, contentDescription = null, tint = GlassWhite, modifier = Modifier.size(64.dp))
                            Spacer(modifier = Modifier.height(10.dp))
                            Text("السجل فارغ. لم تفم بأي عملية تنظيف بعد", color = TextSecondary, fontSize = 12.sp, textAlign = TextAlign.Center)
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(history) { record ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.03f)),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = record.formattedDate,
                                            color = TextSecondary,
                                            fontSize = 11.sp
                                        )
                                        Text(
                                            text = "تم توفير ${record.sizeString}",
                                            color = CleanTeal,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "ملفات: ${record.filesCountCleaned}",
                                            color = TextSecondary,
                                            fontSize = 10.sp,
                                            modifier = Modifier
                                                .background(GlassWhite, RoundedCornerShape(4.dp))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                        Text(
                                             text = "مؤقتة: ${CleanableFile.formatSize(record.cacheCleaned)}",
                                             color = TextSecondary,
                                             fontSize = 10.sp,
                                             modifier = Modifier
                                                 .background(GlassWhite, RoundedCornerShape(4.dp))
                                                 .padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                        Text(
                                             text = "فارغة: ${record.emptyFoldersCleaned}",
                                             color = TextSecondary,
                                             fontSize = 10.sp,
                                             modifier = Modifier
                                                 .background(GlassWhite, RoundedCornerShape(4.dp))
                                                 .padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (history.isNotEmpty()) {
                        Button(
                            onClick = {
                                onClearLogs()
                                onDismiss()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("مسح الأرشيف", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = ActiveBlue),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("موافق", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
