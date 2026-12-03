package com.expensetracker.ui.importer

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.ExpenseApp
import com.expensetracker.data.db.AccountEntity
import com.expensetracker.data.importer.CsvImporter
import com.expensetracker.data.importer.CsvMapping
import com.expensetracker.data.importer.CsvRowMapper
import com.expensetracker.data.importer.CsvTable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CsvImportUi(
    val table: CsvTable? = null,
    val mapping: CsvMapping = CsvMapping(),
    val accountId: Long? = null,
    val preview: CsvRowMapper.Result? = null,
    val busy: Boolean = false,
    val outcome: CsvImporter.Outcome? = null,
    val error: String? = null
)

class CsvImportViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as ExpenseApp).container
    private val _ui = MutableStateFlow(CsvImportUi())
    val ui: StateFlow<CsvImportUi> = _ui
    val accounts: StateFlow<List<AccountEntity>> =
        c.accountRepository.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun load(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        _ui.value = CsvImportUi(busy = true)
        val table = runCatching { c.csvImporter.read(uri) }.getOrNull()
        _ui.value = if (table == null || table.header.isEmpty() || table.rows.isEmpty())
            CsvImportUi(error = "Couldn't find a table in that file. Export the statement as CSV and try again.")
        else CsvImportUi(table = table, mapping = CsvMapping.guess(table.header)).withPreview()
    }

    fun setMapping(m: CsvMapping) = _ui.update { it.copy(mapping = m, outcome = null).withPreview() }
    fun setAccount(id: Long?) = _ui.update { it.copy(accountId = id) }

    fun import() = viewModelScope.launch(Dispatchers.IO) {
        val s = _ui.value; val table = s.table ?: return@launch
        _ui.update { it.copy(busy = true) }
        val out = c.csvImporter.import(table, s.mapping, s.accountId)
        _ui.update { it.copy(busy = false, outcome = out) }
    }

    private fun CsvImportUi.withPreview() =
        copy(busy = false, preview = table?.takeIf { mapping.isComplete }?.let { CsvRowMapper.map(it, mapping) })
}
