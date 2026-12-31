package app.pbbls.android.core.model

/**
 * [current], then whoever [added] brings that is not in it yet. The moment's people are always written whole
 * (`set_moment_souls`), so adding someone means sending everyone.
 */
fun mergePeople(
    current: List<String>,
    added: List<String>,
): List<String> = (current + added).distinct()

/**
 * What to write when the choice went from [start] to [chosen] and the moment holds [now]: only the change made here is
 * applied, so someone noted meanwhile on another device stays.
 */
fun changedPeople(
    start: List<String>,
    chosen: List<String>,
    now: List<String>,
): List<String> = mergePeople(now - (start - chosen.toSet()).toSet(), chosen - start.toSet())

/**
 * Where a choice now starts from, after a write of [sent] over [start] whose answer was lost and a read that says [now].
 * Whoever that write added or took off is as the read says; without this, taking them off again would be no change.
 */
fun settledPeople(
    start: List<String>,
    sent: List<String>,
    now: List<String>,
): List<String> {
    val removed = start - sent.toSet()
    val added = sent - start.toSet()
    return start.filter { it !in removed || it in now } + added.filter { it in now }
}
