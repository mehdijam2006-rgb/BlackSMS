package com.example

import com.example.data.local.ListEntryEntity
import com.example.data.local.MessageEntity
import com.example.data.repository.SenderListConflictHelper
import com.example.domain.engine.SmsFilterEngine
import com.example.domain.model.BlockSource
import com.example.domain.model.ListEntryType
import com.example.domain.model.ListType
import com.example.domain.model.SenderClassifier
import com.example.domain.model.SenderType
import com.example.domain.model.SmartFilterLevel
import com.example.ui.components.PersianFormatters
import com.example.ui.i18n.AppLanguage
import com.example.ui.viewmodel.BlockedFilterTab
import com.example.ui.viewmodel.BlockedThreadGroupingHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BugFixesUnitTest {

    @Test
    fun `blacklist and whitelist conflict detection matches across +98 and 09 formats`() {
        val entries = listOf(
            ListEntryEntity(
                id = 10L,
                listType = ListType.WHITELIST,
                entryType = ListEntryType.PHONE_NUMBER,
                value = "09123456789"
            ),
            ListEntryEntity(
                id = 20L,
                listType = ListType.BLACKLIST,
                entryType = ListEntryType.ALPHANUMERIC_SENDER,
                value = "AD-SMS"
            )
        )

        val whitelistConflicts = SenderListConflictHelper.findConflictingIds(
            entries = entries,
            targetListType = ListType.WHITELIST,
            senderRaw = "+989123456789"
        )
        assertEquals(listOf(10L), whitelistConflicts)
        assertTrue(
            SenderListConflictHelper.hasMatchingEntry(
                entries = entries,
                listType = ListType.WHITELIST,
                senderRaw = "+989123456789"
            )
        )

        val blacklistConflicts = SenderListConflictHelper.findConflictingIds(
            entries = entries,
            targetListType = ListType.BLACKLIST,
            senderRaw = "ad-sms"
        )
        assertEquals(listOf(20L), blacklistConflicts)
    }

    @Test
    fun `removing conflicting whitelist entry ensures blacklisted sender is actually blocked`() {
        val initialEntries = listOf(
            ListEntryEntity(
                id = 1L,
                listType = ListType.WHITELIST,
                entryType = ListEntryType.PHONE_NUMBER,
                value = "09120001122"
            )
        )

        val conflicts = SenderListConflictHelper.findConflictingIds(
            entries = initialEntries,
            targetListType = ListType.WHITELIST,
            senderRaw = "+989120001122"
        )
        val updatedEntries = initialEntries.filterNot { it.id in conflicts } + ListEntryEntity(
            id = 2L,
            listType = ListType.BLACKLIST,
            entryType = ListEntryType.PHONE_NUMBER,
            value = "+989120001122"
        )

        val decision = SmsFilterEngine.evaluate(
            senderRaw = "09120001122",
            body = "سلام",
            rules = emptyList(),
            listEntries = updatedEntries,
            smartLevel = SmartFilterLevel.OFF
        )
        assertTrue(decision.shouldBlock)
        assertEquals(BlockSource.BLACKLIST, decision.blockSource)
    }

    @Test
    fun `blocked thread grouping aggregates same normalized sender formats together`() {
        val tKey = SenderClassifier.extractThreadKey("+989123456789")
        val messages = listOf(
            MessageEntity(
                id = 1L,
                threadKey = tKey,
                senderRaw = "09123456789",
                senderType = SenderType.PHONE_NUMBER,
                body = "پیام اسپم اول",
                timestamp = 1000L,
                isOutgoing = false,
                isBlocked = true,
                blockSource = BlockSource.BLACKLIST
            ),
            MessageEntity(
                id = 2L,
                threadKey = tKey,
                senderRaw = "+989123456789",
                senderType = SenderType.PHONE_NUMBER,
                body = "پیام اسپم دوم",
                timestamp = 2000L,
                isOutgoing = false,
                isBlocked = true,
                blockSource = BlockSource.SMART_ENGINE
            )
        )

        val grouped = BlockedThreadGroupingHelper.groupIntoThreads(
            messages = messages,
            contactLookup = emptyMap(),
            query = "",
            tab = BlockedFilterTab.ALL
        )
        assertEquals(1, grouped.size)
        assertEquals(2, grouped.first().messageCount)
        assertEquals("پیام اسپم دوم", grouped.first().lastBody)
    }

    @Test
    fun `persian formatters format digits per language without shared locale mutation`() {
        val enTime = PersianFormatters.formatTimeOnly(1_700_000_000_000L, AppLanguage.EN)
        val faTime = PersianFormatters.formatTimeOnly(1_700_000_000_000L, AppLanguage.FA)
        assertTrue(enTime.all { it in '0'..'9' || it == ':' })
        assertFalse(faTime.any { it in '0'..'9' })
        assertTrue(faTime.contains(':'))
    }
}
