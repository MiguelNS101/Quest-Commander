package com.example.core.adb

import android.content.Context
import android.util.Base64
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Manages RSA-2048 keypair generation, persistence, and ADB token signing.
 * The public key format matches the standard Android ADB public key specification
 * so that Meta Quest 3 displays the "Allow USB debugging from this computer" prompt
 * and saves it into /data/misc/adb/adb_keys for subsequent instant reconnections.
 */
class AdbKeyManager(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "quest_adb_keys"
        private const val KEY_PRIVATE = "adb_private_key"
        private const val KEY_PUBLIC = "adb_public_key"
        private const val ANDROID_RSA_KEY_SIZE = 2048
        private const val ANDROID_RSA_WORDS = ANDROID_RSA_KEY_SIZE / 32
    }

    /**
     * Gets or creates the persistent RSA-2048 keypair.
     */
    fun getOrCreateKeyPair(): KeyPair {
        val privBase64 = prefs.getString(KEY_PRIVATE, null)
        val pubBase64 = prefs.getString(KEY_PUBLIC, null)

        if (privBase64 != null && pubBase64 != null) {
            try {
                val keyFactory = KeyFactory.getInstance("RSA")
                val privBytes = Base64.decode(privBase64, Base64.DEFAULT)
                val pubBytes = Base64.decode(pubBase64, Base64.DEFAULT)

                val privateKey = keyFactory.generatePrivate(PKCS8EncodedKeySpec(privBytes))
                val publicKey = keyFactory.generatePublic(X509EncodedKeySpec(pubBytes))
                return KeyPair(publicKey, privateKey)
            } catch (e: Exception) {
                // In case of any deserialization anomaly, regenerate
            }
        }

        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(ANDROID_RSA_KEY_SIZE)
        val keyPair = kpg.generateKeyPair()

        prefs.edit()
            .putString(KEY_PRIVATE, Base64.encodeToString(keyPair.private.encoded, Base64.NO_WRAP))
            .putString(KEY_PUBLIC, Base64.encodeToString(keyPair.public.encoded, Base64.NO_WRAP))
            .apply()

        return keyPair
    }

    /**
     * Signs the token sent by Meta Quest 3 (arg0 = AUTH_TYPE_TOKEN) using SHA1withRSA.
     */
    fun signToken(token: ByteArray, privateKey: PrivateKey): ByteArray {
        val signature = Signature.getInstance("SHA1withRSA")
        signature.initSign(privateKey)
        signature.update(token)
        return signature.sign()
    }

    /**
     * Formats the RSA public key according to Android adb standard format.
     * Android devices expect an RSAPublicKey struct:
     * struct RSAPublicKey {
     *     int len;                  // length of n in 32-bit words
     *     uint32_t n0inv;           // -1 / n[0] mod 2^32
     *     uint32_t n[ANDROID_RSA_WORDS]; // modulus as little-endian words
     *     uint32_t rr[ANDROID_RSA_WORDS]; // R^2 mod n as little-endian words
     *     int exponent;             // 3 or 65537
     * } encoded in Base64 followed by " user@device\0".
     */
    fun getAdbPublicKeyPayload(publicKey: PublicKey): ByteArray {
        val rsaPub = publicKey as? RSAPublicKey ?: error("Not an RSAPublicKey")
        val n = rsaPub.modulus
        val e = rsaPub.publicExponent

        val encodedStructure = buildAdbPublicKeyStructure(n, e)
        val base64Key = Base64.encodeToString(encodedStructure, Base64.NO_WRAP)
        val comment = " QuestCommander@Android\u0000"
        return (base64Key + comment).toByteArray(Charsets.UTF_8)
    }

    private fun buildAdbPublicKeyStructure(modulus: BigInteger, exponent: BigInteger): ByteArray {
        val buffer = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN)
        
        // len: modulus length in 32-bit words (64 words for 2048-bit key)
        buffer.putInt(ANDROID_RSA_WORDS)

        // n0inv: -1 / n[0] mod 2^32
        val r32 = BigInteger.ONE.shiftLeft(32)
        val n0 = modulus.remainder(r32)
        val n0inv = n0.modInverse(r32).negate().remainder(r32).toInt()
        buffer.putInt(n0inv)

        // n: modulus as 64 little-endian 32-bit integers
        val nModBytes = modulus.toByteArray()
        val nWords = IntArray(ANDROID_RSA_WORDS)
        for (i in 0 until ANDROID_RSA_WORDS) {
            var word = 0
            for (j in 0..3) {
                val byteIndex = nModBytes.size - 1 - (i * 4 + j)
                if (byteIndex >= 0) {
                    word = word or ((nModBytes[byteIndex].toInt() and 0xFF) shl (j * 8))
                }
            }
            nWords[i] = word
            buffer.putInt(word)
        }

        // rr: R^2 mod n, where R = 2^(ANDROID_RSA_KEY_SIZE)
        val r = BigInteger.ONE.shiftLeft(ANDROID_RSA_KEY_SIZE)
        val rr = r.multiply(r).remainder(modulus)
        val rrBytes = rr.toByteArray()
        for (i in 0 until ANDROID_RSA_WORDS) {
            var word = 0
            for (j in 0..3) {
                val byteIndex = rrBytes.size - 1 - (i * 4 + j)
                if (byteIndex >= 0) {
                    word = word or ((rrBytes[byteIndex].toInt() and 0xFF) shl (j * 8))
                }
            }
            buffer.putInt(word)
        }

        // exponent
        buffer.putInt(exponent.toInt())

        return buffer.array()
    }
}
