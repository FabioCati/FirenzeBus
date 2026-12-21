# FirenzeBus (Kotlin Multiplatform)

App **Kotlin Multiplatform (KMP)** per il trasporto pubblico urbano di **Firenze**, progettata per mettere in relazione diretta **orari programmati** e **arrivi stimati in tempo reale** con scostamenti espliciti (`In orario`, `-X min anticipo`, `+X min ritardo`), sempre comunicati tramite **colore + icona + testo**.

## Architettura

Il progetto adotta **logica condivisa pura in `shared`** e **UI 100% nativa per piattaforma**:

- **`shared/`** — Logica di dominio, dati, persistenza, UseCase, ViewModel e Dependency Injection (Koin + SKIE):
  - `domain/model/TransitModels.kt`: `Stop`, `TransitLine`, `LiveBus`, `Arrival`, `DaySchedule`, `ScheduleHourGroup`, `ScheduleSlot`, `TripDetail`, `TripStop`, `PunctualityStatus`, `BusFilter`, `ServiceDay`, `AppThemeMode`.
  - `domain/repository/Repositories.kt`: interfacce `TransitRepository`, `FavoritesRepository`, `SettingsRepository`.
  - `data/mock/FlorenceSeedData.kt` & `FlorenceMockTransitRepository.kt`: dataset realistico di Firenze (10 fermate principali con coordinate WGS84, 12 linee urbane e centri storici `C1/C2/C3/C4`, 12 bus animati in tempo reale, tabellone orario giornaliero `05:30–23:45` e dettaglio corsa con timeline fermate).
  - `data/storage/KeyValueStorage.kt`: astrazione multipiattaforma implementata con **AndroidX DataStore Preferences** (`androidMain`) e **`NSUserDefaults`** (`iosMain`) per preferiti e tema persistiti.
  - `presentation/FirenzeBusViewModels.kt` & `SharedTransitSession.kt`: 6 ViewModel dedicati (`MapViewModel`, `ScheduleViewModel`, `TripDetailViewModel`, `LinesViewModel`, `FavoritesViewModel`, `ThemeViewModel`) esposti a Swift tramite **SKIE** (`StateFlow` -> `AsyncSequence`, enum Kotlin -> enum Swift nativi).
  - `di/`: moduli **Koin** (`SharedKoinModules`, `AndroidKoinModules`, `IosKoinHelper`).

- **`androidApp/`** — **Jetpack Compose** nativo (**Material 3 Expressive** + **Haze**):
  - 4 livelli di vetro satinato opaco (`Haze`) sopra la mappa (`hazeSurface`, `hazeSurfaceStrong`, `hazeSurfaceSheet`, `hazeSurfaceNav`).
  - **MapLibre Android SDK** con tile vettoriali OpenFreeMap (`Liberty` / `Dark`, nessuna API key richiesta) + fallback automatico alla mappa vettoriale editoriale di Firenze (`FlorenceVectorMap`) in assenza di rete o in Preview.
  - **Jetpack Navigation 3** + `adaptive-navigation3` (`ListDetailSceneStrategy`) + supporto piega hardware (`androidx.window` `FoldingFeature`).
  - Layout adattivo: **Phone** (bottom bar floating + bottom sheet fermata + full-screen `TripDetail`), **Foldable** (rail laterale + pannello destro o dual-pane hinge-aware), **Tablet** (rail/sidebar con statistiche flotta live + master-detail).

- **`iosApp/`** — **SwiftUI** nativo (**Apple HIG & Liquid Glass**):
  - **MapKit** nativo centrato su Firenze con polyline a doppio contorno, annotation fermate e capsule bus animate con pallino di puntualità.
  - Superfici **Liquid Glass** (`#available(iOS 26.0, *) .glassEffect` con fallback `.ultraThinMaterial` / `.regularMaterial` + bordo speculare `0.75pt` su iOS 18–25), separatori hairline `0.5pt` e liste `Inset Grouped` (`18pt` radius).
  - Layout adattivo: **iPhone** (capsule Tab Bar fluttuante + sheet fermata concentrico `36pt` + `TripDetail` full-screen), **Foldable / Split** (rail glass compatto `68pt` + pannello destro flottante `30pt`), **iPad** (sidebar glass `212pt` con KPI flotta live + toggle tema + pannello destro o master-detail).

---

## Come eseguire il progetto

### Android
1. Apri il progetto in **Android Studio**.
2. Avvia la configurazione **`androidApp`** su emulatore o dispositivo fisico (Phone, Foldable o Tablet), oppure da terminale:
   ```bash
   ./gradlew :androidApp:assembleDebug
   ```
3. Esegui i test unitari della logica condivisa:
   ```bash
   ./gradlew :shared:testAndroidHostTest
   ```

### iOS / iPadOS
1. Apri `iosApp/iosApp.xcodeproj` in **Xcode** (il build phase `Compile Kotlin Framework` compila automaticamente `Shared.framework` tramite Gradle + SKIE) e seleziona un simulatore iPhone o iPad.
2. Oppure compila da riga di comando:
   ```bash
   xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'generic/platform=iOS Simulator' CODE_SIGNING_ALLOWED=NO build
   ```
3. Per testare i test KMP lato iOS Simulator:
   ```bash
   ./gradlew :shared:iosSimulatorArm64Test
   ```

---

## Feed in tempo reale: Regione Toscana Open Data (`rt-oraritr`)

L'app utilizza di default i feed ufficiali **GTFS-Realtime (Protocol Buffers)** di **Autolinee Toscane** pubblicati da Regione Toscana ([dati.toscana.it/dataset/rt-oraritr](https://dati.toscana.it/dataset/rt-oraritr), licenza CC-BY 4.0):

- **VehiclePositions:** `https://regionetoscana.smartregion.toscana.it/mobility/artifacts/gtfs-rt/vehicle-positions`
- **TripUpdates:** `https://regionetoscana.smartregion.toscana.it/mobility/artifacts/gtfs-rt/trip-updates`
- **Alerts:** `https://regionetoscana.smartregion.toscana.it/mobility/artifacts/gtfs-rt/alerts`

### Come funziona l'integrazione in `shared`
- **`GtfsRtDecoder.kt`**: decoder Protocol Buffers puro Kotlin Multiplatform (zero dipendenze native/codegen) per `FeedMessage`, `VehiclePosition`, `TripUpdate`, `StopTimeUpdate` e `Alert`.
- **`BinaryHttpClient.kt`**: client HTTP binario multipiattaforma (`HttpURLConnection` su Android, `NSURLSession` su iOS) con conversione fuso orario `Europe/Rome`.
- **`FlorenceGtfsCatalog.kt`**: indice statico ufficiale del servizio urbano di Firenze (`agency_id = "UFI"` di Autolinee Toscane: 92 linee urbane e 1.476 fermate fiorentine collegate ai principali hub della città).
- **`ToscanaGtfsRtTransitRepository.kt`**: interroga i 3 endpoint in parallelo ogni 20 secondi, filtra i mezzi urbani di Firenze, calcola gli arrivi reali (`programmato`, `stimato`, `ritardo/anticipo` in minuti) e la timeline della corsa, con **fallback automatico** a `FlorenceMockTransitRepository` in assenza di rete o fuori orario di servizio.
