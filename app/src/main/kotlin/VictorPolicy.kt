package com.victorious.victorroot

internal enum class LocalAction(val label: String) {
    UID("Check root access"),
    MODULES("Scan module folders")
}

internal enum class Decision { DENY, ONCE, FIFTEEN_MINUTES }

// One foreground dashboard owns one policy. No caller-controlled commands or persisted grants.
internal class VictorPolicy(private val clock: () -> Long) {
    class Request internal constructor(val action: LocalAction, internal val created: Long)
    private var pending: Request? = null
    private var observed: Map<String, Status>? = null

    // Only completed scans establish a baseline. Losing or gaining visibility also matters.
    @Synchronized fun updateManagers(scan: Map<Manager, Status>): Boolean {
        val next = requireNotNull(managerSnapshot(scan))
        val previous = observed
        observed = next
        if (previous == next) return false
        val invalidate = pending != null || starts.isNotEmpty()
        pending = null
        starts.clear()
        return previous != null || invalidate
    }
    private val onceOnly = mutableSetOf<LocalAction>()

    @Synchronized fun setOnceOnly(action: LocalAction, enabled: Boolean) {
        revoke(action)
        if (enabled) onceOnly.add(action) else onceOnly.remove(action)
    }

    private val blocks = mutableSetOf<LocalAction>()

    @Synchronized fun isBlocked(action: LocalAction) = action in blocks

    @Synchronized fun blockAll() {
        pending = null
        starts.clear()
        blocks.addAll(LocalAction.entries)
    }

    @Synchronized fun setBlocked(action: LocalAction, blocked: Boolean) {
        revoke(action)
        if (blocked) blocks.add(action) else blocks.remove(action)
    }

    private val starts = mutableMapOf<LocalAction, Long>()

    @Synchronized fun remaining(action: LocalAction): Long {
        val start = starts[action] ?: return 0
        val age = clock() - start
        if (age in 0L until 900_000L) return 900_000L - age
        starts.remove(action)
        return 0
    }

    @Synchronized fun request(action: LocalAction): Request =
        Request(action, clock()).also { pending = it }

    @Synchronized fun decide(request: Request, decision: Decision): Boolean {
        if (pending !== request) return false
        pending = null
        val now = clock()
        if (isBlocked(request.action) || decision == Decision.DENY || now - request.created !in 0L until 60_000L) return false
        if (decision == Decision.FIFTEEN_MINUTES) {
            if (request.action in onceOnly) return false
            starts[request.action] = now
        }
        return true
    }

    @Synchronized fun revoke(action: LocalAction) {
        starts.remove(action)
        if (pending?.action == action) pending = null
    }
}

internal fun LocalAction.identityKey() = "required_identity_$name"

// Before 0.12 the same package covered both actions. Persist both choices together
// on first edit so clearing one cannot silently clear or restore the other.
internal fun readRequirements(read: (String) -> String?): Map<LocalAction, String> {
    val legacy = read("required_identity")
    return LocalAction.entries.mapNotNull { action ->
        (read(action.identityKey()) ?: legacy)?.let { action to it }
    }.toMap()
}
