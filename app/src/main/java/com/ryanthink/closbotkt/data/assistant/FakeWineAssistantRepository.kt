package com.ryanthink.closbotkt.data.assistant

import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

class FakeWineAssistantRepository @Inject constructor() : WineAssistantRepository {

    override fun invokeChat(userMessage: String): Flow<String> = flow {
        emit("This is a **canned response** from the **fake wine assistant**.")
    }

    override suspend fun recommendFromMenu(photo: ByteArray): String =
        "From this menu, my fake response is to try the **2020 Chablis**."

    override suspend fun describeWineBottle(photo: ByteArray): String =
        "This bottle of 2019 looks **simply wonderful**."

    override suspend fun readLabels(photo: ByteArray): List<String> =
        listOf("Domaine Rollet", "Pernand-Vergelesses", "2023")
}
