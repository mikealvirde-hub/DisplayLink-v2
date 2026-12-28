package com.mike.displaylinkbridge

import kotlin.concurrent.thread

object AutoClickerEngine {

    private val detectTargets = listOf(
        "DETECT DEVICES",
        "Detect devices",
        "DETECTAR DISPOSITIVOS",
        "Search device",
        "Search"
    )

    private val fullScreenTargets = listOf(
        "Pantalla completa",
        "Entire screen",
        "Full screen",
        "Share entire screen",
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
        thread(start = true, name = "DLAutoConnect") {
            try {
                // Pre-autoriza PROJECT_MEDIA si Android lo permite
                ShizukuEngine.executeShell("appops set com.displaylink.presenter PROJECT_MEDIA allow")
                onLog("Auto-conexión iniciada: esperando ventana de DisplayLink Presenter...")

                Thread.sleep(1600)

                // Paso 1: Buscar y pulsar DETECT DEVICES
                val clickedDetect = dumpAndTapAny(detectTargets)
                if (clickedDetect != null) {
                    onLog("Botón '$clickedDetect' pulsado automáticamente.")
                    Thread.sleep(1800)
                } else {
                    onLog("No apareció 'DETECT DEVICES' o ya detectó el dispositivo.")
                }

                // Paso 2: Si aparece selector de Android 14/15 ("Una app" vs "Pantalla completa")
                repeat(4) {
                    val xml = dumpUiXml()
                    if (xml.isNotEmpty()) {
                        // Si hay selector desplegable "Una sola app" / "Single app", lo abre
                        tapIfPresent(xml, listOf("Una sola app", "A single app", "Single app"))?.let {
                            onLog("Abriendo selector de modo de pantalla ('$it')...")
                            Thread.sleep(600)
                            val xml2 = dumpUiXml()
                            tapIfPresent(xml2, fullScreenTargets)?.let { fs ->
                                onLog("Seleccionado '$fs'.")
                                Thread.sleep(500)
                            }
                        }

                        // Intenta seleccionar "Pantalla completa" si está visible
                        val xmlNow = dumpUiXml()
                        tapIfPresent(xmlNow, fullScreenTargets)?.let { fs ->
                            onLog("Seleccionado '$fs'.")
                            Thread.sleep(500)
                        }

                        // Intenta pulsar confirmar ("Iniciar ahora" / "Start now" / "Compartir pantalla")
                        val xmlConfirm = dumpUiXml()
                        tapIfPresent(xmlConfirm, confirmTargets)?.let { btn ->
                            onLog("Confirmado '$btn'. Transmitiendo en 16:9 a ciegas.")
                            return@thread
                        }
                    }
                    Thread.sleep(900)
                }

                onLog("Secuencia automática finalizada.")
            } catch (e: Exception) {
                onLog("Error en auto-conexión: ${e.message}")
            }
        }
    }

    private fun dumpUiXml(): String {
        val cmd = "uiautomator dump /data/local/tmp/dl_ui.xml >/dev/null 2>&1 && cat /data/local/tmp/dl_ui.xml"
        val res = ShizukuEngine.executeShell(cmd)
        return if (res.first) res.second else ""
    }

    private fun dumpAndTapAny(targets: List<String>): String? {
        val xml = dumpUiXml()
        if (xml.isEmpty()) return null
        return tapIfPresent(xml, targets)
    }

    private fun tapIfPresent(xml: String, targets: List<String>): String? {
        val nodeRegex = Regex("<node[^>]*>")
        val boundsRegex = Regex("bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"")
        val textRegex = Regex("text="([^"]*)"")
        val descRegex = Regex("content-desc="([^"]*)"")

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
