package ru.eventnearby.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import ru.eventnearby.db.Comments
import ru.eventnearby.db.Events
import ru.eventnearby.db.Users
import ru.eventnearby.model.CommentDto
import ru.eventnearby.model.CreateCommentRequest
import ru.eventnearby.plugins.ApiException
import ru.eventnearby.security.requireAuthorOrAdmin
import ru.eventnearby.security.requireUser

fun Route.commentRoutes() {

    route("/events/{eventId}/comments") {

        get {
            val eventId = call.parameters["eventId"]?.toIntOrNull()
                ?: throw ApiException(HttpStatusCode.BadRequest, "Некорректный идентификатор события")
            requireVisibleEvent(eventId)

            val list = transaction {
                val rows = Comments.selectAll()
                    .where { Comments.eventId eq eventId }
                    .orderBy(Comments.createdAt to SortOrder.ASC)
                    .toList()
                val authorIds = rows.map { it[Comments.authorId] }.distinct()
                val names = Users.selectAll().where { Users.id inList authorIds }
                    .associate { it[Users.id] to it[Users.displayName] }

                rows.map {
                    CommentDto(
                        id = it[Comments.id],
                        eventId = it[Comments.eventId],
                        authorId = it[Comments.authorId],
                        authorName = names[it[Comments.authorId]].orEmpty(),
                        text = it[Comments.text],
                        createdAt = it[Comments.createdAt].toString()
                    )
                }
            }
            call.respond(list)
        }

        post {
            val current = call.requireUser()
            val eventId = call.parameters["eventId"]?.toIntOrNull()
                ?: throw ApiException(HttpStatusCode.BadRequest, "Некорректный идентификатор события")
            requireVisibleEvent(eventId)

            val body = call.receive<CreateCommentRequest>()
            val text = body.text.trim()
            if (text.length !in 1..1000) {
                throw ApiException(HttpStatusCode.BadRequest, "Комментарий должен быть от 1 до 1000 символов")
            }

            val id = transaction {
                val stmt = Comments.insert {
                    it[Comments.eventId] = eventId
                    it[authorId] = current.id
                    it[Comments.text] = text
                }
                stmt[Comments.id]
            }

            val created = transaction {
                val row = Comments.selectAll().where { Comments.id eq id }.single()
                val name = Users.selectAll().where { Users.id eq current.id }
                    .single().get(Users.displayName)
                CommentDto(
                    id = row[Comments.id],
                    eventId = row[Comments.eventId],
                    authorId = row[Comments.authorId],
                    authorName = name,
                    text = row[Comments.text],
                    createdAt = row[Comments.createdAt].toString()
                )
            }
            call.respond(HttpStatusCode.Created, created)
        }
    }

    delete("/comments/{id}") {
        val current = call.requireUser()
        val id = call.parameters["id"]?.toIntOrNull()
            ?: throw ApiException(HttpStatusCode.BadRequest, "Некорректный идентификатор")

        val row = transaction {
            Comments.selectAll().where { Comments.id eq id }.singleOrNull()
        } ?: throw ApiException(HttpStatusCode.NotFound, "Комментарий не найден")

        current.requireAuthorOrAdmin(row, Comments.authorId)

        transaction { Comments.deleteWhere { Comments.id eq id } }
        call.respond(HttpStatusCode.OK, mapOf("status" to "DELETED"))
    }
}