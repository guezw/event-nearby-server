package ru.eventnearby.db

import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.transactions.transaction
import ru.eventnearby.AppConfig
import java.io.File

object DatabaseFactory {

    fun init() {
        connectTo(AppConfig.dbPath)
        createSchema()
        Seed.run()
    }

    fun connectTo(path: String): Database = Database.connect(
        "jdbc:sqlite:$path?foreign_keys=on&journal_mode=WAL",
        driver = "org.sqlite.JDBC"
    )

    fun testDb(): Database {
        val file = File.createTempFile("event_nearby_test_", ".db").apply { deleteOnExit() }
        val db = connectTo(file.absolutePath)
        createSchema()
        Seed.run()
        return db
    }

    private fun createSchema() = transaction {
        SchemaUtils.create(Users, Categories, Events, Comments, Favorites, Reports, SearchHistory)
    }
}