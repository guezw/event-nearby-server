package ru.eventnearby.job

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import org.slf4j.LoggerFactory
import ru.eventnearby.db.Events
import ru.eventnearby.model.Status
import java.time.Instant

object EventArchiver {

    private val log = LoggerFactory.getLogger(EventArchiver::class.java)

    suspend fun run() {
        while (currentCoroutineContext().isActive) {
            try {
                val archived = transaction {
                    Events.update({
                        (Events.status eq Status.ACTIVE.name) and
                            (Events.expiresAt less Instant.now())
                    }) {
                        it[status] = Status.ARCHIVED.name
                    }
                }
                if (archived > 0) {
                    log.info("В архив переведено событий: $archived")
                }
            } catch (e: Exception) {
                log.error("Ошибка архивации", e)
            }
            delay(60_000)
        }
    }
}