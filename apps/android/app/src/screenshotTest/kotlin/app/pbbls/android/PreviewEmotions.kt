package app.pbbls.android

import app.pbbls.android.core.data.EmotionPaletteService
import app.pbbls.android.core.data.SupabaseService
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.callContext
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpProtocolVersion
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.util.date.GMTDate
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.InternalAPI
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.runBlocking

/** The seven families with their real palettes and every emotion of each, as the server answers them. */
private val families =
    mapOf(
        "fear" to listOf("7B5E99", "AE91CC", "F2EFF5", "56426B", "19131F"),
        "sadness" to listOf("59658A", "8C98BD", "EEF0F3", "3E4761", "12141C"),
        "shame" to listOf("868686", "B9B9B9", "F3F3F3", "5E5E5E", "1B1B1B"),
        "peace" to listOf("487C5A", "80BF96", "EDF2EE", "32573F", "0E1912"),
        "anger" to listOf("8E4242", "C17575", "F4ECEC", "632E2E", "1C0D0D"),
        "pride" to listOf("A9478A", "EA91CE", "F6EDF3", "763261", "220E1C"),
        "joy" to listOf("A15C08", "CF8C39", "FAF6EA", "714006", "201202"),
    )

private val emotions =
    mapOf(
        "fear" to "anxious:😰 overwhelmed:😣 scared:😱 stressed:😖 worried:😟",
        "sadness" to "disappointed:😕 discouraged:😫 drained:😪 hopeless:😞 lonely:🥺 sad:😢",
        "shame" to "ashamed:🫣 embarrassed:😬 guilty:😓 indifferent:😑",
        "peace" to "calm:🙂 content:😀 grateful:🥰 hopeful:🥹 peaceful:☺️ relieved:😮‍💨 satisfied:😊 surprised:😯",
        "anger" to "angry:😡 annoyed:😒 disgusted:🤢 frustrated:😤 irritated:🙄 jealous:😠",
        "pride" to "brave:🫡 confident:😌 proud:😎",
        "joy" to "amazed:🤩 amused:😂 excited:😇 happy:🤗 joyful:🥳 passionate:😍",
    )

private fun rows(): String =
    emotions.entries.joinToString(prefix = "[", postfix = "]") { (family, inIt) ->
        val (primary, secondary, light, shaded, dark) = families.getValue(family)
        inIt.split(" ").joinToString {
            val (slug, emoji) = it.split(":")
            """{"id":"e-$slug","slug":"$slug","name":"$slug","emoji":"$emoji","category_id":"$family","category_slug":"$family",""" +
                """"category_name":"$family","primary_color":"#$primary","secondary_color":"#$secondary",""" +
                """"light_color":"#$light","surface_color":"#${primary}1A","dark_color":"#$dark","shaded_color":"#$shaded"}"""
        }
    }

/** One answer to everything, off this machine's network: a preview has none, nor OkHttp's certificates. */
private class CannedEngine(
    private val answer: String,
    private val status: HttpStatusCode,
) : HttpClientEngineBase("preview") {
    override val config = HttpClientEngineConfig()
    override val supportedCapabilities = setOf(HttpTimeoutCapability)

    @InternalAPI
    override suspend fun execute(data: HttpRequestData): HttpResponseData =
        HttpResponseData(
            status,
            GMTDate(),
            headersOf(HttpHeaders.ContentType, "application/json"),
            HttpProtocolVersion.HTTP_1_1,
            ByteReadChannel(answer),
            callContext(),
        )
}

/** The app's own service, so that a preview reads what a phone does. */
private fun service(
    answer: String,
    status: HttpStatusCode = HttpStatusCode.OK,
): EmotionPaletteService {
    val client =
        createSupabaseClient("https://example.supabase.co", "not-a-real-key") {
            httpEngine = CannedEngine(answer, status)
            install(Postgrest)
        }
    return EmotionPaletteService(SupabaseService(client, MainScope())).also { runBlocking { it.load() } }
}

internal val previewEmotions: EmotionPaletteService by lazy { service(rows()) }

/** They could not be read. */
internal val noPreviewEmotions: EmotionPaletteService by lazy { service("""{"message":"down"}""", HttpStatusCode.InternalServerError) }
