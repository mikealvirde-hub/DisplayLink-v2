package com.mike.displaylinkbridge

import kotlin.concurrent.thread

object AutoClickerEngine {

    @Volatile
    private var isRunning = false

    private val detectTargets = listOf(
        "DETECT DEVICES",
        "Detect devices",
        "DETECTAR DISPOSITIVOS",
        "Search device",
        "Search"
    )

    private val singleAppDropdownTargets = listOf(
        "Una sola app",
        "Compartir una app",
        "A single app",
        "Single app"
    )

    private val fullScreenTargets = listOf(
        "Pantalla completa",
        "Entire screen",
        "Full screen",
        "Share entire screen",
        "Compartir toda la pantalla",
        "Compartir pantalla completa"
    )

    private val confirmTargets = listOf(
        "Iniciar ahora",
        "Start now",
        "Compartir pantalla",
        "Share screen",
        "Siguiente",
        "Next",
        "Aceptar",
        "Allow"
    )

    fun runBlindAutoConnectSequence(onLog: (String) -> Unit) {
        if (isRunning) {
            onLog("Auto-conexión ya en curso...")
            return
        }
        isRunning = true

        thread(start = true, name = "DLAutoConnect") {
            try {
                onLog("Iniciando detección rápida en DisplayLink Presenter...")
                // Espera corta para que la actividad entre en primer plano
                Thread.sleep(750)

                var detectTriggered = false

                // Bucle unificado: 1 solo uiautomator dump por ciclo (ahorra ~20 segundos)
                for (round in 1..10) {
                    val xml = dumpUiXml()

                    if (xml.isNotEmpty()) {
                        // A. ¿Ya apareció el selector desplegable "Una sola app"?
                        if (tapIfPresent(xml, singleAppDropdownTargets) != null) {
                            onLog("Desplegando selector de pantalla...")
                            Thread.sleep(350)
                            val menuXml = dumpUiXml()
                            if (menuXml.isNotEmpty()) {
                                tapIfPresent(menuXml, fullScreenTargets)
                                Thread.sleep(300)
                            }
                            continue
                        }

                        // B. ¿Ya está visible "Pantalla completa"?
                        if (tapIfPresent(xml, fullScreenTargets) != null) {
                            onLog("Modo 'Pantalla completa' seleccionado.")
                            Thread.sleep(300)
                            val confirmXml = dumpUiXml()
                            if (confirmXml.isNotEmpty()) {
                                tapIfPresent(confirmXml, confirmTargets)?.let { btn ->
                                    finishAndGoHome(btn, onLog)
                                    return@thread
                                }
                            }
                            continue
                        }

                        // C. ¿Ya está visible el botón de confirmar ("Iniciar ahora" / "Compartir pantalla")?
                        tapIfPresent(xml, confirmTargets)?.let { btn ->
                            finishAndGoHome(btn, onLog)
                            return@thread
                        }

                        // D. Si sigue en la pantalla principal de DisplayLink, pulsa DETECT DEVICES
                        if (!detectTriggered) {
                            val hit = tapIfPresent(xml, detectTargets)
                            if (hit != null) {
                                detectTriggered = true
                                onLog("Botón '$hit' pulsado al instante.")
                                Thread.sleep(800)
                                continue
                            }
                        }
                    }

                    // Respaldo rápido en ronda 2 si uiautomator tarda: toque directo en esquina superior derecha
                    // (posición fija de DETECT DEVICES en 1920x1080 / 1600x900 / 1280x720)
                    if (round == 2 && !detectTriggered) {
                        detectTriggered = true
                        onLog("Forzando toque rápido en DETECT DEVICES...")
                        ShizukuEngine.executeShell("input tap 1680 95 || input tap 1400 80")
                        Thread.sleep(800)
                        continue
                    }

                    Thread.sleep(450)
                }

                onLog("Secuencia finalizada.")
            } catch (e: Exception) {
                onLog("Error en auto-conexión: ${e.message}")
            } finally {
                isRunning = false
            }
        }
    }

    private fun finishAndGoHome(btnName: String, onLog: (String) -> Unit) {
        onLog("Transmisión iniciada ('$btnName') en 16:9.")
        Thread.sleep(900)
        ShizukuEngine.executeShell(
            "wm fixed-to-user-rotation enabled && settings put system accelerometer_rotation 0 && settings put system user_rotation 1 && input keyevent KEYCODE_HOME && input keyevent KEYCODE_WAKEUP"
        )
    }

    private fun dumpUiXml(): String {
        val cmd = "uiautomator dump /data/local/tmp/dl_ui.xml >/dev/null 2>&1 && cat /data/local/tmp/dl_ui.xml"
        val res = ShizukuEngine.executeShell(cmd)
        return if (res.first) res.second else ""
    }

    private fun tapIfPresent(xml: String, targets: List<String>): String? {
        val nodeRegex = Regex("""<node[^>]*>""")
        val boundsRegex = Regex("""bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"""")
        val textRegex = Regex("""text="([^"]*)"""")
        val descRegex = Regex("""content-desc="([^"]*)"""")

        for (match in nodeRegex.findAll(xml)) {
            val node = match.value
            val text = textRegex.find(node)?.groupValues?.get(1) ?: ""
            val desc = descRegex.find(node)?.groupValues?.get(1) ?: ""

            val matchedTarget = targets.firstOrNull { target ->
                text.equals(target, ignoreCase = true) ||
                    desc.equals(target, ignoreCase = true) ||
                    text.contains(target, ignoreCase = true)
            }

            if (matchedTarget != null) {
                val b = boundsRegex.find(node) ?: continue
                val x1 = b.groupValues[1].toIntOrNull() ?: continue
                val y1 = b.groupValues[2].toIntOrNull() ?: continue
                val x2 = b.groupValues[3].toIntOrNull() ?: continue
                val y2 = b.groupValues[4].toIntOrNull() ?: continue
                val cx = (x1 + x2) / 2
                val cy = (y1 + y2) / 2
                ShizukuEngine.executeShell("input tap $cx $cy")
                return matchedTarget
            }
        }
        return null
    }
}
