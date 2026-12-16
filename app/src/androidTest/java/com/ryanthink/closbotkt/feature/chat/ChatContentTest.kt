package com.ryanthink.closbotkt.feature.chat

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.input.ImeAction
import androidx.test.platform.app.InstrumentationRegistry
import com.ryanthink.closbotkt.R
import com.ryanthink.closbotkt.ui.theme.ClosBotTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ChatContentTest {

    @get:Rule val composeRule = createComposeRule()

    private val sent = mutableListOf<String>()
    private val burgundyChanges = mutableListOf<Boolean>()
    private val uiState = mutableStateOf(ChatUiState())
    private var pickMenuPhotoClicks = 0
    private var takeMenuPhotoClicks = 0

    private fun text(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private fun setContent(state: ChatUiState = ChatUiState()) {
        uiState.value = state
        composeRule.setContent {
            ClosBotTheme {
                ChatContent(
                    state = uiState.value,
                    onSendMessage = { sent += it },
                    onBurgundyFocusChange = { burgundyChanges += it },
                    onPickMenuPhoto = { pickMenuPhotoClicks++ },
                    onTakeMenuPhoto = { takeMenuPhotoClicks++ },
                )
            }
        }
    }

    @Test
    fun showsTheGreetingBeforeAnyMessages() {
        setContent()

        composeRule.onNodeWithText(text(R.string.chat_greeting)).assertIsDisplayed()
    }

    @Test
    fun showsBothSidesOfTheConversation() {
        setContent(
            ChatUiState(
                messages =
                    listOf(
                        ChatMessage("What pairs with duck?", ChatSender.USER),
                        ChatMessage("Try a Pinot Noir.", ChatSender.ASSISTANT),
                    )
            )
        )

        composeRule.onNodeWithText("What pairs with duck?").assertIsDisplayed()
        composeRule.onNodeWithText("Try a Pinot Noir.").assertIsDisplayed()
    }

    // --- Sending with the keyboard ---
    // There is no Send button: the keyboard's action key sends the message. That key cannot be disabled, so the
    // screen itself must refuse to send when there is nothing to send or a reply is still on its way.

    private fun type(text: String) = composeRule.onNodeWithText(text(R.string.chat_input_hint)).performTextInput(text)

    private fun pressKeyboardSend() = composeRule.onNode(hasSetTextAction()).performImeAction()

    @Test
    fun theKeyboardsActionKeyIsSend() {
        setContent()

        composeRule
            .onNode(hasSetTextAction())
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ImeAction, ImeAction.Send))
    }

    @Test
    fun thereIsNoSendButton() {
        setContent()

        composeRule.onNodeWithText("Send").assertDoesNotExist()
    }

    @Test
    fun theKeyboardsSendKeyReportsTheTextAndClearsTheField() {
        setContent()
        type("Hi")

        pressKeyboardSend()

        assertEquals(listOf("Hi"), sent)
        composeRule.onNodeWithText("Hi").assertDoesNotExist()
    }

    @Test
    fun theKeyboardsSendKeyDoesNothingWhileTheFieldIsBlank() {
        setContent()
        type("   ")

        pressKeyboardSend()

        assertEquals(emptyList<String>(), sent)
    }

    @Test
    fun theKeyboardsSendKeyKeepsTheDraftWhileWaitingForAReply() {
        setContent(ChatUiState(isWaiting = true))
        type("Hi")

        pressKeyboardSend()

        assertEquals(emptyList<String>(), sent)
        composeRule.onNodeWithText("Hi").assertIsDisplayed()
    }

    @Test
    fun aDraftKeptWhileWaitingCanBeSentOnceTheReplyArrives() {
        setContent(ChatUiState(isWaiting = true))
        type("Hi")
        pressKeyboardSend()

        uiState.value = ChatUiState(isWaiting = false)
        pressKeyboardSend()

        assertEquals(listOf("Hi"), sent)
    }

    @Test
    fun showsAnErrorMessageWhenTheLastSendFailed() {
        setContent(ChatUiState(error = ChatError.SOMETHING_WENT_WRONG))

        composeRule.onNodeWithText(text(R.string.chat_error)).assertIsDisplayed()
    }

    @Test
    fun showsNoErrorWhenNothingWentWrong() {
        setContent()

        composeRule.onNodeWithText(text(R.string.chat_error)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.chat_error_no_wines)).assertDoesNotExist()
    }

    @Test
    fun saysSoWhenNoWinesWereFoundOnTheMenu() {
        setContent(ChatUiState(error = ChatError.NO_WINES_ON_MENU))

        composeRule.onNodeWithText(text(R.string.chat_error_no_wines)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.chat_error)).assertDoesNotExist()
    }

    // --- The menu photo ---

    @Test
    fun offersAMenuButton() {
        setContent()

        composeRule.onNodeWithContentDescription(text(R.string.chat_menu)).assertIsDisplayed().assertIsEnabled()
    }

    @Test
    fun menuButtonIsDisabledWhileWaitingForAReply() {
        setContent(ChatUiState(isWaiting = true))

        composeRule.onNodeWithContentDescription(text(R.string.chat_menu)).assertIsNotEnabled()
    }

    @Test
    fun theWaysToAddAPhotoAreHiddenUntilTheMenuButtonIsTapped() {
        setContent()

        composeRule.onNodeWithText(text(R.string.chat_menu_take_photo)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.chat_menu_choose_photo)).assertDoesNotExist()
    }

    @Test
    fun tappingMenuOffersToTakeOrChooseAPhoto() {
        setContent()

        composeRule.onNodeWithContentDescription(text(R.string.chat_menu)).performClick()

        composeRule.onNodeWithText(text(R.string.chat_menu_take_photo)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.chat_menu_choose_photo)).assertIsDisplayed()
    }

    @Test
    fun choosingFromTheLibraryReportsItAndClosesTheChoices() {
        setContent()
        composeRule.onNodeWithContentDescription(text(R.string.chat_menu)).performClick()

        composeRule.onNodeWithText(text(R.string.chat_menu_choose_photo)).performClick()

        assertEquals(1, pickMenuPhotoClicks)
        assertEquals(0, takeMenuPhotoClicks)
        composeRule.onNodeWithText(text(R.string.chat_menu_choose_photo)).assertDoesNotExist()
    }

    @Test
    fun takingAPhotoReportsItAndClosesTheChoices() {
        setContent()
        composeRule.onNodeWithContentDescription(text(R.string.chat_menu)).performClick()

        composeRule.onNodeWithText(text(R.string.chat_menu_take_photo)).performClick()

        assertEquals(1, takeMenuPhotoClicks)
        assertEquals(0, pickMenuPhotoClicks)
        composeRule.onNodeWithText(text(R.string.chat_menu_take_photo)).assertDoesNotExist()
    }

    @Test
    fun showsTheBurgundySwitchOnByDefault() {
        setContent()

        composeRule.onNodeWithText(text(R.string.chat_burgundy_focus)).assertIsDisplayed()
        composeRule.onNode(isToggleable()).assertIsOn()
    }

    @Test
    fun showsTheBurgundySwitchOffWhenTheSettingIsOff() {
        setContent(ChatUiState(burgundyFocus = false))

        composeRule.onNode(isToggleable()).assertIsOff()
    }

    @Test
    fun turningTheSwitchOffReportsTheChange() {
        setContent(ChatUiState(burgundyFocus = true))

        composeRule.onNode(isToggleable()).performClick()

        assertEquals(listOf(false), burgundyChanges)
    }

    @Test
    fun turningTheSwitchOnReportsTheChange() {
        setContent(ChatUiState(burgundyFocus = false))

        composeRule.onNode(isToggleable()).performClick()

        assertEquals(listOf(true), burgundyChanges)
    }

    // --- Markdown in replies ---
    // The assistant is asked to reply in markdown. These tests say what the user should see instead of the raw
    // symbols. The user's own messages are plain text and are never formatted.

    private fun assistantSays(text: String) =
        setContent(ChatUiState(messages = listOf(ChatMessage(text, ChatSender.ASSISTANT))))

    @Test
    fun showsBoldTextInAReplyWithoutTheAsterisks() {
        assistantSays("Try a **Pinot Noir** with duck.")

        composeRule.onNodeWithText("Try a Pinot Noir with duck.").assertIsDisplayed()
        composeRule.onNodeWithText("**", substring = true).assertDoesNotExist()
    }

    @Test
    fun showsAHeadingInAReplyWithoutTheHash() {
        assistantSays("# Burgundy whites\n\nChablis is a good start.")

        composeRule.onNodeWithText("Burgundy whites").assertIsDisplayed()
        composeRule.onNodeWithText("#", substring = true).assertDoesNotExist()
    }

    @Test
    fun showsEachListItemInAReplyWithoutTheDash() {
        assistantSays("Try these:\n\n- Chablis\n- Meursault")

        composeRule.onNodeWithText("Chablis").assertIsDisplayed()
        composeRule.onNodeWithText("Meursault").assertIsDisplayed()
        composeRule.onNodeWithText("- ", substring = true).assertDoesNotExist()
    }

    @Test
    fun showsAUsersMessageExactlyAsTyped() {
        setContent(ChatUiState(messages = listOf(ChatMessage("I like **bold** wines", ChatSender.USER))))

        composeRule.onNodeWithText("I like **bold** wines").assertIsDisplayed()
    }
}
