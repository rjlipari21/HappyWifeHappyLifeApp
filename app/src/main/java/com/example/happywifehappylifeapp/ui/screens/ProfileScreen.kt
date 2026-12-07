package com.example.happywifehappylifeapp.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.happywifehappylifeapp.data.model.ConnectorSettings
import com.example.happywifehappylifeapp.data.model.LoveLanguage
import com.example.happywifehappylifeapp.data.model.MessageTone
import com.example.happywifehappylifeapp.data.model.SpouseProfile

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    profile: SpouseProfile,
    settings: ConnectorSettings,
    isBusy: Boolean,
    onSave: (SpouseProfile, ConnectorSettings) -> Unit,
    onTestGeminiKey: (String) -> Unit,
    onLoadSampleDemo: () -> Unit
) {
    var fullName by remember { mutableStateOf(profile.fullName) }
    var nicknamesText by remember { mutableStateOf(profile.nicknames.joinToString(", ")) }
    var phoneNumber by remember { mutableStateOf(profile.phoneNumber) }
    var birthday by remember { mutableStateOf(profile.birthday) }
    var anniversaryDate by remember { mutableStateOf(profile.anniversaryDate) }
    var loveLanguage by remember { mutableStateOf(profile.loveLanguage) }
    var preferredTone by remember { mutableStateOf(profile.preferredTone) }
    var favorites by remember { mutableStateOf(profile.favoriteThings) }
    var newFavoriteInput by remember { mutableStateOf("") }
    var insideJokes by remember { mutableStateOf(profile.insideJokesAndNotes) }

    var facebookUrl by remember { mutableStateOf(profile.facebookProfileUrl) }
    var linkedinUrl by remember { mutableStateOf(profile.linkedinProfileUrl) }
    var googlePhotosKeyword by remember { mutableStateOf(profile.googlePhotosAlbumKeyword) }

    var geminiApiKey by remember { mutableStateOf(settings.geminiApiKey) }
    var showGeminiKey by remember { mutableStateOf(false) }

    var showAdvancedTokens by remember { mutableStateOf(false) }
    var facebookToken by remember { mutableStateOf(settings.facebookAccessToken) }
    var linkedinToken by remember { mutableStateOf(settings.linkedinAccessToken) }
    var googlePhotosToken by remember { mutableStateOf(settings.googlePhotosAccessToken) }

    LaunchedEffect(profile, settings) {
        fullName = profile.fullName
        nicknamesText = profile.nicknames.joinToString(", ")
        phoneNumber = profile.phoneNumber
        birthday = profile.birthday
        anniversaryDate = profile.anniversaryDate
        loveLanguage = profile.loveLanguage
        preferredTone = profile.preferredTone
        favorites = profile.favoriteThings
        insideJokes = profile.insideJokesAndNotes
        facebookUrl = profile.facebookProfileUrl
        linkedinUrl = profile.linkedinProfileUrl
        googlePhotosKeyword = profile.googlePhotosAlbumKeyword
        facebookToken = settings.facebookAccessToken
        linkedinToken = settings.linkedinAccessToken
        googlePhotosToken = settings.googlePhotosAccessToken
        geminiApiKey = settings.geminiApiKey
    }

    fun persist() {
        val parsedNicknames = nicknamesText.split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }

        val updatedProfile = SpouseProfile(
            fullName = fullName.trim(),
            nicknames = parsedNicknames.ifEmpty { listOf("Babe") },
            phoneNumber = phoneNumber.trim(),
            birthday = birthday.trim(),
            anniversaryDate = anniversaryDate.trim(),
            loveLanguage = loveLanguage,
            favoriteThings = favorites,
            insideJokesAndNotes = insideJokes.trim(),
            facebookProfileUrl = facebookUrl.trim(),
            linkedinProfileUrl = linkedinUrl.trim(),
            googlePhotosAlbumKeyword = googlePhotosKeyword.trim().ifBlank {
                fullName.trim().split(" ").firstOrNull().orEmpty()
            },
            preferredTone = preferredTone
        )
        val updatedSettings = settings.copy(
            facebookAccessToken = facebookToken.trim(),
            linkedinAccessToken = linkedinToken.trim(),
            googlePhotosAccessToken = googlePhotosToken.trim(),
            geminiApiKey = geminiApiKey.trim()
        )
        onSave(updatedProfile, updatedSettings)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Partner & AI Setup",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = "Configure her profile, AI Vision/Language model, and social links",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!profile.isConfigured) {
                    TextButton(onClick = onLoadSampleDemo) {
                        Text("Load Demo")
                    }
                }
            }
        }

        // First-class AI Model Configuration Card
        item {
            ElevatedCard(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text("AI Vision & Message Model", style = MaterialTheme.typography.titleMedium)
                    }

                    Text(
                        text = "On-Device ML Kit Vision & OCR run automatically. Add a free Google AI Studio Gemini API key below so Gemini 2.5 Flash visually inspects selected photos, deeply understands Facebook/LinkedIn posts, and writes natural custom drafts.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = geminiApiKey,
                        onValueChange = { geminiApiKey = it },
                        label = { Text("Gemini API Key (Google AI Studio)") },
                        placeholder = { Text("AIzaSy...") },
                        visualTransformation = if (showGeminiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showGeminiKey = !showGeminiKey }) {
                                Icon(
                                    imageVector = if (showGeminiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Toggle key visibility"
                                )
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                persist()
                                onTestGeminiKey(geminiApiKey)
                            },
                            enabled = !isBusy && geminiApiKey.isNotBlank()
                        ) {
                            Text("Save & Test AI Key")
                        }
                    }
                }
            }
        }

        // Basics Section
        item {
            ElevatedCard(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Basic Information", style = MaterialTheme.typography.titleMedium)

                    OutlinedTextField(
                        value = fullName,
                        onValueChange = { fullName = it },
                        label = { Text("Significant Other's Full Name") },
                        placeholder = { Text("e.g. Elena Rivera") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = nicknamesText,
                        onValueChange = { nicknamesText = it },
                        label = { Text("Pet Names / Nicknames (comma-separated)") },
                        placeholder = { Text("Babe, Love, Sunshine") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = phoneNumber,
                        onValueChange = { phoneNumber = it },
                        label = { Text("Mobile Phone Number (for SMS/MMS)") },
                        placeholder = { Text("555-0194") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = birthday,
                            onValueChange = { birthday = it },
                            label = { Text("Birthday (MM/DD)") },
                            placeholder = { Text("05/18") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = anniversaryDate,
                            onValueChange = { anniversaryDate = it },
                            label = { Text("Anniversary (MM/DD)") },
                            placeholder = { Text("09/24") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Personality & Favorites
        item {
            ElevatedCard(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Love Language & Favorites", style = MaterialTheme.typography.titleMedium)

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LoveLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = loveLanguage == lang,
                                onClick = { loveLanguage = lang },
                                label = { Text(lang.displayName) }
                            )
                        }
                    }

                    Text(
                        text = loveLanguage.hint,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text("Default Message Tone", style = MaterialTheme.typography.titleSmall)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MessageTone.entries.forEach { tone ->
                            FilterChip(
                                selected = preferredTone == tone,
                                onClick = { preferredTone = tone },
                                label = { Text(tone.displayName) }
                            )
                        }
                    }

                    Text("Favorite Things (Coffee, Flowers, Food, Hobbies)", style = MaterialTheme.typography.titleSmall)
                    if (favorites.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            favorites.forEach { fav ->
                                InputChip(
                                    selected = true,
                                    onClick = { favorites = favorites - fav },
                                    label = { Text(fav) },
                                    trailingIcon = {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Remove $fav",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newFavoriteInput,
                            onValueChange = { newFavoriteInput = it },
                            label = { Text("Add a favorite") },
                            placeholder = { Text("e.g. Iced matcha, Peonies") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = {
                                val cleaned = newFavoriteInput.trim()
                                if (cleaned.isNotEmpty() && cleaned !in favorites) {
                                    favorites = favorites + cleaned
                                    newFavoriteInput = ""
                                }
                            }
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Add")
                        }
                    }

                    OutlinedTextField(
                        value = insideJokes,
                        onValueChange = { insideJokes = it },
                        label = { Text("Inside Jokes, Shared Memories & Notes") },
                        placeholder = { Text("e.g. Our rainy taco picnic in Carmel...") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Social & Google Photos Links
        item {
            ElevatedCard(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Connected Sources & Photo Matching", style = MaterialTheme.typography.titleMedium)

                    OutlinedTextField(
                        value = facebookUrl,
                        onValueChange = { facebookUrl = it },
                        label = { Text("Facebook Profile URL or Handle") },
                        placeholder = { Text("https://www.facebook.com/elena.rivera") },
                        supportingText = {
                            Text("Opens in the In-App Facebook Reader (Memories tab) so you can sign in once without Facebook scraping blocks.")
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = linkedinUrl,
                        onValueChange = { linkedinUrl = it },
                        label = { Text("LinkedIn Profile URL or Handle") },
                        placeholder = { Text("https://www.linkedin.com/in/elena-rivera") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = googlePhotosKeyword,
                        onValueChange = { googlePhotosKeyword = it },
                        label = { Text("Google Photos Name / Album Metadata Keywords") },
                        placeholder = { Text("e.g. Elena, Carmel, Anniversary") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Optional Developer OAuth Tokens",
                            style = MaterialTheme.typography.titleSmall
                        )
                        IconButton(onClick = { showAdvancedTokens = !showAdvancedTokens }) {
                            Icon(
                                imageVector = if (showAdvancedTokens) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = "Toggle OAuth settings"
                            )
                        }
                    }

                    if (showAdvancedTokens) {
                        OutlinedTextField(
                            value = googlePhotosToken,
                            onValueChange = { googlePhotosToken = it },
                            label = { Text("Google Photos OAuth Access Token (Optional)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = facebookToken,
                            onValueChange = { facebookToken = it },
                            label = { Text("Facebook Graph API Token (Optional)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = linkedinToken,
                            onValueChange = { linkedinToken = it },
                            label = { Text("LinkedIn API Access Token (Optional)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        item {
            Button(
                onClick = { persist() },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Save Profile & AI Settings")
            }
        }
    }
}
