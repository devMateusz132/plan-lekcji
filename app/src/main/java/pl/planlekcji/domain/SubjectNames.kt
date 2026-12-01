package pl.planlekcji.domain

/** Krótsze nazwy przedmiotów do ciasnego widoku tygodnia. */
object SubjectNames {
    private val known = mapOf(
        "wychowanie fizyczne" to "WF",
        "wiedza o społeczeństwie" to "WOS",
        "edukacja dla bezpieczeństwa" to "EDB",
        "godzina wychowawcza" to "Godz. wych.",
        "zajęcia z wychowawcą" to "Godz. wych.",
        "wychowanie do życia w rodzinie" to "WDŻ",
        "historia i teraźniejszość" to "HiT",
        "podstawy przedsiębiorczości" to "PP",
        "biznes i zarządzanie" to "BiZ",
    )

    fun short(subject: String): String {
        val trimmed = subject.trim()
        known[trimmed.lowercase()]?.let { return it }
        return when {
            trimmed.startsWith("Język ", ignoreCase = true) -> "J. " + trimmed.substring(6)
            else -> trimmed
        }
    }
}
