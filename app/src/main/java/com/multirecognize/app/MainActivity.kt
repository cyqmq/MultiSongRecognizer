package com.multirecognize.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.multirecognize.app.ui.MultiSongTheme
import com.multirecognize.app.ui.RecognizerApp

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MultiSongTheme {
                RecognizerApp()
            }
        }
    }
}
