package com.example.callapp

// Dialer + Contacts (Kotlin, Jetpack Compose).
// Manifest needs:
//   <uses-permission android:name="android.permission.CALL_PHONE" />
//   <uses-permission android:name="android.permission.READ_CONTACTS" />
//   <uses-permission android:name="android.permission.READ_CALL_LOG" />

import android.Manifest
import android.content.Context
import android.content.Intent
import android.app.role.RoleManager
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.text.DateFormat
import java.util.Date

data class Contact(val name: String, val number: String)
data class CallEntry(val name: String, val number: String, val type: Int, val date: Long)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val dark = isSystemInDarkTheme() // follows the phone's dark mode setting
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) { App() }
            }
        }
    }
}

fun hasPermission(context: Context, permission: String) =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

fun startCall(context: Context, number: String) {
    context.startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(number))))
}

fun loadContacts(context: Context): List<Contact> {
    val list = mutableListOf<Contact>()
    context.contentResolver.query(
        Phone.CONTENT_URI,
        arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER),
        null, null, "${Phone.DISPLAY_NAME} ASC"
    )?.use { c ->
        while (c.moveToNext()) list.add(Contact(c.getString(0) ?: "", c.getString(1) ?: ""))
    }
    return list.distinctBy { it.name to it.number }
}

fun loadHistory(context: Context): List<CallEntry> {
    val list = mutableListOf<CallEntry>()
    context.contentResolver.query(
        CallLog.Calls.CONTENT_URI,
        arrayOf(CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE),
        null, null, "${CallLog.Calls.DATE} DESC"
    )?.use { c ->
        while (c.moveToNext() && list.size < 200)
            list.add(CallEntry(c.getString(0) ?: "", c.getString(1) ?: "", c.getInt(2), c.getLong(3)))
    }
    return list
}

@Composable
fun App() {
    val context = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var pending by remember { mutableStateOf<String?>(null) }

    val callPermission = rememberLauncherForActivityResult(RequestPermission()) { ok ->
        if (ok) pending?.let { startCall(context, it) }
        pending = null
    }

    fun call(number: String) {
        if (number.isEmpty()) return
        if (hasPermission(context, Manifest.permission.CALL_PHONE)) startCall(context, number)
        else { pending = number; callPermission.launch(Manifest.permission.CALL_PHONE) }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Keypad") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Contacts") })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("History") })
            Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text("Block") })
        }
        when (tab) {
            0 -> Keypad { call(it) }
            1 -> ContactsScreen { call(it) }
            2 -> HistoryScreen { call(it) }
            else -> BlockScreen()
        }
    }
}

@Composable
fun Keypad(onCall: (String) -> Unit) {
    var number by remember { mutableStateOf("") }
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Bottom
    ) {
        Text(number.ifEmpty { " " }, fontSize = 36.sp, modifier = Modifier.padding(bottom = 24.dp))
        listOf("123", "456", "789", "*0#").forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                row.forEach { key ->
                    FilledTonalButton(
                        onClick = { number += key },
                        modifier = Modifier.size(80.dp).padding(vertical = 4.dp)
                    ) { Text(key.toString(), fontSize = 24.sp) }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(
                onClick = { onCall(number) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
            ) { Text("Call") }
            OutlinedButton(onClick = { number = number.dropLast(1) }) { Text("Delete") }
        }
    }
}

@Composable
fun ContactsScreen(onCall: (String) -> Unit) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(hasPermission(context, Manifest.permission.READ_CONTACTS)) }
    val launcher = rememberLauncherForActivityResult(RequestPermission()) { granted = it }
    var query by remember { mutableStateOf("") }
    val contacts = remember(granted) { if (granted) loadContacts(context) else emptyList() }

    if (!granted) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("Allow access to see your contacts.")
            Spacer(Modifier.height(12.dp))
            Button(onClick = { launcher.launch(Manifest.permission.READ_CONTACTS) }) { Text("Allow") }
        }
        return
    }

    val shown = contacts.filter {
        it.name.contains(query, ignoreCase = true) || it.number.contains(query)
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search contacts") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
        )
        LazyColumn {
            items(shown) { c ->
                Column(Modifier.fillMaxWidth().clickable { onCall(c.number) }.padding(vertical = 10.dp)) {
                    Text(c.name, fontSize = 18.sp)
                    Text(c.number, fontSize = 14.sp, color = Color.Gray)
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
fun HistoryScreen(onCall: (String) -> Unit) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(hasPermission(context, Manifest.permission.READ_CALL_LOG)) }
    val launcher = rememberLauncherForActivityResult(RequestPermission()) { granted = it }
    val history = remember(granted) { if (granted) loadHistory(context) else emptyList() }

    if (!granted) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("Allow access to see your call history.")
            Spacer(Modifier.height(12.dp))
            Button(onClick = { launcher.launch(Manifest.permission.READ_CALL_LOG) }) { Text("Allow") }
        }
        return
    }

    val format = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        items(history) { e ->
            val label = when (e.type) {
                CallLog.Calls.INCOMING_TYPE -> "Incoming"
                CallLog.Calls.OUTGOING_TYPE -> "Outgoing"
                CallLog.Calls.MISSED_TYPE -> "Missed"
                else -> "Other"
            }
            Column(Modifier.fillMaxWidth().clickable { onCall(e.number) }.padding(vertical = 10.dp)) {
                Text(e.name.ifEmpty { e.number }, fontSize = 18.sp)
                Text(
                    "$label · ${format.format(Date(e.date))}",
                    fontSize = 14.sp,
                    color = if (e.type == CallLog.Calls.MISSED_TYPE) Color(0xFFE53935) else Color.Gray
                )
            }
            HorizontalDivider()
        }
    }
}

@Composable
fun BlockScreen() {
    val context = LocalContext.current
    val store = remember { BlockStore(context) }
    var blocked by remember { mutableStateOf(store.numbers().sorted()) }
    var hidden by remember { mutableStateOf(store.blockHidden) }
    var input by remember { mutableStateOf("") }

    fun screeningActive(): Boolean =
        Build.VERSION.SDK_INT >= 29 &&
            context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_CALL_SCREENING)

    var active by remember { mutableStateOf(screeningActive()) }
    val roleLauncher = rememberLauncherForActivityResult(StartActivityForResult()) { active = screeningActive() }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        if (Build.VERSION.SDK_INT < 29) {
            Text("Call blocking needs Android 10 or newer.")
            return
        }
        if (!active) {
            Text("Make this app your call screening app to block calls.")
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                val rm = context.getSystemService(RoleManager::class.java)
                roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
            }) { Text("Turn on blocking") }
        } else {
            Text("Blocking is on", color = Color(0xFF2E7D32))
        }

        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Block hidden / private numbers", Modifier.weight(1f))
            Switch(checked = hidden, onCheckedChange = { hidden = it; store.blockHidden = it })
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("Number to block") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = {
                store.add(input); input = ""; blocked = store.numbers().sorted()
            }) { Text("Add") }
        }

        LazyColumn(Modifier.fillMaxSize()) {
            items(blocked) { n ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(n, Modifier.weight(1f), fontSize = 18.sp)
                    TextButton(onClick = { store.remove(n); blocked = store.numbers().sorted() }) { Text("Remove") }
                }
                HorizontalDivider()
            }
        }
    }
}
