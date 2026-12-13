package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LedgerAccent
import com.example.ui.theme.LedgerAccentDeep
import com.example.ui.theme.LedgerBackground
import com.example.ui.theme.LedgerBorder
import com.example.ui.theme.LedgerCoral
import com.example.ui.theme.LedgerGreen
import com.example.ui.theme.LedgerSurface
import com.example.ui.theme.LedgerTextMuted
import com.example.ui.theme.LedgerTextPrimary
import com.example.ui.theme.LedgerTextSecondary
import com.example.web.LedgerWebAccess
import com.sappa.lanserver.LanServerState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Wi-Fi Manager: starts the built-in web server so the ledger can be opened and edited from a
 * computer's browser on the same Wi-Fi, and shows the address and PIN to type there.
 */
@Composable
fun WifiAccessScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val state by LedgerWebAccess.state(context).collectAsState()
    var pin by remember { mutableStateOf(LedgerWebAccess.pin(context)) }
    var portText by remember { mutableStateOf(LedgerWebAccess.port(context).toString()) }
    var portError by remember { mutableStateOf<String?>(null) }
    var sessions by remember { mutableIntStateOf(0) }
    val running = state is LanServerState.Running

    // Keep the phone awake while a computer is using it, like a remote screen.
    val view = LocalView.current
    DisposableEffect(running) {
        view.keepScreenOn = running
        onDispose { view.keepScreenOn = false }
    }

    // Wi-Fi addresses can change while the screen is open; check every few seconds.
    LaunchedEffect(running) {
        while (running) {
            LedgerWebAccess.refreshAddresses()
            sessions = LedgerWebAccess.activeSessionCount()
            delay(4_000L)
        }
        sessions = 0
    }

    fun start() {
        val port = portText.trim().toIntOrNull()
        if (port == null || port !in 1024..65535) {
            portError = "Use a number from 1024 to 65535"
            return
        }
        portError = null
        LedgerWebAccess.setPort(context, port)
        scope.launch { LedgerWebAccess.start(context) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LedgerBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("wifi_access_back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = LedgerTextPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Wi-Fi Manager", style = MaterialTheme.typography.titleLarge, color = LedgerTextPrimary, maxLines = 1)
                Text(
                    "Open your ledger in a computer's browser",
                    style = MaterialTheme.typography.bodySmall,
                    color = LedgerTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StatusHero(state = state, pin = pin, sessions = sessions, onCopy = { url ->
                    clipboard.setText(AnnotatedString(url))
                })

                val buttonColor by animateColorAsState(if (running) LedgerCoral else LedgerAccent, label = "wifiButton")
                Button(
                    onClick = { if (running) scope.launch { LedgerWebAccess.stop() } else start() },
                    enabled = state !is LanServerState.Starting,
                    colors = ButtonDefaults.buttonColors(containerColor = buttonColor, contentColor = Color.White),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("wifi_access_toggle")
                ) {
                    Icon(if (running) Icons.Filled.WifiOff else Icons.Filled.Wifi, contentDescription = null)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        when (state) {
                            is LanServerState.Running -> "Stop web access"
                            LanServerState.Starting -> "Starting…"
                            else -> "Start web access"
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                }

                SettingsCard {
                    Text("PIN", style = MaterialTheme.typography.titleSmall, color = LedgerTextPrimary)
                    Text(
                        "The browser asks for this PIN once. A new PIN signs out every browser.",
                        style = MaterialTheme.typography.bodySmall,
                        color = LedgerTextSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { scope.launch { pin = LedgerWebAccess.newPin(context) } },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, LedgerBorder),
                        modifier = Modifier.testTag("wifi_access_new_pin")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, tint = LedgerAccent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Make a new PIN", color = LedgerTextPrimary)
                    }
                }

                SettingsCard {
                    Text("Port", style = MaterialTheme.typography.titleSmall, color = LedgerTextPrimary)
                    Text(
                        if (running) "Stop web access to change the port." else "8080 works for most networks.",
                        style = MaterialTheme.typography.bodySmall,
                        color = LedgerTextSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { value -> portText = value.filter { it.isDigit() }.take(5) },
                        enabled = !running,
                        singleLine = true,
                        isError = portError != null,
                        supportingText = { portError?.let { Text(it) } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = LedgerAccent,
                            unfocusedBorderColor = LedgerBorder,
                            focusedTextColor = LedgerTextPrimary,
                            unfocusedTextColor = LedgerTextPrimary,
                            disabledTextColor = LedgerTextMuted
                        ),
                        modifier = Modifier
                            .width(160.dp)
                            .testTag("wifi_access_port")
                    )
                }

                SettingsCard {
                    Text("How to connect", style = MaterialTheme.typography.titleSmall, color = LedgerTextPrimary)
                    Spacer(Modifier.height(6.dp))
                    listOf(
                        "Connect this phone and your computer to the same Wi-Fi.",
                        "Tap Start web access and keep this screen open.",
                        "On the computer, type the address above into Chrome, Edge, Safari or Firefox.",
                        "Enter the PIN. Changes you make there appear on the phone at once."
                    ).forEachIndexed { index, step ->
                        Row(modifier = Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(LedgerAccent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("${index + 1}", style = MaterialTheme.typography.labelSmall, color = LedgerAccent, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(step, style = MaterialTheme.typography.bodyMedium, color = LedgerTextSecondary)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Only devices on your Wi-Fi can reach the address, and only with the PIN. " +
                            "The connection is not encrypted, so use it on your home network, not public Wi-Fi.",
                        style = MaterialTheme.typography.bodySmall,
                        color = LedgerTextMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusHero(state: LanServerState, pin: String, sessions: Int, onCopy: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(LedgerAccentDeep, LedgerAccent)))
            .padding(20.dp)
            .testTag("wifi_access_status")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (state is LanServerState.Running) LedgerGreen else Color.White.copy(alpha = 0.5f))
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = when (state) {
                    is LanServerState.Running ->
                        if (sessions > 0) "ON · $sessions ${if (sessions == 1) "browser" else "browsers"} connected" else "ON · WAITING FOR A BROWSER"
                    LanServerState.Starting -> "STARTING"
                    is LanServerState.Failed -> "COULD NOT START"
                    LanServerState.Stopped -> "OFF"
                },
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.85f)
            )
        }
        Spacer(Modifier.height(12.dp))
        AnimatedContent(targetState = state, label = "wifiHero") { current ->
            Column {
                when (current) {
                    is LanServerState.Running -> {
                        if (current.urls.isEmpty()) {
                            Text(
                                "No Wi-Fi address found. Connect the phone to Wi-Fi or turn on its hotspot.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.White
                            )
                        }
                        current.urls.forEach { url ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    url.removePrefix("http://"),
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .testTag("wifi_access_url")
                                )
                                IconButton(onClick = { onCopy(url) }) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy address", tint = Color.White.copy(alpha = 0.85f))
                                }
                            }
                        }
                    }
                    is LanServerState.Failed -> Text(current.message, style = MaterialTheme.typography.bodyLarge, color = Color.White)
                    else -> Text(
                        "Start web access to get an address for your computer's browser.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Surface(
            color = Color.White.copy(alpha = 0.14f),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("PIN", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.75f))
                Spacer(Modifier.weight(1f))
                Text(
                    pin.chunked(3).joinToString(" "),
                    style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.Monospace, letterSpacing = 2.sp),
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.testTag("wifi_access_pin")
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = LedgerSurface,
        border = BorderStroke(1.dp, LedgerBorder.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) { content() }
    }
}
