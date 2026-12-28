# Puntina

Un popup giradischi in ASCII sulla schermata di blocco Android. Il vinile gira mentre ascolti e la copertina del brano è sull'etichetta e sulla custodia.

![Il popup: custodia, vinile ambra che gira e braccio con la punta rossa](docs/anteprima.gif)

- Funziona con qualsiasi player che mostra i comandi musicali di Android: YouTube Music, Spotify, Apple Music, Tidal, Deezer, file sul telefono.
- Gratis, senza pubblicità. Non ha accesso a internet: quello che ascolti resta sul telefono.
- Android 8 o successivo. Provata finora su un Android 14 emulato, non ancora su telefoni reali: se qualcosa non va, apri una segnalazione con modello e versione di Android.

*English below.*

## Installazione

1. Sul telefono, **[scarica Puntina.apk](https://github.com/Hhapca/BetterMusicVisual/raw/main/download/Puntina.apk)** e aprilo. Se Android lo chiede, consenti l'installazione dal browser o dal gestore file.
2. Apri Puntina e attiva i due permessi, nell'ordine in cui li mostra:
   - **Accesso alle notifiche**: serve a sapere titolo, artista e copertina.
   - **Mostra sopra altre app**: serve ad aprire il popup da solo.
3. Fai partire un brano e blocca il telefono.

**L'interruttore è bloccato?** Android 13 e successivi lo fanno con le app che non arrivano da uno store. Prova una volta l'interruttore, poi apri *Informazioni app*, tocca i tre puntini in alto a destra e scegli *Consenti impostazioni con limitazioni*.

**Xiaomi, Oppo, vivo e simili:** in *Informazioni app* consenti anche *Mostra su schermata di blocco* e *Apri nuove finestre in background*, se ci sono.

## Uso

- Trascina il popup per spostarlo. Pizzicalo, o tira l'angolo, per cambiarne la misura. Può essere alto al massimo metà schermo e resta dove lo lasci.
- Scorri in su fuori dal popup per sbloccare.
- Torna indietro per vedere la schermata di blocco normale, con le notifiche. Il popup torna la volta dopo.

Mentre il popup è aperto vedi lo sfondo e un orologio, ma non l'elenco delle notifiche né il riquadro musicale di sistema. Se home e schermata di blocco hanno sfondi diversi, Android può mostrare quello della home.

## Privacy

Puntina non ha il permesso di usare internet, non raccoglie dati e non conserva quello che ascolti. Titolo, artista e copertina arrivano dal player già attivo sul telefono e restano in memoria solo per disegnare il popup. Il contenuto delle altre notifiche non viene letto.

## Compilare

Servono JDK 17 o successivo e l'SDK Android 36.

```bash
./gradlew testReleaseUnitTest assembleRelease
```

Senza una chiave propria l'APK viene firmato con quella di prova. Per usarne una, imposta `PUNTINA_KEY` sul percorso di un file `key.properties` con `file`, `alias` e `password`.

| Dove | Cosa |
| --- | --- |
| `core/` | Il disegno a caratteri, in Java puro, con i test |
| `music/` | Segue i player attivi e apre il popup |
| `ui/` | Il popup e la schermata di configurazione |

---

## English

An ASCII turntable popup for the Android lock screen. The record spins while you listen and wears the cover of the song. The cover is on the label and on the sleeve. It works with any player that shows Android's media controls, has no ads and no internet access, and needs Android 8 or later.

1. On the phone, **[download Puntina.apk](https://github.com/Hhapca/BetterMusicVisual/raw/main/download/Puntina.apk)** and open it.
2. Open Puntina and turn on the two permissions: notification access (to know the song) and display over other apps (to open the popup).
3. Play something and lock the phone.

If a switch is greyed out, try it once, then open *App info*, tap the three dots and choose *Allow restricted settings*.

Drag the popup to move it, pinch it or pull its corner to resize it, swipe up beside it to unlock, go back for the normal lock screen. While it is open you see your wallpaper and a clock, not the list of notifications.

Puntina collects nothing: titles and covers come from the player already running on the phone and are only used to draw the popup.

## Licenze

Il codice è distribuito con [licenza MIT](LICENSE). I font inclusi, non modificati, hanno la licenza SIL Open Font 1.1:

- JetBrains Mono, © 2020 The JetBrains Mono Project Authors ([testo](app/src/main/assets/mono-OFL.txt))
- League Gothic, © 2010 The League Gothic Project Authors ([testo](app/src/main/assets/band-OFL.txt))

Il Gradle Wrapper è distribuito con licenza Apache 2.0.

YouTube Music, Spotify, Apple Music, Tidal, Deezer e Android sono marchi dei rispettivi proprietari. Puntina è un progetto indipendente, non affiliato a loro né approvato da loro. Le copertine mostrate dall'app appartengono ai rispettivi titolari e non sono incluse in questo progetto. Quella dell'anteprima è un disegno originale.
