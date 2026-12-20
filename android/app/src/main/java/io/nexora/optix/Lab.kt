package io.nexora.optix

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.*

@Composable
fun Picture(repo: MediaRepository, file: File, e: Edit, modifier: Modifier, max: Int) {
    val image by
        produceState<Result<ImageBitmap>?>(null, file) {
            value =
                withContext(Dispatchers.IO) {
                    runCatching { repo.decode(file, max).asImageBitmap() }
                }
        }
    val bitmap = image?.getOrNull()
    if (bitmap == null) Text(if (image == null) "Loading…" else "Image unavailable")
    else
        Box(modifier, contentAlignment = androidx.compose.ui.Alignment.Center) {
            val aspect = bitmap.width.toFloat() / bitmap.height
            BoxWithConstraints(Modifier.aspectRatio(aspect)) {
                val pad = minOf(maxHeight, maxWidth) * e.border
                Image(
                    bitmap,
                    "Photo",
                    Modifier.fillMaxSize()
                        .background(if (e.black) Color.Black else Color.White)
                        .padding(pad),
                    colorFilter = ColorFilter.colorMatrix(ColorMatrix(e.matrix().array)),
                )
            }
        }
}

@Composable
fun ExportRow(repo: MediaRepository, file: File, e: Edit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var format by remember { mutableIntStateOf(0) }
    val video = file.extension == "mp4"
    fun export(share: Boolean) {
        scope.launch {
            busy = true
            val result =
                withContext(Dispatchers.IO) {
                    runCatching { repo.export(file, e, format == 2, if (format == 1) 85 else 100) }
                }
            busy = false
            result
                .onSuccess { uri ->
                    repo.host.notifyUser("Exported to gallery")
                    if (share)
                        repo.host.startActivity(
                            Intent.createChooser(
                                Intent(Intent.ACTION_SEND).apply {
                                    type = if (video) "video/mp4" else "image/*"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                },
                                "Share",
                            )
                        )
                }
                .onFailure { repo.host.notifyUser("Export failed · Check memory and storage") }
        }
    }
    Strip {
        if (!video)
            TextButton({ format = (format + 1) % 3 }) {
                Text(listOf("JPEG 100", "JPEG 85", "PNG")[format])
            }
        TextButton({ export(false) }, enabled = !busy) { Text(if (busy) "Working…" else "Export") }
        TextButton({ export(true) }, enabled = !busy) { Text("Share") }
    }
}

@Composable
fun Library(repo: MediaRepository, state: Studio) {
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var tab by remember { mutableStateOf("All") }
    var search by remember { mutableStateOf("") }
    val files by
        produceState<List<File>>(emptyList(), refresh) {
            value = withContext(Dispatchers.IO) { repo.list() }
        }
    val pick =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null)
                scope.launch {
                    withContext(Dispatchers.IO) { runCatching { repo.import(uri) } }
                        .onSuccess { state.open(it) }
                        .onFailure { repo.host.notifyUser("Import failed") }
                }
        }
    Column {
        Strip {
            Button({ pick.launch("image/*") }) { Text("Import") }
            listOf("All", "Favorites", "Trash").forEach { label ->
                TextButton({ tab = label }) {
                    Text(label, color = if (tab == label) cyan else Color.White)
                }
            }
        }
        TextField(search, { search = it }, label = { Text("Search filename") })
        val matches =
            files.filter {
                refresh >= 0 &&
                    repo.flag(it, "trash") == (tab == "Trash") &&
                    (tab != "Favorites" || repo.flag(it, "star")) &&
                    it.name.contains(search, true)
            }
        if (matches.isEmpty()) Text("No matching media", Modifier.padding(16.dp))
        LazyColumn {
            items(matches, key = { it.name }) { file ->
                Column(Modifier.padding(8.dp)) {
                    Text(file.name)
                    if (file.extension != "mp4")
                        Picture(
                            repo,
                            file,
                            repo.recipe(file),
                            Modifier.fillMaxWidth().height(180.dp).clickable(
                                enabled = tab != "Trash"
                            ) {
                                state.open(file)
                            },
                            480,
                        )
                    else if (tab != "Trash") ExportRow(repo, file, Edit())
                    Strip {
                        TextButton({
                            repo.toggle(file, "star")
                            refresh++
                        }) {
                            Text(if (repo.flag(file, "star")) "Unfavorite" else "Favorite")
                        }
                        TextButton({
                            repo.toggle(file, "trash")
                            if (file == state.selected) state.selected = null
                            refresh++
                        }) {
                            Text(if (tab == "Trash") "Restore" else "Trash")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Lab(repo: MediaRepository, state: Studio, file: File) {
    var history by remember(file) { mutableStateOf(listOf(repo.recipe(file))) }
    var index by remember(file) { mutableIntStateOf(0) }
    var compare by remember { mutableStateOf(false) }
    var field by remember { mutableIntStateOf(0) }
    val e = history[index]
    fun change(next: Edit) {
        history = (history.take(index + 1) + next).takeLast(150)
        index = history.lastIndex
        compare = false
    }
    Column {
        Picture(repo, file, if (compare) Edit() else e, Modifier.fillMaxWidth().weight(1f), 1440)
        Column(
            Modifier.heightIn(
                    max =
                        if (
                            androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp <
                                510
                        )
                            132.dp
                        else 270.dp
                )
                .verticalScroll(rememberScrollState())
        ) {
            Strip {
                looks.forEachIndexed { i, label ->
                    TextButton({ change(e.copy(look = i)) }) {
                        Text(label, color = if (i == e.look) cyan else Color.White)
                    }
                }
            }
            Strip {
                listOf("Exposure", "Contrast", "Saturation", "Warmth", "Border").forEachIndexed {
                    i,
                    label ->
                    TextButton({ field = i }) {
                        Text(label, color = if (field == i) cyan else Color.White)
                    }
                }
                TextButton({ change(e.copy(black = !e.black)) }) {
                    Text(if (e.black) "Black" else "White")
                }
            }
            Slider(
                listOf(e.light, e.contrast, e.saturation, e.warmth, e.border)[field],
                { v ->
                    change(
                        when (field) {
                            0 -> e.copy(light = v)
                            1 -> e.copy(contrast = v)
                            2 -> e.copy(saturation = v)
                            3 -> e.copy(warmth = v)
                            else -> e.copy(border = v)
                        }
                    )
                },
                valueRange = if (field == 4) 0f..0.14f else -1f..1f,
            )
            Strip {
                TextButton({ index-- }, enabled = index > 0) { Text("Undo") }
                TextButton({ index++ }, enabled = index < history.lastIndex) { Text("Redo") }
                TextButton({ compare = !compare }) { Text(if (compare) "After" else "Before") }
                TextButton({ change(Edit()) }) { Text("Reset") }
                Button({
                    repo.save(file, e)
                    state.page.value = 4
                }) {
                    Text("Save")
                }
            }
            ExportRow(repo, file, e)
        }
    }
}
