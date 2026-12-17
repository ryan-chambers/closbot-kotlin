package com.ryanthink.closbotkt.data.assistant.openai

internal fun readWinePhotoPrompt() : String {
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
