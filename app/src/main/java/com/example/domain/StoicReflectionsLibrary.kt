package com.example.domain

import kotlin.math.abs

data class StoicReflection(
    val quote: String,
    val author: String
)

data class BreathingPhase(
    val label: String,
    val guidance: String,
    val phaseSecond: Int,
    val totalPhaseSeconds: Int,
    val targetScale: Float
)

object StoicReflectionsLibrary {

    val reflections: List<StoicReflection> = listOf(
        StoicReflection(
            quote = "No person is free who is not master of themselves.",
            author = "Epictetus"
        ),
        StoicReflection(
            quote = "You have power over your mind—not outside events. Realize this, and you will find strength.",
            author = "Marcus Aurelius"
        ),
        StoicReflection(
            quote = "It is not that we have a short time to live, but that we waste much of it.",
            author = "Seneca"
        ),
        StoicReflection(
            quote = "First say to yourself what you would be; and then do what you have to do.",
            author = "Epictetus"
        ),
        StoicReflection(
            quote = "How much time he gains who does not look to see what his neighbor says or does.",
            author = "Marcus Aurelius"
        ),
        StoicReflection(
            quote = "We suffer more often in imagination than in reality—and more often in distraction than in rest.",
            author = "Seneca"
        ),
        StoicReflection(
            quote = "He who is brave is free. Choose the friction that builds you.",
            author = "Seneca"
        ),
        StoicReflection(
            quote = "Waste no more time arguing about what a good person should be. Be one.",
            author = "Marcus Aurelius"
        ),
        StoicReflection(
            quote = "Every habit and capability is confirmed and grows in its corresponding actions.",
            author = "Epictetus"
        ),
        StoicReflection(
            quote = "The impediment to impulse advances intentional living.",
            author = "Marcus Aurelius"
        )
    )

    val bundleNamePresets: List<String> = listOf(
        "Social",
        "Short Video",
        "News & Feeds",
        "Messaging",
        "Games"
    )

    val whyNotePlaceholders: List<String> = listOf(
        "So I read before bed instead of scrolling",
        "Protect my mornings for deep, uninterrupted work",
        "Stay present with the people in front of me",
        "Stop checking out of boredom between tasks"
    )

    /**
     * Ordered well-known healthy alternative package names used to auto-seed
     * "Instead of This" redirects when the user has installed any of them.
     */
    val knownHealthyPackagePriority: List<String> = listOf(
        "com.amazon.kindle",
        "com.duolingo",
        "com.google.android.keep",
        "com.samsung.android.app.notes",
        "md.obsidian",
        "notion.id",
        "com.audible.application",
        "com.overdrive.mobile.android.libby",
        "com.google.android.apps.books",
        "com.ichi2.anki",
        "com.spotify.music",
        "com.google.android.apps.podcasts",
        "com.readwise.reader",
        "com.ideashower.readitlater.pro",
        "com.headspace.android",
        "com.calm.android",
        "com.todoist",
        "com.ticktick.task",
        "com.miui.notes",
        "com.oneplus.note"
    )

    fun pickReflection(seed: Long): StoicReflection {
        val index = abs(seed % reflections.size.toLong()).toInt()
        return reflections[index]
    }

    /**
     * 60-second calm box breathing (4s Inhale -> 4s Hold -> 4s Exhale -> 4s Rest).
     */
    fun breathingPhaseForElapsed(elapsedSeconds: Int): BreathingPhase {
        val cyclePos = elapsedSeconds.coerceAtLeast(0) % 16
        return when {
            cyclePos < 4 -> BreathingPhase(
                label = "Inhale",
                guidance = "Breathe in slowly through your nose",
                phaseSecond = cyclePos + 1,
                totalPhaseSeconds = 4,
                targetScale = 1.0f
            )
            cyclePos < 8 -> BreathingPhase(
                label = "Hold",
                guidance = "Let your shoulders settle",
                phaseSecond = (cyclePos - 4) + 1,
                totalPhaseSeconds = 4,
                targetScale = 1.0f
            )
            cyclePos < 12 -> BreathingPhase(
                label = "Exhale",
                guidance = "Release slowly and soften your jaw",
                phaseSecond = (cyclePos - 8) + 1,
                totalPhaseSeconds = 4,
                targetScale = 0.62f
            )
            else -> BreathingPhase(
                label = "Rest",
                guidance = "Pause before your next deliberate choice",
                phaseSecond = (cyclePos - 12) + 1,
                totalPhaseSeconds = 4,
                targetScale = 0.62f
            )
        }
    }
}
