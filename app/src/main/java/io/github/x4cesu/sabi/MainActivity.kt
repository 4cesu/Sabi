package io.github.x4cesu.sabi

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.fragment.app.FragmentActivity
import io.github.x4cesu.sabi.kit.AppRoot
import io.github.x4cesu.sabi.kit.Page
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private val link = MutableStateFlow<Page?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // After a rotation, or when opened from the recent apps, the link was already followed.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) link.value = linkIn(intent)
        setContent {
            AppRoot(container, link, onDarkChanged = { dark ->
                // Rotating resets the color of the status bar icons, so it is set again.
                LaunchedEffect(dark, LocalConfiguration.current) {
                    val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                    enableEdgeToEdge(bars, bars)
                }
            })
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        linkIn(intent)?.let { link.value = it }
    }

    override fun onStart() {
        super.onStart()
        container.lock.onReturn()
        container.scope.launch {
            container.refresh()
            if (container.settings.current().started) container.updater.checkIfDue()
        }
    }

    override fun onResume() {
        super.onResume()
        container.lock.onInUse()
    }

    override fun onStop() {
        super.onStop()
        // Nothing listens while the app is out of sight.
        container.talk.dictation.stopNow()
        container.lock.onLeave()
        // Undo and the archive can bring a reminder back.
        container.scope.launch { container.refresh() }
    }

    /** Any app can start this screen, so only known pages are followed. */
    private fun linkIn(intent: Intent): Page? = intent.data?.takeIf { it.scheme == SCHEME }?.schemeSpecificPart?.let(Page::decode)?.takeIf { it.route in LINKABLE }

    companion object {
        private const val SCHEME = "sabi"

        fun linkTo(context: Context, page: Page): Intent = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.fromParts(SCHEME, page.encode(), null))

        fun pageIntent(context: Context, page: Page): PendingIntent = PendingIntent.getActivity(
            context, 0, linkTo(context, page),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
