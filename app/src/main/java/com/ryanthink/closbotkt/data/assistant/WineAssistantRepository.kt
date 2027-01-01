package com.ryanthink.closbotkt.data.assistant

import kotlinx.coroutines.flow.Flow

interface WineAssistantRepository {
    /**
     * Sends a chat message to the wine assistant. The reply is a [Flow] rather than a plain suspend function so a
     * future streaming implementation can emit partial text without changing this contract. Each emission is the
     * complete reply so far, replacing the previous one.
     */
    fun invokeChat(userMessage: String): Flow<String>

    /**
     * Reads the wines off a photo of a wine list and recommends one to drink with dinner.
     *
     * [photo] is the encoded image (JPEG), not a file or URI: the photo is only ever held in memory and sent for
     * reading, and is never stored. The reply is markdown, like a chat reply.
     *
     * Steps: read the wines from the photo; if the Burgundy focus is on, look up the user's notes for each wine; ask
     * for a summary and recommendation that must come from the list. The summary becomes the latest reply in the
     * conversation, so a following [invokeChat] can ask about it.
     *
     * @throws NoWinesOnMenuException if no wines could be read from the photo
     */
    suspend fun recommendFromMenu(photo: ByteArray): String

    /** @throws CouldNotIdentifyBottleException if wine could not be identified */
    suspend fun describeWineBottle(photo: ByteArray): String

    /**
     * The producer, appellation and vintage read from a photo of a bottle, leaving out whatever the label doesn't show.
     *
     * @throws CouldNotIdentifyBottleException if not even the producer could be read
     */
    suspend fun readLabels(photo: ByteArray): List<String>
}

/** The photo of a wine list did not yield any wines, so there is nothing to recommend. */
class NoWinesOnMenuException : Exception("No wines could be read from the menu photo")

class CouldNotIdentifyBottleException : Exception("Wine bottle could not be identified from photo")
