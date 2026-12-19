package io.github.workbydivyanshu.vpngui

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.workbydivyanshu.vpngui.ui.VpnScreen
import io.github.workbydivyanshu.vpngui.ui.VpnUiEvent
import io.github.workbydivyanshu.vpngui.ui.VpnViewModel
import io.github.workbydivyanshu.vpngui.ui.VpnViewModelFactory
import io.github.workbydivyanshu.vpngui.ui.theme.VpnGuiTheme
import java.nio.charset.StandardCharsets

class MainActivity : ComponentActivity() {
    private val viewModel: VpnViewModel by viewModels {
        val app = application as VpnApplication
        VpnViewModelFactory(
            app.profileStore,
            app.wireGuard,
            app.geoIp,
            app.installedApps,
            app.leakChecker,
            app.latencyProber,
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        setContent {
            VpnGuiTheme {
                val app = application as VpnApplication
                val state by viewModel.uiState.collectAsStateWithLifecycle()

                val vpnPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult(),
                ) { result ->
                    viewModel.onVpnPermissionResult(result.resultCode == Activity.RESULT_OK)
                }

                val importLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenMultipleDocuments(),
                ) { uris ->
                    if (uris.isEmpty()) return@rememberLauncherForActivityResult
                    val entries = readConfigsFromUris(uris)
                    if (entries.isNotEmpty()) {
                        viewModel.importConfigs(entries)
                    } else {
                        viewModel.reportError("Could not read selected file")
                    }
                }

                LaunchedEffect(viewModel) {
                    viewModel.events.collect { event ->
                        when (event) {
                            is VpnUiEvent.RequestVpnPermission -> {
                                vpnPermissionLauncher.launch(event.intent)
                            }
                        }
                    }
                }

                VpnScreen(
                    state = state,
                    appsProvider = app.installedApps,
                    onImportClick = { importLauncher.launch(arrayOf("*/*")) },
                    onRefreshClick = viewModel::refresh,
                    onConnectClick = viewModel::requestConnect,
                    onReconnectClick = viewModel::reconnectActive,
                    onDisconnectClick = viewModel::disconnect,
                    onEditClick = viewModel::openEditor,
                    onDismissEditor = viewModel::dismissEditor,
                    onSaveProfile = viewModel::saveProfile,
                    onDeleteProfile = viewModel::deleteProfile,
                    onDnsClick = viewModel::openDnsDialog,
                    onDismissDnsDialog = viewModel::dismissDnsDialog,
                    onSelectGlobalDns = viewModel::saveGlobalDns,
                    onAlwaysOnClick = viewModel::openAlwaysOnDialog,
                    onDismissAlwaysOnDialog = viewModel::dismissAlwaysOnDialog,
                    onToggleBlockIpv6 = viewModel::setBlockIpv6,
                    onToggleAutoFallback = viewModel::setAutoFallback,
                    onRunLeakCheck = viewModel::runLeakCheck,
                    onOpenVpnSettings = {
                        viewModel.dismissAlwaysOnDialog()
                        try {
                            startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
                        } catch (_: Exception) {
                            viewModel.reportError("Could not open system VPN settings")
                        }
                    },
                    onPingClick = viewModel::probeLatencies,
                    onOpenCountry = viewModel::openCountrySheet,
                    onDismissCountrySheet = viewModel::dismissCountrySheet,
                    onExcludedClick = viewModel::openExcludedDialog,
                    onDismissExcludedDialog = viewModel::dismissExcludedDialog,
                    onSaveExcludedApps = viewModel::saveExcludedApps,
                    onDismissBanner = viewModel::clearBanner,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }

    private fun readConfigsFromUris(uris: List<Uri>): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>(uris.size)
        for (uri in uris) {
            val name = queryDisplayName(uri) ?: "tunnel.conf"
            val text = try {
                contentResolver.openInputStream(uri)?.use { stream ->
                    stream.readBytes().toString(StandardCharsets.UTF_8)
                }
            } catch (_: Exception) {
                null
            }
            if (text != null) {
                out.add(name to text)
            }
        }
        return out
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else {
                        null
                    }
                }
        } catch (_: Exception) {
            null
        }
    }
}
