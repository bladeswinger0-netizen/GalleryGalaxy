package com.ay.gallery.ui

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/** Fails closed: if the device has no screen lock / biometric, access is refused. */
fun authenticate(
    activity: FragmentActivity,
    title: String,
    onSuccess: () -> Unit,
    onFailure: (String) -> Unit,
) {
    // WEAK | DEVICE_CREDENTIAL also lets PIN-only phones unlock on Android 8-10.
    val authenticators = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
    val can = BiometricManager.from(activity).canAuthenticate(authenticators)
    if (can != BiometricManager.BIOMETRIC_SUCCESS) {
        onFailure("Set up a screen lock or fingerprint in Android settings to use this.")
        return
    }
    val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onFailure(errString.toString())
        },
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setAllowedAuthenticators(authenticators)
        .build()
    prompt.authenticate(info)
}
