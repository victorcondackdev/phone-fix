package com.vctech.phonefix

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.vector.ImageVector

enum class Status { PENDING, PASS, FAIL }

enum class TestId(val title: String, val subtitle: String, val icon: ImageVector) {
    BATTERY("Bateria", "Saúde, temperatura, carga e ciclos", Icons.Rounded.BatteryChargingFull),
    SCREEN("Tela", "Cores, pixels mortos e manchas", Icons.Rounded.Palette),
    TOUCH("Touch", "Cobertura total e multitoque", Icons.Rounded.TouchApp),
    SPEAKER("Alto-falante", "Conte os bipes", Icons.Rounded.Speaker),
    EARPIECE("Auricular", "Alto-falante de ligação", Icons.Rounded.Hearing),
    MIC("Microfone", "Grave e ouça de volta", Icons.Rounded.Mic),
    VIBRATION("Vibração", "Conte as vibrações", Icons.Rounded.Vibration),
    BUTTONS("Botões", "Volume + e volume −", Icons.Rounded.RadioButtonChecked),
    CAMERA("Câmera e lanterna", "Foto de teste e flash", Icons.Rounded.PhotoCamera),
    SENSORS("Sensores", "Movimento, bússola, proximidade, luz", Icons.Rounded.Sensors),
}

/** Ferramentas de manutenção: não entram na contagem de aprovados, mas vão para o relatório. */
enum class ToolId(val title: String, val subtitle: String, val icon: ImageVector) {
    STORAGE("Armazenamento", "Espaço, apps pesados, arquivos grandes e velocidade da memória", Icons.Rounded.SdStorage),
    SECURITY("Segurança", "Apps suspeitos, permissões perigosas e ajustes de proteção", Icons.Rounded.Shield),
    NETWORK("Rede e internet", "Sinal, latência e velocidade de download e upload", Icons.Rounded.Wifi),
}

/** Resultados dos testes, salvos no aparelho entre aberturas do app. */
object Results {
    val map = mutableStateMapOf<TestId, Status>()
    val batterySummary = mutableStateOf<String?>(null)
    /** Resumo de cada ferramenta para o relatório. */
    val notes = mutableStateMapOf<ToolId, String>()
    private var prefs: SharedPreferences? = null

    fun init(ctx: Context) {
        val p = ctx.getSharedPreferences("results", Context.MODE_PRIVATE)
        prefs = p
        TestId.entries.forEach { id ->
            map[id] = runCatching { Status.valueOf(p.getString(id.name, null) ?: "PENDING") }
                .getOrDefault(Status.PENDING)
        }
        batterySummary.value = p.getString("battery_summary", null)
        ToolId.entries.forEach { t -> p.getString("note_${t.name}", null)?.let { notes[t] = it } }
    }

    fun setNote(t: ToolId, text: String) {
        notes[t] = text
        prefs?.edit()?.putString("note_${t.name}", text)?.apply()
    }

    fun get(id: TestId) = map[id] ?: Status.PENDING

    fun set(id: TestId, s: Status) {
        map[id] = s
        prefs?.edit()?.putString(id.name, s.name)?.apply()
    }

    fun setBatterySummary(text: String) {
        batterySummary.value = text
        prefs?.edit()?.putString("battery_summary", text)?.apply()
    }

    fun reset() {
        TestId.entries.forEach { set(it, Status.PENDING) }
        batterySummary.value = null
        notes.clear()
        prefs?.edit()?.apply {
            remove("battery_summary")
            ToolId.entries.forEach { remove("note_${it.name}") }
        }?.apply()
    }

    val passed get() = map.values.count { it == Status.PASS }
    val failed get() = map.values.count { it == Status.FAIL }
}
