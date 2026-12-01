package dev.tvcleaner

import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.RSAKeyGenParameterSpec

/**
 * Client ADB minimal (TCP) : connexion, authentification RSA et exécution
 * d'une commande shell. Sert à lancer des commandes avec les droits "shell"
 * via le démon adb de la TV elle-même (127.0.0.1:5555).
 */
class AdbClient(private val keyDir: File) : Closeable {

    private class Message(val cmd: Int, val arg0: Int, val arg1: Int, val data: ByteArray)

    private var socket: Socket? = null
    private lateinit var input: DataInputStream
    private lateinit var output: OutputStream
    private var nextLocalId = 1

    /**
     * @param onAuthPrompt appelé quand la TV affiche la fenêtre
     *        "Autoriser le débogage" (clé pas encore connue de la TV).
     */
    fun connect(host: String = "127.0.0.1", port: Int = 5555, onAuthPrompt: () -> Unit = {}) {
        val s = Socket()
        socket = s
        s.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
        s.soTimeout = READ_TIMEOUT_MS
        s.tcpNoDelay = true
        input = DataInputStream(s.getInputStream())
        output = s.getOutputStream()

        val key = loadOrCreateKey()
        send(CNXN, VERSION, MAX_PAYLOAD, "host::\u0000".toByteArray())

        var signatureSent = false
        var publicKeySent = false
        while (true) {
            val m = read()
            when (m.cmd) {
                CNXN -> return
                AUTH -> if (m.arg0 == AUTH_TOKEN) {
                    if (!signatureSent) {
                        signatureSent = true
                        send(AUTH, AUTH_SIGNATURE, 0, sign(key, m.data))
                    } else if (!publicKeySent) {
                        // Signature refusée : la TV ne connaît pas notre clé.
                        publicKeySent = true
                        s.soTimeout = AUTH_PROMPT_TIMEOUT_MS
                        onAuthPrompt()
                        send(AUTH, AUTH_RSAPUBLICKEY, 0, encodePublicKey(key))
                    }
                }
            }
        }
    }

    /** Exécute une commande shell et renvoie sa sortie (stdout + stderr). */
    fun shell(command: String, timeoutMs: Int = SHELL_TIMEOUT_MS): String {
        val s = socket ?: throw IOException("non connecté")
        s.soTimeout = timeoutMs
        val localId = nextLocalId++
        send(OPEN, localId, 0, "shell:$command\u0000".toByteArray())

        val out = ByteArrayOutputStream()
        var remoteId = 0
        while (true) {
            val m = read()
            if (m.arg1 != localId) continue
            when (m.cmd) {
                OKAY -> remoteId = m.arg0
                WRTE -> {
                    remoteId = m.arg0
                    out.write(m.data)
                    send(OKAY, localId, remoteId, EMPTY)
                }
                CLSE -> {
                    send(CLSE, localId, m.arg0, EMPTY)
                    return out.toString("UTF-8")
                }
            }
        }
    }

    override fun close() {
        try {
            socket?.close()
        } catch (_: IOException) {
        }
        socket = null
    }

    private fun send(cmd: Int, arg0: Int, arg1: Int, data: ByteArray) {
        var checksum = 0
        for (b in data) checksum += b.toInt() and 0xFF
        val buf = ByteBuffer.allocate(24 + data.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(cmd).putInt(arg0).putInt(arg1)
        buf.putInt(data.size).putInt(checksum).putInt(cmd.inv())
        buf.put(data)
        output.write(buf.array())
        output.flush()
    }

    private fun read(): Message {
        val header = ByteArray(24)
        input.readFully(header)
        val buf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val cmd = buf.getInt()
        val arg0 = buf.getInt()
        val arg1 = buf.getInt()
        val length = buf.getInt()
        buf.getInt() // checksum, non vérifié
        if (buf.getInt() != cmd.inv()) throw IOException("message ADB invalide")
        if (length < 0 || length > MAX_INCOMING) throw IOException("message ADB trop gros")
        val data = ByteArray(length)
        input.readFully(data)
        return Message(cmd, arg0, arg1, data)
    }

    private fun loadOrCreateKey(): RSAPrivateKey {
        val file = File(keyDir, "adbkey")
        if (file.exists()) {
            try {
                val spec = PKCS8EncodedKeySpec(file.readBytes())
                return KeyFactory.getInstance("RSA").generatePrivate(spec) as RSAPrivateKey
            } catch (_: Exception) {
                // clé illisible : on en régénère une
            }
        }
        val pair = KeyPairGenerator.getInstance("RSA").apply {
            initialize(RSAKeyGenParameterSpec(2048, BigInteger.valueOf(PUBLIC_EXPONENT.toLong())))
        }.generateKeyPair()
        file.writeBytes(pair.private.encoded)
        return pair.private as RSAPrivateKey
    }

    /** Signature PKCS#1 v1.5 du jeton, traité comme un condensat SHA-1. */
    private fun sign(key: RSAPrivateKey, token: ByteArray): ByteArray {
        val padded = ByteArray(KEY_BYTES)
        padded[1] = 0x01
        val tail = SHA1_DIGEST_INFO.size + token.size
        for (i in 2 until KEY_BYTES - tail - 1) padded[i] = 0xFF.toByte()
        SHA1_DIGEST_INFO.copyInto(padded, KEY_BYTES - tail)
        token.copyInto(padded, KEY_BYTES - token.size)
        val sig = BigInteger(1, padded).modPow(key.privateExponent, key.modulus).toByteArray()
        // toByteArray() peut ajouter un octet de signe ou omettre des zéros de tête
        val result = ByteArray(KEY_BYTES)
        val len = minOf(sig.size, KEY_BYTES)
        System.arraycopy(sig, sig.size - len, result, KEY_BYTES - len, len)
        return result
    }

    /** Clé publique au format attendu par adbd (struct RSAPublicKey de mincrypt). */
    private fun encodePublicKey(key: RSAPrivateKey): ByteArray {
        val n = key.modulus
        val r32 = BigInteger.ONE.shiftLeft(32)
        val n0inv = r32.subtract(n.mod(r32).modInverse(r32))
        val rr = BigInteger.ONE.shiftLeft(KEY_BYTES * 16).mod(n)

        val buf = ByteBuffer.allocate(4 + 4 + KEY_BYTES + KEY_BYTES + 4).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(KEY_WORDS)
        buf.putInt(n0inv.toInt())
        putWords(buf, n)
        putWords(buf, rr)
        buf.putInt(PUBLIC_EXPONENT)

        val text = Base64.encodeToString(buf.array(), Base64.NO_WRAP) + " hayate@tv\u0000"
        return text.toByteArray()
    }

    private fun putWords(buf: ByteBuffer, value: BigInteger) {
        var v = value
        repeat(KEY_WORDS) {
            buf.putInt(v.toInt())
            v = v.shiftRight(32)
        }
    }

    private companion object {
        const val CNXN = 0x4e584e43
        const val AUTH = 0x48545541
        const val OPEN = 0x4e45504f
        const val OKAY = 0x59414b4f
        const val CLSE = 0x45534c43
        const val WRTE = 0x45545257

        const val AUTH_TOKEN = 1
        const val AUTH_SIGNATURE = 2
        const val AUTH_RSAPUBLICKEY = 3

        const val VERSION = 0x01000000
        const val MAX_PAYLOAD = 4096
        const val MAX_INCOMING = 1024 * 1024

        const val KEY_BYTES = 256
        const val KEY_WORDS = 64
        const val PUBLIC_EXPONENT = 65537

        const val CONNECT_TIMEOUT_MS = 2000
        const val READ_TIMEOUT_MS = 5000
        const val SHELL_TIMEOUT_MS = 15000
        const val AUTH_PROMPT_TIMEOUT_MS = 60000

        val EMPTY = ByteArray(0)

        val SHA1_DIGEST_INFO = byteArrayOf(
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2B, 0x0E,
            0x03, 0x02, 0x1A, 0x05, 0x00, 0x04, 0x14
        )
    }
}
