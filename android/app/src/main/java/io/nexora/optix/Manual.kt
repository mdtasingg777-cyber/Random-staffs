package io.nexora.optix

import android.hardware.camera2.CameraCharacteristics as C
import android.hardware.camera2.CaptureRequest as R
import androidx.camera.camera2.interop.*
import androidx.camera.core.CameraInfo
import androidx.camera.view.LifecycleCameraController
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

class Manual {
    var sensor by mutableStateOf(false)
    var focus by mutableStateOf(false)
    var distance by mutableFloatStateOf(0f)
    var iso by mutableIntStateOf(200)
    var nanos by mutableLongStateOf(8_000_000L)
    var balance by mutableIntStateOf(R.CONTROL_AWB_MODE_AUTO)
}

@androidx.annotation.OptIn(markerClass = [ExperimentalCamera2Interop::class])
@Composable
fun ManualControls(info: CameraInfo, m: Manual, disableFlash: () -> Unit) {
    val sensor = remember(info) { Camera2CameraInfo.from(info) }
    val caps = sensor.getCameraCharacteristic(C.REQUEST_AVAILABLE_CAPABILITIES).orEmptyList()
    val iso = sensor.getCameraCharacteristic(C.SENSOR_INFO_SENSITIVITY_RANGE)
    val shutter = sensor.getCameraCharacteristic(C.SENSOR_INFO_EXPOSURE_TIME_RANGE)
    val distance = sensor.getCameraCharacteristic(C.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
    val af = sensor.getCameraCharacteristic(C.CONTROL_AF_AVAILABLE_MODES).orEmptyList()
    val awb = sensor.getCameraCharacteristic(C.CONTROL_AWB_AVAILABLE_MODES).orEmptyList()
    val manual =
        C.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR in caps && iso != null && shutter != null
    if (manual) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Manual exposure")
            Switch(
                m.sensor,
                {
                    m.sensor = it
                    if (it) disableFlash()
                },
            )
        }
        if (m.sensor) {
            Text("ISO ${iso.clamp(m.iso)}")
            val high = minOf(iso.upper, 6400).coerceAtLeast(iso.lower)
            if (high > iso.lower)
                Slider(
                    iso.clamp(m.iso).toFloat(),
                    { m.iso = it.toInt() },
                    valueRange = iso.lower.toFloat()..high.toFloat(),
                )
            Text("Exposure %.2f ms".format(shutter.clamp(m.nanos) / 1e6))
            val slow = minOf(shutter.upper, 66_666_667L).coerceAtLeast(shutter.lower)
            if (slow > shutter.lower)
                Slider(
                    shutter.clamp(m.nanos).toFloat(),
                    { m.nanos = it.toLong() },
                    valueRange = shutter.lower.toFloat()..slow.toFloat(),
                )
        }
    } else Text("Manual ISO and shutter unavailable")
    if (distance > 0 && R.CONTROL_AF_MODE_OFF in af) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Manual focus")
            Switch(m.focus, { m.focus = it })
        }
        if (m.focus) {
            Text("%.2f diopters".format(m.distance))
            Slider(m.distance, { m.distance = it }, valueRange = 0f..distance)
        }
    } else Text("Manual focus unavailable")
    val options =
        mapOf(
                R.CONTROL_AWB_MODE_AUTO to "Auto",
                R.CONTROL_AWB_MODE_DAYLIGHT to "Daylight",
                R.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT to "Cloudy",
                R.CONTROL_AWB_MODE_INCANDESCENT to "Tungsten",
                R.CONTROL_AWB_MODE_FLUORESCENT to "Fluorescent",
            )
            .filterKeys { it in awb }
    if (options.size > 1) {
        Text("White balance")
        Strip {
            options.forEach { (k, name) ->
                TextButton({ m.balance = k }) {
                    Text(
                        name,
                        color =
                            if (m.balance == k) cyan else androidx.compose.ui.graphics.Color.White,
                    )
                }
            }
        }
    }
    Text(
        if (C.REQUEST_AVAILABLE_CAPABILITIES_RAW in caps)
            "RAW sensor detected · pipeline is JPEG only"
        else "RAW not available on this camera"
    )
}

private fun IntArray?.orEmptyList() = this?.toList() ?: emptyList()

@androidx.annotation.OptIn(markerClass = [ExperimentalCamera2Interop::class])
@Composable
fun ApplyManual(
    host: MainActivity,
    camera: LifecycleCameraController,
    info: CameraInfo,
    m: Manual,
) {
    val control = camera.cameraControl ?: return
    val c2 = remember(control) { Camera2CameraControl.from(control) }
    DisposableEffect(c2, m) {
        onDispose {
            c2.clearCaptureRequestOptions()
            camera.isTapToFocusEnabled = true
        }
    }
    LaunchedEffect(m, m.sensor, m.iso, m.nanos, m.focus, m.distance, m.balance) {
        delay(75)
        val config = CaptureRequestOptions.Builder()
        camera.isTapToFocusEnabled = !m.focus
        if (m.sensor) {
            val sensor = Camera2CameraInfo.from(info)
            val iso =
                sensor.getCameraCharacteristic(C.SENSOR_INFO_SENSITIVITY_RANGE)
                    ?: return@LaunchedEffect
            val time =
                sensor.getCameraCharacteristic(C.SENSOR_INFO_EXPOSURE_TIME_RANGE)
                    ?: return@LaunchedEffect
            config.setCaptureRequestOption(R.CONTROL_AE_MODE, R.CONTROL_AE_MODE_OFF)
            config.setCaptureRequestOption(R.SENSOR_SENSITIVITY, iso.clamp(m.iso))
            config.setCaptureRequestOption(R.SENSOR_EXPOSURE_TIME, time.clamp(m.nanos))
        }
        if (m.focus) {
            config.setCaptureRequestOption(R.CONTROL_AF_MODE, R.CONTROL_AF_MODE_OFF)
            config.setCaptureRequestOption(R.LENS_FOCUS_DISTANCE, m.distance)
        }
        if (m.balance != R.CONTROL_AWB_MODE_AUTO)
            config.setCaptureRequestOption(R.CONTROL_AWB_MODE, m.balance)
        val result = c2.setCaptureRequestOptions(config.build())
        result.addListener(
            {
                runCatching { result.get() }
                    .onFailure {
                        if (
                            it.cause
                                !is androidx.camera.core.CameraControl.OperationCanceledException
                        )
                            host.notifyUser("Manual request rejected")
                    }
            },
            host.mainExecutor,
        )
    }
}
