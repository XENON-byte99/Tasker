@file:OptIn(ExperimentalMaterial3Api::class)

package com.nahian.tasker.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.navigation.NavController
import com.nahian.tasker.TaskerApp
import com.nahian.tasker.core.Vault
import com.nahian.tasker.core.fmtMillis
import com.nahian.tasker.data.Doc
import com.nahian.tasker.data.InfoField
import com.nahian.tasker.data.InfoSection
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

// ---------------------------------------------------------------------------------------------
// "My info": personal details kept in the vault, in sections and subsections, with files attached.
// Section names and field labels are stored as plain text; every value is encrypted.
// ---------------------------------------------------------------------------------------------

private class TplField(val label: String, val hidden: Boolean = false, val multiline: Boolean = false)
private class Template(val key: String, val label: String, val fields: List<TplField>)

private val templates = listOf(
    Template("BLANK", "Blank (add your own details)", emptyList()),
    Template(
        "PERSONAL", "Personal details",
        listOf(
            TplField("Full name"), TplField("Father's name"), TplField("Mother's name"), TplField("Date of birth"),
            TplField("Blood group"), TplField("NID number", hidden = true), TplField("Birth registration number", hidden = true),
            TplField("Phone"), TplField("Email"), TplField("Nationality"),
        ),
    ),
    Template(
        "ACADEMIC", "Exam / certificate",
        listOf(
            TplField("Institution"), TplField("Board or university"), TplField("Exam or degree"), TplField("Roll"),
            TplField("Registration number"), TplField("Student ID"), TplField("Group or department"), TplField("Session"),
            TplField("Passing year"), TplField("GPA / CGPA"),
        ),
    ),
    Template(
        "BANK", "Bank account",
        listOf(
            TplField("Bank"), TplField("Branch"), TplField("Account name"), TplField("Account number", hidden = true),
            TplField("Account type"), TplField("Routing number"), TplField("Card number", hidden = true),
            TplField("Card expiry", hidden = true), TplField("Linked mobile number"),
        ),
    ),
    Template(
        "MOBILE", "Mobile banking (bKash, Nagad, Rocket)",
        listOf(TplField("Service"), TplField("Account number"), TplField("Account type"), TplField("Registered with (NID / name)")),
    ),
    Template(
        "ADDRESS", "Address",
        listOf(
            TplField("House / flat"), TplField("Road / village"), TplField("Area"), TplField("Post office"),
            TplField("Post code"), TplField("Upazila / thana"), TplField("District"), TplField("Full address", multiline = true),
        ),
    ),
    Template(
        "ID", "ID card / official document",
        listOf(
            TplField("Document"), TplField("Number", hidden = true), TplField("Name on document"),
            TplField("Issue date"), TplField("Expiry date"), TplField("Issued by"),
        ),
    ),
    Template(
        "PERSON", "Person / contact",
        listOf(TplField("Name"), TplField("Relation"), TplField("Phone"), TplField("Email"), TplField("Address", multiline = true)),
    ),
)

private fun template(key: String) = templates.firstOrNull { it.key == key } ?: templates[0]

/** "Academic › SSC" for every section id. */
internal fun sectionPaths(sections: List<InfoSection>): Map<Long, String> {
    val byId = sections.associateBy { it.id }
    val out = HashMap<Long, String>()
    fun path(s: InfoSection, depth: Int = 0): String = out[s.id] ?: run {
        val parent = s.parentId?.let { byId[it] }
        val p = if (parent == null || depth > 30) s.name else path(parent, depth + 1) + " › " + s.name
        out[s.id] = p
        p
    }
    sections.forEach { path(it) }
    return out
}

/** The section and everything below it. */
private fun subtree(id: Long, sections: List<InfoSection>): Set<Long> {
    val ids = linkedSetOf(id)
    var grew = true
    while (grew) {
        grew = false
        sections.forEach { if (it.parentId != null && it.parentId in ids && ids.add(it.id)) grew = true }
    }
    return ids
}

private suspend fun createSection(app: TaskerApp, name: String, parentId: Long?, tplKey: String): Long {
    val dao = app.vault
    val id = dao.insertSection(
        InfoSection(parentId = parentId, name = name, sort = dao.nextSectionSort(parentId), createdAt = System.currentTimeMillis())
    )
    template(tplKey).fields.forEachIndexed { i, f ->
        dao.insertField(InfoField(sectionId = id, label = f.label, hidden = f.hidden, multiline = f.multiline, sort = i + 1))
    }
    return id
}

/** A ready-made starting layout, so the page is not empty on day one. Every section can be renamed or deleted. */
private suspend fun createStarterSections(app: TaskerApp) {
    createSection(app, "Personal details", null, "PERSONAL")
    val academic = createSection(app, "Academic", null, "BLANK")
    createSection(app, "SSC", academic, "ACADEMIC")
    createSection(app, "HSC", academic, "ACADEMIC")
    createSection(app, "University", academic, "ACADEMIC")
    val addresses = createSection(app, "Addresses", null, "BLANK")
    createSection(app, "Present address", addresses, "ADDRESS")
    createSection(app, "Permanent address", addresses, "ADDRESS")
    createSection(app, "Bank & money", null, "BLANK")
    val ids = createSection(app, "IDs & documents", null, "BLANK")
    createSection(app, "NID", ids, "ID")
    createSection(app, "Passport", ids, "ID")
    createSection(app, "Birth certificate", ids, "ID")
    createSection(app, "Family & emergency contacts", null, "BLANK")
}

internal fun docKind(mime: String): Pair<String, Color> = when {
    mime.startsWith("image/") -> "IMG" to moduleColor("CLASS")
    mime == "application/pdf" -> "PDF" to moduleColor("MONEY")
    mime.contains("word") || mime.contains("document") -> "DOC" to moduleColor("PRAYER")
    mime.contains("sheet") || mime.contains("excel") -> "XLS" to moduleColor("TUITION")
    mime.startsWith("text/") -> "TXT" to moduleColor("TASK")
    else -> "FILE" to Muted
}

/** Copies a value; sensitive values are wiped from the clipboard after 30 seconds. */
private fun copyValue(app: TaskerApp, ctx: Context, label: String, value: String, sensitive: Boolean) {
    copySecret(ctx, label, value)
    if (sensitive) app.ui.launch {
        delay(30_000)
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val now = try { cm.primaryClip?.getItemAt(0)?.text?.toString() } catch (e: Exception) { null }
        if (now == value) cm.setPrimaryClip(ClipData.newPlainText("", ""))
    }
}

private fun mask(value: String) = if (value.isEmpty()) "" else "•".repeat(value.length.coerceIn(6, 14))

// ---------------------------------------------------------------------------------------------
// The tab inside the Vault page
// ---------------------------------------------------------------------------------------------

@Composable
fun InfoTab(nav: NavController) {
    val app = taskerApp()
    val scope = app.ui
    val skin = Skins.current
    val sections by rememberFlow { app.vault.flowSections() }
    val fields by rememberFlow { app.vault.flowAllFields() }
    val docs by rememberFlow { app.vault.flowDocs() }
    val paths = remember(sections) { sectionPaths(sections) }
    var search by rememberSaveable { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Button(onClick = { creating = true }, modifier = Modifier.weight(1f)) { Text("New section") }
        if (sections.isEmpty()) OutlinedButton(
            enabled = !busy, modifier = Modifier.weight(1f),
            onClick = { busy = true; scope.launch { createStarterSections(app); busy = false } },
        ) { Text("Use suggested") }
    }
    if (sections.isEmpty()) {
        Text(
            "Keep your academic records, addresses, bank details, ID numbers and more in one place, " +
                "with PDFs and photos attached. Make your own sections and subsections, or tap \"Use suggested\" " +
                "for a ready-made set (Personal, Academic › SSC / HSC / University, Addresses, Bank, IDs) you can change.",
            style = MaterialTheme.typography.bodyMedium, color = Muted,
        )
    }
    if (sections.isNotEmpty()) Field("Search all your info", search, { search = it })

    val q = search.trim()
    if (q.isNotEmpty()) {
        // Values are decrypted only here, in memory, while the vault is open.
        val values = remember(fields, Vault.unlocked.value) { fields.associate { it.id to Vault.dec(it.valueEnc) } }
        val hitSections = sections.filter { it.name.contains(q, true) }
        val hitFields = fields.filter { f -> f.label.contains(q, true) || (values[f.id] ?: "").contains(q, true) }
        val hitDocs = docs.filter { it.sectionId != null && it.name.contains(q, true) }
        if (hitSections.isEmpty() && hitFields.isEmpty() && hitDocs.isEmpty()) {
            Text("Nothing matches \"$q\".", color = Muted)
            return
        }
        SectionCard("Results") {
            hitSections.forEach { s ->
                Line(paths[s.id] ?: s.name, "Section", modifier = Modifier.fillMaxWidth().clickable { nav.navigate("infoSection/${s.id}") })
            }
            hitFields.forEach { f ->
                val v = values[f.id] ?: ""
                Line(
                    "${f.label}: ${if (f.hidden) mask(v) else v.ifEmpty { "—" }}", paths[f.sectionId] ?: "",
                    modifier = Modifier.fillMaxWidth().clickable { nav.navigate("infoSection/${f.sectionId}") },
                )
            }
            hitDocs.forEach { d ->
                Line(d.name, "File in " + (paths[d.sectionId] ?: ""), modifier = Modifier.fillMaxWidth().clickable { nav.navigate("infoSection/${d.sectionId}") })
            }
        }
        return
    }

    val top = sections.filter { it.parentId == null }
    if (top.isNotEmpty()) SectionCard {
        top.forEachIndexed { index, s ->
            SectionRow(s, sections, fields, docs) { nav.navigate("infoSection/${s.id}") }
            if (index < top.size - 1) RowDivider()
        }
    }
    if (sections.isNotEmpty()) {
        Text(
            "Tip: a section can hold subsections inside it, details like \"Account number\", and PDFs or photos.",
            style = MaterialTheme.typography.bodySmall, color = skin.muted,
        )
    }

    if (creating) SectionDialog(
        title = "New section", sections = sections, initialName = "", initialParent = null, editingId = null,
        onDismiss = { creating = false },
    ) { name, parent, tpl ->
        creating = false
        scope.launch { val id = createSection(app, name, parent, tpl); nav.navigate("infoSection/$id") }
    }
}

@Composable
private fun SectionRow(s: InfoSection, sections: List<InfoSection>, fields: List<InfoField>, docs: List<Doc>, onClick: () -> Unit) {
    val all = subtree(s.id, sections)
    val subs = sections.count { it.parentId == s.id }
    val nFields = fields.count { it.sectionId in all }
    val nDocs = docs.count { it.sectionId != null && it.sectionId in all }
    val summary = listOfNotNull(
        if (subs > 0) "$subs ${if (subs == 1) "subsection" else "subsections"}" else null,
        if (nFields > 0) "$nFields details" else null,
        if (nDocs > 0) "$nDocs ${if (nDocs == 1) "file" else "files"}" else null,
    ).joinToString(" · ").ifEmpty { "Empty" }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onClick() }.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        VaultBadge(s.name.take(1).uppercase().ifEmpty { "?" }, vaultTint(s.name), square = true)
        Column(Modifier.weight(1f)) {
            Text(s.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        Text("›", style = MaterialTheme.typography.headlineSmall, color = Muted)
    }
}

// ---------------------------------------------------------------------------------------------
// One section: its details, subsections and files
// ---------------------------------------------------------------------------------------------

@Composable
fun InfoSectionScreen(nav: NavController, id: Long) {
    val app = taskerApp()
    val ctx = LocalContext.current
    val scope = app.ui
    val sections by rememberFlow { app.vault.flowSections() }
    val fields by rememberFlow(id) { app.vault.flowFields(id) }
    val docs by rememberFlow(id) { app.vault.flowDocsIn(id) }
    val allFields by rememberFlow { app.vault.flowAllFields() }
    val allDocs by rememberFlow { app.vault.flowDocs() }
    val paths = remember(sections) { sectionPaths(sections) }
    val section = sections.firstOrNull { it.id == id }
    val parentPath = section?.parentId?.let { paths[it] }

    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var editingField by remember { mutableStateOf<InfoField?>(null) }
    var addingField by remember { mutableStateOf(false) }
    var addingSub by remember { mutableStateOf(false) }
    var editingSection by remember { mutableStateOf(false) }
    var editingDoc by remember { mutableStateOf<Doc?>(null) }
    var revealed by remember { mutableStateOf(setOf<Long>()) }
    var cameraFile by remember { mutableStateOf<File?>(null) }

    fun importAll(uris: List<Uri>, after: () -> Unit = {}) {
        if (uris.isEmpty()) return
        busy = true
        scope.launch {
            val problems = uris.mapNotNull { Vault.importFile(ctx.applicationContext, it, id) }
            message = if (problems.isEmpty()) "${uris.size} file(s) attached and encrypted." else problems.joinToString(" ")
            after()
            busy = false
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { importAll(it) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = cameraFile
        if (ok && f != null && f.length() > 0) importAll(listOf(FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f))) { f.delete() }
        else f?.delete()
    }

    VaultGate(nav, section?.name ?: "My info", sub = parentPath?.let { "in $it" }) {
        if (section == null) {
            Text(if (sections.isEmpty()) "Loading…" else "This section no longer exists.", color = Muted)
        } else {
        if (message.isNotEmpty()) Text(message, color = VaultColor)

        // ---- details ----
        SectionCard("Details", accent = VaultColor) {
            if (fields.isEmpty()) Text("No details yet. Add things like a roll number, an account number or an address.", color = Muted)
            fields.forEachIndexed { index, f ->
                val value = remember(f.id, f.valueEnc, Vault.unlocked.value) { Vault.dec(f.valueEnc) }
                val open = !f.hidden || f.id in revealed
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { editingField = f }) {
                    Text(f.label, style = MaterialTheme.typography.labelMedium, color = Muted)
                    Text(
                        when {
                            value.isEmpty() -> "Tap to fill in"
                            open -> value
                            else -> mask(value)
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (value.isEmpty()) FontWeight.Normal else FontWeight.SemiBold,
                        color = if (value.isEmpty()) Muted else Color.Unspecified,
                    )
                }
                if (value.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (f.hidden) TextButton(onClick = { revealed = if (f.id in revealed) revealed - f.id else revealed + f.id }) {
                        Text(if (f.id in revealed) "Hide" else "Show")
                    }
                    TextButton(onClick = {
                        copyValue(app, ctx, f.label, value, f.hidden)
                        message = "${f.label} copied." + if (f.hidden) " It is cleared in 30 seconds." else ""
                    }) { Text("Copy") }
                }
                if (index < fields.size - 1) RowDivider()
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { addingField = true }) { Text("Add detail") }
                if (fields.any { it.valueEnc.isNotEmpty() }) OutlinedButton(onClick = {
                    val text = buildString {
                        appendLine(paths[id] ?: section.name)
                        fields.forEach { f -> Vault.dec(f.valueEnc).takeIf { it.isNotEmpty() }?.let { appendLine("${f.label}: $it") } }
                    }.trim()
                    copyValue(app, ctx, section.name, text, fields.any { it.hidden })
                    message = "All details copied, ready to paste into a form."
                }) { Text("Copy all") }
            }
        }

        // ---- subsections ----
        val children = sections.filter { it.parentId == id }
        SectionCard("Subsections", accent = VaultColor) {
            if (children.isEmpty()) Text("None yet. For example, inside Academic: SSC, HSC, University.", color = Muted)
            children.forEachIndexed { index, s ->
                SectionRow(s, sections, allFields, allDocs) { nav.navigate("infoSection/${s.id}") }
                if (index < children.size - 1) RowDivider()
            }
            OutlinedButton(onClick = { addingSub = true }) { Text("Add subsection") }
        }

        // ---- files ----
        SectionCard("PDFs, photos & files", accent = VaultColor) {
            if (docs.isEmpty()) Text("Attach certificates, mark sheets, ID card photos, bank statements…", color = Muted)
            docs.forEachIndexed { index, d ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DocThumb(d) { scope.launch { openDoc(ctx, d)?.let { message = it } } }
                    Column(Modifier.weight(1f)) {
                        Text(d.name, fontWeight = FontWeight.Bold, maxLines = 2)
                        Text(listOf(sizeLabel(d.size), fmtMillis(d.addedAt)).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { scope.launch { openDoc(ctx, d)?.let { message = it } } }) { Text("Open") }
                    TextButton(onClick = { editingDoc = d }) { Text("Rename / move") }
                    ConfirmButton("Delete", "Delete \"${d.name}\" from the vault? This cannot be undone.") {
                        scope.launch { Vault.deleteFile(ctx.applicationContext, d) }
                    }
                }
                if (index < docs.size - 1) RowDivider()
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(enabled = !busy, modifier = Modifier.weight(1f), onClick = { picker.launch(arrayOf("*/*")) }) {
                    Text(if (busy) "Encrypting…" else "Attach PDF / image")
                }
                OutlinedButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = {
                    try {
                        val dir = File(ctx.cacheDir, "camera").apply { mkdirs() }
                        val f = File(dir, "photo_${System.currentTimeMillis()}.jpg")
                        cameraFile = f
                        camera.launch(FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f))
                    } catch (e: Exception) {
                        message = "No camera app is available."
                    }
                }) { Text("Take photo") }
            }
            Text("Files are copied in and encrypted; the original stays where it was. Up to 40 MB each.", style = MaterialTheme.typography.bodySmall, color = Muted)
        }

        // ---- the section itself ----
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { editingSection = true }, modifier = Modifier.weight(1f)) { Text("Rename or move") }
            val inside = subtree(id, sections)
            val nSubs = inside.size - 1
            ConfirmButton(
                "Delete section",
                "Delete \"${section.name}\"" +
                    (if (nSubs > 0) " and its $nSubs ${if (nSubs == 1) "subsection" else "subsections"}" else "") +
                    ", with all details written in ${if (nSubs > 0) "them" else "it"}? This cannot be undone. Attached files are kept and move to the Files tab.",
                Modifier.weight(1f), outlined = true,
            ) {
                scope.launch { Vault.deleteSection(ctx.applicationContext, id); nav.popBackStack() }
            }
        }
        }
    }

    if (addingField) FieldDialog(null, onDismiss = { addingField = false }) { label, value, hidden, multiline ->
        addingField = false
        scope.launch {
            try {
                app.vault.insertField(
                    InfoField(sectionId = id, label = label, valueEnc = Vault.enc(value), hidden = hidden, multiline = multiline, sort = app.vault.nextFieldSort(id))
                )
            } catch (e: IllegalStateException) {
                message = "The vault is locked. Unlock it and add the detail again."
            }
        }
    }

    editingField?.let { f ->
        FieldDialog(
            f, onDismiss = { editingField = null },
            onDelete = { editingField = null; scope.launch { app.vault.deleteField(f) } },
            onMove = { dir ->
                val i = fields.indexOfFirst { it.id == f.id }
                val j = i + dir
                if (i >= 0 && j in fields.indices) scope.launch {
                    val list = fields.toMutableList()
                    val tmp = list[i]; list[i] = list[j]; list[j] = tmp
                    app.vault.updateFields(list.mapIndexed { k, x -> x.copy(sort = k + 1) })
                }
            },
        ) { label, value, hidden, multiline ->
            editingField = null
            scope.launch {
                try {
                    val current = fields.firstOrNull { it.id == f.id } ?: f
                    app.vault.updateField(current.copy(label = label, valueEnc = Vault.enc(value), hidden = hidden, multiline = multiline))
                } catch (e: IllegalStateException) {
                    message = "The vault is locked. Unlock it and save again."
                }
            }
        }
    }

    if (addingSub) SectionDialog(
        title = "New subsection", sections = sections, initialName = "", initialParent = id, editingId = null,
        onDismiss = { addingSub = false },
    ) { name, parent, tpl ->
        addingSub = false
        scope.launch { createSection(app, name, parent, tpl) }
    }

    if (editingSection && section != null) SectionDialog(
        title = "Rename or move", sections = sections, initialName = section.name, initialParent = section.parentId, editingId = id,
        onDismiss = { editingSection = false },
    ) { name, parent, _ ->
        editingSection = false
        scope.launch {
            val sort = if (parent != section.parentId) app.vault.nextSectionSort(parent) else section.sort
            app.vault.updateSection(section.copy(name = name, parentId = parent, sort = sort))
        }
    }

    editingDoc?.let { d ->
        var name by remember(d.id) { mutableStateOf(d.name) }
        var target by remember(d.id) { mutableStateOf(d.sectionId ?: 0L) }
        AlertDialog(
            onDismissRequest = { editingDoc = null },
            title = { Text("File details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field("Name", name, { name = it })
                    Dropdown(
                        "Keep in",
                        listOf(0L to "Files tab only") + paths.entries.sortedBy { it.value.lowercase() }.map { it.key to it.value },
                        target,
                    ) { target = it }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank()) scope.launch { app.vault.updateDoc(d.copy(name = name.trim(), sectionId = target.takeIf { it != 0L })) }
                    editingDoc = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingDoc = null }) { Text("Cancel") } },
        )
    }
}

/** A photo preview for images (decrypted in memory only), or a type badge for other files. */
@Composable
private fun DocThumb(d: Doc, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val unlocked = Vault.unlocked.value
    val bmp by produceState<ImageBitmap?>(null, d.id, unlocked) {
        value = if (unlocked && d.mime.startsWith("image/")) Vault.thumbnail(ctx.applicationContext, d)?.asImageBitmap() else null
    }
    val img = bmp
    if (img != null) {
        Image(
            img, contentDescription = d.name, contentScale = ContentScale.Crop,
            modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).clickable { onClick() },
        )
    } else {
        val (kind, color) = docKind(d.mime)
        Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable { onClick() }) { VaultBadge(kind, color, square = true) }
    }
}

// ---------------------------------------------------------------------------------------------
// Dialogs
// ---------------------------------------------------------------------------------------------

@Composable
private fun SectionDialog(
    title: String,
    sections: List<InfoSection>,
    initialName: String,
    initialParent: Long?,
    editingId: Long?,
    onDismiss: () -> Unit,
    onSave: (name: String, parentId: Long?, templateKey: String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var parent by remember { mutableStateOf(initialParent ?: 0L) }
    var tpl by remember { mutableStateOf("BLANK") }
    var error by remember { mutableStateOf("") }
    val paths = remember(sections) { sectionPaths(sections) }
    // A section cannot be moved inside itself or inside one of its own subsections.
    val blocked = remember(sections, editingId) { editingId?.let { subtree(it, sections) } ?: emptySet() }
    val parents = listOf(0L to "Top level") +
        paths.entries.filter { it.key !in blocked }.sortedBy { it.value.lowercase() }.map { it.key to it.value }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Field("Name (for example SSC, Dutch-Bangla Bank, Home)", name, { name = it; error = "" })
                Dropdown("Inside", parents, parent) { parent = it }
                if (editingId == null) {
                    Dropdown("Start with", templates.map { it.key to it.label }, tpl) {
                        tpl = it
                        if (name.isBlank() && it != "BLANK") name = template(it).label.substringBefore(" (").substringBefore(" /")
                    }
                    val t = template(tpl)
                    if (t.fields.isNotEmpty()) {
                        Text("Adds: " + t.fields.joinToString(", ") { it.label }, style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
                if (error.isNotEmpty()) Text(error, color = Warn)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isBlank()) error = "Give it a name." else onSave(name.trim(), parent.takeIf { it != 0L }, tpl)
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun FieldDialog(
    existing: InfoField?,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onMove: ((Int) -> Unit)? = null,
    onSave: (label: String, value: String, hidden: Boolean, multiline: Boolean) -> Unit,
) {
    var label by remember { mutableStateOf(existing?.label ?: "") }
    var value by remember { mutableStateOf(existing?.let { Vault.dec(it.valueEnc) } ?: "") }
    var hidden by remember { mutableStateOf(existing?.hidden ?: false) }
    var multiline by remember { mutableStateOf(existing?.multiline ?: false) }
    var error by remember { mutableStateOf("") }
    val suggestions = listOf("Roll", "Registration number", "Account number", "NID number", "Phone", "Email", "Address", "Date of birth")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add detail" else "Edit detail") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Field("Label (for example Account number)", label, { label = it; error = "" })
                if (existing == null) Choice(suggestions.map { it to it }, label) { label = it; error = "" }
                OutlinedTextField(
                    value = value, onValueChange = { value = it },
                    label = { Text("Value") },
                    singleLine = !multiline, minLines = if (multiline) 3 else 1,
                    modifier = Modifier.fillMaxWidth(),
                )
                SwitchRow("Hide behind dots", hidden, "For account, card and ID numbers") { hidden = it }
                SwitchRow("Long text", multiline, "Several lines, such as a full address") { multiline = it }
                if (onMove != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onMove(-1) }) { Text("Move up") }
                    OutlinedButton(onClick = { onMove(1) }) { Text("Move down") }
                }
                if (onDelete != null) ConfirmButton("Delete this detail", "Delete \"${existing?.label}\"?") { onDelete() }
                if (error.isNotEmpty()) Text(error, color = Warn)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (label.isBlank()) error = "Give it a label." else onSave(label.trim(), value.trim(), hidden, multiline)
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
