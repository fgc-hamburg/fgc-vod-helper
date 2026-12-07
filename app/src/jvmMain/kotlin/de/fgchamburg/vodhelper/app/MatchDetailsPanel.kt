package de.fgchamburg.vodhelper.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import de.fgchamburg.vodhelper.core.details.CharacterSuggestions
import de.fgchamburg.vodhelper.core.details.DetailsMessages
import de.fgchamburg.vodhelper.core.details.SetSearch
import de.fgchamburg.vodhelper.core.project.Match
import de.fgchamburg.vodhelper.core.project.MatchField
import de.fgchamburg.vodhelper.core.project.StartggEvent
import de.fgchamburg.vodhelper.core.project.StartggSet
import de.fgchamburg.vodhelper.core.project.get
import de.fgchamburg.vodhelper.core.startgg.StartggMessages

/**
 * The details of marked match [number] (at [index] in [matches]): the fields to type on the left, the event's
 * start.gg matches to search and pick from on the right.
 */
@Composable
fun MatchDetailsPanel(
    number: Int,
    index: Int,
    match: Match,
    matches: List<Match>,
    event: StartggEvent?,
    query: String,
    onQueryChange: (String) -> Unit,
    onPick: (StartggSet) -> Unit,
    onType: (MatchField, String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(DetailsMessages.heading(number), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onDone, modifier = Modifier.testTag("details-done")) { Text(DetailsMessages.DONE) }
        }
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            DetailFields(match, event?.characters.orEmpty(), onType, Modifier.weight(1f).fillMaxHeight())
            SetPicker(index, match, matches, event, query, onQueryChange, onPick, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

private val CHARACTER_FIELDS = setOf(MatchField.CHARACTERS1, MatchField.CHARACTERS2)

/** One field per detail; under each characters field, names from the event that fit what's being typed. */
@Composable
private fun DetailFields(match: Match, characters: List<String>, onType: (MatchField, String) -> Unit, modifier: Modifier) {
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(DetailsMessages.FIELDS_HEADING, style = MaterialTheme.typography.labelLarge)
        MatchField.entries.forEach { field ->
            val tag = field.serialName()
            val value = match.details.get(field)
            val typed = field in match.edited && match.startggSetId != null
            // Kept here so the cursor stays where the user put it; a value set from outside (a suggestion, a pick)
            // puts the cursor at its end.
            var edit by remember(field) { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
            val shown = if (edit.text == value) edit else TextFieldValue(value, TextRange(value.length))
            OutlinedTextField(
                value = shown,
                onValueChange = {
                    edit = it
                    if (it.text != value) onType(field, it.text)
                },
                label = { Text(DetailsMessages.label(field)) },
                singleLine = true,
                supportingText = if (typed) ({ Text(DetailsMessages.TYPED_HINT) }) else null,
                modifier = Modifier.fillMaxWidth().testTag("field-$tag"),
            )
            if (field in CHARACTER_FIELDS) {
                val suggestions = CharacterSuggestions.suggest(value, characters)
                if (suggestions.isNotEmpty()) {
                    Row {
                        suggestions.forEach { name ->
                            TextButton(
                                onClick = { onType(field, CharacterSuggestions.complete(value, name)) },
                                modifier = Modifier.testTag("suggestion-$tag-$name"),
                            ) { Text(name) }
                        }
                    }
                }
            }
        }
    }
}

/** The event's start.gg matches, narrowed by [query]; each says when it's this match's or another match's. */
@Composable
private fun SetPicker(
    index: Int,
    match: Match,
    matches: List<Match>,
    event: StartggEvent?,
    query: String,
    onQueryChange: (String) -> Unit,
    onPick: (StartggSet) -> Unit,
    modifier: Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(DetailsMessages.PICK_HEADING, style = MaterialTheme.typography.labelLarge)
        if (event == null) {
            Text(DetailsMessages.NO_EVENT, style = MaterialTheme.typography.bodySmall)
            return@Column
        }
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            label = { Text(DetailsMessages.SEARCH_LABEL) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("set-search"),
        )
        val sets = SetSearch.filter(event.sets, query)
        if (sets.isEmpty()) {
            Text(DetailsMessages.NO_RESULTS, style = MaterialTheme.typography.bodySmall)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(sets, key = { it.id }) { set ->
                val picked = set.id == match.startggSetId
                val note = if (picked) DetailsMessages.PICKED_HERE else SetSearch.usedBy(matches, set.id, index)?.let(DetailsMessages::usedFor)
                Surface(
                    onClick = { onPick(set) },
                    color = if (picked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth().testTag("pick-${set.id}"),
                ) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                        Text(StartggMessages.matchTitle(set.details), style = MaterialTheme.typography.bodyMedium)
                        note?.let { Text(it, style = MaterialTheme.typography.labelSmall, modifier = Modifier.testTag("used-${set.id}")) }
                    }
                }
            }
        }
    }
}

/** The field's name as in project.json, e.g. "characters1", used in test tags. */
private fun MatchField.serialName(): String = name.lowercase()
