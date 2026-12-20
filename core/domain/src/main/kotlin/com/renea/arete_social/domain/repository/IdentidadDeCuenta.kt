package com.renea.arete_social.domain.repository

interface IdentidadDeCuenta {
    val isLoaded: Boolean
    val ikPublicBytes: ByteArray
    fun generateAndLoad(): List<String>
    fun loadFromPhrase(words: List<String>, passphrase: String = "")
    fun wipeMemory()
}
