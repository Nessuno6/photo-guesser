package com.deang.photoguesser.model

import kotlinx.serialization.Serializable

/** Party flavour: roasts for the worst, quotes for everyone else, and the crown for the best. */
object Flavor {
    const val SINDACO_TITLE = "Il Sindaco"
    const val SINDACO_SHOUT = "Jakinop!"
    /** In a roast, this is replaced by the player's nickname. */
    const val NAME = "{name}"

    val defaultRoasts = listOf(
        "{name}, did you guess with your eyes closed?",
        "{name}'s sense of direction: still buffering.",
        "Someone take {name}'s phone away from Google Maps. Forever.",
        "{name} just discovered a new continent. It doesn't exist.",
        "{name}, that pin was so far it needs a passport.",
        "Breaking: {name} lost. Again.",
        "{name} is proof that GPS was invented for a reason.",
        "{name} guessed like it was a lottery ticket.",
        "Even a pigeon would have landed closer than {name}.",
        "{name}, at least you're consistent. Consistently last.",
        "{name} thinks every photo was taken \"somewhere in Europe\".",
        "Plot twist: {name} was guessing for the other team.",
    )

    val defaultQuotes = listOf(
        "Not all who wander are lost. Some are just bad at this game.",
        "Every expert was once a beginner who guessed Antarctica.",
        "The comeback is always stronger than the setback.",
        "Distance is just a number. A big one, right now.",
        "Fall seven times, stand up eight, guess closer.",
        "You miss 100% of the pins you don't drop.",
        "Champions are made in the rounds nobody remembers.",
        "Keep going: the map is big and so is your potential.",
        "Today's 5,000 km is tomorrow's 500 m.",
        "Trust your gut. Then zoom in.",
    )

    /** Puts [name] into a roast; lines without {name} get it in front ("Marco: …"). */
    fun personalize(template: String, name: String): String =
        if (NAME in template) template.replace(NAME, name) else "$name: $template"
}

/** The host's roasts & quotes setup (saved on the host device). */
@Serializable
data class FlavorConfig(
    val enabled: Boolean = true,
    val roasts: List<String> = Flavor.defaultRoasts,
    val quotes: List<String> = Flavor.defaultQuotes,
) {
    fun roastFor(name: String, seed: Int): String? =
        if (!enabled || roasts.isEmpty()) null else Flavor.personalize(roasts[Math.floorMod(seed, roasts.size)], name)

    fun quote(seed: Int): String? = if (!enabled || quotes.isEmpty()) null else quotes[Math.floorMod(seed, quotes.size)]
}
