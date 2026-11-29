package com.pace.app.ui.maps

import android.Manifest
import android.content.pm.PackageManager
import android.os.StatFs
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pace.app.PaceAppIcons
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.pace.app.PaceAppContainer
import com.pace.app.R
import com.pace.app.data.local.entity.MapPackMetadataEntity
import com.pace.app.domain.maps.OfflineMapRegionPolicy
import com.pace.app.ui.theme.LocalPaceDarkTheme
import java.util.UUID
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition

private const val MAP_STYLE = "https://tiles.openfreemap.org/styles/liberty"
private const val MAP_STYLE_VERSION = "openfreemap-liberty-v1"

private data class PackProgress(val completedTiles: Long, val totalResources: Long, val actualBytes: Long)

private data class RadiusPreset(val label: String, val radiusKm: Int)

private val RADIUS_PRESETS = listOf(
    RadiusPreset("10 mi (16 km)", OfflineMapRegionPolicy.milesToKm(10)),
    RadiusPreset("15 mi (24 km)", OfflineMapRegionPolicy.milesToKm(15)),
    RadiusPreset("20 mi (32 km)", OfflineMapRegionPolicy.milesToKm(20)),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaceOfflineMapPackControls(
    container: PaceAppContainer,
    isOnline: Boolean,
    modifier: Modifier = Modifier,
    previewCamera: org.maplibre.android.camera.CameraPosition? = null,
    currentLocation: LatLng? = null,
) {
    val context = LocalContext.current
    val darkTheme = LocalPaceDarkTheme.current
    val scope = rememberCoroutineScope()
    val manager = remember(context) { OfflineManager.getInstance(context.applicationContext) }
    val packs by container.mapPackRepository.observeMapPacks().collectAsState(initial = emptyList())
    val regions = remember { mutableStateMapOf<String, OfflineRegion>() }
    val progress = remember { mutableStateMapOf<String, PackProgress>() }
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<MapPackMetadataEntity?>(null) }
    var name by rememberSaveable { mutableStateOf("My Surroundings") }
    var latitude by rememberSaveable { mutableStateOf<Double?>(null) }
    var longitude by rememberSaveable { mutableStateOf<Double?>(null) }
    var radiusKm by rememberSaveable { mutableStateOf(OfflineMapRegionPolicy.milesToKm(10)) }
    var uiError by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var locating by remember { mutableStateOf(false) }
    val locationToken = remember { CancellationTokenSource() }
    DisposableEffect(locationToken) { onDispose { locationToken.cancel() } }

    fun fetchCurrentGps(onFound: (Double, Double) -> Unit) {
        locating = true
        uiError = null
        try {
            LocationServices.getFusedLocationProviderClient(context)
                .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, locationToken.token)
                .addOnCompleteListener { task ->
                    locating = false
                    val fix = if (task.isSuccessful) task.result else null
                    if (fix != null) {
                        onFound(fix.latitude, fix.longitude)
                    } else if (currentLocation != null) {
                        onFound(currentLocation.latitude, currentLocation.longitude)
                    } else {
                        uiError = "Unable to detect GPS location. Tap the map to choose an area."
                    }
                }
        } catch (_: SecurityException) {
            locating = false
            uiError = "Location permission required to auto-detect surroundings."
        }
    }

    val gpsPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants.values.any { it }) {
            fetchCurrentGps { lat, lng ->
                latitude = lat
                longitude = lng
                if (name.isBlank()) name = "My Surroundings"
                showCreate = true
            }
        } else {
            showCreate = true
        }
    }

    val area = remember(latitude, longitude, radiusKm) {
        OfflineMapRegionPolicy.around(latitude ?: Double.NaN, longitude ?: Double.NaN, radiusKm)
    }
    val coverage = remember(area) {
        area?.let { bounds ->
            (OfflineMapRegionPolicy.MAX_ZOOM downTo OfflineMapRegionPolicy.MIN_ZOOM).firstNotNullOfOrNull { zoom ->
                OfflineMapRegionPolicy.estimate(bounds.south, bounds.west, bounds.north, bounds.east, zoom)
                    ?.takeIf { it.withinLimits }?.let { zoom to it }
            }
        }
    }
    val estimate = coverage?.second
    val mapPacksTitle = stringResource(R.string.pace_map_packs_title)
    val mapPackLimitError = stringResource(R.string.pace_map_pack_limit_error)
    val mapStorageLimitError = stringResource(R.string.pace_map_storage_limit_error)
    val mapFreeSpaceError = stringResource(R.string.pace_map_free_space_error)
    val mapNameRequired = stringResource(R.string.pace_map_name_required)
    val mapDownloadFailed = stringResource(R.string.pace_map_download_failed)
    val mapInvalidBounds = stringResource(R.string.pace_map_pack_invalid_bounds)

    fun attachObserver(metadata: MapPackMetadataEntity, region: OfflineRegion) {
        regions[metadata.id] = region
        region.setDeliverInactiveMessages(true)
        region.setObserver(object : OfflineRegion.OfflineRegionObserver {
            override fun onStatusChanged(status: OfflineRegionStatus) {
                val exceedsPackLimit = status.completedResourceSize > OfflineMapRegionPolicy.PACK_BYTE_LIMIT
                if (exceedsPackLimit) region.setDownloadState(OfflineRegion.STATE_INACTIVE)
                val current = when {
                    exceedsPackLimit -> "ERROR"
                    status.isComplete -> "AVAILABLE"
                    status.downloadState == OfflineRegion.STATE_ACTIVE -> "DOWNLOADING"
                    else -> "PAUSED"
                }
                progress[metadata.id] = PackProgress(status.completedTileCount, status.requiredResourceCount, status.completedResourceSize)
                scope.launch {
                    val otherBytes = container.mapPackRepository.getAll().asSequence()
                        .filterNot { it.id == metadata.id }.sumOf { it.downloadedBytes.coerceAtLeast(0) }
                    val exceedsSavedMapLimit = status.completedResourceSize + otherBytes > OfflineMapRegionPolicy.TOTAL_BYTE_LIMIT
                    if (exceedsSavedMapLimit) region.setDownloadState(OfflineRegion.STATE_INACTIVE)
                    container.mapPackRepository.save(metadata.copy(
                        status = if (exceedsSavedMapLimit) "ERROR" else current,
                        downloadedBytes = status.completedResourceSize.coerceAtLeast(0),
                        updatedAtEpochMillis = System.currentTimeMillis(),
                    ))
                }
            }

            override fun onError(error: org.maplibre.android.offline.OfflineRegionError) {
                scope.launch {
                    container.mapPackRepository.save(metadata.copy(status = "ERROR", updatedAtEpochMillis = System.currentTimeMillis()))
                }
            }

            override fun mapboxTileCountLimitExceeded(limit: Long) {
                scope.launch {
                    container.mapPackRepository.save(metadata.copy(status = "ERROR", updatedAtEpochMillis = System.currentTimeMillis()))
                }
            }
        })
        region.getStatus(object : OfflineRegion.OfflineRegionStatusCallback {
            override fun onStatus(status: OfflineRegionStatus?) {
                status ?: return
                progress[metadata.id] = PackProgress(status.completedTileCount, status.requiredResourceCount, status.completedResourceSize)
                scope.launch {
                    val state = if (status.isComplete) "AVAILABLE" else if (status.downloadState == OfflineRegion.STATE_ACTIVE) "DOWNLOADING" else "PAUSED"
                    container.mapPackRepository.save(metadata.copy(status = state, downloadedBytes = status.completedResourceSize.coerceAtLeast(0), updatedAtEpochMillis = System.currentTimeMillis()))
                }
            }
            override fun onError(error: String?) { progress.remove(metadata.id) }
        })
    }

    LaunchedEffect(manager) {
        manager.listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
            override fun onList(offlineRegions: Array<OfflineRegion>?) {
                offlineRegions ?: return
                offlineRegions.forEach { region ->
                    val metadataJson = runCatching { JSONObject(region.metadata.toString(Charsets.UTF_8)) }.getOrNull() ?: return@forEach
                    val regionId = metadataJson.optString("regionId").takeIf(String::isNotBlank) ?: return@forEach
                    scope.launch {
                        val existing = container.mapPackRepository.getByRegion(regionId)
                        val metadata = existing ?: MapPackMetadataEntity(
                            id = region.id.toString(), regionId = regionId,
                            name = metadataJson.optString("name", "Offline map"),
                            southLatitude = metadataJson.optDouble("south"), westLongitude = metadataJson.optDouble("west"),
                            northLatitude = metadataJson.optDouble("north"), eastLongitude = metadataJson.optDouble("east"),
                            version = MAP_STYLE_VERSION, status = "PAUSED", updatedAtEpochMillis = System.currentTimeMillis(),
                        )
                        if (metadata.version != MAP_STYLE_VERSION) {
                            region.setDownloadState(OfflineRegion.STATE_INACTIVE)
                            container.mapPackRepository.save(metadata.copy(status = "OUTDATED", updatedAtEpochMillis = System.currentTimeMillis()))
                            regions[metadata.id] = region
                        } else {
                            container.mapPackRepository.save(metadata)
                            attachObserver(metadata, region)
                        }
                    }
                }
            }
            override fun onError(error: String) { uiError = mapDownloadFailed }
        })
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(mapPacksTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Download 10–20 miles around you once so maps & GPS work 100% offline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = {
                uiError = null
                if (currentLocation != null) {
                    latitude = currentLocation.latitude
                    longitude = currentLocation.longitude
                }
                showCreate = true
            }) { Text(stringResource(R.string.pace_map_pack_add)) }
        }
        if (packs.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Ready for offline runs & rides", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (isOnline) "Download your surrounding 10–20 mile map pack now while you have internet."
                        else "Connect to internet once to download your local 10–20 mile offline map.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(
                        enabled = isOnline && !locating,
                        onClick = {
                            val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                            if (currentLocation != null) {
                                latitude = currentLocation.latitude
                                longitude = currentLocation.longitude
                                if (name.isBlank()) name = "My Surroundings"
                                showCreate = true
                            } else if (hasPerm) {
                                fetchCurrentGps { lat, lng ->
                                    latitude = lat
                                    longitude = lng
                                    if (name.isBlank()) name = "My Surroundings"
                                    showCreate = true
                                }
                            } else {
                                gpsPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (locating) "Detecting your location..." else "Download 10–20 mi around me")
                    }
                }
            }
        }
        packs.forEach { pack ->
            val status = pack.status
            val details = progress[pack.id]
            val ratio = details?.takeIf { it.totalResources > 0 }?.let {
                (it.completedTiles.toFloat() / it.totalResources.toFloat()).coerceIn(0f, 1f)
            }
            ElevatedCard(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(pack.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (status == "AVAILABLE") MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Text(
                                stringResource(statusResource(status)),
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    if (status == "DOWNLOADING" && ratio != null) {
                        LinearProgressIndicator(
                            progress = { ratio },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
                        )
                    }
                    Text(
                        stringResource(
                            R.string.pace_map_pack_status,
                            stringResource(statusResource(status)),
                            android.text.format.Formatter.formatShortFileSize(context, pack.downloadedBytes),
                            details?.completedTiles ?: 0L,
                            details?.totalResources ?: 0L,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (status == "ERROR") Text(stringResource(R.string.pace_map_pack_attention_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (status == "OUTDATED") {
                            Button(enabled = isOnline, onClick = {
                                regions[pack.id]?.invalidate(object : OfflineRegion.OfflineRegionInvalidateCallback {
                                    override fun onInvalidate() {
                                        val updated = pack.copy(version = MAP_STYLE_VERSION, status = "DOWNLOADING", updatedAtEpochMillis = System.currentTimeMillis())
                                        scope.launch { container.mapPackRepository.save(updated) }
                                        regions[pack.id]?.setDownloadState(OfflineRegion.STATE_ACTIVE)
                                    }
                                    override fun onError(error: String) { uiError = mapDownloadFailed }
                                })
                            }) { Text(stringResource(R.string.pace_map_pack_update)) }
                        }
                        if (status == "DOWNLOADING" || status == "ERROR") {
                            OutlinedButton(onClick = { regions[pack.id]?.setDownloadState(OfflineRegion.STATE_INACTIVE) }) { Text(stringResource(R.string.pace_map_pack_pause)) }
                        } else if (status != "AVAILABLE") {
                            Button(enabled = isOnline && regions.containsKey(pack.id), onClick = { regions[pack.id]?.setDownloadState(OfflineRegion.STATE_ACTIVE) }) { Text(stringResource(R.string.pace_map_pack_resume)) }
                        }
                        TextButton(onClick = { deleteTarget = pack }) { Text(stringResource(R.string.pace_map_pack_delete)) }
                    }
                }
            }
        }
    }

    if (showCreate) {
        val aggregateBytes = packs.sumOf { it.downloadedBytes.coerceAtLeast(0) }
        val estimatedBytes = estimate?.estimatedBytes ?: 0L
        val enoughSpace = runCatching { StatFs(context.filesDir.absolutePath).availableBytes >= estimatedBytes + 25L * 1024 * 1024 }.getOrDefault(false)
        Dialog(
            onDismissRequest = { if (!busy) showCreate = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.onBackground,
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Full-screen page header
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            IconButton(enabled = !busy, onClick = { showCreate = false }) {
                                Icon(PaceAppIcons.Back, contentDescription = stringResource(R.string.pace_action_back))
                            }
                            Text(
                                stringResource(R.string.pace_map_pack_add_title),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        TextButton(
                            enabled = !locating && !busy,
                            onClick = {
                                fetchCurrentGps { lat, lng ->
                                    latitude = lat
                                    longitude = lng
                                }
                            },
                        ) { Text(if (locating) "Locating..." else "Use GPS") }
                    }

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        item {
                            Text(
                                "Tap anywhere on the map or use GPS to select the center of your offline region.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        item {
                            PaceMapPanel(
                                darkTheme = darkTheme,
                                isOnline = isOnline,
                                modifier = Modifier.fillMaxWidth().height(320.dp).clip(RoundedCornerShape(22.dp)),
                                initialCamera = previewCamera,
                                locationJump = latitude?.let { lat -> longitude?.let { lng -> LatLng(lat, lng) } },
                                locationJumpKey = if (latitude != null) 1 else 0,
                                onMapTap = { lat, lng ->
                                    latitude = lat
                                    longitude = lng
                                    uiError = null
                                },
                                selection = latitude?.let { lat -> longitude?.let { lng -> LatLng(lat, lng) } },
                                selectionRadiusKm = radiusKm,
                            )
                        }
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Coverage radius", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(
                                        "10 mi" to OfflineMapRegionPolicy.milesToKm(10),
                                        "15 mi" to OfflineMapRegionPolicy.milesToKm(15),
                                        "20 mi" to OfflineMapRegionPolicy.milesToKm(20),
                                    ).forEach { (shortLabel, km) ->
                                        FilterChip(
                                            selected = radiusKm == km,
                                            onClick = { radiusKm = km; uiError = null },
                                            label = { Text(shortLabel, maxLines = 1) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                        item {
                            OutlinedTextField(
                                value = name,
                                onValueChange = { name = it.take(50) },
                                label = { Text(stringResource(R.string.pace_map_pack_name)) },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                            )
                        }
                        item {
                            val currentEstimate = estimate
                            if (currentEstimate == null && latitude != null) {
                                Text(stringResource(R.string.pace_map_pack_invalid_bounds), color = MaterialTheme.colorScheme.error)
                            } else if (currentEstimate != null) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        stringResource(
                                            R.string.pace_map_pack_estimate,
                                            currentEstimate.tileCount,
                                            android.text.format.Formatter.formatShortFileSize(context, currentEstimate.estimatedBytes),
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(14.dp),
                                    )
                                }
                            }
                        }
                        if (uiError != null) {
                            item { Text(uiError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                        }
                    }

                    // Pinned full-width Download CTA
                    Button(
                        enabled = !busy && isOnline && coverage != null,
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        shape = RoundedCornerShape(16.dp),
                        onClick = {
                            val box = estimate
                            if (name.isBlank()) { uiError = mapNameRequired; return@Button }
                            if (box == null) { uiError = mapInvalidBounds; return@Button }
                            if (!box.withinLimits) { uiError = mapPackLimitError; return@Button }
                            if (aggregateBytes + box.estimatedBytes > OfflineMapRegionPolicy.TOTAL_BYTE_LIMIT) { uiError = mapStorageLimitError; return@Button }
                            if (!enoughSpace) { uiError = mapFreeSpaceError; return@Button }
                            val (s, w, n, e) = area ?: return@Button
                            val zoom = coverage?.first ?: return@Button
                            val regionId = UUID.randomUUID().toString()
                            val metadataJson = JSONObject().put("regionId", regionId).put("name", name.trim())
                                .put("south", s).put("west", w).put("north", n).put("east", e)
                            val bounds = LatLngBounds.from(n, e, s, w)
                            val definition = OfflineTilePyramidRegionDefinition(
                                MAP_STYLE, bounds, OfflineMapRegionPolicy.MIN_ZOOM.toDouble(), zoom.toDouble(),
                                context.resources.displayMetrics.density,
                            )
                            busy = true
                            manager.createOfflineRegion(definition, metadataJson.toString().toByteArray(Charsets.UTF_8), object : OfflineManager.CreateOfflineRegionCallback {
                                override fun onCreate(offlineRegion: OfflineRegion) {
                                    scope.launch {
                                        val entity = MapPackMetadataEntity(
                                            id = offlineRegion.id.toString(), regionId = regionId, name = name.trim(),
                                            southLatitude = s, westLongitude = w, northLatitude = n, eastLongitude = e,
                                            version = MAP_STYLE_VERSION, downloadedBytes = 0, status = "DOWNLOADING",
                                            updatedAtEpochMillis = System.currentTimeMillis(),
                                        )
                                        container.mapPackRepository.save(entity)
                                        attachObserver(entity, offlineRegion)
                                        offlineRegion.setDownloadState(OfflineRegion.STATE_ACTIVE)
                                        busy = false
                                        showCreate = false
                                        name = "My Surroundings"; latitude = null; longitude = null; radiusKm = OfflineMapRegionPolicy.milesToKm(10)
                                    }
                                }

                                override fun onError(error: String) {
                                    busy = false
                                    uiError = mapDownloadFailed
                                }
                            })
                        },
                    ) { Text(if (busy) stringResource(R.string.pace_map_pack_starting) else stringResource(R.string.pace_map_pack_download), style = MaterialTheme.typography.titleMedium) }
                }
            }
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.pace_map_pack_delete_title)) },
            text = { Text(stringResource(R.string.pace_map_pack_delete_body, target.name)) },
            confirmButton = {
                TextButton(onClick = {
                    val region = regions[target.id]
                    if (region == null) {
                        scope.launch { container.mapPackRepository.delete(target.id); deleteTarget = null }
                    } else region.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
                        override fun onDelete() {
                            regions.remove(target.id); progress.remove(target.id)
                            scope.launch { container.mapPackRepository.delete(target.id); deleteTarget = null }
                        }
                        override fun onError(error: String) { deleteTarget = null }
                    })
                }) { Text(stringResource(R.string.pace_map_pack_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.pace_cancel)) } },
        )
    }
}

private fun statusResource(value: String): Int = when (value) {
    "AVAILABLE" -> R.string.pace_map_pack_available
    "DOWNLOADING" -> R.string.pace_map_pack_downloading
    "PAUSED" -> R.string.pace_map_pack_paused
    "ERROR" -> R.string.pace_map_pack_attention
    "OUTDATED" -> R.string.pace_map_pack_outdated
    else -> R.string.pace_map_pack_paused
}
