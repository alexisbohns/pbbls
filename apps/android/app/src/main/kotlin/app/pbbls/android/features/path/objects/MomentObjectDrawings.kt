package app.pbbls.android.features.path.objects

import app.pbbls.android.features.path.objects.cassette.CassetteObject
import app.pbbls.android.features.path.objects.instant.InstantObject
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.objects.oldprint.OldPrintObject
import app.pbbls.android.features.path.objects.tag.TagObject
import app.pbbls.android.features.path.objects.telegram.TelegramObject

/**
 * The drawn models by slug: the registry's specs ([app.pbbls.android.features.path.objects.logic.MomentObjects])
 * are data, these are their pictures. Each model part adds its line.
 */
object MomentObjectDrawings {
    /** Every drawn model, by slug. */
    val all: Map<String, MomentObject> =
        listOf<MomentObject>(ClassicObject, InstantObject, OldPrintObject, TagObject, TelegramObject, CassetteObject)
            .associateBy { it.spec.slug }

    /** The drawing of [spec], or null while this build draws none for it. */
    fun of(spec: MomentObjectSpec): MomentObject? = all[spec.slug]
}
