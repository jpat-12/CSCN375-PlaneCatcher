package com.planecatcher.ui.social

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.planecatcher.data.social.Account
import com.planecatcher.data.social.Cheer
import com.planecatcher.data.social.PlayerProfile
import com.planecatcher.data.social.SocialRepository
import com.planecatcher.ui.common.BlipCard
import com.planecatcher.ui.common.formatDateTime
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SocialData(
    val me: PlayerProfile? = null,
    val friends: List<PlayerProfile> = emptyList(),
    val leaderboard: List<PlayerProfile> = emptyList(),
    val cheers: List<Cheer> = emptyList(),
)

/** R12: accounts, cloud backup, friends, leaderboard and cheers. */
@HiltViewModel
class SocialViewModel @Inject constructor(private val repo: SocialRepository) : ViewModel() {
    val account: StateFlow<Account> = repo.account
    private val _data = MutableStateFlow(SocialData())
    val data: StateFlow<SocialData> = _data
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private fun run(block: suspend () -> String?) {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            _message.value = try {
                block()
            } catch (e: Exception) {
                e.message ?: "Something went wrong"
            } finally {
                _busy.value = false
            }
        }
    }

    fun refresh() = run {
        repo.syncProfile()
        _data.value = SocialData(repo.myProfile(), repo.friends(), repo.leaderboard(), repo.cheersForMe())
        null
    }

    fun signUp(email: String, password: String, name: String) = run {
        repo.signUp(email, password, name); refreshNow(); "Account created. Welcome!"
    }
    fun signIn(email: String, password: String) = run { repo.signIn(email, password); refreshNow(); null }
    fun signOut() { repo.signOut(); _data.value = SocialData() }
    fun rename(name: String) = run { repo.rename(name); refreshNow(); "Name updated." }
    fun addFriend(code: String) = run { val n = repo.addFriend(code); refreshNow(); "Added $n." }
    fun removeFriend(uid: String) = run { repo.removeFriend(uid); refreshNow(); null }
    fun cheer(p: PlayerProfile) = run { repo.cheer(p.uid); "Sent ${p.name} a cheer!" }
    fun backup() = run { "Backed up ${repo.backupToCloud()} catches to your account." }
    fun restore() = run {
        val r = repo.restoreFromCloud(); refreshNow()
        "Restored ${r.added} catches" + if (r.skipped > 0) " (${r.skipped} already here)." else "."
    }

    private suspend fun refreshNow() {
        _data.value = SocialData(repo.myProfile(), repo.friends(), repo.leaderboard(), repo.cheersForMe())
    }
}

@Composable
fun SocialScreen(vm: SocialViewModel = hiltViewModel()) {
    val account by vm.account.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        when (val a = account) {
            Account.NotConfigured -> BlipCard {
                Text("Friends and leaderboards", style = MaterialTheme.typography.titleLarge)
                Text(
                    "These need Blip's online service, which isn't set up in this build yet. " +
                        "Everything else works offline, and you can still back up to a file in Settings.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Account.SignedOut -> SignInCard(busy, vm::signIn, vm::signUp)
            is Account.SignedIn -> {
                LaunchedEffect(a.uid) { vm.refresh() }
                SignedIn(a, data, busy, vm)
            }
        }
    }
}

@Composable
private fun SignInCard(busy: Boolean, onSignIn: (String, String) -> Unit, onSignUp: (String, String, String) -> Unit) {
    var creating by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    BlipCard {
        Text(if (creating) "Create an account" else "Sign in", style = MaterialTheme.typography.titleLarge)
        Text(
            "An account backs up your Hangar, and lets you add friends and join the leaderboard.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (creating) {
            OutlinedTextField(name, { name = it }, label = { Text("Name other players see") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        OutlinedTextField(
            email, { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        )
        OutlinedTextField(
            password, { password = it }, label = { Text("Password (6+ characters)") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        Button(
            onClick = { if (creating) onSignUp(email, password, name) else onSignIn(email, password) },
            enabled = !busy && email.isNotBlank() && password.length >= 6,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (creating) "Create account" else "Sign in") }
        TextButton(onClick = { creating = !creating }) {
            Text(if (creating) "I already have an account" else "New here? Create an account")
        }
    }
}

@Composable
private fun SignedIn(a: Account.SignedIn, data: SocialData, busy: Boolean, vm: SocialViewModel) {
    val me = data.me
    BlipCard {
        Text(me?.name ?: "Your account", style = MaterialTheme.typography.titleLarge)
        Text(a.email ?: "", color = MaterialTheme.colorScheme.onSurfaceVariant)
        me?.let {
            Text("Your friend code: ${it.friendCode}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text("Share it so friends can add you.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        var newName by rememberSaveable { mutableStateOf("") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(newName, { newName = it }, label = { Text("Change name") }, singleLine = true, modifier = Modifier.weight(1f))
            TextButton(onClick = { vm.rename(newName); newName = "" }, enabled = !busy && newName.isNotBlank()) { Text("Save") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = vm::backup, enabled = !busy) { Text("Back up") }
            OutlinedButton(onClick = vm::restore, enabled = !busy) { Text("Restore") }
            TextButton(onClick = vm::refresh, enabled = !busy) { Text("Refresh") }
        }
        TextButton(onClick = vm::signOut) { Text("Sign out") }
    }

    if (data.cheers.isNotEmpty()) BlipCard {
        Text("Cheers for you", style = MaterialTheme.typography.titleLarge)
        data.cheers.forEach { c -> Text("👏 ${c.fromName} · ${formatDateTime(c.at)}") }
    }

    BlipCard {
        Text("Friends", style = MaterialTheme.typography.titleLarge)
        var code by rememberSaveable { mutableStateOf("") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(code, { code = it.uppercase().take(6) }, label = { Text("Friend code") }, singleLine = true, modifier = Modifier.weight(1f))
            TextButton(onClick = { vm.addFriend(code); code = "" }, enabled = !busy && code.length == 6) { Text("Add") }
        }
        if (data.friends.isEmpty()) {
            Text("No friends yet. Add one with their code.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        data.friends.forEach { f ->
            HorizontalDivider()
            Text(f.name, style = MaterialTheme.typography.titleMedium)
            Text(
                "Level ${f.level} · ${f.totalPoints} pts · ${f.catches} ${if (f.catches == 1) "plane" else "planes"} · ${f.streak}-day streak",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            f.lastCatch?.let { last ->
                Text("Latest: $last" + (f.lastCatchAt?.let { " · ${formatDateTime(it)}" } ?: ""), style = MaterialTheme.typography.bodySmall)
            }
            Row {
                TextButton(onClick = { vm.cheer(f) }, enabled = !busy) { Text("👏 Cheer") }
                TextButton(onClick = { vm.removeFriend(f.uid) }, enabled = !busy) { Text("Remove") }
            }
        }
    }

    BlipCard {
        Text("Leaderboard", style = MaterialTheme.typography.titleLarge)
        if (data.leaderboard.isEmpty()) Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        val friendIds = data.friends.map { it.uid }.toSet()
        data.leaderboard.forEachIndexed { i, p ->
            val mine = p.uid == a.uid
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}.", modifier = Modifier.padding(end = 8.dp), fontWeight = FontWeight.Bold)
                Text(
                    p.name + if (mine) " (you)" else if (p.uid in friendIds) " ★" else "",
                    modifier = Modifier.weight(1f),
                    fontWeight = if (mine) FontWeight.Bold else FontWeight.Normal,
                    color = if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                Text("${p.totalPoints} pts · L${p.level}")
            }
        }
    }
}
