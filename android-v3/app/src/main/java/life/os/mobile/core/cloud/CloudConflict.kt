package life.os.mobile.core.cloud

object CloudConflict {
    enum class Action { APPLY, DELETE, KEEP_LOCAL, CONFLICT_APPLY_REMOTE, CONFLICT_KEEP_LOCAL }

    fun decide(
        localTimestamp: String?,
        pendingTimestamp: String?,
        remoteUpdatedAt: String,
        remoteDeletedAt: String?,
        localExists: Boolean,
    ): Action {
        val localMs = parse(localTimestamp)
        val pendingMs = parse(pendingTimestamp)
        val remoteMs = parse(remoteUpdatedAt)
        val deletedMs = parse(remoteDeletedAt).takeIf { remoteDeletedAt != null } ?: remoteMs
        val pending = pendingTimestamp != null

        if (remoteDeletedAt != null) {
            if (!localExists) return Action.KEEP_LOCAL
            if (pending && pendingMs > deletedMs) return Action.CONFLICT_KEEP_LOCAL
            return if (deletedMs >= localMs) Action.DELETE else Action.KEEP_LOCAL
        }

        if (!localExists) return Action.APPLY
        if (pending && pendingMs > remoteMs) return Action.CONFLICT_KEEP_LOCAL
        if (pending && remoteMs > pendingMs) return Action.CONFLICT_APPLY_REMOTE
        return if (remoteMs > localMs) Action.APPLY else Action.KEEP_LOCAL
    }

    fun parse(value: String?): Long {
        if (value.isNullOrBlank()) return 0L
        return runCatching { java.time.Instant.parse(value).toEpochMilli() }
            .recoverCatching { java.time.OffsetDateTime.parse(value).toInstant().toEpochMilli() }
            .getOrDefault(0L)
    }
}
