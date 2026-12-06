package ru.eventnearby.db

import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import ru.eventnearby.AppConfig
import ru.eventnearby.model.Role
import ru.eventnearby.security.PasswordHasher

object Seed {

    private val categories = listOf(
        Triple("Угощения и еда", "#F9A825", "food"),
        Triple("Мероприятия", "#7B1FA2", "event"),
        Triple("Ярмарки и распродажи", "#EF6C00", "market"),
        Triple("Происшествия", "#C62828", "warning"),
        Triple("Дороги и городская среда", "#455A64", "road"),
        Triple("Прочее", "#00897B", "other")
    )

    fun run() = transaction {
        if (Categories.selectAll().empty()) {
            categories.forEach { (name, color, icon) ->
                Categories.insert {
                    it[Categories.name] = name
                    it[colorHex] = color
                    it[iconName] = icon
                }
            }
        }

        val adminExists = Users.selectAll()
            .where { Users.email eq AppConfig.adminEmail.lowercase() }
            .any()

        if (!adminExists) {
            Users.insert {
                it[email] = AppConfig.adminEmail.lowercase()
                it[displayName] = "Администратор"
                it[passwordHash] = PasswordHasher.hash(AppConfig.adminPassword)
                it[role] = Role.ADMIN.name
            }
        }
    }
}