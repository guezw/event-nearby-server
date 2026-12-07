package ru.eventnearby.db

import org.jetbrains.exposed.sql.ReferenceOption
import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.javatime.timestamp
import java.time.Instant

object Users : Table("users") {
    val id = integer("id").autoIncrement()
    val email = varchar("email", 255).uniqueIndex()
    val displayName = varchar("display_name", 100)
    val avatar = text("avatar").nullable()
    val passwordHash = varchar("password_hash", 60)
    val role = varchar("role", 10).default("USER")
    val isBlocked = bool("is_blocked").default(false)
    val createdAt = timestamp("created_at").clientDefault { Instant.now() }

    override val primaryKey = PrimaryKey(id)
}

object Categories : Table("categories") {
    val id = integer("id").autoIncrement()
    val name = varchar("name", 60).uniqueIndex()
    val colorHex = varchar("color_hex", 7)
    val iconName = varchar("icon_name", 40)

    override val primaryKey = PrimaryKey(id)
}

object Events : Table("events") {
    val id = integer("id").autoIncrement()
    val title = varchar("title", 120)
    val description = text("description")
    val categoryId = integer("category_id")
        .references(Categories.id, onDelete = ReferenceOption.RESTRICT)
    val authorId = integer("author_id")
        .references(Users.id, onDelete = ReferenceOption.RESTRICT)
    val latitude = double("latitude")
    val longitude = double("longitude")
    val status = varchar("status", 10).default("ACTIVE")
    val expiresAt = timestamp("expires_at")
    val moderationReason = varchar("moderation_reason", 255).nullable()
    val createdAt = timestamp("created_at").clientDefault { Instant.now() }

    override val primaryKey = PrimaryKey(id)

    init {
        index(false, status, expiresAt)
        index(false, authorId)
    }
}

object Comments : Table("comments") {
    val id = integer("id").autoIncrement()
    val eventId = integer("event_id").references(Events.id, onDelete = ReferenceOption.CASCADE)
    val authorId = integer("author_id").references(Users.id, onDelete = ReferenceOption.CASCADE)
    val text = text("text")
    val createdAt = timestamp("created_at").clientDefault { Instant.now() }

    override val primaryKey = PrimaryKey(id)
    init { index(false, eventId) }
}

object Favorites : Table("favorites") {
    val id = integer("id").autoIncrement()
    val userId = integer("user_id").references(Users.id, onDelete = ReferenceOption.CASCADE)
    val eventId = integer("event_id").references(Events.id, onDelete = ReferenceOption.CASCADE)
    val createdAt = timestamp("created_at").clientDefault { Instant.now() }

    override val primaryKey = PrimaryKey(id)
    init {
        uniqueIndex(userId, eventId)
        index(false, eventId)
    }
}

object Reports : Table("reports") {
    val id = integer("id").autoIncrement()
    val eventId = integer("event_id").references(Events.id, onDelete = ReferenceOption.CASCADE)
    val reporterId = integer("reporter_id").references(Users.id, onDelete = ReferenceOption.CASCADE)
    val reason = varchar("reason", 40)
    val comment = varchar("comment", 500).nullable()
    val status = varchar("status", 10).default("NEW")
    val createdAt = timestamp("created_at").clientDefault { Instant.now() }

    override val primaryKey = PrimaryKey(id)
    init {
        uniqueIndex(reporterId, eventId)
        index(false, status, createdAt)
    }
}

object SearchHistory : Table("search_history") {
    val id = integer("id").autoIncrement()
    val userId = integer("user_id").references(Users.id, onDelete = ReferenceOption.CASCADE)
    val query = varchar("query", 255)
    val createdAt = timestamp("created_at").clientDefault { Instant.now() }

    override val primaryKey = PrimaryKey(id)
    init { index(false, userId, createdAt) }
}