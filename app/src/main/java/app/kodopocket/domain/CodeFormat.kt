package app.kodopocket.domain

/**
 * The code formats that both ML Kit reads and ZXing draws (SPEC §6.1). The enum names are stored in
 * the database and in backups, so they never change; [label] is the same in every language.
 *
 * @property numeric only digits are allowed (the number keyboard opens)
 * @property square drawn as a square (QR, Aztec, Data Matrix); the others are wide
 */
enum class CodeFormat(val label: String, val numeric: Boolean = false, val square: Boolean = false) {
    EAN_13("EAN-13", numeric = true),
    EAN_8("EAN-8", numeric = true),
    UPC_A("UPC-A", numeric = true),
    UPC_E("UPC-E", numeric = true),
    CODE_128("Code 128"),
    CODE_39("Code 39"),
    CODE_93("Code 93"),
    ITF("ITF", numeric = true),
    CODABAR("Codabar"),
    QR_CODE("QR", square = true),
    PDF417("PDF417"),
    AZTEC("Aztec", square = true),
    DATA_MATRIX("Data Matrix", square = true);

    /** One row of bars, as opposed to QR, Aztec, Data Matrix and the stacked PDF417. */
    val linear: Boolean get() = !square && this != PDF417

    companion object {
        fun fromName(name: String?): CodeFormat? = entries.firstOrNull { it.name == name }
    }
}
