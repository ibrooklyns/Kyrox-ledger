package com.kyrox.ledger

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.time.LocalDate

/**
 * Offline Pro licenses. A key is `KLP-` + Base32(payload + signature), grouped in fives.
 *
 * Payload v1: version(1) | deviceHash(10) | issuedDay(4, epoch days, big endian) | nameLen(1) | name (UTF-8, ≤ 24 bytes).
 * Signature: ECDSA P-256 / SHA-256 over the payload, raw r||s (64 bytes). Only the public key ships in the app;
 * keys are made with tools/keygen (private key kept by the developer, never in the repo or APK).
 */
object License {
    const val VERSION: Byte = 1
    const val HASH_LEN = 10
    const val NAME_MAX = 24
    private const val SIG_LEN = 64
    private const val PREFIX = "KLP"

    /** The developer's public key (X.509 SubjectPublicKeyInfo, Base64). Replace if you run `keygen.py init` again. */
    private const val PUBLIC_KEY_B64 =
        "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEwB9RFvRn1ArJQbNTVjsvk26oZW5CcNb7GmxAYIriqvUyqEUg2FhmKVcxJBSls4JgRjXmbGuJ+wRLJ0G91j3rZQ=="

    val publicKey: PublicKey by lazy { decodePublicKey(PUBLIC_KEY_B64) }

    data class Info(val name: String, val issued: LocalDate)

    sealed interface Check {
        data class Valid(val info: Info) : Check
        data object Invalid : Check
        data object OtherDevice : Check
    }

    // ---- device ---------------------------------------------------------------------------

    @SuppressLint("HardwareIds")
    fun deviceHash(context: Context): ByteArray {
        val id = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: ""
        return hashOf(id)
    }

    fun hashOf(androidId: String): ByteArray =
        MessageDigest.getInstance("SHA-256")
            .digest("kyroxledger|$androidId".toByteArray(Charsets.UTF_8))
            .copyOf(HASH_LEN)

    /** The code a user sends to get a key, e.g. ABCD-EFGH-JKLM-NPQR. */
    fun deviceCode(hash: ByteArray): String = Base32.encode(hash).chunked(4).joinToString("-")

    fun deviceCode(context: Context): String = deviceCode(deviceHash(context))

    // ---- keys -----------------------------------------------------------------------------

    /** Checks [key] against this device's [deviceHash] and the [pub] key. Never throws. */
    fun check(key: String, deviceHash: ByteArray, pub: PublicKey = publicKey): Check = runCatching {
        val body = normalize(key)
        val bytes = Base32.decode(body) ?: return Check.Invalid
        if (bytes.size < 1 + HASH_LEN + 4 + 1 + SIG_LEN) return Check.Invalid
        val payload = bytes.copyOfRange(0, bytes.size - SIG_LEN)
        val sig = bytes.copyOfRange(bytes.size - SIG_LEN, bytes.size)
        if (payload[0] != VERSION) return Check.Invalid
        val nameLen = payload[1 + HASH_LEN + 4].toInt() and 0xFF
        if (nameLen > NAME_MAX || payload.size != 1 + HASH_LEN + 4 + 1 + nameLen) return Check.Invalid
        val verifier = Signature.getInstance("SHA256withECDSA")
        verifier.initVerify(pub)
        verifier.update(payload)
        if (!verifier.verify(rawToDer(sig))) return Check.Invalid
        val hash = payload.copyOfRange(1, 1 + HASH_LEN)
        if (!MessageDigest.isEqual(hash, deviceHash)) return Check.OtherDevice
        var day = 0L
        for (i in 0 until 4) day = (day shl 8) or (payload[1 + HASH_LEN + i].toLong() and 0xFF)
        val name = String(payload, 1 + HASH_LEN + 5, nameLen, Charsets.UTF_8)
        Check.Valid(Info(name, LocalDate.ofEpochDay(day)))
    }.getOrElse { Check.Invalid }

    /** Uppercase, no spaces or dashes, no `KLP` prefix. The body always starts with 'A' (version 1), so the prefix is unambiguous. */
    fun normalize(key: String): String {
        val s = key.uppercase().filter { it.isLetterOrDigit() }
        return if (s.startsWith(PREFIX)) s.substring(PREFIX.length) else s
    }

    /** Builds the key text from a payload and a raw signature (used by tests; the real generator is tools/keygen). */
    fun format(payload: ByteArray, rawSig: ByteArray): String =
        "$PREFIX-" + Base32.encode(payload + rawSig).chunked(5).joinToString("-")

    fun payload(deviceHash: ByteArray, issuedDay: Long, name: String): ByteArray {
        val n = name.toByteArray(Charsets.UTF_8).let { if (it.size > NAME_MAX) it.copyOf(NAME_MAX) else it }
        val out = ByteArray(1 + HASH_LEN + 4 + 1 + n.size)
        out[0] = VERSION
        deviceHash.copyInto(out, 1, 0, HASH_LEN)
        for (i in 0 until 4) out[1 + HASH_LEN + i] = (issuedDay shr (8 * (3 - i))).toByte()
        out[1 + HASH_LEN + 4] = n.size.toByte()
        n.copyInto(out, 1 + HASH_LEN + 5)
        return out
    }

    fun decodePublicKey(b64: String): PublicKey =
        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(java.util.Base64.getDecoder().decode(b64)))

    // ---- signature encoding (raw r||s <-> ASN.1 DER) ---------------------------------------

    fun rawToDer(raw: ByteArray): ByteArray {
        require(raw.size == SIG_LEN)
        fun int(part: ByteArray): ByteArray {
            var i = 0
            while (i < part.size - 1 && part[i] == 0.toByte()) i++
            var v = part.copyOfRange(i, part.size)
            if (v[0].toInt() and 0x80 != 0) v = byteArrayOf(0) + v
            return byteArrayOf(0x02, v.size.toByte()) + v
        }
        val body = int(raw.copyOfRange(0, 32)) + int(raw.copyOfRange(32, 64))
        return byteArrayOf(0x30, body.size.toByte()) + body
    }

    fun derToRaw(der: ByteArray): ByteArray {
        var i = 2
        fun next(): ByteArray {
            require(der[i] == 0x02.toByte())
            val len = der[i + 1].toInt()
            val v = der.copyOfRange(i + 2, i + 2 + len)
            i += 2 + len
            val trimmed = if (v.size > 32) v.copyOfRange(v.size - 32, v.size) else v
            return ByteArray(32 - trimmed.size) + trimmed
        }
        return next() + next()
    }
}

/** RFC 4648 Base32, no padding. */
object Base32 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun encode(data: ByteArray): String {
        val sb = StringBuilder()
        var buffer = 0
        var bits = 0
        for (b in data) {
            buffer = ((buffer shl 8) or (b.toInt() and 0xFF)) and 0xFFFF
            bits += 8
            while (bits >= 5) {
                sb.append(ALPHABET[(buffer shr (bits - 5)) and 31])
                bits -= 5
            }
        }
        if (bits > 0) sb.append(ALPHABET[(buffer shl (5 - bits)) and 31])
        return sb.toString()
    }

    /** Null on any character outside the alphabet. */
    fun decode(text: String): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        var buffer = 0
        var bits = 0
        for (c in text) {
            val v = ALPHABET.indexOf(c)
            if (v < 0) return null
            buffer = ((buffer shl 5) or v) and 0xFFFF
            bits += 5
            if (bits >= 8) {
                out.write((buffer shr (bits - 8)) and 0xFF)
                bits -= 8
            }
        }
        return out.toByteArray()
    }
}
