package pl.planlekcji.librus

/** Rodzaje błędów, które pokazujemy użytkownikowi (każdy ma własny komunikat w UI). */
enum class LibrusErrorKind {
    WRONG_CREDENTIALS,
    CAPTCHA,
    MAINTENANCE,
    SESSION_EXPIRED,
    ACCOUNT_DISCONNECTED,
    NO_STUDENT_ACCOUNTS,
    TIMETABLE_NOT_PUBLIC,
    NETWORK,
    UNEXPECTED,
}

class LibrusException(
    val kind: LibrusErrorKind,
    detail: String? = null,
    cause: Throwable? = null,
) : Exception(if (detail == null) kind.name else "${kind.name}: $detail", cause)
