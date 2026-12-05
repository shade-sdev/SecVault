package repository.creditcard

import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.dao.java.UUIDEntity
import org.jetbrains.exposed.v1.dao.java.UUIDEntityClass
import repository.AuditableTable
import repository.user.User
import repository.user.UsersTable
import java.util.*

object CreditCardTable : AuditableTable(name = "credit_cards") {
    val user = reference("user_id", UsersTable)
    val name = text("name")
    val owner = reference("owner_id", UsersTable)
    val number = text("number")
    val cvc = text("cvc").nullable()
    val pin = text("pin").nullable()
    val expiryDate = text("expiry_date")
    val notes = text("notes").nullable()
    val favorite = bool("favorite").default(false)
    val deleted = bool("deleted").default(false)
}

class CreditCard(id: EntityID<UUID>) : UUIDEntity(id) {
    companion object : UUIDEntityClass<CreditCard>(CreditCardTable)

    var user by User referencedOn CreditCardTable.user
    var name by CreditCardTable.name
    var owner by User referencedOn CreditCardTable.owner
    var number by CreditCardTable.number
    var cvc by CreditCardTable.cvc
    var pin by CreditCardTable.pin
    var expiryDate by CreditCardTable.expiryDate
    var notes by CreditCardTable.notes
    var favorite by CreditCardTable.favorite
    var deleted by CreditCardTable.deleted

    var creationDateTime by CreditCardTable.creationDateTime
    var createdBy by CreditCardTable.createdBy
    var lastUpdateDateTime by CreditCardTable.lastUpdateDateTime
    var lastUpdatedBy by CreditCardTable.lastUpdatedBy
    var version by CreditCardTable.version

}