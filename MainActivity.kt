package com.mike.displaylinkbridge

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rikka.shizuku.Shizuku
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {

    private val shizukuGrantedState = mutableStateOf(false)
    private val triggerCounter = mutableStateOf(0)

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
        shizukuGrantedState.value = grantResult == PackageManager.PERMISSION_GRANTED
        if (shizukuGrantedState.value) {
            ShizukuEngine.enforceZeroAnimations()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Shizuku.addRequestPermissionResultListener(permissionListener)
        checkShizukuStatus()

        val prefs = getSharedPreferences("dl_bridge_prefs", Context.MODE_PRIVATE)
        if (prefs.getBoolean("auto_trigger_usb", true)) {
            UsbWatchService.start(this)
        }

        if (intent?.getBooleanExtra("auto_from_watch", false) == true) {
            triggerCounter.value += 1
        }

        setContent {
            DisplayLinkBridgeApp(
                shizukuReady = shizukuGrantedState.value,
                watchTrigger = triggerCounter.value,
                onRequestShizuku = { requestShizukuPermission() }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("auto_from_watch", false)) {
            triggerCounter.value += 1
        }
    }

    override fun onResume() {
        super.onResume()
        checkShizukuStatus()
    }

    override fun onDestroy() {
        super.onDestroy()
        Shizuku.removeRequestPermissionResultListener(permissionListener)
    }

    private fun checkShizukuStatus() {
        val ready = ShizukuEngine.isShizukuReady()
        shizukuGrantedState.value = ready
        if (ready) {
            ShizukuEngine.enforceZeroAnimations()
        }
    }

    private fun requestShizukuPermission() {
        try {
            if (Shizuku.pingBinder()) {
                if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                    Shizuku.requestPermission(1001)
                } else {
                    shizukuGrantedState.value = true
                }
            }
        } catch (_: Exception) {
        }
    }
}

@Composable
fun DisplayLinkBridgeApp(
    shizukuReady: Boolean,
    watchTrigger: Int,
    onRequestShizuku: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("dl_bridge_prefs", Context.MODE_PRIVATE) }

    val bgMain = Color(0xFF0B0D14)
    val bgCard = Color(0xFF131724)
    val bgCardElevated = Color(0xFF191F30)
    val borderSubtle = Color(0xFF262E47)
    val purple = Color(0xFF9D4EDD)
    val cyan = Color(0xFF00F5D4)
    val greenSoft = Color(0xFF70E000)
    val amber = Color(0xFFFFBE0B)
    val redSoft = Color(0xFFFF4D6D)

    var selectedProfileId by remember {
        mutableStateOf(prefs.getString("selected_profile", "1080") ?: "1080")
    }
    var lockRot by remember { mutableStateOf(prefs.getBoolean("lock_rot", true)) }
    var usbStay by remember { mutableStateOf(prefs.getBoolean("usb_stay", true)) }
    var hideIme by remember { mutableStateOf(prefs.getBoolean("hide_ime", true)) }
    var autoTriggerUsb by remember { mutableStateOf(prefs.getBoolean("auto_trigger_usb", true)) }
    var autoClickFs by remember { mutableStateOf(prefs.getBoolean("auto_click_fs", true)) }
    var hubConnected by remember { mutableStateOf(ShizukuEngine.isDisplayLinkHubConnected(context)) }
    var lastHandledTrigger by remember { mutableStateOf(-1) }

    var expandProfiles by remember { mutableStateOf(true) }
    var expandPeripherals by remember { mutableStateOf(true) }
    var expandLogs by remember { mutableStateOf(true) }

    val logs = remember { mutableStateListOf<String>() }

    fun appendLog(msg: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        logs.add("[$time] $msg")
    }

    val currentProfile = ShizukuEngine.profiles.find { it.id == selectedProfileId }
        ?: ShizukuEngine.profiles.first()

    // Disparo centralizado en MainActivity (el puente):
    // Se ejecuta cuando el vigilante abre MainActivity o si ya hay un hub conectado al abrir.
    LaunchedEffect(shizukuReady, watchTrigger, autoTriggerUsb, autoClickFs) {
        hubConnected = ShizukuEngine.isDisplayLinkHubConnected(context)
        if (autoTriggerUsb) {
            UsbWatchService.start(context)
        } else {
            UsbWatchService.stop(context)
        }
        if (shizukuReady) {
            if (hubConnected && autoTriggerUsb && lastHandledTrigger != watchTrigger) {
                lastHandledTrigger = watchTrigger
                appendLog("Puente activo: Hub DisplayLink detectado. Ejecutando automatización completa...")
                ShizukuEngine.activateMonitorMode(
                    context = context,
                    profile = currentProfile,
                    lockHorizontal = lockRot,
                    keepUsbAwake = usbStay,
                    hideVirtualKeyboard = hideIme,
                    launchDisplayLink = true,
                    autoClickFullScreen = autoClickFs,
                    onLog = { appendLog(it) }
                )
            } else if (logs.isEmpty()) {
                appendLog("Vigilante activo (ignora cargador puro, detecta solo VID 0x17E9).")
            }
        } else if (logs.isEmpty()) {
            appendLog("Esperando autorización de Shizuku...")
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = bgMain
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = bgCard),
                    border = BorderStroke(1.dp, borderSubtle)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(Color(0xFFB565F2), Color(0xFF5A189A))
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("🐻", fontSize = 24.sp)
                            }
                            Column {
                                Text(
                                    "DisplayLink Pro 16:9",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 17.sp
                                )
                                Text(
                                    "Puente Automático + Vigilante USB",
                                    color = cyan,
                                    fontSize = 12.sp
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(purple.copy(alpha = 0.18f))
                                .border(1.dp, purple, CircleShape)
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                "Creador: Mike 🐻",
                                color = Color(0xFFE0AAFF),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = bgCard),
                    border = BorderStroke(1.dp, if (shizukuReady) greenSoft else amber)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (shizukuReady) "Shizuku Conectado • Puente Activo"
                                else "Shizuku Requiere Permiso",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                if (shizukuReady) {
                                    if (hubConnected) "Hub DisplayLink detectado (en proceso automático)"
                                    else "Ignora cargador normal; espera solo hub DisplayLink"
                                } else {
                                    "Abre Shizuku e inicia el servicio antes de autorizar"
                                },
                                color = Color(0xFF94A3B8),
                                fontSize = 12.sp
                            )
                        }
                        if (!shizukuReady) {
                            Button(
                                onClick = onRequestShizuku,
                                colors = ButtonDefaults.buttonColors(containerColor = purple),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Autorizar", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = bgCard),
                    border = BorderStroke(1.dp, borderSubtle)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            "Acciones de emergencia (sin botón de activación)",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    ShizukuEngine.rescueCursor(currentProfile.density) {
                                        appendLog(it)
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, cyan)
                            ) {
                                Text("🖱️ Rescatar Cursor", color = cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }

                            OutlinedButton(
                                onClick = {
                                    lastHandledTrigger = -1
                                    ShizukuEngine.restoreTabletDefaults { appendLog(it) }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, redSoft)
                            ) {
                                Text("↺ Restaurar 16:10", color = redSoft, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            item {
                CollapsibleCard(
                    title = "🖥️ Perfil de Resolución 16:9 (USB 2.0)",
                    expanded = expandProfiles,
                    onToggle = { expandProfiles = !expandProfiles },
                    bgCard = bgCard,
                    bgHeader = bgCardElevated,
                    borderColor = borderSubtle
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ShizukuEngine.profiles.forEach { prof ->
                            val isSelected = prof.id == selectedProfileId
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedProfileId = prof.id
                                        prefs.edit().putString("selected_profile", prof.id).apply()
                                        appendLog("Perfil fijado para próxima conexión: ${prof.title} (${prof.size})")
                                    },
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSelected) cyan.copy(alpha = 0.08f) else Color(0xFF101420)
                                ),
                                border = BorderStroke(1.dp, if (isSelected) cyan else borderSubtle)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(prof.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text("${prof.size} • ${prof.density} DPI", color = cyan, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(prof.description, color = Color(0xFF94A3B8), fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }

            item {
                CollapsibleCard(
                    title = "⌨️ Automatización a Ciegas & Periféricos",
                    expanded = expandPeripherals,
                    onToggle = { expandPeripherals = !expandPeripherals },
                    bgCard = bgCard,
                    bgHeader = bgCardElevated,
                    borderColor = borderSubtle
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SettingSwitchRow(
                            title = "Auto-DETECT DEVICES + Pantalla completa",
                            subtitle = "Usa Shizuku para pulsar DETECT DEVICES y confirmar transmisión solo.",
                            checked = autoClickFs,
                            cyan = cyan
                        ) {
                            autoClickFs = it
                            prefs.edit().putBoolean("auto_click_fs", it).apply()
                        }
                        SettingSwitchRow(
                            title = "Vigilante automático en segundo plano",
                            subtitle = "Detecta solo el hub DisplayLink (VID 0x17E9) e ignora carga pura.",
                            checked = autoTriggerUsb,
                            cyan = cyan
                        ) {
                            autoTriggerUsb = it
                            prefs.edit().putBoolean("auto_trigger_usb", it).apply()
                            if (it) UsbWatchService.start(context) else UsbWatchService.stop(context)
                        }
                        SettingSwitchRow(
                            title = "Bloqueo Horizontal Pre-DisplayLink",
                            subtitle = "Fija user_rotation=1 para que no desaparezca el cursor del mouse.",
                            checked = lockRot,
                            cyan = cyan
                        ) {
                            lockRot = it
                            prefs.edit().putBoolean("lock_rot", it).apply()
                        }
                        SettingSwitchRow(
                            title = "Mantener Bus USB Activo con Carga PD",
                            subtitle = "Evita microcortes en mouse y teclado alámbrico durante la clase.",
                            checked = usbStay,
                            cyan = cyan
                        ) {
                            usbStay = it
                            prefs.edit().putBoolean("usb_stay", it).apply()
                        }
                        SettingSwitchRow(
                            title = "Ocultar Teclado Virtual con Teclado Físico",
                            subtitle = "Desactiva IME en pantalla cuando usas teclado alámbrico.",
                            checked = hideIme,
                            cyan = cyan
                        ) {
                            hideIme = it
                            prefs.edit().putBoolean("hide_ime", it).apply()
                        }
                    }
                }
            }

            item {
                CollapsibleCard(
                    title = "⚡ Consola de Ejecución Shizuku",
                    expanded = expandLogs,
                    onToggle = { expandLogs = !expandLogs },
                    bgCard = bgCard,
                    bgHeader = bgCardElevated,
                    borderColor = borderSubtle
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF06080D))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        logs.takeLast(12).forEach { entry ->
                            Text(
                                text = entry,
                                color = Color(0xFFA5F3FC),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CollapsibleCard(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    bgCard: Color,
    bgHeader: Color,
    borderColor: Color,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = bgCard),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(bgHeader)
                    .clickable { onToggle() }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(if (expanded) "▲" else "▼", color = Color(0xFF94A3B8), fontSize = 12.sp)
            }
            AnimatedVisibility(visible = expanded) {
                Box(modifier = Modifier.padding(14.dp)) {
                    content()
                }
            }
        }
    }
}

@Composable
fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    cyan: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text(subtitle, color = Color(0xFF94A3B8), fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = cyan)
        )
    }
}
