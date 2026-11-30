package com.example.homework1

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.homework1.ui.theme.Homework1Theme

class MainActivity : ComponentActivity() {

    private var permissionGranted by mutableStateOf(false)

    private val preferences by lazy {
        getSharedPreferences("notifications_preferences", MODE_PRIVATE)
    }

    private val notificationManager by lazy {
        getSystemService(NotificationManager::class.java)
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        permissionGranted = hasNotificationPermission()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        createNotificationChannels()
        permissionGranted = hasNotificationPermission()

        // إذا فُتحت Activity جديدة من الإشعار: اعرض العنوان.
        if (savedInstanceState == null) {
            handleNotificationClick(intent, alreadyOpen = false)
        }

        setContent {
            Homework1Theme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    if (permissionGranted) {
                        NotificationScreen(
                            onSend = { title, text, ongoing, importance ->
                                sendNotification(
                                    title = title,
                                    text = text,
                                    ongoing = ongoing,
                                    importance = importance
                                )
                            }
                        )
                    } else {
                        PermissionScreen(
                            onOpenSettings = {
                                openAppSettings()
                            }
                        )
                    }
                }
            }
        }

        // نطلب الإذن تلقائيًا مرة واحدة.
        // بعد الرفض نعرض زر الإعدادات.
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !permissionGranted &&
            !preferences.getBoolean("permission_requested", false)
        ) {
            preferences.edit()
                .putBoolean("permission_requested", true)
                .apply()

            permissionLauncher.launch(
                Manifest.permission.POST_NOTIFICATIONS
            )
        }
    }

    override fun onResume() {
        super.onResume()

        // تحديث الواجهة بعد العودة من إعدادات التطبيق.
        permissionGranted = hasNotificationPermission()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)

        // إذا كانت Activity موجودة: اعرض نص الإشعار.
        handleNotificationClick(intent, alreadyOpen = true)
    }

    private fun hasNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return true
        }

        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun openAppSettings() {
        val settingsIntent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:$packageName")
        )

        startActivity(settingsIntent)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val minChannel = NotificationChannel(
                CHANNEL_MIN,
                getString(R.string.channel_min),
                NotificationManager.IMPORTANCE_MIN
            )

            val defaultChannel = NotificationChannel(
                CHANNEL_DEFAULT,
                getString(R.string.channel_default),
                NotificationManager.IMPORTANCE_DEFAULT
            )

            val highChannel = NotificationChannel(
                CHANNEL_HIGH,
                getString(R.string.channel_high),
                NotificationManager.IMPORTANCE_HIGH
            )

            notificationManager.createNotificationChannels(
                listOf(minChannel, defaultChannel, highChannel)
            )
        }
    }

    private fun sendNotification(
        title: String,
        text: String,
        ongoing: Boolean,
        importance: String
    ) {
        if (!hasNotificationPermission()) {
            permissionGranted = false
            return
        }

        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            Toast.makeText(
                this,
                R.string.notification_disabled,
                Toast.LENGTH_LONG
            ).show()

            openAppSettings()
            return
        }

        val channelId = when (importance) {
            "min" -> CHANNEL_MIN
            "high" -> CHANNEL_HIGH
            else -> CHANNEL_DEFAULT
        }

        // على Android 8 فأحدث يمكن للمستخدم تعطيل قناة واحدة.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = notificationManager.getNotificationChannel(channelId)

            if (channel?.importance == NotificationManager.IMPORTANCE_NONE) {
                Toast.makeText(
                    this,
                    R.string.notification_disabled,
                    Toast.LENGTH_LONG
                ).show()

                openAppSettings()
                return
            }
        }

        val priority = when (importance) {
            "min" -> NotificationCompat.PRIORITY_MIN
            "high" -> NotificationCompat.PRIORITY_HIGH
            else -> NotificationCompat.PRIORITY_DEFAULT
        }

        val notificationId = preferences.getInt("next_id", 1)

        preferences.edit()
            .putInt("next_id", notificationId + 1)
            .apply()

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP

            putExtra(EXTRA_FROM_NOTIFICATION, true)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_TEXT, text)
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(text)
            )
            .setPriority(priority)
            .setContentIntent(pendingIntent)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)

        // قبل Android 8 نحدد الصوت والاهتزاز مباشرة.
        if (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.O &&
            importance != "min"
        ) {
            builder.setDefaults(NotificationCompat.DEFAULT_ALL)
        }

        try {
            notificationManager.notify(
                notificationId,
                builder.build()
            )

            Toast.makeText(
                this,
                getString(
                    R.string.notification_sent,
                    notificationId
                ),
                Toast.LENGTH_SHORT
            ).show()
        } catch (_: SecurityException) {
            permissionGranted = hasNotificationPermission()

            Toast.makeText(
                this,
                R.string.notification_disabled,
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun handleNotificationClick(
        sourceIntent: Intent,
        alreadyOpen: Boolean
    ) {
        val fromNotification = sourceIntent.getBooleanExtra(
            EXTRA_FROM_NOTIFICATION,
            false
        )

        if (!fromNotification) return

        val message = if (alreadyOpen) {
            sourceIntent.getStringExtra(EXTRA_TEXT)
        } else {
            sourceIntent.getStringExtra(EXTRA_TITLE)
        }.orEmpty()

        Toast.makeText(
            this,
            message,
            Toast.LENGTH_LONG
        ).show()

        // منع تكرار الرسالة عند إعادة إنشاء الشاشة.
        sourceIntent.removeExtra(EXTRA_FROM_NOTIFICATION)
    }

    companion object {
        private const val CHANNEL_MIN = "homework3_min"
        private const val CHANNEL_DEFAULT = "homework3_default"
        private const val CHANNEL_HIGH = "homework3_high"

        private const val EXTRA_FROM_NOTIFICATION = "from_notification"
        private const val EXTRA_TITLE = "notification_title"
        private const val EXTRA_TEXT = "notification_text"
    }
}

@Composable
fun PermissionScreen(
    onOpenSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(
            20.dp,
            Alignment.CenterVertically
        ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(
                R.string.notification_permission_warning
            ),
            style = MaterialTheme.typography.titleMedium
        )

        Button(
            onClick = onOpenSettings,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                stringResource(R.string.notification_open_settings)
            )
        }
    }
}

@Composable
fun NotificationScreen(
    onSend: (String, String, Boolean, String) -> Unit
) {
    var title by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    var ongoing by rememberSaveable { mutableStateOf(false) }
    var importance by rememberSaveable { mutableStateOf("default") }

    var menuExpanded by remember { mutableStateOf(false) }
    var showError by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = stringResource(R.string.notifications_title),
            style = MaterialTheme.typography.headlineSmall
        )

        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = {
                Text(
                    stringResource(R.string.notification_title_label)
                )
            },
            singleLine = true,
            isError = showError && title.isBlank(),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = {
                Text(
                    stringResource(R.string.notification_text_label)
                )
            },
            minLines = 3,
            maxLines = 6,
            isError = showError && text.isBlank(),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = ongoing,
                onCheckedChange = { ongoing = it }
            )

            Text(
                text = stringResource(
                    R.string.notification_ongoing
                ),
                modifier = Modifier.weight(1f)
            )
        }

        Box {
            OutlinedButton(
                onClick = { menuExpanded = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(
                        R.string.notification_importance,
                        importance
                    )
                )
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = {
                    menuExpanded = false
                }
            ) {
                listOf("min", "default", "high").forEach { level ->
                    DropdownMenuItem(
                        text = { Text(level) },
                        onClick = {
                            importance = level
                            menuExpanded = false
                        }
                    )
                }
            }
        }

        if (showError && (title.isBlank() || text.isBlank())) {
            Text(
                text = stringResource(
                    R.string.notification_empty_fields
                ),
                color = MaterialTheme.colorScheme.error
            )
        }

        Button(
            onClick = {
                showError = true

                if (title.isNotBlank() && text.isNotBlank()) {
                    onSend(title, text, ongoing, importance)
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                stringResource(R.string.notification_send)
            )
        }
    }
}