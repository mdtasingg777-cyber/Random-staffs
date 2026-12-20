package io.nexora.optix

import android.os.SystemClock
import androidx.camera.core.ImageProxy
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.*
import kotlinx.coroutines.delay

data class Scene(
    val guide: Guide?,
    val faces: List<Subject>,
    val status: String,
    val timestamp: Long = SystemClock.elapsedRealtime(),
)

interface DetectionEngine : AutoCloseable {
    fun detect(frame: ImageProxy, done: (List<Subject>?) -> Unit)
}

class Faces(private val mirror: Boolean) : DetectionEngine {
    private val detector =
        FaceDetection.getClient(FaceDetectorOptions.Builder().enableTracking().build())

    override fun close() = detector.close()

    @androidx.annotation.OptIn(markerClass = [androidx.camera.core.ExperimentalGetImage::class])
    override fun detect(frame: ImageProxy, done: (List<Subject>?) -> Unit) {
        val r = frame.cropRect
        val rotation = frame.imageInfo.rotationDegrees
        val input = InputImage.fromMediaImage(requireNotNull(frame.image), rotation)
        val stamp = SystemClock.elapsedRealtime()
        val crop =
            when (rotation) {
                90 ->
                    android.graphics.Rect(
                        frame.height - r.bottom,
                        r.left,
                        frame.height - r.top,
                        r.right,
                    )
                180 ->
                    android.graphics.Rect(
                        frame.width - r.right,
                        frame.height - r.bottom,
                        frame.width - r.left,
                        frame.height - r.top,
                    )
                270 ->
                    android.graphics.Rect(
                        r.top,
                        frame.width - r.right,
                        r.bottom,
                        frame.width - r.left,
                    )
                else -> r
            }
        fun x(v: Int) = ((v - crop.left).toFloat() / crop.width()).coerceIn(0f, 1f)
        fun y(v: Int) = ((v - crop.top).toFloat() / crop.height()).coerceIn(0f, 1f)
        detector.process(input).addOnCompleteListener { task ->
            done(
                if (!task.isSuccessful) null
                else
                    task.result.mapNotNull { f ->
                        val b = f.boundingBox
                        val l = x(b.left)
                        val t = y(b.top)
                        val right = x(b.right)
                        val bottom = y(b.bottom)
                        if (right <= l || bottom <= t) null
                        else
                            Subject(
                                f.trackingId,
                                if (mirror) 1 - right else l,
                                t,
                                if (mirror) 1 - l else right,
                                bottom,
                                stamp,
                            )
                    }
            )
        }
    }
}

@Composable
fun LiveGuidance(scene: Scene?, vision: Boolean) {
    var stale by remember(scene) { mutableStateOf(false) }
    LaunchedEffect(scene) {
        delay(950)
        stale = true
    }
    if (scene == null || stale) {
        Text(if (stale) "Analysis paused" else "Starting local analysis")
        return
    }
    if (vision)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            scene.faces.forEach { face ->
                if (face.fresh(SystemClock.elapsedRealtime()))
                    Box(
                        Modifier.offset(maxWidth * face.left, maxHeight * face.top)
                            .size(
                                maxWidth * (face.right - face.left),
                                maxHeight * (face.bottom - face.top),
                            )
                            .border(2.dp, cyan)
                    ) {
                        Text("Face ${face.id?:""}", color = cyan)
                    }
            }
        }
    Guidance(scene.guide, vision, scene.status)
}
