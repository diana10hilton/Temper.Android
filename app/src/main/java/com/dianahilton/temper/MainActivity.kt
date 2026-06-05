package com.dianahilton.temper

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dianahilton.temper.data.billing.BillingManager
import com.dianahilton.temper.data.offline.NetworkMonitor
import com.dianahilton.temper.data.offline.OfflineQueue
import com.dianahilton.temper.data.util.PhotoCache
import com.dianahilton.temper.ui.auth.AuthGate
import com.dianahilton.temper.ui.auth.AuthScreen
import com.dianahilton.temper.ui.auth.AuthViewModel
import com.dianahilton.temper.ui.navigation.MainScreen
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.TemperTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Connect Play Billing once for the process; it queries the product +
        // local entitlement and keeps the acknowledged-purchase state fresh.
        BillingManager.init(applicationContext)
        // Offline-sync infrastructure (network monitor, local photo cache, write queue).
        NetworkMonitor.init(applicationContext)
        PhotoCache.init(applicationContext)
        OfflineQueue.init(applicationContext)
        // Drain queued writes whenever connectivity is present — the initial collect emits
        // the current state (covers launch-online) and every false→true reconnect edge,
        // the analogue of iOS observing `temperNetworkRestored`.
        lifecycleScope.launch {
            NetworkMonitor.isConnected.collect { connected ->
                if (connected) OfflineQueue.retryPendingSyncIfNeeded()
            }
        }
        enableEdgeToEdge()
        setContent {
            TemperTheme {
                TemperRoot()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Foreground return: replay anything queued during a backgrounded outage (iOS
        // calls `retryPendingSyncIfNeeded` on launch + foreground).
        OfflineQueue.retryPendingSyncIfNeeded()
    }
}

/**
 * Root gate. Mirrors the iOS `RootView` switch on `isSignedIn`: while the persisted
 * session is still loading we show a splash, otherwise the auth screen or the
 * signed-in app shell ([MainScreen]).
 */
@Composable
private fun TemperRoot(viewModel: AuthViewModel = viewModel()) {
    val gate by viewModel.gate.collectAsState()
    when (gate) {
        AuthGate.Loading -> SplashScreen()
        AuthGate.SignedOut -> AuthScreen(viewModel)
        AuthGate.SignedIn -> MainScreen(
            onSignOut = viewModel::signOut,
        )
    }
}

@Composable
private fun SplashScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Temper.colors.pageBg),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(color = Temper.colors.green)
    }
}
