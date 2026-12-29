# Changelog — eduwisp-app-scuola

## Non rilasciato / Unreleased

- Firma di ogni azione (ADR-0047): chiave ECDSA P-256 nel chip sicuro del telefono, registrata sul server dopo l'accesso; prima di prendere in carico, annotare, chiudere una segnalazione o agire su un SOS l'app chiede impronta, volto o PIN (Android 11+). / *Every action signed by the phone.*

- SOS: la chiusura diventa archiviazione firmata (esito, motivazione, conferma con la propria password); l'SOS non si cancella più. / *Signed SOS archiving.*

- Notifiche immediate (ADR-0046): con l'app ntfy configurata sul server della scuola, l'SOS arriva anche ad app chiusa, con una notifica d'allarme senza nomi. Un riquadro spiega come attivarle. Libreria UnifiedPush connector 3.3.6 (Apache 2.0). / *Immediate SOS notifications through UnifiedPush and the school's own ntfy.*

## 0.2.0 — 2026-12-28

- SOS (ADR-0045, proposta): con l'app aperta controlla gli SOS ogni 15 secondi; banner rosso in cima a ogni pagina con suono d'allarme, dettaglio con zona e pianta disegnata, «Sto andando» e chiusura con una riga di esito.

- Segnalazioni (ADR-0043): chi le riceve vede in alto «Segnalazioni (n)» con quelle ancora da prendere in carico; elenco, dettaglio, presa in carico, note interne e chiusura con motivo. La voce compare solo a chi ha segnalazioni da vedere.

## 0.1.2 — 24 dicembre 2026

- Indirizzo della demo aggiornato: `demo.eduwisp.org` non esiste più, ora `demo-school.eduwisp.org` (scuola) e `demo-family.eduwisp.org` (famiglia). / *Demo address updated: `demo.eduwisp.org` no longer exists.*
- Strumenti di build aggiornati: Gradle 9.9.4, Android Gradle Plugin 9.5.3 (Kotlin integrato), Kotlin 2.4.21 (la più recente supportata da CodeQL), Compose BOM 2026.12.00, compileSdk 37.1 (targetSdk invariato). / *Build tools updated: Gradle 9.9.4, AGP 9.5.3 with built-in Kotlin, Kotlin 2.4.21, Compose BOM 2026.12.00, compileSdk 37.1; targetSdk unchanged.*

- Sblocco per la classe: app e durata si scelgono sempre, niente di già selezionato. / *App and duration must be chosen explicitly.*
- «Mostra» per rileggere la password. / *Show password.*
- Nome corto «Scuola» sotto l'icona e icona propria, diversa dalle altre app EduWISP. / *Short launcher name and its own icon.*
- Richieste di app: sotto la motivazione, l'avviso che la vede anche lo studente sul suo tablet (ADR-0023). / *Teachers are told the student sees the reason.*
- 0.1.0 — Prototipo (ADR-0022): accesso con token cifrato, menu dal server per docente, coordinatore, dirigente; classi, studenti e tablet; sblocco e richiusura delle app per la lezione; richieste di app con decisione motivata; coordinamento; riepilogo dell'istituto; «vedi come» per l'amministratore; controllo periodico con notifica senza nomi. / *0.1.0 — Prototype.*
