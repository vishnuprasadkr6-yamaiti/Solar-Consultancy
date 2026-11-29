package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.PhoneInTalk
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SolarCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.StatusActiveBg
import com.example.ui.theme.StatusActiveText
import com.example.ui.theme.StatusArchivedBg
import com.example.ui.theme.StatusArchivedText

@Composable
fun FollowUpsScreen(
    viewModel: FollowUpsViewModel,
    onOpenCustomer: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    fun launchDialer(phone: String, customerName: String) {
        val dialNumber = phone.filter { it.isDigit() || it == '+' }
        if (dialNumber.isBlank()) {
            viewModel.showMessage("No valid phone number for $customerName.")
            return
        }
        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$dialNumber"))
        runCatching { context.startActivity(dialIntent) }
            .onFailure {
                viewModel.showMessage("No phone dialer app available on this device.")
            }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val maxContentWidth = if (maxWidth >= 840.dp) 960.dp else 720.dp

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("followups_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item {
                    Column(
                        modifier = Modifier
                            .widthIn(max = maxContentWidth)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column {
                            Text(
                                text = "Follow-ups",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "${state.items.size} customers • Tap phone number to call",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        OutlinedTextField(
                            value = state.searchQuery,
                            onValueChange = viewModel::onSearchQueryChange,
                            placeholder = { Text("Search by name, place, or phone") },
                            leadingIcon = {
                                Icon(Icons.Outlined.Search, contentDescription = "Search follow-ups")
                            },
                            trailingIcon = {
                                if (state.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                                        Icon(Icons.Outlined.Clear, contentDescription = "Clear search")
                                    }
                                }
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("followup_search_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FollowUpFilter.entries.forEach { option ->
                                FilterChip(
                                    selected = state.filter == option,
                                    onClick = { viewModel.onFilterChange(option) },
                                    label = { Text(option.label) },
                                    modifier = Modifier.testTag("followup_filter_${option.name.lowercase()}")
                                )
                            }
                        }
                    }
                }

                if (!state.isLoading && state.items.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .widthIn(max = maxContentWidth)
                                .fillMaxWidth()
                        ) {
                            EmptyStateCard(
                                icon = Icons.Outlined.PhoneInTalk,
                                title = if (state.searchQuery.isBlank()) {
                                    "No customers to follow up"
                                } else {
                                    "No matching contacts"
                                },
                                description = if (state.searchQuery.isBlank()) {
                                    "Customers added in the Customers tab will appear here for quick calling."
                                } else {
                                    "Try another name, place, or phone number."
                                }
                            )
                        }
                    }
                } else {
                    items(
                        items = state.items,
                        key = { it.customer.id }
                    ) { item ->
                        Box(
                            modifier = Modifier
                                .widthIn(max = maxContentWidth)
                                .fillMaxWidth()
                        ) {
                            FollowUpCustomerCard(
                                item = item,
                                onOpenCustomer = { onOpenCustomer(item.customer.id) },
                                onDial = { phone -> launchDialer(phone, item.customer.fullName) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FollowUpCustomerCard(
    item: FollowUpCustomerItem,
    onOpenCustomer: () -> Unit,
    onDial: (String) -> Unit
) {
    val customer = item.customer
    SolarCard(
        onClick = onOpenCustomer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("followup_card_${customer.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = customer.fullName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (customer.isArchived || item.activeProjectCount > 0) {
                    Spacer(modifier = Modifier.width(8.dp))
                    StatusPill(
                        label = if (customer.isArchived) "Archived" else "${item.activeProjectCount} Active",
                        containerColor = if (customer.isArchived) StatusArchivedBg else StatusActiveBg,
                        contentColor = if (customer.isArchived) StatusArchivedText else StatusActiveText
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.LocationOn,
                    contentDescription = "Place",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = item.place,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            FilledTonalButton(
                onClick = { onDial(customer.primaryPhone) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("followup_dial_${customer.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Call,
                    contentDescription = "Call ${customer.fullName}",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = customer.primaryPhone.ifBlank { "No phone number" },
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}
