package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.RelayBotViewModel
import com.example.ui.screens.WhatsAppBridgeScreen
import com.example.ui.theme.RelayBotTheme

class MainActivity : ComponentActivity() {

    private val viewModel: RelayBotViewModel by viewModels {
        RelayBotViewModel.Factory(application as RelayBotApp)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val snackbarHostState = remember { SnackbarHostState() }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        viewModel.refreshSystemAndTelemetry()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            LaunchedEffect(state.snackbarMessage) {
                val msg = state.snackbarMessage
                if (msg != null) {
                    snackbarHostState.showSnackbar(msg)
                    viewModel.clearSnackbar()
                }
            }

            RelayBotTheme(darkTheme = state.settings.darkTheme) {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    contentWindowInsets = WindowInsets.safeDrawing,
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        WhatsAppBridgeScreen(
                            state = state,
                            onToggleBotMaster = { viewModel.setBotEnabled(it) },
                            onOpenNotificationAccess = { viewModel.openNotificationListenerSettings() },
                            onOpenDndSettings = { viewModel.openDndPolicySettings() },
                            onWatchWhatsAppChange = { viewModel.setWatchWhatsApp(it) },
                            onWatchWhatsAppBusinessChange = { viewModel.setWatchWhatsAppBusiness(it) },
                            onAllowGroupsChange = { viewModel.setAllowGroupsMaster(it) },
                            onOpenWhatsAppChat = { phone, cmd ->
                                viewModel.launchDirectWhatsApp(phone, cmd)
                            },
                            onTestCommand = { cmd ->
                                viewModel.runSandboxCommand("WhatsAppUser", cmd, false)
                            },
                            onCopyFeedback = { msg -> viewModel.showMessage(msg) },
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 720.dp)
                        )
                    }
                }
            }
        }
    }
}
