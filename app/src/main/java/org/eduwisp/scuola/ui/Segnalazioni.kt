// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Michele Salerno e i contributori di EduWISP
package org.eduwisp.scuola.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.eduwisp.scuola.R
import org.eduwisp.scuola.Sessione
import org.eduwisp.scuola.api.Esito
import org.eduwisp.scuola.api.SegnalazioneBreve
import org.eduwisp.scuola.api.SegnalazioneDettaglio

/**
 * Segnalazioni di bullismo e sui docenti (ADR-0043), solo per chi le riceve. Il server decide chi
 * vede cosa: il docente segnalato non la vede mai.
 */
@Composable
internal fun ElencoSegnalazioni(elenco: List<SegnalazioneBreve>, onApri: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text(stringResource(R.string.segn_riservate), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
        if (elenco.isEmpty()) item { Text(stringResource(R.string.segn_nessuna)) }
        items(elenco, key = { it.uid }) { s ->
            Card(Modifier.fillMaxWidth().clickable { onApri(s.uid) }) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(nomeTipo(s.tipo) + (s.studente?.let { " · $it" } ?: ""), fontWeight = FontWeight.SemiBold)
                    Text(nomeStatoSegn(s.stato) + " · " + s.inviata.take(10), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
internal fun DettaglioSegnalazione(sessione: Sessione, d: SegnalazioneDettaglio, solaLettura: Boolean, onCambiata: () -> Unit, onIndietro: () -> Unit) {
    val scope = rememberCoroutineScope()
    val contesto = androidx.compose.ui.platform.LocalContext.current
    val titoloFirma = stringResource(R.string.conferma_firma)
    var nota by remember { mutableStateOf("") }
    var motivo by remember { mutableStateOf("") }
    var errore by remember { mutableStateOf<String?>(null) }
    fun azione(nome: String, corpo: Map<String, String> = emptyMap()) {
        scope.launch {
            val att = contesto as? android.app.Activity
            if (att != null && !org.eduwisp.scuola.firma.Firmatore.conferma(att, titoloFirma)) return@launch
            val e = withContext(Dispatchers.IO) { sessione.api().azioneSegnalazione(d.uid, nome, corpo) }
            if (e is Esito.Ok) {
                nota = ""
                motivo = ""
                errore = null
                onCambiata()
            } else {
                errore = messaggio(e)
            }
        }
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { TextButton(onClick = onIndietro) { Text(stringResource(R.string.indietro)) } }
        item {
            Text(nomeTipo(d.tipo), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            d.studente?.let { Text(stringResource(R.string.segn_studente, it)) }
            if (d.docente.isNotBlank()) Text(stringResource(R.string.segn_docente, d.docente))
            Text(nomeStatoSegn(d.stato) + " · " + d.inviata.take(16).replace('T', ' '), style = MaterialTheme.typography.bodySmall)
            if (d.daGenitore) Text(stringResource(R.string.segn_da_genitore), style = MaterialTheme.typography.bodySmall)
            if (d.ancheUfficio) Text(stringResource(R.string.segn_anche_usr), color = MaterialTheme.colorScheme.error)
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(d.testo.ifBlank { stringResource(R.string.segn_senza_testo) })
                    val dettagli = listOfNotNull(luogo(d.dove)?.let { stringResource(it) }, d.daQuando.takeIf { it.isNotBlank() })
                    if (dettagli.isNotEmpty()) Text(dettagli.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (d.stato == "chiusa") item { Text(stringResource(R.string.segn_chiusa_motivo, d.motivoChiusura)) }
        items(d.note) { n -> Text("${n.first} · ${n.second}", style = MaterialTheme.typography.bodyMedium) }
        if (!solaLettura && d.stato != "chiusa") {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (d.stato == "ricevuta") Button(onClick = { azione("prendi") }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.segn_prendi)) }
                    OutlinedTextField(nota, { nota = it.take(2000) }, label = { Text(stringResource(R.string.segn_nota)) }, modifier = Modifier.fillMaxWidth())
                    OutlinedButton(onClick = { azione("nota", mapOf("testo" to nota)) }, enabled = nota.isNotBlank()) { Text(stringResource(R.string.segn_aggiungi_nota)) }
                    OutlinedTextField(motivo, { motivo = it.take(500) }, label = { Text(stringResource(R.string.segn_motivo)) }, modifier = Modifier.fillMaxWidth())
                    Row { OutlinedButton(onClick = { azione("chiudi", mapOf("motivo" to motivo)) }, enabled = motivo.isNotBlank()) { Text(stringResource(R.string.segn_chiudi)) } }
                }
            }
        }
        errore?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
    }
}

@Composable
private fun nomeTipo(t: String) = stringResource(if (t == "docente") R.string.segn_tipo_docente else R.string.segn_tipo_bullismo)

@Composable
private fun nomeStatoSegn(s: String) = stringResource(
    when (s) {
        "in_carico" -> R.string.segn_in_carico
        "chiusa" -> R.string.segn_chiusa
        else -> R.string.segn_ricevuta
    },
)

private fun luogo(k: String) = when (k) {
    "scuola" -> R.string.segn_a_scuola
    "online" -> R.string.segn_online
    "fuori" -> R.string.segn_fuori
    else -> null
}
