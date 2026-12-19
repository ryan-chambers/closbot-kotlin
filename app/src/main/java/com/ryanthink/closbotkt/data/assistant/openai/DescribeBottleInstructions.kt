package com.ryanthink.closbotkt.data.assistant.openai

internal fun readWinePhotoPrompt(): String {
    return """
    Here is a picture of a bottle of wine. Please tell me the producer, vintage, appellation. You MUST NOT provide any additional details or commentary. You MUST return the information in plain text format, without any formatting. Return N/A for any information is not known.
    Return the information in the following format:
    <format>
    Vintage: <vintage>, or N/A if not known
    Producer: <producer name>
    Appellation: <appellation>
    Grape Variety: <grape variety>
    <format>
    """
        .trimIndent()
}

internal fun describeWinePrompt(wineLabel: String, burgundyFocused: Boolean): String {
    val fromWhere = if (burgundyFocused) "I have a bottle of wine from Burgundy." else ""
    return """
        $fromWhere Please summarize the wine for me, including any details that could be interesting for a sommelier. Please return text with only markdown formatting. The details of the bottle are as follows: $wineLabel
    """
        .trimIndent()
}
