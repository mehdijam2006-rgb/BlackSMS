package com.example

import com.example.data.local.ListEntryEntity
import com.example.data.repository.SmartSmsRepository
import com.example.domain.engine.SmsFilterEngine
import com.example.domain.model.BlockSource
import com.example.domain.model.ListEntryType
import com.example.domain.model.ListType
import com.example.domain.model.SmartFilterLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultPhraseFilterUnitTest {

    @Test
    fun `default blocked phrases include laghv11 variants and block matching messages`() {
        assertEquals(listOf("لغو11", "لغو 11"), SmartSmsRepository.DEFAULT_BLOCKED_PHRASES)

        val entries = SmartSmsRepository.DEFAULT_BLOCKED_PHRASES.mapIndexed { index, phrase ->
            ListEntryEntity(
                id = (index + 1).toLong(),
                listType = ListType.BLACKLIST,
                entryType = ListEntryType.PHRASE,
                value = phrase
            )
        }

        val matchingBodies = listOf(
            "برای عدم دریافت پیامک لغو11 را ارسال کنید",
            "جهت غیرفعالسازی: لغو 11",
            "ارسال لغو۱۱ به سرشماره",
            "لغو ۱۱"
        )

        for (body in matchingBodies) {
            val decision = SmsFilterEngine.evaluate(
                senderRaw = "+989123456789",
                body = body,
                rules = emptyList(),
                listEntries = entries,
                smartLevel = SmartFilterLevel.OFF
            )
            assertTrue("Expected blocked for body: $body", decision.shouldBlock)
            assertEquals(BlockSource.BLACKLIST, decision.blockSource)
        }

        // Removing the default entries stops blocking those phrases
        val afterRemoval = SmsFilterEngine.evaluate(
            senderRaw = "+989123456789",
            body = "جهت غیرفعالسازی: لغو 11",
            rules = emptyList(),
            listEntries = emptyList(),
            smartLevel = SmartFilterLevel.OFF
        )
        assertFalse(afterRemoval.shouldBlock)
    }
}
