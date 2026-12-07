package ru.eventnearby.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import ru.eventnearby.db.Events
import ru.eventnearby.db.Reports
import ru.eventnearby.dto.ReportCreatedResponse
import ru.eventnearby.model.CreateReportRequest
import ru.eventnearby.model.ReportReason
import ru.eventnearby.model.ReportStatus
import ru.eventnearby.plugins.ApiException
import ru.eventnearby.security.requireUser

private val REASONS = ReportReason.entries.map { it.name }.toSet()

fun Route.reportRoutes() {

    post("/events/{eventId}/report") {
        val current = call.requireUser()
        val eventId = call.parameters["eventId"]?.toIntOrNull()
            ?: throw ApiException(HttpStatusCode.BadRequest, "Некорректный идентификатор события")

        val eventRow = requireVisibleEvent(eventId)
        if (eventRow[Events.authorId] == current.id) {
            throw ApiException(HttpStatusCode.BadRequest, "Нельзя пожаловаться на собственное событие")
        }

        val body = call.receive<CreateReportRequest>()
        val reason = body.reason.trim().uppercase()
        if (reason !in REASONS) {
            throw ApiException(HttpStatusCode.BadRequest, "Неизвестная причина жалобы")
        }
        if (reason == ReportReason.OTHER.name && body.comment.isNullOrBlank()) {
            throw ApiException(HttpStatusCode.BadRequest, "Для причины «Другое» нужно пояснение")
        }
        body.comment?.let {
            if (it.length > 500) {
                throw ApiException(HttpStatusCode.BadRequest, "Пояснение длиннее 500 символов")
            }
        }

        val duplicate = transaction {
            Reports.selectAll().where {
                (Reports.reporterId eq current.id) and (Reports.eventId eq eventId)
            }.any()
        }
        if (duplicate) {
            throw ApiException(HttpStatusCode.Conflict, "Жалоба на это событие уже отправлена")
        }

        val id = transaction {
            val stmt = Reports.insert {
                it[Reports.eventId] = eventId
                it[reporterId] = current.id
                it[Reports.reason] = reason
                it[comment] = body.comment?.trim()
                it[status] = ReportStatus.NEW.name
            }
            stmt[Reports.id]
        }

        call.respond(
            HttpStatusCode.Created,
            ReportCreatedResponse(id = id, status = ReportStatus.NEW.name)
        )    }
}