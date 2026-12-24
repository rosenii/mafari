/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.net.ech

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.BasicConstraints
import org.bouncycastle.asn1.x509.ExtendedKeyUsage
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.GeneralName
import org.bouncycastle.asn1.x509.GeneralNames
import org.bouncycastle.asn1.x509.KeyPurposeId
import org.bouncycastle.asn1.x509.KeyUsage
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Date

/** 每台设备各自的本地 CA：私钥在 AndroidKeyStore 里，不可导出 */
internal object EchCerts {
    private const val ALIAS = "mafari_ech_ca"
    private const val DAY = 86_400_000L
    private val caName = X500Name("CN=Mafari ECH Local CA")

    @Synchronized
    fun ca(context: Context): Pair<PrivateKey, X509Certificate> {
        val file = File(context.filesDir, "ech_ca.der")
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(ALIAS, null) as PrivateKey?
        if (existing != null && file.exists()) {
            val cert = file.inputStream().use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
            return existing to cert as X509Certificate
        }
        val pair = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").run {
            initialize(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .build(),
            )
            generateKeyPair()
        }
        val builder = builder(caName, pair.public, 3650)
            .addExtension(Extension.basicConstraints, true, BasicConstraints(0))
            .addExtension(Extension.keyUsage, true, KeyUsage(KeyUsage.keyCertSign))
        val cert = sign(builder, pair.private)
        file.writeBytes(cert.encoded)
        return pair.private to cert
    }

    /** 这张证书是否由本机 CA 签发（私钥不可导出，只有本地代理能签出来） */
    fun isIssuedByUs(context: Context, der: ByteArray): Boolean = runCatching {
        val cert = CertificateFactory.getInstance("X.509").generateCertificate(der.inputStream())
        cert.verify(ca(context).second.publicKey)
        true
    }.getOrDefault(false)

    fun leaf(context: Context, host: String): Pair<KeyPair, Array<X509Certificate>> {
        val (caKey, caCert) = ca(context)
        val pair = KeyPairGenerator.getInstance("EC").run {
            initialize(ECGenParameterSpec("secp256r1"))
            generateKeyPair()
        }
        val builder = builder(X500Name("CN=Mafari ECH"), pair.public, 365)
            .addExtension(Extension.subjectAlternativeName, false, GeneralNames(GeneralName(GeneralName.dNSName, host)))
            .addExtension(Extension.extendedKeyUsage, false, ExtendedKeyUsage(KeyPurposeId.id_kp_serverAuth))
        return pair to arrayOf(sign(builder, caKey), caCert)
    }

    private fun builder(subject: X500Name, key: PublicKey, days: Int): JcaX509v3CertificateBuilder {
        val now = System.currentTimeMillis()
        return JcaX509v3CertificateBuilder(
            caName, BigInteger(64, SecureRandom()), Date(now - DAY), Date(now + days * DAY), subject, key,
        )
    }

    private fun sign(builder: org.bouncycastle.cert.X509v3CertificateBuilder, key: PrivateKey): X509Certificate =
        JcaX509CertificateConverter().getCertificate(builder.build(JcaContentSignerBuilder("SHA256withECDSA").build(key)))
}
