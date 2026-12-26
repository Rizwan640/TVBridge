package com.tvbridge.app

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec

/**
 * Installation identity backed by a non-exportable Android Keystore EC key.
 *
 * The public-key fingerprint forms the readable address. The private key never
 * leaves Android Keystore and can sign server challenges during registration.
 */
data class TvBridgeIdentity(
    val deviceId: String,
    val publicKeyBase64: String
)

object DeviceIdentity {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "tvbridge_device_identity_v1"
    private const val ADDRESS_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    @Synchronized
    fun getOrCreate(): TvBridgeIdentity {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

        if (!keyStore.containsAlias(KEY_ALIAS)) {
            val generator = KeyPairGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_EC,
                KEYSTORE
            )
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
            )
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setUserAuthenticationRequired(false)
                .build()

            generator.initialize(spec)
            generator.generateKeyPair()
        }

        val publicKey = keyStore.getCertificate(KEY_ALIAS)?.publicKey
            ?: error("TVBridge identity certificate is unavailable")

        val fingerprint = MessageDigest.getInstance("SHA-256")
            .digest(publicKey.encoded)

        return TvBridgeIdentity(
            deviceId = fingerprintToAddress(fingerprint),
            publicKeyBase64 = Base64.encodeToString(publicKey.encoded, Base64.NO_WRAP)
        )
    }

    /** Signs a server-provided, one-time challenge to prove key ownership. */
    @Synchronized
    fun signChallenge(challenge: ByteArray): ByteArray {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        val entry = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.PrivateKeyEntry
            ?: error("TVBridge private identity key is unavailable")

        return Signature.getInstance("SHA256withECDSA").run {
            initSign(entry.privateKey)
            update(challenge)
            sign()
        }
    }

    private fun fingerprintToAddress(fingerprint: ByteArray): String {
        // Twelve Base32 symbols = a 60-bit public-key fingerprint.
        val symbols = buildString(12) {
            for (symbolIndex in 0 until 12) {
                var value = 0
                for (bitInSymbol in 0 until 5) {
                    val bitIndex = symbolIndex * 5 + bitInSymbol
                    val byteValue = fingerprint[bitIndex / 8].toInt() and 0xFF
                    val bit = (byteValue shr (7 - (bitIndex % 8))) and 1
                    value = (value shl 1) or bit
                }
                append(ADDRESS_ALPHABET[value])
            }
        }
        return "TVB-${symbols.substring(0, 4)}-${symbols.substring(4, 8)}-${symbols.substring(8, 12)}"
    }
}
