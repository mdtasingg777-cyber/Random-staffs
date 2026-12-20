package io.nexora.optix

import androidx.camera.core.*
import androidx.camera.video.*
import androidx.camera.view.*
import androidx.camera.view.video.AudioConfig
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.util.concurrent.Executors
import kotlinx.coroutines.*

@Composable
fun Strip(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Capture(host: MainActivity, media: MediaRepository, state: Studio, page: Int) {
    val camera = remember { LifecycleCameraController(host) }
    val preview = remember {
        PreviewView(host).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE }
    }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scope = rememberCoroutineScope()
    var mode by remember(page) { mutableStateOf("Photo") }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var paused by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var count by remember { mutableIntStateOf(0) }
    var flash by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<CameraInfo?>(null) }
    var controls by remember { mutableStateOf(false) }
    var ratio by remember { mutableFloatStateOf(0f) }
    var custom by remember { mutableStateOf(false) }
    val prefs = remember { host.getSharedPreferences("guides", 0) }
    var boundary by remember {
        mutableStateOf(
            Boundary(
                prefs.getFloat("x", .5f),
                prefs.getFloat("y", .5f),
                prefs.getFloat("scale", .8f),
            )
        )
    }
    val analyzing = (page == 1 && !custom) || page == 2 || mode == "Vision"
    val locked = busy || recording != null
    val front = state.front
    val pose = remember(front, page) { mutableStateOf<Body?>(null) }
    val hint = remember(page, mode, front, ratio) { mutableStateOf<Scene?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { recording?.stop() }
    DisposableEffect(Unit) {
        onDispose {
            recording?.stop()
            camera.clearImageAnalysisAnalyzer()
            camera.unbind()
            executor.shutdown()
        }
    }
    DisposableEffect(front, mode, page, retry, ratio, analyzing) {
        val ready =
            androidx.lifecycle.Observer<PreviewView.StreamState> {
                if (it == PreviewView.StreamState.STREAMING) info = camera.cameraInfo
            }
        preview.previewStreamState.observe(host, ready)
        var active = true
        val detector =
            if (page == 2)
                PoseAnalyzer { body -> host.mainExecutor.execute { if (active) pose.value = body } }
            else null
        info = null
        error = false
        val framing =
            if (analyzing && page != 2)
                FrameAnalyzer(front) { result ->
                    host.mainExecutor.execute { if (active) hint.value = result }
                }
            else null
        camera.initializationFuture.addListener(
            {
                if (active)
                    runCatching {
                            camera.initializationFuture.get()
                            camera.cameraSelector =
                                if (front) CameraSelector.DEFAULT_FRONT_CAMERA
                                else CameraSelector.DEFAULT_BACK_CAMERA
                            camera.setEnabledUseCases(
                                when {
                                    mode == "Video" -> CameraController.VIDEO_CAPTURE
                                    analyzing ->
                                        CameraController.IMAGE_CAPTURE or
                                            CameraController.IMAGE_ANALYSIS
                                    else -> CameraController.IMAGE_CAPTURE
                                }
                            )
                            if (detector != null)
                                camera.setImageAnalysisAnalyzer(executor, detector)
                            else if (framing != null)
                                camera.setImageAnalysisAnalyzer(executor, framing)
                            preview.controller = camera
                            camera.bindToLifecycle(host)
                            info = camera.cameraInfo
                            flash = false
                            camera.imageCaptureFlashMode = ImageCapture.FLASH_MODE_OFF
                        }
                        .onFailure { error = true }
            },
            host.mainExecutor,
        )
        onDispose {
            preview.previewStreamState.removeObserver(ready)
            active = false
            detector?.close()
            framing?.close()
            recording?.stop()
            camera.clearImageAnalysisAnalyzer()
            camera.unbind()
        }
    }
    val manual = remember(info, page, mode, ratio) { Manual() }
    info?.let { ApplyManual(host, camera, it, manual) }
    val landscape = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 510
    val tools: @Composable () -> Unit = {
        if (locked) Spacer(Modifier.height(48.dp))
        else
            Strip {
                Tool("Grid", state.grid) { state.grid = !state.grid }
                if (mode != "Video") {
                    TextButton({
                        state.timer =
                            when (state.timer) {
                                0 -> 3
                                3 -> 10
                                else -> 0
                            }
                    }) {
                        Glyph("Timer", if (state.timer == 0) Color.White else cyan)
                        Text(" ${state.timer}s")
                    }
                    if (!manual.sensor && info?.hasFlashUnit() == true)
                        Tool("Flash", flash) {
                            flash = !flash
                            camera.imageCaptureFlashMode =
                                if (flash) ImageCapture.FLASH_MODE_ON
                                else ImageCapture.FLASH_MODE_OFF
                        }
                }
                TextButton({
                    ratio =
                        when (ratio) {
                            0f -> 1f
                            1f -> .75f
                            else -> 0f
                        }
                }) {
                    Text(
                        when (ratio) {
                            0f -> "Fill"
                            1f -> "1:1"
                            else -> "3:4"
                        }
                    )
                }
                Tool("Controls", controls) { controls = true }
            }
    }
    val viewfinder: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier, contentAlignment = Alignment.Center) {
            Box(if (ratio == 0f) Modifier.fillMaxSize() else Modifier.aspectRatio(ratio)) {
                AndroidView({ preview }, Modifier.fillMaxSize())
                if (state.grid)
                    Canvas(Modifier.fillMaxSize()) {
                        for (i in 1..2) {
                            val x = size.width * i / 3
                            val y = size.height * i / 3
                            drawLine(
                                Color.White.copy(.4f),
                                androidx.compose.ui.geometry.Offset(x, 0f),
                                androidx.compose.ui.geometry.Offset(x, size.height),
                            )
                            drawLine(
                                Color.White.copy(.4f),
                                androidx.compose.ui.geometry.Offset(0f, y),
                                androidx.compose.ui.geometry.Offset(size.width, y),
                            )
                        }
                    }
                if (analyzing && page != 2) LiveGuidance(hint.value, mode == "Vision")
                if (page == 1 && custom) CustomFrame(boundary)
                if (page == 2) PoseOverlay(pose.value)
                if (count > 0)
                    Text(
                        "$count",
                        Modifier.align(Alignment.Center),
                        style = MaterialTheme.typography.displayLarge,
                    )
                if (error)
                    Button({ retry++ }, Modifier.align(Alignment.Center)) {
                        Text("Camera unavailable · Retry")
                    }
            }
        }
    }
    if (controls && !locked) {
        ModalBottomSheet(onDismissRequest = { controls = false }) {
            Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState())) {
                Text("Camera controls", style = MaterialTheme.typography.titleLarge)
                if (page == 1) {
                    TextButton({ custom = !custom }) {
                        Text(if (custom) "Use automatic framing" else "Use custom frame")
                    }
                    if (custom) {
                        Text("Size")
                        Slider(
                            boundary.scale,
                            { boundary = boundary.copy(scale = it) },
                            valueRange = .25f..1f,
                        )
                        Text("Horizontal")
                        Slider(boundary.x, { boundary = boundary.copy(x = it) })
                        Text("Vertical")
                        Slider(boundary.y, { boundary = boundary.copy(y = it) })
                        Row {
                            TextButton({ boundary = Boundary() }) { Text("Reset") }
                            Button({
                                prefs
                                    .edit()
                                    .putFloat("x", boundary.x)
                                    .putFloat("y", boundary.y)
                                    .putFloat("scale", boundary.scale)
                                    .apply()
                                controls = false
                            }) {
                                Text("Save guide")
                            }
                        }
                    }
                }
                val exp = info?.exposureState
                if (!manual.sensor && exp?.isExposureCompensationSupported == true) {
                    var ev by
                        remember(info) {
                            mutableFloatStateOf(exp.exposureCompensationIndex.toFloat())
                        }
                    Text("Exposure index ${ev.toInt()}")
                    Slider(
                        ev,
                        {
                            ev = it
                            camera.cameraControl?.setExposureCompensationIndex(it.toInt())
                        },
                        valueRange =
                            exp.exposureCompensationRange.run { lower.toFloat()..upper.toFloat() },
                    )
                }
                info?.let {
                    ManualControls(it, manual) {
                        flash = false
                        camera.imageCaptureFlashMode = ImageCapture.FLASH_MODE_OFF
                    }
                }
                Text(
                    "On-device ML Kit: face and pose models bundled. The SDK supports usage metrics; this build excludes internet permission.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
    val bottom: @Composable () -> Unit = {
        Strip {
            info?.zoomState?.value?.let { z ->
                listOf(z.minZoomRatio, 1f, 2f, 3f, 5f, z.maxZoomRatio)
                    .distinct()
                    .filter { it in z.minZoomRatio..z.maxZoomRatio }
                    .forEach { r ->
                        TextButton({ camera.setZoomRatio(r) }) { Text("%.1f×".format(r)) }
                    }
            }
        }
        if (page == 0 && locked) Spacer(Modifier.height(48.dp))
        if (page == 0 && !locked)
            Strip {
                listOf("Video", "Photo", "Vision").forEach { m ->
                    TextButton({ mode = m }) {
                        Text(m, color = if (mode == m) cyan else Color.White)
                    }
                }
            }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (recording != null)
                TextButton({
                    if (paused) recording?.resume() else recording?.pause()
                    paused = !paused
                }) {
                    Text(if (paused) "Resume" else "Pause")
                }
            else Tool("Library", enabled = !locked) { state.page.value = 4 }
            Button(
                onClick = {
                    if (recording != null) recording?.stop()
                    else if (mode == "Video") {
                        val file = media.newFile("mp4")
                        runCatching {
                                paused = false
                                recording =
                                    camera.startRecording(
                                        FileOutputOptions.Builder(file).build(),
                                        AudioConfig.AUDIO_DISABLED,
                                        host.mainExecutor,
                                    ) { event ->
                                        if (event is VideoRecordEvent.Finalize) {
                                            recording = null
                                            if (event.hasError()) {
                                                file.delete()
                                                host.notifyUser("Video interrupted")
                                            } else host.notifyUser("Saved to library")
                                        }
                                    }
                            }
                            .onFailure { host.notifyUser("Recording unavailable") }
                    } else
                        scope.launch {
                            busy = true
                            for (i in state.timer downTo 1) {
                                count = i
                                delay(1000)
                            }
                            count = 0
                            if (!host.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                                busy = false
                                return@launch
                            }
                            val file = media.newFile("jpg")
                            runCatching {
                                    camera.takePicture(
                                        ImageCapture.OutputFileOptions.Builder(file).build(),
                                        host.mainExecutor,
                                        object : ImageCapture.OnImageSavedCallback {
                                            override fun onImageSaved(
                                                output: ImageCapture.OutputFileResults
                                            ) {
                                                busy = false
                                                if (scope.isActive && state.page.value == page)
                                                    state.open(file)
                                            }

                                            override fun onError(exception: ImageCaptureException) {
                                                busy = false
                                                file.delete()
                                                host.notifyUser("Capture failed")
                                            }
                                        },
                                    )
                                }
                                .onFailure {
                                    busy = false
                                    host.notifyUser("Camera unavailable")
                                }
                        }
                },
                enabled = !busy && info != null,
                modifier =
                    Modifier.semantics {
                            contentDescription =
                                if (mode == "Video") "Record or stop video" else "Take photo"
                        }
                        .size(72.dp)
                        .border(2.dp, Color.White, CircleShape)
                        .padding(5.dp),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = if (mode == "Video") Color.Red else Color.White
                    ),
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(
                    if (recording != null) "Stop" else if (mode == "Video") "REC" else "",
                    color = Color.Black,
                )
            }
            Tool(
                "Flip",
                enabled =
                    !locked &&
                        info != null &&
                        runCatching {
                                camera.hasCamera(
                                    if (front) CameraSelector.DEFAULT_BACK_CAMERA
                                    else CameraSelector.DEFAULT_FRONT_CAMERA
                                )
                            }
                            .getOrDefault(false),
            ) {
                state.front = !front
            }
        }
    }

    if (landscape)
        Row(Modifier.fillMaxSize()) {
            viewfinder(Modifier.weight(1f).fillMaxHeight())
            Column(
                Modifier.width(272.dp).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                tools()
                bottom()
            }
        }
    else
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            tools()
            viewfinder(Modifier.weight(1f).fillMaxWidth())
            bottom()
        }
}
