package ru.eventnearby.security

import at.favre.lib.crypto.bcrypt.BCrypt
import ru.eventnearby.AppConfig

object PasswordHasher {

    fun hash(raw: String): String =
        BCrypt.withDefaults().hashToString(AppConfig.BCRYPT_COST, raw.toCharArray())

    fun verify(raw: String, hash: String): Boolean =
        BCrypt.verifyer().verify(raw.toCharArray(), hash).verified
}