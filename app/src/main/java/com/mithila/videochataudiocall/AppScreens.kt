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

    // Call State: IDLE, OUTGOING, INCOMING, CONNECTED
    var callState by remember { mutableStateOf("IDLE") }
    var activeCallType by remember { mutableStateOf("VIDEO") } // VIDEO or AUDIO
    var activeCallId by remember { mutableStateOf("") }
    var remotePeerId by remember { mutableStateOf("") }
    var callSeconds by remember { mutableIntStateOf(0) }
    var isFrontCamera by remember { mutableStateOf(true) }
    var isMicMuted by remember { mutableStateOf(false) }

    var hasPermissions by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val camOk = perms[Manifest.permission.CAMERA] == true
        val micOk = perms[Manifest.permission.RECORD_AUDIO] == true
        hasPermissions = camOk && micOk
        if (!hasPermissions) {
            Toast.makeText(context, "कॉल के लिए कैमरा और माइक की अनुमति ज़रूरी है", Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(Unit) {
        if (!hasPermissions) {
            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
        }
        // Register user online in Firebase
        db.child("users").child(myMithilaId).setValue(
            mapOf("uid" to myUid, "online" to true, "lastSeen" to ServerValue.TIMESTAMP)
        )
    }

    // Play Ringtone & Vibration for Incoming Call, Ringback for Outgoing, and Connect Tone when Connected
    DisposableEffect(callState) {
        var ringtone: Ringtone? = null
        var toneGen: ToneGenerator? = null
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }

        if (callState == "INCOMING") {
            try {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ringtone = RingtoneManager.getRingtone(context, uri)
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
                val notifUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val connectRing = RingtoneManager.getRingtone(context, notifUri)
                connectRing?.play()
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

    // Call Duration Timer when CONNECTED
    LaunchedEffect(callState) {
        if (callState == "CONNECTED") {
            callSeconds = 0
            while (callState == "CONNECTED") {
                delay(1000)
                callSeconds++
            }
        }
    }

    // Listen for Incoming Calls on myMithilaId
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
                    Toast.makeText(context, "कॉल समाप्त हुई", Toast.LENGTH_SHORT).show()
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        incomingRef.addValueEventListener(listener)
        onDispose { incomingRef.removeEventListener(listener) }
    }

    // Listen for Outgoing Call Status Changes (Accepted / Declined)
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
                    Toast.makeText(context, "कॉल कट गई", Toast.LENGTH_SHORT).show()
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        if (callState == "OUTGOING" || (callState == "CONNECTED" && remotePeerId.isNotEmpty())) {
            targetRef.addValueEventListener(listener)
        }
        onDispose { targetRef.removeEventListener(listener) }
    }

    // Listen for Real-Time Chat Messages
    DisposableEffect(myMithilaId) {
        val chatRef = db.child("chats").child(myMithilaId)
        val chatListener = object : ChildEventListener {
            override fun onChildAdded(snapshot: DataSnapshot, previousChildName: String?) {
                val sender = snapshot.child("from").getValue(String::class.java) ?: "दोस्त"
                val text = snapshot.child("text").getValue(String::class.java) ?: return
                messages.add("$sender: $text")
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
            Toast.makeText(context, "पहले दोस्त की Mithila ID डालें", Toast.LENGTH_SHORT).show()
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

    // FULL-SCREEN ACTIVE CALL / RINGING / LIVE CAMERA VIEW
    if (callState != "IDLE") {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF101820))
        ) {
            if (activeCallType == "VIDEO" && hasPermissions) {
                LiveCameraPreview(
                    isFrontCamera = isFrontCamera,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (activeCallType == "VIDEO") Color(0x66101820) else Color(0xFF101820))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(modifier = Modifier.height(24.dp))
                    Text(
                        text = if (activeCallType == "VIDEO") "मिथिला लाइव वीडियो कॉल" else "मिथिला ऑडियो कॉल",
                        color = Color(0xFFD7B56D),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = remotePeerId,
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val statusLabel = when (callState) {
                        "OUTGOING" -> "रिंग जा रही है..."
                        "INCOMING" -> "इनकमिंग कॉल आ रही है..."
                        "CONNECTED" -> String.format("कनेक्टेड • %02d:%02d", callSeconds / 60, callSeconds % 60)
                        else -> ""
                    }
                    Text(
                        text = statusLabel,
                        color = Color(0xFF00E5FF),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                if (callState == "INCOMING") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 32.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Button(
                            onClick = { endCurrentCall() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F)),
                            shape = CircleShape,
                            modifier = Modifier.height(64.dp).width(140.dp)
                        ) {
                            Text("काटें (Decline)", color = Color.White, fontWeight = FontWeight.Bold)
                        }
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
                            modifier = Modifier.height(64.dp).width(140.dp)
                        ) {
                            Text("उठाएं (Accept)", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { isMicMuted = !isMicMuted },
                            border = BorderStroke(1.dp, Color(0xFFD7B56D)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(if (isMicMuted) "माइक बंद" else "माइक चालू", color = Color.White)
                        }

                        if (activeCallType == "VIDEO") {
                            OutlinedButton(
                                onClick = { isFrontCamera = !isFrontCamera },
                                border = BorderStroke(1.dp, Color(0xFF00E5FF)),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("कैमरा बदलें", color = Color.White)
                            }
                        }

                        Button(
                            onClick = { endCurrentCall() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("कॉल काटें", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        return
    }

    // MAIN HOME DASHBOARD (WITH LIVE CAMERA SELF-CHECK, ID SHARE, APP SHARE, CALL & CHAT)
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF101820)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            // Top Header & My Mithila ID Card
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1A2632)),
                border = BorderStroke(1.dp, Color(0xFFD7B56D)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "मिथिला वीडियो चाट ऑडियो कॉल • बीरपुर",
                        color = Color(0xFFD7B56D),
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "आपकी ID: $myMithilaId",
                            color = Color(0xFF00E5FF),
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Row {
                            TextButton(onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Mithila ID", myMithilaId))
                                Toast.makeText(context, "ID कॉपी हो गई: $myMithilaId", Toast.LENGTH_SHORT).show()
                            }) {
                                Text("ID शेयर/कॉपी", color = Color(0xFFD7B56D), fontSize = 13.sp)
                            }
                            TextButton(onClick = {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "मिथिला वीडियो चाट ऑडियो कॉल (बीरपुर) पर मुझसे जुड़ें! मेरी Mithila ID है: $myMithilaId"
                                    )
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "ऐप और ID शेयर करें"))
                            }) {
                                Text("ऐप शेयर", color = Color(0xFF00E5FF), fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Live Camera Preview Box on Home Screen so Camera opens immediately
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1A2632)),
                border = BorderStroke(1.dp, Color(0xFF00E5FF)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (hasPermissions) {
                        LiveCameraPreview(isFrontCamera = isFrontCamera, modifier = Modifier.fillMaxSize())
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp)
                        ) {
                            SmallFloatingActionButton(
                                onClick = { isFrontCamera = !isFrontCamera },
                                containerColor = Color(0xCC101820),
                                contentColor = Color(0xFFD7B56D)
                            ) {
                                Text("Flip", modifier = Modifier.padding(horizontal = 8.dp), fontSize = 12.sp)
                            }
                        }
                    } else {
                        Button(
                            onClick = {
                                permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD7B56D))
                        ) {
                            Text("कैमरा और माइक चालू करें", color = Color(0xFF101820), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = targetId,
                onValueChange = { targetId = it.uppercase() },
                label = { Text("दोस्त की Mithila ID डालें (जैसे MTH-XXXXXX)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Button(
                    onClick = { startCall("VIDEO") },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD7B56D)),
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Text("📹 Video Call", color = Color(0xFF101820), fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.width(10.dp))
                Button(
                    onClick = { startCall("AUDIO") },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF)),
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Text("📞 Audio Call", color = Color(0xFF101820), fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF1A2632))
                    .padding(10.dp)
            ) {
                items(messages) { msg ->
                    Text(
                        text = msg,
                        color = Color.White,
                        modifier = Modifier.padding(vertical = 4.dp),
                        fontSize = 14.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = chatMessage,
                    onValueChange = { chatMessage = it },
                    label = { Text("लाइव मैसेज लिखें...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        val cleanTarget = targetId.trim().uppercase()
                        if (chatMessage.isNotBlank()) {
                            messages.add("आप: $chatMessage")
                            if (cleanTarget.isNotEmpty()) {
                                db.child("chats").child(cleanTarget).push().setValue(
                                    mapOf("from" to myMithilaId, "text" to chatMessage)
                                )
                            }
                            chatMessage = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD7B56D)),
                    modifier = Modifier.height(54.dp)
                ) {
                    Text("भेजें", color = Color(0xFF101820), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun LiveCameraPreview(isFrontCamera: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }

    LaunchedEffect(isFrontCamera) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            try {
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val cameraSelector = if (isFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, cameraSelector, preview)
            } catch (_: Exception) {}
        }, ContextCompat.getMainExecutor(context))
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier
    )
}
