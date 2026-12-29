package com.example.iptvplayer

import androidx.compose.ui.focus.FocusRequester

/**
 * Meminta fokus tanpa melempar IllegalStateException jika node target belum/tidak lagi
 * terpasang (misalnya item LazyColumn yang sedang di luar layar atau sudah keluar komposisi).
 */
internal fun FocusRequester.requestFocusSafely(): Boolean =
    try {
        requestFocus()
        true
    } catch (_: IllegalStateException) {
        false
    }
