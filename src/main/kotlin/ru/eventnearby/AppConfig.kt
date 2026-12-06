package ru.eventnearby

object AppConfig {
    val port: Int = System.getenv("PORT")?.toIntOrNull() ?: 8080

    val jwtSecret: String = System.getenv("JWT_SECRET")
        ?: "event-nearby-dev-secret-key-change-me"
    val jwtIssuer: String = "event-nearby"
    val tokenTtlMillis: Long = 7L * 24 * 60 * 60 * 1000

    val dbPath: String = System.getenv("DB_PATH") ?: "event_nearby.db"

    val adminEmail: String = System.getenv("ADMIN_EMAIL") ?: "admin@event.local"
    val adminPassword: String = System.getenv("ADMIN_PASSWORD") ?: "admin12345"

    const val MAX_EVENTS_PER_RESPONSE = 200
    const val MAX_EVENT_DAYS_AHEAD = 30L
    const val BCRYPT_COST = 12
}