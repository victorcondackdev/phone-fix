package com.vctech.phonefix

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import android.graphics.Color
import kotlinx.coroutines.flow.MutableSharedFlow

/** Repassa os botões físicos de volume para o teste de botões. */
object KeyBus {
    @Volatile var capture = false
    val events = MutableSharedFlow<Int>(extraBufferCapacity = 16)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // App sempre claro: ícones escuros nas barras do sistema, mesmo com o celular no modo escuro.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        Results.init(this)
        setContent {
            PhoneFixTheme {
                PhoneFixApp()
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (KeyBus.capture &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
        ) {
            KeyBus.events.tryEmit(keyCode)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
