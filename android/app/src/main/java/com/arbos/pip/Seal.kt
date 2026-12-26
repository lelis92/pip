package com.arbos.pip

import android.util.Base64
import org.json.JSONObject
import java.security.*
import java.security.spec.*
import javax.crypto.*
import javax.crypto.spec.*

/** The same keys and envelopes as the add-on's seal.py. The relay never holds a key. */
object Seal {
  private const val F = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
  fun b64(b: ByteArray): String = Base64.encodeToString(b, F)
  fun unb64(s: String): ByteArray = Base64.decode(s, F)
  fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
  fun random(n: Int) = ByteArray(n).also { SecureRandom().nextBytes(it) }
  fun id() = hex(random(16))
  private fun mac(k: ByteArray, d: ByteArray) = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(k, "HmacSHA256")); doFinal(d) }
  fun derive(secret: ByteArray, label: String, n: Int = 32) = mac(mac("pip/1".toByteArray(), secret), label.toByteArray() + 1).copyOf(n)   // HKDF, one block

  private val HEAD = byteArrayOf(0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x6e, 0x03, 0x21, 0x00)
  fun pair(): KeyPair = KeyPairGenerator.getInstance("XDH").generateKeyPair()   // Android offers X25519 only, and refuses to be told so
  fun public(k: KeyPair) = b64(k.public.encoded.takeLast(32).toByteArray())
  fun agree(mine: KeyPair, theirs: String, link: ByteArray): ByteArray {
    val pub = KeyFactory.getInstance("XDH").generatePublic(X509EncodedKeySpec(HEAD + unb64(theirs)))
    return derive(KeyAgreement.getInstance("XDH").run { init(mine.private); doPhase(pub, true); generateSecret() } + link, "lasting")
  }
}
class Channel(secret: ByteArray) {
  val room = Seal.hex(Seal.derive(secret, "room", 16)); val token = Seal.hex(Seal.derive(secret, "phone token"))
  private val tx = SecretKeySpec(Seal.derive(secret, "phone to agent"), "AES"); private val rx = SecretKeySpec(Seal.derive(secret, "agent to phone"), "AES")
  private fun gcm(mode: Int, k: SecretKey, n: ByteArray, id: String) = Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, k, GCMParameterSpec(128, n)); updateAAD(id.toByteArray()) }
  fun seal(id: String, b: JSONObject): String { val n = Seal.random(12); return Seal.b64(n + gcm(Cipher.ENCRYPT_MODE, tx, n, id).doFinal(b.toString().toByteArray())) }
  fun open(id: String, c: String): JSONObject { val r = Seal.unb64(c); return JSONObject(String(gcm(Cipher.DECRYPT_MODE, rx, r.copyOf(12), id).doFinal(r, 12, r.size - 12))) }
}
