package ru.eventnearby.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.route
import org.jetbrains.exposed.sql.Op
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.or
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import ru.eventnearby.db.Events
import ru.eventnearby.db.Reports
import ru.eventnearby.db.Users
import ru.eventnearby.dto.BlockUserResponse
import ru.eventnearby.model.AdminUserDto
import ru.eventnearby.model.BlockUserRequest
import ru.eventnearby.model.ReportDto
import ru.eventnearby.model.ReportStatus
import ru.eventnearby.model.Status
import ru.eventnearby.model.UpdateEventStatusRequest
import ru.eventnearby.model.UpdateReportRequest
import ru.eventnearby.plugins.ApiException
import ru.eventnearby.security.requireAdmin
import ru.eventnearby.security.requireUser

private val EVENT_STATUSES = setOf(
    Status.ACTIVE.name, Status.ARCHIVED.name, Status.HIDDEN.name
)

fun Route.adminRoutes() {
    route("/admin") {

        get("/events") {
            val current = call.requireUser()
            current.requireAdmin()

            val params = call.request.queryParameters
            val status = params["status"]?.uppercase()
            val categoryId = params["category"]?.toIntOrNull()
            val query = params["q"]?.trim().orEmpty()

            val rows = transaction {
                Events.selectAll().where {
                    (if (status != null && status in EVENT_STATUSES) Events.status eq status else Op.TRUE) and
                            (if (categoryId != null) Events.categoryId eq categoryId else Op.TRUE) and
                            (if (query.length >= 2)
                                (Events.title like "%$query%") or (Events.description like "%$query%")
                            else Op.TRUE)
                }.orderBy(Events.createdAt to SortOrder.DESC).toList()
            }
            call.respond(rows.toEventDtos(current))
        }

        patch("/events/{id}/status") {
            val current = call.requireUser()
            current.requireAdmin()

            val id = call.parameters["id"]?.toIntOrNull()
                ?: throw ApiException(HttpStatusCode.BadRequest, "Некорректный идентификатор")
            val body = call.receive<UpdateEventStatusRequest>()
            val newStatus = body.status.trim().uppercase()

            if (newStatus !in EVENT_STATUSES) {
                throw ApiException(HttpStatusCode.BadRequest, "Недопустимый статус события")
            }
            if (newStatus == Status.HIDDEN.name && body.reason.isNullOrBlank()) {
                throw ApiException(HttpStatusCode.BadRequest, "Укажите причину скрытия")
            }

            val row = transaction {
                Events.selectAll().where { Events.id eq id }.singleOrNull()
            } ?: throw ApiException(HttpStatusCode.NotFound, "Событие не найдено")

            // DELETED ставится только автором при удалении своего события.
            // Администратор скрывает через HIDDEN, поэтому этот путь его не касается
            if (row[Events.status] == Status.DELETED.name) {
                throw ApiException(
                    HttpStatusCode.Conflict,
                    "Событие удалено автором безвозвратно — восстановить его нельзя"
                )
            }
            if (newStatus == Status.ACTIVE.name &&
                row[Events.expiresAt].isBefore(java.time.Instant.now())
            ) {
                throw ApiException(
                    HttpStatusCode.Conflict,
                    "Срок актуальности истёк, восстановить событие нельзя"
                )
            }

            transaction {
                Events.update({ Events.id eq id }) {
                    it[status] = newStatus
                    it[moderationReason] =
                        if (newStatus == Status.HIDDEN.name) body.reason?.trim() else null
                }
            }

            val dto = loadEventDto(id, current)
                ?: throw ApiException(HttpStatusCode.NotFound, "Событие не найдено после обновления")
            call.respond(dto)
        }

        get("/reports") {
            val current = call.requireUser()
            current.requireAdmin()

            val status = call.request.queryParameters["status"]?.uppercase()
            val list = transaction {
                val rows = Reports.selectAll().where {
                    if (status != null) Reports.status eq status else Op.TRUE
                }.orderBy(Reports.createdAt to SortOrder.DESC).toList()

                val reporterIds = rows.map { it[Reports.reporterId] }.distinct()
                val reporterNames = Users.selectAll().where { Users.id inList reporterIds }
                    .associate { it[Users.id] to it[Users.displayName] }
                val eventTitles = Events.selectAll()
                    .where { Events.id inList rows.map { it[Reports.eventId] }.distinct() }
                    .associate { it[Events.id] to it[Events.title] }

                rows.map {
                    ReportDto(
                        id = it[Reports.id],
                        eventId = it[Reports.eventId],
                        eventTitle = eventTitles[it[Reports.eventId]].orEmpty(),
                        reporterId = it[Reports.reporterId],
                        reporterName = reporterNames[it[Reports.reporterId]].orEmpty(),
                        reason = it[Reports.reason],
                        comment = it[Reports.comment],
                        status = it[Reports.status],
                        createdAt = it[Reports.createdAt].toString()
                    )
                }
            }
            call.respond(list)
        }

        patch("/reports/{id}") {
            val current = call.requireUser()
            current.requireAdmin()

            val id = call.parameters["id"]?.toIntOrNull()
                ?: throw ApiException(HttpStatusCode.BadRequest, "Некорректный идентификатор")
            val body = call.receive<UpdateReportRequest>()
            val newStatus = body.status.trim().uppercase()

            if (newStatus !in setOf(ReportStatus.RESOLVED.name, ReportStatus.REJECTED.name)) {
                throw ApiException(HttpStatusCode.BadRequest, "Недопустимый статус жалобы")
            }

            val exists = transaction {
                Reports.selectAll().where { Reports.id eq id }.any()
            }
            if (!exists) throw ApiException(HttpStatusCode.NotFound, "Жалоба не найдена")

            transaction {
                Reports.update({ Reports.id eq id }) { it[status] = newStatus }
            }
            call.respond(HttpStatusCode.OK, mapOf("status" to newStatus))
        }

        get("/users") {
            val current = call.requireUser()
            current.requireAdmin()

            val list = transaction {
                val users = Users.selectAll().orderBy(Users.createdAt to SortOrder.DESC).toList()
                val eventCounts = Events.selectAll()
                    .groupingBy { it[Events.authorId] }.eachCount()
                val reportCounts = Reports.selectAll()
                    .groupingBy { it[Reports.reporterId] }.eachCount()

                users.map {
                    AdminUserDto(
                        id = it[Users.id],
                        email = it[Users.email],
                        displayName = it[Users.displayName],
                        role = it[Users.role],
                        isBlocked = it[Users.isBlocked],
                        createdAt = it[Users.createdAt].toString(),
                        eventCount = eventCounts[it[Users.id]] ?: 0,
                        reportCount = reportCounts[it[Users.id]] ?: 0
                    )
                }
            }
            call.respond(list)
        }

        patch("/users/{id}/block") {
            val current = call.requireUser()
            current.requireAdmin()

            val id = call.parameters["id"]?.toIntOrNull()
                ?: throw ApiException(HttpStatusCode.BadRequest, "Некорректный идентификатор")
            val body = call.receive<BlockUserRequest>()

            if (id == current.id) {
                throw ApiException(HttpStatusCode.BadRequest, "Нельзя заблокировать собственную учётную запись")
            }
            val exists = transaction {
                Users.selectAll().where { Users.id eq id }.any()
            }
            if (!exists) throw ApiException(HttpStatusCode.NotFound, "Пользователь не найден")

            transaction {
                Users.update({ Users.id eq id }) { it[isBlocked] = body.blocked }
            }
            call.respond(HttpStatusCode.OK, BlockUserResponse(id = id, isBlocked = body.blocked))
        }
    }
}