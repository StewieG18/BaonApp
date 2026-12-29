package ph.baon.tracker

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

class Lock(context: Context) {
    private val prefs = context.getSharedPreferences("lock", Context.MODE_PRIVATE)
    val enabled get() = prefs.contains("verifier")
    var fingerprint: Boolean
        get() = prefs.getBoolean("biometric",false)
        set(value) { prefs.edit().putBoolean("biometric",value).apply() }
    private val alias = "baon-pin"
    private val store get() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun verifier(pin: String, create: Boolean): ByteArray {
        val key = if (create) {
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore")
            generator.init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN).build())
            generator.generateKey()
        } else store.getKey(alias,null) as SecretKey
        return Mac.getInstance("HmacSHA256").apply { init(key) }.doFinal(pin.toByteArray())
    }

    fun enable(pin: String) {
        require(!enabled && pin.matches(Regex("[0-9]{6}")))
        val hash = Base64.encodeToString(verifier(pin,true), Base64.NO_WRAP)
        check(prefs.edit().putString("verifier",hash).commit())
    }

    fun checkPin(pin: String): String? {
        val now = System.currentTimeMillis()
        if (prefs.getLong("until",0) > now) return "Too many attempts. Wait 30 seconds."
        val expected = Base64.decode(requireNotNull(prefs.getString("verifier",null)),Base64.NO_WRAP)
        if (MessageDigest.isEqual(verifier(pin,false), expected)) {
            prefs.edit().remove("attempts").remove("until").apply()
            return null
        }
        val failures = prefs.getInt("attempts",0) + 1
        prefs.edit().putInt("attempts", failures % 5)
            .putLong("until", if (failures >= 5) now + 30000 else 0).apply()
        return if (failures >= 5) "Too many attempts. Wait 30 seconds." else "Incorrect PIN."
    }

    fun disable(pin: String): String? {
        checkPin(pin)?.let { return it }
        check(prefs.edit().clear().commit())
        store.deleteEntry(alias)
        return null
    }
}

fun canUseFingerprint(context: Context) =
    BiometricManager.from(context).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
        BiometricManager.BIOMETRIC_SUCCESS

private fun authenticate(activity: FragmentActivity, success: () -> Unit) {
    val prompt = BiometricPrompt(activity, object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            success()
        }
    })
    prompt.authenticate(BiometricPrompt.PromptInfo.Builder()
        .setTitle("Unlock Baon")
        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        .setNegativeButtonText("Use PIN").build())
}

@Composable
private fun PinField(label: String, tag: String, value: String, edit: (String) -> Unit) {
    OutlinedTextField(value, { if (it.length <= 6 && it.all { digit -> digit in '0'..'9' }) edit(it) },
        label = { Text(label) }, modifier = Wide.testTag(tag), singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
}

@Composable
fun LockPanel(activity: MainActivity, unlocking: Boolean, onUnlocked: () -> Unit = {}) {
    val lock = remember { Lock(activity) }
    var enabled by remember { mutableStateOf(lock.enabled) }
    var fingerprint by remember { mutableStateOf(lock.fingerprint) }
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val available = canUseFingerprint(activity)
    Panel {
        Title(if (unlocking) "Unlock Baon" else "App lock")
        if (!enabled) Hint("Choose a six-digit PIN. It cannot be recovered. Locking hides your widget balance.")
        PinField(if (enabled) "PIN" else "New PIN", "pin", pin) { pin = it }
        if (!enabled) PinField("Confirm PIN", "confirmPin", confirm) { confirm = it }
        error?.let { Hint(it, Rust) }
        Button(enabled = !busy, modifier = Wide, onClick = {
            if (pin.length != 6 || (!enabled && pin != confirm)) {
                error = if (pin.length != 6) "Enter all six digits." else "PINs do not match."
            } else {
                busy = true
                val entered = pin
                scope.launch {
                    error = runCatching {
                        withContext(Dispatchers.IO) {
                            when {
                                unlocking -> lock.checkPin(entered)
                                enabled -> lock.disable(entered)
                                else -> { lock.enable(entered); null }
                            }
                        }
                    }.getOrElse { "Could not access Android Keystore." }
                    pin = ""
                    confirm = ""
                    busy = false
                    if (error == null) {
                        enabled = lock.enabled
                        fingerprint = lock.fingerprint
                        activity.protectWindow()
                        if (unlocking) onUnlocked()
                        else withContext(Dispatchers.IO) { BalanceWidget.refresh(activity) }
                    }
                }
            }
        }) { Text(if (unlocking) "Unlock" else if (enabled) "Remove PIN" else "Enable lock") }
        if (unlocking && fingerprint && available) {
            Action("Use fingerprint",Icons.Rounded.Fingerprint, tinted = true) { authenticate(activity,onUnlocked) }
        }
        if (enabled && !unlocking) {
            Line {
                Text("Fingerprint unlock", Modifier.weight(1f))
                Switch(checked = fingerprint, enabled = available || fingerprint, onCheckedChange = {
                    fingerprint = it
                    lock.fingerprint = it
                })
            }
            if (!available) Hint("Enroll a strong biometric in Android settings to use this option.")
            Action("Lock now",Icons.Rounded.Lock, tinted = true) { activity.lockNow() }
        }
    }
}

@Composable
fun UnlockScreen(activity: MainActivity, onUnlocked: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = Paper) {
        Column(Modifier.systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Gap) {
            WalletArt()
            LockPanel(activity,true,onUnlocked)
        }
    }
}
