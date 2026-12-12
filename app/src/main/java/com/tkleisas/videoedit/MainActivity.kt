package com.tkleisas.videoedit

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.remember
import com.tkleisas.videoedit.ui.EditorScreen
import com.tkleisas.videoedit.ui.EditorState
import com.tkleisas.videoedit.ui.VideoEditTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VideoEditTheme {
                val state = remember { EditorState() }
                EditorScreen(state)
            }
        }
    }
}
