package com.example.core.adb

import android.content.Context
import android.util.Base64
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Principal
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.net.ssl.KeyManager
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.TrustManager
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager

/**
 * Manages RSA-2048 keypair generation, persistence, ADB token signing,
 * and TLS 1.3 client certificate authentication (for Android 11+ STLS Wireless Debugging).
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
     * Creates an SSLContext configured with the ADB RSA keypair for STLS (Wireless Debugging TLS).
     */
    fun createSslContext(): SSLContext {
        val keyPair = getOrCreateKeyPair()
        val cert = generateSelfSignedX509Certificate(keyPair)

        val keyManager = object : X509ExtendedKeyManager() {
            override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?): String = "adb"
            override fun chooseEngineClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, engine: SSLEngine?): String = "adb"
            override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?): String? = null
            override fun getCertificateChain(alias: String?): Array<X509Certificate> = arrayOf(cert)
            override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?): Array<String> = arrayOf("adb")
            override fun getPrivateKey(alias: String?): PrivateKey = keyPair.private
            override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? = null
        }

        val trustAllManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }

        return SSLContext.getInstance("TLSv1.3").apply {
            init(arrayOf<KeyManager>(keyManager), arrayOf<TrustManager>(trustAllManager), SecureRandom())
        }
    }

    /**
     * Generates a valid DER-encoded self-signed X.509 v3 certificate wrapping our RSA-2048 KeyPair.
     */
    fun generateSelfSignedX509Certificate(keyPair: KeyPair): X509Certificate {
        // OID 1.2.840.113549.1.1.11 (sha256WithRSAEncryption) + NULL
        val sigAlgId = derSequence(
            byteArrayOf(0x06, 0x09, 0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x0B),
            byteArrayOf(0x05, 0x00)
        )

        // Version v3: [0] EXPLICIT INTEGER 2
        val version = byteArrayOf(0xA0.toByte(), 0x03, 0x02, 0x01, 0x02)
        // SerialNumber: INTEGER 1
        val serialNumber = byteArrayOf(0x02, 0x01, 0x01)

        // Issuer / Subject: CN=QuestCommander
        val cnBytes = "QuestCommander".toByteArray(Charsets.UTF_8)
        val attrTypeAndValue = derSequence(
            byteArrayOf(0x06, 0x03, 0x55, 0x04, 0x03), // OID 2.5.4.3 (CommonName)
            derTag(0x0C, cnBytes) // UTF8String
        )
        val rdnSet = derTag(0x31, attrTypeAndValue)
        val nameSeq = derSequence(rdnSet)

        // Validity: 2024-01-01 to 2049-12-31
        val notBefore = derTag(0x17, "240101000000Z".toByteArray(Charsets.US_ASCII))
        val notAfter = derTag(0x17, "491231235959Z".toByteArray(Charsets.US_ASCII))
        val validity = derSequence(notBefore, notAfter)

        // SubjectPublicKeyInfo is already DER-encoded in keyPair.public.encoded
        val spki = keyPair.public.encoded

        val tbsCertificate = derSequence(
            version,
            serialNumber,
            sigAlgId,
            nameSeq,
            validity,
            nameSeq,
            spki
        )

        val signer = Signature.getInstance("SHA256withRSA")
        signer.initSign(keyPair.private)
        signer.update(tbsCertificate)
        val signatureBytes = signer.sign()

        // BIT STRING: 0x00 (unused bits) + signatureBytes
        val bitStringPayload = ByteArray(signatureBytes.size + 1)
        bitStringPayload[0] = 0x00
        System.arraycopy(signatureBytes, 0, bitStringPayload, 1, signatureBytes.size)
        val signatureBitString = derTag(0x03, bitStringPayload)

        val certDer = derSequence(tbsCertificate, sigAlgId, signatureBitString)
        val cf = CertificateFactory.getInstance("X.509")
        return cf.generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate
    }

    private fun derSequence(vararg elements: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        for (el in elements) out.write(el)
        return derTag(0x30, out.toByteArray())
    }

    private fun derTag(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        val len = content.size
        if (len < 128) {
            out.write(len)
        } else if (len < 256) {
            out.write(0x81)
            out.write(len)
        } else {
            out.write(0x82)
            out.write((len shr 8) and 0xFF)
            out.write(len and 0xFF)
        }
        out.write(content)
        return out.toByteArray()
    }

    /**
     * Formats the RSA public key according to Android adb standard format.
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
