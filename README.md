# Lab 8 – Uprawnienia, Lokalizacja, Powiadomienia i Praca w tle

Aplikacja pogodowa w Kotlinie i Jetpack Compose demonstrująca poprawną obsługę uprawnień w czasie działania, pobieranie lokalizacji urządzenia, wysyłanie powiadomień oraz cykliczne wykonywanie zadań w tle z użyciem `WorkManager`.

## Zrealizowane zadania

### 1. Uprawnienia w czasie działania
* Zadeklarowano uprawnienia w `AndroidManifest.xml` (`INTERNET`, `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION`, `POST_NOTIFICATIONS`).
* Prośba o uprawnienia pojawia się dopiero po kliknięciu przycisku **„Pogoda w moim miejscu”**, a nie przy starcie aplikacji.
* Stan uprawnień sprawdzany jest przed każdym użyciem funkcji.
* Obsłużono wszystkie stany uprawnienia: przyznane, pierwsza odmowa (wyświetlenie dialogu wyjaśniającego `rationale`), odmowa trwała (przekierowanie do ustawień systemowych bez migającego okna dialogowego).
* Po odmowie aplikacja nadal działa poprawnie z miastem wpisywanym ręcznie.

### 2. Położenie urządzenia
* Jednym wywołaniem (`RequestMultiplePermissions`) aplikacja prosi o dostęp do lokalizacji dokładnej i przybliżonej.
* Współrzędne pobierane są przez `LocationManagerCompat.getCurrentLocation` (wspiera również samo położenie przybliżone).
* Przekazanie współrzędnych do darmowego API **Open-Meteo** i wyświetlenie aktualnej temperatury na ekranie.
* Obsłużono przypadek pustego odczytu (`null`) oraz wyłączonych usług lokalizacji (GPS).

### 3. Powiadomienia
* Utworzono kanał powiadomień `Alerty pogodowe` (`weather_alerts_channel`).
* O uprawnienie `POST_NOTIFICATIONS` (Android 13+ / API 33) aplikacja prosi dopiero w momencie wysyłania próbnego powiadomienia lub włączenia alertów.
* Przed wysłaniem sprawdzane jest `NotificationManagerCompat.areNotificationsEnabled()`.
* Dodano `PendingIntent`, dzięki któremu dotknięcie powiadomienia otwiera aplikację.

### 4. Praca po zamknięciu aplikacji (`WorkManager`)
* Zaimplementowano `WeatherWorker` dziedziczący po `CoroutineWorker`.
* Dodano możliwość ręcznego uruchomienia zadania jako jednorazowego (`OneTimeWorkRequest`).
* Przełącznik **„Alerty w tle (co 15 min)”** planuje unikalne zadanie cykliczne (`PeriodicWorkRequest`) lub je odwołuje.
* Worker porównuje aktualną temperaturę z poprzednią (zapisaną w `SharedPreferences`) i wysyła powiadomienie tylko przy zmianie o min. 2°C.
* W przypadku błędu sieciowego zwracane jest `Result.retry()`.

## Zrzuty ekranu

| Ekran główny (start) | Okno systemowe lokalizacji |
| :---: | :---: |
| ![Ekran główny](screenshots/start.png) | ![Wybór lokalizacji](screenshots/okno.png) |

| Dialog po odmowie (rationale) | Pobrana pogoda |
| :---: | :---: |
| ![Dialog wyjaśnienia](screenshots/odmowa.png) | ![Pogoda](screenshots/pogoda.png) |

### Powiadomienie o zmianie pogody
![Powiadomienie](screenshots/powiadomienie.png)

## Technologie
* Kotlin
* Jetpack Compose (Material 3)
* `LocationManagerCompat`
* `NotificationChannel` / `NotificationCompat`
* `WorkManager` (`CoroutineWorker`)
* Open-Meteo API
