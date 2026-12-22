package com.example.lab8

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NotificationHelper.createNotificationChannel(this)

        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    WeatherAppScreen()
                }
            }
        }
    }
}

@Composable
fun WeatherAppScreen() {
    val context = LocalContext.current
    val activity = context as Activity
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }

    var cityInput by remember { mutableStateOf("Tarnów") }
    var weatherText by remember { mutableStateOf("Brak danych") }
    var statusMessage by remember { mutableStateOf("") }

    var showRationaleDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var notificationsEnabled by remember {
        mutableStateOf(prefs.getBoolean("notifications_enabled", false))
    }

    val locationPermissions = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION
    )

    fun loadWeatherByCoords(lat: Double, lon: Double) {
        statusMessage = "Pobieram pogodę dla: ${"%.4f".format(lat)}, ${"%.4f".format(lon)}..."
        scope.launch {
            val temp = fetchTemperatureFromOpenMeteo(lat, lon)
            if (temp != null) {
                weatherText = "Temperatura w Twojej lokalizacji: $temp °C"
                statusMessage = "Pobrano pomyślnie."
                prefs.edit().putFloat("last_lat", lat.toFloat()).putFloat("last_lon", lon.toFloat()).apply()
            } else {
                statusMessage = "Błąd połączenia z serwerem pogody."
            }
        }
    }

    fun triggerLocationFetch() {
        fetchCurrentLocation(context) { result ->
            when (result) {
                is LocationResult.Success -> loadWeatherByCoords(result.lat, result.lon)
                LocationResult.ServicesDisabled -> {
                    statusMessage = "Usługi lokalizacji (GPS) są wyłączone. Włącz je w ustawieniach."
                }
                LocationResult.Unavailable -> {
                    statusMessage = "Nie udało się ustalić położenia (odczyt pusty). Wpisz miasto ręcznie."
                }
            }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val fine = results[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarse = results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (fine || coarse) {
            triggerLocationFetch()
        } else {
            val showRationale = ActivityCompat.shouldShowRequestPermissionRationale(
                activity, Manifest.permission.ACCESS_FINE_LOCATION
            ) || ActivityCompat.shouldShowRequestPermissionRationale(
                activity, Manifest.permission.ACCESS_COARSE_LOCATION
            )
            statusMessage = if (!showRationale) {
                "Odmówiono trwale. Możesz włączyć w ustawieniach lub wpisać miasto ręcznie."
            } else {
                "Odmówiono dostępu do lokalizacji. Możesz wpisać miasto ręcznie."
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            statusMessage = "Powiadomienia włączone."
            WeatherWorker.schedulePeriodic(context)
        } else {
            statusMessage = "Odmówiono powiadomień. Reszta aplikacji działa bez zmian."
            notificationsEnabled = false
            prefs.edit().putBoolean("notifications_enabled", false).apply()
        }
    }

    fun onLocationButtonClick() {
        when (getLocationPermissionState(activity)) {
            PermissionState.GRANTED -> triggerLocationFetch()
            PermissionState.SHOULD_SHOW_RATIONALE -> showRationaleDialog = true
            PermissionState.NOT_ASKED_OR_PERMANENTLY_DENIED -> {
                val askedBefore = prefs.getBoolean("asked_location_once", false)
                if (askedBefore) {
                    showSettingsDialog = true
                } else {
                    prefs.edit().putBoolean("asked_location_once", true).apply()
                    locationPermissionLauncher.launch(locationPermissions)
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Aktualna pogoda", style = MaterialTheme.typography.headlineMedium)

        OutlinedTextField(
            value = cityInput,
            onValueChange = { cityInput = it },
            label = { Text("Miasto") },
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = {
                statusMessage = "Sprawdzam pogodę dla: $cityInput..."
                weatherText = "Ręcznie wybrane miasto: $cityInput"
                statusMessage = "Aplikacja działa poprawnie z ręcznym miastem."
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Sprawdź pogodę")
        }

        OutlinedButton(
            onClick = { onLocationButtonClick() },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Pogoda w moim miejscu")
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        Text(weatherText, style = MaterialTheme.typography.titleMedium)
        if (statusMessage.isNotEmpty()) {
            Text(statusMessage, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        Button(
            onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    val sent = NotificationHelper.showWeatherNotification(
                        context,
                        "Próbne powiadomienie",
                        "Kanał alertów pogodowych działa!"
                    )
                    statusMessage = if (sent) "Wysłano próbne powiadomienie." else "Powiadomienia są wyłączone w ustawieniach."
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Wyślij próbne powiadomienie")
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Alerty w tle (co 15 min)")
            Spacer(modifier = Modifier.weight(1f))
            Switch(
                checked = notificationsEnabled,
                onCheckedChange = { enabled ->
                    notificationsEnabled = enabled
                    prefs.edit().putBoolean("notifications_enabled", enabled).apply()
                    if (enabled) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            WeatherWorker.schedulePeriodic(context)
                            statusMessage = "Zaplanowano sprawdzanie w tle co 15 min."
                        }
                    } else {
                        WeatherWorker.cancelPeriodic(context)
                        statusMessage = "Odwołano sprawdzanie w tle."
                    }
                }
            )
        }

        OutlinedButton(
            onClick = {
                WeatherWorker.runOneTime(context)
                statusMessage = "Uruchomiono jednorazowe zadanie (sprawdź Logcat: WeatherWorker)."
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Testuj zadanie w tle teraz")
        }
    }

    if (showRationaleDialog) {
        AlertDialog(
            onDismissRequest = { showRationaleDialog = false },
            title = { Text("Dostęp do lokalizacji") },
            text = { Text("Aplikacja potrzebuje lokalizacji wyłącznie do sprawdzenia pogody w Twojej okolicy. Możesz też wpisać miasto ręcznie.") },
            confirmButton = {
                TextButton(onClick = {
                    showRationaleDialog = false
                    locationPermissionLauncher.launch(locationPermissions)
                }) { Text("OK, zapytaj ponownie") }
            },
            dismissButton = {
                TextButton(onClick = { showRationaleDialog = false }) { Text("Anuluj") }
            }
        )
    }

    if (showSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showSettingsDialog = false },
            title = { Text("Uprawnienie zablokowane") },
            text = { Text("Wyłączyłeś na stałe dostęp do lokalizacji. Aby użyć tej funkcji, włącz uprawnienie w ustawieniach systemowych.") },
            confirmButton = {
                TextButton(onClick = {
                    showSettingsDialog = false
                    openAppSettings(context)
                }) { Text("Otwórz ustawienia") }
            },
            dismissButton = {
                TextButton(onClick = { showSettingsDialog = false }) { Text("Anuluj") }
            }
        )
    }
}

enum class PermissionState {
    GRANTED,
    SHOULD_SHOW_RATIONALE,
    NOT_ASKED_OR_PERMANENTLY_DENIED
}

fun hasLocationPermission(context: Context): Boolean {
    val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    return fine || coarse
}

fun getLocationPermissionState(activity: Activity): PermissionState {
    if (hasLocationPermission(activity)) return PermissionState.GRANTED
    val showRationale = ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.ACCESS_FINE_LOCATION) ||
            ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.ACCESS_COARSE_LOCATION)
    return if (showRationale) PermissionState.SHOULD_SHOW_RATIONALE else PermissionState.NOT_ASKED_OR_PERMANENTLY_DENIED
}

fun openAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    context.startActivity(intent)
}

sealed class LocationResult {
    data class Success(val lat: Double, val lon: Double) : LocationResult()
    data object ServicesDisabled : LocationResult()
    data object Unavailable : LocationResult()
}

@SuppressLint("MissingPermission")
fun fetchCurrentLocation(context: Context, onResult: (LocationResult) -> Unit) {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    if (!LocationManagerCompat.isLocationEnabled(lm)) {
        onResult(LocationResult.ServicesDisabled)
        return
    }
    val provider = when {
        lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
        lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
        else -> {
            onResult(LocationResult.ServicesDisabled)
            return
        }
    }
    LocationManagerCompat.getCurrentLocation(
        lm, provider, CancellationSignal(), ContextCompat.getMainExecutor(context)
    ) { loc: Location? ->
        if (loc != null) {
            Log.d("LocationHelper", "Współrzędne: lat=${loc.latitude}, lon=${loc.longitude}")
            onResult(LocationResult.Success(loc.latitude, loc.longitude))
        } else {
            Log.w("LocationHelper", "Pusty odczyt lokalizacji (null)")
            onResult(LocationResult.Unavailable)
        }
    }
}

suspend fun fetchTemperatureFromOpenMeteo(lat: Double, lon: Double): Double? = withContext(Dispatchers.IO) {
    try {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current_weather=true"
        val response = URL(url).readText()
        val json = JSONObject(response)
        json.getJSONObject("current_weather").getDouble("temperature")
    } catch (e: Exception) {
        Log.e("WeatherAPI", "Błąd pobierania pogody", e)
        null
    }
}

object NotificationHelper {
    const val CHANNEL_ID = "weather_alerts_channel"
    private const val CHANNEL_NAME = "Alerty pogodowe"
    private const val NOTIFICATION_ID = 1001

    fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Powiadomienia o zauważalnej zmianie pogody"
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    fun showWeatherNotification(context: Context, title: String, message: String): Boolean {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle(title)
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        manager.notify(NOTIFICATION_ID, notification)
        return true
    }
}

class WeatherWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        Log.d("WeatherWorker", "Uruchomiono zadanie w tle...")
        return try {
            val prefs = applicationContext.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            val lat = prefs.getFloat("last_lat", 50.01f).toDouble()
            val lon = prefs.getFloat("last_lon", 20.99f).toDouble()

            val currentTemp = fetchTemperatureFromOpenMeteo(lat, lon) ?: return Result.retry()
            val prevTemp = prefs.getFloat("last_temp", Float.NaN)

            Log.d("WeatherWorker", "Poprzednia: $prevTemp °C, Aktualna: $currentTemp °C")
            prefs.edit().putFloat("last_temp", currentTemp.toFloat()).apply()

            if (!prevTemp.isNaN() && abs(currentTemp - prevTemp) >= 2.0) {
                NotificationHelper.showWeatherNotification(
                    applicationContext,
                    "Zmiana pogody!",
                    "Temperatura zmieniła się z ${"%.1f".format(prevTemp)}°C na ${"%.1f".format(currentTemp)}°C"
                )
            }
            Result.success()
        } catch (e: Exception) {
            Log.e("WeatherWorker", "Błąd – ponowię później", e)
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_NAME = "periodic_weather_check"

        fun runOneTime(context: Context) {
            val req = OneTimeWorkRequestBuilder<WeatherWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueue(req)
        }

        fun schedulePeriodic(context: Context) {
            val req = PeriodicWorkRequestBuilder<WeatherWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_NAME, ExistingPeriodicWorkPolicy.KEEP, req
            )
        }

        fun cancelPeriodic(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_NAME)
        }
    }
}