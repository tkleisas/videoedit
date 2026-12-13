package com.tkleisas.videoedit

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.tkleisas.videoedit.data.DemoProject
import com.tkleisas.videoedit.domain.ProjectStore
import com.tkleisas.videoedit.settings.SettingsStore
import com.tkleisas.videoedit.ui.EditorScreen
import com.tkleisas.videoedit.ui.EditorState
import com.tkleisas.videoedit.ui.VideoEditTheme
import java.io.File

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VideoEditTheme {
                val store = remember {
                    ProjectStore(File(filesDir, "projects"))
                }
                val initialProject = remember {
                    store.loadMostRecent() ?: DemoProject.create()
                }
                val state = remember { EditorState(initialProject) }
                val settingsStore = remember { SettingsStore(this@MainActivity) }
                var settings by remember { mutableStateOf(settingsStore.load()) }
                EditorScreen(
                    state = state,
                    projectStore = store,
                    settings = settings,
                    onSettingsChange = { updated ->
                        settings = updated
                        settingsStore.save(updated)
                    },
                )
            }
        }
    }
}
