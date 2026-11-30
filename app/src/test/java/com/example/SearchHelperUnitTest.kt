package com.example

import com.example.data.local.DeliveryStatus
import com.example.data.local.MessageEntity
import com.example.data.local.ThreadSummary
import com.example.domain.model.PersianTextNormalizer
import com.example.domain.model.SenderType
import com.example.ui.viewmodel.InboxFilterTab
import com.example.ui.viewmodel.ThreadSearchHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchHelperUnitTest {

    @Test
    fun `findMatchingMessages returns all 50 matching messages for سلام in one conversation`() {
        val threadKey = "09127778899"
        val baseTime = 1_700_000_000_000L
        val messages = (1..50).map { i ->
            MessageEntity(
                id = i.toLong(),
                threadKey = threadKey,
                senderRaw = "+989127778899",
                senderType = SenderType.PHONE_NUMBER,
                body = "سلام پیام شماره $i",
                timestamp = baseTime + i * 1_000L,
                isOutgoing = i % 2 == 0,
                isRead = true,
                simSlot = 1,
                deliveryStatus = if (i % 2 == 0) DeliveryStatus.SENT else DeliveryStatus.NONE
            )
        } + MessageEntity(
            id = 51L,
            threadKey = threadKey,
            senderRaw = "+989127778899",
            senderType = SenderType.PHONE_NUMBER,
            body = "آخرین پیام بدون کلیدواژه",
            timestamp = baseTime + 100_000L,
            isOutgoing = false,
            isRead = true
        ) + MessageEntity(
            id = 52L,
            threadKey = threadKey,
            senderRaw = "+989127778899",
            senderType = SenderType.PHONE_NUMBER,
            body = "سلام پیام اسپم مسدودشده",
            timestamp = baseTime + 101_000L,
            isBlocked = true,
            isOutgoing = false,
            isRead = true
        )

        val thread = ThreadSummary(
            threadKey = threadKey,
            senderDisplay = "+989127778899",
            senderRaw = "+989127778899",
            senderType = SenderType.PHONE_NUMBER,
            contactName = "مخاطب تست",
            lastBody = "آخرین پیام بدون کلیدواژه",
            lastTimestamp = baseTime + 100_000L,
            unreadCount = 0,
            messageCount = 51,
            isArchived = false,
            isPinned = false,
            lastSimSlot = 1,
            hasMms = false
        )

        val matchedThreads = ThreadSearchHelper.filterThreads(
            threads = listOf(thread),
            allMessages = messages.filter { !it.isBlocked },
            query = "سلام",
            tab = InboxFilterTab.ALL
        )
        assertEquals(1, matchedThreads.size)

        val allMatches = ThreadSearchHelper.findMatchingMessages(
            threads = listOf(thread),
            allMessages = messages,
            query = "سلام",
            tab = InboxFilterTab.ALL
        )
        assertEquals(50, allMatches.size)
        assertEquals(50L, allMatches.first().message.id)
        assertEquals(1L, allMatches.last().message.id)
        assertTrue(allMatches.all { it.threadTitle == "مخاطب تست" && it.matchRanges.size == 1 })
    }

    @Test
    fun `findNormalizedMatchRanges maps Persian Arabic diacritics digits and multiple hits accurately`() {
        val text = "سَلام دوست من! سلام دوباره و سلام پایانی"
        val ranges = PersianTextNormalizer.findNormalizedMatchRanges(text, "سلام")
        assertEquals(3, ranges.size)
        assertEquals("سَلام", text.substring(ranges[0].first, ranges[0].last + 1))
        assertEquals("سلام", text.substring(ranges[1].first, ranges[1].last + 1))
        assertEquals("سلام", text.substring(ranges[2].first, ranges[2].last + 1))

        val arabicText = "کد پيگيري ۴۸۲۹۱۰ و يادآوري"
        val arabicRanges = PersianTextNormalizer.findNormalizedMatchRanges(arabicText, "پیگیری")
        assertEquals(1, arabicRanges.size)
        assertEquals("پيگيري", arabicText.substring(arabicRanges[0].first, arabicRanges[0].last + 1))
    }

    @Test
    fun `blocked spam messages from the same sender are grouped into one unified thread`() {
        val sameSenderThreadKey = "09120001122"
        val otherSenderThreadKey = "AD-SHOP"
        val baseTime = 1_700_000_000_000L
        val blockedMessages = listOf(
            MessageEntity(
                id = 1L,
                threadKey = sameSenderThreadKey,
                senderRaw = "+989120001122",
                senderType = SenderType.PHONE_NUMBER,
                body = "تبلیغ اول از همان شماره",
                timestamp = baseTime + 1_000L,
                isBlocked = true
            ),
            MessageEntity(
                id = 2L,
                threadKey = sameSenderThreadKey,
                senderRaw = "09120001122",
                senderType = SenderType.PHONE_NUMBER,
                body = "تبلیغ دوم از همان شماره",
                timestamp = baseTime + 5_000L,
                isBlocked = true
            ),
            MessageEntity(
                id = 3L,
                threadKey = otherSenderThreadKey,
                senderRaw = "AD-SHOP",
                senderType = SenderType.ALPHANUMERIC,
                body = "فروشگاه تخفیف ویژه",
                timestamp = baseTime + 3_000L,
                isBlocked = true
            )
        )

        val grouped = com.example.ui.viewmodel.BlockedThreadGroupingHelper.groupIntoThreads(
            messages = blockedMessages,
            contactLookup = emptyMap(),
            query = "",
            tab = com.example.ui.viewmodel.BlockedFilterTab.ALL
        )

        assertEquals(2, grouped.size)
        assertEquals(sameSenderThreadKey, grouped[0].threadKey)
        assertEquals(2, grouped[0].messageCount)
        assertEquals("تبلیغ دوم از همان شماره", grouped[0].lastBody)

        assertEquals(otherSenderThreadKey, grouped[1].threadKey)
        assertEquals(1, grouped[1].messageCount)
    }
}
