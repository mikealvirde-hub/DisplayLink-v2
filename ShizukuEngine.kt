package com.mike.displaylinkbridge

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader

data class ResolutionProfile(
    val id: String,
    val title: String,
    val size: String,
    val density: Int,
    val description: String
)

object ShizukuEngine {

    const val DISPLAYLINK_VENDOR_ID = 6121

    val profiles = listOf(
        ResolutionProfile(
            id = "1080",
            title = "1080p Nitidez Máxima",
            size = "1080x1920",
            density = 240,
            description = "Llena el monitor de 24\" sin franjas negras. Ideal para lectura y documentos."
        ),
        ResolutionProfile(
            id = "900",
            title = "900p Equilibrado USB 2.0",
            size = "900x1600",
            density = 200,
            description = "Relación 16:9 exacta con ~30% menos tráfico sobre el bus USB 2.0."
        ),
        ResolutionProfile(
            id = "720",
            title = "720p Fluidez Total",
            size = "720x1280",
            density = 160,
            description = "Cero latencia en video o multitarea intensa con dock + teclado + mouse."
        )
    )

    fun isShizukuReady(): Boolean {
        return try {
            Shizuku.pingBinder() &&
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (e: Exception) {
            false
        }
    }

    fun isDisplayLinkHubConnected(context: Context): Boolean {
        return try {
            val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
            usbManager.deviceList.values.any { it.vendorId == DISPLAYLINK_VENDOR_ID }
        } catch (_: Exception) {
            false
        }
    }

    fun executeShell(command: String): Pair<Boolean, String> {
        if (!isShizukuReady()) {
            return Pair(false, "ERROR: Shizuku no está activo o falta permiso.")
        }
        return try {
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            )
            method.isAccessible = true
            val process = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process

            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val errReader = BufferedReader(InputStreamReader(process.errorStream))
            val output = StringBuilder()
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                output.append(line).append("\n")
            }
            while (errReader.readLine().also { line = it } != null) {
                output.append(line).append("\n")
            }
            val exitCode = process.waitFor()
            Pair(exitCode == 0, output.toString().trim().ifEmpty { "OK" })
        } catch (e: Exception) {
            Pair(false, "Excepción: ${e.message}")
        }
    }

    fun enforceZeroAnimations(): String {
        val cmd = "settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put global animator_duration_scale 0"
        val res = executeShell(cmd)
        return if (res.first) "Animaciones fijadas permanentemente en 0.0x" else res.second
    }

    fun activateMonitorMode(
        context: Context,
        profile: ResolutionProfile,
        lockHorizontal: Boolean,
        keepUsbAwake: Boolean,
        hideVirtualKeyboard: Boolean,
        launchDisplayLink: Boolean,
        autoClickFullScreen: Boolean = true,
        onLog: (String) -> Unit
    ) {
        // Ejecuta TODA la configuración del sistema en un único proceso shell atómico (ultra rápido)
        val cmds = mutableListOf(
            "settings put global window_animation_scale 0",
            "settings put global transition_animation_scale 0",
            "settings put global animator_duration_scale 0",
            "appops set com.displaylink.presenter PROJECT_MEDIA allow"
        )
        if (lockHorizontal) {
            cmds.add("wm fixed-to-user-rotation enabled")
            cmds.add("settings put system accelerometer_rotation 0")
            cmds.add("settings put system user_rotation 1")
        }
        if (keepUsbAwake) {
            cmds.add("svc power stayon usb")
        }
        if (hideVirtualKeyboard) {
            cmds.add("settings put secure show_ime_with_hard_keyboard 0")
        }
        cmds.add("wm size ${profile.size}")
        cmds.add("wm density ${profile.density}")

        if (launchDisplayLink) {
            cmds.add("am start -n com.displaylink.presenter/com.displaylink.presenter.MainActivity >/dev/null 2>&1 || monkey -p com.displaylink.presenter -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1")
        }

        val batchRes = executeShell(cmds.joinToString("; "))
        onLog(
            if (batchRes.first) "Perfil ${profile.title} (${profile.size}) aplicado y DisplayLink abierto al instante."
            else "Configuración aplicada con aviso: ${batchRes.second}"
        )

        if (launchDisplayLink) {
            if (!batchRes.first) {
                try {
                    val launchIntent: Intent? =
                        context.packageManager.getLaunchIntentForPackage("com.displaylink.presenter")
                    if (launchIntent != null) {
                        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(launchIntent)
                    }
                } catch (e: Exception) {
                    onLog("Error al abrir DisplayLink: ${e.message}")
                }
            }
            if (autoClickFullScreen) {
                AutoClickerEngine.runBlindAutoConnectSequence(onLog)
            }
        }
    }

    fun rescueCursor(currentDensity: Int, onLog: (String) -> Unit) {
        val tempDensity = currentDensity + 1
        val cmd = "input keyevent KEYCODE_WAKEUP; wm density $tempDensity; wm density $currentDensity"
        val r = executeShell(cmd)
        onLog(
            if (r.first) "InputManager refrescado ($currentDensity DPI): puntero USB reactivado."
            else r.second
        )
    }

    fun restoreTabletDefaults(onLog: (String) -> Unit) {
        val cmd = "wm fixed-to-user-rotation default; wm size reset; wm density reset; settings put system accelerometer_rotation 1; settings put secure show_ime_with_hard_keyboard 1; settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put global animator_duration_scale 0"
        val r = executeShell(cmd)
        onLog(
            if (r.first) "Tablet restaurada a 16:10 nativo. Animaciones intactas en 0.0x."
            else r.second
        )
    }
}
