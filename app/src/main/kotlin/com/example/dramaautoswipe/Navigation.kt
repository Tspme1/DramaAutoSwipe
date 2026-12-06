package com.example.dramaautoswipe

import androidx.compose.runtime.Composable
import com.example.dramaautoswipe.ui.main.DramaAutoSwipeScreen

@Composable
fun MainNavigation(
    onOpenAccessibilitySettings: () -> Unit = {},
    onStartWatching: () -> Unit = {},
    onStopWatching: () -> Unit = {}
) {
    DramaAutoSwipeScreen(
        onOpenAccessibilitySettings = onOpenAccessibilitySettings,
        onStartWatching = onStartWatching,
        onStopWatching = onStopWatching
    )
}
