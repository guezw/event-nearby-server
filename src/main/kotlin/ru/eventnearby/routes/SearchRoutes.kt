package ru.eventnearby.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import ru.eventnearby.db.SearchHistory
import ru.eventnearby.model.SearchHistoryDto
import ru.eventnearby.plugins.ApiException
import ru.eventnearby.security.requireUser

private const val HISTORY_LIMIT = 20

fun Route.searchRoutes() {

    route("/search/history") {

        get {
            val current = call.requireUser()
            val list = transaction {
                SearchHistory.selectAll()
                    .where { SearchHistory.userId eq current.id }
                    .orderBy(SearchHistory.createdAt to SortOrder.DESC)
                    .limit(10)
                    .map {
                        SearchHistoryDto(
                            id = it[SearchHistory.id],
                            query = it[SearchHistory.query],
                            createdAt = it[SearchHistory.createdAt].toString()
                        )
                    }
            }
            call.respond(list)
        }

        delete("/{id}") {
            val current = call.requireUser()
            val id = call.parameters["id"]?.toIntOrNull()
                ?: throw ApiException(HttpStatusCode.BadRequest, "Некорректный идентификатор")

            val row = transaction {
                SearchHistory.selectAll().where { SearchHistory.id eq id }.singleOrNull()
            } ?: throw ApiException(HttpStatusCode.NotFound, "Запись не найдена")

            if (row[SearchHistory.userId] != current.id) {
                throw ApiException(HttpStatusCode.Forbidden, "Недостаточно прав")
            }

            transaction { SearchHistory.deleteWhere { SearchHistory.id eq id } }
            call.respond(HttpStatusCode.OK, mapOf("status" to "DELETED"))
        }

        delete {
            val current = call.requireUser()
            transaction {
                SearchHistory.deleteWhere { SearchHistory.userId eq current.id }
            }
            call.respond(HttpStatusCode.OK, mapOf("status" to "CLEARED"))
        }
    }
}

internal fun recordSearch(userId: Int, rawQuery: String) {
    val query = rawQuery.trim()
    if (query.length < 2) return

    transaction {
        val existing = SearchHistory.selectAll()
            .where { (SearchHistory.userId eq userId) and (SearchHistory.query eq query) }
            .singleOrNull()
        if (existing != null) {
            SearchHistory.deleteWhere { SearchHistory.id eq existing[SearchHistory.id] }
        }

        SearchHistory.insert {
            it[SearchHistory.userId] = userId
            it[SearchHistory.query] = query
        }

        val ids = SearchHistory.selectAll()
            .where { SearchHistory.userId eq userId }
            .orderBy(SearchHistory.createdAt to SortOrder.DESC)
            .map { it[SearchHistory.id] }

        if (ids.size > HISTORY_LIMIT) {
            SearchHistory.deleteWhere { SearchHistory.id inList ids.drop(HISTORY_LIMIT) }
        }
    }
}