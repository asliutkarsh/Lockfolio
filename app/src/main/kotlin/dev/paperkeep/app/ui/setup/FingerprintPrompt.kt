package dev.paperkeep.app.ui.setup

import androidx.biometric.AuthenticationRequest.Biometric
import androidx.biometric.AuthenticationResult
import androidx.biometric.BiometricPrompt
import androidx.biometric.compose.rememberAuthenticationLauncher
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import javax.crypto.Cipher

/** Lets Android ask for a fingerprint or a face, after which one [Cipher] works once. */
fun interface FingerprintPrompt {
    fun ask(title: String, cancel: String, cipher: Cipher)
}

/** [onFailed] says why, or nothing if the owner just does not want to. */
@Composable
fun rememberFingerprintPrompt(onFailed: (String?) -> Unit, onRecognised: (Cipher) -> Unit): FingerprintPrompt {
    val failed by rememberUpdatedState(onFailed)
    val recognised by rememberUpdatedState(onRecognised)
    val launcher = rememberAuthenticationLauncher { result ->
        when (result) {
            is AuthenticationResult.Success -> result.crypto?.cipher?.let { recognised(it) } ?: failed("Android did not unlock the key")
            is AuthenticationResult.Error -> failed(
                when (result.errorCode) {
                    BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_NEGATIVE_BUTTON, BiometricPrompt.ERROR_CANCELED -> null
                    BiometricPrompt.ERROR_LOCKOUT, BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> "That did not work too many times"
                    else -> result.errString.toString()
                },
            )
            is AuthenticationResult.CustomFallbackSelected -> failed(null)
        }
    }
    return remember(launcher) {
        FingerprintPrompt { title, cancel, cipher ->
            launcher.launch(
                Biometric.Builder(title, Biometric.Fallback.CustomOption(cancel))
                    .setMinStrength(Biometric.Strength.Class3(BiometricPrompt.CryptoObject(cipher)))
                    // A face would otherwise need a tap as well, and looking at the phone is enough here.
                    .setIsConfirmationRequired(false)
                    .build(),
            )
        }
    }
}
