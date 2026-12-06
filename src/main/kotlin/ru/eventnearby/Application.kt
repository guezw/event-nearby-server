package ru.eventnearby

import io.ktor.server.application.Application
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.coroutines.launch
import ru.eventnearby.db.DatabaseFactory
import ru.eventnearby.job.EventArchiver
import ru.eventnearby.plugins.configureCors
import ru.eventnearby.plugins.configureMonitoring
import ru.eventnearby.plugins.configureSerialization
import ru.eventnearby.plugins.configureStatusPages
import ru.eventnearby.routes.adminRoutes
import ru.eventnearby.routes.authRoutes
import ru.eventnearby.routes.categoryRoutes
import ru.eventnearby.routes.commentRoutes
import ru.eventnearby.routes.eventRoutes
import ru.eventnearby.routes.favoriteRoutes
import ru.eventnearby.routes.reportRoutes
import ru.eventnearby.routes.searchRoutes

fun main() {
    embeddedServer(
        Netty,
        port = AppConfig.port,
        host = "0.0.0.0",
        module = Application::module
    ).start(wait = true)
}

fun Application.module() {
    DatabaseFactory.init()
    installAll()
}

internal fun Application.testApp() {
    DatabaseFactory.testDb()
    installAll()
}

internal fun Application.installAll() {
    configureSerialization()
    configureMonitoring()
    configureCors()
    configureStatusPages()

    routing {
        route("/api") {
            authRoutes()
            categoryRoutes()
            eventRoutes()
            commentRoutes()
            favoriteRoutes()
            reportRoutes()
            adminRoutes()
            searchRoutes()
        }
    }

    launch { EventArchiver.run() }
}