package com.example.deskfan

import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {

    private lateinit var ble: BleManager

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            ble.refreshAccess()
            if (ble.hasPermissions() && !ble.isBluetoothOn()) requestEnableBluetooth()
        }

    private val enableBluetoothLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            ble.refreshAccess()
        }

    private val bluetoothStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            ble.refreshAccess()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ble = BleManager(applicationContext)
        ble.refreshAccess()
        ContextCompat.registerReceiver(
            this, bluetoothStateReceiver,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        applySystemBars(night = false)
        setContent {
            val colors = rememberAppColors(night = ble.light)
            LaunchedEffect(colors) {
                snapshotFlow { colors.isNight }.collect { applySystemBars(it) }
            }
            val materialColors = remember {
                lightColorScheme(
                    primary = DayPalette.accent,
                    background = DayPalette.bg,
                    surface = DayPalette.card
                )
            }

            CompositionLocalProvider(LocalColors provides colors) {
                MaterialTheme(colorScheme = materialColors) {
                    DeskFanApp(
                        ble = ble,
                        onEnable = ::onEnableClicked,
                        onOpenSettings = ::openAppSettings
                    )
                }
            }
        }
    }

    private fun applySystemBars(night: Boolean) {
        val transparent = android.graphics.Color.TRANSPARENT
        val style = if (night) {
            SystemBarStyle.dark(transparent)
        } else {
            SystemBarStyle.light(transparent, transparent)
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    override fun onResume() {
        super.onResume()
        ble.refreshAccess()
    }

    override fun onDestroy() {
        unregisterReceiver(bluetoothStateReceiver)
        ble.close()
        super.onDestroy()
    }

    private fun onEnableClicked() {
        when {
            !ble.hasPermissions() -> permissionLauncher.launch(BleManager.requiredPermissions())
            !ble.isBluetoothOn() -> requestEnableBluetooth()
            else -> ble.refreshAccess()
        }
    }

    private fun requestEnableBluetooth() {
        enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
    }

    private fun openAppSettings() {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        )
    }
}

private sealed class Screen(val depth: Int) {
    data object BtOff : Screen(0)
    data object Scan : Screen(1)
    data class Control(val deviceName: String) : Screen(2)
}

@Composable
fun DeskFanApp(ble: BleManager, onEnable: () -> Unit, onOpenSettings: () -> Unit) {
    val screen: Screen = when {
        !ble.hasAccess -> Screen.BtOff
        ble.link == Link.Connected -> Screen.Control(ble.connectedName)
        ble.link == Link.Connecting && ble.autoConnect -> Screen.Control(ble.connectedName)
        else -> Screen.Scan
    }

    val c = AppTheme.colors
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind { drawRect(Brush.verticalGradient(listOf(c.bg, c.bg2))) }
    ) {
        AnimatedContent(
            targetState = screen,
            transitionSpec = {
                val dir = if (targetState.depth > initialState.depth) 1 else -1
                (fadeIn(tween(350)) + slideInHorizontally(tween(350)) { it / 6 * dir })
                    .togetherWith(
                        fadeOut(tween(250)) + slideOutHorizontally(tween(350)) { -it / 6 * dir }
                    )
            },
            label = "screens"
        ) { current ->
            when (current) {
                Screen.BtOff -> BtOffScreen(onEnable = onEnable, onOpenSettings = onOpenSettings)
                Screen.Scan -> ScanScreen(
                    devices = ble.devices,
                    scanning = ble.scanning,
                    connectingAddress = ble.connectingAddress,
                    message = ble.message,
                    onStartScan = ble::startScan,
                    onStopScan = ble::stopScan,
                    onRescan = ble::rescan,
                    onCancel = ble::cancelConnect,
                    onDeviceClick = ble::connect
                )
                is Screen.Control -> ControlScreen(
                    deviceName = current.deviceName,
                    speed = ble.speed,
                    onSpeedChange = ble::sendSpeed,
                    light = ble.light,
                    onLightChange = ble::sendLight,
                    lightColor = ble.lightColor,
                    onLightColorChange = ble::sendColor,
                    connecting = ble.link == Link.Connecting,
                    onCancel = ble::cancelConnect,
                    onDisconnect = ble::disconnect
                )
            }
        }
    }
}
