package com.nahian.tasker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.navigation.NavController
import com.nahian.tasker.core.fmtDate
import com.nahian.tasker.core.money
import com.nahian.tasker.data.Loan
import com.nahian.tasker.data.Person
import com.nahian.tasker.data.Txn

/**
 * Tagging an expense with the money it came from: an income line or a loan.
 * The expense keeps linkType ("INCOME" / "LOAN") and linkId (the income's txn id or the loan's id).
 */

/** One income or loan an expense can be tagged with, with what has been spent from it so far. */
data class FundSource(
    val type: String,       // INCOME or LOAN
    val id: Long,
    val title: String,
    val sub: String,
    val amount: Long,
    val date: String,
    val spent: Long,
) {
    val left: Long get() = amount - spent
}

private fun loanTitle(l: Loan, persons: List<Person>): String {
    val name = persons.firstOrNull { it.id == l.personId }?.name ?: "someone"
    return if (l.direction == "TAKEN") "Borrowed from $name" else "Lent to $name"
}

/** Every income line and loan, newest first, with the expenses already tagged to each. */
fun fundSources(txns: List<Txn>, loans: List<Loan>, persons: List<Person>, exceptExpenseId: Long = 0L): List<FundSource> {
    val spent = txns.filter { it.type == "EXPENSE" && it.linkType.isNotEmpty() && it.id != exceptExpenseId }
        .groupBy { it.linkType to it.linkId }.mapValues { e -> e.value.sumOf { it.amount } }
    val incomes = txns.filter { it.type == "INCOME" }.map {
        FundSource("INCOME", it.id, it.note.ifBlank { "Income" }, fmtDate(it.date), it.amount, it.date, spent["INCOME" to it.id] ?: 0L)
    }
    val loanItems = loans.map {
        FundSource("LOAN", it.id, loanTitle(it, persons), listOf(fmtDate(it.date), it.note).filter { s -> s.isNotBlank() }.joinToString(" · "),
            it.principal, it.date, spent["LOAN" to it.id] ?: 0L)
    }
    return (incomes + loanItems).sortedByDescending { it.date }
}

/** Short label for the source an expense is tagged with, or "" when it is not tagged. */
fun linkLabel(t: Txn, sources: List<FundSource>): String {
    if (t.linkType.isEmpty()) return ""
    val s = sources.firstOrNull { it.type == t.linkType && it.id == t.linkId } ?: return ""
    return "From " + s.title
}

/**
 * The "Paid from" part of the expense form: not tagged, an income, or a loan.
 * Shows how much is still left of each before this expense.
 */
@Composable
fun FundPicker(sources: List<FundSource>, linkType: String, linkId: Long, onSelect: (String, Long) -> Unit) {
    var kind by rememberSaveable { mutableStateOf(linkType.ifEmpty { "NONE" }) }
    // An expense being edited loads after the form opens, so follow its tag once it arrives.
    LaunchedEffect(linkType) { if (linkType.isNotEmpty()) kind = linkType }
    Text("Paid from (optional)", style = MaterialTheme.typography.labelLarge)
    Segmented(listOf("NONE" to "Not tagged", "INCOME" to "An income", "LOAN" to "A loan"), kind) {
        if (it != kind) { kind = it; onSelect("", 0L) }
    }
    if (kind == "NONE") return
    // Recent ones first; the one already chosen is always offered even if it is old.
    val options = sources.filter { it.type == kind }
        .let { list -> (list.take(40) + list.filter { it.type == linkType && it.id == linkId }).distinct() }
    if (options.isEmpty()) {
        Text(if (kind == "INCOME") "No income recorded yet." else "No loans recorded yet.", color = Muted)
        return
    }
    Dropdown(
        if (kind == "INCOME") "Income" else "Loan",
        options.map { it.id to "${it.title} · ${it.sub} · ${money(it.left)} left of ${money(it.amount)}" },
        if (linkType == kind) linkId else -1L,
    ) { onSelect(kind, it) }
}

/** Expenses grouped by the income or loan they were paid from. */
@Composable
fun ExpenseSourcesScreen(nav: NavController) {
    val app = taskerApp()
    val txns by rememberFlow { app.dao.flowTxns() }
    val loans by rememberFlow { app.dao.flowLoans() }
    val persons by rememberFlow { app.dao.flowPersons() }
    val categories by rememberFlow { app.dao.flowCategories() }
    var kind by rememberSaveable { mutableStateOf("ALL") }
    var showUnused by rememberSaveable { mutableStateOf(false) }

    val sources = fundSources(txns, loans, persons)
    val expenses = txns.filter { it.type == "EXPENSE" }
    val untagged = expenses.filter { it.linkType.isEmpty() || sources.none { s -> s.type == it.linkType && s.id == it.linkId } }

    Screen(
        "Where money went", onBack = { nav.popBackStack() }, backLabel = "Money",
        sub = "Expenses grouped by the income or loan they were paid from.",
    ) {
        Segmented(listOf("ALL" to "All", "INCOME" to "Income", "LOAN" to "Loans"), kind) { kind = it }
        val shown = sources.filter { (kind == "ALL" || it.type == kind) && (showUnused || it.spent > 0) }
        if (shown.isEmpty()) Text(
            "No expenses are tagged yet. When you add or edit an expense, choose \"Paid from\" to tag it.",
            color = Muted,
        )
        shown.forEach { s ->
            val items = expenses.filter { it.linkType == s.type && it.linkId == s.id }
            SectionCard(if (s.type == "INCOME") "Income" else "Loan", accent = moduleColor("MONEY")) {
                Line(s.title, s.sub, money(s.amount))
                LinearProgressIndicator(
                    progress = { if (s.amount <= 0L) 0f else (s.spent.toFloat() / s.amount).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row {
                    Text("Spent ${money(s.spent)}", style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.weight(1f))
                    Text(
                        if (s.left >= 0) "Left ${money(s.left)}" else "Over by ${money(-s.left)}",
                        style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold,
                        color = if (s.left >= 0) Teal else Warn,
                    )
                }
                if (items.isNotEmpty()) RowDivider()
                items.forEach { t -> ExpenseRow(t, categories, nav) }
            }
        }
        if (sources.any { it.spent == 0L && (kind == "ALL" || it.type == kind) }) {
            OutlinedButton(onClick = { showUnused = !showUnused }, modifier = Modifier.fillMaxWidth()) {
                Text(if (showUnused) "Hide ones with nothing spent" else "Show ones with nothing spent")
            }
        }
        if (kind == "ALL" && untagged.isNotEmpty()) {
            SectionCard("Not tagged") {
                Line("${untagged.size} expense${if (untagged.size == 1) "" else "s"}", "Tap one to tag it", money(untagged.sumOf { it.amount }))
                RowDivider()
                untagged.take(30).forEach { t -> ExpenseRow(t, categories, nav) }
                if (untagged.size > 30) Text("Showing the latest 30.", style = MaterialTheme.typography.bodySmall, color = Muted)
            }
        }
    }
}

@Composable
private fun ExpenseRow(t: Txn, categories: List<com.nahian.tasker.data.ExpenseCategory>, nav: NavController) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Line(
            t.note.ifBlank { categoryName(t.categoryId, categories) },
            fmtDate(t.date) + " · " + categoryName(t.categoryId, categories),
            money(t.amount),
            modifier = Modifier.weight(1f).clickable { nav.navigate("expenseEdit/${t.id}") },
        )
    }
}
