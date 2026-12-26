package io.github.x4cesu.sabi

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import io.github.x4cesu.sabi.ai.AiClient
import io.github.x4cesu.sabi.ai.AiKeys
import io.github.x4cesu.sabi.data.NoteDatabase
import io.github.x4cesu.sabi.data.NoteReminders
import io.github.x4cesu.sabi.data.Notes
import io.github.x4cesu.sabi.kit.AppLock
import io.github.x4cesu.sabi.kit.Backups
import io.github.x4cesu.sabi.kit.DeviceTime
import io.github.x4cesu.sabi.kit.KeystoreSecretBox
import io.github.x4cesu.sabi.kit.PlainVault
import io.github.x4cesu.sabi.kit.Reminders
import io.github.x4cesu.sabi.kit.SecretBox
import io.github.x4cesu.sabi.kit.SettingsRepository
import io.github.x4cesu.sabi.speech.AndroidSpeech
import io.github.x4cesu.sabi.speech.SpeechEngine
import io.github.x4cesu.sabi.ui.Talk
import io.github.x4cesu.sabi.update.AndroidApkInstaller
import io.github.x4cesu.sabi.update.UpdateClient
import io.github.x4cesu.sabi.update.Updater
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

open class SabiApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this, secrets(), speech(), aiClient()) }

    /** Tests put pretend ones here. */
    protected open fun speech(): SpeechEngine = AndroidSpeech(this)
    protected open fun aiClient() = AiClient()
    protected open fun secrets(): SecretBox = KeystoreSecretBox()

    override fun onCreate() {
        super.onCreate()
        container.scope.launch(Dispatchers.IO) { container.cleanUp() }
    }
}

/** Creates each shared object once. */
class AppContainer(context: Context, secrets: SecretBox, speech: SpeechEngine, aiClient: AiClient) {
    /** For work that must finish even when the screen closes. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val dataStore = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
    ) { context.preferencesDataStoreFile("settings") }

    val time = DeviceTime
    val settings = SettingsRepository(dataStore)

    private val vault = PlainVault(File(context.filesDir, "files"))
    val notes = Notes(NoteDatabase.create(context), vault, time)
    val backups = Backups(context, notes, settings, time, secrets)
    val lock = AppLock()
    val reminders = Reminders(context, NoteReminders(notes, time), settings, time)
    val ai = AiKeys(
        PreferenceDataStoreFactory.create(corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }) { context.preferencesDataStoreFile("ai_keys") },
        secrets, aiClient,
    )
    val talk = Talk(speech, notes, settings, scope)
    val updater = Updater(
        UpdateClient(BuildConfig.UPDATE_URL, BuildConfig.DEBUG),
        AndroidApkInstaller(context),
        File(context.cacheDir, "updates"),
        BuildConfig.VERSION_NAME,
        dataStore,
        time,
        scope,
    )

    /** Null while loading. Shared, so that opening a page does not flicker. */
    val data by lazy { notes.all.stateIn(scope, SharingStarted.WhileSubscribed(5_000), null) }

    /** A new process means that no other app still reads a shared copy. */
    suspend fun cleanUp() = guarded("temporary files") {
        backups.deleteTemporaryFiles()
    }

    /** Runs when the app opens, after changes, and with every alarm. */
    suspend fun refresh() = guarded("reminders") { if (settings.current().started) reminders.refresh() }

    private suspend fun guarded(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Sabi", "Could not update $what", e)
        }
    }

    suspend fun deleteEverything() {
        withContext(Dispatchers.Main) { talk.dictation.stopNow() }
        talk.settle()
        notes.deleteAll()
        backups.deletePrivateCopies()
        settings.clear()
        ai.clear()
        reminders.clear()
    }
}

val Context.container: AppContainer get() = (applicationContext as SabiApplication).container
