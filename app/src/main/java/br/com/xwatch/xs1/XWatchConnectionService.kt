package br.com.xwatch.xs1

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect

/** Main-thread owner. A started service holds the same session as the visible client. */
object BleSessionOwner {
    private val handler = Handler(Looper.getMainLooper())
    private var instance: BleSession? = null
    private var clients = 0
    private var service = false
    private var visible = 0
    private val release = Runnable {
        if (clients == 0 && !service) {
            instance?.close()
            instance = null
        }
    }
    private fun obtain(context: Context): BleSession =
        instance ?: BleSession(context.applicationContext).also { instance = it }
    fun attach(context: Context): BleSession {
        handler.removeCallbacks(release)
        clients++
        return obtain(context)
    }
    fun visible(value:Boolean){visible=(visible+if(value)1 else -1).coerceAtLeast(0);instance?.setActive(service || visible>0)}
    fun detach() {
        clients = (clients-1).coerceAtLeast(0)
        if (clients == 0 && !service) {
            instance?.setActive(false)
            handler.postDelayed(release,1500)
        }
    }
    fun serviceStarted(context: Context): BleSession {
        handler.removeCallbacks(release)
        service = true
        return obtain(context).also { it.setBackground(true) }
    }
    fun serviceStopped() {
        service = false
        instance?.setBackground(false)
        instance?.setActive(visible > 0)
        if (clients == 0) handler.post(release)
    }
    fun isRunning() = service
    fun deliverNotification(app:String,title:String,text:String){
        handler.post{
            val active=instance ?: return@post
            if(service || visible>0)active.notification(active.state.value.epoch,IdoNotifications.nativeType(app),title,text,false)
        }
    }
}

class XWatchConnectionService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: BleSession? = null
    private var observer: Job? = null
    private var permissionWatcher: Job? = null
    private var previous: String? = null
    override fun onBind(intent: Intent?) : IBinder? = null
    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Conexão com relógio", NotificationManager.IMPORTANCE_LOW))
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!allowed()) { stopSelf(); return START_NOT_STICKY }
        try {
            val active = session ?: BleSessionOwner.serviceStarted(this).also { session = it }
            val note = notification(active.state.value)
            if (Build.VERSION.SDK_INT >= 34) startForeground(ID,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            else startForeground(ID,note)
            when(intent?.action) {
                RECONNECT -> active.reconnect()
                DISCONNECT -> active.disconnectCurrent()
            }
            if (permissionWatcher == null) permissionWatcher = scope.launch {
                while (isActive) {
                    delay(15_000)
                    if (!allowed()) { stopSelf(); break }
                }
            }
            if (observer == null) observer = scope.launch {
                active.state.collect { state ->
                    if (!allowed()) { stopSelf(); return@collect }
                    val key = "${state.connection}|${state.name}|${state.battery}|${state.updatedAt}|${state.reconnect}|${state.syncing}"
                    if (key != previous) {
                        previous = key
                        try { getSystemService(NotificationManager::class.java).notify(ID,notification(state)) }
                        catch (_: SecurityException) { stopSelf() }
                    }
                }
            }
        } catch (_: SecurityException) { stopSelf() }
        catch (_: IllegalStateException) { stopSelf() }
        return START_NOT_STICKY
    }
    private fun allowed(): Boolean =
        (Build.VERSION.SDK_INT < 31 || (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED && checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED)) &&
            (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    private fun notification(state: BleSession.Snapshot): Notification {
        val open = PendingIntent.getActivity(this,0,Intent(this,BleDiagnosticActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val connected = state.connection != BleConnectionState.State.DISCONNECTED
        val action = if (connected) DISCONNECT else RECONNECT
        val command = PendingIntent.getService(this,1,Intent(this,XWatchConnectionService::class.java).setAction(action),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val label=when {
            state.syncing -> "Sincronizando"
            state.connected -> "Conectado"
            connected -> "Conectando"
            else -> "Desconectado"
        }
        val updated = if (state.updatedAt > 0) java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(state.updatedAt)) else "—"
        return Notification.Builder(this,CHANNEL)
            .setSmallIcon(R.drawable.ic_xwatch_notification)
            .setContentTitle("${getString(R.string.app_name)} · ${state.name}")
            .setContentText("${label} • bateria ${state.battery?.let { "$it%" } ?: "—"} • $updated")
            .setContentIntent(open).setOnlyAlertOnce(true).setOngoing(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(Notification.Action.Builder(null,if(connected) "Desconectar" else "Reconectar",command).build())
            .build()
    }
    override fun onDestroy() {
        scope.cancel()
        if (session != null) BleSessionOwner.serviceStopped()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
    companion object {
        private const val CHANNEL = "xwatch_connection"
        private const val ID = 101
        private const val RECONNECT = "br.com.xwatch.xs1.RECONNECT"
        private const val DISCONNECT = "br.com.xwatch.xs1.DISCONNECT"
    }
}

