package com.example.ui.viewmodel

import android.app.Application
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppSettings
import com.example.data.local.ComposeDraft
import com.example.data.local.DeliveryStatus
import com.example.data.local.ListEntryEntity
import com.example.data.local.MessageDraft
import com.example.data.local.MessageEntity
import com.example.data.local.SettingsPreferences
import com.example.data.local.SmartSmsDatabase
import com.example.data.local.ThreadSummary
import com.example.data.repository.SmartSmsRepository
import com.example.domain.model.BlockSource
import com.example.domain.model.ListEntryType
import com.example.domain.model.ListType
import com.example.domain.model.MatchType
import com.example.domain.model.PersianTextNormalizer
import com.example.domain.model.SenderClassifier
import com.example.domain.model.SenderType
import com.example.domain.model.SmartFilterLevel
import com.example.sms.DefaultSmsHelper
import com.example.sms.DeviceContact
import com.example.sms.DeviceContactsManager
import com.example.sms.DeviceSmsManager
import com.example.sms.ResolvedContact
import com.example.sms.SimCardInfo
import com.example.ui.components.SystemSmsLauncher
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.EnglishStrings
import com.example.ui.i18n.PersianStrings
import com.example.ui.theme.AppThemeMode
import com.example.util.SmsNotificationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class InboxFilterTab { ALL, UNREAD, ARCHIVED }
enum class BlockedFilterTab { ALL, SMART, MANUAL, ALPHANUMERIC }

data class SearchMessageMatch(
    val message: MessageEntity,
    val threadTitle: String,
    val isArchived: Boolean,
    val matchRanges: List<IntRange>
)

data class BlockedThreadSummary(
    val threadKey: String,
    val senderDisplay: String,
    val senderRaw: String,
    val senderType: SenderType,
    val contactName: String? = null,
    val contactPhotoUri: String? = null,
    val lastBody: String,
    val lastTimestamp: Long,
    val messageCount: Int,
    val lastBlockSource: BlockSource?,
    val maxSmartScore: Int,
    val lastSimSlot: Int = 1,
    val hasMms: Boolean = false
) {
    val displayTitle: String
        get() = contactName?.takeIf { it.isNotBlank() } ?: senderDisplay
}

class SmartSmsViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val database = SmartSmsDatabase.getInstance(application)
    private val settingsPrefs = SettingsPreferences(application)
    private val repository = SmartSmsRepository(
        messageDao = database.messageDao(),
        filterRuleDao = database.filterRuleDao(),
        listEntryDao = database.listEntryDao(),
        settingsPrefs = settingsPrefs
    )

    private val _inboxSearch = MutableStateFlow("")
    val inboxSearch: StateFlow<String> = _inboxSearch.asStateFlow()

    private val _inboxFilter = MutableStateFlow(InboxFilterTab.ALL)
    val inboxFilter: StateFlow<InboxFilterTab> = _inboxFilter.asStateFlow()

    private val _selectedThreadKeys = MutableStateFlow<Set<String>>(emptySet())
    val selectedThreadKeys: StateFlow<Set<String>> = _selectedThreadKeys.asStateFlow()

    private val _blockedSearch = MutableStateFlow("")
    val blockedSearch: StateFlow<String> = _blockedSearch.asStateFlow()

    private val _blockedFilter = MutableStateFlow(BlockedFilterTab.ALL)
    val blockedFilter: StateFlow<BlockedFilterTab> = _blockedFilter.asStateFlow()

    private val _selectedBlockedIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedBlockedIds: StateFlow<Set<Long>> = _selectedBlockedIds.asStateFlow()

    private val _selectedBlockedThreadKeys = MutableStateFlow<Set<String>>(emptySet())
    val selectedBlockedThreadKeys: StateFlow<Set<String>> = _selectedBlockedThreadKeys.asStateFlow()

    private val _hasSmsPermissions = MutableStateFlow(DefaultSmsHelper.hasAllSmsPermissions(appContext))
    val hasSmsPermissions: StateFlow<Boolean> = _hasSmsPermissions.asStateFlow()

    private val _hasReadSmsPermission = MutableStateFlow(DefaultSmsHelper.hasReadSmsPermission(appContext))
    val hasReadSmsPermission: StateFlow<Boolean> = _hasReadSmsPermission.asStateFlow()

    private val _hasContactsPermission = MutableStateFlow(DefaultSmsHelper.hasContactsPermission(appContext))
    val hasContactsPermission: StateFlow<Boolean> = _hasContactsPermission.asStateFlow()

    private val _isDefaultSmsApp = MutableStateFlow(DefaultSmsHelper.isDefaultSmsApp(appContext))
    val isDefaultSmsApp: StateFlow<Boolean> = _isDefaultSmsApp.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _contacts = MutableStateFlow<List<DeviceContact>>(emptyList())
    val contacts: StateFlow<List<DeviceContact>> = _contacts.asStateFlow()

    private val _activeSims = MutableStateFlow<List<SimCardInfo>>(emptyList())
    val activeSims: StateFlow<List<SimCardInfo>> = _activeSims.asStateFlow()

    val contactLookup: StateFlow<Map<String, ResolvedContact>> = _contacts
        .map { DeviceContactsManager.buildLookupMap(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val _snackbarMessages = MutableSharedFlow<String>()
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    private var smsObserverRegistered = false
    private val smsContentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            syncDeviceMessages(notifyUser = false)
        }
    }

    private data class DraftOverride<T>(val value: T?)

    private val _threadDraftOverrides = MutableStateFlow<Map<String, DraftOverride<MessageDraft>>>(emptyMap())
    private val _composeDraftOverride = MutableStateFlow<DraftOverride<ComposeDraft>?>(null)

    val settings: StateFlow<AppSettings> = repository.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppSettings()
    )

    val threadDrafts: StateFlow<Map<String, MessageDraft>> = combine(
        repository.threadDrafts,
        _threadDraftOverrides
    ) { persisted, overrides ->
        if (overrides.isEmpty()) {
            persisted
        } else {
            val merged = persisted.toMutableMap()
            overrides.forEach { (key, override) ->
                if (override.value == null) merged.remove(key) else merged[key] = override.value
            }
            merged
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyMap()
    )

    val composeDraft: StateFlow<ComposeDraft?> = combine(
        repository.composeDraft,
        _composeDraftOverride
    ) { persisted, override ->
        if (override != null) override.value else persisted
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = null
    )

    val unreadInboxCount: StateFlow<Int> = repository.unreadInboxCount.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = 0
    )

    val blockedCount: StateFlow<Int> = repository.blockedCount.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = 0
    )

    val unseenBlockedCount: StateFlow<Int> = combine(
        repository.blockedCount,
        settings
    ) { count, appSettings ->
        (count - appSettings.lastSeenBlockedCount).coerceAtLeast(0)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = 0
    )

    val blockedSenderEntries: StateFlow<List<ListEntryEntity>> = repository.allListEntries
        .map { list ->
            list.filter {
                it.listType == ListType.BLACKLIST &&
                    (it.entryType == ListEntryType.PHONE_NUMBER || it.entryType == ListEntryType.ALPHANUMERIC_SENDER)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val blockedPhraseEntries: StateFlow<List<ListEntryEntity>> = repository.allListEntries
        .map { list ->
            list.filter {
                it.listType == ListType.BLACKLIST &&
                    (it.entryType == ListEntryType.PHRASE || it.entryType == ListEntryType.WORD || it.entryType == ListEntryType.PATTERN_REGEX)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allowedSenderEntries: StateFlow<List<ListEntryEntity>> = repository.allListEntries
        .map { list -> list.filter { it.listType == ListType.WHITELIST } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val autoBlockUnknown: StateFlow<Boolean> = repository.allRules
        .map { rules -> rules.firstOrNull { it.matchType == MatchType.UNKNOWN_OR_PRIVATE }?.isEnabled ?: true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val autoBlockPromoText: StateFlow<Boolean> = repository.allRules
        .map { rules -> rules.firstOrNull { it.matchType == MatchType.BRAND_OR_PROMO_SENDER }?.isEnabled ?: true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val filteredThreads: StateFlow<List<ThreadSummary>> = combine(
        repository.inboxThreads,
        repository.allInboxAndArchivedMessages,
        contactLookup,
        _inboxSearch,
        _inboxFilter
    ) { threads, allMessages, lookup, query, tab ->
        val resolvedThreads = threads.map { t ->
            val resolved = DeviceContactsManager.resolveSender(t.senderRaw, lookup)
            if (resolved != null) {
                t.copy(contactName = resolved.name, contactPhotoUri = resolved.photoUri)
            } else {
                t
            }
        }
        ThreadSearchHelper.filterThreads(
            threads = resolvedThreads,
            allMessages = allMessages,
            query = query,
            tab = tab
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val matchingInboxMessages: StateFlow<List<SearchMessageMatch>> = combine(
        repository.inboxThreads,
        repository.allInboxAndArchivedMessages,
        contactLookup,
        _inboxSearch,
        _inboxFilter
    ) { threads, allMessages, lookup, query, tab ->
        val resolvedThreads = threads.map { t ->
            val resolved = DeviceContactsManager.resolveSender(t.senderRaw, lookup)
            if (resolved != null) {
                t.copy(contactName = resolved.name, contactPhotoUri = resolved.photoUri)
            } else {
                t
            }
        }
        ThreadSearchHelper.findMatchingMessages(
            threads = resolvedThreads,
            allMessages = allMessages,
            query = query,
            tab = tab
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredBlockedMessages: StateFlow<List<MessageEntity>> = combine(
        repository.blockedMessages,
        _blockedSearch,
        _blockedFilter
    ) { messages, query, tab ->
        BlockedThreadGroupingHelper.filterMessages(messages, query, tab)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredBlockedThreads: StateFlow<List<BlockedThreadSummary>> = combine(
        repository.blockedMessages,
        contactLookup,
        _blockedSearch,
        _blockedFilter
    ) { messages, lookup, query, tab ->
        BlockedThreadGroupingHelper.groupIntoThreads(
            messages = messages,
            contactLookup = lookup,
            query = query,
            tab = tab
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
            refreshSystemStateAndSync(notifyUser = false)
        }
    }

    override fun onCleared() {
        super.onCleared()
        if (smsObserverRegistered) {
            try {
                appContext.contentResolver.unregisterContentObserver(smsContentObserver)
            } catch (_: Exception) {
            }
        }
    }

    private fun strings() = if (settings.value.appLanguage == AppLanguage.EN) EnglishStrings else PersianStrings

    fun resolveContactForSender(senderRaw: String): ResolvedContact? =
        DeviceContactsManager.resolveSender(senderRaw, contactLookup.value)

    fun refreshSystemStateAndSync(notifyUser: Boolean = false) {
        _hasSmsPermissions.value = DefaultSmsHelper.hasAllSmsPermissions(appContext)
        _hasReadSmsPermission.value = DefaultSmsHelper.hasReadSmsPermission(appContext)
        _hasContactsPermission.value = DefaultSmsHelper.hasContactsPermission(appContext)
        _isDefaultSmsApp.value = DefaultSmsHelper.isDefaultSmsApp(appContext)
        _activeSims.value = DeviceSmsManager.getActiveSims(appContext)

        if (_hasContactsPermission.value) {
            loadContacts()
        }
        if (DefaultSmsHelper.hasReadSmsPermission(appContext)) {
            registerSmsObserverIfNeeded()
            syncDeviceMessages(notifyUser)
        }
    }

    private fun registerSmsObserverIfNeeded() {
        if (smsObserverRegistered) return
        try {
            appContext.contentResolver.registerContentObserver(
                Telephony.Sms.CONTENT_URI,
                true,
                smsContentObserver
            )
            smsObserverRegistered = true
        } catch (_: Exception) {
        }
    }

    fun loadContacts() {
        if (!DefaultSmsHelper.hasContactsPermission(appContext)) return
        viewModelScope.launch {
            _contacts.value = DeviceContactsManager.loadContacts(appContext)
        }
    }

    fun syncDeviceMessages(notifyUser: Boolean = true) {
        if (_isSyncing.value || !DefaultSmsHelper.hasReadSmsPermission(appContext)) return
        viewModelScope.launch {
            _isSyncing.value = true
            try {
                val records = DeviceSmsManager.readDeviceMessages(appContext)
                val imported = repository.syncDeviceRecords(records)
                if (notifyUser && imported > 0) {
                    _snackbarMessages.emit(strings().msgSyncedCount(imported))
                }
            } finally {
                _isSyncing.value = false
            }
        }
    }

    fun observeThreadMessages(threadKey: String): Flow<List<MessageEntity>> =
        repository.observeThreadMessages(threadKey)

    fun observeBlockedThreadMessages(threadKey: String): Flow<List<MessageEntity>> =
        repository.observeBlockedThreadMessages(threadKey)

    fun setInboxSearch(query: String) { _inboxSearch.value = query }
    fun setInboxFilter(tab: InboxFilterTab) { _inboxFilter.value = tab }
    fun setBlockedSearch(query: String) { _blockedSearch.value = query }
    fun setBlockedFilter(tab: BlockedFilterTab) { _blockedFilter.value = tab }

    fun toggleThreadSelection(threadKey: String) {
        val current = _selectedThreadKeys.value
        _selectedThreadKeys.value = if (threadKey in current) current - threadKey else current + threadKey
    }

    fun clearThreadSelection() { _selectedThreadKeys.value = emptySet() }

    fun toggleBlockedSelection(messageId: Long) {
        val current = _selectedBlockedIds.value
        _selectedBlockedIds.value = if (messageId in current) current - messageId else current + messageId
    }

    fun selectAllBlocked(ids: List<Long>) { _selectedBlockedIds.value = ids.toSet() }
    fun clearBlockedSelection() { _selectedBlockedIds.value = emptySet() }

    fun toggleBlockedThreadSelection(threadKey: String) {
        val current = _selectedBlockedThreadKeys.value
        _selectedBlockedThreadKeys.value = if (threadKey in current) current - threadKey else current + threadKey
    }

    fun selectAllBlockedThreads(keys: List<String>) {
        _selectedBlockedThreadKeys.value = keys.toSet()
    }

    fun clearBlockedThreadSelection() {
        _selectedBlockedThreadKeys.value = emptySet()
    }

    fun saveThreadDraft(threadKey: String, text: String, attachmentUri: String? = null) {
        if (threadKey.isBlank()) return
        val normalized = if (text.isBlank() && attachmentUri == null) {
            null
        } else {
            MessageDraft(text = text, attachmentUri = attachmentUri)
        }
        _threadDraftOverrides.value = _threadDraftOverrides.value + (threadKey to DraftOverride(normalized))
        viewModelScope.launch {
            repository.saveThreadDraft(threadKey, text, attachmentUri)
        }
    }

    fun clearThreadDraft(threadKey: String) {
        if (threadKey.isBlank()) return
        _threadDraftOverrides.value = _threadDraftOverrides.value + (threadKey to DraftOverride(null))
        viewModelScope.launch {
            repository.clearThreadDraft(threadKey)
        }
    }

    fun saveComposeDraft(recipient: String, body: String, attachmentUri: String? = null) {
        val normalized = if (recipient.isBlank() && body.isBlank() && attachmentUri == null) {
            null
        } else {
            ComposeDraft(recipient = recipient, body = body, attachmentUri = attachmentUri)
        }
        _composeDraftOverride.value = DraftOverride(normalized)
        viewModelScope.launch {
            repository.saveComposeDraft(recipient, body, attachmentUri)
        }
    }

    fun clearComposeDraft() {
        _composeDraftOverride.value = DraftOverride(null)
        viewModelScope.launch {
            repository.clearComposeDraft()
        }
    }

    fun sendSms(
        recipientRaw: String,
        body: String,
        attachmentUri: String? = null,
        selectedSim: SimCardInfo? = null
    ) {
        clearThreadDraft(SenderClassifier.extractThreadKey(recipientRaw))
        viewModelScope.launch {
            val simSlotNumber = (selectedSim?.slotIndex ?: 0) + 1
            if (attachmentUri != null) {
                val messageId = repository.recordOutgoingMessage(
                    recipientRaw = recipientRaw,
                    body = body,
                    attachmentUri = attachmentUri,
                    simSlot = simSlotNumber,
                    deliveryStatus = DeliveryStatus.SENT
                )
                if (messageId > 0L) {
                    SystemSmsLauncher.launchSystemMmsComposer(appContext, recipientRaw, body, attachmentUri)
                    _snackbarMessages.emit(strings().msgMmsOpenedExternal)
                }
                return@launch
            }

            val messageId = repository.recordOutgoingMessage(
                recipientRaw = recipientRaw,
                body = body,
                attachmentUri = null,
                simSlot = simSlotNumber,
                deliveryStatus = DeliveryStatus.SENDING
            )
            if (messageId <= 0L) return@launch

            val deliveryReports = settings.value.deliveryReportsEnabled
            val outcome = withContext(Dispatchers.IO) {
                DeviceSmsManager.sendRealSms(
                    context = appContext,
                    recipient = recipientRaw,
                    body = body,
                    messageId = messageId,
                    subscriptionId = selectedSim?.subscriptionId,
                    requestDeliveryReport = deliveryReports
                )
            }
            if (outcome.systemSmsId != null) {
                repository.attachSystemSmsId(messageId, outcome.systemSmsId)
            }
            if (outcome.sentDirectly) {
                _snackbarMessages.emit(strings().msgSentReal)
            } else {
                repository.updateDeliveryStatus(messageId, DeliveryStatus.FAILED)
                SystemSmsLauncher.launchSystemSmsComposer(appContext, recipientRaw, body)
                _snackbarMessages.emit(
                    if (outcome.missingPermission) strings().msgSendFailed else strings().msgSendFailedError
                )
            }
        }
    }

    fun markThreadRead(threadKey: String, senderRaw: String = "") {
        viewModelScope.launch {
            val messageIds = repository.getMessageIdsForThread(threadKey)
            SmsNotificationHelper.cancelThreadNotifications(appContext, threadKey, messageIds)
            repository.markThreadRead(threadKey)
            withContext(Dispatchers.IO) {
                DeviceSmsManager.markThreadReadInSystem(appContext, threadKey, senderRaw)
            }
        }
    }

    fun markAllInboxRead() {
        viewModelScope.launch {
            SmsNotificationHelper.cancelAllNotifications(appContext)
            repository.markAllInboxRead()
            withContext(Dispatchers.IO) {
                DeviceSmsManager.markAllReadInSystem(appContext)
            }
            _snackbarMessages.emit(strings().msgAllMarkedRead)
        }
    }

    fun setThreadReadState(threadKey: String, isRead: Boolean) {
        viewModelScope.launch {
            if (isRead) {
                val messageIds = repository.getMessageIdsForThread(threadKey)
                SmsNotificationHelper.cancelThreadNotifications(appContext, threadKey, messageIds)
                withContext(Dispatchers.IO) {
                    DeviceSmsManager.markThreadReadInSystem(appContext, threadKey)
                }
            }
            repository.setThreadReadState(threadKey, isRead)
        }
    }

    fun setThreadArchived(threadKey: String, archived: Boolean) {
        viewModelScope.launch {
            repository.setThreadArchived(threadKey, archived)
            _selectedThreadKeys.value -= threadKey
            _snackbarMessages.emit(if (archived) strings().msgArchived else strings().msgUnarchived)
        }
    }

    fun setThreadPinned(threadKey: String, pinned: Boolean) {
        viewModelScope.launch {
            repository.setThreadPinned(threadKey, pinned)
            _snackbarMessages.emit(if (pinned) strings().msgPinned else strings().msgUnpinned)
        }
    }

    fun deleteInboxThread(threadKey: String) {
        _threadDraftOverrides.value = _threadDraftOverrides.value + (threadKey to DraftOverride(null))
        _selectedThreadKeys.value -= threadKey
        viewModelScope.launch {
            val messageIds = repository.getMessageIdsForThread(threadKey)
            SmsNotificationHelper.cancelThreadNotifications(appContext, threadKey, messageIds)
            val deletedSysIds = repository.deleteInboxThread(threadKey)
            withContext(Dispatchers.IO) {
                DeviceSmsManager.deleteSystemMessages(appContext, deletedSysIds)
            }
            _snackbarMessages.emit(strings().msgThreadDeleted)
        }
    }

    fun deleteSingleMessage(messageId: Long) {
        viewModelScope.launch {
            SmsNotificationHelper.suppressBlockedNotification(appContext, messageId.toInt())
            val deletedSysId = repository.deleteSingleMessage(messageId)
            if (deletedSysId != null) {
                withContext(Dispatchers.IO) {
                    DeviceSmsManager.deleteSystemMessages(appContext, listOf(deletedSysId))
                }
            }
            _snackbarMessages.emit(strings().msgMessageDeleted)
        }
    }

    fun blockSingleMessage(messageId: Long, alsoBlacklistSender: Boolean) {
        viewModelScope.launch {
            SmsNotificationHelper.suppressBlockedNotification(appContext, messageId.toInt())
            repository.blockSingleMessage(messageId, alsoBlacklistSender)
            _snackbarMessages.emit(strings().msgMovedToSpam)
        }
    }

    fun batchArchiveSelectedThreads(archive: Boolean = true) {
        val keys = _selectedThreadKeys.value.toList()
        if (keys.isEmpty()) return
        viewModelScope.launch {
            keys.forEach { repository.setThreadArchived(it, archive) }
            _selectedThreadKeys.value = emptySet()
            _snackbarMessages.emit(strings().msgArchived)
        }
    }

    fun batchMarkSelectedRead() {
        val keys = _selectedThreadKeys.value.toList()
        if (keys.isEmpty()) return
        viewModelScope.launch {
            keys.forEach { key ->
                val messageIds = repository.getMessageIdsForThread(key)
                SmsNotificationHelper.cancelThreadNotifications(appContext, key, messageIds)
                repository.markThreadRead(key)
            }
            _selectedThreadKeys.value = emptySet()
        }
    }

    fun batchBlockSelectedThreads(threads: List<ThreadSummary>) {
        val keys = _selectedThreadKeys.value
        if (keys.isEmpty()) return
        viewModelScope.launch {
            val targets = threads.filter { it.threadKey in keys }
            targets.forEach { thread ->
                val messageIds = repository.getMessageIdsForThread(thread.threadKey)
                SmsNotificationHelper.cancelThreadNotifications(appContext, thread.threadKey, messageIds)
                repository.addSenderToBlacklist(thread.senderRaw.ifBlank { thread.senderDisplay }, moveExistingToBlocked = true)
            }
            _selectedThreadKeys.value = emptySet()
            _snackbarMessages.emit(strings().msgMovedToSpam)
        }
    }

    fun batchDeleteSelectedThreads() {
        val keys = _selectedThreadKeys.value.toList()
        if (keys.isEmpty()) return
        _threadDraftOverrides.value = _threadDraftOverrides.value + keys.associateWith { DraftOverride(null) }
        viewModelScope.launch {
            keys.forEach { key ->
                val messageIds = repository.getMessageIdsForThread(key)
                SmsNotificationHelper.cancelThreadNotifications(appContext, key, messageIds)
                val deletedSysIds = repository.deleteInboxThread(key)
                withContext(Dispatchers.IO) {
                    DeviceSmsManager.deleteSystemMessages(appContext, deletedSysIds)
                }
            }
            _selectedThreadKeys.value = emptySet()
            _snackbarMessages.emit(strings().msgThreadDeleted)
        }
    }

    fun restoreBlockedMessage(messageId: Long, alsoWhitelistSender: Boolean) {
        viewModelScope.launch {
            repository.restoreBlockedMessage(messageId, alsoWhitelistSender)
            val s = strings()
            _snackbarMessages.emit(if (alsoWhitelistSender) s.msgRestoredAndAllowed else s.msgRestored)
        }
    }

    fun restoreBlockedThread(threadKey: String, alsoWhitelistSender: Boolean, senderRaw: String) {
        viewModelScope.launch {
            repository.restoreBlockedThread(threadKey, alsoWhitelistSender, senderRaw)
            _selectedBlockedThreadKeys.value -= threadKey
            val s = strings()
            _snackbarMessages.emit(
                if (alsoWhitelistSender) s.msgBlockedThreadRestoredAndAllowed else s.msgBlockedThreadRestored
            )
        }
    }

    fun whitelistSender(senderRaw: String) {
        viewModelScope.launch {
            repository.addSenderToWhitelist(senderRaw)
            _snackbarMessages.emit(strings().msgSenderAllowed(senderRaw))
        }
    }

    fun blockSenderQuick(senderRaw: String) {
        viewModelScope.launch {
            val threadKey = SenderClassifier.extractThreadKey(senderRaw)
            val messageIds = repository.getMessageIdsForThread(threadKey)
            SmsNotificationHelper.cancelThreadNotifications(appContext, threadKey, messageIds)
            repository.addSenderToBlacklist(senderRaw, moveExistingToBlocked = true)
            _selectedThreadKeys.value -= threadKey
            _snackbarMessages.emit(strings().msgSenderBlockedAndMoved(senderRaw))
        }
    }

    fun addBlockedPhrase(phrase: String) {
        viewModelScope.launch {
            repository.addBlockedPhrase(phrase)
            _snackbarMessages.emit(strings().msgFilterAdded)
        }
    }

    fun deleteFilterEntry(entryId: Long) {
        viewModelScope.launch {
            repository.deleteListEntry(entryId)
            _snackbarMessages.emit(strings().msgFilterRemoved)
        }
    }

    fun toggleAutoBlockUnknown(enabled: Boolean) {
        viewModelScope.launch {
            repository.toggleBuiltInRule(MatchType.UNKNOWN_OR_PRIVATE, enabled)
        }
    }

    fun toggleAutoBlockPromoText(enabled: Boolean) {
        viewModelScope.launch {
            repository.toggleBuiltInRule(MatchType.BRAND_OR_PROMO_SENDER, enabled)
        }
    }

    fun deleteSelectedBlockedMessages() {
        val ids = _selectedBlockedIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val deletedSysIds = repository.deleteBlockedMessages(ids)
            withContext(Dispatchers.IO) {
                DeviceSmsManager.deleteSystemMessages(appContext, deletedSysIds)
            }
            _selectedBlockedIds.value = emptySet()
            _snackbarMessages.emit(strings().msgBlockedDeletedMany(ids.size))
        }
    }

    fun deleteSingleBlockedMessage(id: Long) {
        viewModelScope.launch {
            val deletedSysIds = repository.deleteBlockedMessages(listOf(id))
            withContext(Dispatchers.IO) {
                DeviceSmsManager.deleteSystemMessages(appContext, deletedSysIds)
            }
            _selectedBlockedIds.value -= id
            _snackbarMessages.emit(strings().msgBlockedDeletedOne)
        }
    }

    fun deleteBlockedThread(threadKey: String) {
        viewModelScope.launch {
            val deletedSysIds = repository.deleteBlockedThread(threadKey)
            withContext(Dispatchers.IO) {
                DeviceSmsManager.deleteSystemMessages(appContext, deletedSysIds)
            }
            _selectedBlockedThreadKeys.value -= threadKey
            _snackbarMessages.emit(strings().msgBlockedThreadDeleted)
        }
    }

    fun deleteSelectedBlockedThreads() {
        val keys = _selectedBlockedThreadKeys.value.toList()
        if (keys.isEmpty()) return
        viewModelScope.launch {
            val deletedSysIds = repository.deleteBlockedThreads(keys)
            withContext(Dispatchers.IO) {
                DeviceSmsManager.deleteSystemMessages(appContext, deletedSysIds)
            }
            _selectedBlockedThreadKeys.value = emptySet()
            _snackbarMessages.emit(strings().msgBlockedThreadDeleted)
        }
    }

    fun setSmartFilterLevel(level: SmartFilterLevel) {
        viewModelScope.launch {
            repository.setSmartFilterLevel(level)
            val s = strings()
            val label = when (level) {
                SmartFilterLevel.OFF -> s.levelOffTitle
                SmartFilterLevel.NORMAL -> s.levelNormalTitle
                SmartFilterLevel.STRICT -> s.levelStrictTitle
            }
            _snackbarMessages.emit(s.msgLevelUpdated(label))
        }
    }

    fun setAppLanguage(language: AppLanguage) {
        viewModelScope.launch { repository.setAppLanguage(language) }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { repository.setThemeMode(mode) }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setNotificationsEnabled(enabled) }
    }

    fun setDeliveryReportsEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setDeliveryReportsEnabled(enabled) }
    }

    fun markBlockedFolderSeen(count: Int = blockedCount.value) {
        viewModelScope.launch { repository.setLastSeenBlockedCount(count) }
    }
}

object ThreadSearchHelper {
    fun filterThreads(
        threads: List<ThreadSummary>,
        allMessages: List<MessageEntity>,
        query: String,
        tab: InboxFilterTab
    ): List<ThreadSummary> {
        val normalizedQuery = PersianTextNormalizer.normalizePersian(query)
        if (normalizedQuery.isEmpty()) {
            return threads.filter { thread ->
                when (tab) {
                    InboxFilterTab.ALL -> !thread.isArchived
                    InboxFilterTab.UNREAD -> !thread.isArchived && thread.unreadCount > 0
                    InboxFilterTab.ARCHIVED -> thread.isArchived
                }
            }
        }

        val messagesByThread = allMessages.groupBy { it.threadKey }
        return threads.mapNotNull { thread ->
            val tabMatch = when (tab) {
                // Searching under All covers BOTH received AND archived messages
                InboxFilterTab.ALL -> true
                InboxFilterTab.UNREAD -> !thread.isArchived && thread.unreadCount > 0
                InboxFilterTab.ARCHIVED -> thread.isArchived
            }
            if (!tabMatch) return@mapNotNull null

            val titleMatch =
                PersianTextNormalizer.normalizePersian(thread.displayTitle).contains(normalizedQuery) ||
                    PersianTextNormalizer.normalizePersian(thread.senderDisplay).contains(normalizedQuery) ||
                    PersianTextNormalizer.normalizePersian(thread.threadKey).contains(normalizedQuery)

            val lastBodyMatch = PersianTextNormalizer.normalizePersian(thread.lastBody).contains(normalizedQuery)
            val olderMatchedMessage = if (!lastBodyMatch) {
                messagesByThread[thread.threadKey]?.firstOrNull { msg ->
                    PersianTextNormalizer.normalizePersian(msg.body).contains(normalizedQuery)
                }
            } else {
                null
            }

            if (titleMatch || lastBodyMatch || olderMatchedMessage != null) {
                if (olderMatchedMessage != null) {
                    thread.copy(matchedSnippet = olderMatchedMessage.body)
                } else {
                    thread
                }
            } else {
                null
            }
        }
    }

    /**
     * Returns EVERY individual non-blocked message matching [query] across all conversations
     * eligible under [tab] (newest-first), never collapsing multiple matches in the same chat.
     */
    fun findMatchingMessages(
        threads: List<ThreadSummary>,
        allMessages: List<MessageEntity>,
        query: String,
        tab: InboxFilterTab
    ): List<SearchMessageMatch> {
        if (PersianTextNormalizer.normalizePersian(query).isEmpty()) return emptyList()
        val threadByKey = threads.associateBy { it.threadKey }

        return allMessages
            .asSequence()
            .filter { !it.isBlocked }
            .mapNotNull { msg ->
                val thread = threadByKey[msg.threadKey] ?: return@mapNotNull null
                val tabMatch = when (tab) {
                    InboxFilterTab.ALL -> true
                    InboxFilterTab.UNREAD -> !thread.isArchived && thread.unreadCount > 0
                    InboxFilterTab.ARCHIVED -> thread.isArchived
                }
                if (!tabMatch) return@mapNotNull null
                val ranges = PersianTextNormalizer.findNormalizedMatchRanges(msg.body, query)
                if (ranges.isEmpty()) return@mapNotNull null
                SearchMessageMatch(
                    message = msg,
                    threadTitle = thread.displayTitle,
                    isArchived = thread.isArchived,
                    matchRanges = ranges
                )
            }
            .sortedWith(
                compareByDescending<SearchMessageMatch> { it.message.timestamp }
                    .thenByDescending { it.message.id }
            )
            .toList()
    }
}

object BlockedThreadGroupingHelper {
    fun filterMessages(
        messages: List<MessageEntity>,
        query: String,
        tab: BlockedFilterTab
    ): List<MessageEntity> {
        val normalizedQuery = PersianTextNormalizer.normalizePersian(query)
        return messages.filter { msg ->
            val tabMatch = when (tab) {
                BlockedFilterTab.ALL -> true
                BlockedFilterTab.SMART -> msg.blockSource == BlockSource.SMART_ENGINE
                BlockedFilterTab.MANUAL -> msg.blockSource == BlockSource.MANUAL_RULE || msg.blockSource == BlockSource.BLACKLIST
                BlockedFilterTab.ALPHANUMERIC -> msg.senderType == SenderType.ALPHANUMERIC || msg.senderType == SenderType.PRIVATE_OR_INVALID
            }
            val queryMatch = if (normalizedQuery.isEmpty()) {
                true
            } else {
                PersianTextNormalizer.normalizePersian(msg.senderRaw).contains(normalizedQuery) ||
                    PersianTextNormalizer.normalizePersian(msg.body).contains(normalizedQuery) ||
                    (msg.blockReason?.let { PersianTextNormalizer.normalizePersian(it).contains(normalizedQuery) } == true)
            }
            tabMatch && queryMatch
        }
    }

    fun groupIntoThreads(
        messages: List<MessageEntity>,
        contactLookup: Map<String, ResolvedContact>,
        query: String,
        tab: BlockedFilterTab
    ): List<BlockedThreadSummary> {
        val normalizedQuery = PersianTextNormalizer.normalizePersian(query)
        return messages
            .filter { msg ->
                when (tab) {
                    BlockedFilterTab.ALL -> true
                    BlockedFilterTab.SMART -> msg.blockSource == BlockSource.SMART_ENGINE
                    BlockedFilterTab.MANUAL -> msg.blockSource == BlockSource.MANUAL_RULE || msg.blockSource == BlockSource.BLACKLIST
                    BlockedFilterTab.ALPHANUMERIC -> msg.senderType == SenderType.ALPHANUMERIC || msg.senderType == SenderType.PRIVATE_OR_INVALID
                }
            }
            .groupBy { it.threadKey }
            .mapNotNull { (threadKey, threadMessages) ->
                val sortedDesc = threadMessages.sortedWith(
                    compareByDescending<MessageEntity> { it.timestamp }.thenByDescending { it.id }
                )
                val latest = sortedDesc.first()
                val resolved = DeviceContactsManager.resolveSender(latest.senderRaw, contactLookup)
                val senderDisplay = com.example.domain.model.SenderClassifier.displaySender(latest.senderRaw)

                val matchesQuery = if (normalizedQuery.isEmpty()) {
                    true
                } else {
                    (resolved?.name?.let { PersianTextNormalizer.normalizePersian(it).contains(normalizedQuery) } == true) ||
                        PersianTextNormalizer.normalizePersian(latest.senderRaw).contains(normalizedQuery) ||
                        PersianTextNormalizer.normalizePersian(senderDisplay).contains(normalizedQuery) ||
                        threadMessages.any { m ->
                            PersianTextNormalizer.normalizePersian(m.body).contains(normalizedQuery) ||
                                (m.blockReason?.let { PersianTextNormalizer.normalizePersian(it).contains(normalizedQuery) } == true)
                        }
                }
                if (!matchesQuery) return@mapNotNull null

                val matchedSnippetMsg = if (normalizedQuery.isNotEmpty() &&
                    !PersianTextNormalizer.normalizePersian(latest.body).contains(normalizedQuery)
                ) {
                    sortedDesc.firstOrNull { m ->
                        PersianTextNormalizer.normalizePersian(m.body).contains(normalizedQuery)
                    } ?: latest
                } else {
                    latest
                }

                BlockedThreadSummary(
                    threadKey = threadKey,
                    senderDisplay = senderDisplay,
                    senderRaw = latest.senderRaw,
                    senderType = latest.senderType,
                    contactName = resolved?.name,
                    contactPhotoUri = resolved?.photoUri,
                    lastBody = matchedSnippetMsg.body.ifBlank { if (matchedSnippetMsg.isMms) "[MMS]" else "" },
                    lastTimestamp = latest.timestamp,
                    messageCount = threadMessages.size,
                    lastBlockSource = latest.blockSource,
                    maxSmartScore = threadMessages.maxOfOrNull { it.smartScore } ?: latest.smartScore,
                    lastSimSlot = latest.simSlot,
                    hasMms = threadMessages.any { it.isMms }
                )
            }
            .sortedByDescending { it.lastTimestamp }
    }
}
