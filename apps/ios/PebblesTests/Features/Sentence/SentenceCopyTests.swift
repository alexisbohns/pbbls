import Foundation
import Testing
@testable import Pebbles

/// The words of the sentence: the forms a reference name takes inside it, as the web writes them.
@Suite("Sentence copy")
struct SentenceCopyTests {

    private static let emotions: [String: (en: String, fr: String)] = [
        "joyful": ("joy", "de la joie"),
        "happy": ("happy", "du bonheur"),
        "amused": ("amused", "de l’amusement"),
        "amazed": ("awe", "de l’émerveillement"),
        "excited": ("excitement", "de l’excitation"),
        "passionate": ("passion", "de la passion"),
        "proud": ("pride", "de la fierté"),
        "confident": ("confident", "de la confiance"),
        "brave": ("brave", "du courage"),
        "grateful": ("gratitude", "de la gratitude"),
        "calm": ("calm", "du calme"),
        "peaceful": ("peaceful", "de la sérénité"),
        "surprised": ("surprise", "de la surprise"),
        "hopeful": ("hopeful", "de l’espoir"),
        "relieved": ("relieved", "du soulagement"),
        "satisfied": ("satisfied", "de la satisfaction"),
        "content": ("content", "du contentement"),
        "worried": ("worried", "de l’inquiétude"),
        "scared": ("fear", "de la peur"),
        "stressed": ("stressed", "du stress"),
        "anxious": ("anxiety", "de l’anxiété"),
        "overwhelmed": ("overwhelmed", "de l’accablement"),
        "angry": ("anger", "de la colère"),
        "frustrated": ("frustrated", "de la frustration"),
        "annoyed": ("annoyed", "de l’agacement"),
        "irritated": ("irritated", "de l’irritation"),
        "jealous": ("jealous", "de la jalousie"),
        "disgusted": ("disgust", "du dégoût"),
        "ashamed": ("shame", "de la honte"),
        "guilty": ("guilt", "de la culpabilité"),
        "embarrassed": ("embarrassed", "de l’embarras"),
        "indifferent": ("indifferent", "de l’indifférence"),
        "sad": ("sadness", "de la tristesse"),
        "lonely": ("loneliness", "de la solitude"),
        "disappointed": ("disappointed", "de la déception"),
        "discouraged": ("discouraged", "du découragement"),
        "drained": ("drained", "de l’épuisement"),
        "hopeless": ("hopeless", "du désespoir")
    ]

    private static let domains: [String: (en: String, fr: String)] = [
        "friends": ("my friends", "mes amis"),
        "family": ("my family", "ma famille"),
        "partner": ("my partner", "ma moitié"),
        "dating": ("my dating life", "mes rencontres"),
        "community": ("my community", "ma communauté"),
        "health": ("my health", "ma santé"),
        "selfcare": ("my self care", "mon bien-être"),
        "fitness": ("sport", "le sport"),
        "identity": ("my identity", "mon identité"),
        "spirituality": ("my spirituality", "ma spiritualité"),
        "work": ("my work", "mon travail"),
        "hobbies": ("my passions", "mes passions"),
        "education": ("my education", "mon éducation"),
        "tasks": ("my tasks", "mes tâches"),
        "money": ("my finances", "mes finances"),
        "travel": ("my travels", "mes voyages"),
        "weather": ("the weather", "la météo"),
        "currentevents": ("world events", "l’actualité")
    ]

    private func bundle(_ language: String) throws -> Bundle {
        try #require(Bundle.main.path(forResource: language, ofType: "lproj").flatMap(Bundle.init(path:)))
    }

    @Test func everyEmotionHasItsForm() throws {
        #expect(Set(Self.emotions.keys) == Set(ReferenceSlugs.emotions))
        let english = try bundle("en"), french = try bundle("fr")
        for (slug, form) in Self.emotions {
            #expect(SentenceCopy.emotion(slug, name: "?", in: english) == form.en)
            #expect(SentenceCopy.emotion(slug, name: "?", in: french) == form.fr)
        }
    }

    @Test func everyDomainHasItsForm() throws {
        #expect(Set(Self.domains.keys) == Set(ReferenceSlugs.domains))
        let english = try bundle("en"), french = try bundle("fr")
        for (slug, form) in Self.domains {
            #expect(SentenceCopy.domain(slug, name: "?", in: english) == form.en)
            #expect(SentenceCopy.domain(slug, name: "?", in: french) == form.fr)
        }
    }

    @Test func anUnknownSlugShowsItsName() {
        #expect(SentenceCopy.emotion("brand-new", name: "Brand New") == "Brand New")
        #expect(SentenceCopy.domain("brand-new", name: "Brand New") == "Brand New")
    }
}
