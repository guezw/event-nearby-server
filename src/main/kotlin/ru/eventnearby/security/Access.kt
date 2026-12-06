package ru.eventnearby.security

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import ru.eventnearby.db.Users
import ru.eventnearby.model.Role
import ru.eventnearby.plugins.ApiException

data class CurrentUser(val id: Int, val role: Role) {
    val isAdmin: Boolean get() = role == Role.ADMIN
}

fun ApplicationCall.bearerToken(): String? =
    request.headers[HttpHeaders.Authorization]
        ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
        ?.removePrefix("Bearer ")
        ?.trim()
        ?.takeIf { it.isNotEmpty() }

fun ApplicationCall.userOrNull(): CurrentUser? {
    val token = bearerToken() ?: return null
    val uid = runCatching { JwtService.verifier.verify(token).getClaim("uid").asInt() }
        .getOrNull() ?: return null

    val row = transaction {
        Users.selectAll().where { Users.id eq uid }.singleOrNull()
    } ?: return null

    if (row[Users.isBlocked]) return null
    return CurrentUser(row[Users.id], Role.valueOf(row[Users.role]))
}

fun ApplicationCall.requireUser(): CurrentUser =
    userOrNull() ?: throw ApiException(HttpStatusCode.Unauthorized, "Требуется вход в приложение")

fun CurrentUser.requireAdmin() {
    if (!isAdmin) throw ApiException(HttpStatusCode.Forbidden, "Требуются права администратора")
}

fun CurrentUser.requireAuthorOrAdmin(row: ResultRow, authorColumn: org.jetbrains.exposed.sql.Column<Int>) {
    if (!isAdmin && row[authorColumn] != id) {
        throw ApiException(HttpStatusCode.Forbidden, "Недостаточно прав")
    }
}