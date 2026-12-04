package testutil

import core.AppState
import core.Config
import core.DatabaseFactory
import core.configs.DatabaseConfig
import core.models.Result
import core.security.AuthenticationManager
import core.security.EncryptionMigrationService
import core.security.SecurityContext
import core.security.TwoFactorAuthenticationService
import core.security.YubiKeyProvider
import core.service.VaultMapper
import org.jetbrains.exposed.sql.Database
import org.slf4j.LoggerFactory
import repository.creditcard.impl.CreditCardRepositoryImpl
import repository.note.impl.NoteRepositoryImpl
import repository.password.impl.PasswordRepositoryImpl
import repository.user.impl.UserRepositoryImpl
import java.nio.file.Files
import java.util.*

/**
 * A fresh SQLite vault in a temporary file, with all migrations applied and the real services wired up.
 */
class TestVault(yubiKey: YubiKeyProvider = core.security.YkmanYubiKey()) {

    private val dbFile = Files.createTempFile("secvault-test", ".db").toFile().apply { deleteOnExit() }
    private val log = LoggerFactory.getLogger("test")

    val db: Database = DatabaseFactory.create(
        Config(DatabaseConfig("org.sqlite.JDBC", "jdbc:sqlite:${dbFile.absolutePath}", "", "", 2, true, false, "TRANSACTION_SERIALIZABLE"))
    )

    val users = UserRepositoryImpl(db, log)
    val passwords = PasswordRepositoryImpl(db, log)
    val cards = CreditCardRepositoryImpl(db, log)
    val notes = NoteRepositoryImpl(db, log)
    val appState = AppState()
    val mapper = VaultMapper(appState)
    val migrations = EncryptionMigrationService(db)
    val auth = AuthenticationManager(users, passwords, TwoFactorAuthenticationService(), appState, migrations, log, yubiKey)

    suspend fun createUser(name: String = "tester-${UUID.randomUUID().toString().take(8)}"): UUID {
        val result = users.createUser(name, "$name@example.com", TwoFactorAuthenticationService().generateSecretKey().base32Encoded)
        return (result as Result.Success).data.id
    }

    fun signIn(userId: UUID) {
        appState.clearMasterPassword()
        SecurityContext.setAuthenticatedUser(users.findById(userId))
    }

}
