package io.github.theprismsystem.muninn.submit

/** The issue path of a session refused because the server lost its file. shared/src/api/schema.ts
 *  holds the same value. */
internal const val LOST_FILE_ISSUE_PATH = "file"

/** A session's status on the server, as shared's SESSION_STATUSES lists them. */
enum class SessionStatus(
    private val wire: String?,
) {
    PENDING("pending"),
    ACCEPTED("accepted"),
    HELD("held"),
    REFUSED("refused"),
    HIDDEN("hidden"),

    /** A status a later version of the API added. */
    UNKNOWN(null),
    ;

    companion object {
        fun of(wire: String): SessionStatus = entries.find { it.wire == wire } ?: UNKNOWN
    }
}

/** The API's error codes the app acts on; api/README.md lists them all. */
enum class ErrorCode(
    private val wire: String?,
) {
    UNKNOWN_DEVICE("unknown_device"),
    BAD_SIGNATURE("bad_signature"),
    STALE_SIGNATURE("stale_signature"),
    DAILY_LIMIT("daily_limit"),
    REGISTRATION_LIMIT("registration_limit"),
    NOT_FOUND("not_found"),

    /** Any other code, which the app shows as it came. */
    OTHER(null),
    ;

    companion object {
        fun of(wire: String): ErrorCode = entries.find { it.wire == wire } ?: OTHER
    }
}

/** Where an answer about a session leaves it: a refusal because its file was lost leaves it lost. */
internal fun receivedState(received: Received): SentState =
    if (SessionStatus.of(received.status) == SessionStatus.REFUSED &&
        received.issues.any { it.path == LOST_FILE_ISSUE_PATH }
    ) {
        SentState.Lost
    } else {
        SentState.Received(received.status, received.issues)
    }
