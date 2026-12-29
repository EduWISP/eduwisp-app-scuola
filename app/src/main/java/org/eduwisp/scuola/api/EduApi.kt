// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Michele Salerno e i contributori di EduWISP
package org.eduwisp.scuola.api

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Esito di una chiamata all'API (ADR-0022). */
sealed interface Esito<out T> {
    data class Ok<T>(val valore: T) : Esito<T>
    data class Errore(val codice: Int, val messaggio: String) : Esito<Nothing>
    data class Rete(val motivo: String) : Esito<Nothing>
}

/** Scambio HTTP: in produzione HttpURLConnection, nei test un finto. */
fun interface Trasporto {
    @Throws(IOException::class)
    fun scambia(metodo: String, url: String, token: String?, corpo: String?): Pair<Int, String>

    /** Come [scambia], con intestazioni in più (la firma dell'azione, ADR-0047). */
    @Throws(IOException::class)
    fun scambiaCon(metodo: String, url: String, token: String?, corpo: String?, intestazioni: Map<String, String>): Pair<Int, String> =
        scambia(metodo, url, token, corpo)
}

class HttpTrasporto(private val timeoutMs: Int = 20_000) : Trasporto {
    override fun scambia(metodo: String, url: String, token: String?, corpo: String?): Pair<Int, String> =
        scambiaCon(metodo, url, token, corpo, emptyMap())

    override fun scambiaCon(metodo: String, url: String, token: String?, corpo: String?, intestazioni: Map<String, String>): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = metodo
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            c.instanceFollowRedirects = false
            c.setRequestProperty("Accept", "application/json")
            token?.let { c.setRequestProperty("Authorization", "Bearer $it") }
            intestazioni.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (corpo != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.outputStream.use { it.write(corpo.toByteArray(Charsets.UTF_8)) }
            }
            val codice = c.responseCode
            val testo = (if (codice >= 400) c.errorStream else c.inputStream)?.use {
                it.readBytes().toString(Charsets.UTF_8)
            } ?: ""
            return codice to testo
        } finally {
            c.disconnect()
        }
    }
}

/** Client dell'API `/api/app/v1/` del server della scuola. */
class EduApi(
    server: String,
    private val token: () -> String?,
    private val ruolo: () -> Int? = { null },
    /** Firma con la chiave del telefono (ADR-0047); null se il telefono non ha ancora una chiave. */
    private val firma: (ByteArray) -> String? = { null },
    private val adesso: () -> Long = { System.currentTimeMillis() / 1000 },
    private val trasporto: Trasporto = HttpTrasporto(),
) {
    private val base = server.trimEnd('/') + "/api/app/v1/"

    private fun url(percorso: String, parametri: Map<String, String?> = emptyMap()): String {
        val tutti = parametri + ("membership" to ruolo()?.toString())
        val query = tutti.filterValues { !it.isNullOrEmpty() }.entries.joinToString("&") {
            it.key + "=" + URLEncoder.encode(it.value, "UTF-8")
        }
        return base + percorso + if (query.isEmpty()) "" else "?$query"
    }

    private fun <T> chiama(metodo: String, url: String, corpo: JSONObject?, firmata: Boolean = false, leggi: (String) -> T): Esito<T> {
        val testoCorpo = corpo?.toString()
        val intestazioni = if (firmata) intestazioniFirma(metodo, url, testoCorpo) else emptyMap()
        val (codice, testo) = try {
            trasporto.scambiaCon(metodo, url, token(), testoCorpo, intestazioni)
        } catch (e: IOException) {
            return Esito.Rete(e.message ?: e.javaClass.simpleName)
        }
        return try {
            if (codice in 200..299) {
                Esito.Ok(leggi(testo))
            } else {
                val messaggio = testo.takeIf { it.isNotBlank() }?.let {
                    JSONObject(it).optString("errore").ifBlank { JSONObject(it).optString("detail") }
                }.orEmpty()
                Esito.Errore(codice, messaggio.ifBlank { "Errore $codice" })
            }
        } catch (e: JSONException) {
            Esito.Rete("risposta non valida (HTTP $codice)")
        }
    }

    private fun intestazioniFirma(metodo: String, url: String, corpo: String?): Map<String, String> {
        val ora = adesso()
        val f = firma(testoDaFirmare(metodo, URL(url).path, ora, corpo)) ?: return emptyMap()
        return mapOf("X-EduWISP-Ora" to ora.toString(), "X-EduWISP-Firma" to f)
    }

    fun accedi(utente: String, password: String, telefono: String): Esito<String> = chiama(
        "POST",
        base + "accedi",
        JSONObject().put("username", utente).put("password", password).put("telefono", telefono),
    ) { JSONObject(it).getString("token") }

    fun esci(): Esito<Unit> = chiama("POST", url("esci"), JSONObject()) { }

    fun io(): Esito<Io> = chiama("GET", url("io"), null) { Io.da(JSONObject(it)) }

    fun classi(soloCoordinate: Boolean = false): Esito<List<ClasseBreve>> =
        chiama("GET", url("classi", mapOf("solo" to if (soloCoordinate) "coordinate" else null)), null) {
            JSONArray(it).oggetti().map(ClasseBreve::da)
        }

    fun classe(id: Int): Esito<Classe> = chiama("GET", url("classi/$id"), null) { Classe.da(JSONObject(it)) }

    fun sblocca(classe: Int, app: Int, minuti: Int): Esito<Unit> =
        chiama("POST", url("classi/$classe/sblocchi"), JSONObject().put("app", app).put("minuti", minuti)) { }

    fun terminaSblocco(id: Int): Esito<Unit> = chiama("POST", url("sblocchi/$id/termina"), JSONObject()) { }

    fun richieste(soloCoordinate: Boolean = false): Esito<List<RichiestaBreve>> =
        chiama("GET", url("richieste", mapOf("solo" to if (soloCoordinate) "coordinate" else null)), null) {
            JSONArray(it).oggetti().map(RichiestaBreve::da)
        }

    fun richiesta(id: Int): Esito<Richiesta> = chiama("GET", url("richieste/$id"), null) { Richiesta.da(JSONObject(it)) }

    fun decidi(id: Int, approva: Boolean, motivo: String): Esito<Richiesta> = chiama(
        "POST",
        url("richieste/$id/decisione"),
        JSONObject().put("approva", approva).put("motivo", motivo),
    ) { Richiesta.da(JSONObject(it)) }

    /** Segnalazioni visibili a questo utente (ADR-0043). */
    fun segnalazioni(): Esito<List<SegnalazioneBreve>> =
        chiama("GET", url("segnalazioni"), null) { JSONArray(it).oggetti().map(SegnalazioneBreve::da) }

    fun segnalazione(uid: String): Esito<SegnalazioneDettaglio> =
        chiama("GET", url("segnalazioni/$uid"), null) { SegnalazioneDettaglio.da(JSONObject(it)) }

    /** [azione]: prendi, nota (testo) o chiudi (motivo). */
    fun azioneSegnalazione(uid: String, azione: String, corpo: Map<String, String>): Esito<Unit> =
        chiama("POST", url("segnalazioni/$uid/$azione"), JSONObject(corpo), firmata = true) { }

    /** SOS attivi visibili a questo utente (ADR-0045). */
    fun sosAttivi(): Esito<List<Sos>> =
        chiama("GET", url("sos"), null) { JSONObject(it).getJSONArray("attivi").oggetti().map(Sos::da) }

    fun sos(uid: String): Esito<Sos> = chiama("GET", url("sos/$uid"), null) { Sos.da(JSONObject(it)) }

    fun sosPianta(uid: String): Esito<PiantaSos> = chiama("GET", url("sos/$uid/pianta"), null) { PiantaSos.da(JSONObject(it)) }

    /** [azione]: «vado» oppure «chiudi» (archivia) con [esito], [tipo] e la [password] come firma. */
    fun sosAzione(uid: String, azione: String, esito: String = "", tipo: String = "", password: String = ""): Esito<Sos> =
        chiama(
            "POST",
            url("sos/$uid/$azione"),
            JSONObject().put("esito", esito).put("tipo", tipo).put("password", password),
            firmata = true,
        ) { Sos.da(JSONObject(it)) }

    // Chiave di firma del telefono (ADR-0047).
    fun chiaveRegistrata(): Esito<Boolean> = chiama("GET", url("chiave"), null) { JSONObject(it).getBoolean("registrata") }

    fun registraChiave(pubblica: String): Esito<Unit> =
        chiama("PUT", url("chiave"), JSONObject().put("chiave", pubblica)) { }

    // Notifiche immediate (ADR-0046): indirizzo UnifiedPush del ntfy del server.
    fun pushStato(): Esito<PushStato> = chiama("GET", url("push"), null) { PushStato.da(JSONObject(it)) }

    fun pushRegistra(indirizzo: String): Esito<Unit> =
        chiama("PUT", url("push"), JSONObject().put("indirizzo", indirizzo)) { }

    fun pushTogli(): Esito<Unit> = chiama("DELETE", url("push"), null) { }

    fun riepilogo(): Esito<Int> = chiama("GET", url("riepilogo"), null) { JSONObject(it).getInt("richieste_in_attesa") }

    fun vediComeElenco(ruolo: String, cerca: String = ""): Esito<List<Persona>> =
        chiama("GET", url("vedi-come", mapOf("ruolo" to ruolo, "cerca" to cerca)), null) {
            JSONArray(it).oggetti().map(Persona::da)
        }

    fun vediComeAttiva(appartenenza: Int): Esito<Unit> =
        chiama("POST", base + "vedi-come", JSONObject().put("ruolo", appartenenza)) { }

    fun vediComeEsci(): Esito<Unit> = chiama("DELETE", base + "vedi-come", null) { }
}

fun JSONArray.oggetti(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

fun JSONObject.testo(nome: String): String? = if (isNull(nome)) null else optString(nome).takeIf { it.isNotEmpty() }


/** Testo firmato dal telefono: METODO, percorso, ora e SHA-256 del corpo (ADR-0047). */
fun testoDaFirmare(metodo: String, percorso: String, ora: Long, corpo: String?): ByteArray {
    val h = java.security.MessageDigest.getInstance("SHA-256").digest((corpo ?: "").toByteArray(Charsets.UTF_8))
    val esa = h.joinToString("") { "%02x".format(it) }
    return "$metodo\n$percorso\n$ora\n$esa".toByteArray(Charsets.UTF_8)
}
