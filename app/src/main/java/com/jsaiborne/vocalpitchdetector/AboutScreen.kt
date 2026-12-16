@file:OptIn(ExperimentalMaterial3Api::class)

package com.jsaiborne.vocalpitchdetector

import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController

/**
 * AboutScreen split into its own file. Call with AboutScreen(navController).
 * Replace the placeholder contact constants with your real info.
 */
@Composable
fun AboutScreen(navController: NavHostController, consentManager: ConsentManager) {
    val uriHandler = LocalUriHandler.current

    val email = "bahehdowski@gmail.com"
    val website = "https://jsaiborne.github.io/"
    val github = "https://github.com/Jsaiborne"
    val xUrl = "https://x.com/Jsaiborne"

    var selectedTab by remember { mutableStateOf(0) }
    val tabs = listOf("App", "Dev")

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("About") },
                navigationIcon = {
                    IconButton(onClick = { navController.navigateUp() }) {
                        Icon(imageVector = Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            TabRow(
                selectedTabIndex = selectedTab,
                modifier = Modifier.fillMaxWidth()
            ) {
                tabs.forEachIndexed { i, title ->
                    Tab(selected = selectedTab == i, onClick = { selectedTab = i }) {
                        Text(title, modifier = Modifier.padding(16.dp))
                    }
                }
            }

            when (selectedTab) {
                0 -> AppTabContent(
                    consentManager = consentManager,
                    navController = navController
                )

                1 -> DevTabContent(
                    uriHandler = uriHandler,
                    email = email,
                    website = website,
                    github = github,
                    xUrl = xUrl
                )
            }
        }
    }
}

@Suppress("UNUSED_PARAMETER")
@Composable
private fun AppTabContent(
    consentManager: ConsentManager,
    navController: NavHostController
) {
    val version = BuildConfig.VERSION_NAME
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Top
    ) {
        Text(text = "Vocal Pitch Monitor", style = MaterialTheme.typography.titleLarge)
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = "Version: $version", style = MaterialTheme.typography.bodyMedium)
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = """
                This app shows your singing voice in real time — the musical pitch,
                a confidence score, and a scrolling pitch trace so you can see how steady you are.
                Tap the piano to play notes or compare your pitch.

                Piano sound samples by jobro -- https://freesound.org/ -- License: Attribution 3.0
            """.trimIndent()
        )
        Spacer(modifier = Modifier.height(24.dp))

        ProSection()

        // --- THE PRIVACY BUTTON ---
        // This only shows up if the user is in a regulated region (EEA/UK/etc.)
        if (consentManager.isPrivacyOptionsRequired()) {
            OutlinedButton(
                onClick = {
                    consentManager.showPrivacyOptionsForm { error ->
                        if (error != null) {
                            Log.e("UMP", "Error showing privacy form: $error")
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Privacy Settings")
            }
            Text(
                text = "Manage your ad personalization and data preferences.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        // Back Button
        Button(
            onClick = { navController.popBackStack() },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Back")
        }
    }
}

/** Whether Pro is unlocked, with a way to buy it or restore it on a new phone. */
@Composable
private fun ProSection() {
    val pro = LocalProAccess.current
    val context = LocalContext.current
    val billing = remember { BillingManager.get(context) }
    val message by billing.message.collectAsState()
    DisposableEffect(billing) { onDispose { billing.clearMessage() } }

    Text(
        text = if (pro.isPro) "Pro is unlocked. Thank you for your support!" else "You're using the free version.",
        style = MaterialTheme.typography.titleSmall
    )
    if (!pro.isPro) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            OutlinedButton(onClick = pro.openUpgrade) { Text("See what Pro includes") }
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(onClick = { billing.refresh(reportResult = true) }) { Text("Restore purchase") }
        }
        message?.let {
            Text(text = it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        }
    }
    Spacer(modifier = Modifier.height(24.dp))
}

@Suppress("FunctionParameterNaming")
@Composable
private fun DevTabContent(
    uriHandler: androidx.compose.ui.platform.UriHandler,
    email: String,
    website: String,
    github: String,
    xUrl: String
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Top
    ) {
        Text(text = "Developer", style = MaterialTheme.typography.titleLarge)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = """
                Hey! I’m Jotham Saiborne — a Master’s student in Computer Science,
                web and Android developer, and hobbyist musician. I love building
                clean, easy-to-use apps, whether that’s full-stack web projects with
                React and Node or native Android apps with Kotlin and Jetpack Compose.
                I enjoy taking ideas from a rough sketch to a polished, working product —
                and I’m always experimenting with new tech and creative projects along the way.

                Outside code, I have a deep interest in music — which keeps my creativity sharp
                and helps me think about rhythm and structure in software. Finally, I am a devoted
                Christian and my faith in the Lord Jesus Christ is most important to me.
            """.trimIndent(),
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(modifier = Modifier.height(20.dp))

        Text(text = "Contact", style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(8.dp))

        // Email row with icon
        ContactRow(
            leading = {
                Icon(
                    imageVector = Icons.Filled.Email,
                    contentDescription = "Email",
                    modifier = Modifier.width(28.dp)
                )
            },
            label = "Email",
            uri = "mailto:$email",
            uriHandler = uriHandler
        )

        Spacer(modifier = Modifier.height(6.dp))

        // Website row with icon
        ContactRow(
            leading = {
                Icon(
                    imageVector = Icons.Filled.Language,
                    contentDescription = "Website",
                    modifier = Modifier.width(28.dp)
                )
            },
            label = "Website",
            uri = website,
            uriHandler = uriHandler
        )

        Spacer(modifier = Modifier.height(6.dp))

        // GitHub row — use imported vector drawable
        ContactRow(
            leading = {
                Image(
                    painter = painterResource(id = R.drawable.ic_logo_github),
                    contentDescription = "GitHub logo",
                    modifier = Modifier.size(24.dp)
                )
            },
            label = "GitHub",
            uri = github,
            uriHandler = uriHandler
        )

        Spacer(modifier = Modifier.height(6.dp))

        // X row — use imported vector drawable
        ContactRow(
            leading = {
                Image(
                    painter = painterResource(id = R.drawable.ic_logo_x),
                    contentDescription = "X logo",
                    modifier = Modifier.size(16.dp)
                )
            },
            label = "X (formerly Twitter)",
            uri = xUrl,
            uriHandler = uriHandler
        )
    }
}

@Composable
private fun ContactRow(
    leading: @Composable () -> Unit,
    label: String,
    uri: String,
    uriHandler: androidx.compose.ui.platform.UriHandler,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { uriHandler.openUri(uri) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        leading()
        Spacer(modifier = Modifier.width(12.dp))
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
        Spacer(modifier = Modifier.weight(1f))
        Icon(
            imageVector = Icons.Filled.OpenInNew,
            contentDescription = "Open",
            modifier = Modifier
                .padding(start = 8.dp)
        )
    }
}
