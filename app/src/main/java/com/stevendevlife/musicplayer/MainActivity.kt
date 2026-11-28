package com.stevendevlife.musicplayer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.stevendevlife.musicplayer.ui.theme.app.MusicPlayerApp
import com.stevendevlife.musicplayer.ui.theme.MusicPlayerTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MusicPlayerTheme {
                MusicPlayerApp()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        (application as MusicApp).playerConnection.connect()
    }

    override fun onStop() {
        (application as MusicApp).playerConnection.disconnect()
        super.onStop()
    }
}