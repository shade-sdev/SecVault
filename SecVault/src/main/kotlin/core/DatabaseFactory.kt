package core

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.v1.core.DatabaseConfig
import org.jetbrains.exposed.v1.core.Slf4jSqlDebugLogger
import org.jetbrains.exposed.v1.jdbc.Database

/**
 * The `DatabaseFactory` object is responsible for creating and configuring the database connection.
 */
object DatabaseFactory {

    /**
     * Creates and configures a database connection using the provided configuration.
     *
     * @param config The configuration object containing database settings.
     * @return The configured `Database` instance.
     */
    fun create(config: Config): Database {
        val dbConfig = config.database

        val hikariConfig = HikariConfig().apply {
            driverClassName = dbConfig.driverClassName
            jdbcUrl = VaultRegistry.resolveJdbcUrl(dbConfig.jdbcUrl)
            username = dbConfig.username
            password = dbConfig.password
            maximumPoolSize = dbConfig.maximumPoolSize
            isAutoCommit = dbConfig.isAutoCommit
            isReadOnly = dbConfig.isReadOnly
            transactionIsolation = dbConfig.transactionIsolation

            if (jdbcUrl.startsWith("jdbc:sqlite:")) {
                // SQLite allows one writer at a time. WAL lets reads continue during a write, and the busy
                // timeout makes a second writer (for example a backup while saving) wait instead of failing
                // with SQLITE_BUSY.
                addDataSourceProperty("journal_mode", "WAL")
                addDataSourceProperty("busy_timeout", "10000")
                addDataSourceProperty("foreign_keys", "true")
            }
        }

        val dataSource = HikariDataSource(hikariConfig)

        Flyway.configure()
            .dataSource(dataSource)
            .locations("classpath:db/migration")
            .load()
            .migrate()

        val exposedDbConfig = DatabaseConfig {
            sqlLogger = Slf4jSqlDebugLogger
            keepLoadedReferencesOutOfTransaction = true
        }

        return Database.connect(datasource = dataSource, databaseConfig = exposedDbConfig)
    }

}