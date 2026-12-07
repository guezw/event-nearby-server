package ru.eventnearby.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import ru.eventnearby.db.Events
import ru.eventnearby.db.Users
import ru.eventnearby.model.AuthResponse
import ru.eventnearby.model.AvatarRequest
import ru.eventnearby.model.LoginRequest
import ru.eventnearby.model.RegisterRequest
import ru.eventnearby.model.Role
import ru.eventnearby.model.UpdateProfileRequest
import ru.eventnearby.model.UserDto
import ru.eventnearby.plugins.ApiException
import ru.eventnearby.security.JwtService
import ru.eventnearby.security.PasswordHasher
import ru.eventnearby.security.requireUser

private val EMAIL_REGEX = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

fun Route.authRoutes() {
    route("/auth") {

        post("/register") {
            val body = call.receive<RegisterRequest>()
            val email = body.email.trim().lowercase()

            if (!EMAIL_REGEX.matches(email)) {
                throw ApiException(HttpStatusCode.BadRequest, "Некорректный адрес электронной почты")
            }
            if (body.displayName.trim().length !in 2..100) {
                throw ApiException(HttpStatusCode.BadRequest, "Имя должно быть от 2 до 100 символов")
            }
            if (body.password.length < 6) {
                throw ApiException(HttpStatusCode.BadRequest, "Пароль должен быть не короче 6 символов")
            }

            val exists = transaction {
                Users.selectAll().where { Users.email eq email }.any()
            }
            if (exists) {
                throw ApiException(HttpStatusCode.Conflict, "Адрес уже зарегистрирован")
            }

            val id = transaction {
                val stmt = Users.insert {
                    it[Users.email] = email
                    it[displayName] = body.displayName.trim()
                    it[passwordHash] = PasswordHasher.hash(body.password)
                    it[role] = Role.USER.name
                }
                stmt[Users.id]
            }

            val user = loadUserDto(id) ?: throw ApiException(
                HttpStatusCode.InternalServerError, "Не удалось создать пользователя"
            )
            call.respond(
                HttpStatusCode.Created,
                AuthResponse(JwtService.issue(id, user.role), user)
            )
        }

        post("/login") {
            val body = call.receive<LoginRequest>()
            val email = body.email.trim().lowercase()

            val row = transaction {
                Users.selectAll().where { Users.email eq email }.singleOrNull()
            }
            val valid = row != null && PasswordHasher.verify(body.password, row[Users.passwordHash])
            if (!valid) {
                throw ApiException(HttpStatusCode.Unauthorized, "Неверная почта или пароль")
            }
            if (row!![Users.isBlocked]) {
                throw ApiException(HttpStatusCode.Forbidden, "Учётная запись заблокирована")
            }

            val id = row[Users.id]
            val user = loadUserDto(id)!!
            call.respond(AuthResponse(JwtService.issue(id, user.role), user))
        }

        get("/me") {
            val current = call.requireUser()
            val user = loadUserDto(current.id)
                ?: throw ApiException(HttpStatusCode.NotFound, "Пользователь не найден")
            call.respond(user)
        }

        patch("/me") {
            val current = call.requireUser()
            val body = call.receive<UpdateProfileRequest>()

            if (body.displayName != null) {
                val name = body.displayName.trim()
                if (name.length !in 2..100) {
                    throw ApiException(HttpStatusCode.BadRequest, "Имя должно быть от 2 до 100 символов")
                }
                transaction {
                    Users.update({ Users.id eq current.id }) { it[displayName] = name }
                }
            }

            if (body.password != null) {
                if (body.password.length < 6) {
                    throw ApiException(HttpStatusCode.BadRequest, "Пароль должен быть не короче 6 символов")
                }
                transaction {
                    Users.update({ Users.id eq current.id }) {
                        it[passwordHash] = PasswordHasher.hash(body.password)
                    }
                }
            }

            call.respond(loadUserDto(current.id)!!)
        }

        // Фото приходит в Base64 строкой. Лимит 60 000 символов —
        // колонка TEXT в MySQL держит 65 535 байт, нужен запас
        patch("/me/avatar") {
            val current = call.requireUser()
            val body = call.receive<AvatarRequest>()

            if (body.avatar.length !in 100..60_000) {
                throw ApiException(
                    HttpStatusCode.BadRequest,
                    "Некорректный размер изображения"
                )
            }

            transaction {
                Users.update({ Users.id eq current.id }) { it[avatar] = body.avatar }
            }

            call.respond(HttpStatusCode.NoContent)
        }
    }
}

private fun loadUserDto(id: Int): UserDto? = transaction {
    val row = Users.selectAll().where { Users.id eq id }.singleOrNull() ?: return@transaction null
    val count = Events.selectAll().where { Events.authorId eq id }.count().toInt()
    UserDto(
        id = row[Users.id],
        email = row[Users.email],
        displayName = row[Users.displayName],
        role = row[Users.role],
        isBlocked = row[Users.isBlocked],
        createdAt = row[Users.createdAt].toString(),
        eventCount = count,
        avatar = row[Users.avatar]
    )
}