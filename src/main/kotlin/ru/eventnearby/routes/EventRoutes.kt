package ru.eventnearby.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import org.jetbrains.exposed.sql.Op
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.or
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import ru.eventnearby.AppConfig
import ru.eventnearby.db.Categories
import ru.eventnearby.db.Events
import ru.eventnearby.model.CreateEventRequest
import ru.eventnearby.model.Status
import ru.eventnearby.model.UpdateEventRequest
import ru.eventnearby.plugins.ApiException
import ru.eventnearby.security.requireAuthorOrAdmin
import ru.eventnearby.security.requireUser
import ru.eventnearby.security.userOrNull
import java.time.Instant
import java.time.temporal.ChronoUnit

fun Route.eventRoutes() {
    route("/events") {

        get {
            val current = call.userOrNull()
            val params = call.request.queryParameters

            val lat = params["lat"]?.toDoubleOrNull()
            val lon = params["lon"]?.toDoubleOrNull()
            val radiusKm = params["radius"]?.toDoubleOrNull()?.coerceIn(0.1, 50.0) ?: 5.0
            val categories = params["categories"]
                ?.split(",")?.mapNotNull { it.trim().toIntOrNull() } ?: emptyList()
            val query = params["q"]?.trim().orEmpty()

            val now = Instant.now()

            val rows = transaction {
                Events.selectAll().where {
                    (Events.status eq Status.ACTIVE.name) and
                            (Events.expiresAt greater now) and
                            (if (categories.isNotEmpty()) Events.categoryId inList categories else Op.TRUE) and
                            (if (query.length >= 2)
                                (Events.title like "%$query%") or (Events.description like "%$query%")
                            else Op.TRUE)
                }.toList()
            }

            val maxDistance = (radiusKm * 1000).toInt()
            val result = rows.toEventDtos(current, lat, lon)
                .filter { dto -> dto.distanceMeters?.let { it <= maxDistance } ?: true }
                .sortedBy { dto -> dto.distanceMeters ?: Int.MAX_VALUE }
                .take(AppConfig.MAX_EVENTS_PER_RESPONSE)

            if (current != null && query.length >= 2) {
                recordSearch(current.id, query)
            }

            call.respond(result)
        }

        get("/{id}") {
            val current = call.userOrNull()
            val id = call.parameters["id"]?.toIntOrNull()
                ?: throw ApiException(HttpStatusCode.BadRequest, "Некорректный идентификатор")
            val dto = loadEventDto(id, current)
                ?: throw ApiException(HttpStatusCode.NotFound, "Событие не найдено")
            call.respond(dto)
        }

        post {
            val current = call.requireUser()
            val body = call.receive<CreateEventRequest>()

            val title = body.title.trim()
            if (title.length !in 3..120) {
                throw ApiException(HttpStatusCode.BadRequest, "Заголовок должен быть от 3 до 120 символов")
            }
            if (body.description.isBlank()) {
                throw ApiException(HttpStatusCode.BadRequest, "Описание не может быть пустым")
            }
            if (body.latitude !in -90.0..90.0 || body.longitude !in -180.0..180.0) {
                throw ApiException(HttpStatusCode.BadRequest, "Некорректные координаты")
            }

            val categoryExists = transaction {
                Categories.selectAll().where { Categories.id eq body.categoryId }.any()
            }
            if (!categoryExists) {
                throw ApiException(HttpStatusCode.BadRequest, "Категория не найдена")
            }

            val expiresAt = runCatching { Instant.parse(body.expiresAt) }
                .getOrElse { throw ApiException(HttpStatusCode.BadRequest, "Некорректный формат срока") }

            val now = Instant.now()
            if (expiresAt.isBefore(now)) {
                throw ApiException(HttpStatusCode.BadRequest, "Срок актуальности уже истёк")
            }
            if (expiresAt.isAfter(now.plus(AppConfig.MAX_EVENT_DAYS_AHEAD, ChronoUnit.DAYS))) {
                throw ApiException(HttpStatusCode.BadRequest, "Срок актуальности слишком далёкий")
            }

            val id = transaction {
                val stmt = Events.insert {
                    it[Events.title] = title
                    it[description] = body.description.trim()
                    it[categoryId] = body.categoryId
                    it[authorId] = current.id
                    it[latitude] = body.latitude
                    it[longitude] = body.longitude
                    it[status] = Status.ACTIVE.name
                    it[Events.expiresAt] = expiresAt
                }
                stmt[Events.id]
            }

            call.respond(HttpStatusCode.Created, loadEventDto(id, current)!!)
        }

        patch("/{id}") {
            val current = call.requireUser()
            val id = call.parameters["id"]?.toIntOrNull()
                ?: throw ApiException(HttpStatusCode.BadRequest, "Некорректный идентификатор")
            val body = call.receive<UpdateEventRequest>()

            val row = transaction {
                Events.selectAll().where { Events.id eq id }.singleOrNull()
            } ?: throw ApiException(HttpStatusCode.NotFound, "Событие не найдено")

            current.requireAuthorOrAdmin(row, Events.authorId)

            if (row[Events.status] == Status.DELETED.name) {
                throw ApiException(HttpStatusCode.Conflict, "Событие удалено")
            }

            body.title?.let {
                if (it.trim().length !in 3..120) {
                    throw ApiException(HttpStatusCode.BadRequest, "Заголовок должен быть от 3 до 120 символов")
                }
            }
            body.description?.let {
                if (it.isBlank()) {
                    throw ApiException(HttpStatusCode.BadRequest, "Описание не может быть пустым")
                }
            }

            val newExpires = body.expiresAt?.let { raw ->
                val instant = runCatching { Instant.parse(raw) }
                    .getOrElse { throw ApiException(HttpStatusCode.BadRequest, "Некорректный формат срока") }
                if (instant.isBefore(Instant.now())) {
                    throw ApiException(HttpStatusCode.BadRequest, "Срок актуальности уже истёк")
                }
                instant
            }

            body.categoryId?.let { cid ->
                val exists = transaction {
                    Categories.selectAll().where { Categories.id eq cid }.any()
                }
                if (!exists) throw ApiException(HttpStatusCode.BadRequest, "Категория не найдена")
            }

            transaction {
                Events.update({ Events.id eq id }) {
                    body.title?.let { t -> it[title] = t.trim() }
                    body.description?.let { d -> it[description] = d.trim() }
                    body.categoryId?.let { c -> it[categoryId] = c }
                    newExpires?.let { e -> it[expiresAt] = e }
                }
            }

            call.respond(loadEventDto(id, current)!!)
        }

        delete("/{id}") {
            val current = call.requireUser()
            val id = call.parameters["id"]?.toIntOrNull()
                ?: throw ApiException(HttpStatusCode.BadRequest, "Некорректный идентификатор")

            val row = transaction {
                Events.selectAll().where { Events.id eq id }.singleOrNull()
            } ?: throw ApiException(HttpStatusCode.NotFound, "Событие не найдено")

            current.requireAuthorOrAdmin(row, Events.authorId)

            // Автор удаляет своё событие безвозвратно.
            // Администратор чужое событие не удаляет, а скрывает:
            // DELETED означает решение автора и обратной силы не имеет
            val isAuthor = row[Events.authorId] == current.id

            transaction {
                Events.update({ Events.id eq id }) {
                    if (isAuthor) {
                        it[status] = Status.DELETED.name
                    } else {
                        it[status] = Status.HIDDEN.name
                        it[moderationReason] = "Скрыто администратором"
                    }
                }
            }

            call.respond(
                HttpStatusCode.OK,
                mapOf("status" to if (isAuthor) Status.DELETED.name else Status.HIDDEN.name)
            )
        }
    }
}