package ru.eventnearby.routes

import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import ru.eventnearby.db.Categories
import ru.eventnearby.db.Comments
import ru.eventnearby.db.Events
import ru.eventnearby.db.Favorites
import ru.eventnearby.db.Users
import ru.eventnearby.model.EventDto
import ru.eventnearby.security.CurrentUser
import ru.eventnearby.util.haversine

internal fun List<ResultRow>.toEventDtos(
    current: CurrentUser?,
    lat: Double? = null,
    lon: Double? = null
): List<EventDto> {
    if (isEmpty()) return emptyList()

    val ids = map { it[Events.id] }
    val categoryIds = map { it[Events.categoryId] }.distinct()
    val authorIds = map { it[Events.authorId] }.distinct()

    val categoryNames = transaction {
        Categories.selectAll().where { Categories.id inList categoryIds }
            .associate { it[Categories.id] to it[Categories.name] }
    }
    val authorNames = transaction {
        Users.selectAll().where { Users.id inList authorIds }
            .associate { it[Users.id] to it[Users.displayName] }
    }
    val favoriteIds = if (current == null) emptySet() else transaction {
        Favorites.selectAll()
            .where { (Favorites.userId eq current.id) and (Favorites.eventId inList ids) }
            .map { it[Favorites.eventId] }
            .toSet()
    }
    val commentCounts = transaction {
        Comments.selectAll().where { Comments.eventId inList ids }
            .groupingBy { it[Comments.eventId] }
            .eachCount()
    }

    return map { row ->
        val dto = EventDto(
            id = row[Events.id],
            title = row[Events.title],
            description = row[Events.description],
            categoryId = row[Events.categoryId],
            categoryName = categoryNames[row[Events.categoryId]].orEmpty(),
            latitude = row[Events.latitude],
            longitude = row[Events.longitude],
            status = row[Events.status],
            expiresAt = row[Events.expiresAt].toString(),
            createdAt = row[Events.createdAt].toString(),
            authorId = row[Events.authorId],
            authorName = authorNames[row[Events.authorId]].orEmpty(),
            isFavorite = favoriteIds.contains(row[Events.id]),
            commentCount = commentCounts[row[Events.id]] ?: 0
        )
        if (lat != null && lon != null) {
            dto.copy(distanceMeters = haversine(lat, lon, dto.latitude, dto.longitude).toInt())
        } else {
            dto
        }
    }
}

internal fun loadEventDto(id: Int, current: CurrentUser?): EventDto? {
    val row = transaction {
        Events.selectAll().where { Events.id eq id }.singleOrNull()
    } ?: return null
    return listOf(row).toEventDtos(current).firstOrNull()
}

internal fun requireVisibleEvent(id: Int): ResultRow {
    val row = transaction {
        Events.selectAll().where { Events.id eq id }.singleOrNull()
    } ?: throw ru.eventnearby.plugins.ApiException(
        io.ktor.http.HttpStatusCode.NotFound, "Событие не найдено"
    )
    if (row[Events.status] == "DELETED" || row[Events.status] == "HIDDEN") {
        throw ru.eventnearby.plugins.ApiException(
            io.ktor.http.HttpStatusCode.NotFound, "Событие не найдено"
        )
    }
    return row
}