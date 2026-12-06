package ru.eventnearby.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import ru.eventnearby.db.Events
import ru.eventnearby.db.Favorites
import ru.eventnearby.model.Status
import ru.eventnearby.plugins.ApiException
import ru.eventnearby.security.requireUser

fun Route.favoriteRoutes() {

    route("/events/{eventId}/favorite") {

        put {
            val current = call.requireUser()
            val eventId = call.parameters["eventId"]?.toIntOrNull()
                ?: throw ApiException(HttpStatusCode.BadRequest, "Некорректный идентификатор события")
            requireVisibleEvent(eventId)

            transaction {
                val exists = Favorites.selectAll()
                    .where { (Favorites.userId eq current.id) and (Favorites.eventId eq eventId) }
                    .any()
                if (!exists) {
                    Favorites.insert {
                        it[userId] = current.id
                        it[Favorites.eventId] = eventId
                    }
                }
            }
            call.respond(HttpStatusCode.OK, mapOf("isFavorite" to true))
        }

        delete {
            val current = call.requireUser()
            val eventId = call.parameters["eventId"]?.toIntOrNull()
                ?: throw ApiException(HttpStatusCode.BadRequest, "Некорректный идентификатор события")

            transaction {
                Favorites.deleteWhere {
                    (Favorites.userId eq current.id) and (Favorites.eventId eq eventId)
                }
            }
            call.respond(HttpStatusCode.OK, mapOf("isFavorite" to false))
        }
    }

    get("/favorites") {
        val current = call.requireUser()
        val lat: Double? = null
        val lon: Double? = null

        val rows = transaction {
            val eventIds = Favorites.selectAll()
                .where { Favorites.userId eq current.id }
                .orderBy(Favorites.createdAt to SortOrder.DESC)
                .map { it[Favorites.eventId] }

            if (eventIds.isEmpty()) emptyList()
            else Events.selectAll()
                .where { (Events.id inList eventIds) and (Events.status neq Status.DELETED.name) }
                .toList()
                .sortedBy { eventIds.indexOf(it[Events.id]) }
        }

        call.respond(rows.toEventDtos(current, lat, lon))
    }
}