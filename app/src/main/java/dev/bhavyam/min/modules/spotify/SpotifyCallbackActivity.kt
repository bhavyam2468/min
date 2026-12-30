package dev.bhavyam.min.modules.spotify

import android.app.Activity
import android.os.Bundle

/**
 * Lightweight invisible activity that catches the `min://spotify` OAuth PKCE redirect from the
 * system browser, hands it to [SpotifyCallbackBus], and finishes immediately.
 */
class SpotifyCallbackActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent?.dataString?.let { SpotifyCallbackBus.handler?.invoke(it) }
        finish()
    }
}
