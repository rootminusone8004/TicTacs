package com.rootminusone8004.tictacs.net

import java.security.SecureRandom

/** The key that names and encrypts one online game. Whoever has it can join. */
object SecretKey {
    const val LENGTH = 6

    /** No 0/O or 1/I, so a key read off a screen is typed right. */
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val random = SecureRandom()

    fun generate(): String = String(CharArray(LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] })

    /** Upper case without surrounding spaces, or null if [text] cannot be a key. */
    fun normalize(text: String): String? =
        text.trim().uppercase().takeIf { key -> key.length == LENGTH && key.all { it in ALPHABET } }
}
