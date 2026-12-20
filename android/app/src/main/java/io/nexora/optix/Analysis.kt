package io.nexora.optix

import android.os.SystemClock
import androidx.camera.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.*
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import kotlin.math.abs

abstract class Throttled : ImageAnalysis.Analyzer {
    private var last = 0L

    final override fun analyze(image: ImageProxy) {
        val now = SystemClock.elapsedRealtime()
        if (now - last < 180) {
            image.close()
            return
        }
        last = now
        try {
            process(image)
        } catch (_: Exception) {
            image.close()
            failed()
        }
    }

    abstract fun process(image: ImageProxy)

    abstract fun failed()
}

class FrameAnalyzer(val mirror: Boolean, val publish: (Scene) -> Unit) : Throttled() {
    private val faces = runCatching { Faces(mirror) }.getOrNull()
    private val portrait = Portrait()

    fun close() {
        faces?.close()
    }

    private val engine: SceneAnalysisEngine = Framing()

    override fun failed() = publish(Scene(null, emptyList(), "Analysis unavailable"))

    override fun process(image: ImageProxy) {
        val p = image.planes[0]
        val rect = image.cropRect
        val b = p.buffer
        val data =
            IntArray(4096) {
                val x = if (mirror) 63 - it % 64 else it % 64
                val y = it / 64
                val (u, v) =
                    when (image.imageInfo.rotationDegrees) {
                        90 -> y to 63 - x
                        180 -> 63 - x to 63 - y
                        270 -> 63 - y to x
                        else -> x to y
                    }
                b.get(
                        (rect.top + v * rect.height() / 64) * p.rowStride +
                            (rect.left + u * rect.width() / 64) * p.pixelStride
                    )
                    .toInt() and 255
            }
        val fallback = engine.evaluate(data)
        fun complete(result: List<Subject>?) {
            image.close()
            val now = SystemClock.elapsedRealtime()
            val visible = result.orEmpty().filter { it.fresh(now) }
            val target = portrait.suggest(visible, now)
            val status =
                when {
                    result == null -> "Face model unavailable"
                    visible.isEmpty() -> "No faces · Detail analysis"
                    else -> "Faces: ${visible.size}"
                }
            publish(Scene(target ?: fallback, visible, status))
        }
        if (faces == null) complete(null) else faces.detect(image, ::complete)
    }
}

@Composable
fun Guidance(g: Guide?, vision: Boolean, status: String) {
    if (g != null && !vision)
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                cyan,
                Offset(g.x * size.width, g.y * size.height),
                size * g.size,
                style = Stroke(3f),
            )
        }
    Text(
        when {
            vision -> "$status · Object classes unavailable"
            g == null -> "$status · No detail cluster"
            else -> "$status · ${g.advice} · Placement / scale / clearance ${g.score}/100"
        },
        Modifier.background(Color.Black.copy(.65f)).padding(8.dp),
    )
}

data class Body(val wrists: List<Float>?, val status: String)

interface PoseEngine : AutoCloseable {
    fun infer(input: InputImage, done: (Body) -> Unit)
}

class LocalPose : PoseEngine {
    private val model =
        PoseDetection.getClient(
            PoseDetectorOptions.Builder().setDetectorMode(PoseDetectorOptions.STREAM_MODE).build()
        )

    override fun close() = model.close()

    override fun infer(input: InputImage, done: (Body) -> Unit) {
        model.process(input).addOnCompleteListener { task ->
            if (!task.isSuccessful) {
                done(Body(null, "Model unavailable"))
                return@addOnCompleteListener
            }
            val joints =
                listOf(11, 12, 15, 16, 23, 24).mapNotNull {
                    task.result
                        .getPoseLandmark(it)
                        ?.takeIf { j -> j.inFrameLikelihood > .75f }
                        ?.position
                        ?.y
                }
            if (joints.size != 6) {
                done(Body(null, "Show shoulders, wrists and hips"))
                return@addOnCompleteListener
            }
            val shoulder = (joints[0] + joints[1]) / 2
            val trunk = (joints[4] + joints[5]) / 2 - shoulder
            if (trunk < 15) {
                done(Body(null, "Face camera upright"))
                return@addOnCompleteListener
            }
            done(
                Body(
                    listOf(joints[3], joints[2]).map { .25f + (it - shoulder) * .3f / trunk },
                    "Tracking",
                )
            )
        }
    }
}

class PoseAnalyzer(val publish: (Body) -> Unit) : Throttled() {
    private val model = runCatching { LocalPose() }.getOrNull()

    fun close() {
        model?.close()
    }

    override fun failed() = publish(Body(null, "Pose model unavailable"))

    @androidx.camera.core.ExperimentalGetImage
    override fun process(image: ImageProxy) {
        val input =
            InputImage.fromMediaImage(requireNotNull(image.image), image.imageInfo.rotationDegrees)
        requireNotNull(model).infer(input) {
            image.close()
            publish(it)
        }
    }
}

@Composable
fun PoseOverlay(body: Body?) {
    var id by remember { mutableIntStateOf(0) }
    var alpha by remember { mutableFloatStateOf(.7f) }
    val g = PoseGuide(id)
    val correction =
        body?.wrists?.let { hands ->
            val delta = listOf(hands[0] - g.hand(g.left), hands[1] - g.hand(g.right))
            val i = if (abs(delta[0]) > abs(delta[1])) 0 else 1
            if (abs(delta[i]) < .085f) "Wrist heights aligned"
            else
                (if (delta[i] > 0) "Raise " else "Lower ") +
                    (if (i == 0) "your right hand" else "your left hand")
        } ?: body?.status ?: "Initializing pose detection"
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val h = minOf(size.height * .78f, size.width * 1.35f)
            val ink = cyan.copy(alpha)
            fun p(x: Float, y: Float) = Offset(center.x + x * h, center.y + (y - .48f) * h)
            fun line(a: Offset, b: Offset) = drawLine(ink, a, b, 6f)
            drawCircle(ink, h * .069f, p(0f, .13f), style = Stroke(5f))
            line(p(0f, .20f), p(0f, .55f))
            for (sign in listOf(-1f, 1f)) {
                val hand = g.hand(if (sign < 0) g.left else g.right)
                val elbow = p(.20f * sign, (hand + .31f) / 2)
                line(p(0f, .25f), p(.115f * sign, .25f))
                line(p(.115f * sign, .25f), elbow)
                line(elbow, p(.15f * sign, hand))
                line(p(0f, .55f), p(g.feet * sign * .80f, .97f))
            }
        }
        Column(Modifier.background(Color.Black.copy(.6f)).padding(6.dp)) {
            Text("${id+1} · ${g.name} · Full length, eye level, ~3 m")
            Text("Right ${g.cue(g.left)} · Left ${g.cue(g.right)}")
            Text(correction, color = cyan)
        }
        Row(Modifier.align(Alignment.BottomCenter).background(Color.Black.copy(.6f))) {
            TextButton({ id = (id + 215) % 216 }) { Text("Prev") }
            Slider(alpha, { alpha = it }, Modifier.weight(1f))
            TextButton({ id = (id + 1) % 216 }) { Text("Next") }
        }
    }
}
