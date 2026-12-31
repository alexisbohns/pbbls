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

/** Whoever a choice that went from [start] to [chosen] adds or takes off. */
fun touchedPeople(
    start: List<String>,
    chosen: List<String>,
): Set<String> = (start - chosen.toSet()).toSet() + (chosen - start.toSet())

/**
 * Where a choice now starts from, after writes over [start] that added or took off [touched] and had no answer, and a read
 * that says [now]. The touched ones are as the read says; without this, taking them off again would be no change.
 */
fun settledPeople(
    start: List<String>,
    touched: Set<String>,
    now: List<String>,
): List<String> = start.filter { it !in touched || it in now } + now.filter { it in touched && it !in start }
