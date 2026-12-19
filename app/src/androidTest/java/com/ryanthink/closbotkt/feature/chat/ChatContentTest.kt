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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ChatContentTest {

    @get:Rule val composeRule = createComposeRule()

    private val sent = mutableListOf<String>()
    private val burgundyChanges = mutableListOf<Boolean>()
    private val uiState = mutableStateOf(ChatUiState())
    private var pickMenuPhotoClicks = 0
    private var takeMenuPhotoClicks = 0
    private var pickBottlePhotoClicks = 0
    private var takeBottlePhotoClicks = 0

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
                    onPickBottlePhoto = { pickBottlePhotoClicks++ },
                    onTakeBottlePhoto = { takeBottlePhotoClicks++ },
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

    @Test
    fun saysSoWhenTheBottleCouldNotBeRead() {
        setContent(ChatUiState(error = ChatError.WINE_BOTTLE_NOT_READ))

        composeRule.onNodeWithText(text(R.string.chat_wine_bottle_not_read)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.chat_error)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.chat_error_no_wines)).assertDoesNotExist()
    }

    // --- The photo buttons ---
    // The input has two buttons, one to read a wine list and one to describe a bottle. Each is an icon (so it is
    // found by its content description) that offers to take a photo or choose one. Only the open button's choices
    // are on screen, so the two sets of choices are told apart by which button was tapped.

    private fun tap(buttonDescription: Int) =
        composeRule.onNodeWithContentDescription(text(buttonDescription)).performClick()

    private fun assertNoPhotoCallbacksExcept(
        menuPick: Int = 0,
        menuTake: Int = 0,
        bottlePick: Int = 0,
        bottleTake: Int = 0,
    ) {
        assertEquals("menu: choose from library", menuPick, pickMenuPhotoClicks)
        assertEquals("menu: take a photo", menuTake, takeMenuPhotoClicks)
        assertEquals("bottle: choose from library", bottlePick, pickBottlePhotoClicks)
        assertEquals("bottle: take a photo", bottleTake, takeBottlePhotoClicks)
    }

    @Test
    fun bothPhotoButtonsAreOffered() {
        setContent()

        composeRule.onNodeWithContentDescription(text(R.string.chat_read_menu)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(text(R.string.chat_analyze_bottle)).assertIsDisplayed()
    }

    @Test
    fun theWaysToAddAPhotoAreHiddenUntilAButtonIsTapped() {
        setContent()

        composeRule.onNodeWithText(text(R.string.chat_menu_take_photo)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.chat_menu_choose_photo)).assertDoesNotExist()
    }

    @Test
    fun theTwoButtonsHaveDifferentDescriptions() {
        assertTrue(text(R.string.chat_read_menu) != text(R.string.chat_analyze_bottle))
    }

    // --- The menu photo ---

    @Test
    fun menuButtonIsEnabled() {
        setContent()

        composeRule.onNodeWithContentDescription(text(R.string.chat_read_menu)).assertIsEnabled()
    }

    @Test
    fun menuButtonIsDisabledWhileWaitingForAReply() {
        setContent(ChatUiState(isWaiting = true))

        composeRule.onNodeWithContentDescription(text(R.string.chat_read_menu)).assertIsNotEnabled()
    }

    @Test
    fun tappingMenuOffersToTakeOrChooseAPhoto() {
        setContent()

        tap(R.string.chat_read_menu)

        composeRule.onNodeWithText(text(R.string.chat_menu_take_photo)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.chat_menu_choose_photo)).assertIsDisplayed()
    }

    @Test
    fun choosingAMenuFromTheLibraryReportsItAndClosesTheChoices() {
        setContent()
        tap(R.string.chat_read_menu)

        composeRule.onNodeWithText(text(R.string.chat_menu_choose_photo)).performClick()

        assertNoPhotoCallbacksExcept(menuPick = 1)
        composeRule.onNodeWithText(text(R.string.chat_menu_choose_photo)).assertDoesNotExist()
    }

    @Test
    fun takingAMenuPhotoReportsItAndClosesTheChoices() {
        setContent()
        tap(R.string.chat_read_menu)

        composeRule.onNodeWithText(text(R.string.chat_menu_take_photo)).performClick()

        assertNoPhotoCallbacksExcept(menuTake = 1)
        composeRule.onNodeWithText(text(R.string.chat_menu_take_photo)).assertDoesNotExist()
    }

    // --- The bottle photo ---

    @Test
    fun bottleButtonIsEnabled() {
        setContent()

        composeRule.onNodeWithContentDescription(text(R.string.chat_analyze_bottle)).assertIsEnabled()
    }

    @Test
    fun bottleButtonIsDisabledWhileWaitingForAReply() {
        setContent(ChatUiState(isWaiting = true))

        composeRule.onNodeWithContentDescription(text(R.string.chat_analyze_bottle)).assertIsNotEnabled()
    }

    @Test
    fun tappingBottleOffersToTakeOrChooseAPhoto() {
        setContent()

        tap(R.string.chat_analyze_bottle)

        composeRule.onNodeWithText(text(R.string.chat_menu_take_photo)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.chat_menu_choose_photo)).assertIsDisplayed()
    }

    @Test
    fun choosingABottleFromTheLibraryReportsItAndClosesTheChoices() {
        setContent()
        tap(R.string.chat_analyze_bottle)

        composeRule.onNodeWithText(text(R.string.chat_menu_choose_photo)).performClick()

        assertNoPhotoCallbacksExcept(bottlePick = 1)
        composeRule.onNodeWithText(text(R.string.chat_menu_choose_photo)).assertDoesNotExist()
    }

    @Test
    fun takingABottlePhotoReportsItAndClosesTheChoices() {
        setContent()
        tap(R.string.chat_analyze_bottle)

        composeRule.onNodeWithText(text(R.string.chat_menu_take_photo)).performClick()

        assertNoPhotoCallbacksExcept(bottleTake = 1)
        composeRule.onNodeWithText(text(R.string.chat_menu_take_photo)).assertDoesNotExist()
    }

    @Test
    fun theChoicesOfOneButtonDoNotStayOpenWhenTheOtherIsUsed() {
        setContent()
        tap(R.string.chat_read_menu)
        composeRule.onNodeWithText(text(R.string.chat_menu_take_photo)).performClick()

        tap(R.string.chat_analyze_bottle)
        composeRule.onNodeWithText(text(R.string.chat_menu_choose_photo)).performClick()

        assertNoPhotoCallbacksExcept(menuTake = 1, bottlePick = 1)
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
