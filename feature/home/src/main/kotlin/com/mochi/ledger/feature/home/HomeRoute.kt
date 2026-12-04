package com.mochi.ledger.feature.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun HomeRoute(
    callbacks: HomeCallbacks,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    HomeScreen(
        state = uiState,
        callbacks = callbacks,
        onSelectLedger = viewModel::selectLedger,
        onCreateLedger = viewModel::createLedger,
        onPreviousMonth = viewModel::previousMonth,
        onNextMonth = viewModel::nextMonth,
        onGoToMonth = viewModel::goToMonth,
        onGoToCurrentMonth = viewModel::goToCurrentMonth,
        onToggleMaskAmounts = { viewModel.setMaskAmounts(!uiState.maskAmounts) },
        onDeleteEntry = viewModel::deleteEntry,
        dateOf = viewModel::dateOf,
        elapsedDaysInMonth = { month -> viewModel.elapsedDaysInMonth(month, uiState.monthStartDay) },
    )
}
