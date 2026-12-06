package com.example.dramaautoswipe

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.example.dramaautoswipe.core.AutoSwipeStore
import com.example.dramaautoswipe.service.AccessibilityAutoGrantHelper
import com.example.dramaautoswipe.service.AppSessionController
import com.example.dramaautoswipe.service.DramaAccessibilityService
import com.example.dramaautoswipe.service.SessionGuardService
import com.example.dramaautoswipe.ui.main.DramaAutoSwipeScreen
import com.example.dramaautoswipe.ui.theme.DramaAutoSwipeTheme

class MainActivity : ComponentActivity() {

    private var pendingStartAfterNotificationPermission = false

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        if (pendingStartAfterNotificationPermission) {
            pendingStartAfterNotificationPermission = false
            startWatchingSessionInternal()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AutoSwipeStore.init(applicationContext)
        enableEdgeToEdge()

        setContent {
            DramaAutoSwipeTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    DramaAutoSwipeScreen(
                        onOpenAccessibilitySettings = ::openAccessibilitySettings,
                        onStartWatching = ::requestStartWatching,
                        onStopWatching = {
                            AppSessionController.stopMonitoring(applicationContext)
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (DramaAccessibilityService.instance == null) {
            // If WRITE_SECURE_SETTINGS was granted once via ADB, auto-restore silently so user
            // never needs to manually re-authorize Accessibility after closing the app.
            AccessibilityAutoGrantHelper.tryAutoEnableAccessibility(applicationContext)
        }
        AutoSwipeStore.setAccessibilityConnected(DramaAccessibilityService.instance != null)
    }

    private fun openAccessibilitySettings() {
        // Try silent auto-restore first before opening System Settings.
        if (AccessibilityAutoGrantHelper.tryAutoEnableAccessibility(applicationContext)) {
            return
        }
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    }

    private fun requestStartWatching() {
        if (DramaAccessibilityService.instance == null) {
            if (!AccessibilityAutoGrantHelper.tryAutoEnableAccessibility(applicationContext)) {
                openAccessibilitySettings()
            }
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                pendingStartAfterNotificationPermission = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        startWatchingSessionInternal()
    }

    private fun startWatchingSessionInternal() {
        if (DramaAccessibilityService.startIfConnected()) {
            SessionGuardService.start(applicationContext)
        }
    }
}
