package com.my.app1

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.my.app1.ui.theme.AppProjectTheme

class AlarmFullScreenActivity : ComponentActivity() {

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // These flags are important for a full-screen alarm experience
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                        WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                        WindowManager.LayoutParams.FLAG_ALLOW_LOCK_WHILE_SCREEN_ON
            )
        }

        val medicineName = intent.getStringExtra("MEDICINE_NAME") ?: "Medicine"
        val medicineDosage = intent.getStringExtra("MEDICINE_DOSAGE") ?: "N/A"
        val alarmTime = intent.getStringExtra("ALARM_TIME") ?: "N/A"

        // Initialize Vibrator
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vibratorManager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }

        // Initialize MediaPlayer
        try {
            val alarmSoundUri: Uri? = Settings.System.DEFAULT_ALARM_ALERT_URI
            if (alarmSoundUri != null) {
                mediaPlayer = MediaPlayer().apply {
                    setDataSource(applicationContext, alarmSoundUri)
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .build()
                    )
                    isLooping = true
                    prepareAsync() // Prepare asynchronously to not block UI thread
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            // Handle error, e.g., fallback to a raw resource sound
        }

        setContent {
            AppProjectTheme {
                AlarmFullScreenContent(
                    medicineName = medicineName,
                    medicineDosage = medicineDosage,
                    alarmTime = alarmTime,
                    onDismiss = {
                        stopAlarmSoundAndVibration()
                        finishAndRemoveTask()
                    }
                )
            }
        }
    }

    private fun playAlarmSoundAndVibration() {
        // Start sound
        mediaPlayer?.takeIf { !it.isPlaying && it.isLooping }?.start()

        // Start vibration
        val pattern = longArrayOf(0, 500, 200, 500) // delay, vibrate, pause, vibrate
        if (vibrator?.hasVibrator() == true) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0)) // 0 for repeat
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(pattern, 0) // 0 for repeat
            }
        }
    }

    private fun stopAlarmSoundAndVibration() {
        mediaPlayer?.takeIf { it.isPlaying }?.stop()
        mediaPlayer?.reset() 
        mediaPlayer?.release() 
        mediaPlayer = null

        vibrator?.cancel()
    }

    override fun onResume() {
        super.onResume()
        mediaPlayer?.setOnPreparedListener { mp ->
            playAlarmSoundAndVibration()
        }
        if (mediaPlayer?.isLooping == true && !(mediaPlayer?.isPlaying == true) ) { 
             if (mediaPlayer?.isPlaying == false) playAlarmSoundAndVibration()
        } else if (mediaPlayer == null && Settings.System.DEFAULT_ALARM_ALERT_URI != null) {
            try {
                mediaPlayer = MediaPlayer().apply {
                    setDataSource(applicationContext, Settings.System.DEFAULT_ALARM_ALERT_URI!!)
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .build()
                    )
                    isLooping = true
                    prepareAsync()
                    setOnPreparedListener { playAlarmSoundAndVibration() }
                }
            } catch (e: Exception) {e.printStackTrace()}
        }

    }

    override fun onPause() {
        super.onPause()
        if (!isFinishing) {
            stopAlarmSoundAndVibration() 
            if (mediaPlayer == null && Settings.System.DEFAULT_ALARM_ALERT_URI != null) {
                 try {
                    val alarmSoundUri: Uri? = Settings.System.DEFAULT_ALARM_ALERT_URI
                    if (alarmSoundUri != null) {
                        mediaPlayer = MediaPlayer().apply {
                            setDataSource(applicationContext, alarmSoundUri)
                            setAudioAttributes(
                                AudioAttributes.Builder()
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                    .setUsage(AudioAttributes.USAGE_ALARM)
                                    .build()
                            )
                            isLooping = true
                            prepareAsync() 
                        }
                    }
                } catch (e: Exception) { e.printStackTrace() }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        stopAlarmSoundAndVibration() 
    }
}

@Composable
fun AlarmFullScreenContent(
    medicineName: String,
    medicineDosage: String,
    alarmTime: String,
    onDismiss: () -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Time for your medicine!", style = MaterialTheme.typography.headlineLarge)
            Spacer(modifier = Modifier.height(16.dp))
            Text("$medicineName ($alarmTime)", style = MaterialTheme.typography.titleLarge)
            Spacer(modifier = Modifier.height(8.dp))
            Text("Dosage: $medicineDosage", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(32.dp))
            Button(onClick = onDismiss) {
                Text("Stop Alarm") // Changed text here
            }
        }
    }
}
