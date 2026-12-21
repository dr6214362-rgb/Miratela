package com.dieguito.miratela

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Contexto de aplicación para los actuals de plataforma
        // (rutas de archivos y DataStore), igual que en la app original.
        ContextoApp.appContext = applicationContext
        setContent {
            App()
        }
    }
}
