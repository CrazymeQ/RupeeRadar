package com.expensetracker.ui.settings

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.ExpenseApp
import com.expensetracker.capture.NotificationPackages
import com.expensetracker.data.db.BudgetEntity
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.MerchantRuleEntity
import com.expensetracker.security.AppLockPrefs
import com.expensetracker.security.BackupManager
import com.expensetracker.security.DriveAutoBackupPrefs
import com.expensetracker.security.DriveAutoBackupWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val categories: List<CategoryEntity>    = emptyList(),
    val rules: List<MerchantRuleEntity>     = emptyList(),
    val budgets: List<BudgetEntity>         = emptyList(),
    val allowedPackages: Set<String>        = emptySet(),
    val biometricLockEnabled: Boolean       = false,
    val isLoading: Boolean                  = true
)


sealed class BackupUiState {
    object Idle                              : BackupUiState()
    data class Loading(val message: String)  : BackupUiState()
    data class Success(val message: String)  : BackupUiState()
    data class Error(val message: String)    : BackupUiState()
}

class SettingsViewModel(app: Application) : AndroidViewModel(app) {

    // ── Phase 6: month start + report card ───────────────────────────────────
    private val _salary = kotlinx.coroutines.flow.MutableStateFlow<com.expensetracker.data.cycle.SalaryDetector.Salary?>(null)
    val salary: kotlinx.coroutines.flow.StateFlow<com.expensetracker.data.cycle.SalaryDetector.Salary?> = _salary
    private val _reportCard = kotlinx.coroutines.flow.MutableStateFlow(false)
    val reportCard: kotlinx.coroutines.flow.StateFlow<Boolean> = _reportCard

    fun loadSalary() = viewModelScope.launch {
        _salary.value = runCatching { (getApplication<Application>() as ExpenseApp).container.insightService.salary() }.getOrNull()
    }

    fun setReportCard(on: Boolean) {
        (getApplication<Application>() as ExpenseApp).container.reportCardSender.enabled = on
        refreshReportCard()
    }

    /** On only if enabled (default) and notifications are allowed. */
    private fun refreshReportCard() {
        val ctx = getApplication<Application>()
        _reportCard.value = (ctx as ExpenseApp).container.reportCardSender.enabled &&
            com.expensetracker.data.recurring.ReminderNotifier.canNotify(ctx)
    }

    init { refreshReportCard(); loadSalary() }

    private val container = (app as ExpenseApp).container
    private val context   = app.applicationContext

    val uiState: StateFlow<SettingsUiState> = combine(
        container.categoryRepository.observeAll(),
        container.merchantRepository.observeRules(),
        container.budgetRepository.observeAll()
    ) { cats, rules, budgets ->
        SettingsUiState(
            categories           = cats,
            rules                = rules,
            budgets              = budgets,
            allowedPackages      = NotificationPackages.loadAllowed(context),
            biometricLockEnabled = AppLockPrefs.isEnabled(context),
            isLoading            = false
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    // ── Backup / Restore mutable state (Compose state — cheap, no DB) ─────────
    var backupPassphrase  by mutableStateOf("")
    var restorePassphrase by mutableStateOf("")
    var pendingRestoreUri by mutableStateOf<Uri?>(null)

    private val _backupState = MutableStateFlow<BackupUiState>(BackupUiState.Idle)
    val backupState: StateFlow<BackupUiState> = _backupState.asStateFlow()

    // ── Categories ────────────────────────────────────────────────────────────

    fun addCategory(name: String, iconKey: String, colorHex: String, parentId: Long? = null) = viewModelScope.launch {
        val id = container.categoryRepository.insert(
            CategoryEntity(name = name, colorHex = colorHex, iconKey = iconKey, isSystem = false)
        )
        if (parentId != null) container.categoryRepository.setParent(id, parentId)
    }

    /** Sub-categories (Phase 6). Errors come back through [categoryError]. */
    val categoryError = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 2)
    fun moveCategory(id: Long, parentId: Long?) = viewModelScope.launch {
        container.categoryRepository.setParent(id, parentId)?.let { categoryError.emit(it) }
    }

    fun updateCategory(entity: CategoryEntity) = viewModelScope.launch {
        container.categoryRepository.update(entity)
    }

    fun deleteCategory(id: Long) = viewModelScope.launch {
        container.categoryRepository.deleteWithChildren(id)
    }

    // ── Rules ─────────────────────────────────────────────────────────────────

    fun deleteRule(id: Long) = viewModelScope.launch {
        container.learnCategoryUseCase.deleteRule(id)
    }

    // ── Budgets ───────────────────────────────────────────────────────────────

    fun upsertBudget(categoryId: Long?, monthlyLimitPaise: Long) = viewModelScope.launch {
        container.budgetRepository.upsert(
            BudgetEntity(categoryId = categoryId, monthlyLimitPaise = monthlyLimitPaise)
        )
    }

    fun deleteBudget(id: Long) = viewModelScope.launch {
        container.budgetRepository.deleteById(id)
    }

    // ── Notification sources ──────────────────────────────────────────────────

    fun setAllowedPackages(packages: Set<String>) {
        NotificationPackages.saveAllowed(context, packages)
    }

    // ── Biometric lock ────────────────────────────────────────────────────────

    fun setBiometricLock(enabled: Boolean) {
        AppLockPrefs.setEnabled(context, enabled)
    }

    // ── Backup ────────────────────────────────────────────────────────────────

    fun performBackup(uri: Uri) = viewModelScope.launch {
        _backupState.value = BackupUiState.Loading("Encrypting…")
        val passphrase = backupPassphrase.toCharArray()
        backupPassphrase = ""  // clear from UI state immediately
        when (val result = container.backupManager.backup(uri, passphrase)) {
            is BackupManager.BackupResult.Success ->
                _backupState.value = BackupUiState.Success("Backup exported successfully.")
            is BackupManager.BackupResult.Failure ->
                _backupState.value = BackupUiState.Error("Backup failed: ${result.message}")
        }
    }

    // ── Restore ───────────────────────────────────────────────────────────────

    fun onRestoreUriSelected(uri: Uri) {
        pendingRestoreUri = uri
        _backupState.value = BackupUiState.Idle
    }

    fun performRestore() = viewModelScope.launch {
        val uri = pendingRestoreUri ?: return@launch
        _backupState.value = BackupUiState.Loading("Decrypting…")
        val passphrase = restorePassphrase.toCharArray()
        restorePassphrase = ""
        pendingRestoreUri = null
        when (val result = container.backupManager.restore(uri, passphrase)) {
            is BackupManager.RestoreResult.Success ->
                _backupState.value = BackupUiState.Success(
                    "Restore complete — ${result.imported} new transactions imported."
                )
            is BackupManager.RestoreResult.WrongPassphrase ->
                _backupState.value = BackupUiState.Error("Wrong passphrase. Please try again.")
            is BackupManager.RestoreResult.Failure ->
                _backupState.value = BackupUiState.Error("Restore failed: ${result.message}")
        }
    }

    // ── CSV Import ────────────────────────────────────────────────────────────


    // ── Drive Auto-backup ─────────────────────────────────────────────────────

    private val _driveFolderUri = MutableStateFlow(DriveAutoBackupPrefs.getFolderUri(context))
    val driveFolderUri: StateFlow<String?> = _driveFolderUri.asStateFlow()

    val driveLastBackupMsg: String get() = DriveAutoBackupPrefs.getLastBackupMsg(context)

    private val _driveBackupState = MutableStateFlow<BackupUiState>(BackupUiState.Idle)
    val driveBackupState: StateFlow<BackupUiState> = _driveBackupState.asStateFlow()

    /**
     * Called when the user picks a folder from the SAF folder picker.
     * Takes a persistable read+write URI permission and schedules the daily worker.
     */
    fun onDriveFolderPicked(uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        DriveAutoBackupPrefs.setFolderUri(context, uri.toString())
        _driveFolderUri.value = uri.toString()
        DriveAutoBackupWorker.scheduleDaily(context)
        _driveBackupState.value = BackupUiState.Idle
    }

    /** Immediately trigger a backup to the configured folder. */
    fun backupToDriveNow() {
        if (_driveFolderUri.value == null) {
            _driveBackupState.value = BackupUiState.Error("No folder selected. Please configure a backup folder first.")
            return
        }
        _driveBackupState.value = BackupUiState.Loading("Backing up…")
        DriveAutoBackupWorker.runNow(context)
        // State will update via the prefs after the worker completes
        _driveBackupState.value = BackupUiState.Success("Backup started in background.")
    }

    /** Remove the configured folder and cancel the periodic backup. */
    fun removeDriveFolder() {
        DriveAutoBackupPrefs.setFolderUri(context, null)
        _driveFolderUri.value = null
        DriveAutoBackupWorker.cancel(context)
        _driveBackupState.value = BackupUiState.Idle
    }

    // ── Re-scan SMS inbox ─────────────────────────────────────────────────────

    /**
     * Forces the SMS backfill worker to run again (REPLACE policy).
     * Useful when the user granted READ_SMS after skipping onboarding.
     */
    fun rescanSmsInbox() {
        container.forceScheduleBackfill()
    }

    // ── Wipe all data ─────────────────────────────────────────────────────────

    fun wipeAllData() = viewModelScope.launch {
        // Deletes all captured transactions. Categories, rules, and budgets are
        // configuration — they are preserved.
        container.transactionRepository.observeAll().first().forEach {
            container.transactionRepository.deleteById(it.id)
        }
    }
}
