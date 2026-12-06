package ru.eventnearby.security

import com.auth0.jwt.JWT
import com.auth0.jwt.JWTVerifier
import com.auth0.jwt.algorithms.Algorithm
import ru.eventnearby.AppConfig
import java.util.Date

object JwtService {

    private val algorithm = Algorithm.HMAC256(AppConfig.jwtSecret)

    val verifier: JWTVerifier = JWT.require(algorithm)
        .withIssuer(AppConfig.jwtIssuer)
        .build()

    fun issue(userId: Int, role: String): String =
        JWT.create()
            .withIssuer(AppConfig.jwtIssuer)
            .withClaim("uid", userId)
            .withClaim("role", role)
            .withExpiresAt(Date(System.currentTimeMillis() + AppConfig.tokenTtlMillis))
            .sign(algorithm)
}