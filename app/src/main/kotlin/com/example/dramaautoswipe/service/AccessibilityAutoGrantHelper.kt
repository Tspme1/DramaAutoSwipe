package com.example.dramaautoswipe.service

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Automatically restores the app's AccessibilityService binding on launch if the user
 * has granted WRITE_SECURE_SETTINGS once via ADB.
 *
 * This solves strict OEM ROMs stripping AccessibilityService when the user swipes the app away
 * from Recents — giving BOTH zero background residency after closing AND zero manual
 * re-authorization when reopening the app!
 */
object AccessibilityAutoGrantHelper {

    fun hasWriteSecureSettings(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_SECURE_SETTINGS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun tryAutoEnableAccessibility(context: Context): Boolean {
        if (!hasWriteSecureSettings(context)) return false
        return try {
            val cr = context.contentResolver
            val fullComponent = ComponentName(context, DramaAccessibilityService::class.java).flattenToString()
            val shortComponent = ComponentName(context, DramaAccessibilityService::class.java).flattenToShortString()

            val current = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
            val existingList = current
                .split(':')
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            val alreadyListed = existingList.any { it == fullComponent || it == shortComponent }

            if (!alreadyListed) {
                val updated = (existingList + fullComponent).joinToString(":")
                Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, updated)
            } else if (DramaAccessibilityService.instance == null) {
                // Force a clean rebind if the system left it in a crashed/unbound state.
                val withoutSelf = existingList.filterNot { it == fullComponent || it == shortComponent }
                Settings.Secure.putString(
                    cr,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    withoutSelf.joinToString(":")
                )
                val restored = (withoutSelf + fullComponent).joinToString(":")
                Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, restored)
            }

            Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            true
        } catch (_: Throwable) {
            false
        }
    }
}
