package com.mithila.videochataudiocall

import android.app.Activity
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import java.util.concurrent.TimeUnit

@Composable
fun LoginScreen(onLoginSuccess: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? Activity
    val auth = remember { FirebaseAuth.getInstance() }

    LaunchedEffect(Unit) {
        if (auth.currentUser != null) {
            onLoginSuccess()
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var phoneNumber by remember { mutableStateOf("") }
    var otpCode by remember { mutableStateOf("") }
    var verificationId by remember { mutableStateOf<String?>(null) }

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isRegisterMode by remember { mutableStateOf(false) }

    var isLoading by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf("") }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF101820)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "मिथिला वीडियो चाट ऑडियो कॉल",
                color = Color(0xFFD7B56D),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "बीरपुर • सुरक्षित लॉगिन",
                color = Color(0xFF00E5FF),
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(24.dp))

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color(0xFF1A2632),
                contentColor = Color(0xFFD7B56D)
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0; statusMessage = "" },
                    text = { Text("मोबाइल OTP") }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1; statusMessage = "" },
                    text = { Text("ईमेल लॉगिन") }
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            if (selectedTab == 0) {
                OutlinedTextField(
                    value = phoneNumber,
                    onValueChange = { if (it.length <= 10) phoneNumber = it.filter { c -> c.isDigit() } },
                    label = { Text("10 अंकों का मोबाइल नंबर") },
                    prefix = { Text("+91 ", color = Color(0xFFD7B56D)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))

                if (verificationId != null) {
                    OutlinedTextField(
                        value = otpCode,
                        onValueChange = { if (it.length <= 6) otpCode = it.filter { c -> c.isDigit() } },
                        label = { Text("6 अंकों का SMS OTP डालें") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                }

                Button(
                    onClick = {
                        if (verificationId == null) {
                            if (phoneNumber.length != 10) {
                                statusMessage = "कृपया सही 10 अंकों का मोबाइल नंबर डालें"
                                return@Button
                            }
                            if (activity == null) return@Button
                            isLoading = true
                            statusMessage = "OTP भेजा जा रहा है..."

                            val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                                override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                                    auth.signInWithCredential(credential).addOnCompleteListener { task ->
                                        isLoading = false
                                        if (task.isSuccessful) {
                                            Toast.makeText(context, "लॉगिन सफल!", Toast.LENGTH_SHORT).show()
                                            onLoginSuccess()
                                        }
                                    }
                                }

                                override fun onVerificationFailed(e: FirebaseException) {
                                    isLoading = false
                                    statusMessage = "त्रुटि: ${e.localizedMessage}"
                                }

                                override fun onCodeSent(verId: String, token: PhoneAuthProvider.ForceResendingToken) {
                                    isLoading = false
                                    verificationId = verId
                                    statusMessage = "+91 $phoneNumber पर OTP भेज दिया गया है"
                                }
                            }

                            val options = PhoneAuthOptions.newBuilder(auth)
                                .setPhoneNumber("+91$phoneNumber")
                                .setTimeout(60L, TimeUnit.SECONDS)
                                .setActivity(activity)
                                .setCallbacks(callbacks)
                                .build()
                            PhoneAuthProvider.verifyPhoneNumber(options)
                        } else {
                            if (otpCode.length != 6) {
                                statusMessage = "कृपया 6 अंकों का पूरा OTP डालें"
                                return@Button
                            }
                            isLoading = true
                            val credential = PhoneAuthProvider.getCredential(verificationId!!, otpCode)
                            auth.signInWithCredential(credential).addOnCompleteListener { task ->
                                isLoading = false
                                if (task.isSuccessful) {
                                    Toast.makeText(context, "लॉगिन सफल!", Toast.LENGTH_SHORT).show()
                                    onLoginSuccess()
                                } else {
                                    statusMessage = "गलत OTP: ${task.exception?.localizedMessage}"
                                }
                            }
                        }
                    },
                    enabled = !isLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD7B56D)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Text(
                        text = if (verificationId == null) "OTP भेजें" else "OTP सत्यापित करें",
                        color = Color(0xFF101820),
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                }

                if (verificationId != null) {
                    TextButton(onClick = { verificationId = null; otpCode = ""; statusMessage = "" }) {
                        Text("मोबाइल नंबर बदलें", color = Color(0xFF00E5FF))
                    }
                }
            } else {
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it.trim() },
                    label = { Text("ईमेल आईडी") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("पासवर्ड (कम से कम 6 अक्षर)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = {
                        if (email.isBlank() || password.length < 6) {
                            statusMessage = "सही ईमेल और कम से कम 6 अक्षरों का पासवर्ड डालें"
                            return@Button
                        }
                        isLoading = true
                        val task = if (isRegisterMode) {
                            auth.createUserWithEmailAndPassword(email, password)
                        } else {
                            auth.signInWithEmailAndPassword(email, password)
                        }
                        task.addOnCompleteListener { res ->
                            isLoading = false
                            if (res.isSuccessful) {
                                Toast.makeText(context, "लॉगिन सफल!", Toast.LENGTH_SHORT).show()
                                onLoginSuccess()
                            } else {
                                statusMessage = "विफल: ${res.exception?.localizedMessage}"
                            }
                        }
                    },
                    enabled = !isLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD7B56D)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Text(
                        text = if (isRegisterMode) "नया अकाउंट बनाएं" else "ईमेल से लॉगिन करें",
                        color = Color(0xFF101820),
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                }

                TextButton(onClick = { isRegisterMode = !isRegisterMode; statusMessage = "" }) {
                    Text(
                        text = if (isRegisterMode) "पहले से अकाउंट है? लॉगिन करें" else "नया अकाउंट बनाना है? रजिस्टर करें",
                        color = Color(0xFF00E5FF)
                    )
                }
            }

            if (isLoading) {
                Spacer(modifier = Modifier.height(16.dp))
                CircularProgressIndicator(color = Color(0xFFD7B56D))
            }

            if (statusMessage.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = statusMessage,
                    color = Color(0xFFFFB74D),
                    fontSize = 14.sp
                )
            }
        }
    }
}
