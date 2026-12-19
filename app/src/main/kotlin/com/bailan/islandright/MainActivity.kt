package com.bailan.islandright

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.bailan.islandright.ui.IslandRightScreen
import com.bailan.islandright.ui.IslandRightTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            IslandRightTheme {
                IslandRightScreen()
            }
        }
    }
}
