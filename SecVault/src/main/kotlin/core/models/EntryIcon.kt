package core.models

/**
 * Icons a login can show instead of its first letter.
 *
 * @property key Stored value (encrypted with the login).
 * @property kdbx Name of the closest KeePass built-in icon (kotpass `PredefinedIcon`), used for KDBX import/export.
 */
enum class EntryIcon(val key: String, val label: String, val kdbx: String) {
    KEY("key", "Key", "Key"),
    WEB("web", "Website", "World"),
    EMAIL("email", "Email", "Email"),
    CHAT("chat", "Chat", "UserCommunication"),
    BANK("bank", "Bank", "HomeBanking"),
    MONEY("money", "Money", "Money"),
    SHOP("shop", "Shopping", "WorldStar"),
    SERVER("server", "Server", "NetworkServer"),
    TERMINAL("terminal", "Terminal", "Console"),
    SSH("ssh", "SSH key", "TerminalEncrypted"),
    WIFI("wifi", "Wi-Fi", "IRCommunication"),
    SETTINGS("settings", "Settings", "Settings"),
    DISK("disk", "Disk", "Disk"),
    COMPUTER("computer", "Computer", "Monitor"),
    PHONE("phone", "Phone", "BlackBerry"),
    GAME("game", "Game", "Parts"),
    IDENTITY("identity", "Identity", "Identity"),
    ACCOUNT("account", "Account", "UserKey"),
    CERTIFICATE("certificate", "Certificate", "Certificate"),
    LOCK("lock", "Lock", "PaperLocked"),
    NOTE("note", "Note", "Note"),
    BOOK("book", "Book", "Book"),
    TOOL("tool", "Tool", "Tool"),
    HOME("home", "Home", "Home"),
    STAR("star", "Star", "Star"),
    CAMERA("camera", "Camera", "Digicam"),
    PACKAGE("package", "Package", "Package"),
    CLOCK("clock", "Clock", "Clock"),
    WARNING("warning", "Warning", "Warning"),
    FOLDER("folder", "Folder", "Folder"),
    LINUX("linux", "Linux", "Tux"),
    APPLE("apple", "Apple", "Apple");

    companion object {
        fun fromKey(key: String?): EntryIcon? = entries.firstOrNull { it.key == key }

        /** The SecVault icon for a KeePass built-in icon name; null for the default key icon or unknown names. */
        fun fromKdbx(name: String): EntryIcon? = entries.firstOrNull { it.kdbx == name }?.takeIf { it != KEY }
    }
}
