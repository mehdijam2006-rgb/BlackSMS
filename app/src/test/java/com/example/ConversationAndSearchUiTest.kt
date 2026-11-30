package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.LayoutDirection
import com.example.data.local.DeliveryStatus
import com.example.data.local.MessageEntity
import com.example.domain.model.SenderType
import com.example.ui.i18n.EnglishStrings
import com.example.ui.i18n.LocalStrings
import com.example.ui.i18n.PersianStrings
import com.example.ui.screens.BlockedConversationScreen
import com.example.ui.screens.BlockedScreen
import com.example.ui.screens.ConversationScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.SmartSmsTheme
import com.example.ui.viewmodel.BlockedFilterTab
import com.example.ui.viewmodel.BlockedThreadSummary
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ConversationAndSearchUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleMessage(
        id: Long,
        body: String,
        isOutgoing: Boolean,
        timestamp: Long = 1_700_000_000_000L + id * 1_000L
    ) = MessageEntity(
        id = id,
        threadKey = "09121234567",
        senderRaw = "+989121234567",
        senderType = SenderType.PHONE_NUMBER,
        body = body,
        timestamp = timestamp,
        isBlocked = false,
        blockSource = null,
        blockReason = null,
        smartScore = 0,
        matchedRuleId = null,
        isRead = true,
        isOutgoing = isOutgoing,
        simSlot = 1,
        deliveryStatus = if (isOutgoing) DeliveryStatus.DELIVERED else DeliveryStatus.NONE
    )

    @Test
    fun `chat bubble sides stay outgoing right and incoming left in both English LTR and Persian RTL`() {
        val incoming = sampleMessage(id = 1L, body = "Incoming hello", isOutgoing = false)
        val outgoing = sampleMessage(id = 2L, body = "Outgoing reply", isOutgoing = true)

        // Check English (LTR)
        composeRule.setContent {
            SmartSmsTheme(themeMode = AppThemeMode.DARK) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Ltr,
                    LocalStrings provides EnglishStrings
                ) {
                    ConversationScreen(
                        threadKey = "09121234567",
                        messages = listOf(incoming, outgoing),
                        resolvedContact = null,
                        activeSims = emptyList(),
                        onBack = {},
                        onMarkRead = {},
                        onSendSms = { _, _, _, _ -> },
                        onWhitelistSender = {},
                        onBlockSenderAndExit = {},
                        onBlockSingleMessage = { _, _ -> },
                        onDeleteSingleMessage = {},
                        onForwardText = {},
                        onShowMessage = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        val incomingBoundsEn = composeRule.onNodeWithTag("message_bubble_1")
            .fetchSemanticsNode().boundsInRoot
        val outgoingBoundsEn = composeRule.onNodeWithTag("message_bubble_2")
            .fetchSemanticsNode().boundsInRoot

        assertTrue(
            "In English (LTR), outgoing bubble (right=${outgoingBoundsEn.right}) must be to the right of incoming bubble (left=${incomingBoundsEn.left})",
            outgoingBoundsEn.left > incomingBoundsEn.left && outgoingBoundsEn.right > incomingBoundsEn.right
        )
    }

    @Test
    fun `chat bubble sides stay outgoing right and incoming left in Persian RTL`() {
        val incoming = sampleMessage(id = 11L, body = "پیام دریافتی", isOutgoing = false)
        val outgoing = sampleMessage(id = 12L, body = "پاسخ من", isOutgoing = true)

        composeRule.setContent {
            SmartSmsTheme(themeMode = AppThemeMode.DARK) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalStrings provides PersianStrings
                ) {
                    ConversationScreen(
                        threadKey = "09121234567",
                        messages = listOf(incoming, outgoing),
                        resolvedContact = null,
                        activeSims = emptyList(),
                        onBack = {},
                        onMarkRead = {},
                        onSendSms = { _, _, _, _ -> },
                        onWhitelistSender = {},
                        onBlockSenderAndExit = {},
                        onBlockSingleMessage = { _, _ -> },
                        onDeleteSingleMessage = {},
                        onForwardText = {},
                        onShowMessage = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        val incomingBoundsFa = composeRule.onNodeWithTag("message_bubble_11")
            .fetchSemanticsNode().boundsInRoot
        val outgoingBoundsFa = composeRule.onNodeWithTag("message_bubble_12")
            .fetchSemanticsNode().boundsInRoot

        assertTrue(
            "In Persian (RTL), outgoing bubble must be to the right of incoming bubble",
            outgoingBoundsFa.left > incomingBoundsFa.left && outgoingBoundsFa.right > incomingBoundsFa.right
        )
    }

    @Test
    fun `in-chat search icon opens search bar and counts all 50 matching سلام messages`() {
        val fiftyMessages = (1..50).map { i ->
            sampleMessage(
                id = i.toLong(),
                body = "سلام شماره $i",
                isOutgoing = i % 2 == 0
            )
        }

        composeRule.setContent {
            SmartSmsTheme(themeMode = AppThemeMode.DARK) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalStrings provides PersianStrings
                ) {
                    ConversationScreen(
                        threadKey = "09121234567",
                        messages = fiftyMessages,
                        resolvedContact = null,
                        activeSims = emptyList(),
                        onBack = {},
                        onMarkRead = {},
                        onSendSms = { _, _, _, _ -> },
                        onWhitelistSender = {},
                        onBlockSenderAndExit = {},
                        onBlockSingleMessage = { _, _ -> },
                        onDeleteSingleMessage = {},
                        onForwardText = {},
                        onShowMessage = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("conversation_search_btn").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("conversation_search_input").performTextInput("سلام")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("conversation_search_counter").assertIsDisplayed()
        val counterResults = composeRule.onAllNodesWithText("۵۰", substring = true).fetchSemanticsNodes()
        assertTrue("Expected counter to display 50 matches", counterResults.isNotEmpty())
    }

    @Test
    fun `blocked screen groups same-sender spam into one thread and unified chat renders all messages`() {
        val threadKey = "09120001122"
        val spam1 = sampleMessage(id = 77L, body = "پیام اسپم اول برای انتخاب متن", isOutgoing = false)
            .copy(isBlocked = true, threadKey = threadKey, senderRaw = "+989120001122")
        val spam2 = sampleMessage(id = 78L, body = "پیام اسپم دوم از همان فرستنده", isOutgoing = false)
            .copy(isBlocked = true, threadKey = threadKey, senderRaw = "+989120001122")
        val groupedThread = BlockedThreadSummary(
            threadKey = threadKey,
            senderDisplay = "+989120001122",
            senderRaw = "+989120001122",
            senderType = SenderType.PHONE_NUMBER,
            lastBody = spam2.body,
            lastTimestamp = spam2.timestamp,
            messageCount = 2,
            lastBlockSource = null,
            maxSmartScore = 0
        )
        var openedKey: String? = null

        composeRule.setContent {
            SmartSmsTheme(themeMode = AppThemeMode.DARK) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalStrings provides PersianStrings
                ) {
                    if (openedKey == null) {
                        BlockedScreen(
                            blockedThreads = listOf(groupedThread),
                            searchQuery = "",
                            activeFilter = BlockedFilterTab.ALL,
                            selectedThreadKeys = emptySet(),
                            onSearchChange = {},
                            onFilterChange = {},
                            onOpenThread = { openedKey = it },
                            onToggleSelect = {},
                            onSelectAll = {},
                            onClearSelection = {},
                            onRestoreThread = { _, _, _ -> },
                            onDeleteThread = {},
                            onDeleteSelected = {}
                        )
                    } else {
                        BlockedConversationScreen(
                            threadKey = threadKey,
                            messages = listOf(spam1, spam2),
                            resolvedContact = null,
                            activeSims = emptyList(),
                            onBack = {},
                            onRestoreThread = { _, _ -> },
                            onDeleteThread = {},
                            onRestoreSingleMessage = { _, _ -> },
                            onDeleteSingleMessage = {},
                            onShowMessage = {}
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("blocked_thread_card_$threadKey").assertIsDisplayed()
        composeRule.onNodeWithTag("blocked_thread_count_$threadKey").assertIsDisplayed()
        composeRule.onNodeWithTag("view_blocked_thread_btn_$threadKey").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("blocked_chat_body_77").assertIsDisplayed()
        composeRule.onNodeWithTag("blocked_chat_body_78").assertIsDisplayed()
        composeRule.onRoot().assertIsDisplayed()
    }
}
