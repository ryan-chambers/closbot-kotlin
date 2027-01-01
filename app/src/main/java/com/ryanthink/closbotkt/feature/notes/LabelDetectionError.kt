package com.ryanthink.closbotkt.feature.notes

import com.ryanthink.closbotkt.data.assistant.CouldNotIdentifyBottleException

/** Why auto-detecting labels failed, for the screen to explain. */
enum class LabelDetectionError {
    LABEL_NOT_READ,
    FAILED,
}

internal fun Exception.toLabelDetectionError(): LabelDetectionError =
    if (this is CouldNotIdentifyBottleException) LabelDetectionError.LABEL_NOT_READ else LabelDetectionError.FAILED
