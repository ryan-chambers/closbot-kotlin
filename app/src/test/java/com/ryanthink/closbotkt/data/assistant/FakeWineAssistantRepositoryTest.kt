package com.ryanthink.closbotkt.data.assistant

import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class FakeWineAssistantRepositoryTest {

    private val repository = FakeWineAssistantRepository()

    @Test
    fun `invokeChat emits a single canned reply`() = runTest {
        repository.invokeChat("What should I drink tonight?").test {
            assertEquals("This is a **canned response** from the **fake wine assistant**.", awaitItem())
            awaitComplete()
        }
    }

    @Test
    fun `recommendFromMenu returns a canned markdown recommendation`() = runTest {
        val recommendation = repository.recommendFromMenu(byteArrayOf(1, 2, 3))

        assertEquals("From this menu, my fake response is to try the **2020 Chablis**.", recommendation)
    }

    @Test
    fun `describeWineBottle returns a canned markdown description`() = runTest {
        val description = repository.describeWineBottle(byteArrayOf(1, 2, 3))

        assertEquals("This bottle of 2019 looks **simply wonderful**.", description)
    }

    @Test
    fun `readLabels returns canned labels`() = runTest {
        val labels = repository.readLabels(byteArrayOf(1, 2, 3))

        assertEquals(listOf("Domaine Rollet", "Pernand-Vergelesses", "2023"), labels)
    }
}
