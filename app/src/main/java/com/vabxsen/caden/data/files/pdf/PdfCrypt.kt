package com.vabxsen.caden.data.files.pdf

import java.security.GeneralSecurityException
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The PDF standard security handler, enough to read an encrypted file's strings and streams: RC4 (revisions 2 to
 * 4), AES-128 (revision 4) and AES-256 (revisions 5 and 6), with the user or the owner password. Most "locked"
 * PDFs only restrict printing or copying and open with an empty user password, which is tried when there is no
 * password.
 */
internal class PdfCrypt private constructor(
    private val key: ByteArray,
    private val strings: Method,
    private val streams: Method,
) {
    enum class Method { NONE, RC4, AES_128, AES_256 }

    /** What revisions 2 to 4 derive their key from. */
    class Rc4Params(
        val revision: Int,
        val length: Int,
        val owner: ByteArray,
        val user: ByteArray,
        val permissions: Int,
        val fileId: ByteArray,
        val encryptMetadata: Boolean,
    )

    fun decryptString(data: ByteArray, num: Int, gen: Int): ByteArray = decrypt(data, num, gen, strings)

    fun decryptStream(data: ByteArray, num: Int, gen: Int): ByteArray = decrypt(data, num, gen, streams)

    private fun decrypt(data: ByteArray, num: Int, gen: Int, method: Method): ByteArray = when (method) {
        Method.NONE -> data
        Method.RC4 -> rc4(objectKey(key, num, gen, aes = false), data)
        Method.AES_128 -> aesDecrypt(objectKey(key, num, gen, aes = true), data)
        Method.AES_256 -> aesDecrypt(key, data)
    }

    companion object {
        /** The 32 bytes a short password is padded with (Algorithm 2). */
        val PADDING = intArrayOf(
            0x28, 0xBF, 0x4E, 0x5E, 0x4E, 0x75, 0x8A, 0x41, 0x64, 0x00, 0x4E, 0x56, 0xFF, 0xFA, 0x01, 0x08,
            0x2E, 0x2E, 0x00, 0xB6, 0xD0, 0x68, 0x3E, 0x80, 0x2F, 0x0C, 0xA9, 0xFE, 0x64, 0x53, 0x69, 0x7A,
        ).let { values -> ByteArray(values.size) { values[it].toByte() } }

        private val AES_SALT = byteArrayOf(0x73, 0x41, 0x6C, 0x54) // "sAlT"

        /**
         * The handler for an `/Encrypt` dictionary read through [get], or null if this kind of encryption isn't
         * supported or [password] (null: the empty password) is neither the user nor the owner password.
         */
        fun open(get: (String) -> Any?, fileId: ByteArray, password: String?): PdfCrypt? {
            if ((get("Filter") as? PdfName)?.name != "Standard") return null
            fun int(key: String): Int? = (get(key) as? Number)?.toLong()?.toInt()
            fun bytes(key: String): ByteArray? = (get(key) as? PdfString)?.bytes
            val version = int("V") ?: 0
            val revision = int("R") ?: return null
            val owner = bytes("O") ?: return null
            val user = bytes("U") ?: return null
            val (stringMethod, streamMethod) = when (version) {
                1, 2 -> Method.RC4 to Method.RC4
                4, 5 -> {
                    val filters = get("CF") as? Map<*, *>
                    val strings = filterMethod(filters, (get("StrF") as? PdfName)?.name) ?: return null
                    val streams = filterMethod(filters, (get("StmF") as? PdfName)?.name) ?: return null
                    strings to streams
                }
                else -> return null
            }
            val key = if (revision >= 5) {
                aes256Key(revision, password.orEmpty(), owner, user, bytes("OE"), bytes("UE"))
            } else {
                val length = when {
                    revision == 2 -> 5
                    version == 4 -> 16
                    else -> ((int("Length") ?: 40) / 8).coerceIn(5, 16)
                }
                val params = Rc4Params(
                    revision = revision,
                    length = length,
                    owner = owner,
                    user = user,
                    permissions = int("P") ?: 0,
                    fileId = fileId,
                    encryptMetadata = get("EncryptMetadata") as? Boolean ?: true,
                )
                rc4Key(params, password.orEmpty())
            } ?: return null
            return PdfCrypt(key, stringMethod, streamMethod)
        }

        private fun filterMethod(filters: Map<*, *>?, name: String?): Method? {
            if (name == null || name == "Identity") return Method.NONE
            val filter = filters?.get(name) as? Map<*, *> ?: return null
            return when ((filter["CFM"] as? PdfName)?.name) {
                "V2" -> Method.RC4
                "AESV2" -> Method.AES_128
                "AESV3" -> Method.AES_256
                null, "None" -> Method.NONE
                else -> null
            }
        }

        /** Revisions 2 to 4: the file key for [password] as the user password, else as the owner password. */
        private fun rc4Key(params: Rc4Params, password: String): ByteArray? {
            val padded = padPassword(password)
            fileKey(params, padded).takeIf { isUserKey(params, it) }?.let { return it }
            // The owner password decrypts /O into the padded user password (Algorithm 7).
            val ownerKey = ownerRc4Key(params.revision, params.length, padded)
            var userPassword = params.owner.copyOf(32)
            if (params.revision == 2) {
                userPassword = rc4(ownerKey, userPassword)
            } else {
                for (i in 19 downTo 0) userPassword = rc4(xorKey(ownerKey, i), userPassword)
            }
            return fileKey(params, userPassword).takeIf { isUserKey(params, it) }
        }

        /** Algorithm 2: the file key from a padded user password. */
        fun fileKey(params: Rc4Params, paddedPassword: ByteArray): ByteArray {
            val md5 = MessageDigest.getInstance("MD5")
            md5.update(paddedPassword)
            md5.update(params.owner.copyOf(32))
            val p = params.permissions
            md5.update(byteArrayOf(p.toByte(), (p shr 8).toByte(), (p shr 16).toByte(), (p shr 24).toByte()))
            md5.update(params.fileId)
            if (params.revision >= 4 && !params.encryptMetadata) md5.update(byteArrayOf(-1, -1, -1, -1))
            var hash = md5.digest()
            if (params.revision >= 3) repeat(50) { hash = md5(hash.copyOf(params.length)) }
            return hash.copyOf(params.length)
        }

        /** Algorithm 3, steps a to d: the RC4 key that /O was made with. */
        fun ownerRc4Key(revision: Int, length: Int, paddedOwnerPassword: ByteArray): ByteArray {
            var hash = md5(paddedOwnerPassword)
            if (revision >= 3) repeat(50) { hash = md5(hash) }
            return hash.copyOf(if (revision == 2) 5 else length)
        }

        /** Algorithms 4 and 5: the /U value a file key gives, checked against the file's. */
        private fun isUserKey(params: Rc4Params, key: ByteArray): Boolean {
            val expected = userValue(params.revision, key, params.fileId)
            val compared = if (params.revision == 2) 32 else 16
            if (params.user.size < compared) return false
            return expected.copyOf(compared).contentEquals(params.user.copyOf(compared))
        }

        /** The /U value for [key]: 32 bytes for revision 2, else 16 significant bytes (padded to 32). */
        fun userValue(revision: Int, key: ByteArray, fileId: ByteArray): ByteArray {
            if (revision == 2) return rc4(key, PADDING)
            var value = md5(PADDING + fileId)
            value = rc4(key, value)
            for (i in 1..19) value = rc4(xorKey(key, i), value)
            return value + ByteArray(16)
        }

        /** Revisions 5 and 6 (AES-256): the file key, trying [password] as the owner, then the user password. */
        private fun aes256Key(
            revision: Int,
            password: String,
            owner: ByteArray,
            user: ByteArray,
            ownerKey: ByteArray?,
            userKey: ByteArray?,
        ): ByteArray? {
            if (owner.size < 48 || user.size < 48) return null
            val pw = password.toByteArray(Charsets.UTF_8).let { it.copyOf(minOf(it.size, 127)) }
            val userData = user.copyOf(48)
            if (ownerKey != null &&
                hashR6(revision, pw, owner.copyOfRange(32, 40), userData).contentEquals(owner.copyOf(32))
            ) {
                val intermediate = hashR6(revision, pw, owner.copyOfRange(40, 48), userData)
                return aesCbc(Cipher.DECRYPT_MODE, intermediate, ByteArray(16), ownerKey.copyOf(32))
            }
            if (userKey != null &&
                hashR6(revision, pw, user.copyOfRange(32, 40), ByteArray(0)).contentEquals(user.copyOf(32))
            ) {
                val intermediate = hashR6(revision, pw, user.copyOfRange(40, 48), ByteArray(0))
                return aesCbc(Cipher.DECRYPT_MODE, intermediate, ByteArray(16), userKey.copyOf(32))
            }
            return null
        }

        /** Algorithm 2.B (revision 6), or plain SHA-256 for revision 5. */
        fun hashR6(revision: Int, password: ByteArray, salt: ByteArray, userData: ByteArray): ByteArray {
            var k = MessageDigest.getInstance("SHA-256").digest(password + salt + userData)
            if (revision < 6) return k
            var e = ByteArray(1)
            var round = 0
            while (round < 64 || (e.last().toInt() and 0xFF) > round - 32) {
                val block = password + k + userData
                val k1 = ByteArray(block.size * 64)
                for (i in 0 until 64) block.copyInto(k1, i * block.size)
                e = aesCbc(Cipher.ENCRYPT_MODE, k.copyOf(16), k.copyOfRange(16, 32), k1)
                var sum = 0
                for (i in 0 until 16) sum += e[i].toInt() and 0xFF
                k = MessageDigest.getInstance(
                    when (sum % 3) {
                        0 -> "SHA-256"
                        1 -> "SHA-384"
                        else -> "SHA-512"
                    },
                ).digest(e)
                round++
            }
            return k.copyOf(32)
        }

        /** Algorithm 1: the key for one object's strings and streams. */
        fun objectKey(key: ByteArray, num: Int, gen: Int, aes: Boolean): ByteArray {
            val md5 = MessageDigest.getInstance("MD5")
            md5.update(key)
            md5.update(byteArrayOf(num.toByte(), (num shr 8).toByte(), (num shr 16).toByte(), gen.toByte(), (gen shr 8).toByte()))
            if (aes) md5.update(AES_SALT)
            return md5.digest().copyOf(minOf(key.size + 5, 16))
        }

        /** AES-CBC data as PDFs store it: a 16-byte IV, then the blocks, padded PKCS#7 style. */
        private fun aesDecrypt(key: ByteArray, data: ByteArray): ByteArray {
            if (data.size < 32) return ByteArray(0)
            val blocks = (data.size - 16) / 16 * 16
            val plain = try {
                aesCbc(Cipher.DECRYPT_MODE, key, data.copyOf(16), data.copyOfRange(16, 16 + blocks))
            } catch (_: GeneralSecurityException) {
                return ByteArray(0)
            }
            val pad = plain.lastOrNull()?.toInt()?.and(0xFF) ?: return plain
            val padded = pad in 1..16 && pad <= plain.size &&
                (plain.size - pad until plain.size).all { (plain[it].toInt() and 0xFF) == pad }
            return if (padded) plain.copyOf(plain.size - pad) else plain
        }

        fun aesCbc(mode: Int, key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray {
            val cipher = Cipher.getInstance("AES/CBC/NoPadding")
            cipher.init(mode, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            return cipher.doFinal(data)
        }

        fun padPassword(password: String): ByteArray {
            // PDFDocEncoding is Latin-1 for the characters a password is usually made of.
            val bytes = ByteArray(minOf(password.length, 32)) { i ->
                val c = password[i].code
                (if (c <= 0xFF) c else '?'.code).toByte()
            }
            return bytes + PADDING.copyOf(32 - bytes.size)
        }

        fun rc4(key: ByteArray, data: ByteArray): ByteArray {
            val s = IntArray(256) { it }
            var j = 0
            for (i in 0 until 256) {
                j = (j + s[i] + (key[i % key.size].toInt() and 0xFF)) and 0xFF
                val t = s[i]
                s[i] = s[j]
                s[j] = t
            }
            var i = 0
            j = 0
            val out = ByteArray(data.size)
            for (k in data.indices) {
                i = (i + 1) and 0xFF
                j = (j + s[i]) and 0xFF
                val t = s[i]
                s[i] = s[j]
                s[j] = t
                out[k] = (data[k].toInt() xor s[(s[i] + s[j]) and 0xFF]).toByte()
            }
            return out
        }

        fun md5(data: ByteArray): ByteArray = MessageDigest.getInstance("MD5").digest(data)

        private fun xorKey(key: ByteArray, value: Int): ByteArray = ByteArray(key.size) { (key[it].toInt() xor value).toByte() }
    }
}
