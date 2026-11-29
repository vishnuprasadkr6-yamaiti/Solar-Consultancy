package com.example.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.CustomerEntity
import com.example.data.model.ProjectStatus
import com.example.data.repository.SolarRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

enum class FollowUpFilter(val label: String) {
    ACTIVE("Active"),
    ALL("All")
}

data class FollowUpCustomerItem(
    val customer: CustomerEntity,
    val place: String,
    val activeProjectCount: Int
)

data class FollowUpsUiState(
    val isLoading: Boolean = true,
    val searchQuery: String = "",
    val filter: FollowUpFilter = FollowUpFilter.ACTIVE,
    val items: List<FollowUpCustomerItem> = emptyList(),
    val totalActiveCount: Int = 0,
    val snackbarMessage: String? = null
)

class FollowUpsViewModel(repository: SolarRepository) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val filterOption = MutableStateFlow(FollowUpFilter.ACTIVE)
    private val snackbarMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<FollowUpsUiState> = combine(
        repository.allCustomers,
        repository.allProjects,
        searchQuery,
        filterOption,
        snackbarMessage
    ) { customers, projects, query, filter, snackbar ->
        computeUiState(
            customers = customers,
            projects = projects,
            searchQuery = query,
            filter = filter,
            snackbarMessage = snackbar
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = FollowUpsUiState()
    )

    companion object {
        internal fun computeUiState(
            customers: List<CustomerEntity>,
            projects: List<com.example.data.local.ProjectEntity>,
            searchQuery: String = "",
            filter: FollowUpFilter = FollowUpFilter.ACTIVE,
            snackbarMessage: String? = null
        ): FollowUpsUiState {
            val activeProjectsByCustomer = projects
                .filter { it.status == ProjectStatus.ACTIVE.name }
                .groupBy { it.customerId }

            val activeCount = customers.count { !it.isArchived }

            val mapped = customers
                .filter { customer ->
                    when (filter) {
                        FollowUpFilter.ACTIVE -> !customer.isArchived
                        FollowUpFilter.ALL -> true
                    }
                }
                .map { customer ->
                    val placeText = listOf(customer.address, customer.city)
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .distinct()
                        .joinToString(", ")
                        .ifEmpty { "Location not specified" }

                    FollowUpCustomerItem(
                        customer = customer,
                        place = placeText,
                        activeProjectCount = activeProjectsByCustomer[customer.id]?.size ?: 0
                    )
                }

            val trimmed = searchQuery.trim().lowercase()
            val filtered = if (trimmed.isEmpty()) {
                mapped
            } else {
                mapped.filter { item ->
                    item.customer.fullName.lowercase().contains(trimmed) ||
                        item.place.lowercase().contains(trimmed) ||
                        item.customer.primaryPhone.lowercase().contains(trimmed) ||
                        item.customer.secondaryPhone.lowercase().contains(trimmed)
                }
            }

            return FollowUpsUiState(
                isLoading = false,
                searchQuery = searchQuery,
                filter = filter,
                items = filtered.sortedByDescending { it.customer.updatedAt },
                totalActiveCount = activeCount,
                snackbarMessage = snackbarMessage
            )
        }
    }

    fun onSearchQueryChange(value: String) {
        searchQuery.value = value
    }

    fun onFilterChange(option: FollowUpFilter) {
        filterOption.value = option
    }

    fun showMessage(message: String) {
        snackbarMessage.value = message
    }

    fun clearSnackbar() {
        snackbarMessage.value = null
    }
}
