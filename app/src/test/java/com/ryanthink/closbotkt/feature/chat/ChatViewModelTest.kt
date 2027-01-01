package com.ryanthink.closbotkt.feature.chat

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.ryanthink.closbotkt.MainDispatcherRule
import com.ryanthink.closbotkt.data.assistant.CouldNotIdentifyBottleException
import com.ryanthink.closbotkt.data.assistant.NoWinesOnMenuException
import com.ryanthink.closbotkt.data.assistant.WineAssistantRepository
import com.ryanthink.closbotkt.data.menu.FakePhotoEncoder
import com.ryanthink.closbotkt.data.notes.FakeCameraPhotoFiles
import com.ryanthink.closbotkt.data.settings.FakeSettingsRepository
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class ChatViewModelTest {

    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    private class ControlledRepository : WineAssistantRepository {
        var replies = Channel<String>(Channel.UNLIMITED)
        val requests = mutableListOf<String>()

        override fun invokeChat(userMessage: String): Flow<String> {
            requests += userMessage
            return replies.receiveAsFlow()
        }

        /** The photos sent to be read, in order. */
        val menuPhotos = mutableListOf<ByteArray>()

        /** Completes with the recommendation, or fails with the error, when a test decides. */
        var menuReply = CompletableDeferred<String>()

        override suspend fun recommendFromMenu(photo: ByteArray): String {
            menuPhotos += photo
            return menuReply.await()
        }

        /** The photos of bottles sent to be described, in order. */
        val bottlePhotos = mutableListOf<ByteArray>()

        /** Completes with the description, or fails with the error, when a test decides. */
        var bottleReply = CompletableDeferred<String>()

        override suspend fun describeWineBottle(photo: ByteArray): String {
            bottlePhotos += photo
            return bottleReply.await()
        }

        override suspend fun readLabels(photo: ByteArray): List<String> = error("The chat does not read labels")
    }

    private val repository = ControlledRepository()
    private val settings = FakeSettingsRepository()
    private val encoder = FakePhotoEncoder()
    private val cameraFiles = FakeCameraPhotoFiles()
    private val savedStateHandle = SavedStateHandle()
    private lateinit var viewModel: ChatViewModel

    // Built here rather than in a field initializer: JUnit creates the test object before the rules run, and a
    // ViewModel that starts work in init would pick up viewModelScope before MainDispatcherRule has replaced Main.
    @Before
    fun setUp() {
        viewModel = newViewModel()
    }

    private fun newViewModel(
        settings: FakeSettingsRepository = this.settings,
        savedStateHandle: SavedStateHandle = this.savedStateHandle,
    ) = ChatViewModel(repository, settings, encoder, cameraFiles, savedStateHandle)

    @Test
    fun `starts with an empty idle state`() {
        assertEquals(ChatUiState(), viewModel.uiState.value)
    }

    @Test
    fun `sending a message shows it immediately and waits for the reply`() = runTest {
        viewModel.uiState.test {
            awaitItem()

            viewModel.onSendMessage("  What pairs with duck?  ")

            assertEquals(
                ChatUiState(
                    messages = listOf(ChatMessage("What pairs with duck?", ChatSender.USER)),
                    isWaiting = true,
                ),
                awaitItem(),
            )
            assertEquals(listOf("What pairs with duck?"), repository.requests)
        }
    }

    @Test
    fun `reply is appended and waiting ends when the flow completes`() = runTest {
        viewModel.uiState.test {
            awaitItem()
            viewModel.onSendMessage("Hi")
            awaitItem()

            repository.replies.send("Hello!")
            assertEquals(
                listOf(
                    ChatMessage("Hi", ChatSender.USER),
                    ChatMessage("Hello!", ChatSender.ASSISTANT),
                ),
                awaitItem().messages,
            )

            repository.replies.close()
            assertEquals(false, awaitItem().isWaiting)
        }
    }

    @Test
    fun `later emissions replace the reply in progress`() = runTest {
        viewModel.uiState.test {
            awaitItem()
            viewModel.onSendMessage("Hi")
            awaitItem()

            repository.replies.send("Hel")
            awaitItem()
            repository.replies.send("Hello!")

            assertEquals(
                listOf(
                    ChatMessage("Hi", ChatSender.USER),
                    ChatMessage("Hello!", ChatSender.ASSISTANT),
                ),
                awaitItem().messages,
            )
        }
    }

    @Test
    fun `a failing repository ends waiting and flags an error`() = runTest {
        viewModel.uiState.test {
            awaitItem()
            viewModel.onSendMessage("Hi")
            awaitItem()

            repository.replies.close(IllegalStateException("network down"))

            val state = awaitItem()
            assertEquals(ChatError.SOMETHING_WENT_WRONG, state.error)
            assertEquals(false, state.isWaiting)
        }
    }

    @Test
    fun `blank messages are ignored`() {
        viewModel.onSendMessage("   ")

        assertEquals(ChatUiState(), viewModel.uiState.value)
        assertTrue(repository.requests.isEmpty())
    }

    @Test
    fun `messages sent while waiting are ignored`() {
        viewModel.onSendMessage("First")
        viewModel.onSendMessage("Second")

        assertEquals(listOf("First"), repository.requests)
        assertEquals(1, viewModel.uiState.value.messages.size)
    }

    @Test
    fun `sending again after an error clears the error`() {
        viewModel.onSendMessage("Hi")
        repository.replies.close(IllegalStateException("network down"))
        assertEquals(ChatError.SOMETHING_WENT_WRONG, viewModel.uiState.value.error)
        repository.replies = Channel(Channel.UNLIMITED)

        viewModel.onSendMessage("Retry")

        val state = viewModel.uiState.value
        assertNull(state.error)
        assertTrue(state.isWaiting)
    }

    @Test
    fun `burgundy focus starts on`() {
        assertTrue(viewModel.uiState.value.burgundyFocus)
    }

    @Test
    fun `shows a stored setting of off from the start`() {
        val viewModel = newViewModel(settings = FakeSettingsRepository(burgundyFocus = false))

        assertFalse(viewModel.uiState.value.burgundyFocus)
    }

    @Test
    fun `turning burgundy focus off stores it and updates the state`() = runTest {
        viewModel.onBurgundyFocusChange(false)

        assertFalse(settings.burgundyFocus.first())
        assertFalse(viewModel.uiState.value.burgundyFocus)
    }

    @Test
    fun `turning burgundy focus back on stores it and updates the state`() = runTest {
        viewModel.onBurgundyFocusChange(false)

        viewModel.onBurgundyFocusChange(true)

        assertTrue(settings.burgundyFocus.first())
        assertTrue(viewModel.uiState.value.burgundyFocus)
    }

    @Test
    fun `follows the setting when it changes somewhere else`() = runTest {
        viewModel.uiState.test {
            assertTrue(awaitItem().burgundyFocus)

            settings.setBurgundyFocus(false)

            assertFalse(awaitItem().burgundyFocus)
        }
    }

    @Test
    fun `changing burgundy focus keeps the conversation`() = runTest {
        viewModel.onSendMessage("Hi")
        repository.replies.send("Hello!")

        viewModel.onBurgundyFocusChange(false)

        val state = viewModel.uiState.value
        assertEquals(
            listOf(ChatMessage("Hi", ChatSender.USER), ChatMessage("Hello!", ChatSender.ASSISTANT)),
            state.messages,
        )
        assertTrue(state.isWaiting)
    }

    // --- Recommending from a menu photo ---

    private val menuPhoto = "content://menu/1"

    @Test
    fun `picking a menu photo shows the wait and clears an earlier error`() {
        viewModel.onSendMessage("Hi")
        repository.replies.close(IllegalStateException("network down"))
        assertEquals(ChatError.SOMETHING_WENT_WRONG, viewModel.uiState.value.error)

        viewModel.onMenuPhotoPicked(menuPhoto)

        val state = viewModel.uiState.value
        assertTrue(state.isWaiting)
        assertNull(state.error)
    }

    @Test
    fun `the picked photo is encoded and the result sent to the assistant`() {
        viewModel.onMenuPhotoPicked(menuPhoto)

        assertEquals(listOf(menuPhoto), encoder.encoded)
        assertEquals(1, repository.menuPhotos.size)
        assertArrayEquals(menuPhoto.toByteArray(), repository.menuPhotos.single())
    }

    @Test
    fun `the recommendation is added as an assistant message and the wait ends`() {
        viewModel.onMenuPhotoPicked(menuPhoto)

        repository.menuReply.complete("Try the **Chablis**.")

        val state = viewModel.uiState.value
        assertEquals(listOf(ChatMessage("Try the **Chablis**.", ChatSender.ASSISTANT)), state.messages)
        assertFalse(state.isWaiting)
        assertNull(state.error)
    }

    @Test
    fun `the recommendation follows the conversation so far`() {
        viewModel.onSendMessage("Hi")
        repository.replies.trySend("Hello!")
        repository.replies.close()

        viewModel.onMenuPhotoPicked(menuPhoto)
        repository.menuReply.complete("Try the Chablis.")

        assertEquals(
            listOf(
                ChatMessage("Hi", ChatSender.USER),
                ChatMessage("Hello!", ChatSender.ASSISTANT),
                ChatMessage("Try the Chablis.", ChatSender.ASSISTANT),
            ),
            viewModel.uiState.value.messages,
        )
    }

    @Test
    fun `a menu with no wines on it says so`() {
        viewModel.onMenuPhotoPicked(menuPhoto)

        repository.menuReply.completeExceptionally(NoWinesOnMenuException())

        val state = viewModel.uiState.value
        assertEquals(ChatError.NO_WINES_ON_MENU, state.error)
        assertFalse(state.isWaiting)
        assertTrue(state.messages.isEmpty())
    }

    @Test
    fun `any other failure of the recommendation is a general error`() {
        viewModel.onMenuPhotoPicked(menuPhoto)

        repository.menuReply.completeExceptionally(IOException("network down"))

        val state = viewModel.uiState.value
        assertEquals(ChatError.SOMETHING_WENT_WRONG, state.error)
        assertFalse(state.isWaiting)
    }

    @Test
    fun `a photo that cannot be read is a general error and nothing is sent`() {
        encoder.failure = IOException("not an image")

        viewModel.onMenuPhotoPicked(menuPhoto)

        val state = viewModel.uiState.value
        assertEquals(ChatError.SOMETHING_WENT_WRONG, state.error)
        assertFalse(state.isWaiting)
        assertTrue(repository.menuPhotos.isEmpty())
    }

    @Test
    fun `a menu photo is ignored while a request is in progress`() {
        viewModel.onSendMessage("Hi")

        viewModel.onMenuPhotoPicked(menuPhoto)

        assertTrue(encoder.encoded.isEmpty())
        assertTrue(repository.menuPhotos.isEmpty())
    }

    @Test
    fun `a message is ignored while a menu is being read`() {
        viewModel.onMenuPhotoPicked(menuPhoto)

        viewModel.onSendMessage("Hi")

        assertTrue(repository.requests.isEmpty())
        assertTrue(viewModel.uiState.value.messages.isEmpty())
    }

    @Test
    fun `chat works again after a menu`() {
        viewModel.onMenuPhotoPicked(menuPhoto)
        repository.menuReply.complete("Try the Chablis.")

        viewModel.onSendMessage("What pairs with it?")

        assertEquals(listOf("What pairs with it?"), repository.requests)
    }

    @Test
    fun `the photo is discarded once it has been read, whether or not that worked`() {
        viewModel.onMenuPhotoPicked(menuPhoto)
        repository.menuReply.complete("Try the Chablis.")
        assertEquals(listOf(menuPhoto), cameraFiles.discarded)

        encoder.failure = IOException("not an image")
        viewModel.onMenuPhotoPicked("content://menu/2")

        assertEquals(listOf(menuPhoto, "content://menu/2"), cameraFiles.discarded)
    }

    @Test
    fun `the photo is discarded when the recommendation fails`() {
        viewModel.onMenuPhotoPicked(menuPhoto)

        repository.menuReply.completeExceptionally(IOException("network down"))

        assertEquals(listOf(menuPhoto), cameraFiles.discarded)
    }

    // --- Taking the menu photo with the camera ---

    @Test
    fun `asking to take a photo returns a camera target`() {
        val target = viewModel.onTakeMenuPhotoRequested()

        assertEquals(cameraFiles.created.single(), target)
    }

    @Test
    fun `the photo the camera took is recommended from`() {
        val target = viewModel.onTakeMenuPhotoRequested()

        viewModel.onMenuPhotoTaken(true)

        assertEquals(listOf(target), encoder.encoded)
        assertTrue(viewModel.uiState.value.isWaiting)
    }

    @Test
    fun `backing out of the camera discards the target and asks nothing`() {
        val target = viewModel.onTakeMenuPhotoRequested()

        viewModel.onMenuPhotoTaken(false)

        assertEquals(listOf(target), cameraFiles.discarded)
        assertTrue(encoder.encoded.isEmpty())
        assertEquals(ChatUiState(), viewModel.uiState.value)
    }

    @Test
    fun `a camera answer with no photo requested is ignored`() {
        viewModel.onMenuPhotoTaken(true)

        assertTrue(encoder.encoded.isEmpty())
        assertEquals(ChatUiState(), viewModel.uiState.value)
    }

    @Test
    fun `asking again discards the target that was never used`() {
        val first = viewModel.onTakeMenuPhotoRequested()

        val second = viewModel.onTakeMenuPhotoRequested()

        assertEquals(listOf(first), cameraFiles.discarded)
        viewModel.onMenuPhotoTaken(true)
        assertEquals(listOf(second), encoder.encoded)
    }

    @Test
    fun `a camera answer counts once`() {
        viewModel.onTakeMenuPhotoRequested()
        viewModel.onMenuPhotoTaken(true)
        repository.menuReply.complete("Try the Chablis.")

        viewModel.onMenuPhotoTaken(true)

        assertEquals(1, encoder.encoded.size)
    }

    @Test
    fun `the camera answer still works if the process was recreated while the camera was open`() {
        val target = viewModel.onTakeMenuPhotoRequested()
        val recreated = newViewModel(savedStateHandle = savedStateHandle)

        recreated.onMenuPhotoTaken(true)

        assertEquals(listOf(target), encoder.encoded)
    }

    @Test
    fun `a photo the camera took while a request is in progress is discarded`() {
        val target = viewModel.onTakeMenuPhotoRequested()
        viewModel.onSendMessage("Hi")

        viewModel.onMenuPhotoTaken(true)

        assertEquals(listOf(target), cameraFiles.discarded)
        assertTrue(encoder.encoded.isEmpty())
    }

    // --- Describing a bottle from a photo ---
    // These mirror the menu tests above: a bottle photo is handled in the same way, with its own error.

    private val bottlePhoto = "content://bottle/1"

    @Test
    fun `picking a bottle photo shows the wait and clears an earlier error`() {
        viewModel.onSendMessage("Hi")
        repository.replies.close(IllegalStateException("network down"))
        assertEquals(ChatError.SOMETHING_WENT_WRONG, viewModel.uiState.value.error)

        viewModel.onBottlePhotoPicked(bottlePhoto)

        val state = viewModel.uiState.value
        assertTrue(state.isWaiting)
        assertNull(state.error)
    }

    @Test
    fun `the picked bottle photo is encoded and the result sent to the assistant`() {
        viewModel.onBottlePhotoPicked(bottlePhoto)

        assertEquals(listOf(bottlePhoto), encoder.encoded)
        assertEquals(1, repository.bottlePhotos.size)
        assertArrayEquals(bottlePhoto.toByteArray(), repository.bottlePhotos.single())
        assertTrue("A bottle is not a menu", repository.menuPhotos.isEmpty())
    }

    @Test
    fun `the description is added as an assistant message and the wait ends`() {
        viewModel.onBottlePhotoPicked(bottlePhoto)

        repository.bottleReply.complete("A **lovely** white.")

        val state = viewModel.uiState.value
        assertEquals(listOf(ChatMessage("A **lovely** white.", ChatSender.ASSISTANT)), state.messages)
        assertFalse(state.isWaiting)
        assertNull(state.error)
    }

    @Test
    fun `the description follows the conversation so far`() {
        viewModel.onSendMessage("Hi")
        repository.replies.trySend("Hello!")
        repository.replies.close()

        viewModel.onBottlePhotoPicked(bottlePhoto)
        repository.bottleReply.complete("A lovely white.")

        assertEquals(
            listOf(
                ChatMessage("Hi", ChatSender.USER),
                ChatMessage("Hello!", ChatSender.ASSISTANT),
                ChatMessage("A lovely white.", ChatSender.ASSISTANT),
            ),
            viewModel.uiState.value.messages,
        )
    }

    @Test
    fun `a bottle that cannot be identified says so`() {
        viewModel.onBottlePhotoPicked(bottlePhoto)

        repository.bottleReply.completeExceptionally(CouldNotIdentifyBottleException())

        val state = viewModel.uiState.value
        assertEquals(ChatError.WINE_BOTTLE_NOT_READ, state.error)
        assertFalse(state.isWaiting)
        assertTrue(state.messages.isEmpty())
    }

    @Test
    fun `any other failure to describe the bottle is a general error`() {
        viewModel.onBottlePhotoPicked(bottlePhoto)

        // Not an IOException: a failed HTTP request or an unexpected reply must not crash the app either.
        repository.bottleReply.completeExceptionally(IllegalStateException("OpenAI response had no reply text"))

        val state = viewModel.uiState.value
        assertEquals(ChatError.SOMETHING_WENT_WRONG, state.error)
        assertFalse(state.isWaiting)
    }

    @Test
    fun `a bottle photo that cannot be read is a general error and nothing is sent`() {
        encoder.failure = IOException("not an image")

        viewModel.onBottlePhotoPicked(bottlePhoto)

        val state = viewModel.uiState.value
        assertEquals(ChatError.SOMETHING_WENT_WRONG, state.error)
        assertFalse(state.isWaiting)
        assertTrue(repository.bottlePhotos.isEmpty())
    }

    @Test
    fun `a bottle photo is ignored while a request is in progress`() {
        viewModel.onSendMessage("Hi")

        viewModel.onBottlePhotoPicked(bottlePhoto)

        assertTrue(encoder.encoded.isEmpty())
        assertTrue(repository.bottlePhotos.isEmpty())
        assertEquals(listOf(bottlePhoto), cameraFiles.discarded)
    }

    @Test
    fun `a bottle photo is ignored while a menu is being read`() {
        viewModel.onMenuPhotoPicked(menuPhoto)

        viewModel.onBottlePhotoPicked(bottlePhoto)

        assertTrue(repository.bottlePhotos.isEmpty())
        assertEquals(listOf(bottlePhoto), cameraFiles.discarded)
    }

    @Test
    fun `a menu photo is ignored while a bottle is being described`() {
        viewModel.onBottlePhotoPicked(bottlePhoto)

        viewModel.onMenuPhotoPicked(menuPhoto)

        assertTrue(repository.menuPhotos.isEmpty())
        assertEquals(listOf(menuPhoto), cameraFiles.discarded)
    }

    @Test
    fun `a message is ignored while a bottle is being described`() {
        viewModel.onBottlePhotoPicked(bottlePhoto)

        viewModel.onSendMessage("Hi")

        assertTrue(repository.requests.isEmpty())
        assertTrue(viewModel.uiState.value.messages.isEmpty())
    }

    @Test
    fun `chat works again after a bottle`() {
        viewModel.onBottlePhotoPicked(bottlePhoto)
        repository.bottleReply.complete("A lovely white.")

        viewModel.onSendMessage("What pairs with it?")

        assertEquals(listOf("What pairs with it?"), repository.requests)
    }

    @Test
    fun `the bottle photo is discarded once it has been read, whether or not that worked`() {
        viewModel.onBottlePhotoPicked(bottlePhoto)
        repository.bottleReply.complete("A lovely white.")
        assertEquals(listOf(bottlePhoto), cameraFiles.discarded)

        encoder.failure = IOException("not an image")
        viewModel.onBottlePhotoPicked("content://bottle/2")

        assertEquals(listOf(bottlePhoto, "content://bottle/2"), cameraFiles.discarded)
    }

    @Test
    fun `the bottle photo is discarded when the description fails`() {
        viewModel.onBottlePhotoPicked(bottlePhoto)

        repository.bottleReply.completeExceptionally(CouldNotIdentifyBottleException())

        assertEquals(listOf(bottlePhoto), cameraFiles.discarded)
    }

    // --- Taking the bottle photo with the camera ---

    @Test
    fun `asking to take a bottle photo returns a camera target`() {
        val target = viewModel.onTakeBottlePhotoRequested()

        assertEquals(cameraFiles.created.single(), target)
    }

    @Test
    fun `the bottle photo the camera took is described`() {
        val target = viewModel.onTakeBottlePhotoRequested()

        viewModel.onBottlePhotoTaken(true)

        assertEquals(listOf(target), encoder.encoded)
        assertEquals(1, repository.bottlePhotos.size)
        assertTrue(viewModel.uiState.value.isWaiting)
    }

    @Test
    fun `backing out of the camera for a bottle discards the target and asks nothing`() {
        val target = viewModel.onTakeBottlePhotoRequested()

        viewModel.onBottlePhotoTaken(false)

        assertEquals(listOf(target), cameraFiles.discarded)
        assertTrue(encoder.encoded.isEmpty())
        assertEquals(ChatUiState(), viewModel.uiState.value)
    }

    @Test
    fun `a camera answer for a bottle with no photo requested is ignored`() {
        viewModel.onBottlePhotoTaken(true)

        assertTrue(encoder.encoded.isEmpty())
        assertEquals(ChatUiState(), viewModel.uiState.value)
    }

    @Test
    fun `asking again for a bottle photo discards the target that was never used`() {
        val first = viewModel.onTakeBottlePhotoRequested()

        val second = viewModel.onTakeBottlePhotoRequested()

        assertEquals(listOf(first), cameraFiles.discarded)
        viewModel.onBottlePhotoTaken(true)
        assertEquals(listOf(second), encoder.encoded)
    }

    @Test
    fun `a camera answer for a bottle counts once`() {
        viewModel.onTakeBottlePhotoRequested()
        viewModel.onBottlePhotoTaken(true)
        repository.bottleReply.complete("A lovely white.")

        viewModel.onBottlePhotoTaken(true)

        assertEquals(1, encoder.encoded.size)
    }

    @Test
    fun `the camera answer for a bottle still works if the process was recreated while the camera was open`() {
        val target = viewModel.onTakeBottlePhotoRequested()
        val recreated = newViewModel(savedStateHandle = savedStateHandle)

        recreated.onBottlePhotoTaken(true)

        assertEquals(listOf(target), encoder.encoded)
        assertEquals(1, repository.bottlePhotos.size)
    }

    @Test
    fun `a bottle photo the camera took while a request is in progress is discarded`() {
        val target = viewModel.onTakeBottlePhotoRequested()
        viewModel.onSendMessage("Hi")

        viewModel.onBottlePhotoTaken(true)

        assertEquals(listOf(target), cameraFiles.discarded)
        assertTrue(encoder.encoded.isEmpty())
    }
}
