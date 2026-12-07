package io.github.yukinoshelly.buptlife.feature.todo

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SaveAs
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import io.github.yukinoshelly.buptlife.core.common.CampusResult
import io.github.yukinoshelly.buptlife.core.designsystem.component.BlCard
import io.github.yukinoshelly.buptlife.core.model.ActivityAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

enum class AttachmentPreviewKind(val label: String) {
    IMAGE("图片"),
    PDF("PDF"),
    OFFICE("文档"),
    TEXT("文本"),
    OTHER("附件"),
}

fun attachmentExtensionOf(att: ActivityAttachment): String {
    val raw = att.ext.ifBlank { att.name.substringAfterLast('.', "") }
    return raw.trim().trimStart('.').lowercase(Locale.ROOT)
}

fun attachmentKindOf(att: ActivityAttachment): AttachmentPreviewKind = when (attachmentExtensionOf(att)) {
    "png", "jpg", "jpeg", "webp", "gif", "bmp" -> AttachmentPreviewKind.IMAGE
    "pdf" -> AttachmentPreviewKind.PDF
    "ppt", "pptx", "doc", "docx", "xls", "xlsx", "wps", "et", "dps" -> AttachmentPreviewKind.OFFICE
    "txt", "md", "csv", "json", "xml", "log", "c", "cpp", "h", "py", "java", "kt", "js", "ts" -> AttachmentPreviewKind.TEXT
    else -> AttachmentPreviewKind.OTHER
}

fun mimeTypeForExtension(ext: String): String = when (ext.trim().trimStart('.').lowercase(Locale.ROOT)) {
    "pdf" -> "application/pdf"
    "doc" -> "application/msword"
    "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    "ppt" -> "application/vnd.ms-powerpoint"
    "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    "xls" -> "application/vnd.ms-excel"
    "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    "png" -> "image/png"
    "jpg", "jpeg" -> "image/jpeg"
    "webp" -> "image/webp"
    "gif" -> "image/gif"
    "bmp" -> "image/bmp"
    "txt", "log" -> "text/plain"
    "md" -> "text/markdown"
    "csv" -> "text/csv"
    "json" -> "application/json"
    "zip" -> "application/zip"
    "rar" -> "application/vnd.rar"
    "7z" -> "application/x-7z-compressed"
    else -> "application/octet-stream"
}

private sealed interface PreviewState {
    data object Loading : PreviewState
    data class ImageReady(val bitmap: Bitmap, val bytes: ByteArray) : PreviewState
    data class PdfReady(val file: File, val pageCount: Int) : PreviewState
    data class TextReady(val text: String) : PreviewState
    data class WebPreview(val url: String) : PreviewState
    data class Error(val message: String) : PreviewState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttachmentPreviewScreen(
    attachment: ActivityAttachment,
    onBack: () -> Unit,
    onLoadBytes: suspend (ActivityAttachment) -> CampusResult<ByteArray>,
    onResolveUrls: suspend (String) -> CampusResult<Pair<String, String>>,
    onSaveToDownloads: (ActivityAttachment) -> Unit,
    onSaveToUri: (ActivityAttachment, Uri) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme

    val ext = remember(attachment) { attachmentExtensionOf(attachment) }
    val kind = remember(attachment) { attachmentKindOf(attachment) }
    val mime = remember(ext) { mimeTypeForExtension(ext) }

    var resolvedAttachment by remember(attachment.id) { mutableStateOf(attachment) }
    var previewState by remember(attachment.id) { mutableStateOf<PreviewState>(PreviewState.Loading) }
    var forceWebPreview by remember(attachment.id) { mutableStateOf(false) }
    var reloadNonce by remember(attachment.id) { mutableIntStateOf(0) }
    var menuExpanded by remember { mutableStateOf(false) }
    var isOpeningExternal by remember { mutableStateOf(false) }
    var pdfZoom by remember { mutableFloatStateOf(1f) }

    val saveAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(mime),
    ) { uri ->
        if (uri != null) {
            onSaveToUri(resolvedAttachment, uri)
        }
    }

    // Load preview according to file type
    LaunchedEffect(attachment.id, forceWebPreview, reloadNonce) {
        previewState = PreviewState.Loading
        var current = resolvedAttachment
        if (current.previewUrl.isBlank() || current.downloadUrl.isBlank()) {
            when (val uRes = onResolveUrls(current.id)) {
                is CampusResult.Ok -> {
                    current = current.copy(
                        previewUrl = current.previewUrl.ifBlank { uRes.value.first },
                        downloadUrl = current.downloadUrl.ifBlank { uRes.value.second },
                    )
                    resolvedAttachment = current
                }
                is CampusResult.Err -> Unit
            }
        }

        if (forceWebPreview || kind == AttachmentPreviewKind.OFFICE || kind == AttachmentPreviewKind.OTHER) {
            val webUrl = current.bestPreviewUrl
            previewState = if (webUrl.isNotBlank()) {
                PreviewState.WebPreview(webUrl)
            } else {
                PreviewState.Error("教学云暂未提供该文件的在线预览地址，请点击右上角下载保存到手机查看。")
            }
            return@LaunchedEffect
        }

        when (kind) {
            AttachmentPreviewKind.IMAGE -> {
                when (val bRes = onLoadBytes(current)) {
                    is CampusResult.Ok -> {
                        val bmp = withContext(Dispatchers.Default) { decodeSampledBitmap(bRes.value, maxEdge = 2400) }
                        if (bmp != null) {
                            previewState = PreviewState.ImageReady(bmp, bRes.value)
                        } else if (current.bestPreviewUrl.isNotBlank()) {
                            previewState = PreviewState.WebPreview(current.bestPreviewUrl)
                        } else {
                            previewState = PreviewState.Error("图片解码失败，请下载后使用系统相册打开。")
                        }
                    }
                    is CampusResult.Err -> {
                        previewState = if (current.bestPreviewUrl.isNotBlank()) {
                            PreviewState.WebPreview(current.bestPreviewUrl)
                        } else {
                            PreviewState.Error(bRes.error.userMessage)
                        }
                    }
                }
            }

            AttachmentPreviewKind.PDF -> {
                when (val bRes = onLoadBytes(current)) {
                    is CampusResult.Ok -> {
                        val bytes = bRes.value
                        val isPdfMagic = bytes.size >= 5 &&
                            bytes[0] == '%'.code.toByte() &&
                            bytes[1] == 'P'.code.toByte() &&
                            bytes[2] == 'D'.code.toByte() &&
                            bytes[3] == 'F'.code.toByte()
                        if (isPdfMagic) {
                            val prepared = withContext(Dispatchers.IO) {
                                runCatching {
                                    val dir = File(context.cacheDir, "preview_cache").apply { mkdirs() }
                                    val file = File(dir, "${current.id}.pdf")
                                    file.writeBytes(bytes)
                                    val count = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                                        PdfRenderer(pfd).use { it.pageCount }
                                    }
                                    file to count
                                }.getOrNull()
                            }
                            if (prepared != null && prepared.second > 0) {
                                previewState = PreviewState.PdfReady(prepared.first, prepared.second)
                            } else if (current.bestPreviewUrl.isNotBlank()) {
                                previewState = PreviewState.WebPreview(current.bestPreviewUrl)
                            } else {
                                previewState = PreviewState.Error("PDF 渲染失败，请保存到手机用 PDF 阅读器打开。")
                            }
                        } else if (current.bestPreviewUrl.isNotBlank()) {
                            previewState = PreviewState.WebPreview(current.bestPreviewUrl)
                        } else {
                            previewState = PreviewState.Error("服务器未返回原始 PDF 文件流，请尝试网页预览或下载。")
                        }
                    }
                    is CampusResult.Err -> {
                        previewState = if (current.bestPreviewUrl.isNotBlank()) {
                            PreviewState.WebPreview(current.bestPreviewUrl)
                        } else {
                            PreviewState.Error(bRes.error.userMessage)
                        }
                    }
                }
            }

            AttachmentPreviewKind.TEXT -> {
                when (val bRes = onLoadBytes(current)) {
                    is CampusResult.Ok -> {
                        val text = String(bRes.value, Charsets.UTF_8)
                        previewState = PreviewState.TextReady(text)
                    }
                    is CampusResult.Err -> {
                        previewState = if (current.bestPreviewUrl.isNotBlank()) {
                            PreviewState.WebPreview(current.bestPreviewUrl)
                        } else {
                            PreviewState.Error(bRes.error.userMessage)
                        }
                    }
                }
            }

            else -> Unit
        }
    }

    fun openInExternalApp() {
        if (isOpeningExternal) return
        scope.launch {
            isOpeningExternal = true
            try {
                val res = onLoadBytes(resolvedAttachment)
                when (res) {
                    is CampusResult.Ok -> {
                        val safeName = resolvedAttachment.name
                            .replace(Regex("""[\\/:*?"<>|]"""), "_")
                            .ifBlank { "${resolvedAttachment.id}.${ext.ifBlank { "bin" }}" }
                        val file = withContext(Dispatchers.IO) {
                            val dir = File(context.cacheDir, "preview_cache").apply { mkdirs() }
                            File(dir, safeName).apply { writeBytes(res.value) }
                        }
                        val uri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            file,
                        )
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, mime)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        val started = runCatching { context.startActivity(Intent.createChooser(intent, "选择应用打开")) }.isSuccess
                        if (!started) {
                            onShowMessage("手机上未找到可打开此格式（.${ext.uppercase()}）的应用，可先保存到本地。")
                        }
                    }
                    is CampusResult.Err -> onShowMessage("获取原文件失败：${res.error.userMessage}")
                }
            } finally {
                isOpeningExternal = false
            }
        }
    }

    Scaffold(
        containerColor = cs.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = resolvedAttachment.name.ifBlank { "附件预览" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = listOf(
                                ext.uppercase().ifBlank { kind.label },
                                resolvedAttachment.sizeLabel,
                                when (previewState) {
                                    is PreviewState.PdfReady -> "本地高清渲染"
                                    is PreviewState.ImageReady -> "双指缩放预览"
                                    is PreviewState.WebPreview -> "校内在线预览"
                                    is PreviewState.TextReady -> "纯文本阅读"
                                    else -> ""
                                },
                            ).filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                onSaveToDownloads(resolvedAttachment)
                            } else {
                                saveAsLauncher.launch(resolvedAttachment.name.ifBlank { "attachment.${ext.ifBlank { "bin" }}" })
                            }
                        },
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = "保存到手机下载目录")
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "更多选项")
                        }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text("保存到手机下载目录") },
                                leadingIcon = { Icon(Icons.Rounded.Download, null) },
                                onClick = {
                                    menuExpanded = false
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                        onSaveToDownloads(resolvedAttachment)
                                    } else {
                                        saveAsLauncher.launch(resolvedAttachment.name.ifBlank { "attachment.${ext.ifBlank { "bin" }}" })
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("另存为自选文件夹…") },
                                leadingIcon = { Icon(Icons.Rounded.SaveAs, null) },
                                onClick = {
                                    menuExpanded = false
                                    saveAsLauncher.launch(resolvedAttachment.name.ifBlank { "attachment.${ext.ifBlank { "bin" }}" })
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("用本机应用打开（WPS/Office）") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                                onClick = {
                                    menuExpanded = false
                                    openInExternalApp()
                                },
                            )
                            if (kind == AttachmentPreviewKind.PDF || kind == AttachmentPreviewKind.IMAGE) {
                                DropdownMenuItem(
                                    text = { Text(if (forceWebPreview) "切回本地高清预览" else "切换教学云网页预览") },
                                    leadingIcon = { Icon(if (forceWebPreview) Icons.Rounded.PictureAsPdf else Icons.Rounded.Language, null) },
                                    onClick = {
                                        menuExpanded = false
                                        forceWebPreview = !forceWebPreview
                                    },
                                )
                            }
                            if (previewState is PreviewState.PdfReady) {
                                DropdownMenuItem(
                                    text = { Text("切换缩放比例（当前 ${pdfZoom}x）") },
                                    leadingIcon = { Icon(Icons.Rounded.ZoomIn, null) },
                                    onClick = {
                                        menuExpanded = false
                                        pdfZoom = when {
                                            pdfZoom < 1.3f -> 1.5f
                                            pdfZoom < 1.8f -> 2f
                                            else -> 1f
                                        }
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("重新加载") },
                                leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                                onClick = {
                                    menuExpanded = false
                                    reloadNonce++
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (isOpeningExternal) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            when (val st = previewState) {
                PreviewState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(12.dp))
                            Text("正在加载附件预览…", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        }
                    }
                }

                is PreviewState.ImageReady -> {
                    ZoomableImageViewer(bitmap = st.bitmap)
                }

                is PreviewState.PdfReady -> {
                    NativePdfViewer(file = st.file, pageCount = st.pageCount, zoomScale = pdfZoom)
                }

                is PreviewState.TextReady -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                    ) {
                        BlCard {
                            Text(
                                text = st.text,
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }

                is PreviewState.WebPreview -> {
                    OfficeOnlineWebViewer(
                        url = st.url,
                        ext = ext,
                        onOpenExternal = ::openInExternalApp,
                        onSave = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                onSaveToDownloads(resolvedAttachment)
                            } else {
                                saveAsLauncher.launch(resolvedAttachment.name.ifBlank { "attachment.${ext.ifBlank { "bin" }}" })
                            }
                        },
                    )
                }

                is PreviewState.Error -> {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BlCard {
                            Text("无法直接预览该文件", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(6.dp))
                            Text(st.message, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                            Spacer(Modifier.height(14.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                            onSaveToDownloads(resolvedAttachment)
                                        } else {
                                            saveAsLauncher.launch(resolvedAttachment.name.ifBlank { "attachment.${ext.ifBlank { "bin" }}" })
                                        }
                                    },
                                ) { Text("保存到手机") }
                                OutlinedButton(onClick = ::openInExternalApp) { Text("本机应用打开") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomableImageViewer(bitmap: Bitmap) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color(0xFF151412))
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.4f
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (scale * zoom).coerceIn(1f, 5f)
                    scale = nextScale
                    offset = if (nextScale > 1f) offset + pan else Offset.Zero
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "图片预览",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y,
                ),
        )
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp),
            shape = RoundedCornerShape(20.dp),
            color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f),
        ) {
            Text(
                text = "双指缩放 · 双击重置（${String.format(Locale.ROOT, "%.1fx", scale)}）",
                style = MaterialTheme.typography.labelSmall,
                color = androidx.compose.ui.graphics.Color.White,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun NativePdfViewer(
    file: File,
    pageCount: Int,
    zoomScale: Float,
) {
    var pages by remember(file, zoomScale) { mutableStateOf<List<Bitmap>>(emptyList()) }
    var rendering by remember(file, zoomScale) { mutableStateOf(true) }

    LaunchedEffect(file, zoomScale) {
        rendering = true
        pages = withContext(Dispatchers.IO) {
            runCatching {
                val list = mutableListOf<Bitmap>()
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val maxPages = renderer.pageCount.coerceAtMost(80)
                        for (i in 0 until maxPages) {
                            renderer.openPage(i).use { page ->
                                val baseWidth = (1080 * zoomScale).toInt().coerceIn(720, 2200)
                                val ratio = baseWidth.toFloat() / page.width.coerceAtLeast(1).toFloat()
                                val targetHeight = (page.height * ratio).toInt().coerceIn(200, 3400)
                                val bmp = Bitmap.createBitmap(baseWidth, targetHeight, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                list += bmp
                            }
                        }
                    }
                }
                list
            }.getOrDefault(emptyList())
        }
        rendering = false
    }

    if (rendering && pages.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Spacer(Modifier.height(10.dp))
                Text("正在渲染 PDF（共 $pageCount 页）…", style = MaterialTheme.typography.bodyMedium)
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLow),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(pages) { index, bmp ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    shadowElevation = 2.dp,
                    color = androidx.compose.ui.graphics.Color.White,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "第 ${index + 1} 页",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "第 ${index + 1} / $pageCount 页",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (pageCount > 80) {
                item {
                    BlCard {
                        Text("已渲染前 80 页（共 $pageCount 页），完整阅读请保存到手机或用本机应用打开。", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun OfficeOnlineWebViewer(
    url: String,
    ext: String,
    onOpenExternal: () -> Unit,
    onSave: () -> Unit,
) {
    var progress by remember { mutableIntStateOf(15) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val cs = MaterialTheme.colorScheme

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.stopLoading()
            webViewRef?.destroy()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Surface(
            color = cs.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "校内在线预览（.${ext.uppercase().ifBlank { "DOC" }}）",
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onOpenExternal,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) { Text("本机打开", style = MaterialTheme.typography.labelMedium) }
                    Button(
                        onClick = onSave,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) { Text("保存", style = MaterialTheme.typography.labelMedium) }
                }
            }
        }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            progress = newProgress
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val target = request?.url?.toString().orEmpty()
                            val host = request?.url?.host?.lowercase(Locale.ROOT).orEmpty()
                            // Allow preview navigation within BUPT domains; block arbitrary external redirects
                            return if (host == "bupt.edu.cn" || host.endsWith(".bupt.edu.cn") || target == url) {
                                false
                            } else {
                                true
                            }
                        }
                    }
                    loadUrl(url, mapOf("Referer" to "https://ucloud.bupt.edu.cn/"))
                    webViewRef = this
                }
            },
            update = { wv ->
                if (wv.url != url && url.isNotBlank()) {
                    wv.loadUrl(url, mapOf("Referer" to "https://ucloud.bupt.edu.cn/"))
                }
            },
        )
    }
}

private fun decodeSampledBitmap(bytes: ByteArray, maxEdge: Int): Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
    var sample = 1
    while (opts.outWidth / sample > maxEdge || opts.outHeight / sample > maxEdge) {
        sample *= 2
    }
    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
    return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) }.getOrNull()
}
