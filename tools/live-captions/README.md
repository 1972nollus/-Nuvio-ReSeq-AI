# Live ondertiteling voor ReSeq AI

Deze proefversie voor Android TV maakt ondertiteling van Engelse dialogen. Het geluid blijft gelijk. De app analyseert de audiotrack van ExoPlayer. Er is geen microfoontoegang of betaald vertaalabonnement nodig.

## Proberen op een KPN TV+ Box

1. Installeer de testversie ReSeq AI voor ARM32 naast je gewone ReSeq. De debugversie heeft een eigen app-ID en eigen instellingen. Deze build bevat geen geheime API-sleutels. Voor diensten die een eigen registratie vereisen kan aanmelden ontbreken.
2. Selecteer de interne ExoPlayer en start een Engelstalige video met een duidelijke dialoog. Test eerst met gewone stereo zonder audio-passthrough.
3. Druk op OK en kies het vertaalpictogram naast de ondertitelknop. Ook bij films zonder ondertitels is het vertaalpictogram beschikbaar.
4. Download eenmalig het Engelse spraakmodel van circa 74 MB. Kies na de download Nederlands, English, Français, Deutsch of de Android-voorkeur. Die laatste gebruikt de voorkeurstaal voor ondertiteling, vervolgens de systeemtaal en ten slotte Engels.
5. Wissel tijdens het kijken van taal via dezelfde knop. Kies Uit om te stoppen. De gewone ondertitelknop blijft beschikbaar voor bestaande ondertitels.

## Grenzen van deze versie

- Alleen Engels als gesproken taal. Kies de Engelse audiotrack handmatig. Het model kan andere talen als Engelse woorden herkennen.
- Live ondertiteling staat bij een nieuwe titel standaard uit. De app bewaart de herkende spraak en de vertaling alleen in het werkgeheugen.
- De speler probeert vooraf gebufferde audio te analyseren. Bij sommige streams is alleen het afgespeelde geluid beschikbaar. Dan kan tekst enkele seconden achterlopen. Bij overbelasting kunnen regels wegvallen. Een recente Android System WebView met WebAssembly en SIMD is nodig voor de drie vertalingen.
- Geen ondersteuning voor de externe speler of mpv. De prestaties op de DIW7022 moeten nog worden gemeten. Bij haperingen kun je Engels proberen, waarbij de vertaalmodule niet start.

## Bouwen en testen

Voer deze stappen in de hoofdmap uit met Python 3, Node 20 of hoger, Java 17 en de Android-toolchain van ReSeq. Voer de voorbereiding opnieuw uit na een clean.

```sh
python3 tools/live-captions/prepare.py
node tools/live-captions/smoke.cjs
./gradlew :app:assembleFullDebug -Pandroid.injected.build.abi=armeabi-v7a -PuseLocalFfmpegDecoder=false
./gradlew :app:testFullDebugUnitTest --tests '*CaptionTimelineTest' --tests '*SpeechSegmenterTest'
```

Speel een minuut dialoog af met de originele ondertiteling uit. Controleer of bij pauzeren de tekst blijft staan, bij doorspoelen de oude tekst verdwijnt en bij taalwisseling alleen de gekozen taal verschijnt. Vergelijk met een minuut afspelen zonder live ondertiteling. Noteer vertraging, haperingen, gekozen audiocodec en de Android System WebView-versie.

## Onderdelen en licenties

- De bestaande functies voor spraakherkenning gebruiken sherpa-onnx en Silero VAD. Zie de licentievermeldingen van ReSeq in de app.
- [Bergamot Translator 0.4.9](https://www.npmjs.com/package/@browsermt/bergamot-translator/v/0.4.9) wordt ongewijzigd gebruikt onder [MPL 2.0](https://www.mozilla.org/MPL/2.0/). [Broncode](https://github.com/browsermt/bergamot-translator/tree/main/wasm/module).
- De lokale [Firefox-vertaalmodellen](https://github.com/mozilla/firefox-translations-models/tree/e7957fc407441a5e3e35bbcbf9d60d9b35764618/models/tiny) van Mozilla vallen onder MPL 2.0. De lijst models.json verwijst naar de drie Engelse taalparen uit Firefox Remote Settings versie 1.0. De voorbereiding controleert de inhoud van elk bestand en het pakket van de vertaalmodule.
