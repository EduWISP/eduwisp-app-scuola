// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Michele Salerno e i contributori di EduWISP
package org.eduwisp.scuola.firma

import android.app.Activity
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.suspendCancellableCoroutine
import org.eduwisp.scuola.Sessione
import org.eduwisp.scuola.api.Esito
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import kotlin.coroutines.resume

/**
 * Firma di ogni azione (ADR-0047): chiave ECDSA P-256 creata nel chip sicuro del telefono,
 * che non esce dal dispositivo. Da Android 11 la chiave si usa solo dopo impronta, volto o PIN.
 */
object Firmatore {
    private const val ALIAS = "eduwisp-scuola-firma"
    private const val SECONDI_DOPO_CONFERMA = 30

    private fun ks() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    /** Crea una chiave nuova (sostituisce la vecchia) e ne restituisce la parte pubblica. */
    fun nuovaChiave(): String {
        ks().deleteEntry(ALIAS)
        val g = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
        val coppia = try {
            g.initialize(spec(conConferma = true))
            g.generateKeyPair()
        } catch (e: Exception) {
            // Telefono senza blocco schermo: la chiave resta nel chip, ma senza conferma.
            g.initialize(spec(conConferma = false))
            g.generateKeyPair()
        }
        return Base64.encodeToString(coppia.public.encoded, Base64.NO_WRAP)
    }

    private fun spec(conConferma: Boolean): KeyGenParameterSpec {
        val b = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
        if (conConferma && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            b.setUserAuthenticationRequired(true)
            b.setUserAuthenticationParameters(
                SECONDI_DOPO_CONFERMA,
                KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
            )
        }
        return b.build()
    }

    /** Firma [testo]; null se il telefono non ha ancora una chiave o la conferma è scaduta. */
    fun firma(testo: ByteArray): String? = try {
        val chiave = ks().getKey(ALIAS, null) as PrivateKey? ?: return null
        val s = Signature.getInstance("SHA256withECDSA").apply {
            initSign(chiave)
            update(testo)
        }
        Base64.encodeToString(s.sign(), Base64.NO_WRAP)
    } catch (e: java.security.GeneralSecurityException) {
        null
    }

    /** Dopo l'accesso o all'avvio: se il server non ha una chiave per questo telefono, la crea. */
    fun assicura(sessione: Sessione) {
        val api = sessione.api()
        if (api.chiaveRegistrata() == Esito.Ok(false)) api.registraChiave(nuovaChiave())
    }

    /** Chiede impronta, volto o PIN prima di un'azione (da Android 11). */
    suspend fun conferma(attivita: Activity, titolo: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return true
        return suspendCancellableCoroutine { cont ->
            val annulla = CancellationSignal()
            cont.invokeOnCancellation { annulla.cancel() }
            BiometricPrompt.Builder(attivita)
                .setTitle(titolo)
                .setAllowedAuthenticators(
                    android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                )
                .build()
                .authenticate(
                    annulla,
                    attivita.mainExecutor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) {
                            if (cont.isActive) cont.resume(true)
                        }

                        override fun onAuthenticationError(codice: Int, testo: CharSequence) {
                            if (cont.isActive) cont.resume(false)
                        }
                    },
                )
        }
    }
}
