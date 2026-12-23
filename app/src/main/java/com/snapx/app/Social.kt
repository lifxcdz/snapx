package com.snapx.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

private val db get() = FirebaseFirestore.getInstance()
private val auth get() = FirebaseAuth.getInstance()
private fun user(uid: String) = db.collection("users").document(uid)

@Composable
fun SocialScreen(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.systemBarsPadding().imePadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TextButton(onClose) { Text("Kembali ke kamera") }
            if (FirebaseApp.getApps(context).isEmpty()) {
                Text("Firebase belum dipasang. Tambahkan app/google-services.json lalu build ulang.")
            } else Account()
        }
    }
}

@Composable
private fun Account() {
    var uid by remember { mutableStateOf(auth.currentUser?.uid) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { uid = it.currentUser?.uid }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }
    val id = uid
    if (id == null) Login() else key(id) { Home(id) }
}

@Composable
private fun Field(value: String, label: String, secret: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None
    )
}

@Composable
private fun Login() {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    fun ready(needPassword: Boolean = true): Boolean {
        val ok = email.isNotBlank() && (!needPassword || password.isNotEmpty())
        if (!ok) message = "Isi email dan kata sandi."
        return ok
    }
    Field(email, "Email") { email = it.trim() }
    Field(password, "Kata sandi", true) { password = it }
    Button({
        if (ready()) auth.signInWithEmailAndPassword(email, password)
            .addOnFailureListener { message = "Gagal masuk: ${it.localizedMessage}" }
    }) { Text("Masuk") }
    OutlinedButton({
        if (ready()) auth.createUserWithEmailAndPassword(email, password)
            .addOnFailureListener { message = "Gagal daftar: ${it.localizedMessage}" }
    }) { Text("Daftar") }
    TextButton({
        if (ready(false)) auth.sendPasswordResetEmail(email)
            .addOnSuccessListener { message = "Jika email terdaftar, tautan reset sudah dikirim." }
            .addOnFailureListener { message = "Gagal: ${it.localizedMessage}" }
    }) { Text("Lupa kata sandi") }
    Text(message)
}

// Membaca satu subkoleksi secara realtime: pasangan (uid, username).
@Composable
private fun people(uid: String, path: String, onError: (String) -> Unit): List<Pair<String, String>> {
    var list by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    DisposableEffect(uid, path) {
        val registration = user(uid).collection(path).addSnapshotListener { snap, error ->
            if (error != null) onError("Gagal memuat: ${error.localizedMessage}")
            else list = snap?.documents?.map { it.id to it.getString("username").orEmpty() }.orEmpty()
        }
        onDispose { registration.remove() }
    }
    return list
}

@Composable
private fun Home(uid: String) {
    var loading by remember { mutableStateOf(true) }
    var name by remember { mutableStateOf<String?>(null) }
    var input by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    DisposableEffect(uid) {
        val registration = user(uid).addSnapshotListener { snap, error ->
            if (error != null) message = "Gagal memuat profil: ${error.localizedMessage}"
            else if (snap != null && (snap.exists() || !snap.metadata.isFromCache)) {
                name = snap.getString("username")
                loading = false
            }
        }
        onDispose { registration.remove() }
    }
    val requests = people(uid, "requests") { message = it }
    val friends = people(uid, "friends") { message = it }
    val me = name

    fun claim() {
        if (!input.matches(Regex("[a-z0-9_]{3,20}"))) {
            message = "Username 3-20 karakter: huruf kecil, angka, atau _"
            return
        }
        val batch = db.batch()
        batch.set(db.collection("usernames").document(input), mapOf("uid" to uid))
        batch.set(user(uid), mapOf("username" to input))
        batch.commit()
            .addOnSuccessListener { input = ""; message = "" }
            .addOnFailureListener { message = "Username sudah dipakai atau tidak bisa disimpan." }
    }

    fun add() {
        val target = input
        if (me == null || target.isEmpty() || target == me) return
        if (friends.any { it.second == target }) { message = "Sudah berteman."; return }
        db.collection("usernames").document(target).get()
            .addOnSuccessListener { doc ->
                val other = doc.getString("uid")
                if (other == null) message = "Username tidak ditemukan."
                else user(other).collection("requests").document(uid).set(mapOf("username" to me))
                    .addOnSuccessListener { message = "Permintaan terkirim ke $target." }
                    .addOnFailureListener { message = "Permintaan gagal atau sudah pernah dikirim." }
            }
            .addOnFailureListener { message = "Pencarian gagal: ${it.localizedMessage}" }
    }

    fun accept(other: String, otherName: String) {
        val batch = db.batch()
        batch.set(user(uid).collection("friends").document(other), mapOf("username" to otherName))
        batch.set(user(other).collection("friends").document(uid), mapOf("username" to me))
        batch.delete(user(uid).collection("requests").document(other))
        batch.commit().addOnFailureListener { message = "Gagal menerima: ${it.localizedMessage}" }
    }

    fun remove(other: String) {
        val batch = db.batch()
        batch.delete(user(uid).collection("friends").document(other))
        batch.delete(user(other).collection("friends").document(uid))
        batch.commit().addOnFailureListener { message = "Gagal menghapus: ${it.localizedMessage}" }
    }

    TextButton({ auth.signOut() }) { Text("Keluar akun") }
    if (loading) {
        CircularProgressIndicator()
        Text(message)
        return
    }
    Text(me?.let { "@$it" } ?: "Pilih username", style = MaterialTheme.typography.headlineSmall)
    Field(input, if (me == null) "Username baru" else "Cari username") { input = it.trim().lowercase() }
    Button({ if (me == null) claim() else add() }) { Text(if (me == null) "Simpan" else "Tambah teman") }
    Text(message)
    LazyColumn {
        if (requests.isNotEmpty()) item { Text("Permintaan masuk") }
        items(requests) { (id, other) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("@$other", Modifier.weight(1f))
                TextButton({ accept(id, other) }) { Text("Terima") }
                TextButton({ user(uid).collection("requests").document(id).delete() }) { Text("Tolak") }
            }
        }
        item { Text(if (friends.isEmpty()) "Belum ada teman. Cari lewat username." else "Teman") }
        items(friends) { (id, other) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("@$other", Modifier.weight(1f))
                TextButton({ remove(id) }) { Text("Hapus") }
            }
        }
    }
}
