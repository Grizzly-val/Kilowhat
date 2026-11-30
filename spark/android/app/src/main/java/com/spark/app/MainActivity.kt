package com.spark.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.spark.app.ui.SparkApp
import com.spark.app.ui.SparkViewModel
import com.spark.app.ui.theme.SparkTheme

class MainActivity : ComponentActivity() {

    /**
     * Scoped to MainActivity so switching bottom navigation tabs or rotating the screen
     * never interrupts the 1 Hz simulator stream.
     */
    private val viewModel: SparkViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SparkTheme {
                SparkApp(viewModel = viewModel)
            }
        }
    }
}
