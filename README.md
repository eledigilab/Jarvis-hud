# Jarvis HUD per Android

MVP Android nativo in Kotlin con HUD futuristico originale, animazioni Canvas e conversazione vocale automatica. Non contiene loghi, nomi grafici o asset Marvel.

## Comportamento

- Quando l'app entra in **foreground**, chiede il permesso microfono (solo la prima volta) e avvia automaticamente l'ascolto.
- Una breve pausa chiude la frase, mostra lo stato di elaborazione e genera una risposta.
- La risposta viene sempre letta con la sintesi vocale italiana di Android.
- Terminata la voce, il microfono riparte automaticamente. Il microfono viene fermato durante la sintesi per evitare l'eco.
- Quando l'app passa in background, ascolto e voce si fermano. Non è presente alcun pulsante per parlare.
- L'icona a ingranaggio in alto a destra serve esclusivamente per configurare l'AI.

Il ciclo usa sessioni consecutive di `SpeechRecognizer`, perché Android non offre uno stream di riconoscimento perpetuo. Il riconoscimento **on-device** viene preferito da Android 12 in poi; se il pacchetto italiano non è installato, l'app passa al servizio vocale di sistema.

## AI a costo zero

La configurazione iniziale funziona senza chiavi e senza rete con un fallback locale limitato: saluti, ora, data, calcoli semplici e informazioni sulla modalità. Per domande generali è predisposto **Gemini 3.5 Flash-Lite** tramite la fascia gratuita di Gemini Developer API.

1. Crea una chiave nel portale [Google AI Studio](https://aistudio.google.com/app/apikey).
2. Avvia l'app e tocca l'ingranaggio in alto a destra.
3. Incolla la chiave e lascia `gemini-3.5-flash-lite` come modello.
4. Tocca **Salva**. La conversazione successiva userà Gemini.

La chiave non è inclusa nel progetto né nell'APK: viene inserita dopo l'installazione e cifrata sul dispositivo con Android Keystore. Per un prototipo personale questa scelta permette di evitare un server. Per un'app pubblicata, una chiave usata direttamente da un client mobile può comunque essere estratta durante l'esecuzione: Google raccomanda un proxy backend e un sistema di secret management. La fascia gratuita ha quote variabili e, secondo le condizioni correnti di Google, i contenuti possono essere usati per migliorare i prodotti Google.

Una licenza ChatGPT Edu non viene usata dal progetto. ChatGPT e OpenAI API sono servizi separati; l'accesso al workspace Edu non conferisce automaticamente accesso a un'organizzazione API.

## Requisiti

- Android Studio Meerkat 2024.3.1 o successivo
- JDK 17
- Android SDK Platform 36 e Build Tools 36.x
- Smartphone Android 8.0 (API 26) o successivo, con microfono e un motore TTS italiano

Il progetto imposta sia `compileSdk = 36` sia `targetSdk = 36`.

## Build

Apri la cartella `JarvisHUD` in Android Studio e attendi la sincronizzazione. In alternativa:

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

L'APK sarà creato in `app/build/outputs/apk/debug/app-debug.apk`.

Se Android Studio segnala l'assenza dell'SDK 36, apri **Tools → SDK Manager**, installa **Android SDK Platform 36** e l'ultima versione dei **Build Tools 36.x**, quindi sincronizza di nuovo.

## Architettura essenziale

- `MainActivity`: lifecycle foreground/background e orchestrazione del ciclo.
- `VoiceLoopController`: riconoscimento vocale on-device con fallback di sistema.
- `TtsSpeaker`: output vocale italiano con callback di fine frase.
- `ConversationEngine`: memoria breve, selezione Gemini/fallback e thread di rete.
- `GeminiClient`: chiamata REST HTTPS con chiave nell'header, timeout e parsing sicuro.
- `SecretStore`: cifratura AES-GCM tramite Android Keystore.
- `HudView`: HUD e animazioni disegnati interamente con primitive Canvas.

## Privacy e limiti

- L'indicatore microfono di Android resta visibile secondo le regole del sistema operativo.
- Il fallback locale non invia testo in rete.
- Con Gemini, il testo riconosciuto viene inviato alle API Google.
- Il riconoscimento vocale di sistema può usare servizi online in base al dispositivo e ai language pack installati.
- La voce segue l'uscita audio scelta dal sistema (altoparlante del telefono, cuffie o Bluetooth collegato).
- Produttori Android diversi possono applicare timeout o comportamenti differenti a `SpeechRecognizer`.

## Licenza

Codice distribuito con licenza MIT. L'interfaccia è un design originale ispirato genericamente agli HUD fantascientifici.

## Riferimenti ufficiali

- [Configurazione Android 16 / API 36](https://developer.android.com/about/versions/16/setup-sdk)
- [SpeechRecognizer Android](https://developer.android.com/reference/android/speech/SpeechRecognizer)
- [Prezzi e fascia gratuita Gemini Developer API](https://ai.google.dev/gemini-api/docs/pricing)
- [Sicurezza delle chiavi Gemini](https://ai.google.dev/gemini-api/docs/api-key)
- [Separazione tra abbonamento ChatGPT e OpenAI API](https://help.openai.com/en/articles/8156019-is-api-usage-included-in-chatgpt-subscriptions-even-if-i-have-a-paid-chatgpt-account)
