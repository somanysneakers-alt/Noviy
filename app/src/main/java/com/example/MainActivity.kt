package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.configureAppCheck
import com.example.auth.authStateFlow
import com.example.auth.signOut
import com.example.data.repository.MosBudgetRepository
import com.example.model.ExpenseEntity
import com.example.ui.components.AiAdvisorSheet
import com.example.ui.components.BudgetLimitDialog
import com.example.ui.components.ExpenseEditorSheet
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ExpensesScreen
import com.example.ui.screens.MoscowBonusesScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.theme.MosBudgetTheme
import com.example.viewmodel.AppTab
import com.example.viewmodel.MosBudgetViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            MosBudgetTheme {
                MosBudgetRoot()
            }
        }
    }
}

@Composable
fun MosBudgetRoot() {
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = { })
    } else {
        key(user.uid) {
            MosBudgetApp(currentUser = user)
        }
    }
}

@Composable
fun MosBudgetApp(currentUser: FirebaseUser) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: MosBudgetViewModel = viewModel(
        key = currentUser.uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                MosBudgetViewModel(
                    repository = MosBudgetRepository(db),
                    currentUserId = currentUser.uid
                )
            }
        }
    )

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()
    val savedDiscountKeys by viewModel.savedAiDiscountKeys.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.syncError) {
        val message = uiState.syncError ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearSyncError()
    }

    var showExpenseSheet by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<ExpenseEntity?>(null) }
    var showBudgetDialog by remember { mutableStateOf(false) }
    var showAiSheet by remember { mutableStateOf(false) }

    if (uiState.selectedTab != AppTab.OVERVIEW) {
        BackHandler {
            viewModel.selectTab(AppTab.OVERVIEW)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar {
                        AppTab.entries.forEach { tab ->
                            val selected = uiState.selectedTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tabLabel(tab)
                                    )
                                },
                                label = { Text(tabLabel(tab)) },
                                modifier = Modifier.testTag("nav_tab_${tab.name}")
                            )
                        }
                    }
                }
            },
            floatingActionButton = {
                if (uiState.selectedTab != AppTab.BONUSES) {
                    ExtendedFloatingActionButton(
                        onClick = {
                            editingExpense = null
                            showExpenseSheet = true
                        },
                        icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                        text = { Text(stringResource(id = R.string.add_expense)) },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("fab_add_expense")
                    )
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        AppTab.entries.forEach { tab ->
                            val selected = uiState.selectedTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tabLabel(tab)
                                    )
                                },
                                label = { Text(tabLabel(tab)) }
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = 720.dp)
                            .fillMaxSize()
                    ) {
                        when (uiState.selectedTab) {
                            AppTab.OVERVIEW -> OverviewScreen(
                                uiState = uiState,
                                userEmail = currentUser.email ?: currentUser.displayName,
                                onSignOut = {
                                    signOut(credentialManager = credentialManager, scope = scope)
                                },
                                onPreviousMonth = { viewModel.shiftMonth(-1) },
                                onNextMonth = { viewModel.shiftMonth(1) },
                                onEditBudget = { showBudgetDialog = true },
                                onAddExpenseClick = {
                                    editingExpense = null
                                    showExpenseSheet = true
                                },
                                onEditExpenseClick = { expense ->
                                    editingExpense = expense
                                    showExpenseSheet = true
                                },
                                onApplyRecommendedBonus = { expense ->
                                    viewModel.applyBestBonusToExpense(expense)
                                },
                                onOpenAllExpenses = { viewModel.selectTab(AppTab.EXPENSES) },
                                onOpenMoscowBonuses = { viewModel.selectTab(AppTab.BONUSES) },
                                onOpenAiAdvisor = { showAiSheet = true }
                            )

                            AppTab.EXPENSES -> ExpensesScreen(
                                uiState = uiState,
                                onPreviousMonth = { viewModel.shiftMonth(-1) },
                                onNextMonth = { viewModel.shiftMonth(1) },
                                onEditBudget = { showBudgetDialog = true },
                                onSearchQueryChange = viewModel::setSearchQuery,
                                onCategoryFilterChange = viewModel::setExpenseCategoryFilter,
                                onEditExpenseClick = { expense ->
                                    editingExpense = expense
                                    showExpenseSheet = true
                                },
                                onDeleteExpenseClick = viewModel::deleteExpense,
                                onApplyRecommendedBonus = viewModel::applyBestBonusToExpense
                            )

                            AppTab.BONUSES -> MoscowBonusesScreen(
                                uiState = uiState,
                                onCategoryFilterChange = viewModel::setBonusCategoryFilter,
                                onToggleBonus = viewModel::toggleBonus,
                                onAddCustomBonus = viewModel::addCustomBonus,
                                onDeleteCustomBonus = viewModel::deleteCustomBonus,
                                onOpenAiAdvisor = { showAiSheet = true }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showExpenseSheet) {
        ExpenseEditorSheet(
            editingExpense = editingExpense,
            enabledPrograms = uiState.enabledPrograms,
            onDismiss = {
                showExpenseSheet = false
                editingExpense = null
            },
            onSave = viewModel::saveExpense,
            onDelete = viewModel::deleteExpense
        )
    }

    if (showBudgetDialog) {
        BudgetLimitDialog(
            currentLimit = uiState.summary.budgetLimit,
            onDismiss = { showBudgetDialog = false },
            onSave = viewModel::updateBudgetLimit
        )
    }

    if (showAiSheet) {
        AiAdvisorSheet(
            aiState = aiState,
            savedDiscountKeys = savedDiscountKeys,
            onAskAi = viewModel::askAiAdvisor,
            onSaveDiscount = viewModel::saveDiscoveredDiscount,
            onDismiss = { showAiSheet = false }
        )
    }
}

@Composable
private fun tabLabel(tab: AppTab): String = when (tab) {
    AppTab.OVERVIEW -> stringResource(id = R.string.nav_overview)
    AppTab.EXPENSES -> stringResource(id = R.string.nav_expenses)
    AppTab.BONUSES -> stringResource(id = R.string.nav_bonuses)
}

private fun tabIcon(tab: AppTab, selected: Boolean) = when (tab) {
    AppTab.OVERVIEW -> if (selected) Icons.Rounded.Home else Icons.Outlined.Home
    AppTab.EXPENSES -> if (selected) Icons.AutoMirrored.Rounded.ReceiptLong else Icons.AutoMirrored.Outlined.ReceiptLong
    AppTab.BONUSES -> if (selected) Icons.Rounded.LocalOffer else Icons.Outlined.LocalOffer
}
