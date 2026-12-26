package io.github.x4cesu.sabi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.x4cesu.sabi.ai.AiSection
import io.github.x4cesu.sabi.ai.KeyPage
import io.github.x4cesu.sabi.ai.KeysPage
import io.github.x4cesu.sabi.kit.*
import io.github.x4cesu.sabi.speech.Language
import io.github.x4cesu.sabi.ui.*

val TABS = listOf(
    Tab("speak", "Speak", AppIcons.Mic),
    Tab("notes", "Notes", AppIcons.Note, "write", "Write a note"),
    Tab("todo", "To do", AppIcons.Todo),
    Tab("more", "More", AppIcons.More),
)

/** Pages that a reminder or the Talk shortcut may open. Any app can start such a link, so opening one must not change a note. */
val LINKABLE = setOf("note", "speak")
/** Pages without a Save button at the bottom. A message there must not cover Back. */
val MESSAGE_BELOW = setOf("note", "said", "item", "ai_keys")
const val SECURE_SCREEN = false
const val BACKUP_NEEDS_PASSWORD = false
const val DELETE_WARNING = "This removes your notes, reminders and AI keys from this device."

private const val LANGUAGE = "language"
val Settings.language: Language get() = Language.entries.firstOrNull { it.name == extras[LANGUAGE] } ?: Language.FILIPINO
fun Settings.with(language: Language) = with(LANGUAGE, language.name)

@Composable
fun AppPage(page: Page) {
    val loaded by LocalApp.current.container.data.collectAsStateWithLifecycle()
    val data = loaded ?: return
    when (page.route) {
        "notes" -> NotesScreen(data)
        "todo" -> TodoScreen(data)
        "note" -> NotePage(data, page.id)
        "write" -> WritePage(data, page.id)
        "item" -> ItemPage(data, page.id)
        "ai" -> AiPage(data, page.id)
        "ai_keys" -> KeysPage()
        "ai_key" -> KeyPage(page.id)
        "remind" -> RemindPage(data, page.id)
        "said" -> SaidPage(data, page.id)
        else -> SpeakScreen(data, atOnce = page.id == TALK_AT_ONCE)
    }
}

@Composable
fun MoreExtras() {
    AiSection()
    val context = LocalContext.current
    if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return
    Section("Home screen") {
        LinkRow("Add a Talk button", "Opens Sabi with the microphone on", AppIcons.Mic) {
            val button = ShortcutInfoCompat.Builder(context, "talk").setShortLabel(context.getString(R.string.shortcut_talk)).setLongLabel(context.getString(R.string.shortcut_talk_long))
                .setIcon(IconCompat.createWithResource(context, R.drawable.ic_talk)).setIntent(MainActivity.linkTo(context, Page("speak", TALK_AT_ONCE))).build()
            ShortcutManagerCompat.requestPinShortcut(context, button, null)
        }
    }
}
