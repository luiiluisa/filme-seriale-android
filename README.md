# filme-seriale-android
Varianta Android de test `ro.pdm.filmeseriale.android2check`, cu server local Node.js pe portul 3304.

## Pornire pe Windows

1. Instalează Node.js, JDK 17 și Android SDK 36. Deschide proiectul în Android Studio și configurează SDK-ul.
2. În PowerShell, din rădăcina proiectului, pornește serverul.

```powershell
cd server
npm install
$env:JWT_SECRET = node -p "require('crypto').randomBytes(32).toString('hex')"
npm start
```

3. Pornește un emulator Android cu API 24 sau mai nou. Într-un alt terminal, din rădăcina proiectului, rulează `.\gradlew.bat :app:installDebug`. Deschide aplicația și creează un cont de test. Datele sunt locale, în server/db. Schimbarea secretului invalidează tokenurile existente.

## Verificări pe emulator

Folosește un emulator de test. Scripturile pot dezinstala aplicația de test și îi pot șterge datele. Oprește serverul înainte de a le rula, deoarece pornesc propria instanță. Compilează APK-ul debug și configurează ADB în PATH sau prin variabila ADB. Setează ANDROID_SERIAL dacă emulatorul diferă de emulator-5556.

- node check.cjs testează aplicația.
- node check-android3.cjs testează migrarea și necesită separat APK-ul versiunii anterioare, android2-migration-fixture.apk, în rădăcina proiectului. Acest fișier binar nu este inclus.
