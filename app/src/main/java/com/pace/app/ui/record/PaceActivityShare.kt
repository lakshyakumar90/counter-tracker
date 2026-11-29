package com.pace.app.ui.record

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.pace.app.PaceAppIcons
import com.pace.app.R
import com.pace.app.data.local.entity.TrackPointEntity
import com.pace.app.ui.components.PacePrimaryButton
import com.pace.app.ui.components.PaceSecondaryButton
import com.pace.app.ui.theme.LocalPaceDarkTheme
import java.io.File
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ShareTemplate(val label: String) {
    StoryReel("9:16 Story"),
    TransparentSticker("Reel Sticker"),
    MapCard("Map Card"),
    PhotoOverlay("Photo"),
}

@Composable
internal fun PaceActivityShare(
    points: List<TrackPointEntity>,
    distance: String,
    duration: String,
    isOnline: Boolean,
    onBack: () -> Unit,
    paceOrSpeed: String? = null,
    elevationGain: String? = null,
    sportLabel: String = "Run",
    activityTitle: String? = null,
    dateLabel: String? = null,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val darkTheme = LocalPaceDarkTheme.current
    val scope = rememberCoroutineScope()
    val directory = remember(context) { File(context.cacheDir, "activity-exports").apply { mkdirs() } }
    var photo by rememberSaveable { mutableStateOf<String?>(null) }
    var cameraOpen by rememberSaveable { mutableStateOf(false) }
    var photoBusy by remember { mutableStateOf(false) }
    var templateName by rememberSaveable { mutableStateOf(ShareTemplate.StoryReel.name) }
    val template = runCatching { ShareTemplate.valueOf(templateName) }.getOrDefault(ShareTemplate.StoryReel)
    var snapshotKey by remember { mutableIntStateOf(0) }
    var mapExportBusy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        cameraOpen = granted
        failed = !granted
    }
    val galleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            photoBusy = true
            scope.launch {
                val savedName = runCatching {
                    withContext(Dispatchers.IO) {
                        val file = File.createTempFile("pace-gallery-", ".jpg", directory)
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            file.outputStream().use { output -> input.copyTo(output) }
                        } ?: error("Cannot read selected image")
                        file.name
                    }
                }.getOrNull()
                if (savedName != null) photo = savedName else failed = true
                photoBusy = false
            }
        }
    }

    val stats = remember(distance, duration, paceOrSpeed, elevationGain, sportLabel, activityTitle, dateLabel) {
        ShareStats(
            distance = distance,
            duration = duration,
            paceOrSpeed = paceOrSpeed ?: "—",
            elevationGain = elevationGain ?: "—",
            sportLabel = sportLabel,
            title = activityTitle?.takeIf { it.isNotBlank() } ?: "$sportLabel Activity",
            dateLabel = dateLabel.orEmpty(),
        )
    }

    val preview by androidx.compose.runtime.key(template, photo, points, stats) {
        produceState<Bitmap?>(null) {
            value = withContext(Dispatchers.IO) {
                when (template) {
                    ShareTemplate.StoryReel -> renderStoryReelCard(points, stats)
                    ShareTemplate.TransparentSticker -> renderTransparentSticker(points, stats)
                    ShareTemplate.PhotoOverlay -> {
                        val image = photo?.let { File(directory, it) }?.let(::decodeSharePhoto)
                        renderPhotoOverlayCard(points, stats, image, basemap = false)
                    }
                    ShareTemplate.MapCard -> null
                }
            }
        }
    }

    val label = stringResource(R.string.pace_share_activity)
    fun share(file: File, mime: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newUri(context.contentResolver, label, uri)
        context.startActivity(Intent.createChooser(send, label))
    }

    fun sendImage(isPng: Boolean, makeCard: () -> Bitmap) {
        scope.launch {
            runCatching {
                val file = withContext(Dispatchers.IO) {
                    val card = makeCard()
                    val ext = if (isPng) ".png" else ".jpg"
                    val format = if (isPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                    File.createTempFile("pace-share-", ext, directory).also {
                        it.outputStream().use { stream -> check(card.compress(format, 95, stream)) }
                    }
                }
                share(file, if (isPng) "image/png" else "image/jpeg")
            }.onFailure { failed = true }
            mapExportBusy = false
        }
    }

    fun finishMapExport(map: Bitmap?) {
        if (!mapExportBusy || snapshotKey == 0) return
        snapshotKey = 0
        sendImage(isPng = false) { renderPhotoOverlayCard(points, stats, map, basemap = map != null) }
    }

    LaunchedEffect(snapshotKey) {
        if (snapshotKey != 0) {
            delay(4_000)
            finishMapExport(null)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(PaceAppIcons.Back, stringResource(R.string.pace_action_back)) }
            Column {
                Text("Share Story & Reel", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text("Export for Instagram Stories, Reels, or YouTube Shorts", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Template Picker
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ShareTemplate.entries.forEach { option ->
                if (option == ShareTemplate.MapCard && points.isEmpty()) return@forEach
                FilterChip(
                    selected = template == option,
                    onClick = { if (!mapExportBusy) templateName = option.name },
                    label = { Text(option.label, maxLines = 1) },
                )
            }
        }

        if (template == ShareTemplate.MapCard && points.isNotEmpty()) {
            com.pace.app.ui.maps.PaceMapPanel(
                darkTheme = darkTheme,
                isOnline = isOnline,
                routePoints = points,
                fitRoute = true,
                modifier = Modifier.fillMaxWidth().height(320.dp).clip(RoundedCornerShape(20.dp)),
                snapshotKey = snapshotKey,
                onSnapshot = ::finishMapExport,
            )
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stats.distance, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(stats.paceOrSpeed, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Text(stats.duration, style = MaterialTheme.typography.titleMedium)
                }
            }
        } else {
            preview?.let { bmp ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            if (template == ShareTemplate.TransparentSticker) androidx.compose.ui.graphics.Color(0xFF1E242E)
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        bmp.asImageBitmap(),
                        stringResource(R.string.pace_share_preview),
                        Modifier.fillMaxWidth().aspectRatio(bmp.width.toFloat() / bmp.height.coerceAtLeast(1)),
                    )
                }
            }
            if (template == ShareTemplate.TransparentSticker) {
                Text(
                    "Exports a transparent PNG sticker so you can paste your route & stats directly onto any Instagram Reel, Story, or YouTube Short.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (template == ShareTemplate.PhotoOverlay) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaceSecondaryButton(
                        "Take Photo",
                        onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                                cameraOpen = true
                            } else cameraPermission.launch(Manifest.permission.CAMERA)
                        },
                        modifier = Modifier.weight(1f),
                        enabled = !photoBusy,
                    )
                    PaceSecondaryButton(
                        "From Gallery",
                        onClick = { galleryPicker.launch("image/*") },
                        modifier = Modifier.weight(1f),
                        enabled = !photoBusy,
                    )
                }
            }
        }

        PacePrimaryButton(
            label = when (template) {
                ShareTemplate.TransparentSticker -> "Share Transparent Sticker (PNG)"
                ShareTemplate.StoryReel -> "Share 9:16 Story / Reel Card"
                ShareTemplate.MapCard -> "Share Map Card"
                ShareTemplate.PhotoOverlay -> "Share Photo Overlay"
            },
            onClick = {
                if (template == ShareTemplate.MapCard && points.isNotEmpty()) {
                    mapExportBusy = true
                    snapshotKey++
                } else {
                    preview?.let { card ->
                        sendImage(isPng = template == ShareTemplate.TransparentSticker) { card }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !photoBusy && !mapExportBusy && (preview != null || (template == ShareTemplate.MapCard && points.isNotEmpty())),
            icon = PaceAppIcons.Export,
        )

        if (points.isNotEmpty()) {
            PaceSecondaryButton(
                stringResource(R.string.pace_share_route_file),
                onClick = {
                    scope.launch {
                        runCatching {
                            val file = withContext(Dispatchers.IO) {
                                File.createTempFile("pace-route-", ".gpx", directory).apply {
                                    bufferedWriter().use { writer ->
                                        writer.append("<gpx version=\"1.1\" creator=\"Pace\" xmlns=\"http://www.topografix.com/GPX/1/1\"><trk><trkseg>")
                                        points.forEachIndexed { index, point ->
                                            if (index > 0 && points[index - 1].segmentIndex != point.segmentIndex) writer.append("</trkseg><trkseg>")
                                            writer.append("<trkpt lat=\"${point.latitude}\" lon=\"${point.longitude}\"><time>")
                                            writer.append(Instant.ofEpochMilli(point.timestampEpochMillis).toString())
                                            writer.append("</time></trkpt>")
                                        }
                                        writer.append("</trkseg></trk></gpx>")
                                    }
                                }
                            }
                            share(file, "application/gpx+xml")
                        }.onFailure { failed = true }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (failed) Text(stringResource(R.string.pace_share_failed), color = MaterialTheme.colorScheme.error)
    }

    if (cameraOpen) PaceShareCamera(distance, duration, onDismiss = { cameraOpen = false }, onCapture = { image ->
        cameraOpen = false
        photoBusy = true
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    File.createTempFile("pace-camera-", ".jpg", directory).also { file ->
                        file.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG, 94, it)) }
                    }.name
                }
            }
            photo = result.getOrNull() ?: photo
            failed = result.isFailure
            photoBusy = false
        }
    })
}

private data class ShareStats(
    val distance: String,
    val duration: String,
    val paceOrSpeed: String,
    val elevationGain: String,
    val sportLabel: String,
    val title: String,
    val dateLabel: String,
)

private fun decodeSharePhoto(file: File): Bitmap? {
    if (android.os.Build.VERSION.SDK_INT >= 28) {
        return runCatching {
            android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(file)) { decoder, info, _ ->
                decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                val sample = (maxOf(info.size.width, info.size.height) / 1_200).coerceAtLeast(1)
                decoder.setTargetSampleSize(sample)
            }
        }.getOrNull()
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply {
        inSampleSize = (maxOf(bounds.outWidth, bounds.outHeight) / 1_200).coerceAtLeast(1)
    })
}

private fun drawRouteTrace(
    canvas: Canvas,
    points: List<TrackPointEntity>,
    box: RectF,
    strokeColor: Int = 0xFFFC4C02.toInt(),
    glowColor: Int = 0x66FC4C02,
    outlineColor: Int = Color.WHITE,
) {
    if (points.size < 2) return
    val first = points.first()
    val longitudeScale = kotlin.math.cos(Math.toRadians(first.latitude)).coerceAtLeast(0.1)
    val coordinates = points.map { point ->
        val longitude = (point.longitude - first.longitude + 540) % 360 - 180
        longitude * longitudeScale to point.latitude
    }
    val minX = coordinates.minOf { it.first }
    val maxX = coordinates.maxOf { it.first }
    val minY = coordinates.minOf { it.second }
    val maxY = coordinates.maxOf { it.second }
    val scale = minOf(
        box.width() / (maxX - minX).coerceAtLeast(0.00001),
        box.height() / (maxY - minY).coerceAtLeast(0.00001),
    )
    val projected = coordinates.map { (x, y) ->
        (box.centerX() + (x - (minX + maxX) / 2) * scale).toFloat() to
            (box.centerY() - (y - (minY + maxY) / 2) * scale).toFloat()
    }
    val path = Path()
    projected.forEachIndexed { index, (x, y) ->
        if (index == 0 || points[index - 1].segmentIndex != points[index].segmentIndex) path.moveTo(x, y)
        else path.lineTo(x, y)
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    paint.color = glowColor
    paint.strokeWidth = 30f
    canvas.drawPath(path, paint)

    paint.color = outlineColor
    paint.strokeWidth = 18f
    canvas.drawPath(path, paint)

    paint.color = strokeColor
    paint.strokeWidth = 11f
    canvas.drawPath(path, paint)

    paint.style = Paint.Style.FILL
    // Start (green) & Finish (orange) dots
    val start = projected.first()
    val end = projected.last()
    paint.color = Color.WHITE
    canvas.drawCircle(start.first, start.second, 14f, paint)
    paint.color = 0xFF22C55E.toInt()
    canvas.drawCircle(start.first, start.second, 9f, paint)

    paint.color = Color.WHITE
    canvas.drawCircle(end.first, end.second, 14f, paint)
    paint.color = strokeColor
    canvas.drawCircle(end.first, end.second, 9f, paint)
}

/** 9:16 Vertical Poster (1080x1920) styled for Instagram Stories, Reels & YouTube Shorts. */
private fun renderStoryReelCard(points: List<TrackPointEntity>, stats: ShareStats): Bitmap {
    val w = 1080
    val h = 1920
    val output = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    // Sleek athletic dark charcoal-to-obsidian gradient
    paint.shader = LinearGradient(
        0f, 0f, w.toFloat(), h.toFloat(),
        intArrayOf(0xFF0B0E14.toInt(), 0xFF151C28.toInt(), 0xFF23130E.toInt()),
        floatArrayOf(0f, 0.65f, 1f),
        Shader.TileMode.CLAMP,
    )
    canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    paint.shader = null

    // Top Sport Pill + Brand
    val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFC4C02.toInt() }
    canvas.drawRoundRect(RectF(72f, 110f, 340f, 174f), 32f, 32f, pillPaint)
    paint.color = Color.WHITE
    paint.typeface = Typeface.DEFAULT_BOLD
    paint.textSize = 34f
    canvas.drawText(stats.sportLabel.uppercase(), 104f, 154f, paint)

    paint.textSize = 44f
    paint.color = 0xFFFC4C02.toInt()
    paint.textAlign = Paint.Align.RIGHT
    canvas.drawText("PACE", w - 72f, 158f, paint)
    paint.textAlign = Paint.Align.LEFT

    // Activity Title & Date
    paint.color = Color.WHITE
    paint.textSize = 62f
    canvas.drawText(stats.title.take(26), 72f, 274f, paint)
    if (stats.dateLabel.isNotBlank()) {
        paint.typeface = Typeface.DEFAULT
        paint.color = 0xFF94A3B8.toInt()
        paint.textSize = 36f
        canvas.drawText(stats.dateLabel, 72f, 328f, paint)
    }

    // Center Route Box
    if (points.size >= 2) {
        val routeBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x1AFFFFFF }
        canvas.drawRoundRect(RectF(72f, 390f, w - 72f, 1180f), 40f, 40f, routeBg)
        drawRouteTrace(canvas, points, RectF(132f, 450f, w - 132f, 1120f))
    }

    // Hero Distance
    val statsTop = if (points.size >= 2) 1260f else 680f
    paint.typeface = Typeface.DEFAULT_BOLD
    paint.color = 0xFF94A3B8.toInt()
    paint.textSize = 32f
    canvas.drawText("DISTANCE", 72f, statsTop, paint)
    paint.color = Color.WHITE
    paint.textSize = 136f
    canvas.drawText(stats.distance, 72f, statsTop + 132f, paint)

    // 3-Column Metrics Bar (Avg Pace/Speed, Time, Elevation)
    val rowTop = statsTop + 210f
    val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x22FFFFFF }
    val cols = listOf(
        "AVG PACE / SPEED" to stats.paceOrSpeed,
        "MOVING TIME" to stats.duration,
        "ELEVATION" to stats.elevationGain,
    )
    val colWidth = (w - 144f - 40f) / 3f
    cols.forEachIndexed { i, (k, v) ->
        val left = 72f + i * (colWidth + 20f)
        canvas.drawRoundRect(RectF(left, rowTop, left + colWidth, rowTop + 190f), 28f, 28f, cardPaint)
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.color = 0xFF94A3B8.toInt()
        paint.textSize = 24f
        canvas.drawText(k, left + 24f, rowTop + 56f, paint)
        paint.color = Color.WHITE
        paint.textSize = 48f
        canvas.drawText(v, left + 24f, rowTop + 136f, paint)
    }

    // Footer
    paint.typeface = Typeface.DEFAULT
    paint.color = 0xFF64748B.toInt()
    paint.textSize = 28f
    canvas.drawText("Tracked offline with Pace", 72f, h - 80f, paint)

    return output
}

/** Transparent PNG Sticker (1080x1080) designed to overlay directly on Instagram Reels / Stories / YouTube Shorts. */
private fun renderTransparentSticker(points: List<TrackPointEntity>, stats: ShareStats): Bitmap {
    val w = 1080
    val h = 1080
    val output = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)
    // Intentionally transparent background!

    if (points.size >= 2) {
        drawRouteTrace(
            canvas,
            points,
            RectF(120f, 80f, w - 120f, 640f),
            strokeColor = 0xFFFC4C02.toInt(),
            glowColor = 0x55FC4C02,
            outlineColor = Color.WHITE,
        )
    }

    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.DEFAULT_BOLD
        setShadowLayer(12f, 0f, 4f, 0xCC000000.toInt())
    }
    paint.textAlign = Paint.Align.CENTER

    paint.textSize = 36f
    paint.color = 0xFFFC4C02.toInt()
    canvas.drawText("PACE · ${stats.sportLabel.uppercase()}", w / 2f, 720f, paint)

    paint.color = Color.WHITE
    paint.textSize = 116f
    canvas.drawText(stats.distance, w / 2f, 845f, paint)

    paint.textSize = 46f
    canvas.drawText("${stats.paceOrSpeed}   ·   ${stats.duration}   ·   ${stats.elevationGain}", w / 2f, 940f, paint)

    return output
}

/** Photo or Map Card with sleek bottom gradient scrim and 4-stat Strava-style bar. */
private fun renderPhotoOverlayCard(
    points: List<TrackPointEntity>,
    stats: ShareStats,
    photo: Bitmap?,
    basemap: Boolean,
): Bitmap {
    val width = 1080
    val imageHeight = photo?.let { (width.toDouble() * it.height / it.width).toInt().coerceIn(640, 1600) } ?: 1080
    val height = if (basemap) imageHeight + 290 else imageHeight
    val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    canvas.drawColor(0xFF0E1116.toInt())
    if (photo != null) {
        canvas.drawBitmap(photo, null, Rect(0, 0, width, imageHeight), paint)
        if (!basemap) {
            paint.shader = LinearGradient(
                0f, (height - 420).toFloat(), 0f, height.toFloat(),
                0x00000000, 0xE60B0E14.toInt(), Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, (height - 420).toFloat(), width.toFloat(), height.toFloat(), paint)
            paint.shader = null
        }
    }
    if (!basemap && points.size >= 2) {
        drawRouteTrace(canvas, points, RectF(100f, 80f, width - 100f, (height - 340).toFloat().coerceAtLeast(240f)))
    }

    val barTop = height - 250f
    paint.color = 0xFFFC4C02.toInt()
    paint.typeface = Typeface.DEFAULT_BOLD
    paint.textSize = 36f
    canvas.drawText("PACE · ${stats.sportLabel.uppercase()}", 64f, barTop + 36f, paint)

    paint.color = Color.WHITE
    paint.textSize = 72f
    canvas.drawText(stats.distance, 64f, barTop + 124f, paint)

    paint.textSize = 40f
    paint.color = 0xFFE2E8F0.toInt()
    canvas.drawText("${stats.paceOrSpeed}  ·  ${stats.duration}  ·  ${stats.elevationGain}", 64f, barTop + 186f, paint)

    if (basemap) {
        paint.typeface = Typeface.DEFAULT
        paint.color = 0xFF94A3B8.toInt()
        paint.textSize = 20f
        canvas.drawText("© OpenStreetMap contributors · OpenFreeMap", 64f, height - 22f, paint)
    }
    return output
}
