package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.local.DeliveryStatus
import com.example.data.local.MessageDraft
import com.example.data.local.MessageEntity
import com.example.domain.model.OtpExtractor
import com.example.domain.model.PersianTextNormalizer
import com.example.domain.model.SenderClassifier
import com.example.domain.model.SenderType
import com.example.domain.model.SmsPartCalculator
import com.example.sms.ResolvedContact
import com.example.sms.SimCardInfo
import com.example.ui.components.AppIcons
import com.example.ui.components.PersianFormatters
import com.example.ui.components.SenderAvatar
import com.example.ui.components.SimChooserDialog
import com.example.ui.components.StickerIconBadge
import com.example.ui.components.SystemSmsLauncher
import com.example.ui.components.UriBitmapImage
import com.example.ui.components.rememberDirectionalTextStyle
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.AmberGold
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.RoseCrimson
import com.example.ui.theme.SafeEmerald
import com.example.ui.theme.SkyBlue
import com.example.ui.theme.SoftViolet
import com.example.ui.theme.TangerineOrange

private data class ChatSearchOccurrence(
    val messageId: Long,
    val messageIndex: Int,
    val range: IntRange
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationScreen(
    threadKey: String,
    messages: List<MessageEntity>,
    resolvedContact: ResolvedContact?,
    activeSims: List<SimCardInfo>,
    initialSearchQuery: String = "",
    targetMessageId: Long? = null,
    initialDraft: MessageDraft? = null,
    onDraftChange: (text: String, attachmentUri: String?) -> Unit = { _, _ -> },
    onClearDraft: () -> Unit = {},
    onBack: () -> Unit,
    onMarkRead: (senderRaw: String) -> Unit,
    onSendSms: (recipient: String, body: String, attachmentUri: String?, selectedSim: SimCardInfo?) -> Unit,
    onWhitelistSender: (String) -> Unit,
    onBlockSenderAndExit: (String) -> Unit,
    onBlockSingleMessage: (messageId: Long, alsoBlacklist: Boolean) -> Unit,
    onDeleteSingleMessage: (messageId: Long) -> Unit,
    onForwardText: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val clipboard = LocalClipboardManager.current
    val strings = LocalStrings.current

    val firstMsg = messages.firstOrNull()
    val senderRaw = firstMsg?.senderRaw?.ifBlank { threadKey } ?: threadKey
    val senderDisplay = SenderClassifier.displaySender(senderRaw)
    val senderType = firstMsg?.senderType ?: SenderClassifier.classify(senderRaw)
    val headerTitle = resolvedContact?.name?.takeIf { it.isNotBlank() } ?: senderDisplay
    val showSimBadge = remember(activeSims, messages) {
        activeSims.size > 1 ||
            messages.any { it.simSlot > 1 } ||
            messages.map { it.simSlot }.distinct().size > 1
    }

    var replyText by rememberSaveable(threadKey) { mutableStateOf(initialDraft?.text ?: "") }
    var attachmentUri by rememberSaveable(threadKey) { mutableStateOf(initialDraft?.attachmentUri) }
    var hasEditedDraft by rememberSaveable(threadKey) { mutableStateOf(false) }

    LaunchedEffect(threadKey, initialDraft) {
        if (!hasEditedDraft && replyText.isEmpty() && attachmentUri == null && initialDraft != null) {
            replyText = initialDraft.text
            attachmentUri = initialDraft.attachmentUri
        }
    }

    val latestReplyText by rememberUpdatedState(replyText)
    val latestAttachmentUri by rememberUpdatedState(attachmentUri)
    val latestHasEditedDraft by rememberUpdatedState(hasEditedDraft)
    val latestOnDraftChange by rememberUpdatedState(onDraftChange)

    DisposableEffect(lifecycleOwner, threadKey) {
        val observer = LifecycleEventObserver { _, event ->
            if ((event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) && latestHasEditedDraft) {
                latestOnDraftChange(latestReplyText, latestAttachmentUri)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (latestHasEditedDraft) {
                latestOnDraftChange(latestReplyText, latestAttachmentUri)
            }
        }
    }

    var menuExpanded by remember { mutableStateOf(false) }
    var actionTargetMessage by remember { mutableStateOf<MessageEntity?>(null) }
    var detailsMessage by remember { mutableStateOf<MessageEntity?>(null) }
    var pendingDeleteMessageId by remember { mutableStateOf<Long?>(null) }
    var showSimDialog by remember { mutableStateOf(false) }

    var isSearchOpen by rememberSaveable(threadKey) {
        mutableStateOf(initialSearchQuery.isNotBlank())
    }
    var chatSearchQuery by rememberSaveable(threadKey) {
        mutableStateOf(initialSearchQuery)
    }
    val searchFocusRequester = remember { FocusRequester() }

    val (rangesByMessageId, allOccurrences) = remember(messages, chatSearchQuery) {
        if (PersianTextNormalizer.normalizePersian(chatSearchQuery).isEmpty()) {
            emptyMap<Long, List<IntRange>>() to emptyList<ChatSearchOccurrence>()
        } else {
            val map = LinkedHashMap<Long, List<IntRange>>()
            val list = mutableListOf<ChatSearchOccurrence>()
            messages.forEachIndexed { index, msg ->
                val ranges = PersianTextNormalizer.findNormalizedMatchRanges(msg.body, chatSearchQuery)
                if (ranges.isNotEmpty()) {
                    map[msg.id] = ranges
                    ranges.forEach { range ->
                        list.add(ChatSearchOccurrence(msg.id, index, range))
                    }
                }
            }
            map to list
        }
    }

    var activeOccurrenceIndex by remember(threadKey, chatSearchQuery, targetMessageId) {
        mutableIntStateOf(-1)
    }
    var appliedTargetOccurrence by remember(threadKey, chatSearchQuery, targetMessageId) {
        mutableStateOf(false)
    }

    LaunchedEffect(allOccurrences, targetMessageId) {
        if (allOccurrences.isEmpty()) {
            activeOccurrenceIndex = -1
        } else if (!appliedTargetOccurrence && targetMessageId != null) {
            val targetIdx = allOccurrences.indexOfFirst { it.messageId == targetMessageId }
            activeOccurrenceIndex = if (targetIdx >= 0) targetIdx else allOccurrences.lastIndex
            appliedTargetOccurrence = true
        } else if (activeOccurrenceIndex !in allOccurrences.indices) {
            activeOccurrenceIndex = allOccurrences.lastIndex
        }
    }

    val listState = rememberLazyListState()
    var initialScrollDone by remember(threadKey, targetMessageId) { mutableStateOf(false) }
    var lastSeenMessageCount by remember(threadKey) { mutableIntStateOf(0) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            val newUri = uri?.toString()
            if (newUri != null) {
                attachmentUri = newUri
                hasEditedDraft = true
                onDraftChange(replyText, newUri)
            }
        }
    )

    BackHandler(enabled = isSearchOpen) {
        isSearchOpen = false
        chatSearchQuery = ""
    }

    LaunchedEffect(isSearchOpen) {
        if (isSearchOpen && initialSearchQuery.isBlank()) {
            searchFocusRequester.requestFocus()
        }
    }

    val unreadIncomingCount = remember(messages) {
        messages.count { !it.isRead && !it.isOutgoing }
    }
    LaunchedEffect(threadKey, senderRaw, messages.size, unreadIncomingCount) {
        onMarkRead(senderRaw)
    }

    // Initial jump to targetMessageId (if launched from search result) or newest message (bottom)
    LaunchedEffect(messages.size, targetMessageId) {
        if (messages.isEmpty()) {
            lastSeenMessageCount = 0
            return@LaunchedEffect
        }
        if (!initialScrollDone && targetMessageId != null) {
            val targetIdx = messages.indexOfFirst { it.id == targetMessageId }
            if (targetIdx >= 0) {
                listState.scrollToItem(targetIdx)
                initialScrollDone = true
                lastSeenMessageCount = messages.size
                return@LaunchedEffect
            }
        }
        if (!initialScrollDone) {
            listState.scrollToItem(messages.lastIndex)
            initialScrollDone = true
        } else if (!isSearchOpen && messages.size > lastSeenMessageCount) {
            listState.animateScrollToItem(messages.lastIndex)
        }
        lastSeenMessageCount = messages.size
    }

    // Scroll smoothly to the focused search occurrence inside the conversation
    LaunchedEffect(isSearchOpen, chatSearchQuery, activeOccurrenceIndex, allOccurrences.size) {
        if (isSearchOpen && activeOccurrenceIndex in allOccurrences.indices) {
            listState.animateScrollToItem(allOccurrences[activeOccurrenceIndex].messageIndex)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.systemBars,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("conversation_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = strings.back
                        )
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SenderAvatar(
                            senderDisplay = senderDisplay,
                            senderType = senderType,
                            contactName = resolvedContact?.name,
                            photoUri = resolvedContact?.photoUri,
                            modifier = Modifier.size(38.dp)
                        )
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Text(
                                text = headerTitle,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (resolvedContact != null) {
                                    senderDisplay
                                } else if (strings.language == AppLanguage.EN) {
                                    senderType.name
                                } else {
                                    senderType.labelFa
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (isSearchOpen) {
                                isSearchOpen = false
                                chatSearchQuery = ""
                            } else {
                                isSearchOpen = true
                            }
                        },
                        modifier = Modifier.testTag("conversation_search_btn")
                    ) {
                        StickerIconBadge(
                            icon = Icons.Default.Search,
                            tint = if (isSearchOpen) ElectricIndigo else SkyBlue,
                            contentDescription = strings.searchInChatHint
                        )
                    }
                    if (senderType == SenderType.PHONE_NUMBER || senderType == SenderType.SHORT_CODE) {
                        IconButton(onClick = { SystemSmsLauncher.launchDialer(context, senderRaw) }) {
                            StickerIconBadge(
                                icon = Icons.Default.Call,
                                tint = SafeEmerald,
                                contentDescription = strings.callSender
                            )
                        }
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = null)
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(strings.addToWhitelist) },
                                leadingIcon = {
                                    StickerIconBadge(icon = AppIcons.Shield, tint = SafeEmerald)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onWhitelistSender(senderRaw)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.addToBlacklist, color = TangerineOrange) },
                                leadingIcon = {
                                    StickerIconBadge(icon = AppIcons.Block, tint = TangerineOrange)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onBlockSenderAndExit(senderRaw)
                                }
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 6.dp,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 640.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        attachmentUri?.let { uri ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    UriBitmapImage(
                                        uriString = uri,
                                        contentDescription = strings.attachmentPreviewLabel,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                    Text(
                                        text = strings.attachmentPreviewLabel,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    IconButton(
                                        onClick = {
                                            attachmentUri = null
                                            hasEditedDraft = true
                                            onDraftChange(replyText, null)
                                        },
                                        modifier = Modifier.testTag("conversation_remove_attachment_btn")
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = strings.removeAttachmentDesc)
                                    }
                                }
                            }
                        }

                        val parts = SmsPartCalculator.calculateParts(replyText)
                        if (replyText.isNotEmpty()) {
                            Text(
                                text = PersianFormatters.formatDigits(
                                    strings.smsPartInfo(replyText.length, parts),
                                    strings.language
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            ) {
                                StickerIconBadge(
                                    icon = AppIcons.Attach,
                                    tint = if (attachmentUri != null) SafeEmerald else SoftViolet,
                                    contentDescription = if (strings.language == AppLanguage.EN) "Attach photo" else "پیوست تصویر"
                                )
                            }

                            OutlinedTextField(
                                value = replyText,
                                onValueChange = {
                                    replyText = it
                                    hasEditedDraft = true
                                    onDraftChange(it, attachmentUri)
                                },
                                textStyle = rememberDirectionalTextStyle(
                                    text = replyText,
                                    baseStyle = MaterialTheme.typography.bodyLarge
                                ),
                                placeholder = { Text(strings.replyPlaceholder) },
                                maxLines = 4,
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("conversation_reply_input")
                            )

                            FilledIconButton(
                                onClick = {
                                    if (replyText.isNotBlank() || attachmentUri != null) {
                                        if (activeSims.size > 1) {
                                            showSimDialog = true
                                        } else {
                                            onSendSms(senderRaw, replyText, attachmentUri, activeSims.firstOrNull())
                                            replyText = ""
                                            attachmentUri = null
                                            hasEditedDraft = false
                                            onClearDraft()
                                        }
                                    }
                                },
                                enabled = replyText.isNotBlank() || attachmentUri != null,
                                modifier = Modifier.testTag("conversation_send_btn")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Send,
                                    contentDescription = strings.composeSendBtn
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedVisibility(visible = isSearchOpen) {
                Surface(
                    tonalElevation = 4.dp,
                    shadowElevation = 2.dp,
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        OutlinedTextField(
                            value = chatSearchQuery,
                            onValueChange = { chatSearchQuery = it },
                            textStyle = rememberDirectionalTextStyle(
                                text = chatSearchQuery,
                                baseStyle = MaterialTheme.typography.bodyLarge
                            ),
                            placeholder = {
                                Text(
                                    strings.searchInChatHint,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(searchFocusRequester)
                                .testTag("conversation_search_input")
                        )

                        if (chatSearchQuery.isNotBlank()) {
                            val counterText = if (allOccurrences.isEmpty()) {
                                PersianFormatters.formatDigits("0", strings.language)
                            } else {
                                PersianFormatters.formatDigits(
                                    strings.searchMatchCounter(activeOccurrenceIndex + 1, allOccurrences.size),
                                    strings.language
                                )
                            }
                            Text(
                                text = counterText,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (allOccurrences.isEmpty()) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier
                                    .padding(horizontal = 4.dp)
                                    .testTag("conversation_search_counter")
                            )
                        }

                        IconButton(
                            onClick = {
                                if (allOccurrences.isNotEmpty()) {
                                    activeOccurrenceIndex = if (activeOccurrenceIndex <= 0) {
                                        allOccurrences.lastIndex
                                    } else {
                                        activeOccurrenceIndex - 1
                                    }
                                }
                            },
                            enabled = allOccurrences.isNotEmpty(),
                            modifier = Modifier.testTag("conversation_search_prev_btn")
                        ) {
                            Icon(
                                imageVector = AppIcons.ArrowUp,
                                contentDescription = "Previous match"
                            )
                        }

                        IconButton(
                            onClick = {
                                if (allOccurrences.isNotEmpty()) {
                                    activeOccurrenceIndex = if (activeOccurrenceIndex >= allOccurrences.lastIndex) {
                                        0
                                    } else {
                                        activeOccurrenceIndex + 1
                                    }
                                }
                            },
                            enabled = allOccurrences.isNotEmpty(),
                            modifier = Modifier.testTag("conversation_search_next_btn")
                        ) {
                            Icon(
                                imageVector = AppIcons.ArrowDown,
                                contentDescription = "Next match"
                            )
                        }

                        IconButton(
                            onClick = {
                                isSearchOpen = false
                                chatSearchQuery = ""
                            },
                            modifier = Modifier.testTag("conversation_search_close_btn")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = strings.close)
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.TopCenter
            ) {
                val activeOccurrence = allOccurrences.getOrNull(activeOccurrenceIndex)
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(messages, key = { _, msg -> msg.id }) { index, msg ->
                        val prev = messages.getOrNull(index - 1)
                        val showDateHeader = prev == null || !PersianFormatters.isSameDay(prev.timestamp, msg.timestamp)
                        if (showDateHeader) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(
                                        text = PersianFormatters.formatDateDivider(
                                            timestamp = msg.timestamp,
                                            todayLabel = strings.todayLabel,
                                            yesterdayLabel = strings.yesterdayLabel,
                                            language = strings.language
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                        val msgRanges = rangesByMessageId[msg.id].orEmpty()
                        val focusedRange = if (activeOccurrence?.messageId == msg.id) activeOccurrence.range else null
                        MessageBubble(
                            message = msg,
                            showSimBadge = showSimBadge,
                            highlightRanges = msgRanges,
                            activeHighlightRange = focusedRange,
                            onLongPress = { actionTargetMessage = msg },
                            onCopyOtp = { code ->
                                clipboard.setText(AnnotatedString(code))
                                onShowMessage(strings.msgCopiedOtp(code))
                            }
                        )
                    }
                }
            }
        }
    }

    if (showSimDialog) {
        SimChooserDialog(
            sims = activeSims,
            onSelectSim = { sim ->
                showSimDialog = false
                if (replyText.isNotBlank() || attachmentUri != null) {
                    onSendSms(senderRaw, replyText, attachmentUri, sim)
                    replyText = ""
                    attachmentUri = null
                    hasEditedDraft = false
                    onClearDraft()
                }
            },
            onDismiss = { showSimDialog = false }
        )
    }

    actionTargetMessage?.let { target ->
        AlertDialog(
            onDismissRequest = { actionTargetMessage = null },
            title = { Text(strings.detailsTitle) },
            text = {
                Column {
                    ListItem(
                        headlineContent = { Text(strings.bubbleActionCopy) },
                        leadingContent = {
                            StickerIconBadge(icon = AppIcons.Copy, tint = SkyBlue)
                        },
                        modifier = Modifier.clickable {
                            clipboard.setText(AnnotatedString(target.body))
                            onShowMessage(strings.msgCopiedText)
                            actionTargetMessage = null
                        }
                    )
                    ListItem(
                        headlineContent = { Text(strings.bubbleActionForward) },
                        leadingContent = {
                            StickerIconBadge(icon = Icons.Default.Share, tint = ElectricIndigo)
                        },
                        modifier = Modifier.clickable {
                            actionTargetMessage = null
                            onForwardText(target.body)
                        }
                    )
                    if (!target.isOutgoing) {
                        ListItem(
                            headlineContent = { Text(strings.bubbleActionSpam, color = TangerineOrange) },
                            leadingContent = {
                                StickerIconBadge(icon = AppIcons.Block, tint = TangerineOrange)
                            },
                            modifier = Modifier.clickable {
                                actionTargetMessage = null
                                onBlockSingleMessage(target.id, true)
                            }
                        )
                    }
                    ListItem(
                        headlineContent = { Text(strings.bubbleActionDetails) },
                        leadingContent = {
                            StickerIconBadge(icon = Icons.Default.Info, tint = SoftViolet)
                        },
                        modifier = Modifier.clickable {
                            actionTargetMessage = null
                            detailsMessage = target
                        }
                    )
                    ListItem(
                        headlineContent = { Text(strings.bubbleActionDelete, color = RoseCrimson) },
                        leadingContent = {
                            StickerIconBadge(icon = Icons.Default.Delete, tint = RoseCrimson)
                        },
                        modifier = Modifier.clickable {
                            actionTargetMessage = null
                            pendingDeleteMessageId = target.id
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { actionTargetMessage = null }) {
                    Text(strings.close)
                }
            }
        )
    }

    pendingDeleteMessageId?.let { idToDelete ->
        AlertDialog(
            onDismissRequest = { pendingDeleteMessageId = null },
            icon = {
                StickerIconBadge(
                    icon = Icons.Default.Delete,
                    tint = RoseCrimson,
                    size = 42.dp,
                    iconSize = 24.dp
                )
            },
            title = { Text(strings.confirmDeleteSingleTitle) },
            text = { Text(strings.confirmDeleteSingleBody) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSingleMessage(idToDelete)
                        pendingDeleteMessageId = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RoseCrimson,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("confirm_delete_message_btn")
                ) {
                    Text(strings.deleteForever)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteMessageId = null }) {
                    Text(strings.cancel)
                }
            }
        )
    }

    detailsMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { detailsMessage = null },
            title = { Text(strings.detailsTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val typeDisplay = if (strings.language == AppLanguage.EN) msg.senderType.name else msg.senderType.labelFa
                    Text(text = "${msg.senderRaw} ($typeDisplay)", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = PersianFormatters.formatFullDateTime(msg.timestamp, strings.language),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = PersianFormatters.formatDigits("SIM ${msg.simSlot}", strings.language),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = PersianFormatters.formatDigits(
                            strings.smsPartInfo(msg.body.length, msg.partCount),
                            strings.language
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (!msg.isOutgoing) {
                        Text(
                            text = PersianFormatters.formatDigits(
                                strings.scoreLabel(msg.smartScore),
                                strings.language
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { detailsMessage = null }) {
                    Text(strings.close)
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: MessageEntity,
    showSimBadge: Boolean,
    highlightRanges: List<IntRange> = emptyList(),
    activeHighlightRange: IntRange? = null,
    onLongPress: () -> Unit,
    onCopyOtp: (String) -> Unit
) {
    val strings = LocalStrings.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val isOutgoing = message.isOutgoing
    val otpCode = remember(message.body, isOutgoing) {
        if (isOutgoing) null else OtpExtractor.extractOtp(message.body)
    }
    // Always keep outgoing bubbles on the physical RIGHT and incoming bubbles on the physical LEFT,
    // regardless of whether the app UI is in Persian (RTL) or English (LTR).
    val bottomLeftRadius = if (!isOutgoing) 6.dp else 20.dp
    val bottomRightRadius = if (isOutgoing) 6.dp else 20.dp
    val bubbleShape = RoundedCornerShape(
        topStart = 20.dp,
        topEnd = 20.dp,
        bottomStart = if (isRtl) bottomRightRadius else bottomLeftRadius,
        bottomEnd = if (isRtl) bottomLeftRadius else bottomRightRadius
    )

    val displayBody = remember(message.body, highlightRanges, activeHighlightRange) {
        if (highlightRanges.isEmpty()) {
            AnnotatedString(message.body)
        } else {
            buildAnnotatedString {
                var cursor = 0
                for (range in highlightRanges) {
                    val start = range.first.coerceIn(0, message.body.length)
                    val endExclusive = (range.last + 1).coerceIn(start, message.body.length)
                    if (start > cursor) {
                        append(message.body.substring(cursor, start))
                    }
                    if (endExclusive > start) {
                        val isFocused = range == activeHighlightRange
                        withStyle(
                            SpanStyle(
                                background = if (isFocused) AmberGold else AmberGold.copy(alpha = 0.45f),
                                color = Color.Black,
                                fontWeight = FontWeight.Bold
                            )
                        ) {
                            append(message.body.substring(start, endExclusive))
                        }
                    }
                    cursor = maxOf(cursor, endExclusive)
                }
                if (cursor < message.body.length) {
                    append(message.body.substring(cursor))
                }
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isOutgoing) AbsoluteAlignment.Right else AbsoluteAlignment.Left
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clip(bubbleShape)
                .combinedClickable(
                    onClick = {},
                    onLongClick = onLongPress
                )
                .then(
                    if (isOutgoing) {
                        Modifier.background(
                            Brush.linearGradient(
                                listOf(ElectricIndigo, Color(0xFF0EA5E9))
                            )
                        )
                    } else {
                        Modifier.background(MaterialTheme.colorScheme.surfaceVariant)
                    }
                )
                .testTag("message_bubble_${message.id}")
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                message.attachmentUri?.let { uri ->
                    UriBitmapImage(
                        uriString = uri,
                        contentDescription = LocalContext.current.getString(R.string.cd_mms_attachment),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                }

                if (message.body.isNotBlank()) {
                    SelectionContainer {
                        Text(
                            text = displayBody,
                            style = rememberDirectionalTextStyle(
                                text = message.body,
                                baseStyle = MaterialTheme.typography.bodyLarge
                            ),
                            color = if (isOutgoing) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("message_body_${message.id}")
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = PersianFormatters.formatTimeOnly(message.timestamp, strings.language),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isOutgoing) {
                            Color.White.copy(alpha = 0.82f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                        }
                    )
                    if (showSimBadge && message.simSlot > 0) {
                        val simTint = if (message.simSlot == 2) AmberGold else NeonCyan
                        Surface(
                            color = if (isOutgoing) Color.White.copy(alpha = 0.18f) else simTint.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = PersianFormatters.formatDigits("SIM ${message.simSlot}", strings.language),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isOutgoing) Color.White else simTint,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                    if (message.partCount > 1) {
                        val partText = if (strings.language == AppLanguage.EN) {
                            "${message.partCount} parts"
                        } else {
                            "${PersianFormatters.toPersianDigits(message.partCount.toString())} بخش"
                        }
                        Text(
                            text = partText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isOutgoing) {
                                Color.White.copy(alpha = 0.85f)
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        )
                    }
                    if (isOutgoing) {
                        when (message.deliveryStatus) {
                            DeliveryStatus.SENDING -> {
                                Text(
                                    text = "...",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White.copy(alpha = 0.8f),
                                    modifier = Modifier.testTag("delivery_status_sending_${message.id}")
                                )
                            }
                            DeliveryStatus.SENT -> {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = if (strings.language == AppLanguage.EN) "Sent" else "ارسال‌شده",
                                    tint = Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier
                                        .size(14.dp)
                                        .testTag("delivery_status_sent_${message.id}")
                                )
                            }
                            DeliveryStatus.DELIVERED -> {
                                Icon(
                                    imageVector = AppIcons.DoneAll,
                                    contentDescription = if (strings.language == AppLanguage.EN) "Delivered" else "تحویل‌داده‌شده",
                                    tint = NeonCyan,
                                    modifier = Modifier
                                        .size(15.dp)
                                        .testTag("delivery_status_delivered_${message.id}")
                                )
                            }
                            DeliveryStatus.FAILED -> {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = if (strings.language == AppLanguage.EN) "Failed" else "خطا در ارسال",
                                    tint = AmberGold,
                                    modifier = Modifier
                                        .size(14.dp)
                                        .testTag("delivery_status_failed_${message.id}")
                                )
                            }
                            DeliveryStatus.NONE -> Unit
                        }
                    }
                    IconButton(
                        onClick = onLongPress,
                        modifier = Modifier
                            .size(22.dp)
                            .testTag("message_actions_${message.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = strings.messageActionsDesc,
                            tint = if (isOutgoing) {
                                Color.White.copy(alpha = 0.82f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                            },
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        if (otpCode != null) {
            Spacer(Modifier.height(4.dp))
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onCopyOtp(otpCode) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        AppIcons.Copy,
                        contentDescription = null,
                        tint = SkyBlue,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = strings.copyOtpBtn(otpCode),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}
