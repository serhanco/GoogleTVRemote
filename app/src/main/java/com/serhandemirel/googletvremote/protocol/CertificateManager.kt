package com.serhandemirel.googletvremote.protocol

import android.content.Context
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Date
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Generates, persists, and loads a 2048-bit RSA self-signed client certificate for Android TV
 * Remote Protocol v2 mTLS connections, and creates [SSLContext] instances that accept the TV's
 * self-signed certificate.
 */
class CertificateManager(private val storageDir: File) {

    constructor(context: Context) : this(context.filesDir)

    private val lock = Any()
    private val keystoreFile: File = File(storageDir, KEYSTORE_FILENAME)

    @Volatile
    private var cachedKeyStore: KeyStore? = null

    /**
     * Returns the persisted client [X509Certificate], generating a new 2048-bit RSA keypair and
     * 25-year self-signed X.509 v3 certificate on first launch.
     */
    fun getOrCreateClientCertificate(): X509Certificate {
        val ks = loadOrCreateKeyStore()
        return ks.getCertificate(KEY_ALIAS) as X509Certificate
    }

    /**
     * Builds an mTLS [SSLContext] presenting the client RSA certificate and accepting the TV's
     * self-signed certificate.
     */
    fun createSslContext(): SSLContext {
        val ks = loadOrCreateKeyStore()
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(ks, KEYSTORE_PASSWORD)
        }
        val trustAll = arrayOf<TrustManager>(TrustAllX509TrustManager)
        val sslContext = try {
            SSLContext.getInstance("TLSv1.2")
        } catch (_: Exception) {
            SSLContext.getInstance("TLS")
        }
        sslContext.init(kmf.keyManagers, trustAll, SecureRandom())
        return sslContext
    }

    /**
     * Extracts the peer (TV) [X509Certificate] from a handshaked [SSLSocket].
     */
    fun extractPeerCertificate(sslSocket: SSLSocket): X509Certificate {
        val certs = sslSocket.session.peerCertificates
        return certs.firstOrNull() as? X509Certificate
            ?: throw SSLPeerUnverifiedException("TV did not present an X.509 certificate")
    }

    /**
     * Returns the uppercase colon-separated SHA-256 fingerprint of [cert].
     */
    fun certificateFingerprintSha256(cert: X509Certificate): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
        return digest.joinToString(":") { "%02X".format(it) }
    }

    private fun loadOrCreateKeyStore(): KeyStore {
        cachedKeyStore?.let { return it }
        synchronized(lock) {
            cachedKeyStore?.let { return it }
            if (keystoreFile.exists()) {
                try {
                    val ks = KeyStore.getInstance(KEYSTORE_TYPE)
                    FileInputStream(keystoreFile).use { fis ->
                        ks.load(fis, KEYSTORE_PASSWORD)
                    }
                    if (ks.containsAlias(KEY_ALIAS) && ks.getCertificate(KEY_ALIAS) is X509Certificate) {
                        cachedKeyStore = ks
                        return ks
                    }
                } catch (_: Exception) {
                    // Corrupted keystore; regenerate below.
                    keystoreFile.delete()
                }
            }
            val created = generateAndPersistKeyStore()
            cachedKeyStore = created
            return created
        }
    }

    private fun generateAndPersistKeyStore(): KeyStore {
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }

        val keyPairGenerator = KeyPairGenerator.getInstance("RSA").apply {
            initialize(RSA_KEY_SIZE_BITS, SecureRandom())
        }
        val keyPair = keyPairGenerator.generateKeyPair()

        val now = System.currentTimeMillis()
        val notBefore = Date(now - ONE_DAY_MS)
        val notAfter = Date(now + TWENTY_FIVE_YEARS_MS)
        val serialNumber = BigInteger(128, SecureRandom()).abs()
        val subject = X500Name(SUBJECT_DN)

        val certBuilder = JcaX509v3CertificateBuilder(
            subject,
            serialNumber,
            notBefore,
            notAfter,
            subject,
            keyPair.public
        )
        val signer = JcaContentSignerBuilder(SIGNATURE_ALGORITHM).build(keyPair.private)
        val certificate: X509Certificate =
            JcaX509CertificateConverter().getCertificate(certBuilder.build(signer))

        val ks = KeyStore.getInstance(KEYSTORE_TYPE).apply {
            load(null, null)
            setKeyEntry(KEY_ALIAS, keyPair.private, KEYSTORE_PASSWORD, arrayOf(certificate))
        }

        FileOutputStream(keystoreFile).use { fos ->
            ks.store(fos, KEYSTORE_PASSWORD)
        }
        keystoreFile.setReadable(false, false)
        keystoreFile.setReadable(true, true)
        keystoreFile.setWritable(false, false)
        keystoreFile.setWritable(true, true)
        return ks
    }

    private object TrustAllX509TrustManager : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    companion object {
        private const val KEYSTORE_FILENAME = "googletv_remote_client.p12"
        private const val KEYSTORE_TYPE = "PKCS12"
        private const val KEY_ALIAS = "googletv_remote_client"
        private val KEYSTORE_PASSWORD = "googletv_remote_p12_local".toCharArray()
        private const val RSA_KEY_SIZE_BITS = 2048
        private const val SUBJECT_DN = "CN=GoogleTvRemote, O=Personal, C=TR"
        private const val SIGNATURE_ALGORITHM = "SHA256withRSA"
        private const val ONE_DAY_MS = 24L * 60L * 60L * 1000L
        private const val TWENTY_FIVE_YEARS_MS = 25L * 365L * ONE_DAY_MS
    }
}
