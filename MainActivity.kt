package com.novaisland

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.novaisland.ui.MainScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestPermissions(arrayOf(android.Manifest.permission.READ_PHONE_STATE), 1)
        com.novaisland.model.IslandController.load(this)
        setContent { MainScreen() }
    }
}
