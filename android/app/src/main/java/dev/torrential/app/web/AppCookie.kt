package dev.torrential.app.web

object AppCookie {
    const val NAME = "torrential_app"
    const val PATH = "/"
    const val SECRET_LENGTH = 64

    fun isValidSecret(secret: String): Boolean =
        secret.length == SECRET_LENGTH && secret.all(::isHexDigit)

    fun header(secret: String): String? =
        if (isValidSecret(secret)) "$NAME=$secret; Path=$PATH; HttpOnly; SameSite=Strict" else null

    private fun isHexDigit(character: Char): Boolean =
        character in '0'..'9' || character in 'a'..'f' || character in 'A'..'F'
}
