package ru.eventnearby

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import ru.eventnearby.model.AuthResponse
import ru.eventnearby.model.CreateEventRequest
import ru.eventnearby.model.EventDto
import ru.eventnearby.model.RegisterRequest
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.Test
import kotlin.test.assertEquals

class ApiTest {

    @Test
    fun `создание события без токена отклоняется`() = testApplication {
        application { testApp() }
        val api = jsonClient()

        val response = api.post("/api/events") {
            contentType(ContentType.Application.Json)
            setBody(sampleEventRequest("Событие без автора"))
        }

        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun `редактирование чужого события отклоняется без изменения данных`() = testApplication {
        application { testApp() }
        val api = jsonClient()

        val authorToken = api.registerTestUser("anna@mail.ru")
        val otherToken = api.registerTestUser("igor@mail.ru")
        val eventId = api.createTestEvent(authorToken, "Старое название")

        val response = api.patch("/api/events/$eventId") {
            header(HttpHeaders.Authorization, "Bearer $otherToken")
            contentType(ContentType.Application.Json)
            setBody("""{"title":"Подмена"}""")
        }

        assertEquals(HttpStatusCode.Forbidden, response.status)

        val after = api.get("/api/events/$eventId") {
            header(HttpHeaders.Authorization, "Bearer $authorToken")
        }.body<EventDto>()

        assertEquals("Старое название", after.title)
    }

    @Test
    fun `повторное добавление в избранное не создаёт дубликат`() = testApplication {
        application { testApp() }
        val api = jsonClient()

        val token = api.registerTestUser("marina@mail.ru")
        val eventId = api.createTestEvent(token, "Угощения во дворе")

        repeat(2) {
            val response = api.put("/api/events/$eventId/favorite") {
                header(HttpHeaders.Authorization, "Bearer $token")
            }
            assertEquals(HttpStatusCode.OK, response.status)
        }

        val favorites = api.get("/api/favorites") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }.body<List<EventDto>>()

        assertEquals(1, favorites.size)
    }

    @Test
    fun `нельзя пожаловаться на собственное событие`() = testApplication {
        application { testApp() }
        val api = jsonClient()

        val token = api.registerTestUser("petr@mail.ru")
        val eventId = api.createTestEvent(token, "Своё событие")

        val response = api.post("/api/events/$eventId/report") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody("""{"reason":"SPAM"}""")
        }

        assertEquals(HttpStatusCode.BadRequest, response.status)
    }
}

private fun ApplicationTestBuilder.jsonClient(): HttpClient = createClient {
    install(ContentNegotiation) {
        json(Json { ignoreUnknownKeys = true })
    }
}

private fun sampleEventRequest(title: String) = CreateEventRequest(
    title = title,
    description = "Описание события",
    categoryId = 1,
    latitude = 55.7558,
    longitude = 37.6173,
    expiresAt = Instant.now().plus(2, ChronoUnit.HOURS).toString()
)

private suspend fun HttpClient.registerTestUser(
    email: String,
    displayName: String = "Тестовый"
): String {
    val response = post("/api/auth/register") {
        contentType(ContentType.Application.Json)
        setBody(RegisterRequest(email, displayName, "secret12"))
    }
    assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
    return response.body<AuthResponse>().token
}

private suspend fun HttpClient.createTestEvent(token: String, title: String): Int {
    val response = post("/api/events") {
        header(HttpHeaders.Authorization, "Bearer $token")
        contentType(ContentType.Application.Json)
        setBody(sampleEventRequest(title))
    }
    assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
    return response.body<EventDto>().id
}