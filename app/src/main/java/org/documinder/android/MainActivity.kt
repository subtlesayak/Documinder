package org.documinder.android

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.documinder.android.reminders.ReminderScheduler
import org.documinder.android.security.PrivacyOptions
import org.documinder.android.ui.BackupSession
import org.documinder.android.ui.Documinder
import org.documinder.android.ui.DocuminderTheme
import org.documinder.android.ui.DocumentEditorSession
import org.documinder.android.ui.ScanSession

class MainActivity : FragmentActivity() {
    private val app get() = application as DocuminderApp
    private var onAuthSuccess: (() -> Unit)? = null
    private var onAuthFailure: (() -> Unit)? = null
    private lateinit var prompt: BiometricPrompt
    private var requestedRenewal by mutableStateOf<String?>(null)
    private val scanSession by lazy { ViewModelProvider(this)[ScanSession::class.java] }
    private val backupSession by lazy { ViewModelProvider(this)[BackupSession::class.java] }
    private val backupImport = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        backupSession.filePicked(uri, restoring = true)
    }
    private val backupExport = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        backupSession.filePicked(uri, restoring = false)
    }
    private val scanFilePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        scanSession.filePicked(uri)
    }
    private val scanCameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        scanSession.cameraPermission(granted)
    }
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        ReminderScheduler.reconcile(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        readRenewalIntent(intent)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                app.privacy.authenticated()
                onAuthSuccess?.invoke()
                onAuthSuccess = null
                onAuthFailure = null
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onAuthFailure?.invoke()
                onAuthSuccess = null
                onAuthFailure = null
            }
        })
        val options = app.privacy.options.map { Result.success(it) }.catch { emit(Result.failure(it)) }
        val deviceColors = app.displayPreferences.useDeviceColors.catch { emit(false) }
        val editor = ViewModelProvider(this)[DocumentEditorSession::class.java]
        setContent {
            val useDeviceColors by deviceColors.collectAsStateWithLifecycle(initialValue = false)
            val stored by options.collectAsStateWithLifecycle(initialValue = null)
            val privacy = stored?.getOrNull()
            val revision by app.privacy.sessionChanged.collectAsStateWithLifecycle()
            val locked = remember(privacy, revision) { privacy?.let(app.privacy::requiresAuthentication) ?: true }
            SideEffect { updateScreenshotProtection(privacy?.protectScreen != false || locked) }
            if (privacy != null && !locked) {
                Documinder(
                    app, privacy, useDeviceColors, editor, scanSession, backupSession,
                    launchBackupPicker = { restoring ->
                        if (restoring) backupImport.launch(arrayOf("*/*"))
                        else backupExport.launch("documinder-backup.dmnd")
                    },
                    launchScanFilePicker = { scanFilePicker.launch(arrayOf("image/*", "application/pdf")) },
                    launchScanCameraPermission = { scanCameraPermission.launch(Manifest.permission.CAMERA) },
                    authenticate = ::authenticate, requestNotifications = ::requestNotifications,
                    requestedRenewal = requestedRenewal
                ) {
                    requestedRenewal = null
                }
            } else {
                DocuminderTheme(useDeviceColors) {
                    Surface(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
                            when {
                                stored == null -> CircularProgressIndicator()
                                privacy == null -> Text("Couldn’t open privacy settings.", Modifier.padding(24.dp))
                                else -> {
                                    var failure by remember { mutableStateOf(false) }
                                    Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                        Text("Documinder is locked", style = MaterialTheme.typography.headlineSmall)
                                        if (failure) Text("Unlock with your device screen lock or an enrolled biometric.",
                                            color = MaterialTheme.colorScheme.error)
                                        Button(onClick = { authenticate({ failure = false }, { failure = true }) }) { Text("Unlock") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readRenewalIntent(intent)
    }

    private fun readRenewalIntent(intent: Intent) {
        val candidate = intent.getStringExtra(ReminderScheduler.OPEN_RENEWAL)
        if (candidate != null && runCatching { java.util.UUID.fromString(candidate).toString() == candidate }.getOrDefault(false)) {
            requestedRenewal = candidate
        }
        intent.removeExtra(ReminderScheduler.OPEN_RENEWAL)
    }

    override fun onStart() {
        super.onStart()
        app.privacy.enteredForeground()
    }

    override fun onStop() {
        app.privacy.backgrounded()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        ReminderScheduler.reconcile(this)
    }

    private fun authenticate(success: () -> Unit, failure: () -> Unit) {
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            failure()
            return
        }
        onAuthSuccess = success
        onAuthFailure = failure
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Documinder").setAllowedAuthenticators(authenticators).build())
    }

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && !getSystemService(NotificationManager::class.java).areNotificationsEnabled()) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun updateScreenshotProtection(secure: Boolean) {
        if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}
