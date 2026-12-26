package com.nekoplay.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekoplay.app.party.ListeningPartyManager
import com.nekoplay.app.party.PartyChatMessage
import com.nekoplay.app.party.PartyConnectionStatus
import com.nekoplay.app.party.PartyProtocol
import com.nekoplay.app.ui.theme.NekoMonoStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListeningPartySheet(
    partyManager: ListeningPartyManager,
    savedDisplayName: String,
    savedRelayUrl: String,
    initialJoinCode: String? = null,
    onSavePreferences: (displayName: String, relayUrl: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val party by partyManager.state.collectAsState()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var displayName by remember(savedDisplayName) {
        mutableStateOf(savedDisplayName.ifBlank { "Neko Listener" })
    }
    var joinInput by remember(initialJoinCode) {
        mutableStateOf(initialJoinCode.orEmpty())
    }
    var relayUrlInput by remember(savedRelayUrl) {
        mutableStateOf(savedRelayUrl)
    }
    var showAdvancedRelay by remember { mutableStateOf(false) }
    var chatDraft by remember { mutableStateOf("") }
    var copyFeedback by remember { mutableStateOf<String?>(null) }

    val chatListState = rememberLazyListState()
    LaunchedEffect(party.chatMessages.size) {
        if (party.chatMessages.isNotEmpty()) {
            chatListState.animateScrollToItem(party.chatMessages.lastIndex)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Groups,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                    Column {
                        Text("Listening Party", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = if (party.isInParty) {
                                "Up to ${party.maxParticipants} listeners · synced playback"
                            } else {
                                "Listen together with up to ${PartyProtocol.MAX_PARTICIPANTS} friends"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close Listening Party")
                }
            }

            // Status / Error / Copy notices
            val bannerMsg = copyFeedback ?: party.errorMessage ?: party.notice
            if (!bannerMsg.isNullOrBlank()) {
                val isErr = party.errorMessage != null && copyFeedback == null
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isErr) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = bannerMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isErr) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                copyFeedback = null
                                partyManager.dismissNotice()
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                        ) {
                            Text("OK")
                        }
                    }
                }
            }

            if (!party.isInParty) {
                // ---- Create or Join Party View ----
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it.take(PartyProtocol.MAX_NAME_LEN) },
                    label = { Text("Your display name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        onSavePreferences(displayName, relayUrlInput)
                        partyManager.createParty(displayName, relayUrlInput)
                    },
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Create Listening Party")
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                OutlinedTextField(
                    value = joinInput,
                    onValueChange = { joinInput = it },
                    label = { Text("Join code or invite link") },
                    placeholder = { Text("e.g. ABC234 or https://nekoplay.app/party?c=ABC234") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (joinInput.isNotBlank()) {
                                onSavePreferences(displayName, relayUrlInput)
                                partyManager.joinParty(joinInput, displayName, relayUrlInput)
                            }
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedButton(
                    onClick = {
                        onSavePreferences(displayName, relayUrlInput)
                        partyManager.joinParty(joinInput, displayName, relayUrlInput)
                    },
                    enabled = joinInput.isNotBlank(),
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Join Party")
                }

                TextButton(
                    onClick = { showAdvancedRelay = !showAdvancedRelay },
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Text(if (showAdvancedRelay) "Hide relay server settings" else "Custom relay server (optional)")
                }

                if (showAdvancedRelay) {
                    OutlinedTextField(
                        value = relayUrlInput,
                        onValueChange = { relayUrlInput = it },
                        label = { Text("Relay WebSocket URL (wss:// or local ws://)") },
                        placeholder = { Text(PartyProtocol.DEFAULT_RELAY_URL) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                // ---- Active Listening Party Room ----
                val code = party.roomCode.orEmpty()
                val link = party.inviteLink ?: PartyProtocol.buildInviteLink(code)

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = "ROOM CODE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = code,
                                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        copyToClipboard(context, "Party Code", code)
                                        copyFeedback = "Copied room code $code"
                                    },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Copy", style = MaterialTheme.typography.labelMedium)
                                }
                                Button(
                                    onClick = {
                                        val shareText = "Join my NekoPlay Listening Party! Code: $code\n$link"
                                        val send = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, shareText)
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(Intent.createChooser(send, "Invite to Listening Party"))
                                    },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Invite", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }

                        // Connection status & participant count
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                when (val st = party.status) {
                                    PartyConnectionStatus.Connecting -> {
                                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                        Text("Connecting…", style = NekoMonoStyle)
                                    }
                                    is PartyConnectionStatus.Reconnecting -> {
                                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                        Text("Reconnecting (#${st.attempt})…", style = NekoMonoStyle)
                                    }
                                    PartyConnectionStatus.Connected -> {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .background(MaterialTheme.colorScheme.tertiary, CircleShape)
                                        )
                                        Text(
                                            text = if (party.isHost) "Hosting · Synced" else "Connected · Synced",
                                            style = NekoMonoStyle,
                                            color = MaterialTheme.colorScheme.tertiary
                                        )
                                    }
                                    is PartyConnectionStatus.Error -> {
                                        Text(st.reason, style = NekoMonoStyle, color = MaterialTheme.colorScheme.error)
                                    }
                                    PartyConnectionStatus.Idle -> Unit
                                }
                            }
                            Text(
                                text = "${party.members.size.coerceAtLeast(1)} / ${party.maxParticipants} listeners",
                                style = NekoMonoStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // Participant chips
                        if (party.members.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(party.members, key = { it.id }) { member ->
                                    Surface(
                                        shape = CircleShape,
                                        color = if (member.isHost) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            if (member.isHost) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Star,
                                                    contentDescription = "Host",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                            Text(
                                                text = member.name,
                                                style = MaterialTheme.typography.labelMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Host control toggle or Guest resync button
                        if (party.isHost) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Allow guests to control playback", style = MaterialTheme.typography.bodySmall)
                                Switch(
                                    checked = party.guestControlsAllowed,
                                    onCheckedChange = { partyManager.setGuestControls(it) }
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = party.syncedTrackTitle?.let { "Synced: $it" } ?: "Waiting for host track…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(
                                    onClick = { partyManager.resyncNow() },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                ) {
                                    Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Resync", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }

                // ---- Compact Party Chat Space ----
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Party Chat", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${chatDraft.length}/${PartyProtocol.MAX_CHAT_LEN}",
                                style = NekoMonoStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (party.chatMessages.isEmpty()) {
                            Text(
                                text = if (party.chatSupported) {
                                    "Say hi to your listening party!"
                                } else {
                                    "Chat is unavailable on this relay — playback sync stays active."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        } else {
                            LazyColumn(
                                state = chatListState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 90.dp, max = 180.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(party.chatMessages, key = { it.id }) { msg ->
                                    PartyChatRow(msg)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = chatDraft,
                                onValueChange = { chatDraft = it.take(PartyProtocol.MAX_CHAT_LEN) },
                                placeholder = { Text("Message party…") },
                                singleLine = true,
                                enabled = party.status == PartyConnectionStatus.Connected && party.chatSupported,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        if (chatDraft.isNotBlank()) {
                                            partyManager.sendChatMessage(chatDraft)
                                            chatDraft = ""
                                        }
                                    }
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            FilledIconButton(
                                onClick = {
                                    partyManager.sendChatMessage(chatDraft)
                                    chatDraft = ""
                                },
                                enabled = chatDraft.isNotBlank() &&
                                    party.status == PartyConnectionStatus.Connected &&
                                    party.chatSupported
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send chat message")
                            }
                        }
                    }
                }

                // Leave / End Party actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { partyManager.leaveParty() },
                        shape = CircleShape,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Leave Party")
                    }
                    if (party.isHost) {
                        Button(
                            onClick = { partyManager.endParty() },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("End Party")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PartyChatRow(message: PartyChatMessage) {
    val timeLabel = remember(message.timestampMs) {
        if (message.timestampMs > 0L) {
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestampMs))
        } else {
            ""
        }
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (message.isLocal) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (message.isLocal) "${message.senderName} (You)" else message.senderName,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary
                )
                if (timeLabel.isNotEmpty()) {
                    Text(
                        text = timeLabel,
                        style = NekoMonoStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
