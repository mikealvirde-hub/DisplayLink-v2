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
            onLog("Auto-conexión ya en ejecución, esperando...")
            return
        }
        isRunning = true

        thread(start = true, name = "DLAutoConnect") {
            try {
                // Pre-autoriza PROJECT_MEDIA en DisplayLink para acelerar el permiso
                ShizukuEngine.executeShell("appops set com.displaylink.presenter PROJECT_MEDIA allow")
                onLog("Esperando a que DisplayLink Presenter termine de cargar (en frío)...")

                // Espera inicial más amplia para arranque desde segundo plano en Android 16
                Thread.sleep(3000)

                // Paso 1: Forzar clic en DETECT DEVICES (hasta 8 intentos)
                var detectClicked = false
                for (attempt in 1..8) {
                    val xml = dumpUiXml()
                    if (xml.isNotEmpty()) {
                        // Si el cuadro de transmisión ya apareció solo, saltamos al Paso 2
                        if (containsAny(xml, singleAppDropdownTargets) ||
                            containsAny(xml, fullScreenTargets) ||
                            containsAny(xml, confirmTargets)
                        ) {
                            onLog("Diálogo de transmisión detectado directamente.")
                            detectClicked = true
                            break
                        }

                        val hit = tapIfPresent(xml, detectTargets)
                        if (hit != null) {
                            onLog("Forzada detección: '$hit' pulsado (intento $attempt).")
                            detectClicked = true
                            Thread.sleep(2000)
                            break
                        }
                    }
                    Thread.sleep(1000)
                }

                if (!detectClicked) {
                    onLog("No apareció 'DETECT DEVICES'; verificando diálogo de pantalla completa...")
                }

                // Paso 2: Resolver selector "Una app / Pantalla completa" y confirmar
                for (round in 1..12) {
                    val xml = dumpUiXml()
                    if (xml.isNotEmpty()) {
                        // Si el selector muestra "Una sola app", lo abrimos
                        tapIfPresent(xml, singleAppDropdownTargets)?.let {
                            onLog("Cambiando modo desde '$it'...")
                            Thread.sleep(700)
                            val xmlMenu = dumpUiXml()
                            tapIfPresent(xmlMenu, fullScreenTargets)?.let { fs ->
                                onLog("Seleccionado '$fs'.")
                                Thread.sleep(600)
                            }
                        }

                        // Seleccionamos "Pantalla completa" si está visible en pantalla
                        val xmlFs = dumpUiXml()
                        tapIfPresent(xmlFs, fullScreenTargets)?.let { fs ->
                            onLog("Modo '$fs' seleccionado.")
                            Thread.sleep(600)
                        }

                        // Confirmamos la transmisión
                        val xmlConfirm = dumpUiXml()
                        tapIfPresent(xmlConfirm, confirmTargets)?.let { btn ->
                            onLog("Transmisión iniciada ('$btn') en pantalla completa 16:9.")

                            // 1. Espera breve a que el monitor estabilice la señal
                            Thread.sleep(1500)

                            // 2. Fuerza rotación fija a nivel de Display para que el Launcher NO gire a vertical
                            ShizukuEngine.executeShell(
                                "wm fixed-to-user-rotation enabled && settings put system accelerometer_rotation 0 && settings put system user_rotation 1"
                            )

                            // 3. Sale de DisplayLink Presenter de forma limpia hacia el inicio
                            ShizukuEngine.executeShell("input keyevent KEYCODE_HOME")

                            // 4. Pequeño refresco de InputManager para garantizar que el cursor del mouse sea visible
                            Thread.sleep(400)
                            ShizukuEngine.executeShell("input keyevent KEYCODE_WAKEUP")

                            return@thread
                        }
                    }
                    Thread.sleep(900)
                }

                onLog("Tiempo agotado esperando el diálogo de transmisión.")
            } catch (e: Exception) {
                onLog("Error en auto-conexión: ${e.message}")
            } finally {
                isRunning = false
            }
        }
    }

    private fun dumpUiXml(): String {
        val cmd = "rm -f /data/local/tmp/dl_ui.xml && uiautomator dump /data/local/tmp/dl_ui.xml >/dev/null 2>&1 && cat /data/local/tmp/dl_ui.xml"
        val res = ShizukuEngine.executeShell(cmd)
        return if (res.first) res.second else ""
    }

    private fun containsAny(xml: String, targets: List<String>): Boolean {
        return targets.any { xml.contains(it, ignoreCase = true) }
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
