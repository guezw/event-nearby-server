package ru.eventnearby.routes

import io.ktor.server.application.call
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import ru.eventnearby.db.Categories
import ru.eventnearby.model.CategoryDto

fun Route.categoryRoutes() {
    route("/categories") {
        get {
            val list = transaction {
                Categories.selectAll().map {
                    CategoryDto(
                        id = it[Categories.id],
                        name = it[Categories.name],
                        colorHex = it[Categories.colorHex],
                        iconName = it[Categories.iconName]
                    )
                }
            }
            call.respond(list)
        }
    }
}