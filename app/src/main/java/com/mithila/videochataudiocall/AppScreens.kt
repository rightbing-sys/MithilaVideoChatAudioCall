package com.mithila.videochataudiocall

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
import kotlinx.coroutines.delay

@Composable
fun OldLoginScreen(onLoginSuccess: () -> Unit) {
    LoginScreen(onLoginSuccess = onLoginSuccess)
}

@Composable
fun HomeScreen() {
    val context = LocalContext.current
    val auth = remember { FirebaseAuth.getInstance() }
    val db = remember { FirebaseDatabase.getInstance().reference }

    val myUid = auth.currentUser?.uid ?: "guest_user"
    val myMithilaId = remember(myUid) { "MTH-" + myUid.take(6).uppercase() }

    var targetId by remember { mutableStateOf("") }
    var chatMessage by remember { mutableStateOf("") }
    val messages = remember { mutableStateListOf<String>() }

    var callState by remember { mutableStateOf("IDLE") }
    var activeCallType by remember { mutableStateOf("VIDEO") }
    var activeCallId by remember { mutableStateOf("") }
    var remotePeerId by remember { mutableStateOf("") }
    var callSeconds by remember { mutableIntStateOf(0) }
    var isFrontCamera by remember { mutableStateOf(true) }
    var isMicMuted by remember { mutableStateOf(false) }
    var showChatBox by remember { mutableStateOf(false) }

    var hasPermissions by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        hasPermissions = (perms[Manifest.permission.CAMERA] == true) && (perms[Manifest.permission.RECORD_AUDIO] == true)
        if (!hasPermissions) {
            Toast.makeText(context, "Camera aur Mic ki permission zaroori hai", Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(Unit) {
        if (!hasPermissions) {
            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
        }
        db.child("users").child(myMithilaId).setValue(
            mapOf("uid" to myUid, "online" to true, "lastSeen" to ServerValue.TIMESTAMP)
        )
    }

    DisposableEffect(callState) {
        var ringtone: Ringtone? = null
        var toneGen: ToneGenerator? = null
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }

        if (callState == "INCOMING") {
            try {
                ringtone = RingtoneManager.getRingtone(context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
                ringtone?.play()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 500), 0))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(longArrayOf(0, 700, 500), 0)
                }
            } catch (_: Exception) {}
        } else if (callState == "OUTGOING") {
            try {
                toneGen = ToneGenerator(AudioManager.STREAM_VOICE_CALL, 85)
                toneGen.startTone(ToneGenerator.TONE_SUP_RINGTONE)
            } catch (_: Exception) {}
        } else if (callState == "CONNECTED") {
            try {
                RingtoneManager.getRingtone(context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))?.play()
                toneGen = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100)
                toneGen.startTone(ToneGenerator.TONE_PROP_ACK, 300)
            } catch (_: Exception) {}
        }

        onDispose {
            try { ringtone?.stop() } catch (_: Exception) {}
            try { toneGen?.stopTone(); toneGen?.release() } catch (_: Exception) {}
            try { vibrator.cancel() } catch (_: Exception) {}
        }
    }

    LaunchedEffect(callState) {
        if (callState == "CONNECTED") {
            callSeconds = 0
            while (callState == "CONNECTED") {
                delay(1000)
                callSeconds++
            }
        }
    }

    DisposableEffect(myMithilaId) {
        val incomingRef = db.child("calls").child(myMithilaId)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val status = snapshot.child("status").getValue(String::class.java) ?: return
                val caller = snapshot.child("callerId").getValue(String::class.java) ?: ""
                val type = snapshot.child("type").getValue(String::class.java) ?: "VIDEO"
                val cId = snapshot.child("callId").getValue(String::class.java) ?: ""

                if (status == "RINGING" && callState == "IDLE") {
                    remotePeerId = caller
                    activeCallType = type
                    activeCallId = cId
                    callState = "INCOMING"
                } else if (status == "ENDED" && (callState == "INCOMING" || callState == "CONNECTED")) {
                    callState = "IDLE"
                    Toast.makeText(context, "Call samapt hui", Toast.LENGTH_SHORT).show()
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        incomingRef.addValueEventListener(listener)
        onDispose { incomingRef.removeEventListener(listener) }
    }

    DisposableEffect(activeCallId, callState) {
        if (activeCallId.isEmpty() || callState == "IDLE") return@DisposableEffect onDispose {}
        val targetRef = db.child("calls").child(remotePeerId)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val status = snapshot.child("status").getValue(String::class.java) ?: return
                if (status == "CONNECTED" && callState == "OUTGOING") {
                    callState = "CONNECTED"
                } else if (status == "ENDED" && callState != "IDLE") {
                    callState = "IDLE"
                    activeCallId = ""
                    Toast.makeText(context, "Call kat gayi", Toast.LENGTH_SHORT).show()
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        if (callState == "OUTGOING" || (callState == "CONNECTED" && remotePeerId.isNotEmpty())) {
            targetRef.addValueEventListener(listener)
        }
        onDispose { targetRef.removeEventListener(listener) }
    }

    DisposableEffect(myMithilaId) {
        val chatRef = db.child("chats").child(myMithilaId)
        val chatListener = object : ChildEventListener {
            override fun onChildAdded(snapshot: DataSnapshot, previousChildName: String?) {
                val sender = snapshot.child("from").getValue(String::class.java) ?: "Dost"
                val text = snapshot.child("text").getValue(String::class.java) ?: return
                messages.add("$sender: $text")
                showChatBox = true
            }
            override fun onChildChanged(snapshot: DataSnapshot, previousChildName: String?) {}
            override fun onChildRemoved(snapshot: DataSnapshot) {}
            override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) {}
            override fun onCancelled(error: DatabaseError) {}
        }
        chatRef.addChildEventListener(chatListener)
        onDispose { chatRef.removeEventListener(chatListener) }
    }

    fun startCall(type: String) {
        val cleanTarget = targetId.trim().uppercase()
        if (cleanTarget.isEmpty()) {
            Toast.makeText(context, "Pehle dost ki Mithila ID dalein", Toast.LENGTH_SHORT).show()
            return
        }
        if (!hasPermissions) {
            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
            return
        }
        val newCallId = "CALL_${System.currentTimeMillis()}"
        activeCallId = newCallId
        activeCallType = type
        remotePeerId = cleanTarget
        callState = "OUTGOING"

        db.child("calls").child(cleanTarget).setValue(
            mapOf(
                "callId" to newCallId,
                "callerId" to myMithilaId,
                "type" to type,
                "status" to "RINGING",
                "timestamp" to ServerValue.TIMESTAMP
            )
        )
    }

    fun endCurrentCall() {
        if (remotePeerId.isNotEmpty()) {
            db.child("calls").child(remotePeerId).child("status").setValue("ENDED")
        }
        db.child("calls").child(myMithilaId).child("status").setValue("ENDED")
        callState = "IDLE"
        activeCallId = ""
    }

    // FULL-SCREEN CAMERA BACKGROUND FOR BOTH HOME AND ACTIVE CALL
    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF101820))) {
        if (hasPermissions && (callState == "IDLE" || activeCallType == "VIDEO")) {
            LiveCameraPreview(
                isFrontCamera = isFrontCamera,
                modifier = Modifier.fillMaxSize()
            )
        } else if (!hasPermissions) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Button(
                    onClick = { permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD7B56D))
                ) {
                    Text("Camera aur Mic Chalu Karein", color = Color(0xFF101820), fontWeight = FontWeight.Bold)
                }
            }
        }

        if (callState != "IDLE") {
            // ACTIVE CALL OVERLAY ON FULL-SCREEN CAMERA
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (activeCallType == "VIDEO") Color(0x44101820) else Color(0xFF101820))
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x99101820))
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = if (activeCallType == "VIDEO") "Mithila Live Video Call" else "Mithila Audio Call",
                        color = Color(0xFFD7B56D),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(text = remotePeerId, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    val statusLabel = when (callState) {
                        "OUTGOING" -> "Ring ja rahi hai..."
                        "INCOMING" -> "Incoming Call aa rahi hai..."
                        "CONNECTED" -> String.format("Connected • %02d:%02d", callSeconds / 60, callSeconds % 60)
                        else -> ""
                    }
                    Text(text = statusLabel, color = Color(0xFF00E5FF), fontSize = 14.sp)
                }

                if (callState == "INCOMING") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Button(
                            onClick = { endCurrentCall() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F)),
                            shape = CircleShape,
                            modifier = Modifier.height(60.dp).width(135.dp)
                        ) { Text("Katein", color = Color.White, fontWeight = FontWeight.Bold) }
                        Button(
                            onClick = {
                                if (!hasPermissions) {
                                    permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                                }
                                db.child("calls").child(myMithilaId).child("status").setValue("CONNECTED")
                                callState = "CONNECTED"
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                            shape = CircleShape,
                            modifier = Modifier.height(60.dp).width(135.dp)
                        ) { Text("Uthayein", color = Color.White, fontWeight = FontWeight.Bold) }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { isMicMuted = !isMicMuted },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xCC101820)),
                            border = BorderStroke(1.dp, Color(0xFFD7B56D)),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text(if (isMicMuted) "Mic Band" else "Mic Chalu", color = Color.White, fontSize = 12.sp) }

                        if (activeCallType == "VIDEO") {
                            Button(
                                onClick = { isFrontCamera = !isFrontCamera },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xCC101820)),
                                border = BorderStroke(1.dp, Color(0xFF00E5FF)),
                                shape = RoundedCornerShape(12.dp)
                            ) { Text("Flip", color = Color.White, fontSize = 12.sp) }
                        }

                        Button(
                            onClick = { endCurrentCall() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F)),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("End Call", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                    }
                }
            }
        } else {
            // COMPACT FLOATING CONTROLS ON FULL-SCREEN CAMERA (NO BIG HEADER BOX)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Slim Transparent Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x99101820))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Mithila Video Chat • Birpur", color = Color(0xFFD7B56D), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text("ID: $myMithilaId", color = Color(0xFF00E5FF), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Mithila ID", myMithilaId))
                                Toast.makeText(context, "ID Copy: $myMithilaId", Toast.LENGTH_SHORT).show()
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) { Text("Copy", color = Color(0xFFD7B56D), fontSize = 12.sp) }

                        TextButton(
                            onClick = {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, "Mithila Video Chat Audio Call par judein! Meri ID: $myMithilaId")
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Share"))
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) { Text("Share", color = Color(0xFF00E5FF), fontSize = 12.sp) }

                        TextButton(
                            onClick = { isFrontCamera = !isFrontCamera },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) { Text("Flip", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    }
                }

                // Bottom Compact Call & Chat Overlay Panel
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xB3101820))
                        .padding(10.dp)
                ) {
                    if (showChatBox && messages.isNotEmpty()) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 90.dp)
                                .padding(bottom = 6.dp)
                        ) {
                            items(messages) { msg ->
                                Text(text = msg, color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(vertical = 2.dp))
                            }
                        }
                    }

                    OutlinedTextField(
                        value = targetId,
                        onValueChange = { targetId = it.uppercase() },
                        placeholder = { Text("Dost ki ID (MTH-XXXXXX)", fontSize = 13.sp, color = Color.LightGray) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFFD7B56D),
                            unfocusedBorderColor = Color(0xFF00E5FF)
                        ),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { startCall("VIDEO") },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD7B56D)),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.weight(1f).height(42.dp)
                        ) { Text("Video Call", color = Color(0xFF101820), fontWeight = FontWeight.Bold, fontSize = 13.sp) }

                        Button(
                            onClick = { startCall("AUDIO") },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF)),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.weight(1f).height(42.dp)
                        ) { Text("Audio Call", color = Color(0xFF101820), fontWeight = FontWeight.Bold, fontSize = 13.sp) }

                        OutlinedButton(
                            onClick = { showChatBox = !showChatBox },
                            border = BorderStroke(1.dp, Color(0xFFD7B56D)),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.height(42.dp)
                        ) { Text("Chat", color = Color.White, fontSize = 12.sp) }
                    }

                    if (showChatBox) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = chatMessage,
                                onValueChange = { chatMessage = it },
                                placeholder = { Text("Message likhein...", fontSize = 12.sp, color = Color.LightGray) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White
                                ),
                                modifier = Modifier.weight(1f).height(48.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Button(
                                onClick = {
                                    val cleanTarget = targetId.trim().uppercase()
                                    if (chatMessage.isNotBlank()) {
                                        messages.add("Aap: $chatMessage")
                                        if (cleanTarget.isNotEmpty()) {
                                            db.child("chats").child(cleanTarget).push().setValue(
                                                mapOf("from" to myMithilaId, "text" to chatMessage)
                                            )
                                        }
                                        chatMessage = ""
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD7B56D)),
                                modifier = Modifier.height(48.dp)
                            ) { Text("Send", color = Color(0xFF101820), fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LiveCameraPreview(isFrontCamera: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    LaunchedEffect(isFrontCamera) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            try {
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val cameraSelector = if (isFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, cameraSelector, preview)
            } catch (_: Exception) {}
        }, ContextCompat.getMainExecutor(context))
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}
