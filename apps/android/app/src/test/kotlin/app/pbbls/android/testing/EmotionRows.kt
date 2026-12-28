package app.pbbls.android.testing

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred

/** Answers `v_emotions_with_palette` with an emotion `emotion-<family>` for each family, once [isUp]; an error until then. */
class EmotionRows(
    private vararg val families: String,
) {
    @Volatile
    var isUp = true

    /** Holds the answers to what is asked while it is set, until it says whether they are the rows or an error. */
    @Volatile
    var gate: CompletableDeferred<Boolean>? = null

    /** How many times they were asked for. */
    @Volatile
    var requests = 0
        private set

    val engine =
        MockEngine {
            requests++
            if (gate?.await() ?: isUp) {
                respond(json(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            } else {
                respond(
                    """{"message":"down"}""",
                    HttpStatusCode.InternalServerError,
                    headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        }

    private fun json() =
        families.joinToString(prefix = "[", postfix = "]") {
            """
            {"id":"emotion-$it","slug":"$it","name":"$it","emoji":"🙂","category_id":"cat-$it","category_slug":"$it",
             "category_name":"$it","primary_color":"#6B8F71FF","secondary_color":"#A3C4A8FF","light_color":"#E4F0E6FF",
             "surface_color":"#F3F8F4FF","dark_color":"#2F4A34FF","shaded_color":"#4F6B54FF"}
            """.trimIndent()
        }
}
