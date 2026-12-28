# BetterMusicVisual

Un popup giradischi in ASCII sulla schermata di blocco Android. Il vinile gira mentre ascolti e la copertina del brano è sull'etichetta e sulla custodia.

![Il popup: custodia, vinile ambra che gira e braccio con la punta rossa](docs/anteprima.gif)

- Funziona con qualsiasi player che mostra i comandi musicali di Android: YouTube Music, Spotify, Apple Music, Tidal, Deezer, file sul telefono.
- Gratis, senza pubblicità. Non ha accesso a internet: quello che ascolti resta sul telefono.
- Android 8 o successivo. Provata su un telefono reale con YouTube Music e su un Android 14 emulato: se sul tuo qualcosa non va, apri una segnalazione con modello e versione di Android.

*English below.*

## Installazione

Se scarichi l'APK dal browser, Google Play Protect può fermarlo con l'avviso "App bloccata per proteggere il tuo dispositivo. Questa app può richiedere l'accesso a dati sensibili". Può succedere a qualsiasi app scaricata dal browser che chiede l'accesso alle notifiche. BetterMusicVisual lo usa solo per sapere titolo, artista e copertina di ciò che ascolti, e il codice è tutto qui.

La strada consigliata passa da [Obtainium](https://github.com/ImranR98/Obtainium/releases/latest), un'app libera che installa e aggiorna le app direttamente dalla loro fonte:

1. Installa Obtainium ([download diretto](https://github.com/ImranR98/Obtainium/releases/latest/download/app-release.apk)) e aprilo.
2. Tocca *Aggiungi app*, incolla questo indirizzo e tocca *Aggiungi*:

   ```
   https://raw.githubusercontent.com/Hhapca/BetterMusicVisual/main/download/BetterMusicVisual.apk
   ```

3. Installa BetterMusicVisual da lì e aprila.
4. Attiva i due permessi, nell'ordine in cui li mostra:
   - **Accesso alle notifiche**: serve a sapere titolo, artista e copertina.
   - **Mostra sopra altre app**: serve ad aprire il popup da solo.
5. Fai partire un brano e blocca il telefono.

Con un computer e il debug USB attivo puoi usare anche `adb install BetterMusicVisual.apk`. Il file si scarica [da qui](https://github.com/Hhapca/BetterMusicVisual/raw/main/download/BetterMusicVisual.apk).

**L'interruttore è bloccato?** Android 13 e successivi lo fanno con le app che non arrivano da uno store. Prova una volta l'interruttore, poi apri *Informazioni app*, tocca i tre puntini in alto a destra e scegli *Consenti impostazioni con limitazioni*.

**Xiaomi, Oppo, vivo e simili:** in *Informazioni app* consenti anche *Mostra su schermata di blocco* e *Apri nuove finestre in background*, se ci sono.

## Uso

- Trascina il popup per spostarlo. Pizzicalo, o tira l'angolo, per cambiarne la misura. Può essere alto al massimo metà schermo e resta dove lo lasci.
- Scorri in su fuori dal popup per sbloccare.
- Torna indietro per vedere la schermata di blocco normale, con le notifiche. Il popup torna la volta dopo.

Mentre il popup è aperto vedi lo sfondo e un orologio, ma non l'elenco delle notifiche né il riquadro musicale di sistema. Se home e schermata di blocco hanno sfondi diversi, Android può mostrare quello della home.

## Privacy

BetterMusicVisual non ha il permesso di usare internet, non raccoglie dati e non conserva quello che ascolti. Titolo, artista e copertina arrivano dal player già attivo sul telefono e restano in memoria solo per disegnare il popup. Il contenuto delle altre notifiche non viene letto.

## Compilare

Servono JDK 17 o successivo e l'SDK Android 36. Nel codice trovi anche `puntina`, il primo nome dell'app: resta come identificativo su Android, così gli aggiornamenti si installano sopra la versione precedente.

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

1. Install [Obtainium](https://github.com/ImranR98/Obtainium/releases/latest), tap *Add App*, paste `https://raw.githubusercontent.com/Hhapca/BetterMusicVisual/main/download/BetterMusicVisual.apk` and install BetterMusicVisual from there. Opened from a browser, [the APK](https://github.com/Hhapca/BetterMusicVisual/raw/main/download/BetterMusicVisual.apk) can be stopped by Google Play Protect, as happens to sideloaded apps that ask for notification access. BetterMusicVisual uses it only for the title, artist and cover of what is playing.
2. Open BetterMusicVisual and turn on the two permissions: notification access (to know the song) and display over other apps (to open the popup).
3. Play something and lock the phone.

If a switch is greyed out, try it once, then open *App info*, tap the three dots and choose *Allow restricted settings*.

Drag the popup to move it, pinch it or pull its corner to resize it, swipe up beside it to unlock, go back for the normal lock screen. While it is open you see your wallpaper and a clock, not the list of notifications.

BetterMusicVisual collects nothing: titles and covers come from the player already running on the phone and are only used to draw the popup.

## Licenze

Il codice è distribuito con [licenza MIT](LICENSE). I font inclusi, non modificati, hanno la licenza SIL Open Font 1.1:

- JetBrains Mono, © 2020 The JetBrains Mono Project Authors ([testo](app/src/main/assets/mono-OFL.txt))
- League Gothic, © 2010 The League Gothic Project Authors ([testo](app/src/main/assets/band-OFL.txt))

Il Gradle Wrapper è distribuito con licenza Apache 2.0.

YouTube Music, Spotify, Apple Music, Tidal, Deezer e Android sono marchi dei rispettivi proprietari. BetterMusicVisual è un progetto indipendente, non affiliato a loro né approvato da loro. Le copertine mostrate dall'app appartengono ai rispettivi titolari e non sono incluse in questo progetto. Quella dell'anteprima è un disegno originale.
