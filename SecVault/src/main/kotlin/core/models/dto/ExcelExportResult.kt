package core.models.dto

/**
 * An exported, password-protected workbook.
 *
 * @property fingerprint HMAC (keyed with the vault key) of the exported rows. It is the same for two exports of an
 * unchanged vault, unlike [data], which differs every time because of the file encryption's random salt.
 */
data class ExcelExportResult(
    val fileName: String,
    val data: ByteArray,
    val fingerprint: String
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as ExcelExportResult

        if (fileName != other.fileName) return false
        if (!data.contentEquals(other.data)) return false
        if (fingerprint != other.fingerprint) return false

        return true
    }

    override fun hashCode(): Int {
        var result = fileName.hashCode()
        result = 31 * result + data.contentHashCode()
        result = 31 * result + fingerprint.hashCode()
        return result
    }
}
