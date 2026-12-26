package de.cekay.workflowdemo.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import de.cekay.workflowdemo.BuildConfig
import de.cekay.workflowdemo.auth.GoogleAuthHelper
import de.cekay.workflowdemo.logging.DebugLogEntry
import de.cekay.workflowdemo.logging.LogLevel
import de.cekay.workflowdemo.logging.RemoteDebugLogger
import de.cekay.workflowdemo.ota.InstallAttemptResult
import de.cekay.workflowdemo.ota.OtaReleaseInfo
import de.cekay.workflowdemo.ota.OtaUpdateManager
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WorkflowScreen(activity: Activity) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    val logs by RemoteDebugLogger.logs.collectAsState()
    val currentUser by RemoteDebugLogger.currentUser.collectAsState()
    val cloudStatus by RemoteDebugLogger.cloudStatus.collectAsState()
    val cloudSyncedCount by RemoteDebugLogger.cloudSyncedCount.collectAsState()

    var isCheckingOta by remember { mutableStateOf(false) }
    var isDownloadingApk by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableIntStateOf(0) }
    var otaInfo by remember { mutableStateOf<OtaReleaseInfo?>(null) }
    var otaMessage by remember { mutableStateOf<String?>(null) }
    var pendingInstallFile by remember { mutableStateOf<File?>(null) }

    var isSigningIn by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }
    var customPingNote by remember { mutableStateOf("") }
    var tapCounter by remember { mutableIntStateOf(0) }

    // Automatically resume APK installation when returning from Android "Allow unknown apps" settings
    DisposableEffect(lifecycleOwner, pendingInstallFile) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val apk = pendingInstallFile
                if (apk != null && OtaUpdateManager.canInstallPackages(context)) {
                    pendingInstallFile = null
                    OtaUpdateManager.triggerApkInstall(context, apk)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun checkOta() {
        scope.launch {
            isCheckingOta = true
            otaMessage = null
            try {
                val info = OtaUpdateManager.fetchReleaseInfo(
                    githubRepo = BuildConfig.GITHUB_REPO,
                    releaseTag = BuildConfig.OTA_RELEASE_TAG,
                    currentVersionCode = BuildConfig.VERSION_CODE
                )
                otaInfo = info
                val statusText = if (info.isUpdateAvailable) {
                    "Neues Build gefunden: ${info.releaseTitle}"
                } else {
                    "App ist auf dem neuesten Stand (${info.releaseTitle})"
                }
                otaMessage = statusText
                RemoteDebugLogger.log(LogLevel.INFO, "OTA", statusText)
            } catch (t: Throwable) {
                val msg = t.message ?: "Unbekannter Fehler beim Update-Check"
                otaMessage = "Update-Check Hinweis: $msg"
                RemoteDebugLogger.log(LogLevel.WARN, "OTA", msg)
            } finally {
                isCheckingOta = false
            }
        }
    }

    fun downloadAndInstall(info: OtaReleaseInfo) {
        scope.launch {
            isDownloadingApk = true
            downloadProgress = 0
            otaMessage = "Lade ${info.apkFileName} herunter..."
            try {
                val apkFile = OtaUpdateManager.downloadApk(
                    context = context,
                    downloadUrl = info.apkDownloadUrl,
                    onProgressPercent = { pct -> downloadProgress = pct }
                )
                RemoteDebugLogger.log(
                    LogLevel.INFO,
                    "OTA",
                    "APK geladen (${apkFile.length() / 1024} KB). Starte Package-Installer..."
                )
                when (val attempt = OtaUpdateManager.triggerApkInstall(context, apkFile)) {
                    is InstallAttemptResult.InstallerLaunched -> {
                        otaMessage = "Android Package-Installer geöffnet — bitte 'Aktualisieren' antippen."
                    }
                    is InstallAttemptResult.NeedsInstallPermission -> {
                        pendingInstallFile = apkFile
                        otaMessage = "Bitte einmalig 'Unbekannte Apps installieren' erlauben — danach startet das Update sofort automatisch."
                    }
                    is InstallAttemptResult.Failed -> {
                        otaMessage = "Installationsfehler: ${attempt.reason}"
                        RemoteDebugLogger.log(LogLevel.ERROR, "OTA", attempt.reason)
                    }
                }
            } catch (t: Throwable) {
                val err = t.message ?: "Download fehlgeschlagen"
                otaMessage = "Fehler: $err"
                RemoteDebugLogger.log(LogLevel.ERROR, "OTA", err)
            } finally {
                isDownloadingApk = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Antigravity Native Workflow",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Text(
                            text = "Build #${BuildConfig.VERSION_CODE} • v${BuildConfig.VERSION_NAME} • ${BuildConfig.GITHUB_REPO}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Live Device & Build Cockpit Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "📱 Dein Smartphone-Cockpit",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp
                        )
                        Surface(
                            color = Color(0xFF064E3B),
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(
                                text = "v${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE})",
                                color = Color(0xFF6EE7B7),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Text(
                        text = "Gerät: ${RemoteDebugLogger.deviceModelString()} • Android API ${Build.VERSION.SDK_INT}",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                tapCounter++
                                RemoteDebugLogger.log(
                                    LogLevel.INFO,
                                    "UI",
                                    "Button-Test auf Smartphone getippt (Zähler = $tapCounter)"
                                )
                            }
                        ) {
                            Text("⚡ UI-Interaktion testen ($tapCounter)")
                        }
                    }
                }
            }

            // 2. 1-Tap OTA GitHub Releases Updater Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "🔄 1-Tap OTA-Update (GitHub Release)",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp
                    )
                    Text(
                        text = "Prüft Tag '${BuildConfig.OTA_RELEASE_TAG}' auf ${BuildConfig.GITHUB_REPO} und installiert neue APKs direkt über die bestehende App.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Button(
                        onClick = { checkOta() },
                        enabled = !isCheckingOta && !isDownloadingApk,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isCheckingOta) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .width(18.dp)
                                    .height(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Prüfe GitHub Release...")
                        } else {
                            Text("🔄 Auf neues Build prüfen")
                        }
                    }

                    otaMessage?.let { msg ->
                        Text(
                            text = msg,
                            fontSize = 13.sp,
                            color = if (otaInfo?.isUpdateAvailable == true) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        )
                    }

                    if (isDownloadingApk) {
                        LinearProgressIndicator(
                            progress = { downloadProgress / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "Download: $downloadProgress %",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    otaInfo?.let { info ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Release: ${info.releaseTitle}",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = "APK: ${info.apkFileName} (${info.apkSizeBytes / 1024} KB)",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (info.releaseNotes.isNotBlank()) {
                                    Text(
                                        text = info.releaseNotes,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (info.isUpdateAvailable) {
                                    Button(
                                        onClick = { downloadAndInstall(info) },
                                        enabled = !isDownloadingApk,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.secondary,
                                            contentColor = MaterialTheme.colorScheme.onSecondary
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("🚀 Neues Build jetzt installieren")
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = { downloadAndInstall(info) },
                                        enabled = !isDownloadingApk,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("OTA-Installer trotzdem testen (Re-Install)")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Cloud Log Return Channel (Firestore android-workflow-demo-db)
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "☁️ Rückkanal zu Antigravity",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp
                        )
                        if (currentUser != null) {
                            Surface(
                                color = Color(0xFF0C4A6E),
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    text = "$cloudSyncedCount in Cloud",
                                    color = Color(0xFF7DD3FC),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = cloudStatus,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (currentUser == null) {
                        Button(
                            onClick = {
                                scope.launch {
                                    isSigningIn = true
                                    authError = null
                                    val res = GoogleAuthHelper.signInWithGoogle(activity)
                                    authError = res.exceptionOrNull()?.message
                                    isSigningIn = false
                                }
                            },
                            enabled = !isSigningIn,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (isSigningIn) "Anmeldung läuft..." else "🔑 Mit Google verbinden (Cloud-Log-Sync)")
                        }
                        authError?.let { err ->
                            Text(
                                text = err,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Angemeldet als ${currentUser?.displayName ?: currentUser?.uid?.take(10)}",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            TextButton(onClick = { GoogleAuthHelper.signOut() }) {
                                Text("Abmelden", fontSize = 12.sp)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = customPingNote,
                        onValueChange = { customPingNote = it },
                        label = { Text("Optionale Nachricht vom Handy an Antigravity") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                RemoteDebugLogger.sendTelemetryPing(customPingNote)
                                customPingNote = ""
                                Toast.makeText(context, "Ping geloggt!", Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Text("📡 Ping senden")
                        }

                        OutlinedButton(
                            onClick = {
                                RemoteDebugLogger.sendSimulatedException()
                                Toast.makeText(context, "Test-Stacktrace erfasst!", Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Text("💥 Test-Stacktrace")
                        }
                    }
                }
            }

            // 4. In-App Debug & Crash Log Console
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "📋 In-App Log-Konsole (${logs.size})",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp
                        )
                        Row {
                            TextButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(
                                        ClipData.newPlainText("AGY Logs", RemoteDebugLogger.formatLogsForClipboard())
                                    )
                                    Toast.makeText(context, "Logs für Antigravity-Chat kopiert!", Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Text("Kopieren", fontSize = 12.sp)
                            }
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        RemoteDebugLogger.clearCloudAndLocalLogs()
                                    }
                                }
                            ) {
                                Text("Leeren", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

                    if (logs.isEmpty()) {
                        Text(
                            text = "Noch keine Logs vorhanden.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            logs.take(25).forEach { entry ->
                                LogEntryRow(entry)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LogEntryRow(entry: DebugLogEntry) {
    val badgeColor = when (entry.level) {
        LogLevel.INFO -> Color(0xFF38BDF8)
        LogLevel.WARN -> Color(0xFFFBBF24)
        LogLevel.ERROR, LogLevel.CRASH -> Color(0xFFF87171)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF0F172A), RoundedCornerShape(10.dp))
            .padding(10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${entry.level.name} • ${entry.tag}",
                    color = badgeColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = buildString {
                        if (entry.syncedToCloud) append("☁️ ")
                        append(entry.timestampLabel)
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Text(
                text = entry.message,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace
            )
            if (!entry.stackTrace.isNullOrBlank()) {
                Text(
                    text = entry.stackTrace.lines().take(5).joinToString("\n"),
                    fontSize = 10.sp,
                    color = Color(0xFFFCA5A5),
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}
