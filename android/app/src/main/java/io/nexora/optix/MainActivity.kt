package io.nexora.optix

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.*
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow

val cyan = Color(0xff19d3f3)
val pages = listOf("Camera", "Auto Frame", "Pose Coach", "Film Lab", "Library")

class Studio : ViewModel() {
    val page = MutableStateFlow(0)
    var selected by mutableStateOf<File?>(null)
    var grid by mutableStateOf(true)
    var front by mutableStateOf(false)
    var timer by mutableIntStateOf(0)

    fun open(file: File) {
        selected = file
        page.value = 3
    }
}

class MainActivity : ComponentActivity() {
    fun notifyUser(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private fun allowed() =
        checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val media = MediaRepository(this)
        setContent {
            val state: Studio = viewModel()
            val page by state.page.collectAsState()
            var permission by remember { mutableStateOf(allowed()) }
            val request =
                rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                    permission = it
                }
            LaunchedEffect(Unit) {
                if (!permission && savedInstanceState == null)
                    request.launch(Manifest.permission.CAMERA)
            }
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { permission = allowed() }
            BackHandler(page != 0) { state.page.value = if (page == 3) 4 else 0 }
            MaterialTheme(
                colorScheme =
                    darkColorScheme(
                        primary = cyan,
                        background = Color(0xff050608),
                        surface = Color(0xff101318),
                    )
            ) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
                        if (
                            androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp >
                                510
                        )
                            Row(
                                Modifier.fillMaxWidth().padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    "NEXORA  OPTIX",
                                    color = cyan,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(pages[page])
                            }
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            when {
                                page == 4 || (page == 3 && state.selected == null) ->
                                    Library(media, state)
                                page == 3 -> Lab(media, state, state.selected!!)
                                permission -> Capture(this@MainActivity, media, state, page)
                                else ->
                                    Column(Modifier.align(androidx.compose.ui.Alignment.Center)) {
                                        Text("Camera access is off")
                                        Button({ request.launch(Manifest.permission.CAMERA) }) {
                                            Text("Enable camera")
                                        }
                                        TextButton({
                                            startActivity(
                                                Intent(
                                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                    Uri.parse("package:$packageName"),
                                                )
                                            )
                                        }) {
                                            Text("App permissions")
                                        }
                                        TextButton({ state.page.value = 4 }) {
                                            Text("Import a photograph")
                                        }
                                    }
                            }
                        }
                        Row(Modifier.fillMaxWidth()) {
                            pages.forEachIndexed { i, name ->
                                TextButton(
                                    { state.page.value = i },
                                    Modifier.weight(1f),
                                    contentPadding = PaddingValues(2.dp),
                                ) {
                                    Column(
                                        horizontalAlignment =
                                            androidx.compose.ui.Alignment.CenterHorizontally
                                    ) {
                                        Glyph(name, if (i == page) cyan else Color.LightGray)
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            name,
                                            color = if (i == page) cyan else Color.LightGray,
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
