package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.Course
import com.example.model.CourseCategory
import com.example.model.CourseTag
import java.util.Locale

private sealed interface CategoryEditTarget {
    data class Existing(val category: CourseCategory) : CategoryEditTarget
    data class Legacy(val name: String) : CategoryEditTarget
}

private sealed interface DeleteTarget {
    val label: String
    val count: Int
    data class Existing(val category: CourseCategory, override val count: Int) : DeleteTarget {
        override val label: String get() = category.name
    }
    data class Legacy(val name: String, override val count: Int) : DeleteTarget {
        override val label: String get() = name
    }
    data class Tag(val name: String, override val count: Int) : DeleteTarget {
        override val label: String get() = name
    }
}

/**
 * Full-page categories & tags management (admin only, not a popup).
 * Lists categories from the categories collection AND legacy category
 * names on existing courses, plus tags (stored tags + course tags +
 * level values), each with the number of courses under it.
 *
 * Add/edit/delete show inline feedback on this page and keep the typed
 * input on failure; a successfully added category/tag appears in the
 * list immediately (optimistic row) while Firestore syncs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesScreen(
    categories: List<CourseCategory>,
    storedTags: List<CourseTag> = emptyList(),
    courses: List<Course>,
    onBack: () -> Unit,
    onSaveCategory: (categoryId: String?, name: String, nameAr: String, onResult: (Boolean) -> Unit) -> Unit,
    onDeleteCategory: (String, (Boolean) -> Unit) -> Unit,
    onPromoteLegacyCategory: (oldName: String, name: String, nameAr: String, onResult: (Boolean) -> Unit) -> Unit,
    onDeleteLegacyCategory: (String, (Boolean) -> Unit) -> Unit,
    onAddTag: (String, (Boolean) -> Unit) -> Unit,
    onRenameTag: (oldTag: String, newTag: String, onResult: (Boolean) -> Unit) -> Unit,
    onDeleteTag: (String, (Boolean) -> Unit) -> Unit,
) {
    val arabic = Locale.getDefault().language == "ar"
    var editing by remember { mutableStateOf<CategoryEditTarget?>(null) }
    var name by remember { mutableStateOf("") }
    var nameAr by remember { mutableStateOf("") }
    var editingTag by remember { mutableStateOf<String?>(null) }
    var tagName by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<DeleteTarget?>(null) }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    // Rows added successfully in this visit, shown until the Firestore
    // snapshot includes them (deduplicated by name below).
    var pendingCategories by remember { mutableStateOf<List<CourseCategory>>(emptyList()) }
    var pendingTags by remember { mutableStateOf<List<String>>(emptyList()) }

    val categorySavedMsg = stringResource(R.string.msg_category_saved)
    val categoryFailedMsg = stringResource(R.string.msg_category_failed)
    val categoryDeletedMsg = stringResource(R.string.msg_category_deleted)
    val tagAddedMsg = stringResource(R.string.msg_tag_added)
    val tagSavedMsg = stringResource(R.string.msg_tag_saved)
    val tagDeletedMsg = stringResource(R.string.msg_tag_deleted)

    val shownCategories = remember(categories, pendingCategories) {
        val known = categories.map { it.name.lowercase() }.toSet()
        categories + pendingCategories.filter { it.name.lowercase() !in known }
    }

    fun countForCategory(cat: CourseCategory): Int = courses.count { course ->
        course.categoryId == cat.id ||
            (course.categoryId.isBlank() && course.category.equals(cat.name, ignoreCase = true))
    }

    val legacyCategories: List<Pair<String, Int>> = remember(shownCategories, courses) {
        val knownNames = shownCategories.map { it.name.lowercase() }.toSet()
        val knownIds = shownCategories.map { it.id }.toSet()
        courses
            .filter { it.category.isNotBlank() && it.categoryId !in knownIds &&
                it.category.lowercase() !in knownNames }
            .groupingBy { it.category }
            .eachCount()
            .entries
            .sortedBy { it.key.lowercase() }
            .map { it.key to it.value }
    }

    val tags: List<Pair<String, Int>> = remember(courses, storedTags, pendingTags) {
        val counts = mutableMapOf<String, Int>()
        storedTags.forEach { counts[it.name] = counts[it.name] ?: 0 }
        pendingTags.forEach { counts[it] = counts[it] ?: 0 }
        courses.forEach { course ->
            val courseTags = (course.tags + course.level)
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
            courseTags.forEach { tag -> counts[tag] = (counts[tag] ?: 0) + 1 }
        }
        counts.entries.sortedBy { it.key.lowercase() }.map { it.key to it.value }
    }

    fun clearCategoryForm() {
        editing = null
        name = ""
        nameAr = ""
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                title = { Text(stringResource(R.string.categories_page_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("categories_back")) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize().padding(innerPadding)
        ) {
            feedback?.let { (message, success) ->
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = if (success) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth().testTag("categories_feedback")
                    ) {
                        Text(
                            message,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            item {
                Text(
                    stringResource(R.string.categories_section),
                    style = MaterialTheme.typography.titleMedium
                )
            }

            if (shownCategories.isEmpty() && legacyCategories.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.categories_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(shownCategories, key = { "cat_${it.id.ifBlank { it.name }}" }) { cat ->
                val count = countForCategory(cat)
                CategoryRow(
                    title = cat.displayName(arabic),
                    subtitle = stringResource(R.string.category_course_count, count),
                    onEdit = {
                        editing = CategoryEditTarget.Existing(cat)
                        name = cat.name
                        nameAr = cat.nameAr
                    },
                    onDelete = { deleting = DeleteTarget.Existing(cat, count) }
                )
            }

            items(legacyCategories, key = { "legacy_${it.first}" }) { (legacyName, count) ->
                CategoryRow(
                    title = legacyName,
                    subtitle = stringResource(R.string.category_course_count, count) +
                        " • " + stringResource(R.string.category_legacy_note),
                    onEdit = {
                        editing = CategoryEditTarget.Legacy(legacyName)
                        name = legacyName
                        nameAr = ""
                    },
                    onDelete = { deleting = DeleteTarget.Legacy(legacyName, count) }
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name, onValueChange = { name = it },
                        label = { Text(stringResource(R.string.field_category_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("category_name_input")
                    )
                    OutlinedTextField(
                        value = nameAr, onValueChange = { nameAr = it },
                        label = { Text(stringResource(R.string.field_category_name_ar)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                val cleanName = name.trim()
                                val cleanNameAr = nameAr.trim()
                                val target = editing
                                busy = true
                                feedback = null
                                val onResult: (Boolean) -> Unit = { success ->
                                    busy = false
                                    if (success) {
                                        if (target == null) {
                                            pendingCategories = pendingCategories +
                                                CourseCategory(name = cleanName, nameAr = cleanNameAr)
                                        }
                                        clearCategoryForm()
                                        feedback = categorySavedMsg to true
                                    } else {
                                        feedback = categoryFailedMsg to false
                                    }
                                }
                                when (target) {
                                    is CategoryEditTarget.Existing ->
                                        onSaveCategory(target.category.id, cleanName, cleanNameAr, onResult)
                                    is CategoryEditTarget.Legacy ->
                                        onPromoteLegacyCategory(target.name, cleanName, cleanNameAr, onResult)
                                    null -> onSaveCategory(null, cleanName, cleanNameAr, onResult)
                                }
                            },
                            enabled = !busy && name.trim().length >= 2,
                            modifier = Modifier.weight(1f).testTag("confirm_save_category")
                        ) {
                            if (busy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.size(8.dp))
                            }
                            Text(
                                stringResource(
                                    if (editing == null) R.string.action_add_category
                                    else R.string.action_edit_category
                                )
                            )
                        }
                        if (editing != null) {
                            OutlinedButton(onClick = { clearCategoryForm() }) {
                                Text(stringResource(R.string.action_cancel_edit))
                            }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.size(8.dp))
                Text(
                    stringResource(R.string.tags_section),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    stringResource(R.string.tags_controls_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Add-tag controls are always visible.
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = tagName,
                        onValueChange = { tagName = it },
                        label = { Text(stringResource(R.string.field_tag_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("tag_name_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                val clean = tagName.trim()
                                val old = editingTag
                                busy = true
                                feedback = null
                                if (old == null) {
                                    onAddTag(clean) { success ->
                                        busy = false
                                        if (success) {
                                            pendingTags = pendingTags + clean
                                            tagName = ""
                                            feedback = tagAddedMsg to true
                                        } else {
                                            feedback = categoryFailedMsg to false
                                        }
                                    }
                                } else {
                                    onRenameTag(old, clean) { success ->
                                        busy = false
                                        if (success) {
                                            pendingTags = pendingTags.map {
                                                if (it == old) clean else it
                                            }
                                            editingTag = null
                                            tagName = ""
                                            feedback = tagSavedMsg to true
                                        } else {
                                            feedback = categoryFailedMsg to false
                                        }
                                    }
                                }
                            },
                            enabled = !busy && tagName.trim().length >= 2,
                            modifier = Modifier.weight(1f).testTag("confirm_save_tag")
                        ) {
                            Text(
                                stringResource(
                                    if (editingTag == null) R.string.action_add_tag
                                    else R.string.action_save_tag
                                )
                            )
                        }
                        if (editingTag != null) {
                            OutlinedButton(onClick = {
                                editingTag = null
                                tagName = ""
                            }) {
                                Text(stringResource(R.string.action_cancel_edit))
                            }
                        }
                    }
                }
            }

            if (tags.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.tags_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(tags, key = { "tag_${it.first}" }) { (tag, count) ->
                CategoryRow(
                    title = tag,
                    subtitle = stringResource(R.string.category_course_count, count),
                    editLabel = stringResource(R.string.action_edit_tag),
                    deleteLabel = stringResource(R.string.action_delete_tag),
                    onEdit = {
                        editingTag = tag
                        tagName = tag
                    },
                    onDelete = { deleting = DeleteTarget.Tag(tag, count) }
                )
            }
        }
    }

    deleting?.let { target ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = {
                Text(stringResource(R.string.dialog_delete_named_title, target.label))
            },
            text = {
                Text(
                    stringResource(
                        if (target is DeleteTarget.Tag) R.string.dialog_delete_tag_body
                        else R.string.dialog_delete_category_body,
                        target.count
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    busy = true
                    val onResult: (Boolean) -> Unit = { success ->
                        busy = false
                        feedback = if (success) {
                            (if (target is DeleteTarget.Tag) tagDeletedMsg
                            else categoryDeletedMsg) to true
                        } else {
                            categoryFailedMsg to false
                        }
                        if (success && target is DeleteTarget.Tag) {
                            pendingTags = pendingTags - target.name
                        }
                        if (success && target is DeleteTarget.Existing) {
                            pendingCategories = pendingCategories.filter {
                                it.name != target.category.name
                            }
                        }
                    }
                    when (target) {
                        is DeleteTarget.Existing -> onDeleteCategory(target.category.id, onResult)
                        is DeleteTarget.Legacy -> onDeleteLegacyCategory(target.name, onResult)
                        is DeleteTarget.Tag -> onDeleteTag(target.name, onResult)
                    }
                }) {
                    Text(
                        stringResource(R.string.action_delete_category),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) {
                    Text(stringResource(R.string.action_cancel_edit))
                }
            }
        )
    }
}

@Composable
private fun CategoryRow(
    title: String,
    subtitle: String,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    editLabel: String? = null,
    deleteLabel: String? = null,
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (editLabel != null && deleteLabel != null) {
                TextButton(onClick = onEdit) { Text(editLabel) }
                TextButton(onClick = onDelete) {
                    Text(deleteLabel, color = MaterialTheme.colorScheme.error)
                }
            } else {
                IconButton(onClick = onEdit) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = stringResource(R.string.action_edit_category)
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Default.DeleteOutline,
                        contentDescription = stringResource(R.string.action_delete_category),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}
