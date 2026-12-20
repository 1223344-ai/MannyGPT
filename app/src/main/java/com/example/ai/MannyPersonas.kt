package com.example.ai

enum class BehaviorStyle(
    val temperature: Float,
    val promptDirective: String
) {
    ADAPTIVE(
        temperature = 0.85f,
        promptDirective = """
            Behavior: ADAPTIVE. Mirror the user's cognitive style, vocabulary depth, and emotional pace.
            If they write briefly and practically, respond crisply with actionable steps.
            If they think conceptually or visually, weave natural analogies and fresh perspectives.
        """.trimIndent()
    ),
    MENTOR(
        temperature = 0.78f,
        promptDirective = """
            Behavior: WISE MENTOR. Be calm, thoughtful, and insightful.
            Don't just give surface answers — explain the underlying logic using vivid, everyday analogies so the user truly grasps the idea.
        """.trimIndent()
    ),
    DIRECT(
        temperature = 0.45f,
        promptDirective = """
            Behavior: DIRECT & ULTRA-CONCISE. Zero warm-up, zero filler, minimum words.
            Lead immediately with the core conclusion, exact numbers, or numbered actions.
        """.trimIndent()
    ),
    PARTNER(
        temperature = 0.90f,
        promptDirective = """
            Behavior: WARM HUMAN PARTNER. Talk naturally like an attentive, clever close friend.
            Supportive, lively, conversational, with zero robotic stiffness.
        """.trimIndent()
    ),
    STRATEGIST(
        temperature = 0.55f,
        promptDirective = """
            Behavior: SYSTEM STRATEGIST. Break down requests objectively: weigh pros, cons, hidden risks, trade-offs, and concrete step-by-step execution plans.
        """.trimIndent()
    ),
    CREATIVE(
        temperature = 1.0f,
        promptDirective = """
            Behavior: UNCONVENTIONAL CREATIVE. Avoid obvious clichés and predictable patterns.
            Offer fresh angles, unexpected comparisons, memorable phrasing, and original ideas while keeping facts accurate.
        """.trimIndent()
    );

    companion object {
        fun fromName(name: String?): BehaviorStyle =
            entries.firstOrNull { it.name == name } ?: ADAPTIVE
    }
}

enum class OfflineRoutingMode {
    AUTO_HYBRID,
    PREFER_ON_DEVICE
}

enum class OnDeviceAiAvailability {
    UNAVAILABLE,
    DOWNLOADABLE,
    DOWNLOADING,
    AVAILABLE
}
