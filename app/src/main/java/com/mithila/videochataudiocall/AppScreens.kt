package com.mithila.videochataudiocall

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OldLoginScreen(onLoginSuccess: () -> Unit) {
    var loginInput by remember { mutableStateOf("") }
    var otpOrPass by remember { mutableStateOf("") }
    var isOtpSent by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("मिथिला वीडियो चाट ऑडियो कॉल", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.height(8.dp))
        Text("OTP या Email ID से तेज़ लॉगिन", fontSize = 15.sp)
        Spacer(modifier = Modifier.height(28.dp))

        if (!isOtpSent) {
            OutlinedTextField(
                value = loginInput,
                onValueChange = { loginInput = it },
                label = { Text("मोबाइल नंबर या Email ID") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = { if (loginInput.isNotBlank()) isOtpSent = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("आगे बढ़ें / Send OTP")
            }
        } else {
            OutlinedTextField(
                value = otpOrPass,
                onValueChange = { otpOrPass = it },
                label = { Text("OTP या पासवर्ड दर्ज करें") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = { onLoginSuccess() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("लॉगिन करें / Verify")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen() {
    val context = LocalContext.current
    val myMithilaId = remember { "MTH-${Random.nextInt(100000, 999999)}" }
    var targetId by remember { mutableStateOf("") }
    var chatMessage by remember { mutableStateOf("") }
    val messages = remember { mutableStateListOf<String>() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("मिथिला कनेक्ट", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) },
                actions = {
                    TextButton(onClick = {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            putExtra(Intent.EXTRA_TEXT, "मिथिला वीडियो चाट ऑडियो कॉल ऐप डाउनलोड करें! मेरी ID: $myMithilaId")
                            type = "text/plain"
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "App Share करें"))
                    }) {
                        Text("App Share", color = MaterialTheme.colorScheme.primary)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("आपकी Mithila Chat ID", fontSize = 14.sp)
                    Text(myMithilaId, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(onClick = {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            putExtra(Intent.EXTRA_TEXT, "मेरी Mithila Chat ID: $myMithilaId — आइए लाइव बात करें!")
                            type = "text/plain"
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "ID Share करें"))
                    }) {
                        Text("ID Share करें")
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = targetId,
                onValueChange = { targetId = it },
                label = { Text("दोस्त की Mithila ID डालें") },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Button(onClick = { messages.add("Video Call शुरू की गई -> $targetId") }) {
                    Text("Video Call")
                }
                Button(onClick = { messages.add("Audio Call शुरू की गई -> $targetId") }) {
                    Text("Audio Call")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                messages.forEach { msg ->
                    Text(msg, modifier = Modifier.padding(vertical = 4.dp), fontSize = 14.sp)
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = chatMessage,
                    onValueChange = { chatMessage = it },
                    label = { Text("मैसेज लिखें...") },
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(onClick = {
                    if (chatMessage.isNotBlank()) {
                        messages.add("आप: $chatMessage")
                        chatMessage = ""
                    }
                }) {
                    Text("भेजें")
                }
            }
        }
    }
}
