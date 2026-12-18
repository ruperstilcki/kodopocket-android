package app.kodopocket.backup

import app.kodopocket.domain.CardKind
import app.kodopocket.domain.Code

/** How an import treats the cards already on the phone (SPEC §14.3). */
enum class ImportMode {
    /** New cards are added; of two versions of a card the newer stays; nothing is deleted. */
    MERGE,

    /** The phone ends up with exactly what is in the file. */
    REPLACE,
}

/** What the planner needs to know of a card on the phone. */
data class PhoneCard(val id: String, val kind: CardKind, val code: Code?, val updatedAt: Long)

/** A card of the file that is the same card as one on the phone, [phoneId]. */
data class Matched(val phoneId: String, val card: BackupCard)

/**
 * What an import does: [added] go to the phone as new cards, [updated] take the place of the phone's
 * version (keeping the phone's id), [kept] are on the phone already in the same or a newer version,
 * and [removed] are the ids of phone cards that go (only with [ImportMode.REPLACE]).
 */
data class ImportPlan(
    val added: List<BackupCard>,
    val updated: List<Matched>,
    val kept: List<Matched>,
    val removed: List<String>,
) {
    /** Cards of the file that the phone already has, in whatever version. */
    val existing: Int get() = updated.size + kept.size
}

object ImportPlanner {
    /**
     * Pairs the file's cards with the phone's: the same id, or else the same kind, code format and
     * value (a card added again by hand on a new phone). A phone card pairs with one file card at most.
     */
    fun plan(phone: List<PhoneCard>, file: List<BackupCard>, mode: ImportMode): ImportPlan {
        val byId = phone.associateBy { it.id }
        val taken = HashSet<String>()
        val pairs = arrayOfNulls<PhoneCard>(file.size)
        file.forEachIndexed { i, item ->
            byId[item.card.id]?.let {
                pairs[i] = it
                taken += it.id
            }
        }
        val byCode = phone.filter { it.code != null }.groupBy { Triple(it.kind, it.code!!.format, it.code.value) }
        file.forEachIndexed { i, item ->
            if (pairs[i] != null) return@forEachIndexed
            val code = item.card.code ?: return@forEachIndexed
            byCode[Triple(item.card.kind, code.format, code.value)]?.firstOrNull { it.id !in taken }?.let {
                pairs[i] = it
                taken += it.id
            }
        }

        val added = mutableListOf<BackupCard>()
        val updated = mutableListOf<Matched>()
        val kept = mutableListOf<Matched>()
        file.forEachIndexed { i, item ->
            val match = pairs[i]
            when {
                match == null -> added += item
                mode == ImportMode.REPLACE || item.card.updatedAt > match.updatedAt -> updated += Matched(match.id, item)
                else -> kept += Matched(match.id, item)
            }
        }
        val removed = if (mode == ImportMode.REPLACE) phone.map { it.id }.filter { it !in taken } else emptyList()
        return ImportPlan(added, updated, kept, removed)
    }
}
